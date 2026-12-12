import { trueNow, zonedNow } from "../lib/zone";
import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { AnimatePresence, motion } from "framer-motion";
import {
  ArrowDown,
  ArrowUp,
  BatteryCharging,
  Check,
  ChevronLeft,
  ChevronRight,
  ClipboardList,
  HardDrive,
  MapPin,
  Music2,
  Pause,
  Play,
  PlugZap,
  RotateCcw,
  Quote,
  Usb,
  Volume2,
  VolumeX,
  X,
} from "lucide-react";
import { GlassBackdrop } from "./GlassBackdrop";
import { FluidArt, PlayPause, SyncedLines } from "./IslandMedia";
import { useClipboard } from "./IslandShelf";
import { useHitArea, setHitPinned } from "../hooks/useHitArea";
import { useNowPlaying, mmss } from "../hooks/useNowPlaying";
import { lyricsScriptOf, useLyrics } from "../hooks/useLyrics";
import { useWeather } from "../hooks/useWeather";
import { assetUrl, invoke, isTauri } from "../lib/tauri";
import MusicWidget, { DesktopPlayer, MUSIC_SIZES, MUSIC_STYLES } from "./MusicWidget";
import { WidgetCtx, extraHits } from "../lib/widgetLayer";
import { AppLauncherWidget, FlipClockWidget, LiveClockWidget, SCENES, ScreensWidget, TodoWidget, VolumeWidget, launcherGlass } from "./MoreWidgets";
import { demoWallpaper } from "../lib/demoWallpaper";
import { widgetMedia } from "../lib/widgetMedia";
import { useWorkArea, workArea } from "../lib/workArea";
import { Guard } from "../lib/errors";

/*
 * Desktop widgets: a gallery of live widgets, each with its own look and
 * options (Settings → Widgets). Drag to move (positions are saved), right-click
 * to remove. They live on the desktop layer, so app windows cover them.
 */

const SIZES = { small: [170, 170], medium: [356, 170], large: [356, 356] };
const SNAP = 8;

/* ================= shared bits ================= */

/** Re-renders every `ms` milliseconds (live widgets). */
function useNow(ms = 1000) {
  const [now, setNow] = useState(() => zonedNow());
  useEffect(() => {
    const id = setInterval(() => setNow(zonedNow()), ms);
    return () => clearInterval(id);
  }, [ms]);
  return now;
}

export const GRADIENTS = {
  sunset: ["Sunset", "linear-gradient(140deg,#ff9a8b 0%,#ff6a88 55%,#ff99ac 100%)"],
  ocean: ["Ocean", "linear-gradient(140deg,#1c92d2 0%,#2fb7d8 50%,#a6e3f2 100%)"],
  aurora: ["Aurora", "linear-gradient(140deg,#5f2c82 0%,#49a09d 100%)"],
  lavender: ["Lavender", "linear-gradient(140deg,#a18cd1 0%,#fbc2eb 100%)"],
  dusk: ["Dusk", "linear-gradient(140deg,#41295a 0%,#2f0743 100%)"],
  forest: ["Forest", "linear-gradient(140deg,#134e5e 0%,#71b280 100%)"],
  gold: ["Gold", "linear-gradient(140deg,#f6d365 0%,#fda085 100%)"],
  mono: ["Graphite", "linear-gradient(140deg,#1f1f22 0%,#3a3a40 100%)"],
};
const gradientChoices = Object.entries(GRADIENTS).map(([k, [label]]) => [k, label]);

const CITIES = [
  ["Asia/Kolkata", "Chennai"],
  ["Asia/Dubai", "Dubai"],
  ["Europe/London", "London"],
  ["Europe/Paris", "Paris"],
  ["Europe/Berlin", "Berlin"],
  ["America/New_York", "New York"],
  ["America/Chicago", "Chicago"],
  ["America/Los_Angeles", "Los Angeles"],
  ["America/Toronto", "Toronto"],
  ["America/Sao_Paulo", "São Paulo"],
  ["Asia/Singapore", "Singapore"],
  ["Asia/Tokyo", "Tokyo"],
  ["Asia/Shanghai", "Shanghai"],
  ["Australia/Sydney", "Sydney"],
  ["Africa/Johannesburg", "Johannesburg"],
  ["Pacific/Auckland", "Auckland"],
];

const QUOTES = {
  gita: [
    ["You have a right to your actions, but never to the fruits of your actions.", "Bhagavad Gita 2.47"],
    ["Perform your duty with an even mind, letting go of attachment to success or failure.", "Bhagavad Gita 2.48"],
    ["The soul is never born and never dies.", "Bhagavad Gita 2.20"],
    ["Lift yourself by your own mind; do not let yourself sink.", "Bhagavad Gita 6.5"],
    ["For one who has conquered the mind, the mind is the best of friends.", "Bhagavad Gita 6.6"],
    ["Like a lamp in a windless place that does not flicker — so is the disciplined mind.", "Bhagavad Gita 6.19"],
    ["The mind is restless, but it is restrained by practice and detachment.", "Bhagavad Gita 6.35"],
    ["Whoever sees action in inaction, and inaction in action, is wise.", "Bhagavad Gita 4.18"],
    ["There is nothing in this world as purifying as knowledge.", "Bhagavad Gita 4.38"],
    ["The wise grieve neither for the living nor for the dead.", "Bhagavad Gita 2.11"],
    ["Whenever righteousness declines, I manifest myself.", "Bhagavad Gita 4.7"],
    ["Fix your mind on Me, be devoted to Me, and you will surely come to Me.", "Bhagavad Gita 18.65"],
  ],
  motivation: [
    ["It always seems impossible until it's done.", "Nelson Mandela"],
    ["Well done is better than well said.", "Benjamin Franklin"],
    ["The best way out is always through.", "Robert Frost"],
    ["Do what you can, with what you have, where you are.", "Theodore Roosevelt"],
    ["Act as if what you do makes a difference. It does.", "William James"],
    ["Little by little, one travels far.", "J. R. R. Tolkien"],
    ["You miss 100% of the shots you don't take.", "Wayne Gretzky"],
    ["Stay hungry. Stay foolish.", "Steve Jobs"],
    ["Dream big and dare to fail.", "Norman Vaughan"],
    ["Whether you think you can, or you think you can't — you're right.", "Henry Ford"],
  ],
};

const dayOfYear = (d) => Math.floor((d - new Date(d.getFullYear(), 0, 0)) / 86_400_000);

/* ================= widgets ================= */

function AnalogClock({ opts }) {
  const now = useNow(50); // smooth second hand
  const ms = now.getMilliseconds();
  const s = now.getSeconds() + ms / 1000;
  const m = now.getMinutes() + s / 60;
  const h = (now.getHours() % 12) + m / 60;
  const face = opts.face ?? "light";
  const faceCls = { light: "fill-white", dark: "fill-[#1c1c1e]", glass: "fill-white/10" }[face];
  const ink = face === "light" ? "fill-black/80 stroke-black" : "fill-white/90 stroke-white";
  const hand = (deg, len, w, cls) => (
    <line x1="50" y1="50" x2="50" y2={50 - len} strokeWidth={w} strokeLinecap="round" className={cls} transform={`rotate(${deg} 50 50)`} />
  );
  return (
    <div className="grid h-full place-items-center p-3">
      <svg viewBox="0 0 100 100" className="h-full w-full drop-shadow-md">
        <circle cx="50" cy="50" r="47" className={faceCls} />
        {Array.from({ length: 60 }, (_, i) => (
          <line
            key={i}
            x1="50"
            y1="6"
            x2="50"
            y2={i % 5 ? 8 : 10}
            strokeWidth={i % 5 ? 0.6 : 1.4}
            className={ink}
            opacity={i % 5 ? 0.35 : 0.8}
            transform={`rotate(${i * 6} 50 50)`}
          />
        ))}
        {[12, 3, 6, 9].map((n, i) => (
          <text key={n} x={50 + 31 * Math.sin((Math.PI / 2) * i)} y={50 - 31 * Math.cos((Math.PI / 2) * i) + 4} textAnchor="middle" className={`${ink} stroke-0 text-[11px] font-semibold`}>
            {n}
          </text>
        ))}
        {hand(h * 30, 22, 3.6, ink)}
        {hand(m * 6, 33, 2.6, ink)}
        {hand(s * 6, 38, 1.1, "stroke-[#ff9500]")}
        <circle cx="50" cy="50" r="2.6" className="fill-[#ff9500]" />
      </svg>
    </div>
  );
}

function DigitalClock({ opts, config }) {
  const now = useNow(1000);
  const [, bg] = GRADIENTS[opts.style ?? "aurora"] ?? GRADIENTS.aurora;
  const t = now.toLocaleTimeString(undefined, { hour: "numeric", minute: "2-digit", hour12: !config.island?.use24h });
  const [hm, ampm] = t.split(" ");
  return (
    <div className="relative flex h-full flex-col justify-between overflow-hidden p-4 text-white" style={{ background: bg }}>
      <motion.div
        className="pointer-events-none absolute -right-10 -top-10 h-40 w-40 rounded-full bg-white/20 blur-2xl"
        animate={{ x: [0, -20, 0], y: [0, 15, 0] }}
        transition={{ duration: 9, repeat: Infinity, ease: "easeInOut" }}
      />
      <div className="relative text-[12px] font-semibold uppercase tracking-wider opacity-85">
        {now.toLocaleDateString(undefined, { weekday: "long" })}
      </div>
      <div className="relative">
        <div className="flex items-baseline gap-1">
          <span className="text-[46px] font-semibold leading-none tabular-nums tracking-tight drop-shadow-sm">{hm}</span>
          {ampm && <span className="text-[13px] font-semibold opacity-85">{ampm}</span>}
        </div>
        {opts.seconds !== false && (
          <div className="mt-2 h-1 overflow-hidden rounded-full bg-white/25">
            <motion.div
              className="h-full rounded-full bg-white"
              initial={false}
              animate={{ width: `${((now.getSeconds() + 1) / 60) * 100}%` }}
              transition={{ duration: now.getSeconds() === 59 ? 0 : 0.95, ease: "linear" }}
            />
          </div>
        )}
        <div className="mt-1.5 text-[12px] font-medium opacity-85">
          {now.toLocaleDateString(undefined, { day: "numeric", month: "long" })}
        </div>
      </div>
    </div>
  );
}

function WorldClock({ opts }) {
  const now = useNow(1000);
  const zones = [opts.city1 ?? "Europe/London", opts.city2 ?? "America/New_York", opts.city3 ?? "Asia/Tokyo"];
  const name = (tz) => CITIES.find(([z]) => z === tz)?.[1] ?? tz.split("/").pop().replace("_", " ");
  return (
    <div className="grid h-full grid-cols-3 gap-2 p-4">
      {zones.map((tz) => {
        const parts = Object.fromEntries(
          new Intl.DateTimeFormat("en-GB", { timeZone: tz, hour: "numeric", minute: "numeric", hourCycle: "h23" })
            .formatToParts(trueNow())
            .map((p) => [p.type, p.value])
        );
        const h = +parts.hour;
        const m = +parts.minute;
        const day = h >= 6 && h < 18;
        const real = trueNow();
        const diff = Math.round((new Date(real.toLocaleString("en-US", { timeZone: tz })) - now) / 3_600_000);
        return (
          <div key={tz} className="flex flex-col items-center justify-center gap-1.5">
            <svg viewBox="0 0 100 100" className="h-[72px] w-[72px]">
              <circle cx="50" cy="50" r="46" className={day ? "fill-white" : "fill-[#1c1c1e]"} stroke="currentColor" strokeOpacity=".1" />
              <line x1="50" y1="50" x2="50" y2="28" strokeWidth="5" strokeLinecap="round" className={day ? "stroke-black" : "stroke-white"} transform={`rotate(${(h % 12) * 30 + m / 2} 50 50)`} />
              <line x1="50" y1="50" x2="50" y2="16" strokeWidth="3.5" strokeLinecap="round" className={day ? "stroke-black" : "stroke-white"} transform={`rotate(${m * 6} 50 50)`} />
              <circle cx="50" cy="50" r="4" className="fill-[#ff9500]" />
            </svg>
            <div className="text-[12px] font-semibold">{name(tz)}</div>
            <div className="text-[10.5px] text-black/50 dark:text-white/55">
              {diff === 0 ? "Same time" : `${diff > 0 ? "+" : ""}${diff} h`}
            </div>
          </div>
        );
      })}
    </div>
  );
}

function DateWidget() {
  const now = useNow(60_000);
  return (
    <div className="flex h-full flex-col justify-between bg-white/70 p-4 dark:bg-[#1c1c1e]/70">
      <div className="text-[13px] font-bold uppercase tracking-wide text-[#ff3b30] dark:text-[#ff453a]">
        {now.toLocaleDateString(undefined, { weekday: "long" })}
      </div>
      <div className="text-[76px] font-light leading-none tracking-tight tabular-nums">{now.getDate()}</div>
      <div className="text-[13px] font-semibold text-black/55 dark:text-white/60">
        {now.toLocaleDateString(undefined, { month: "long", year: "numeric" })}
      </div>
    </div>
  );
}

function CalendarWidget() {
  const now = useNow(60_000);
  const y = now.getFullYear();
  const mo = now.getMonth();
  const first = new Date(y, mo, 1).getDay();
  const days = new Date(y, mo + 1, 0).getDate();
  const cells = [...Array(first).fill(null), ...Array.from({ length: days }, (_, i) => i + 1)];
  return (
    <div className="flex h-full flex-col px-3.5 pb-2 pt-3">
      <div className="text-[12px] font-bold uppercase tracking-wide text-[#ff3b30] dark:text-[#ff453a]">
        {now.toLocaleDateString(undefined, { month: "long" })}
      </div>
      <div className="mt-1 grid flex-1 grid-cols-7 content-start gap-y-[1px] text-center text-[9.5px] tabular-nums">
        {["S", "M", "T", "W", "T", "F", "S"].map((d, i) => (
          <span key={i} className="font-semibold text-black/40 dark:text-white/40">
            {d}
          </span>
        ))}
        {cells.map((d, i) => (
          <span key={i} className={`mx-auto grid h-[15px] w-[15px] place-items-center rounded-full ${d === now.getDate() ? "bg-[#ff3b30] font-bold text-white" : ""}`}>
            {d ?? ""}
          </span>
        ))}
      </div>
    </div>
  );
}

function SetCity({ city, error }) {
  return (
    <div className="flex h-full flex-col items-start justify-between bg-gradient-to-b from-[#3d8bfd] to-[#6fb3ff] p-4 text-white">
      <MapPin size={20} />
      <div>
        <div className="text-[14px] font-semibold">{error ?? "Weather"}</div>
        <button
          onClick={() => invoke("show_settings", { page: "widgets" })}
          className="mt-1 rounded-full bg-white/25 px-2.5 py-1 text-[11px] font-semibold hover:bg-white/35"
        >
          {city ? "Change city" : "Set your city"}
        </button>
      </div>
    </div>
  );
}

const skyOf = (w) => (w?.night ? "linear-gradient(180deg,#0f1a3d,#2b3a6b)" : "linear-gradient(180deg,#3d8bfd,#6fb3ff)");

function WeatherWidget({ config }) {
  const city = config.widgets?.city;
  const data = useWeather(city, !!config.widgets?.fahrenheit);
  if (!city || data?.error) return <SetCity city={city} error={data?.error} />;
  if (!data) return <div className="h-full" style={{ background: skyOf(null) }} />;
  const { Icon } = data;
  return (
    <div className="flex h-full flex-col justify-between p-4 text-white" style={{ background: skyOf(data) }}>
      <div>
        <div className="flex items-center gap-1 text-[13px] font-semibold">
          {data.place} <MapPin size={11} />
        </div>
        <div className="text-[44px] font-light leading-none">{data.temp}°</div>
      </div>
      <div>
        <motion.div animate={{ y: [0, -3, 0] }} transition={{ duration: 3, repeat: Infinity, ease: "easeInOut" }}>
          <Icon size={20} />
        </motion.div>
        <div className="mt-0.5 text-[12px] font-semibold">{data.label}</div>
        <div className="text-[11px] opacity-85">
          H:{data.high}° L:{data.low}°
        </div>
      </div>
    </div>
  );
}

function ForecastWidget({ config }) {
  const city = config.widgets?.city;
  const data = useWeather(city, !!config.widgets?.fahrenheit);
  if (!city || data?.error) return <SetCity city={city} error={data?.error} />;
  if (!data) return <div className="h-full" style={{ background: skyOf(null) }} />;
  const { Icon } = data;
  return (
    <div className="flex h-full flex-col justify-between p-4 text-white" style={{ background: skyOf(data) }}>
      <div className="flex items-start justify-between">
        <div>
          <div className="flex items-center gap-1 text-[13px] font-semibold">
            {data.place} <MapPin size={11} />
          </div>
          <div className="text-[38px] font-light leading-none">{data.temp}°</div>
        </div>
        <div className="text-right">
          <Icon size={20} className="ml-auto" />
          <div className="mt-0.5 text-[12px] font-semibold">{data.label}</div>
          <div className="text-[11px] opacity-85">
            H:{data.high}° L:{data.low}°
          </div>
        </div>
      </div>
      <div className="flex justify-between">
        {(data.hours ?? []).map((h, i) => (
          <motion.div
            key={i}
            className="flex flex-col items-center gap-1"
            initial={{ opacity: 0, y: 8 }}
            animate={{ opacity: 1, y: 0, transition: { delay: i * 0.05 } }}
          >
            <span className="text-[10.5px] font-semibold opacity-85">{h.label}</span>
            <h.Icon size={16} />
            <span className="text-[12px] font-semibold">{h.temp}°</span>
          </motion.div>
        ))}
      </div>
    </div>
  );
}

function useStats(history = 60) {
  const [s, setS] = useState(null);
  const hist = useRef({ cpu: [], mem: [] });
  useEffect(() => {
    let demoCpu = 20;
    const demo = () => {
      demoCpu = Math.max(3, Math.min(95, demoCpu + (Math.random() - 0.5) * 18));
      return { cpu: demoCpu, memUsed: 9.2e9 + Math.random() * 3e8, memTotal: 16e9, diskFree: 210e9, diskTotal: 512e9, battery: { percent: 76, pluggedIn: true, charging: true } };
    };
    const poll = () =>
      invoke("system_stats", {}, demo()).then((v) => {
        if (!v) return;
        const h = hist.current;
        h.cpu = [...h.cpu, v.cpu].slice(-history);
        h.mem = [...h.mem, v.memTotal ? (100 * v.memUsed) / v.memTotal : 0].slice(-history);
        setS(v);
      });
    poll();
    const id = setInterval(poll, 1000);
    return () => clearInterval(id);
  }, [history]);
  return { s, hist: hist.current };
}

const gb = (b) => `${(b / 1e9).toFixed(b > 100e9 ? 0 : 1)} GB`;

function Ring({ value, color, size = 64, stroke = 7, children }) {
  const r = (size - stroke) / 2;
  const c = 2 * Math.PI * r;
  return (
    <div className="relative grid place-items-center">
      <svg width={size} height={size} className="-rotate-90">
        <circle cx={size / 2} cy={size / 2} r={r} fill="none" stroke="currentColor" strokeOpacity=".12" strokeWidth={stroke} />
        <motion.circle
          cx={size / 2}
          cy={size / 2}
          r={r}
          fill="none"
          stroke={color}
          strokeWidth={stroke}
          strokeLinecap="round"
          strokeDasharray={c}
          initial={false}
          animate={{ strokeDashoffset: c * (1 - Math.min(1, Math.max(0, value))) }}
          transition={{ type: "spring", stiffness: 120, damping: 20 }}
        />
      </svg>
      <div className="absolute">{children}</div>
    </div>
  );
}

function SystemWidget() {
  const { s } = useStats();
  const rings = s
    ? [
        { label: "CPU", value: s.cpu / 100, text: `${Math.round(s.cpu)}%`, color: "#0a84ff" },
        { label: "Memory", value: s.memTotal ? s.memUsed / s.memTotal : 0, text: gb(s.memUsed), color: "#bf5af2" },
        s.battery
          ? { label: s.battery.pluggedIn ? "Charging" : "Battery", value: s.battery.percent / 100, text: `${s.battery.percent}%`, color: s.battery.percent <= 20 ? "#ff3b30" : "#30d158" }
          : null,
        { label: "Disk free", value: s.diskTotal ? 1 - s.diskFree / s.diskTotal : 0, text: gb(s.diskFree), color: "#ff9f0a" },
      ].filter(Boolean)
    : [];
  return (
    <div className="flex h-full items-center justify-around px-3">
      {rings.map((r) => (
        <div key={r.label} className="flex flex-col items-center gap-1.5">
          <Ring value={r.value} color={r.color}>
            <span className="text-[11px] font-bold tabular-nums">{r.text}</span>
          </Ring>
          <span className="text-[11px] font-medium text-black/55 dark:text-white/60">{r.label}</span>
        </div>
      ))}
    </div>
  );
}

function Graph({ values, color, max = 100 }) {
  const w = 300;
  const h = 70;
  const n = Math.max(values.length, 2);
  const pts = values.map((v, i) => [(i / (n - 1)) * w, h - (Math.min(max, v) / max) * (h - 4) - 2]);
  const line = pts.map(([x, y], i) => `${i ? "L" : "M"}${x.toFixed(1)} ${y.toFixed(1)}`).join(" ");
  const area = pts.length ? `${line} L${pts[pts.length - 1][0].toFixed(1)} ${h} L0 ${h} Z` : "";
  const id = `g${color.replace("#", "")}`;
  return (
    <svg viewBox={`0 0 ${w} ${h}`} preserveAspectRatio="none" className="h-full w-full">
      <defs>
        <linearGradient id={id} x1="0" y1="0" x2="0" y2="1">
          <stop offset="0" stopColor={color} stopOpacity=".45" />
          <stop offset="1" stopColor={color} stopOpacity="0" />
        </linearGradient>
      </defs>
      <path d={area} fill={`url(#${id})`} />
      <path d={line} fill="none" stroke={color} strokeWidth="2" vectorEffect="non-scaling-stroke" />
    </svg>
  );
}

function CpuWidget() {
  const { s, hist } = useStats(60);
  return (
    <div className="flex h-full flex-col gap-2 bg-[#0b0b10]/80 p-4 text-white">
      <div className="flex items-baseline justify-between">
        <div>
          <span className="text-[11px] font-semibold uppercase tracking-wide text-[#64d2ff]">CPU</span>
          <span className="ml-2 text-[22px] font-semibold tabular-nums">{s ? Math.round(s.cpu) : "–"}%</span>
        </div>
        <div className="text-right">
          <span className="text-[11px] font-semibold uppercase tracking-wide text-[#bf5af2]">Memory</span>
          <span className="ml-2 text-[22px] font-semibold tabular-nums">{s ? gb(s.memUsed) : "–"}</span>
        </div>
      </div>
      <div className="relative min-h-0 flex-1">
        <div className="absolute inset-0">
          <Graph values={hist.mem} color="#bf5af2" />
        </div>
        <div className="absolute inset-0">
          <Graph values={hist.cpu} color="#64d2ff" />
        </div>
      </div>
    </div>
  );
}

function BatteryWidget() {
  const { s } = useStats(2);
  const b = s?.battery;
  if (s && !b) {
    return (
      <div className="flex h-full flex-col items-center justify-center gap-2">
        <PlugZap size={34} className="text-[#30d158]" />
        <div className="text-[13px] font-semibold">Plugged in</div>
        <div className="text-[11px] text-black/50 dark:text-white/55">This PC has no battery</div>
      </div>
    );
  }
  const pct = b?.percent ?? 0;
  const color = pct <= 20 && !b?.pluggedIn ? "#ff3b30" : "#30d158";
  return (
    <div className="flex h-full flex-col items-center justify-center gap-2">
      <Ring value={pct / 100} color={color} size={104} stroke={10}>
        {b?.pluggedIn ? (
          <motion.div animate={{ scale: [1, 1.15, 1] }} transition={{ duration: 1.6, repeat: Infinity }}>
            <BatteryCharging size={28} style={{ color }} />
          </motion.div>
        ) : (
          <span className="text-[24px] font-semibold tabular-nums">{pct}%</span>
        )}
      </Ring>
      <div className="text-[12px] font-semibold">{b?.pluggedIn ? `${pct}% · Charging` : "Battery"}</div>
    </div>
  );
}

const NOTE_COLORS = {
  yellow: ["Yellow", "#fff3b0", "#c8a200"],
  pink: ["Pink", "#ffd6e7", "#d6336c"],
  blue: ["Blue", "#d0ebff", "#1c7ed6"],
  green: ["Green", "#d3f9d8", "#2b8a3e"],
  purple: ["Purple", "#e5dbff", "#7048e8"],
};

/**
 * A sticky note. Each note is kept in its own file by Nortch (written safely, so a
 * crash can't empty it), saved a moment after you stop typing, when you click away,
 * and when Nortch closes.
 */
function NotesWidget({ item, opts }) {
  const id = item.id;
  const preview = String(id).startsWith("preview-");
  const fileId = id === "notes" ? null : id;
  const [text, setText] = useState("");
  const [loaded, setLoaded] = useState(!isTauri || preview);
  const pending = useRef(null);
  const typed = useRef(false);
  const timer = useRef(0);

  const flush = useCallback(() => {
    clearTimeout(timer.current);
    if (pending.current == null) return;
    const v = pending.current;
    pending.current = null;
    if (isTauri && !preview) invoke("save_note", { id: fileId, text: v });
    else {
      try {
        localStorage.setItem(`nortch.note.${id}`, v);
      } catch {
        /* storage unavailable */
      }
    }
  }, [id, fileId, preview]);

  useEffect(() => {
    let alive = true;
    typed.current = false;
    if (isTauri && !preview) {
      invoke("load_note", { id: fileId }, "").then((t) => {
        if (!alive || typed.current) return;
        let v = t ?? "";
        // Older versions kept extra notes in the page's storage: move them into their file.
        if (!v && fileId) {
          try {
            const old = localStorage.getItem(`nortch.note.${id}`);
            if (old) {
              v = old;
              pending.current = old;
              flush();
            }
          } catch {
            /* storage unavailable */
          }
        }
        setText(v);
        setLoaded(true);
      });
    } else {
      try {
        setText(localStorage.getItem(`nortch.note.${id}`) ?? "");
      } catch {
        /* storage unavailable */
      }
    }
    return () => {
      alive = false;
    };
  }, [id]); // eslint-disable-line react-hooks/exhaustive-deps

  useEffect(() => {
    window.addEventListener("pagehide", flush);
    window.addEventListener("beforeunload", flush);
    return () => {
      flush();
      window.removeEventListener("pagehide", flush);
      window.removeEventListener("beforeunload", flush);
    };
  }, [flush]);

  const onChange = (v) => {
    typed.current = true;
    setText(v);
    pending.current = v;
    clearTimeout(timer.current);
    timer.current = setTimeout(flush, 400);
  };
  const [, paper, ink] = NOTE_COLORS[opts?.color ?? item.opts?.color ?? "yellow"] ?? NOTE_COLORS.yellow;
  const fs = { small: 12.5, medium: 15, large: 18.5 }[opts?.text] ?? 12.5;
  return (
    <div className="flex h-full flex-col p-3.5 text-black" style={{ background: paper }}>
      <div className="text-[12px] font-bold" style={{ color: ink }}>
        Notes
      </div>
      <textarea
        value={text}
        onChange={(e) => onChange(e.target.value)}
        onBlur={flush}
        readOnly={!loaded}
        placeholder={loaded ? "Write something…" : "Loading…"}
        spellCheck={false}
        className="mt-1 flex-1 resize-none bg-transparent leading-snug outline-none [scrollbar-width:thin] placeholder:text-black/35"
        style={{ fontSize: fs }}
      />
    </div>
  );
}

function QuoteWidget({ opts }) {
  const now = useNow(60_000);
  const set = opts.source === "motivation" ? QUOTES.motivation : opts.source === "mixed" ? [...QUOTES.gita, ...QUOTES.motivation] : QUOTES.gita;
  const [text, by] = set[dayOfYear(now) % set.length];
  const [, bg] = GRADIENTS[opts.style ?? "dusk"] ?? GRADIENTS.dusk;
  return (
    <div className="relative flex h-full flex-col justify-between overflow-hidden p-5 text-white" style={{ background: bg }}>
      <Quote size={22} className="opacity-60" />
      <motion.div key={text} initial={{ opacity: 0, y: 8 }} animate={{ opacity: 1, y: 0 }} transition={{ duration: 0.8 }}>
        <div className="font-[Georgia,serif] text-[16px] italic leading-snug">“{text}”</div>
        <div className="mt-2 text-[11.5px] font-semibold uppercase tracking-wider opacity-75">— {by}</div>
      </motion.div>
    </div>
  );
}

function ProgressWidget() {
  const now = useNow(30_000);
  const day = (now.getHours() * 60 + now.getMinutes()) / 1440;
  const y0 = new Date(now.getFullYear(), 0, 1);
  const y1 = new Date(now.getFullYear() + 1, 0, 1);
  const year = (now - y0) / (y1 - y0);
  const month = (now.getDate() - 1 + day) / new Date(now.getFullYear(), now.getMonth() + 1, 0).getDate();
  return (
    <div className="flex h-full items-center gap-3 bg-[#0b0b10]/85 p-4 text-white">
      <div className="relative grid place-items-center">
        <Ring value={day} color="#ff375f" size={112} stroke={11}>
          <span />
        </Ring>
        <div className="absolute">
          <Ring value={month} color="#a8e063" size={84} stroke={11}>
            <span />
          </Ring>
        </div>
        <div className="absolute">
          <Ring value={year} color="#64d2ff" size={56} stroke={11}>
            <span />
          </Ring>
        </div>
      </div>
      <div className="space-y-1 text-[11px] font-semibold">
        <div className="text-[#ff375f]">Day {Math.round(day * 100)}%</div>
        <div className="text-[#a8e063]">Month {Math.round(month * 100)}%</div>
        <div className="text-[#64d2ff]">Year {Math.round(year * 100)}%</div>
      </div>
    </div>
  );
}

function CountdownWidget({ opts }) {
  const now = useNow(60_000);
  const nextYear = `${now.getFullYear() + 1}-01-01`;
  const target = new Date(`${opts.date || nextYear}T00:00:00`);
  const days = Math.ceil((target - now) / 86_400_000);
  const [, bg] = GRADIENTS[opts.style ?? "sunset"] ?? GRADIENTS.sunset;
  return (
    <div className="flex h-full flex-col justify-between p-4 text-white" style={{ background: bg }}>
      <div className="line-clamp-2 text-[13px] font-semibold opacity-95">{opts.title || "New Year"}</div>
      <div>
        <div className="text-[52px] font-semibold leading-none tabular-nums">{isNaN(days) ? "–" : Math.abs(days)}</div>
        <div className="text-[12px] font-semibold opacity-85">{days >= 0 ? (days === 1 ? "day to go" : "days to go") : "days ago"}</div>
      </div>
      <div className="text-[11px] opacity-80">
        {isNaN(target) ? "Set a date in Settings" : target.toLocaleDateString(undefined, { day: "numeric", month: "long", year: "numeric" })}
      </div>
    </div>
  );
}

export { widgetMedia };

const DRIFTS = [
  { scale: [1.04, 1.16], x: [0, -10], y: [0, -6] },
  { scale: [1.16, 1.04], x: [-8, 6], y: [4, -4] },
  { scale: [1.05, 1.18], x: [8, -4], y: [-6, 4] },
  { scale: [1.15, 1.05], x: [0, 8], y: [6, 0] },
];

/** The widget's photos and videos, or the wallpaper until you add some. */
function photoList(item, opts) {
  const media = widgetMedia(item, opts);
  const fallback = isTauri ? `${assetUrl("/wallpaper")}?w=1` : demoWallpaper();
  return media.length ? media : [{ key: "wallpaper", src: fallback, video: false }];
}

function PhotoWidget(props) {
  const look = props.opts.look;
  if (look === "stack") return <PhotoStack {...props} />;
  if (look === "grid") return <PhotoMosaic {...props} />;
  return <PhotoSlideshow {...props} />;
}

/** Poster frame of a video, or the picture (stack and mosaic). */
function Still({ m, className = "", play = false }) {
  if (m.video)
    return play ? (
      <video src={m.src} autoPlay muted loop playsInline className={`h-full w-full object-cover ${className}`} />
    ) : (
      <video src={`${m.src}#t=1`} muted preload="metadata" className={`h-full w-full object-cover ${className}`} />
    );
  return <img src={m.src} alt="" draggable={false} className={`h-full w-full object-cover ${className}`} />;
}

/** Polaroid-style cards in a pile; the top one flies off to show the next. */
function PhotoStack({ item, opts }) {
  const list = photoList(item, opts);
  const listKey = list.map((m) => m.key).join("|");
  const order = useOrder(list.length, opts.shuffle === true, listKey);
  const [pos, setPos] = useState(0);
  const n = order.length;
  const at = (idx) => list[order[idx % n] ?? 0] ?? list[0];
  const cur = at(pos);
  const seconds = Math.max(3, Number(opts.interval) || 10);
  useEffect(() => {
    if (n < 2 || cur.video) return;
    const t = setTimeout(() => setPos((p) => p + 1), seconds * 1000);
    return () => clearTimeout(t);
  }, [pos, n, seconds, listKey, cur.video]);
  const [W, H] = sizeOf("photo", item);
  const wide = W > H * 1.5;
  const ch = Math.round(H * (wide ? 0.8 : 0.74));
  const cw = Math.round(wide ? ch * 1.3 : W > 200 ? ch * 0.88 : ch * 0.84);
  const depth = Math.min(3, n);
  const tilt = (idx) => (((idx * 37) % 15) - 7) * 0.9;
  const label =
    opts.caption ||
    (cur.key === "wallpaper" ? "Add photos in Settings" : new Date().toLocaleDateString(undefined, { day: "numeric", month: "long", year: "numeric" }));
  return (
    <div className="relative grid h-full place-items-center overflow-hidden bg-[#1c1c1e]" onClick={() => n > 1 && setPos((p) => p + 1)}>
      <AnimatePresence initial={false}>
        <motion.div
          key={cur.key}
          className="absolute inset-[-20%]"
          initial={{ opacity: 0 }}
          animate={{ opacity: 1 }}
          exit={{ opacity: 0 }}
          transition={{ duration: 1 }}
          style={{ filter: "blur(22px) brightness(0.62) saturate(1.4)" }}
        >
          <Still m={cur} />
        </motion.div>
      </AnimatePresence>
      <AnimatePresence initial={false}>
        {Array.from({ length: depth }, (_, k) => depth - 1 - k).map((k) => {
          const idx = pos + k;
          const m = at(idx);
          return (
            <motion.div
              key={idx}
              className="absolute bg-white p-[6px] pb-0 shadow-[0_10px_30px_-6px_rgb(0_0_0/0.55)]"
              style={{ width: cw, height: ch, borderRadius: 6, zIndex: 10 - k }}
              initial={{ opacity: 0, scale: 0.8, y: 20, rotate: tilt(idx) }}
              animate={{ opacity: 1 - k * 0.12, scale: 1 - k * 0.06, y: k * 7, x: k * (idx % 2 ? 6 : -6), rotate: k === 0 ? tilt(idx) * 0.35 : tilt(idx) }}
              exit={{ opacity: 0, x: W * 0.9, y: -H * 0.25, rotate: 28, scale: 1.05, transition: { duration: 0.7, ease: [0.4, 0, 0.2, 1] } }}
              transition={{ type: "spring", stiffness: 160, damping: 20 }}
            >
              <div className="overflow-hidden rounded-[3px] bg-black" style={{ height: ch - 6 - (wide ? 22 : 26) }}>
                <Still m={m} play={k === 0} />
              </div>
              <div className="truncate px-1 text-center text-[11px] font-medium leading-[22px] text-black/65" style={{ fontFamily: "'Segoe Print', 'Comic Sans MS', cursive" }}>
                {k === 0 ? label : ""}
              </div>
            </motion.div>
          );
        })}
      </AnimatePresence>
    </div>
  );
}

/** A grid of photos where one tile at a time flips over to a new photo. */
function PhotoMosaic({ item, opts }) {
  const list = photoList(item, opts);
  const listKey = list.map((m) => m.key).join("|");
  const [W, H] = sizeOf("photo", item);
  const [cols, rows] = W > H * 1.5 ? [3, 2] : W > 200 ? [3, 3] : [2, 2];
  const count = cols * rows;
  const n = list.length;
  const [cells, setCells] = useState(() => Array.from({ length: count }, (_, i) => i % n));
  const next = useRef(count);
  const seconds = Math.max(3, (Number(opts.interval) || 10) / 2);
  useEffect(() => {
    setCells(Array.from({ length: count }, (_, i) => i % n));
    next.current = count;
  }, [count, n, listKey]);
  useEffect(() => {
    const t = setInterval(() => {
      setCells((c) => {
        const slot = Math.floor(Math.random() * c.length);
        const copy = [...c];
        copy[slot] = next.current++ % n;
        return copy;
      });
    }, seconds * 1000);
    return () => clearInterval(t);
  }, [seconds, n]);
  return (
    <div className="grid h-full gap-[3px] bg-black p-[3px]" style={{ gridTemplateColumns: `repeat(${cols}, 1fr)`, gridTemplateRows: `repeat(${rows}, 1fr)` }}>
      {cells.map((ix, slot) => {
        const m = list[ix % n] ?? list[0];
        return (
          <div key={slot} className="relative overflow-hidden rounded-[7px] bg-[#222]" style={{ perspective: 600 }}>
            <AnimatePresence initial={false}>
              <motion.div
                key={`${m.key}#${ix}`}
                className="absolute inset-0"
                initial={{ rotateY: 90, opacity: 0.4 }}
                animate={{ rotateY: 0, opacity: 1 }}
                exit={{ rotateY: -90, opacity: 0.4 }}
                transition={{ duration: 0.6, ease: [0.4, 0, 0.2, 1] }}
                style={{ backfaceVisibility: "hidden" }}
              >
                <Still m={m} />
              </motion.div>
            </AnimatePresence>
          </div>
        );
      })}
    </div>
  );
}

function PhotoSlideshow({ item, opts }) {
  const list = photoList(item, opts);
  const listKey = list.map((m) => m.key).join("|");
  const order = useOrder(list.length, opts.shuffle === true, listKey);
  const [pos, setPos] = useState(0);
  const [muted, setMuted] = useState(opts.sound !== true);
  const [hover, setHover] = useState(false);
  const current = list[order[pos % order.length] ?? 0] ?? list[0];
  const many = list.length > 1;
  const seconds = Math.max(3, Number(opts.interval) || 10);
  const drift = opts.motion !== false;
  const go = useCallback((d) => setPos((p) => (p + d + order.length * 4) % Math.max(1, order.length)), [order.length]);

  useEffect(() => setMuted(opts.sound !== true), [opts.sound]);
  // Pictures change on a timer; a video plays to its end first.
  useEffect(() => {
    if (!many || current.video) return;
    const t = setTimeout(() => go(1), seconds * 1000);
    return () => clearTimeout(t);
  }, [pos, many, current.video, seconds, go, listKey]);

  const fit = opts.fit === "contain" ? "object-contain" : "object-cover";
  const d = DRIFTS[pos % DRIFTS.length];
  return (
    <div className="relative h-full overflow-hidden bg-black" onPointerEnter={() => setHover(true)} onPointerLeave={() => setHover(false)}>
      <AnimatePresence initial={false}>
        <motion.div
          key={`${current.key}#${pos}`}
          className="absolute inset-0"
          initial={{ opacity: 0, scale: 1.04 }}
          animate={{ opacity: 1, scale: 1 }}
          exit={{ opacity: 0 }}
          transition={{ duration: 1.1, ease: "easeInOut" }}
        >
          {current.video ? (
            <SlideVideo
              src={current.src}
              muted={muted}
              loop={!many}
              fit={fit}
              onEnded={() => go(1)}
              onFail={() => (many ? go(1) : null)}
              onMuted={() => setMuted(true)}
            />
          ) : (
            <motion.img
              src={current.src}
              alt=""
              draggable={false}
              className={`h-full w-full ${fit}`}
              onError={() => many && go(1)}
              animate={drift ? { scale: d.scale, x: d.x, y: d.y } : { scale: 1 }}
              transition={drift ? { duration: seconds + 2, ease: "linear" } : { duration: 0 }}
            />
          )}
        </motion.div>
      </AnimatePresence>

      {opts.caption && (
        <div className="pointer-events-none absolute inset-x-0 bottom-0 bg-gradient-to-t from-black/60 to-transparent p-3 pb-4 text-[13px] font-semibold text-white">
          {opts.caption}
        </div>
      )}

      {/* Controls, on hover */}
      <AnimatePresence>
        {hover && (many || current.video) && (
          <motion.div className="absolute inset-0" initial={{ opacity: 0 }} animate={{ opacity: 1 }} exit={{ opacity: 0 }} transition={{ duration: 0.2 }}>
            {many && (
              <>
                <button
                  onClick={() => go(-1)}
                  aria-label="Previous"
                  className="absolute left-2 top-1/2 grid h-8 w-8 -translate-y-1/2 place-items-center rounded-full bg-black/35 text-white backdrop-blur-md hover:bg-black/50"
                >
                  <ChevronLeft size={18} />
                </button>
                <button
                  onClick={() => go(1)}
                  aria-label="Next"
                  className="absolute right-2 top-1/2 grid h-8 w-8 -translate-y-1/2 place-items-center rounded-full bg-black/35 text-white backdrop-blur-md hover:bg-black/50"
                >
                  <ChevronRight size={18} />
                </button>
              </>
            )}
            {current.video && (
              <button
                onClick={() => setMuted((m) => !m)}
                aria-label={muted ? "Sound on" : "Sound off"}
                className="absolute right-2 top-2 grid h-8 w-8 place-items-center rounded-full bg-black/35 text-white backdrop-blur-md hover:bg-black/50"
              >
                {muted ? <VolumeX size={15} /> : <Volume2 size={15} />}
              </button>
            )}
          </motion.div>
        )}
      </AnimatePresence>
      {many && list.length <= 14 && (
        <div className="pointer-events-none absolute inset-x-0 bottom-1.5 flex justify-center gap-1">
          {order.map((_, i) => (
            <span
              key={i}
              className={`h-[5px] rounded-full bg-white shadow transition-all duration-300 ${i === pos % order.length ? "w-3.5 opacity-95" : "w-[5px] opacity-50"}`}
            />
          ))}
        </div>
      )}
    </div>
  );
}

/** 0..n-1, shuffled when asked (new order whenever the list changes). */
function useOrder(n, shuffle, key) {
  const [order, setOrder] = useState(() => [...Array(n).keys()]);
  useEffect(() => {
    const o = [...Array(n).keys()];
    if (shuffle)
      for (let i = o.length - 1; i > 0; i--) {
        const j = Math.floor(Math.random() * (i + 1));
        [o[i], o[j]] = [o[j], o[i]];
      }
    setOrder(o);
  }, [n, shuffle, key]);
  return order.length === n ? order : [...Array(n).keys()];
}

function SlideVideo({ src, muted, loop, fit, onEnded, onFail, onMuted }) {
  const ref = useRef(null);
  useEffect(() => {
    const v = ref.current;
    if (!v) return;
    v.muted = muted;
    // Windows may block sound until you've clicked: then play muted.
    v.play()?.catch(() => {
      if (!v.muted) {
        v.muted = true;
        onMuted();
        v.play()?.catch(() => {});
      }
    });
  }, [muted, src]); // eslint-disable-line react-hooks/exhaustive-deps
  return (
    <video
      ref={ref}
      src={src}
      autoPlay
      muted={muted}
      loop={loop}
      playsInline
      preload="auto"
      className={`h-full w-full ${fit}`}
      onEnded={onEnded}
      onError={onFail}
    />
  );
}

function FocusWidget({ item }) {
  const key = `nortch.focus.${item.id}`;
  const load = () => {
    try {
      return JSON.parse(localStorage.getItem(key)) ?? {};
    } catch {
      return {};
    }
  };
  const [st, setSt] = useState(() => ({ total: 25 * 60_000, endsAt: null, left: null, ...load() }));
  const now = useNow(st.endsAt ? 250 : 5000);
  useEffect(() => {
    try {
      localStorage.setItem(key, JSON.stringify(st));
    } catch {
      /* storage unavailable */
    }
  }, [st, key]);
  const remaining = st.endsAt ? Math.max(0, st.endsAt - now) : st.left ?? st.total;
  useEffect(() => {
    if (st.endsAt && remaining <= 0) setSt((x) => ({ ...x, endsAt: null, left: null }));
  }, [remaining, st.endsAt]);
  const running = !!st.endsAt;
  const toggle = () =>
    setSt((x) => (x.endsAt ? { ...x, endsAt: null, left: Math.max(0, x.endsAt - Date.now()) } : { ...x, endsAt: Date.now() + (x.left ?? x.total), left: null }));
  return (
    <div className="flex h-full flex-col items-center justify-center gap-2 bg-gradient-to-b from-[#ff9f0a] to-[#ff6b00] text-white">
      <Ring value={1 - remaining / st.total} color="#fff" size={96} stroke={8}>
        <span className="text-[19px] font-semibold tabular-nums">{mmss(remaining)}</span>
      </Ring>
      <div className="flex gap-2">
        <button onClick={toggle} className="grid h-8 w-8 place-items-center rounded-full bg-white/25 hover:bg-white/35" aria-label={running ? "Pause" : "Start"}>
          {running ? <Pause size={15} fill="currentColor" strokeWidth={0} /> : <Play size={15} fill="currentColor" strokeWidth={0} className="ml-0.5" />}
        </button>
        <button onClick={() => setSt((x) => ({ ...x, endsAt: null, left: null }))} className="grid h-8 w-8 place-items-center rounded-full bg-white/25 hover:bg-white/35" aria-label="Reset">
          <RotateCcw size={14} />
        </button>
      </div>
    </div>
  );
}

function LyricsWidget({ config, opts, item }) {
  const media = useNowPlaying();
  const lyrics = useLyrics(media, config?.island?.lyrics !== false, lyricsScriptOf(config));
  const large = (item?.opts?.size ?? "medium") === "large";
  const look = opts.look === "nortch" ? "nortch" : "echo";
  if (!media) {
    return (
      <div className="flex h-full flex-col items-center justify-center gap-2 bg-gradient-to-br from-[#5e5ce6] to-[#bf5af2] px-6 text-center text-white">
        <Music2 size={30} />
        <div className="text-[13px] font-semibold">Play a song to sing along</div>
        <div className="text-[11.5px] opacity-80">Lyrics show here, line by line</div>
      </div>
    );
  }
  return (
    <div className="relative h-full text-white">
      <FluidArt art={media.artUrl} tint={null} playing={media.playing} />
      <div className="relative flex h-full flex-col px-4 pt-3.5 pb-2">
        <div className="flex items-center gap-2.5">
          {media.artUrl ? (
            <img src={media.artUrl} alt="" draggable={false} className="h-9 w-9 shrink-0 rounded-[9px] object-cover shadow-md" />
          ) : (
            <div className="grid h-9 w-9 shrink-0 place-items-center rounded-[9px] bg-white/20">♪</div>
          )}
          <div className="min-w-0 flex-1">
            <div className="truncate text-[13px] font-bold leading-tight">{media.title}</div>
            <div className="truncate text-[11.5px] opacity-75">{media.artist || media.source}</div>
          </div>
          <button onClick={media.toggle} aria-label="Play or pause" className="grid h-8 w-8 shrink-0 place-items-center rounded-full bg-white/20 active:scale-90">
            <PlayPause playing={media.playing} size={18} />
          </button>
        </div>
        {lyrics?.synced ? (
          <SyncedLines media={media} lyrics={lyrics} look={look} large={large} className="mt-1 min-h-0 flex-1" />
        ) : lyrics?.plain ? (
          <div className="mt-2 min-h-0 flex-1 overflow-hidden whitespace-pre-line text-[14px] font-bold leading-relaxed text-white/85 [mask-image:linear-gradient(#000_75%,transparent)]" dir="auto">
            {lyrics.plain}
          </div>
        ) : (
          <div className="grid min-h-0 flex-1 place-items-center text-[12.5px] font-medium text-white/75">
            {lyrics?.status === "loading" ? "Finding the lyrics…" : lyrics?.status === "instrumental" ? "♪ Instrumental ♪" : "No lyrics for this song"}
          </div>
        )}
      </div>
    </div>
  );
}

function useDrives() {
  const demo = [
    { letter: "C:", label: "Windows", free: 182e9, total: 476e9, removable: false },
    { letter: "D:", label: "Data", free: 612e9, total: 1000e9, removable: false },
  ];
  const [list, setList] = useState(isTauri ? [] : demo);
  useEffect(() => {
    const poll = () => invoke("drives", {}, demo).then((l) => l && setList(l));
    poll();
    const id = setInterval(poll, 30_000);
    return () => clearInterval(id);
  }, []); // eslint-disable-line react-hooks/exhaustive-deps
  return list;
}

function StorageWidget() {
  const drives = useDrives().slice(0, 3);
  return (
    <div className="flex h-full flex-col justify-center gap-3 px-5">
      {drives.map((d) => {
        const used = d.total ? 1 - d.free / d.total : 0;
        const color = used > 0.9 ? "#ff3b30" : used > 0.75 ? "#ff9f0a" : "#0a84ff";
        const Icon = d.removable ? Usb : HardDrive;
        return (
          <div key={d.letter}>
            <div className="mb-1 flex items-baseline justify-between gap-2 text-[12px]">
              <span className="flex min-w-0 items-center gap-1.5 font-semibold">
                <Icon size={13} className="shrink-0 opacity-70" />
                <span className="truncate">
                  {d.label || (d.removable ? "USB drive" : "Local Disk")} ({d.letter})
                </span>
              </span>
              <span className="shrink-0 tabular-nums text-black/55 dark:text-white/60">
                {gb(d.free)} free of {gb(d.total)}
              </span>
            </div>
            <div className="h-2 overflow-hidden rounded-full bg-black/10 dark:bg-white/15">
              <motion.div
                className="h-full rounded-full"
                style={{ background: color }}
                initial={{ width: 0 }}
                animate={{ width: `${used * 100}%` }}
                transition={{ type: "spring", stiffness: 90, damping: 20 }}
              />
            </div>
          </div>
        );
      })}
      {!drives.length && <div className="text-center text-[12px] opacity-60">Reading drives…</div>}
    </div>
  );
}

const speed = (bps) => {
  const bits = bps * 8;
  if (bits >= 1e9) return [(bits / 1e9).toFixed(1), "Gbps"];
  if (bits >= 1e6) return [(bits / 1e6).toFixed(bits >= 1e8 ? 0 : 1), "Mbps"];
  return [Math.round(bits / 1e3).toString(), "Kbps"];
};

function NetworkWidget() {
  const [rate, setRate] = useState({ down: 0, up: 0 });
  const hist = useRef([]);
  useEffect(() => {
    let last = null;
    let demo = 4e6;
    const poll = () => {
      const fake = () => {
        demo = Math.max(2e5, Math.min(2.5e7, demo + (Math.random() - 0.5) * 6e6));
        return { down: (last?.v.down ?? 0) + demo, up: (last?.v.up ?? 0) + demo / 9 };
      };
      invoke("net_bytes", {}, fake()).then((v) => {
        if (!v) return;
        const t = performance.now();
        if (last) {
          const dt = Math.max(0.2, (t - last.t) / 1000);
          const r = { down: Math.max(0, (v.down - last.v.down) / dt), up: Math.max(0, (v.up - last.v.up) / dt) };
          hist.current = [...hist.current, r.down].slice(-40);
          setRate(r);
        }
        last = { t, v };
      });
    };
    poll();
    const id = setInterval(poll, 1000);
    return () => clearInterval(id);
  }, []);
  const [dn, du] = speed(rate.down);
  const [un, uu] = speed(rate.up);
  const max = Math.max(1, ...hist.current) * 1.15;
  return (
    <div className="relative flex h-full flex-col bg-gradient-to-b from-[#0b1a2e] to-[#0a0f1c] p-4 text-white">
      <div className="text-[11px] font-semibold uppercase tracking-wide text-[#64d2ff]">Network</div>
      <div className="mt-1.5 flex items-baseline gap-1">
        <ArrowDown size={16} className="self-center text-[#64d2ff]" strokeWidth={2.6} />
        <span className="text-[30px] font-semibold leading-none tabular-nums">{dn}</span>
        <span className="text-[12px] font-medium opacity-70">{du}</span>
      </div>
      <div className="mt-1 flex items-baseline gap-1 text-white/80">
        <ArrowUp size={13} className="self-center text-[#30d158]" strokeWidth={2.6} />
        <span className="text-[15px] font-semibold tabular-nums">{un}</span>
        <span className="text-[11px] opacity-70">{uu}</span>
      </div>
      <div className="absolute inset-x-0 bottom-0 h-[58px] opacity-90">
        <Graph values={hist.current.map((v) => (v / max) * 100)} color="#64d2ff" />
      </div>
    </div>
  );
}

function ClipboardWidget() {
  const clips = useClipboard();
  const [done, setDone] = useState(null);
  const items = clips.items.slice(0, 3);
  return (
    <div className="flex h-full flex-col px-4 pt-3 pb-2.5">
      <div className="mb-1.5 flex items-center gap-1.5 text-[11px] font-semibold uppercase tracking-wide text-black/50 dark:text-white/55">
        <ClipboardList size={13} /> Clipboard
        <span className="ml-auto font-medium normal-case tracking-normal">Click to copy</span>
      </div>
      {items.length ? (
        <div className="flex min-h-0 flex-1 flex-col gap-1">
          {items.map((c) => (
            <div
              key={c.id}
              role="button"
              onClick={() => {
                clips.copy(c.id);
                setDone(c.id);
                setTimeout(() => setDone((d) => (d === c.id ? null : d)), 1400);
              }}
              className="group flex min-h-0 flex-1 cursor-pointer items-center gap-2 rounded-xl bg-black/[0.04] px-2.5 transition-colors hover:bg-black/[0.08] dark:bg-white/[0.07] dark:hover:bg-white/[0.12]"
            >
              <span dir="auto" className="min-w-0 flex-1 truncate text-[12.5px] font-medium">
                {c.text.replace(/\s+/g, " ")}
              </span>
              {done === c.id ? (
                <Check size={14} className="shrink-0 text-[#30d158]" />
              ) : (
                <button
                  onClick={(e) => {
                    e.stopPropagation();
                    clips.remove(c.id);
                  }}
                  aria-label="Remove"
                  className="grid h-5 w-5 shrink-0 place-items-center rounded-full opacity-0 transition-opacity hover:bg-black/10 group-hover:opacity-70 dark:hover:bg-white/15"
                >
                  <X size={12} />
                </button>
              )}
            </div>
          ))}
        </div>
      ) : (
        <div className="grid flex-1 place-items-center text-center text-[12px] text-black/50 dark:text-white/55">
          Copy some text and it shows up here
        </div>
      )}
    </div>
  );
}

const SYNODIC = 29.530588853;
const NEW_MOON = Date.UTC(2000, 0, 6, 18, 14);
const MOON_NAMES = [
  [1.84, "New Moon"],
  [6.38, "Waxing Crescent"],
  [8.38, "First Quarter"],
  [13.77, "Waxing Gibbous"],
  [15.77, "Full Moon"],
  [21.15, "Waning Gibbous"],
  [23.15, "Last Quarter"],
  [27.69, "Waning Crescent"],
  [99, "New Moon"],
];

/** The lit part of the moon as an SVG path (northern hemisphere: it grows from the right). */
function moonPath(p, r) {
  const k = Math.cos(2 * Math.PI * p);
  const rx = Math.abs(k) * r;
  const waxing = p < 0.5;
  const outer = waxing ? 1 : 0;
  const inner = waxing === k > 0 ? 0 : 1;
  return `M ${r} 0 A ${r} ${r} 0 0 ${outer} ${r} ${2 * r} A ${rx} ${r} 0 0 ${inner} ${r} 0 Z`;
}

function MoonWidget() {
  const now = useNow(60_000);
  const age = ((((trueNow() - NEW_MOON) / 864e5) % SYNODIC) + SYNODIC) % SYNODIC;
  const p = age / SYNODIC;
  const lit = Math.round(((1 - Math.cos(2 * Math.PI * p)) / 2) * 100);
  const name = MOON_NAMES.find(([d]) => age < d)[1];
  const toFull = (((SYNODIC / 2 - age) % SYNODIC) + SYNODIC) % SYNODIC;
  const full = new Date(now.getTime() + toFull * 864e5);
  const r = 46;
  return (
    <div className="flex h-full flex-col items-center justify-center gap-2 bg-gradient-to-b from-[#0d1224] to-[#1c2340] text-white">
      <svg width={r * 2} height={r * 2} className="drop-shadow-[0_0_18px_rgb(255_244_214/0.35)]">
        <circle cx={r} cy={r} r={r} fill="#2a2f45" />
        <path d={moonPath(p, r)} fill="#f4ecd6" />
      </svg>
      <div className="text-center">
        <div className="text-[13px] font-semibold">{name}</div>
        <div className="text-[11px] text-white/60">
          {lit}% lit · Full {full.toLocaleDateString(undefined, { day: "numeric", month: "short" })}
        </div>
      </div>
    </div>
  );
}

/* ================= the gallery ================= */

/**
 * Every widget kind: name, size, look and its options (edited in Settings).
 * `glass`: drawn on the frosted material; otherwise the widget paints its own background.
 */
const SIZE_CHOICES = [
  ["small", "Small"],
  ["medium", "Wide"],
  ["large", "Large"],
];
const SIZE3 = [
  ["small", "Small"],
  ["medium", "Medium"],
  ["large", "Large"],
];
const TILES = [
  ["big", "Big tiles"],
  ["more", "More apps"],
];
const LAUNCHER_LOOKS = [
  ["glass", "Glass"],
  ["dark", "Dark"],
  ["colour", "Colourful"],
];

export const WIDGET_KINDS = {
  digital: { name: "Digital Clock", size: "small", Body: DigitalClock, options: { style: ["Colours", gradientChoices, "aurora"], seconds: ["Seconds bar", "toggle", true] } },
  clock: { name: "Analog Clock", size: "small", glass: true, Body: AnalogClock, options: { face: ["Face", [["light", "Light"], ["dark", "Dark"], ["glass", "Glass"]], "light"] } },
  world: {
    name: "World Clock",
    size: "medium",
    glass: true,
    Body: WorldClock,
    options: {
      city1: ["City 1", CITIES, "Europe/London"],
      city2: ["City 2", CITIES, "America/New_York"],
      city3: ["City 3", CITIES, "Asia/Tokyo"],
    },
  },
  date: { name: "Date", size: "small", glass: true, Body: DateWidget },
  calendar: { name: "Calendar", size: "small", glass: true, Body: CalendarWidget },
  weather: { name: "Weather", size: "small", Body: WeatherWidget },
  forecast: { name: "Forecast", size: "medium", Body: ForecastWidget },
  music: {
    name: "Music",
    size: "medium",
    Body: MusicWidget,
    options: { size: ["Size", MUSIC_SIZES, "medium"], style: ["Cover", MUSIC_STYLES, "art"], lyrics: ["Lyrics", "toggle", true] },
  },
  system: { name: "System", size: "medium", glass: true, Body: SystemWidget },
  cpu: { name: "CPU & Memory", size: "medium", Body: CpuWidget },
  battery: { name: "Battery", size: "small", glass: true, Body: BatteryWidget },
  notes: {
    name: "Notes",
    size: "small",
    Body: NotesWidget,
    options: {
      color: ["Paper", Object.entries(NOTE_COLORS).map(([k, [l]]) => [k, l]), "yellow"],
      size: ["Size", SIZE3, "small"],
      text: ["Text size", [["small", "Small"], ["medium", "Medium"], ["large", "Large"]], "small"],
    },
  },
  quote: {
    name: "Daily Quote",
    size: "medium",
    Body: QuoteWidget,
    options: {
      source: ["Quotes from", [["gita", "Bhagavad Gita"], ["motivation", "Motivation"], ["mixed", "Both"]], "gita"],
      style: ["Colours", gradientChoices, "dusk"],
    },
  },
  progress: { name: "Day & Year", size: "small", Body: ProgressWidget },
  countdown: {
    name: "Countdown",
    size: "small",
    Body: CountdownWidget,
    options: { title: ["Title", "text", "New Year"], date: ["Date", "date", ""], style: ["Colours", gradientChoices, "sunset"] },
  },
  photo: {
    name: "Photos & Videos",
    size: "large",
    Body: PhotoWidget,
    options: {
      media: ["Photos and videos", "media", []],
      look: ["Style", [["slideshow", "Slideshow"], ["stack", "Photo stack"], ["grid", "Mosaic"]], "slideshow"],
      size: ["Size", SIZE_CHOICES, "large"],
      interval: ["Next photo after", [["5", "5 seconds"], ["10", "10 seconds"], ["20", "20 seconds"], ["60", "1 minute"], ["300", "5 minutes"]], "10"],
      shuffle: ["Shuffle", "toggle", false],
      sound: ["Video sound", "toggle", false],
      fit: ["Fit", [["cover", "Fill"], ["contain", "Whole picture"]], "cover"],
      motion: ["Slow drift", "toggle", true],
      caption: ["Caption", "text", ""],
    },
  },
  lyrics: {
    name: "Lyrics",
    size: "medium",
    Body: LyricsWidget,
    options: { size: ["Size", [["medium", "Wide"], ["large", "Large"]], "medium"], look: ["Look", [["echo", "Echo"], ["nortch", "Classic"]], "echo"] },
  },
  storage: { name: "Storage", size: "medium", glass: true, Body: StorageWidget },
  network: { name: "Network Speed", size: "small", Body: NetworkWidget },
  clipboard: { name: "Clipboard", size: "medium", glass: true, Body: ClipboardWidget },
  moon: { name: "Moon Phase", size: "small", Body: MoonWidget },
  focus: { name: "Focus Timer", size: "small", Body: FocusWidget },
  launcher: {
    name: "App Launcher",
    size: "medium",
    glass: launcherGlass,
    Body: AppLauncherWidget,
    options: { size: ["Size", SIZE3, "medium"], tiles: ["Tiles", TILES, "big"], look: ["Look", LAUNCHER_LOOKS, "glass"], names: ["Names under tiles", "toggle", true] },
  },
  screens: {
    name: "Quick Screens",
    size: "medium",
    glass: launcherGlass,
    Body: ScreensWidget,
    options: { size: ["Size", SIZE3, "medium"], tiles: ["Tiles", TILES, "big"], look: ["Look", LAUNCHER_LOOKS, "colour"], names: ["Names under tiles", "toggle", true] },
  },
  todo: {
    name: "To-Do",
    size: "medium",
    Body: TodoWidget,
    options: {
      size: ["Size", SIZE3, "medium"],
      color: ["Colour", [["blue", "Blue"], ["orange", "Orange"], ["green", "Green"], ["purple", "Purple"], ["pink", "Pink"]], "blue"],
    },
  },
  flip: {
    name: "Flip Clock",
    size: "medium",
    Body: FlipClockWidget,
    options: {
      size: ["Size", SIZE3, "medium"],
      theme: ["Colours", [["dark", "Dark"], ["light", "Light"], ["colour", "Colourful"]], "dark"],
      seconds: ["Seconds", "toggle", false],
    },
  },
  liveclock: {
    name: "Animated Clock",
    size: "medium",
    Body: LiveClockWidget,
    options: {
      scene: ["Scene", SCENES, "aurora"],
      media: ["Your videos and photos", "media", []],
      size: ["Size", SIZE3, "medium"],
      layout: ["Time", [["center", "Centre"], ["corner", "Corner"]], "center"],
      font: ["Font", [["thin", "Thin"], ["bold", "Bold"]], "thin"],
    },
  },
  volume: { name: "Volume", size: "small", Body: VolumeWidget },
};

/** Width and height of a widget (some kinds let you pick their size). */
export const sizeOf = (kind, item) => {
  const k = WIDGET_KINDS[kind];
  const chosen = k?.options?.size ? item?.opts?.size ?? k.options.size[2] : k?.size;
  return SIZES[SIZES[chosen] ? chosen : k?.size ?? "small"];
};
export const sizeName = (kind, item) => {
  if (kind === "music" && item?.opts?.size === "desktop") return "Desktop";
  const [w, h] = sizeOf(kind, item);
  return w === h ? (w > 200 ? "Large" : "Small") : "Medium";
};

/** One widget, drawn the same on the desktop and in the Settings gallery. */
export function WidgetFace({ item, config }) {
  const kind = WIDGET_KINDS[item.kind];
  if (!kind) return null;
  const opts = { ...Object.fromEntries(Object.entries(kind.options ?? {}).map(([k, [, , d]]) => [k, d])), ...(item.opts ?? {}) };
  const { Body } = kind;
  const glass = typeof kind.glass === "function" ? kind.glass(opts) : kind.glass;
  return (
    <>
      {glass && (
        <>
          <GlassBackdrop />
          <div className="widget-material" />
        </>
      )}
      <div className="relative h-full">
        {/* One widget that breaks can't take the others with it. */}
        <Guard name={`widget ${item.kind}`}>
          <Body config={config} opts={opts} item={item} />
        </Guard>
      </div>
    </>
  );
}

/** How much bigger or smaller you made a widget (drag its corner). */
export const scaleOf = (item) => Math.min(2.2, Math.max(0.6, Number(item?.opts?.scale) || 1));

export default function Widgets({ config }) {
  useWorkArea(); // keeps widgets dragged inside the work area (off the taskbar)
  const cfg = config.widgets ?? { items: [] };
  const [items, setItems] = useState(cfg.items ?? []);
  const dragging = useRef(null);
  const resizing = useRef(null);
  useEffect(() => {
    if (!dragging.current && !resizing.current) setItems(cfg.items ?? []);
  }, [cfg.items]);

  // Music widget set to "Desktop": the whole desktop is the player, the other widgets step aside.
  const desktop = items.find((it) => it.kind === "music" && it.opts?.size === "desktop");

  // Typing in a widget (Notes, To-Do, a search box): keep this window steady and focused.
  // Switching it between clickable and click-through while you type can drop the keys,
  // so it stays clickable until the text box loses focus (click anywhere else).
  const [editing, setEditing] = useState(false);
  const editingRef = useRef(false);
  useEffect(() => {
    const isField = (el) =>
      !!el && (el.tagName === "TEXTAREA" || (el.tagName === "INPUT" && !["checkbox", "radio", "range", "button", "submit", "color"].includes(el.type)) || el.isContentEditable);
    const set = (on) => {
      if (editingRef.current === on) return;
      editingRef.current = on;
      setEditing(on);
      setHitPinned(on || !!dragging.current || !!resizing.current);
    };
    const onIn = (e) => {
      if (!isField(e.target)) return;
      set(true);
      if (!document.hasFocus()) invoke("focus_window");
    };
    const onOut = () => setTimeout(() => set(isField(document.activeElement) && document.hasFocus()), 0);
    const onBlur = () => set(false);
    document.addEventListener("focusin", onIn);
    document.addEventListener("focusout", onOut);
    window.addEventListener("blur", onBlur);
    return () => {
      document.removeEventListener("focusin", onIn);
      document.removeEventListener("focusout", onOut);
      window.removeEventListener("blur", onBlur);
    };
  }, []);

  const els = useRef(new Map());
  useHitArea(() => [
    ...(desktop ? [] : [...els.current.values()].map((el) => el.getBoundingClientRect())),
    ...[...extraHits].map((el) => el.getBoundingClientRect()),
  ]);

  const save = useCallback(
    (next) => {
      invoke("save_config", { config: { ...config, widgets: { ...cfg, items: next } } });
    },
    [config, cfg]
  );

  const ctx = useMemo(
    () => ({
      preview: false,
      update: (id, patch) =>
        setItems((list) => {
          const next = list.map((it) => (it.id === id ? { ...it, opts: { ...(it.opts ?? {}), ...patch } } : it));
          save(next);
          return next;
        }),
      remove: (id) =>
        setItems((list) => {
          const next = list.filter((it) => it.id !== id);
          save(next);
          return next;
        }),
    }),
    [save]
  );

  const onPointerDown = (e, item) => {
    if (e.button !== 0 || e.target.closest("button, textarea, input, select, a, [data-resize], [data-nodrag]")) return;
    dragging.current = { id: item.id, sx: e.clientX, sy: e.clientY, ox: item.x, oy: item.y, moved: false };
    e.currentTarget.setPointerCapture(e.pointerId);
  };
  const onPointerMove = (e) => {
    const d = dragging.current;
    if (!d) return;
    const dx = e.clientX - d.sx;
    const dy = e.clientY - d.sy;
    if (!d.moved && Math.hypot(dx, dy) < 4) return;
    if (!d.moved) {
      d.moved = true;
      setHitPinned(true);
    }
    setItems((list) =>
      list.map((it) => {
        if (it.id !== d.id) return it;
        const [w0, h0] = sizeOf(it.kind, it);
        const k = scaleOf(it);
        const ins = workArea();
        return {
          ...it,
          x: Math.max(ins.left, Math.min(window.innerWidth - ins.right - w0 * k, d.ox + dx)),
          y: Math.max(ins.top, Math.min(window.innerHeight - ins.bottom - h0 * k, d.oy + dy)),
        };
      })
    );
  };
  const onPointerUp = () => {
    const d = dragging.current;
    dragging.current = null;
    if (!d?.moved) return;
    setHitPinned(editingRef.current);
    setItems((list) => {
      const next = list.map((it) => (it.id === d.id ? { ...it, x: Math.round(it.x / SNAP) * SNAP, y: Math.round(it.y / SNAP) * SNAP } : it));
      save(next);
      return next;
    });
  };

  // Resize: drag the bottom-right corner. Everything inside grows or shrinks with it.
  const onResizeDown = (e, item) => {
    if (e.button !== 0) return;
    e.stopPropagation();
    const [w, h] = sizeOf(item.kind, item);
    resizing.current = { id: item.id, sx: e.clientX, sy: e.clientY, k0: scaleOf(item), w, h };
    e.currentTarget.setPointerCapture(e.pointerId);
    setHitPinned(true);
  };
  const onResizeMove = (e) => {
    const r = resizing.current;
    if (!r) return;
    const dx = e.clientX - r.sx;
    const dy = e.clientY - r.sy;
    const k = Math.min(2.2, Math.max(0.6, (r.k0 * r.w + dx) / r.w / 2 + (r.k0 * r.h + dy) / r.h / 2));
    setItems((list) => list.map((it) => (it.id === r.id ? { ...it, opts: { ...(it.opts ?? {}), scale: k } } : it)));
  };
  const onResizeUp = () => {
    const r = resizing.current;
    resizing.current = null;
    if (!r) return;
    setHitPinned(editingRef.current);
    setItems((list) => {
      const next = list.map((it) =>
        it.id === r.id ? { ...it, opts: { ...(it.opts ?? {}), scale: Math.round(scaleOf(it) * 20) / 20 } } : it
      );
      save(next);
      return next;
    });
  };

  return (
    <WidgetCtx.Provider value={ctx}>
      <div className="pointer-events-none fixed inset-0">
        <AnimatePresence>
          {desktop && (
            <Guard key="desktop" name="desktop player">
              <DesktopPlayer item={desktop} config={config} />
            </Guard>
          )}
        </AnimatePresence>
        {!desktop &&
          items.map((item, i) => {
            if (!WIDGET_KINDS[item.kind]) return null;
            const [w, h] = sizeOf(item.kind, item);
            const k = scaleOf(item);
            const isDragged = dragging.current?.id === item.id && dragging.current.moved;
            const isResized = resizing.current?.id === item.id;
            return (
              <motion.div
                key={item.id}
                ref={(el) => (el ? els.current.set(item.id, el) : els.current.delete(item.id))}
                className="group/w pointer-events-auto absolute overflow-hidden text-black shadow-[0_10px_34px_-10px_rgb(0_0_0/0.45)] ring-1 ring-black/5 dark:text-white dark:ring-white/10"
                style={{ left: item.x, top: item.y, width: w * k, height: h * k, borderRadius: 24 * k }}
                initial={{ opacity: 0, scale: 0.85, y: 12 }}
                animate={{ opacity: 1, scale: isDragged ? 1.04 : 1, y: 0 }}
                transition={{ type: "spring", stiffness: 380, damping: 30, delay: isDragged || isResized ? 0 : i * 0.04 }}
                whileHover={{ scale: isDragged ? 1.04 : isResized || editing ? 1 : 1.015 }}
                onPointerDown={(e) => onPointerDown(e, item)}
                onPointerMove={onPointerMove}
                onPointerUp={onPointerUp}
                onContextMenu={(e) => {
                  if (e.target.closest("textarea, input")) return;
                  e.preventDefault();
                  invoke("widget_menu", { id: item.id });
                }}
              >
                <div className="absolute left-0 top-0 origin-top-left" style={{ width: w, height: h, transform: k === 1 ? undefined : `scale(${k})` }}>
                  <WidgetFace item={item} config={config} />
                </div>
                <div
                  data-resize
                  title="Drag to resize"
                  onPointerDown={(e) => onResizeDown(e, item)}
                  onPointerMove={onResizeMove}
                  onPointerUp={onResizeUp}
                  className="absolute bottom-0 right-0 z-30 h-6 w-6 cursor-nwse-resize opacity-0 transition-opacity group-hover/w:opacity-100"
                >
                  <svg viewBox="0 0 24 24" className="absolute bottom-[5px] right-[5px] h-3 w-3 text-white drop-shadow-[0_0_2px_rgb(0_0_0/0.6)]">
                    <path d="M20 8 L8 20 M20 14 L14 20" stroke="currentColor" strokeWidth="2.6" strokeLinecap="round" fill="none" />
                  </svg>
                </div>
              </motion.div>
            );
          })}
      </div>
    </WidgetCtx.Provider>
  );
}
