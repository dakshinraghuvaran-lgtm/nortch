import {
  AppWindow,
  AtSign,
  Calculator,
  Camera,
  CodeXml,
  Download,
  Folder,
  Globe,
  Image,
  Mail,
  MessageCircle,
  Music,
  NotebookPen,
  Presentation,
  Settings,
  Terminal,
  Trash2,
  Video,
} from "lucide-react";

// Fallback tiles (when Windows has no icon for an entry, e.g. a website),
// in the macOS Big Sur style: squircle, soft gradient, white symbol.
export const SYMBOLS = {
  globe: { Icon: Globe, bg: ["#5ac8fa", "#007aff"] },
  camera: { Icon: Camera, bg: ["#ff9f0a", "#ff2d55"] },
  at: { Icon: AtSign, bg: ["#3a3a3c", "#000000"] },
  chat: { Icon: MessageCircle, bg: ["#5ef08a", "#28c840"] },
  music: { Icon: Music, bg: ["#ff6482", "#ff2d55"] },
  folder: { Icon: Folder, bg: ["#70c8ff", "#1e90ff"] },
  terminal: { Icon: Terminal, bg: ["#3a3a3c", "#1c1c1e"] },
  code: { Icon: CodeXml, bg: ["#64d2ff", "#0a84ff"] },
  notes: { Icon: NotebookPen, bg: ["#ffe066", "#ffcc00"] },
  calc: { Icon: Calculator, bg: ["#8e8e93", "#3a3a3c"] },
  image: { Icon: Image, bg: ["#ffd60a", "#ff9f0a"] },
  settings: { Icon: Settings, bg: ["#aeaeb2", "#636366"] },
  download: { Icon: Download, bg: ["#70c8ff", "#1e90ff"] },
  trash: { Icon: Trash2, bg: ["#d1d1d6", "#8e8e93"] },
  mail: { Icon: Mail, bg: ["#5ac8fa", "#0a84ff"] },
  video: { Icon: Video, bg: ["#ff6961", "#ff3b30"] },
  slides: { Icon: Presentation, bg: ["#ff9f0a", "#ff453a"] },
  app: { Icon: AppWindow, bg: ["#a2a2a7", "#636366"] },
};

/** Windows 11-style Start button: four soft-blue panes. */
function StartGlyph() {
  return (
    <div className="grid h-full w-full place-items-center">
      <svg viewBox="0 0 48 48" className="h-[70%] w-[70%] drop-shadow-[0_3px_5px_rgb(0_0_0/0.28)]">
        <defs>
          <linearGradient id="win-pane" x1="0" y1="0" x2="1" y2="1">
            <stop offset="0" stopColor="#5fd0ff" />
            <stop offset="1" stopColor="#0078d4" />
          </linearGradient>
        </defs>
        <rect x="2" y="2" width="21" height="21" rx="2.5" fill="url(#win-pane)" />
        <rect x="25" y="2" width="21" height="21" rx="2.5" fill="url(#win-pane)" />
        <rect x="2" y="25" width="21" height="21" rx="2.5" fill="url(#win-pane)" />
        <rect x="25" y="25" width="21" height="21" rx="2.5" fill="url(#win-pane)" />
      </svg>
    </div>
  );
}

/** Task View: two overlapping windows. */
function TaskViewGlyph() {
  return (
    <Tile bg={["#4a4a50", "#1c1c1f"]}>
      <svg viewBox="0 0 24 24" className="h-[56%] w-[56%]" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinejoin="round">
        <rect x="3" y="7" width="12" height="10" rx="2" fill="rgb(255 255 255 / .18)" />
        <rect x="9" y="4" width="12" height="10" rx="2" fill="#3a3a40" />
      </svg>
    </Tile>
  );
}

/** Show Desktop: a screen with the windows swept away. */
function DesktopGlyph() {
  return (
    <Tile bg={["#64d2ff", "#0a84ff"]}>
      <svg viewBox="0 0 24 24" className="h-[56%] w-[56%]" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round">
        <rect x="3" y="4" width="18" height="12" rx="2" />
        <path d="M8 20h8M12 16v4" />
        <path d="M7 12.5 10 9.5l2 2 3.5-3.5L17 9.5" />
      </svg>
    </Tile>
  );
}

/** App Library: a 3×3 grid of tiny tiles. */
function LibraryGlyph() {
  const colors = ["#ff6b6b", "#ffd43b", "#69db7c", "#4dabf7", "#b197fc", "#ff922b", "#63e6be", "#f783ac", "#74c0fc"];
  return (
    <Tile bg={["#e9e9ee", "#c7c7cc"]}>
      <div className="grid h-[58%] w-[58%] grid-cols-3 gap-[9%]">
        {colors.map((c) => (
          <span key={c} className="rounded-[28%]" style={{ background: c }} />
        ))}
      </div>
    </Tile>
  );
}

function Tile({ bg, children }) {
  return (
    <div className="grid h-full w-full place-items-center">
      <div
        className="relative grid h-[84%] w-[84%] place-items-center overflow-hidden rounded-[23%] text-white shadow-[0_3px_6px_rgb(0_0_0/0.25)]"
        style={{ background: `linear-gradient(180deg, ${bg[0]}, ${bg[1]})` }}
      >
        <div className="pointer-events-none absolute inset-0 rounded-[inherit] ring-1 ring-inset ring-white/20" />
        {children}
      </div>
    </div>
  );
}

/** A dock folder: frosted tile with up to 4 of its apps inside (like an iPhone folder). */
export function FolderTile({ children: apps = [], iconFor }) {
  return (
    <div className="grid h-full w-full place-items-center">
      <div className="relative grid h-[84%] w-[84%] grid-cols-2 grid-rows-2 gap-[8%] overflow-hidden rounded-[23%] bg-white/45 p-[12%] shadow-[0_3px_6px_rgb(0_0_0/0.22)] ring-1 ring-inset ring-white/50 backdrop-blur-md dark:bg-white/[0.18] dark:ring-white/20">
        {apps.slice(0, 4).map((a) => (
          <div key={a.id} className="min-h-0 min-w-0">
            <DockIcon src={iconFor(a)} symbol={a.symbol ?? "app"} small />
          </div>
        ))}
      </div>
    </div>
  );
}

const GLYPHS = { taskview: TaskViewGlyph, desktop: DesktopGlyph, library: LibraryGlyph };

/**
 * Live status tiles for the dock: Wi-Fi (bars = signal), Bluetooth (on/off),
 * Sound (waves = volume, slash = muted). `status` comes from Rust's control_status.
 */
export function StatusGlyph({ kind, status }) {
  if (kind === "wifi") {
    const on = status?.wifiOn !== false;
    const w = status?.wifi;
    const bars = !on || !w?.connected ? 0 : w.signal > 75 ? 3 : w.signal > 45 ? 2 : 1;
    return (
      <Tile bg={on && w?.connected ? ["#5ac8fa", "#0a84ff"] : ["#a1a1a6", "#636366"]}>
        <svg viewBox="0 0 24 24" className="h-[58%] w-[58%]" fill="none" stroke="currentColor" strokeWidth="2.2" strokeLinecap="round">
          <path d="M2.5 9a14 14 0 0 1 19 0" opacity={bars >= 3 ? 1 : 0.35} />
          <path d="M5.5 12.5a9.5 9.5 0 0 1 13 0" opacity={bars >= 2 ? 1 : 0.35} />
          <path d="M8.8 16a5 5 0 0 1 6.4 0" opacity={bars >= 1 ? 1 : 0.35} />
          <circle cx="12" cy="19.2" r="1.3" fill="currentColor" stroke="none" />
          {!on && <path d="M4 4l16 16" stroke="currentColor" strokeWidth="2.4" />}
        </svg>
      </Tile>
    );
  }
  if (kind === "bluetooth") {
    const on = status?.bluetoothOn !== false;
    return (
      <Tile bg={on ? ["#5ac8fa", "#0a84ff"] : ["#a1a1a6", "#636366"]}>
        <svg viewBox="0 0 24 24" className="h-[58%] w-[58%]" fill="none" stroke="currentColor" strokeWidth="2.2" strokeLinecap="round" strokeLinejoin="round">
          <path d="m7 7 10 10-5 4V3l5 4L7 17" />
        </svg>
      </Tile>
    );
  }
  // volume
  const v = status?.volume;
  const muted = v?.muted || v?.level === 0;
  const waves = muted ? 0 : (v?.level ?? 0.5) > 0.66 ? 3 : (v?.level ?? 0.5) > 0.33 ? 2 : 1;
  return (
    <Tile bg={["#ff6482", "#ff2d55"]}>
      <svg viewBox="0 0 24 24" className="h-[58%] w-[58%]" fill="none" stroke="currentColor" strokeWidth="2.1" strokeLinecap="round" strokeLinejoin="round">
        <path d="M4 9.5h3.5L12 5.5v13l-4.5-4H4z" fill="currentColor" />
        {muted ? (
          <path d="m16 9.5 5 5m0-5-5 5" />
        ) : (
          <>
            <path d="M15.5 9.5a3.5 3.5 0 0 1 0 5" opacity={waves >= 1 ? 1 : 0.3} />
            <path d="M17.8 7.3a6.6 6.6 0 0 1 0 9.4" opacity={waves >= 2 ? 1 : 0.3} />
            <path d="M20 5a10 10 0 0 1 0 14" opacity={waves >= 3 ? 1 : 0.3} />
          </>
        )}
      </svg>
    </Tile>
  );
}

/** `src` = a real icon (extracted from Windows or the user's file); otherwise a symbol tile.
 *  `tile`: put real icons on a rounded square so every icon has the same shape (like macOS). */
export default function DockIcon({ src, symbol, small = false, tile = false }) {
  if (src && tile && !small) {
    return (
      <div className="grid h-full w-full place-items-center">
        <div className="relative grid h-[84%] w-[84%] place-items-center overflow-hidden rounded-[23%] bg-gradient-to-b from-white to-[#e8e8ed] shadow-[0_3px_6px_rgb(0_0_0/0.22)] dark:from-[#48484c] dark:to-[#2a2a2d]">
          <div className="pointer-events-none absolute inset-0 rounded-[inherit] ring-1 ring-inset ring-black/[0.06] dark:ring-white/10" />
          <img src={src} alt="" draggable={false} className="h-[70%] w-[70%] object-contain drop-shadow-[0_1px_2px_rgb(0_0_0/0.18)]" style={{ imageRendering: "auto" }} />
        </div>
      </div>
    );
  }
  if (!src && symbol === "windows") return <StartGlyph />;
  if (!src && GLYPHS[symbol]) {
    const G = GLYPHS[symbol];
    return <G />;
  }
  if (src) {
    return (
      <img
        src={src}
        alt=""
        draggable={false}
        className={`h-full w-full object-contain ${small ? "" : "drop-shadow-[0_3px_5px_rgb(0_0_0/0.28)]"}`}
      />
    );
  }
  const { Icon, bg } = SYMBOLS[symbol] ?? SYMBOLS.app;
  return (
    // macOS app icons sit in a ~82% squircle inside their canvas.
    <div className="grid h-full w-full place-items-center">
      <div
        className="relative grid h-[84%] w-[84%] place-items-center overflow-hidden rounded-[23%] text-white shadow-[0_3px_6px_rgb(0_0_0/0.25)]"
        style={{ background: `linear-gradient(180deg, ${bg[0]}, ${bg[1]})` }}
      >
        <div className="pointer-events-none absolute inset-0 rounded-[inherit] ring-1 ring-inset ring-white/20" />
        <Icon size="52%" strokeWidth={2.1} />
      </div>
    </div>
  );
}
