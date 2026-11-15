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

/** `src` = a real icon (extracted from Windows or the user's file); otherwise a symbol tile. */
export default function DockIcon({ src, symbol, small = false }) {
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
