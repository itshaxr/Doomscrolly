package phckd.doomscrolly;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.Identifier;
import org.lwjgl.sdl.SDLVideo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class Doomscrolly implements ClientModInitializer {
	public static final Logger LOG = LoggerFactory.getLogger("Doomscrolly");

	public static Settings settings;
	public static Browser browser;
	public static Phone phone;

	private static final KeyMapping.Category KEYS = KeyMapping.Category.register(id("main"));
	public static final KeyMapping TOGGLE = key("show", InputConstants.KEY_Y);
	public static final KeyMapping USE = key("use", InputConstants.KEY_J);
	public static final KeyMapping HOLD = key("holdwheel", InputConstants.UNKNOWN.getValue());
	private static final KeyMapping SWITCH = key("switch", InputConstants.UNKNOWN.getValue());
	private static final KeyMapping NEXT = key("next", InputConstants.UNKNOWN.getValue());
	private static final KeyMapping PREV = key("prev", InputConstants.UNKNOWN.getValue());
	public static final KeyMapping LIKE = key("like", InputConstants.KEY_H);
	public static final KeyMapping PAUSE = key("playpause", InputConstants.KEY_N);
	private static final KeyMapping MUTE = key("mute", InputConstants.UNKNOWN.getValue());

	private static boolean shown;
	private static long hiddenSince;
	private static long refocusUntil;
	private static int refocused;
	private static double turned;
	/** Tapping the phone while chat is open. */
	private static final Touch CHAT = new Touch();
	private static long chatTap;
	/** When the wheel was clicked, while it could still become a double click. */
	private static long wheelClick;
	private static boolean wheelDown;

	static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath("doomscrolly", path);
	}

	private static KeyMapping key(String name, int code) {
		return new KeyMapping("key.doomscrolly." + name, code, KEYS);
	}

	@Override
	public void onInitializeClient() {
		OldName.bringOver();
		settings = Settings.load();
		browser = new Browser(settings);
		phone = new Phone();
		for (KeyMapping k : new KeyMapping[]{TOGGLE, USE, HOLD, SWITCH, LIKE, PAUSE, NEXT, PREV, MUTE}) KeyMappingHelper.registerKeyMapping(k);
		HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, id("phone"), (g, delta) -> {
			if (shown) safely("drawing", () -> phone.draw(g));
		});
		ClientTickEvents.END_CLIENT_TICK.register(mc -> safely("ticking", () -> tick(mc)));
		ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> browser.shutdown());
		Runtime.getRuntime().addShutdownHook(new Thread(browser::shutdown, "Doomscrolly end"));
	}

	private static int problems;

	/** A problem in here is noted and skipped. It must never take the game down with it; after a few the phone turns off. */
	static void safely(String what, Runnable job) {
		try {
			job.run();
		} catch (Exception | LinkageError e) {
			if (++problems <= 5) LOG.error("Problem while {}", what, e);
			if (problems == 5) {
				LOG.error("Too many problems: the phone is off until it's turned on again");
				shown = false;
				browser.stop();
			}
		}
	}

	public static boolean shown() {
		return shown;
	}

	public static void show(boolean on) {
		shown = on;
		if (on) {
			problems = 0;
			refocused = 0;
			phone.hintUntil = 0;
			if (browser.state() == Browser.State.OFF || browser.state() == Browser.State.ERROR) {
				refocusUntil = System.currentTimeMillis() + 15_000;
				browser.start();
			}
		} else if (browser.state() == Browser.State.WINDOW) {
			browser.hideWindow();
		}
	}

	private static void tick(Minecraft mc) {
		while (TOGGLE.consumeClick()) show(!shown);
		while (USE.consumeClick()) {
			if (!shown) show(true);
			mc.gui.setScreen(new PhoneScreen());
		}
		while (SWITCH.consumeClick()) {
			if (!shown) show(true);
			browser.switchApp(settings.app.other());
		}
		while (NEXT.consumeClick()) if (shown) browser.step(1);
		while (PREV.consumeClick()) if (shown) browser.step(-1);
		while (PAUSE.consumeClick()) if (shown) browser.pause();
		while (LIKE.consumeClick()) if (shown) browser.like();
		if (wheelClick != 0 && System.currentTimeMillis() - wheelClick > 280) { // no second click came
			wheelClick = 0;
			browser.pause();
		}
		while (MUTE.consumeClick()) {
			settings.muted = !settings.muted;
			settings.save();
		}
		if (CHAT.on()) CHAT.move(mouseX(mc), mouseY(mc));
		// a text box was tapped from chat: go to the phone's own screen, so the typing lands in the page and not in chat
		Browser.Page p = browser.page();
		if (chat(mc.gui.screen()) && p != null && p.typing() && System.currentTimeMillis() - chatTap < 1500) {
			chatTap = 0;
			mc.gui.setScreen(new PhoneScreen());
		}
		boolean on = shown && mc.level != null;
		browser.setVisible(on);
		long now = System.currentTimeMillis();
		if (on) hiddenSince = 0;
		else if (hiddenSince == 0) hiddenSince = now;
		else if (now - hiddenSince > 10 * 60_000 && browser.state() == Browser.State.RUNNING) browser.stop(); // no need to keep it in memory
		if (on && browser.state() == Browser.State.OFF) browser.start();
		// a starting browser takes the keyboard for a moment, even off the screen: take it back
		if (browser.state() == Browser.State.STARTING && now < refocusUntil && !mc.isWindowActive() && refocused++ < 20) focus(mc);
	}

	/** Gives the keyboard and mouse back to the game. */
	static void focusGame() {
		Minecraft mc = Minecraft.getInstance();
		mc.execute(() -> focus(mc));
	}

	/** Out of the way of the sign-in window. A browser can't put itself over a game by itself. */
	static void stepAside() {
		Minecraft mc = Minecraft.getInstance();
		mc.execute(() -> SDLVideo.SDL_MinimizeWindow(mc.getWindow().handle()));
	}

	private static void focus(Minecraft mc) {
		long w = mc.getWindow().handle();
		if (mc.getWindow().isIconified()) SDLVideo.SDL_RestoreWindow(w);
		if (!mc.getWindow().isFocused()) SDLVideo.SDL_RaiseWindow(w);
	}

	/** The wheel while playing or in chat. True if the phone took it. */
	public static boolean wheel(Minecraft mc, double amount) {
		boolean[] took = {false};
		safely("scrolling", () -> took[0] = turned(mc, amount));
		return took[0];
	}

	private static boolean turned(Minecraft mc, double amount) {
		if (!shown || amount == 0 || mc.level == null || mc.gui.overlay() != null) return false;
		if (mc.gui.screen() == null) {
			if (mc.gui.hud.isHidden() || !(settings.wheelAlways || HOLD.isDown())) return false;
		} else if (!chat(mc.gui.screen()) || !phone.over(mc.mouseHandler.xpos(), mc.mouseHandler.ypos(), mc)) {
			return false;
		}
		swipe(amount);
		return true;
	}

	/** Chat, or another mod's chat: the mouse is free and the phone is in plain view. */
	static boolean chat(Screen s) {
		return s instanceof ChatScreen || s != null && s.getClass().getSimpleName().contains("Chat");
	}

	static double mouseX(Minecraft mc) { return mc.mouseHandler.xpos() * mc.getWindow().getWidth() / mc.getWindow().getScreenWidth(); }
	static double mouseY(Minecraft mc) { return mc.mouseHandler.ypos() * mc.getWindow().getHeight() / mc.getWindow().getScreenHeight(); }

	/** The wheel's own click, wherever the wheel moves the videos: once to pause, twice to like. */
	private static boolean wheelClick(Minecraft mc, boolean down) {
		if (!down) {
			boolean ours = wheelDown;
			wheelDown = false;
			return ours;
		}
		if (!shown || mc.level == null || mc.gui.overlay() != null || mc.gui.screen() != null || mc.gui.hud.isHidden() || !(settings.wheelAlways || HOLD.isDown())) return false;
		wheelDown = true;
		if (wheelClick != 0) {
			wheelClick = 0;
			browser.like();
		} else {
			wheelClick = System.currentTimeMillis();
		}
		return true;
	}

	/** A click on the phone while chat is open, or the wheel's. True if the phone took it. */
	public static boolean click(Minecraft mc, int button, boolean down) {
		boolean[] took = {false};
		safely("clicking", () -> took[0] = clicked(mc, button, down));
		return took[0];
	}

	private static boolean clicked(Minecraft mc, int button, boolean down) {
		if (button == InputConstants.MOUSE_BUTTON_MIDDLE) return wheelClick(mc, down);
		if (button != InputConstants.MOUSE_BUTTON_LEFT || mc.gui.overlay() != null) return false;
		if (!down) {
			if (!CHAT.on()) return false;
			CHAT.release(mouseX(mc), mouseY(mc));
			chatTap = System.currentTimeMillis();
			return true;
		}
		if (!shown || mc.level == null || mc.gui.hud.isHidden() || !chat(mc.gui.screen()) || !phone.over(mc.mouseHandler.xpos(), mc.mouseHandler.ypos(), mc)) return false;
		int b = phone.button(mouseX(mc), mouseY(mc));
		if (b >= 0) phone.press(b);
		else CHAT.press(mouseX(mc), mouseY(mc));
		return true;
	}

	/** Wheels that send small pieces (trackpads, smooth wheels) are added up to whole turns. */
	static void swipe(double amount) {
		if (Math.signum(amount) != Math.signum(turned)) turned = 0;
		turned += amount;
		if (Math.abs(turned) < 0.99) return;
		browser.step(turned < 0 ? 1 : -1);
		turned = 0;
	}
}
