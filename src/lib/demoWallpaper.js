// Browser-preview stand-in for the user's wallpaper: a portrait, lavender /
// rose-cloud / moon / gold scene shown in Windows "Fit" mode over a lavender
// desktop colour — the same layout as the real Radha-Krishna wallpaper.
// In the app, the actual Windows wallpaper (and its fit mode) is used.

export const DEMO_LAYOUT = { fit: "fit", background: "#8b8cd8" };

const SVG = `
<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 800 1160">
  <defs>
    <linearGradient id="sky" x1="0" y1="0" x2="0" y2="1">
      <stop offset="0" stop-color="#a78bdc"/>
      <stop offset=".55" stop-color="#b892d8"/>
      <stop offset="1" stop-color="#7d6cc7"/>
    </linearGradient>
    <radialGradient id="moon" cx="50%" cy="50%" r="50%">
      <stop offset="0" stop-color="#ffe8d6"/>
      <stop offset=".7" stop-color="#f6c9c4"/>
      <stop offset="1" stop-color="#f6c9c4" stop-opacity="0"/>
    </radialGradient>
    <linearGradient id="figure" x1="0" y1="0" x2="0" y2="1">
      <stop offset="0" stop-color="#4f55b8"/>
      <stop offset="1" stop-color="#6a63c4"/>
    </linearGradient>
    <linearGradient id="dress" x1="0" y1="0" x2="1" y2="1">
      <stop offset="0" stop-color="#f3b8d8"/>
      <stop offset=".5" stop-color="#c58ad6"/>
      <stop offset="1" stop-color="#9a6fd0"/>
    </linearGradient>
  </defs>
  <rect width="800" height="1160" fill="url(#sky)"/>
  <circle cx="480" cy="300" r="250" fill="url(#moon)"/>
  <g fill="#f7c1cf" opacity=".85">
    <ellipse cx="120" cy="160" rx="170" ry="70"/><ellipse cx="700" cy="120" rx="160" ry="60"/>
    <ellipse cx="90" cy="520" rx="150" ry="60"/><ellipse cx="740" cy="480" rx="140" ry="70"/>
    <ellipse cx="130" cy="860" rx="160" ry="60"/><ellipse cx="690" cy="830" rx="150" ry="60"/>
  </g>
  <path d="M330 180 q140 -80 240 30 q40 120 -20 230 l40 260 q-150 60 -320 0 l40 -260 q-60 -120 20 -260Z" fill="url(#figure)"/>
  <path d="M120 300 L700 210" stroke="#d9a64a" stroke-width="10" stroke-linecap="round"/>
  <circle cx="440" cy="105" r="34" fill="#2f8f8a"/><circle cx="440" cy="105" r="14" fill="#1d3b8f"/>
  <path d="M250 600 q170 -140 330 0 q170 260 120 520 h-600 q-30 -260 150 -520Z" fill="url(#dress)"/>
  <path d="M120 1040 q280 -60 560 0" stroke="#e8c06a" stroke-width="18" fill="none" opacity=".9"/>
  <path d="M150 990 q250 -50 500 0" stroke="#e8c06a" stroke-width="8" fill="none" opacity=".7"/>
  <rect y="1080" width="800" height="80" fill="#6c5fbf"/>
  <g fill="#f4a9c9">
    <path d="M120 1110 q20 -50 40 0 q20 -40 40 0 q-40 30 -80 0Z"/>
    <path d="M620 1105 q22 -55 44 0 q22 -44 44 0 q-44 32 -88 0Z"/>
  </g>
</svg>`;

let cached;
export function demoWallpaper() {
  return (cached ??= `data:image/svg+xml;charset=utf-8,${encodeURIComponent(SVG)}`);
}
