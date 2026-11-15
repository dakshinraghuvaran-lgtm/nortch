import { memo, useCallback, useEffect, useMemo, useRef, useState } from "react";
import { AnimatePresence, motion } from "framer-motion";
import { GlassBackdrop } from "./GlassBackdrop";
import DockIcon from "./DockIcon";
import { useHitArea } from "../hooks/useHitArea";
import { assetUrl, invoke, isTauri } from "../lib/tauri";

/*
 * The macOS dock: frosted bar, real app icons, magnification, label above the
 * hovered icon, a dot under running apps, bounce on launch.
 *
 * Magnification is the macOS cosine curve from dock/MacOSDock.tsx: icons
 * within R of the cursor grow by
 *     scale = 1 + (max - 1) · (1 + cos(π · d / R)) / 2
 * where d is measured against the *unscaled* layout (so the growing bar never
 * feeds back into the curve), and each frame eases toward that target.
 */

const SEP_WIDTH = 17;
const BOTTOM_GAP = 6; // between the bar and the bottom of the window/screen
const LABEL_ROOM = 44; // reserved above the tallest icon for its label
export const DOCK_GAP = 0.08; // × icon size, between icons
export const DOCK_PAD = 0.11; // × icon size, inside the bar

const MemoIcon = memo(DockIcon);
const isFile = (icon) => typeof icon === "string" && /[\\/]|\.(png|svg|ico|jpe?g|webp)$/i.test(icon);

export default function Dock({ config }) {
  const base = config.dock?.iconSize ?? 50;
  const maxScale = config.dock?.magnification ?? 1.75;
  const effectR = base * 2.9;
  const gap = Math.round(base * DOCK_GAP);
  const pad = Math.round(base * DOCK_PAD);
  const items = config.dock?.apps ?? [];

  const barRef = useRef(null);
  const hoveredRef = useRef(false);

  // Click-through zone: the bar, plus room for grown icons + label while hovered.
  const { hovered, domHandlers } = useHitArea(() => {
    const el = barRef.current;
    if (!el) return null;
    const r = el.getBoundingClientRect();
    if (!hoveredRef.current) return r;
    const extra = base * (maxScale - 1) + LABEL_ROOM;
    return { x: r.left, y: r.top - extra, width: r.width, height: r.height + extra };
  });
  hoveredRef.current = hovered;

  /* ---------- icons ---------- */

  const [icons, setIcons] = useState([]); // index → url | null
  useEffect(() => {
    let alive = true;
    const url = (a, v) => assetUrl(`/icon/${encodeURIComponent(a.id)}${v ? `?v=${v}` : ""}`);
    const fileIcons = items.map((a) => (isFile(a.icon) ? url(a) : null));
    setIcons(fileIcons);
    if (!isTauri) return;
    invoke("dock_icons", {}, []).then((has) => {
      if (!alive || !has) return;
      const v = Date.now();
      setIcons(items.map((a, i) => fileIcons[i] ?? (has[i] ? url(a, v) : null)));
    });
    return () => {
      alive = false;
    };
  }, [items]);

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
  const scales = useRef([]);
  const [, setFrame] = useState(0);
  const raf = useRef(0);

  const targetFor = useCallback(
    (i, mx) => {
      if (mx === null || items[i]?.kind === "separator" || maxScale <= 1) return 1;
      const d = Math.abs(mx - layout.centers[i]);
      if (d >= effectR) return 1;
      return 1 + (maxScale - 1) * ((1 + Math.cos((Math.PI * d) / effectR)) / 2);
    },
    [items, layout, effectR, maxScale]
  );

  const animate = useCallback(() => {
    const mx = mouseX.current;
    const k = mx === null ? 0.16 : 0.26;
    let moving = false;
    const cur = scales.current;
    for (let i = 0; i < items.length; i++) {
      const t = targetFor(i, mx);
      const s = cur[i] ?? 1;
      const n = s + (t - s) * k;
      const done = Math.abs(t - n) < 0.0015;
      cur[i] = done ? t : n;
      if (!done) moving = true;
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

  // Rust reports the pointer left (a click-through window gets no mouseleave).
  useEffect(() => {
    if (!hovered) {
      mouseX.current = null;
      kick();
    }
  }, [hovered, kick]);

  const onMouseMove = (e) => {
    mouseX.current = e.clientX - (window.innerWidth / 2 - layout.width / 2);
    kick();
  };
  const onMouseLeave = () => {
    mouseX.current = null;
    kick();
  };

  /* ---------- running apps + launching ---------- */

  const [running, setRunning] = useState(() => new Set());
  const [bouncing, setBouncing] = useState(() => new Set());
  const [failed, setFailed] = useState(() => new Set());

  useEffect(() => {
    if (!isTauri) return;
    const poll = () =>
      invoke("running_processes", {}, []).then((list) => setRunning(new Set(list ?? [])));
    poll();
    const id = setInterval(poll, 2500);
    return () => clearInterval(id);
  }, []);

  const isRunning = (app) =>
    !!app.process && app.process.split("|").some((p) => running.has(p.trim().toLowerCase()));

  const flash = (setter, id, ms) => {
    setter((s) => new Set(s).add(id));
    setTimeout(
      () =>
        setter((s) => {
          const n = new Set(s);
          n.delete(id);
          return n;
        }),
      ms
    );
  };

  const onClick = async (app) => {
    if (!isTauri) return flash(setBouncing, app.id, 1100);
    const what = await invoke("launch_app", {
      target: app.target ?? "",
      args: app.args ?? null,
      fallback: app.fallback ?? null,
      process: app.process ?? null,
    });
    if (what === "launched") flash(setBouncing, app.id, 1100);
    else if (!what) flash(setFailed, app.id, 600); // couldn't open: shake (details in nortch.log)
  };

  // Right-click: Open / Move / Remove from Dock / Dock Settings… (native menu from Rust).
  const onContextMenu = (e, index) => {
    e.preventDefault();
    mouseX.current = null;
    kick();
    invoke("dock_menu", { index });
  };

  /* ---------- render ---------- */

  const sizes = items.map((it, i) => (it.kind === "separator" ? SEP_WIDTH : base * (scales.current[i] ?? 1)));
  const contentWidth = sizes.reduce((a, b) => a + b, 0) + gap * Math.max(0, items.length - 1);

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
        style={{ width: contentWidth + pad * 2, height: base + pad * 2, borderRadius: Math.round(base * 0.36) }}
      >
        {/* frosted bar */}
        <div className="absolute inset-0 overflow-hidden" style={{ borderRadius: "inherit" }}>
          <GlassBackdrop />
          <div className="dock-material" />
        </div>

        {/* icons rise out of the bar, so they are not clipped */}
        <div className="absolute flex items-end" style={{ left: pad, right: pad, bottom: pad, gap }}>
          {items.map((app, i) => {
            if (app.kind === "separator") {
              return (
                <div
                  key={app.id ?? `sep-${i}`}
                  onContextMenu={(e) => onContextMenu(e, i)}
                  className="flex shrink-0 justify-center"
                  style={{ width: SEP_WIDTH, height: base }}
                >
                  <div className="my-[12%] w-px bg-black/20 dark:bg-white/25" />
                </div>
              );
            }
            const size = sizes[i];
            return (
              <div key={app.id ?? i} className="relative shrink-0" style={{ width: size, height: size }}>
                <AnimatePresence>
                  {focused === i && (
                    <motion.div
                      initial={{ opacity: 0 }}
                      animate={{ opacity: 1 }}
                      exit={{ opacity: 0, transition: { duration: 0.08 } }}
                      transition={{ duration: 0.12 }}
                      className="pointer-events-none absolute left-1/2 -translate-x-1/2 whitespace-nowrap"
                      style={{ bottom: size + 10 }}
                    >
                      <Label text={app.name} />
                    </motion.div>
                  )}
                </AnimatePresence>

                <button
                  aria-label={app.name}
                  onClick={() => onClick(app)}
                  onContextMenu={(e) => onContextMenu(e, i)}
                  className={`block h-full w-full outline-none transition-[filter] duration-100 active:brightness-[0.6] ${
                    bouncing.has(app.id) ? "dock-bounce" : failed.has(app.id) ? "dock-shake" : ""
                  }`}
                >
                  <MemoIcon src={icons[i]} symbol={app.symbol ?? (isFile(app.icon) || app.icon === "auto" ? "app" : app.icon)} />
                </button>

                {isRunning(app) && (
                  <span
                    className="absolute left-1/2 h-[4px] w-[4px] -translate-x-1/2 rounded-full bg-black/60 dark:bg-white/75"
                    style={{ bottom: -pad * 0.72 }}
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

/** macOS dock label: small rounded tag with a pointer. */
function Label({ text }) {
  return (
    <div className="relative flex flex-col items-center">
      <div className="rounded-[7px] bg-[#f0f0f0]/95 px-2.5 py-[3px] text-[13px] font-medium text-black/85 shadow-[0_2px_10px_rgb(0_0_0/0.18),0_0_0_0.5px_rgb(0_0_0/0.15)] dark:bg-[#2a2a2c]/95 dark:text-white/90 dark:shadow-[0_2px_10px_rgb(0_0_0/0.4),0_0_0_0.5px_rgb(255_255_255/0.15)]">
        {text}
      </div>
      <div className="-mt-[5px] h-2.5 w-2.5 rotate-45 bg-[#f0f0f0]/95 shadow-[1px_1px_0_0_rgb(0_0_0/0.08)] dark:bg-[#2a2a2c]/95" />
    </div>
  );
}
