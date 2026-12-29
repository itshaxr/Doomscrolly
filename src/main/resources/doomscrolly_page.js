// Runs inside the TikTok or Instagram page. Finds the video card, keeps the sound right, and tells the mod what it sees.
(() => {
	if (window.__doomscrolly) return;
	const S = { vol: 1, muted: false, hidden: false, beat: Date.now(), crop: null, moved: true, mark: null, resume: null, steps: 0, guest: false, guestAt: 0 };
	const box = e => e.getBoundingClientRect();
	const shows = (e, w, h) => {
		const r = box(e);
		if (r.width < w || r.height < h || r.right <= 0 || r.bottom <= 0 || r.left >= innerWidth || r.top >= innerHeight) return false;
		const c = getComputedStyle(e);
		return c.visibility !== 'hidden' && c.display !== 'none' && c.opacity !== '0';
	};
	const big = e => { const r = box(e); return r.width > 150 && r.height > 250; };
	const reels = /(^|\.)instagram\.com$/.test(location.hostname) || /[?&]reels/.test(location.search);
	// Reels: a video's card is the biggest box round it that's still its size; the box round that also holds the buttons
	const known = new WeakMap();
	const reel = v => {
		const old = known.get(v);
		if (old && old.card.isConnected) return old;
		const w = box(v).width, h = box(v).height;
		let card = v, row = v.parentElement;
		while (row && box(row).width <= w + 6 && box(row).height <= h + 6) { card = row; row = row.parentElement; }
		const bar = row && box(row).height <= h + 6 ? [...row.children].find(e => !e.contains(v) && box(e).width > 20 && box(e).width < 130 && e.querySelector('svg')) : null;
		const made = { card, bar: bar || null };
		if (bar) known.set(v, made); // the buttons can come a little later
		return made;
	};
	const reelList = () => [...document.querySelectorAll('video')].filter(big).map(reel);
	const cards = () => reels ? reelList().map(e => e.card) : [...document.querySelectorAll('article')].filter(big);
	// Instagram puts like, comment and share beside the video on a computer: put them on it, like in the app
	const dress = () => {
		for (const { card, bar } of reelList()) {
			if (!bar) continue;
			const b = box(bar), c = box(card);
			if (!bar.__by && b.left < c.right - 4) continue; // already on the video
			const by = (bar.__by || 0) + Math.round(c.right - b.right);
			if (by !== bar.__by) {
				bar.__by = by;
				bar.style.position = 'relative';
				bar.style.zIndex = '3';
				bar.style.transform = `translate(${by}px,-48px)`; // clear of the words at the bottom
				bar.style.pointerEvents = 'none'; // it's as tall as the video: only its buttons take taps
			}
			if (c.bottom < 0 || c.top > innerHeight) continue;
			for (const e of bar.querySelectorAll('button,[role="button"],a')) e.style.pointerEvents = 'auto';
			// its own sound button would say "muted" while the mod has the sound on
			for (const e of card.querySelectorAll('[aria-label*="audio is" i]')) e.style.visibility = 'hidden';
			for (const e of bar.querySelectorAll('*')) { // dark on white there; a red heart stays red
				const m = getComputedStyle(e).color.match(/\d+/g);
				if (m && Math.max(m[0], m[1], m[2]) < 115) e.style.color = '#fefefe';
			}
			bar.style.filter = 'drop-shadow(0 0 2px rgba(0,0,0,.75))';
		}
	};
	const current = () => {
		let best = null, near = 1e9;
		for (const e of cards()) {
			const r = box(e), d = Math.abs((r.top + r.bottom) / 2 - innerHeight / 2);
			if (d < near) { near = d; best = e; }
		}
		return best;
	};
	const media = () => [...document.querySelectorAll('video,audio')];
	const popup = () => {
		let best = null;
		for (const e of document.querySelectorAll('[role="dialog"],[aria-modal="true"],[class*="captcha" i]')) {
			if (!shows(e, 200, 150)) continue;
			const r = box(e);
			if (!best || r.width * r.height > best.width * best.height) best = r;
		}
		return best;
	};
	// a phone-shaped piece of the page: round a popup, or without the bar on the left
	const phoneShape = pop => {
		const w = Math.min(innerWidth, innerHeight * 9 / 16);
		let x = innerWidth - w;
		if (pop && pop.width <= w) x = Math.max(0, Math.min(x, pop.left + pop.width / 2 - w / 2));
		else if (pop) return { x: 0, y: 0, w: innerWidth, h: innerHeight };
		return { x, y: 0, w, h: innerHeight };
	};

	// sound: the volume in the game is the volume here, and TikTok's own starting mute is taken off
	const sound = el => {
		if (Math.abs(el.volume - S.vol) > 0.005) el.volume = S.vol;
		const m = S.muted || S.vol === 0;
		if (el.muted !== m) el.muted = m;
	};
	document.addEventListener('playing', e => {
		if (!(e.target instanceof HTMLMediaElement)) return;
		sound(e.target);
		if (S.hidden) { S.resume = e.target; e.target.pause(); }
	}, true);
	document.addEventListener('scroll', () => { S.moved = true; }, true);

	const hide = on => {
		if (on === S.hidden) return;
		S.hidden = on;
		if (on) {
			S.resume = null;
			for (const el of media()) if (!el.paused) { S.resume = el; el.pause(); }
		} else {
			if (S.resume && S.resume.isConnected) S.resume.play().catch(() => {});
			S.resume = null;
		}
	};

	const findCrop = () => {
		const a = current();
		if (!a) {
			// no feed on this page: a big video on its own, or the whole page
			const v = [...document.querySelectorAll('video')].find(e => shows(e, innerWidth * 0.6, innerHeight * 0.6));
			if (!v) return null;
			return clip(box(v));
		}
		const r = box(a);
		if (r.top < -3 || r.top > innerHeight * 0.15) return S.crop; // still sliding
		// the card itself, without the room round it
		if (reels) return clip(box(a.querySelector('video') || a)); // without the card's thin edge
		const inner = [...a.querySelectorAll('section,[role="region"]')].map(box).find(i => i.height > r.height * 0.9 && i.width > r.width * 0.8);
		let c = clip(inner || r);
		for (const e of document.querySelectorAll('[role="complementary"],aside')) {
			if (!shows(e, 150, 250)) continue; // open comments
			const o = clip(box(e)), x = Math.min(c.x, o.x), y = Math.min(c.y, o.y);
			c = { x, y, w: Math.max(c.x + c.w, o.x + o.w) - x, h: Math.max(c.y + c.h, o.y + o.h) - y };
		}
		return c;
	};
	const clip = r => {
		const x = Math.max(0, r.left), y = Math.max(0, r.top);
		return { x, y, w: Math.min(innerWidth, r.right) - x, h: Math.min(innerHeight, r.bottom) - y };
	};
	const red = e => {
		const m = getComputedStyle(e).color.match(/\d+/g);
		return !!m && +m[0] > 200 && +m[1] < 110 && +m[2] < 150;
	};
	// the like button of the video that's on now
	const heart = () => {
		if (reels) {
			const a = current(), r = a && reelList().find(e => e.card === a);
			const b = r && r.bar && r.bar.querySelector('button,[role="button"]');
			return b ? { b, liked: [b, ...b.querySelectorAll('svg,path')].some(red) } : null;
		}
		const all = [...document.querySelectorAll('[data-e2e="like-icon"],[data-e2e="browse-like-icon"],button[aria-label^="Like video" i]')].filter(e => shows(e, 8, 8));
		if (!all.length) return null;
		const mid = e => { const r = box(e); return Math.abs((r.top + r.bottom) / 2 - innerHeight * 0.6); };
		const e = all.sort((p, q) => mid(p) - mid(q))[0], b = e.closest('button,[role="button"]') || e;
		const says = b.getAttribute('aria-pressed') || e.getAttribute('aria-pressed');
		return { b, liked: says ? says === 'true' : [e, ...e.querySelectorAll('svg,path')].some(red) };
	};
	// looking through every button is slow, so only every 2 seconds
	const guest = () => {
		if (Date.now() - S.guestAt > 2000) {
			S.guestAt = Date.now();
			S.guest = [...document.querySelectorAll('button,a')].some(e => e.childElementCount < 12 && /^log ?in$/i.test((e.textContent || '').trim()) || /^log ?in$/i.test(e.getAttribute('aria-label') || ''));
		}
		return S.guest;
	};
	const typing = () => {
		const e = document.activeElement;
		return !!e && (e.isContentEditable || e.tagName === 'TEXTAREA' || (e.tagName === 'INPUT' && !/^(button|checkbox|radio|submit|range)$/i.test(e.type)));
	};

	window.__doomscrolly = {
		poll(vol, muted, hidden) {
			S.beat = Date.now();
			S.vol = vol; S.muted = muted;
			hide(hidden);
			const playing = media().filter(e => !e.paused);
			playing.forEach(sound);
			if (reels) dress();
			const pop = popup();
			const own = pop ? null : (S.crop = findCrop());
			const c = own || phoneShape(pop);
			return {
				url: location.host + location.pathname, vw: innerWidth, vh: innerHeight,
				x: c.x, y: c.y, w: c.w, h: c.h,
				liked: !pop && !!(heart() || {}).liked,
				whole: !own, popup: !!pop, typing: typing(), playing: playing.length > 0,
				guest: guest(), steps: S.steps, heap: performance.memory ? Math.round(performance.memory.usedJSHeapSize / 1e6) : 0
			};
		},
		mark() {
			if (typing()) document.activeElement.blur();
			const a = current();
			S.steps++;
			S.mark = { a, top: a ? box(a).top : 0 };
			S.moved = false;
		},
		moved() {
			const m = S.mark, a = current();
			return !m || S.moved || !m.a || !m.a.isConnected || a !== m.a || Math.abs(box(m.a).top - m.top) > 8;
		},
		press(dir) {
			const b = document.querySelector(dir > 0 ? '[aria-label*="next video" i],[aria-label*="next reel" i]' : '[aria-label*="previous video" i],[aria-label*="previous reel" i]');
			if (!b || b.disabled || b.getAttribute('aria-disabled') === 'true') return false;
			b.click();
			return true;
		},
		pause() {
			const on = media().filter(e => !e.paused);
			if (on.length) { S.last = on[0]; on.forEach(e => e.pause()); return; }
			const a = current(), v = (a && a.querySelector('video')) || (S.last && S.last.isConnected ? S.last : null) || document.querySelector('video');
			if (v) v.play().catch(() => {});
		},
		// where to click for a like. With a spot: only if a double tap there is on the video itself, not on a button
		heart(x, y) {
			if (popup()) return null;
			if (x !== undefined) {
				const t = document.elementFromPoint(x, y), b = t && t.closest('button,[role="button"],a');
				if (!t || b && box(b).height < 200) return null;
			}
			const h = heart();
			if (!h) return null;
			const r = box(h.b);
			return { x: r.left + r.width / 2, y: r.top + r.height / 2, liked: h.liked };
		},
		// what the wheel should do at a spot: move one video, or scroll what's there (comments, menus)
		at(x, y) {
			const e = document.elementFromPoint(x, y);
			if (!e) return 'video';
			if (popup() || e.closest('[role="complementary"],aside,[role="dialog"]') || !cards().length) return 'page';
			return 'video';
		}
	};

	// if the game is gone (crash), don't keep playing in the background
	setInterval(() => {
		const gone = Date.now() - S.beat;
		if (gone > 8000) hide(true);
		if (gone > 60000) window.close();
	}, 2000);
})();
