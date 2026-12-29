package phckd.doomscrolly;

import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Files;
import java.nio.file.Path;

/** This mod was called Scroll HUD up to 1.1.3. Brings over what was set up under that name: settings, keys and sign-ins. */
final class OldName {
	private OldName() {}

	/** Has to run before the game reads options.txt, so as the mod starts. */
	static void bringOver() {
		try {
			Path config = FabricLoader.getInstance().getConfigDir();
			Path old = config.resolve("scrollhud.json"), now = config.resolve("doomscrolly.json");
			if (Files.exists(old) && !Files.exists(now)) {
				Files.copy(old, now);
				Doomscrolly.LOG.info("Brought the settings over from Scroll HUD");
			}
		} catch (Exception e) {
			Doomscrolly.LOG.warn("Couldn't bring the old settings over", e);
		}
		try {
			Path options = FabricLoader.getInstance().getGameDir().resolve("options.txt");
			if (!Files.exists(options)) return;
			String s = Files.readString(options);
			if (!s.contains("key_key.scrollhud.") || s.contains("key_key.doomscrolly.")) return;
			Files.writeString(options, s.replace("key_key.scrollhud.", "key_key.doomscrolly."));
			Doomscrolly.LOG.info("Brought the keys over from Scroll HUD");
		} catch (Exception e) {
			Doomscrolly.LOG.warn("Couldn't bring the old keys over", e);
		}
	}

	/** The folder with the sign-ins, under its new name. Keeps using the old one if it can't be renamed right now. */
	static Path folder(Path old, Path now) {
		if (Files.exists(now) || !Files.isDirectory(old)) return now;
		try {
			Files.move(old, now);
			Doomscrolly.LOG.info("Brought the sign-ins over from Scroll HUD");
			return now;
		} catch (Exception e) {
			Doomscrolly.LOG.info("Still using Scroll HUD's sign-ins where they are: {}", e.toString());
			return old;
		}
	}
}
