import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { AnimatePresence, motion } from "framer-motion";
import { ChevronLeft, Search, X } from "lucide-react";
import { GlassBackdrop } from "./GlassBackdrop";
import DockIcon from "./DockIcon";
import ControlPanel from "./ControlPanels";
import { assetUrl, invoke, isTauri, listenHere } from "../lib/tauri";

/*
 * App Library (full-screen, like iPhone's App Library / the Mac's Launchpad):
 * every installed app, grouped into folders by category, with search.
 * The same window shows a dock folder's apps as a grid above its icon.
 * Opens with a zoom out of the dock icon, closes back into it.
 */

const SPRING = { type: "spring", stiffness: 380, damping: 34 };

const CATEGORIES = [
  ["Social", /whatsapp|telegram|discord|instagram|facebook|messenger|signal|skype|slack|teams|zoom|snapchat|^x$|twitter|threads|linkedin|wechat|^line$/i],
  ["Browsers", /chrome|edge|firefox|opera|brave|vivaldi|safari|arc\b|tor browser/i],
  ["Entertainment", /spotify|netflix|vlc|media player|music|movies|\btv\b|youtube|prime video|disney|hulu|itunes|apple music|plex|audible|podcast|twitch/i],
  ["Productivity", /word|excel|powerpoint|onenote|outlook|notion|obsidian|evernote|acrobat|pdf|mail|calendar|to ?do|office|onedrive|google drive|dropbox|notepad|sticky|todoist|trello|teams/i],
  ["Creativity", /photoshop|illustrator|premiere|after effects|lightroom|paint|canva|figma|blender|capcut|clipchamp|davinci|obs\b|krita|gimp|inkscape|audacity|photos|camera|snip|lens/i],
  ["Developer", /visual studio|vs ?code|\bcode\b|git|terminal|powershell|python|node|android studio|intellij|pycharm|webstorm|docker|command prompt|wsl|ubuntu|postman|sublime|cursor|claude|chatgpt|copilot/i],
  ["Games", /steam|epic games|xbox|game|minecraft|roblox|riot|valorant|league|battle\.net|ea app|ubisoft|gog|solitaire|fortnite/i],
  ["Utilities", /settings|calculator|clock|alarm|control panel|task manager|explorer|store|security|defender|recorder|maps|weather|remote|feedback|tips|get help|cleanup|7-zip|winrar|update|backup|vpn|nvidia|amd|intel|realtek|logitech|dell|hp |lenovo|asus/i],
];

function categorize(apps) {
  const groups = new Map(CATEGORIES.map(([name]) => [name, []]));
  groups.set("Other", []);
  for (const a of apps) {
    const hit = CATEGORIES.find(([, re]) => re.test(a.name));
    groups.get(hit ? hit[0] : "Other").push(a);
  }
  return [...groups.entries()].filter(([, list]) => list.length).map(([name, list]) => ({ name, apps: list }));
}

const idOf = (target = "") => target.replace(/^shell:AppsFolder\\/i, "");

export default function Library({ config, theme }) {
  const [state, setState] = useState(
    isTauri ? null : { folder: null, panel: new URLSearchParams(location.search).get("panel"), anchor: null }
  );
  const [apps, setApps] = useState(null);
  const [query, setQuery] = useState("");
  const [category, setCategory] = useState(null);
  const searchRef = useRef(null);

  // Opened by Rust (dock button, tray, dock folder).
  useEffect(() => {
    const open = (p) => {
      setQuery("");
      setCategory(null);
      setState({ folder: p?.folder ?? null, panel: p?.panel ?? null, anchor: p?.anchor ?? null });
    };
    // First open: the window was just made, so ask what to show.
    if (isTauri) invoke("library_ready", {}, null).then((p) => p !== null && p !== undefined && open(p));
    return listenHere("library://open", open);
  }, []);

  // Load the app list the first time the library is actually opened (not at startup).
  useEffect(() => {
    if (state && !state.closing && apps === null) invoke("installed_apps", {}, DEMO_APPS).then((l) => setApps(l ?? []));
  }, [state, apps]);

  const close = useCallback(() => setState((s) => (s ? { ...s, closing: true } : s)), []);

  // Close when another window takes the focus — but not in the first moments
  // after opening, while Windows is still handing the focus over.
  const openedAt = useRef(0);
  useEffect(() => {
    if (state && !state.closing) openedAt.current = Date.now();
  }, [state]);
  useEffect(() => {
    if (!isTauri) return;
    let un = () => {};
    let timer = 0;
    import("@tauri-apps/api/window").then(({ getCurrentWindow }) =>
      getCurrentWindow()
        .onFocusChanged(({ payload: focused }) => {
          clearTimeout(timer);
          if (focused || Date.now() - openedAt.current < 1200) return;
          timer = setTimeout(close, 200);
        })
        .then((u) => (un = u))
    );
    return () => {
      clearTimeout(timer);
      un();
    };
  }, [close]);

  useEffect(() => {
    const onKey = (e) => {
      if (e.key === "Escape") {
        if (category) setCategory(null);
        else close();
      } else if (!state?.folder && e.key.length === 1 && document.activeElement !== searchRef.current) {
        searchRef.current?.focus();
      }
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [category, close, state?.folder]);

  const launch = (app) => {
    invoke("launch_app", { target: app.target, args: app.args ?? null, fallback: app.fallback ?? null, process: app.process ?? null });
    close();
  };

  const folder = state?.folder ? config.dock?.apps?.find((a) => a.id === state.folder) : null;
  const anchor = state?.anchor;
  const origin = anchor ? `${anchor.x + anchor.w / 2}px ${anchor.y + anchor.h / 2}px` : "50% 100%";
  const visible = state && !state.closing;

  return (
    <AnimatePresence onExitComplete={() => isTauri && invoke("hide_library")}>
      {visible && (
        <motion.div
          key="library"
          className="fixed inset-0 select-none text-black dark:text-white"
          initial={{ opacity: 0 }}
          animate={{ opacity: 1 }}
          exit={{ opacity: 0, transition: { duration: 0.22 } }}
          transition={{ duration: 0.2 }}
          onMouseDown={(e) => e.target === e.currentTarget && close()}
        >
          {/* The full App Library blurs the screen; folders and panels just float above the dock. */}
          {!folder && !state.panel && (
            <div className="pointer-events-none absolute inset-0 overflow-hidden">
              <GlassBackdrop />
              <div className={`absolute inset-0 backdrop-blur-xl ${theme === "dark" ? "bg-black/45" : "bg-white/40"}`} />
            </div>
          )}

          {state.panel ? (
            <ControlPanel kind={state.panel} anchor={anchor} onClose={close} />
          ) : folder ? (
            <FolderView folder={folder} anchor={anchor} origin={origin} onLaunch={launch} onClose={close} />
          ) : (
            <motion.div
              className="absolute inset-0 flex flex-col items-center overflow-y-auto px-10 pb-16 pt-14"
              style={{ transformOrigin: origin }}
              initial={{ scale: 0.3, opacity: 0 }}
              animate={{ scale: 1, opacity: 1, transition: SPRING }}
              exit={{ scale: 0.3, opacity: 0, transition: { duration: 0.22, ease: [0.4, 0, 1, 1] } }}
              onMouseDown={(e) => e.target === e.currentTarget && close()}
            >
              <label className="mb-9 flex h-10 w-[420px] max-w-full items-center gap-2 rounded-xl bg-black/[0.08] px-3 ring-1 ring-black/[0.06] backdrop-blur dark:bg-white/[0.12] dark:ring-white/10">
                <Search size={16} className="opacity-50" />
                <input
                  ref={searchRef}
                  autoFocus
                  value={query}
                  onChange={(e) => {
                    setQuery(e.target.value);
                    setCategory(null);
                  }}
                  onKeyDown={(e) => {
                    if (e.key === "Enter") {
                      const first = (apps ?? []).find((a) => a.name.toLowerCase().includes(query.trim().toLowerCase()));
                      if (first && query.trim()) launch(first);
                    }
                  }}
                  placeholder="App Library"
                  className="flex-1 bg-transparent text-[15px] outline-none placeholder:text-black/40 dark:placeholder:text-white/45"
                />
                {query && (
                  <button onClick={() => setQuery("")} className="opacity-50 hover:opacity-80" aria-label="Clear">
                    <X size={15} />
                  </button>
                )}
              </label>

              {apps === null ? (
                <div className="mt-20 text-[14px] opacity-60">Loading your apps…</div>
              ) : apps.length === 0 ? (
                <div className="mt-20 flex flex-col items-center gap-3 text-center text-[14px]">
                  <div className="opacity-70">Couldn't load your apps.</div>
                  <button
                    onClick={() => {
                      setApps(null);
                      invoke("installed_apps", { refresh: true }, []).then((l) => setApps(l ?? []));
                    }}
                    className="rounded-full bg-black/10 px-4 py-1.5 font-semibold hover:bg-black/15 dark:bg-white/15 dark:hover:bg-white/25"
                  >
                    Try again
                  </button>
                </div>
              ) : query.trim() ? (
                <AppGrid apps={apps.filter((a) => a.name.toLowerCase().includes(query.trim().toLowerCase()))} onLaunch={launch} />
              ) : (
                <Categories apps={apps} onLaunch={launch} onOpen={setCategory} />
              )}
            </motion.div>
          )}

          <AnimatePresence>
            {category && !folder && (
              <CategorySheet category={category} onLaunch={launch} onBack={() => setCategory(null)} />
            )}
          </AnimatePresence>
        </motion.div>
      )}
    </AnimatePresence>
  );
}

/* ---------------- pieces ---------------- */

function AppIcon({ app, size }) {
  const [broken, setBroken] = useState(false);
  const id = idOf(app.target);
  const store = /^shell:AppsFolder\\/i.test(app.target ?? "");
  const file = /^[a-z]:\\/i.test(app.target ?? "");
  if (isTauri && !broken && (store || file)) {
    return (
      <img
        src={
          store
            ? assetUrl(`/appicon/${encodeURIComponent(id)}`)
            : assetUrl(`/fileicon/${encodeURIComponent(app.target)}?s=128`)
        }
        alt=""
        loading="lazy"
        draggable={false}
        onError={() => setBroken(true)}
        className="object-contain drop-shadow-[0_4px_8px_rgb(0_0_0/0.25)]"
        style={{ width: size, height: size }}
      />
    );
  }
  return (
    <div style={{ width: size, height: size }}>
      <DockIcon symbol={app.symbol ?? symbolFor(app.name)} />
    </div>
  );
}

function AppButton({ app, onLaunch, size = 64, label = true }) {
  return (
    <motion.button
      onClick={() => onLaunch(app)}
      whileHover={{ scale: 1.06 }}
      whileTap={{ scale: 0.9 }}
      transition={SPRING}
      className="flex flex-col items-center gap-1.5 outline-none"
      title={app.name}
    >
      <AppIcon app={app} size={size} />
      {label && <span className="line-clamp-1 w-[96px] text-center text-[12px] font-medium drop-shadow-sm">{app.name}</span>}
    </motion.button>
  );
}

function Categories({ apps, onLaunch, onOpen }) {
  const groups = useMemo(() => categorize(apps), [apps]);
  return (
    <div className="grid w-full max-w-[1000px] grid-cols-[repeat(auto-fill,minmax(210px,1fr))] gap-x-8 gap-y-7">
      {groups.map((g, gi) => (
        <motion.div
          key={g.name}
          initial={{ opacity: 0, y: 24, scale: 0.94 }}
          animate={{ opacity: 1, y: 0, scale: 1, transition: { ...SPRING, delay: 0.03 * gi } }}
          className="flex flex-col items-center"
        >
          <div className="grid aspect-square w-full grid-cols-2 grid-rows-2 gap-3 rounded-[28px] bg-black/[0.07] p-4 ring-1 ring-black/[0.05] backdrop-blur dark:bg-white/[0.1] dark:ring-white/10">
            {g.apps.slice(0, g.apps.length > 4 ? 3 : 4).map((a) => (
              <div key={a.target} className="grid place-items-center">
                <AppButton app={a} onLaunch={onLaunch} size={68} label={false} />
              </div>
            ))}
            {g.apps.length > 4 && (
              <button
                onClick={() => onOpen(g)}
                className="grid grid-cols-2 grid-rows-2 gap-1.5 rounded-2xl p-2 transition-colors hover:bg-black/5 dark:hover:bg-white/10"
                title={`All ${g.name}`}
              >
                {g.apps.slice(3, 7).map((a) => (
                  <div key={a.target} className="grid place-items-center">
                    <AppIcon app={a} size={28} />
                  </div>
                ))}
              </button>
            )}
          </div>
          <button onClick={() => onOpen(g)} className="mt-2 text-[13px] font-semibold drop-shadow-sm hover:underline">
            {g.name}
          </button>
        </motion.div>
      ))}
    </div>
  );
}

function AppGrid({ apps, onLaunch }) {
  if (!apps.length) return <div className="mt-16 text-[14px] opacity-60">No apps match</div>;
  return (
    <div className="grid w-full max-w-[1000px] grid-cols-[repeat(auto-fill,minmax(104px,1fr))] gap-x-4 gap-y-6">
      {apps.map((a, i) => (
        <motion.div
          key={a.target}
          initial={{ opacity: 0, scale: 0.8 }}
          animate={{ opacity: 1, scale: 1, transition: { ...SPRING, delay: Math.min(i, 30) * 0.01 } }}
          className="flex justify-center"
        >
          <AppButton app={a} onLaunch={onLaunch} />
        </motion.div>
      ))}
    </div>
  );
}

function CategorySheet({ category, onLaunch, onBack }) {
  return (
    <motion.div
      className="absolute inset-0 flex items-center justify-center p-10"
      initial={{ opacity: 0 }}
      animate={{ opacity: 1 }}
      exit={{ opacity: 0 }}
      onMouseDown={(e) => e.target === e.currentTarget && onBack()}
    >
      <motion.div
        initial={{ scale: 0.85, y: 20 }}
        animate={{ scale: 1, y: 0, transition: SPRING }}
        exit={{ scale: 0.9, opacity: 0 }}
        className="max-h-full w-[760px] max-w-full overflow-y-auto rounded-[32px] bg-white/70 p-7 shadow-2xl ring-1 ring-black/10 backdrop-blur-2xl dark:bg-[#1c1c1e]/80 dark:ring-white/10"
      >
        <div className="mb-6 flex items-center gap-2">
          <button onClick={onBack} className="grid h-8 w-8 place-items-center rounded-full hover:bg-black/5 dark:hover:bg-white/10" aria-label="Back">
            <ChevronLeft size={20} />
          </button>
          <div className="text-[22px] font-bold">{category.name}</div>
        </div>
        <AppGrid apps={category.apps} onLaunch={onLaunch} />
      </motion.div>
    </motion.div>
  );
}

/** A dock folder, opened as a grid above its icon (like a Mac Stack / iPhone folder). */
function FolderView({ folder, anchor, origin, onLaunch, onClose }) {
  const apps = folder.apps ?? [];
  const cols = Math.min(4, Math.max(2, Math.ceil(Math.sqrt(apps.length))));
  const width = cols * 104 + 48;
  const left = anchor ? Math.max(16, Math.min(window.innerWidth - width - 16, anchor.x + anchor.w / 2 - width / 2)) : undefined;
  const bottom = anchor ? window.innerHeight - anchor.y + 18 : 120;
  return (
    <motion.div
      className="absolute rounded-[30px] bg-white/70 p-6 shadow-2xl ring-1 ring-black/10 backdrop-blur-2xl dark:bg-[#1c1c1e]/80 dark:ring-white/10"
      style={{ width, left, bottom, transformOrigin: anchor ? `${anchor.x + anchor.w / 2 - (left ?? 0)}px 110%` : "50% 100%", ...(left === undefined && { left: "50%", x: "-50%" }) }}
      initial={{ scale: 0.2, opacity: 0, y: 30 }}
      animate={{ scale: 1, opacity: 1, y: 0, transition: SPRING }}
      exit={{ scale: 0.2, opacity: 0, y: 30, transition: { duration: 0.2, ease: [0.4, 0, 1, 1] } }}
      data-origin={origin}
    >
      <div className="mb-4 flex items-center justify-between">
        <div className="text-[18px] font-bold">{folder.name}</div>
        <button onClick={onClose} aria-label="Close" className="grid h-7 w-7 place-items-center rounded-full hover:bg-black/5 dark:hover:bg-white/10">
          <X size={16} />
        </button>
      </div>
      {apps.length ? (
        <div className="grid gap-y-5" style={{ gridTemplateColumns: `repeat(${cols}, minmax(0, 1fr))` }}>
          {apps.map((a, i) => (
            <motion.div
              key={a.id}
              initial={{ opacity: 0, scale: 0.6 }}
              animate={{ opacity: 1, scale: 1, transition: { ...SPRING, delay: i * 0.02 } }}
              className="flex justify-center"
            >
              <FolderApp app={a} onLaunch={onLaunch} />
            </motion.div>
          ))}
        </div>
      ) : (
        <div className="py-6 text-center text-[13px] opacity-60">
          This folder is empty. Right-click an app in the Dock → Move to Folder.
        </div>
      )}
    </motion.div>
  );
}

function FolderApp({ app, onLaunch }) {
  const [broken, setBroken] = useState(false);
  const src = isTauri && !broken ? assetUrl(`/icon/${encodeURIComponent(app.id)}`) : null;
  return (
    <motion.button
      onClick={() => onLaunch(app)}
      whileHover={{ scale: 1.06 }}
      whileTap={{ scale: 0.9 }}
      transition={SPRING}
      className="flex flex-col items-center gap-1.5 outline-none"
      title={app.name}
    >
      <div className="h-16 w-16">
        {src ? (
          <img src={src} alt="" draggable={false} onError={() => setBroken(true)} className="h-full w-full object-contain drop-shadow-md" />
        ) : (
          <DockIcon symbol={app.symbol ?? "app"} />
        )}
      </div>
      <span className="line-clamp-1 w-[92px] text-center text-[12px] font-medium">{app.name}</span>
    </motion.button>
  );
}

function symbolFor(name = "") {
  const n = name.toLowerCase();
  if (/chrome|edge|firefox|browser|opera|brave/.test(n)) return "globe";
  if (/music|spotify/.test(n)) return "music";
  if (/whatsapp|telegram|discord|chat|teams|message/.test(n)) return "chat";
  if (/camera|photo|paint|image/.test(n)) return "image";
  if (/code|studio|terminal|powershell/.test(n)) return "code";
  if (/setting|control/.test(n)) return "settings";
  if (/calc/.test(n)) return "calc";
  if (/note|word|onenote/.test(n)) return "notes";
  if (/mail|outlook/.test(n)) return "mail";
  if (/game|steam|xbox/.test(n)) return "game";
  if (/video|vlc|movie|tv|zoom/.test(n)) return "video";
  return "app";
}

const DEMO_APPS = [
  "Calculator", "Camera", "Clock", "Discord", "Google Chrome", "Microsoft Edge", "Firefox", "Microsoft Teams", "Notepad",
  "Paint", "Photos", "PowerPoint", "Word", "Excel", "Outlook", "Settings", "Spotify", "Steam", "Telegram Desktop",
  "Terminal", "Visual Studio Code", "VLC media player", "WhatsApp", "Xbox", "Zoom", "Netflix", "Canva", "Claude",
  "Minecraft Launcher", "Notion", "OBS Studio", "Task Manager", "Snipping Tool", "Microsoft Store",
].map((name) => ({ name, target: `shell:AppsFolder\\${name}`, process: null }));
