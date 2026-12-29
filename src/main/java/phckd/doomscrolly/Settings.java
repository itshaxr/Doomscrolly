package phckd.doomscrolly;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Files;
import java.nio.file.Path;

/** Everything the player can set. Saved by field name in config/doomscrolly.json, so a field is never renamed. */
public class Settings {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	public static final float MIN_SIZE = 0.2f, MAX_SIZE = 1f;

	/** Where the phone is: 0 is against the left / top edge, 1 against the right / bottom one. Stays right at any window size. */
	public float x = 0.985f, y = 0.4f;
	/** Height, as a part of the window's height. */
	public float size = 0.62f;
	public float volume = 0.6f;
	public boolean muted = false;
	public float opacity = 1f;
	/** The wheel moves the videos without holding a key (the hotbar then only goes by its number keys). */
	public boolean wheelAlways = true;
	public boolean sharp = false;
	/** "auto", or the name of one of the found browsers. */
	public String browser = "auto";
	public App app = App.TIKTOK;
	public String page = "https://www.tiktok.com/foryou";
	public String reelsPage = "https://www.instagram.com/reels/";

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("doomscrolly.json");
	}

	public static Settings load() {
		try {
			if (Files.exists(file())) {
				Settings s = GSON.fromJson(Files.readString(file()), Settings.class);
				if (s != null) {
					s.fix();
					return s;
				}
			}
		} catch (Exception e) {
			Doomscrolly.LOG.warn("Couldn't read the settings, starting with new ones", e);
		}
		return new Settings();
	}

	public void save() {
		fix();
		try {
			Files.createDirectories(file().getParent());
			Files.writeString(file(), GSON.toJson(this));
		} catch (Exception e) {
			Doomscrolly.LOG.warn("Couldn't save the settings", e);
		}
	}

	private static float in(float v, float lo, float hi, float other) {
		return Float.isFinite(v) ? Math.clamp(v, lo, hi) : other;
	}

	private void fix() {
		x = in(x, 0, 1, 1);
		y = in(y, 0, 1, 0.4f);
		size = in(size, MIN_SIZE, MAX_SIZE, 0.62f);
		volume = in(volume, 0, 1, 0.6f);
		opacity = in(opacity, 0.2f, 1, 1);
		if (browser == null) browser = "auto";
		if (app == null) app = App.TIKTOK;
		if (page == null || !page.startsWith("http")) page = "https://www.tiktok.com/foryou";
		if (reelsPage == null || !reelsPage.startsWith("http")) reelsPage = "https://www.instagram.com/reels/";
	}
}
