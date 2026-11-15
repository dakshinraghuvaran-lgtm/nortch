import { useCallback, useEffect, useRef, useState } from "react";

export const TIMER_PRESETS = [5, 15, 25, 50];
const KEY = "nortch.timer.v2";

function load() {
  try {
    return JSON.parse(localStorage.getItem(KEY)) ?? {};
  } catch {
    return {};
  }
}

/**
 * Countdown timer (iOS Live Activity style). Time comes from an absolute
 * `endsAt`, so it stays exact even when the WebView throttles timers.
 * state: "idle" | "running" | "paused"
 */
export function useTimer(onDone) {
  const saved = load();
  const [total, setTotal] = useState(saved.total ?? 25 * 60_000);
  const [endsAt, setEndsAt] = useState(saved.endsAt ?? null);
  const [left, setLeft] = useState(saved.left ?? null); // ms left while paused
  const [now, setNow] = useState(Date.now());
  const doneRef = useRef(onDone);
  doneRef.current = onDone;

  const state = endsAt ? "running" : left != null ? "paused" : "idle";
  const remaining = endsAt ? Math.max(0, endsAt - now) : left ?? total;

  useEffect(() => {
    try {
      localStorage.setItem(KEY, JSON.stringify({ total, endsAt, left }));
    } catch {
      /* storage unavailable */
    }
  }, [total, endsAt, left]);

  useEffect(() => {
    if (!endsAt) return;
    const id = setInterval(() => {
      const t = Date.now();
      setNow(t);
      if (t >= endsAt) {
        setEndsAt(null);
        setLeft(null);
        doneRef.current?.(total);
      }
    }, 200);
    return () => clearInterval(id);
  }, [endsAt, total]);

  const start = useCallback((minutes) => {
    const ms = minutes * 60_000;
    setTotal(ms);
    setLeft(null);
    setNow(Date.now());
    setEndsAt(Date.now() + ms);
  }, []);
  const pause = useCallback(() => {
    if (!endsAt) return;
    setLeft(Math.max(0, endsAt - Date.now()));
    setEndsAt(null);
  }, [endsAt]);
  const resume = useCallback(() => {
    if (left == null) return;
    setNow(Date.now());
    setEndsAt(Date.now() + left);
    setLeft(null);
  }, [left]);
  const cancel = useCallback(() => {
    setEndsAt(null);
    setLeft(null);
  }, []);

  return {
    state,
    active: state !== "idle",
    remaining,
    total,
    progress: total ? 1 - remaining / total : 0,
    start,
    pause,
    resume,
    toggle: state === "running" ? pause : resume,
    cancel,
  };
}

export function clock(ms) {
  const s = Math.ceil(ms / 1000);
  const h = Math.floor(s / 3600);
  const m = Math.floor((s % 3600) / 60);
  const ss = String(s % 60).padStart(2, "0");
  return h ? `${h}:${String(m).padStart(2, "0")}:${ss}` : `${m}:${ss}`;
}
