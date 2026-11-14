import { useCallback, useEffect, useRef, useState } from "react";
import { AnimatePresence, motion } from "framer-motion";
import {
  Brain,
  Coffee,
  Heart,
  Moon,
  Pause,
  Play,
  RotateCcw,
  SkipBack,
  SkipForward,
  Sparkles,
} from "lucide-react";
import { DivineGlass } from "./GlassBackdrop";
import { Flute, Lotus, Peacock } from "./DivineGlyphs";
import { useHitArea } from "../hooks/useHitArea";
import { formatDate, formatTime, greeting, useClock } from "../hooks/useClock";
import { FOCUS_MODES, mmss, useFocusTimer } from "../hooks/useFocusTimer";
import { secs, useMusicMock } from "../hooks/useMusicMock";

// Spring from the Dynamic Island reference component (resources/…/component.tsx).
const SPRING = { type: "spring", stiffness: 400, damping: 30 };

// Size presets (CSS px). The window itself is a fixed 600×300 transparent canvas.
const SIZES = {
  compact: { width: 210, height: 36, borderRadius: 18 },
  compactLong: { width: 300, height: 36, borderRadius: 18 },
  alert: { width: 360, height: 64, borderRadius: 32 },
  expanded: { width: 540, height: 240, borderRadius: 32 },
};

const ENTER_DELAY = 60;
const LEAVE_DELAY = 320;

export default function Island({ config }) {
  const shapeRef = useRef(null);
  const { hovered, domHandlers } = useHitArea(() => shapeRef.current?.getBoundingClientRect());

  const [expanded, setExpanded] = useState(false);
  const [alert, setAlert] = useState(null);

  // Debounced hover → expanded, so the island doesn't flicker at its edges.
  useEffect(() => {
    const t = setTimeout(() => setExpanded(hovered), hovered ? ENTER_DELAY : LEAVE_DELAY);
    return () => clearTimeout(t);
  }, [hovered]);

  const chime = config.island?.chime !== false;
  const onComplete = useCallback(
    (mode) => {
      setAlert(
        mode === "focus"
          ? { title: "Focus complete", body: "Breathe. Take a gentle break." }
          : { title: "Break is over", body: "Return to your sadhana." }
      );
      if (chime) playChime();
    },
    [chime]
  );
  useEffect(() => {
    if (!alert) return;
    const t = setTimeout(() => setAlert(null), 6000);
    return () => clearTimeout(t);
  }, [alert]);

  const now = useClock();
  const focus = useFocusTimer(onComplete);
  const music = useMusicMock();

  const view = expanded ? "expanded" : alert ? "alert" : focus.running || music.playing ? "compactLong" : "compact";

  return (
    <div className="pointer-events-none fixed inset-x-0 top-0 flex justify-center pt-2">
      <motion.div
        ref={shapeRef}
        {...domHandlers}
        initial={false}
        animate={SIZES[view]}
        transition={SPRING}
        className="divine-shadow pointer-events-auto relative overflow-hidden text-purple-50"
        style={{ willChange: "width, height" }}
      >
        <DivineGlass accent={view !== "compact"} />
        <AnimatePresence mode="popLayout" initial={false}>
          <motion.div
            key={view === "compactLong" ? "compact" : view}
            className="absolute inset-0"
            initial={{ opacity: 0, scale: 0.94, filter: "blur(6px)" }}
            animate={{ opacity: 1, scale: 1, filter: "blur(0px)", transition: { ...SPRING, delay: 0.04 } }}
            exit={{ opacity: 0, scale: 0.96, filter: "blur(8px)", transition: { duration: 0.12 } }}
          >
            {view === "expanded" ? (
              <Expanded now={now} config={config} focus={focus} music={music} />
            ) : view === "alert" ? (
              <AlertView alert={alert} />
            ) : (
              <Compact now={now} config={config} focus={focus} music={music} />
            )}
          </motion.div>
        </AnimatePresence>
      </motion.div>
    </div>
  );
}

/* ------------------------------------------------------------------ */

function Compact({ now, config, focus, music }) {
  const t = formatTime(now, config.island?.use24h);
  return (
    <div className="flex h-full items-center justify-between px-3.5">
      <div className="flex w-14 items-center text-gold-300">
        {music.playing ? <EqBars /> : <Flute size={17} />}
      </div>
      <div className="flex items-baseline gap-1 font-semibold tabular-nums tracking-tight">
        <span className="text-[14px] text-gold-100">{t.hm}</span>
        {t.suffix && <span className="text-[9px] font-medium text-gold-300/70">{t.suffix}</span>}
      </div>
      <div className="flex w-14 items-center justify-end">
        {focus.running ? (
          <div className="flex items-center gap-1.5">
            <Ring size={16} stroke={2.4} progress={focus.progress} />
            <span className="text-[11px] font-semibold tabular-nums text-gold-200">{mmss(focus.remaining)}</span>
          </div>
        ) : (
          <span className="halo-dot h-1.5 w-1.5 rounded-full bg-gold-300 shadow-[0_0_8px_2px_rgb(243_205_109/0.6)]" />
        )}
      </div>
    </div>
  );
}

function AlertView({ alert }) {
  return (
    <div className="flex h-full items-center gap-3 px-5">
      <div className="grid h-9 w-9 shrink-0 place-items-center rounded-full bg-gold-300/15 text-gold-200 ring-1 ring-gold-300/40">
        <Lotus size={20} />
      </div>
      <div className="min-w-0">
        <div className="font-divine text-[19px] font-semibold leading-tight gold-text">{alert?.title}</div>
        <div className="truncate text-[11.5px] text-purple-100/75">{alert?.body}</div>
      </div>
    </div>
  );
}

function Expanded({ now, config, focus, music }) {
  const t = formatTime(now, config.island?.use24h);
  return (
    <div className="flex h-full flex-col px-5 pb-4 pt-3.5">
      {/* Clock */}
      <div className="flex items-end justify-between">
        <div>
          <div className="flex items-baseline gap-1.5">
            <span className="font-divine text-[44px] font-semibold leading-[0.9] tabular-nums gold-text">{t.hm}</span>
            <span className="text-[12px] font-medium tabular-nums text-gold-300/80">
              {String(now.getSeconds()).padStart(2, "0")}
              {t.suffix && <span className="ml-1">{t.suffix}</span>}
            </span>
          </div>
          <div className="mt-1 text-[11.5px] text-purple-100/70">{formatDate(now)}</div>
        </div>
        <div className="text-right">
          <div className="flex items-center justify-end gap-1.5 font-divine text-[20px] italic font-semibold text-gold-200">
            <Sparkles size={13} className="text-gold-300" />
            {config.island?.greeting || "Radhe Radhe"}
          </div>
          <div className="text-[11px] text-purple-100/60">{greeting(now)}</div>
        </div>
      </div>

      <div className="my-3 h-px bg-gradient-to-r from-transparent via-gold-300/45 to-transparent" />

      <div className="grid min-h-0 flex-1 grid-cols-2 gap-3">
        <FocusCard focus={focus} />
        <MusicCard music={music} />
      </div>
    </div>
  );
}

function Card({ children, className = "" }) {
  return (
    <div className={`relative rounded-2xl bg-white/[0.06] p-3 ring-1 ring-inset ring-gold-200/15 ${className}`}>
      {children}
    </div>
  );
}

const MODE_ICON = { focus: Brain, short: Coffee, long: Moon };

function FocusCard({ focus }) {
  return (
    <Card className="flex items-center gap-3">
      <div className="relative grid shrink-0 place-items-center">
        <Ring size={78} stroke={4} progress={focus.progress} glow={focus.running} />
        <div className="absolute text-center">
          <div className="text-[17px] font-semibold tabular-nums leading-none text-gold-100">{mmss(focus.remaining)}</div>
          <div className="mt-0.5 text-[9px] uppercase tracking-[0.18em] text-purple-100/60">
            {FOCUS_MODES[focus.mode].label}
          </div>
        </div>
      </div>
      <div className="flex min-w-0 flex-1 flex-col gap-2">
        <div className="flex gap-1">
          {Object.entries(FOCUS_MODES).map(([key, m]) => {
            const Icon = MODE_ICON[key];
            const active = focus.mode === key;
            return (
              <button
                key={key}
                onClick={() => focus.setMode(key)}
                title={`${m.label} · ${m.minutes} min`}
                className={`grid h-6 flex-1 place-items-center rounded-lg transition-colors ${
                  active
                    ? "bg-gold-300/20 text-gold-100 ring-1 ring-gold-300/50"
                    : "text-purple-100/55 hover:bg-white/5 hover:text-purple-50"
                }`}
              >
                <Icon size={12} />
              </button>
            );
          })}
        </div>
        <div className="flex items-center gap-1.5">
          <button
            onClick={focus.toggle}
            className="grid h-8 flex-1 place-items-center rounded-xl bg-gradient-to-b from-gold-200 to-gold-500 text-purple-950 shadow-[0_4px_14px_-4px_rgb(243_205_109/0.7)] transition-transform active:scale-95"
            title={focus.running ? "Pause" : "Start"}
          >
            {focus.running ? <Pause size={15} fill="currentColor" /> : <Play size={15} fill="currentColor" />}
          </button>
          <button
            onClick={focus.reset}
            className="grid h-8 w-8 place-items-center rounded-xl text-purple-100/70 ring-1 ring-inset ring-white/10 transition-colors hover:bg-white/5 hover:text-gold-100"
            title="Reset"
          >
            <RotateCcw size={13} />
          </button>
        </div>
        <div className="flex items-center gap-1" title={`${focus.sessions} sessions completed`}>
          {[0, 1, 2, 3].map((i) => (
            <span
              key={i}
              className={`h-1.5 flex-1 rounded-full ${
                i < focus.sessions % 4 || (focus.sessions > 0 && focus.sessions % 4 === 0)
                  ? "bg-gold-300 shadow-[0_0_6px_rgb(243_205_109/0.6)]"
                  : "bg-white/10"
              }`}
            />
          ))}
        </div>
      </div>
    </Card>
  );
}

function MusicCard({ music }) {
  const { track, position, playing } = music;
  const pct = (position / track.duration) * 100;
  return (
    <Card className="flex flex-col justify-between">
      <div className="flex items-center gap-2.5">
        <div
          className="relative grid h-11 w-11 shrink-0 place-items-center overflow-hidden rounded-xl ring-1 ring-gold-200/30"
          style={{
            background: `radial-gradient(circle at 30% 25%, hsl(${track.hue} 80% 70% / .9), hsl(${track.hue + 30} 70% 30%) 70%)`,
          }}
        >
          <Peacock size={22} className={`text-gold-100 ${playing ? "animate-pulse" : ""}`} />
        </div>
        <div className="min-w-0 flex-1">
          <div className="truncate text-[12.5px] font-semibold text-purple-50">{track.title}</div>
          <div className="truncate text-[11px] text-purple-100/60">{track.artist}</div>
        </div>
        <button
          onClick={music.toggleLike}
          className={`transition-colors ${music.liked ? "text-gold-300" : "text-purple-100/40 hover:text-purple-50"}`}
          title="Like"
        >
          <Heart size={14} fill={music.liked ? "currentColor" : "none"} />
        </button>
      </div>

      <div>
        <div
          className="group relative h-1.5 cursor-pointer rounded-full bg-white/10"
          onClick={(e) => {
            const r = e.currentTarget.getBoundingClientRect();
            music.seek(Math.min(1, Math.max(0, (e.clientX - r.left) / r.width)));
          }}
        >
          <div
            className="absolute inset-y-0 left-0 rounded-full bg-gradient-to-r from-gold-500 to-gold-200 shadow-[0_0_8px_rgb(243_205_109/0.5)]"
            style={{ width: `${pct}%` }}
          />
          <div
            className="absolute top-1/2 h-2.5 w-2.5 -translate-x-1/2 -translate-y-1/2 rounded-full bg-gold-100 opacity-0 transition-opacity group-hover:opacity-100"
            style={{ left: `${pct}%` }}
          />
        </div>
        <div className="mt-1 flex justify-between text-[9.5px] tabular-nums text-purple-100/50">
          <span>{secs(position)}</span>
          <span>-{secs(track.duration - position)}</span>
        </div>
      </div>

      <div className="flex items-center justify-center gap-4">
        <button onClick={music.prev} className="text-purple-100/75 transition-colors hover:text-gold-100" title="Previous">
          <SkipBack size={15} fill="currentColor" />
        </button>
        <button
          onClick={music.toggle}
          className="grid h-8 w-8 place-items-center rounded-full bg-gold-200/95 text-purple-950 shadow-[0_0_14px_-2px_rgb(243_205_109/0.8)] transition-transform active:scale-90"
          title={playing ? "Pause" : "Play"}
        >
          {playing ? <Pause size={14} fill="currentColor" /> : <Play size={14} fill="currentColor" className="ml-0.5" />}
        </button>
        <button onClick={music.next} className="text-purple-100/75 transition-colors hover:text-gold-100" title="Next">
          <SkipForward size={15} fill="currentColor" />
        </button>
      </div>
    </Card>
  );
}

/* ------------------------------------------------------------------ */

function Ring({ size, stroke, progress, glow = false }) {
  const r = (size - stroke) / 2;
  const c = 2 * Math.PI * r;
  const id = `ring-${size}`;
  return (
    <svg width={size} height={size} className="-rotate-90">
      <defs>
        <linearGradient id={id} x1="0" y1="0" x2="1" y2="1">
          <stop offset="0" stopColor="#fff4cf" />
          <stop offset="1" stopColor="#c9923a" />
        </linearGradient>
      </defs>
      <circle cx={size / 2} cy={size / 2} r={r} fill="none" stroke="rgb(255 255 255 / .1)" strokeWidth={stroke} />
      <circle
        cx={size / 2}
        cy={size / 2}
        r={r}
        fill="none"
        stroke={`url(#${id})`}
        strokeWidth={stroke}
        strokeLinecap="round"
        strokeDasharray={c}
        strokeDashoffset={c * (1 - Math.min(1, Math.max(0, progress)))}
        style={{
          transition: "stroke-dashoffset .3s linear",
          filter: glow ? "drop-shadow(0 0 4px rgb(243 205 109 / .7))" : undefined,
        }}
      />
    </svg>
  );
}

function EqBars() {
  return (
    <div className="flex h-3.5 items-end gap-[2px]">
      {[0, 0.25, 0.1, 0.4].map((d, i) => (
        <span
          key={i}
          className="eq-bar w-[3px] rounded-full bg-gradient-to-t from-gold-500 to-gold-200"
          style={{ height: "100%", animationDelay: `${d}s`, animationDuration: `${0.7 + i * 0.13}s` }}
        />
      ))}
    </div>
  );
}

/** Soft temple-bell chime (two decaying sines), no audio files needed. */
function playChime() {
  try {
    const ctx = new (window.AudioContext || window.webkitAudioContext)();
    const t0 = ctx.currentTime;
    [
      [659.25, 0],
      [987.77, 0.18],
      [1318.5, 0.36],
    ].forEach(([f, at]) => {
      const o = ctx.createOscillator();
      const g = ctx.createGain();
      o.type = "sine";
      o.frequency.value = f;
      g.gain.setValueAtTime(0.0001, t0 + at);
      g.gain.exponentialRampToValueAtTime(0.18, t0 + at + 0.02);
      g.gain.exponentialRampToValueAtTime(0.0001, t0 + at + 1.6);
      o.connect(g).connect(ctx.destination);
      o.start(t0 + at);
      o.stop(t0 + at + 1.7);
    });
    setTimeout(() => ctx.close(), 2500);
  } catch {
    /* audio unavailable */
  }
}
