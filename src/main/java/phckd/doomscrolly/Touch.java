package phckd.doomscrolly;

/** A finger on the glass: tap, swipe, and holding (sliders, sign-in puzzles). Used by the J screen and by chat. */
final class Touch {
	private boolean on, held;
	private double fromX, fromY;
	private long lastTap;

	private static Browser web() { return Doomscrolly.browser; }

	boolean on() { return on; }

	/** Mouse down, in real screen pixels. False if it isn't on the picture. */
	boolean press(double x, double y) {
		float[] at = Doomscrolly.phone.toPage(x, y, false);
		if (at == null) return false;
		on = true;
		fromX = x;
		fromY = y;
		Browser.Page page = web().page();
		held = page != null && page.whole(); // sign-in, menus: the page gets the mouse as it is
		web().mouse("mouseMoved", at[0], at[1], false, 0);
		if (held) web().mouse("mousePressed", at[0], at[1], true, 1);
		return true;
	}

	void move(double x, double y) {
		if (!on || !held) return;
		float[] at = Doomscrolly.phone.toPage(x, y, true);
		if (at != null) web().mouse("mouseMoved", at[0], at[1], true, 0);
	}

	void release(double x, double y) {
		if (!on) return;
		on = false;
		if (held) {
			float[] at = Doomscrolly.phone.toPage(x, y, true);
			if (at != null) web().mouse("mouseReleased", at[0], at[1], true, 1);
			return;
		}
		double up = fromY - y, side = Math.abs(fromX - x);
		if (Math.abs(up) > 36 && Math.abs(up) > side) {
			web().step(up > 0 ? 1 : -1); // a swipe, like on a phone
			return;
		}
		float[] at = Doomscrolly.phone.toPage(fromX, fromY, false);
		long now = System.currentTimeMillis();
		boolean twice = now - lastTap < 350;
		lastTap = twice ? 0 : now;
		if (at != null) {
			// the second tap undoes the pause of the first
			web().mouse("mousePressed", at[0], at[1], true, 1);
			web().mouse("mouseReleased", at[0], at[1], true, 1);
			if (twice) web().likeAt(at[0], at[1]);
		}
	}
}
