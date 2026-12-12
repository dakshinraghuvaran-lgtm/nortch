import { useEffect, useRef } from "react";
import { assetUrl, invoke, isTauri, listenHere } from "../lib/tauri";

/*
 * Nortch's own music player, for the songs in your music folder (music.rs).
 * Lives in the island window (always there) and draws nothing: the island and the
 * Music widget show it like any other app's music, through media.rs.
 *
 *   local://control  { action: "play" (id) | "toggle" | "next" | "previous" |
 *                      "seek" (positionMs) | "stop" }   ← from any window
 *   local_media_update  → what's playing, where, playing or not
 *
 * Remembers the last song and where it was, and follows Settings → Music
 * (shuffle, repeat). Also tells Windows (media keys, the volume flyout).
 */

const LAST = "nortch.local.last";

const readLast = () => {
  try {
    return JSON.parse(localStorage.getItem(LAST) || "null");
  } catch {
    return null;
  }
};
const writeLast = (v) => {
  try {
    localStorage.setItem(LAST, JSON.stringify(v));
  } catch {
    /* private mode or full: not important */
  }
};

function shuffled(ids, first) {
  const rest = ids.filter((i) => i !== first);
  for (let i = rest.length - 1; i > 0; i--) {
    const j = Math.floor(Math.random() * (i + 1));
    [rest[i], rest[j]] = [rest[j], rest[i]];
  }
  return first ? [first, ...rest] : rest;
}

export default function LocalPlayer({ config }) {
  const music = config?.music ?? {};
  const prefs = useRef(music);
  prefs.current = music;
  const audio = useRef(null);
  const tracks = useRef([]);
  const queue = useRef([]);
  const current = useRef(null);
  const failures = useRef(0);

  useEffect(() => {
    if (!isTauri) return;
    const a = new Audio();
    a.preload = "auto";
    audio.current = a;

    const report = () => {
      const t = current.current;
      if (!t) {
        invoke("local_media_update", { now: null });
        return;
      }
      const dur = Number.isFinite(a.duration) && a.duration > 0 ? a.duration * 1000 : t.durationMs;
      invoke("local_media_update", {
        now: {
          id: t.id,
          title: t.title,
          artist: t.artist,
          album: t.album,
          playing: !a.paused && !a.ended,
          positionMs: a.currentTime * 1000,
          durationMs: dur || 0,
        },
      });
      writeLast({ id: t.id, pos: a.currentTime });
      tellWindows(t);
    };

    const loadLibrary = async () => {
      if (tracks.current.length) return tracks.current;
      const lib = await invoke("music_library", {});
      tracks.current = lib?.tracks ?? [];
      return tracks.current;
    };

    const order = (startId) => {
      const ids = tracks.current.map((t) => t.id);
      queue.current = prefs.current.shuffle ? shuffled(ids, startId) : ids;
    };

    const load = (track, play, at = 0) => {
      current.current = track;
      a.src = assetUrl(`/localaudio/${track.id}`);
      a.currentTime = at;
      if (play) a.play().catch(report);
      report();
    };

    const step = (dir, manual) => {
      const q = queue.current;
      const t = current.current;
      if (!q.length) return;
      let i = t ? q.indexOf(t.id) : -1;
      i += dir;
      const repeat = prefs.current.repeat ?? "all";
      if (i >= q.length) {
        if (repeat === "off" && !manual) {
          a.pause();
          a.currentTime = 0;
          report();
          return;
        }
        if (prefs.current.shuffle) order(null);
        i = 0;
      }
      if (i < 0) i = q.length - 1;
      const next = tracks.current.find((x) => x.id === queue.current[i]);
      if (next) load(next, true);
    };

    const start = async (id) => {
      const list = await loadLibrary();
      if (!list.length) return;
      const last = readLast();
      const pick = list.find((t) => t.id === id) ?? (!id && list.find((t) => t.id === last?.id)) ?? list[0];
      order(pick.id);
      load(pick, true, !id && last?.id === pick.id ? last.pos ?? 0 : 0);
    };

    const onControl = async ({ action, id, positionMs } = {}) => {
      switch (action) {
        case "play":
          if (id) {
            tracks.current = [];
            await start(id);
          } else if (current.current) a.play().catch(report);
          else await start(null);
          break;
        case "toggle":
          if (!current.current) await start(null);
          else if (a.paused) a.play().catch(report);
          else a.pause();
          break;
        case "pause":
          a.pause();
          break;
        case "next":
          step(1, true);
          break;
        case "previous":
          if (a.currentTime > 3) {
            a.currentTime = 0;
            report();
          } else step(-1, true);
          break;
        case "seek":
          if (Number.isFinite(positionMs)) a.currentTime = positionMs / 1000;
          break;
        case "stop":
          a.pause();
          current.current = null;
          report();
          break;
        case "reload":
          tracks.current = [];
          break;
        default:
      }
    };

    const ended = () => {
      if ((prefs.current.repeat ?? "all") === "one") {
        a.currentTime = 0;
        a.play().catch(report);
      } else step(1, false);
    };
    const failed = () => {
      // A file that won't play (moved, or a format the web view can't read): skip it,
      // but don't spin through a whole library of broken files.
      if (++failures.current > 5) {
        failures.current = 0;
        report();
        return;
      }
      setTimeout(() => step(1, false), 600);
    };
    const playing = () => {
      failures.current = 0;
      report();
    };

    a.addEventListener("play", playing);
    a.addEventListener("pause", report);
    a.addEventListener("seeked", report);
    a.addEventListener("loadedmetadata", report);
    a.addEventListener("ended", ended);
    a.addEventListener("error", failed);
    // Keep the position in step (the pages extrapolate between reports).
    const sync = setInterval(() => !a.paused && report(), 5000);

    const ms = navigator.mediaSession;
    if (ms) {
      ms.setActionHandler("play", () => onControl({ action: "play" }));
      ms.setActionHandler("pause", () => onControl({ action: "pause" }));
      ms.setActionHandler("nexttrack", () => onControl({ action: "next" }));
      ms.setActionHandler("previoustrack", () => onControl({ action: "previous" }));
      try {
        ms.setActionHandler("seekto", (d) => onControl({ action: "seek", positionMs: d.seekTime * 1000 }));
      } catch {
        /* older web views */
      }
    }

    const offControl = listenHere("local://control", onControl);
    const offLib = listenHere("music://library", () => (tracks.current = []));
    return () => {
      offControl?.();
      offLib?.();
      clearInterval(sync);
      a.pause();
      a.src = "";
    };
  }, []);

  // Another source chosen: stop playing your files (they'd play under it).
  useEffect(() => {
    const a = audio.current;
    if (!a) return;
    if (music.source && music.source !== "local" && music.source !== "auto" && !a.paused) a.pause();
  }, [music.source]);

  return null;
}

function tellWindows(t) {
  const ms = navigator.mediaSession;
  if (!ms || typeof window.MediaMetadata !== "function") return;
  try {
    ms.metadata = new window.MediaMetadata({
      title: t.title,
      artist: t.artist,
      album: t.album,
      artwork: [{ src: assetUrl(`/localart/${t.id}`), sizes: "512x512" }],
    });
  } catch {
    /* not important */
  }
}
