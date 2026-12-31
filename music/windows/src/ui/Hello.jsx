/* The greeting: letters type in, the name bounces, and a text face blinks, dances and likes being tapped. */
import { useEffect, useMemo, useRef, useState } from "react";
import { DEAR_TAPS, FACES, greeting, TAPS } from "../lib/faces.js";
import { away, opened } from "../lib/away.js";
import { cloud } from "../lib/cloud.js";
import { deck } from "../lib/player.js";
import { store } from "../lib/store.js";
import { go } from "./bits.jsx";

/** A feeling that takes over the face for a moment: feel("liked"). */
const mood = store({ face: null });
let calm;
export function feel(face, ms = 1800) {
  mood.set({ face });
  clearTimeout(calm);
  calm = setTimeout(() => mood.set({ face: null }), ms);
}
/** Hearts that float up from a spot. */
export function hearts(x, y, n = 7) {
  if (matchMedia("(prefers-reduced-motion: reduce)").matches) return;
  for (let i = 0; i < n; i++) {
    const h = document.createElement("i");
    h.className = "heart";
    h.textContent = "♥";
    h.style.cssText = `left:${x}px;top:${y}px;--x:${(Math.random() - 0.5) * 120}px;--r:${(Math.random() - 0.5) * 70}deg;--s:${0.6 + Math.random() * 0.9};animation-delay:${i * 60}ms`;
    h.onanimationend = () => h.remove();
    document.body.append(h);
  }
}

/** Hearts from all over. */
export const rain = (n) => { for (let i = 0; i < n; i++) setTimeout(() => hearts(innerWidth * (0.08 + 0.84 * Math.random()), innerHeight * (0.6 + 0.35 * Math.random()), 4), i * 160); };

/** One face that blinks (or dances). */
export function Face({ name, className = "" }) {
  const [a, b] = FACES[name] || FACES.hi;
  const [shut, setShut] = useState(false);
  useEffect(() => {
    if (matchMedia("(prefers-reduced-motion: reduce)").matches) return;
    let t;
    const dance = name === "dance", sleepy = name === "night";
    const turn = (v) => { setShut(v); t = setTimeout(() => turn(!v), dance ? 430 : sleepy ? 900 : v ? 170 : 1900 + Math.random() * 1800); };
    t = setTimeout(() => turn(true), dance ? 430 : 1500);
    return () => { clearTimeout(t); setShut(false); };
  }, [name]);
  return <span className={`face ${name === "dance" ? "dancing" : ""} ${className}`} aria-hidden>{shut ? b : a}</span>;
}

export const today = () => { const d = new Date(); return `${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`; };

export function Hello() {
  const me = cloud.use((v) => v.me), gift = cloud.use((v) => v.gift), online = cloud.use((v) => v.online), on = deck.use((d) => d.on), felt = mood.use((m) => m.face);
  const hour = new Date().getHours();
  const g = useMemo(() => greeting({ name: me.name?.split(" ")[0] || "", hour, online, away, gift, today: today(), n: opened }), [me.name, hour, online, gift]);
  const [taps, setTaps] = useState(0), [settled, setSettled] = useState(false);
  const count = useRef({ n: 0, at: 0 }), el = useRef();
  useEffect(() => { setSettled(false); const t = setTimeout(() => setSettled(true), 6000); return () => clearTimeout(t); }, [g]);
  useEffect(() => { if (!taps) return; const t = setTimeout(() => setTaps(0), 2600); return () => clearTimeout(t); }, [taps]);
  useEffect(() => { if (g.special) setTimeout(() => { const r = el.current?.getBoundingClientRect(); if (r) hearts(r.left + r.width / 2, r.top, 16); }, 1400); }, [g]);
  const tap = (e) => {
    setTaps((n) => n + 1);
    const c = count.current;
    c.n = Date.now() - c.at < 900 ? c.n + 1 : 1;
    c.at = Date.now();
    if (c.n % 3 === 0) hearts(e.clientX, e.clientY, 4);
    // Five quick taps open the hidden playlist, for whoever has one.
    if (c.n >= 5 && (gift?.ours?.length || gift?.opens?.length)) { c.n = 0; hearts(e.clientX, e.clientY, 14); go({ at: "ours" }); }
  };
  const face = felt || (settled && on && !g.special ? "dance" : g.face);
  const kinds = gift ? DEAR_TAPS : TAPS;
  const letters = [...new Intl.Segmenter().segment(g.text)].map((x) => x.segment), start = letters.length * 42;
  return (
    <h1 className="greet" aria-label={`${g.text} ${g.name}`} key={g.text + g.name}>
      <span aria-hidden>{letters.map((c, i) => <i key={i} style={{ animationDelay: `${i * 42}ms` }}>{c === " " ? "\u00a0" : c}</i>)}</span>
      {g.name && <b aria-hidden style={{ animationDelay: `${start + 60}ms` }}>{g.name}</b>}
      <button ref={el} aria-label="Say hi back" style={{ animationDelay: `${start + 320}ms` }} onClick={tap}>
        {taps && !felt ? <span key={taps} className="face tapped" aria-hidden>{kinds[(taps - 1) % kinds.length]}</span> : <Face key={face} name={face} />}
      </button>
    </h1>
  );
}
