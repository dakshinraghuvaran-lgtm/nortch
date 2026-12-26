/*
 * Which of a song's lyrics to show, and in which letters.
 *
 *   "auto"   Tamil songs in Tamil letters; songs in other scripts (Korean, Hindi,
 *            Japanese, Arabic…) in English letters, so you can sing along.
 *   "latin"  everything in English letters (Tanglish for Tamil songs).
 *   "mixed"  Tamil letters, with the English words in English.
 *   "native" the song's own script.
 *   "both"   the song's own script with English letters under each line.
 *
 * Indian scripts are converted here (translit.js); the others come with their English
 * letters from Rust (`en`, romanize.rs).
 */
import { hasIndic, hasTamil, toLatin, toMixed } from "./translit.js";

const wordsOf = (v) => (v.synced ? v.lines.map((l) => l.text).join(" ") : v.plain);

/** One line in English letters. */
const latinLine = (l) => (l.en ? (hasIndic(l.en) ? toLatin(l.en) : l.en) : toLatin(l.text));

/** The plain words, line by line, each with its English letters. */
function plainLines(v) {
  const en = v.plainEn?.split("\n");
  return v.plain.split("\n").map((text, i) => ({ text, en: en?.[i] }));
}

/** Words without timings as { text, show }: a line as it's saved, and in the letters shown. */
const rowsOf = (v, f = (l) => l.text) =>
  v.synced ? [] : plainLines(v).filter((l) => l.text.trim()).map((l) => ({ text: l.text.trim(), show: f(l) }));

/** { shown, tamil, modes } for the variants of a song. `shown` is null when there are none. */
export function pickLyrics(variants, script) {
  const native = variants.filter((v) => v.script === "native");
  const nativeText = native.map(wordsOf).join(" ");
  const tamil = hasTamil(nativeText);
  // Can its letters be changed? (Then these are the choices that make a difference.)
  const converts = hasIndic(nativeText) || native.some((v) => v.plainEn || v.lines.some((l) => l.en));
  const modes = !converts ? [] : tamil ? ["auto", "latin", "mixed", "both"] : ["auto", "native", "both"];

  // What "auto" (and "mixed" for a song that isn't Tamil) comes down to.
  const as = script === "auto" ? (tamil ? "native" : "latin") : script === "mixed" && !tamil ? "latin" : script;
  const order =
    as !== "latin"
      ? [["native", true], ["latin", true], ["native", false], ["latin", false]]
      : [["latin", true], ["native", true], ["latin", false], ["native", false]];
  let chosen = null;
  for (const [s, synced] of order) {
    chosen = variants.find((v) => v.script === s && v.synced === synced);
    if (chosen) break;
  }
  if (!chosen) return { shown: null, tamil, modes };
  // A mostly-English song can still have a few words in other letters.
  const some = chosen.script === "latin" && (hasIndic(wordsOf(chosen)) || chosen.plainEn || chosen.lines.some((l) => l.en));
  if ((chosen.script !== "native" && !some) || as === "native") return { shown: { ...chosen, script, rows: rowsOf(chosen) }, tamil, modes };
  if (as === "both") {
    const under = (l) => {
      const en = latinLine(l);
      return en !== l.text ? en : "";
    };
    return {
      shown: {
        ...chosen,
        script,
        rows: rowsOf(chosen),
        lines: chosen.lines.map((l) => ({ t: l.t, text: l.text, ws: l.ws, sub: under(l) })),
        plain: plainLines(chosen).map((l) => (under(l) ? `${l.text}\n${under(l)}` : l.text)).join("\n"),
      },
      tamil,
      modes,
    };
  }
  const f = as === "mixed" ? (l) => (hasTamil(l.text) ? toMixed(l.text) : latinLine(l)) : latinLine;
  return {
    shown: { ...chosen, script, rows: rowsOf(chosen, f), lines: chosen.lines.map((l) => ({ t: l.t, text: f(l), ws: l.ws })), plain: plainLines(chosen).map(f).join("\n") },
    tamil,
    modes,
  };
}

/** ms → "01:02.34", as in timed lyrics files. */
export function stamp(ms) {
  const c = Math.max(0, Math.round(ms / 10));
  const two = (n) => String(n).padStart(2, "0");
  return `${two(Math.floor(c / 6000))}:${two(Math.floor(c / 100) % 60)}.${two(c % 100)}`;
}
