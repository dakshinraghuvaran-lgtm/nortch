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

/** `src` = a real icon (extracted from Windows or the user's file); otherwise a symbol tile. */
export default function DockIcon({ src, symbol }) {
  if (!src && symbol === "windows") return <StartGlyph />;
  if (src) {
    return (
      <img
        src={src}
        alt=""
        draggable={false}
        className="h-full w-full object-contain drop-shadow-[0_3px_5px_rgb(0_0_0/0.28)]"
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
