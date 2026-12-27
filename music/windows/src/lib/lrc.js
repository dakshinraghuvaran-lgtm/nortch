/* Pasted lyrics: plain words, or timed ones (LRC: "[01:02.34] words"). */
const STAMP = /^\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?\]/;

export function openLyrics(text) {
  const lines = [];
  let offset = 0;
  for (const raw of (text || "").replace(/\r/g, "").split("\n")) {
    let rest = raw.trim();
    const at = [];
    for (let m; (m = STAMP.exec(rest)); rest = rest.slice(m[0].length).trimStart())
      at.push(+m[1] * 60000 + +m[2] * 1000 + (m[3] ? +m[3].padEnd(3, "0").slice(0, 3) : 0));
    const tag = /^\[offset:\s*([+-]?\d+)\]$/i.exec(rest);
    if (tag) offset = +tag[1];
    rest = rest.replace(/<\d{1,3}:\d{1,2}(?:[.:]\d{1,3})?>/g, "").replace(/\s+/g, " ").trim();
    for (const t of at) lines.push({ t, text: rest });
  }
  if (lines.filter((l) => l.text).length > 1) {
    return { synced: true, lines: lines.map((l) => ({ ...l, t: Math.max(0, l.t - offset) })).sort((a, b) => a.t - b.t), plain: "" };
  }
  return { synced: false, lines: [], plain: (text || "").replace(/\r/g, "").trim() };
}

export const stamp = (ms) => {
  const c = Math.round(ms / 10);
  return `${String(Math.floor(c / 6000)).padStart(2, "0")}:${String(Math.floor((c % 6000) / 100)).padStart(2, "0")}.${String(c % 100).padStart(2, "0")}`;
};
export const toLrc = (lines) => lines.map((l) => `[${stamp(l.t)}] ${l.text}`).join("\n");

/** Which line is being sung at `ms` (-1: none yet). */
export function lineAt(lines, ms) {
  let a = 0, b = lines.length;
  while (a < b) {
    const m = (a + b) >> 1;
    if (lines[m].t <= ms) a = m + 1;
    else b = m;
  }
  return a - 1;
}

/**
 * Words without timings, moving with the song: longer lines get more time, empty lines are a
 * breath. A guess (nobody timed them), until someone taps along. (Android: words/Text.kt.)
 */
export function spread(text, length) {
  const rows = (text || "").replace(/\r/g, "").split("\n").map((l) => l.trim());
  while (rows.length && !rows[0]) rows.shift();
  while (rows.length && !rows.at(-1)) rows.pop();
  if (rows.length < 2 || !(length > 20000)) return [];
  const from = Math.min(18000, length * 0.07), to = length * 0.95;
  const weight = rows.map((l) => (l ? 8 + [...l.replace(/[^\p{L}\p{N}]/gu, "")].length : 7)), all = weight.reduce((a, b) => a + b, 0);
  let sum = 0;
  return rows.map((l, i) => { const t = Math.round(from + ((to - from) * sum) / all); sum += weight[i]; return { t, text: l }; }).filter((l, i, a) => l.text || a[i - 1]?.text);
}
