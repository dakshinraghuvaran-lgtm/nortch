/* The year in music, from what was played. (The Android app has the same sums: Wrapped.kt;
 * both are checked with music/cloud/wrapped-check.json.) */

/** "Anirudh, Dhanush feat. X" -> each of them. */
export const singers = (artist) =>
  (artist || "").split(/\s*[,;]\s*|\s+(?:feat|ft)\.?\s+/i).map((s) => s.trim()).filter(Boolean);

/** A play is kept as "song|second|ms|device". */
export const packPlay = (p) => `${p.song}|${Math.round(p.at / 1000)}|${Math.round(p.ms)}|${(p.device || "").replace(/\|/g, " ")}`;
export function openPlay(s) {
  const [song, at, ms, device] = String(s).split("|");
  return song && +at > 0 && +ms >= 0 ? { song, at: +at * 1000, ms: +ms, device: device || "" } : null;
}

/** Long enough to count as "played it": half a minute, or half of a short song. */
export const counts = (ms, length) => ms >= Math.min(30000, Math.max(length || 0, 1) / 2);

const dayOf = (at, off) => Math.floor((at + off(at)) / 864e5);
const best = (map, by) => [...map.values()].sort(by);

/**
 * `plays` [{song, at, ms}], `song` id -> {title, artist, album, ms}. `off(at)`: how far local time
 * is ahead of UTC then, in ms.
 */
export function yearOf(plays, song, year, off = (at) => -new Date(at).getTimezoneOffset() * 60000) {
  const bySong = new Map(), byArtist = new Map(), byAlbum = new Map(), byDay = new Map();
  const hours = Array(24).fill(0), months = Array(12).fill(0), byGenre = new Map(), byYear = new Map(), inMonth = Array.from({ length: 12 }, () => new Map());
  let ms = 0, count = 0, first = null;
  const add = (map, key, p, n) => {
    const x = map.get(key) || { key, plays: 0, ms: 0, song: p.song, songs: new Set() };
    x.plays += n;
    x.ms += p.ms;
    x.songs.add(p.song);
    map.set(key, x);
  };
  for (const p of [...plays].sort((a, b) => a.at - b.at)) {
    const local = new Date(p.at + off(p.at));
    if (local.getUTCFullYear() !== year) continue;
    const s = song(p.song);
    const n = counts(p.ms, s?.ms) ? 1 : 0;
    ms += p.ms;
    count += n;
    first ??= n ? { song: p.song, at: p.at } : null;
    hours[local.getUTCHours()] += p.ms;
    months[local.getUTCMonth()] += p.ms;
    const day = dayOf(p.at, off);
    byDay.set(day, (byDay.get(day) || 0) + p.ms);
    if (!s) continue; // removed since: its time still counts
    add(bySong, p.song, p, n);
    for (const a of new Set(singers(s.artist))) add(byArtist, a, p, n);
    if (s.album) add(byAlbum, s.album, p, n);
    if (s.genre) add(byGenre, s.genre, p, n);
    if (s.year > 1900 && s.year <= year) byYear.set(s.year, (byYear.get(s.year) || 0) + p.ms);
    const m = inMonth[local.getUTCMonth()];
    m.set(p.song, (m.get(p.song) || 0) + p.ms);
  }
  const top = (x) => ({ key: x.key, plays: x.plays, ms: x.ms, song: x.song, songs: x.songs.size });
  const days = [...byDay.keys()].sort((a, b) => a - b);
  let streak = { days: 0, to: 0 }, run = 0;
  days.forEach((d, i) => {
    run = i && days[i - 1] === d - 1 ? run + 1 : 1;
    if (run >= streak.days) streak = { days: run, to: d * 864e5 };
  });
  // The listening age: most people love the songs of when they were 20.
  const years = [...byYear].sort((a, b) => a[0] - b[0]), dated = years.reduce((n, x) => n + x[1], 0);
  let half = 0;
  const middle = years.find((x) => (half += x[1]) * 2 >= dated)?.[0];
  const big = [...byDay].sort((a, b) => b[1] - a[1] || b[0] - a[0])[0];
  return {
    year, ms, plays: count, songs: [...bySong.values()].filter((x) => x.plays).length, artists: [...byArtist.values()].filter((x) => x.plays).length, days: days.length,
    topSongs: best(bySong, (a, b) => b.plays - a.plays || b.ms - a.ms || (a.key < b.key ? -1 : 1)).slice(0, 10).map(top),
    topArtists: best(byArtist, (a, b) => b.ms - a.ms || (a.key < b.key ? -1 : 1)).slice(0, 10).map(top),
    topAlbum: best(byAlbum, (a, b) => b.ms - a.ms || (a.key < b.key ? -1 : 1)).slice(0, 1).map(top)[0] || null,
    first, bigDay: big ? { day: big[0] * 864e5, ms: big[1] } : null, streak, hours, months,
    genres: best(byGenre, (a, b) => b.ms - a.ms || (a.key < b.key ? -1 : 1)).slice(0, 5).map((x) => [x.key, x.ms]),
    age: middle && dated * 2 > ms ? year - middle + 20 : 0,
    /** The song of each month (null: nothing played). */
    chapters: inMonth.map((m) => [...m].sort((a, b) => b[1] - a[1] || (a[0] < b[0] ? -1 : 1))[0]?.[0] || null),
    // What friends may see of it.
    share: {
      ms,
      artists: Object.fromEntries(best(byArtist, (a, b) => b.ms - a.ms).slice(0, 60).map((x) => [x.key, x.ms])),
      songs: Object.fromEntries(best(bySong, (a, b) => b.ms - a.ms).slice(0, 100).map((x) => [x.key, x.ms])),
    },
  };
}

/** How alike two years are (0–100: the time spent on each singer), and the song both played most. */
export function compare(a, b) {
  const x = a?.artists || {}, y = b?.artists || {};
  const len = (o) => Math.sqrt(Object.values(o).reduce((s, v) => s + v * v, 0));
  const dot = Object.entries(x).reduce((s, [k, v]) => s + v * (y[k] || 0), 0);
  const all = len(x) * len(y);
  let song = null, most = 0;
  for (const [id, v] of Object.entries(a?.songs || {})) {
    const both = Math.min(v, b?.songs?.[id] || 0);
    if (both > most) [song, most] = [id, both];
  }
  return { match: all ? Math.round((100 * dot) / all) : 0, song };
}

/** When you listen, in words. */
export function mood(hours) {
  const part = (a, b) => { let s = 0; for (let h = a; h !== b; h = (h + 1) % 24) s += hours[h]; return s; };
  const parts = [["Early bird", part(5, 9)], ["Daytime listener", part(9, 17)], ["Evening person", part(17, 22)], ["Night owl", part(22, 5)]];
  return parts.sort((a, b) => b[1] - a[1])[0][0];
}
