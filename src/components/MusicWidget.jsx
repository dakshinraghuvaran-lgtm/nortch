import { createContext, useCallback, useContext, useEffect, useLayoutEffect, useMemo, useRef, useState } from "react";
import { AnimatePresence, motion } from "framer-motion";
import {
  AudioLines,
  AudioWaveform,
  Clapperboard,
  Disc3,
  Film,
  FolderOpen,
  Globe,
  Heart,
  ListMusic,
  ListPlus,
  Moon,
  SlidersVertical,
  Waves,
  MicVocal,
  Minimize2,
  MoreHorizontal,
  Music2,
  PictureInPicture2,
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
import { lyricsScriptOf, useLyrics, useLyricsOffset } from "../hooks/useLyrics";
import { tintFor, useArtColor } from "../hooks/useArtColor";
import { EQ_PRESETS, toggleFav, useFavs, useQueue, useRecent } from "../lib/musicLists";
import { useClock } from "../hooks/useClock";
import { assetUrl, invoke, isTauri, listenHere } from "../lib/tauri";
import { useExtraHit, useWidgetCtx } from "../lib/widgetLayer";
import { Label, MenuRow, Popover, Segmented, Switch } from "./WidgetMenu";
import { useWorkArea } from "../lib/workArea";
import { SpectrumBars, useBassPulse, useSpectrum } from "./Visualizer";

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
  ["video", "Video"],
];

/* ================= song videos ================= */

const songKey = (m) => `${m?.title ?? ""}\u0001${m?.artist ?? ""}`;

/** The video for the song playing: one you chose for it, or the picture of a video file in your music. */
function songVideo(media, item, opts) {
  if (!media) return null;
  const chosen = opts?.videos?.[songKey(media)];
  if (chosen && item?.id && !String(item.id).startsWith("preview-"))
    return { src: isTauri ? assetUrl(`/wmedia/${encodeURIComponent(item.id)}/${encodeURIComponent(chosen)}`) : chosen, chosen };
  if (media.video && media.trackId) return { src: assetUrl(`/localvideo/${encodeURIComponent(media.trackId)}`), chosen: null };
  return null;
}

function useSongVideo(media, item, opts) {
  const [failed, setFailed] = useState(null);
  const v = songVideo(media, item, opts);
  const ok = v && failed !== v.src;
  return useMemo(() => ({ video: ok ? v : null, fail: () => v && setFailed(v.src) }), [ok, v?.src]); // eslint-disable-line react-hooks/exhaustive-deps
}

const SongVideoCtx = createContext(null);

/**
 * A song's video, muted (the sound is the song). A music video as long as the song
 * follows its position; a shorter clip just loops.
 */
export function SongVideo({ media, video, className = "", onNone }) {
  const ref = useRef(null);
  const pos = (media?.positionMs ?? 0) / 1000;
  useEffect(() => {
    const v = ref.current;
    if (!v || !media) return;
    const dur = v.duration;
    const songDur = (media.durationMs ?? 0) / 1000;
    const synced = Number.isFinite(dur) && dur > 0 && (!songDur || dur >= songDur - 6);
    v.loop = !synced;
    if (synced && pos < dur && Math.abs(v.currentTime - pos) > 0.45) v.currentTime = pos;
    if (media.playing && v.paused) v.play()?.catch(() => {});
    if (!media.playing && !v.paused) v.pause();
  });
  return (
    <video
      ref={ref}
      src={video.src}
      muted
      playsInline
      preload="auto"
      className={`h-full w-full object-cover ${className}`}
      onLoadedMetadata={(e) => !e.currentTarget.videoWidth && onNone?.()}
      onError={() => onNone?.()}
    />
  );
}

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
export function Cover({ media, style, size, radius = 12, slide = 0.4, wide = false }) {
  const art = media?.artUrl ?? null;
  const k = trackKey(media);
  const sv = useContext(SongVideoCtx);
  if (style === "video" && sv?.video && media) {
    return (
      <motion.div animate={{ scale: media.playing === false ? 0.95 : 1 }} transition={{ type: "spring", stiffness: 260, damping: 24 }}>
        <AnimatePresence mode="popLayout" initial={false}>
          <motion.div
            key={sv.video.src}
            className="overflow-hidden bg-black shadow-[0_18px_40px_-12px_rgb(0_0_0/0.6)]"
            style={{ width: wide ? (size * 16) / 9 : size, height: size, borderRadius: radius }}
            initial={{ opacity: 0, scale: 0.9 }}
            animate={{ opacity: 1, scale: 1 }}
            exit={{ opacity: 0, scale: 1.05 }}
          >
            <SongVideo media={media} video={sv.video} onNone={sv.fail} />
          </motion.div>
        </AnimatePresence>
      </motion.div>
    );
  }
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


/** The sleep timer (media.rs): when the music stops (unix ms, 0 = off), kept current. */
export function useSleep() {
  const [at, setAt] = useState(0);
  const [, tick] = useState(0);
  useEffect(() => {
    invoke("sleep_state", {}, 0).then((v) => setAt(v ?? 0));
    const off = listenHere("sleep://state", (v) => setAt(v ?? 0));
    const t = setInterval(() => tick((n) => n + 1), 20_000);
    return () => {
      off();
      clearInterval(t);
    };
  }, []);
  return at > Date.now() ? at : 0;
}

function SleepRow() {
  const at = useSleep();
  const set = (v) => invoke("sleep_timer", v === "end" ? { minutes: null, endOfSong: true } : { minutes: v === "off" ? null : Number(v), endOfSong: false });
  const left = at ? Math.max(1, Math.round((at - Date.now()) / 60000)) : 0;
  return (
    <>
      <Label>Sleep timer{at ? ` · stops in ${left >= 60 ? `${Math.floor(left / 60)} h ${left % 60} min` : `${left} min`}` : ""}</Label>
      <div className="grid grid-cols-5 gap-1 px-1.5 pb-1">
        {[
          ["off", "Off"],
          ["15", "15m"],
          ["30", "30m"],
          ["60", "1h"],
          ["end", "Song end"],
        ].map(([v, l]) => (
          <button
            key={v}
            onClick={() => set(v)}
            className={`rounded-[8px] py-[5px] text-[11px] font-semibold transition ${(v === "off" && !at) ? "bg-white/20" : "bg-white/[0.07] hover:bg-white/15"}`}
          >
            {l}
          </button>
        ))}
      </div>
    </>
  );
}

function MusicMenu({ config, opts, itemId, media, onClose, onSongs }) {
  const ctx = useWidgetCtx();
  const timing = useLyricsOffset(`${media?.title ?? ""}\u0001${media?.artist ?? ""}`);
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
          <MenuRow
            Icon={SlidersVertical}
            label="Equalizer"
            right={<span className="text-[12px] text-white/55">{(EQ_PRESETS[music.eq] ?? EQ_PRESETS.flat)[0]}</span>}
            onClick={() => {
              const keys = Object.keys(EQ_PRESETS);
              saveMusic(config, { eq: keys[(keys.indexOf(music.eq ?? "flat") + 1) % keys.length] });
            }}
          />
          <MenuRow Icon={Waves} label="Smooth song changes" hint="Fade out and in between songs" right={<Switch on={!!music.smooth} />} onClick={() => saveMusic(config, { smooth: !music.smooth })} />
        </div>
      )}
      <SleepRow />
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
      {media && (
        <div className="px-0.5">
          <MenuRow
            Icon={Film}
            label={opts.videos?.[songKey(media)] ? "Change this song's video…" : "Video for this song…"}
            hint={media.video ? "This song's own video plays by itself" : "Shows in place of the album art"}
            onClick={async () => {
              onClose();
              const names = await invoke("pick_widget_media", { id: itemId, have: 0 }, []);
              if (!names?.length) return;
              const [first, ...extra] = names;
              const old = opts.videos?.[songKey(media)];
              [old, ...extra].filter(Boolean).forEach((file) => invoke("remove_widget_media", { id: itemId, file }));
              setOpt({ videos: { ...(opts.videos ?? {}), [songKey(media)]: first }, style: opts.videoBg ? opts.style : "video" });
            }}
          />
          {opts.videos?.[songKey(media)] && (
            <MenuRow
              Icon={Trash2}
              label="Remove this song's video"
              onClick={() => {
                const file = opts.videos[songKey(media)];
                invoke("remove_widget_media", { id: itemId, file });
                const next = { ...opts.videos };
                delete next[songKey(media)];
                setOpt({ videos: next });
              }}
            />
          )}
          {opts.size === "desktop" && (
            <MenuRow Icon={Clapperboard} label="Video fills the screen" hint="When the song has a video" right={<Switch on={!!opts.videoBg} />} onClick={() => setOpt({ videoBg: !opts.videoBg })} />
          )}
        </div>
      )}
      {opts.size === "desktop" && (
        <>
          <Label>Lyrics style</Label>
          <div className="px-1.5 pb-1">
            <Segmented
              value={opts.lyricsStyle === "scroll" ? "scroll" : "cinematic"}
              choices={[
                ["cinematic", "Cinematic"],
                ["scroll", "Scroll"],
              ]}
              onChange={(v) => setOpt({ lyricsStyle: v })}
            />
          </div>
          <Label>Clock</Label>
          <div className="px-1.5 pb-1">
            <Segmented
              value={["big", "small", "off"].includes(opts.clock) ? opts.clock : "big"}
              choices={[
                ["big", "Big"],
                ["small", "Small"],
                ["off", "Off"],
              ]}
              onChange={(v) => setOpt({ clock: v })}
            />
          </div>
          <div className="px-0.5 pt-1">
            <MenuRow Icon={AudioWaveform} label="Beat visualizer" hint="Moves with whatever the PC is playing" right={<Switch on={opts.visualizer !== false} />} onClick={() => setOpt({ visualizer: opts.visualizer === false })} />
          </div>
        </>
      )}
      {media && (
        <>
          <Label>Lyrics timing (this song)</Label>
          <div className="flex items-center gap-1 px-1.5 pb-1">
            <button onClick={() => timing.nudge(-500)} className="flex-1 rounded-[9px] bg-white/[0.08] py-[6px] text-[12px] font-semibold hover:bg-white/15" title="Lyrics are early">
              ‹ Later
            </button>
            <button onClick={timing.resetOffset} className="w-[74px] rounded-[9px] py-[6px] text-center text-[12px] font-semibold tabular-nums text-white/70 hover:bg-white/10" title="Reset">
              {timing.offset === 0 ? "On time" : `${timing.offset > 0 ? "+" : "−"}${(Math.abs(timing.offset) / 1000).toFixed(1)} s`}
            </button>
            <button onClick={() => timing.nudge(500)} className="flex-1 rounded-[9px] bg-white/[0.08] py-[6px] text-[12px] font-semibold hover:bg-white/15" title="Lyrics are late">
              Earlier ›
            </button>
          </div>
        </>
      )}
      <div className="mt-1.5 border-t border-white/10 pt-1.5">
        <MenuRow Icon={MicVocal} label="Lyrics" right={<Switch on={opts.lyrics !== false} />} onClick={() => setOpt({ lyrics: opts.lyrics === false })} />
        <MenuRow
          Icon={PictureInPicture2}
          label="Floating lyrics"
          hint="On top of every app — move and size it"
          right={<Switch on={!!music.floating} />}
          onClick={() => saveMusic(config, { floating: !music.floating })}
        />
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
  const [tab, setTab] = useState("all");
  const favs = useFavs();
  const recent = useRecent();
  const queue = useQueue();
  const tracks = lib?.tracks ?? [];
  const byId = useMemo(() => new Map(tracks.map((t) => [t.id, t])), [tracks]);
  const list = useMemo(() => {
    const needle = q.trim().toLowerCase();
    let l =
      tab === "favs"
        ? favs.map((id) => byId.get(id)).filter(Boolean)
        : tab === "recent"
          ? recent.map((r) => byId.get(r.id)).filter(Boolean)
          : tab === "next"
            ? (() => {
                const i = queue.ids.indexOf(queue.current);
                return queue.ids.slice(Math.max(0, i + 1), i + 1 + 200).map((id) => byId.get(id)).filter(Boolean);
              })()
            : tracks.slice();
    if (needle) l = l.filter((t) => `${t.title} ${t.artist} ${t.album}`.toLowerCase().includes(needle));
    if (tab === "all") {
      if (sort === "artist") l.sort((a, b) => (a.artist || "~").localeCompare(b.artist || "~") || a.album.localeCompare(b.album) || a.track - b.track);
      else if (sort === "album") l.sort((a, b) => (a.album || "~").localeCompare(b.album || "~") || a.track - b.track || a.title.localeCompare(b.title));
      else if (sort === "recent") l.sort((a, b) => b.modified - a.modified);
    }
    return l;
  }, [tracks, byId, q, sort, tab, favs, recent, queue]);
  const shown = list.slice(0, 400);
  const local = media?.sourceId === "nortch.local";
  const toLocal = () => {
    if ((config.music?.source ?? "auto") !== "local" && config.music?.source !== "auto") saveMusic(config, { source: "local" });
  };
  const play = (t) => {
    toLocal();
    // From Favourites / Recent: play that list, starting here.
    if (tab === "favs" || tab === "recent") {
      const ids = list.map((x) => x.id);
      const i = ids.indexOf(t.id);
      invoke("local_control", { action: "playList", id: [...ids.slice(i), ...ids.slice(0, i)].join(",") });
    } else invoke("local_control", { action: "play", id: t.id });
  };
  const playAll = () => {
    if (!list.length) return;
    toLocal();
    invoke("local_control", { action: "playList", id: list.map((x) => x.id).join(",") });
  };
  const TABS = [
    ["all", "All"],
    ["favs", "♥ Favourites"],
    ["recent", "Recent"],
    ["next", "Up next"],
  ];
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
      <div className="px-3.5 pb-2">
        <Segmented value={tab} choices={TABS} onChange={setTab} />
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
        {tab === "all" ? (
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
        ) : (
          tab !== "next" &&
          list.length > 0 && (
            <button onClick={playAll} className="flex h-8 items-center gap-1 rounded-[10px] bg-white/15 px-2.5 text-[12px] font-semibold hover:bg-white/25">
              <Shuffle size={12} /> Play all
            </button>
          )
        )}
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
        {tracks.length > 0 && !list.length && (
          <div className="px-4 py-8 text-center text-[12px] text-white/45">
            {tab === "favs" ? "Tap ♥ on a song to add it here." : tab === "recent" ? "Songs you play show up here." : tab === "next" ? "Nothing queued. Play a song to fill this up." : "No songs match."}
          </div>
        )}
        {shown.map((t) => {
          const on = local && media.title === t.title && media.artist === t.artist;
          const fav = favs.includes(t.id);
          return (
            <div key={t.id} className={`group/song flex w-full items-center gap-2.5 rounded-[10px] px-2 py-[6px] transition-colors hover:bg-white/10 ${on ? "bg-white/[0.12]" : ""}`}>
              <button onClick={() => play(t)} className="flex min-w-0 flex-1 items-center gap-2.5 text-left">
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
              </button>
              <span className="flex shrink-0 items-center gap-0.5 opacity-0 transition-opacity group-hover/song:opacity-100">
                <button onClick={() => invoke("local_control", { action: "playNext", id: t.id })} title="Play next" className="grid h-6 w-6 place-items-center rounded-full hover:bg-white/15">
                  <ListPlus size={13} />
                </button>
              </span>
              <button
                onClick={() => toggleFav(t.id)}
                title={fav ? "Remove from favourites" : "Add to favourites"}
                className={`grid h-6 w-6 shrink-0 place-items-center rounded-full transition hover:bg-white/15 ${fav ? "text-[#ff375f]" : "text-white/35 opacity-0 group-hover/song:opacity-100"}`}
              >
                <Heart size={13} fill={fav ? "currentColor" : "none"} />
              </button>
              <span className="w-9 shrink-0 text-right text-[11px] tabular-nums text-white/40">{t.durationMs ? mmss(t.durationMs) : ""}</span>
            </div>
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
            media={media}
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
  const sv = useSongVideo(media, item, opts);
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
    <SongVideoCtx.Provider value={sv}>
      <div className="group relative h-full overflow-hidden text-white">
        {body}
        <div className="absolute right-2.5 top-2.5 z-20 opacity-0 transition-opacity group-hover:opacity-100">{button()}</div>
        {layers}
      </div>
    </SongVideoCtx.Provider>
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

/*
 * How a line comes in depends on how long it's sung: long lines grow out of the
 * middle standing on their side and turn flat; quick lines (fast songs) slide in
 * with a lighter touch, so the screen never churns.
 */
const PACE = {
  slow: {
    from: { opacity: 0, rotate: -90, scale: 0.28, y: 0, filter: "blur(18px)" },
    in: {
      rotate: { type: "spring", stiffness: 62, damping: 11, mass: 1 },
      scale: { type: "spring", stiffness: 74, damping: 10, mass: 1 },
      y: { duration: 0 },
      opacity: { duration: 0.35 },
      filter: { duration: 0.7 },
    },
    out: { opacity: 0, scale: 1.75, y: -36, filter: "blur(26px)", transition: { duration: 0.75, ease: [0.4, 0, 0.2, 1] } },
    stagger: 0.055,
    delay: 0.14,
    word: { opacity: 0, y: 46, rotateX: -75, scale: 0.8 },
    flash: true,
  },
  mid: {
    from: { opacity: 0, rotate: -24, scale: 0.62, y: 34, filter: "blur(12px)" },
    in: {
      rotate: { type: "spring", stiffness: 150, damping: 17 },
      scale: { type: "spring", stiffness: 160, damping: 15 },
      y: { type: "spring", stiffness: 170, damping: 18 },
      opacity: { duration: 0.22 },
      filter: { duration: 0.4 },
    },
    out: { opacity: 0, scale: 1.3, y: -30, filter: "blur(16px)", transition: { duration: 0.42, ease: [0.4, 0, 0.2, 1] } },
    stagger: 0.028,
    delay: 0.05,
    word: { opacity: 0, y: 28, rotateX: -45, scale: 0.9 },
    flash: true,
  },
  fast: {
    from: { opacity: 0, rotate: 0, scale: 0.94, y: 44, filter: "blur(8px)" },
    in: {
      rotate: { duration: 0 },
      scale: { type: "spring", stiffness: 300, damping: 26 },
      y: { type: "spring", stiffness: 300, damping: 28 },
      opacity: { duration: 0.16 },
      filter: { duration: 0.22 },
    },
    out: { opacity: 0, scale: 1.04, y: -44, filter: "blur(8px)", transition: { duration: 0.24, ease: "easeIn" } },
    stagger: 0.01,
    delay: 0,
    word: { opacity: 0.4, y: 10, rotateX: 0, scale: 1 },
    flash: false,
  },
};
export const paceOf = (span) => (span >= 3200 ? "slow" : span >= 1900 ? "mid" : "fast");

function FlowLine({ text, sub, progress, pace = "slow" }) {
  const P = PACE[pace];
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
      initial={P.from}
      animate={{ opacity: 1, rotate: 0, scale: 1, y: 0, filter: "blur(0px)", transition: P.in }}
      // The line that's leaving goes as fast as the one coming in.
      variants={{ out: (incoming) => PACE[incoming ?? pace].out }}
      exit="out"
    >
      {P.flash && (
        <motion.div
          className="pointer-events-none absolute left-1/2 top-1/2 h-[46vh] w-[46vh] -translate-x-1/2 -translate-y-1/2 rounded-full"
          style={{ background: "radial-gradient(circle, rgb(255 255 255 / 0.32), transparent 62%)" }}
          initial={{ scale: 0.15, opacity: pace === "slow" ? 0.9 : 0.5 }}
          animate={{ scale: 2.2, opacity: 0 }}
          transition={{ duration: pace === "slow" ? 1.2 : 0.7, ease: [0.16, 1, 0.3, 1] }}
        />
      )}
      <motion.div
        dir="auto"
        className={`relative font-extrabold leading-[1.08] tracking-[-0.02em] [text-wrap:balance] [filter:drop-shadow(0_0_24px_rgb(255_255_255/0.28))] ${size}`}
        initial="hidden"
        animate="show"
        variants={{ show: { transition: { staggerChildren: P.stagger, delayChildren: P.delay } } }}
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
                hidden: P.word,
                show: { opacity: 1, y: 0, rotateX: 0, scale: 1, transition: { type: "spring", stiffness: pace === "fast" ? 320 : 150, damping: pace === "fast" ? 28 : 15 } },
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
          animate={{ opacity: 1, y: 0, transition: { delay: pace === "fast" ? 0.05 : 0.35 } }}
        >
          {sub}
        </motion.div>
      )}
    </motion.div>
  );
}

/** Lyrics in a column that glides up line by line (calm for fast songs). */
function ScrollLyrics({ media, lyrics }) {
  const box = useRef(null);
  const refs = useRef([]);
  const [y, setY] = useState(0);
  const index = Math.max(0, lyrics.index);
  useLayoutEffect(() => {
    const el = refs.current[index];
    const b = box.current;
    if (!el || !b) return;
    setY(b.clientHeight * 0.42 - (el.offsetTop + el.offsetHeight / 2));
  }, [index, lyrics.lines.length, trackKey(media)]); // eslint-disable-line react-hooks/exhaustive-deps
  return (
    <div ref={box} className="relative h-[66vh] overflow-hidden [mask-image:linear-gradient(transparent,#000_16%,#000_80%,transparent)]">
      <motion.div animate={{ y }} transition={{ type: "spring", stiffness: 120, damping: 22, mass: 0.9 }} className="flex flex-col gap-[2.2vh] px-[1vw]">
        {lyrics.lines.map((l, i) => {
          const d = i - lyrics.index;
          const cur = d === 0;
          return (
            <motion.div
              key={i}
              ref={(el) => (refs.current[i] = el)}
              dir="auto"
              animate={{ opacity: cur ? 1 : d > 0 ? Math.max(0.16, 0.5 - (d - 1) * 0.1) : Math.max(0.1, 0.32 + d * 0.07), scale: cur ? 1 : 0.9, filter: `blur(${cur ? 0 : Math.min(3, Math.abs(d) * 0.6)}px)` }}
              transition={{ type: "spring", stiffness: 170, damping: 24 }}
              className="origin-left text-[clamp(26px,2.9vw,52px)] font-extrabold leading-[1.12] tracking-[-0.02em]"
            >
              {l.text ? (
                cur ? (
                  <span className="lyric-word" style={{ "--p": `${Math.round(lyrics.progress * 100)}%` }}>
                    {l.text}
                  </span>
                ) : (
                  l.text
                )
              ) : (
                <span className="opacity-60">• • •</span>
              )}
              {l.sub && <div className="mt-1 text-[0.5em] font-semibold text-white/70">{l.sub}</div>}
            </motion.div>
          );
        })}
      </motion.div>
    </div>
  );
}

/** "Lyrics early or late?" — moves this song's lyrics by half a second. */
export function TimingPill({ lyrics, className = "" }) {
  const ref = useRef(null);
  useExtraHit(ref);
  const ctx = useWidgetCtx();
  if (ctx.preview) return null;
  const o = lyrics.offset ?? 0;
  const label = o === 0 ? "Lyrics timing" : `Lyrics ${o > 0 ? "+" : "−"}${(Math.abs(o) / 1000).toFixed(1)} s`;
  return (
    <div
      ref={ref}
      className={`pointer-events-auto flex items-center gap-0.5 rounded-full bg-black/30 p-0.5 text-[12px] font-semibold text-white/85 opacity-55 backdrop-blur-md transition-opacity hover:opacity-100 ${className}`}
    >
      <button onClick={() => lyrics.nudge(-500)} title="Lyrics are early: show them later" className="rounded-full px-2.5 py-1 hover:bg-white/15">
        ‹ Later
      </button>
      <button onClick={lyrics.resetOffset} title="Back to the original timing" className="min-w-[96px] rounded-full px-2 py-1 tabular-nums hover:bg-white/15">
        {label}
      </button>
      <button onClick={() => lyrics.nudge(500)} title="Lyrics are late: show them earlier" className="rounded-full px-2.5 py-1 hover:bg-white/15">
        Earlier ›
      </button>
    </div>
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
  const pace = paceOf(lyrics.span ?? 5000);
  return (
    <div className="relative grid h-[64vh] place-items-center [perspective:1100px]">
      <AnimatePresence initial={false} custom={waiting ? "mid" : pace}>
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
          <FlowLine key={`${key}#${lyrics.index}`} text={lyrics.line} sub={lyrics.sub} progress={lyrics.progress} pace={pace} />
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
  const sv = useSongVideo(media, item, opts);
  // With the video filling the screen the cover shows the album art (one video playing, not two).
  const bgVideo = opts.videoBg && sv.video ? sv.video : null;
  const coverCtx = useMemo(() => (bgVideo ? { video: null, fail: sv.fail } : sv), [bgVideo, sv]);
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
  // The backdrop fills the whole screen; everything you read or click stays clear of the
  // taskbar (when it shows) and the Dock.
  const ins = useWorkArea();
  const dock = config.showDock === false ? 0 : 84;
  // Beat visualizer: bars along the bottom, a glow and the cover throbbing with the bass.
  const viz = opts.visualizer !== false && !!media?.playing;
  const spec = useSpectrum(viz);
  const glow = useRef(null);
  const coverBox = useRef(null);
  useBassPulse(spec, glow, (el, b) => {
    el.style.opacity = String(0.08 + b * 0.5);
    el.style.transform = `translate(-50%, -50%) scale(${0.9 + b * 0.35})`;
  });
  useBassPulse(spec, coverBox, (el, b) => (el.style.transform = `scale(${1 + b * 0.035})`));
  const clock = ["big", "small", "off"].includes(opts.clock) ? opts.clock : "big";
  const safe = { top: ins.top, left: ins.left, right: ins.right, bottom: Math.max(ins.bottom, dock) };

  return (
    <motion.div
      className="pointer-events-none fixed inset-0 overflow-hidden text-white"
      initial={{ opacity: 0, scale: 1.04 }}
      animate={{ opacity: 1, scale: 1 }}
      exit={{ opacity: 0, scale: 1.04 }}
      transition={{ duration: 0.6, ease: [0.16, 1, 0.3, 1] }}
    >
      <DesktopBackdrop art={media?.artUrl} tint={tint} playing={media?.playing} />
      <AnimatePresence>
        {bgVideo && media && (
          <motion.div key={bgVideo.src} className="absolute inset-0" initial={{ opacity: 0 }} animate={{ opacity: 1 }} exit={{ opacity: 0 }} transition={{ duration: 1 }}>
            <SongVideo media={media} video={bgVideo} onNone={sv.fail} />
            <div className="absolute inset-0 bg-[radial-gradient(ellipse_at_30%_40%,rgb(0_0_0/0.35),rgb(0_0_0/0.68))]" />
          </motion.div>
        )}
      </AnimatePresence>

      <AnimatePresence>
        {viz && (
          <motion.div key="viz" className="absolute inset-0" initial={{ opacity: 0 }} animate={{ opacity: 1 }} exit={{ opacity: 0 }} transition={{ duration: 0.8 }}>
            <div
              ref={glow}
              className="absolute left-[62%] top-1/2 h-[70vh] w-[70vh] rounded-full opacity-0 mix-blend-screen"
              style={{ background: `radial-gradient(circle, ${tint ? tintFor(tint, 0.55) : "rgb(255 255 255 / 0.3)"}, transparent 65%)` }}
            />
            <SpectrumBars spec={spec} className="absolute inset-x-0 bottom-0 h-[20vh] w-full opacity-40" />
          </motion.div>
        )}
      </AnimatePresence>

      <div className="absolute" style={safe}>
      {clock !== "off" && (
        <div className="absolute left-[5vw] top-[6vh] [text-shadow:0_4px_30px_rgb(0_0_0/0.25)]">
          <div
            className={`font-semibold leading-[0.95] tracking-[-0.045em] tabular-nums ${clock === "small" ? "text-[clamp(34px,3.6vw,64px)]" : "text-[clamp(64px,8.5vw,150px)]"}`}
          >
            {time}
          </div>
          <div className={`mt-2 font-medium text-white/80 ${clock === "small" ? "text-[clamp(13px,1.1vw,18px)]" : "text-[clamp(16px,1.45vw,24px)]"}`}>{date}</div>
        </div>
      )}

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
          className="absolute bottom-[5vh] flex flex-col"
          style={hasLyrics ? { left: "5vw", width: "min(34vw, 480px)" } : { left: "50%", transform: "translateX(-50%)", width: "min(40vw, 520px)", alignItems: "center" }}
        >
          <SongVideoCtx.Provider value={coverCtx}>
            <div
              style={{
                width: opts.style === "vinyl" ? `calc(${cover} * 1.42)` : opts.style === "video" && coverCtx.video ? `calc(${cover} * 1.778)` : cover,
                height: cover,
                maxWidth: "100%",
              }}
            >
              <div ref={coverBox} className="h-full w-full origin-bottom-left will-change-transform">
                <DesktopCover media={media} style={opts.style} />
              </div>
            </div>
          </SongVideoCtx.Provider>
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
          {opts.lyricsStyle === "scroll" && lyrics.synced ? <ScrollLyrics media={media} lyrics={lyrics} /> : <CinematicLyrics media={media} lyrics={lyrics} />}
        </div>
      )}
      {hasLyrics && lyrics.synced && (
        <div className="absolute bottom-[3vh] right-[3vw] flex w-[52vw] justify-center">
          <TimingPill lyrics={lyrics} />
        </div>
      )}
      </div>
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
      <Cover media={media} style={style} size={px} radius={Math.round(px * 0.06)} slide={0.42} wide />
    </div>
  );
}

