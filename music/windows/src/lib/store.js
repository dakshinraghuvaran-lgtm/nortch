import { useSyncExternalStore } from "react";

/** A small store: `get`, `set` (part of it) and `use(what)` for components. */
export function store(start) {
  let v = start;
  const subs = new Set();
  const sub = (f) => (subs.add(f), () => subs.delete(f));
  return {
    get: () => v,
    set(part) {
      v = { ...v, ...(typeof part === "function" ? part(v) : part) };
      subs.forEach((f) => f());
    },
    sub,
    use: (pick = (x) => x) => useSyncExternalStore(sub, () => pick(v)),
  };
}

const read = (k, d) => { try { return { ...d, ...JSON.parse(localStorage.getItem("nm." + k)) }; } catch { return d; } };
export const keep = (k, v) => { try { localStorage.setItem("nm." + k, JSON.stringify(v)); } catch { /* full: not worth stopping for */ } };
/** The same, and it's still there next time. */
export function kept(k, start) {
  const s = store(read(k, start));
  s.sub(() => keep(k, s.get()));
  return s;
}

export const prefs = kept("prefs", {
  quality: "original", // uploads: small | good | original
  level: true, // every song as loud as the others
  eq: "flat",
  glass: true,
  fade: 0, // seconds songs overlap
  letters: "auto", // lyrics
  lyricSize: 1,
  found: {}, // songs whose lyrics keep the times they were found with: { song: 1 }
  device: "",
  tray: true,
  mood: "none", // see sound.js
  speed: 1,
  endless: true, // songs like these after a list is over
  accent: "", // the app's color
  theme: "", // the app's look (looks.js), else the one somebody picked for them
  black: false, // pure black
  look: "full", // the big player: full | frame | record
  dancer: true, // the figure that dances on the first page
  duo: null, // the other one of the two dances along; null: not chosen yet (cloud.js)
  vibes: {}, // what it was told to dance to a song: { song: love | fire | party | calm | sad }
  icon: "pink", // the app's color on the outside: pink | blue
  drift: true, // the cover's colors move behind it
  searched: [], // what was found lately
  az: false, // the library: A to Z, else what was played last
  rows: false, // as a list, else squares
  goal: 30, // minutes a day
  best: 0, // the guessing game
});

let n = 0;
export const toasts = store({ list: [] });
export function toast(text, action) {
  const id = ++n;
  toasts.set((v) => ({ list: [...v.list.slice(-2), { id, text, action }] }));
  setTimeout(() => toasts.set((v) => ({ list: v.list.filter((t) => t.id !== id) })), action ? 7000 : 3800);
}
