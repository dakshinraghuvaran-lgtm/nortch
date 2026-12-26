import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { AnimatePresence, Reorder, motion, useDragControls } from "framer-motion";
import {
  FlaskConical,
  RectangleHorizontal,
  ChevronDown,
  FolderPlus,
  LayoutDashboard,
  GripVertical,
  Globe,
  LayoutGrid,
  Minus,
  Monitor,
  Moon,
  PanelBottom,
  Play,
  Plus,
  Search,
  SeparatorVertical,
  Sun,
  X,
} from "lucide-react";
import DockIcon, { FolderTile } from "./DockIcon";
import { WIDGET_KINDS, WidgetFace, sizeName, sizeOf, widgetMedia } from "./Widgets";
import { DEFAULT_CONFIG, useConfig } from "../lib/config";
import { assetUrl, invoke, isTauri, listenHere } from "../lib/tauri";
import { lyricsScriptOf } from "../hooks/useLyrics";
import { SCENES, Scene } from "./MoreWidgets";
import { zonedNow } from "../lib/zone";

/*
 * Settings window (opens when Nortch is started from the Start menu, and from
 * the tray). Every change is saved straight away and applied live.
 */

const PAGES = [
  { id: "general", label: "General", Icon: Monitor },
  { id: "dock", label: "Dock & Apps", Icon: PanelBottom },
  { id: "island", label: "Dynamic Island", Icon: RectangleHorizontal },
  { id: "widgets", label: "Widgets", Icon: LayoutDashboard },
  { id: "labs", label: "New features", Icon: FlaskConical },
];

export default function Settings({ theme }) {
  const loaded = useConfig();
  const [cfg, setCfg] = useState(loaded);
  const [page, setPage] = useState(() => new URLSearchParams(location.search).get("page") ?? "general");
  useEffect(() => listenHere("settings://page", (p) => p && setPage(p)), []);
  const saveTimer = useRef(0);
  const dirty = useRef(false);

  // Take outside changes (tray, dock right-click menu) unless we're mid-edit.
  useEffect(() => {
    if (!dirty.current) setCfg(loaded);
  }, [loaded]);

  const update = useCallback((change) => {
    setCfg((prev) => {
      // Shallow copies: dock items keep their identity, which drag-to-reorder relies on.
      const next = {
        ...prev,
        island: { ...prev.island },
        dock: { ...prev.dock, apps: [...prev.dock.apps] },
        widgets: { ...prev.widgets, items: [...(prev.widgets?.items ?? [])] },
      };
      change(next);
      dirty.current = true;
      clearTimeout(saveTimer.current);
      saveTimer.current = setTimeout(() => {
        invoke("save_config", { config: next }).finally(() => {
          dirty.current = false;
        });
      }, 250);
      return next;
    });
  }, []);

  return (
    <div className="fixed inset-0 flex bg-[#f5f5f7] text-[13px] text-black/85 dark:bg-[#1e1e20] dark:text-white/90">
      <aside className="flex w-[210px] shrink-0 flex-col border-r border-black/[0.06] bg-[#ebebee] px-3 pb-3 pt-5 dark:border-white/[0.06] dark:bg-[#262628]">
        <div className="mb-5 flex items-center gap-2.5 px-2">
          <img src="/app-icon.png" alt="" className="h-9 w-9" draggable={false} />
          <div>
            <div className="text-[14px] font-semibold">Nortch</div>
            <div className="text-[11px] text-black/45 dark:text-white/45">Island &amp; Dock</div>
          </div>
        </div>
        {PAGES.map(({ id, label, Icon }) => (
          <button
            key={id}
            onClick={() => setPage(id)}
            className={`relative mb-0.5 flex h-8 items-center gap-2.5 rounded-md px-2.5 text-left transition-colors ${
              page === id ? "text-white" : "hover:bg-black/[0.05] dark:hover:bg-white/[0.06]"
            }`}
          >
            {page === id && (
              <motion.span layoutId="nav" className="absolute inset-0 rounded-md bg-[var(--accent,#007aff)]" transition={{ type: "spring", stiffness: 500, damping: 38 }} />
            )}
            <Icon size={15} strokeWidth={2} className="relative" />
            <span className="relative font-medium">{label}</span>
          </button>
        ))}
        <div className="mt-auto px-2 text-[11px] text-black/35 dark:text-white/35">Version 2.4.1</div>
      </aside>

      <main className="min-w-0 flex-1 overflow-y-auto px-8 py-6">
        <AnimatePresence mode="wait">
          <motion.div
            key={page}
            initial={{ opacity: 0, y: 6 }}
            animate={{ opacity: 1, y: 0 }}
            exit={{ opacity: 0, y: -4 }}
            transition={{ duration: 0.16 }}
            className="mx-auto max-w-[620px]"
          >
            {page === "general" && <GeneralPage cfg={cfg} update={update} theme={theme} />}
            {page === "dock" && <DockPage cfg={cfg} update={update} />}
            {page === "island" && <IslandPage cfg={cfg} update={update} />}
            {page === "widgets" && <WidgetsPage cfg={cfg} update={update} />}
            {page === "labs" && <LabsPage cfg={cfg} update={update} />}
          </motion.div>
        </AnimatePresence>
      </main>
    </div>
  );
}

/* ================= pages ================= */

function GeneralPage({ cfg, update }) {
  const [autostart, setAutostart] = useState(false);
  const [safe, setSafe] = useState(false);
  const [labsNote, setLabsNote] = useState(null);
  useEffect(() => {
    invoke("get_autostart", {}, false).then((v) => setAutostart(!!v));
    invoke("safe_mode", {}, false).then((v) => setSafe(!!v));
    invoke("take_labs_note", {}, null).then((v) => setLabsNote(v));
  }, []);

  return (
    <>
      <Title>General</Title>
      {labsNote && (
        <div className="mb-6 rounded-xl bg-[#e8f1ff] p-4 text-[13px] leading-relaxed text-[#0b3d91] ring-1 ring-[var(--accent,#007aff)]/30 dark:bg-[#10223f] dark:text-[#9cc3ff]">
          <div className="mb-1 font-semibold">“{LAB_INFO[labsNote]?.name ?? labsNote}” was switched off</div>
          Nortch didn't start properly after it was turned on, so it was turned off again automatically. Everything
          else is back to normal.
        </div>
      )}
      {safe && (
        <div className="mb-6 rounded-xl bg-[#fff4d6] p-4 text-[13px] leading-relaxed text-[#6b4e00] ring-1 ring-[#f0c040]/60 dark:bg-[#3a2f10] dark:text-[#ffd66b]">
          <div className="mb-1 font-semibold">Nortch is in safe mode</div>
          Nortch didn't finish starting twice in a row, so for now the Dock stays on top, and widgets, the minimize
          effect and taskbar hiding are paused. Press <b>Restart Nortch normally</b> to try again. If it keeps
          happening, open <b>nortch.log</b> and send it — it says exactly what went wrong.
          <div className="mt-3 flex flex-wrap gap-2">
            <Button tone="primary" onClick={() => invoke("restart_app")}>
              Restart Nortch normally
            </Button>
            <Button onClick={() => invoke("open_log_file")}>Open nortch.log</Button>
            <Button onClick={() => invoke("open_config_file")}>Open config file</Button>
          </div>
        </div>
      )}
      <Group label="Appearance">
        <div className="flex gap-3 p-3">
          {[
            ["system", "Automatic", Monitor],
            ["light", "Light", Sun],
            ["dark", "Dark", Moon],
          ].map(([value, label, Icon]) => (
            <button
              key={value}
              onClick={() => update((c) => (c.theme = value))}
              className="group flex flex-1 flex-col items-center gap-2"
            >
              <ThemeSwatch kind={value} active={cfg.theme === value} />
              <span className={`flex items-center gap-1 text-[12px] ${cfg.theme === value ? "font-semibold" : "text-black/60 dark:text-white/60"}`}>
                <Icon size={12} /> {label}
              </span>
            </button>
          ))}
        </div>
        <Row label="Accent colour" hint="Buttons, highlights and progress bars everywhere. Album art follows the song playing.">
          <div className="flex items-center gap-1.5">
            {[
              ["blue", "#0a84ff"],
              ["purple", "#bf5af2"],
              ["pink", "#ff375f"],
              ["red", "#ff453a"],
              ["orange", "#ff9f0a"],
              ["green", "#30d158"],
              ["graphite", "#98989d"],
              ["album", "conic-gradient(#ff375f, #ff9f0a, #30d158, #0a84ff, #bf5af2, #ff375f)"],
            ].map(([k, c]) => (
              <button
                key={k}
                title={k === "album" ? "Album art" : k[0].toUpperCase() + k.slice(1)}
                onClick={() => update((x) => (x.accent = k))}
                className={`h-[22px] w-[22px] rounded-full transition ${(cfg.accent ?? "blue") === k ? "ring-2 ring-black/40 ring-offset-2 ring-offset-white dark:ring-white/70 dark:ring-offset-[#2b2b2d]" : "hover:scale-110"}`}
                style={{ background: c }}
              />
            ))}
          </div>
        </Row>
        <Row label="Glass" hint="How see-through the Dock and widgets are">
          <Seg
            value={cfg.glass ?? "normal"}
            choices={[
              ["clear", "Clear"],
              ["normal", "Normal"],
              ["frosted", "Frosted"],
            ]}
            onChange={(v) => update((c) => (c.glass = v))}
          />
        </Row>
      </Group>

      <SearchGroup cfg={cfg} update={update} />
      <UpdatesGroup cfg={cfg} update={update} />

      <Group label="Time">
        <Row label="Time zone" hint="The island and widgets show the time here">
          <select
            value={cfg.timeZone || "Asia/Kolkata"}
            onChange={(e) => update((c) => (c.timeZone = e.target.value))}
            className="h-7 w-56 rounded-md bg-black/[0.05] px-1.5 outline-none dark:bg-white/[0.08]"
          >
            {["Asia/Kolkata", "Asia/Dubai", "Asia/Singapore", "Asia/Tokyo", "Europe/London", "Europe/Paris", "America/New_York", "America/Los_Angeles", "Australia/Sydney", "UTC"].map((z) => (
              <option key={z} value={z}>{z === "Asia/Kolkata" ? "India (IST)" : z}</option>
            ))}
          </select>
        </Row>
        <ClockStatus />
      </Group>
      <Group label="Show">
        <Row label="Dynamic Island" hint="The pill at the top of the screen">
          <Toggle on={cfg.showIsland} onChange={(v) => update((c) => (c.showIsland = v))} />
        </Row>
        <Row label="Dock" hint="The app bar at the bottom of the screen">
          <Toggle on={cfg.showDock} onChange={(v) => update((c) => (c.showDock = v))} />
        </Row>
      </Group>

      <Group label="Startup">
        <Row label="Start with Windows" hint="Island, dock and widgets open by themselves when you sign in">
          <Toggle
            on={autostart}
            onChange={(v) => {
              setAutostart(v);
              update((c) => (c.startWithWindows = v));
              invoke("set_autostart", { enabled: v });
            }}
          />
        </Row>
      </Group>

      <Group label="Backup" hint="Settings and notes in one file — for a new PC or after a reset. Photos and videos in widgets aren't included.">
        <BackupRow />
      </Group>

      <Group label="Tip">
        <div className="px-4 py-3 leading-relaxed text-black/60 dark:text-white/60">
          For the Mac look, hide the Windows taskbar: right-click the taskbar → <b>Taskbar settings</b> →{" "}
          <b>Taskbar behaviors</b> → tick <b>Automatically hide the taskbar</b>.
        </div>
      </Group>

      <div className="mt-6 flex gap-2">
        <Button onClick={() => invoke("open_config_file")}>Open config file</Button>
        <Button onClick={() => invoke("open_log_file")}>Open nortch.log</Button>
        <Button onClick={() => invoke("open_log_folder")}>Open log folder</Button>
        <Button onClick={() => invoke("quit_app")} tone="danger">
          Quit Nortch
        </Button>
      </div>
    </>
  );
}

function DockPage({ cfg, update }) {
  const apps = cfg.dock.apps;
  const [adding, setAdding] = useState(null); // "app" | "web" | null
  const ids = useMemo(() => new Set(apps.map((a) => a.id)), [apps]);

  const add = (entry) =>
    update((c) => {
      let id = entry.id || slug(entry.name);
      while (c.dock.apps.some((a) => a.id === id)) id = `${id}-${Math.random().toString(36).slice(2, 5)}`;
      const at = c.dock.apps.findIndex((a) => a.kind === "separator");
      const item = { ...entry, id };
      if (at >= 0 && entry.kind !== "separator") c.dock.apps.splice(at, 0, item);
      else c.dock.apps.push(item);
    });

  return (
    <>
      <Title>Dock</Title>
      <Group label="Size">
        <Row label="Icon size">
          <Slider min={36} max={80} step={1} value={cfg.dock.iconSize} onChange={(v) => update((c) => (c.dock.iconSize = v))} />
        </Row>
        <Row label="Magnification">
          <Slider
            min={1}
            max={2.5}
            step={0.05}
            value={cfg.dock.magnification}
            onChange={(v) => update((c) => (c.dock.magnification = v))}
            labels={["Off", "Max"]}
          />
        </Row>
      </Group>

      <Group label="Behaviour">
        <Row label="Shrink when not in use" hint="Rest as a small pill and open when the pointer comes near">
          <Toggle on={cfg.dock.shrink !== false} onChange={(v) => update((c) => (c.dock.shrink = v))} />
        </Row>
        {cfg.dock.shrink !== false && (
          <Row label="Apps in the small pill" hint="Shown next to Start while the Dock rests">
            <Stepper value={cfg.dock.collapsedApps ?? 3} min={0} max={8} onChange={(v) => update((c) => (c.dock.collapsedApps = v))} />
          </Row>
        )}
        <Row label="Slide away under windows" hint="When an app (e.g. maximized) covers the Dock it slides away; point at the bottom of the screen to bring it up">
          <Toggle on={cfg.dock.autoHide !== false} onChange={(v) => update((c) => (c.dock.autoHide = v))} />
        </Row>
        <Row label="Icons on rounded tiles" hint="Every app icon sits on the same rounded square, like a Mac">
          <Toggle on={cfg.dock.iconStyle !== "original"} onChange={(v) => update((c) => (c.dock.iconStyle = v ? "tiles" : "original"))} />
        </Row>
        <Row label="Open websites as apps" hint="Websites in the Dock open in their own window, without tabs">
          <Toggle on={cfg.dock.webAppWindows !== false} onChange={(v) => update((c) => (c.dock.webAppWindows = v))} />
        </Row>
        <Row label="Window previews" hint="Rest the pointer on an open app to see its windows; click one to switch, × to close it">
          <Toggle on={cfg.dock.previews !== false} onChange={(v) => update((c) => (c.dock.previews = v))} />
        </Row>
        <Row label="Album colours" hint="The Dock takes on the colours of the album art while music plays">
          <Toggle on={!!cfg.dock.albumTint} onChange={(v) => update((c) => (c.dock.albumTint = v))} />
        </Row>
      </Group>

      <Group
        label="Apps in the Dock"
        hint="Drag to reorder. Put apps in folders with the folder menu on each row, or right-click an icon in the Dock."
      >
        <Reorder.Group
          axis="y"
          values={apps}
          onReorder={(next) => update((c) => (c.dock.apps = next))}
          className="divide-y divide-black/[0.06] dark:divide-white/[0.06]"
        >
          {apps.map((app, i) => (
            <DockRow
              key={app.id}
              app={app}
              folders={apps.filter((a) => a.kind === "folder")}
              onRemove={() => update((c) => c.dock.apps.splice(i, 1))}
              onRename={(name) => update((c) => (c.dock.apps[i] = { ...c.dock.apps[i], name }))}
              onMoveToFolder={(folderId) =>
                update((c) => {
                  const fi = c.dock.apps.findIndex((a) => a.id === folderId);
                  if (fi < 0) return;
                  const [item] = c.dock.apps.splice(i, 1);
                  const f = c.dock.apps[fi > i ? fi - 1 : fi];
                  c.dock.apps[fi > i ? fi - 1 : fi] = { ...f, apps: [...(f.apps ?? []), item] };
                })
              }
              onChildOut={(ci) =>
                update((c) => {
                  const f = c.dock.apps[i];
                  const kids = [...(f.apps ?? [])];
                  const [child] = kids.splice(ci, 1);
                  c.dock.apps[i] = { ...f, apps: kids };
                  c.dock.apps.splice(i + 1, 0, child);
                })
              }
              onChildRemove={(ci) =>
                update((c) => {
                  const f = c.dock.apps[i];
                  c.dock.apps[i] = { ...f, apps: (f.apps ?? []).filter((_, k) => k !== ci) };
                })
              }
            />
          ))}
        </Reorder.Group>
        <div className="flex flex-wrap gap-2 border-t border-black/[0.06] p-3 dark:border-white/[0.06]">
          <Button onClick={() => setAdding("app")} tone="primary">
            <Plus size={14} /> Add App
          </Button>
          <Button onClick={() => setAdding("web")}>
            <Globe size={14} /> Add Website
          </Button>
          {!ids.has("start") && (
            <Button onClick={() => update((c) => c.dock.apps.unshift({ ...START_ITEM }))}>
              <LayoutGrid size={14} /> Add Start Button
            </Button>
          )}
          <Button onClick={() => add({ id: "folder", kind: "folder", name: "New Folder", symbol: "folder", apps: [] })}>
            <FolderPlus size={14} /> New Folder
          </Button>
          <Button onClick={() => add({ id: "sep", kind: "separator" })}>
            <SeparatorVertical size={14} /> Add Divider
          </Button>
        </div>
      </Group>

      <Button onClick={() => update((c) => (c.dock.apps = structuredClone(DEFAULT_CONFIG.dock.apps)))} tone="subtle">
        Reset Dock to default apps
      </Button>

      <AnimatePresence>
        {adding === "app" && <AddAppSheet inDock={apps} onAdd={add} onClose={() => setAdding(null)} />}
        {adding === "web" && <AddWebSheet onAdd={add} onClose={() => setAdding(null)} />}
      </AnimatePresence>
    </>
  );
}

function IslandPage({ cfg, update }) {
  const isl = cfg.island;
  return (
    <>
      <Title>Dynamic Island</Title>
      <Group label="Behaviour">
        <div className="px-4 py-3 leading-relaxed text-black/60 dark:text-white/60">
          The island rests as a small pill with the time. It stretches when music plays or a timer runs, and opens
          fully when you point at it. Use the buttons at the bottom of the open island (or scroll over it) to switch
          between Music, Shelf, Apps and the rest.
        </div>
      </Group>
      <Group label="Panels" hint="What the open island shows, in this order.">
        {[
          ["media", "Music", "Now playing and lyrics, with controls"],
          ["shelf", "Shelf", "Copied text (clipboard history) and files you drop on the island"],
          ["apps", "Apps", "Your apps, with magnification and All Apps"],
          ["shortcuts", "Shortcuts", "Screenshot, lock, clipboard, emoji…"],
          ["clock", "Clock", "Time, date and weather"],
          ["timer", "Timer", "Countdown timer"],
        ].map(([id, label, hint]) => {
          const list = isl.panels?.length ? isl.panels : ["media", "shelf", "apps", "shortcuts", "clock"];
          return (
            <Row key={id} label={label} hint={hint}>
              <Toggle
                on={list.includes(id)}
                onChange={(v) =>
                  update((c) => {
                    const cur = c.island.panels?.length ? c.island.panels : ["media", "shelf", "apps", "shortcuts", "clock"];
                    const order = ["media", "shelf", "apps", "shortcuts", "clock", "timer"];
                    c.island.panels = order.filter((p) => (p === id ? v : cur.includes(p)));
                  })
                }
              />
            </Row>
          );
        })}
      </Group>
      <MusicGroup cfg={cfg} update={update} />
      <IslandAppsGroup cfg={cfg} update={update} />
      <IslandClockGroup cfg={cfg} update={update} />
      <Group label="Lyrics" hint="Looked up on LRCLIB, YouTube Music, KuGou, NetEase and JioSaavn. Only the song's name, singer, album and length are sent. Lyrics are kept on this PC, so a song you've played before has them at once, also offline.">
        <Row label="Show lyrics" hint="The open Music panel shows the words with the album art and song name">
          <Toggle on={isl.lyrics !== false} onChange={(v) => update((c) => (c.island.lyrics = v))} />
        </Row>
        <Row label="Floating lyrics" hint="The words on top of every app, whatever you're doing. Drag to move, pull an edge to size it, lock it so clicks go through. Also the button in the open island and the tray menu.">
          <Toggle on={!!cfg.music?.floating} onChange={(v) => update((c) => (c.music = { ...(c.music ?? {}), floating: v }))} />
        </Row>
        {cfg.music?.floating && (
          <>
            <Row label="Floating lyrics look">
              <select
                value={cfg.music?.floatingLook ?? "glass"}
                onChange={(e) => update((c) => (c.music = { ...(c.music ?? {}), floatingLook: e.target.value }))}
                className="h-7 w-52 rounded-md bg-black/[0.05] px-1.5 outline-none dark:bg-white/[0.08]"
              >
                <option value="glass">Dark glass</option>
                <option value="clear">Just the words</option>
                <option value="colour">Album colours</option>
              </select>
            </Row>
            <Row label="Lock floating lyrics" hint="Clicks go through to the app underneath; point at it to unlock">
              <Toggle on={!!cfg.music?.floatingLocked} onChange={(v) => update((c) => (c.music = { ...(c.music ?? {}), floatingLocked: v }))} />
            </Row>
          </>
        )}
        <Row label="Live lyrics in the small island" hint="While a song plays, the pill shows the line being sung">
          <Toggle on={isl.liveLyrics !== false} onChange={(v) => update((c) => (c.island.liveLyrics = v))} />
        </Row>
        <Row
          label="Letters"
          hint="Automatic keeps Tamil songs in Tamil, and writes other languages (Hindi, Korean, Japanese, Arabic…) in English letters so you can sing along. Also the A / அ button in the open island."
        >
          <select
            value={lyricsScriptOf(cfg)}
            onChange={(e) => update((c) => (c.island.lyricsScript = e.target.value))}
            className="h-7 w-52 rounded-md bg-black/[0.05] px-1.5 outline-none dark:bg-white/[0.08]"
          >
            <option value="auto">Automatic (தமிழ் stays தமிழ்)</option>
            <option value="latin">All in English letters (Tanglish)</option>
            <option value="mixed">Tamil + English words (தமிழ் + English)</option>
            <option value="native">Song's own letters (தமிழ்)</option>
            <option value="both">Both lines (தமிழ் with Tanglish under)</option>
          </select>
        </Row>
        <Row
          label="Echo look"
          hint="Big bold lyrics over the album art's colours, slowly flowing, with a wavy progress line. Off keeps the look you have now."
        >
          <Toggle on={isl.lyricsLook === "echo"} onChange={(v) => update((c) => (c.island.lyricsLook = v ? "echo" : "nortch"))} />
        </Row>
        {isl.lyrics !== false && <SongLyrics />}
      </Group>
      <Group label="Clipboard">
        <Row label="Clipboard history" hint="Keep the last 20 texts you copy on the Shelf. Click one to paste it, × to remove. Passwords from password managers are skipped.">
          <Toggle on={isl.clipboard !== false} onChange={(v) => update((c) => (c.island.clipboard = v))} />
        </Row>
      </Group>
      <Group label="Live activities">
        <Row label="Volume, brightness and Caps Lock" hint="A bar in the island when they change">
          <Toggle on={isl.hud !== false} onChange={(v) => update((c) => (c.island.hud = v))} />
        </Row>
        <Row label="Beat glow" hint="The island glows with the music's bass">
          <Toggle on={isl.beatGlow !== false} onChange={(v) => update((c) => (c.island.beatGlow = v))} />
        </Row>
        <Row label="Screenshot preview" hint="A screenshot (or a copied picture) pops out of the island with Save and Open">
          <Toggle on={isl.shotPreview !== false} onChange={(v) => update((c) => (c.island.shotPreview = v))} />
        </Row>
        <Row label="Downloads" hint="Downloads into your Downloads folder show their progress, then Open">
          <Toggle on={isl.downloads !== false} onChange={(v) => update((c) => (c.island.downloads = v))} />
        </Row>
      </Group>
      <Group label="Options">
        <Row label="24-hour clock">
          <Toggle on={isl.use24h} onChange={(v) => update((c) => (c.island.use24h = v))} />
        </Row>
        <Row label="Colour from album art" hint="Tint the player with the colours of the cover">
          <Toggle on={isl.adaptiveColor} onChange={(v) => update((c) => (c.island.adaptiveColor = v))} />
        </Row>
        <Row label="Timer sound" hint="Play a chime when a timer ends">
          <Toggle on={isl.chime} onChange={(v) => update((c) => (c.island.chime = v))} />
        </Row>
      </Group>
    </>
  );
}

/** A small segmented control for the light Settings look. */
function Seg({ value, choices, onChange }) {
  return (
    <div className="flex rounded-lg bg-black/[0.06] p-0.5 dark:bg-white/[0.08]">
      {choices.map(([k, l]) => (
        <button
          key={k}
          onClick={() => onChange(k)}
          className={`rounded-md px-3 py-1 text-[12px] font-medium transition ${value === k ? "bg-white shadow-sm dark:bg-white/20" : "text-black/60 dark:text-white/60"}`}
        >
          {l}
        </button>
      ))}
    </div>
  );
}

/** Nortch Search: on/off and its shortcut. */
function SearchGroup({ cfg, update }) {
  const sc = cfg.search ?? { enabled: true, hotkey: "alt+space" };
  const [taken, setTaken] = useState(false);
  useEffect(() => listenHere("search://hotkey-taken", () => setTaken(true)), []);
  useEffect(() => setTaken(false), [sc.hotkey, sc.enabled]);
  const set = (patch) => update((c) => (c.search = { ...(c.search ?? {}), ...patch }));
  return (
    <Group label="Search" hint="Apps, Windows settings, your files, sums (18% of 2500), units (10 km to miles), money (100 usd to inr) and the web — press the shortcut anywhere.">
      <Row label="Nortch Search" hint={taken ? "That shortcut is used by another app (like PowerToys Run) — pick another." : undefined}>
        <div className="flex items-center gap-3">
          {sc.enabled !== false && (
            <select value={sc.hotkey ?? "alt+space"} onChange={(e) => set({ hotkey: e.target.value })} className="h-7 rounded-md bg-black/[0.05] px-1.5 outline-none dark:bg-white/[0.08]">
              <option value="alt+space">Alt + Space</option>
              <option value="ctrl+space">Ctrl + Space</option>
              <option value="ctrl+alt+space">Ctrl + Alt + Space</option>
            </select>
          )}
          <Toggle on={sc.enabled !== false} onChange={(v) => set({ enabled: v })} />
        </div>
      </Row>
      <Row label="Try it">
        <Button small onClick={() => invoke("open_search")}>
          Open search
        </Button>
      </Row>
    </Group>
  );
}

/** One-click updates. */
function UpdatesGroup({ cfg, update }) {
  const [state, setState] = useState({ kind: "idle" });
  useEffect(() => listenHere("update://available", (info) => info && setState({ kind: "found", info })), []);
  const check = async () => {
    setState({ kind: "checking" });
    try {
      const info = await invoke("check_update");
      setState(info?.newer ? { kind: "found", info } : { kind: "latest", info });
    } catch (e) {
      setState({ kind: "error", text: String(e) });
    }
  };
  const install = async () => {
    setState((s) => ({ ...s, kind: "installing" }));
    try {
      await invoke("install_update", { url: state.info.url });
    } catch (e) {
      setState({ kind: "error", text: String(e) });
    }
  };
  const text =
    state.kind === "checking"
      ? "Looking…"
      : state.kind === "found"
        ? `Nortch ${state.info.version} is ready (you have ${state.info.current}).`
        : state.kind === "latest"
          ? `You have the newest version (${state.info.current}).`
          : state.kind === "installing"
            ? "Downloading… Nortch will close and reopen by itself."
            : state.kind === "error"
              ? state.text
              : "Nortch can update itself in one click.";
  return (
    <Group label="Updates">
      <Row label="Update Nortch" hint={text}>
        {state.kind === "found" ? (
          <Button small tone="primary" onClick={install}>
            Update now
          </Button>
        ) : (
          <Button small onClick={check}>
            {state.kind === "checking" ? "Checking…" : "Check now"}
          </Button>
        )}
      </Row>
      <Row label="Check automatically" hint="Now and then, and tell you in the island when a new version is out">
        <Toggle on={cfg.checkUpdates !== false} onChange={(v) => update((c) => (c.checkUpdates = v))} />
      </Row>
    </Group>
  );
}

function BackupRow() {
  const [msg, setMsg] = useState("");
  return (
    <Row label="Back up or restore" hint={msg || "Saves a .json file you can keep anywhere"}>
      <div className="flex gap-2">
        <Button
          small
          onClick={async () => {
            try {
              const p = await invoke("backup_settings");
              if (p) setMsg(`Saved to ${p}`);
            } catch (e) {
              setMsg(String(e));
            }
          }}
        >
          Back up…
        </Button>
        <Button
          small
          onClick={async () => {
            try {
              if (await invoke("restore_settings")) setMsg("Restored. Everything is back as it was in the backup.");
            } catch (e) {
              setMsg(String(e));
            }
          }}
        >
          Restore…
        </Button>
      </div>
    </Row>
  );
}

/** Where music comes from (also in the Music widget's ••• menu). */
function MusicGroup({ cfg, update }) {
  const m = cfg.music ?? {};
  const source = m.source ?? "auto";
  const folder = m.folder?.trim() ? m.folder.trim() : "Your Music folder";
  const set = (patch) => update((c) => (c.music = { ...(c.music ?? {}), ...patch }));
  return (
    <Group label="Music" hint="Nortch shows and controls what's playing. With My music files, Nortch plays the songs in your folder itself — no app needed.">
      <Row label="Music source">
        <select value={source} onChange={(e) => set({ source: e.target.value })} className="h-7 w-52 rounded-md bg-black/[0.05] px-1.5 outline-none dark:bg-white/[0.08]">
          <option value="auto">Whatever is playing</option>
          <option value="spotify">Spotify</option>
          <option value="applemusic">Apple Music</option>
          <option value="browser">Browser (YouTube Music…)</option>
          <option value="local">My music files</option>
        </select>
      </Row>
      {source === "local" && (
        <>
          <Row label="Music folder" hint={folder}>
            <Button small onClick={() => invoke("music_pick_folder")}>
              Choose…
            </Button>
          </Row>
          <Row label="Shuffle">
            <Toggle on={!!m.shuffle} onChange={(v) => set({ shuffle: v })} />
          </Row>
          <Row label="Repeat">
            <select value={m.repeat ?? "all"} onChange={(e) => set({ repeat: e.target.value })} className="h-7 w-52 rounded-md bg-black/[0.05] px-1.5 outline-none dark:bg-white/[0.08]">
              <option value="all">All songs</option>
              <option value="one">This song</option>
              <option value="off">Off</option>
            </select>
          </Row>
        </>
      )}
      {source === "local" && (
        <>
          <Row label="Equalizer">
            <select value={m.eq ?? "flat"} onChange={(e) => set({ eq: e.target.value })} className="h-7 w-52 rounded-md bg-black/[0.05] px-1.5 outline-none dark:bg-white/[0.08]">
              <option value="flat">Flat</option>
              <option value="bass">Bass boost</option>
              <option value="vocal">Vocals</option>
              <option value="treble">Treble</option>
              <option value="loud">Loud</option>
            </select>
          </Row>
          <Row label="Smooth song changes" hint="Fade out and in between songs">
            <Toggle on={!!m.smooth} onChange={(v) => set({ smooth: v })} />
          </Row>
        </>
      )}
      <Row label="Show music in the island" hint="Off: the music only shows in the Music widget">
        <Toggle on={m.inIsland !== false} onChange={(v) => set({ inIsland: v })} />
      </Row>
    </Group>
  );
}

/** The island's Apps panel: the Dock's apps or a list of its own, and the All Apps button. */
function IslandAppsGroup({ cfg, update }) {
  const isl = cfg.island;
  const own = Array.isArray(isl.apps);
  const list = own ? isl.apps : [];
  const [adding, setAdding] = useState(null);
  const fromDock = () =>
    cfg.dock.apps
      .filter((a) => a.kind !== "separator" && a.kind !== "folder" && !/^nortch:/i.test(a.target ?? ""))
      .map((a) => ({ ...a }));
  const add = (entry) =>
    update((c) => {
      const cur = Array.isArray(c.island.apps) ? c.island.apps : [];
      let id = `isl-${Math.random().toString(36).slice(2, 8)}`;
      while (cur.some((a) => a.id === id)) id = `isl-${Math.random().toString(36).slice(2, 8)}`;
      c.island.apps = [...cur, { id, ...entry }];
    });
  return (
    <Group label="Apps panel" hint={own ? "Drag to reorder. These apps are only on the island — the Dock keeps its own." : "The island shows the same apps as your Dock."}>
      <Row label="Apps to show">
        <select
          value={own ? "own" : "dock"}
          onChange={(e) => update((c) => (c.island.apps = e.target.value === "own" ? fromDock() : null))}
          className="h-7 w-44 rounded-md bg-black/[0.05] px-1.5 outline-none dark:bg-white/[0.08]"
        >
          <option value="dock">Same as the Dock</option>
          <option value="own">My own list</option>
        </select>
      </Row>
      <Row label="All Apps button" hint="The last icon, which opens all your apps">
        <Toggle on={isl.showAllApps !== false} onChange={(v) => update((c) => (c.island.showAllApps = v))} />
      </Row>
      {own && (
        <div className="px-4 py-3">
          <Reorder.Group axis="y" values={list} onReorder={(next) => update((c) => (c.island.apps = next))} className="space-y-1">
            {list.map((a) => (
              <Reorder.Item
                key={a.id}
                value={a}
                className="flex cursor-grab items-center gap-3 rounded-lg bg-black/[0.03] px-2 py-1.5 active:cursor-grabbing dark:bg-white/[0.05]"
              >
                <span className="h-7 w-7 shrink-0">
                  <DockIcon src={isTauri ? rowIcon(a) : null} symbol={a.symbol && a.symbol !== "auto" ? a.symbol : "app"} small />
                </span>
                <span className="min-w-0 flex-1 truncate">{a.name}</span>
                <Button small tone="danger" onClick={() => update((c) => (c.island.apps = c.island.apps.filter((x) => x.id !== a.id)))}>
                  Remove
                </Button>
              </Reorder.Item>
            ))}
          </Reorder.Group>
          {list.length === 0 && <div className="py-2 text-black/45 dark:text-white/45">No apps yet.</div>}
          <div className="mt-2.5 flex flex-wrap gap-2">
            <Button small tone="primary" onClick={() => setAdding("app")}>
              <Plus size={12} /> Add app
            </Button>
            <Button small onClick={() => setAdding("web")}>
              <Plus size={12} /> Add website
            </Button>
            <Button small tone="subtle" onClick={() => update((c) => (c.island.apps = fromDock()))}>
              Copy the Dock's apps
            </Button>
          </div>
        </div>
      )}
      <AnimatePresence>
        {adding === "app" && <AddAppSheet inDock={list} onAdd={add} onClose={() => setAdding(null)} />}
        {adding === "web" && (
          <AddWebSheet
            onAdd={(e) => {
              add(e);
              setAdding(null);
            }}
            onClose={() => setAdding(null)}
          />
        )}
      </AnimatePresence>
    </Group>
  );
}

/** A moving scene, or your own video or photo, behind the island's clock. */
function IslandClockGroup({ cfg, update }) {
  const isl = cfg.island;
  const bg = SCENES.some(([k]) => k === isl.clockBg) ? isl.clockBg : "none";
  const [busy, setBusy] = useState(false);
  const file = isl.clockMedia || "";
  const pick = async () => {
    setBusy(true);
    try {
      const names = await invoke("pick_widget_media", { id: "island-clock", have: 0 }, []);
      if (names?.length) {
        const [first, ...extra] = names;
        [file, ...extra].filter(Boolean).forEach((f) => invoke("remove_widget_media", { id: "island-clock", file: f }));
        update((c) => {
          c.island.clockMedia = first;
          c.island.clockBg = "mine";
        });
      }
    } finally {
      setBusy(false);
    }
  };
  return (
    <Group label="Clock" hint="The Clock panel of the open island. The time rolls smoothly into place each minute.">
      <Row label="Background" hint="A moving scene, or your own video or photo, behind the time">
        <select
          value={bg}
          onChange={(e) => {
            const v = e.target.value;
            if (v === "mine" && !file) return pick();
            update((c) => (c.island.clockBg = v));
          }}
          className="h-7 w-44 rounded-md bg-black/[0.05] px-1.5 outline-none dark:bg-white/[0.08]"
        >
          <option value="none">None</option>
          {SCENES.map(([k, name]) => (
            <option key={k} value={k}>
              {name}
            </option>
          ))}
        </select>
      </Row>
      {(bg === "mine" || file) && (
        <Row label="Your video or photo" hint={file ? "Plays muted, on a loop" : "MP4, WEBM, JPG, PNG…"}>
          <div className="flex gap-2">
            <Button small tone="primary" onClick={pick}>
              {busy ? "Choosing…" : file ? "Change…" : "Choose…"}
            </Button>
            {file && (
              <Button
                small
                tone="danger"
                onClick={() => {
                  invoke("remove_widget_media", { id: "island-clock", file });
                  update((c) => {
                    c.island.clockMedia = "";
                    if (c.island.clockBg === "mine") c.island.clockBg = "none";
                  });
                }}
              >
                Remove
              </Button>
            )}
          </div>
        </Row>
      )}
      {bg !== "none" && (
        <div className="px-4 pb-4 pt-1">
          <div className="relative h-[111px] w-[215px] overflow-hidden rounded-[22px] bg-black text-white">
            <Scene scene={bg} item={{ id: "island-clock" }} opts={{ media: file ? [file] : [] }} />
            <div className="absolute inset-0 flex flex-col justify-center px-4" style={{ textShadow: "0 2px 12px rgb(0 0 0 / 0.4)" }}>
              <div className="text-[28px] font-semibold leading-none tabular-nums">
                {zonedNow().toLocaleTimeString(undefined, { hour: "numeric", minute: "2-digit", hour12: !isl.use24h })}
              </div>
              <div className="mt-1 text-[11px] opacity-85">{zonedNow().toLocaleDateString(undefined, { weekday: "long", day: "numeric", month: "long" })}</div>
            </div>
          </div>
        </div>
      )}
    </Group>
  );
}

function WidgetsPage({ cfg, update }) {
  const w = cfg.widgets ?? { enabled: false, items: [] };
  const [city, setCity] = useState(w.city ?? "");
  const [editing, setEditing] = useState(null);

  const add = (kind) =>
    update((c) => {
      const [nw, nh] = sizeOf(kind);
      // Next free spot on a 186 px grid, top-left first.
      const taken = (x, y) =>
        c.widgets.items.some((i) => {
          const [iw, ih] = sizeOf(i.kind, i);
          return x < i.x + iw + 8 && x + nw + 8 > i.x && y < i.y + ih + 8 && y + nh + 8 > i.y;
        });
      let spot = { x: 28, y: 28 };
      search: for (let y = 28; y < 1000; y += 186)
        for (let x = 28; x < 1600; x += 186)
          if (!taken(x, y)) {
            spot = { x, y };
            break search;
          }
      let id = kind;
      while (c.widgets.items.some((i) => i.id === id)) id = `${kind}-${Math.random().toString(36).slice(2, 6)}`;
      c.widgets.items = [...c.widgets.items, { id, kind, ...spot }];
      c.widgets.enabled = true;
    });
  const remove = (id) => update((c) => (c.widgets.items = c.widgets.items.filter((i) => i.id !== id)));
  const setOpt = (id, key, value) =>
    update((c) => (c.widgets.items = c.widgets.items.map((i) => (i.id === id ? { ...i, opts: { ...(i.opts ?? {}), [key]: value } } : i))));
  // Photos and videos: change the list as it is now (a pick can take a while).
  const editMedia = (id, change) =>
    update(
      (c) =>
        (c.widgets.items = c.widgets.items.map((i) =>
          i.id === id ? { ...i, opts: { ...(i.opts ?? {}), media: change(Array.isArray(i.opts?.media) ? i.opts.media : []) } } : i
        ))
    );

  return (
    <>
      <Title>Widgets</Title>
      <Group>
        <Row label="Show widgets on the desktop" hint="Drag them to move · right-click a widget to remove it">
          <Toggle on={w.enabled === true} onChange={(v) => update((c) => (c.widgets.enabled = v))} />
        </Row>
      </Group>

      <Group label="On your desktop" hint={w.items.length ? "Use Customize to change colours, cities, titles and more." : "Nothing yet — add widgets from the gallery below."}>
        {w.items.map((item) => {
          const kind = WIDGET_KINDS[item.kind];
          if (!kind) return null;
          const opts = Object.entries(kind.options ?? {});
          return (
            <div key={item.id} className="border-b border-black/[0.06] last:border-b-0 dark:border-white/[0.06]">
              <div className="flex min-h-[48px] items-center gap-3 px-4 py-2">
                <div className="min-w-0 flex-1">
                  <div className="font-medium">{kind.name}</div>
                  <div className="text-[11.5px] text-black/45 dark:text-white/45">
                    {sizeName(item.kind, item)}
                    {Array.isArray(item.opts?.media) && item.opts.media.length > 0 ? ` · ${item.opts.media.length} photos & videos` : ""}
                  </div>
                </div>
                {opts.length > 0 && (
                  <Button small onClick={() => setEditing(editing === item.id ? null : item.id)}>
                    {editing === item.id ? "Done" : "Customize"}
                  </Button>
                )}
                <Button small tone="danger" onClick={() => remove(item.id)}>
                  Remove
                </Button>
              </div>
              {editing === item.id && (
                <div className="space-y-2 bg-black/[0.02] px-4 py-3 dark:bg-white/[0.03]">
                  {opts.map(([key, [label, type, def]]) => {
                    const value = item.opts?.[key] ?? def;
                    if (type === "media")
                      return (
                        <MediaPicker
                          key={key}
                          label={label}
                          item={item}
                          onAdd={(names) => editMedia(item.id, (l) => [...l, ...names])}
                          onRemove={(file) => {
                            if (file === "photo") return setOpt(item.id, "photo", "");
                            if (isTauri && !file.startsWith("data:")) invoke("remove_widget_media", { id: item.id, file });
                            editMedia(item.id, (l) => l.filter((f) => f !== file));
                          }}
                        />
                      );
                    return (
                      <div key={key} className="flex items-center justify-between gap-4">
                        <span className="text-[12.5px]">{label}</span>
                        {type === "image" ? (
                          <PhotoPicker
                            hasPhoto={!!value}
                            onPick={async (file) => {
                              const data = await shrinkImage(file);
                              if (isTauri) await invoke("save_widget_photo", { id: item.id, data });
                              setOpt(item.id, key, isTauri ? String(Date.now()) : data);
                            }}
                            onClear={() => setOpt(item.id, key, "")}
                          />
                        ) : type === "toggle" ? (
                          <Toggle on={value !== false} onChange={(v) => setOpt(item.id, key, v)} />
                        ) : type === "text" || type === "date" ? (
                          <input
                            type={type}
                            value={value ?? ""}
                            onChange={(e) => setOpt(item.id, key, e.target.value)}
                            className="h-7 w-48 rounded-md bg-black/[0.05] px-2 outline-none ring-[var(--accent,#007aff)] focus:ring-2 dark:bg-white/[0.08]"
                          />
                        ) : (
                          <select
                            value={value}
                            onChange={(e) => setOpt(item.id, key, e.target.value)}
                            className="h-7 w-48 rounded-md bg-black/[0.05] px-1.5 outline-none dark:bg-white/[0.08]"
                          >
                            {type.map(([v, l]) => (
                              <option key={v} value={v}>
                                {l}
                              </option>
                            ))}
                          </select>
                        )}
                      </div>
                    );
                  })}
                </div>
              )}
            </div>
          );
        })}
      </Group>

      <div className="mb-1.5 px-1 text-[12px] font-semibold text-black/50 dark:text-white/50">Gallery</div>
      <div className="mb-6 grid grid-cols-2 gap-3">
        {Object.entries(WIDGET_KINDS).map(([kind, meta]) => {
          const [ww, wh] = sizeOf(kind);
          const scale = Math.min(260 / ww, 150 / wh);
          return (
            <div key={kind} className="flex flex-col items-center gap-2 rounded-xl bg-white p-3 shadow-[0_0_0_0.5px_rgb(0_0_0/0.08)] dark:bg-[#2b2b2d]">
              <div className="grid h-[150px] w-full place-items-center overflow-hidden rounded-lg bg-gradient-to-br from-[#c9c3f0] to-[#8b8cd8]">
                <div style={{ width: ww * scale, height: wh * scale }}>
                  <div
                    className="pointer-events-none relative origin-top-left overflow-hidden rounded-[24px] text-black shadow-lg dark:text-white"
                    style={{ width: ww, height: wh, transform: `scale(${scale})` }}
                  >
                    <WidgetFace item={{ id: `preview-${kind}`, kind }} config={cfg} />
                  </div>
                </div>
              </div>
              <div className="flex w-full items-center justify-between">
                <div>
                  <div className="text-[13px] font-semibold">{meta.name}</div>
                  <div className="text-[11px] text-black/45 dark:text-white/45">{meta.size}</div>
                </div>
                <Button small tone="primary" onClick={() => add(kind)}>
                  <Plus size={12} /> Add
                </Button>
              </div>
            </div>
          );
        })}
      </div>

      <Group label="Weather" hint="Uses Open-Meteo (free, no account). Only the city name is sent.">
        <Row label="City">
          <form
            className="flex gap-2"
            onSubmit={(e) => {
              e.preventDefault();
              update((c) => (c.widgets.city = city.trim() || null));
            }}
          >
            <input
              value={city}
              onChange={(e) => setCity(e.target.value)}
              placeholder="e.g. Chennai"
              className="h-7 w-44 rounded-md bg-black/[0.05] px-2 outline-none ring-[var(--accent,#007aff)] focus:ring-2 dark:bg-white/[0.08]"
            />
            <Button tone="primary" small>
              Save
            </Button>
          </form>
        </Row>
        <Row label="Fahrenheit">
          <Toggle on={!!w.fahrenheit} onChange={(v) => update((c) => (c.widgets.fahrenheit = v))} />
        </Row>
      </Group>
      <Button onClick={() => update((c) => (c.widgets.items = structuredClone(DEFAULT_CONFIG.widgets.items)))} tone="subtle">
        Reset widgets
      </Button>
    </>
  );
}

/** Scales a picked picture down to at most 1400 px and returns a JPEG data URL. */
async function shrinkImage(file) {
  const url = URL.createObjectURL(file);
  try {
    const img = new Image();
    img.src = url;
    await img.decode();
    const k = Math.min(1, 1400 / Math.max(img.naturalWidth, img.naturalHeight));
    const c = document.createElement("canvas");
    c.width = Math.round(img.naturalWidth * k);
    c.height = Math.round(img.naturalHeight * k);
    c.getContext("2d").drawImage(img, 0, 0, c.width, c.height);
    return c.toDataURL("image/jpeg", 0.88);
  } finally {
    URL.revokeObjectURL(url);
  }
}

/** Photos and videos of a Photo widget: thumbnails (× removes) and "Add photos or videos…". */
function MediaPicker({ label, item, onAdd, onRemove }) {
  const input = useRef(null);
  const [busy, setBusy] = useState(false);
  const files = Array.isArray(item.opts?.media) ? item.opts.media : [];
  const shown = widgetMedia(item, item.opts ?? {});
  const keys = files.length ? files : item.opts?.photo ? ["photo"] : [];
  const add = async () => {
    if (!isTauri) return input.current?.click();
    setBusy(true);
    try {
      const names = await invoke("pick_widget_media", { id: item.id, have: files.length }, []);
      if (names?.length) onAdd(names);
    } finally {
      setBusy(false);
    }
  };
  return (
    <div className="space-y-2 pb-1">
      <div className="flex items-center justify-between gap-4">
        <span className="text-[12.5px]">{label}</span>
        <Button small tone="primary" onClick={add}>
          {busy ? "Adding…" : <><Plus size={12} /> Add photos or videos…</>}
        </Button>
        <input
          ref={input}
          type="file"
          accept="image/*"
          multiple
          className="hidden"
          onChange={async (e) => {
            const picked = [...(e.target.files ?? [])];
            e.target.value = "";
            const urls = await Promise.all(picked.map((f) => shrinkImage(f)));
            if (urls.length) onAdd(urls);
          }}
        />
      </div>
      {shown.length > 0 ? (
        <div className="grid grid-cols-6 gap-1.5">
          {shown.map((m, i) => (
            <div key={m.key + i} className="group relative aspect-square overflow-hidden rounded-lg bg-black/10 dark:bg-white/10">
              {m.video ? (
                <video src={`${m.src}#t=0.5`} muted preload="metadata" className="h-full w-full object-cover" />
              ) : (
                <img src={m.src} alt="" loading="lazy" draggable={false} className="h-full w-full object-cover" />
              )}
              {m.video && (
                <span className="absolute bottom-1 left-1 grid h-4 w-4 place-items-center rounded-full bg-black/55 text-white">
                  <Play size={8} fill="currentColor" strokeWidth={0} className="ml-px" />
                </span>
              )}
              <button
                onClick={() => onRemove(keys[i])}
                aria-label="Remove"
                className="absolute right-1 top-1 grid h-5 w-5 place-items-center rounded-full bg-black/60 text-white opacity-0 transition-opacity group-hover:opacity-100"
              >
                <X size={11} />
              </button>
            </div>
          ))}
        </div>
      ) : (
        <div className="rounded-lg bg-black/[0.03] px-3 py-2.5 text-[11.5px] text-black/50 dark:bg-white/[0.05] dark:text-white/50">
          Shows your wallpaper until you add photos or videos. Pick as many as you like: they play one after another.
        </div>
      )}
    </div>
  );
}

function PhotoPicker({ hasPhoto, onPick, onClear }) {
  const input = useRef(null);
  return (
    <div className="flex gap-2">
      <input
        ref={input}
        type="file"
        accept="image/*"
        className="hidden"
        onChange={(e) => {
          const f = e.target.files?.[0];
          if (f) onPick(f);
          e.target.value = "";
        }}
      />
      <Button small tone="primary" onClick={() => input.current?.click()}>
        {hasPhoto ? "Change picture…" : "Choose picture…"}
      </Button>
      {hasPhoto && (
        <Button small onClick={onClear}>
          Use wallpaper
        </Button>
      )}
    </div>
  );
}

function Stepper({ value, min, max, onChange }) {
  return (
    <div className="flex items-center gap-1">
      <Button small onClick={() => onChange(Math.max(min, value - 1))}>
        <Minus size={12} />
      </Button>
      <span className="w-6 text-center tabular-nums">{value}</span>
      <Button small onClick={() => onChange(Math.min(max, value + 1))}>
        <Plus size={12} />
      </Button>
    </div>
  );
}

const LAB_INFO = {
  widgets: { name: "Desktop widgets", hint: "Clock, calendar, weather, notes and more on your desktop. Arrange them in Settings → Widgets." },
  desktopDock: {
    name: "Dock behind windows",
    hint: "Windows cover the Dock like the desktop (a maximized app hides it). Push the pointer to the bottom edge to bring it up.",
  },
  openApps: { name: "Show open apps in the Dock", hint: "Apps you have open but haven't pinned appear after the divider, like on a Mac." },
  shelfDrop: { name: "Drop files on the island", hint: "Keep files and folders on the island's Shelf. Takes effect after Nortch restarts." },
  minimizeEffect: {
    name: "Minimize into the Dock",
    hint: "Windows pour into their Dock icon like a genie (or shrink into it). Turns off Windows' own minimize animation while on.",
  },
  hideTaskbar: {
    name: "Hide the Windows taskbar",
    hint: "The Dock and its Start button replace it. It comes back when you turn this off or quit Nortch.",
  },
};

/** The newer features: off by default, each switched on here. */
const LAB_GET = {
  widgets: (c) => !!c.widgets?.enabled,
  desktopDock: (c) => c.dock.alwaysOnTop === false,
  openApps: (c) => !!c.dock.showRunning,
  shelfDrop: (c) => !!c.island.shelfDrop,
  minimizeEffect: (c) => !!c.dock.minimizeEffect,
  hideTaskbar: (c) => !!c.dock.hideTaskbar,
};
const LAB_SET = {
  widgets: (c, v) => (c.widgets.enabled = v),
  desktopDock: (c, v) => (c.dock.alwaysOnTop = !v),
  openApps: (c, v) => (c.dock.showRunning = v),
  shelfDrop: (c, v) => (c.island.shelfDrop = v),
  minimizeEffect: (c, v) => (c.dock.minimizeEffect = v),
  hideTaskbar: (c, v) => (c.dock.hideTaskbar = v),
};

function LabsPage({ cfg, update }) {
  return (
    <>
      <Title>New features</Title>
      <div className="mb-5 rounded-xl bg-white p-4 text-[13px] leading-relaxed text-black/65 shadow-[0_0_0_0.5px_rgb(0_0_0/0.08)] dark:bg-[#2b2b2d] dark:text-white/65">
        These are switched off to start with. Turn on <b>one at a time</b>. If Nortch has trouble starting with one of
        them, it switches that one off again by itself the next time it opens.
      </div>
      <Group>
        {Object.entries(LAB_INFO).map(([id, info]) => (
          <Row key={id} label={info.name} hint={info.hint}>
            <div className="flex items-center gap-3">
              {id === "minimizeEffect" && LAB_GET[id](cfg) && (
                <select
                  value={cfg.dock.minimizeStyle === "scale" ? "scale" : "genie"}
                  onChange={(e) => update((c) => (c.dock.minimizeStyle = e.target.value))}
                  className="h-7 rounded-md bg-black/[0.05] px-1.5 outline-none dark:bg-white/[0.08]"
                >
                  <option value="genie">Genie</option>
                  <option value="scale">Scale</option>
                </select>
              )}
              <Toggle on={LAB_GET[id](cfg)} onChange={(v) => update((c) => LAB_SET[id](c, v))} />
            </div>
          </Row>
        ))}
      </Group>
    </>
  );
}

/* ================= dock rows & sheets ================= */

const START_ITEM = { id: "start", name: "Start", icon: "auto", symbol: "windows", target: "nortch:start" };

function rowIcon(app) {
  const m = /^shell:AppsFolder\\(.+)$/i.exec(app.target ?? "");
  if (m) return assetUrl(`/appicon/${encodeURIComponent(m[1])}`);
  return assetUrl(`/icon/${encodeURIComponent(app.id)}`);
}

function DockRow({ app, folders, onRemove, onRename, onMoveToFolder, onChildOut, onChildRemove }) {
  const controls = useDragControls();
  const [openKids, setOpenKids] = useState(false);
  const sep = app.kind === "separator";
  const folder = app.kind === "folder";
  const canFolder = !sep && !folder && !(app.target ?? "").startsWith("nortch:") && folders.length > 0;
  return (
    <Reorder.Item
      value={app}
      dragListener={false}
      dragControls={controls}
      className="relative bg-white dark:bg-[#2b2b2d]"
      whileDrag={{ scale: 1.02, boxShadow: "0 8px 24px rgb(0 0 0 / .18)", zIndex: 10 }}
    >
      <div className="flex h-12 items-center gap-3 px-3">
        <button
          onPointerDown={(e) => controls.start(e)}
          className="cursor-grab touch-none text-black/30 active:cursor-grabbing dark:text-white/30"
          aria-label="Drag to reorder"
        >
          <GripVertical size={16} />
        </button>
        {sep ? (
          <div className="flex flex-1 items-center gap-3 text-black/45 dark:text-white/45">
            <div className="h-6 w-px bg-current" />
            <span>Divider</span>
          </div>
        ) : folder ? (
          <>
            <div className="h-8 w-8 shrink-0">
              <FolderTile children={app.apps ?? []} iconFor={(c) => (isTauri ? rowIcon(c) : null)} />
            </div>
            <input
              value={app.name}
              onChange={(e) => onRename(e.target.value)}
              className="min-w-0 flex-1 rounded bg-transparent px-1 font-medium outline-none ring-[var(--accent,#007aff)] focus:ring-2"
              aria-label="Folder name"
            />
            <button
              onClick={() => setOpenKids((v) => !v)}
              className="flex items-center gap-1 text-[12px] text-black/50 dark:text-white/50"
            >
              {(app.apps ?? []).length} apps
              <ChevronDown size={14} className={`transition-transform ${openKids ? "rotate-180" : ""}`} />
            </button>
          </>
        ) : (
          <>
            <div className="h-8 w-8 shrink-0">
              <RowIcon app={app} />
            </div>
            <div className="min-w-0 flex-1">
              <div className="truncate font-medium">{app.name}</div>
              <div className="truncate text-[11px] text-black/40 dark:text-white/40">{describe(app.target)}</div>
            </div>
            {canFolder && (
              <select
                value=""
                onChange={(e) => e.target.value && onMoveToFolder(e.target.value)}
                className="h-6 max-w-[120px] rounded bg-black/[0.05] px-1 text-[11.5px] outline-none dark:bg-white/[0.08]"
                aria-label="Move to folder"
              >
                <option value="">Move to folder…</option>
                {folders.map((f) => (
                  <option key={f.id} value={f.id}>
                    {f.name}
                  </option>
                ))}
              </select>
            )}
          </>
        )}
        <button
          onClick={onRemove}
          aria-label={`Remove ${app.name ?? "divider"}`}
          className="grid h-6 w-6 shrink-0 place-items-center rounded-full bg-[#ff3b30] text-white opacity-80 transition-opacity hover:opacity-100"
        >
          <Minus size={14} strokeWidth={3} />
        </button>
      </div>
      {folder && openKids && (
        <div className="border-t border-black/[0.05] bg-black/[0.02] py-1 pl-14 pr-3 dark:border-white/[0.05] dark:bg-white/[0.02]">
          {(app.apps ?? []).length === 0 && (
            <div className="py-2 text-[12px] text-black/45 dark:text-white/45">Empty — use "Move to folder…" on an app.</div>
          )}
          {(app.apps ?? []).map((c, ci) => (
            <div key={c.id} className="flex h-10 items-center gap-3">
              <div className="h-7 w-7 shrink-0">
                <RowIcon app={c} />
              </div>
              <div className="min-w-0 flex-1 truncate">{c.name}</div>
              <button onClick={() => onChildOut(ci)} className="text-[11.5px] text-[var(--accent,#007aff)] hover:underline">
                Move out
              </button>
              <button
                onClick={() => onChildRemove(ci)}
                aria-label={`Remove ${c.name}`}
                className="grid h-5 w-5 place-items-center rounded-full bg-[#ff3b30] text-white opacity-80 hover:opacity-100"
              >
                <Minus size={12} strokeWidth={3} />
              </button>
            </div>
          ))}
        </div>
      )}
    </Reorder.Item>
  );
}

function RowIcon({ app }) {
  const [broken, setBroken] = useState(false);
  const system = (app.target ?? "").startsWith("nortch:");
  const src = isTauri && !broken && !system ? rowIcon(app) : null;
  if (src) return <img src={src} alt="" className="h-full w-full object-contain" onError={() => setBroken(true)} draggable={false} />;
  return <DockIcon symbol={app.symbol ?? "app"} />;
}

function describe(target = "") {
  if (target === "nortch:start") return "Opens the Start menu";
  if (target === "nortch:taskview") return "Shows all open windows";
  if (target === "nortch:desktop") return "Shows the desktop";
  if (target === "nortch:library") return "All your apps";
  if (target === "nortch:wifi") return "Wi-Fi networks and internet";
  if (target === "nortch:bluetooth") return "Bluetooth and your devices";
  if (target === "nortch:volume") return "Volume and speaker";
  if (/^shell:AppsFolder\\/i.test(target)) return "Installed app";
  if (/^https?:/i.test(target)) return target.replace(/^https?:\/\//, "");
  if (/[\\/]/.test(target)) return target.split(/[\\/]/).pop();
  return target;
}

function Sheet({ title, onClose, children, width = 520 }) {
  useEffect(() => {
    const onKey = (e) => e.key === "Escape" && onClose();
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [onClose]);
  return (
    <motion.div
      className="fixed inset-0 z-50 flex items-start justify-center bg-black/25 pt-10"
      initial={{ opacity: 0 }}
      animate={{ opacity: 1 }}
      exit={{ opacity: 0 }}
      onMouseDown={(e) => e.target === e.currentTarget && onClose()}
    >
      <motion.div
        initial={{ opacity: 0, y: -16, scale: 0.98 }}
        animate={{ opacity: 1, y: 0, scale: 1 }}
        exit={{ opacity: 0, y: -10, scale: 0.98 }}
        transition={{ type: "spring", stiffness: 420, damping: 34 }}
        className="flex max-h-[80vh] flex-col overflow-hidden rounded-xl bg-white shadow-2xl ring-1 ring-black/10 dark:bg-[#2b2b2d] dark:ring-white/10"
        style={{ width }}
      >
        <div className="flex items-center justify-between border-b border-black/[0.06] px-4 py-3 dark:border-white/[0.08]">
          <div className="text-[14px] font-semibold">{title}</div>
          <button onClick={onClose} aria-label="Close" className="grid h-6 w-6 place-items-center rounded-full hover:bg-black/5 dark:hover:bg-white/10">
            <X size={15} />
          </button>
        </div>
        {children}
      </motion.div>
    </motion.div>
  );
}

const DEMO_APPS = [
  "Calculator", "Camera", "Clock", "Discord", "Google Chrome", "Microsoft Edge", "Microsoft Teams", "Notepad",
  "Paint", "Photos", "PowerPoint", "Settings", "Spotify", "Steam", "Telegram Desktop", "Terminal", "Visual Studio Code",
  "VLC media player", "WhatsApp", "Word", "Xbox", "Zoom",
].map((name) => ({ name, target: `shell:AppsFolder\\${name}`, process: null }));

function AddAppSheet({ inDock, onAdd, onClose }) {
  const [list, setList] = useState(null);
  const [q, setQ] = useState("");
  useEffect(() => {
    invoke("installed_apps", {}, isTauri ? [] : DEMO_APPS).then((l) => setList(l ?? []));
  }, []);
  const have = new Set(inDock.map((a) => (a.target ?? "").toLowerCase()));
  const shown = (list ?? []).filter((a) => a.name.toLowerCase().includes(q.trim().toLowerCase()));

  return (
    <Sheet title="Add an app to the Dock" onClose={onClose}>
      <div className="border-b border-black/[0.06] p-3 dark:border-white/[0.08]">
        <label className="flex h-8 items-center gap-2 rounded-lg bg-black/[0.05] px-2.5 dark:bg-white/[0.08]">
          <Search size={14} className="text-black/40 dark:text-white/40" />
          <input
            autoFocus
            value={q}
            onChange={(e) => setQ(e.target.value)}
            placeholder="Search apps"
            className="flex-1 bg-transparent outline-none placeholder:text-black/35 dark:placeholder:text-white/35"
          />
        </label>
      </div>
      <div className="min-h-[200px] overflow-y-auto">
        {list === null && <div className="p-6 text-center text-black/45 dark:text-white/45">Loading your apps…</div>}
        {list !== null && shown.length === 0 && (
          <div className="p-6 text-center text-black/45 dark:text-white/45">No apps found</div>
        )}
        {shown.map((a) => {
          const added = have.has(a.target.toLowerCase());
          const id = a.target.replace(/^shell:AppsFolder\\/i, "");
          return (
            <div key={a.target} className="flex h-11 items-center gap-3 px-4 hover:bg-black/[0.03] dark:hover:bg-white/[0.04]">
              <div className="h-7 w-7 shrink-0">
                {isTauri ? (
                  <img
                    src={
                      /^shell:AppsFolder\\/i.test(a.target)
                        ? assetUrl(`/appicon/${encodeURIComponent(id)}`)
                        : assetUrl(`/fileicon/${encodeURIComponent(a.target)}?s=64`)
                    }
                    alt=""
                    loading="lazy"
                    className="h-full w-full object-contain"
                    draggable={false}
                  />
                ) : (
                  <DockIcon symbol="app" />
                )}
              </div>
              <div className="min-w-0 flex-1 truncate">{a.name}</div>
              {added ? (
                <span className="text-[12px] text-black/40 dark:text-white/40">In Dock</span>
              ) : (
                <Button
                  tone="primary"
                  small
                  onClick={() =>
                    onAdd({
                      name: a.name,
                      icon: "auto",
                      symbol: "app",
                      target: a.target,
                      ...(a.process ? { process: a.process } : {}),
                    })
                  }
                >
                  Add
                </Button>
              )}
            </div>
          );
        })}
      </div>
    </Sheet>
  );
}

function AddWebSheet({ onAdd, onClose }) {
  const [name, setName] = useState("");
  const [url, setUrl] = useState("https://");
  const valid = name.trim() && /^https?:\/\/[^\s.]+\.[^\s]+/i.test(url.trim());
  return (
    <Sheet title="Add a website to the Dock" onClose={onClose} width={420}>
      <div className="space-y-3 p-4">
        <Field label="Name" value={name} onChange={setName} placeholder="YouTube" autoFocus />
        <Field label="Address" value={url} onChange={setUrl} placeholder="https://www.youtube.com" />
        <div className="flex justify-end gap-2 pt-1">
          <Button onClick={onClose}>Cancel</Button>
          <Button
            tone="primary"
            disabled={!valid}
            onClick={() => {
              onAdd({ name: name.trim(), icon: "auto", symbol: "globe", target: url.trim() });
              onClose();
            }}
          >
            Add
          </Button>
        </div>
      </div>
    </Sheet>
  );
}

/* ================= controls ================= */

function Title({ children }) {
  return <h1 className="mb-5 text-[22px] font-bold tracking-tight">{children}</h1>;
}

function Group({ label, hint, children }) {
  return (
    <section className="mb-6">
      {label && <div className="mb-1.5 px-1 text-[12px] font-semibold text-black/50 dark:text-white/50">{label}</div>}
      <div className="overflow-hidden rounded-xl bg-white shadow-[0_0_0_0.5px_rgb(0_0_0/0.08),0_1px_2px_rgb(0_0_0/0.04)] dark:bg-[#2b2b2d] dark:shadow-[0_0_0_0.5px_rgb(255_255_255/0.08)]">
        {children}
      </div>
      {hint && <div className="mt-1.5 px-1 text-[11.5px] text-black/45 dark:text-white/45">{hint}</div>}
    </section>
  );
}

/** The lyrics of the song playing: where they're from, and what to do when they're wrong or missing. */
function SongLyrics() {
  const [data, setData] = useState(isTauri ? null : { key: "Midnight City Lights\u0001Nortch", status: "found", others: 2, variants: [{ synced: true, source: "LRCLIB" }] });
  const [pasting, setPasting] = useState(false);
  const [text, setText] = useState("");
  const [note, setNote] = useState("");
  useEffect(() => {
    if (!isTauri) return;
    invoke("lyrics_now").then((v) => setData(v ?? null));
    return listenHere("lyrics://update", (v) => setData(v ?? null));
  }, []);
  const key = data?.key ?? "";
  useEffect(() => {
    setPasting(false);
    setText("");
    setNote("");
  }, [key]);
  const [title, artist] = key.split("\u0001");
  const best = data?.variants?.find((v) => v.synced) ?? data?.variants?.[0];
  const what = !title
    ? "Play a song to see its lyrics here"
    : data.status === "loading"
      ? "Looking…"
      : best
        ? `${best.rough ? "Timed for another version of the song, may be a bit early or late" : best.synced ? "Timed lyrics" : "Words only, no timings yet"} · ${best.source === "You" ? "pasted by you" : best.source}`
        : data.status === "instrumental"
          ? "Instrumental"
          : "No lyrics found yet. Nortch looks again when you play it later, or paste them yourself.";
  const fix = (action, words) =>
    invoke("lyrics_fix", { action, text: words ?? null }).then((problem) => {
      setNote(problem ?? "");
      if (!problem) setPasting(false);
    });
  const button = "h-7 shrink-0 rounded-md bg-black/[0.05] px-2.5 text-[12px] font-medium hover:bg-black/[0.09] disabled:opacity-40 dark:bg-white/[0.08] dark:hover:bg-white/[0.14]";
  return (
    <div className="border-b border-black/[0.06] px-4 py-2.5 last:border-b-0 dark:border-white/[0.06]">
      <div className="truncate font-medium">{title ? `Playing now: ${title}${artist ? ` · ${artist}` : ""}` : "Playing now"}</div>
      <div className="text-[11.5px] text-black/45 dark:text-white/45">{what}</div>
      {title && data.status !== "loading" && (
        <div className="mt-2 flex flex-wrap gap-1.5">
          {best && (
            <button className={button} disabled={!data.others && best.source !== "You"} title={data.others ? "" : "There are no others for this song"} onClick={() => fix("next")}>
              Not right, try another
            </button>
          )}
          <button className={button} onClick={() => fix("reset")}>
            Look again
          </button>
          <button className={button} onClick={() => setPasting((p) => !p)}>
            Paste my own
          </button>
        </div>
      )}
      {pasting && (
        <div className="mt-2">
          <textarea
            value={text}
            onChange={(e) => setText(e.target.value)}
            placeholder="Paste the words here. With timings like [00:12.50] they follow the song."
            className="h-28 w-full resize-none rounded-md bg-black/[0.05] p-2 text-[12px] outline-none dark:bg-white/[0.08]"
          />
          <button className={`${button} mt-1`} disabled={text.trim().length < 10} onClick={() => fix("paste", text)}>
            Save for this song
          </button>
        </div>
      )}
      {note && <div className="mt-1.5 text-[11.5px] text-red-500">{note}</div>}
    </div>
  );
}

/** Shows whether the PC clock is off and that Nortch is correcting it with internet time. */
function ClockStatus() {
  const [state, setState] = useState({ checking: true, ms: null });
  const check = () => {
    setState((s) => ({ ...s, checking: true }));
    invoke("network_time_offset", {}, null).then((ms) => setState({ checking: false, ms }));
  };
  useEffect(check, []);
  const { checking, ms } = state;
  let text;
  if (checking) text = "Checking internet time…";
  else if (ms == null) text = "Couldn't reach a time server — using the PC clock";
  else if (Math.abs(ms) < 2000) text = "Your PC clock is correct";
  else {
    const secs = Math.round(Math.abs(ms) / 1000);
    const amount = secs >= 60 ? `${Math.floor(secs / 60)} min ${secs % 60 ? `${secs % 60} s` : ""}`.trim() : `${secs} s`;
    text = `Your PC clock is ${amount} ${ms > 0 ? "slow" : "fast"} — Nortch shows the correct time`;
  }
  return (
    <Row label="Correct time" hint={text}>
      <button
        onClick={check}
        className="h-7 rounded-md bg-black/[0.05] px-3 text-[12px] font-medium hover:bg-black/[0.08] dark:bg-white/[0.08] dark:hover:bg-white/[0.12]"
      >
        Check now
      </button>
    </Row>
  );
}

function Row({ label, hint, children }) {
  return (
    <div className="flex min-h-[48px] items-center justify-between gap-4 border-b border-black/[0.06] px-4 py-2 last:border-b-0 dark:border-white/[0.06]">
      <div>
        <div className="font-medium">{label}</div>
        {hint && <div className="text-[11.5px] text-black/45 dark:text-white/45">{hint}</div>}
      </div>
      {children}
    </div>
  );
}

function Toggle({ on, onChange }) {
  return (
    <button
      role="switch"
      aria-checked={!!on}
      onClick={() => onChange(!on)}
      className={`relative h-[22px] w-[38px] shrink-0 rounded-full transition-colors ${on ? "bg-[#34c759]" : "bg-black/[0.12] dark:bg-white/[0.18]"}`}
    >
      <motion.span
        className="absolute top-[2px] h-[18px] w-[18px] rounded-full bg-white shadow-[0_1px_3px_rgb(0_0_0/0.3)]"
        animate={{ left: on ? 18 : 2 }}
        transition={{ type: "spring", stiffness: 600, damping: 36 }}
      />
    </button>
  );
}

function Slider({ min, max, step, value, onChange, labels }) {
  return (
    <div className="flex w-[260px] items-center gap-2">
      {labels && <span className="text-[11px] text-black/40 dark:text-white/40">{labels[0]}</span>}
      <input
        type="range"
        min={min}
        max={max}
        step={step}
        value={value}
        onChange={(e) => onChange(Number(e.target.value))}
        className="flex-1 accent-[var(--accent,#007aff)]"
      />
      {labels && <span className="text-[11px] text-black/40 dark:text-white/40">{labels[1]}</span>}
    </div>
  );
}

function Button({ children, onClick, tone = "default", small = false, disabled = false }) {
  const tones = {
    default: "bg-white text-black/85 shadow-[0_0_0_0.5px_rgb(0_0_0/0.15),0_1px_2px_rgb(0_0_0/0.06)] hover:bg-black/[0.02] dark:bg-white/[0.1] dark:text-white dark:shadow-none dark:hover:bg-white/[0.14]",
    primary: "bg-[var(--accent,#007aff)] text-white hover:bg-[#0a6fe0]",
    danger: "bg-white text-[#ff3b30] shadow-[0_0_0_0.5px_rgb(0_0_0/0.15)] hover:bg-[#ff3b30]/5 dark:bg-white/[0.1] dark:shadow-none",
    subtle: "text-[var(--accent,#007aff)] hover:underline",
  };
  return (
    <button
      onClick={onClick}
      disabled={disabled}
      className={`inline-flex items-center gap-1.5 rounded-md font-medium transition-colors disabled:opacity-40 ${
        small ? "h-6 px-2.5 text-[12px]" : "h-7 px-3"
      } ${tones[tone]}`}
    >
      {children}
    </button>
  );
}

function Field({ label, value, onChange, placeholder, autoFocus }) {
  return (
    <label className="block">
      <div className="mb-1 text-[12px] font-medium text-black/60 dark:text-white/60">{label}</div>
      <input
        autoFocus={autoFocus}
        value={value}
        onChange={(e) => onChange(e.target.value)}
        placeholder={placeholder}
        className="h-8 w-full rounded-md bg-black/[0.04] px-2.5 outline-none ring-[var(--accent,#007aff)] focus:ring-2 dark:bg-white/[0.08]"
      />
    </label>
  );
}

function ThemeSwatch({ kind, active }) {
  const light = (
    <div className="flex h-full w-full flex-col justify-between bg-gradient-to-br from-[#e9e9ee] to-[#cfd5e2] p-1.5">
      <div className="mx-auto h-2 w-8 rounded-full bg-white shadow" />
      <div className="mx-auto h-3 w-14 rounded bg-white/70" />
    </div>
  );
  const dark = (
    <div className="flex h-full w-full flex-col justify-between bg-gradient-to-br from-[#3a3a40] to-[#18181c] p-1.5">
      <div className="mx-auto h-2 w-8 rounded-full bg-black" />
      <div className="mx-auto h-3 w-14 rounded bg-white/15" />
    </div>
  );
  return (
    <div
      className={`h-[58px] w-[92px] overflow-hidden rounded-lg ring-offset-2 ring-offset-white transition-shadow dark:ring-offset-[#2b2b2d] ${
        active ? "ring-[3px] ring-[var(--accent,#007aff)]" : "ring-1 ring-black/10 dark:ring-white/10"
      }`}
    >
      {kind === "system" ? (
        <div className="relative h-full w-full">
          <div className="absolute inset-0">{light}</div>
          <div className="absolute inset-0 [clip-path:polygon(100%_0,100%_100%,0_100%)]">{dark}</div>
        </div>
      ) : kind === "light" ? (
        light
      ) : (
        dark
      )}
    </div>
  );
}

function slug(s = "app") {
  return s.toLowerCase().replace(/[^a-z0-9]+/g, "-").replace(/^-|-$/g, "") || "app";
}
