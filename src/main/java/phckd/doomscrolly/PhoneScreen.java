package phckd.doomscrolly;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleSupplier;
import java.util.function.Supplier;

/** The mouse on the phone: tap and swipe the video, drag the bar to move it, a corner to resize it, and the settings beside it. */
public class PhoneScreen extends Screen {
	private static final int PANEL = 0xFF101F32, LINE = 0xFF1D3650, WELL = 0xFF0A1624, TEAL = 0xFF35C9B4, BLUE = 0xFF2F6FB5, LIGHT = 0xFF4585CB, GREEN = 0xFF3FA65A;
	static final int BAR = 14;
	private static final int GRIP = 9, WIDE = 132, ROW = 16, TABS = 18;

	private enum Drag { NONE, MOVE, SIZE, TOUCH, SLIDER }

	private record Item(int y, String label, Supplier<String> value, Runnable press, DoubleSupplier at, DoubleConsumer slide, BooleanSupplier on, String hint) {}

	private final List<Item> items = new ArrayList<>();
	private Drag drag = Drag.NONE;
	private Item sliding;
	private double grabX, grabY, startX, startY;
	private boolean fromLeft, fromTop;
	private final Touch touch = new Touch();
	private int panelX, panelY, panelH;

	public PhoneScreen() {
		super(Component.literal("Doomscrolly"));
	}

	private static Settings set() { return Doomscrolly.settings; }
	private static Browser web() { return Doomscrolly.browser; }

	@Override
	protected void init() {
		items.clear();
		int y = TABS + ROW + 2;
		y = slider(y, "Volume", () -> set().volume, v -> { set().volume = (float) v; set().muted = false; }, "How loud the videos are. The game's own sounds stay as they are.");
		y = slider(y, "Size", () -> (set().size - Settings.MIN_SIZE) / (Settings.MAX_SIZE - Settings.MIN_SIZE),
			v -> resize((float) (Settings.MIN_SIZE + v * (Settings.MAX_SIZE - Settings.MIN_SIZE))), "You can also drag a corner, or use Ctrl + wheel.");
		y = slider(y, "Opacity", () -> (set().opacity - 0.2) / 0.8, v -> set().opacity = (float) (0.2 + v * 0.8), "Lower lets the game show through.");
		y += 3;
		y = button(y, "Sound", () -> set().muted ? "Off" : "On", () -> set().muted = !set().muted, () -> !set().muted, "Mute or unmute the videos.");
		y = button(y, "Wheel", () -> set().wheelAlways ? "Always" : Doomscrolly.HOLD.isUnbound() ? "Off" : "Hold " + Doomscrolly.HOLD.getTranslatedKeyMessage().getString(),
			() -> set().wheelAlways = !set().wheelAlways, null, "Always: turn for the next video, click to pause, click twice to like. Your hotbar goes by number keys. Or set a key to hold in Controls.");
		y = button(y, "Picture", () -> set().sharp ? "Sharp" : "Normal", () -> set().sharp = !set().sharp, null, "Sharp looks better on a big phone and uses more of your computer.");
		y = button(y, "Browser", this::browserName, this::nextBrowser, null, "The browser that plays the videos. Each one keeps its own sign-ins.");
		y += 3;
		y = button(y, null, () -> web().state() == Browser.State.WINDOW ? "I'm signed in" : signedOut() ? "Sign in" : "Open the window", this::signIn, () -> signedOut(),
			"Opens it in a real browser window. Only the site and that browser see your password.");
		y = button(y, null, () -> "Reload", () -> web().reload(), null, "Loads it again, or starts it if it's stopped.");
		y = button(y, null, () -> "Reset place", () -> { Settings d = new Settings(); set().x = d.x; set().y = d.y; set().size = d.size; }, null, "Puts the phone back on the right, at its first size.");
		y = button(y, null, () -> "Done", this::onClose, () -> true, "Back to the game. The phone stays where you put it.");
		panelH = y + 3;
	}

	private int slider(int y, String label, DoubleSupplier at, DoubleConsumer slide, String hint) {
		items.add(new Item(y, label, null, null, at, slide, null, hint));
		return y + ROW;
	}

	private int button(int y, String label, Supplier<String> value, Runnable press, BooleanSupplier on, String hint) {
		items.add(new Item(y, label, value, press, null, null, on, hint));
		return y + ROW;
	}

	private boolean signedOut() {
		Browser.Page p = web().page();
		return p == null || p.guest() || p.popup();
	}

	private void signIn() {
		if (web().state() == Browser.State.WINDOW) web().hideWindow();
		else web().showWindow();
	}

	private String browserName() {
		if (!set().browser.equals("auto")) return set().browser;
		return web().using().isEmpty() ? "Auto" : web().using();
	}

	private void nextBrowser() {
		List<String> all = new ArrayList<>(Browsers.find().keySet());
		if (all.isEmpty()) return;
		String next = all.get((all.indexOf(browserName()) + 1) % all.size());
		if (next.equals(web().using())) return;
		set().browser = next;
		web().restart();
	}

	// ---- places ----

	private double px(double gui) { return gui * minecraft.getWindow().getGuiScale(); }
	private int gui(double px) { return (int) Math.round(px / minecraft.getWindow().getGuiScale()); }

	private int[] body() {
		Phone.Rect b = Doomscrolly.phone.body();
		return new int[]{gui(b.x()), gui(b.y()), gui(b.x() + b.w()), gui(b.y() + b.h())};
	}

	/** The bar to move it by: over the phone, under it, or on its top when there's no room for either. */
	private int barY(int[] b) {
		if (b[1] >= BAR) return b[1] - BAR;
		return b[3] + BAR <= height ? b[3] : b[1];
	}

	private void place(int[] b) {
		int left = b[0] - 6, right = width - b[2] - 6;
		panelX = right >= WIDE ? b[2] + 6 : left >= WIDE ? b[0] - 6 - WIDE : right > left ? width - WIDE : 0;
		panelY = Math.clamp((b[1] + b[3] - panelH) / 2, 0, Math.max(0, height - panelH - 12));
	}

	/** Keeps the middle where it is. */
	private void resize(float size) {
		Phone.Rect b = Doomscrolly.phone.body();
		double cx = b.x() + b.w() / 2.0, cy = b.y() + b.h() / 2.0;
		set().size = Math.clamp(size, Settings.MIN_SIZE, Settings.MAX_SIZE);
		Phone.Rect n = Doomscrolly.phone.body();
		moveTo(cx - n.w() / 2.0, cy - n.h() / 2.0);
	}

	private void moveTo(double left, double top) {
		Phone.Rect b = Doomscrolly.phone.body();
		int fw = minecraft.getWindow().getWidth() - b.w(), fh = minecraft.getWindow().getHeight() - b.h();
		if (fw > 0) set().x = (float) Math.clamp(left / fw, 0, 1);
		if (fh > 0) set().y = (float) Math.clamp(top / fh, 0, 1);
	}

	/** 0 to 3 for the corners, -1 for none. */
	private int corner(double x, double y) {
		int[] b = body();
		for (int i = 0; i < 4; i++) {
			int cx = i % 2 == 0 ? b[0] : b[2] - GRIP, cy = i < 2 ? b[1] : b[3] - GRIP;
			if (x >= cx - 2 && y >= cy - 2 && x < cx + GRIP + 2 && y < cy + GRIP + 2) return i;
		}
		return -1;
	}

	private Item item(double x, double y) {
		if (x < panelX + 5 || x >= panelX + WIDE - 5) return null;
		for (Item i : items) if (y >= panelY + i.y && y < panelY + i.y + ROW - 2) return i;
		return null;
	}

	private int tabX(App a) {
		return panelX + 5 + a.ordinal() * ((WIDE - 10) / 2 + 1);
	}

	/** The app whose tab is there, or null. */
	private App tab(double x, double y) {
		if (y < panelY + TABS || y >= panelY + TABS + ROW - 2) return null;
		for (App a : App.values()) if (x >= tabX(a) && x < tabX(a) + (WIDE - 10) / 2 - 1) return a;
		return null;
	}

	private boolean onPanel(double x, double y) {
		return x >= panelX && x < panelX + WIDE && y >= panelY && y < panelY + panelH;
	}

	// ---- drawing ----

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float delta) {
		// the game stays in view
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
		Doomscrolly.safely("drawing the panel", () -> draw(g, mx, my));
	}

	private void draw(GuiGraphicsExtractor g, int mx, int my) {
		int[] b = body();
		if (drag != Drag.MOVE && drag != Drag.SIZE && drag != Drag.SLIDER) place(b);
		if (minecraft.gui.hud.isHidden()) Doomscrolly.phone.draw(g);
		int by = barY(b);
		boolean onBar = drag == Drag.MOVE || drag == Drag.NONE && !onPanel(mx, my) && mx >= b[0] && mx < b[2] && my >= by && my < by + BAR;
		g.fill(b[0], by, b[2], by + BAR, onBar ? BLUE : PANEL);
		g.fill(b[0], by, b[2], by + 1, TEAL);
		String name = b[2] - b[0] > 74 ? "Drag to move" : "Move";
		g.centeredText(font, name, (b[0] + b[2]) / 2, by + 3, Phone.TEXT);
		int over = drag == Drag.NONE && !onPanel(mx, my) ? corner(mx, my) : -1;
		for (int i = 0; i < 4; i++) {
			int cx = i % 2 == 0 ? b[0] : b[2] - GRIP, cy = i < 2 ? b[1] : b[3] - GRIP;
			int color = over == i || drag == Drag.SIZE ? Phone.TEXT : TEAL;
			// an L in each corner
			g.fill(cx, i < 2 ? cy : cy + GRIP - 2, cx + GRIP, i < 2 ? cy + 2 : cy + GRIP, color);
			g.fill(i % 2 == 0 ? cx : cx + GRIP - 2, cy, i % 2 == 0 ? cx + 2 : cx + GRIP, cy + GRIP, color);
		}
		panel(g, mx, my);
	}

	private void panel(GuiGraphicsExtractor g, int mx, int my) {
		int x = panelX, y = panelY;
		g.fill(x, y, x + WIDE, y + panelH, Phone.EDGE);
		g.fill(x + 1, y + 1, x + WIDE - 1, y + panelH - 1, PANEL);
		g.fill(x, y, x + WIDE, y + 2, TEAL);
		g.text(font, "Doomscrolly", x + 6, y + 6, Phone.TEXT, false);
		for (App a : App.values()) {
			int l = tabX(a), r = l + (WIDE - 10) / 2 - 1, t = y + TABS;
			boolean on = set().app == a, hot = drag == Drag.NONE && tab(mx, my) == a;
			g.fill(l, t, r, t + ROW - 2, hot && !on ? LIGHT : on ? BLUE : WELL);
			if (on) g.fill(l, t + ROW - 3, r, t + ROW - 2, TEAL);
			g.centeredText(font, a.title, (l + r) / 2, t + 3, on || hot ? Phone.TEXT : Phone.SOFT);
		}
		Item over = drag == Drag.SLIDER ? sliding : drag == Drag.NONE ? item(mx, my) : null;
		for (Item i : items) {
			int iy = y + i.y, l = x + 5, r = x + WIDE - 5, bottom = iy + ROW - 2;
			boolean hot = i == over;
			if (i.slide != null) {
				g.text(font, i.label, l + 1, iy + 3, Phone.TEXT, false);
				int sl = l + 46, sr = r, at = (int) Math.round((sr - sl - 4) * Math.clamp(i.at.getAsDouble(), 0, 1));
				g.fill(sl, iy + 4, sr, iy + 10, WELL);
				g.fill(sl, iy + 4, sl + at + 2, iy + 10, TEAL);
				g.fill(sl + at, iy + 1, sl + at + 4, iy + 13, hot ? Phone.TEXT : 0xFFD5E2EE);
			} else if (i.label != null) {
				g.text(font, i.label, l + 1, iy + 3, Phone.TEXT, false);
				boolean on = i.on != null && i.on.getAsBoolean();
				g.fill(l + 46, iy, r, bottom, hot ? LIGHT : on ? GREEN : LINE);
				fitted(g, i.value.get(), l + 46, r, iy + 3);
			} else {
				g.fill(l, iy, r, bottom, hot ? LIGHT : i.on != null && i.on.getAsBoolean() ? BLUE : LINE);
				fitted(g, i.value.get(), l, r, iy + 3);
			}
		}
		if (over != null) {
			var lines = font.split(Component.literal(over.hint), WIDE - 10);
			int h = lines.size() * 10 + 5, hy = y + panelH + 2;
			if (hy + h > height) hy = Math.max(0, y - h - 2);
			g.fill(x, hy, x + WIDE, hy + h, 0xF00A1624);
			for (int i = 0; i < lines.size(); i++) g.text(font, lines.get(i), x + 5, hy + 3 + i * 10, Phone.SOFT, false);
		}
	}

	private void fitted(GuiGraphicsExtractor g, String s, int l, int r, int y) {
		if (font.width(s) > r - l - 4) s = font.plainSubstrByWidth(s, r - l - 10) + "..";
		g.centeredText(font, s, (l + r) / 2, y, Phone.TEXT);
	}

	// ---- mouse ----

	@Override
	public boolean mouseClicked(MouseButtonEvent e, boolean twice) {
		if (e.button() != InputConstants.MOUSE_BUTTON_LEFT) return false;
		double x = e.x(), y = e.y();
		if (onPanel(x, y)) {
			App a = tab(x, y);
			if (a != null) {
				web().switchApp(a);
				return true;
			}
			Item i = item(x, y);
			if (i == null) return true;
			if (i.slide != null) {
				drag = Drag.SLIDER;
				sliding = i;
				slide(x);
			} else {
				i.press.run();
				set().save();
			}
			return true;
		}
		Phone.Rect p = Doomscrolly.phone.body();
		int c = corner(x, y);
		if (c >= 0) {
			drag = Drag.SIZE;
			fromLeft = c % 2 == 0;
			fromTop = c < 2;
			// the opposite corner stays where it is
			startX = fromLeft ? p.x() + p.w() : p.x();
			startY = fromTop ? p.y() + p.h() : p.y();
			grabX = px(x) - (fromLeft ? p.x() : p.x() + p.w());
			grabY = px(y) - (fromTop ? p.y() : p.y() + p.h());
			return true;
		}
		int press = Doomscrolly.phone.button(px(x), px(y));
		if (press >= 0) {
			Doomscrolly.phone.press(press);
			return true;
		}
		int[] b = body();
		int by = barY(b);
		if (x >= b[0] && x < b[2] && y >= by && y < by + BAR) {
			drag = Drag.MOVE;
			grabX = px(x) - p.x();
			grabY = px(y) - p.y();
			return true;
		}
		if (!touch.press(px(x), px(y))) return false;
		drag = Drag.TOUCH;
		return true;
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent e, double dx, double dy) {
		double x = px(e.x()), y = px(e.y());
		switch (drag) {
			case MOVE -> moveTo(x - grabX, y - grabY);
			case SIZE -> {
				double w = Math.abs(x - grabX - startX), h = Math.abs(y - grabY - startY);
				double tall = Math.max(h, w * 16 / 9);
				double most = fromTop ? startY : minecraft.getWindow().getHeight() - startY;
				set().size = (float) Math.clamp(Math.min(tall, most) / minecraft.getWindow().getHeight(), Settings.MIN_SIZE, Settings.MAX_SIZE);
				Phone.Rect n = Doomscrolly.phone.body();
				moveTo(fromLeft ? startX - n.w() : startX, fromTop ? startY - n.h() : startY);
			}
			case SLIDER -> slide(e.x());
			case TOUCH -> touch.move(x, y);
			default -> { return false; }
		}
		return true;
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent e) {
		Drag was = drag;
		drag = Drag.NONE;
		sliding = null;
		if (was == Drag.TOUCH) {
			touch.release(px(e.x()), px(e.y()));
		} else if (was != Drag.NONE) {
			set().save();
		}
		return was != Drag.NONE;
	}

	private void slide(double x) {
		int sl = panelX + 51, sr = panelX + WIDE - 5;
		sliding.slide.accept(Math.clamp((x - sl - 2) / (sr - sl - 4), 0, 1));
	}

	@Override
	public boolean mouseScrolled(double x, double y, double dx, double dy) {
		if (minecraft.hasControlDown()) {
			resize(set().size + (float) Math.signum(dy) * 0.03f);
			set().save();
			return true;
		}
		float[] at = Doomscrolly.phone.toPage(px(x), px(y), false);
		if (at != null && web().page() != null) web().wheel(at[0], at[1], dy);
		else Doomscrolly.swipe(dy);
		return true;
	}

	// ---- keys ----

	/** The game only sends typed letters to a screen that asks for them. */
	@Override
	public void tick() {
		minecraft.textInputManager().onTextInputFocusChange(this, typing());
	}

	/** Keeps the game's own shortcuts (Friends, on O) out of what's being typed. */
	@Override
	public boolean isInputCaptured() {
		return typing();
	}

	private boolean typing() {
		Browser.Page p = web().page();
		return web().state() == Browser.State.RUNNING && p != null && p.typing();
	}

	@Override
	public boolean charTyped(CharacterEvent e) {
		if (!typing()) return false;
		web().type(e.codepointAsString());
		return true;
	}

	@Override
	public boolean keyPressed(KeyEvent e) {
		if (e.isEscape()) {
			onClose();
			return true;
		}
		int k = e.key();
		if (typing()) {
			if (e.hasControlDown() && k == InputConstants.KEY_V) web().type(Minecraft.getInstance().keyboardHandler.getClipboard());
			else if (e.hasControlDown() && k == InputConstants.KEY_A) web().pressKey("a", 65, 2, null);
			else switch (k) {
				case InputConstants.KEY_BACKSPACE -> web().pressKey("Backspace", 8, 0, null);
				case InputConstants.KEY_DELETE -> web().pressKey("Delete", 46, 0, null);
				case InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER -> web().pressKey("Enter", 13, 0, "\r");
				case InputConstants.KEY_TAB -> web().pressKey("Tab", 9, e.hasShiftDown() ? 8 : 0, null);
				case InputConstants.KEY_LEFT -> web().pressKey("ArrowLeft", 37, 0, null);
				case InputConstants.KEY_RIGHT -> web().pressKey("ArrowRight", 39, 0, null);
				case InputConstants.KEY_HOME -> web().pressKey("Home", 36, 0, null);
				case InputConstants.KEY_END -> web().pressKey("End", 35, 0, null);
				default -> {}
			}
			return true;
		}
		if (Doomscrolly.USE.matches(e)) {
			onClose();
		} else if (Doomscrolly.TOGGLE.matches(e)) {
			Doomscrolly.show(false);
			onClose();
		} else if (e.isDown()) {
			web().step(1);
		} else if (e.isUp()) {
			web().step(-1);
		} else if (Doomscrolly.LIKE.matches(e)) {
			web().like();
		} else if (k == InputConstants.KEY_SPACE || Doomscrolly.PAUSE.matches(e)) {
			web().pause();
		} else {
			return false;
		}
		return true;
	}

	@Override
	public void removed() {
		set().save();
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public boolean isInGameUi() {
		return true;
	}
}
