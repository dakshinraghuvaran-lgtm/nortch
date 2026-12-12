/*
 * Lyrics in English letters: Tamil → Tanglish (and Hindi, Telugu, Kannada,
 * Malayalam, Bengali, Punjabi, Gujarati → their usual English-letter spelling),
 * the way Spotify shows many Indian songs. Works offline, in the app.
 *
 * Tamil follows how the words are sung, not letter-by-letter: க is "k" at the
 * start of a word but "g" between vowels (மகன் → magan), த is "th" / "dh"
 * (காதல் → kaadhal), ற்ற is "tr" (காற்று → kaatru), ன்ற is "ndr" (நன்றி → nandri)…
 * Text already in English letters is left exactly as it is.
 */

const INDIC = /[ऀ-෿]/;

/** True if the text has letters from an Indian script that can be converted. */
export function hasIndic(text) {
  return INDIC.test(text ?? "");
}

/** Converts one lyric line (or any text) to English letters. */
export function toLatin(text) {
  if (!text || !hasIndic(text)) return text;
  // Words are runs of one script; everything else (spaces, punctuation, English) passes through.
  const out = text.replace(/[ऀ-෿‌‍]+/g, (word) => {
    const cp = word.codePointAt(0);
    if (cp >= 0x0b80 && cp <= 0x0bff) return tamilWord(word);
    return indicWord(word);
  });
  // Capitalise the line like printed lyrics.
  return out.replace(/^(\s*["'(¿¡]*)([a-z])/, (_, a, b) => a + b.toUpperCase());
}

/* ---------------- Tamil ---------------- */

const T_VOWELS = {
  "அ": "a", "ஆ": "aa", "இ": "i", "ஈ": "ee", "உ": "u", "ஊ": "oo",
  "எ": "e", "ஏ": "e", "ஐ": "ai", "ஒ": "o", "ஓ": "o", "ஔ": "au",
};
const T_SIGNS = {
  "ா": "aa", "ி": "i", "ீ": "ee", "ு": "u", "ூ": "oo",
  "ெ": "e", "ே": "e", "ை": "ai", "ொ": "o", "ோ": "o", "ௌ": "au",
};
const PULLI = "்";
const T_CONS = {
  "க": "k", "ங": "ng", "ச": "s", "ஜ": "j", "ஞ": "nj", "ட": "d",
  "ண": "n", "த": "th", "ந": "n", "ன": "n", "ப": "p", "ம": "m",
  "ய": "y", "ர": "r", "ற": "r", "ல": "l", "ள": "l", "ழ": "zh",
  "வ": "v", "ஶ": "sh", "ஷ": "sh", "ஸ": "s", "ஹ": "h",
};
const T_DIGITS = "௦௧௨௩௪௫௬௭௮௯";
const STOPS = new Set(["க", "ச", "ட", "த", "ப", "ற"]); // க ச ட த ப ற
const NASALS = new Set(["ங", "ஞ", "ண", "ந", "ன", "ம"]); // ங ஞ ண ந ன ம

function tamilWord(word) {
  // Split into units: { c: consonant | null, v: vowel text ("" = dead consonant), aytham }
  const units = [];
  const chars = [...word];
  for (let i = 0; i < chars.length; i++) {
    const ch = chars[i];
    if (T_CONS[ch]) {
      const next = chars[i + 1];
      let v = "a";
      if (next === PULLI) {
        v = "";
        i++;
      } else if (T_SIGNS[next]) {
        v = T_SIGNS[next];
        i++;
        if (chars[i + 1] === "ௗ") i++; // length mark
      }
      units.push({ c: ch, v });
    } else if (T_VOWELS[ch]) {
      units.push({ c: null, v: T_VOWELS[ch] });
    } else if (ch === "ஃ") {
      units.push({ aytham: true });
    } else if (T_DIGITS.includes(ch)) {
      units.push({ raw: String(T_DIGITS.indexOf(ch)) });
    } else if (ch === "‌" || ch === "‍") {
      // zero-width joiners: ignore
    } else {
      units.push({ raw: ch });
    }
  }

  let out = "";
  for (let i = 0; i < units.length; i++) {
    const u = units[i];
    if (u.raw != null) {
      out += u.raw;
      continue;
    }
    if (u.aytham) {
      // ஃப = f, ஃஜ = z; otherwise a soft h
      const n = units[i + 1];
      if (n?.c === "ப") {
        out += "f" + n.v;
        i++;
      } else if (n?.c === "ஜ") {
        out += "z" + n.v;
        i++;
      } else out += "h";
      continue;
    }
    if (!u.c) {
      out += u.v;
      continue;
    }
    const prev = units[i - 1];
    const next = units[i + 1];
    out += tamilConsonant(u, prev, next) + u.v;
  }
  return out;
}

function tamilConsonant(u, prev, next) {
  const c = u.c;
  const start = !prev || prev.raw != null;
  const prevDead = prev && prev.c && prev.v === "" ? prev.c : null;
  const afterVowel = prev && !prevDead && prev.raw == null && !prev.aytham; // between vowels
  const gem = prevDead === c;
  const nextDeadSame = u.v === "" && next?.c === c;

  switch (c) {
    case "க": // க
      if (start || gem || (prevDead && STOPS.has(prevDead))) return "k";
      if (u.v === "") return "k";
      return "g"; // magan, enge, thanga
    case "ச": // ச
      if (nextDeadSame) return ""; // ச்ச → "ch" (pachai)
      if (gem) return "ch";
      if (prevDead === "ஞ") return "j"; // manjal
      if (prevDead && STOPS.has(prevDead)) return "ch";
      if (u.v === "") return "ch";
      return "s"; // sol, aasai, pesu
    case "ட": // ட
      if (gem || u.v === "") return "t"; // pattam, kottu
      return "d"; // veedu, kandu
    case "த": // த
      if (gem) return "th"; // muththam
      if (u.v === "") return "th";
      if (start) return "th";
      if (prevDead === "ந" || afterVowel) return "dh"; // vandhaal, kaadhal
      return "th";
    case "ப": // ப
      if (start || gem || u.v === "") return "p"; // appa, eppadi
      if (prevDead && NASALS.has(prevDead)) return "b"; // anbe, ambu
      if (afterVowel) return "b"; // kobam
      return "p";
    case "ற": // ற
      if (nextDeadSame) return ""; // ற்ற → "tr"
      if (gem) return "tr"; // kaatru, potri
      if (prevDead === "ன") return "dr"; // endru, nandri
      return "r";
    case "ங": // ங
      return u.v === "" ? "n" : "ng"; // enge, thanga
    case "ஞ": // ஞ
      return u.v === "" ? "n" : "nj"; // manjal
    default:
      return T_CONS[c];
  }
}

/* ---------------- other Indian scripts ---------------- */

// Unicode lays out the Indian scripts in parallel; offsets within each block.
const BLOCKS = [
  { base: 0x0900, north: true }, // Devanagari (Hindi, Marathi)
  { base: 0x0980, north: true }, // Bengali
  { base: 0x0a00, north: true }, // Gurmukhi (Punjabi)
  { base: 0x0a80, north: true }, // Gujarati
  { base: 0x0b00, north: true }, // Odia
  { base: 0x0c00, north: false }, // Telugu
  { base: 0x0c80, north: false }, // Kannada
  { base: 0x0d00, north: false }, // Malayalam
];

const V_IND = { 0x05: "a", 0x06: "aa", 0x07: "i", 0x08: "ee", 0x09: "u", 0x0a: "oo", 0x0b: "ri", 0x0c: "li", 0x0d: "e", 0x0e: "e", 0x0f: "e", 0x10: "ai", 0x11: "o", 0x12: "o", 0x13: "o", 0x14: "au" };
const V_SIGN = { 0x3e: "aa", 0x3f: "i", 0x40: "ee", 0x41: "u", 0x42: "oo", 0x43: "ri", 0x44: "ri", 0x45: "e", 0x46: "e", 0x47: "e", 0x48: "ai", 0x49: "o", 0x4a: "o", 0x4b: "o", 0x4c: "au", 0x57: "au" };
const CONS = {
  0x15: "k", 0x16: "kh", 0x17: "g", 0x18: "gh", 0x19: "n",
  0x1a: "ch", 0x1b: "chh", 0x1c: "j", 0x1d: "jh", 0x1e: "n",
  0x1f: "t", 0x20: "th", 0x21: "d", 0x22: "dh", 0x23: "n",
  0x24: "t", 0x25: "th", 0x26: "d", 0x27: "dh", 0x28: "n", 0x29: "n",
  0x2a: "p", 0x2b: "ph", 0x2c: "b", 0x2d: "bh", 0x2e: "m",
  0x2f: "y", 0x30: "r", 0x31: "r", 0x32: "l", 0x33: "l", 0x34: "zh", 0x35: "v",
  0x36: "sh", 0x37: "sh", 0x38: "s", 0x39: "h",
  0x58: "q", 0x59: "kh", 0x5a: "gh", 0x5b: "z", 0x5c: "r", 0x5d: "rh", 0x5e: "f", 0x5f: "y",
};
// Malayalam "chillu" letters: consonants with no vowel.
const CHILLU = { 0x0d7a: "n", 0x0d7b: "n", 0x0d7c: "r", 0x0d7d: "l", 0x0d7e: "l", 0x0d7f: "k", 0x0d54: "m", 0x0d55: "y", 0x0d56: "zh" };
const NUKTA = 0x3c;
const VIRAMA = 0x4d;

function indicWord(word) {
  const cps = [...word].map((c) => c.codePointAt(0));
  const block = BLOCKS.find((b) => cps[0] >= b.base && cps[0] < b.base + 0x80);
  if (!block) return word;
  const south = !block.north;
  const long = (v) => v;
  // North Indian spelling keeps long vowels inside a word (jaan, jeena) but not at the end (tera, teri).
  const shorten = (v) => v.replace(/aa$/, "a").replace(/ee$/, "i").replace(/oo$/, "u");

  const parts = []; // { text, inherent: bool }
  let double = false; // Gurmukhi addak: doubles the next consonant
  for (let i = 0; i < cps.length; i++) {
    const cp = cps[i];
    if (CHILLU[cp]) {
      parts.push({ text: CHILLU[cp] });
      continue;
    }
    const off = cp - block.base;
    if (off < 0 || off >= 0x80) {
      parts.push({ text: String.fromCodePoint(cp) });
      continue;
    }
    if (block.base === 0x0a00 && off === 0x71) {
      double = true;
      continue;
    }
    if (block.base === 0x0a00 && off === 0x70) {
      parts.push({ text: "n" }); // tippi
      continue;
    }
    if (off >= 0x66 && off <= 0x6f) {
      parts.push({ text: String(off - 0x66) });
      continue;
    }
    if (CONS[off]) {
      let c = CONS[off];
      let j = i + 1;
      if (cps[j] - block.base === NUKTA) {
        c = { j: "z", ph: "f", k: "q", kh: "kh", g: "gh", d: "r", dh: "rh" }[c] ?? c;
        j++;
      }
      if (south && off === 0x24) c = "th"; // Telugu/Kannada/Malayalam dental t
      if (double) {
        c = c[0] + c;
        double = false;
      }
      const nextOff = cps[j] - block.base;
      if (nextOff === VIRAMA) {
        parts.push({ text: c });
        i = j;
      } else if (V_SIGN[nextOff]) {
        parts.push({ text: c + long(V_SIGN[nextOff]) });
        i = j;
      } else {
        parts.push({ text: c, inherent: true });
        i = j - 1;
      }
      continue;
    }
    if (V_IND[off]) {
      parts.push({ text: long(V_IND[off]) });
      continue;
    }
    if (off === 0x02 || off === 0x01) {
      // anusvara / candrabindu: "n" ("m" before p, b, m)
      const nextOff = cps[i + 1] - block.base;
      parts.push({ text: [0x2a, 0x2b, 0x2c, 0x2d, 0x2e].includes(nextOff) ? "m" : "n" });
      continue;
    }
    if (off === 0x03) {
      parts.push({ text: "h" });
      continue;
    }
    // other marks (avagraha, length marks…): drop
  }
  // North Indian languages drop the final "a" of longer words: dil, ishq, pyaar.
  const syllables = parts.filter((p) => p.inherent || /[aeiou]/.test(p.text)).length;
  return parts
    .map((p, i) => {
      const last = i === parts.length - 1;
      if (!p.inherent) return last && !south ? shorten(p.text) : p.text;
      if (last && !south && syllables > 1) return p.text;
      return p.text + "a";
    })
    .join("");
}
