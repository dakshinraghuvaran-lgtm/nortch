/* The cover in the big player: its colors behind everything, and its three looks. (Android: ui/Art.kt.) */
import { useEffect, useRef, useState } from "react";
import { coverUrl } from "../lib/files.js";
import { deck, queue } from "../lib/player.js";
import { prefs } from "../lib/store.js";
import { ask, calm, Cover, shut } from "./bits.jsx";

/* ---------- colors ---------- */

const parts = (c) => { const n = parseInt((c || "#5a4a78").slice(1), 16); return [n >> 16, (n >> 8) & 255, n & 255]; };
const light = (c) => { const [r, g, b] = c.map((v) => ((v /= 255) <= 0.04045 ? v / 12.92 : ((v + 0.055) / 1.055) ** 2.4)); return 0.2126 * r + 0.7152 * g + 0.0722 * b; };
/** The same color, dark enough for white words. `most`: how light it may be (0 to 1). */
export function deep(color, most = 0.11) {
  let c = parts(color);
  for (let n = 0; light(c) > most && n < 40; n++) c = c.map((v) => v * 0.92);
  return `rgb(${c.map(Math.round).join(" ")})`;
}

const SIDE = 112, kept = new Map();
/** A cover so small and soft that it's only colors: the whole of it, and a spot of it without edges. */
function colorsOf(path) {
  if (!kept.has(path)) {
    const job = (async () => {
      const url = await coverUrl(path);
      const b = await createImageBitmap(await (await fetch(url)).blob(), { resizeWidth: 28, resizeHeight: 28, resizeQuality: "medium" });
      const canvas = (n) => { const c = document.createElement("canvas"); c.width = c.height = n; return [c, c.getContext("2d")]; };
      const [small, s] = canvas(28);
      s.drawImage(b, 0, 0);
      const d = s.getImageData(0, 0, 28, 28).data;
      let sum = 0;
      for (let i = 0; i < d.length; i += 4) sum += 0.3 * d[i] + 0.59 * d[i + 1] + 0.11 * d[i + 2];
      const mean = sum / (d.length / 4);
      // A little livelier, and at most half bright: white words shouldn't get lost on it.
      const [all, a] = canvas(SIDE), [spot, p] = canvas(SIDE);
      a.filter = `blur(9px) saturate(1.35) brightness(${Math.min(1, 118 / Math.max(1, mean)).toFixed(3)})`;
      a.drawImage(small, -16, -16, SIDE + 32, SIDE + 32);
      p.drawImage(all, 0, 0);
      const g = p.createRadialGradient(SIDE / 2, SIDE / 2, 0, SIDE / 2, SIDE / 2, SIDE / 2);
      for (let i = 0; i <= 10; i++) { const x = 1 - i / 10; g.addColorStop(i / 10, `rgb(0 0 0 / ${x * x * (3 - 2 * x)})`); }
      p.globalCompositeOperation = "destination-in";
      p.fillStyle = g;
      p.fillRect(0, 0, SIDE, SIDE);
      return { all, spot };
    })();
    kept.set(path, job);
    job.catch(() => kept.delete(path));
    if (kept.size > 24) kept.delete(kept.keys().next().value);
  }
  return kept.get(path);
}

/** The whole picture turns, and two soft spots of it go around on their own ways. `t`: seconds. */
function drift(g, w, h, { all, spot }, t, much) {
  const put = (b, x, y, z, turn, a) => { g.save(); g.globalAlpha = much * a; g.translate(x, y); g.rotate(turn); g.drawImage(b, -z / 2, -z / 2, z, z); g.restore(); };
  put(all, w / 2, h / 2, Math.hypot(w, h) * 1.04, t * 0.054, 1);
  for (const i of [0, 1]) {
    const a = 0.9 + i * 2.6 + t * (i ? -0.12 : 0.17);
    put(spot, w / 2 + Math.cos(a) * w * 0.36, h / 2 + Math.sin(a) * h * 0.3, Math.max(w, h) * (0.95 + 0.25 * i), 2.6 * (i + 1) - t * 0.087, 0.85);
  }
}
let clock = 0; // (Goes on where it was, also in the next song.)
/** What the cover melts into. While `moving`, it drifts around slowly: a small picture, a dozen times a second. */
export function Colors({ path, moving = false, className = "" }) {
  const el = useRef(), st = useRef({ now: null, was: null, at: 0 }), kick = useRef(() => {});
  useEffect(() => {
    let on = true;
    const show = (p) => { if (!on) return; const s = st.current; s.was = s.now; s.now = p; s.at = s.was ? performance.now() : 0; kick.current(); };
    path ? colorsOf(path).then(show, () => show(null)) : show(null);
    return () => { on = false; };
  }, [path]);
  useEffect(() => {
    const cv = el.current, g = cv.getContext("2d");
    let f = 0, last = 0;
    const draw = (now) => {
      f = 0;
      const { now: p, was, at } = st.current, k = calm() ? 1 : Math.min(1, (now - at) / 900);
      if (now - last >= (k < 1 ? 15 : 80)) {
        if (moving && last) clock += Math.min(now - last, 200) / 1000;
        last = now;
        g.clearRect(0, 0, cv.width, cv.height);
        if (was && k < 1) drift(g, cv.width, cv.height, was, clock, 1);
        if (p) drift(g, cv.width, cv.height, p, clock, was ? k : 1);
      }
      if (moving || k < 1) f = requestAnimationFrame(draw);
    };
    kick.current = () => { last = 0; if (!f) f = requestAnimationFrame(draw); };
    const size = new ResizeObserver(([{ contentRect: r }]) => { const h = Math.max(24, Math.min(240, Math.round((160 * r.height) / Math.max(1, r.width)))); if (cv.height !== h) cv.height = h; kick.current(); });
    size.observe(cv);
    return () => { size.disconnect(); cancelAnimationFrame(f); kick.current = () => {}; };
  }, [moving]);
  return <canvas ref={el} className={`colors ${className}`} width={160} height={100} aria-hidden />;
}
/** Whether they move: switched on, and not too much for whoever asked for less motion. */
export const useMoving = () => prefs.use((p) => p.drift) && !calm();

/* ---------- the three looks ---------- */

export const LOOKS = [["full", "Full cover"], ["frame", "Framed"], ["record", "Record"]];

/** A record turns while it plays; it takes a moment to get going, and to stop. */
function useSpin(on) {
  const el = useRef(), a = useRef(null), t = useRef(0);
  useEffect(() => {
    if (calm()) return;
    a.current = el.current.animate([{ rotate: "0deg" }, { rotate: "360deg" }], { duration: 8600, iterations: Infinity });
    a.current.playbackRate = 0;
    return () => { clearInterval(t.current); a.current.cancel(); };
  }, []);
  useEffect(() => {
    if (!a.current) return;
    clearInterval(t.current);
    t.current = setInterval(() => {
      const r = a.current.playbackRate, to = on ? 1 : 0, x = Math.abs(to - r) < 0.03 ? to : r + (to - r) * 0.16;
      a.current.playbackRate = x;
      if (x === to) clearInterval(t.current);
    }, 60);
  }, [on]);
  return el;
}
/** The arm: beside the record, or on it; it goes inwards with the song. */
function Arm({ on }) {
  const part = deck.use((d) => (d.length ? Math.round((d.ms / d.length) * 200) / 200 : 0));
  return (
    <svg className="arm" viewBox="0 0 100 100" aria-hidden>
      <g style={{ rotate: `${on ? 21 * part - 6.5 : -17}deg` }}>
        <path d="M93 5V45C93 51 92 53 89 58" transform="translate(1.2 1.6)" stroke="#00000059" strokeWidth="2.6" />
        <path d="M93 5V45C93 51 92 53 89 58" stroke="#d9d4df" strokeWidth="1.7" />
        <rect x="86.8" y="56.5" width="4.4" height="8" rx="1.2" fill="#2a2730" stroke="#d9d4df" strokeWidth="0.5" transform="rotate(35 89 58)" />
      </g>
      <circle cx="93" cy="5" r="5" fill="#2a2730" stroke="#ffffff66" strokeWidth="0.6" /><circle cx="93" cy="5" r="1.9" fill="#d9d4df" />
    </svg>
  );
}
function Record({ s, on }) {
  const el = useSpin(on);
  return <div className="vinyl"><span className="turn" ref={el}><Cover path={s.cover} round data-cover="" /></span><i /></div>;
}

/** The cover as it's chosen in the settings. When the song changes, the old one leaves and the new one comes from the side it's on. */
export function Art({ s, look }) {
  const on = deck.use((d) => d.on), i = queue.use((q) => q.i);
  const [two, setTwo] = useState([{ s, i, way: 0 }]), now = two.at(-1);
  if (now.s.id !== s.id) { const way = i < now.i ? -1 : 1; setTwo([{ ...now, gone: way }, { s, i, way }]); }
  useEffect(() => { if (two.length < 2) return; const t = setTimeout(() => setTwo((v) => v.slice(-1)), 700); return () => clearTimeout(t); }, [two]);
  return (
    <div className={`sleeve ${look} ${on ? "" : "still"}`}>
      {two.map((x) => <div key={x.s.id} style={{ "--way": x.gone || x.way }} className={x.gone ? "gone" : x.way ? "new" : ""}>{look === "record" ? <Record s={x.s} on={on && !x.gone} /> : <Cover path={x.s.cover} data-cover="" />}</div>)}
      {look === "record" && <Arm on={on && two.length < 2} />}
    </div>
  );
}

/* ---------- choosing one ---------- */

/** The three of them, small, with the song's own cover. */
export function LookPicker({ s }) {
  const look = prefs.use((p) => p.look);
  return (
    <div className="looks">
      {LOOKS.map(([id, name]) => (
        <button key={id} className={look === id ? "on" : ""} aria-pressed={look === id} onClick={() => prefs.set({ look: id })}>
          <span className={`shot ${id}`}>
            <Colors path={s?.cover} />
            <span>{id === "record" ? <span className="vinyl"><Cover path={s?.cover} round /><i /></span> : <Cover path={s?.cover} />}<b /><b /><em /></span>
            <span className="shotwords"><b /><b /><b /><b /></span>
          </span>
          {name}
        </button>
      ))}
    </div>
  );
}
export const openLooks = (s) => ask(<Looks s={s} />);
function Looks({ s }) {
  const p = prefs.use();
  return (
    <>
      <h2>Player look</h2>
      <LookPicker s={s} />
      <div className="item"><span><b>Moving colors</b><small>The cover's colors drift behind the song.</small></span><input type="checkbox" checked={p.drift} aria-label="Moving colors" onChange={(e) => prefs.set({ drift: e.target.checked })} /></div>
      <div className="row end"><button className="btn main" onClick={shut}>Done</button></div>
    </>
  );
}
/* ---------- the big player grows out of the small one ---------- */

const EASE = "cubic-bezier(0.2, 0.85, 0.25, 1)";
/**
 * `box`: the big player. It opens from where the small one is, and the cover flies up to its place;
 * with `up` false, all of that back. Gives { done, turn(up), end() }: turn changes its mind on the way.
 */
export function lift(box, up) {
  const bar = document.querySelector(".island"), r = bar?.getBoundingClientRect(), all = [];
  const ms = calm() || !r?.width ? 0 : up ? 640 : 480;
  const go = (el, frames) => { if (el) all.push(el.animate(up ? frames : frames.toReversed().map((f) => ("offset" in f ? { ...f, offset: 1 - f.offset } : f)), { duration: ms, easing: EASE, fill: "both" })); };
  const small = bar?.querySelector(".what .cover"), pic = small?.querySelector("img"), big = [...box.querySelectorAll("[data-cover]")].at(-1);
  const melts = big?.closest(".sleeve.full"), disc = big?.closest(".vinyl");
  let fly = null;
  if (ms) {
    go(box, [{ clipPath: `inset(${r.top}px ${innerWidth - r.right}px ${innerHeight - r.bottom}px ${r.left}px round 30px)` }, { clipPath: "inset(0px 0px 0px 0px round 0px)" }]);
    go(box, [{ opacity: 0 }, { opacity: 1, offset: 0.13 }, { opacity: 1 }]);
    // What's written in it, and the app behind it.
    for (const el of box.querySelectorAll(":scope > header, .side > :not(.sleeve), .stage > :not(.side)")) go(el, [{ opacity: 0, translate: "0 30px" }, { opacity: 0, translate: "0 24px", offset: 0.25 }, { opacity: 1, translate: "0 0" }]);
    go(document.querySelector("main"), [{ opacity: 1, scale: 1 }, { opacity: 0.25, scale: 0.965 }]);
    go(document.querySelector(".rail"), [{ opacity: 1 }, { opacity: 0.25 }]);
    if (big && pic) {
      // (Measured without what's moving it: a paused cover is smaller.)
      const a = small.getBoundingClientRect(), b = big.getBoundingClientRect(), k = a.width / b.width, round = getComputedStyle(big).borderRadius;
      fly = pic.cloneNode();
      fly.className = "fly";
      fly.style.cssText = `left:${b.left}px;top:${b.top}px;width:${b.width}px;height:${b.height}px`;
      box.querySelector(".colors").after(fly);
      const way = [{ transform: `translate(${a.left - b.left}px, ${a.top - b.top}px) scale(${k})` }, { transform: "none" }];
      go(fly, way);
      go(fly, [{ borderRadius: `${16 / k}px` }, { borderRadius: melts ? "0px" : round.includes("%") ? `${b.width / 2}px` : round }]);
      // The full cover has no edges: it flies along, and the one with edges fades. The others just take its place.
      if (melts) { go(fly, [{ opacity: 1 }, { opacity: 1, offset: 0.35 }, { opacity: 0, offset: 0.95 }, { opacity: 0 }]); go(melts, way); }
      else big.style.visibility = "hidden";
      if (disc) go(disc.closest(".sleeve"), [{ opacity: 0 }, { opacity: 0, offset: 0.3 }, { opacity: 1 }]);
    }
  }
  let way = up;
  return {
    done: Promise.all(all.map((a) => a.finished)).catch(() => {}),
    turn(to) { if (to === way) return; way = to; for (const a of all) a.reverse(); },
    end() { for (const a of all) a.cancel(); fly?.remove(); if (big) big.style.visibility = ""; },
  };
}
