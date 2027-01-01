/*
 * The face with a body dances to what plays, and the words of the song come out of its mouth. For the
 * two of them there are two; for everyone else there's one. (Android: ui/Dance.kt.)
 */
import { useEffect, useMemo, useRef, useState } from "react";
import { MoreHorizontal } from "lucide-react";
import { beatsOf, ear, listen } from "../lib/beat.js";
import { both, cloud, duo } from "../lib/cloud.js";
import { lineAt, singable } from "../lib/lrc.js";
import { lyrics } from "../lib/lyrics.js";
import { deck, toggle, where } from "../lib/player.js";
import { prefs, store } from "../lib/store.js";
import { vibeOf } from "../lib/vibe.js";
import { calm, nav, openMenu, Tap } from "./bits.jsx";
import { air, APART, Being, flames, FLOOR, pen } from "./figure.js";
import { useSong } from "./Island.jsx";
import { useDear } from "./Wish.jsx";

const { PI, sin, min, max } = Math;

/* ---------- what kind of song ---------- */

/** What it can be told to dance to a song. */
const WAYS = [["", "By itself"], ["love", "Love"], ["fire", "Fire"], ["party", "Party"], ["calm", "Calm"], ["sad", "Sad"]];
/** (Told when the beats of a song are known.) */
const heard = store({ n: 0 });
/** love | fire | party | calm | sad: what somebody picked for this song, what it says itself, or what it sounds like. */
function useVibe(s) {
  const own = prefs.use((p) => p.vibes?.[s?.id]), shown = lyrics.use((l) => (l.song === s?.id ? l.shown : null));
  heard.use();
  const told = useMemo(() => (s ? vibeOf(s, shown ? (shown.synced ? shown.lines.map((l) => l.text).join(" ") : shown.plain) : "") : ""), [s, shown]);
  const b = s && beatsOf(s.id);
  return !s ? "calm" : own || told || (b && b.drive < 0.75 ? "calm" : "party");
}
const pick = (id, way) => prefs.set((p) => { const { [id]: _, ...rest } = p.vibes || {}; return { vibes: way ? { ...rest, [id]: way } : rest }; });

/* ---------- the words ---------- */

const LEAD = 140, FLY = 400, OUT = 420;
/** When each word of a line is sung: known, or spread over the time it has. */
function startsOf(l) {
  if (l.words) return l.words.map((w) => w.t);
  const run = min((l.end - l.t) * 0.72, 500 + l.text.length * 105);
  let at = 0;
  return l.text.split(/\s+/).map((w) => { const t = l.t + (run * at) / max(1, l.text.length); at += w.length + 1; return t; });
}
const family = () => getComputedStyle(document.documentElement).getPropertyValue("--head");

/** The line that's sung: each word flies from the mouth to its place. The one before floats off. */
class Voice {
  rows = []; two = false; now = null; old = null; room = ""; font = family();
  set(rows) { if (rows !== this.rows) { this.rows = rows; this.now = this.old = null; } }
  /** How long ago this one of them began a word (ms); less than 0: it's not its turn, or nobody sings. */
  age(right) {
    const t = where() + LEAD, i = lineAt(this.rows, t), l = this.rows[i];
    if (!l?.text || (this.two && right !== (i % 2 === 1))) return -1;
    return t - ((this.starts ??= new Map()).get(l) || this.starts.set(l, startsOf(l)).get(l)).findLast((s) => s <= t) || 0;
  }
  /** As large as it can be in three rows. */
  row(g, i, [x, y, w, h], middle, sizes) {
    const l = this.rows[i], words = l.text.split(/\s+/), starts = startsOf(l);
    let z, lines, high;
    for (z of sizes) {
      g.font = `700 ${z}px ${this.font}`;
      high = z * 1.24;
      const gap = g.measureText(" ").width;
      lines = [{ w: -gap, all: [] }];
      words.forEach((text, n) => { const wide = g.measureText(text).width; let r = lines.at(-1); if (r.all.length && r.w + gap + wide > w) lines.push((r = { w: -gap, all: [] })); r.all.push({ text, n, wide, at: r.w + gap }); r.w += gap + wide; });
      if (lines.length <= 3 && lines.length * high <= h && lines.every((r) => r.w <= w)) break;
    }
    const top = middle ? y + h - lines.length * high : y + (h - lines.length * high) / 2;
    return { i, z, end: min(l.end, starts.at(-1) + 4500), all: lines.flatMap((r, k) => r.all.map((o) => ({ text: o.text, x: x + (middle ? (w - r.w) / 2 : 0) + o.at + o.wide / 2, y: top + (k + 0.5) * high, from: starts[o.n] }))) };
  }
  /** `room`: where the words go; `mouth`: where they come from. */
  draw(g, room, mouth, middle, sizes, hot, still) {
    if (!this.rows.length) return;
    const t = where() + LEAD, i = lineAt(this.rows, t), key = room.join() + sizes[0];
    if (this.room !== key) { this.room = key; this.now = this.old = null; }
    if (this.now?.i !== i) { this.old = this.now?.i === i - 1 ? this.now : null; this.now = i >= 0 && this.rows[i].text ? this.row(g, i, room, middle, sizes) : null; }
    g.textAlign = "center"; g.textBaseline = "middle";
    const put = (r, w, x, y, z, a, lit) => {
      if (a <= 0.01) return;
      g.save(); g.globalAlpha = min(1, a); g.translate(x, y); if (z !== 1) g.scale(z, z);
      g.font = `700 ${r.z}px ${this.font}`; g.shadowColor = "#00000059"; g.shadowBlur = 8; g.shadowOffsetY = 2;
      g.fillStyle = lit > 0.01 ? `color-mix(in oklab, ${hot} ${(lit * 75).toFixed(0)}%, #fff)` : "#fff";
      g.fillText(w.text, 0, 0); g.restore();
    };
    if (this.old) { const k = (t - this.old.end) / OUT; if (k < 1 && !still) for (const w of this.old.all) put(this.old, w, w.x, w.y - 34 * k * k, 1, (1 - max(0, k)) * 0.8, 0); else this.old = null; }
    const r = this.now;
    if (!r) return;
    const [fx, fy] = mouth(this.two && r.i % 2 === 1), gone = min(1, max(0, (t - r.end) / OUT)), up = 34 * gone * gone;
    for (const w of r.all) {
      const k = still ? (t < w.from ? 0 : 1) : (t - w.from) / FLY;
      if (k <= 0) continue;
      if (k >= 1) { put(r, w, w.x, w.y - up, 1, 1 - gone, still ? 0 : max(0, 1 - (t - w.from - FLY) / 700)); continue; }
      // (A little further than its place, and back.)
      const u = k - 1, e = 1 + 2.2 * u * u * u + 1.2 * u * u;
      put(r, w, fx + (w.x - fx) * e, fy + (w.y - up - fy) * e - sin(k * PI) * 22, 0.16 + 0.84 * e, k * 4, 1);
    }
  }
}

/* ---------- who dances ---------- */

/** Whom there are two figures for, if there's anyone: what each is called, and whether they hear this song right now too. */
function usePair(s) {
  const x = useDear(), v = cloud.use(), chosen = prefs.use((p) => p.duo);
  if (!x || !duo(v, chosen)) return null;
  const now = x.m.now;
  return { her: !!v.gift, names: [v.gift?.nick || v.me.name?.split(" ")[0] || "", x.who], together: !!now?.on && Date.now() - now.at < 100000 && (!s || now.song === s.id) };
}
/** How far hands and light may reach past the edge (styles.css). */
const EDGE = 64;
const HERS = "#ffe3ee", STRIP = [34, 30, 26, 22, 18, 15], STAGE = [54, 46, 40, 34, 28, 23, 19];

/** Where the figures stand, and where the words have room. */
function place(w, h, kind, two) {
  const strip = kind === "strip", u = strip ? min(h / 262, (w * (two ? 0.46 : 0.34)) / (two ? APART + 176 : 200)) : min((h * 0.6) / 232, w / (two ? 470 : 300));
  const off = two ? (APART / 2) * u : 0, y = h - (FLOOR + 10) * u - (two && !strip ? 22 : 0), x = strip ? off + (two ? 112 : 126) * u : w / 2;
  return { u, off, x, y, room: strip ? [x + off + 130 * u, 8, max(60, w - x - off - 130 * u - 12), h - 16] : [w * 0.04, 6, w * 0.92, max(h * 0.28, y - 84 * u) - 6] };
}

/**
 * The show on two sheets: the light and the flames, and the figures with the words. `now()` gives what
 * there is to know: { on, vibe, pair, rows, length }. Nothing is drawn while nothing moves.
 */
function stage(back, front, kind, now) {
  const a = new Being(), b = new Being(), voice = new Voice(), hear = ear(), A = back.getContext("2d"), B = front.getContext("2d"), q = pen(B), still = calm();
  b.mirror = true;
  let f = 0, timer = 0, last = 0, since = 9, noted = 0, w = 0, h = 0, d = 1, gone = false;
  const paint = (t) => {
    const s = now(), two = !!s.pair, p = place(w, h, kind, two), her = s.pair?.her, hot = s.vibe === "love" || two ? "#ff7eb0" : "#ff7a59";
    A.setTransform(d, 0, 0, d, EDGE * d, EDGE * d); A.clearRect(-EDGE, -EDGE, w + 2 * EDGE, h + 2 * EDGE);
    A.translate(p.x, p.y); A.scale(p.u, p.u);
    air(A, s.vibe, a, two);
    flames(A, a.clock, a.level, a.fire, two ? 200 : 112, FLOOR + 4, -62);
    B.setTransform(d, 0, 0, d, EDGE * d, EDGE * d); B.clearRect(-EDGE, -EDGE, w + 2 * EDGE, h + 2 * EDGE);
    if (two) { B.save(); B.translate(p.x + p.off, p.y); B.scale(p.u, p.u); b.draw(q, her ? "#fff" : HERS, t); B.restore(); }
    B.save(); B.translate(p.x - p.off, p.y); B.scale(p.u, p.u); a.draw(q, her ? HERS : "#fff", t); B.restore();
    if (two && kind !== "strip") s.pair.names.forEach((name, i) => { B.font = `600 14px ${getComputedStyle(front).fontFamily}`; B.textAlign = "center"; B.textBaseline = "alphabetic"; B.fillStyle = "#ffffffd9"; B.fillText(name + (i && s.pair.together ? "  \u2665 hears it too" : ""), p.x + (i ? p.off : -p.off), p.y + (FLOOR + 14) * p.u + 15); });
    if (s.on) voice.draw(B, p.room, (right) => { const [x, y] = (right ? b : a).mouth(); return [p.x + (right ? p.off : -p.off) + x * p.u, p.y + y * p.u]; }, kind !== "strip", kind === "strip" ? STRIP : STAGE, hot, still);
  };
  const ready = () => {
    const s = now(), two = !!s.pair;
    voice.set(s.rows); voice.two = two;
    for (const x of [a, b]) { x.two = two; if (x.vibe !== s.vibe) { x.vibe = s.vibe; x.left = 0; } if (x.dancing !== s.on) { x.dancing = s.on; if (!s.on) x.rest(); } }
    a.wears = two ? (s.pair.her ? "bow" : "phones") : s.wears || ""; b.wears = two ? (s.pair.her ? "phones" : "bow") : "";
  };
  const frame = (t) => {
    f = 0;
    if (gone || !w) return;
    if (t - last < 11 && t > last) { f = requestAnimationFrame(frame); return; }
    const dt = min(0.034, max(0.001, (t - last) / 1000));
    last = t;
    ready();
    const s = now(), e = hear(s.on ? beatsOf(s.id) : null, where());
    since += dt;
    if (s.on) {
      const falls = e.there ? (e.hit > 0 && since > a.slow) || since > a.slow + 0.75 : since > max(0.55, a.slow);
      if (falls) {
        since = 0;
        const n = e.hit || 0.5;
        a.step(n); if (s.pair) b.same(a, n);
        // Nobody sings: notes. In love: hearts.
        const age = voice.rows.length ? max(voice.age(false), voice.age(true)) : -1;
        if (++noted % 4 === 0) { if (s.vibe === "love") { a.float("h", 1, t); if (s.pair) b.float("h", 1, t); } else if (age < 0 || age > 2500) a.float("n", 1, t); }
      } else if (e.hit) { a.v[37] += 34 * e.hit; b.v[37] += 34 * e.hit; }
    }
    a.go(dt, t, e, voice.age(false)); if (s.pair) b.go(dt, t, e, voice.age(true));
    paint(t);
    // (Standing still, it only blinks now and then.)
    if (s.on || !a.still() || (s.pair && !b.still())) f = requestAnimationFrame(frame);
    else { clearTimeout(timer); timer = setTimeout(wake, max(60, min(a.blink, s.pair ? b.blink : 1e12) - performance.now())); }
  };
  const wake = () => {
    if (gone || f) return;
    if (still) { ready(); const s = now(); for (const x of [a, b]) x.be("sway", 0, s.vibe, s.on); return paint(0); }
    f = requestAnimationFrame((t) => { last = t - 16; frame(t); });
  };
  const size = new ResizeObserver(() => {
    w = front.clientWidth - 2 * EDGE; h = front.clientHeight - 2 * EDGE; d = min(2, devicePixelRatio || 1);
    for (const c of [back, front]) { c.width = Math.round((w + 2 * EDGE) * d); c.height = Math.round((h + 2 * EDGE) * d); }
    if (w > 0 && h > 0) { ready(); paint(performance.now()); wake(); }
  });
  size.observe(front);
  // (Less motion is asked for: only the words change.)
  const off = still ? deck.sub(wake) : () => {};
  document.fonts?.load(`700 30px ${voice.font}`).then(() => { voice.room = ""; wake(); }, () => {});
  return { wake, poke: () => { if (!still) { a.poke(performance.now()); wake(); } }, end() { gone = true; off(); size.disconnect(); cancelAnimationFrame(f); clearTimeout(timer); }, a, b, be: (name, k, vibe) => { cancelAnimationFrame(f); gone = true; ready(); for (const x of [a, b]) { x.vibe = vibe; x.be(name, k, vibe); } paint(0); } };
}

/** The show. `kind`: "strip" (beside the words, on the first page) | "stage" (the words above it). */
export function Show({ s, kind, on, poke }) {
  const vibe = useVibe(s), pair = usePair(s), shown = lyrics.use((l) => (l.song === s.id && l.shown?.synced ? l.shown : null));
  const rows = useMemo(() => (shown ? singable(shown.lines, s.ms) : []), [shown, s.ms]);
  const back = useRef(), front = useRef(), st = useRef(), know = useRef();
  // (By itself it still wears what it wears beside the other one.)
  const wears = cloud.use((v) => (!both(v) ? "" : v.gift ? "bow" : "phones"));
  know.current = { id: s.id, on, vibe, pair, rows, wears };
  useEffect(() => { st.current = stage(back.current, front.current, kind, () => know.current); if (window.__stage) window.__stage(st.current, kind); return () => st.current.end(); }, [kind]);
  useEffect(() => { if (on) listen(s, () => heard.set((h) => ({ n: h.n + 1 }))); }, [s.id, on]);
  useEffect(() => st.current.wake());
  return (
    <div className="show" role="img" aria-label={`${pair ? "Two figures that dance" : "A figure that dances"} to ${s.title}`} onPointerDown={poke ? () => st.current.poke() : undefined}>
      <canvas ref={back} className="light" aria-hidden /><canvas ref={front} aria-hidden />
    </div>
  );
}

/* ---------- on the pages ---------- */

const PRESS = ["Press play\u2026 I'm ready", "Give me a beat", "One song? Pleaseee", "My feet are itching\u2026", "Wake me up with a song"];
/** Under the greeting, as long as there's a song: who dances to it, and its words. Pressed, the whole stage opens. */
export function Dances() {
  const s = useSong(), on = deck.use((d) => d.on), dancer = prefs.use((p) => p.dancer), pair = usePair(s), open = nav.use((v) => v.now);
  const none = lyrics.use((l) => l.song === s?.id && l.state !== "load" && !l.shown?.synced);
  // (Behind the big player nobody sees it.)
  const [away, setAway] = useState(open);
  useEffect(() => { if (!open) return setAway(false); const t = setTimeout(() => setAway(true), 900); return () => clearTimeout(t); }, [open]);
  if (!s || !dancer) return null;
  const line = !on ? PRESS[(s.ms || 0) % PRESS.length] : none ? s.title : "";
  return (
    <button className={`dances ${pair ? "two" : ""}`} aria-label={on ? "The whole stage" : "Play"} onClick={() => (on ? nav.set({ now: true, panel: "dance" }) : toggle())}>
      {!away && <Show s={s} kind="strip" on={on} />}
      {line && <span key={line}><b>{line}</b>{on && <small>{s.artist}</small>}</span>}
    </button>
  );
}
/** In the big player: the whole stage. */
export function Stage({ s }) {
  const on = deck.use((d) => d.on), way = prefs.use((p) => p.vibes?.[s.id] || ""), bare = lyrics.use((l) => l.song === s.id && l.state !== "load" && !l.shown?.synced);
  const ways = (e) => openMenu(e, WAYS.map(([id, name]) => ["", `${id === way ? "\u2713 " : ""}${name}`, () => pick(s.id, id)]));
  return (
    <div className="lyrics onstage">
      <div className="ltools"><Tap label="How it takes this song" onClick={ways}><MoreHorizontal /></Tap></div>
      <Show s={s} kind="stage" on={on} poke />
      {bare && <p className="untold">{s.title}<small>{on ? s.artist : "Press play, and it dances."}</small></p>}
    </div>
  );
}
