package phckd.doomscrolly.test;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.TestInput;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import phckd.doomscrolly.Browser;
import phckd.doomscrolly.Phone;
import phckd.doomscrolly.Doomscrolly;

/** Drives the real game with the mock feed. Speaks through STEP lines, which the outside script matches with the sound. */
public class PhoneTest implements FabricClientGameTest {
	private ClientGameTestContext c;
	private TestInput in;

	private void say(String s) { System.out.println("STEP " + System.currentTimeMillis() + " " + s); }

	private void rest(int ms) {
		long end = System.currentTimeMillis() + ms;
		while (System.currentTimeMillis() < end) c.waitTick();
	}

	private void shot(String name) {
		c.takeScreenshot(name);
		Browser.Page p = Doomscrolly.browser.page();
		say(name + " state=" + Doomscrolly.browser.state() + " " + Doomscrolly.browser.error() + " page=" + p + " size=" + Doomscrolly.settings.size + " x=" + Doomscrolly.settings.x + " y=" + Doomscrolly.settings.y);
	}

	private void at(double fx, double fy) { // a part of the phone's glass
		Phone.Rect g = c.computeOnClient(mc -> Doomscrolly.phone.glass());
		in.setCursorPos(g.x() + g.w() * fx, g.y() + g.h() * fy);
		c.waitTick();
	}

	@Override
	public void runTest(ClientGameTestContext context) {
		if (java.util.Set.of("rough", "reels", "stress").contains(System.getProperty("doomscrolly.test", ""))) return;
		c = context;
		in = context.getInput();
		Doomscrolly.settings.page = System.getProperty("doomscrolly.testPage");
		in.resizeWindow(320, 240);
		c.runOnClient(mc -> {
			mc.options.guiScale().set(2);
			mc.options.renderDistance().set(2);
			mc.options.simulationDistance().set(5);
			mc.options.cloudStatus().set(net.minecraft.client.CloudStatus.OFF);
		});
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			in.resizeWindow(1918, 1005);
			rest(1500);
			in.pressKey(InputConstants.KEY_Y);
			c.waitTicks(4);
			shot("01-starting");
			c.waitFor(mc -> Doomscrolly.browser.state() == Browser.State.RUNNING, 20 * 60);
			rest(4000);
			shot("02-first-video");
			int slot = c.computeOnClient(mc -> mc.player.getInventory().getSelectedSlot());
			in.scroll(-1);
			rest(3000);
			shot("03-next");
			in.scroll(-1);
			rest(3000);
			shot("04-next-again");
			in.scroll(1);
			rest(3000);
			shot("05-back");
			say("slot kept: " + (slot == c.computeOnClient(mc -> mc.player.getInventory().getSelectedSlot())));
			in.pressKey(InputConstants.KEY_Y);
			c.waitTick();
			in.scroll(-1);
			rest(300);
			in.pressKey(InputConstants.KEY_Y);
			say("slot moves when hidden: " + (slot != c.computeOnClient(mc -> mc.player.getInventory().getSelectedSlot())));
			in.pressKey(InputConstants.KEY_Y);
			rest(2500);
			shot("06-hidden");
			in.pressKey(InputConstants.KEY_Y);
			rest(2500);
			shot("07-shown-again");

			in.pressKey(InputConstants.KEY_J);
			rest(500);
			at(0.5, 0.5);
			shot("08-panel");
			in.scroll(-1);
			rest(2500);
			shot("09-panel-wheel");
			// swipe up
			at(0.5, 0.7);
			in.holdMouse(1);
			c.waitTick();
			at(0.5, 0.3);
			in.releaseMouse(1);
			rest(2500);
			shot("10-swiped");
			// like
			at(0.89, 0.88);
			in.pressMouse(1);
			rest(800);
			shot("11-liked");
			// tap to pause
			at(0.4, 0.3);
			in.pressMouse(1);
			rest(1500);
			shot("12-paused");
			in.pressMouse(1);
			rest(800);
			// move by the bar
			Phone.Rect b = c.computeOnClient(mc -> Doomscrolly.phone.body());
			in.setCursorPos(b.x() + b.w() / 2.0, b.y() - 12);
			c.waitTick();
			in.holdMouse(1);
			c.waitTick();
			in.setCursorPos(400, 120);
			c.waitTicks(2);
			in.releaseMouse(1);
			rest(300);
			shot("13-moved");
			// resize by the bottom right corner
			b = c.computeOnClient(mc -> Doomscrolly.phone.body());
			in.setCursorPos(b.x() + b.w() - 5, b.y() + b.h() - 5);
			c.waitTick();
			in.holdMouse(1);
			c.waitTick();
			in.setCursorPos(b.x() + b.w() + 120, b.y() + b.h() + 200);
			c.waitTicks(2);
			in.releaseMouse(1);
			rest(300);
			shot("14-resized");
			in.pressKey(InputConstants.KEY_ESCAPE);
			for (int scale : new int[]{3, 4}) {
				c.runOnClient(mc -> { mc.options.guiScale().set(scale); mc.resizeGui(); });
				in.pressKey(InputConstants.KEY_J);
				rest(400);
				shot("15-scale" + scale);
				in.pressKey(InputConstants.KEY_ESCAPE);
			}
			c.runOnClient(mc -> { mc.options.guiScale().set(0); mc.resizeGui(); });
			for (int[] s : new int[][]{{960, 540}, {640, 480}}) {
				in.resizeWindow(s[0], s[1]);
				in.pressKey(InputConstants.KEY_J);
				rest(400);
				shot("16-" + s[0]);
				in.pressKey(InputConstants.KEY_ESCAPE);
			}
			c.waitTicks(5);
		}
		say("done");
	}
}
