import { useCallback, useEffect, useRef, useState } from "react";
import { AnimatePresence, motion } from "framer-motion";
import { Bell, FastForward, Pause, Play, Rewind, RotateCcw, Timer, X } from "lucide-react";
import { GlassBackdrop } from "./GlassBackdrop";
import { useHitArea } from "../hooks/useHitArea";
import { useClock } from "../hooks/useClock";
import { mmss, useNowPlaying } from "../hooks/useNowPlaying";
import { accentFor, tintFor, useArtColor } from "../hooks/useArtColor";
import { TIMER_PRESETS, clock, useTimer } from "../hooks/useTimer";

/*
 * Dynamic Island, the way iPhone does it:
 *   idle      small pill (shows the time — a desktop has no camera to hide)
 *   compact   album art + waveform, or timer icon + countdown
 *             (both at once → the timer splits off into its own bubble)
 *   expanded  on hover: Now Playing / Timer / Clock (scroll or the dots to switch)
 *   alert     timer done
 * Black in dark mode, frosted white in light mode; tinted by the album art.
 */

const SPRING = { type: "spring", stiffness: 420, damping: 34, mass: 0.9 };

const SIZE = {
  idle: { width: 150, height: 34, borderRadius: 17 },
  compactMedia: { width: 290, height: 34, borderRadius: 17 },
  compactTimer: { width: 240, height: 34, borderRadius: 17 },
  alert: { width: 380, height: 78, borderRadius: 39 },
  media: { width: 420, height: 196, borderRadius: 42 },
  timer: { width: 420, height: 112, borderRadius: 42 },
  clock: { width: 420, height: 112, borderRadius: 42 },
};

const ENTER_DELAY = 70;
const LEAVE_DELAY = 360;
const ORANGE = "text-sys-orange dark:text-sys-orange-dark";

export default function Island({ config, theme }) {
  const wrapRef = useRef(null);
  const { hovered, domHandlers } = useHitArea(() => wrapRef.current?.getBoundingClientRect());

  const media = useNowPlaying();
  const artRgb = useArtColor(config.island?.adaptiveColor === false ? null : media?.artUrl);
  const accent = accentFor(artRgb, theme);

  const [alert, setAlert] = useState(false);
  const chime = config.island?.chime !== false;
  const onDone = useCallback(() => {
    setAlert(true);
    if (chime) playChime();
  }, [chime]);
  const timer = useTimer(onDone);
  useEffect(() => {
    if (!alert) return;
    const t = setTimeout(() => setAlert(false), 10_000);
    return () => clearTimeout(t);
  }, [alert]);

  // Hover (debounced) → expanded. Which panel opens depends on what you hovered.
  const [expanded, setExpanded] = useState(false);
  const [panel, setPanel] = useState("clock");
  const hoverTarget = useRef("pill");
  useEffect(() => {
    const t = setTimeout(() => {
      if (hovered && !expanded) {
        setPanel(hoverTarget.current === "bubble" || (!media && timer.active) ? "timer" : media ? "media" : "clock");
      }
      setExpanded(hovered);
    }, hovered ? ENTER_DELAY : LEAVE_DELAY);
    return () => clearTimeout(t);
  }, [hovered]); // eslint-disable-line react-hooks/exhaustive-deps

  const panels = media ? ["media", "timer", "clock"] : ["timer", "clock"];
  const shownPanel = panels.includes(panel) ? panel : panels[0];

  let view;
  if (alert) view = "alert";
  else if (expanded) view = shownPanel;
  else if (media) view = "compactMedia";
  else if (timer.active) view = "compactTimer";
  else view = "idle";
  const showBubble = !expanded && !alert && !!media && timer.active;
  const isExpanded = ["media", "timer", "clock"].includes(view);

  const onWheel = (e) => {
    if (!isExpanded || Math.abs(e.deltaY) < 4) return;
    const i = panels.indexOf(shownPanel);
    const n = (i + (e.deltaY > 0 ? 1 : -1) + panels.length) % panels.length;
    setPanel(panels[n]);
  };

  return (
    <div className="pointer-events-none fixed inset-x-0 top-0 flex justify-center pt-1.5">
      <div ref={wrapRef} {...domHandlers} className="pointer-events-auto flex items-start gap-2">
        <motion.div
          initial={false}
          animate={SIZE[view]}
          transition={SPRING}
          onPointerEnter={() => (hoverTarget.current = "pill")}
          onWheel={onWheel}
          className="relative overflow-hidden text-black shadow-[0_8px_28px_-6px_rgb(0_0_0/0.35)] dark:text-white"
          style={{ willChange: "width, height" }}
        >
          <Surface theme={theme} tint={view === "media" ? artRgb : null} />

          <AnimatePresence mode="popLayout" initial={false}>
            <motion.div
              key={view}
              className="absolute inset-0"
              initial={{ opacity: 0, scale: 0.92, filter: "blur(4px)" }}
              animate={{ opacity: 1, scale: 1, filter: "blur(0px)", transition: { ...SPRING, delay: 0.05 } }}
              exit={{ opacity: 0, scale: 0.96, filter: "blur(6px)", transition: { duration: 0.12 } }}
            >
              {view === "idle" && <Idle config={config} />}
              {view === "compactMedia" && <CompactMedia media={media} accent={accent} />}
              {view === "compactTimer" && <CompactTimer timer={timer} />}
              {view === "media" && <MediaPanel media={media} accent={accent} />}
              {view === "timer" && <TimerPanel timer={timer} />}
              {view === "clock" && <ClockPanel config={config} />}
              {view === "alert" && (
                <TimerAlert
                  onRepeat={() => {
                    setAlert(false);
                    timer.start(timer.total / 60_000);
                  }}
                  onDismiss={() => setAlert(false)}
                />
              )}
            </motion.div>
          </AnimatePresence>

          {isExpanded && panels.length > 1 && (
            <PageDots panels={panels} current={shownPanel} onPick={setPanel} />
          )}
        </motion.div>

        <AnimatePresence>
          {showBubble && (
            <motion.div
              key="bubble"
              initial={{ opacity: 0, scale: 0.4, x: -24 }}
              animate={{ opacity: 1, scale: 1, x: 0 }}
              exit={{ opacity: 0, scale: 0.4, x: -24 }}
              transition={SPRING}
              onPointerEnter={() => (hoverTarget.current = "bubble")}
              className="relative grid h-[34px] w-[34px] place-items-center overflow-hidden rounded-full shadow-[0_8px_28px_-6px_rgb(0_0_0/0.35)]"
            >
              <Surface theme={theme} />
              <Ring size={24} stroke={2.6} progress={timer.progress} className={ORANGE} />
              <Timer size={11} strokeWidth={2.6} className={`absolute ${ORANGE}`} />
            </motion.div>
          )}
        </AnimatePresence>
      </div>
    </div>
  );
}

/* ---------------- surfaces ---------------- */

function Surface({ theme, tint = null }) {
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
        transition={{ duration: 0.5 }}
        style={{
          background: `radial-gradient(120% 140% at 0% 0%, ${tintFor(tint, theme === "dark" ? 0.42 : 0.28)} 0%, ${tintFor(
            tint,
            theme === "dark" ? 0.12 : 0.08
          )} 45%, transparent 75%)`,
        }}
      />
    </>
  );
}

/* ---------------- compact ---------------- */

function Idle({ config }) {
  const now = useClock();
  return (
    <div className="flex h-full items-center justify-center">
      <span className="text-[13px] font-semibold tabular-nums tracking-tight opacity-85">
        {timeString(now, config.island?.use24h)}
      </span>
    </div>
  );
}

function CompactMedia({ media, accent }) {
  return (
    <div className="flex h-full items-center justify-between pl-[6px] pr-3">
      <Art url={media.artUrl} size={22} radius={6} />
      <Waveform playing={media.playing} color={accent} height={13} />
    </div>
  );
}

function CompactTimer({ timer }) {
  return (
    <div className={`flex h-full items-center justify-between px-3 ${ORANGE}`}>
      <Timer size={16} strokeWidth={2.4} />
      <span className="text-[14px] font-semibold tabular-nums">{clock(timer.remaining)}</span>
    </div>
  );
}

/* ---------------- expanded ---------------- */

function MediaPanel({ media, accent }) {
  const dur = media.durationMs;
  const pct = dur > 0 ? (media.positionMs / dur) * 100 : 0;
  const fill = accent ?? "currentColor";
  return (
    <div className="flex h-full flex-col px-[22px] pb-6 pt-[18px]">
      <div className="flex items-center gap-3.5">
        <Art url={media.artUrl} size={58} radius={14} />
        <div className="min-w-0 flex-1">
          <div className="truncate text-[15px] font-semibold leading-tight">{media.title}</div>
          <div className="mt-0.5 truncate text-[13px] text-black/55 dark:text-white/55">
            {media.artist || media.album || media.source}
          </div>
        </div>
        <Waveform playing={media.playing} color={accent} height={20} />
      </div>

      <div className="mt-4 flex items-center gap-2.5 text-[11px] font-medium tabular-nums text-black/45 dark:text-white/45">
        <span className="w-9">{dur > 0 ? mmss(media.positionMs) : "--:--"}</span>
        <div
          className="group relative h-[5px] flex-1 rounded-full bg-black/10 dark:bg-white/20"
          onClick={(e) => {
            if (!media.canSeek || !dur) return;
            const r = e.currentTarget.getBoundingClientRect();
            media.seek(Math.min(1, Math.max(0, (e.clientX - r.left) / r.width)) * dur);
          }}
        >
          <div
            className="absolute inset-y-0 left-0 rounded-full transition-[width] duration-200 ease-linear"
            style={{ width: `${pct}%`, background: fill }}
          />
        </div>
        <span className="w-9 text-right">{dur > 0 ? `-${mmss(dur - media.positionMs)}` : "--:--"}</span>
      </div>

      <div className="mt-2.5 flex items-center justify-center gap-11">
        <IconButton onClick={media.previous} label="Previous">
          <Rewind size={24} fill="currentColor" strokeWidth={0} />
        </IconButton>
        <IconButton onClick={media.toggle} label={media.playing ? "Pause" : "Play"}>
          {media.playing ? (
            <Pause size={30} fill="currentColor" strokeWidth={0} />
          ) : (
            <Play size={30} fill="currentColor" strokeWidth={0} />
          )}
        </IconButton>
        <IconButton onClick={media.next} label="Next">
          <FastForward size={24} fill="currentColor" strokeWidth={0} />
        </IconButton>
      </div>
    </div>
  );
}

function TimerPanel({ timer }) {
  if (!timer.active) {
    return (
      <div className="flex h-full items-center justify-between px-6 pb-3">
        <div className={`flex items-center gap-2 ${ORANGE}`}>
          <Timer size={20} strokeWidth={2.3} />
          <span className="text-[15px] font-semibold">Timer</span>
        </div>
        <div className="flex gap-2">
          {TIMER_PRESETS.map((m) => (
            <button
              key={m}
              onClick={() => timer.start(m)}
              className="h-9 rounded-full bg-black/[0.06] px-3.5 text-[13px] font-semibold tabular-nums transition-colors hover:bg-black/[0.11] dark:bg-white/[0.13] dark:hover:bg-white/[0.2]"
            >
              {m} min
            </button>
          ))}
        </div>
      </div>
    );
  }
  return (
    <div className="flex h-full items-center justify-between px-6 pb-3">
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
      <div className={`text-right ${ORANGE}`}>
        <div className="text-[13px] font-semibold">{timer.state === "paused" ? "Paused" : "Timer"}</div>
        <div className="text-[40px] font-light leading-none tabular-nums tracking-tight">{clock(timer.remaining)}</div>
      </div>
    </div>
  );
}

function ClockPanel({ config }) {
  const now = useClock();
  return (
    <div className="flex h-full items-center justify-between px-6 pb-3">
      <div>
        <div className="text-[40px] font-semibold leading-none tabular-nums tracking-tight">
          {timeString(now, config.island?.use24h)}
        </div>
        <div className="mt-1.5 text-[13px] text-black/55 dark:text-white/55">
          {now.toLocaleDateString(undefined, { weekday: "long", day: "numeric", month: "long" })}
        </div>
      </div>
      <div className="flex h-[58px] w-[54px] flex-col items-center justify-center rounded-[14px] bg-black/[0.05] dark:bg-white/[0.1]">
        <span className="text-[10px] font-bold uppercase tracking-wide text-[#ff3b30] dark:text-[#ff453a]">
          {now.toLocaleDateString(undefined, { weekday: "short" })}
        </span>
        <span className="text-[24px] font-medium leading-none tabular-nums">{now.getDate()}</span>
      </div>
    </div>
  );
}

function TimerAlert({ onRepeat, onDismiss }) {
  return (
    <div className="flex h-full items-center justify-between pl-4 pr-4">
      <div className="flex items-center gap-3">
        <div className={`grid h-11 w-11 place-items-center rounded-full bg-sys-orange/20 ${ORANGE}`}>
          <Bell size={20} fill="currentColor" strokeWidth={0} />
        </div>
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

function Art({ url, size, radius }) {
  return (
    <div
      className="relative shrink-0 overflow-hidden bg-black/10 dark:bg-white/15"
      style={{ width: size, height: size, borderRadius: radius }}
    >
      {url ? (
        <img src={url} alt="" draggable={false} className="h-full w-full object-cover" />
      ) : (
        <div className="grid h-full w-full place-items-center bg-gradient-to-br from-neutral-400 to-neutral-600 text-white">
          <svg width={size * 0.45} height={size * 0.45} viewBox="0 0 24 24" fill="currentColor">
            <path d="M9 18V5l12-2v13" stroke="currentColor" strokeWidth="2" fill="none" />
            <circle cx="6" cy="18" r="3" />
            <circle cx="18" cy="16" r="3" />
          </svg>
        </div>
      )}
      <div className="pointer-events-none absolute inset-0 rounded-[inherit] ring-1 ring-inset ring-black/10 dark:ring-white/10" />
    </div>
  );
}

function Waveform({ playing, color, height }) {
  const bars = [0.55, 0.9, 0.7, 1, 0.6, 0.8];
  return (
    <div className={`flex items-center gap-[2.5px] ${playing ? "" : "wave-paused"}`} style={{ height }}>
      {bars.map((h, i) => (
        <span
          key={i}
          className="wave-bar w-[3px] rounded-full"
          style={{
            height: `${h * 100}%`,
            background: color ?? "currentColor",
            animationDelay: `${(i * 0.13) % 0.5}s`,
            animationDuration: `${0.75 + ((i * 0.17) % 0.4)}s`,
          }}
        />
      ))}
    </div>
  );
}

function IconButton({ onClick, label, children }) {
  return (
    <button
      onClick={onClick}
      aria-label={label}
      className="grid h-10 w-10 place-items-center rounded-full transition-[transform,background-color] duration-150 hover:bg-black/[0.06] active:scale-90 dark:hover:bg-white/10"
    >
      {children}
    </button>
  );
}

function CircleButton({ onClick, label, tone, children }) {
  return (
    <button
      onClick={onClick}
      aria-label={label}
      className={`grid h-11 w-11 place-items-center rounded-full transition-transform active:scale-90 ${
        tone === "orange"
          ? `bg-sys-orange/20 dark:bg-sys-orange-dark/25 ${ORANGE}`
          : "bg-black/[0.08] text-black/70 dark:bg-white/[0.18] dark:text-white"
      }`}
    >
      {children}
    </button>
  );
}

function PageDots({ panels, current, onPick }) {
  return (
    <div className="absolute inset-x-0 bottom-2 flex justify-center gap-1.5">
      {panels.map((p) => (
        <button
          key={p}
          aria-label={p}
          onClick={() => onPick(p)}
          className={`h-[6px] rounded-full transition-all duration-300 ${
            p === current ? "w-[14px] bg-black/55 dark:bg-white/70" : "w-[6px] bg-black/15 dark:bg-white/25"
          }`}
        />
      ))}
    </div>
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
