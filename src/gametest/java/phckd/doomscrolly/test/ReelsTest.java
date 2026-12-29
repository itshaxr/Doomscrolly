package phckd.doomscrolly.test;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.TestInput;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import phckd.doomscrolly.App;
import phckd.doomscrolly.Browser;
import phckd.doomscrolly.Phone;
import phckd.doomscrolly.Doomscrolly;

/** Switching between the two apps, and Reels with its buttons on the video. */
public class ReelsTest implements FabricClientGameTest {
	private ClientGameTestContext c;
	private TestInput in;

	private void say(String s) { System.out.println("STEP " + System.currentTimeMillis() + " " + s); }

	private void rest(int ms) {
		long end = System.currentTimeMillis() + ms;
		while (System.currentTimeMillis() < end) c.waitTick();
	}

	private void shot(String name) {
		c.takeScreenshot(name);
		say(name + " " + Doomscrolly.settings.app + " state=" + Doomscrolly.browser.state() + " " + Doomscrolly.browser.page());
	}

	private void at(double fx, double fy) {
		Phone.Rect g = c.computeOnClient(mc -> Doomscrolly.phone.glass());
		in.setCursorPos(g.x() + g.w() * fx, g.y() + g.h() * fy);
		c.waitTick();
	}

	/** Clicks a tab in the panel: the panel is left of the phone, 6 away and 132 wide, in the middle of its height. */
	private void tab(boolean reels) {
		int[] p = c.computeOnClient(mc -> {
			Phone.Rect b = Doomscrolly.phone.body();
			int s = mc.getWindow().getGuiScale(), l = Math.round((float) b.x() / s) - 6 - 132, items = 18 + 18 + 11 * 16 + 6 + 3;
			int top = Math.clamp((Math.round((float) b.y() / s) + Math.round((float) (b.y() + b.h()) / s) - items) / 2, 0, Math.max(0, mc.getWindow().getGuiScaledHeight() - items - 12));
			return new int[]{(l + (reels ? 95 : 35)) * s, (top + 25) * s};
		});
		in.setCursorPos(p[0], p[1]);
		c.waitTick();
		in.pressMouse(1);
	}

	/** H, N and the wheel's click, while playing. */
	private void likes(String n) {
		in.pressKey(InputConstants.KEY_H);
		rest(550);
		shot(n + "1-like-key");
		in.pressKey(InputConstants.KEY_N);
		rest(250);
		shot(n + "2-pause-key");
		in.pressKey(InputConstants.KEY_N);
		rest(900);
		in.pressKey(InputConstants.KEY_H);
		rest(900);
		shot(n + "3-unliked-playing");
		in.pressMouse(2);
		rest(700);
		shot(n + "4-wheel-click");
		in.pressMouse(2);
		rest(900);
		in.pressMouse(2);
		c.waitTick();
		in.pressMouse(2);
		rest(900);
		shot(n + "5-wheel-twice");
	}

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!"reels".equals(System.getProperty("doomscrolly.test"))) return;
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
			in.resizeWindow(1918, 1005);
			in.pressKey(InputConstants.KEY_Y);
			c.waitTick();
			c.waitFor(mc -> Doomscrolly.browser.state() == Browser.State.RUNNING, 20 * 60);
			rest(3000);
			likes("t");
			in.pressKey(InputConstants.KEY_J);
			rest(400);
			shot("e1-tiktok");
			tab(true);
			c.waitTicks(3);
			shot("e2-switching");
			rest(3500);
			shot("e3-reels");
			at(0.5, 0.5);
			in.scroll(-1);
			rest(2500);
			shot("e4-reels-next");
			in.pressKey(InputConstants.KEY_ESCAPE);
			likes("r");
			in.pressKey(InputConstants.KEY_J);
			rest(400);
			in.scroll(-1);
			rest(2500);
			at(0.4, 0.4); // double tap
			in.pressMouse(1);
			c.waitTick();
			in.pressMouse(1);
			rest(500);
			shot("e4b-double-tapped");
			Phone.Rect b = c.computeOnClient(mc -> Doomscrolly.phone.body());
			in.setCursorPos(b.x() + b.w() * 0.5, b.y() + b.h() + 8); // the pause button under the phone
			c.waitTick();
			in.pressMouse(1);
			rest(400);
			shot("e4c-pause-button");
			in.pressMouse(1);
			rest(800);
			at(0.93, 0.79); // like
			in.pressMouse(1);
			rest(800);
			shot("e5-reels-liked");
			at(0.93, 0.3); // the empty part over the buttons has to be video
			in.pressMouse(1);
			rest(1200);
			shot("e6-reels-paused");
			in.pressMouse(1);
			rest(400);
			Doomscrolly.settings.sharp = true;
			rest(2500);
			shot("e7-reels-sharp");
			tab(false);
			rest(3500);
			shot("e8-back-to-tiktok");
			tab(true);
			c.waitTick();
			tab(false);
			c.waitTick();
			tab(true);
			rest(5000);
			shot("e9-quick-switching");
			in.pressKey(InputConstants.KEY_ESCAPE);
			for (int i = 0; i < 64; i++) { // a long session: the page starts fresh while it's hidden
				in.scroll(i % 16 < 15 ? -1 : 1);
				rest(300);
			}
			in.pressKey(InputConstants.KEY_Y);
			rest(2500);
			shot("e11-hidden-fresh");
			in.pressKey(InputConstants.KEY_Y);
			rest(2500);
			shot("e12-shown-again");
			c.runOnClient(mc -> { mc.options.guiScale().set(0); mc.resizeGui(); });
			in.resizeWindow(640, 480);
			in.pressKey(InputConstants.KEY_J);
			rest(400);
			shot("e10-small");
			in.pressKey(InputConstants.KEY_ESCAPE);
		}
	}
}
