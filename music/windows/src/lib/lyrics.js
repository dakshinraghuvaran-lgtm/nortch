/*
 * Lyrics for a song: pasted ones first (they sync), else the ones found online. When there are
 * none yet, it looks again on later days.
 */
import { store, prefs } from "./store.js";
import { cloud, watchLyrics } from "./cloud.js";
import { openLyrics, spread } from "./lrc.js";
import { getting, saved } from "./files.js";
import { forgetBook } from "./find.js";
import { pickLyrics } from "../../../../src/lib/lyricsPick.js";

const call = (cmd, args) => (window.__TAURI_INTERNALS__ ? import("@tauri-apps/api/core").then((t) => t.invoke(cmd, args)) : window.__findLyrics ? window.__findLyrics(args) : Promise.reject(new Error("only in the app")));
const box = () => caches.open("nm-lyrics");
const at = (id) => `https://nortch.local/lyrics/${id}`;
const DAY = 864e5;
/** How they were found. Ones from before (only one service asked) are looked up again when the song plays. */
const WAY = 2;

/** song, state: load | found | none | offline | instrumental, shown: { synced, lines, plain, source }, mine, others, modes */
export const lyrics = store({ song: null, state: "none", shown: null });
let stop = null, found = null, mine = null, turn = 0;

export function showLyrics(song) {
  if (lyrics.get().song === (song?.id ?? null)) return;
  stop?.();
  stop = null;
  found = mine = null;
  const t = ++turn;
  lyrics.set({ song: song?.id ?? null, state: song ? "load" : "none", shown: null, mine: false, others: 0, modes: [] });
  if (!song) return;
  stop = watchLyrics(song.id, (l) => { if (t === turn) { mine = l?.body?.trim() ? l : null; put(); } });
  look(song, t);
}
async function look(song, t, fresh) {
  const c = await box();
  const old = fresh ? null : await c.match(at(song.id)).then((r) => r?.json()).catch(() => null);
  if (t !== turn) return;
  if (old) { found = old; put(); }
  // Found with timings: that's it. Else look again: nothing found after an hour, words only after 3 days.
  const good = old?.hits?.some((h) => h.synced);
  const wait = old?.hits?.length ? 3 * DAY : DAY / 24;
  if (old?.way === WAY && (good || Date.now() - old.at < wait)) return;
  if (!navigator.onLine) { if (!old) { found = { hits: [], offline: true }; put(); } return; }
  try {
    const now = await find(song, old, fresh);
    if (t === turn) { found = now; put(); }
  } catch (e) {
    console.warn("lyrics", e);
    if (t === turn && !found?.hits?.length) { found = { hits: [], offline: true }; put(); }
  }
}
async function find(song, old, fresh) {
  const got = await call("find_lyrics", { id: song.id, title: song.title, artist: song.artist, album: song.album, seconds: (song.ms || 0) / 1000 });
  if (!got.hits.length && !got.online) throw new Error("offline");
  const now = { hits: got.hits.length || !old ? got.hits : old.hits, instrumental: got.instrumental, skip: fresh || old?.way !== WAY ? 0 : old.skip || 0, way: WAY, at: Date.now() };
  await (await box()).put(at(song.id), new Response(JSON.stringify(now)));
  forgetBook();
  return now;
}

// The first good ones are shown while the slower services are still asked.
if (window.__TAURI_INTERNALS__) import("@tauri-apps/api/event").then(({ listen }) => listen("lyrics-early", ({ payload: { id, hits } }) => {
  if (lyrics.get().song !== id || found?.hits?.length || !hits.some((h) => h.synced)) return;
  found = { hits };
  put();
})).catch((e) => console.warn("lyrics", e));

// Downloaded songs get their lyrics too, so they're there without internet: one by one, without a rush.
let busy = false;
async function along() {
  if (busy) return;
  busy = true;
  try {
    const c = await box(), have = new Set((await c.keys()).map((k) => k.url));
    for (const [id, v] of Object.entries(saved.get())) {
      const s = cloud.get().song[id];
      if (!v?.keep || !s || have.has(at(id)) || !navigator.onLine) continue;
      await new Promise((ok) => setTimeout(ok, 2500));
      await find(s);
    }
  } catch (e) { console.warn("lyrics", e); }
  busy = false;
}
let wake;
if (window.__TAURI_INTERNALS__ || window.__findLyrics) getting.sub(() => { clearTimeout(wake); wake = setTimeout(along, 5000); });

function put() {
  if (mine) {
    let l = openLyrics(mine.body);
    // Only words: they move by a guess, until someone taps along.
    const guess = l.synced ? [] : spread(l.plain, song()?.ms);
    if (guess.length) l = { ...l, synced: true, lines: guess, guess: true };
    const pasted = { ...l, source: "you", script: /[\u0B80-\u0BFF]/.test(mine.body) ? "native" : "latin" };
    return lyrics.set({ state: "found", shown: late(pasted), mine: true, others: 0, modes: [] });
  }
  if (!found) return;
  const hits = found.hits.slice(found.skip || 0);
  const { shown, modes } = pickLyrics(found.skip ? hits.slice(0, 1) : hits, prefs.get().letters);
  lyrics.set({ state: shown ? "found" : found.instrumental ? "instrumental" : found.offline ? "offline" : "none", shown: late(shown), mine: false, others: found.hits.length - 1, modes });
}
let letters = prefs.get().letters;
prefs.sub(() => { if (prefs.get().letters !== letters) { letters = prefs.get().letters; put(); } });

const song = () => cloud.get().song[lyrics.get().song];
/** This file begins earlier or later than everybody else's: somebody put it right (Android: "Lyrics too early?"). */
const late = (l) => { const by = song()?.late, to = (t) => Math.max(0, t + by); return !by || !l?.synced || l.guess ? l : { ...l, lines: l.lines.map((x) => ({ ...x, t: to(x.t), ...(x.ws ? { ws: x.ws.map(to) } : {}) })) }; };
let was = 0;
cloud.sub(() => { const by = song()?.late || 0; if (by !== was) { was = by; put(); } });
/** Not the right ones: the next that was found. */
export async function another() {
  if (!found?.hits?.length) return;
  found = { ...found, skip: ((found.skip || 0) + 1) % found.hits.length };
  put();
  (await box()).put(at(lyrics.get().song), new Response(JSON.stringify(found)));
}
export function lookAgain() {
  if (!song()) return;
  found = null;
  lyrics.set({ state: "load", shown: null });
  look(song(), turn, true);
}
