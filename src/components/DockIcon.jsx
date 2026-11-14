import {
  AppWindow,
  Asterisk,
  AtSign,
  Flame,
  Presentation,
  Calculator,
  Camera,
  CodeXml,
  Download,
  Folder,
  Gamepad2,
  Globe,
  Image,
  Mail,
  MessageCircle,
  Music2,
  NotebookPen,
  Settings,
  Terminal,
  Trash2,
} from "lucide-react";
import { Flute, Lotus, Peacock } from "./DivineGlyphs";
import { assetUrl } from "../lib/tauri";

// Built-in icon keys usable in config.json → dock.apps[].icon
export const ICONS = {
  folder: { Icon: Folder, hue: 268 },
  globe: { Icon: Globe, hue: 222 },
  flame: { Icon: Flame, hue: 335 },
  terminal: { Icon: Terminal, hue: 250 },
  code: { Icon: CodeXml, hue: 212 },
  music: { Icon: Music2, hue: 300 },
  notes: { Icon: NotebookPen, hue: 340 },
  calc: { Icon: Calculator, hue: 258 },
  image: { Icon: Image, hue: 320 },
  settings: { Icon: Settings, hue: 240 },
  download: { Icon: Download, hue: 200 },
  trash: { Icon: Trash2, hue: 280 },
  mail: { Icon: Mail, hue: 230 },
  chat: { Icon: MessageCircle, hue: 150 },
  camera: { Icon: Camera, hue: 330 },
  at: { Icon: AtSign, hue: 245 },
  spark: { Icon: Asterisk, hue: 20 },
  slides: { Icon: Presentation, hue: 350 },
  game: { Icon: Gamepad2, hue: 260 },
  app: { Icon: AppWindow, hue: 270 },
  flute: { Icon: Flute, hue: 45 },
  lotus: { Icon: Lotus, hue: 315 },
  peacock: { Icon: Peacock, hue: 190 },
};

const isFileIcon = (icon) => typeof icon === "string" && /[\\/.]/.test(icon);

/** A glass tile with a gold line icon, or a custom image (config: icon = "C:\\path\\to\\icon.png"). */
export default function DockIcon({ app, index }) {
  if (isFileIcon(app.icon)) {
    const src = assetUrl(`/icon/${index}`);
    if (src) {
      return (
        <img
          src={src}
          alt=""
          draggable={false}
          className="h-full w-full object-contain drop-shadow-[0_6px_10px_rgb(20_0_40/0.55)]"
        />
      );
    }
  }
  const { Icon, hue: defHue } = ICONS[app.icon] ?? ICONS.app;
  const hue = app.hue ?? defHue;
  return (
    <div
      className="relative h-full w-full overflow-hidden rounded-[27%] shadow-[0_8px_16px_-6px_rgb(15_0_35/0.8)]"
      style={{
        background: `radial-gradient(120% 100% at 30% 0%, hsl(${hue} 70% 48%) 0%, hsl(${hue + 18} 72% 24%) 55%, hsl(${hue + 30} 80% 12%) 100%)`,
      }}
    >
      {/* glossy top light */}
      <div className="absolute inset-x-[8%] top-[4%] h-[46%] rounded-[40%] bg-gradient-to-b from-white/30 to-white/0" />
      {/* gold hairline */}
      <div className="gold-ring" />
      <div className="absolute inset-0 grid place-items-center text-gold-200 drop-shadow-[0_0_6px_rgb(243_205_109/0.55)]">
        <Icon size="50%" strokeWidth={1.7} />
      </div>
    </div>
  );
}
