import { createContext, useContext, useEffect, useRef, useState } from "react";
import { assetUrl, invoke, isTauri, listenHere } from "../lib/tauri";
import { DEMO_LAYOUT, demoWallpaper } from "../lib/demoWallpaper";

/*
 * Real frosted glass over the desktop.
 *
 * CSS `backdrop-filter` inside a transparent WebView2 window can only blur the
 * page's own pixels — it cannot see the desktop behind the window. So, like
 * glass widgets on Windows usually do, we sample the *wallpaper*: Rust serves
 * the current wallpaper on `nortch://localhost/wallpaper`, we pre-blur it once
 * on a small canvas, and each glass shape shows the slice of it that sits
 * behind the shape on screen. A purple tint + gold lines go on top.
 */

const WallpaperCtx = createContext(null);

const PREVIEW_PLACEMENT = () => ({
  monitor: { x: 0, y: 0, w: window.innerWidth, h: window.innerHeight },
  window: { x: 0, y: 0 },
  scale: window.devicePixelRatio || 1,
});

/**
 * Re-create the desktop exactly as Windows lays the wallpaper out
 * (fill / fit / stretch / center / tile / span + the colour around it),
 * at 1/6 scale, then blur it once. Returns a blob: URL.
 */
async function blurToBlobUrl(src, { monitor, scale }, { fit, background }) {
  const img = new Image();
  img.crossOrigin = "anonymous";
  img.decoding = "async";
  img.src = src;
  await img.decode();

  const k = 1 / 6; // cheap to blur; the blur hides the upscale
  const cw = Math.max(32, Math.round(monitor.w * k));
  const ch = Math.max(32, Math.round(monitor.h * k));
  const nw = img.naturalWidth;
  const nh = img.naturalHeight;

  const sharp = document.createElement("canvas");
  sharp.width = cw;
  sharp.height = ch;
  const a = sharp.getContext("2d");
  a.fillStyle = background || "#000";
  a.fillRect(0, 0, cw, ch);

  if (fit === "stretch") {
    a.drawImage(img, 0, 0, cw, ch);
  } else if (fit === "fit") {
    const s = Math.min(cw / nw, ch / nh);
    a.drawImage(img, (cw - nw * s) / 2, (ch - nh * s) / 2, nw * s, nh * s);
  } else if (fit === "center" || fit === "tile") {
    // Native pixel size: image px are device px.
    const dw = (nw / (scale || 1)) * k;
    const dh = (nh / (scale || 1)) * k;
    if (fit === "center") {
      a.drawImage(img, (cw - dw) / 2, (ch - dh) / 2, dw, dh);
    } else {
      for (let y = 0; y < ch; y += dh) for (let x = 0; x < cw; x += dw) a.drawImage(img, x, y, dw, dh);
    }
  } else {
    // "fill" (Windows default) and "span" on a single monitor: cover, centred.
    const s = Math.max(cw / nw, ch / nh);
    a.drawImage(img, (cw - nw * s) / 2, (ch - nh * s) / 2, nw * s, nh * s);
  }

  // Blur pass; over-draw a little so the edges don't fade to transparent.
  const out = document.createElement("canvas");
  out.width = cw;
  out.height = ch;
  const b = out.getContext("2d");
  const pad = 6;
  b.filter = "blur(4px) saturate(135%)";
  b.drawImage(sharp, -pad, -pad, cw + pad * 2, ch + pad * 2);

  const blob = await new Promise((r) => out.toBlob(r, "image/jpeg", 0.85));
  return URL.createObjectURL(blob);
}

export function WallpaperProvider({ children }) {
  const [state, setState] = useState({ url: null, placement: null });

  useEffect(() => {
    let alive = true;
    let lastUrl = null;

    const load = async () => {
      const placement = isTauri
        ? await invoke("get_placement", {}, null)
        : PREVIEW_PLACEMENT();
      if (!placement) return;
      const src = isTauri ? `${assetUrl("/wallpaper")}?t=${Date.now()}` : demoWallpaper();
      const layout = isTauri
        ? await invoke("wallpaper_info", {}, { fit: "fill", background: "#000000" })
        : DEMO_LAYOUT;
      let url = null;
      try {
        url = await blurToBlobUrl(src, placement, layout);
      } catch {
        url = null; // no wallpaper found / unreadable → tint-only glass
      }
      if (!alive) return;
      if (lastUrl) URL.revokeObjectURL(lastUrl);
      lastUrl = url;
      setState({ url, placement });
    };

    load();
    const id = setInterval(load, 5 * 60_000); // wallpaper slideshows
    const off = listenHere("nortch://placement", load);
    const onResize = () => !isTauri && load();
    window.addEventListener("resize", onResize);
    return () => {
      alive = false;
      clearInterval(id);
      off();
      window.removeEventListener("resize", onResize);
    };
  }, []);

  return <WallpaperCtx.Provider value={state}>{children}</WallpaperCtx.Provider>;
}

/** Drop inside any `relative overflow-hidden rounded-*` element to give it glass. */
export function GlassBackdrop() {
  const { url, placement } = useContext(WallpaperCtx) ?? {};
  const layerRef = useRef(null);

  useEffect(() => {
    if (!url || !placement) return;
    const layer = layerRef.current;
    const shape = layer?.parentElement;
    if (!shape) return;
    const { monitor, window: win } = placement;
    let raf;
    let lx = NaN;
    let ly = NaN;
    const tick = () => {
      const r = shape.getBoundingClientRect();
      // Monitor origin in this window's CSS px, then relative to the shape.
      const x = monitor.x - win.x - r.left;
      const y = monitor.y - win.y - r.top;
      if (x !== lx || y !== ly) {
        layer.style.transform = `translate3d(${x}px, ${y}px, 0)`;
        lx = x;
        ly = y;
      }
      raf = requestAnimationFrame(tick);
    };
    raf = requestAnimationFrame(tick);
    return () => cancelAnimationFrame(raf);
  }, [url, placement]);

  if (!url || !placement) return null;
  return (
    <div
      ref={layerRef}
      aria-hidden
      className="pointer-events-none absolute left-0 top-0 origin-top-left"
      style={{
        width: placement.monitor.w,
        height: placement.monitor.h,
        backgroundImage: `url(${url})`,
        backgroundSize: "100% 100%",
        willChange: "transform",
      }}
    />
  );
}

/** The full glass stack: wallpaper slice → purple tint → sheen → grain → gold ring. */
export function DivineGlass({ accent = true }) {
  return (
    <>
      <GlassBackdrop />
      <div className="pointer-events-none absolute inset-0 rounded-[inherit] bg-purple-900/40 backdrop-blur-2xl" />
      <div className="pointer-events-none absolute inset-0 rounded-[inherit] bg-gradient-to-b from-fuchsia-500/10 via-transparent to-indigo-950/40" />
      <div className="glass-sheen" />
      <div className="glass-grain" />
      <div className="gold-ring" />
      {accent && <div className="gold-accent" />}
    </>
  );
}
