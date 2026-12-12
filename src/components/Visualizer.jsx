import { useEffect, useRef } from "react";
import { invoke, isTauri, listenHere } from "../lib/tauri";

/*
 * The Desktop player's beat visualizer: Rust (spectrum.rs) listens to what the PC
 * is playing and sends 24 frequency bands ~30 times a second. They're kept in a
 * ref and drawn every frame, so the page never re-renders for them.
 */

const EMPTY = { b: new Array(24).fill(0), bass: 0, t: 0 };

/** The latest bands while `on` (a fake beat in the browser preview). */
export function useSpectrum(on) {
  const ref = useRef(EMPTY);
  useEffect(() => {
    if (!on) return;
    if (!isTauri) {
      const id = setInterval(() => {
        const t = performance.now() / 1000;
        const beat = Math.pow(Math.max(0, Math.sin(t * Math.PI * 2)), 6);
        ref.current = {
          b: Array.from({ length: 24 }, (_, i) =>
            Math.round(255 * Math.min(1, Math.max(0, (0.5 + 0.35 * Math.sin(t * 2.7 + i * 0.6) * Math.sin(t * 1.1 + i * 0.27)) * (1 - i / 34) + (i < 5 ? beat * 0.4 : 0))))
          ),
          bass: 0.25 + beat * 0.7,
          t: Date.now(),
        };
      }, 33);
      return () => clearInterval(id);
    }
    invoke("set_spectrum", { on: true });
    const off = listenHere("spectrum://bands", (v) => v && (ref.current = { ...v, t: Date.now() }));
    return () => {
      off();
      invoke("set_spectrum", { on: false });
      ref.current = EMPTY;
    };
  }, [on]);
  return ref;
}

/** Mirrored bars, lows in the middle and highs at the edges. */
export function SpectrumBars({ spec, className = "", color = "255,255,255" }) {
  const canvas = useRef(null);
  useEffect(() => {
    const c = canvas.current;
    const ctx = c?.getContext("2d");
    if (!ctx) return;
    let raf;
    const shown = new Float32Array(24);
    const draw = () => {
      const dpr = window.devicePixelRatio || 1;
      const w = c.clientWidth;
      const h = c.clientHeight;
      if (c.width !== Math.round(w * dpr) || c.height !== Math.round(h * dpr)) {
        c.width = Math.round(w * dpr);
        c.height = Math.round(h * dpr);
      }
      ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
      ctx.clearRect(0, 0, w, h);
      const { b, t } = spec.current;
      const stale = Date.now() - t > 500;
      const n = shown.length;
      for (let i = 0; i < n; i++) shown[i] += ((stale ? 0 : (b[i] ?? 0) / 255) - shown[i]) * 0.3;
      const total = n * 2;
      const slot = w / total;
      const bw = Math.max(2, slot * 0.62);
      for (let k = 0; k < total; k++) {
        const i = k < n ? n - 1 - k : k - n;
        const v = shown[i];
        const bh = Math.max(3, v * h);
        const x = k * slot + (slot - bw) / 2;
        const g = ctx.createLinearGradient(0, h - bh, 0, h);
        g.addColorStop(0, `rgba(${color},${0.35 + v * 0.55})`);
        g.addColorStop(1, `rgba(${color},0.04)`);
        ctx.fillStyle = g;
        const r = Math.min(bw / 2, bh / 2);
        ctx.beginPath();
        ctx.moveTo(x, h);
        ctx.lineTo(x, h - bh + r);
        ctx.quadraticCurveTo(x, h - bh, x + r, h - bh);
        ctx.lineTo(x + bw - r, h - bh);
        ctx.quadraticCurveTo(x + bw, h - bh, x + bw, h - bh + r);
        ctx.lineTo(x + bw, h);
        ctx.closePath();
        ctx.fill();
      }
      raf = requestAnimationFrame(draw);
    };
    raf = requestAnimationFrame(draw);
    return () => cancelAnimationFrame(raf);
  }, [spec, color]);
  return <canvas ref={canvas} className={className} />;
}

/** Calls `apply(el, bass)` every frame: things that throb with the low end. */
export function useBassPulse(spec, ref, apply) {
  const fn = useRef(apply);
  fn.current = apply;
  useEffect(() => {
    let raf;
    let shown = 0;
    const tick = () => {
      const { bass, t } = spec.current;
      const target = Date.now() - t > 500 ? 0 : bass ?? 0;
      shown += (target - shown) * (target > shown ? 0.55 : 0.12);
      if (ref.current) fn.current(ref.current, shown);
      raf = requestAnimationFrame(tick);
    };
    raf = requestAnimationFrame(tick);
    return () => cancelAnimationFrame(raf);
  }, [spec, ref]);
}
