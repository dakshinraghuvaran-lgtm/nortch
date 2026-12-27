/*
 * Liquid glass: what's behind is blurred, and bent at the rim like through a thick lens. The bend
 * is a picture made for the element's size (red: how far left or right, green: up or down).
 */
import { useEffect, useRef } from "react";
import { prefs } from "../lib/store.js";

const NS = "http://www.w3.org/2000/svg";
let n = 0;

function lens(w, h, r, band) {
  // (At half size: it's smooth anyway.)
  const W = Math.max(2, Math.round(w / 2)), H = Math.max(2, Math.round(h / 2)), R = Math.min(r / 2, W / 2, H / 2), B = band / 2;
  const cv = document.createElement("canvas");
  cv.width = W; cv.height = H;
  const g = cv.getContext("2d"), pic = g.createImageData(W, H), d = pic.data;
  for (let y = 0, i = 0; y < H; y++) for (let x = 0; x < W; x++, i += 4) {
    const px = x + 0.5 - W / 2, py = y + 0.5 - H / 2, qx = Math.abs(px) - (W / 2 - R), qy = Math.abs(py) - (H / 2 - R);
    const ox = Math.max(qx, 0), oy = Math.max(qy, 0), out = Math.hypot(ox, oy), inside = R - out - Math.min(Math.max(qx, qy), 0);
    const k = Math.max(0, 1 - inside / B) ** 2;
    let nx = 0, ny = 0;
    if (out > 0) { nx = (Math.sign(px) * ox) / out; ny = (Math.sign(py) * oy) / out; } else if (qx > qy) nx = Math.sign(px); else ny = Math.sign(py);
    d[i] = 128 - nx * k * 127; d[i + 1] = 128 - ny * k * 127; d[i + 2] = 128; d[i + 3] = 255;
  }
  g.putImageData(pic, 0, 0);
  return cv.toDataURL();
}

/** Put the returned ref on an element with the class "glass". */
export function useGlass(depth = 26, band = 22) {
  const el = useRef();
  const on = prefs.use((p) => p.glass);
  useEffect(() => {
    const e = el.current;
    if (!on || !e) return;
    const svg = document.createElementNS(NS, "svg"), id = "lens" + ++n;
    svg.setAttribute("class", "lens");
    document.body.append(svg);
    let was = "";
    const make = () => {
      const w = e.offsetWidth, h = e.offsetHeight, key = w + "x" + h;
      if (!w || key === was) return;
      was = key;
      const map = lens(w, h, parseFloat(getComputedStyle(e).borderTopLeftRadius) || 0, band);
      svg.innerHTML = `<filter id="${id}" x="0" y="0" width="${w}" height="${h}" filterUnits="userSpaceOnUse" primitiveUnits="userSpaceOnUse" color-interpolation-filters="sRGB"><feGaussianBlur in="SourceGraphic" stdDeviation="7" result="b"/><feImage href="${map}" x="0" y="0" width="${w}" height="${h}" preserveAspectRatio="none" result="m"/><feDisplacementMap in="b" in2="m" scale="${depth * 2}" xChannelSelector="R" yChannelSelector="G"/><feColorMatrix type="saturate" values="1.7"/></filter>`;
      e.style.backdropFilter = `url(#${id})`;
    };
    let soon;
    const seen = new ResizeObserver(() => { clearTimeout(soon); soon = setTimeout(make, was ? 120 : 0); });
    seen.observe(e);
    return () => { seen.disconnect(); clearTimeout(soon); svg.remove(); e.style.backdropFilter = ""; };
  }, [on]);
  return el;
}
