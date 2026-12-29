package phckd.doomscrolly;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.nio.CharBuffer;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Plays TikTok or Instagram Reels in the player's own Chrome, Edge or Brave, in a window kept off the screen, and brings its picture into
 * the game. The browser plays the sound itself. It has its own profile, so the player's normal browser isn't touched.
 * All work happens on one background thread; the game only reads the volatile fields.
 */
public final class Browser {
	public enum State { OFF, STARTING, RUNNING, WINDOW, ERROR }

	/** What the page last said about itself. Sizes are in the page's own pixels. */
	public record Page(String url, float vw, float vh, float x, float y, float w, float h,
					   boolean whole, boolean popup, boolean typing, boolean playing, boolean guest, boolean liked) {}

	private static final int AWAY = -12000;

	private final Settings settings;
	private final ScheduledExecutorService work = Executors.newSingleThreadScheduledExecutor(r -> daemon(r, "Doomscrolly"));
	private final ExecutorService decoder = Executors.newSingleThreadExecutor(r -> daemon(r, "Doomscrolly picture"));
	private final HttpClient http = HttpClient.newBuilder().proxy(HttpClient.Builder.NO_PROXY).connectTimeout(Duration.ofSeconds(3)).build();
	private final Map<Integer, CompletableFuture<JsonObject>> waiting = new ConcurrentHashMap<>();
	private final AtomicInteger ids = new AtomicInteger();
	private final AtomicReference<Frame> latest = new AtomicReference<>();
	private final AtomicReference<Frame.Packed> undecoded = new AtomicReference<>();

	private volatile State state = State.OFF;
	private volatile String error = "";
	private volatile Page page;
	private volatile String using = "";

	private volatile WebSocket socket;
	private volatile String session;
	private String target;
	private Process process;
	private FileChannel lockFile;
	private FileLock lock;
	private int port;
	private int window = -1;
	private volatile boolean visible;
	private boolean streaming;
	private boolean streamSharp;
	private int stepCheck;
	private long lastStep;
	private boolean wasAtLogin;
	private long leftLoginAt;
	private int errors;
	private long openedAt;
	private int silent;
	/** What the player asked for and hasn't been done yet. A browser that hangs must not pile these up. */
	private final AtomicInteger asked = new AtomicInteger();
	private final AtomicReference<float[]> moveTo = new AtomicReference<>();
	/** How many videos and megabytes the page has gone through since it was loaded. */
	private int pageSteps, pageHeap;
	private long streamSince;
	/** The size of the window's inside. Some browsers send a picture of all of it, not only of the page. */
	private volatile int insideW, insideH;
	/** The size the page is kept at now: the app's. */
	private volatile int viewW = App.TIKTOK.w, viewH = App.TIKTOK.h;
	private long switchedAt;
	private volatile boolean uneven;
	private int fits;
	private int blind;
	private boolean near;
	/** How many pictures have come in. */
	private volatile int pictures;

	public Browser(Settings settings) {
		this.settings = settings;
		work.scheduleWithFixedDelay(this::guardedPoll, 250, 250, TimeUnit.MILLISECONDS);
	}

	private static Thread daemon(Runnable r, String name) {
		Thread t = new Thread(r, name);
		t.setDaemon(true);
		return t;
	}

	public State state() { return state; }
	public String error() { return error; }
	public Page page() { return page; }
	public String using() { return using; }
	public int pictures() { return pictures; }

	/** The newest picture not yet taken, or null. Whoever takes it frees it. */
	Frame takeFrame() { return latest.getAndSet(null); }

	// ---- what the game asks for ----

	public void start() {
		if (state == State.STARTING || state == State.RUNNING || state == State.WINDOW) return;
		state = State.STARTING;
		error = "";
		run(this::open);
	}

	public void stop() {
		run(() -> close(State.OFF, ""));
	}

	public void restart() {
		run(() -> {
			close(State.STARTING, "");
			open();
		});
	}

	/** Closes the browser before the game ends. Waits a moment, so the sign-in is saved. */
	public void shutdown() {
		try {
			work.submit(() -> close(State.OFF, "")).get(4, TimeUnit.SECONDS);
		} catch (Exception ignored) {
		}
		work.shutdownNow();
		decoder.shutdownNow();
		Process p = process;
		if (p != null) p.destroy();
	}

	public void setVisible(boolean on) {
		if (visible == on) return;
		visible = on;
		run(this::poll);
	}

	/** One swipe: 1 is down to the next video, -1 back up. */
	public void step(int dir) {
		if (state != State.RUNNING) return;
		long now = System.currentTimeMillis();
		if (now - lastStep < 280) return; // one turn of the wheel is one video, like one swipe
		lastStep = now;
		act(() -> {
			if (state != State.RUNNING) return;
			if (dir > 0 && (pageSteps > 300 || pageSteps > 30 && pageHeap > 600)) { // the feed only grows: start it fresh now and then
				refresh();
				return;
			}
			int check = ++stepCheck;
			js("__doomscrolly.mark()");
			key("ArrowDown", "ArrowUp", dir);
			later(450, () -> {
				if (check != stepCheck || state != State.RUNNING || bool(js("__doomscrolly.moved()"))) return;
				if (bool(js("__doomscrolly.press(" + dir + ")"))) return;
				Page p = page;
				if (p != null) mouseWheel(p.x + p.w / 2, p.y + p.h / 2, dir * 600);
			});
		});
	}

	private void key(String down, String up, int dir) throws IOException {
		press(dir > 0 ? down : up, dir > 0 ? 40 : 38, 0, null);
	}

	/** The wheel over a spot of the page: a video moves on by one, comments and menus scroll. */
	public void wheel(float x, float y, double amount) {
		if (state != State.RUNNING) return;
		act(() -> {
			JsonElement at = js("__doomscrolly.at(" + x + "," + y + ")");
			if (at != null && at.isJsonPrimitive() && at.getAsString().equals("page")) mouseWheel(x, y, -amount * 110);
			else step(amount < 0 ? 1 : -1);
		});
	}

	public void pause() {
		Page p = page;
		if (state != State.RUNNING || p == null) return;
		Doomscrolly.phone.flash(p.playing ? Icon.PAUSE : Icon.PLAY, true);
		act(() -> {
			js("__doomscrolly.pause()");
			poll();
		});
	}

	/** Likes the video that's on, or takes the like off again. */
	public void like() {
		like("", false);
	}

	/** A double tap on the video: only ever likes, like on a phone. */
	void likeAt(float x, float y) {
		like(x + "," + y, true);
	}

	private void like(String spot, boolean only) {
		Page p = page;
		if (state != State.RUNNING || p == null || p.popup) return;
		act(() -> {
			JsonElement r = js("__doomscrolly.heart(" + spot + ")");
			if (r == null || !r.isJsonObject()) return;
			JsonObject o = r.getAsJsonObject();
			boolean had = is(o, "liked");
			if (!had || !only) {
				click(num(o, "x"), num(o, "y"));
				// what the page says a moment later is what counts
				later(350, () -> {
					poll();
					Page now = page;
					if (now == null) return;
					if (now.liked != had) Doomscrolly.phone.flash(Icon.HEART, now.liked);
					else if (now.guest || now.popup) Doomscrolly.phone.say("Sign in to like: press " + Doomscrolly.USE.getTranslatedKeyMessage().getString());
				});
			} else {
				Doomscrolly.phone.flash(Icon.HEART, true);
			}
		});
	}

	private void click(float x, float y) throws IOException {
		for (String type : new String[]{"mouseMoved", "mousePressed", "mouseReleased"}) {
			JsonObject o = obj("type", type);
			o.addProperty("x", x);
			o.addProperty("y", y);
			o.addProperty("button", type.equals("mouseMoved") ? "none" : "left");
			o.addProperty("buttons", type.equals("mousePressed") ? 1 : 0);
			o.addProperty("clickCount", type.equals("mouseMoved") ? 0 : 1);
			call("Input.dispatchMouseEvent", o);
		}
	}

	public void mouse(String type, float x, float y, boolean held, int clicks) {
		if (state != State.RUNNING) return;
		if (type.equals("mouseMoved") && held) {
			// a fast mouse moves a thousand times a second: only the newest spot matters
			if (moveTo.getAndSet(new float[]{x, y}) == null) run(() -> {
				float[] to = moveTo.getAndSet(null);
				if (to != null) point("mouseMoved", to[0], to[1], true, 0);
			});
			return;
		}
		run(() -> {
			point(type, x, y, held, clicks);
			if (type.equals("mouseReleased")) later(120, this::poll);
		});
	}

	private void point(String type, float x, float y, boolean held, int clicks) throws IOException {
		JsonObject o = new JsonObject();
		o.addProperty("type", type);
		o.addProperty("x", x);
		o.addProperty("y", y);
		o.addProperty("button", held ? "left" : "none");
		o.addProperty("buttons", held && !type.equals("mouseReleased") ? 1 : 0);
		o.addProperty("clickCount", clicks);
		call("Input.dispatchMouseEvent", o);
	}

	/** Loads the feed again. It starts with new videos anyway. */
	private void refresh() throws IOException {
		Doomscrolly.LOG.info("Loading {} fresh after {} videos ({} MB)", settings.app.title, pageSteps, pageHeap);
		pageSteps = pageHeap = 0;
		call("Page.navigate", obj("url", settings.app.page()));
	}

	public void type(String text) {
		if (state != State.RUNNING || text.isEmpty()) return;
		run(() -> call("Input.insertText", obj("text", text)));
	}

	public void pressKey(String name, int code, int modifiers, String text) {
		if (state == State.RUNNING) act(() -> press(name, code, modifiers, text));
	}

	public void reload() {
		if (state == State.RUNNING) run(() -> call("Page.navigate", obj("url", settings.app.page())));
		else restart();
	}

	/** The other app, on the same phone. */
	public void switchApp(App app) {
		if (settings.app == app) return;
		settings.app = app;
		settings.save();
		if (state == State.OFF || state == State.ERROR) {
			start();
			return;
		}
		page = null;
		run(() -> {
			if (state != State.RUNNING && state != State.WINDOW) return; // still starting: it opens the right one by itself
			boolean window = state == State.WINDOW;
			state = State.RUNNING;
			switchedAt = System.currentTimeMillis();
			page = null;
			stream(false);
			call("Page.navigate", obj("url", app.page()));
			fits = 0;
			tuckAway();
			if (window) Doomscrolly.focusGame();
		});
	}

	/** Shows the real browser window at the app's own sign-in page. */
	public void showWindow() {
		if (state != State.RUNNING) return;
		run(() -> {
			state = State.WINDOW;
			wasAtLogin = false;
			leftLoginAt = 0;
			stream(false);
			call("Emulation.clearDeviceMetricsOverride", new JsonObject());
			bounds(120, 60, 1000, 800);
			call("Page.bringToFront", new JsonObject());
			Page p = page;
			if (p == null || p.guest || p.popup) call("Page.navigate", obj("url", settings.app.loginPage()));
			Doomscrolly.stepAside();
		});
	}

	public void hideWindow() {
		if (state != State.WINDOW) return;
		run(() -> {
			if (state != State.WINDOW) return;
			tuckAway();
			state = State.RUNNING;
			page = null;
			call("Page.navigate", obj("url", settings.app.page()));
			Doomscrolly.focusGame();
		});
	}

	// ---- starting and closing ----

	private void open() throws Exception {
		Map<String, Path> found = Browsers.find();
		if (found.isEmpty()) {
			close(State.ERROR, "Doomscrolly needs Chrome, Edge or Brave on this computer.");
			return;
		}
		String name = found.containsKey(settings.browser) ? settings.browser : found.keySet().iterator().next();
		using = name;
		Path profile = Browsers.home().resolve(name);
		Files.createDirectories(profile);
		if (lock == null) {
			lockFile = FileChannel.open(Browsers.home().resolve("in-use"), StandardOpenOption.CREATE, StandardOpenOption.WRITE);
			try {
				lock = lockFile.tryLock();
			} catch (Exception ignored) {
			}
			if (lock == null) {
				lockFile.close();
				close(State.ERROR, "The phone is already on in another Minecraft.");
				return;
			}
		}
		Path portFile = profile.resolve("doomscrolly-port");
		String socketUrl = null;
		if (Files.exists(portFile)) { // still there after a crash of the game: use it again
			try {
				port = Integer.parseInt(Files.readString(portFile).trim());
				socketUrl = browserSocket();
				if (socketUrl != null) Doomscrolly.LOG.info("Using the browser that was left open");
			} catch (Exception ignored) {
			}
		}
		if (socketUrl == null) {
			try (ServerSocket s = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
				port = s.getLocalPort();
			}
			List<String> cmd = new ArrayList<>(List.of(found.get(name).toString(),
				"--user-data-dir=" + profile,
				"--remote-debugging-port=" + port,
				"--window-position=" + AWAY + "," + AWAY,
				"--window-size=620,920",
				"--no-first-run", "--no-default-browser-check", "--hide-crash-restore-bubble",
				"--autoplay-policy=no-user-gesture-required",
				"--disable-backgrounding-occluded-windows", "--disable-renderer-backgrounding", "--disable-background-timer-throttling",
				// the browser shares the player's internet with the game: no downloads of its own, and no QUIC,
				// which opens lots of short UDP connections that some routers can't take next to a game
				"--disable-quic", "--disable-background-networking", "--disable-component-update", "--disable-sync", "--disable-domain-reliability",
				"--disk-cache-size=209715200",
				"--disable-features=CalculateNativeWinOcclusion"));
			String more = System.getProperty("doomscrolly.browserArgs");
			if (more != null) cmd.addAll(List.of(more.split(" ")));
			cmd.add("--app=" + settings.app.page());
			ProcessBuilder pb = new ProcessBuilder(cmd);
			pb.environment().remove("JAVA_TOOL_OPTIONS");
			process = pb.redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
			Files.writeString(portFile, Integer.toString(port));
			long end = System.currentTimeMillis() + 25_000;
			while (socketUrl == null && System.currentTimeMillis() < end) {
				Thread.sleep(150);
				socketUrl = browserSocket();
				if (socketUrl == null && !process.isAlive()) break;
			}
			if (socketUrl == null) {
				close(State.ERROR, name + " didn't start. Close any " + name + " window left over from last time, or pick another browser.");
				return;
			}
		}
		Listener listener = new Listener();
		socket = http.newWebSocketBuilder().connectTimeout(Duration.ofSeconds(5)).buildAsync(URI.create(socketUrl), listener).get(8, TimeUnit.SECONDS);
		call("Target.setDiscoverTargets", obj("discover", true));
		attach();
		call("Page.enable", new JsonObject());
		call("Page.addScriptToEvaluateOnNewDocument", obj("source", script()));
		call("Emulation.setFocusEmulationEnabled", obj("enabled", true));
		limitInternet();
		tuckAway();
		js(script());
		openedAt = System.currentTimeMillis();
		silent = blind = pageSteps = pageHeap = 0;
		state = State.RUNNING;
		Doomscrolly.LOG.info("{} is running in {}", settings.app.title, name);
		Doomscrolly.focusGame();
	}

	/** At most 12 Mbit/s down: plenty for these videos, and loading the next one can't crowd out the game's connection. */
	private void limitInternet() {
		try {
			// without this the limit is accepted but does nothing. Its many reports are thrown away unread
			JsonObject on = obj("maxTotalBufferSize", 0);
			on.addProperty("maxResourceBufferSize", 0);
			call("Network.enable", on);
			JsonObject o = obj("offline", false);
			o.addProperty("latency", 0);
			o.addProperty("downloadThroughput", 1_500_000);
			o.addProperty("uploadThroughput", 400_000);
			call("Network.emulateNetworkConditions", o);
		} catch (IOException e) {
			Doomscrolly.LOG.info("This browser can't limit its internet use: {}", e.getMessage());
		}
	}

	private void attach() throws Exception {
		target = null;
		for (int i = 0; i < 60 && target == null; i++) {
			for (JsonElement e : call("Target.getTargets", new JsonObject()).getAsJsonArray("targetInfos")) {
				JsonObject t = e.getAsJsonObject();
				String url = t.get("url").getAsString();
				if (!t.get("type").getAsString().equals("page") || url.startsWith("devtools:")) continue;
				// some browsers open a welcome page of their own first
				if (url.contains(URI.create(settings.app.page()).getHost()) || i > 30) {
					target = t.get("targetId").getAsString();
					break;
				}
			}
			if (target == null) Thread.sleep(100);
		}
		if (target == null) throw new IOException("the browser has no page");
		JsonObject o = obj("targetId", target);
		o.addProperty("flatten", true);
		session = null;
		session = call("Target.attachToTarget", o).get("sessionId").getAsString();
		window = call("Browser.getWindowForTarget", obj("targetId", target)).get("windowId").getAsInt();
	}

	/** Off the screen, at the size of a phone. */
	private void tuckAway() throws IOException {
		viewW = settings.app.w;
		viewH = settings.app.h;
		int at = near ? 0 : AWAY, w = viewW + 22, h = viewH + 44;
		// the window's inside has to be as big as the page, or there's empty window round it
		call("Emulation.clearDeviceMetricsOverride", new JsonObject());
		for (int i = 0; i < 4; i++) {
			int hadW = insideW, hadH = insideH;
			bounds(at, at, w, h);
			for (int k = 0; k < 10; k++) { // a browser that's still starting can take a while to change size
				pause(100);
				JsonElement in = js("[innerWidth,innerHeight]");
				if (in == null || !in.isJsonArray()) continue;
				insideW = in.getAsJsonArray().get(0).getAsInt();
				insideH = in.getAsJsonArray().get(1).getAsInt();
				if (insideW == viewW && insideH == viewH || k > 0 && (insideW != hadW || insideH != hadH)) break;
			}
			if (insideW <= 0) break;
			if (insideW == viewW && insideH == viewH) break;
			w += viewW - insideW;
			h += viewH - insideH;
		}
		uneven = false;
		Doomscrolly.LOG.info("The window's inside is {}x{}, the page {}x{}", insideW, insideH, viewW, viewH);
		JsonObject m = new JsonObject();
		m.addProperty("width", viewW);
		m.addProperty("height", viewH);
		m.addProperty("deviceScaleFactor", settings.sharp ? 1.5 : 1);
		m.addProperty("mobile", false);
		call("Emulation.setDeviceMetricsOverride", m);
	}

	private static void pause(long ms) {
		try {
			Thread.sleep(ms);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

	private void bounds(int x, int y, int w, int h) throws IOException {
		JsonObject normal = new JsonObject();
		normal.addProperty("windowState", "normal");
		JsonObject o = new JsonObject();
		o.addProperty("windowId", window);
		o.add("bounds", normal);
		call("Browser.setWindowBounds", o);
		JsonObject b = new JsonObject();
		b.addProperty("left", x);
		b.addProperty("top", y);
		b.addProperty("width", w);
		b.addProperty("height", h);
		o.add("bounds", b);
		call("Browser.setWindowBounds", o);
	}

	private String browserSocket() {
		try {
			HttpResponse<String> r = http.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/json/version"))
				.timeout(Duration.ofSeconds(2)).build(), HttpResponse.BodyHandlers.ofString());
			return JsonParser.parseString(r.body()).getAsJsonObject().get("webSocketDebuggerUrl").getAsString();
		} catch (Exception e) {
			return null;
		}
	}

	private void close(State then, String why) {
		WebSocket ws = socket;
		if (ws != null) {
			try {
				call("Browser.close", new JsonObject());
			} catch (Exception ignored) {
			}
			socket = null;
			ws.abort();
		}
		session = null;
		streaming = false;
		pictures = 0;
		fits = 0;
		page = null;
		waiting.values().forEach(f -> f.completeExceptionally(new IOException("closed")));
		waiting.clear();
		Process p = process;
		if (p != null) {
			try {
				if (!p.waitFor(2500, TimeUnit.MILLISECONDS)) p.destroy();
			} catch (InterruptedException e) {
				p.destroy();
			}
			process = null;
		}
		if (lock != null) {
			try {
				lock.release();
				lockFile.close();
			} catch (IOException ignored) {
			}
			lock = null;
		}
		dropPicture();
		error = why;
		state = then;
	}

	// ---- keeping up with the page ----

	private void guardedPoll() {
		try {
			poll();
			silent = 0;
			if (errors > 0 && state == State.RUNNING && System.currentTimeMillis() - openedAt > 120_000) errors = 0;
		} catch (Throwable t) {
			failed(t);
			WebSocket ws = socket;
			if (ws != null && state == State.RUNNING && ++silent >= 3) { // it hangs: close it, and the next look opens a new one
				silent = 0;
				Process p = process;
				if (p != null) p.destroyForcibly();
				gone(ws);
				ws.abort();
			}
		}
	}

	private void poll() throws Exception {
		if (state != State.RUNNING && state != State.WINDOW) return;
		if (socket == null) {
			// the window was closed (by hand, after signing in) or the browser crashed: open it again, out of sight
			boolean signingIn = state == State.WINDOW;
			close(State.STARTING, "");
			if (!signingIn && ++errors > 3) {
				close(State.ERROR, "The browser keeps closing. Try another one in the settings.");
				return;
			}
			open();
			return;
		}
		float vol = settings.volume * settings.volume; // quiet end of the slider gets more room, like ears do
		boolean hidden = state == State.RUNNING && !visible;
		JsonElement r = js("window.__doomscrolly ? __doomscrolly.poll(" + vol + "," + settings.muted + "," + hidden + ") : null");
		if (r == null || !r.isJsonObject()) {
			js(script());
			return;
		}
		JsonObject o = r.getAsJsonObject();
		Page p = new Page(o.get("url").getAsString(), num(o, "vw"), num(o, "vh"), num(o, "x"), num(o, "y"), num(o, "w"), num(o, "h"),
			is(o, "whole"), is(o, "popup"), is(o, "typing"), is(o, "playing"), is(o, "guest"), is(o, "liked"));
		pageSteps = o.get("steps").getAsInt();
		pageHeap = o.get("heap").getAsInt();
		// just switched: the old page can still answer for a moment
		if (System.currentTimeMillis() - switchedAt < 10_000 && state == State.RUNNING && !settings.app.has(p.url)) return;
		page = p;
		if (state == State.WINDOW) {
			boolean login = p.url.contains("/login") || p.url.contains("/signup") || p.url.contains("/challenge")
				|| p.url.contains("/auth_platform") || p.url.contains("/checkpoint") || p.url.contains("/two_factor");
			if (login) {
				wasAtLogin = true;
				leftLoginAt = 0;
			} else if (wasAtLogin && settings.app.has(p.url) && !p.guest && !p.popup) {
				// signed in: back into the game by itself
				if (leftLoginAt == 0) leftLoginAt = System.currentTimeMillis();
				else if (System.currentTimeMillis() - leftLoginAt > 1500) hideWindow();
			}
			return;
		}
		if (streaming && streamSharp != settings.sharp) {
			stream(false);
			tuckAway();
		}
		stream(visible);
		if (hidden && (pageSteps > 60 || pageSteps > 15 && pageHeap > 300) && !p.popup && !p.typing) refresh(); // nobody's looking: a good moment
		if (streaming && uneven && fits < 2) {
			fits++;
			stream(false);
			tuckAway();
			stream(true);
		}
		if (streaming && pictures == 0 && blind < 4 && System.currentTimeMillis() - streamSince > 5000) {
			// no picture: some computers don't draw windows that are off the screen, so try again, then keep it behind the game
			Doomscrolly.LOG.info("No picture yet, trying again{}", blind > 0 ? " with the window behind the game" : "");
			near = ++blind > 1;
			stream(false);
			tuckAway();
			stream(true);
			if (near) Doomscrolly.focusGame();
		}
	}

	private void stream(boolean on) throws IOException {
		if (on == streaming) return;
		streaming = on;
		if (!on) {
			call("Page.stopScreencast", new JsonObject());
			return;
		}
		streamSharp = settings.sharp;
		streamSince = System.currentTimeMillis();
		JsonObject o = obj("format", "jpeg");
		o.addProperty("quality", 82);
		o.addProperty("maxWidth", viewW * 2);
		o.addProperty("maxHeight", viewH * 2);
		o.addProperty("everyNthFrame", 1);
		call("Page.startScreencast", o);
	}

	private void failed(Throwable t) {
		if (state == State.OFF || state == State.ERROR) return;
		Doomscrolly.LOG.warn("Browser: {}", t.toString());
		if (state == State.STARTING) close(State.ERROR, "The browser didn't answer. Press Reload to try again.");
	}

	private interface Job { void run() throws Exception; }

	private void run(Job job) {
		try {
			work.execute(() -> {
				try {
					job.run();
				} catch (Throwable t) {
					failed(t);
				}
			});
		} catch (RejectedExecutionException closing) {
			// the game is ending
		}
	}

	/** Something the player did. Dropped when the browser is too far behind. */
	private void act(Job job) {
		if (asked.get() > 12) return;
		asked.incrementAndGet();
		run(() -> {
			try {
				job.run();
			} finally {
				asked.decrementAndGet();
			}
		});
	}

	private void later(long ms, Job job) {
		try {
			work.schedule(() -> run(job), ms, TimeUnit.MILLISECONDS);
		} catch (RejectedExecutionException closing) {
			// the game is ending
		}
	}

	// ---- talking to the browser ----

	private static String script;

	private static String script() throws IOException {
		if (script == null) {
			try (InputStream in = Browser.class.getResourceAsStream("/doomscrolly_page.js")) {
				script = new String(in.readAllBytes(), StandardCharsets.UTF_8);
			}
		}
		return script;
	}

	private static JsonObject obj(String key, Object value) {
		JsonObject o = new JsonObject();
		if (value instanceof Boolean b) o.addProperty(key, b);
		else if (value instanceof Number n) o.addProperty(key, n);
		else o.addProperty(key, String.valueOf(value));
		return o;
	}

	private static float num(JsonObject o, String k) { return o.get(k).getAsFloat(); }
	private static boolean is(JsonObject o, String k) { return o.get(k).getAsBoolean(); }
	private static boolean bool(JsonElement e) { return e != null && e.isJsonPrimitive() && e.getAsBoolean(); }

	private void mouseWheel(float x, float y, double dy) throws IOException {
		JsonObject o = obj("type", "mouseWheel");
		o.addProperty("x", x);
		o.addProperty("y", y);
		o.addProperty("deltaX", 0);
		o.addProperty("deltaY", dy);
		call("Input.dispatchMouseEvent", o);
	}

	private void press(String name, int code, int modifiers, String text) throws IOException {
		for (String type : new String[]{text == null ? "rawKeyDown" : "keyDown", "keyUp"}) {
			JsonObject o = obj("type", type);
			o.addProperty("key", name);
			o.addProperty("code", name.length() == 1 ? "Key" + name.toUpperCase() : name);
			o.addProperty("windowsVirtualKeyCode", code);
			o.addProperty("modifiers", modifiers);
			if (text != null && type.equals("keyDown")) o.addProperty("text", text);
			if (modifiers == 2 && name.equals("a") && type.equals("rawKeyDown")) {
				JsonArray c = new JsonArray();
				c.add("selectAll");
				o.add("commands", c);
			}
			call("Input.dispatchKeyEvent", o);
		}
	}

	private JsonElement js(String code) throws IOException {
		JsonObject o = obj("expression", code);
		o.addProperty("returnByValue", true);
		o.addProperty("userGesture", true);
		JsonObject r = call("Runtime.evaluate", o);
		if (r.has("exceptionDetails")) {
			Doomscrolly.LOG.debug("Page script: {}", r.get("exceptionDetails"));
			return null;
		}
		return r.getAsJsonObject("result").get("value");
	}

	private JsonObject call(String method, JsonObject params) throws IOException {
		CompletableFuture<JsonObject> f = send(method, params);
		try {
			return f.get(6, TimeUnit.SECONDS);
		} catch (Exception e) {
			throw new IOException(method + ": " + (e.getCause() != null ? e.getCause().getMessage() : e.toString()), e);
		}
	}

	private CompletableFuture<JsonObject> send(String method, JsonObject params) throws IOException {
		CompletableFuture<JsonObject> f = new CompletableFuture<>();
		int id = ids.incrementAndGet();
		waiting.put(id, f);
		f.whenComplete((r, e) -> waiting.remove(id)).orTimeout(8, TimeUnit.SECONDS);
		try {
			write(id, method, params);
		} catch (IOException e) {
			f.cancel(false);
			throw e;
		}
		return f;
	}

	/** Without waiting for an answer. */
	private void tell(String method, JsonObject params) throws IOException {
		write(ids.incrementAndGet(), method, params);
	}

	private void write(int id, String method, JsonObject params) throws IOException {
		WebSocket ws = socket;
		if (ws == null) throw new IOException("not connected");
		JsonObject o = new JsonObject();
		o.addProperty("id", id);
		o.addProperty("method", method);
		o.add("params", params);
		String s = session;
		if (s != null && !method.startsWith("Target.") && !method.startsWith("Browser.")) o.addProperty("sessionId", s);
		synchronized (this) {
			try {
				ws.sendText(o.toString(), true).get(5, TimeUnit.SECONDS);
			} catch (Exception e) {
				throw new IOException("couldn't send " + method, e);
			}
		}
	}

	private void picture(Frame.Packed p) {
		// only the newest picture matters: an older one still waiting is answered, but not drawn
		Frame.Packed old = undecoded.getAndSet(p);
		try {
			if (old != null) {
				old.free();
				decoder.execute(() -> answer(old.id));
			} else {
				decoder.execute(this::unpack);
			}
		} catch (RejectedExecutionException closing) {
			Frame.Packed left = undecoded.getAndSet(null);
			if (left != null) left.free();
		}
	}

	private void unpack() {
		Frame.Packed now = undecoded.getAndSet(null);
		if (now == null) return;
		try {
			answer(now.id);
			Frame f = Frame.decode(now.jpeg);
			if (f == null) return;
			measure(f);
			pictures++;
			Frame unused = latest.getAndSet(f);
			if (unused != null) unused.free();
			if (socket == null) dropPicture(); // closed in the meantime
		} finally {
			now.free();
		}
	}

	private void dropPicture() {
		Frame f = latest.getAndSet(null);
		if (f != null) f.free();
	}

	/** Is this a picture of the page, or of the whole inside of the window with the page in its corner? */
	private void measure(Frame f) {
		if (insideW <= 0 || insideH <= 0) return;
		double shape = (double) f.w / f.h, page = (double) viewW / viewH, inside = (double) insideW / insideH;
		if (Math.abs(shape - page) <= Math.abs(shape - inside) + 0.002) return;
		f.usedW = Math.min(1, (float) viewW / insideW);
		f.usedH = Math.min(1, (float) viewH / insideH);
		uneven = true;
	}

	private void answer(int frame) {
		try {
			tell("Page.screencastFrameAck", obj("sessionId", frame));
		} catch (IOException ignored) {
		}
	}

	private final class Listener implements WebSocket.Listener {
		private char[] text = new char[1 << 18];
		private int length;

		@Override
		public CompletionStage<?> onText(WebSocket ws, CharSequence data, boolean last) {
			int more = data.length();
			if (length + more > text.length) text = Arrays.copyOf(text, Math.max(length + more, text.length * 2));
			if (data instanceof CharBuffer b) b.duplicate().get(text, length, more);
			else for (int i = 0; i < more; i++) text[length + i] = data.charAt(i);
			length += more;
			if (last) {
				int n = length;
				length = 0;
				try {
					if (Frame.is(text, n)) {
						Frame.Packed p = Frame.read(text, n);
						if (p != null) picture(p);
					} else if (!Frame.isReport(text, n)) {
						message(ws, JsonParser.parseString(new String(text, 0, n)).getAsJsonObject());
					}
				} catch (Exception e) {
					Doomscrolly.LOG.debug("Browser message", e);
				}
				if (text.length > 4_000_000) text = new char[1 << 18];
			}
			ws.request(1);
			return null;
		}

		@Override
		public CompletionStage<?> onClose(WebSocket ws, int code, String reason) {
			gone(ws);
			return null;
		}

		@Override
		public void onError(WebSocket ws, Throwable error) {
			gone(ws);
		}
	}

	private void gone(WebSocket ws) {
		if (socket != ws) return;
		socket = null;
		waiting.values().forEach(f -> f.completeExceptionally(new IOException("the browser closed")));
	}

	private void message(WebSocket ws, JsonObject m) {
		if (m.has("id")) {
			CompletableFuture<JsonObject> f = waiting.get(m.get("id").getAsInt());
			if (f == null) return;
			if (m.has("error")) f.completeExceptionally(new IOException(m.getAsJsonObject("error").get("message").getAsString()));
			else f.complete(m.has("result") ? m.getAsJsonObject("result") : new JsonObject());
			return;
		}
		JsonObject p = m.has("params") ? m.getAsJsonObject("params") : new JsonObject();
		switch (m.get("method").getAsString()) {
			case "Page.javascriptDialogOpening" -> run(() -> {
				if (state == State.RUNNING) call("Page.handleJavaScriptDialog", obj("accept", true));
			});
			case "Target.targetCrashed" -> run(() -> call("Page.reload", new JsonObject()));
			case "Target.targetDestroyed" -> {
				// the phone's window was closed while another one is still open
				if (p.get("targetId").getAsString().equals(target) && socket == ws) run(() -> gone(ws));
			}
			case "Target.targetCreated" -> {
				JsonObject t = p.getAsJsonObject("targetInfo");
				if (state != State.RUNNING || !t.get("type").getAsString().equals("page") || !t.has("openerId")) return;
				String id = t.get("targetId").getAsString();
				Page now = page;
				run(() -> {
					if (now == null || !now.popup) { // a link that would open over the game
						call("Target.closeTarget", obj("targetId", id));
						return;
					}
					// "Continue with Google" and the like, tapped on the phone: this needs a real window
					state = State.WINDOW;
					wasAtLogin = true;
					leftLoginAt = 0;
					stream(false);
					call("Emulation.clearDeviceMetricsOverride", new JsonObject());
					bounds(120, 60, 1000, 800);
					int own = window;
					window = call("Browser.getWindowForTarget", obj("targetId", id)).get("windowId").getAsInt();
					try {
						if (window != own) bounds(200, 100, 620, 760);
					} finally {
						window = own;
					}
					Doomscrolly.stepAside();
				});
			}
			default -> {}
		}
	}
}
