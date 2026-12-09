"use strict";

// The mod sends finished lines with Minecraft colour codes (Boards.java); this page only draws them.
const params = new URLSearchParams(location.search);
const view = location.pathname.split("/").filter(Boolean)[1] || "stats";
const root = document.getElementById("root");
const scale = Number(params.get("scale") || 1);
const U = 3 * (scale > 0 ? scale : 1);
document.documentElement.style.setProperty("--u", U + "px");

const COLOURS = {
	0: 0x000000, 1: 0x0000aa, 2: 0x00aa00, 3: 0x00aaaa, 4: 0xaa0000, 5: 0xaa00aa, 6: 0xffaa00, 7: 0xaaaaaa,
	8: 0x555555, 9: 0x5555ff, a: 0x55ff55, b: 0x55ffff, c: 0xff5555, d: 0xff55ff, e: 0xffff55, f: 0xffffff,
};

let state = {};

const esc = s => String(s ?? "").replace(/[&<>"']/g, c => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c]));
const hex = n => "#" + n.toString(16).padStart(6, "0");

function clock(ms) {
	if (ms == null || ms < 0) return "-";
	const s = Math.floor(ms / 1000), h = Math.floor(s / 3600), m = Math.floor(s / 60) % 60;
	const two = n => String(n).padStart(2, "0");
	return h ? `${h}:${two(m)}:${two(s % 60)}` : `${m}:${two(s % 60)}.${Math.floor(ms / 100) % 10}`;
}

/** Same as Boards.fill: the running clocks, counted on this machine between pushes. */
function fill(text, z) {
	if (!text.includes("{") || !z) return text;
	const end = z.ended && z.endEpochMs ? z.endEpochMs : Date.now();
	return text
		.replaceAll("{game}", z.zeroEpochMs ? clock(end - z.zeroEpochMs) : "-")
		.replaceAll("{round}", z.roundStartEpochMs ? clock(end - z.roundStartEpochMs) : "-");
}

/** Minecraft text: § codes to spans, each with the game's drop shadow at a quarter of its colour. */
function mc(text) {
	let colour = 0xffffff, bold = false, out = "";
	const parts = String(text).split("§");
	const span = s => {
		if (!s) return;
		const shadow = hex((colour & 0xfcfcfc) >> 2);
		const shade = bold
			? `var(--u) 0 ${hex(colour)}, var(--u) var(--u) ${shadow}, calc(2 * var(--u)) var(--u) ${shadow}`
			: `var(--u) var(--u) ${shadow}`;
		out += `<span style="color:${hex(colour)};text-shadow:${shade}${bold ? ";letter-spacing:var(--u)" : ""}">${esc(s)}</span>`;
	};
	span(parts[0]);
	for (const part of parts.slice(1)) {
		const code = part.charAt(0).toLowerCase();
		if (code in COLOURS) { colour = COLOURS[code]; bold = false; }
		else if (code === "l") bold = true;
		else if (code === "r") { colour = 0xffffff; bold = false; }
		span(part.slice(1));
	}
	return out;
}

/** A line that holds a clock keeps its raw text so the ticker can redraw just that line. */
function line(text, cls = "") {
	const raw = text.includes("{") ? ` data-raw="${esc(text)}"` : "";
	return `<div class="${cls}"${raw}>${mc(fill(text, state.zombies)) || " "}</div>`;
}

function board(b) {
	if (!b) return "";
	const rows = b.lines.map(l => l.k === "gap" ? `<div class="gap"> </div>` : line(l.l) + line(l.r, "r"));
	return `<div class="board">${line(b.title, "title")}${rows.join("")}</div>`;
}

function tooltip(lines, cls = "") {
	return `<div class="tip ${cls}" id="tip">${lines.map((l, n) => line(l, n === 0 ? "first" : "")).join("")}</div>`;
}

const views = {
	stats: () => board(state.zombies?.views?.stats),
	splits: () => board(state.zombies?.views?.splits),
	weapons: () => board(state.zombies?.views?.weapons),
	session: () => state.session?.board?.lines?.length ? board(state.session.board) : "",
	recap: () => state.zombies?.views?.recap ? tooltip(state.zombies.views.recap, "recap") : "",
	clips: () => `<div class="tip toast" id="tip"></div>`,
};

// Strat map: the image only reloads when the storey changes or new terrain is in (at most every 5 s),
// markers and you move with every push.
const MARK = { chest: 0xffaa00, machine: 0xff55ff, power: 0xffff55, door: 0xaaaaaa, shop: 0x55ffff, other: 0xffffff };
let mapImg = { key: "", rev: -1, at: 0 };

function renderMap() {
	const m = state.map;
	if (!m || !m.width) {
		mapImg = { key: "", rev: -1, at: 0 };
		root.innerHTML = tooltip(["§fMap", "§7Fills in while you play Zombies"]);
		return;
	}
	if (!document.getElementById("map")) {
		root.innerHTML = `<div class="tip mapbox" id="tip"><div class="first" id="maptitle"></div><div class="map" id="map"><img id="mapimg" alt=""><div id="marks"></div></div></div>`;
		mapImg = { key: "", rev: -1, at: 0 };
	}
	const size = Number(params.get("size") || 96) * U;
	const follow = Number(params.get("follow") || 0);
	const v = m.view || m;
	const span = follow > 0 ? follow * 2 : Math.max(v.width, v.height);
	const cx = follow > 0 ? m.you.x : v.minX + v.width / 2, cz = follow > 0 ? m.you.z : v.minZ + v.height / 2;
	const ppb = size / span, ox = cx - span / 2, oz = cz - span / 2;
	// Room names stand in a column on each side of the map, joined to their room by a line.
	const rooms = m.rooms || [];
	const gutter = rooms.length ? Math.ceil(Math.max(...rooms.map(r => textWidth(r.name)))) + 6 * U : 0;
	const sx = x => gutter + (x - ox) * ppb, sz = z => (z - oz) * ppb;
	const at = (x, z) => `left:${sx(x).toFixed(1)}px;top:${sz(z).toFixed(1)}px`;

	const floors = m.floors || [];
	const storey = floors.length > 1 ? ` §7Floor ${floors.indexOf(m.floor) + 1}` : "";
	document.getElementById("maptitle").innerHTML = mc(`§f${m.name}${storey}`);
	const box = document.getElementById("map");
	box.style.width = size + 2 * gutter + "px";
	box.style.height = size + "px";

	// As many texture pixels per block as the source shows, rounded down to a power of two: more would only
	// shimmer when scaled down, and a small PNG reloads cheaply.
	const shown = Number(params.get("px")) || ppb * (window.devicePixelRatio || 1);
	let px = 2;
	while (px * 2 <= Math.min(16, shown)) px *= 2;
	const roofs = params.get("roofs") === "1" ? 1 : 0;
	const img = document.getElementById("mapimg");
	const key = [m.name, m.floor, v.minX, v.minZ, v.width, v.height, px, roofs].join("|");
	if (key !== mapImg.key || (m.rev !== mapImg.rev && Date.now() - mapImg.at > 5000)) {
		mapImg = { key, rev: m.rev, at: Date.now() };
		img.src = `/api/map.png?map=${encodeURIComponent(m.name)}&floor=${m.floor}&roofs=${roofs}`
			+ `&x=${v.minX}&z=${v.minZ}&w=${v.width}&h=${v.height}&px=${px}&rev=${m.rev}`;
	}
	img.setAttribute("style", `${at(v.minX, v.minZ)};width:${v.width * ppb}px;height:${v.height * ppb}px`);

	const marks = (m.windows || []).concat(m.spawns || []).map(s => `<i class="mark spawn" style="${at(s.x, s.z)}"></i>`)
		.concat((m.markers || []).map(k => `<i class="mark" style="${at(k.x + 0.5, k.z + 0.5)};background:${hex(MARK[k.kind] ?? 0xffffff)}"></i>`));
	marks.push(...(m.mates || []).map(p => `<i class="mark mate" style="${at(p.x, p.z)}"></i><b class="mate-name" style="${at(p.x, p.z)}">${esc(p.name)}</b>`));
	marks.push(`<svg class="you" viewBox="-5 -6 10 12" style="${at(m.you.x, m.you.z)};transform:rotate(${m.you.yaw + 180}deg)">`
		+ `<polygon points="0,-5 4,5 0,2.5 -4,5" fill="#fff" stroke="#000" stroke-width="1.2" stroke-linejoin="round"/></svg>`);
	marks.push(...callouts(rooms, sx, sz, gutter, size));
	document.getElementById("marks").innerHTML = marks.join("");
}

/** Each room's name in the column on its side, stacked in the order of the rooms so the lines never cross. */
function callouts(rooms, sx, sz, gutter, size) {
	if (!rooms.length) return [];
	const line = 9 * U, w = size + 2 * gutter;
	const sides = [[], []];
	for (const r of rooms) {
		const x = sx(r.x), y = sz(r.z);
		if (x < gutter || x > gutter + size || y < 0 || y > size) continue;
		sides[x < w / 2 ? 0 : 1].push({ name: r.name, here: r.here, x, y });
	}
	const out = [`<i class="gutter" style="left:0;width:${gutter - 2 * U}px"></i>`, `<i class="gutter" style="right:0;width:${gutter - 2 * U}px"></i>`];
	let svg = "";
	sides.forEach((list, side) => {
		const tops = stack(list.map(a => a.y), line, U, size - U);
		const edge = side === 0 ? gutter - 2 * U : gutter + size + 2 * U;
		list.forEach((a, i) => {
			const ly = tops[i] + line / 2;
			svg += `<line x1="${edge + U}" y1="${ly + U}" x2="${a.x + U}" y2="${a.y + U}" stroke="#000"/>`
				+ `<line x1="${edge}" y1="${ly}" x2="${a.x}" y2="${a.y}" stroke="${a.here ? "#ffff55" : "#e0e0e0"}"/>`;
			out.push(`<i class="mark anchor${a.here ? " here" : ""}" style="left:${a.x}px;top:${a.y}px"></i>`);
			out.push(`<b class="room${a.here ? " here" : ""}" style="${side ? "left" : "right"}:${side ? edge + 2 * U : w - edge + 2 * U}px;top:${tops[i]}px">${esc(a.name)}</b>`);
		});
	});
	out.unshift(`<svg class="lines" width="${w}" height="${size}" stroke-width="${U}">${svg}</svg>`);
	return out;
}

/** Tops for labels a line high near these heights: in their order, apart by a line, inside [top, bottom]. */
function stack(anchors, line, top, bottom) {
	const order = anchors.map((_, i) => i).sort((a, b) => anchors[a] - anchors[b] || a - b);
	const y = new Array(anchors.length);
	let prev = -Infinity;
	for (const i of order) prev = y[i] = Math.max(anchors[i] - line / 2, top, prev + line);
	let next = bottom;
	for (let k = order.length - 1; k >= 0; k--) {
		const i = order[k];
		next = y[i] = Math.max(top, Math.min(y[i], next - line));
	}
	return y;
}

const measure = document.createElement("canvas").getContext("2d");
function textWidth(text) {
	measure.font = `${8 * U}px Monocraft, monospace`;
	return measure.measureText(text).width;
}

let recapShownFor = null;

function render() {
	if (view === "clips") {
		if (!document.getElementById("tip")) root.innerHTML = views.clips();
		return;
	}
	if (view === "map") {
		renderMap();
		return;
	}
	root.innerHTML = (views[view] || views.stats)();
	if (view === "recap") {
		const z = state.zombies, card = document.getElementById("tip");
		if (!card) return;
		const hold = Number(params.get("hold") ?? 30);
		const age = Date.now() - (z.endEpochMs || 0);
		if (hold === 0 || age < hold * 1000) {
			requestAnimationFrame(() => requestAnimationFrame(() => card.classList.add("show")));
			if (hold > 0 && recapShownFor !== z.endEpochMs) {
				recapShownFor = z.endEpochMs;
				setTimeout(() => document.getElementById("tip")?.classList.remove("show"), hold * 1000 - age);
			}
		}
	}
}

let toastTimer;
function toast(clip) {
	if (view !== "clips") return;
	const el = document.getElementById("tip");
	const lines = clip.error ? ["§cClip failed", "§7" + clip.error] : ["§aClip saved", ...(clip.labels || []).map(l => "§7" + l)];
	el.innerHTML = lines.map((l, n) => line(l, n === 0 ? "first" : "")).join("");
	el.classList.add("show");
	clearTimeout(toastTimer);
	toastTimer = setTimeout(() => el.classList.remove("show"), 6000);
}

setInterval(() => {
	document.querySelectorAll("[data-raw]").forEach(el => { el.innerHTML = mc(fill(el.dataset.raw, state.zombies)); });
}, 100);

function connect() {
	const events = new EventSource("/api/events");
	events.addEventListener("state", e => { state = JSON.parse(e.data); render(); });
	events.addEventListener("clip", e => toast(JSON.parse(e.data)));
	events.onerror = () => { events.close(); setTimeout(connect, 2000); };
}

if (params.has("demo")) {
	// Sample values to place and size the sources in OBS before a game.
	fetch("/api/demo").then(r => r.json()).then(d => {
		const z = d.zombies, now = Date.now();
		z.zeroEpochMs = now - z.elapsedMs;
		z.roundStartEpochMs = now - z.roundElapsedMs;
		z.endEpochMs = now;
		state = d;
		render();
		if (view === "clips") setTimeout(() => toast(d.clip), 50);
	});
} else {
	connect();
}
render();
