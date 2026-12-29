/* What's coming: songs are dragged to another place, or taken out. (Android: ui/Queue.kt.) */
import { useLayoutEffect, useRef, useState } from "react";
import { GripVertical, X } from "lucide-react";
import { cloud } from "../lib/cloud.js";
import { clearExtra, dropNext, jumpTo, moveNext, queue } from "../lib/player.js";
import { upcoming } from "../lib/queue.js";
import { long, many } from "../lib/words.js";
import { calm, Cover, openMenu, spring, Tap } from "./bits.jsx";
import { songMenu } from "./Songs.jsx";

const H = 60, MOST = 100, SPRING = spring(14, 0.86, 560);
export function Queue() {
  const q = queue.use(), song = cloud.use((v) => v.song);
  const n = q.extra.length, full = upcoming(q), all = full.slice(0, n + MOST), nth = {};
  // (A song can be there twice.)
  const keys = all.map((id) => `${id} ${(nth[id] = (nth[id] || 0) + 1)}`);
  const el = useRef(), [drag, setDrag] = useState(null), held = useRef(false);
  const tops = useRef(null), from = useRef(null), focus = useRef(null);

  // Whatever changed: each row starts from where it was seen.
  useLayoutEffect(() => {
    if (drag) return;
    const now = new Map();
    for (const r of el.current.querySelectorAll("[data-k]")) {
      const k = r.dataset.k, y = r.offsetTop, was = from.current?.get(k) ?? tops.current?.get(k);
      now.set(k, y);
      if (was !== undefined && Math.abs(was - y) > 1 && Math.abs(was - y) < 1200 && !calm()) r.animate([{ translate: `0 ${was - y}px` }, { translate: "0 0" }], SPRING);
    }
    from.current = null;
    tops.current = now;
    if (focus.current) { [...el.current.querySelectorAll("[data-k]")].find((r) => r.dataset.k === focus.current)?.querySelector(".grip")?.focus(); focus.current = null; }
  }, [keys.join("|"), drag === null]);

  const grab = (e, k) => {
    if (e.button || e.target.closest(".tap:not(.grip)")) return;
    const box = el.current, row = e.currentTarget, y0 = e.clientY, s0 = box.scrollTop, mids = [...box.querySelectorAll(".qrow")].map((r) => r.offsetTop + H / 2);
    let y = y0, to = k, on = false, f = 0;
    const move = () => {
      const by = y - y0 + box.scrollTop - s0, mid = mids[k] + by;
      to = k;
      // (Halfway to the next one, that one makes room.)
      while (to + 1 < mids.length && mid > (mids[to] + mids[to + 1]) / 2) to++;
      while (to > 0 && mid < (mids[to] + mids[to - 1]) / 2) to--;
      setDrag({ k, to, by });
    };
    // Near the top or bottom, the list goes on by itself.
    const roll = () => {
      const r = box.getBoundingClientRect(), v = y < r.top + 70 ? y - r.top - 70 : y > r.bottom - 70 ? y - r.bottom + 70 : 0;
      if (v) { box.scrollTop += Math.max(-14, Math.min(14, v * 0.22)); move(); }
      f = requestAnimationFrame(roll);
    };
    const go = (ev) => {
      y = ev.clientY;
      if (!on) { if (Math.abs(y - y0) < 5) return; on = held.current = true; row.setPointerCapture(e.pointerId); f = requestAnimationFrame(roll); }
      move();
    };
    const end = (ev) => {
      for (const [t, h] of [["pointermove", go], ["pointerup", end], ["pointercancel", end]]) removeEventListener(t, h);
      cancelAnimationFrame(f);
      if (!on) return;
      setTimeout(() => { held.current = false; }, 0);
      const top = box.getBoundingClientRect().top - box.scrollTop;
      from.current = new Map([...box.querySelectorAll("[data-k]")].map((r) => [r.dataset.k, r.getBoundingClientRect().top - top]));
      setDrag(null);
      if (ev.type === "pointerup") moveNext(k, to);
    };
    for (const [t, h] of [["pointermove", go], ["pointerup", end], ["pointercancel", end]]) addEventListener(t, h);
  };
  /** How far a row makes room for the one that's dragged. */
  const room = (k) => (!drag ? 0 : k === drag.k ? drag.by : drag.k < k && k <= drag.to ? -H : drag.to <= k && k < drag.k ? H : 0);
  const head = !drag ? 0 : drag.k < n && drag.to >= n ? -H : drag.k >= n && drag.to < n ? H : 0;
  const row = (k) => {
    const s = song[all[k]];
    if (!s) return null;
    return (
      <div key={keys[k]} data-k={keys[k]} className={`qrow ${drag?.k === k ? "up" : ""}`} style={drag ? { transform: `translateY(${room(k)}px)` } : undefined} onPointerDown={(e) => grab(e, k)} onContextMenu={(e) => openMenu(e, songMenu(s, [[<X />, "Take out of the queue", () => dropNext(k)]]))}
        onClickCapture={(e) => { if (held.current) { e.preventDefault(); e.stopPropagation(); } }}>
        <button onClick={() => jumpTo(k)}><Cover path={s.cover} size={44} /><span className="who"><b>{s.title}</b><small>{s.artist}</small></span></button>
        <Tap label={`Take ${s.title} out`} onClick={() => dropNext(k)}><X /></Tap>
        <Tap label={`Move ${s.title}. Use the up and down keys`} className="grip" onKeyDown={(e) => { const d = { ArrowUp: -1, ArrowDown: 1 }[e.key]; if (!d || !(k + d in all)) return; e.preventDefault(); e.stopPropagation(); focus.current = keys[k]; moveNext(k, k + d); }}><GripVertical /></Tap>
      </div>
    );
  };
  const ms = full.reduce((t, id) => t + (song[id]?.ms || 0), 0);
  return (
    <div className={`queue ${drag ? "moving" : ""}`} ref={el}>
      {n > 0 && <><h2 data-k="h1">Next in the queue<button className="link" onClick={clearExtra}>Clear</button></h2>{q.extra.map((_, k) => row(k))}</>}
      <h2 data-k="h2" style={head ? { transform: `translateY(${head}px)` } : undefined}><span>{!q.from ? "Next" : q.like && q.i + 1 >= q.order.indexOf(q.like) ? `More like ${q.from.label}` : `Next from ${q.from.label}`}</span>{ms > 0 && <small>{many(full.length, "song")}, {long(ms)}</small>}</h2>
      {all.length > n ? all.slice(n).map((_, j) => row(n + j)) : <p className="soft">Nothing after this song.</p>}
    </div>
  );
}
