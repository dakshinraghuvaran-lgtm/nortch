import { useCallback, useEffect, useRef, useState } from "react";

export const FOCUS_MODES = {
  focus: { label: "Focus", minutes: 25 },
  short: { label: "Break", minutes: 5 },
  long: { label: "Rest", minutes: 15 },
};

const KEY = "nortch.focus.v1";

function load() {
  try {
    return JSON.parse(localStorage.getItem(KEY)) ?? null;
  } catch {
    return null;
  }
}

/**
 * Pomodoro-style focus timer. Time is derived from an absolute `endsAt`
 * timestamp, so it stays exact even if the WebView throttles timers.
 * `onComplete(mode)` fires once when a running session reaches zero.
 */
export function useFocusTimer(onComplete) {
  const saved = load();
  const [mode, setModeState] = useState(saved?.mode ?? "focus");
  const [endsAt, setEndsAt] = useState(saved?.endsAt ?? null); // ms epoch while running
  const [remaining, setRemaining] = useState(
    saved?.remaining ?? FOCUS_MODES[saved?.mode ?? "focus"].minutes * 60_000
  );
  const [sessions, setSessions] = useState(saved?.sessions ?? 0);
  const completeRef = useRef(onComplete);
  completeRef.current = onComplete;

  const total = FOCUS_MODES[mode].minutes * 60_000;
  const running = endsAt !== null;

  useEffect(() => {
    try {
      localStorage.setItem(KEY, JSON.stringify({ mode, endsAt, remaining, sessions }));
    } catch {
      /* storage unavailable */
    }
  }, [mode, endsAt, remaining, sessions]);

  useEffect(() => {
    if (!running) return;
    const id = setInterval(() => {
      const left = endsAt - Date.now();
      if (left <= 0) {
        setEndsAt(null);
        setRemaining(FOCUS_MODES[mode].minutes * 60_000);
        if (mode === "focus") setSessions((s) => s + 1);
        completeRef.current?.(mode);
      } else {
        setRemaining(left);
      }
    }, 250);
    return () => clearInterval(id);
  }, [running, endsAt, mode]);

  const start = useCallback(() => setEndsAt(Date.now() + remaining), [remaining]);
  const pause = useCallback(() => {
    if (endsAt) setRemaining(Math.max(0, endsAt - Date.now()));
    setEndsAt(null);
  }, [endsAt]);
  const toggle = useCallback(() => (running ? pause() : start()), [running, pause, start]);
  const reset = useCallback(() => {
    setEndsAt(null);
    setRemaining(FOCUS_MODES[mode].minutes * 60_000);
  }, [mode]);
  const setMode = useCallback((m) => {
    setModeState(m);
    setEndsAt(null);
    setRemaining(FOCUS_MODES[m].minutes * 60_000);
  }, []);

  return {
    mode,
    setMode,
    running,
    remaining,
    total,
    progress: 1 - remaining / total,
    sessions,
    toggle,
    reset,
  };
}

export function mmss(ms) {
  const s = Math.ceil(ms / 1000);
  return `${String(Math.floor(s / 60)).padStart(2, "0")}:${String(s % 60).padStart(2, "0")}`;
}
