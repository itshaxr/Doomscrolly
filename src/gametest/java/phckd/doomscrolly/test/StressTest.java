package phckd.doomscrolly.test;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.TestInput;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import phckd.doomscrolly.App;
import phckd.doomscrolly.Browser;
import phckd.doomscrolly.Frame;
import phckd.doomscrolly.Doomscrolly;

import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;

/** Minutes of heavy use, with the memory and the game's own packets measured all along. */
public class StressTest implements FabricClientGameTest {
	private ClientGameTestContext c;
	private TestInput in;
	private int scrolls;

	private void say(String s) { System.out.println("STEP " + System.currentTimeMillis() + " " + s); }

	private void rest(int ms) {
		long end = System.currentTimeMillis() + ms;
		while (System.currentTimeMillis() < end) c.waitTick();
	}

	private static long rss() {
		try {
			for (String l : Files.readAllLines(Path.of("/proc/self/status"))) if (l.startsWith("VmRSS")) return Long.parseLong(l.replaceAll("\\D", "")) / 1024;
		} catch (Exception ignored) {
		}
		return -1;
	}

	private static long made() {
		return ((com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean()).getTotalThreadAllocatedBytes();
	}

	/** Live memory after a clean-up, throwaway memory a second, and packets the game sends a second. */
	private void measure(String what) {
		long a = made(), t = System.currentTimeMillis();
		float packets = 0;
		for (int i = 0; i < 6; i++) {
			rest(1000);
			packets += c.computeOnClient(mc -> mc.getConnection().getConnection().getAverageSentPackets());
		}
		double per = (made() - a) / 1e6 / ((System.currentTimeMillis() - t) / 1000.0);
		System.gc();
		rest(300);
		System.gc();
		Runtime r = Runtime.getRuntime();
		say(String.format("%-22s live %d MB, throwaway %.0f MB/s, whole game %d MB, pictures held %d, packets sent %.1f/s, threads %d, scrolls %d, state %s %s",
			what, (r.totalMemory() - r.freeMemory()) / 1_000_000, per, rss(), Frame.held(), packets / 6, Thread.activeCount(), scrolls, Doomscrolly.browser.state(), Doomscrolly.settings.app));
	}

	private void running() {
		c.waitFor(mc -> Doomscrolly.browser.state() == Browser.State.RUNNING && Doomscrolly.browser.page() != null, 20 * 60);
	}

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!"stress".equals(System.getProperty("doomscrolly.test"))) return;
		c = context;
		in = context.getInput();
		String base = System.getProperty("doomscrolly.testPage");
		Doomscrolly.settings.page = base + "index.html?in";
		Doomscrolly.settings.reelsPage = base + "reels.html?reels&in";
		Doomscrolly.settings.app = App.TIKTOK;
		in.resizeWindow(320, 240);
		c.runOnClient(mc -> {
			mc.options.guiScale().set(2);
			mc.options.renderDistance().set(2);
			mc.options.simulationDistance().set(5);
		});
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			in.resizeWindow(1280, 720);
			rest(8000);
			measure("before the phone");
			in.pressKey(InputConstants.KEY_Y);
			c.waitTick();
			running();
			rest(3000);
			measure("phone on");
			for (int round = 1; round <= 6; round++) {
				for (int i = 0; i < 40; i++) {
					in.scroll(i % 20 < 17 ? -1 : 1);
					scrolls++;
					rest(330);
					if (i % 8 == 3) in.pressKey(InputConstants.KEY_H);
					if (i % 13 == 5) { in.pressKey(InputConstants.KEY_N); rest(150); in.pressKey(InputConstants.KEY_N); }
					if (i % 10 == 9) { in.pressKey(InputConstants.KEY_J); c.waitTicks(3); in.pressKey(InputConstants.KEY_ESCAPE); }
				}
				in.pressKey(InputConstants.KEY_Y);
				rest(1200);
				in.pressKey(InputConstants.KEY_Y);
				App next = Doomscrolly.settings.app == App.TIKTOK ? App.REELS : App.TIKTOK;
				c.runOnClient(mc -> Doomscrolly.browser.switchApp(next));
				boolean sharp = round % 2 == 1;
				Doomscrolly.settings.sharp = sharp;
				if (round == 3) {
					say("KILLONE");
					rest(4000);
				}
				running();
				rest(2500);
				measure("after round " + round);
			}
			// a wheel gone wild, and a mouse that never stops
			for (int i = 0; i < 400; i++) in.scroll(-1);
			rest(1500);
			in.pressKey(InputConstants.KEY_Y);
			rest(3000);
			measure("hidden");
			c.runOnClient(mc -> Doomscrolly.browser.stop());
			rest(4000);
			c.takeScreenshot("s-end");
			say("stopped: pictures held " + Frame.held() + ", whole game " + rss() + " MB, state " + Doomscrolly.browser.state());
		}
		say("left the world without a problem");
	}
}
