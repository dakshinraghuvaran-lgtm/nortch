import { memo, useCallback, useEffect, useMemo, useRef, useState } from "react";
import { AnimatePresence, motion } from "framer-motion";
import { GlassBackdrop } from "./GlassBackdrop";
import DockIcon, { FolderTile, StatusGlyph } from "./DockIcon";
import { useHitArea } from "../hooks/useHitArea";
import { useNowPlaying } from "../hooks/useNowPlaying";
import { tintFor, useArtColor } from "../hooks/useArtColor";
import { assetUrl, invoke, isTauri, listenHere } from "../lib/tauri";

const STATUS_ITEMS = new Set(["nortch:wifi", "nortch:bluetooth", "nortch:volume"]);
/** Pointer gone this long from a dock that a window covers → it slides away. */
const AUTO_HIDE_AFTER = 1200;

/*
 * The macOS dock, with a Dynamic-Island twist.
 *
 *  - Rests as a small pill: Start + a few apps. When the pointer comes near it
 *    grows into the full dock; when the pointer leaves it shrinks back.
 *  - Lives on the desktop layer (Rust, hit_test.rs): app windows cover it, and
 *    pushing the pointer to the bottom edge brings it up over everything.
 *  - Magnification is the macOS cosine curve from dock/MacOSDock.tsx:
 *        scale = 1 + (max - 1) · (1 + cos(π · d / R)) / 2
 *    measured against the unscaled layout (so the growing bar never feeds back).
 *  - Folders open as a grid; the App Library button opens all apps; open apps
 *    that aren't pinned show after a divider; right-click for Quit / Keep in Dock
 *    / Move to Folder / Remove.
 */

const SEP_WIDTH = 17;
const BOTTOM_GAP = 6; // between the bar and the bottom of the window/screen
const LABEL_ROOM = 44; // reserved above the tallest icon for its label
const PILL_ZOOM = 0.84; // icon size of the resting pill, relative to the full dock
export const DOCK_GAP = 0.08; // × icon size, between icons
export const DOCK_PAD = 0.11; // × icon size, inside the bar

const MemoIcon = memo(DockIcon);
const MemoFolder = memo(FolderTile);
const isFile = (icon) => typeof icon === "string" && /[\\/]|\.(png|svg|ico|jpe?g|webp)$/i.test(icon);
const isSystem = (a) => (a.target ?? "").toLowerCase().startsWith("nortch:");
const procs = (p) => (p ?? "").split("|").map((s) => s.trim().toLowerCase()).filter(Boolean);

export default function Dock({ config }) {
  const d = config.dock ?? {};
  // Optional: the Dock takes on the album art's colours while music plays.
  const nowPlaying = useNowPlaying();
  const artRgb = useArtColor(d.albumTint && nowPlaying?.playing ? nowPlaying.artUrl : null);
  const albumTint = d.albumTint && artRgb ? tintFor(artRgb, 0.32) : null;
  const base = d.iconSize ?? 50;
  const maxScale = d.magnification ?? 1.75;
  const effectR = base * 2.9;
  const gap = Math.round(base * DOCK_GAP);
  const pad = Math.round(base * DOCK_PAD);
  const pinned = useMemo(() => d.apps ?? [], [d.apps]);

  /* ---------- running / open apps ---------- */

  const [running, setRunning] = useState(() => new Set());
  const [openApps, setOpenApps] = useState([]);
  useEffect(() => {
    if (!isTauri) return;
    const poll = () => {
      invoke("running_processes", {}, []).then((l) => setRunning(new Set(l ?? [])));
      if (d.showRunning !== false) invoke("open_apps", {}, []).then((l) => setOpenApps(l ?? []));
    };
    // Let Nortch finish starting before the first look at open apps.
    const first = setTimeout(poll, 3000);
    const id = setInterval(poll, 2500);
    return () => {
      clearTimeout(first);
      clearInterval(id);
    };
  }, [d.showRunning]);

  // Full list: pinned apps, then open-but-unpinned apps before the right-hand section.
  const items = useMemo(() => {
    const pinnedExes = new Set(
      pinned.flatMap((a) => [...procs(a.process), ...(a.apps ?? []).flatMap((c) => procs(c.process))])
    );
    const extra =
      d.showRunning === false
        ? []
        : openApps
            .filter((o) => !pinnedExes.has(o.exe))
            .slice(0, 6)
            .map((o) => ({
              id: `run:${o.exe}`,
              name: o.name,
              target: o.path,
              process: o.exe,
              running: o,
              symbol: "app",
            }));
    if (!extra.length) return pinned;
    const sepAt = pinned.findIndex((a) => a.kind === "separator");
    const at = sepAt >= 0 ? sepAt : pinned.length;
    return [...pinned.slice(0, at), { id: "sep:running", kind: "separator" }, ...extra, ...pinned.slice(at)];
  }, [pinned, openApps, d.showRunning]);

  const isRunning = useCallback(
    (a) =>
      !!a.running ||
      procs(a.process).some((p) => running.has(p)) ||
      (a.apps ?? []).some((c) => procs(c.process).some((p) => running.has(p))),
    [running]
  );

  /* ---------- icons ---------- */

  const [iconIds, setIconIds] = useState(() => new Set());
  const [iconVer, setIconVer] = useState(0);
  useEffect(() => {
    if (!isTauri) return;
    let alive = true;
    invoke("dock_icons", {}, []).then((ids) => {
      if (!alive || !ids) return;
      setIconIds(new Set(ids));
      setIconVer(Date.now());
    });
    return () => {
      alive = false;
    };
  }, [pinned]);

  const iconFor = useCallback(
    (a) => {
      if (!isTauri) return null;
      if (a.running) return assetUrl(`/fileicon/${encodeURIComponent(a.running.path)}?s=256`);
      if (isFile(a.icon) || iconIds.has(a.id)) return assetUrl(`/icon/${encodeURIComponent(a.id)}?v=${iconVer}`);
      return null;
    },
    [iconIds, iconVer]
  );

  /* ---------- Wi-Fi / Bluetooth / Sound status ---------- */

  const hasStatus = pinned.some((a) => STATUS_ITEMS.has(a.target));
  const [status, setStatus] = useState(null);
  const pollStatus = useCallback(() => invoke("control_status", {}, null).then((s) => s && setStatus(s)), []);
  useEffect(() => {
    if (!hasStatus) return;
    pollStatus();
    const id = setInterval(pollStatus, 2500);
    return () => clearInterval(id);
  }, [hasStatus, pollStatus]);

  // Scroll on the Sound icon to change the volume.
  const onVolumeWheel = (e) => {
    const cur = status?.volume?.level ?? 0.5;
    const next = Math.min(1, Math.max(0, cur + (e.deltaY < 0 ? 0.04 : -0.04)));
    setStatus((s) => (s ? { ...s, volume: { ...(s.volume ?? {}), level: next, muted: false } } : s));
    invoke("set_volume", { level: next });
  };

  /* ---------- slide away when a window covers the dock ---------- */

  const [covered, setCovered] = useState(false);
  useEffect(() => listenHere("dock://covered", (v) => setCovered(!!v)), []);
  const [hiddenAway, setHiddenAway] = useState(false);
  const hiddenRef = useRef(false);

  /* ---------- pointer: near → open, away → pill ---------- */

  const barRef = useRef(null);
  const hoveredRef = useRef(false);
  const expandedRef = useRef(false);
  const fullRef = useRef({ w: 0, h: 0 });
  // The zone that keeps the dock open is the *full* dock (not just the part that
  // has animated in so far), plus a margin — so it never closes while you move
  // along it to the far end.
  const { hovered, near, domHandlers } = useHitArea(() => {
    const el = barRef.current;
    if (!el) return null;
    if (hiddenRef.current) {
      // Slid away: only a thin strip at the very bottom of the screen brings it back.
      const full = fullRef.current;
      return { x: window.innerWidth / 2 - full.w / 2, y: window.innerHeight - 4, width: full.w, height: 4 };
    }
    const r = el.getBoundingClientRect();
    if (!expandedRef.current) return r;
    const full = fullRef.current;
    const m = 8;
    const left = Math.min(r.left, window.innerWidth / 2 - full.w / 2) - m;
    const right = Math.max(r.right, window.innerWidth / 2 + full.w / 2) + m;
    const extra = hoveredRef.current ? base * (maxScale - 1) + LABEL_ROOM : 0;
    const top = Math.min(r.top, window.innerHeight - BOTTOM_GAP - full.h) - extra;
    return { x: left, y: top, width: right - left, height: r.bottom - top };
  });
  hoveredRef.current = hovered;

  // Browser preview: approaching the bar counts as "near" (Rust does this in the app).
  const [previewNear, setPreviewNear] = useState(false);
  useEffect(() => {
    if (isTauri) return;
    const onMove = (e) => {
      const r = barRef.current?.getBoundingClientRect();
      if (!r) return;
      const dx = Math.max(r.left - e.clientX, 0, e.clientX - r.right);
      const dy = Math.max(r.top - e.clientY, 0, e.clientY - r.bottom);
      setPreviewNear(Math.hypot(dx, dy) < 90);
    };
    window.addEventListener("pointermove", onMove);
    return () => window.removeEventListener("pointermove", onMove);
  }, []);

  const [open, setOpen] = useState(() => d.shrink !== true);
  const wantOpen = d.shrink === false || near || hovered || previewNear;
  useEffect(() => {
    if (wantOpen) {
      setOpen(true);
      return;
    }
    const t = setTimeout(() => setOpen(false), 450);
    return () => clearTimeout(t);
  }, [wantOpen]);
  expandedRef.current = open;

  const autoHide = d.autoHide !== false && d.alwaysOnTop !== false && isTauri;
  useEffect(() => {
    if (!autoHide || !covered || hovered) {
      setHiddenAway(false);
      return;
    }
    const t = setTimeout(() => setHiddenAway(true), AUTO_HIDE_AFTER);
    return () => clearTimeout(t);
  }, [autoHide, covered, hovered]);
  hiddenRef.current = hiddenAway;

  // Which items the resting pill keeps: Start + the first few apps.
  const pillIds = useMemo(() => {
    const keep = new Set();
    const start = items.find((a) => a.target === "nortch:start");
    if (start) keep.add(start.id);
    items
      .filter((a) => !a.kind || a.kind === "folder")
      .filter((a) => !isSystem(a) && !a.running)
      .slice(0, Math.max(0, d.collapsedApps ?? 3))
      .forEach((a) => keep.add(a.id));
    return keep;
  }, [items, d.collapsedApps]);

  /* ---------- animation: magnification + pill ⇄ dock ---------- */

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

  fullRef.current = { w: layout.width + pad * 2, h: base + pad * 2 };

  const mouseX = useRef(null);
  const anim = useRef({
    scales: new Map(),
    scaleVel: new Map(),
    presence: new Map(),
    presenceVel: new Map(),
    zoomMap: new Map(),
    zoomVel: new Map(),
    zoom: d.shrink === true ? PILL_ZOOM : 1,
    last: null,
  });
  const [, setFrame] = useState(0);
  const raf = useRef(0);
  const settled = useRef(null);

  const targets = useCallback(
    (mx) =>
      items.map((it, i) => {
        const shown = open || pillIds.has(it.id) ? 1 : 0;
        let scale = 1;
        if (open && mx !== null && it.kind !== "separator" && maxScale > 1) {
          const dist = Math.abs(mx - layout.centers[i]);
          if (dist < effectR) scale = 1 + (maxScale - 1) * ((1 + Math.cos((Math.PI * dist) / effectR)) / 2);
        }
        return { id: it.id, scale, shown };
      }),
    [items, open, pillIds, layout, effectR, maxScale]
  );

  // Spring physics (like the Mac dock): every icon's size, and the pill ⇄ dock
  // morph, follow a slightly springy damped spring instead of a plain ease.
  const step = useCallback(() => {
    const a = anim.current;
    const mx = mouseX.current;
    const now = performance.now();
    const dt = Math.min(0.034, Math.max(0.001, (now - (a.last ?? now - 16)) / 1000));
    a.last = now;
    let moving = false;
    const spring = (key, values, vels, to, stiffness, damping) => {
      let x = values.get(key) ?? to;
      let v = vels.get(key) ?? 0;
      v += (stiffness * (to - x) - damping * v) * dt;
      x += v * dt;
      if (Math.abs(to - x) < 0.0008 && Math.abs(v) < 0.01) {
        x = to;
        v = 0;
      } else moving = true;
      values.set(key, x);
      vels.set(key, v);
      return x;
    };
    for (const t of targets(mx)) {
      // Grow briskly under the pointer; settle back slowly and smoothly when it leaves (like a Mac).
      spring(t.id, a.scales, a.scaleVel, t.scale, mx === null ? 150 : 320, mx === null ? 25 : 32);
      spring(t.id, a.presence, a.presenceVel, t.shown, 420, 38);
    }
    a.zoom = spring("zoom", a.zoomMap, a.zoomVel, open ? 1 : PILL_ZOOM, 420, 38);
    setFrame((f) => (f + 1) & 0xffff);
    if (moving) raf.current = requestAnimationFrame(step);
    else {
      raf.current = 0;
      a.last = null;
      settled.current?.();
    }
  }, [targets, open]);

  const kick = useCallback(() => {
    if (!raf.current) raf.current = requestAnimationFrame(step);
  }, [step]);
  useEffect(() => {
    cancelAnimationFrame(raf.current);
    raf.current = 0;
    kick();
  }, [kick]);
  useEffect(() => () => cancelAnimationFrame(raf.current), []);

  useEffect(() => {
    if (!hovered || !open) {
      mouseX.current = null;
      kick();
    }
  }, [hovered, open, kick]);

  // Where the pointer is along the dock at rest (kept after it leaves, while the
  // icons shrink back, so the dock glides home instead of jumping).
  const anchorX = useRef(null);
  const onMouseMove = (e) => {
    if (!open) return;
    mouseX.current = e.clientX - (window.innerWidth / 2 - layout.width / 2);
    anchorX.current = mouseX.current;
    kick();
  };
  const onMouseLeave = () => {
    mouseX.current = null;
    kick();
  };

  /* ---------- where each icon is, for "minimize into the Dock" ---------- */

  const iconEls = useRef(new Map());
  settled.current = () => {
    if (!isTauri || !d.minimizeEffect) return;
    const list = [];
    for (const it of items) {
      const el = iconEls.current.get(it.id);
      if (!el || !(anim.current.presence.get(it.id) > 0.5)) continue;
      const r = el.getBoundingClientRect();
      const process = [it.process, ...(it.apps ?? []).map((c) => c.process)].filter(Boolean).join("|");
      if (process) list.push({ process, x: r.left, y: r.top, w: r.width, h: r.height });
    }
    const b = barRef.current?.getBoundingClientRect();
    invoke("set_dock_targets", {
      targets: list,
      fallback: b ? { x: b.left + b.width / 2 - base / 2, y: b.top, w: base, h: base } : null,
    });
  };

  /* ---------- clicks ---------- */

  const [bouncing, setBouncing] = useState(() => new Set());
  const [failed, setFailed] = useState(() => new Set());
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

  const anchorOf = (id) => {
    const r = iconEls.current.get(id)?.getBoundingClientRect();
    return r ? { x: r.left, y: r.top, w: r.width, h: r.height } : null;
  };

  const onClick = async (app) => {
    if (app.kind === "folder" || app.target === "nortch:library") {
      invoke("show_library", { folder: app.kind === "folder" ? app.id : null, anchor: anchorOf(app.id) });
      return;
    }
    if (STATUS_ITEMS.has(app.target)) {
      invoke("show_library", { panel: app.target.slice(7), anchor: anchorOf(app.id) });
      setTimeout(pollStatus, 1500);
      return;
    }
    if (!isTauri) return flash(setBouncing, app.id, 1100);
    const what = await invoke("launch_app", {
      target: app.target ?? "",
      args: app.args ?? null,
      fallback: app.fallback ?? null,
      process: app.process ?? null,
    });
    if (what === "launched") flash(setBouncing, app.id, 1100);
    else if (!what) flash(setFailed, app.id, 600); // couldn't open: shake (reason in nortch.log)
  };

  const onContextMenu = (e, app) => {
    e.preventDefault();
    mouseX.current = null;
    kick();
    if (app.running) invoke("dock_menu", { running: app.running });
    else {
      const index = pinned.findIndex((p) => p.id === app.id);
      if (index >= 0) invoke("dock_menu", { index });
    }
  };

  /* ---------- render ---------- */

  const a = anim.current;
  const z = a.zoom;
  const sizeOf = (it) => {
    const p = a.presence.get(it.id) ?? (open || pillIds.has(it.id) ? 1 : 0);
    const w = it.kind === "separator" ? SEP_WIDTH : base * (a.scales.get(it.id) ?? 1);
    return { p, w: w * z * p };
  };
  const sized = items.map(sizeOf);
  const contentWidth = sized.reduce((s, x) => s + x.w + gap * z * x.p, 0) - gap * z;
  const padZ = pad * z;

  // Like the Mac: the icon under the pointer stays under the pointer while its
  // neighbours grow, so the dock grows more on the side with more icons (instead of
  // staying centred and sliding the icons away from the pointer).
  let shift = 0;
  const m = anchorX.current;
  if (open && m !== null && maxScale > 1) {
    let s0 = 0; // at rest
    let s1 = 0; // magnified
    let mapped = null;
    for (let i = 0; i < items.length; i++) {
      const w0 = items[i].kind === "separator" ? SEP_WIDTH : base;
      const slot0 = w0 + (i < items.length - 1 ? gap : 0);
      const slot1 = sized[i].w + (i < items.length - 1 ? gap * z * (sized[i + 1]?.p ?? 1) : 0);
      if (m < s0 + slot0 || i === items.length - 1) {
        mapped = m < 0 ? m : m > s0 + slot0 ? s1 + slot1 + (m - s0 - slot0) : s1 + ((m - s0) / slot0) * slot1;
        break;
      }
      s0 += slot0;
      s1 += slot1;
    }
    if (mapped !== null) {
      shift = (contentWidth - layout.width) / 2 + m - mapped;
      // Never past the edge of the window.
      const half = (contentWidth + padZ * 2) / 2;
      const room = Math.max(0, window.innerWidth / 2 - half - 2);
      shift = Math.max(-room, Math.min(room, shift));
    }
  }

  let focused = -1;
  if (open && mouseX.current !== null) {
    let best = Infinity;
    items.forEach((it, i) => {
      if (it.kind === "separator") return;
      const dist = Math.abs(mouseX.current - layout.centers[i]);
      if (dist < best && dist < base / 2 + gap) {
        best = dist;
        focused = i;
      }
    });
  }

  // Window previews: rest on an open app's icon for a moment to see its windows.
  const focusedApp = focused >= 0 ? items[focused] : null;
  const previewKey = focusedApp && isRunning(focusedApp) && focusedApp.kind !== "folder" && !STATUS_ITEMS.has(focusedApp.target) ? focusedApp.id : null;
  useEffect(() => {
    if (!isTauri || !previewKey || d.previews === false) return;
    const t = setTimeout(() => {
      const app = items.find((it) => it.id === previewKey);
      const r = iconEls.current.get(previewKey)?.getBoundingClientRect();
      if (!app || !r) return;
      const process = [app.process, app.running?.exe, ...(app.apps ?? []).map((c) => c.process)].filter(Boolean).join("|");
      if (process) invoke("dock_preview", { process, anchor: { x: r.left, y: r.top, w: r.width, h: r.height } });
    }, 550);
    return () => clearTimeout(t);
  }, [previewKey]); // eslint-disable-line react-hooks/exhaustive-deps

  return (
    <div className="pointer-events-none fixed inset-0 flex items-end justify-center" style={{ paddingBottom: BOTTOM_GAP }}>
      <div
        ref={barRef}
        {...domHandlers}
        onMouseMove={onMouseMove}
        onMouseLeave={onMouseLeave}
        className="pointer-events-auto relative"
        style={{
          width: Math.max(contentWidth, 0) + padZ * 2,
          height: base * z + padZ * 2,
          borderRadius: Math.round(base * z * 0.36 + padZ * 0.4),
          left: shift,
          transform: hiddenAway ? `translateY(${base + pad * 2 + BOTTOM_GAP + 14}px)` : "translateY(0)",
          opacity: hiddenAway ? 0 : 1,
          transition: "transform 520ms cubic-bezier(0.32, 0.72, 0, 1), opacity 420ms ease",
        }}
      >
        {/* frosted bar */}
        <div className="absolute inset-0 overflow-hidden" style={{ borderRadius: "inherit" }}>
          <GlassBackdrop />
          <div className="dock-material" />
          {albumTint && <div className="pointer-events-none absolute inset-0 rounded-[inherit] transition-colors duration-700" style={{ background: albumTint }} />}
        </div>

        {/* icons rise out of the bar, so they are not clipped */}
        <div className="absolute flex items-end" style={{ left: padZ, bottom: padZ }}>
          {items.map((app, i) => {
            const { p, w } = sized[i];
            const margin = i > 0 ? gap * z * p : 0;
            if (app.kind === "separator") {
              return (
                <div
                  key={app.id}
                  onContextMenu={(e) => onContextMenu(e, app)}
                  className="flex shrink-0 justify-center overflow-hidden"
                  style={{ width: w, height: base * z, marginLeft: margin, opacity: p }}
                >
                  <div className="my-[12%] w-px bg-black/20 dark:bg-white/25" />
                </div>
              );
            }
            return (
              <div
                key={app.id}
                ref={(el) => (el ? iconEls.current.set(app.id, el) : iconEls.current.delete(app.id))}
                className="relative shrink-0"
                style={{ width: w, height: w, marginLeft: margin, opacity: Math.min(1, p * 1.4) }}
              >
                <AnimatePresence>
                  {focused === i && (
                    <motion.div
                      initial={{ opacity: 0, y: 5, scale: 0.94 }}
                      animate={{ opacity: 1, y: 0, scale: 1 }}
                      exit={{ opacity: 0, transition: { duration: 0.08 } }}
                      transition={{ type: "spring", stiffness: 520, damping: 34, opacity: { duration: 0.12 } }}
                      className="pointer-events-none absolute left-1/2 -translate-x-1/2 whitespace-nowrap"
                      style={{ bottom: w + 10 }}
                    >
                      <Label text={app.name} />
                    </motion.div>
                  )}
                </AnimatePresence>

                <button
                  aria-label={app.name}
                  tabIndex={-1}
                  onClick={() => onClick(app)}
                  onWheel={app.target === "nortch:volume" ? onVolumeWheel : undefined}
                  onContextMenu={(e) => onContextMenu(e, app)}
                  className={`block h-full w-full outline-none transition-[filter] duration-100 active:brightness-[0.6] ${
                    bouncing.has(app.id) ? "dock-bounce" : failed.has(app.id) ? "dock-shake" : ""
                  }`}
                >
                  {app.kind === "folder" ? (
                    <MemoFolder children={app.apps} iconFor={iconFor} />
                  ) : (
                    STATUS_ITEMS.has(app.target) ? (
                      <StatusGlyph kind={app.target.slice(7)} status={status} />
                    ) : (
                      <MemoIcon
                        src={iconFor(app)}
                        tile={d.iconStyle !== "original"}
                        symbol={app.symbol ?? (isFile(app.icon) || app.icon === "auto" ? "app" : app.icon)}
                      />
                    )
                  )}
                </button>

                {isRunning(app) && (
                  <span
                    className="absolute left-1/2 h-[4px] w-[4px] -translate-x-1/2 rounded-full bg-black/60 dark:bg-white/75"
                    style={{ bottom: -padZ * 0.72, opacity: p }}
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
