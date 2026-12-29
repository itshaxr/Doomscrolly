package phckd.doomscrolly;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.TextureFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;

import java.util.List;

/** The phone on the HUD. Everything here is in real screen pixels, so it's the same at every GUI scale. */
public final class Phone {
	private static final Identifier PICTURE = Doomscrolly.id("picture");
	static final int EDGE = 0xFF23425F, BLACK = 0xFF000000, TEXT = 0xFFFEFEFE, SOFT = 0xFF9FB4C8, RED = 0xFFFF4458;

	public record Rect(int x, int y, int w, int h) {
		boolean has(double px, double py) { return px >= x && py >= y && px < x + w && py < y + h; }
	}

	private Screen texture;
	/** When the hint at the bottom goes away; 0 until the first picture is there. */
	long hintUntil;

	private Icon flash;
	private boolean flashOn;
	private long flashAt;
	private String said;
	private long saidAt;

	/** A big icon on the glass for a moment. */
	void flash(Icon icon, boolean on) {
		flash = icon;
		flashOn = on;
		flashAt = System.currentTimeMillis();
	}

	void say(String words) {
		said = words;
		saidAt = System.currentTimeMillis();
	}

	/** The buttons under the phone while the mouse is free: like, pause, mute. On its bottom when there's no room under it. */
	Rect strip() {
		int s = Minecraft.getInstance().getWindow().getGuiScale(), h = 18 * s;
		Rect b = body();
		int y = b.y + b.h + (Minecraft.getInstance().screen instanceof PhoneScreen && b.y < PhoneScreen.BAR * s ? PhoneScreen.BAR * s : 0);
		if (y + h > Minecraft.getInstance().getWindow().getHeight()) y = b.y + b.h - h;
		return new Rect(b.x, y, b.w, h);
	}

	/** 0 like, 1 pause, 2 mute, or -1. */
	int button(double px, double py) {
		Rect s = strip();
		return s.has(px, py) ? Math.min(2, (int) ((px - s.x) * 3 / s.w)) : -1;
	}

	void press(int button) {
		if (button == 0) Doomscrolly.browser.like();
		else if (button == 1) Doomscrolly.browser.pause();
		else {
			Doomscrolly.settings.muted = !Doomscrolly.settings.muted;
			Doomscrolly.settings.save();
		}
	}

	private void drawStrip(GuiGraphics g, int over) {
		Rect s = strip();
		int gs = Minecraft.getInstance().getWindow().getGuiScale();
		Browser.Page p = Doomscrolly.browser.page();
		boolean liked = p != null && p.liked(), playing = p != null && p.playing(), muted = Doomscrolly.settings.muted;
		for (int i = 0; i < 3; i++) {
			int l = s.x + s.w * i / 3 + (i > 0 ? gs / 2 : 0), r = s.x + s.w * (i + 1) / 3 - (i < 2 ? (gs + 1) / 2 : 0);
			g.fill(l, s.y, r, s.y + s.h, over == i ? 0xFF4585CB : 0xFF101F32);
			Icon icon = i == 0 ? Icon.HEART : i == 1 ? playing ? Icon.PAUSE : Icon.PLAY : muted ? Icon.MUTED : Icon.SOUND;
			icon.draw(g, (l + r) / 2, s.y + s.h / 2, Math.max(1, gs * 3 / 2), i == 0 && liked ? RED : TEXT);
		}
	}

	/** The whole phone, black edge included. */
	public Rect body() {
		Window win = Minecraft.getInstance().getWindow();
		return body(win.getWidth(), win.getHeight());
	}

	static int rim(int h) {
		return Math.max(3, h / 130);
	}

	private Rect body(int ww, int wh) {
		Settings s = Doomscrolly.settings;
		int h = Math.max(60, Math.round(s.size * wh));
		int w = Math.round((h - 2 * rim(h)) * 9 / 16f) + 2 * rim(h);
		if (w > ww) {
			h = h * ww / w;
			w = ww;
		}
		return new Rect(Math.round((ww - w) * s.x), Math.round((wh - h) * s.y), w, h);
	}

	/** The glass: where the picture goes. */
	public Rect glass() {
		Rect b = body();
		int r = rim(b.h);
		return new Rect(b.x + r, b.y + r, b.w - 2 * r, b.h - 2 * r);
	}

	/** Where the page's picture is drawn: all of it, as big as fits. */
	private static Rect fit(Rect g, float w, float h) {
		float k = Math.min(g.w / w, g.h / h);
		// a sliver of black isn't worth it: up to 3% off, fill the glass
		if (g.w - w * k < g.w * 0.03f && g.h - h * k < g.h * 0.03f) return g;
		int pw = Math.round(w * k), ph = Math.round(h * k);
		return new Rect(g.x + (g.w - pw) / 2, g.y + (g.h - ph) / 2, pw, ph);
	}

	boolean over(double mouseX, double mouseY, Minecraft mc) {
		Window win = mc.getWindow();
		double x = mouseX * win.getWidth() / win.getScreenWidth(), y = mouseY * win.getHeight() / win.getScreenHeight();
		return body().has(x, y) || strip().has(x, y);
	}

	/** Turns a spot on the screen into a spot on the page, or null if it isn't on the picture. */
	float[] toPage(double px, double py, boolean clamp) {
		Browser.Page p = Doomscrolly.browser.page();
		if (p == null || p.w() < 1 || p.h() < 1) return null;
		Rect r = fit(glass(), p.w(), p.h());
		if (!r.has(px, py) && !clamp) return null;
		double u = Math.clamp((px - r.x) / r.w, 0, 1), v = Math.clamp((py - r.y) / r.h, 0, 1);
		return new float[]{(float) (p.x() + u * p.w()), (float) (p.y() + v * p.h())};
	}

	void draw(GuiGraphics g) {
		Minecraft mc = Minecraft.getInstance();
		Browser b = Doomscrolly.browser;
		takePicture(b);
		float scale = 1f / mc.getWindow().getGuiScale();
		int see = Math.round(Doomscrolly.settings.opacity * 255) << 24;
		Rect o = body(), in = glass();
		Browser.Page p = b.page();
		g.pose().pushMatrix();
		try {
			g.pose().scale(scale, scale);
			g.fill(o.x, o.y, o.x + o.w, o.y + o.h, see | (EDGE & 0xFFFFFF));
			g.fill(o.x + 1, o.y + 1, o.x + o.w - 1, o.y + o.h - 1, see);
			if (b.state() == Browser.State.RUNNING && texture != null && texture.filled && p != null && p.vw() > 0) {
				Rect r = fit(in, p.w(), p.h());
				float kx = texture.usedW / p.vw(), ky = texture.usedH / p.vh();
				float u0 = p.x() * kx, u1 = (p.x() + p.w()) * kx, v0 = p.y() * ky, v1 = (p.y() + p.h()) * ky;
				int color = see | 0xFFFFFF;
				// whole texture pixels are too rough for the crop, so ask for a bigger grid
				int grid = 1 << 14;
				g.blit(RenderPipelines.GUI_TEXTURED, PICTURE, r.x, r.y, u0 * grid, v0 * grid, r.w, r.h,
					Math.round((u1 - u0) * grid), Math.round((v1 - v0) * grid), grid, grid, color);
				if (hintUntil == 0) hintUntil = System.currentTimeMillis() + 9000;
			}
			long since = System.currentTimeMillis() - flashAt;
			if (flash != null && since < 700) {
				int fade = (int) (255 * Math.min(1, (700 - since) / 250f)), cx = in.x + in.w / 2, cy = in.y + in.h / 2, block = Math.max(1, in.w / 30);
				flash.draw(g, cx + block / 2 + 1, cy + block / 2 + 1, block, fade * 2 / 3 << 24);
				flash.draw(g, cx, cy, block, fade << 24 | (flash != Icon.HEART || !flashOn ? 0xFEFEFE : RED & 0xFFFFFF));
			}
			if (mc.screen instanceof PhoneScreen || Doomscrolly.chat(mc.screen)) drawStrip(g, button(Doomscrolly.mouseX(mc), Doomscrolly.mouseY(mc)));
		} finally {
			g.pose().popMatrix();
		}
		String[] words = words(b, p);
		if (words != null) message(g, mc.font, in, scale, words);
		else if (said != null && System.currentTimeMillis() - saidAt < 2500) hint(g, mc.font, in, scale, said);
		else if (System.currentTimeMillis() < hintUntil && !(mc.screen instanceof PhoneScreen)) hint(g, mc.font, in, scale, help());
	}

	private String[] words(Browser b, Browser.Page p) {
		String use = Doomscrolly.USE.getTranslatedKeyMessage().getString(), app = Doomscrolly.settings.app.title;
		return switch (b.state()) {
			case STARTING, OFF -> new String[]{"Starting " + app, "This takes a few seconds."};
			case WINDOW -> new String[]{Doomscrolly.settings.app == App.REELS ? "Sign in to Instagram" : "Sign in to TikTok", "Use the browser window that opened. You come back here by yourself when you're in."};
			case ERROR -> new String[]{app + " didn't start", b.error() + " Press " + use + "."};
			case RUNNING -> texture == null || !texture.filled || p == null ? new String[]{"Loading " + app, ""} : null;
		};
	}

	private void message(GuiGraphics g, Font font, Rect in, float scale, String[] words) {
		int x = Math.round(in.x * scale), y = Math.round(in.y * scale), w = Math.round(in.w * scale), h = Math.round(in.h * scale);
		int room = Math.max(40, w - 12);
		List<FormattedCharSequence> top = font.split(Component.literal(words[0]), room), rest = font.split(Component.literal(words[1]), room);
		int ty = y + (h - (top.size() + rest.size()) * 10 - 4) / 2;
		g.enableScissor(x, y, x + w, y + h);
		for (FormattedCharSequence l : top) {
			g.drawCenteredString(font, l, x + w / 2, ty, TEXT);
			ty += 10;
		}
		ty += 4;
		for (FormattedCharSequence l : rest) {
			g.drawCenteredString(font, l, x + w / 2, ty, SOFT);
			ty += 10;
		}
		g.disableScissor();
	}

	private static String help() {
		String wheel = Doomscrolly.settings.wheelAlways ? "Wheel" : Doomscrolly.HOLD.getTranslatedKeyMessage().getString() + " + wheel";
		return wheel + ": next video. " + Doomscrolly.LIKE.getTranslatedKeyMessage().getString() + ": like. "
			+ Doomscrolly.PAUSE.getTranslatedKeyMessage().getString() + ": pause. " + Doomscrolly.USE.getTranslatedKeyMessage().getString() + ": move, settings";
	}

	private void hint(GuiGraphics g, Font font, Rect in, float scale, String words) {
		Component c = Component.literal(words);
		int x = Math.round(in.x * scale), y = Math.round(in.y * scale), w = Math.round(in.w * scale);
		List<FormattedCharSequence> lines = font.split(c, Math.max(40, w - 8));
		g.fill(x, y, x + w, y + lines.size() * 10 + 5, 0xD0101F32);
		int ty = y + 3;
		for (FormattedCharSequence l : lines) {
			g.drawCenteredString(font, l, x + w / 2, ty, TEXT);
			ty += 10;
		}
	}

	private void takePicture(Browser b) {
		if (b.state() != Browser.State.RUNNING && texture != null) texture.filled = false;
		Frame f = b.takeFrame();
		if (f == null) return;
		try {
			if (texture == null || texture.w != f.w || texture.h != f.h) {
				texture = new Screen(f.w, f.h);
				Minecraft.getInstance().getTextureManager().register(PICTURE, texture); // closes the old one
			}
			RenderSystem.getDevice().createCommandEncoder().writeToTexture(texture.getTexture(), f.pixels, NativeImage.Format.RGBA, 0, 0, 0, 0, f.w, f.h);
			texture.usedW = f.usedW;
			texture.usedH = f.usedH;
			texture.filled = true;
		} finally {
			f.free();
		}
	}

	private static final class Screen extends AbstractTexture {
		final int w, h;
		boolean filled;
		float usedW = 1, usedH = 1;

		Screen(int w, int h) {
			this.w = w;
			this.h = h;
			texture = RenderSystem.getDevice().createTexture("Doomscrolly picture", GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING, TextureFormat.RGBA8, w, h, 1, 1);
			textureView = RenderSystem.getDevice().createTextureView(texture);
			sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
		}
	}
}
