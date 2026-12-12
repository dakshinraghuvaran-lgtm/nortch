import { useEffect, useState } from "react";
import { invoke, isTauri, listenHere } from "./tauri";

/*
 * The part of this window that isn't under the taskbar, as insets from its
 * edges in CSS px. The widgets window covers the whole monitor (so the Desktop
 * music player fills the screen), but controls and widgets stay inside this.
 */

const ZERO = { top: 0, right: 0, bottom: 0, left: 0 };
let current = ZERO;
const subs = new Set();
let started = false;

async function load() {
  const p = isTauri ? await invoke("get_placement", {}, null) : null;
  if (!p?.work) return;
  const { work, window: win } = p;
  const next = {
    top: Math.max(0, Math.round(work.y - win.y)),
    left: Math.max(0, Math.round(work.x - win.x)),
    right: Math.max(0, Math.round(window.innerWidth - (work.x - win.x + work.w))),
    bottom: Math.max(0, Math.round(window.innerHeight - (work.y - win.y + work.h))),
  };
  current = next;
  subs.forEach((f) => f(next));
}

export function useWorkArea() {
  const [area, setArea] = useState(current);
  useEffect(() => {
    subs.add(setArea);
    if (!started) {
      started = true;
      load();
      listenHere("nortch://placement", load);
      window.addEventListener("resize", () => load());
    }
    return () => subs.delete(setArea);
  }, []);
  return area;
}

export const workArea = () => current;
