import { useEffect, useState } from "react";

/**
 * The most characteristic colour of an image (album art): pixels are bucketed,
 * and buckets are ranked by how many pixels they hold × how vivid they are, so a
 * small bright accent beats a big grey background — like Apple Music's tint.
 * Returns [r, g, b] or null.
 */
export function useArtColor(url) {
  const [rgb, setRgb] = useState(null);
  useEffect(() => {
    if (!url) {
      setRgb(null);
      return;
    }
    let alive = true;
    const img = new Image();
    img.crossOrigin = "anonymous";
    img.onload = () => {
      try {
        const n = 36;
        const c = document.createElement("canvas");
        c.width = c.height = n;
        const ctx = c.getContext("2d", { willReadFrequently: true });
        ctx.drawImage(img, 0, 0, n, n);
        const d = ctx.getImageData(0, 0, n, n).data;
        const buckets = new Map();
        for (let i = 0; i < d.length; i += 4) {
          if (d[i + 3] < 128) continue;
          const [r, g, b] = [d[i], d[i + 1], d[i + 2]];
          const key = ((r >> 5) << 6) | ((g >> 5) << 3) | (b >> 5);
          const e = buckets.get(key) ?? { n: 0, r: 0, g: 0, b: 0 };
          e.n++;
          e.r += r;
          e.g += g;
          e.b += b;
          buckets.set(key, e);
        }
        let best = null;
        let bestScore = -1;
        for (const e of buckets.values()) {
          const r = e.r / e.n, g = e.g / e.n, b = e.b / e.n;
          const max = Math.max(r, g, b), min = Math.min(r, g, b);
          const sat = max === 0 ? 0 : (max - min) / max;
          const light = (max + min) / 510;
          // Prefer vivid, mid-light colours; very dark/light ones still win if nothing else exists.
          const score = e.n * (0.15 + sat * sat) * (1 - Math.abs(light - 0.55));
          if (score > bestScore) {
            bestScore = score;
            best = [r, g, b];
          }
        }
        if (alive) setRgb(best && best.map(Math.round));
      } catch {
        if (alive) setRgb(null);
      }
    };
    img.onerror = () => alive && setRgb(null);
    img.src = url;
    return () => {
      alive = false;
    };
  }, [url]);
  return rgb;
}

/* --- colour helpers --- */

function rgbToHsl([r, g, b]) {
  r /= 255; g /= 255; b /= 255;
  const max = Math.max(r, g, b), min = Math.min(r, g, b);
  const l = (max + min) / 2;
  if (max === min) return [0, 0, l];
  const d = max - min;
  const s = l > 0.5 ? d / (2 - max - min) : d / (max + min);
  const h = max === r ? (g - b) / d + (g < b ? 6 : 0) : max === g ? (b - r) / d + 2 : (r - g) / d + 4;
  return [h * 60, s, l];
}

/**
 * Accent derived from the art colour, readable on the island:
 * light enough on black (dark mode), dark enough on white (light mode).
 */
export function accentFor(rgb, theme) {
  if (!rgb) return null;
  let [h, s, l] = rgbToHsl(rgb);
  s = Math.min(1, Math.max(s, 0.45));
  l = theme === "dark" ? Math.min(0.78, Math.max(l, 0.62)) : Math.max(0.3, Math.min(l, 0.42));
  return `hsl(${h.toFixed(0)} ${(s * 100).toFixed(0)}% ${(l * 100).toFixed(0)}%)`;
}

export function tintFor(rgb, alpha) {
  if (!rgb) return "transparent";
  return `rgb(${rgb[0]} ${rgb[1]} ${rgb[2]} / ${alpha})`;
}
