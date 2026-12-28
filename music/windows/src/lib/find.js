/* Finds a song by a line you remember: in the lyrics this PC has seen, and the pasted ones. */
import { pastedLyrics } from "./cloud.js";
import { openLyrics } from "./lrc.js";
import { findLine, keysOf } from "./next.js";

let book = null; // [{ id, lines, keys }]
const box = () => caches.open("nm-lyrics");
async function read() {
  const out = [], pasted = await pastedLyrics().catch(() => ({}));
  const add = (id, lines) => lines.length && out.push({ id, lines, keys: keysOf(lines) });
  for (const [id, body] of Object.entries(pasted)) { const l = openLyrics(body); add(id, l.synced ? l.lines : body.split("\n").map((text) => ({ text })).filter((x) => x.text.trim())); }
  const c = await box();
  const keys = await c.keys();
  for (let i = 0; i < keys.length; i += 40) {
    await Promise.all(keys.slice(i, i + 40).map(async (k) => {
      const id = k.url.split("/").pop();
      if (pasted[id]) return;
      const l = await c.match(k).then((r) => r.json()).catch(() => null);
      // (In Tamil and in English letters, when there are both.)
      const hits = l?.hits || [], some = ["native", "latin"].map((s) => hits.find((h) => h.script === s && h.lines?.length) || hits.find((h) => h.script === s && h.plain)).filter(Boolean);
      for (const h of some) add(id, h.lines?.length ? h.lines : h.plain.split("\n").map((text) => ({ text })));
    }));
  }
  return out;
}
/** Read again the next time: there are new lyrics. */
export const forgetBook = () => { book = null; };
/** [{ id, text, t }] for songs with these words. */
export async function inLyrics(q) {
  book ??= read();
  const seen = new Set(), out = [];
  for (const b of await book) {
    if (seen.has(b.id)) continue;
    const i = findLine(b.keys, q);
    if (i < 0) continue;
    seen.add(b.id);
    out.push({ id: b.id, text: b.lines[i].text, t: b.lines[i].t || 0 });
    if (out.length === 30) break;
  }
  return out;
}
