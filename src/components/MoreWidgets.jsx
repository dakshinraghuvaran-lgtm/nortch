import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { AnimatePresence, motion, useAnimate } from "framer-motion";
import {
  Activity,
  BatteryCharging,
  Bluetooth,
  Calculator,
  Check,
  ClipboardList,
  Download,
  FileText,
  Film,
  Folder,
  Globe,
  HardDrive,
  Images,
  LayoutGrid,
  ListTodo,
  Lock,
  Monitor,
  NotebookPen,
  Palette,
  Pencil,
  Plus,
  RefreshCw,
  RotateCcw,
  Scissors,
  Search,
  Settings,
  SlidersHorizontal,
  Smile,
  Terminal,
  Trash2,
  Type,
  Upload,
  Volume1,
  Volume2,
  VolumeX,
  Wifi,
  X,
} from "lucide-react";
import DockIcon from "./DockIcon";
import { assetUrl, invoke, isTauri } from "../lib/tauri";
import { useClock } from "../hooks/useClock";
import { useWidgetCtx } from "../lib/widgetLayer";
import { widgetMedia } from "../lib/widgetMedia";
import { Label, MenuRow, Popover, Segmented, Switch, useWidgetMenu } from "./WidgetMenu";

/*
 * More desktop widgets:
 *   App Launcher / Quick Screens  big tiles for apps, websites and Windows screens
 *   To-Do                         a checklist that saves itself
 *   Flip Clock                    split-flap digits that flip over
 *   Animated Clock                the time over a moving scene, or your own video
 *   Volume                        drag the level up and down
 * Each has a ••• menu (on hover) to change it right on the desktop.
 */

const isFile = (icon) => typeof icon === "string" && /[\\/]|\.(png|svg|ico|jpe?g|webp)$/i.test(icon);
/** Stable pseudo-random 0..1 for scene particles. */
const rnd = (i, k = 1) => {
  const x = Math.sin(i * 127.1 + k * 311.7) * 43758.5453;
  return x - Math.floor(x);
};
const SIZE3 = [
  ["small", "Small"],
  ["medium", "Medium"],
  ["large", "Large"],
];
const pickSize = (v, def = "medium") => (["small", "medium", "large"].includes(v) ? v : def);

/** Widget menu with the rows every widget has at the bottom. */
function MenuShell({ menu, width = 260, itemId, children }) {
  if (!menu.anchor) return null;
  return (
    <Popover anchor={menu.anchor} width={width} height={Math.min(560, window.innerHeight - 16)} onClose={menu.close}>
      <div className="overflow-y-auto p-1.5 [scrollbar-width:none]">
        {children}
        <div className="mt-1.5 border-t border-white/10 pt-1.5">
          <MenuRow
            Icon={Trash2}
            label="Remove widget"
            danger
            onClick={() => {
              menu.ctx.remove(itemId);
              menu.close();
            }}
          />
        </div>
      </div>
    </Popover>
  );
}

const SegRow = ({ label, value, choices, onChange }) => (
  <>
    <Label>{label}</Label>
    <div className="px-1.5 pb-1">
      <Segmented value={value} choices={choices} onChange={onChange} />
    </div>
  </>
);

/* ================= App Launcher & Quick Screens ================= */

/** Windows screens and tools that open in one click. */
export const SCREENS = [
  { id: "settings", name: "Settings", target: "ms-settings:", Icon: Settings, colors: ["#a1a1aa", "#52525b"] },
  { id: "wifi", name: "Wi-Fi", target: "ms-settings:network-wifi", Icon: Wifi, colors: ["#4facfe", "#0061ff"] },
  { id: "bluetooth", name: "Bluetooth", target: "ms-settings:bluetooth", Icon: Bluetooth, colors: ["#5b8cff", "#2d4bd8"] },
  { id: "display", name: "Display", target: "ms-settings:display", Icon: Monitor, colors: ["#8b7bff", "#5b3df5"] },
  { id: "sound", name: "Sound", target: "ms-settings:sound", Icon: Volume2, colors: ["#ff6b9a", "#e8336d"] },
  { id: "wallpaper", name: "Wallpaper", target: "ms-settings:personalization-background", Icon: Palette, colors: ["#ffb347", "#ff7a00"] },
  { id: "power", name: "Power", target: "ms-settings:powersleep", Icon: BatteryCharging, colors: ["#5ee07a", "#1fa64a"] },
  { id: "update", name: "Windows Update", target: "ms-settings:windowsupdate", Icon: RefreshCw, colors: ["#3ddc97", "#0f9d68"] },
  { id: "installed", name: "Installed apps", target: "ms-settings:appsfeatures", Icon: LayoutGrid, colors: ["#4dd4e8", "#1294b0"] },
  { id: "downloads", name: "Downloads", target: "shell:Downloads", Icon: Download, colors: ["#56b4ff", "#1f7ae0"] },
  { id: "documents", name: "Documents", target: "shell:Personal", Icon: FileText, colors: ["#7ad7ff", "#2a9fd6"] },
  { id: "pictures", name: "Pictures", target: "shell:My Pictures", Icon: Images, colors: ["#ffcf5c", "#f59e0b"] },
  { id: "desktopfolder", name: "Desktop folder", target: "shell:Desktop", Icon: Folder, colors: ["#6ec6ff", "#2f8fe0"] },
  { id: "thispc", name: "This PC", target: "shell:MyComputerFolder", Icon: HardDrive, colors: ["#8fb8d8", "#4a6f8f"] },
  { id: "recycle", name: "Recycle Bin", target: "shell:RecycleBinFolder", Icon: Trash2, colors: ["#b8c0cc", "#6b7584"] },
  { id: "taskmgr", name: "Task Manager", target: "taskmgr.exe", Icon: Activity, colors: ["#4ade80", "#15803d"] },
  { id: "calculator", name: "Calculator", target: "calculator:", Icon: Calculator, colors: ["#ffa94d", "#f76707"] },
  { id: "notepad", name: "Notepad", target: "notepad.exe", Icon: NotebookPen, colors: ["#ffe066", "#e0a800"] },
  { id: "terminal", name: "Terminal", target: "wt.exe", fallback: "cmd.exe", Icon: Terminal, colors: ["#4b5563", "#111827"] },
  { id: "control", name: "Control Panel", target: "control.exe", Icon: SlidersHorizontal, colors: ["#7dd3fc", "#0369a1"] },
  { id: "screenshot", name: "Screenshot", action: "screenshot", Icon: Scissors, colors: ["#ff8fab", "#d6336c"] },
  { id: "clipboard", name: "Clipboard", action: "clipboard", Icon: ClipboardList, colors: ["#c4b5fd", "#7c3aed"] },
  { id: "emoji", name: "Emoji", action: "emoji", Icon: Smile, colors: ["#ffd43b", "#f59f00"] },
  { id: "lock", name: "Lock PC", action: "lock", Icon: Lock, colors: ["#94a3b8", "#334155"] },
];
const SCREEN_BY_ID = Object.fromEntries(SCREENS.map((s) => [s.id, s]));
const DEFAULT_SCREENS = ["settings", "wifi", "bluetooth", "downloads", "thispc", "taskmgr", "calculator", "screenshot"];

const DEMO_APPS = ["Calculator", "Camera", "Discord", "Google Chrome", "Microsoft Edge", "Notepad", "Paint", "Photos", "Spotify", "Telegram Desktop", "Visual Studio Code", "WhatsApp", "Word", "Zoom"].map(
  (name) => ({ name, target: `shell:AppsFolder\\${name}`, process: null })
);

const entryKey = (e) => (e.kind === "screen" ? `s:${e.id}` : e.kind === "dock" ? `d:${e.id}` : `${e.kind === "web" ? "w" : "a"}:${e.target}`);

/** The Dock's apps (not folders, dividers or system buttons), as launcher tiles. */
const dockEntries = (config) =>
  (config.dock?.apps ?? [])
    .filter((a) => a.kind !== "separator" && a.kind !== "folder" && !/^nortch:/i.test(a.target ?? ""))
    .slice(0, 9)
    .map((a) => ({ kind: "dock", id: a.id }));
const screenEntries = () => DEFAULT_SCREENS.map((id) => ({ kind: "screen", id }));

function resolveTile(e, dockById) {
  if (!e) return null;
  const key = entryKey(e);
  if (e.kind === "screen") {
    const s = SCREEN_BY_ID[e.id];
    return s ? { ...s, key, kind: "screen" } : null;
  }
  if (e.kind === "dock") {
    const a = dockById.get(e.id);
    return a && a.kind !== "folder" && a.kind !== "separator" ? { key, kind: "dock", app: a, name: a.name } : null;
  }
  if (e.kind === "app" || e.kind === "web") return { key, kind: e.kind, name: e.name, target: e.target, process: e.process ?? null };
  return null;
}

function launchTile(t) {
  if (t.kind === "screen" && t.action) return invoke("quick_action", { name: t.action });
  const a = t.kind === "dock" ? t.app : t;
  return invoke("launch_app", { target: a.target ?? "", args: a.args ?? null, fallback: a.fallback ?? null, process: a.process ?? null });
}

function useDockIcons(config) {
  const [ids, setIds] = useState(() => new Set());
  const [ver, setVer] = useState(0);
  useEffect(() => {
    if (!isTauri) return;
    invoke("dock_icons", {}, []).then((l) => {
      setIds(new Set(l ?? []));
      setVer(Date.now());
    });
  }, [config.dock?.apps]);
  return useCallback(
    (a) => (isTauri && (isFile(a.icon) || ids.has(a.id)) ? assetUrl(`/icon/${encodeURIComponent(a.id)}?v=${ver}`) : null),
    [ids, ver]
  );
}

function Glyph({ Icon, colors, letter, px = 56 }) {
  return (
    <div className="grid h-full w-full place-items-center">
      <div
        className="relative grid h-[84%] w-[84%] place-items-center overflow-hidden rounded-[23%] text-white shadow-[0_4px_10px_-2px_rgb(0_0_0/0.35)]"
        style={{ background: `linear-gradient(160deg, ${colors[0]}, ${colors[1]})` }}
      >
        <div className="pointer-events-none absolute inset-x-0 top-0 h-1/2 bg-gradient-to-b from-white/30 to-transparent" />
        <div className="pointer-events-none absolute inset-0 rounded-[inherit] ring-1 ring-inset ring-white/25" />
        {Icon ? (
          <Icon size="50%" strokeWidth={2.1} className="relative drop-shadow-[0_1px_1px_rgb(0_0_0/0.2)]" />
        ) : (
          <span className="relative font-bold" style={{ fontSize: px * 0.42 }}>
            {letter}
          </span>
        )}
      </div>
    </div>
  );
}

const WEB_COLORS = [
  ["#ff6b6b", "#c92a2a"],
  ["#4dabf7", "#1864ab"],
  ["#51cf66", "#2b8a3e"],
  ["#b197fc", "#6741d9"],
  ["#ffa94d", "#d9480f"],
  ["#22b8cf", "#0b7285"],
];
const hostOf = (url) => {
  try {
    return new URL(url).hostname.replace(/^www\./, "");
  } catch {
    return url;
  }
};

function TileIcon({ t, iconFor, tile, px }) {
  if (t.kind === "screen") return <Glyph Icon={t.Icon} colors={t.colors} px={px} />;
  if (t.kind === "dock") {
    const a = t.app;
    return <DockIcon src={iconFor(a)} tile={tile} symbol={a.symbol ?? (isFile(a.icon) || a.icon === "auto" ? "app" : a.icon)} />;
  }
  if (t.kind === "app") {
    const m = /^shell:AppsFolder\\(.+)$/i.exec(t.target ?? "");
    const src = isTauri ? (m ? assetUrl(`/appicon/${encodeURIComponent(m[1])}`) : assetUrl(`/fileicon/${encodeURIComponent(t.target)}?s=128`)) : null;
    return <DockIcon src={src} tile={tile} symbol="app" />;
  }
  const host = hostOf(t.target);
  const sum = [...host].reduce((n, c) => n + c.charCodeAt(0), 0);
  return <Glyph letter={(t.name || host).trim().charAt(0).toUpperCase()} colors={WEB_COLORS[sum % WEB_COLORS.length]} px={px} />;
}

/** Columns × rows for each size, with big tiles or more of them. */
const GRID = {
  small: { big: [2, 2], more: [3, 3] },
  medium: { big: [4, 2], more: [5, 2] },
  large: { big: [3, 3], more: [4, 4] },
};
const BOX = { small: [170, 170], medium: [356, 170], large: [356, 356] };
const LOOKS = {
  glass: "",
  dark: "bg-[#161618] text-white",
  colour: "text-white",
};

function Tile({ t, px, names, editing, jiggle, iconFor, tile, onRemove, onAdd }) {
  const [scope, animate] = useAnimate();
  const [rings, setRings] = useState([]);
  const open = () => {
    if (editing) return;
    animate(scope.current, { scale: [1, 0.8, 1.12, 1] }, { duration: 0.55, ease: "easeOut" });
    const id = Date.now();
    setRings((r) => [...r, id]);
    setTimeout(() => setRings((r) => r.filter((x) => x !== id)), 700);
    launchTile(t);
  };
  if (t.add)
    return (
      <motion.button
        layout
        onClick={onAdd}
        initial={{ opacity: 0, scale: 0.6 }}
        animate={{ opacity: 1, scale: 1 }}
        className="flex flex-col items-center justify-center gap-1"
        title="Add an app, screen or website"
      >
        <span
          className="grid place-items-center rounded-[23%] border-2 border-dashed border-current opacity-60 transition-opacity hover:opacity-100"
          style={{ width: px * 0.84, height: px * 0.84 }}
        >
          <Plus size={px * 0.36} strokeWidth={2.4} />
        </span>
        {names && <span className="text-[11px] font-medium opacity-70">Add</span>}
      </motion.button>
    );
  return (
    <motion.div
      layout
      className="relative flex min-w-0 flex-col items-center justify-center gap-[3px]"
      initial={{ opacity: 0, scale: 0.6 }}
      animate={editing ? { opacity: 1, scale: 1, rotate: [-2.4, 2.4] } : { opacity: 1, scale: 1, rotate: 0 }}
      exit={{ opacity: 0, scale: 0.4 }}
      transition={
        editing
          ? { rotate: { repeat: Infinity, repeatType: "mirror", duration: 0.12 + jiggle * 0.03, ease: "easeInOut" }, default: { type: "spring", stiffness: 420, damping: 26 } }
          : { type: "spring", stiffness: 420, damping: 26 }
      }
    >
      <motion.button
        ref={scope}
        onClick={open}
        whileHover={editing ? undefined : { y: -3, scale: 1.07 }}
        transition={{ type: "spring", stiffness: 500, damping: 22 }}
        className="relative"
        style={{ width: px, height: px }}
        title={t.name}
      >
        <TileIcon t={t} iconFor={iconFor} tile={tile} px={px} />
        {rings.map((id) => (
          <motion.span
            key={id}
            className="pointer-events-none absolute inset-[8%] rounded-[23%] border-2 border-white/80"
            initial={{ opacity: 0.9, scale: 1 }}
            animate={{ opacity: 0, scale: 1.7 }}
            transition={{ duration: 0.65, ease: "easeOut" }}
          />
        ))}
      </motion.button>
      {names && <span className="w-full truncate px-0.5 text-center text-[11px] font-medium leading-tight drop-shadow-sm">{t.name}</span>}
      {editing && (
        <motion.button
          initial={{ scale: 0 }}
          animate={{ scale: 1 }}
          onClick={onRemove}
          aria-label={`Remove ${t.name}`}
          className="absolute -left-0.5 -top-0.5 z-10 grid h-[20px] w-[20px] place-items-center rounded-full bg-[#3a3a3c] text-white shadow-md ring-1 ring-white/20 hover:bg-[#ff453a]"
        >
          <X size={11} strokeWidth={3} />
        </motion.button>
      )}
    </motion.div>
  );
}

function Launcher({ config, opts, item, defaults }) {
  const menu = useWidgetMenu();
  const ctx = menu.ctx;
  const [editing, setEditing] = useState(false);
  const [adding, setAdding] = useState(null);
  const [page, setPage] = useState(0);
  const [dir, setDir] = useState(1);
  const iconFor = useDockIcons(config);
  const size = pickSize(opts.size);
  const density = opts.tiles === "more" ? "more" : "big";
  const [cols, rows] = GRID[size][density];
  const names = opts.names !== false;
  const look = LOOKS[opts.look] !== undefined ? opts.look : "glass";
  const dockById = useMemo(() => {
    const m = new Map();
    for (const a of config.dock?.apps ?? []) {
      m.set(a.id, a);
      for (const c of a.apps ?? []) m.set(c.id, c);
    }
    return m;
  }, [config.dock?.apps]);
  const entries = Array.isArray(opts.apps) ? opts.apps : defaults(config);
  const tiles = entries.map((e) => resolveTile(e, dockById)).filter(Boolean);
  const shown = editing ? [...tiles, { key: "__add", add: true }] : tiles;
  const per = cols * rows;
  const pages = Math.max(1, Math.ceil(shown.length / per));
  const pg = Math.min(page, pages - 1);
  const [W, H] = BOX[size];
  const pad = 12;
  const gap = 8;
  const cellW = (W - pad * 2 - gap * (cols - 1)) / cols;
  const cellH = (H - pad * 2 - (pages > 1 ? 6 : 0) - gap * (rows - 1)) / rows;
  const showNames = names && cellH - 16 > 34;
  const px = Math.floor(Math.min(cellW, cellH - (showNames ? 16 : 0)) * 0.98);

  const save = (list) => ctx.update(item.id, { apps: list });
  const toggleEntry = (e) => {
    const k = entryKey(e);
    save(entries.some((x) => entryKey(x) === k) ? entries.filter((x) => entryKey(x) !== k) : [...entries, e]);
  };
  const go = (d) => {
    setDir(d);
    setPage((p) => Math.max(0, Math.min(pages - 1, Math.min(p, pages - 1) + d)));
  };
  const wheel = useRef(0);

  return (
    <div
      className={`group relative h-full overflow-hidden ${LOOKS[look]}`}
      style={look === "colour" ? { background: "linear-gradient(140deg,#5b5bf7 0%,#a855f7 45%,#ec4899 100%)" } : undefined}
      onWheel={(e) => {
        if (pages < 2 || Date.now() - wheel.current < 350) return;
        wheel.current = Date.now();
        go(e.deltaY > 0 ? 1 : -1);
      }}
    >
      <AnimatePresence initial={false} custom={dir} mode="popLayout">
        <motion.div
          key={pg}
          custom={dir}
          className="absolute inset-0 grid"
          style={{ padding: pad, paddingBottom: pad + (pages > 1 ? 6 : 0), gap, gridTemplateColumns: `repeat(${cols}, 1fr)`, gridTemplateRows: `repeat(${rows}, 1fr)` }}
          initial={{ x: dir * 60, opacity: 0 }}
          animate={{ x: 0, opacity: 1 }}
          exit={{ x: -dir * 60, opacity: 0 }}
          transition={{ type: "spring", stiffness: 380, damping: 34 }}
        >
          <AnimatePresence>
            {shown.slice(pg * per, pg * per + per).map((t, i) => (
              <Tile
                key={t.key}
                t={t}
                px={px}
                names={showNames}
                editing={editing}
                jiggle={i % 3}
                iconFor={iconFor}
                tile={config.dock?.iconStyle !== "original"}
                onRemove={() => save(entries.filter((e) => entryKey(e) !== t.key))}
                onAdd={(e) => setAdding(e.currentTarget.getBoundingClientRect())}
              />
            ))}
          </AnimatePresence>
        </motion.div>
      </AnimatePresence>

      {pages > 1 && (
        <div className="absolute inset-x-0 bottom-[5px] flex justify-center gap-1.5">
          {Array.from({ length: pages }, (_, i) => (
            <button
              key={i}
              onClick={() => go(i - pg)}
              aria-label={`Page ${i + 1}`}
              className={`h-[5px] rounded-full bg-current transition-all duration-300 ${i === pg ? "w-3.5 opacity-90" : "w-[5px] opacity-35"}`}
            />
          ))}
        </div>
      )}
      {tiles.length === 0 && !editing && (
        <button
          onClick={() => setEditing(true)}
          className="absolute inset-0 flex flex-col items-center justify-center gap-1.5 text-[12.5px] font-medium opacity-70 hover:opacity-100"
        >
          <Plus size={22} /> Add apps and screens
        </button>
      )}

      {editing ? (
        <button
          onClick={() => setEditing(false)}
          className="absolute right-2 top-2 z-20 rounded-full bg-[var(--accent-dark,#0a84ff)] px-2.5 py-[3px] text-[11.5px] font-semibold text-white shadow-md"
        >
          Done
        </button>
      ) : (
        <div className="absolute right-2 top-2 z-20 opacity-0 transition-opacity group-hover:opacity-100">{menu.button("", "Launcher options")}</div>
      )}

      <MenuShell menu={menu} itemId={item.id}>
        <MenuRow
          Icon={Pencil}
          label="Edit tiles"
          hint="Remove tiles, add new ones"
          onClick={() => {
            setEditing(true);
            menu.close();
          }}
        />
        <MenuRow
          Icon={Plus}
          label="Add app, screen or website…"
          onClick={() => {
            setAdding(menu.anchor);
            menu.close();
          }}
        />
        <SegRow label="Size" value={size} choices={SIZE3} onChange={(v) => ctx.update(item.id, { size: v })} />
        <SegRow
          label="Tiles"
          value={density}
          choices={[
            ["big", "Big"],
            ["more", "More"],
          ]}
          onChange={(v) => ctx.update(item.id, { tiles: v })}
        />
        <SegRow
          label="Look"
          value={look}
          choices={[
            ["glass", "Glass"],
            ["dark", "Dark"],
            ["colour", "Colour"],
          ]}
          onChange={(v) => ctx.update(item.id, { look: v })}
        />
        <div className="mt-1.5 border-t border-white/10 pt-1.5">
          <MenuRow Icon={Type} label="Names under tiles" right={<Switch on={names} />} onClick={() => ctx.update(item.id, { names: !names })} />
          {Array.isArray(opts.apps) && (
            <MenuRow
              Icon={RotateCcw}
              label="Reset tiles"
              onClick={() => {
                ctx.update(item.id, { apps: null });
                menu.close();
              }}
            />
          )}
        </div>
      </MenuShell>
      {adding && (
        <Popover anchor={adding} width={320} height={Math.min(470, window.innerHeight - 16)} onClose={() => setAdding(null)}>
          <AddTiles entries={entries} onToggle={toggleEntry} onClose={() => setAdding(null)} />
        </Popover>
      )}
    </div>
  );
}

function AddTiles({ entries, onToggle, onClose }) {
  const [tab, setTab] = useState("apps");
  const [q, setQ] = useState("");
  const [list, setList] = useState(null);
  const [site, setSite] = useState({ name: "", url: "" });
  const has = (e) => entries.some((x) => entryKey(x) === entryKey(e));
  useEffect(() => {
    if (tab === "apps" && list === null) invoke("installed_apps", {}, isTauri ? [] : DEMO_APPS).then((l) => setList(l ?? []));
  }, [tab, list]);
  const needle = q.trim().toLowerCase();
  const apps = (list ?? []).filter((a) => !needle || a.name.toLowerCase().includes(needle)).slice(0, 250);
  const screens = SCREENS.filter((s) => !needle || s.name.toLowerCase().includes(needle));
  const addSite = (e) => {
    e.preventDefault();
    let url = site.url.trim();
    if (!url) return;
    if (!/^[a-z][a-z0-9+.-]*:/i.test(url)) url = `https://${url}`;
    onToggle({ kind: "web", name: site.name.trim() || hostOf(url), target: url });
    setSite({ name: "", url: "" });
  };
  const Check2 = ({ on }) =>
    on ? (
      <span className="grid h-5 w-5 place-items-center rounded-full bg-[var(--accent-dark,#0a84ff)]">
        <Check size={12} strokeWidth={3} />
      </span>
    ) : (
      <span className="grid h-5 w-5 place-items-center rounded-full ring-1 ring-white/25">
        <Plus size={12} strokeWidth={2.6} className="text-white/60" />
      </span>
    );
  return (
    <div className="flex min-h-0 flex-1 flex-col">
      <div className="flex items-center gap-2 px-3 pb-2 pt-3">
        <div className="flex-1 text-[14px] font-semibold">Add to launcher</div>
        <button onClick={onClose} className="grid h-6 w-6 place-items-center rounded-full bg-white/10 hover:bg-white/20" aria-label="Close">
          <X size={13} />
        </button>
      </div>
      <div className="px-3">
        <Segmented
          value={tab}
          choices={[
            ["apps", "Apps"],
            ["screens", "Screens"],
            ["web", "Website"],
          ]}
          onChange={setTab}
        />
      </div>
      {tab !== "web" && (
        <label className="mx-3 mt-2 flex h-8 items-center gap-2 rounded-[9px] bg-white/[0.08] px-2.5">
          <Search size={13} className="text-white/45" />
          <input value={q} onChange={(e) => setQ(e.target.value)} placeholder="Search" className="min-w-0 flex-1 bg-transparent text-[12.5px] outline-none placeholder:text-white/35" />
        </label>
      )}
      <div className="mt-1.5 min-h-0 flex-1 overflow-y-auto px-1.5 pb-1.5 [scrollbar-width:thin]">
        {tab === "apps" &&
          (list === null ? (
            <div className="p-6 text-center text-[12px] text-white/50">Loading your apps…</div>
          ) : (
            apps.map((a) => {
              const e = { kind: "app", name: a.name, target: a.target, process: a.process ?? null };
              const m = /^shell:AppsFolder\\(.+)$/i.exec(a.target ?? "");
              return (
                <button key={a.target} onClick={() => onToggle(e)} className="flex w-full items-center gap-2.5 rounded-[10px] px-2 py-[6px] text-left hover:bg-white/10">
                  <span className="grid h-7 w-7 shrink-0 place-items-center overflow-hidden rounded-[7px] bg-white/10">
                    {isTauri && m ? <img src={assetUrl(`/appicon/${encodeURIComponent(m[1])}`)} alt="" loading="lazy" className="h-5 w-5 object-contain" /> : <LayoutGrid size={14} />}
                  </span>
                  <span className="min-w-0 flex-1 truncate text-[13px]">{a.name}</span>
                  <Check2 on={has(e)} />
                </button>
              );
            })
          ))}
        {tab === "screens" &&
          screens.map((s) => {
            const e = { kind: "screen", id: s.id };
            return (
              <button key={s.id} onClick={() => onToggle(e)} className="flex w-full items-center gap-2.5 rounded-[10px] px-2 py-[6px] text-left hover:bg-white/10">
                <span className="grid h-7 w-7 shrink-0 place-items-center rounded-[7px] text-white" style={{ background: `linear-gradient(160deg, ${s.colors[0]}, ${s.colors[1]})` }}>
                  <s.Icon size={15} strokeWidth={2.2} />
                </span>
                <span className="min-w-0 flex-1 truncate text-[13px]">{s.name}</span>
                <Check2 on={has(e)} />
              </button>
            );
          })}
        {tab === "web" && (
          <form onSubmit={addSite} className="space-y-2 p-1.5">
            <input
              value={site.url}
              onChange={(e) => setSite((s) => ({ ...s, url: e.target.value }))}
              placeholder="Address, e.g. youtube.com"
              className="h-8 w-full rounded-[9px] bg-white/[0.08] px-2.5 text-[12.5px] outline-none ring-[var(--accent-dark,#0a84ff)] placeholder:text-white/35 focus:ring-2"
            />
            <input
              value={site.name}
              onChange={(e) => setSite((s) => ({ ...s, name: e.target.value }))}
              placeholder="Name (optional)"
              className="h-8 w-full rounded-[9px] bg-white/[0.08] px-2.5 text-[12.5px] outline-none ring-[var(--accent-dark,#0a84ff)] placeholder:text-white/35 focus:ring-2"
            />
            <button className="flex h-8 w-full items-center justify-center gap-1.5 rounded-[9px] bg-[var(--accent-dark,#0a84ff)] text-[12.5px] font-semibold">
              <Globe size={13} /> Add website
            </button>
            {entries
              .filter((e) => e.kind === "web")
              .map((e) => (
                <div key={e.target} className="flex items-center gap-2 rounded-[10px] px-1 py-1 text-[12.5px]">
                  <Globe size={13} className="text-white/50" />
                  <span className="min-w-0 flex-1 truncate">{e.name}</span>
                  <button type="button" onClick={() => onToggle(e)} className="text-white/50 hover:text-[#ff6b6b]" aria-label={`Remove ${e.name}`}>
                    <X size={13} />
                  </button>
                </div>
              ))}
          </form>
        )}
      </div>
    </div>
  );
}

export const AppLauncherWidget = (props) => <Launcher {...props} defaults={dockEntries} />;
export const ScreensWidget = (props) => <Launcher {...props} defaults={screenEntries} />;
export const launcherGlass = (opts) => (opts.look ?? "glass") === "glass";

/* ================= To-Do ================= */

const TODO_COLORS = {
  blue: ["#0a84ff", "#5ac8fa"],
  orange: ["#ff9f0a", "#ffd60a"],
  green: ["#30d158", "#a3e635"],
  purple: ["#bf5af2", "#5e5ce6"],
  pink: ["#ff375f", "#ff8fab"],
};
const SAMPLE_TODOS = [
  { id: "a", text: "Call Amma", done: true },
  { id: "b", text: "Finish the project", done: false },
  { id: "c", text: "Gym at 6", done: false },
  { id: "d", text: "Buy flowers", done: false },
];

export function TodoWidget({ item, opts }) {
  const menu = useWidgetMenu();
  const ctx = menu.ctx;
  const saved = Array.isArray(opts.todos) ? opts.todos : null;
  const savedKey = JSON.stringify(saved);
  const [todos, setTodos] = useState(() => saved ?? (ctx.preview ? SAMPLE_TODOS : []));
  useEffect(() => {
    if (saved) setTodos(saved);
  }, [savedKey]); // eslint-disable-line react-hooks/exhaustive-deps
  const [text, setText] = useState("");
  const [burst, setBurst] = useState(0);
  const input = useRef(null);
  const color = TODO_COLORS[opts.color] ? opts.color : "blue";
  const [c1, c2] = TODO_COLORS[color];
  const size = pickSize(opts.size);

  const save = (next) => {
    setTodos(next);
    if (!ctx.preview) ctx.update(item.id, { todos: next });
  };
  const toggle = (id) => {
    const next = todos.map((t) => (t.id === id ? { ...t, done: !t.done } : t));
    if (next.length > 0 && next.every((t) => t.done) && !todos.every((t) => t.done)) setBurst((b) => b + 1);
    save(next);
  };
  const add = () => {
    const v = text.trim();
    if (!v) return;
    save([...todos, { id: `${Date.now().toString(36)}${Math.random().toString(36).slice(2, 5)}`, text: v, done: false }]);
    setText("");
  };
  const left = todos.filter((t) => !t.done).length;
  const ordered = [...todos.filter((t) => !t.done), ...todos.filter((t) => t.done)];
  const small = size === "small";

  return (
    <div className="group relative flex h-full flex-col bg-white text-black dark:bg-[#1c1c1e] dark:text-white">
      <div className={`flex items-start justify-between ${small ? "px-3 pt-3" : "px-4 pt-3.5"}`}>
        <div className="flex items-center gap-2">
          <span className="grid h-6 w-6 place-items-center rounded-full text-white" style={{ background: `linear-gradient(140deg, ${c1}, ${c2})` }}>
            <ListTodo size={13} strokeWidth={2.6} />
          </span>
          <span className="text-[13px] font-bold" style={{ color: c1 }}>
            To-Do
          </span>
        </div>
        <div className="relative mr-8 text-right">
          <motion.div key={left} initial={{ y: -8, opacity: 0 }} animate={{ y: 0, opacity: 1 }} className="text-[24px] font-bold leading-none tabular-nums" style={{ color: c1 }}>
            {left}
          </motion.div>
          <AnimatePresence>
            {burst > 0 && (
              <motion.div key={burst} className="pointer-events-none absolute right-2 top-2" initial={{ opacity: 1 }} animate={{ opacity: 0 }} transition={{ delay: 1, duration: 0.4 }}>
                {Array.from({ length: 16 }, (_, i) => {
                  const a = (i / 16) * Math.PI * 2;
                  const r = 34 + rnd(i + burst, 2) * 26;
                  return (
                    <motion.span
                      key={i}
                      className="absolute h-[6px] w-[6px] rounded-full"
                      style={{ background: [c1, c2, "#ff375f", "#ffd60a"][i % 4] }}
                      initial={{ x: 0, y: 0, scale: 0.4 }}
                      animate={{ x: Math.cos(a) * r, y: Math.sin(a) * r + 14, scale: [0.4, 1.3, 0.6] }}
                      transition={{ duration: 0.9, ease: "easeOut" }}
                    />
                  );
                })}
              </motion.div>
            )}
          </AnimatePresence>
        </div>
      </div>
      <div className={`mt-1.5 min-h-0 flex-1 overflow-y-auto [scrollbar-width:none] ${small ? "px-3" : "px-4"}`}>
        {todos.length === 0 && <div className="pt-2 text-[12.5px] opacity-45">Nothing to do. Add a task below.</div>}
        {todos.length > 0 && left === 0 && (
          <motion.div initial={{ opacity: 0, y: 4 }} animate={{ opacity: 1, y: 0 }} className="pb-1 text-[12px] font-semibold" style={{ color: c1 }}>
            All done — nice work!
          </motion.div>
        )}
        <AnimatePresence initial={false}>
          {ordered.map((t) => (
            <motion.div
              layout
              key={t.id}
              initial={{ opacity: 0, x: -10 }}
              animate={{ opacity: 1, x: 0 }}
              exit={{ opacity: 0, x: 24, height: 0 }}
              transition={{ type: "spring", stiffness: 420, damping: 32 }}
              className="group/row flex items-center gap-2.5 py-[4px]"
            >
              <button
                onClick={() => toggle(t.id)}
                aria-label={t.done ? "Mark as not done" : "Mark as done"}
                className="relative grid h-[18px] w-[18px] shrink-0 place-items-center rounded-full border-2 transition-colors"
                style={{ borderColor: t.done ? c1 : "rgb(142 142 147 / 0.55)" }}
              >
                <motion.span className="absolute inset-[-2px] rounded-full" style={{ background: c1 }} initial={false} animate={{ scale: t.done ? 1 : 0 }} transition={{ type: "spring", stiffness: 520, damping: 24 }} />
                <svg viewBox="0 0 24 24" className="relative h-3 w-3">
                  <motion.path
                    d="M5 12.5l4.5 4.5L19 7.5"
                    fill="none"
                    stroke="white"
                    strokeWidth="3.4"
                    strokeLinecap="round"
                    strokeLinejoin="round"
                    initial={false}
                    animate={{ pathLength: t.done ? 1 : 0, opacity: t.done ? 1 : 0 }}
                    transition={{ duration: 0.25, delay: t.done ? 0.08 : 0 }}
                  />
                </svg>
              </button>
              <span className="min-w-0 flex-1">
                <span className={`relative inline-block max-w-full truncate align-middle text-[13px] transition-opacity duration-300 ${t.done ? "opacity-40" : ""}`}>
                  {t.text}
                  <motion.span
                    className="absolute left-0 top-1/2 h-[1.5px] w-full origin-left bg-current"
                    initial={false}
                    animate={{ scaleX: t.done ? 1 : 0 }}
                    transition={{ duration: 0.3, ease: "easeOut" }}
                  />
                </span>
              </span>
              {!ctx.preview && (
                <button
                  onClick={() => save(todos.filter((x) => x.id !== t.id))}
                  aria-label="Delete task"
                  className="grid h-5 w-5 shrink-0 place-items-center rounded-full opacity-0 transition hover:bg-black/10 group-hover/row:opacity-60 dark:hover:bg-white/10"
                >
                  <X size={12} strokeWidth={2.6} />
                </button>
              )}
            </motion.div>
          ))}
        </AnimatePresence>
      </div>
      <form
        onSubmit={(e) => {
          e.preventDefault();
          add();
        }}
        className={`flex items-center gap-2 border-t border-black/[0.06] py-2 dark:border-white/[0.08] ${small ? "px-3" : "px-4"}`}
      >
        <span className="grid h-[18px] w-[18px] shrink-0 place-items-center rounded-full text-white" style={{ background: c1 }}>
          <Plus size={12} strokeWidth={3} />
        </span>
        <input
          ref={input}
          value={text}
          onChange={(e) => setText(e.target.value)}
          onKeyDown={(e) => e.key === "Escape" && e.currentTarget.blur()}
          placeholder="Add a task"
          disabled={ctx.preview}
          className="min-w-0 flex-1 bg-transparent text-[13px] outline-none placeholder:text-black/35 dark:placeholder:text-white/35"
        />
      </form>
      <div className="absolute right-2.5 top-2.5 z-20 opacity-0 transition-opacity group-hover:opacity-100">{menu.button("", "To-Do options")}</div>
      <MenuShell menu={menu} itemId={item.id}>
        <Label>Colour</Label>
        <div className="flex gap-2 px-2 pb-1.5">
          {Object.entries(TODO_COLORS).map(([k, [a, b]]) => (
            <button
              key={k}
              onClick={() => ctx.update(item.id, { color: k })}
              aria-label={k}
              className={`h-7 w-7 rounded-full transition ${color === k ? "ring-2 ring-white ring-offset-2 ring-offset-[#1d1d20]" : "opacity-80 hover:opacity-100"}`}
              style={{ background: `linear-gradient(140deg, ${a}, ${b})` }}
            />
          ))}
        </div>
        <SegRow label="Size" value={size} choices={SIZE3} onChange={(v) => ctx.update(item.id, { size: v })} />
        <div className="mt-1.5 border-t border-white/10 pt-1.5">
          <MenuRow
            Icon={Check}
            label="Clear completed"
            hint={`${todos.length - left} done`}
            onClick={() => {
              save(todos.filter((t) => !t.done));
              menu.close();
            }}
          />
        </div>
      </MenuShell>
    </div>
  );
}

/* ================= Flip Clock ================= */

const FLIP_THEMES = {
  dark: { bg: "#0b0b0d", card: "linear-gradient(180deg,#2a2a2e,#1a1a1d)", ink: "#f5f5f7", sub: "rgb(255 255 255 / 0.55)" },
  light: { bg: "#e7e7ec", card: "linear-gradient(180deg,#ffffff,#f1f1f4)", ink: "#1c1c1e", sub: "rgb(0 0 0 / 0.5)" },
  colour: { bg: "linear-gradient(135deg,#ff6a88 0%,#ff99ac 35%,#7f53ac 100%)", card: "linear-gradient(180deg,rgb(20 10 40 / 0.55),rgb(20 10 40 / 0.72))", ink: "#ffffff", sub: "rgb(255 255 255 / 0.8)" },
};

function FlipHalf({ v, part, w, h, theme, shade }) {
  return (
    <div
      className={`absolute left-0 overflow-hidden ${part === "top" ? "top-0" : "bottom-0"}`}
      style={{
        width: w,
        height: h / 2,
        background: theme.card,
        backgroundSize: `100% ${h}px`,
        backgroundPosition: part === "top" ? "top" : "bottom",
        borderRadius: part === "top" ? `${w * 0.14}px ${w * 0.14}px 0 0` : `0 0 ${w * 0.14}px ${w * 0.14}px`,
      }}
    >
      <div
        className="absolute left-0 w-full text-center font-semibold tabular-nums"
        style={{ height: h, lineHeight: `${h}px`, fontSize: h * 0.74, top: part === "top" ? 0 : -h / 2, color: theme.ink, letterSpacing: "-0.02em" }}
      >
        {v}
      </div>
      {shade}
    </div>
  );
}

function FlipCard({ value, w, h, theme }) {
  const [st, setSt] = useState({ cur: value, prev: value, n: 0 });
  if (value !== st.cur) setSt({ cur: value, prev: st.cur, n: st.n + 1 });
  const { cur, prev, n } = st;
  const T = 0.3;
  return (
    <div className="relative shrink-0 shadow-[0_6px_14px_-4px_rgb(0_0_0/0.45)]" style={{ width: w, height: h, perspective: h * 3.5, borderRadius: w * 0.14 }}>
      <FlipHalf v={cur} part="top" w={w} h={h} theme={theme} />
      <FlipHalf v={n ? prev : cur} part="bottom" w={w} h={h} theme={theme} />
      {n > 0 && (
        <div key={n}>
          <motion.div
            className="absolute left-0 top-0"
            style={{ width: w, height: h / 2, transformOrigin: "50% 100%", backfaceVisibility: "hidden" }}
            initial={{ rotateX: 0 }}
            animate={{ rotateX: -90 }}
            transition={{ duration: T, ease: "easeIn" }}
          >
            <FlipHalf
              v={prev}
              part="top"
              w={w}
              h={h}
              theme={theme}
              shade={<motion.div className="absolute inset-0 bg-black" initial={{ opacity: 0 }} animate={{ opacity: 0.45 }} transition={{ duration: T, ease: "easeIn" }} />}
            />
          </motion.div>
          <motion.div
            className="absolute left-0"
            style={{ top: h / 2, width: w, height: h / 2, transformOrigin: "50% 0%", backfaceVisibility: "hidden" }}
            initial={{ rotateX: 90 }}
            animate={{ rotateX: 0 }}
            transition={{ duration: T * 1.25, delay: T, type: "spring", stiffness: 300, damping: 15 }}
          >
            <FlipHalf
              v={cur}
              part="bottom"
              w={w}
              h={h}
              theme={theme}
              shade={<motion.div className="absolute inset-0 bg-black" initial={{ opacity: 0.4 }} animate={{ opacity: 0 }} transition={{ duration: T, delay: T }} />}
            />
          </motion.div>
        </div>
      )}
      <div className="pointer-events-none absolute inset-x-0 top-1/2 h-[1.5px] -translate-y-1/2 bg-black/45" />
      <div className="pointer-events-none absolute inset-0 rounded-[inherit] ring-1 ring-inset ring-white/[0.06]" />
    </div>
  );
}

function FlipPair({ s, w, h, theme }) {
  return (
    <div className="flex" style={{ gap: Math.max(3, w * 0.07) }}>
      <FlipCard value={s[0]} w={w} h={h} theme={theme} />
      <FlipCard value={s[1]} w={w} h={h} theme={theme} />
    </div>
  );
}

const Colon = ({ h, color }) => (
  <div className="flex flex-col justify-center" style={{ height: h, gap: h * 0.2, padding: `0 ${Math.max(3, h * 0.05)}px` }}>
    {[0, 1].map((i) => (
      <motion.span
        key={i}
        className="block rounded-full"
        style={{ width: h * 0.075, height: h * 0.075, background: color }}
        animate={{ opacity: [1, 0.35, 1] }}
        transition={{ duration: 2, repeat: Infinity, ease: "easeInOut" }}
      />
    ))}
  </div>
);

export function FlipClockWidget({ opts, config }) {
  const now = useClock();
  const size = pickSize(opts.size);
  const theme = FLIP_THEMES[opts.theme] ?? FLIP_THEMES.dark;
  const h24 = !!config?.island?.use24h;
  const hr = h24 ? now.getHours() : now.getHours() % 12 || 12;
  const hh = String(hr).padStart(2, "0");
  const mm = String(now.getMinutes()).padStart(2, "0");
  const ss = String(now.getSeconds()).padStart(2, "0");
  const ampm = h24 ? "" : now.getHours() < 12 ? "AM" : "PM";
  const secs = opts.seconds === true;
  const date = now.toLocaleDateString(undefined, { weekday: "long", day: "numeric", month: "long" });

  let body;
  if (size === "small") {
    body = (
      <div className="flex flex-col items-center gap-[7px]">
        <FlipPair s={hh} w={56} h={60} theme={theme} />
        <FlipPair s={mm} w={56} h={60} theme={theme} />
      </div>
    );
  } else if (size === "large") {
    body = (
      <div className="flex flex-col items-center gap-4">
        <div className="text-[15px] font-semibold" style={{ color: theme.sub }}>
          {date}
        </div>
        <div className="flex items-center">
          <FlipPair s={hh} w={68} h={104} theme={theme} />
          <Colon h={104} color={theme.ink} />
          <FlipPair s={mm} w={68} h={104} theme={theme} />
        </div>
        <div className="flex items-center gap-3">
          <FlipPair s={ss} w={40} h={56} theme={theme} />
          {ampm && (
            <span className="text-[18px] font-bold" style={{ color: theme.sub }}>
              {ampm}
            </span>
          )}
        </div>
      </div>
    );
  } else {
    const [w, h] = secs ? [44, 70] : [66, 98];
    body = (
      <div className="flex flex-col items-center gap-2">
        <div className="flex items-center">
          <FlipPair s={hh} w={w} h={h} theme={theme} />
          <Colon h={h} color={theme.ink} />
          <FlipPair s={mm} w={w} h={h} theme={theme} />
          {secs && (
            <>
              <Colon h={h} color={theme.ink} />
              <FlipPair s={ss} w={w} h={h} theme={theme} />
            </>
          )}
        </div>
        <div className="text-[11.5px] font-semibold uppercase tracking-[0.12em]" style={{ color: theme.sub }}>
          {ampm ? `${ampm} · ` : ""}
          {date}
        </div>
      </div>
    );
  }
  return (
    <div className="grid h-full place-items-center" style={{ background: theme.bg }}>
      {body}
    </div>
  );
}

/* ================= Animated Clock ================= */

export const SCENES = [
  ["aurora", "Aurora"],
  ["waves", "Ocean waves"],
  ["stars", "Starry night"],
  ["rain", "Rain"],
  ["sunset", "Sunset"],
  ["bokeh", "City lights"],
  ["mine", "Your video or photo"],
];

function Stars({ n = 70, dim = false }) {
  return Array.from({ length: n }, (_, i) => {
    const s = 1 + rnd(i, 3) * 1.8;
    return (
      <span
        key={i}
        className="absolute rounded-full bg-white"
        style={{
          left: `${rnd(i, 1) * 100}%`,
          top: `${rnd(i, 2) * 100}%`,
          width: s,
          height: s,
          opacity: dim ? 0.55 : 0.95,
          animation: `lc-twinkle ${2 + rnd(i, 4) * 4}s ease-in-out ${-rnd(i, 5) * 6}s infinite`,
        }}
      />
    );
  });
}

function Aurora() {
  return (
    <div className="absolute inset-0 overflow-hidden" style={{ background: "radial-gradient(120% 90% at 50% 115%, #0c4a52 0%, #071428 55%, #030712 100%)" }}>
      <Stars n={30} dim />
      {[
        ["#22d3a6", "-10%", "5%", 17],
        ["#7c3aed", "35%", "-15%", 23],
        ["#38bdf8", "50%", "30%", 29],
        ["#f472b6", "5%", "40%", 35],
      ].map(([c, x, y, d], i) => (
        <div
          key={i}
          className="absolute h-[85%] w-[75%] rounded-full mix-blend-screen"
          style={{ left: x, top: y, opacity: 0.55, background: `radial-gradient(closest-side, ${c}, transparent)`, animation: `lc-blob ${d}s ease-in-out ${-i * 5}s infinite` }}
        />
      ))}
      {[0, 1].map((i) => (
        <div
          key={`r${i}`}
          className="absolute -top-[10%] h-[80%] w-[40%] mix-blend-screen"
          style={{
            left: `${18 + i * 34}%`,
            opacity: 0.5,
            filter: "blur(12px)",
            background: `linear-gradient(180deg, transparent, ${i ? "#a78bfa" : "#34d399"} 45%, transparent)`,
            animation: `lc-curtain ${11 + i * 5}s ease-in-out ${-i * 3}s infinite`,
          }}
        />
      ))}
    </div>
  );
}

const WAVE = "M0 30 Q 25 12 50 30 T 100 30 T 150 30 T 200 30 V 80 H 0 Z";
function Waves() {
  return (
    <div className="absolute inset-0 overflow-hidden" style={{ background: "linear-gradient(180deg,#0f2027 0%,#203a43 40%,#2c5364 70%,#3d7ea6 100%)" }}>
      <div className="absolute right-[14%] top-[12%] h-[26%] rounded-full" style={{ aspectRatio: "1", background: "radial-gradient(circle,#fff8e1 0 45%,rgb(255 248 225 / 0.25) 46%,transparent 70%)" }} />
      <Stars n={18} dim />
      {[
        [17, "52%", "rgb(173 216 255 / 0.18)"],
        [12, "60%", "rgb(120 190 240 / 0.32)"],
        [9, "68%", "rgb(40 110 170 / 0.7)"],
        [6.5, "77%", "rgb(10 50 90 / 0.95)"],
      ].map(([d, top, fill], i) => (
        <svg key={i} viewBox="0 0 200 80" preserveAspectRatio="none" className="absolute left-0 h-[60%] w-[200%]" style={{ top, animation: `lc-wave ${d}s linear infinite`, animationDirection: i % 2 ? "reverse" : "normal" }}>
          <path d={WAVE} fill={fill} />
        </svg>
      ))}
    </div>
  );
}

function Night() {
  return (
    <div className="absolute inset-0 overflow-hidden" style={{ background: "linear-gradient(180deg,#05081a 0%,#111a3d 55%,#2d2459 100%)" }}>
      <Stars n={85} />
      <div className="absolute right-[12%] top-[12%] h-[20%] rounded-full bg-[#fdf6d8]" style={{ aspectRatio: "1", boxShadow: "0 0 30px 8px rgb(253 246 216 / 0.3)" }} />
      {[
        ["12%", "78%", 7, 0],
        ["4%", "55%", 11, 4],
      ].map(([top, left, d, delay], i) => (
        <span
          key={i}
          className="absolute h-[1.5px] w-[90px] origin-left rounded-full"
          style={{ top, left, background: "linear-gradient(90deg,#fff,transparent)", animation: `lc-shoot ${d}s linear ${delay}s infinite` }}
        />
      ))}
      <svg viewBox="0 0 200 40" preserveAspectRatio="none" className="absolute bottom-0 left-0 h-[22%] w-full">
        <path d="M0 40 V 26 Q 30 10 60 24 T 120 20 T 170 14 T 200 22 V 40 Z" fill="#0b0920" />
      </svg>
    </div>
  );
}

function Rain() {
  return (
    <div className="absolute inset-0 overflow-hidden" style={{ background: "linear-gradient(180deg,#1f2a37 0%,#334155 60%,#475569 100%)" }}>
      {[
        ["15%", "#fbbf24"],
        ["42%", "#f87171"],
        ["70%", "#60a5fa"],
        ["88%", "#fde68a"],
      ].map(([left, c], i) => (
        <div key={`g${i}`} className="absolute bottom-[-12%] h-[45%] w-[30%] rounded-full" style={{ left, opacity: 0.35, background: `radial-gradient(closest-side, ${c}, transparent)` }} />
      ))}
      <div className="absolute inset-[-20%]" style={{ transform: "rotate(12deg)" }}>
        {Array.from({ length: 55 }, (_, i) => (
          <span
            key={i}
            className="absolute top-0 w-[1.5px] rounded-full"
            style={{
              left: `${rnd(i, 1) * 100}%`,
              height: 14 + rnd(i, 2) * 14,
              background: "linear-gradient(transparent, rgb(255 255 255 / 0.6))",
              animation: `lc-rain ${0.55 + rnd(i, 3) * 0.45}s linear ${-rnd(i, 4) * 2}s infinite`,
            }}
          />
        ))}
      </div>
    </div>
  );
}

function Sunset() {
  return (
    <div
      className="absolute inset-0 overflow-hidden"
      style={{ background: "linear-gradient(170deg,#2b1055,#7597de,#ff7e5f,#feb47b,#ff6a88,#2b1055)", backgroundSize: "400% 400%", animation: "lc-pan 26s ease-in-out infinite" }}
    >
      <div
        className="absolute bottom-[12%] left-1/2 h-[46%] -translate-x-1/2 rounded-full"
        style={{ aspectRatio: "1", background: "radial-gradient(circle,#fff6d0 0%,#ffc46b 45%,#ff7a59 66%,transparent 70%)", animation: "lc-sun 12s ease-in-out infinite" }}
      />
      <svg viewBox="0 0 200 40" preserveAspectRatio="none" className="absolute bottom-0 left-0 h-[26%] w-full">
        <path d="M0 40 V 22 L 30 8 L 55 24 L 85 6 L 120 26 L 150 12 L 200 28 V 40 Z" fill="#3b1a4f" opacity="0.85" />
        <path d="M0 40 V 30 Q 50 18 100 30 T 200 28 V 40 Z" fill="#22102f" />
      </svg>
    </div>
  );
}

const BOKEH = ["#f472b6", "#fbbf24", "#60a5fa", "#a78bfa", "#34d399", "#fb7185"];
function Bokeh() {
  return (
    <div className="absolute inset-0 overflow-hidden" style={{ background: "radial-gradient(120% 120% at 30% 20%, #2a1650, #0c0820 70%)" }}>
      {Array.from({ length: 18 }, (_, i) => {
        const s = 18 + rnd(i, 1) * 60;
        return (
          <span
            key={i}
            className="absolute rounded-full"
            style={{
              left: `${rnd(i, 2) * 100}%`,
              bottom: -s,
              width: s,
              height: s,
              background: `radial-gradient(circle, ${BOKEH[i % BOKEH.length]} 0%, transparent 70%)`,
              animation: `lc-rise ${10 + rnd(i, 3) * 12}s linear ${-rnd(i, 4) * 20}s infinite`,
            }}
          />
        );
      })}
    </div>
  );
}

function MyMedia({ item, opts, onPick }) {
  const list = widgetMedia(item, opts);
  const [i, setI] = useState(0);
  const cur = list[i % Math.max(1, list.length)];
  const many = list.length > 1;
  useEffect(() => {
    if (!many || cur?.video) return;
    const t = setTimeout(() => setI((n) => n + 1), 12_000);
    return () => clearTimeout(t);
  }, [i, many, cur?.video]);
  if (!cur)
    return (
      <div className="absolute inset-0 grid place-items-center" style={{ background: "linear-gradient(140deg,#434343,#000)" }}>
        {onPick && (
          <button onClick={onPick} className="relative z-20 mt-[38%] flex items-center gap-1.5 rounded-full bg-white/15 px-3 py-1.5 text-[12px] font-semibold text-white backdrop-blur-md hover:bg-white/25">
            <Upload size={13} /> Choose a video or photo
          </button>
        )}
      </div>
    );
  return (
    <div className="absolute inset-0 overflow-hidden bg-black">
      <AnimatePresence initial={false}>
        <motion.div key={`${cur.key}#${i}`} className="absolute inset-0" initial={{ opacity: 0 }} animate={{ opacity: 1 }} exit={{ opacity: 0 }} transition={{ duration: 1.2 }}>
          {cur.video ? (
            <video src={cur.src} autoPlay muted loop={!many} playsInline onEnded={() => setI((n) => n + 1)} className="h-full w-full object-cover" />
          ) : (
            <motion.img src={cur.src} alt="" draggable={false} className="h-full w-full object-cover" initial={{ scale: 1.04 }} animate={{ scale: 1.16 }} transition={{ duration: 14, ease: "linear" }} />
          )}
        </motion.div>
      </AnimatePresence>
      <div className="absolute inset-0 bg-gradient-to-b from-black/10 via-transparent to-black/35" />
    </div>
  );
}

export function Scene({ scene, item, opts, onPick }) {
  switch (scene) {
    case "waves":
      return <Waves />;
    case "stars":
      return <Night />;
    case "rain":
      return <Rain />;
    case "sunset":
      return <Sunset />;
    case "bokeh":
      return <Bokeh />;
    case "mine":
      return <MyMedia item={item} opts={opts} onPick={onPick} />;
    default:
      return <Aurora />;
  }
}

/** Digits that roll into place when they change. */
export function RollingText({ text, className, style }) {
  return (
    <span className={`inline-flex overflow-hidden ${className ?? ""}`} style={style}>
      {[...text.replace(/\s/g, "\u00a0")].map((ch, i) => (
        <span key={i} className="relative inline-block" style={{ minWidth: ch === ":" ? "0.28em" : undefined }}>
          <AnimatePresence initial={false} mode="popLayout">
            <motion.span
              key={ch}
              className="inline-block"
              initial={{ y: "70%", opacity: 0, filter: "blur(6px)" }}
              animate={{ y: 0, opacity: 1, filter: "blur(0px)" }}
              exit={{ y: "-70%", opacity: 0, filter: "blur(6px)" }}
              transition={{ type: "spring", stiffness: 260, damping: 24 }}
            >
              {ch}
            </motion.span>
          </AnimatePresence>
        </span>
      ))}
    </span>
  );
}

export function LiveClockWidget({ item, opts, config }) {
  const now = useClock();
  const menu = useWidgetMenu();
  const ctx = menu.ctx;
  const size = pickSize(opts.size);
  const scene = SCENES.some(([k]) => k === opts.scene) ? opts.scene : "aurora";
  const layout = opts.layout === "corner" ? "corner" : "center";
  const thin = opts.font !== "bold";
  const h24 = !!config?.island?.use24h;
  const t = now.toLocaleTimeString(undefined, { hour: "numeric", minute: "2-digit", hour12: !h24 });
  const [hm, ampm] = t.split(" ");
  const date = now.toLocaleDateString(undefined, { weekday: "long", day: "numeric", month: "long" });
  const fs = { small: 48, medium: 66, large: 96 }[size];
  const media = Array.isArray(opts.media) ? opts.media : [];

  const pick = async () => {
    menu.close();
    const names = await invoke("pick_widget_media", { id: item.id, have: media.length }, []);
    if (names?.length) ctx.update(item.id, { media: [...media, ...names], scene: "mine" });
  };
  const clearMine = () => {
    if (isTauri) media.forEach((file) => !file.startsWith("data:") && invoke("remove_widget_media", { id: item.id, file }));
    ctx.update(item.id, { media: [], scene: scene === "mine" ? "aurora" : scene });
  };

  return (
    <div className="group relative h-full overflow-hidden text-white">
      <Scene scene={scene} item={item} opts={opts} onPick={ctx.preview ? null : pick} />
      <div
        className={`pointer-events-none relative z-10 flex h-full flex-col ${size === "small" ? "p-3.5" : "p-5"} ${layout === "corner" ? "items-start justify-end" : "items-center justify-center text-center"}`}
        style={{ textShadow: "0 2px 22px rgb(0 0 0 / 0.35)" }}
      >
        <div className="flex items-baseline gap-1.5">
          <RollingText text={hm} className="tabular-nums leading-none tracking-tight" style={{ fontSize: fs, fontWeight: thin ? 250 : 700 }} />
          {ampm && <span className="text-[13px] font-semibold opacity-85">{ampm}</span>}
        </div>
        <div className={`mt-1.5 font-medium opacity-90 ${size === "small" ? "text-[11.5px]" : "text-[13.5px]"}`}>{date}</div>
      </div>
      <div className="absolute right-2.5 top-2.5 z-20 opacity-0 transition-opacity group-hover:opacity-100">{menu.button("", "Clock options")}</div>
      <MenuShell menu={menu} itemId={item.id} width={280}>
        <Label>Scene</Label>
        <div className="grid grid-cols-2 gap-1.5 px-1.5 pb-1">
          {SCENES.map(([k, name]) => (
            <button
              key={k}
              onClick={() => (k === "mine" && !media.length ? pick() : ctx.update(item.id, { scene: k }))}
              className={`group/s relative h-[64px] overflow-hidden rounded-[11px] text-left ring-2 transition ${scene === k ? "ring-[var(--accent-dark,#0a84ff)]" : "ring-transparent hover:ring-white/30"}`}
            >
              {k === "mine" && !media.length ? (
                <div className="absolute inset-0 grid place-items-center bg-white/[0.08]">
                  <Film size={18} className="text-white/70" />
                </div>
              ) : (
                <Scene scene={k} item={item} opts={opts} />
              )}
              <span className="absolute inset-x-0 bottom-0 bg-gradient-to-t from-black/70 to-transparent px-2 pb-1 pt-3 text-[10.5px] font-semibold">{name}</span>
            </button>
          ))}
        </div>
        <MenuRow Icon={Upload} label="Add your video or photo…" hint={media.length ? `${media.length} added` : "MP4, WEBM, JPG, PNG…"} onClick={pick} />
        {media.length > 0 && <MenuRow Icon={Trash2} label="Remove your videos and photos" onClick={clearMine} />}
        <SegRow
          label="Time"
          value={layout}
          choices={[
            ["center", "Centre"],
            ["corner", "Corner"],
          ]}
          onChange={(v) => ctx.update(item.id, { layout: v })}
        />
        <SegRow
          label="Font"
          value={thin ? "thin" : "bold"}
          choices={[
            ["thin", "Thin"],
            ["bold", "Bold"],
          ]}
          onChange={(v) => ctx.update(item.id, { font: v })}
        />
        <SegRow label="Size" value={size} choices={SIZE3} onChange={(v) => ctx.update(item.id, { size: v })} />
      </MenuShell>
    </div>
  );
}

/* ================= Volume ================= */

export function VolumeWidget() {
  const [vol, setVol] = useState(isTauri ? null : { level: 0.62, muted: false, device: "Speakers" });
  const touched = useRef(0);
  const sent = useRef(0);
  const box = useRef(null);
  const refresh = useCallback(() => {
    if (!isTauri) return;
    invoke("control_status", {}, null).then((s) => {
      if (s?.volume && Date.now() - touched.current > 1500) setVol(s.volume);
    });
  }, []);
  useEffect(() => {
    refresh();
    const t = setInterval(refresh, 5000);
    return () => clearInterval(t);
  }, [refresh]);

  const level = vol?.level ?? 0;
  const muted = !!vol?.muted;
  const set = (l, force = false) => {
    const v = Math.max(0, Math.min(1, l));
    touched.current = Date.now();
    setVol((o) => ({ ...(o ?? { device: "" }), level: v, muted: false }));
    if (force || Date.now() - sent.current > 50) {
      sent.current = Date.now();
      invoke("set_volume", { level: v });
      if (muted) invoke("set_mute", { muted: false });
    }
  };
  const fromY = (e) => {
    const r = box.current.getBoundingClientRect();
    return 1 - (e.clientY - r.top) / r.height;
  };
  const Icon = muted || level === 0 ? VolumeX : level < 0.5 ? Volume1 : Volume2;
  const shown = muted ? 0 : level;

  return (
    <div
      ref={box}
      data-nodrag
      className="relative h-full cursor-ns-resize touch-none overflow-hidden bg-[#111114] text-white"
      onPointerDown={(e) => {
        if (e.button !== 0 || e.target.closest("button")) return;
        e.currentTarget.setPointerCapture(e.pointerId);
        set(fromY(e), true);
      }}
      onPointerMove={(e) => e.currentTarget.hasPointerCapture(e.pointerId) && set(fromY(e))}
      onPointerUp={(e) => set(fromY(e), true)}
      onWheel={(e) => set(level + (e.deltaY < 0 ? 0.04 : -0.04), true)}
    >
      <motion.div
        className="absolute inset-x-0 bottom-0"
        initial={false}
        animate={{ height: `${shown * 100}%` }}
        transition={{ type: "spring", stiffness: 260, damping: 30 }}
        style={{ background: "linear-gradient(180deg,#a855f7,#6366f1 60%,#3b82f6)" }}
      >
        <svg viewBox="0 0 200 20" preserveAspectRatio="none" className="absolute -top-[9px] left-0 h-[10px] w-[200%]" style={{ animation: "lc-wave 3.5s linear infinite" }}>
          <path d="M0 10 Q 25 0 50 10 T 100 10 T 150 10 T 200 10 V 20 H 0 Z" fill="#a855f7" />
        </svg>
      </motion.div>
      <div className="pointer-events-none relative flex h-full flex-col justify-between p-3.5">
        <div className="flex items-start justify-between">
          <span className="text-[12px] font-semibold opacity-85">Volume</span>
        </div>
        <div>
          <div className="text-[40px] font-semibold leading-none tabular-nums">
            {vol ? Math.round(shown * 100) : "–"}
            <span className="text-[18px] opacity-70">%</span>
          </div>
          <div className="mt-1 truncate text-[11px] opacity-70">{vol?.device || "Drag up or down"}</div>
        </div>
      </div>
      <button
        onClick={() => {
          touched.current = Date.now();
          setVol((o) => (o ? { ...o, muted: !muted } : o));
          invoke("set_mute", { muted: !muted });
        }}
        aria-label={muted ? "Unmute" : "Mute"}
        className="absolute right-3 top-3 grid h-8 w-8 place-items-center rounded-full bg-white/15 backdrop-blur-md transition hover:bg-white/25"
      >
        <Icon size={16} />
      </button>
    </div>
  );
}
