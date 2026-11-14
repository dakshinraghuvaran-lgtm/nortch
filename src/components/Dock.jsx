import { memo, useCallback, useEffect, useMemo, useRef, useState } from "react";
import { AnimatePresence, motion } from "framer-motion";
import { DivineGlass } from "./GlassBackdrop";
import DockIcon from "./DockIcon";
import { useHitArea } from "../hooks/useHitArea";
import { invoke, isTauri } from "../lib/tauri";

/*
 * macOS-style dock with cosine magnification.
 *
 * Adapted from dock/MacOSDock.tsx (the authentic macOS curve): every icon's
 * *unscaled* centre is compared with the cursor, and icons within
 * `effectWidth / 2` grow along a raised cosine
 *     scale = 1 + (max - 1) · (1 + cos(π · d / (effectWidth / 2))) / 2
 * then ease toward that target every frame. Measuring against the unscaled
 * layout (not the live, growing bar) keeps the curve from feeding back on itself.
 */

const SEP_WIDTH = 18;
const BOTTOM_GAP = 10; // space between bar and window bottom
const TOOLTIP_ROOM = 46; // reserved above the tallest icon for the label

const MemoIcon = memo(DockIcon);

export default function Dock({ config }) {
  const base = config.dock?.iconSize ?? 52;
  const maxScale = config.dock?.magnification ?? 1.9;
  const effectWidth = base * 5.6;
  const gap = Math.round(base * 0.16);
  const pad = Math.round(base * 0.2);
  const items = config.dock?.apps ?? [];

  const barRef = useRef(null);
  const hoveredRef = useRef(false);

  // Hit zone: the bar, plus the space the magnified icons + label need while hovered.
  const { hovered, domHandlers } = useHitArea(() => {
    const el = barRef.current;
    if (!el) return null;
    const r = el.getBoundingClientRect();
    if (!hoveredRef.current) return r;
    const extra = base * (maxScale - 1) + TOOLTIP_ROOM;
    return { x: r.left, y: r.top - extra, width: r.width, height: r.height + extra };
  });
  hoveredRef.current = hovered;

  /* ---------- magnification ---------- */

  const layout = useMemo(() => {
    let x = 0;
    const centers = items.map((it) => {
      const w = it.kind === "separator" ? SEP_WIDTH : base;
      const c = x + w / 2;
      x += w + gap;
      return c;
    });
    return { centers, width: Math.max(0, x - gap) };
  }, [items, base, gap]);

  const mouseX = useRef(null);
  const scales = useRef(items.map(() => 1));
  const [, setFrame] = useState(0);
  const raf = useRef(0);

  const targetFor = useCallback(
    (i, mx) => {
      if (mx === null || items[i]?.kind === "separator") return 1;
      const d = Math.abs(mx - layout.centers[i]);
      const half = effectWidth / 2;
      if (d >= half) return 1;
      return 1 + (maxScale - 1) * ((1 + Math.cos((Math.PI * d) / half)) / 2);
    },
    [items, layout, effectWidth, maxScale]
  );

  const animate = useCallback(() => {
    const mx = mouseX.current;
    const k = mx === null ? 0.14 : 0.24;
    let moving = false;
    const cur = scales.current;
    for (let i = 0; i < items.length; i++) {
      const t = targetFor(i, mx);
      const s = cur[i] ?? 1;
      const n = s + (t - s) * k;
      if (Math.abs(t - n) > 0.0015) moving = true;
      cur[i] = Math.abs(t - n) > 0.0015 ? n : t;
    }
    setFrame((f) => (f + 1) & 0xffff);
    raf.current = moving ? requestAnimationFrame(animate) : 0;
  }, [items.length, targetFor]);

  const kick = useCallback(() => {
    if (!raf.current) raf.current = requestAnimationFrame(animate);
  }, [animate]);

  useEffect(() => {
    scales.current = items.map((_, i) => scales.current[i] ?? 1);
    kick();
  }, [items, kick]);
  useEffect(() => () => cancelAnimationFrame(raf.current), []);

  // Rust says the pointer left the zone → no DOM mouseleave in a click-through window.
  useEffect(() => {
    if (!hovered) {
      mouseX.current = null;
      kick();
    }
  }, [hovered, kick]);

  const onMouseMove = (e) => {
    // Unscaled bar is centred in the window; measure the cursor against it.
    const left = window.innerWidth / 2 - layout.width / 2;
    mouseX.current = e.clientX - left;
    kick();
  };
  const onMouseLeave = () => {
    mouseX.current = null;
    kick();
  };

  /* ---------- running apps + launching ---------- */

  const [running, setRunning] = useState(() => new Set());
  const [launching, setLaunching] = useState(() => new Set());

  useEffect(() => {
    if (!isTauri) return;
    const poll = () =>
      invoke("running_processes", {}, []).then((list) =>
        setRunning(new Set((list ?? []).map((n) => n.toLowerCase())))
      );
    poll();
    const id = setInterval(poll, 3000);
    return () => clearInterval(id);
  }, []);

  const launch = (app) => {
    setLaunching((s) => new Set(s).add(app.id));
    setTimeout(
      () =>
        setLaunching((s) => {
          const n = new Set(s);
          n.delete(app.id);
          return n;
        }),
      1150
    );
    if (app.target)
      invoke("launch_app", { target: app.target, args: app.args ?? null, fallback: app.fallback ?? null });
  };

  /* ---------- render ---------- */

  const sizes = items.map((it, i) => (it.kind === "separator" ? SEP_WIDTH : base * (scales.current[i] ?? 1)));
  const contentWidth = sizes.reduce((a, b) => a + b, 0) + gap * Math.max(0, items.length - 1);

  // The label shows over the icon closest to the cursor once it has grown a bit.
  let focused = -1;
  if (mouseX.current !== null) {
    let best = Infinity;
    items.forEach((it, i) => {
      if (it.kind === "separator") return;
      const d = Math.abs(mouseX.current - layout.centers[i]);
      if (d < best && d < base / 2 + gap) {
        best = d;
        focused = i;
      }
    });
  }

  return (
    <div className="pointer-events-none fixed inset-0 flex items-end justify-center" style={{ paddingBottom: BOTTOM_GAP }}>
      <div
        ref={barRef}
        {...domHandlers}
        onMouseMove={onMouseMove}
        onMouseLeave={onMouseLeave}
        className="pointer-events-auto relative"
        style={{ width: contentWidth + pad * 2, height: base + pad * 2 }}
      >
        {/* glass bar (clipped) */}
        <div className="divine-shadow absolute inset-0 overflow-hidden" style={{ borderRadius: base * 0.46 }}>
          <DivineGlass />
        </div>

        {/* icons (not clipped: they rise out of the bar) */}
        <div className="absolute flex items-end" style={{ left: pad, right: pad, bottom: pad, gap }}>
          {items.map((app, i) => {
            if (app.kind === "separator") {
              return (
                <div key={app.id ?? `sep-${i}`} className="flex shrink-0 justify-center" style={{ width: SEP_WIDTH, height: base }}>
                  <div className="h-full w-px bg-gradient-to-b from-transparent via-gold-300/60 to-transparent" />
                </div>
              );
            }
            const size = sizes[i];
            const isRunning =
              !!app.process && app.process.split("|").some((p) => running.has(p.trim().toLowerCase()));
            return (
              <div key={app.id ?? i} className="relative shrink-0" style={{ width: size, height: size }}>
                <AnimatePresence>
                  {focused === i && (
                    <motion.div
                      initial={{ opacity: 0, y: 6, scale: 0.92 }}
                      animate={{ opacity: 1, y: 0, scale: 1 }}
                      exit={{ opacity: 0, y: 4, scale: 0.95, transition: { duration: 0.1 } }}
                      transition={{ type: "spring", stiffness: 500, damping: 32 }}
                      className="absolute left-1/2 -translate-x-1/2 whitespace-nowrap"
                      style={{ bottom: size + 12 }}
                    >
                      <div className="relative overflow-hidden rounded-xl px-3 py-1 text-[12px] font-medium text-gold-100 shadow-lg">
                        <DivineGlass accent={false} />
                        <span className="relative">{app.name}</span>
                      </div>
                    </motion.div>
                  )}
                </AnimatePresence>

                <button
                  title=""
                  aria-label={app.name}
                  onClick={() => launch(app)}
                  className={`block h-full w-full outline-none transition-[filter] duration-150 active:brightness-75 ${
                    launching.has(app.id) ? "dock-launch" : ""
                  }`}
                >
                  <MemoIcon app={app} index={i} />
                </button>

                {(isRunning || launching.has(app.id)) && (
                  <span
                    className="absolute left-1/2 h-1 w-1 -translate-x-1/2 rounded-full bg-gold-200 shadow-[0_0_6px_1px_rgb(243_205_109/0.8)]"
                    style={{ bottom: -pad * 0.62 }}
                  />
                )}
              </div>
            );
          })}
        </div>
      </div>
    </div>
  );
}

// Window height the dock needs (Rust sizes the window from the same numbers).
export function dockWindowHeight(base = 52, maxScale = 1.9) {
  return Math.ceil(base * maxScale + base * 0.4 + BOTTOM_GAP + TOOLTIP_ROOM + 8);
}
