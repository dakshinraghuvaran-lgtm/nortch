import { useEffect, useState } from "react";
import { invoke, isTauri, listenHere } from "../lib/tauri";

/*
 * Lyrics for the song that's playing, from Rust's lyrics.rs (LRCLIB).
 * They come in the song's own language and script (Tamil, Hindi, English, Spanish…).
 *
 * Returns null when there's nothing to show, else
 * { status: "loading" | "synced" | "plain" | "instrumental" | "none" | "off",
 *   lines: [{ t, text }], plain, index, line, next }
 * where `index` is the line being sung at `media.positionMs` (-1 before the first).
 */
export function useLyrics(media, enabled = true) {
  const [data, setData] = useState(isTauri ? null : DEMO_LYRICS);

  useEffect(() => {
    if (!isTauri) return;
    invoke("lyrics_now").then((v) => setData(v ?? null));
    return listenHere("lyrics://update", (v) => setData(v ?? null));
  }, []);

  if (!media || !enabled || !data) return null;
  const key = `${media.title ?? ""}\u0001${media.artist ?? ""}`;
  if (isTauri && data.key !== key) return null;
  const demo = !isTauri ? DEMO_LYRICS_FOR(media) : null;
  const l = demo ?? data;

  const lines = l.lines ?? [];
  let index = -1;
  if (l.status === "synced" && lines.length) {
    // A little ahead, so the line appears as it starts being sung, not after.
    const pos = media.positionMs + 250;
    let lo = 0;
    let hi = lines.length - 1;
    while (lo <= hi) {
      const mid = (lo + hi) >> 1;
      if (lines[mid].t <= pos) {
        index = mid;
        lo = mid + 1;
      } else hi = mid - 1;
    }
  }
  return {
    status: l.status,
    lines,
    plain: l.plain ?? "",
    index,
    line: index >= 0 ? lines[index].text : "",
    next: lines[index + 1]?.text ?? "",
    synced: l.status === "synced" && lines.length > 0,
  };
}

/* ---------------- browser preview ---------------- */

const at = (pairs) => pairs.map(([s, text]) => ({ t: s * 1000, text }));

const DEMO_SETS = {
  "Midnight City Lights": at([
    [58, "City lights are calling out my name"],
    [62, "நிலவே நீ எங்கே, இரவே நீ சொல்லு"],
    [66, "Bajo las estrellas, bailamos sin parar"],
    [70, ""],
    [72, "Every street a river, every sign a flame"],
    [76, "We're running through the neon, never the same"],
    [81, "Midnight city, take me home"],
    [86, "மின்னும் விளக்குகள், என் மனம் பாடுதே"],
    [91, "Midnight city, I'm not alone"],
    [96, "Hold on, hold on to the night"],
    [101, "Till the morning paints the sky"],
    [106, "Midnight city lights"],
  ]),
};

const DEMO_LYRICS = { key: "", status: "synced", lines: DEMO_SETS["Midnight City Lights"], plain: "" };

function DEMO_LYRICS_FOR(media) {
  const lines = DEMO_SETS[media.title];
  if (lines) return { status: "synced", lines, plain: "" };
  // Other demo songs: evenly spaced placeholder lines.
  const words = ["Golden hour on the water", "சூரியன் மெல்ல மறையுதே", "Todo brilla como oro", "Hold the light a little longer", "Golden hour, golden hour"];
  return { status: "synced", lines: words.map((text, i) => ({ t: (i * 6 + 2) * 1000, text })), plain: "" };
}
