package phckd.doomscrolly;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/** Finds the browsers on this computer that can play the videos for us. */
final class Browsers {
	private Browsers() {}

	static final String OS = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
	static final boolean WINDOWS = OS.contains("win");
	static final boolean MAC = OS.contains("mac");

	static Map<String, Path> find() {
		Map<String, Path> found = new LinkedHashMap<>();
		String own = System.getProperty("doomscrolly.browser");
		if (own != null) add(found, "Custom", own);
		if (WINDOWS) {
			for (String root : new String[]{System.getenv("ProgramFiles"), System.getenv("ProgramFiles(x86)"), System.getenv("LOCALAPPDATA")}) {
				if (root == null) continue;
				add(found, "Chrome", root + "\\Google\\Chrome\\Application\\chrome.exe");
				add(found, "Edge", root + "\\Microsoft\\Edge\\Application\\msedge.exe");
				add(found, "Brave", root + "\\BraveSoftware\\Brave-Browser\\Application\\brave.exe");
			}
		} else if (MAC) {
			add(found, "Chrome", "/Applications/Google Chrome.app/Contents/MacOS/Google Chrome");
			add(found, "Edge", "/Applications/Microsoft Edge.app/Contents/MacOS/Microsoft Edge");
			add(found, "Brave", "/Applications/Brave Browser.app/Contents/MacOS/Brave Browser");
		} else {
			add(found, "Chrome", "/usr/bin/google-chrome");
			add(found, "Chrome", "/usr/bin/google-chrome-stable");
			add(found, "Edge", "/usr/bin/microsoft-edge");
			add(found, "Brave", "/usr/bin/brave-browser");
			add(found, "Chromium", "/usr/bin/chromium");
		}
		return found;
	}

	private static void add(Map<String, Path> found, String name, String path) {
		try {
			Path p = Path.of(path);
			if (Files.isRegularFile(p)) found.putIfAbsent(name, p);
		} catch (Exception ignored) {
		}
	}

	/** The sign-in is kept here, outside the game folder, so it can't end up in a shared modpack. */
	static synchronized Path home() {
		if (home == null) home = findHome();
		return home;
	}

	private static Path home;

	private static Path findHome() {
		String own = System.getProperty("doomscrolly.home");
		if (own != null) return Path.of(own);
		String user = System.getProperty("user.home");
		if (WINDOWS) {
			String local = System.getenv("LOCALAPPDATA");
			Path in = Path.of(local != null ? local : user + "\\AppData\\Local");
			return OldName.folder(in.resolve("ScrollHUD"), in.resolve("Doomscrolly"));
		}
		Path in = MAC ? Path.of(user, "Library", "Application Support") : Path.of(user, ".local", "share");
		return OldName.folder(in.resolve(MAC ? "ScrollHUD" : "scrollhud"), in.resolve(MAC ? "Doomscrolly" : "doomscrolly"));
	}
}
