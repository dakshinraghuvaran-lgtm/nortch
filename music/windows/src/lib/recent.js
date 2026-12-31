/* What was played or added lately, day by day; and which spellings are one singer. (Android: words/Recent.kt.) */
import { plain } from "./words.js";
import { singers } from "./wrapped.js";

const midnight = (at) => new Date(at).setHours(0, 0, 0, 0);
/** What a day is called: Today, Yesterday, Monday, 12 December. */
export function dayTitle(at, now = Date.now()) {
  // (Rounded: where the clock changes, a day isn't always 24 hours.)
  const days = Math.round((midnight(now) - midnight(at)) / 864e5), d = new Date(at);
  if (days <= 0) return "Today";
  if (days === 1) return "Yesterday";
  if (days < 7) return d.toLocaleDateString("en-GB", { weekday: "long" });
  return d.toLocaleDateString("en-GB", { day: "numeric", month: "long", ...(d.getFullYear() !== new Date(now).getFullYear() && { year: "numeric" }) });
}
/** Plays (newest first) as days: [name, [{ song, at, times }]]. A song played again on the same day is there once. */
export function playedDays(plays, known, now = Date.now(), most = 400) {
  const out = new Map();
  let n = 0;
  for (const p of plays) {
    if (!known(p.song)) continue;
    if (++n > most) break;
    const name = dayTitle(p.at, now), day = out.get(name) || out.set(name, new Map()).get(name), was = day.get(p.song);
    if (was) was.times++; else day.set(p.song, { song: p.song, at: p.at, times: 1 });
  }
  return [...out].map(([name, day]) => [name, [...day.values()]]);
}
export function addedDays(songs, now = Date.now(), most = 400) {
  const out = new Map();
  for (const s of [...songs].sort((a, b) => (b.at || 0) - (a.at || 0)).slice(0, most)) { const name = dayTitle(s.at || 0, now); (out.get(name) || out.set(name, []).get(name)).push(s); }
  return [...out];
}

const keys = new Map();
/** "A.R. Rahman", "A. R. Rahman" and "AR Rahman" are one singer. */
export function who(name) {
  if (!keys.has(name)) keys.set(name, plain(name).replaceAll(" ", "") || name);
  return keys.get(name);
}
export const sings = (artist, name) => { const k = who(name); return singers(artist).some((a) => who(a) === k); };
/** The way most songs write each singer (by `who`). */
export function spellings(artists) {
  const seen = new Map();
  for (const a of artists) for (const s of singers(a)) { const m = seen.get(who(s)) || seen.set(who(s), new Map()).get(who(s)); m.set(s, (m.get(s) || 0) + 1); }
  return new Map([...seen].map(([k, m]) => [k, [...m].sort((a, b) => b[1] - a[1] || b[0].length - a[0].length || (a[0] < b[0] ? -1 : 1))[0][0]]));
}

/** A note that's only hearts. It floats up on the other one's screen. */
export const HEART = "\u2665";
export const hearty = (text) => !!text && [...text].every((c) => c === HEART);
