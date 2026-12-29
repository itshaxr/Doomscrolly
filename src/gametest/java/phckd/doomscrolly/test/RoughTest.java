package phckd.doomscrolly.test;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.TestInput;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.ChatScreen;
import phckd.doomscrolly.Browser;
import phckd.doomscrolly.Phone;
import phckd.doomscrolly.Doomscrolly;

/** Things going wrong, and signing in. */
public class RoughTest implements FabricClientGameTest {
	private ClientGameTestContext c;
	private TestInput in;

	private void say(String s) { System.out.println("STEP " + System.currentTimeMillis() + " " + s); }

	private void rest(int ms) {
		long end = System.currentTimeMillis() + ms;
		while (System.currentTimeMillis() < end) c.waitTick();
	}

	private void shot(String name) {
		c.takeScreenshot(name);
		say(name + " state=" + Doomscrolly.browser.state() + " " + Doomscrolly.browser.error() + " pictures=" + Doomscrolly.browser.pictures() + " page=" + Doomscrolly.browser.page());
	}

	private void page(double x, double y) { // a spot of the page, when all of it shows
		Phone.Rect g = c.computeOnClient(mc -> Doomscrolly.phone.glass());
		Browser.Page p = Doomscrolly.browser.page();
		in.setCursorPos(g.x() + (x - p.x()) / p.w() * g.w(), g.y() + (y - p.y()) / p.h() * g.h());
		c.waitTick();
	}

	private void popupAndWheel() {
		page(200, 288); // Continue with X
		in.pressMouse(1);
		rest(2500);
		shot("p1-real-window");
		c.runOnClient(mc -> Doomscrolly.browser.hideWindow());
		Doomscrolly.settings.page = System.getProperty("doomscrolly.testPage").replace("#pop", "");
		c.runOnClient(mc -> Doomscrolly.browser.reload());
		in.pressKey(InputConstants.KEY_ESCAPE);
		rest(4000);
		shot("p2-back");
		int slot = c.computeOnClient(mc -> mc.player.getInventory().getSelectedSlot());
		Doomscrolly.settings.wheelAlways = true;
		for (int i = 0; i < 3; i++) {
			in.scroll(-1);
			rest(1200);
		}
		shot("p3-three-down");
		say("slot kept: " + (slot == c.computeOnClient(mc -> mc.player.getInventory().getSelectedSlot())));
	}

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!"rough".equals(System.getProperty("doomscrolly.test"))) return;
		c = context;
		in = context.getInput();
		String base = System.getProperty("doomscrolly.testPage").replace("#pop", "");
		Doomscrolly.settings.page = base + "?dialog&nokeys";
		in.resizeWindow(320, 240);
		c.runOnClient(mc -> {
			mc.options.guiScale().set(2);
			mc.options.renderDistance().set(2);
			mc.options.simulationDistance().set(5);
		});
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			in.resizeWindow(1280, 720);
			in.pressKey(InputConstants.KEY_Y);
			c.waitTick();
			c.setScreen(() -> new ChatScreen("hello", false));
			c.waitFor(mc -> Doomscrolly.browser.state() == Browser.State.RUNNING, 20 * 60);
			rest(3000);
			if (System.getProperty("doomscrolly.testPage").endsWith("8099/#pop")) {
				popupAndWheel();
				return;
			}
			shot("r1-popup");
			page(130, 245); // the name box, tapped from chat
			in.pressMouse(1);
			rest(1200);
			say("screen after tapping a text box from chat: " + c.computeOnClient(mc -> mc.gui.screen().getClass().getSimpleName()));
			in.typeChars("jack k");
			in.pressKey(InputConstants.KEY_BACKSPACE);
			rest(900);
			shot("r2-typed");
			say("letters are asked for: " + c.computeOnClient(mc -> org.lwjgl.sdl.SDLKeyboard.SDL_TextInputActive(mc.getWindow().handle())));
			page(100, 288); // Skip
			in.pressMouse(1);
			rest(1500);
			shot("r3-skipped");
			say("and not after: " + c.computeOnClient(mc -> org.lwjgl.sdl.SDLKeyboard.SDL_TextInputActive(mc.getWindow().handle())));
			Doomscrolly.settings.sharp = true;
			in.scroll(-1);
			rest(3000);
			shot("r4-no-keys-page-sharp");
			int n = Doomscrolly.browser.pictures();
			rest(4000);
			say("pictures a second: " + (Doomscrolly.browser.pictures() - n) / 4.0);
			in.pressKey(InputConstants.KEY_ESCAPE);
			c.setScreen(() -> new ChatScreen("", false));
			page(270, 400);
			in.scroll(-1);
			rest(2500);
			shot("r5-chat-wheel");
			page(484, 718); // like, from chat
			in.pressMouse(1);
			rest(600);
			page(200, 300); // pause, from chat
			in.pressMouse(1);
			rest(900);
			shot("r5b-chat-liked-and-paused");
			in.pressMouse(1);
			page(270, 600);
			in.holdMouse(1);
			c.waitTick();
			page(270, 300);
			in.releaseMouse(1);
			rest(2500);
			shot("r5c-chat-swiped");
			c.setScreen(() -> null);

			c.runOnClient(mc -> Doomscrolly.browser.showWindow());
			rest(2500);
			shot("r6-signing-in");
			c.waitFor(mc -> Doomscrolly.browser.state() == Browser.State.RUNNING, 20 * 30);
			rest(3500);
			shot("r7-signed-in");

			say("KILLBROWSER");
			rest(3000);
			c.waitFor(mc -> Doomscrolly.browser.state() == Browser.State.RUNNING, 20 * 60);
			rest(3000);
			shot("r8-after-browser-crash");
			c.runOnClient(mc -> Doomscrolly.settings.wheelAlways = true);
			in.scroll(-1);
			rest(2500);
			shot("r9-always");
			say("KILLGAME");
			rest(20000);
		}
	}
}
