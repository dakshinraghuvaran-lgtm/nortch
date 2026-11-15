import { useEffect, useRef, useState } from "react";
import { invoke, isTauri, listenHere } from "../lib/tauri";


/**
 * Click-through, crest-style.
 *
 * Tauri can only make a *whole* window ignore the mouse. So every frame we
 * measure the interactive shape (pill / dock bar) and report its rect to Rust.
 * A Rust thread polls the global cursor and calls `set_ignore_cursor_events`
 * — `false` while the cursor is over the rect, `true` everywhere else — so the
 * transparent parts of the window pass clicks to the desktop.
 *
 * While the window ignores the mouse the WebView gets no pointer events, so
 * hover comes from Rust (`hit://hover`). In a plain browser we fall back to
 * DOM pointer events on the element.
 *
 * @param {() => DOMRect | {x:number,y:number,width:number,height:number} | null} measure
 * @returns {{ hovered: boolean, domHandlers: object }}
 */
export function useHitArea(measure) {
  const [hovered, setHovered] = useState(false);
  const measureRef = useRef(measure);
  measureRef.current = measure;

  // Report the rect whenever it changes (by more than half a pixel).
  useEffect(() => {
    if (!isTauri) return;
    let raf;
    let last = null;
    const tick = () => {
      const r = measureRef.current?.();
      const next = r
        ? { x: r.x ?? r.left, y: r.y ?? r.top, w: r.width, h: r.height }
        : null;
      const changed =
        !last !== !next ||
        (next &&
          (Math.abs(next.x - last.x) > 0.5 ||
            Math.abs(next.y - last.y) > 0.5 ||
            Math.abs(next.w - last.w) > 0.5 ||
            Math.abs(next.h - last.h) > 0.5));
      if (changed) {
        last = next;
        invoke("set_hit_rect", { rect: next });
      }
      raf = requestAnimationFrame(tick);
    };
    raf = requestAnimationFrame(tick);
    return () => cancelAnimationFrame(raf);
  }, []);

  // Rust is the source of truth for "pointer arrived" (a click-through window
  // gets no DOM events). Leaving is taken from either side, whichever is first,
  // so the surface can never stay stuck open.
  useEffect(() => listenHere("hit://hover", (inside) => setHovered(!!inside)), []);

  const domHandlers = {
    onPointerEnter: () => setHovered(true),
    onPointerLeave: () => setHovered(false),
  };

  return { hovered, domHandlers };
}

/** Keep the window clickable even outside the rect (e.g. while dragging a slider). */
export function setHitPinned(pinned) {
  return invoke("set_hit_pinned", { pinned });
}
