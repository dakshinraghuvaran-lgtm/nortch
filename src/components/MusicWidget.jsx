import { useCallback, useEffect, useLayoutEffect, useMemo, useRef, useState } from "react";
import { AnimatePresence, motion } from "framer-motion";
import {
  AudioLines,
  Disc3,
  FolderOpen,
  Globe,
  ListMusic,
  MicVocal,
  Minimize2,
  MoreHorizontal,
  Music2,
  RefreshCw,
  Repeat,
  Repeat1,
  Search,
  Shuffle,
  Sparkles,
  Trash2,
  X,
} from "lucide-react";
import { Dots, FluidArt, Marquee, PlayPause, Scrubber, SkipButton, SyncedLines, trackKey } from "./IslandMedia";
import { mmss, useNowPlaying } from "../hooks/useNowPlaying";
import { lyricsScriptOf, useLyrics } from "../hooks/useLyrics";
import { useArtColor } from "../hooks/useArtColor";
import { useClock } from "../hooks/useClock";
import { assetUrl, invoke, isTauri, listenHere } from "../lib/tauri";
import { useExtraHit, useWidgetCtx } from "../lib/widgetLayer";
import { Label, MenuRow, Popover, Segmented, Switch } from "./WidgetMenu";

/*
 * The Music widget. Its ••• menu picks where the music comes from (whatever's
 * playing, Spotify, Apple Music, a browser, or your own music files played by
 * Nortch), its size (Small, Medium, Large, or Desktop: the whole desktop becomes
 * the player, with a big clock and lyrics that fly in), the look of the cover
 * (album art, or a vinyl record that slides out and spins while playing),
 * lyrics, and whether the music also shows in the Dynamic Island.
 */

export const MUSIC_SIZES = [
  ["small", "Small"],
  ["medium", "Medium"],
  ["large", "Large"],
  ["desktop", "Desktop"],
];
export const MUSIC_STYLES = [
  ["art", "Album art"],
  ["vinyl", "Vinyl"],
];

const SOURCES = [
  { id: "auto", name: "Auto", hint: "Whatever's playing", Icon: Sparkles, color: "linear-gradient(135deg,#8e8cff,#ff6fae)" },
  { id: "spotify", name: "Spotify", Icon: AudioLines, color: "#1DB954" },
  { id: "applemusic", name: "Apple Music", Icon: Music2, color: "#FA2D48" },
  { id: "browser", name: "Browser", hint: "YouTube, YouTube Music…", Icon: Globe, color: "#3b82f6" },
  { id: "local", name: "My music files", hint: "Played by Nortch", Icon: FolderOpen, color: "#a78bfa" },
];
const sourceInfo = (id) => SOURCES.find((s) => s.id === id) ?? SOURCES[0];

const saveMusic = (config, patch) => invoke("save_config", { config: { ...config, music: { ...(config.music ?? {}), ...patch } } });

/* ================= library (your own music) ================= */

const DEMO_LIB = {
  folder: "C:\\Users\\you\\Music",
  tracks: [
    { id: "d1", title: "Golden Hour", artist: "Ocean Avenue", album: "Coast", durationMs: 187000, modified: 3 },
    { id: "d2", title: "Glass Garden", artist: "Lumen", album: "Prism", durationMs: 243000, modified: 2 },
    { id: "d3", title: "Midnight City Lights", artist: "Nova Arcade", album: "Neon", durationMs: 214000, modified: 1 },
    { id: "d4", title: "Nilave Nee Engae", artist: "Mellisai", album: "Iravu", durationMs: 262000, modified: 4 },
  ],
};

export function useLibrary(active) {
  const [lib, setLib] = useState(null);
  const [loading, setLoading] = useState(false);
  const load = useCallback(async (rescan = false) => {
    setLoading(true);
    const v = await invoke("music_library", { rescan }, isTauri ? null : DEMO_LIB);
    if (v) setLib(v);
    setLoading(false);
  }, []);
  useEffect(() => {
    if (active) load(false);
  }, [active, load]);
  useEffect(() => (active ? listenHere("music://library", () => load(false)) : undefined), [active, load]);
  return { lib, loading, reload: () => load(true) };
}

const folderName = (config) => {
  const f = config.music?.folder?.trim();
  return f ? f.split(/[\\/]/).filter(Boolean).pop() : "Music";
};

/* ================= vinyl ================= */

const GROOVES =
  "radial-gradient(circle at 50% 50%, transparent 0 19%, rgb(255 255 255 / 0.06) 19.4% 20%, transparent 20.5% 100%), repeating-radial-gradient(circle at 50% 50%, #141414 0 1.6px, #1f1f1f 1.6px 3.2px)";
const SHEEN =
  "conic-gradient(from 20deg, transparent 0 9%, rgb(255 255 255 / 0.16) 13%, transparent 20% 52%, rgb(255 255 255 / 0.11) 60%, transparent 68% 100%)";

function Sleeve({ art, size, radius = 12, k }) {
  return (
    <div
      className="relative z-10 shrink-0 overflow-hidden shadow-[0_10px_30px_-8px_rgb(0_0_0/0.6)]"
      style={{ width: size, height: size, borderRadius: radius }}
    >
      <AnimatePresence initial={false}>
        <motion.div
          key={k + (art ?? "")}
          className="absolute inset-0"
          initial={{ opacity: 0, scale: 1.2 }}
          animate={{ opacity: 1, scale: 1 }}
          exit={{ opacity: 0 }}
          transition={{ type: "spring", stiffness: 220, damping: 26 }}
        >
          {art ? (
            <img src={art} alt="" draggable={false} className="h-full w-full object-cover" />
          ) : (
            <div className="grid h-full w-full place-items-center bg-gradient-to-br from-[#ff5f6d] to-[#845ec2] text-white/90">
              <Music2 size={size * 0.38} strokeWidth={1.6} />
            </div>
          )}
        </motion.div>
      </AnimatePresence>
      <div className="pointer-events-none absolute inset-0 rounded-[inherit] bg-gradient-to-br from-white/15 via-transparent to-black/10 ring-1 ring-inset ring-white/10" />
    </div>
  );
}

export function Record({ art, playing }) {
  return (
    <div className="relative h-full w-full rounded-full shadow-[0_10px_30px_-6px_rgb(0_0_0/0.7)]">
      <div className={`vinyl-spin absolute inset-0 rounded-full ${playing ? "" : "vinyl-paused"}`} style={{ background: GROOVES }}>
        <div className="absolute left-1/2 top-1/2 h-[38%] w-[38%] -translate-x-1/2 -translate-y-1/2 overflow-hidden rounded-full ring-[3px] ring-black/50">
          {art ? (
            <img src={art} alt="" draggable={false} className="h-full w-full object-cover" />
          ) : (
            <div className="h-full w-full bg-gradient-to-br from-[#ff5f6d] to-[#845ec2]" />
          )}
        </div>
        <div className="absolute left-1/2 top-1/2 h-[5%] w-[5%] -translate-x-1/2 -translate-y-1/2 rounded-full bg-[#0b0b0b] ring-1 ring-white/20" />
      </div>
      <div className="pointer-events-none absolute inset-0 rounded-full" style={{ background: SHEEN }} />
      <div className="pointer-events-none absolute inset-0 rounded-full ring-1 ring-inset ring-white/10" />
    </div>
  );
}

/** The cover: album art, or the sleeve with a record sliding out and spinning while playing. */
export function Cover({ media, style, size, radius = 12, slide = 0.4 }) {
  const art = media?.artUrl ?? null;
  const k = trackKey(media);
  if (style !== "vinyl") {
    return (
      <motion.div animate={{ scale: media?.playing === false ? 0.94 : 1 }} transition={{ type: "spring", stiffness: 260, damping: 24 }}>
        <Sleeve art={art} size={size} radius={radius} k={k} />
      </motion.div>
    );
  }
  const rec = size * 0.94;
  const out = !!media?.playing;
  return (
    <div className="relative shrink-0" style={{ width: size * (1 + slide), height: size }}>
      <motion.div
        className="absolute"
        style={{ width: rec, height: rec, left: (size - rec) / 2, top: (size - rec) / 2 }}
        initial={false}
        animate={{ x: out ? size * slide : size * 0.05, rotate: out ? 0 : -8 }}
        transition={{ type: "spring", stiffness: 90, damping: 15 }}
      >
        <Record art={art} playing={out} />
      </motion.div>
      <Sleeve art={art} size={size} radius={radius} k={k} />
    </div>
  );
}

/* ================= menu & song list (open over the desktop) ================= */


function MusicMenu({ config, opts, itemId, onClose, onSongs }) {
  const ctx = useWidgetCtx();
  const music = config.music ?? {};
  const source = music.source ?? "auto";
  const repeat = music.repeat ?? "all";
  const setOpt = (patch) => ctx.update(itemId, patch);
  return (
    <div className="overflow-y-auto p-1.5 [scrollbar-width:none]">
      <Label>Music source</Label>
      {SOURCES.map((s) => (
        <MenuRow
          key={s.id}
          Icon={s.Icon}
          color={s.color}
          label={s.name}
          hint={s.hint}
          check={source === s.id}
          onClick={() => saveMusic(config, { source: s.id })}
        />
      ))}
      {source === "local" && (
        <div className="ml-3 border-l border-white/10 pl-1.5">
          <MenuRow Icon={ListMusic} label="Songs…" chevron onClick={onSongs} />
          <MenuRow Icon={FolderOpen} label="Choose music folder…" hint={folderName(config)} onClick={() => invoke("music_pick_folder")} />
          <MenuRow Icon={Shuffle} label="Shuffle" right={<Switch on={!!music.shuffle} />} onClick={() => saveMusic(config, { shuffle: !music.shuffle })} />
          <MenuRow
            Icon={repeat === "one" ? Repeat1 : Repeat}
            label="Repeat"
            right={<span className="text-[12px] text-white/55">{{ off: "Off", all: "All songs", one: "This song" }[repeat]}</span>}
            onClick={() => saveMusic(config, { repeat: { off: "all", all: "one", one: "off" }[repeat] ?? "all" })}
          />
        </div>
      )}
      <Label>Size</Label>
      <div className="px-1.5">
        <Segmented
          value={opts.size}
          choices={MUSIC_SIZES}
          onChange={(v) => {
            setOpt({ size: v });
            onClose();
          }}
        />
      </div>
      <Label>Cover</Label>
      <div className="px-1.5 pb-1">
        <Segmented value={opts.style} choices={MUSIC_STYLES} onChange={(v) => setOpt({ style: v })} />
      </div>
      <div className="mt-1.5 border-t border-white/10 pt-1.5">
        <MenuRow Icon={MicVocal} label="Lyrics" right={<Switch on={opts.lyrics !== false} />} onClick={() => setOpt({ lyrics: opts.lyrics === false })} />
        <MenuRow
          Icon={Disc3}
          label="Show in the Dynamic Island"
          right={<Switch on={music.inIsland !== false} />}
          onClick={() => saveMusic(config, { inIsland: music.inIsland === false })}
        />
        <MenuRow
          Icon={Trash2}
          label="Remove widget"
          danger
          onClick={() => {
            ctx.remove(itemId);
            onClose();
          }}
        />
      </div>
    </div>
  );
}

function SongList({ config, media, onClose }) {
  const { lib, loading, reload } = useLibrary(true);
  const [q, setQ] = useState("");
  const [sort, setSort] = useState("title");
  const tracks = lib?.tracks ?? [];
  const list = useMemo(() => {
    const needle = q.trim().toLowerCase();
    let l = needle
      ? tracks.filter((t) => `${t.title} ${t.artist} ${t.album}`.toLowerCase().includes(needle))
      : tracks.slice();
    if (sort === "artist") l.sort((a, b) => (a.artist || "~").localeCompare(b.artist || "~") || a.album.localeCompare(b.album) || a.track - b.track);
    else if (sort === "album") l.sort((a, b) => (a.album || "~").localeCompare(b.album || "~") || a.track - b.track || a.title.localeCompare(b.title));
    else if (sort === "recent") l.sort((a, b) => b.modified - a.modified);
    return l;
  }, [tracks, q, sort]);
  const shown = list.slice(0, 400);
  const local = media?.sourceId === "nortch.local";
  const play = (t) => {
    if ((config.music?.source ?? "auto") !== "local" && config.music?.source !== "auto") saveMusic(config, { source: "local" });
    invoke("local_control", { action: "play", id: t.id });
  };
  return (
    <div className="flex min-h-0 flex-1 flex-col">
      <div className="flex items-center gap-2 px-3.5 pb-2 pt-3">
        <div className="min-w-0 flex-1">
          <div className="text-[15px] font-bold">My music</div>
          <div className="truncate text-[11px] text-white/50">
            {loading && !tracks.length ? "Reading your music…" : `${tracks.length} songs · ${folderName(config)}`}
          </div>
        </div>
        <button onClick={reload} title="Look for new songs" className="grid h-7 w-7 place-items-center rounded-full bg-white/10 hover:bg-white/20">
          <RefreshCw size={13} className={loading ? "animate-spin" : ""} />
        </button>
        <button onClick={() => invoke("music_pick_folder")} title="Choose music folder" className="grid h-7 w-7 place-items-center rounded-full bg-white/10 hover:bg-white/20">
          <FolderOpen size={13} />
        </button>
        <button onClick={onClose} aria-label="Close" className="grid h-7 w-7 place-items-center rounded-full bg-white/10 hover:bg-white/20">
          <X size={14} />
        </button>
      </div>
      <div className="flex items-center gap-2 px-3.5 pb-2">
        <label className="flex h-8 flex-1 items-center gap-2 rounded-[10px] bg-white/[0.08] px-2.5">
          <Search size={13} className="text-white/45" />
          <input
            value={q}
            onChange={(e) => setQ(e.target.value)}
            placeholder="Search songs, artists, albums"
            className="min-w-0 flex-1 bg-transparent text-[12.5px] outline-none placeholder:text-white/35"
          />
        </label>
        <select
          value={sort}
          onChange={(e) => setSort(e.target.value)}
          className="h-8 rounded-[10px] bg-white/[0.08] px-1.5 text-[12px] outline-none [&>option]:bg-[#1d1d20]"
        >
          <option value="title">A–Z</option>
          <option value="artist">Artist</option>
          <option value="album">Album</option>
          <option value="recent">Newest</option>
        </select>
      </div>
      <div className="min-h-0 flex-1 overflow-y-auto px-1.5 pb-2 [scrollbar-width:thin]">
        {!tracks.length && !loading && (
          <div className="px-4 py-10 text-center text-[12.5px] text-white/55">
            No songs found in {folderName(config)}.
            <button onClick={() => invoke("music_pick_folder")} className="mt-3 block w-full rounded-[10px] bg-white/15 py-2 font-semibold text-white hover:bg-white/25">
              Choose music folder…
            </button>
          </div>
        )}
        {shown.map((t) => {
          const on = local && media.title === t.title && media.artist === t.artist;
          return (
            <button
              key={t.id}
              onClick={() => play(t)}
              className={`flex w-full items-center gap-2.5 rounded-[10px] px-2 py-[6px] text-left transition-colors hover:bg-white/10 ${on ? "bg-white/[0.12]" : ""}`}
            >
              <span className="grid h-8 w-8 shrink-0 place-items-center overflow-hidden rounded-[7px] bg-white/10">
                {isTauri ? (
                  <img
                    src={assetUrl(`/localart/${t.id}`)}
                    alt=""
                    loading="lazy"
                    draggable={false}
                    className="h-full w-full object-cover"
                    onError={(e) => (e.currentTarget.style.visibility = "hidden")}
                  />
                ) : (
                  <Music2 size={14} className="text-white/50" />
                )}
              </span>
              <span className="min-w-0 flex-1">
                <span className={`block truncate text-[12.5px] font-semibold ${on ? "text-[#9db8ff]" : ""}`}>{t.title}</span>
                <span className="block truncate text-[11px] text-white/50">{[t.artist, t.album].filter(Boolean).join(" · ") || "Unknown artist"}</span>
              </span>
              <span className="shrink-0 text-[11px] tabular-nums text-white/40">{t.durationMs ? mmss(t.durationMs) : ""}</span>
            </button>
          );
        })}
        {list.length > shown.length && (
          <div className="px-3 py-2 text-center text-[11px] text-white/40">Showing 400 of {list.length}. Search to find the rest.</div>
        )}
      </div>
    </div>
  );
}

/** The ••• button, and the menu and song list it opens. */
function useMusicMenus({ config, opts, itemId, media }) {
  const [menu, setMenu] = useState(null);
  const [songs, setSongs] = useState(null);
  const ctx = useWidgetCtx();
  const button = (className = "") =>
    ctx.preview ? null : (
      <button
        onClick={(e) => {
          e.stopPropagation();
          setMenu(e.currentTarget.getBoundingClientRect());
        }}
        aria-label="Music options"
        title="Options"
        className={`grid h-7 w-7 place-items-center rounded-full bg-black/25 text-white backdrop-blur-md transition hover:bg-black/40 ${className}`}
      >
        <MoreHorizontal size={16} strokeWidth={2.4} />
      </button>
    );
  const songsButton = (className = "") =>
    ctx.preview ? null : (
      <button
        onClick={(e) => {
          e.stopPropagation();
          setSongs(e.currentTarget.getBoundingClientRect());
        }}
        aria-label="Songs"
        title="My music"
        className={`grid place-items-center rounded-full transition ${className}`}
      >
        <ListMusic size={16} strokeWidth={2.2} />
      </button>
    );
  const layers = (
    <>
      {menu && (
        <Popover anchor={menu} width={272} height={Math.min(560, window.innerHeight - 16)} onClose={() => setMenu(null)}>
          <MusicMenu
            config={config}
            opts={opts}
            itemId={itemId}
            onClose={() => setMenu(null)}
            onSongs={() => {
              setSongs(menu);
              setMenu(null);
            }}
          />
        </Popover>
      )}
      {songs && (
        <Popover anchor={songs} width={340} height={Math.min(480, window.innerHeight - 16)} onClose={() => setSongs(null)}>
          <SongList config={config} media={media} onClose={() => setSongs(null)} />
        </Popover>
      )}
    </>
  );
  return { button, songsButton, layers };
}

/* ================= the widget ================= */

function Backdrop({ media, gradient }) {
  return (
    <>
      <AnimatePresence initial={false}>
        <motion.div
          key={media?.artUrl ?? "none"}
          className="absolute inset-0"
          initial={{ opacity: 0 }}
          animate={{ opacity: 1 }}
          exit={{ opacity: 0 }}
          transition={{ duration: 0.9 }}
        >
          {media?.artUrl ? (
            <img src={media.artUrl} alt="" className="h-full w-full scale-150 object-cover blur-2xl saturate-150" draggable={false} />
          ) : (
            <div className="h-full w-full" style={{ background: gradient }} />
          )}
        </motion.div>
      </AnimatePresence>
      <div className="absolute inset-0 bg-black/35" />
    </>
  );
}

function Controls({ media, config, size = 22, gap = "gap-5", extras = false, songsButton }) {
  const local = (config.music?.source ?? "auto") === "local" || media?.sourceId === "nortch.local";
  const music = config.music ?? {};
  return (
    <div className={`flex items-center ${gap}`}>
      {extras && local && (
        <button
          onClick={() => saveMusic(config, { shuffle: !music.shuffle })}
          title="Shuffle"
          className={`grid h-7 w-7 place-items-center rounded-full transition ${music.shuffle ? "bg-white/25 text-white" : "text-white/60 hover:text-white"}`}
        >
          <Shuffle size={14} strokeWidth={2.4} />
        </button>
      )}
      <SkipButton dir={-1} onClick={media.previous} label="Previous" small={size < 26} />
      <motion.button
        onClick={media.toggle}
        aria-label={media.playing ? "Pause" : "Play"}
        whileHover={{ scale: 1.08 }}
        whileTap={{ scale: 0.86 }}
        className="grid place-items-center"
      >
        <PlayPause playing={media.playing} size={size + 8} />
      </motion.button>
      <SkipButton dir={1} onClick={media.next} label="Next" small={size < 26} />
      {extras && local && (
        <button
          onClick={() => saveMusic(config, { repeat: { off: "all", all: "one", one: "off" }[music.repeat ?? "all"] ?? "all" })}
          title="Repeat"
          className={`grid h-7 w-7 place-items-center rounded-full transition ${
            (music.repeat ?? "all") !== "off" ? "bg-white/25 text-white" : "text-white/60 hover:text-white"
          }`}
        >
          {music.repeat === "one" ? <Repeat1 size={14} strokeWidth={2.4} /> : <Repeat size={14} strokeWidth={2.4} />}
        </button>
      )}
      {extras && local && songsButton?.("h-7 w-7 text-white/70 hover:text-white")}
    </div>
  );
}

/** Nothing playing: say so, and offer to start the chosen source. */
function Idle({ config, compact, songsButton, big = false }) {
  const src = sourceInfo(config.music?.source ?? "auto");
  const action =
    src.id === "local"
      ? { label: "Play my music", run: () => invoke("local_control", { action: "toggle" }) }
      : src.id === "auto"
        ? null
        : { label: `Open ${src.id === "browser" ? "YouTube Music" : src.name}`, run: () => invoke("media_open_app", { source: src.id }) };
  return (
    <div className={`relative flex h-full flex-col justify-center text-white ${compact ? "gap-2 p-4" : big ? "items-center gap-4 text-center" : "gap-2.5 px-5"}`}>
      <div className={`flex items-center gap-3 ${big ? "flex-col" : ""}`}>
        <span className={`grid shrink-0 place-items-center rounded-2xl bg-white/20 ${big ? "h-24 w-24" : compact ? "h-11 w-11" : "h-14 w-14"}`}>
          <src.Icon size={big ? 44 : compact ? 20 : 26} strokeWidth={1.8} />
        </span>
        <div className="min-w-0">
          <div className={`font-semibold ${big ? "text-[22px]" : "text-[14px]"}`}>{src.id === "auto" ? "Nothing playing" : src.name}</div>
          {!compact && (
            <div className={`opacity-80 ${big ? "text-[15px]" : "text-[12px]"}`}>
              {src.id === "auto" ? "Play music in Spotify, YouTube or any app" : src.id === "local" ? folderName(config) : "Not playing right now"}
            </div>
          )}
        </div>
      </div>
      {action && (
        <div className="flex items-center gap-2">
          <button
            onClick={action.run}
            className={`rounded-full bg-white font-semibold text-black/80 shadow transition hover:scale-[1.03] active:scale-95 ${big ? "px-6 py-2.5 text-[15px]" : "px-3.5 py-1.5 text-[12px]"}`}
          >
            {action.label}
          </button>
          {src.id === "local" && songsButton?.(`bg-white/20 hover:bg-white/30 ${big ? "h-10 w-10" : "h-7 w-7"}`)}
        </div>
      )}
    </div>
  );
}

export default function MusicWidget({ config, opts, item }) {
  const media = useNowPlaying();
  const lyrics = useLyrics(media, config?.island?.lyrics !== false && opts.lyrics !== false, lyricsScriptOf(config));
  const { button, songsButton, layers } = useMusicMenus({ config, opts, itemId: item?.id, media });
  const size = opts.size === "desktop" ? "medium" : opts.size ?? "medium";
  const style = opts.style ?? "art";
  const src = sourceInfo(config.music?.source ?? "auto");
  const gradient = typeof src.color === "string" && src.color.startsWith("#") ? `linear-gradient(140deg, ${src.color}, #1d1d20)` : src.color;

  let body;
  if (!media) {
    body = (
      <div className="relative h-full" style={{ background: gradient }}>
        <Idle config={config} compact={size === "small"} songsButton={songsButton} />
      </div>
    );
  } else if (size === "small") {
    body = <SmallMusic media={media} style={style} />;
  } else if (size === "large") {
    body = <LargeMusic media={media} lyrics={lyrics} style={style} config={config} songsButton={songsButton} />;
  } else {
    body = <MediumMusic media={media} lyrics={lyrics} style={style} config={config} />;
  }
  return (
    <div className="group relative h-full overflow-hidden text-white">
      {body}
      <div className="absolute right-2.5 top-2.5 z-20 opacity-0 transition-opacity group-hover:opacity-100">{button()}</div>
      {layers}
    </div>
  );
}

function SmallMusic({ media, style }) {
  return (
    <div className="relative flex h-full flex-col p-3.5">
      <Backdrop media={media} />
      <div className="relative">
        <Cover media={media} style={style} size={style === "vinyl" ? 70 : 78} radius={12} slide={0.36} />
      </div>
      <div className="relative mt-auto flex items-end gap-2">
        <div className="min-w-0 flex-1">
          <Marquee className="text-[13px] font-semibold leading-tight">{media.title}</Marquee>
          <div className="truncate text-[11px] opacity-75">{media.artist || media.source}</div>
        </div>
        <motion.button
          onClick={media.toggle}
          aria-label={media.playing ? "Pause" : "Play"}
          whileTap={{ scale: 0.85 }}
          className="grid h-9 w-9 shrink-0 place-items-center rounded-full bg-white/25 backdrop-blur-md"
        >
          <PlayPause playing={media.playing} size={20} />
        </motion.button>
      </div>
    </div>
  );
}

function MediumMusic({ media, lyrics, style, config }) {
  const key = trackKey(media);
  const synced = !!lyrics?.synced;
  const line = synced ? (lyrics.index >= 0 && lyrics.line ? lyrics.line : "♪") : "";
  const dur = media.durationMs;
  const vinyl = style === "vinyl";
  const cover = vinyl ? 104 : synced ? 108 : 130;
  return (
    <div className="relative flex h-full items-center gap-3.5 p-4">
      <Backdrop media={media} />
      <button onClick={media.openSource} className="relative shrink-0" title="Open the app that's playing">
        <Cover media={media} style={style} size={cover} radius={16} slide={0.3} />
      </button>
      <div className="relative flex min-w-0 flex-1 flex-col justify-center gap-0.5">
        <AnimatePresence mode="popLayout" initial={false}>
          <motion.div
            key={key}
            initial={{ opacity: 0, y: 10, filter: "blur(4px)" }}
            animate={{ opacity: 1, y: 0, filter: "blur(0px)" }}
            exit={{ opacity: 0, y: -10, filter: "blur(4px)" }}
            transition={{ type: "spring", stiffness: 260, damping: 26 }}
          >
            <Marquee className="text-[15px] font-semibold">{media.title}</Marquee>
            <div className="truncate text-[12.5px] opacity-75">{media.artist || media.source}</div>
          </motion.div>
        </AnimatePresence>
        {synced && (
          <div className="relative mt-1 h-[34px] overflow-hidden">
            <AnimatePresence mode="popLayout" initial={false}>
              <motion.div
                key={`${key}#${lyrics.index}`}
                dir="auto"
                className="line-clamp-2 text-[12.5px] font-bold leading-[17px]"
                initial={{ opacity: 0, y: 14, filter: "blur(3px)" }}
                animate={{ opacity: 1, y: 0, filter: "blur(0px)" }}
                exit={{ opacity: 0, y: -14, filter: "blur(3px)" }}
                transition={{ type: "spring", stiffness: 240, damping: 26 }}
              >
                {line}
              </motion.div>
            </AnimatePresence>
          </div>
        )}
        <div className="mt-1.5 h-1 overflow-hidden rounded-full bg-white/25">
          <div
            className="h-full rounded-full bg-white transition-[width] duration-300 ease-linear"
            style={{ width: `${dur ? Math.min(100, (media.positionMs / dur) * 100) : 0}%` }}
          />
        </div>
        <div className="flex justify-between text-[10px] tabular-nums opacity-70">
          <span>{dur ? mmss(media.positionMs) : ""}</span>
          <span>{dur ? `-${mmss(dur - media.positionMs)}` : ""}</span>
        </div>
        <Controls media={media} config={config} size={20} gap="gap-3" />
      </div>
    </div>
  );
}

function LargeMusic({ media, lyrics, style, config, songsButton }) {
  const tint = useArtColor(media.artUrl);
  const synced = !!lyrics?.synced && lyrics.lines.length > 0;
  const vinyl = style === "vinyl";
  return (
    <div className="relative flex h-full flex-col p-5">
      <FluidArt art={media.artUrl} tint={tint} playing={media.playing} />
      <div className="relative flex items-center gap-3.5">
        <button onClick={media.openSource} className="shrink-0" title="Open the app that's playing">
          <Cover media={media} style={style} size={vinyl ? 112 : 128} radius={16} slide={0.34} />
        </button>
        <div className="min-w-0 flex-1">
          <div className="line-clamp-2 text-[17px] font-bold leading-tight">{media.title}</div>
          <div className="mt-0.5 truncate text-[13px] opacity-80">{media.artist || media.album}</div>
          <div className="mt-1.5 inline-flex max-w-full items-center gap-1 rounded-full bg-white/15 px-2 py-0.5 text-[10.5px] font-semibold">
            <span className="truncate">{media.source}</span>
          </div>
        </div>
      </div>
      <div className="relative min-h-0 flex-1">
        {synced ? (
          <SyncedLines media={media} lyrics={lyrics} look="echo" className="mt-2 h-full" small />
        ) : (
          <div className="grid h-full place-items-center text-[12px] text-white/55">
            {media.album ? <span className="truncate px-4">{media.album}</span> : null}
          </div>
        )}
      </div>
      <div className="relative">
        <Scrubber media={media} fill="#fff" onDark compact wavy />
        <div className="mt-1 flex justify-center">
          <Controls media={media} config={config} size={22} gap="gap-4" extras songsButton={songsButton} />
        </div>
      </div>
    </div>
  );
}

/* ================= Desktop: the whole desktop is the player ================= */

function DesktopBackdrop({ art, tint, playing }) {
  return (
    <div className="absolute inset-0 overflow-hidden bg-[#0c0c10]">
      {/* Drawn small and scaled up: the same flowing colours for a fraction of the work. */}
      <div className="absolute left-0 top-0 h-1/4 w-1/4 origin-top-left scale-[4]">
        <FluidArt art={art} tint={tint} playing={playing} />
      </div>
      <div className="absolute inset-0 bg-[radial-gradient(ellipse_at_25%_30%,transparent_0%,rgb(0_0_0/0.25)_55%,rgb(0_0_0/0.55)_100%)]" />
    </div>
  );
}

const LINE_IN = { opacity: 0, rotate: -90, scale: 0.28, filter: "blur(18px)" };

/** One lyric line: grows out of the middle standing on its side, turns flat, words flowing in. */
function FlowLine({ text, sub, progress }) {
  const parts = text.split(/(\s+)/).filter(Boolean);
  const total = Math.max(1, text.length);
  let acc = 0;
  const size =
    text.length < 22
      ? "text-[clamp(38px,4.6vw,84px)]"
      : text.length < 44
        ? "text-[clamp(30px,3.5vw,62px)]"
        : "text-[clamp(24px,2.7vw,46px)]";
  return (
    <motion.div
      className="col-start-1 row-start-1 flex w-full flex-col items-center px-[2vw] text-center"
      initial={LINE_IN}
      animate={{
        opacity: 1,
        rotate: 0,
        scale: 1,
        filter: "blur(0px)",
        transition: {
          rotate: { type: "spring", stiffness: 62, damping: 11, mass: 1 },
          scale: { type: "spring", stiffness: 74, damping: 10, mass: 1 },
          opacity: { duration: 0.35 },
          filter: { duration: 0.7 },
        },
      }}
      exit={{ opacity: 0, scale: 1.75, y: -36, filter: "blur(26px)", transition: { duration: 0.75, ease: [0.4, 0, 0.2, 1] } }}
    >
      <motion.div
        className="pointer-events-none absolute left-1/2 top-1/2 h-[46vh] w-[46vh] -translate-x-1/2 -translate-y-1/2 rounded-full"
        style={{ background: "radial-gradient(circle, rgb(255 255 255 / 0.32), transparent 62%)" }}
        initial={{ scale: 0.15, opacity: 0.9 }}
        animate={{ scale: 2.2, opacity: 0 }}
        transition={{ duration: 1.2, ease: [0.16, 1, 0.3, 1] }}
      />
      <motion.div
        dir="auto"
        className={`relative font-extrabold leading-[1.08] tracking-[-0.02em] [text-wrap:balance] [filter:drop-shadow(0_0_24px_rgb(255_255_255/0.28))] ${size}`}
        initial="hidden"
        animate="show"
        variants={{ show: { transition: { staggerChildren: 0.055, delayChildren: 0.14 } } }}
      >
        {parts.map((w, k) => {
          const start = acc / total;
          acc += w.length;
          if (/^\s+$/.test(w)) return " ";
          const end = acc / total;
          const p = Math.min(1, Math.max(0, (progress - start) / Math.max(0.001, end - start)));
          return (
            <motion.span
              key={k}
              className="inline-block [transform-style:preserve-3d]"
              variants={{
                hidden: { opacity: 0, y: 46, rotateX: -75, scale: 0.8 },
                show: { opacity: 1, y: 0, rotateX: 0, scale: 1, transition: { type: "spring", stiffness: 150, damping: 15 } },
              }}
            >
              <span className="lyric-word" style={{ "--p": `${Math.round(p * 100)}%` }}>
                {w}
              </span>
            </motion.span>
          );
        })}
      </motion.div>
      {sub && (
        <motion.div
          className="relative mt-3 text-[clamp(15px,1.4vw,24px)] font-semibold text-white/70"
          initial={{ opacity: 0, y: 12 }}
          animate={{ opacity: 1, y: 0, transition: { delay: 0.35 } }}
        >
          {sub}
        </motion.div>
      )}
    </motion.div>
  );
}

export function CinematicLyrics({ media, lyrics }) {
  const key = trackKey(media);
  if (!lyrics.synced) {
    // Words without timings: they scroll by as the song plays.
    const f = media.durationMs > 0 ? Math.min(1, media.positionMs / media.durationMs) : 0;
    return (
      <div className="relative h-[64vh] overflow-hidden [mask-image:linear-gradient(transparent,#000_15%,#000_85%,transparent)]">
        <motion.div
          dir="auto"
          className="whitespace-pre-line text-center text-[clamp(18px,1.7vw,28px)] font-bold leading-relaxed text-white/80"
          animate={{ y: `calc(${-f * 100}% + ${f * 64}vh)` }}
          transition={{ type: "tween", ease: "linear", duration: 0.5 }}
        >
          {lyrics.plain}
        </motion.div>
      </div>
    );
  }
  const waiting = !!lyrics.gap || lyrics.index < 0 || !lyrics.line;
  return (
    <div className="relative grid h-[64vh] place-items-center [perspective:1100px]">
      <AnimatePresence initial={false}>
        {waiting ? (
          <motion.div
            key={`${key}#wait${lyrics.index}`}
            className="col-start-1 row-start-1"
            initial={{ opacity: 0, scale: 0.6 }}
            animate={{ opacity: 1, scale: 1 }}
            exit={{ opacity: 0, scale: 1.4, filter: "blur(10px)" }}
            transition={{ type: "spring", stiffness: 160, damping: 18 }}
          >
            <Dots progress={lyrics.gap?.progress ?? 0} size={16} />
          </motion.div>
        ) : (
          <FlowLine key={`${key}#${lyrics.index}`} text={lyrics.line} sub={lyrics.sub} progress={lyrics.progress} />
        )}
      </AnimatePresence>
      <div className="pointer-events-none absolute inset-x-0 bottom-[2%] grid place-items-center">
        <AnimatePresence initial={false}>
          {lyrics.next && (
            <motion.div
              key={`${key}#next${lyrics.index}`}
              dir="auto"
              className="col-start-1 row-start-1 max-w-[80%] truncate text-center text-[clamp(14px,1.25vw,21px)] font-bold text-white/35"
              initial={{ opacity: 0, y: 24 }}
              animate={{ opacity: 1, y: 0 }}
              exit={{ opacity: 0, y: -12 }}
              transition={{ type: "spring", stiffness: 160, damping: 22 }}
            >
              {lyrics.next}
            </motion.div>
          )}
        </AnimatePresence>
      </div>
    </div>
  );
}

export function DesktopPlayer({ item, config }) {
  const ctx = useWidgetCtx();
  const opts = { style: "art", lyrics: true, ...(item.opts ?? {}) };
  const media = useNowPlaying();
  const lyrics = useLyrics(media, config?.island?.lyrics !== false && opts.lyrics !== false, lyricsScriptOf(config));
  const tint = useArtColor(media?.artUrl);
  const now = useClock();
  const { button, songsButton, layers } = useMusicMenus({ config, opts, itemId: item.id, media });
  const top = useRef(null);
  const panel = useRef(null);
  useExtraHit(top);
  useExtraHit(panel);
  const use24 = !!config.island?.use24h;
  const time = now.toLocaleTimeString([], { hour: use24 ? "2-digit" : "numeric", minute: "2-digit", hour12: !use24 }).replace(/\s?[AP]M$/i, "");
  const date = now.toLocaleDateString(undefined, { weekday: "long", day: "numeric", month: "long" });
  const hasLyrics = !!media && !!lyrics && (lyrics.synced || !!lyrics.plain);
  const local = (config.music?.source ?? "auto") === "local";
  const cover = "min(30vh, 25vw, 400px)";

  return (
    <motion.div
      className="pointer-events-none fixed inset-0 overflow-hidden text-white"
      initial={{ opacity: 0, scale: 1.04 }}
      animate={{ opacity: 1, scale: 1 }}
      exit={{ opacity: 0, scale: 1.04 }}
      transition={{ duration: 0.6, ease: [0.16, 1, 0.3, 1] }}
    >
      <DesktopBackdrop art={media?.artUrl} tint={tint} playing={media?.playing} />

      <div className="absolute left-[5vw] top-[6vh] [text-shadow:0_4px_30px_rgb(0_0_0/0.25)]">
        <div className="text-[clamp(64px,8.5vw,150px)] font-semibold leading-[0.95] tracking-[-0.045em] tabular-nums">{time}</div>
        <div className="mt-2 text-[clamp(16px,1.45vw,24px)] font-medium text-white/80">{date}</div>
      </div>

      <div ref={top} className="pointer-events-auto absolute right-[2.4vw] top-[3vh] flex items-center gap-2">
        {local && songsButton("h-9 w-9 bg-black/25 text-white backdrop-blur-md hover:bg-black/40")}
        <button
          onClick={() => ctx.update(item.id, { size: "medium" })}
          title="Back to a widget"
          className="grid h-9 w-9 place-items-center rounded-full bg-black/25 text-white backdrop-blur-md transition hover:bg-black/40"
        >
          <Minimize2 size={16} strokeWidth={2.3} />
        </button>
        {button("!h-9 !w-9")}
      </div>

      {media ? (
        <div
          className="absolute bottom-[7vh] flex flex-col"
          style={hasLyrics ? { left: "5vw", width: "min(34vw, 480px)" } : { left: "50%", transform: "translateX(-50%)", width: "min(40vw, 520px)", alignItems: "center" }}
        >
          <div style={{ width: opts.style === "vinyl" ? `calc(${cover} * 1.42)` : cover, height: cover }}>
            <DesktopCover media={media} style={opts.style} />
          </div>
          <AnimatePresence mode="popLayout" initial={false}>
            <motion.div
              key={trackKey(media)}
              className={`mt-6 w-full ${hasLyrics ? "" : "text-center"}`}
              initial={{ opacity: 0, y: 18, filter: "blur(6px)" }}
              animate={{ opacity: 1, y: 0, filter: "blur(0px)" }}
              exit={{ opacity: 0, y: -18, filter: "blur(6px)" }}
              transition={{ type: "spring", stiffness: 200, damping: 24 }}
            >
              <div className="line-clamp-2 text-[clamp(22px,2.1vw,36px)] font-bold leading-tight">{media.title}</div>
              <div className="mt-1 truncate text-[clamp(15px,1.3vw,21px)] text-white/75">
                {[media.artist, media.album].filter(Boolean).join(" — ") || media.source}
              </div>
            </motion.div>
          </AnimatePresence>
          <div ref={panel} className="pointer-events-auto w-full">
            <Scrubber media={media} fill="#fff" onDark wavy />
            <div className={`mt-2 flex ${hasLyrics ? "justify-start" : "justify-center"}`}>
              <Controls media={media} config={config} size={30} gap="gap-6" extras songsButton={songsButton} />
            </div>
          </div>
        </div>
      ) : (
        <div ref={panel} className="pointer-events-auto absolute left-1/2 top-1/2 -translate-x-1/2 -translate-y-1/2">
          <Idle config={config} big songsButton={songsButton} />
        </div>
      )}

      {hasLyrics && (
        <div className="absolute right-[3vw] top-1/2 w-[52vw] -translate-y-1/2">
          <CinematicLyrics media={media} lyrics={lyrics} />
        </div>
      )}
      {layers}
    </motion.div>
  );
}

function DesktopCover({ media, style }) {
  const box = useRef(null);
  const [px, setPx] = useState(320);
  useLayoutEffect(() => {
    const el = box.current;
    if (!el) return;
    const measure = () => setPx(el.clientHeight || 320);
    measure();
    const ro = new ResizeObserver(measure);
    ro.observe(el);
    return () => ro.disconnect();
  }, []);
  return (
    <div ref={box} className="h-full w-full">
      <Cover media={media} style={style} size={px} radius={Math.round(px * 0.06)} slide={0.42} />
    </div>
  );
}

