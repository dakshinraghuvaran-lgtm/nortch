import { useEffect, useMemo, useState } from "react";
import { invoke, isTauri, listenHere } from "../lib/tauri";
import { hasIndic, hasTamil, toLatin, toMixed } from "../lib/translit";

/*
 * Lyrics for the song that's playing, from Rust's lyrics.rs (LRCLIB).
 *
 * The library can hold several versions of a song: Tamil script and Tanglish,
 * synced or not. `script` chooses which to show:
 *   "latin"  English letters, like Spotify (Tanglish for Tamil songs). If only the
 *            Tamil/Hindi/Telugu… script version exists, it's converted in the app.
 *   "mixed"  Tamil letters, with the English words in English (half Tamil, half English).
 *   "native" the song's own script when the library has it.
 *   "both"   the song's own script with the English-letter version under each line.
 *
 * Returns null when there's nothing to show, else
 * { status, synced, lines: [{ t, text, sub? }], plain, index, line, sub, next, progress, gap,
 *   intro, canSwitch, modes, script }
 * `index` is the line being sung at `media.positionMs` (-1 before the first),
 * `progress` (0–1) how far through it the song is, for the karaoke fill.
 */
export function useLyrics(media, enabled = true, script = "latin") {
  const [data, setData] = useState(isTauri ? null : DEMO_DATA);

  useEffect(() => {
    if (!isTauri) return;
    invoke("lyrics_now").then((v) => setData(v ?? null));
    return listenHere("lyrics://update", (v) => setData(v ?? null));
  }, []);

  const key = `${media?.title ?? ""}\u0001${media?.artist ?? ""}`;
  const current = !data ? null : isTauri ? (data.key === key ? data : null) : demoFor(media);
  const variants = current?.variants ?? [];

  // Which version to show, in order of preference.
  const order =
    script !== "latin"
      ? [["native", true], ["latin", true], ["native", false], ["latin", false]]
      : [["latin", true], ["native", true], ["latin", false], ["native", false]];
  let chosen = null;
  for (const [s, synced] of order) {
    chosen = variants.find((v) => v.script === s && v.synced === synced);
    if (chosen) break;
  }

  const shown = useMemo(() => {
    if (!chosen || chosen.script !== "native" || script === "native") return chosen;
    if (script === "both") {
      return {
        ...chosen,
        script: "both",
        lines: chosen.lines.map((l) => ({ t: l.t, text: l.text, sub: hasIndic(l.text) ? toLatin(l.text) : "" })),
        plain: chosen.plain
          .split("\n")
          .map((l) => (hasIndic(l) ? `${l}\n${toLatin(l)}` : l))
          .join("\n"),
      };
    }
    const f = script === "mixed" ? toMixed : toLatin;
    return {
      ...chosen,
      script,
      lines: chosen.lines.map((l) => ({ t: l.t, text: f(l.text) })),
      plain: chosen.plain.split("\n").map(f).join("\n"),
    };
  }, [chosen, script]);

  if (!media || !enabled || !current || !shown) return null;

  const nativeText = variants
    .filter((v) => v.script === "native")
    .map((v) => (v.synced ? v.lines.map((l) => l.text).join(" ") : v.plain))
    .join(" ");
  const canSwitch = hasIndic(nativeText);
  // The letter choices that make a difference for this song.
  const modes = !canSwitch ? [] : hasTamil(nativeText) ? ["latin", "mixed", "native", "both"] : ["latin", "native", "both"];

  const lines = shown.synced ? shown.lines : [];
  const pos = media.positionMs + 250; // a little ahead, so a line shows as it starts being sung
  let index = -1;
  let lo = 0;
  let hi = lines.length - 1;
  while (lo <= hi) {
    const mid = (lo + hi) >> 1;
    if (lines[mid].t <= pos) {
      index = mid;
      lo = mid + 1;
    } else hi = mid - 1;
  }

  // How far through the line the song is: the fill takes about as long as the line is
  // sung (lines rarely have word timings, so it's an estimate).
  let progress = 0;
  const cur = lines[index];
  const nxt = lines[index + 1];
  if (cur) {
    const span = nxt ? nxt.t - cur.t : 5000;
    const fill = Math.max(800, Math.min(span * 0.9, 900 + 95 * cur.text.length));
    progress = Math.min(1, Math.max(0, (pos - cur.t) / fill));
  }
  const intro = shown.synced && index === -1 && lines.length > 0;
  // Waiting for the next line (intro, or an instrumental gap): the three dots fill up.
  let gap = null;
  if (intro && lines[0].t > 2500) gap = { progress: Math.min(1, pos / lines[0].t) };
  else if (cur && !cur.text && nxt) gap = { progress: Math.min(1, (pos - cur.t) / (nxt.t - cur.t)) };

  return {
    status: current.status,
    synced: shown.synced && lines.length > 0,
    lines,
    plain: shown.synced ? "" : shown.plain,
    index,
    line: cur?.text ?? "",
    sub: cur?.sub ?? "",
    next: nxt?.text ?? "",
    progress,
    gap,
    intro,
    canSwitch,
    modes,
    script: shown.script,
  };
}

export const SCRIPTS = ["latin", "mixed", "native", "both"];

/** The lyrics letters chosen in Settings. */
export function lyricsScriptOf(config) {
  const s = config?.island?.lyricsScript;
  return SCRIPTS.includes(s) ? s : "latin";
}

/** Short label and description of each choice, for buttons and menus. */
export const SCRIPT_INFO = {
  latin: { short: "A", name: "English letters (Tanglish)" },
  mixed: { short: "அA", name: "Tamil + English words" },
  native: { short: "அ", name: "Song's own letters" },
  both: { short: "அ/A", name: "Both lines" },
};

/* ---------------- browser preview ---------------- */

const at = (pairs) => pairs.map(([s, text]) => ({ t: s * 1000, text }));

const DEMO_SETS = {
  "Midnight City Lights": at([
    [58, "City lights are calling out my name"],
    [62, "நிலவே நீ எங்கே, இரவே நீ சொல்லு"],
    [66, "Bajo las estrellas, bailamos sin parar"],
    [70, ""],
    [75, "Every street a river, every sign a flame"],
    [79, "உன்னோடு வாழ்ந்தால் போதும் என் காதலே"],
    [84, "Midnight city, take me home"],
    [89, "மின்னும் விளக்குகள், என் மனம் பாடுதே"],
    [94, "Midnight city, I'm not alone"],
    [99, "Hold on, hold on to the night"],
    [104, "Till the morning paints the sky"],
    [109, "Midnight city lights"],
  ]),
};

const DEMO_DATA = { key: "", status: "found", variants: [] };

function demoFor(media) {
  if (!media) return null;
  const lines =
    DEMO_SETS[media.title] ??
    ["Golden hour on the water", "சூரியன் மெல்ல மறையுதே", "Todo brilla como oro", "Hold the light a little longer", "Golden hour, golden hour"].map(
      (text, i) => ({ t: (i * 6 + 4) * 1000, text })
    );
  return { status: "found", variants: [{ script: "native", synced: true, lines, plain: "" }] };
}
