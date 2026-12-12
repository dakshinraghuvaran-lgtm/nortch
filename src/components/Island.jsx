import { useCallback, useEffect, useRef, useState } from "react";
import { AnimatePresence, motion } from "framer-motion";
import {
  BatteryCharging,
  BatteryLow,
  Bell,
  Calculator,
  Camera,
  ClipboardList,
  Clock3,
  FolderOpen,
  Inbox,
  LayoutGrid,
  Lock,
  Monitor,
  Music2,
  NotebookPen,
  Pause,
  Play,
  RotateCcw,
  Settings as SettingsIcon,
  Smile,
  Timer,
  X,
  Zap,
} from "lucide-react";
import { useWeather } from "../hooks/useWeather";
import { GlassBackdrop } from "./GlassBackdrop";
import { CompactLyrics, CompactMedia, FluidArt, LyricsPanel, MediaPanel } from "./IslandMedia";
import { DropZone, ShelfPanel, useClipboard, useFileDrop, useShelf } from "./IslandShelf";
import { AppsPanel } from "./IslandApps";
import LocalPlayer from "./LocalPlayer";
import { RollingText, SCENES, Scene } from "./MoreWidgets";
import { BeatGlow, CompactDownload, DoneCard, HudView, ShotCard, UpdateCard, useDownloads, useHud, useShot, useUpdate } from "./IslandExtras";
import { invoke, isTauri } from "../lib/tauri";
import { useHitArea } from "../hooks/useHitArea";
import { useClock } from "../hooks/useClock";
import { useNowPlaying } from "../hooks/useNowPlaying";
import { lyricsScriptOf, useLyrics } from "../hooks/useLyrics";
import { tintFor, accentFor, useArtColor } from "../hooks/useArtColor";
import { TIMER_PRESETS, clock, useTimer } from "../hooks/useTimer";

/*
 * Dynamic Island, the way iPhone does it:
 *
 *   idle      small pill (just the time — a desktop has no camera to hide)
 *   activity  grows sideways only while something is happening:
 *             music playing → art + waveform, timer running → countdown
 *             (both → the timer splits off into its own bubble)
 *   hover     opens into the full bar: Music / Shelf / Timer / Clock
 *   drop      files dragged near it: drop them on the Shelf
 *   alert     timer done, charger plugged in, battery low, files added
 *
 * Music that's paused stops counting as activity after a few seconds, so the
 * island goes back to its small resting size — it doesn't sit stretched forever.
 */

const SPRING = { type: "spring", stiffness: 400, damping: 33, mass: 0.9 };

const SIZE = {
  idle: { width: 128, height: 32, borderRadius: 16 },
  idleShelf: { width: 156, height: 32, borderRadius: 16 },
  drop: { width: 400, height: 96, borderRadius: 40 },
  // Live Activities stay compact, like the iPhone: art on one side, waveform on the other.
  compactMedia: { width: 200, height: 32, borderRadius: 16 },
  compactTimer: { width: 184, height: 32, borderRadius: 16 },
  alert: { width: 372, height: 76, borderRadius: 38 },
  // Volume / brightness / Caps Lock bar.
  hud: { width: 290, height: 34, borderRadius: 17 },
  // A screenshot with Save / Open.
  shot: { width: 372, height: 108, borderRadius: 36 },
  compactDownload: { width: 250, height: 32, borderRadius: 16 },
  downloadDone: { width: 392, height: 76, borderRadius: 38 },
  update: { width: 392, height: 76, borderRadius: 38 },
  // The line being sung, in the small island (a little bigger, in the album's colours).
  compactLyrics: { width: 360, height: 36, borderRadius: 18 },
  // The open island with lyrics: art, song name and the words.
  lyrics: { width: 480, height: 272, borderRadius: 46 },
  // All panels share one size, so switching never moves the edge out from under the pointer.
  media: { width: 430, height: 222, borderRadius: 44 },
  shelf: { width: 430, height: 222, borderRadius: 44 },
  timer: { width: 430, height: 222, borderRadius: 44 },
  clock: { width: 430, height: 222, borderRadius: 44 },
  shortcuts: { width: 430, height: 222, borderRadius: 44 },
  apps: { width: 430, height: 222, borderRadius: 44 },
};

const ENTER_DELAY = 80;
/** The island closes this long after the pointer has fully left it. */
const LEAVE_DELAY = 500;
/** Around the open island, still counts as "on the island" (CSS px). */
const KEEP_OPEN_MARGIN = 14;
const TOP_GAP = 6; // pt-1.5
/** Paused music stays as a Live Activity this long, then the island rests. */
const PAUSED_LINGER = 6000;
const ORANGE = "text-sys-orange dark:text-sys-orange-dark";

export default function Island({ config, theme }) {
  const wrapRef = useRef(null);
  const viewRef = useRef("idle");
  const sizeRef = useRef(SIZE.idle);
  const lyricsOpenRef = useRef(false);
  // The zone that keeps the island open is where it *will* be, not just where it is
  // mid-animation, plus a small margin — so it only closes once the pointer has
  // really left it (and doesn't close while it's still growing under the pointer).
  const { hovered, dragNear, domHandlers } = useHitArea(() => {
    const r = wrapRef.current?.getBoundingClientRect();
    if (!r) return null;
    const target = sizeRef.current;
    const open = OPEN_VIEWS.includes(viewRef.current);
    const m = open ? KEEP_OPEN_MARGIN : 0;
    // With lyrics the Music panel is bigger than the others: keep the bigger zone while
    // open, so switching to a smaller panel doesn't leave the pointer "outside".
    const big = open && lyricsOpenRef.current ? SIZE.lyrics : null;
    const tw = Math.max(target?.width ?? r.width, big?.width ?? 0);
    const th = Math.max(target?.height ?? r.height, big?.height ?? 0);
    const tx = (window.innerWidth - tw) / 2;
    const left = Math.min(r.left, tx) - m;
    const top = Math.min(r.top, TOP_GAP) - (open ? Math.min(m, TOP_GAP) : 0);
    const right = Math.max(r.right, tx + tw) + m;
    const bottom = Math.max(r.bottom, TOP_GAP + th) + m;
    return { x: left, y: top, width: right - left, height: bottom - top };
  });

  // Settings → Music → "Show in the Dynamic Island" off: the music only shows in the widget.
  const playingNow = useNowPlaying();
  const media = config.music?.inIsland === false ? null : playingNow;
  const artRgb = useArtColor(config.island?.adaptiveColor === false ? null : media?.artUrl);
  const accent = accentFor(artRgb, theme);
  const musicActive = useMusicActivity(media);
  const lyricsScript = lyricsScriptOf(config);
  const lyricsLook = config.island?.lyricsLook === "echo" ? "echo" : "nortch";
  const lyrics = useLyrics(media, config.island?.lyrics !== false, lyricsScript);
  // The A / அ button: English letters ⇄ the song's own script (saved, so it sticks).
  const setLyricsScript = (v) => invoke("save_config", { config: { ...config, island: { ...config.island, lyricsScript: v } } });
  const hasLyrics = !!lyrics && (lyrics.synced || !!lyrics.plain);
  // The open Music panel shows the lyrics by default; the mic button flips to the classic player.
  const [classic, setClassic] = useState(false);
  const lyricsPanel = hasLyrics && !classic;
  const liveLyrics = !!lyrics?.synced && !!media?.playing && config.island?.liveLyrics !== false;

  // Short-lived activities: { kind: "timer" | "charging" | "low" | "shelf", ... }
  const [alert, setAlert] = useState(null);
  const chime = config.island?.chime !== false;
  const onDone = useCallback(() => {
    setAlert({ kind: "timer" });
    if (chime) playChime();
  }, [chime]);
  const timer = useTimer(onDone);
  useEffect(() => {
    if (!alert) return;
    const t = setTimeout(() => setAlert(null), alert.kind === "timer" ? 10_000 : 3200);
    return () => clearTimeout(t);
  }, [alert]);
  useBatteryAlerts(setAlert);
  const hud = useHud(config.island?.hud !== false);
  const [shot, setShot] = useShot(config.island?.shotPreview !== false);
  const downloads = useDownloads(config.island?.downloads !== false);
  const [update, setUpdate] = useUpdate();

  const shelf = useShelf();
  const clips = useClipboard();
  // After files are dropped, the island opens on the Shelf to show them.
  const preferShelf = useRef(false);
  const drop = useFileDrop(async (paths) => {
    const added = await shelf.add(paths);
    setAlert({ kind: "shelf", count: added || paths.length });
    preferShelf.current = true;
    setPanel("shelf");
  });

  // Hover (debounced) → expanded. Which panel opens depends on what's going on.
  const [expanded, setExpanded] = useState(false);
  const [hold, setHold] = useState(false); // dragging the progress bar
  const [panel, setPanel] = useState("clock");
  // Which panels the open island has (Settings → Dynamic Island).
  const enabled = (config.island?.panels?.length ? config.island.panels : ["media", "shelf", "apps", "shortcuts", "clock"]).filter((p) => PANEL_META[p]);
  const hoverTarget = useRef("pill");
  const openState = hovered || hold;
  useEffect(() => {
    const t = setTimeout(
      () => {
        if (openState && !expanded) {
          const shelfFirst = preferShelf.current && enabled.includes("shelf");
          preferShelf.current = false;
          setPanel(
            shelfFirst
              ? "shelf"
              : hoverTarget.current === "bubble" || (timer.active && !musicActive && enabled.includes("timer"))
              ? "timer"
              : musicActive && enabled.includes("media")
                ? "media"
                : enabled.find((p) => p !== "media" || media) ?? "clock"
          );
        }
        setExpanded(openState);
      },
      openState ? ENTER_DELAY : LEAVE_DELAY
    );
    return () => clearTimeout(t);
  }, [openState]); // eslint-disable-line react-hooks/exhaustive-deps

  const panels = enabled.filter((p) => p !== "media" || media);
  if (!panels.length) panels.push("clock");
  const shownPanel = panels.includes(panel) ? panel : panels[0];

  let view;
  if (dragNear || drop.over) view = "drop";
  else if (hud) view = "hud";
  else if (shot) view = "shot";
  else if (downloads.done) view = "downloadDone";
  else if (update) view = "update";
  else if (alert) view = "alert";
  else if (expanded) view = shownPanel;
  else if (musicActive) view = "compactMedia";
  else if (downloads.active.length) view = "compactDownload";
  else if (timer.active) view = "compactTimer";
  else view = shelf.files.length ? "idleShelf" : "idle";
  const showBubble = view === "compactMedia" && timer.active;
  const isExpanded = OPEN_VIEWS.includes(view);
  const lyricsOpen = view === "media" && lyricsPanel;
  const lyricsCompact = view === "compactMedia" && liveLyrics;
  const vibrant = lyricsOpen || lyricsCompact;
  const size = lyricsOpen ? SIZE.lyrics : lyricsCompact ? SIZE.compactLyrics : SIZE[view];
  const contentKey = view + (lyricsOpen || lyricsCompact ? ":lyrics" : "");
  viewRef.current = view;
  sizeRef.current = size;
  lyricsOpenRef.current = lyricsPanel && panels.includes("media");

  const lastWheel = useRef(0);
  const onWheel = (e) => {
    if (!isExpanded) return;
    const d = Math.abs(e.deltaX) > Math.abs(e.deltaY) ? e.deltaX : e.deltaY;
    const now = Date.now();
    if (Math.abs(d) < 8 || now - lastWheel.current < 350) return;
    lastWheel.current = now;
    const i = panels.indexOf(shownPanel);
    setPanel(panels[(i + (d > 0 ? 1 : -1) + panels.length) % panels.length]);
  };

  return (
    <div className="pointer-events-none fixed inset-x-0 top-0 flex justify-center pt-1.5">
      {isTauri && <LocalPlayer config={config} />}
      <div ref={wrapRef} {...domHandlers} {...drop.dom} className="pointer-events-auto flex items-start gap-2">
        <div className="relative">
        <BeatGlow on={config.island?.beatGlow !== false && !!media?.playing} rgb={artRgb} radius={size.borderRadius} />
        <motion.div
          initial={false}
          animate={size}
          transition={SPRING}
          onPointerEnter={() => (hoverTarget.current = "pill")}
          onWheel={onWheel}
          className="relative overflow-hidden text-black shadow-[0_8px_28px_-6px_rgb(0_0_0/0.35)] dark:text-white"
          style={{ willChange: "width, height" }}
        >
          <Surface
            theme={theme}
            tint={view === "media" || vibrant ? artRgb : null}
            art={vibrant ? media?.artUrl : null}
            vibrant={vibrant}
            echo={lyricsLook === "echo"}
            playing={!!media?.playing}
          />

          <AnimatePresence mode="popLayout" initial={false}>
            <motion.div
              key={contentKey}
              className="absolute inset-0"
              initial={{ opacity: 0, scale: 0.9, filter: "blur(6px)" }}
              animate={{ opacity: 1, scale: 1, filter: "blur(0px)", transition: { ...SPRING, delay: 0.06 } }}
              exit={{ opacity: 0, scale: 0.94, filter: "blur(8px)", transition: { duration: 0.14 } }}
            >
              {(view === "idle" || view === "idleShelf") && <Idle config={config} shelfCount={shelf.files.length} />}
              {view === "drop" && <DropZone active={drop.over} />}
              {view === "shelf" && (
                <ShelfPanel
                  shelf={shelf}
                  clips={clips}
                  dropEnabled={!isTauri || !!config.island?.shelfDrop}
                  clipboardOn={config.island?.clipboard !== false}
                />
              )}
              {view === "compactMedia" &&
                (lyricsCompact ? <CompactLyrics media={media} lyrics={lyrics} /> : <CompactMedia media={media} accent={accent} />)}
              {view === "compactTimer" && <CompactTimer timer={timer} />}
              {view === "hud" && <HudView hud={hud} />}
              {view === "shot" && <ShotCard shot={shot} onDone={() => setShot(null)} />}
              {view === "compactDownload" && <CompactDownload active={downloads.active} />}
              {view === "downloadDone" && <DoneCard done={downloads.done} onDone={downloads.clearDone} />}
              {view === "update" && <UpdateCard info={update} onDone={() => setUpdate(null)} />}
              {view === "media" &&
                (lyricsOpen ? (
                  <LyricsPanel
                    media={media}
                    lyrics={lyrics}
                    look={lyricsLook}
                    onHold={setHold}
                    onClassic={() => setClassic(true)}
                    onScript={isTauri ? setLyricsScript : null}
                    floating={!!config.music?.floating}
                    onFloat={() => invoke("save_config", { config: { ...config, music: { ...(config.music ?? {}), floating: !config.music?.floating } } })}
                  />
                ) : (
                  <MediaPanel media={media} accent={accent} onHold={setHold} onLyrics={hasLyrics ? () => setClassic(false) : null} />
                ))}
              {view === "timer" && <TimerPanel timer={timer} />}
              {view === "clock" && <ClockPanel config={config} />}
              {view === "apps" && <AppsPanel config={config} />}
              {view === "shortcuts" && <ShortcutsPanel />}
              {view === "alert" && alert.kind === "timer" && (
                <TimerAlert
                  onRepeat={() => {
                    setAlert(null);
                    timer.start(timer.total / 60_000);
                  }}
                  onDismiss={() => setAlert(null)}
                />
              )}
              {view === "alert" && alert.kind !== "timer" && <InfoAlert alert={alert} />}
            </motion.div>
          </AnimatePresence>

          <AnimatePresence>
            {isExpanded && panels.length > 1 && (
              <PanelSwitcher panels={panels} current={shownPanel} onPick={setPanel} onDark={lyricsOpen} />
            )}
          </AnimatePresence>
        </motion.div>
        </div>

        <AnimatePresence>
          {showBubble && (
            <motion.div
              key="bubble"
              initial={{ opacity: 0, scale: 0.3, x: -30 }}
              animate={{ opacity: 1, scale: 1, x: 0 }}
              exit={{ opacity: 0, scale: 0.3, x: -30 }}
              transition={SPRING}
              onPointerEnter={() => (hoverTarget.current = "bubble")}
              className="relative grid h-[32px] w-[32px] place-items-center overflow-hidden rounded-full shadow-[0_8px_28px_-6px_rgb(0_0_0/0.35)]"
            >
              <Surface theme={theme} />
              <Ring size={22} stroke={2.6} progress={timer.progress} className={ORANGE} />
              <Timer size={10} strokeWidth={2.8} className={`absolute ${ORANGE}`} />
            </motion.div>
          )}
        </AnimatePresence>
      </div>
    </div>
  );
}

/** True while music plays, and for a few seconds after it pauses. */
function useMusicActivity(media) {
  const playing = !!media?.playing;
  const [active, setActive] = useState(playing);
  useEffect(() => {
    if (playing) {
      setActive(true);
      return;
    }
    if (!media) {
      setActive(false);
      return;
    }
    const t = setTimeout(() => setActive(false), PAUSED_LINGER);
    return () => clearTimeout(t);
  }, [playing, !!media]); // eslint-disable-line react-hooks/exhaustive-deps
  return active && !!media;
}

/* ---------------- surfaces ---------------- */

function Surface({ theme, tint = null, art = null, vibrant = false, echo = false, playing = true }) {
  return (
    <>
      {theme === "light" ? (
        <>
          <GlassBackdrop />
          <div className="pointer-events-none absolute inset-0 rounded-[inherit] bg-white/80 backdrop-blur-2xl" />
          <div className="pointer-events-none absolute inset-0 rounded-[inherit] ring-1 ring-inset ring-black/[0.07]" />
        </>
      ) : (
        <div className="pointer-events-none absolute inset-0 rounded-[inherit] bg-black" />
      )}
      {/* Album-art tint, like Apple Music's Live Activity */}
      <motion.div
        className="pointer-events-none absolute inset-0 rounded-[inherit]"
        initial={false}
        animate={{ opacity: tint ? 1 : 0 }}
        transition={{ duration: 0.6 }}
        style={{
          background: `radial-gradient(120% 140% at 0% 0%, ${tintFor(tint, theme === "dark" ? 0.42 : 0.28)} 0%, ${tintFor(
            tint,
            theme === "dark" ? 0.12 : 0.08
          )} 45%, transparent 75%)`,
        }}
      />
      {/* Lyrics: the album art itself, blurred and saturated, behind white text */}
      <AnimatePresence>
        {vibrant && echo && (
          <motion.div
            key="echo"
            className="pointer-events-none absolute inset-0 rounded-[inherit]"
            initial={{ opacity: 0 }}
            animate={{ opacity: 1 }}
            exit={{ opacity: 0 }}
            transition={{ duration: 0.5 }}
          >
            <FluidArt art={art} tint={tint} playing={playing} />
          </motion.div>
        )}
        {vibrant && !echo && (
          <motion.div
            key="vibrant"
            className="pointer-events-none absolute inset-0 overflow-hidden rounded-[inherit]"
            initial={{ opacity: 0 }}
            animate={{ opacity: 1 }}
            exit={{ opacity: 0 }}
            transition={{ duration: 0.5 }}
            style={{ background: tint ? `rgb(${tint.join(" ")})` : "#2c2c2e" }}
          >
            <AnimatePresence initial={false}>
              {art && (
                <motion.img
                  key={art}
                  src={art}
                  alt=""
                  draggable={false}
                  className="absolute left-1/2 top-1/2 h-[240%] w-[160%] max-w-none -translate-x-1/2 -translate-y-1/2 object-cover blur-2xl saturate-[1.6]"
                  initial={{ opacity: 0 }}
                  animate={{ opacity: 0.9 }}
                  exit={{ opacity: 0 }}
                  transition={{ duration: 0.8 }}
                />
              )}
            </AnimatePresence>
            <div className="absolute inset-0 bg-gradient-to-b from-black/25 via-black/30 to-black/45" />
          </motion.div>
        )}
      </AnimatePresence>
    </>
  );
}

/* ---------------- compact ---------------- */

function Idle({ config, shelfCount }) {
  const now = useClock();
  return (
    <div className="flex h-full items-center justify-center gap-2.5">
      {shelfCount > 0 && (
        <span className="flex items-center gap-1 text-[11px] font-semibold text-sys-blue dark:text-sys-blue-dark">
          <Inbox size={13} strokeWidth={2.4} />
          {shelfCount}
        </span>
      )}
      <RollingText text={timeString(now, config.island?.use24h)} className="text-[12.5px] font-semibold tabular-nums tracking-tight opacity-85" />
    </div>
  );
}

/** Watches the battery: "Charging" when the charger goes in, a warning at 20 % and 10 %. */
function useBatteryAlerts(setAlert) {
  const last = useRef(null);
  useEffect(() => {
    if (!isTauri) return;
    const poll = () =>
      invoke("system_stats", {}, null).then((s) => {
        const b = s?.battery;
        if (!b) return;
        const prev = last.current;
        if (prev && !prev.pluggedIn && b.pluggedIn) setAlert({ kind: "charging", percent: b.percent });
        if (prev && !b.pluggedIn && ((prev.percent > 20 && b.percent <= 20) || (prev.percent > 10 && b.percent <= 10)))
          setAlert({ kind: "low", percent: b.percent });
        last.current = b;
      });
    poll();
    const id = setInterval(poll, 4000);
    return () => clearInterval(id);
  }, [setAlert]);
}

function InfoAlert({ alert }) {
  const meta = {
    charging: { Icon: BatteryCharging, tone: "text-[#34c759]", title: "Charging", body: `${alert.percent}%` },
    low: { Icon: BatteryLow, tone: "text-[#ff3b30]", title: "Low Battery", body: `${alert.percent}% remaining` },
    shelf: {
      Icon: Inbox,
      tone: "text-sys-blue dark:text-sys-blue-dark",
      title: "Added to Shelf",
      body: `${alert.count} item${alert.count === 1 ? "" : "s"} · point at the island to see them`,
    },
  }[alert.kind];
  if (!meta) return null;
  const { Icon } = meta;
  return (
    <div className="flex h-full items-center gap-3 px-5">
      <motion.div
        className={`grid h-11 w-11 place-items-center rounded-full bg-current/15 ${meta.tone}`}
        initial={{ scale: 0.4, rotate: -20 }}
        animate={{ scale: 1, rotate: 0 }}
        transition={SPRING}
      >
        <Icon size={24} strokeWidth={2.2} />
      </motion.div>
      <div className="min-w-0">
        <div className={`text-[13px] font-semibold ${meta.tone}`}>{meta.title}</div>
        <div className="truncate text-[15px] font-semibold leading-tight">{meta.body}</div>
      </div>
    </div>
  );
}

function CompactTimer({ timer }) {
  return (
    <div className={`flex h-full items-center justify-between px-3 ${ORANGE}`}>
      <Timer size={15} strokeWidth={2.4} />
      <span className="text-[13.5px] font-semibold tabular-nums">{clock(timer.remaining)}</span>
    </div>
  );
}

/* ---------------- expanded panels ---------------- */

function TimerPanel({ timer }) {
  if (!timer.active) {
    return (
      <div className="flex h-[178px] flex-col px-6 pt-5">
        <div className={`flex items-center gap-2 ${ORANGE}`}>
          <Timer size={18} strokeWidth={2.4} />
          <span className="text-[15px] font-semibold">Timer</span>
          <span className="ml-auto text-[12px] font-medium text-black/40 dark:text-white/40">Choose a length</span>
        </div>
        <div className="mt-auto mb-2 flex justify-between">
          {TIMER_PRESETS.map((m) => (
            <motion.button
              key={m}
              onClick={() => timer.start(m)}
              whileHover={{ scale: 1.06 }}
              whileTap={{ scale: 0.9 }}
              transition={SPRING}
              className="grid h-[76px] w-[76px] place-items-center rounded-full bg-black/[0.06] dark:bg-white/[0.11]"
            >
              <span className="leading-none">
                <span className="block text-[24px] font-semibold tabular-nums">{m}</span>
                <span className="block text-[11px] font-medium text-black/50 dark:text-white/50">min</span>
              </span>
            </motion.button>
          ))}
        </div>
      </div>
    );
  }
  return (
    <div className="flex h-[178px] items-center gap-6 px-6">
      <div className={`relative grid shrink-0 place-items-center ${ORANGE}`}>
        <Ring size={128} stroke={7} progress={timer.progress} />
        <div className="absolute text-center">
          <div className="text-[30px] font-light leading-none tabular-nums tracking-tight">{clock(timer.remaining)}</div>
          <div className="mt-1 text-[11px] font-semibold uppercase tracking-wider opacity-80">
            {timer.state === "paused" ? "Paused" : "Timer"}
          </div>
        </div>
      </div>
      <div className="flex flex-1 flex-col gap-3">
        <div className="text-[13px] text-black/55 dark:text-white/55">
          {Math.round(timer.total / 60_000)} minute timer
          {timer.state === "running" && (
            <>
              {" · ends "}
              {new Date(Date.now() + timer.remaining).toLocaleTimeString(undefined, { hour: "numeric", minute: "2-digit" })}
            </>
          )}
        </div>
        <div className="flex gap-2.5">
          <CircleButton onClick={timer.toggle} label={timer.state === "running" ? "Pause" : "Resume"} tone="orange">
            {timer.state === "running" ? (
              <Pause size={19} fill="currentColor" strokeWidth={0} />
            ) : (
              <Play size={19} fill="currentColor" strokeWidth={0} className="ml-0.5" />
            )}
          </CircleButton>
          <CircleButton onClick={timer.cancel} label="Cancel">
            <X size={19} strokeWidth={2.6} />
          </CircleButton>
        </div>
      </div>
    </div>
  );
}

/** The island clock's background: a moving scene or your own video or photo (Settings → Dynamic Island). */
export const islandClockMedia = (config) => {
  const file = config.island?.clockMedia;
  return { item: { id: "island-clock" }, opts: { media: file ? [file] : [] } };
};

function ClockPanel({ config }) {
  const now = useClock();
  const secs = now.getSeconds();
  const weather = useWeather(config.widgets?.city, !!config.widgets?.fahrenheit);
  const bg = SCENES.some(([k]) => k === config.island?.clockBg) ? config.island.clockBg : null;
  const { item, opts } = islandClockMedia(config);
  const on = bg && (bg !== "mine" || opts.media.length > 0);
  const sub = on ? "text-white/80" : "text-black/55 dark:text-white/55";
  return (
    <div className={`relative flex h-[178px] items-center justify-between overflow-hidden px-7 ${on ? "mx-1.5 rounded-[32px] text-white" : ""}`}>
      {on && (
        <motion.div className="absolute inset-0" initial={{ opacity: 0, scale: 1.08 }} animate={{ opacity: 1, scale: 1 }} transition={{ duration: 0.6, ease: "easeOut" }}>
          <Scene scene={bg} item={item} opts={opts} />
          <div className="absolute inset-0 bg-gradient-to-r from-black/35 to-transparent" />
        </motion.div>
      )}
      <div className="relative" style={on ? { textShadow: "0 2px 16px rgb(0 0 0 / 0.35)" } : undefined}>
        <RollingText text={timeString(now, config.island?.use24h)} className="text-[54px] font-semibold leading-none tabular-nums tracking-tight" />
        <div className={`mt-2 text-[14px] ${sub}`}>
          {now.toLocaleDateString(undefined, { weekday: "long", day: "numeric", month: "long" })}
        </div>
        <div className={`mt-3 h-[3px] w-40 overflow-hidden rounded-full ${on ? "bg-white/25" : "bg-black/10 dark:bg-white/15"}`}>
          <motion.div
            className={`h-full rounded-full ${on ? "bg-white/90" : "bg-black/50 dark:bg-white/70"}`}
            initial={false}
            animate={{ width: `${((secs + 1) / 60) * 100}%` }}
            transition={{ duration: secs === 59 ? 0 : 0.9, ease: "linear" }}
          />
        </div>
      </div>
      <div className="relative flex flex-col items-center gap-2">
        <div className={`flex h-[78px] w-[72px] flex-col items-center justify-center rounded-[18px] ${on ? "bg-white/20 backdrop-blur-md" : "bg-black/[0.05] dark:bg-white/[0.1]"}`}>
          <span className="text-[11px] font-bold uppercase tracking-wide text-[#ff3b30] dark:text-[#ff453a]">
            {now.toLocaleDateString(undefined, { weekday: "short" })}
          </span>
          <span className="text-[34px] font-medium leading-none tabular-nums">{now.getDate()}</span>
        </div>
        {weather && !weather.error && (
          <div className="flex items-center gap-1 text-[13px] font-semibold" title={`${weather.place} · ${weather.label}`}>
            <weather.Icon size={15} className="text-sys-blue dark:text-sys-blue-dark" />
            {weather.temp}°
          </div>
        )}
      </div>
    </div>
  );
}

/** Quick actions (like Control Center): one click away from the island. */
const SHORTCUTS = [
  { id: "screenshot", label: "Screenshot", Icon: Camera, tint: "#ff375f" },
  { id: "clipboard", label: "Clipboard", Icon: ClipboardList, tint: "#ff9f0a" },
  { id: "emoji", label: "Emoji", Icon: Smile, tint: "#ffd60a" },
  { id: "lock", label: "Lock", Icon: Lock, tint: "#8e8e93" },
  { id: "desktop", label: "Desktop", Icon: Monitor, tint: "#0a84ff" },
  { id: "taskview", label: "Task View", Icon: LayoutGrid, tint: "#5e5ce6" },
  { id: "explorer", label: "Files", Icon: FolderOpen, tint: "#64d2ff" },
  { id: "calculator", label: "Calculator", Icon: Calculator, tint: "#30d158" },
  { id: "notepad", label: "Notepad", Icon: NotebookPen, tint: "#bf5af2" },
  { id: "settings", label: "Settings", Icon: SettingsIcon, tint: "#636366" },
];

function ShortcutsPanel() {
  return (
    <div className="grid h-[178px] grid-cols-5 content-center gap-x-2 gap-y-3 px-5">
      {SHORTCUTS.map(({ id, label, Icon, tint }, i) => (
        <motion.button
          key={id}
          onClick={() => invoke("quick_action", { name: id })}
          initial={{ opacity: 0, scale: 0.6, y: 8 }}
          animate={{ opacity: 1, scale: 1, y: 0, transition: { ...SPRING, delay: i * 0.02 } }}
          whileHover={{ scale: 1.08 }}
          whileTap={{ scale: 0.88 }}
          className="flex flex-col items-center gap-1"
          title={label}
        >
          <span
            className="grid h-11 w-11 place-items-center rounded-full text-white shadow-[0_3px_10px_-3px_rgb(0_0_0/0.4)]"
            style={{ background: tint }}
          >
            <Icon size={19} strokeWidth={2.2} />
          </span>
          <span className="text-[10.5px] font-medium text-black/65 dark:text-white/70">{label}</span>
        </motion.button>
      ))}
    </div>
  );
}

function TimerAlert({ onRepeat, onDismiss }) {
  return (
    <div className="flex h-full items-center justify-between px-4">
      <div className="flex items-center gap-3">
        <motion.div
          className={`grid h-11 w-11 place-items-center rounded-full bg-sys-orange/20 ${ORANGE}`}
          animate={{ rotate: [0, -14, 12, -10, 8, 0] }}
          transition={{ duration: 0.9, repeat: Infinity, repeatDelay: 1.2 }}
        >
          <Bell size={20} fill="currentColor" strokeWidth={0} />
        </motion.div>
        <div>
          <div className={`text-[13px] font-semibold ${ORANGE}`}>Timer</div>
          <div className="text-[19px] font-semibold leading-tight">Done</div>
        </div>
      </div>
      <div className="flex gap-2">
        <CircleButton onClick={onRepeat} label="Repeat" tone="orange">
          <RotateCcw size={18} strokeWidth={2.6} />
        </CircleButton>
        <CircleButton onClick={onDismiss} label="Stop">
          <X size={19} strokeWidth={2.6} />
        </CircleButton>
      </div>
    </div>
  );
}

/* ---------------- pieces ---------------- */

const OPEN_VIEWS = ["media", "apps", "shelf", "timer", "clock", "shortcuts"];

export const PANEL_META = {
  apps: { Icon: LayoutGrid, label: "Apps" },
  shortcuts: { Icon: Zap, label: "Shortcuts" },
  media: { Icon: Music2, label: "Music" },
  shelf: { Icon: Inbox, label: "Shelf" },
  timer: { Icon: Timer, label: "Timer" },
  clock: { Icon: Clock3, label: "Clock" },
};

/** Small segmented control at the bottom of the open island: Music · Timer · Clock. */
function PanelSwitcher({ panels, current, onPick, onDark = false }) {
  return (
    <motion.div
      initial={{ opacity: 0, y: 6 }}
      animate={{ opacity: 1, y: 0, transition: { ...SPRING, delay: 0.1 } }}
      exit={{ opacity: 0, transition: { duration: 0.1 } }}
      className="absolute inset-x-0 bottom-2.5 flex justify-center"
    >
      <div className={`relative flex gap-0.5 rounded-full p-0.5 ${onDark ? "bg-white/[0.14]" : "bg-black/[0.05] dark:bg-white/[0.09]"}`}>
        {panels.map((p) => {
          const { Icon, label } = PANEL_META[p];
          const active = p === current;
          return (
            <button
              key={p}
              onClick={() => onPick(p)}
              aria-label={label}
              title={label}
              className={`relative flex h-6 items-center gap-1 rounded-full px-2.5 text-[11px] font-semibold transition-colors ${
                onDark
                  ? active
                    ? "text-black"
                    : "text-white/60 hover:text-white/90"
                  : active
                    ? "text-black dark:text-white"
                    : "text-black/45 hover:text-black/75 dark:text-white/45 dark:hover:text-white/80"
              }`}
            >
              {active && (
                <motion.span
                  layoutId="panel-pill"
                  className={`absolute inset-0 rounded-full bg-white shadow-[0_1px_3px_rgb(0_0_0/0.15)] ${
                    onDark ? "" : "dark:bg-white/[0.16] dark:shadow-none"
                  }`}
                  transition={SPRING}
                />
              )}
              <Icon size={12} strokeWidth={2.4} className="relative" />
              <span className="relative">{label}</span>
            </button>
          );
        })}
      </div>
    </motion.div>
  );
}

function CircleButton({ onClick, label, tone, children }) {
  return (
    <motion.button
      onClick={onClick}
      aria-label={label}
      whileTap={{ scale: 0.86 }}
      whileHover={{ scale: 1.05 }}
      transition={SPRING}
      className={`grid h-11 w-11 place-items-center rounded-full ${
        tone === "orange"
          ? `bg-sys-orange/20 dark:bg-sys-orange-dark/25 ${ORANGE}`
          : "bg-black/[0.08] text-black/70 dark:bg-white/[0.18] dark:text-white"
      }`}
    >
      {children}
    </motion.button>
  );
}

function Ring({ size, stroke, progress, className = "" }) {
  const r = (size - stroke) / 2;
  const c = 2 * Math.PI * r;
  return (
    <svg width={size} height={size} className={`-rotate-90 ${className}`}>
      <circle cx={size / 2} cy={size / 2} r={r} fill="none" stroke="currentColor" strokeOpacity=".25" strokeWidth={stroke} />
      <circle
        cx={size / 2}
        cy={size / 2}
        r={r}
        fill="none"
        stroke="currentColor"
        strokeWidth={stroke}
        strokeLinecap="round"
        strokeDasharray={c}
        strokeDashoffset={c * Math.min(1, Math.max(0, progress))}
        style={{ transition: "stroke-dashoffset .3s linear" }}
      />
    </svg>
  );
}

function timeString(d, use24h) {
  return d.toLocaleTimeString(undefined, { hour: "numeric", minute: "2-digit", hour12: !use24h });
}

/** Short two-tone chime (no audio files needed). */
function playChime() {
  try {
    const ctx = new (window.AudioContext || window.webkitAudioContext)();
    const t0 = ctx.currentTime;
    [
      [880, 0],
      [1318.5, 0.16],
    ].forEach(([f, at]) => {
      const o = ctx.createOscillator();
      const g = ctx.createGain();
      o.type = "sine";
      o.frequency.value = f;
      g.gain.setValueAtTime(0.0001, t0 + at);
      g.gain.exponentialRampToValueAtTime(0.16, t0 + at + 0.015);
      g.gain.exponentialRampToValueAtTime(0.0001, t0 + at + 1.1);
      o.connect(g).connect(ctx.destination);
      o.start(t0 + at);
      o.stop(t0 + at + 1.2);
    });
    setTimeout(() => ctx.close(), 2000);
  } catch {
    /* audio unavailable */
  }
}
