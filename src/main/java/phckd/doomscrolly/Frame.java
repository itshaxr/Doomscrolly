package phckd.doomscrolly;

import org.lwjgl.stb.STBImage;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.concurrent.atomic.AtomicInteger;

/** One decoded picture of the page. Lives outside Java's memory, so it has to be freed. */
public final class Frame {
	/** How many are held right now. More than a few would be a leak. */
	private static final AtomicInteger HELD = new AtomicInteger();

	public static int held() {
		return HELD.get();
	}

	final ByteBuffer pixels;
	final int w, h;
	/** How much of the picture the page takes up, from the top left. The rest is empty window. */
	float usedW = 1, usedH = 1;
	private boolean freed;

	private Frame(ByteBuffer pixels, int w, int h) {
		this.pixels = pixels;
		this.w = w;
		this.h = h;
		HELD.incrementAndGet();
	}

	static Frame decode(ByteBuffer jpeg) {
		try (MemoryStack stack = MemoryStack.stackPush()) {
			IntBuffer w = stack.mallocInt(1), h = stack.mallocInt(1), c = stack.mallocInt(1);
			ByteBuffer out = STBImage.stbi_load_from_memory(jpeg, w, h, c, 4);
			return out == null ? null : new Frame(out, w.get(0), h.get(0));
		}
	}

	synchronized void free() {
		if (!freed) {
			freed = true;
			HELD.decrementAndGet();
			STBImage.stbi_image_free(pixels);
		}
	}

	/** A picture as it came in, not decoded yet. */
	static final class Packed {
		final ByteBuffer jpeg;
		final int id;
		private boolean freed;

		private Packed(ByteBuffer jpeg, int id) {
			this.jpeg = jpeg;
			this.id = id;
			HELD.incrementAndGet();
		}

		synchronized void free() {
			if (!freed) {
				freed = true;
				HELD.decrementAndGet();
				MemoryUtil.memFree(jpeg);
			}
		}
	}

	private static final byte[] SIX = new byte[128];

	static {
		String all = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";
		java.util.Arrays.fill(SIX, (byte) -1);
		for (int i = 0; i < 64; i++) SIX[all.charAt(i)] = (byte) i;
	}

	private static final char[] START = "{\"method\":\"Page.screencastFrame\"".toCharArray(), REPORT = "{\"method\":\"Network.".toCharArray(), DATA = "\"data\":\"".toCharArray(), ID = "\"sessionId\":".toCharArray();

	static boolean is(char[] m, int n) {
		return at(m, n, START, 0);
	}

	/** One of the browser's many notes on what it's loading. */
	static boolean isReport(char[] m, int n) {
		return at(m, n, REPORT, 0);
	}

	private static boolean at(char[] m, int n, char[] what, int i) {
		if (i + what.length > n) return false;
		for (int k = 0; k < what.length; k++) if (m[i + k] != what[k]) return false;
		return true;
	}

	/**
	 * Reads a picture message without making a String or JSON of it. At 30 to 60 a second those would be tens of
	 * megabytes of throwaway memory every second. Null if it isn't laid out as expected.
	 */
	static Packed read(char[] m, int n) {
		int from = -1, id = -1;
		for (int i = START.length; i < n; i++) {
			if (m[i] != '"') continue;
			if (from < 0 && at(m, n, DATA, i)) {
				from = i + DATA.length;
				i = from;
				while (i < n && m[i] != '"') i++;
				if (i >= n) return null;
				int to = i;
				id = id >= 0 ? id : number(m, n, to);
				if (id < 0) return null;
				while (to > from && m[to - 1] == '=') to--;
				ByteBuffer out = MemoryUtil.memAlloc((int) ((to - from) * 3L / 4));
				int bits = 0, held = 0;
				for (int k = from; k < to; k++) {
					char c = m[k];
					int v = c < 128 ? SIX[c] : -1;
					if (v < 0) {
						MemoryUtil.memFree(out);
						return null;
					}
					held = held << 6 | v;
					bits += 6;
					if (bits >= 8) {
						bits -= 8;
						out.put((byte) (held >> bits));
					}
				}
				out.flip();
				return new Packed(out, id);
			} else if (id < 0 && at(m, n, ID, i) && Character.isDigit(m[i + ID.length])) {
				id = number(m, n, i);
			}
		}
		return null;
	}

	/** The picture's own number: the session id that is a number, not the text one. */
	private static int number(char[] m, int n, int from) {
		for (int i = from; i < n - ID.length; i++) {
			if (m[i] != '"' || !at(m, n, ID, i)) continue;
			int k = i + ID.length, v = 0;
			if (!Character.isDigit(m[k])) continue;
			while (k < n && Character.isDigit(m[k])) v = v * 10 + m[k++] - '0';
			return v;
		}
		return -1;
	}
}
