/* The lyrics in the big player: the lines spring up one after the other, the words light up as they're sung. (Android: ui/LyricsView.kt.) */
import { useEffect, useLayoutEffect, useMemo, useRef, useState } from "react";
import { MicVocal, MoreHorizontal, RotateCcw } from "lucide-react";
import { dropLyrics, saveLyrics } from "../lib/cloud.js";
import { deck, pace, seek, toggle, where } from "../lib/player.js";
import { another, asFound, lookAgain, lyrics } from "../lib/lyrics.js";
import { lineAt, openLyrics, singable, toLrc } from "../lib/lrc.js";
import { prefs, toast } from "../lib/store.js";
import { ask, calm, openMenu, shut, spring, sure, Tap } from "./bits.jsx";
import { openCard, singing } from "./Sing.jsx";

const LETTERS = { auto: "Letters: automatic", latin: "Letters: English", mixed: "Letters: Tamil + English words", native: "Letters: as written", both: "Letters: both" };
export function Lyrics({ s }) {
  const l = lyrics.use();
  const size = prefs.use((p) => p.lyricSize), mode = prefs.use((p) => p.letters), raw = prefs.use((p) => !!p.found[s.id]);
  const paste = () => ask(<Paste s={s} />);
  const text = l.shown && (l.shown.synced ? l.shown.lines.map((x) => x.text).join("\n") : l.shown.plain);
  const lines = l.shown ? (l.shown.synced ? l.shown.lines.map((x) => x.text) : l.shown.plain.split("\n")) : [];
  const card = () => { const all = lines.map((x) => x.trim()), i = l.shown.synced ? Math.max(0, lineAt(l.shown.lines, deck.get().ms)) : 0; openCard(s, lines, all.slice(0, i).filter(Boolean).length); };
  const tools = (e) => openMenu(e, [
    ...(text ? [["", "Make a lyrics card", card], null] : []),
    ["", "Paste my own lyrics", paste],
    ...(text && (!l.shown.synced || l.mine) ? [["", l.shown.guess ? "Tap along to time them exactly" : "Time them myself", () => ask(<TapSync s={s} text={text} />)]] : []),
    ...(l.mine ? [["", "Remove my lyrics", () => sure("Remove these lyrics?", "They go away for everyone in your cloud. The app then looks online for others.", "Remove", () => dropLyrics(s.id))]] : []),
    ...(!l.mine && l.others > 0 ? [["", "Not right, try another", another]] : []),
    ...(!l.mine ? [["", "Look online again", lookAgain]] : []),
    ...(l.shown?.heard || raw ? [["", raw ? "Put them on the voice again" : "Not in time? Use the times as found", () => asFound(s, !raw)]] : []),
    ...(l.modes?.length ? [null, ...l.modes.map((m) => ["", `${m === mode ? "\u2713 " : ""}${LETTERS[m]}`, () => prefs.set({ letters: m })])] : []),
    null,
    ["", "Bigger", () => prefs.set({ lyricSize: Math.min(1.6, size + 0.15) })],
    ["", "Smaller", () => prefs.set({ lyricSize: Math.max(0.7, size - 0.15) })],
  ]);
  return (
    <div className="lyrics" style={{ "--ls": size }}>
      <div className="ltools">{l.shown?.synced && <Tap label="Sing along" onClick={() => singing.set({ on: true })}><MicVocal /></Tap>}<Tap label="Lyrics options" onClick={tools}><MoreHorizontal /></Tap></div>
      {!l.shown ? <p className="lnote">Looking for the lyrics…</p>
        : l.shown.synced ? <Timed key={s.id} lines={l.shown.lines} length={s.ms} size={size} /> : <div className="words">{l.shown.plain.split("\n").map((x, i) => <p key={i}>{x || "\u00a0"}</p>)}</div>}
    </div>
  );
}

/** Nothing to read: then the cover is in the middle, as large as there's room for, and this under it. */
export const useBare = (s) => lyrics.use((l) => l.song === s.id && !l.shown && l.state !== "load" && l.state);
export function NoWords({ s, why }) {
  return (
    <div className="nowords"><p><b>{why === "instrumental" ? "No words in this one" : why === "offline" ? "Can't reach the lyrics" : "Lyrics aren't available right now"}</b>{why === "instrumental" ? "Just listen." : why === "offline" ? "They stay on this PC once they've been found." : "We'll update them once they're available."}</p>
      {why !== "instrumental" && <Tap label="Look again" onClick={lookAgain}><RotateCcw /></Tap>}<button className="btn" onClick={() => ask(<Paste s={s} />)}>Paste lyrics</button></div>
  );
}

/* ---------- the lines ---------- */

/** Which line is on, on time (the deck alone is only told four times a second). A little early: that's how singing along feels right. */
const EARLY = 250;
function useLine(rows) {
  const at = () => lineAt(rows, where() + EARLY), [i, setI] = useState(at);
  useEffect(() => {
    let t;
    const look = () => {
      clearTimeout(t);
      const n = at(), next = rows[n + 1];
      setI(n);
      if (next && deck.get().on) t = setTimeout(look, Math.max(16, (next.t - EARLY - where()) / pace()));
    };
    look();
    const off = deck.sub(look);
    return () => { off(); clearTimeout(t); };
  }, [rows]);
  return i;
}

const SPRING = spring(7.6, 0.9, 1250), UP = 0.32;
function Timed({ lines, length, size }) {
  const rows = useMemo(() => singable(lines, length), [lines, length]), i = useLine(rows);
  const el = useRef(), was = useRef({ tops: [], moves: new Map() }), [free, setFree] = useState(false), back = useRef();
  // The box jumps to its new place at once; each line starts from where it was seen and springs after it, one by one.
  const place = (soft) => {
    const box = el.current, list = [...box.children], { tops: old, moves } = was.current, from = box.scrollTop, high = box.clientHeight;
    const off = list.map((r) => (moves.has(r) ? parseFloat(getComputedStyle(r).translate.split(" ")[1]) || 0 : 0));
    const tops = list.map((r) => r.offsetTop);
    was.current.tops = tops;
    if (!free) box.scrollTop = tops[Math.max(0, i)] - high * UP;
    const to = box.scrollTop;
    for (const a of moves.values()) a.cancel();
    moves.clear();
    if (!soft || calm() || old.length !== tops.length) return;
    list.forEach((r, n) => {
      const a = old[n] - from + off[n], b = tops[n] - to, d = Math.max(-high, Math.min(high, a - b));
      if (Math.abs(d) < 1 || Math.min(a, b) > high + 80 || Math.max(a, b) < -160) return;
      const m = r.animate([{ translate: `0 ${d}px` }, { translate: "0 0" }], { ...SPRING, delay: Math.max(0, Math.min(8, n - i + 1)) * 52, fill: "backwards" });
      moves.set(r, m);
      m.onfinish = () => moves.get(r) === m && moves.delete(r);
    });
  };
  const now = useRef();
  now.current = place;
  const first = useRef(true);
  useLayoutEffect(() => { place(!first.current); first.current = false; }, [i, rows, free]);
  useLayoutEffect(() => place(false), [size]);
  // (In step with the element: it changes size once more when it's taken away.)
  useLayoutEffect(() => { const o = new ResizeObserver(() => now.current(false)); o.observe(el.current); return () => { o.disconnect(); clearTimeout(back.current); }; }, []);
  /** Scrolled by hand: it stays there for a moment. */
  const hold = () => { setFree(true); clearTimeout(back.current); back.current = setTimeout(() => setFree(false), 4000); };
  return (
    <div className={`timed ${free ? "free" : ""}`} ref={el} onWheel={hold} onTouchMove={hold}>
      {rows.map((l, n) => (
        <button key={n} className={`${n === i ? "on" : n < i ? "was" : ""} ${l.text ? "" : "rest"}`} style={{ "--far": Math.min(5, Math.abs(n - i)) }} tabIndex={l.text ? undefined : -1} aria-hidden={!l.text || undefined} aria-current={n === i || undefined} onClick={() => { clearTimeout(back.current); setFree(false); seek(l.t); }}>
          {!l.text ? <Rest key={n === i} l={l} on={n === i} /> : n === i && l.words ? <Words l={l} /> : n === i && l.text.trim() && !calm() ? <Lit l={l} /> : l.text}
          {l.sub && <small>{l.sub}</small>}
        </button>
      ))}
    </div>
  );
}

/** Keeps a line's animations in step with the song. Their time starts two seconds before the line. */
const LEAD = 2000;
const span = (l, from, ms) => ({ delay: Math.max(0, from - l.t + LEAD), duration: Math.max(60, ms), endDelay: 1e7, fill: "both" });
function along(all, l, early = 0) {
  const step = () => {
    const at = Math.max(0, where() - l.t + LEAD + early), { on, wait } = deck.get(), go = on && !wait, r = pace();
    for (const a of all) {
      if (a.playbackRate !== r) a.playbackRate = r;
      if (Math.abs((a.currentTime ?? -1e9) - at) > (go ? 80 : 4)) a.currentTime = at;
      if (go) { if (a.playState !== "running") a.play(); } else if (a.playState !== "paused") a.pause();
    }
  };
  step();
  const off = deck.sub(step);
  return () => { off(); for (const a of all) a.cancel(); };
}
/** Each word fills from left to right while it's sung, and lifts a little. */
function Words({ l }) {
  const el = useRef();
  useLayoutEffect(() => along(l.words.map((w, k) => el.current.children[k].animate([{ "--p": "0%", translate: "0 0" }, { "--p": "100%", translate: "0 -0.035em" }], span(l, w.t, w.end - w.t))), l, 100), [l]);
  return <span ref={el} className="sweep">{l.words.map((w, k) => <span key={k}>{w.text}{" "}</span>)}</span>;
}
/** Only the line's start is known: light runs through it once, in reading order, and it stays lit. */
function Lit({ l }) {
  const el = useRef(), words = l.text.split(" ");
  useLayoutEffect(() => {
    const ms = Math.max(260, Math.min(900, ((l.end || l.t + 3000) - l.t) * 0.4)), n = Math.max(1, l.text.length);
    let at = 0;
    const all = words.map((w, k) => { const a = el.current.children[k].animate([{ "--p": "0%", translate: "0 0.05em" }, { "--p": "100%", translate: "0 0" }], { delay: (ms * at) / n, duration: Math.max(160, (ms * (w.length + 1)) / n + 120), fill: "both", easing: "ease-out" }); at += w.length + 1; return a; });
    return () => { for (const a of all) a.cancel(); };
  }, [l]);
  return <span ref={el} className="sweep">{words.map((w, k) => <span key={k}>{w}{" "}</span>)}</span>;
}
/** Nobody sings for a while: three dots fill up, and shrink away just before the next line. */
function Rest({ l, on }) {
  const el = useRef();
  useLayoutEffect(() => {
    if (!on) return;
    const third = (l.end - l.t - 700) / 3;
    return along([...[...el.current.children].map((d, k) => d.animate([{ opacity: 0.28 }, { opacity: 1 }], span(l, l.t + k * third, third))), el.current.animate([{ scale: 1 }, { scale: 1.12, offset: 0.35 }, { scale: 0 }], span(l, l.end - 850, 520))], l);
  }, [l, on]);
  return <span className="three" ref={el}><i /><i /><i /></span>;
}

/* ---------- your own ---------- */

function Paste({ s }) {
  const [text, setText] = useState("");
  useEffect(() => { navigator.clipboard?.readText?.().then((t) => t && t.length < 60000 && t.includes("\n") && setText((v) => v || t)).catch(() => {}); }, []);
  const l = openLyrics(text);
  const save = () => { if (!text.trim()) return; saveLyrics(s.id, text.trim()); toast("Lyrics saved for everyone."); shut(); };
  return (
    <>
      <h2>Lyrics for {s.title}</h2>
      <textarea autoFocus rows={13} value={text} onChange={(e) => setText(e.target.value)} placeholder={"Paste the words here.\nTimed lyrics work too: [01:02.34] words"} />
      <p className="soft">{!text.trim() ? "They're saved in your cloud, for every device." : l.synced ? `Timed lyrics, ${l.lines.length} lines.` : "They'll move with the song by a guess. Tap along to make it exact."}</p>
      <div className="row end"><button className="btn" onClick={shut}>Cancel</button>{text.trim() && !l.synced && <button className="btn" onClick={() => { save(); ask(<TapSync s={s} text={text} />); }}>Save and time them</button>}<button className="btn main" disabled={!text.trim()} onClick={save}>Save</button></div>
    </>
  );
}

/** Tap (or space) at the start of each line while the song plays: that's its timing. */
function TapSync({ s, text }) {
  const lines = useRef(text.split("\n").map((x) => x.trim()).filter(Boolean)).current;
  const [at, setAt] = useState([]);
  const el = useRef();
  const begin = () => { setAt([]); seek(0); if (!deck.get().on) toggle(); };
  useEffect(begin, []);
  const tap = () => setAt((v) => (v.length < lines.length ? [...v, Math.max(0, deck.get().ms - 150)] : v));
  useEffect(() => {
    const k = (e) => { if (e.code === "Space") { e.preventDefault(); e.stopPropagation(); if (!e.repeat) tap(); } else if (e.key === "Backspace") { e.preventDefault(); setAt((v) => { const w = v.slice(0, -1); seek(Math.max(0, (w.at(-1) ?? 0) - 1000)); return w; }); } };
    addEventListener("keydown", k, true);
    return () => removeEventListener("keydown", k, true);
  }, []);
  useEffect(() => { el.current?.children[at.length]?.scrollIntoView({ block: "center", behavior: "smooth" }); }, [at.length]);
  const done = at.length === lines.length;
  return (
    <>
      <h2>Tap at the start of each line</h2>
      <p className="soft">Press the space bar, or the button. Backspace goes one line back.</p>
      <div className="tapsync" ref={el}>{lines.map((l, i) => <p key={i} className={i < at.length ? "was" : i === at.length ? "on" : ""}>{l}</p>)}</div>
      <div className="row end">
        <button className="btn" onClick={begin}>Start over</button>
        {done && <button className="btn main" onClick={() => { saveLyrics(s.id, toLrc(at.map((t, i) => ({ t, text: lines[i] })))); toast("Timed lyrics saved."); shut(); }}>Save</button>}
        {!done && <button className="btn main" onClick={tap}>Now ({at.length}/{lines.length})</button>}
      </div>
    </>
  );
}
