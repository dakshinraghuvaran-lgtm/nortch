import { useEffect, useState } from "react";
import { motion } from "framer-motion";
import { LayoutGrid } from "lucide-react";
import DockIcon, { FolderTile } from "./DockIcon";
import { assetUrl, invoke, isTauri } from "../lib/tauri";

/*
 * The island's Apps panel: your apps (the same list as the Dock's, edited in
 * Settings → Apps) in rows that magnify under the pointer like the Mac dock,
 * plus All Apps (the App Library).
 */

const BASE = 46;
const MAX = 1.55;
const RANGE = BASE * 2.4;
const PER_ROW = 7;
const isFile = (icon) => typeof icon === "string" && /[\\/]|\.(png|svg|ico|jpe?g|webp)$/i.test(icon);

export function AppsPanel({ config }) {
  // Your own list for the island (Settings → Dynamic Island), or the Dock's apps.
  const own = Array.isArray(config.island?.apps);
  const apps = (own ? config.island.apps : config.dock?.apps ?? []).filter(
    (a) => a.kind !== "separator" && !/^nortch:(wifi|bluetooth|volume|library|start|taskview|desktop)$/i.test(a.target ?? "")
  );
  const [iconIds, setIconIds] = useState(() => new Set());
  const [ver, setVer] = useState(0);
  useEffect(() => {
    if (!isTauri) return;
    invoke("dock_icons", {}, []).then((ids) => {
      setIconIds(new Set(ids ?? []));
      setVer(Date.now());
    });
  }, [config.dock?.apps]);
  const iconFor = (a) => {
    if (!isTauri) return null;
    if (iconIds.has(a.id) || (!own && isFile(a.icon))) return assetUrl(`/icon/${encodeURIComponent(a.id)}?v=${ver}`);
    if (!own) return null;
    // Apps only on the island have no extracted icon: ask Windows for the app's or file's own.
    const m = /^shell:AppsFolder\\(.+)$/i.exec(a.target ?? "");
    if (m) return assetUrl(`/appicon/${encodeURIComponent(m[1])}`);
    const t = a.target ?? "";
    return t && !/^[a-z][a-z0-9+.-]*:(?!\\)/i.test(t) ? assetUrl(`/fileicon/${encodeURIComponent(t)}?s=96`) : null;
  };

  const items = config.island?.showAllApps === false ? apps : [...apps, { id: "__all", name: "All Apps", all: true }];
  if (!items.length)
    return (
      <div className="grid h-[178px] place-items-center px-6 text-center text-[13px] text-black/50 dark:text-white/55">
        No apps here yet. Add some in Settings → Dynamic Island.
      </div>
    );
  const rows = [];
  for (let i = 0; i < items.length; i += PER_ROW) rows.push(items.slice(i, i + PER_ROW));

  const open = (a, el) => {
    if (a.all || a.kind === "folder") {
      const r = el?.getBoundingClientRect();
      invoke("show_library", {
        folder: a.kind === "folder" ? a.id : null,
        panel: null,
        anchor: r ? { x: r.left, y: r.top, w: r.width, h: r.height } : null,
      });
      return;
    }
    invoke("launch_app", { target: a.target ?? "", args: a.args ?? null, fallback: a.fallback ?? null, process: a.process ?? null });
  };

  return (
    <div className="flex h-[178px] flex-col justify-center gap-1 px-4">
      {rows.slice(0, 2).map((row, ri) => (
        <MagnifyRow key={ri} row={row} iconFor={iconFor} tile={config.dock?.iconStyle !== "original"} onOpen={open} />
      ))}
    </div>
  );
}

function MagnifyRow({ row, iconFor, tile, onOpen }) {
  const [mx, setMx] = useState(null);
  const [hover, setHover] = useState(-1);
  return (
    <div
      className="flex h-[78px] items-end justify-center gap-2"
      onMouseMove={(e) => setMx(e.clientX)}
      onMouseLeave={() => {
        setMx(null);
        setHover(-1);
      }}
    >
      {row.map((a, i) => (
        <AppTile key={a.id} app={a} mx={mx} iconFor={iconFor} tile={tile} onOpen={onOpen} hovered={hover === i} onHover={() => setHover(i)} />
      ))}
    </div>
  );
}

function AppTile({ app, mx, iconFor, tile, onOpen, hovered, onHover }) {
  const [center, setCenter] = useState(null);
  let scale = 1;
  if (mx !== null && center !== null) {
    const d = Math.abs(mx - center);
    if (d < RANGE) scale = 1 + (MAX - 1) * ((1 + Math.cos((Math.PI * d) / RANGE)) / 2);
  }
  return (
    <motion.button
      ref={(el) => {
        if (el && center === null) {
          const r = el.getBoundingClientRect();
          setCenter(r.left + r.width / 2);
        }
      }}
      onMouseEnter={onHover}
      onClick={(e) => onOpen(app, e.currentTarget)}
      animate={{ width: BASE * scale, height: BASE * scale }}
      transition={{ type: "spring", stiffness: 320, damping: 28, mass: 0.6 }}
      whileTap={{ scale: 0.88 }}
      className="relative shrink-0 origin-bottom"
      style={{ width: BASE, height: BASE }}
      title={app.name}
    >
      {hovered && (
        <span className="pointer-events-none absolute -top-5 left-1/2 -translate-x-1/2 whitespace-nowrap rounded-md bg-black/70 px-1.5 py-[1px] text-[10px] font-medium text-white dark:bg-white/85 dark:text-black">
          {app.name}
        </span>
      )}
      {app.all ? (
        <div className="grid h-full w-full place-items-center">
          <div className="grid h-[84%] w-[84%] place-items-center rounded-[23%] bg-gradient-to-b from-[#e9e9ee] to-[#c7c7cc] text-black/60 shadow">
            <LayoutGrid size="50%" />
          </div>
        </div>
      ) : app.kind === "folder" ? (
        <FolderTile children={app.apps} iconFor={iconFor} />
      ) : (
        <DockIcon src={iconFor(app)} tile={tile} symbol={app.symbol ?? (isFile(app.icon) || app.icon === "auto" ? "app" : app.icon)} />
      )}
    </motion.button>
  );
}
