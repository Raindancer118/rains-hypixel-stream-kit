"use strict";

const params = new URLSearchParams(location.search);
const view = location.pathname.split("/").filter(Boolean)[1] || "stats";
const root = document.getElementById("root");
if (params.has("scale")) document.documentElement.style.setProperty("--scale", params.get("scale"));

let state = {};

const esc = s => String(s ?? "").replace(/[&<>"']/g, c => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c]));
const pct = (part, whole) => whole > 0 ? Math.round(part * 100 / whole) + "%" : "–";
const num = n => Number(n || 0).toLocaleString("en-US");

function clock(ms) {
	if (ms == null || ms < 0) return "–";
	const s = Math.floor(ms / 1000), h = Math.floor(s / 3600), m = Math.floor(s / 60) % 60, sec = s % 60;
	const tenth = Math.floor(ms / 100) % 10;
	return (h ? h + ":" + String(m).padStart(2, "0") : m) + ":" + String(sec).padStart(2, "0") + (h ? "" : "." + tenth);
}

function delta(ms) {
	if (ms == null) return "";
	const sign = ms <= 0 ? "−" : "+";
	const s = Math.abs(ms) / 1000;
	const text = s >= 60 ? Math.floor(s / 60) + ":" + String(Math.floor(s % 60)).padStart(2, "0") : s.toFixed(1);
	return `<span class="${ms <= 0 ? "ahead" : "behind"}">${sign}${text}</span>`;
}

/** Times run on this machine's clock between pushes, from the epoch stamps the mod sends. */
function elapsed(z) {
	if (!z || !z.started) return 0;
	return (z.ended ? z.endEpochMs : Date.now()) - z.zeroEpochMs;
}

function roundElapsed(z) {
	if (!z || !z.roundStartEpochMs) return 0;
	return (z.ended ? z.endEpochMs : Date.now()) - z.roundStartEpochMs;
}

const views = {
	stats() {
		const z = state.zombies;
		if (!z) return `<div class="panel waiting">Waiting for a Zombies game</div>`;
		const a = z.accuracy, s = z.survival;
		return `<div class="panel strip">
			<div class="cell lead"><span class="label">Round</span><span class="num round">${z.round || "–"}<span class="sub">${esc(z.map)}</span></span></div>
			<div class="cell lead"><span class="label">Time</span><span class="num" data-tick="game">${clock(elapsed(z))}</span></div>
			<div class="cell"><span class="label">Accuracy</span><span class="num">${pct(a.hits, a.shots)}</span></div>
			<div class="cell"><span class="label">Headshots</span><span class="num">${pct(a.headshots, a.hits)}</span></div>
			<div class="cell"><span class="label">Gold</span><span class="num gold">${num(z.gold.earned)}</span></div>
			<div class="cell"><span class="label">Downs · Revives</span><span class="num">${s.downs} · ${s.revivesGiven}</span></div>
		</div>`;
	},

	splits() {
		const z = state.zombies;
		if (!z) return `<div class="panel waiting">Waiting for a Zombies game</div>`;
		const rows = z.splits.slice(-7).map(sp =>
			`<li><span class="label">R${sp.round}</span><span class="num">${clock(sp.ms)}</span><span class="delta">${delta(sp.deltaMs)}</span></li>`);
		if (!z.ended && z.round) {
			rows.push(`<li class="live"><span class="label round">R${z.round}</span><span class="num" data-tick="round">${clock(roundElapsed(z))}</span><span></span></li>`);
		}
		const best = z.pb ? `Best R${z.pb.bestRound}` : "No best yet";
		return `<div class="panel splits">
			<header><span class="label">${esc(z.map)} · ${esc(z.difficulty)}</span><span class="label">${best}</span></header>
			<ol>${rows.join("") || `<li><span class="label">Round 1 starts soon</span></li>`}</ol>
			<footer><span class="label">Total</span><span class="num" data-tick="game">${clock(elapsed(z))}</span></footer>
		</div>`;
	},

	weapons() {
		const z = state.zombies;
		if (!z || !z.accuracy.byWeapon.length) return `<div class="panel waiting">No shots yet</div>`;
		const rows = z.accuracy.byWeapon.slice().sort((a, b) => b.shots - a.shots).map(w => `
			<div class="bar-row">
				<span>${esc(w.name)} <span class="label">${w.shots} shots</span></span>
				<span class="num">${pct(w.hits, w.shots)}</span>
				<div class="bar"><i style="width:${w.shots ? w.hits * 100 / w.shots : 0}%"></i></div>
				<div class="bar"><i class="head" style="width:${w.hits ? w.headshots * 100 / w.hits : 0}%"></i></div>
			</div>`);
		return `<div class="panel weapons"><h2>Accuracy, then headshots, per gun</h2>${rows.join("")}</div>`;
	},

	session() {
		const s = state.session;
		if (!s) return `<div class="panel waiting">No games yet</div>`;
		return `<div class="panel session"><h2>Tonight</h2><div class="grid">
			<div><span class="label">Games</span><span class="num">${s.games}</span></div>
			<div><span class="label">Best round</span><span class="num round">${s.bestRound || "–"}</span></div>
			<div><span class="label">Accuracy</span><span class="num">${pct(s.hits, s.shots)}</span></div>
			<div><span class="label">Gold</span><span class="num gold">${num(s.gold)}</span></div>
			<div><span class="label">Revives</span><span class="num">${s.revives}</span></div>
			<div><span class="label">Clips</span><span class="num">${s.clips}</span></div>
		</div></div>`;
	},

	recap() {
		const z = state.zombies;
		if (!z || !z.ended) return "";
		const a = z.accuracy, s = z.survival, g = z.gold;
		const longest = Math.max(1, ...z.splits.map(sp => sp.ms));
		const slowest = z.splits.reduce((best, sp) => sp.ms > (best?.ms ?? -1) ? sp : best, null);
		const bars = z.splits.map(sp => `<i class="${sp === slowest ? "best" : ""}" style="height:${Math.max(3, sp.ms * 100 / longest)}%" title="R${sp.round}"></i>`).join("");
		const guns = a.byWeapon.slice().sort((x, y) => y.shots - x.shots).slice(0, 4).map(w => `
			<div class="bar-row"><span>${esc(w.name)}</span><span class="num">${pct(w.hits, w.shots)}</span>
			<div class="bar"><i style="width:${w.shots ? w.hits * 100 / w.shots : 0}%"></i></div></div>`).join("") || `<span class="label">No shots tracked</span>`;
		const result = z.won ? "Won" : `Round ${z.round}`;
		return `<div class="panel recap" id="recap">
			<div class="head">
				<div><div class="map">${esc(z.map)} · ${esc(z.difficulty)}${z.newBest ? ` · <span class="round">New best</span>` : ""}</div><div class="result">${result}</div></div>
				<div class="time"><div class="label">Time</div><div class="num">${clock(elapsed(z))}</div></div>
			</div>
			<div class="kpis">
				<div><span class="label">Accuracy</span><span class="num">${pct(a.hits, a.shots)}</span></div>
				<div><span class="label">Headshots</span><span class="num">${pct(a.headshots, a.hits)}</span></div>
				<div><span class="label">Gold earned</span><span class="num gold">${num(g.earned)}</span></div>
				<div><span class="label">Downs</span><span class="num">${s.downs}</span></div>
				<div><span class="label">Revives</span><span class="num">${s.revivesGiven}</span></div>
			</div>
			<div class="body">
				<section><h2>Round times${slowest ? `, slowest R${slowest.round} ${clock(slowest.ms)}` : ""}</h2><div class="rounds">${bars}</div></section>
				<section><h2>Guns</h2>${guns}</section>
			</div>
			<div class="foot"><span>${esc(z.player || "")}</span><span>Rain's Hypixel Stream Kit</span></div>
		</div>`;
	},

	clips() {
		return `<div class="panel toast" id="toast"><span class="dot"></span><div><div class="what" id="toast-what"></div><div class="why" id="toast-why"></div></div></div>`;
	},
};

let recapShownFor = null;

function render() {
	const html = (views[view] || views.stats)();
	if (view === "clips") {
		if (!document.getElementById("toast")) root.innerHTML = html;
		return;
	}
	root.innerHTML = html;
	if (view === "recap") {
		const z = state.zombies, card = document.getElementById("recap");
		if (!card) return;
		const hold = Number(params.get("hold") ?? 30);
		const age = Date.now() - (z.endEpochMs || 0);
		if (hold === 0 || age < hold * 1000) {
			requestAnimationFrame(() => card.classList.add("show"));
			if (hold > 0 && recapShownFor !== z.endEpochMs) {
				recapShownFor = z.endEpochMs;
				setTimeout(() => document.getElementById("recap")?.classList.remove("show"), hold * 1000 - age);
			}
		}
	}
}

let toastTimer;
function toast(clip) {
	if (view !== "clips") return;
	const el = document.getElementById("toast");
	document.getElementById("toast-what").textContent = clip.error ? "Clip failed" : "Clip saved";
	document.getElementById("toast-why").textContent = clip.error || (clip.labels || []).join(" · ");
	el.classList.add("show");
	clearTimeout(toastTimer);
	toastTimer = setTimeout(() => el.classList.remove("show"), 6000);
}

setInterval(() => {
	const z = state.zombies;
	document.querySelectorAll("[data-tick]").forEach(el => {
		el.textContent = clock(el.dataset.tick === "round" ? roundElapsed(z) : elapsed(z));
	});
}, 100);

function connect() {
	const events = new EventSource("/api/events");
	events.addEventListener("state", e => { state = JSON.parse(e.data); render(); });
	events.addEventListener("clip", e => toast(JSON.parse(e.data)));
	events.onerror = () => { events.close(); setTimeout(connect, 2000); };
}

if (params.has("demo")) {
	// Sample values to place and size the sources in OBS before a game.
	fetch("/assets/demo.json").then(r => r.json()).then(d => {
		const z = d.zombies, now = Date.now();
		z.zeroEpochMs = now - z.elapsedMs;
		z.roundStartEpochMs = now - z.roundElapsedMs;
		if (view === "recap") {
			z.ended = true;
			z.endEpochMs = now;
		}
		state = d;
		render();
		if (view === "clips") toast(d.clip);
	});
} else {
	connect();
}
render();
