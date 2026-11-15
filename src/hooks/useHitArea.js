import { useEffect, useRef, useState } from "react";
import { invoke, isTauri, listenHere } from "../lib/tauri";

/**
 * Click-through, crest-style.
 *
 * Tauri can only make a *whole* window ignore the mouse. So every frame we
 * measure the interactive shapes (pill, dock bar, widgets) and report their
 * rects to Rust. A Rust thread polls the global cursor and calls
 * `set_ignore_cursor_events` — clickable only while the cursor is over a shape
 * — so the transparent parts of the window pass clicks through.
 *
 * While the window ignores the mouse the WebView gets no pointer events, so
 * Rust also reports what the pointer is doing:
 *   hovered   over a shape
 *   near      close to the dock (it opens from its pill)
 *   dragNear  files being dragged near the island
 * In a plain browser, DOM pointer events stand in.
 *
 * @param {() => (DOMRect | {x,y,width,height} | null | Array)} measure
 */
export function useHitArea(measure) {
  const [hovered, setHovered] = useState(false);
  const [near, setNear] = useState(false);
  const [dragNear, setDragNear] = useState(false);
  const measureRef = useRef(measure);
  measureRef.current = measure;

  // Report the rects whenever they change (by more than half a pixel).
  useEffect(() => {
    if (!isTauri) return;
    let raf;
    let last = "";
    const tick = () => {
      const m = measureRef.current?.();
      const list = (Array.isArray(m) ? m : m ? [m] : []).map((r) => ({
        x: Math.round((r.x ?? r.left) * 2) / 2,
        y: Math.round((r.y ?? r.top) * 2) / 2,
        w: Math.round(r.width * 2) / 2,
        h: Math.round(r.height * 2) / 2,
      }));
      const key = JSON.stringify(list);
      if (key !== last) {
        last = key;
        invoke("set_hit_rects", { rects: list });
      }
      raf = requestAnimationFrame(tick);
    };
    raf = requestAnimationFrame(tick);
    return () => cancelAnimationFrame(raf);
  }, []);

  useEffect(() => listenHere("hit://hover", (v) => setHovered(!!v)), []);
  useEffect(() => listenHere("hit://near", (v) => setNear(!!v)), []);
  useEffect(() => listenHere("hit://drag", (v) => setDragNear(!!v)), []);

  // In the app, Rust alone decides (it uses the full keep-open zone, margin
  // included, and re-sends its answer every second). DOM events would close a
  // surface as soon as the pointer left its *visible* edge. In a plain browser
  // (preview) there's no Rust, so DOM events stand in.
  const domHandlers = isTauri
    ? {}
    : {
        onPointerEnter: () => {
          setHovered(true);
          setNear(true);
        },
        onPointerLeave: () => {
          setHovered(false);
          setNear(false);
        },
      };

  return { hovered, near: near || hovered, dragNear, domHandlers };
}

/** Keep the window clickable even outside its shapes (e.g. while dragging). */
export function setHitPinned(pinned) {
  return invoke("set_hit_pinned", { pinned });
}
