import { useEffect, useState } from "react";

/*
 * Your music files: favourites (♥), recently played and Up Next, kept in the
 * web storage every Nortch window shares (same origin), so the island's player
 * and the Music widget see the same lists, live.
 */

const KEYS = { favs: "nortch.music.favs", recent: "nortch.music.recent", queue: "nortch.music.queue" };

function read(key, fallback) {
  try {
    return JSON.parse(localStorage.getItem(key) ?? "null") ?? fallback;
  } catch {
    return fallback;
  }
}

function write(key, value) {
  try {
    localStorage.setItem(key, JSON.stringify(value));
  } catch {
    /* storage full or blocked: not important */
  }
  window.dispatchEvent(new CustomEvent("nortch-music-lists", { detail: key }));
}

function useStored(key, fallback) {
  const [v, setV] = useState(() => read(key, fallback));
  useEffect(() => {
    const sync = (e) => (!e.key || e.key === key || e.detail === key) && setV(read(key, fallback));
    window.addEventListener("storage", sync);
    window.addEventListener("nortch-music-lists", sync);
    return () => {
      window.removeEventListener("storage", sync);
      window.removeEventListener("nortch-music-lists", sync);
    };
  }, [key]); // eslint-disable-line react-hooks/exhaustive-deps
  return v;
}

/* favourites: [id] */
export const useFavs = () => useStored(KEYS.favs, []);
export const isFav = (favs, id) => favs.includes(id);
export function toggleFav(id) {
  const favs = read(KEYS.favs, []);
  write(KEYS.favs, favs.includes(id) ? favs.filter((x) => x !== id) : [id, ...favs]);
}

/* recently played: [{ id, at }] newest first */
export const useRecent = () => useStored(KEYS.recent, []);
export function addRecent(id) {
  const list = read(KEYS.recent, []).filter((r) => r.id !== id);
  write(KEYS.recent, [{ id, at: Date.now() }, ...list].slice(0, 60));
}

/* Up Next: { ids, current } (what the player will play, in order) */
export const useQueue = () => useStored(KEYS.queue, { ids: [], current: null });
export const saveQueue = (ids, current) => write(KEYS.queue, { ids: ids.slice(0, 2000), current });

/* Equalizer presets: gain (dB) at 60 Hz, 230 Hz, 910 Hz, 3.6 kHz, 14 kHz */
export const EQ_BANDS = [60, 230, 910, 3600, 14000];
export const EQ_PRESETS = {
  flat: ["Flat", [0, 0, 0, 0, 0]],
  bass: ["Bass boost", [6, 3.5, 0, 0, 0]],
  vocal: ["Vocals", [-2, -1, 3, 3.5, 1]],
  treble: ["Treble", [0, 0, 0, 3, 5.5]],
  loud: ["Loud", [5, 2, -1, 2, 4.5]],
};
