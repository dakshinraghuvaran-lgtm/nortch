/* Lists the app makes by itself: mixes, Blend, listening time. (The Android app: words/Mix.kt.) */
import { counts, singers } from "./wrapped.js";

const DAY = 864e5;
const local = (at) => at - new Date(at).getTimezoneOffset() * 60000;
/** "2026-12-27" */
export const dayName = (at) => new Date(local(at)).toISOString().slice(0, 10);

/** What someone likes, from what they played: { ms, artists: {name: ms}, songs: {id: ms} }, the most first. */
export function tasteOf(plays, song, since = 0) {
  const artists = {}, songs = {};
  let ms = 0;
  for (const p of plays) {
    const s = song[p.song];
    if (p.at < since || !s) continue;
    ms += p.ms;
    songs[p.song] = (songs[p.song] || 0) + p.ms;
    for (const a of new Set(singers(s.artist))) artists[a] = (artists[a] || 0) + p.ms;
  }
  const most = (o, n) => Object.fromEntries(Object.entries(o).sort((a, b) => b[1] - a[1]).slice(0, n));
  return { ms, artists: most(artists, 60), songs: most(songs, 100) };
}

/** Listening time a day: { "2026-12-27": ms } */
export function daysOf(plays) {
  const d = {};
  for (const p of plays) d[dayName(p.at)] = (d[dayName(p.at)] || 0) + p.ms;
  return d;
}
/** The last `n` days, oldest first: [{ day, at, ms }], and their sum. */
export function lastDays(days, n, now = Date.now()) {
  const list = Array.from({ length: n }, (_, i) => { const at = now - (n - 1 - i) * DAY, day = dayName(at); return { day, at, ms: days?.[day] || 0 }; });
  return { list, ms: list.reduce((s, x) => s + x.ms, 0) };
}

/** Numbers that look random but are the same all day. */
export function dice(seed) {
  let h = 2166136261;
  for (const c of String(seed)) h = Math.imul(h ^ c.charCodeAt(0), 16777619);
  return () => { h = Math.imul(h ^ (h >>> 15), h | 1); h ^= h + Math.imul(h ^ (h >>> 7), h | 61); return ((h ^ (h >>> 14)) >>> 0) / 4294967296; };
}

/** How much a song suits a taste: 0 (not at all) to 1.6. */
export function suits(t) {
  const topSong = Math.max(1, ...Object.values(t.songs || {})), topArtist = Math.max(1, ...Object.values(t.artists || {}));
  return (s) => (t.songs?.[s.id] || 0) / topSong + 0.6 * Math.max(0, ...singers(s.artist).map((a) => (t.artists?.[a] || 0) / topArtist));
}
/** The best of `scored` [[score, song, who]], at most `each` of one singer. */
export function best(scored, n, each) {
  const used = {}, out = [];
  for (const x of scored.sort((a, b) => b[0] - a[0])) {
    const who = singers(x[1].artist)[0] || "";
    if ((used[who] = (used[who] || 0) + 1) > each) continue;
    out.push(x);
    if (out.length === n) break;
  }
  return out;
}

/**
 * One playlist from several people's tastes. What they both like comes first; each song says whose
 * taste it's from (`who`: their number in `tastes`, or -1 when it's everyone's).
 */
export function blend(tastes, songs, seed, n = 50) {
  const rnd = dice(seed), fit = tastes.map(suits);
  const scored = [];
  for (const s of songs) {
    const each = fit.map((f) => f(s)), top = Math.max(...each), low = Math.min(...each), r = rnd();
    if (top <= 0) continue;
    scored.push([low * 1.5 + each.reduce((a, b) => a + b, 0) / each.length + r * 0.2, s, low > top * 0.35 ? -1 : each.indexOf(top)]);
  }
  return best(scored, n, 6).map(([, song, who]) => ({ song, who }));
}

/** Songs to start with right now: ones you like and ones near them, not what was just on. Others every few hours. */
export function picks({ songs, song, plays, liked }, now = Date.now(), n = 20) {
  if (songs.length < 8) return [];
  const fit = suits(tasteOf(plays, song, now - 45 * DAY)), just = new Set(plays.filter((p) => p.at > now - 3 * 36e5).map((p) => p.song));
  const r = dice("picks" + Math.floor(now / (6 * 36e5)));
  return best(songs.map((s) => [fit(s) * 0.8 + (liked[s.id] ? 0.3 : 0) + r() * 0.8 - (just.has(s.id) ? 0.7 : 0), s]), n, 3).map((x) => x[1]);
}

/** Playlists made for you, new every day: [{ id, name, sub, songs }] */
export function mixes({ songs, song, plays, liked }, now = Date.now()) {
  if (songs.length < 12) return [];
  const day = dayName(now), t = tasteOf(plays, song, now - 60 * DAY), fit = suits(t), out = [];
  const add = (id, name, sub, list) => list.length > 5 && out.push({ id, name, sub, songs: list });
  if (t.ms > 0) {
    const r = dice("daily" + day);
    add("daily", "Daily mix", "Your favourites and what's near them", best(songs.map((s) => [fit(s) + (liked[s.id] ? 0.3 : 0) + r() * 0.8, s]), 40, 6).map((x) => x[1]));
  }
  const lately = new Set(plays.filter((p) => p.at > now - 21 * DAY).map((p) => p.song)), ever = new Set(plays.map((p) => p.song));
  const r1 = dice("again" + day), r2 = dice("fresh" + day);
  add("again", "Hello again", "Ones you like and haven't played for a while", songs.filter((s) => !lately.has(s.id) && (liked[s.id] || ever.has(s.id))).map((s) => [r1(), s]).sort((a, b) => a[0] - b[0]).slice(0, 40).map((x) => x[1]));
  add("fresh", "Not played yet", "In your cloud, new to you", best(songs.filter((s) => !ever.has(s.id)).map((s) => [fit(s) + r2(), s]), 40, 5).map((x) => x[1]));
  for (const a of Object.keys(t.artists).slice(0, 4)) {
    const own = songs.filter((s) => singers(s.artist).includes(a)), r = dice(a + day);
    if (own.length < 4) continue;
    const near = new Set(own.flatMap((s) => [...singers(s.artist), s.album].filter(Boolean)));
    add("by:" + a, `${a} mix`, "And others like it", [...own.map((s) => [1 + r(), s]), ...songs.filter((s) => !own.includes(s) && (near.has(s.album) || singers(s.artist).some((x) => near.has(x)))).map((s) => [r() * 1.5, s])].sort((x, y) => y[0] - x[0]).slice(0, 40).map((x) => x[1]));
  }
  return out;
}
export { counts };
