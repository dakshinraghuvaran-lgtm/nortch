import { useEffect, useRef } from "react";
import { assetUrl, invoke, isTauri, listenHere } from "../lib/tauri";
import { EQ_BANDS, EQ_PRESETS, addRecent, saveQueue } from "../lib/musicLists";

/*
 * Nortch's own music player, for the songs in your music folder (music.rs).
 * Lives in the island window (always there) and draws nothing: the island and the
 * Music widget show it like any other app's music, through media.rs.
 *
 *   local://control  { action: "play" (id) | "toggle" | "next" | "previous" |
 *                      "seek" (positionMs) | "stop" | "playList" (ids, comma-
 *                      separated) | "playNext" (id) | "addToQueue" (id) }   ← from any window
 *
 * Also: equalizer presets and smooth (faded) song changes from Settings → Music,
 * and it keeps "recently played" and "Up Next" for the song list (musicLists.js).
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
  const applyEqRef = useRef(null);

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

    const order = (startId, only) => {
      const ids = only ?? tracks.current.map((t) => t.id);
      queue.current = prefs.current.shuffle ? shuffled(ids, startId) : startId && only ? [startId, ...ids.filter((x) => x !== startId)] : ids;
      saveQueue(queue.current, startId ?? current.current?.id ?? null);
    };

    /* ---- equalizer (Web Audio, made only once a preset other than Flat is chosen) ---- */
    let graph = null;
    const applyEq = () => {
      const preset = EQ_PRESETS[prefs.current.eq] ?? EQ_PRESETS.flat;
      if (!graph && preset === EQ_PRESETS.flat) return;
      try {
        if (!graph) {
          const ctx = new (window.AudioContext || window.webkitAudioContext)();
          const src = ctx.createMediaElementSource(a);
          const filters = EQ_BANDS.map((f, i) => {
            const b = ctx.createBiquadFilter();
            b.type = i === 0 ? "lowshelf" : i === EQ_BANDS.length - 1 ? "highshelf" : "peaking";
            b.frequency.value = f;
            b.Q.value = 1;
            return b;
          });
          src.connect(filters[0]);
          filters.reduce((prev, next) => (prev.connect(next), next));
          filters[filters.length - 1].connect(ctx.destination);
          graph = { ctx, filters };
        }
        preset[1].forEach((g, i) => graph.filters[i].gain.setTargetAtTime(g, graph.ctx.currentTime, 0.05));
        if (graph.ctx.state !== "running") graph.ctx.resume().catch(() => {});
      } catch {
        /* the equalizer isn't essential: play as is */
      }
    };
    applyEqRef.current = applyEq;

    /* ---- smooth song changes: fade out near the end, fade in at the start ---- */
    let fadeTimer = 0;
    const fadeTo = (target, ms) => {
      clearInterval(fadeTimer);
      const from = a.volume;
      const t0 = performance.now();
      fadeTimer = setInterval(() => {
        const k = Math.min(1, (performance.now() - t0) / ms);
        a.volume = Math.max(0, Math.min(1, from + (target - from) * k));
        if (k >= 1) clearInterval(fadeTimer);
      }, 30);
    };
    const fadeWatch = setInterval(() => {
      if (!prefs.current.smooth || a.paused || !Number.isFinite(a.duration)) return;
      const left = a.duration - a.currentTime;
      if (left < 2.4 && left > 0.2 && a.volume > 0.95) fadeTo(0, left * 1000);
    }, 250);

    const load = (track, play, at = 0) => {
      const fresh = current.current?.id !== track.id;
      current.current = track;
      a.src = assetUrl(`/localaudio/${track.id}`);
      a.currentTime = at;
      if (prefs.current.smooth && play) {
        a.volume = 0;
        fadeTo(1, 1400);
      } else {
        clearInterval(fadeTimer);
        a.volume = 1;
      }
      if (play) {
        applyEq();
        a.play().catch(report);
      }
      if (fresh) addRecent(track.id);
      saveQueue(queue.current, track.id);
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
        case "playList": {
          // Play just these songs (favourites, recently played…), starting with the first.
          const list = await loadLibrary();
          const ids = String(id ?? "")
            .split(",")
            .filter((x) => list.some((t) => t.id === x));
          if (!ids.length) break;
          order(ids[0], ids);
          const first = list.find((t) => t.id === queue.current[0]);
          if (first) load(first, true);
          break;
        }
        case "playNext":
        case "addToQueue": {
          await loadLibrary();
          if (!id || !tracks.current.some((t) => t.id === id)) break;
          if (!current.current) {
            await start(id);
            break;
          }
          const q = queue.current.filter((x) => x !== id);
          const at = action === "playNext" ? q.indexOf(current.current.id) + 1 : q.length;
          q.splice(Math.max(0, at), 0, id);
          queue.current = q;
          saveQueue(q, current.current.id);
          break;
        }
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
      if (graph && graph.ctx.state !== "running") graph.ctx.resume().catch(() => {});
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
      clearInterval(fadeWatch);
      clearInterval(fadeTimer);
      a.pause();
      a.src = "";
      graph?.ctx.close().catch(() => {});
    };
  }, []);

  // Equalizer preset changed in Settings / the Music widget.
  useEffect(() => {
    applyEqRef.current?.();
  }, [music.eq]);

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
