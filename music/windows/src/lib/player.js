/* Plays the songs: two players take turns, so the next song is ready before this one ends. */
import * as Q from "./queue.js";
import { store, kept, keep, prefs, toast } from "./store.js";
import { cloud, played, playingNow } from "./cloud.js";
import { fileOf, coverUrl, saved } from "./files.js";

export const queue = kept("queue", Q.empty);
/** ms: where in the song; length; on: playing; wait: getting the song. */
export const deck = store({ ms: 0, length: 0, on: false, wait: false, volume: +(localStorage.getItem("nm.volume") ?? 1), sleep: null });

const make = () => { const a = new Audio(); a.preload = "auto"; return { a, id: null, url: null }; };
let A = make(), B = make();
let fading = null;
let start = +(localStorage.getItem("nm.at") || 0); // where the last song was left

const songOf = (id) => cloud.get().song[id];
export const current = () => songOf(queue.get().now);
/** How loud song `id` plays: ears aren't linear, and loud songs are turned down to match the rest. */
const loud = (v, id = A.id) => v * v * (prefs.get().level ? Math.min(1, 10 ** ((-14 - (songOf(id)?.loud || -11)) / 20)) : 1);

/* ---------- equalizer ---------- */

const BANDS = [60, 230, 910, 3600, 14000];
/** dB for each band. */
export const EQ = { flat: ["Off", [0, 0, 0, 0, 0]], bass: ["More bass", [6, 4, 0, 0, 1]], voice: ["Clear voices", [-3, 0, 4, 3, 0]], bright: ["Bright", [0, 0, 0, 3, 5]], party: ["Party", [5, 2, -1, 2, 4]], soft: ["Soft night", [1, 1, 0, -3, -5]] };
let eq = null;
/** Made the first time it's needed: without it the sound goes straight out. */
function equal() {
  const [, db] = EQ[prefs.get().eq] || EQ.flat;
  if (!eq && !db.some(Boolean)) return;
  if (!eq) {
    const c = new AudioContext({ latencyHint: "playback" });
    const f = BANDS.map((hz, i) => new BiquadFilterNode(c, { type: i ? (i === 4 ? "highshelf" : "peaking") : "lowshelf", frequency: hz, Q: 0.9 }));
    // Room for what's boosted, so it doesn't crackle.
    const room = new GainNode(c);
    [room, ...f].reduce((a, b) => a.connect(b)).connect(c.destination);
    for (const p of [A, B]) c.createMediaElementSource(p.a).connect(room);
    eq = { c, f, room };
  }
  eq.room.gain.value = 10 ** (-Math.max(0, ...db) / 20);
  eq.f.forEach((n, i) => { n.gain.value = db[i]; });
  if (eq.c.state === "suspended") eq.c.resume().catch(() => {});
}
{ let was = ""; prefs.sub(() => { const { eq: e, level } = prefs.get(), k = e + level; if (k !== was) { was = k; equal(); if (!fading) A.a.volume = loud(deck.get().volume); } }); }

/* ---------- listening time (Wrapped) ---------- */

let heard = null; // { song, at, ms }
const flush = () => {
  if (heard && heard.ms >= 5000 && songOf(heard.song)) played(heard);
  heard = null;
  localStorage.removeItem("nm.heard");
};
/** What was playing when the app was closed. */
export function leftover() {
  try {
    const h = JSON.parse(localStorage.getItem("nm.heard"));
    if (h?.ms >= 5000) played(h);
  } catch { /* nothing */ }
  localStorage.removeItem("nm.heard");
}
let last = 0, told = 0;
function tick() {
  const now = performance.now();
  const step = Math.min(now - last, 1500);
  last = now;
  const id = queue.get().now;
  if (A.a.paused || !id || A.id !== id) return;
  if (heard?.song !== id) { flush(); heard = { song: id, at: Date.now(), ms: 0 }; }
  heard.ms += step;
  const ms = A.a.currentTime * 1000;
  deck.set({ ms });
  if (Date.now() - told > 5000) {
    told = Date.now();
    keep("heard", heard);
    localStorage.setItem("nm.at", ms);
  }
  const s = deck.get().sleep;
  if (s?.at && Date.now() > s.at) { deck.set({ sleep: null }); pause(); toast("Sleep timer: paused. Good night."); }
  // The next song in time, and the crossfade.
  const left = A.a.duration - A.a.currentTime;
  if (left < 40) ready();
  const fade = prefs.get().fade;
  if (fade && left < fade && !fading && A.a.duration > fade * 3 && B.id && B.id === Q.peek(queue.get(), true) && !deck.get().sleep?.end) turn(true, fade);
}
setInterval(tick, 250);

/* ---------- loading ---------- */

async function load(p, id) {
  if (p.id === id) return true;
  const song = songOf(id);
  if (!song) return false;
  const blob = await fileOf(song);
  if (p.url) URL.revokeObjectURL(p.url);
  p.url = URL.createObjectURL(blob);
  p.id = id;
  p.a.src = p.url;
  return true;
}
let preparing = null;
async function ready() {
  const id = Q.peek(queue.get(), true);
  if (!id || id === B.id || id === preparing || id === queue.get().now) return;
  preparing = id;
  try { await load(B, id); } catch { /* asked again when it's its turn */ }
  preparing = null;
}

let asked = 0;
async function play(id, from = 0) {
  const mine = ++asked;
  endFade();
  equal();
  if (B.id === id) [A, B] = [B, A];
  B.a.pause();
  if (A.id !== id) A.a.pause();
  const song = songOf(id);
  deck.set({ ms: from, length: song?.ms || 0, wait: A.id !== id, on: true });
  show();
  try {
    if (!(await load(A, id))) return;
    if (mine !== asked) return;
    A.a.currentTime = from / 1000;
    A.a.volume = loud(deck.get().volume);
    last = performance.now();
    if (deck.get().on) await A.a.play();
    deck.set({ wait: false });
    playingNow(id, from, deck.get().on);
    ready();
  } catch (e) {
    if (mine !== asked || e.name === "AbortError") return;
    console.warn(e);
    deck.set({ wait: false, on: false });
    if (e.name === "NotAllowedError") return;
    const offline = !navigator.onLine || e.message === "Failed to fetch";
    toast(offline ? `"${song?.title}" isn't downloaded, and there's no internet.` : e.status === 404 ? `The file of "${song?.title}" is missing in the cloud.` : `"${song?.title}" can't be played right now.`);
    // Offline: on to the next song that's here.
    if (offline) {
      let q = queue.get();
      for (let i = 0; i < 300; i++) { q = Q.next(q); if (!q.now) return; if (saved.get()[q.now]) { queue.set(q); play(q.now); return; } }
    }
  }
}

/** This song is over: the next one takes its place. `fade`: over so many seconds. */
function turn(auto, fade = 0) {
  if (auto && deck.get().sleep?.end) {
    deck.set({ sleep: null, on: false, ms: 0 });
    flush();
    A.a.pause();
    A.a.currentTime = 0;
    toast("Sleep timer: paused after that song. Good night.");
    return;
  }
  const q = Q.next(queue.get(), auto);
  flush();
  if (!q.now) {
    // The end: ready to start over.
    const first = queue.get().order[0];
    queue.set({ i: 0, now: first ?? null });
    deck.set({ on: false, ms: 0 });
    A.a.pause();
    if (first) load(A, first).catch(() => {});
    show();
    return;
  }
  const same = q.now === queue.get().now;
  queue.set(q);
  if (same) { A.a.currentTime = 0; A.a.play(); return; }
  if (fade && B.id === q.now) {
    const old = A;
    [A, B] = [B, A];
    A.a.currentTime = 0;
    A.a.volume = 0;
    A.a.play();
    const t0 = performance.now();
    fading = setInterval(() => {
      const x = Math.min(1, (performance.now() - t0) / (fade * 1000));
      A.a.volume = loud(deck.get().volume) * Math.sin((x * Math.PI) / 2);
      old.a.volume = loud(deck.get().volume, old.id) * Math.cos((x * Math.PI) / 2);
      if (x === 1) endFade();
    }, 40);
    deck.set({ ms: 0, length: songOf(q.now)?.ms || 0, on: true });
    show();
    playingNow(q.now, 0, true);
    setTimeout(ready, 500 + fade * 1000);
  } else play(q.now);
}
function endFade() {
  if (!fading) return;
  clearInterval(fading);
  fading = null;
  B.a.pause();
  A.a.volume = loud(deck.get().volume);
}
for (const p of [A, B]) {
  p.a.onended = () => p === A && turn(true);
  p.a.ondurationchange = () => p === A && Number.isFinite(p.a.duration) && deck.set({ length: p.a.duration * 1000 });
  // (Paused from outside: headphones pulled out, another app.)
  p.a.onpause = () => p === A && !p.a.ended && deck.get().on && !deck.get().wait && deck.set({ on: false });
}

/* ---------- buttons ---------- */

/** Plays a list from `id`. from: { label, view } where it's from. */
export function playList(ids, id, from) {
  alone();
  const here = ids.filter(songOf);
  if (!here.length) return;
  flush();
  queue.set(Q.begin(queue.get(), here, id, from));
  play(queue.get().now);
}
export function pause() {
  deck.set({ on: false });
  endFade();
  A.a.pause();
  localStorage.setItem("nm.at", A.a.currentTime * 1000);
  playingNow(queue.get().now, A.a.currentTime * 1000, false);
  show();
}
export function toggle() {
  alone();
  const id = queue.get().now;
  if (!id) {
    const all = cloud.get().songs.map((s) => s.id);
    return playList(all, null, { label: "All songs", view: { at: "library" } });
  }
  if (deck.get().on) return pause();
  play(id, A.id === id ? A.a.currentTime * 1000 : deck.get().ms || start);
  start = 0;
}
export const skip = () => { alone(); if (queue.get().now) { flush(); turn(false); } };
export function previous() {
  alone();
  if (A.a.currentTime > 4 || !queue.get().now) return seek(0);
  flush();
  queue.set(Q.back(queue.get()));
  play(queue.get().now);
}
export function seek(ms, by) {
  if (by !== "along") alone();
  endFade();
  const id = queue.get().now;
  if (A.id === id) { A.a.currentTime = ms / 1000; deck.set({ ms }); if (deck.get().on) playingNow(id, ms, true); } else { deck.set({ ms }); start = ms; }
  show();
}
export function setVolume(v) {
  const volume = Math.max(0, Math.min(1, v));
  localStorage.setItem("nm.volume", volume);
  deck.set({ volume });
  if (!fading) A.a.volume = loud(volume);
}
export const shuffle = (on) => { queue.set(Q.setShuffle(queue.get(), on)); B.id = null; ready(); };
export const repeat = () => { const r = { off: "all", all: "one", one: "off" }[queue.get().repeat]; queue.set({ repeat: r }); };
export function addNext(ids) { queue.set({ extra: [...ids, ...queue.get().extra] }); toast(ids.length > 1 ? `${ids.length} songs play next.` : "Plays next."); if (!queue.get().now) skipTo(ids[0]); }
export function addLast(ids) { queue.set({ extra: [...queue.get().extra, ...ids] }); toast(ids.length > 1 ? `${ids.length} songs added to the queue.` : "Added to the queue."); }
export const dropExtra = (i) => queue.set({ extra: queue.get().extra.filter((_, j) => j !== i) });
export const clearExtra = () => queue.set({ extra: [] });
/** A song from the queue screen. */
export function skipTo(id, extra = false) {
  alone();
  const q = queue.get();
  flush();
  if (extra) { const i = q.extra.indexOf(id); queue.set({ now: id, extra: q.extra.slice(i + 1) }); }
  else { const i = q.order.indexOf(id, q.i + 1); queue.set(i >= 0 ? { now: id, i } : { now: id, order: [id], source: [id], i: 0 }); }
  play(id);
}
/** Minutes, "end" (after this song) or null. */
export function sleepIn(m) {
  deck.set({ sleep: m === "end" ? { end: true } : m ? { at: Date.now() + m * 60000 } : null });
  toast(m === "end" ? "Pausing after this song." : m ? `Pausing in ${m} minutes.` : "Sleep timer off.");
}
/** Carry on from where another device is. */
export function takeOver(now) {
  alone();
  const all = cloud.get().songs.map((s) => s.id);
  flush();
  queue.set(Q.begin({ ...queue.get(), shuffle: false }, all, now.song, { label: "All songs", view: { at: "library" } }));
  play(now.song, now.ms);
}

/* ---------- listening together: this app does what a friend's does ---------- */

/** deck.along: the friend's id. Touching the player yourself ends it. */
export function follow(id) {
  deck.set({ along: id });
  heardOf = 0;
  keepUp();
}
const alone = () => deck.get().along && deck.set({ along: null });
let heardOf = 0;
function keepUp() {
  const { along } = deck.get();
  const f = along && cloud.get().members.find((m) => m.id === along), now = f?.now;
  if (!now || now.at === heardOf) return;
  heardOf = now.at;
  if (!songOf(now.song)) return;
  const at = now.ms + (now.on ? Math.max(0, Math.min(90000, Date.now() - now.at)) : 0);
  if (queue.get().now !== now.song) {
    flush();
    queue.set(Q.begin({ ...queue.get(), shuffle: false, extra: [] }, [now.song], now.song, { label: `${f.name}, together`, view: { at: "friends" } }));
    if (now.on) play(now.song, at); else deck.set({ on: false, ms: at });
  } else if (now.on !== deck.get().on) now.on ? play(now.song, at) : pause();
  else if (now.on && Math.abs(A.a.currentTime * 1000 - at) > 3500) seek(at, "along");
}
cloud.sub(keepUp);

/* ---------- Windows' media keys and flyout (and the Nortch) ---------- */

async function show() {
  const m = navigator.mediaSession;
  if (!m) return;
  const s = current();
  if (!s) { m.metadata = null; return; }
  if (m.metadata?.title !== s.title || m.metadata?.artist !== s.artist) m.metadata = new MediaMetadata({ title: s.title, artist: s.artist, album: s.album });
  m.playbackState = deck.get().on ? "playing" : "paused";
  const length = A.a.duration;
  if (A.id === s.id && Number.isFinite(length)) try { m.setPositionState({ duration: length, position: Math.min(A.a.currentTime, length), playbackRate: 1 }); } catch { /* not ready */ }
  const url = await coverUrl(s.cover).catch(() => null);
  if (url && current()?.id === s.id && !m.metadata?.artwork?.length) m.metadata = new MediaMetadata({ title: s.title, artist: s.artist, album: s.album, artwork: [{ src: url, sizes: "512x512", type: "image/jpeg" }] });
}
deck.sub((() => { let was; return () => { const k = `${deck.get().on}${deck.get().length}`; if (k !== was) { was = k; show(); } }; })());
const keys = { play: () => !deck.get().on && toggle(), pause: () => deck.get().on && pause(), nexttrack: skip, previoustrack: previous, seekto: (d) => seek(d.seekTime * 1000) };
for (const [k, f] of Object.entries(keys)) try { navigator.mediaSession?.setActionHandler(k, f); } catch { /* not there */ }

// Others see what's playing; and it can be carried on elsewhere.
setInterval(() => deck.get().on && playingNow(queue.get().now, A.a.currentTime * 1000, true), 45000);
addEventListener("pagehide", () => { if (heard) keep("heard", heard); localStorage.setItem("nm.at", A.a.currentTime * 1000); });
// Songs that are gone from the library.
cloud.sub(() => { const { loaded, songs } = cloud.get(); if (loaded && songs.length) { const q = queue.get(), w = Q.without(q, songOf); if (w !== q) queue.set(w); } });
if (start) deck.set({ ms: start });
