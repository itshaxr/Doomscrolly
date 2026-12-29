package phckd.doomscrolly;

import java.net.URI;

/** What the phone can play. The sizes are the ones where the site shows its video as big as it can, in a phone's shape. */
public enum App {
	// a 72 wide bar on the left and 8 of room round the video: leaves 450x800
	TIKTOK("TikTok", 538, 816, "/login"),
	// a top bar, and the buttons beside the video (the page script moves them onto it): leaves about 467x832
	REELS("Reels", 620, 940, "/accounts/login/");

	public final String title;
	final int w, h;
	private final String login;

	App(String title, int w, int h, String login) {
		this.title = title;
		this.w = w;
		this.h = h;
		this.login = login;
	}

	String page() {
		return this == REELS ? Doomscrolly.settings.reelsPage : Doomscrolly.settings.page;
	}

	String loginPage() {
		return URI.create(page()).resolve(login).toString();
	}

	/** The site's name and port, as the page script gives it. */
	boolean has(String url) {
		return url.startsWith(URI.create(page()).getAuthority());
	}

	App other() {
		return this == TIKTOK ? REELS : TIKTOK;
	}
}
