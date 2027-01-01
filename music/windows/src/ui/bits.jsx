import { useEffect, useId, useLayoutEffect, useRef, useState } from "react";
import { Music2 } from "lucide-react";
import line from "../line.webp";
import { coverUrl } from "../lib/files.js";
import { first, shade } from "../lib/letters.js";
import { prefs, store, toasts } from "../lib/store.js";

/* ---------- how things move ---------- */

/** Someone asked Windows for less motion. */
export const calm = () => matchMedia("(prefers-reduced-motion: reduce)").matches;
/** A spring for animations. `w`: how fast; `z`: how soon it settles (below 1 it goes a little too far first). */
export function spring(w, z, ms) {
  const d = w * Math.sqrt(1 - z * z), n = 44;
  const at = (t) => 1 - Math.exp(-z * w * t) * (Math.cos(d * t) + ((z * w) / d) * Math.sin(d * t));
  return { duration: ms, easing: `linear(${Array.from({ length: n + 1 }, (_, i) => (i === n ? 1 : at(((i / n) * ms) / 1000).toFixed(4))).join(", ")})` };
}

/* ---------- where you are ---------- */

/** `now`: the big player is open; `panel`: what's beside the cover there (lyrics, queue, dance or nothing). */
export const nav = store({ stack: [{ at: "home" }], i: 0, now: false, panel: "lyrics" });
export function go(view) {
  const { stack, i } = nav.get();
  if (JSON.stringify(stack[i]) === JSON.stringify(view)) return nav.set({ now: false });
  nav.set({ stack: [...stack.slice(0, i + 1), view].slice(-40), i: Math.min(i + 1, 39), now: false });
}
export const step = (d) => nav.set((v) => ({ i: Math.max(0, Math.min(v.stack.length - 1, v.i + d)), now: false }));

/* ---------- pictures ---------- */

/** `s`: whose cover it is. Without a picture its name is there: the first letters, or all of it where there's room. */
export function Cover({ s, path = s?.cover, name = s?.title, by = s?.artist, size, round, className = "", alt = "", ...p }) {
  const [url, setUrl] = useState(null);
  const el = useRef();
  useEffect(() => {
    setUrl(null);
    if (!path) return;
    let on = true;
    const get = () => coverUrl(path).then((u) => on && setUrl(u)).catch(() => on && setUrl(false));
    const seen = new IntersectionObserver(([e]) => { if (e.isIntersecting) { seen.disconnect(); get(); } }, { rootMargin: "300px" });
    seen.observe(el.current);
    return () => { on = false; seen.disconnect(); };
  }, [path]);
  return (
    <span ref={el} className={`cover ${round ? "round" : ""} ${className}`} style={size ? { width: size, height: size } : undefined} {...p}>
      {url ? <img src={url} alt={alt} draggable={false} /> : name && (!path || url === false) ? <span className={`letters ${[...name].length > 22 ? "long" : ""}`} style={{ "--c": shade(name) }} aria-hidden><i>{first(name)}</i><b>{name}</b>{by && <small>{by}</small>}</span> : <Music2 aria-hidden />}
    </span>
  );
}
/** Four covers for a playlist; one when it has fewer. */
export function Mosaic({ songs, name = songs[0]?.title, by, className = "" }) {
  const covers = [...new Set(songs.map((s) => s.cover).filter(Boolean))];
  if (covers.length < 4) return <Cover path={covers[0]} name={name} by={by} className={className} />;
  return <span className={`cover mosaic ${className}`}>{covers.slice(0, 4).map((c) => <Cover key={c} path={c} />)}</span>;
}

/* ---------- menus ---------- */

export const menu = store({ items: null });
/** items: [icon, text, action] | null (a line) */
export function openMenu(e, items) {
  e.preventDefault();
  e.stopPropagation();
  const r = e.currentTarget?.getBoundingClientRect?.();
  const at = e.type === "contextmenu" || !r ? { x: e.clientX, y: e.clientY } : { x: r.right, y: r.bottom + 6 };
  menu.set({ items, ...at });
}
export function Menu() {
  const { items, x, y } = menu.use();
  const el = useRef();
  useLayoutEffect(() => {
    if (!items) return;
    const m = el.current, r = m.getBoundingClientRect();
    m.style.left = Math.max(8, Math.min(x, innerWidth - r.width - 8)) + "px";
    m.style.top = Math.max(8, Math.min(y, innerHeight - r.height - 8)) + "px";
    m.querySelector("button")?.focus({ preventScroll: true });
  }, [items, x, y]);
  if (!items) return null;
  const close = () => menu.set({ items: null });
  const move = (e) => {
    const all = [...el.current.querySelectorAll("button")], i = all.indexOf(document.activeElement);
    if (e.key === "ArrowDown") all[(i + 1) % all.length].focus();
    else if (e.key === "ArrowUp") all[(i - 1 + all.length) % all.length].focus();
    else if (e.key === "Escape") close();
    else return;
    e.preventDefault();
    e.stopPropagation();
  };
  return (
    <div className="veil clear" onPointerDown={close} onContextMenu={(e) => { e.preventDefault(); close(); }}>
      <div ref={el} className="menu" role="menu" onPointerDown={(e) => e.stopPropagation()} onKeyDown={move}>
        {items.map((it, i) => it ? (
          <button key={i} role="menuitem" className={it[3] || ""} onClick={() => { close(); it[2](); }}>{it[0]}<span>{it[1]}</span></button>
        ) : <hr key={i} />)}
      </div>
    </div>
  );
}

/* ---------- dialogs ---------- */

export const dialog = store({ body: null });
export const ask = (body) => dialog.set({ body });
export const shut = () => dialog.set({ body: null });
export function Dialog() {
  const { body } = dialog.use();
  useEffect(() => {
    if (!body) return;
    const k = (e) => e.key === "Escape" && shut();
    addEventListener("keydown", k);
    return () => removeEventListener("keydown", k);
  }, [body]);
  if (!body) return null;
  return <div className="veil" onPointerDown={shut}><div className="dialog" role="dialog" onPointerDown={(e) => e.stopPropagation()}>{body}</div></div>;
}
export function sure(title, text, yes, act) {
  ask(<><h2>{title}</h2><p>{text}</p><div className="row end"><button className="btn" onClick={shut}>Cancel</button><button className="btn bad" autoFocus onClick={() => { shut(); act(); }}>{yes}</button></div></>);
}

export function Toasts() {
  const { list } = toasts.use();
  return <div className="toasts" role="status">{list.map((t) => <div key={t.id} className="toast">{t.text}{t.action && <button onClick={t.action.act}>{t.action.name}</button>}</div>)}</div>;
}

export function Tap({ label, on, className = "", children, ...p }) {
  return <button className={`tap ${on ? "on" : ""} ${className}`} aria-label={label} title={label} aria-pressed={on === undefined ? undefined : !!on} {...p}>{children}</button>;
}

/** A slider: song position, volume. `commit` when let go. */
export function Slider({ value, max, label, text, onChange, onCommit, step = 5 }) {
  const [drag, setDrag] = useState(null);
  const v = drag ?? value;
  const el = useRef();
  const at = (e) => { const r = el.current.getBoundingClientRect(); return Math.max(0, Math.min(1, (e.clientX - r.left) / r.width)) * max; };
  const end = (e) => { if (drag === null) return; const x = at(e); setDrag(null); onCommit?.(x); };
  return (
    <div ref={el} className={`slider ${drag !== null ? "held" : ""}`} role="slider" tabIndex={0} aria-label={label} aria-valuemin={0} aria-valuemax={Math.round(max)} aria-valuenow={Math.round(v)} aria-valuetext={text?.(v)}
      onPointerDown={(e) => { if (!max || e.button) return; e.currentTarget.setPointerCapture(e.pointerId); const x = at(e); setDrag(x); onChange?.(x); }}
      onPointerMove={(e) => { if (drag === null) return; const x = at(e); setDrag(x); onChange?.(x); }}
      onPointerUp={end} onPointerCancel={() => setDrag(null)}
      onKeyDown={(e) => { const d = { ArrowRight: 1, ArrowLeft: -1 }[e.key]; if (!d) return; e.preventDefault(); e.stopPropagation(); const x = Math.max(0, Math.min(max, value + d * step)); onChange?.(x); onCommit?.(x); }}>
      <i style={{ width: max ? `${(v / max) * 100}%` : 0 }} />
    </div>
  );
}

/* The app's picture: one calm line on one color. It begins as a 3 and ends as a 4, as in the beat of a waltz,
   the dance for two. (Drawn by music/logo/draw.py; the curves are the same, so the line can write itself.) */
const LINE = "M31.2 23.8C35.2 15.5 43.2 12.8 51.1 12.8C70 12.8 71.7 31.5 46 35C63.7 34.5 74.5 43.5 67.1 53C59.7 62 36.9 61.5 27.8 70.5C22.1 76.2 28.9 79.2 36.9 78.8C52.3 78.1 63.7 77.2 75.7 74.3", STEM = "M59.7 61.8C58.9 70 57.5 79 56.8 88.5";
export const ICONS = { pink: "#f2a1bc", blue: "#8fb7ea" };
/** `write`: it writes itself, and then it sways a little, one two three. */
export function Mark({ size = 30, write = false, color }) {
  const mine = prefs.use((p) => p.icon), id = useId();
  const ink = <image href={line} width="100" height="100" mask={write ? `url(#${id})` : undefined} />;
  return (
    <svg className={`mark ${write ? "writes" : ""}`} style={{ width: size, height: size }} viewBox="0 0 100 100" aria-hidden>
      <rect width="100" height="100" rx="25" fill={ICONS[color || mine] || ICONS.pink} />
      {write && <mask id={id} maskUnits="userSpaceOnUse" x="0" y="0" width="100" height="100"><path d={LINE} pathLength="1" /><path d={STEM} pathLength="1" /></mask>}
      <g>{ink}</g>
    </svg>
  );
}

export const Empty = ({ title, children, icon }) => <div className="empty">{icon}<h2>{title}</h2><p>{children}</p></div>;
