import { useCallback, useEffect, useRef, useState } from "react";
import { assetUrl, invoke, isTauri, listenHere } from "../lib/tauri";

/*
 * What's playing on the PC (Spotify, YouTube in a browser, Apple Music, …),
 * from Rust's media.rs. In a plain browser, a demo queue stands in.
 *
 * Returns null when nothing is playing, else:
 * { title, artist, album, source, playing, positionMs, durationMs, artUrl,
 *   canSeek, toggle(), next(), previous(), seek(ms) }
 */
export function useNowPlaying() {
  return isTauri ? useSystemMedia() : useDemoMedia();
}

function useSystemMedia() {
  const [np, setNp] = useState(null);
  const [, tick] = useState(0);
  // The play state you just asked for, shown until the app confirms it (or 2.5 s pass),
  // so the button doesn't flick back while the app catches up.
  const optimistic = useRef(null);

  useEffect(() => {
    invoke("media_now").then((v) => v && setNp(v));
    return listenHere("media://update", (v) => {
      const o = optimistic.current;
      if (!o || !v || v.playing === o.playing || Date.now() > o.until) optimistic.current = null;
      setNp(v);
    });
  }, []);

  const o = optimistic.current;
  const playing = o && Date.now() < o.until ? o.playing : np?.playing ?? false;

  // Re-render 4×/s while playing so the extrapolated position moves.
  useEffect(() => {
    if (!playing) return;
    const id = setInterval(() => tick((t) => t + 1), 250);
    return () => clearInterval(id);
  }, [playing]);

  const control = useCallback((action, extra) => invoke("media_control", { action, ...extra }), []);

  if (!np) return null;
  const positionNow = () => {
    let ms = np.positionMs;
    if (np.playing && np.updatedAtMs > 0) ms += Date.now() - np.updatedAtMs;
    return np.durationMs > 0 ? Math.min(np.durationMs, Math.max(0, ms)) : ms;
  };

  return {
    ...np,
    playing,
    positionMs: positionNow(),
    positionNow, // to the millisecond, for a click (positionMs moves 4×/s)
    artUrl: np.artVersion ? assetUrl(`/media/art?v=${np.artVersion}`) : null,
    // Pause stops every app that's playing; play resumes this song (media.rs).
    toggle: () => {
      const want = !playing;
      optimistic.current = { playing: want, until: Date.now() + 2500 };
      tick((t) => t + 1);
      control(want ? "play" : "pause");
    },
    pause: () => {
      optimistic.current = { playing: false, until: Date.now() + 2500 };
      tick((t) => t + 1);
      control("pause");
    },
    next: () => control("next"),
    previous: () => control("previous"),
    seek: (ms) => control("seek", { positionMs: ms }),
    openSource: () => invoke("media_open_source"),
  };
}

/* ---------------- browser preview ---------------- */

const art = (a, b, c) =>
  `data:image/svg+xml;charset=utf-8,${encodeURIComponent(
    `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 300 300">
      <defs><linearGradient id="g" x1="0" y1="0" x2="1" y2="1">
        <stop offset="0" stop-color="${a}"/><stop offset="1" stop-color="${b}"/></linearGradient></defs>
      <rect width="300" height="300" fill="url(#g)"/>
      <circle cx="210" cy="95" r="58" fill="${c}" opacity=".9"/>
      <path d="M0 230 Q 80 170 160 220 T 300 200 V300 H0Z" fill="#000" opacity=".25"/>
    </svg>`
  )}`;

const DEMO = [
  { title: "Midnight City Lights", artist: "Nova Arcade", album: "Neon", durationMs: 214_000, artUrl: art("#ff2d55", "#5e17eb", "#ffd60a") },
  { title: "Golden Hour", artist: "Ocean Avenue", album: "Coast", durationMs: 187_000, artUrl: art("#ff9f0a", "#ff375f", "#fff3c4") },
  { title: "Glass Garden", artist: "Lumen", album: "Prism", durationMs: 243_000, artUrl: art("#30d158", "#0a84ff", "#e0fff0") },
];

function useDemoMedia() {
  const [i, setI] = useState(0);
  const [pos, setPos] = useState(64_000);
  const [playing, setPlaying] = useState(true);
  const t = DEMO[i];

  useEffect(() => {
    if (!playing) return;
    const id = setInterval(() => setPos((p) => p + 250), 250);
    return () => clearInterval(id);
  }, [playing]);
  useEffect(() => {
    if (pos >= t.durationMs) {
      setI((x) => (x + 1) % DEMO.length);
      setPos(0);
    }
  }, [pos, t.durationMs]);

  return {
    ...t,
    source: "Spotify",
    playing,
    positionMs: pos,
    canSeek: true,
    toggle: () => setPlaying((p) => !p),
    next: () => {
      setI((x) => (x + 1) % DEMO.length);
      setPos(0);
    },
    previous: () => {
      if (pos > 3000) setPos(0);
      else {
        setI((x) => (x + DEMO.length - 1) % DEMO.length);
        setPos(0);
      }
    },
    seek: (ms) => setPos(ms),
    openSource: () => {},
  };
}

export function mmss(ms) {
  const s = Math.max(0, Math.floor(ms / 1000));
  return `${Math.floor(s / 60)}:${String(s % 60).padStart(2, "0")}`;
}
