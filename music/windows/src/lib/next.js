/*
 * What 3.0 adds up: songs like these, playlists that fill themselves, listening stats, badges,
 * doubles, and the guessing game. (Android: words/Next.kt; both are checked with
 * music/cloud/next-check.json.)
 */
import { best, dayName, daysOf, dice, suits, tasteOf } from "./mix.js";
import { counts, singers } from "./wrapped.js";
import { ears, sound } from "./bring.js";
import { plain } from "./words.js";

const DAY = 864e5;

/** Songs like `seeds` (the last ones played), for when a list is over. `skip`: ones that were just on. */
export function radio(seeds, { songs, song, plays }, key, n = 25, skip = new Set()) {
  const who = new Set(seeds.flatMap((s) => singers(s.artist))), album = new Set(seeds.map((s) => s.album).filter(Boolean)), genre = new Set(seeds.map((s) => plain(s.genre)).filter(Boolean));
  const years = seeds.map((s) => s.year).filter(Boolean), year = years.length ? years.reduce((a, b) => a + b, 0) / years.length : 0;
  const own = new Set(seeds.map((s) => s.id)), r = dice(key), fit = suits(tasteOf(plays, song));
  const scored = [];
  for (const s of songs) {
    const x = r();
    if (own.has(s.id) || skip.has(s.id)) continue;
    scored.push([(singers(s.artist).some((a) => who.has(a)) ? 1 : 0) + (album.has(s.album) ? 0.5 : 0) + (genre.has(plain(s.genre)) ? 0.5 : 0) + (year && s.year && Math.abs(s.year - year) <= 3 ? 0.25 : 0) + fit(s) * 0.3 + x * 0.7, s]);
  }
  return best(scored, n, 6).map((x) => x[1]);
}

/** What a playlist that fills itself can ask for. `days`: added in the last so many; `played`: any | never | often. */
export const RULE = { who: "", genre: "", from: 0, to: 0, liked: false, days: 0, played: "any", order: "new", max: 100 };
export function smart(rule, { songs, plays, liked }, now = Date.now()) {
  const r = { ...RULE, ...rule }, who = plain(r.who), genre = plain(r.genre), n = {};
  const len = Object.fromEntries(songs.map((s) => [s.id, s.ms]));
  for (const p of plays) if (counts(p.ms, len[p.song])) n[p.song] = (n[p.song] || 0) + 1;
  let list = songs.filter((s) => (!who || plain(s.artist).includes(who)) && (!genre || plain(s.genre).includes(genre)) && (!r.from || s.year >= r.from) && (!r.to || (s.year && s.year <= r.to))
    && (!r.liked || liked[s.id]) && (!r.days || s.at > now - r.days * DAY) && (r.played === "any" || (r.played === "never" ? !n[s.id] : n[s.id] > 1)));
  if (r.order === "name") list.sort((a, b) => { const x = a.title.toLowerCase(), y = b.title.toLowerCase(); return x < y ? -1 : x > y ? 1 : 0; });
  else if (r.order === "plays") list.sort((a, b) => (n[b.id] || 0) - (n[a.id] || 0));
  else if (r.order === "mix") { const d = dice("mix" + dayName(now)); list = list.map((s) => [d(), s]).sort((a, b) => a[0] - b[0]).map((x) => x[1]); }
  return r.max ? list.slice(0, r.max) : list;
}
/** The songs of any playlist. */
export const songsOf = (l, v) => (l.rule ? smart(l.rule, v) : l.songs.map((id) => v.song[id]).filter(Boolean));

/* ---------- listening stats ---------- */

/** What was played between two moments. */
export function spanOf(plays, song, from, to) {
  const songs = {}, artists = {}, hours = Array(24).fill(0);
  let ms = 0, n = 0;
  for (const p of plays) {
    if (p.at < from || p.at >= to) continue;
    const s = song[p.song], c = counts(p.ms, s?.ms) ? 1 : 0;
    ms += p.ms;
    n += c;
    hours[new Date(p.at).getHours()] += p.ms;
    if (!s) continue;
    (songs[p.song] ??= { id: p.song, ms: 0, plays: 0 }).ms += p.ms;
    songs[p.song].plays += c;
    for (const a of new Set(singers(s.artist))) { (artists[a] ??= { id: a, ms: 0, plays: 0, song: p.song }).ms += p.ms; artists[a].plays += c; }
  }
  const top = (o) => Object.values(o).sort((a, b) => b.ms - a.ms || (a.id < b.id ? -1 : 1));
  return { ms, plays: n, songs: top(songs), artists: top(artists), hours };
}
/** Days in a row with music: until now (today may still come), and the most ever. */
export function streak(days, now = Date.now()) {
  const at = (d) => Math.round(Date.parse(d + "T00:00:00Z") / DAY), all = Object.entries(days).filter((d) => d[1] >= 6e4).map((d) => at(d[0])).sort((a, b) => a - b);
  let most = 0, run = 0;
  all.forEach((d, i) => { run = i && all[i - 1] === d - 1 ? run + 1 : 1; most = Math.max(most, run); });
  return { now: all.length && all.at(-1) >= at(dayName(now)) - 1 ? run : 0, best: most };
}
/** Small goals: [{ id, name, about, have, goal }]; it's yours when have >= goal. */
export function badges(plays, song) {
  const t = spanOf(plays, song, 0, Infinity), { best: row } = streak(daysOf(plays));
  const at = (a, b) => t.hours.slice(a, b).reduce((x, y) => x + y, 0) / 36e5, hrs = t.ms / 36e5, most = Math.max(0, ...t.songs.map((s) => s.plays));
  const full = t.songs.filter((s) => s.plays).length, who = t.artists.filter((s) => s.plays).length;
  return [
    ["hour", "First hour", "An hour of music", hrs, 1], ["ten", "Warmed up", "10 hours of music", hrs, 10], ["hundred", "Can't stop", "100 hours of music", hrs, 100],
    ["three", "Three in a row", "Music 3 days in a row", row, 3], ["week", "Whole week", "Music 7 days in a row", row, 7], ["month", "Every single day", "Music 30 days in a row", row, 30],
    ["again", "One more time", "The same song 25 times", most, 25], ["wide", "Explorer", "50 different songs", full, 50], ["voices", "All the voices", "25 different singers", who, 25],
    ["owl", "Night owl", "2 hours after midnight", at(0, 5), 2], ["bird", "Early bird", "2 hours before 8 in the morning", at(5, 8), 2],
  ].map(([id, name, about, have, goal]) => ({ id, name, about, have: Math.min(goal, Math.floor(have * 100) / 100), goal }));
}

/* ---------- tidying up ---------- */

// What makes a song with the same name another recording: "(Karaoke)", "- Lofi Remix", "(Hindi)", "Part 2".
const OTHER = /remix|mash-?up|lo-?fi|slow(?:ed)?|reverb|sped|speed|nightcore|\blive\b|acoustic|unplugged|instrumental|karaoke|reprise|\bcover\b|\bbgm\b|theme|\b(?:8|16)d\b|\b(?:fe)?male\b|duet|\bsad\b|\bhappy\b|\bmix\b|piano|violin|flute|tamil|telugu|hindi|malayalam|kannada|\b(?:part|pt|vol|chapter)\W*\d+/gi;
const WHOSE = /\b(?:from|feat|ft|featuring|with|prod|by)\b[^)\]]*/gi;
export function kind(title) {
  const cut = title.search(/[([]|\s[-\u2013]\s/);
  return cut < 0 ? "" : [...new Set((title.slice(cut).replace(WHOSE, " ").toLowerCase().match(OTHER) || []).map((m) => m.replace(/[^\p{L}\p{N}]/gu, "")))].sort().join(" ");
}
const who = (s) => singers(s.artist).map(plain);
/** Two files of one song: their names sound the same, the same people sing (or nobody says who), and they're as long. */
export function same(a, b) {
  const t = sound(a.title), off = Math.abs(a.ms - b.ms);
  if (!t || t !== sound(b.title) || off > 6000) return false;
  const x = new Set(who(a)), y = who(b), known = x.size > 0 && y.length > 0;
  return off <= (known && y.some((n) => x.has(n)) ? 6000 : known ? 1200 : 2500) && kind(a.title) === kind(b.title);
}
/** The one of `songs` that `s` is already, perhaps under a longer name ("Hukum Thalaivar Alappara"), or null. */
export function already(s, songs) {
  const [one] = songs.filter((x) => same(x, s)).sort((a, b) => Math.abs(a.ms - s.ms) - Math.abs(b.ms - s.ms));
  if (one) return one;
  const by = new Set(who(s)), t = sound(s.title);
  return (by.size && songs.find((x) => { const u = sound(x.title); return Math.abs(x.ms - s.ms) <= 2500 && Math.min(u.length, t.length) >= 5 && (u.startsWith(t) || t.startsWith(u)) && who(x).some((n) => by.has(n)) && kind(x.title) === kind(s.title); })) || null;
}

/** The same song more than once: [[the best copy, …the others]]. Other versions (much longer, shorter) aren't doubles. */
export function doubles(songs) {
  const by = new Map();
  for (const s of songs) { const k = sound(s.title); if (k) (by.get(k) || by.set(k, []).get(k)).push(s); }
  const out = [];
  for (const all of by.values()) {
    const left = [...all].sort((a, b) => b.bytes - a.bytes || (a.id < b.id ? -1 : 1));
    while (left.length) {
      const s = left.shift(), who = new Set(singers(s.artist).map(plain));
      const same = left.filter((x) => Math.abs(x.ms - s.ms) <= 4000 && kind(x.title) === kind(s.title) && (!x.artist || !s.artist || singers(x.artist).some((a) => who.has(plain(a)))));
      if (same.length) out.push([s, ...same]);
      for (const x of same) left.splice(left.indexOf(x), 1);
    }
  }
  return out;
}

/* ---------- a line you remember ---------- */

const heard = (t) => ears(plain(t));
/** lines: [{ t, text, en }] → what findLine needs of them. */
export const keysOf = (lines) => lines.map((l) => [heard(l.text), l.en ? heard(l.en) : ""]);
/** Which line has these words (also when they run on into the next one), or -1. Spelling doesn't matter much: "vaathi", "vathi". */
export function findLine(keys, q) {
  const k = heard(q);
  if ([...k].length < 4) return -1;
  for (const e of [0, 1]) { const i = keys.findIndex((x) => x[e].includes(k)); if (i >= 0) return i; }
  for (const e of [0, 1]) { const i = keys.findIndex((x, n) => (x[e] + (keys[n + 1]?.[e] || "")).includes(k)); if (i >= 0) return i; }
  return -1;
}

/* ---------- days for two ---------- */

const midnight = (d) => Date.parse(d + "T00:00:00Z") / DAY;
/** How many days since "2024-02-14". */
export const daysSince = (since, now = Date.now()) => (since ? midnight(dayName(now)) - midnight(since) : 0);
/** The next special day: { d: "02-14", t, left (days; 0: today), since: true when it's the day it all began }. */
export function nextDay(gift, now = Date.now()) {
  const today = dayName(now), year = +today.slice(0, 4);
  const all = [...(gift.days || []).filter((d) => d.d), ...(gift.since ? [{ d: gift.since.slice(5), t: "", since: true }] : [])];
  // (February 29 is on March 1 in other years.)
  const left = (d) => { for (const y of [year, year + 1]) { const n = Math.round(Date.UTC(y, +d.slice(0, 2) - 1, +d.slice(3)) / DAY) - midnight(today); if (n >= 0) return n; } return 0; };
  return all.map((d) => ({ ...d, left: left(d.d) })).sort((a, b) => a.left - b.left)[0] || null;
}

/* ---------- guess the song ---------- */

/** [{ song, start (ms), choices: [4 songs] }]. The wrong ones are close: the same singer or years, when there are some. */
export function quiz(pool, songs, key, n = 10) {
  const r = dice(key), pick = (l) => l.splice(Math.floor(r() * l.length), 1)[0], from = pool.filter((s) => s.ms > 40000), out = [];
  while (out.length < n && from.length) {
    const s = pick(from), who = new Set(singers(s.artist)), names = new Set([plain(s.title)]), wrong = [];
    const near = songs.filter((x) => singers(x.artist).some((a) => who.has(a))), rest = [...songs];
    while (wrong.length < 3 && near.length + rest.length) { const x = pick(near.length && wrong.length < 2 ? near : rest.length ? rest : near), t = plain(x.title); if (!names.has(t)) { names.add(t); wrong.push(x); } }
    if (wrong.length < 3) break;
    const choices = [...wrong];
    choices.splice(Math.floor(r() * 4), 0, s);
    out.push({ song: s, start: Math.round(s.ms * (0.2 + r() * 0.4)), choices });
  }
  return out;
}
/** Points for the right answer: the sooner, the more. */
export const points = (ms, all = 10000) => Math.round(500 + 500 * Math.max(0, 1 - ms / all));
