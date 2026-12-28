/* Singing along with big letters, and lyrics as a picture to share. */
import { useEffect, useRef, useState } from "react";
import { Copy, Download, MicVocal, Pause, Play, X } from "lucide-react";
import { deck, seek, toggle } from "../lib/player.js";
import { coverUrl } from "../lib/files.js";
import { lineAt } from "../lib/lrc.js";
import { lyrics } from "../lib/lyrics.js";
import { prefs, store, toast } from "../lib/store.js";
import { ask, shut, Tap } from "./bits.jsx";
import { useSong } from "./Island.jsx";

/* ---------- sing ---------- */

export const singing = store({ on: false });
export function Sing() {
  const on = singing.use((v) => v.on), s = useSong(), l = lyrics.use((v) => v.shown);
  const lines = l?.synced ? l.lines : [];
  const i = deck.use((d) => lineAt(lines, d.ms + 250)), playing = deck.use((d) => d.on), quiet = prefs.use((p) => p.mood === "sing");
  useEffect(() => {
    if (!on) return;
    const k = (e) => { if (e.key === "Escape") { e.stopImmediatePropagation(); singing.set({ on: false }); } };
    addEventListener("keydown", k, true);
    return () => removeEventListener("keydown", k, true);
  }, [on]);
  if (!on || !s) return null;
  const at = lines[i], next = lines[i + 1];
  // Time until the first line, or through a long break.
  const wait = next && (!at || !at.text) ? next.t : null;
  return (
    <section className="sing" aria-label="Sing along">
      <header><span className="who"><b>{s.title}</b><small>{s.artist}</small></span><span className="grow" /><button className={`btn ${quiet ? "main" : ""}`} aria-pressed={quiet} onClick={() => prefs.set({ mood: quiet ? "none" : "sing" })}><MicVocal />Singer quiet</button><Tap label={playing ? "Pause" : "Play"} onClick={toggle}>{playing ? <Pause /> : <Play />}</Tap><Tap label="Close" onClick={() => singing.set({ on: false })}><X /></Tap></header>
      {!lines.length ? <p className="lnote">This song has no moving lyrics. Paste them in the player first.</p> : <div className="singer">
        <p className="was" key={"a" + i}>{lines[i - 1]?.text || "\u00a0"}</p>
        {wait !== null ? <Dots from={at?.t || 0} to={wait} /> : <p className="now" key={i}><Fill l={at} end={next?.t ?? at.t + 5000} /></p>}
        <button className="next" key={"c" + i} onClick={() => next && seek(next.t)}>{next?.text || "\u00a0"}</button>
      </div>}
    </section>
  );
}
/** The line fills with color as it's sung: word by word when the words have times, else evenly. */
function Fill({ l, end }) {
  const el = useRef(), words = l.text.split(/\s+/), timed = l.ws?.length === words.length;
  useEffect(() => {
    let f;
    const go = () => {
      const ms = deck.get().ms, len = Math.min(end - l.t, 900 + l.text.length * 95);
      const spans = el.current?.children || [], total = l.text.length || 1;
      let from = 0;
      words.forEach((w, n) => {
        const a = timed ? l.ws[n] : l.t + (from / total) * len, b = timed ? (l.ws[n + 1] ?? Math.min(end, a + 700)) : l.t + ((from + w.length + 1) / total) * len;
        from += w.length + 1;
        spans[n]?.style.setProperty("--p", `${Math.max(0, Math.min(1, (ms + 120 - a) / Math.max(1, b - a))) * 100}%`);
      });
      f = setTimeout(go, 120);
    };
    go();
    return () => clearTimeout(f);
  }, [l]);
  return <span ref={el}>{words.map((w, n) => <i key={n}>{w}</i>)}{l.sub && <small>{l.sub}</small>}</span>;
}
function Dots({ from, to }) {
  const p = deck.use((d) => Math.ceil(Math.max(0, to - d.ms) / 1000));
  return <p className="now dots">{p > 3 ? <>♪<small>{p} seconds</small></> : "• ".repeat(Math.max(1, p))}</p>;
}

/* ---------- a card ---------- */

export const openCard = (s, lines, start = 0) => ask(<Card s={s} lines={lines} start={start} />);
const LOOKS = { cover: "The cover's colors", dark: "Dark", light: "Light" };
function Card({ s, lines, start }) {
  const all = useRef(lines.map((x) => x.trim()).filter(Boolean)).current;
  const [pick, setPick] = useState([Math.max(0, start), Math.max(0, start)]), [look, setLook] = useState("cover");
  const cv = useRef(), list = useRef();
  const text = all.slice(pick[0], pick[1] + 1);
  useEffect(() => { draw(cv.current, s, text, look); }, [pick, look]);
  useEffect(() => { list.current?.children[pick[0]]?.scrollIntoView({ block: "center" }); }, []);
  // Up to six lines in a row.
  const tap = (i) => setPick(([a, b]) => (i === a - 1 && b - a < 5 ? [i, b] : i === b + 1 && b - a < 5 ? [a, i] : [i, i]));
  const blob = () => new Promise((ok) => cv.current.toBlob(ok, "image/png"));
  const save = async () => { const a = document.createElement("a"); a.href = URL.createObjectURL(await blob()); a.download = `${s.title} lyrics.png`.replace(/[\\/:*?"<>|]/g, ""); a.click(); toast("Saved in your Downloads."); };
  const copy = async () => { try { await navigator.clipboard.write([new ClipboardItem({ "image/png": blob() })]); toast("Copied. Paste it in a chat."); } catch { toast("Copying didn't work. Save it instead."); } };
  return (
    <div className="cardmaker">
      <canvas ref={cv} width={1080} height={1350} role="img" aria-label={text.join(". ")} />
      <div>
        <h2>Lyrics card</h2>
        <p>Pick a line. Tap the one after it to add it.</p>
        <div className="pickline" ref={list}>{all.map((x, i) => <button key={i} aria-pressed={i >= pick[0] && i <= pick[1]} className={i >= pick[0] && i <= pick[1] ? "on" : ""} onClick={() => tap(i)}>{x}</button>)}</div>
        <div className="tabs">{Object.entries(LOOKS).map(([k, n]) => <button key={k} className={look === k ? "on" : ""} onClick={() => setLook(k)}>{n}</button>)}</div>
        <div className="row end"><button className="btn" onClick={shut}>Close</button><button className="btn" onClick={copy}><Copy />Copy</button><button className="btn main" onClick={save}><Download />Save</button></div>
      </div>
    </div>
  );
}
async function draw(cv, s, lines, look) {
  await document.fonts.ready;
  const W = 1080, H = 1350, g = cv.getContext("2d"), ink = look === "light" ? "#17151b" : "#ffffff";
  const url = await coverUrl(s.cover).catch(() => null);
  let im = null;
  if (url) { im = new Image(); im.src = url; await im.decode().catch(() => { im = null; }); }
  g.globalAlpha = 1;
  g.fillStyle = look === "light" ? "#f3f0ea" : look === "dark" ? "#121017" : s.color || "#5a4a78";
  g.fillRect(0, 0, W, H);
  if (look === "cover") {
    if (im) { g.save(); g.filter = "blur(90px) saturate(1.5)"; g.drawImage(im, -200, -80, W + 400, W + 600); g.restore(); }
    g.fillStyle = "#0006"; g.fillRect(0, 0, W, H);
  }
  const head = "'Bricolage Grotesque Variable', 'Nirmala UI', 'Noto Sans Tamil', sans-serif", body = "'Figtree Variable', 'Nirmala UI', 'Noto Sans Tamil', sans-serif";
  if (im) { g.save(); g.beginPath(); g.roundRect(80, 80, 150, 150, 24); g.clip(); g.drawImage(im, 80, 80, 150, 150); g.restore(); }
  const x0 = im ? 262 : 80;
  const cut = (t, w) => { let x = t; while (g.measureText(x).width > w && x.length > 2) x = x.slice(0, -2).trimEnd() + "…"; return x; };
  g.fillStyle = ink;
  g.font = `650 44px ${head}`; g.fillText(cut(s.title, W - x0 - 80), x0, 146);
  g.globalAlpha = 0.72; g.font = `500 34px ${body}`; g.fillText(cut(s.artist, W - x0 - 80), x0, 198); g.globalAlpha = 1;
  // The words as big as they fit.
  let size = 92, rows;
  for (; size > 34; size -= 4) {
    g.font = `700 ${size}px ${head}`;
    rows = [];
    for (const l of lines) { let row = ""; for (const w of l.split(/\s+/)) { if (row && g.measureText(row + " " + w).width > W - 160) { rows.push([row, 0]); row = w; } else row = row ? row + " " + w : w; } rows.push([row, 1]); }
    if (rows.reduce((n, r) => n + size * 1.18 + (r[1] ? size * 0.22 : 0), 0) < 860 && rows.every((r) => g.measureText(r[0]).width <= W - 160)) break;
  }
  const high = rows.reduce((n, r) => n + size * 1.18 + (r[1] ? size * 0.22 : 0), 0);
  let y = 270 + (900 - high) / 2 + size * 0.9;
  for (const [t, end] of rows) { g.fillText(t, 80, y); y += size * 1.18 + (end ? size * 0.22 : 0); }
  g.globalAlpha = 0.6; g.font = `600 30px ${body}`; g.fillText("Nortch Music", 80, H - 76); g.globalAlpha = 1;
}
