import { useCallback, useEffect, useRef, useState } from "react";
import { motion } from "framer-motion";
import {
  Cloud,
  CloudDrizzle,
  CloudFog,
  CloudLightning,
  CloudRain,
  CloudSnow,
  CloudSun,
  MapPin,
  Moon,
  Sun,
} from "lucide-react";
import { GlassBackdrop } from "./GlassBackdrop";
import { PlayPause } from "./IslandMedia";
import { useHitArea, setHitPinned } from "../hooks/useHitArea";
import { useClock } from "../hooks/useClock";
import { useNowPlaying, mmss } from "../hooks/useNowPlaying";
import { invoke, isTauri } from "../lib/tauri";

/*
 * Desktop widgets (like macOS Sonoma's): they live on the desktop layer, so
 * app windows cover them. Drag to move (positions are saved), right-click to
 * remove, add more in Settings → Widgets.
 */

export const WIDGET_KINDS = {
  clock: { name: "Clock", w: 170, h: 170 },
  calendar: { name: "Calendar", w: 170, h: 170 },
  weather: { name: "Weather", w: 170, h: 170 },
  notes: { name: "Notes", w: 170, h: 170 },
  system: { name: "System", w: 356, h: 170 },
  music: { name: "Music", w: 356, h: 170 },
};

const SNAP = 8;

export default function Widgets({ config }) {
  const cfg = config.widgets ?? { items: [] };
  const [items, setItems] = useState(cfg.items ?? []);
  const dragging = useRef(null);
  useEffect(() => {
    if (!dragging.current) setItems(cfg.items ?? []);
  }, [cfg.items]);

  const els = useRef(new Map());
  useHitArea(() => [...els.current.values()].map((el) => el.getBoundingClientRect()));

  const save = useCallback(
    (next) => {
      invoke("save_config", { config: { ...config, widgets: { ...cfg, items: next } } });
    },
    [config, cfg]
  );

  const onPointerDown = (e, item) => {
    if (e.button !== 0 || e.target.closest("button, textarea, input, a")) return;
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
      list.map((it) =>
        it.id === d.id
          ? {
              ...it,
              x: Math.max(0, Math.min(window.innerWidth - WIDGET_KINDS[it.kind].w, d.ox + dx)),
              y: Math.max(0, Math.min(window.innerHeight - WIDGET_KINDS[it.kind].h, d.oy + dy)),
            }
          : it
      )
    );
  };
  const onPointerUp = () => {
    const d = dragging.current;
    dragging.current = null;
    if (!d?.moved) return;
    setHitPinned(false);
    setItems((list) => {
      const next = list.map((it) =>
        it.id === d.id ? { ...it, x: Math.round(it.x / SNAP) * SNAP, y: Math.round(it.y / SNAP) * SNAP } : it
      );
      save(next);
      return next;
    });
  };

  return (
    <div className="pointer-events-none fixed inset-0">
      {items.map((item) => {
        const kind = WIDGET_KINDS[item.kind];
        if (!kind) return null;
        const Body = BODIES[item.kind];
        const isDragged = dragging.current?.id === item.id && dragging.current.moved;
        return (
          <motion.div
            key={item.id}
            ref={(el) => (el ? els.current.set(item.id, el) : els.current.delete(item.id))}
            className="pointer-events-auto absolute overflow-hidden rounded-[22px] text-black shadow-[0_8px_30px_-8px_rgb(0_0_0/0.35)] dark:text-white"
            style={{ left: item.x, top: item.y, width: kind.w, height: kind.h }}
            initial={{ opacity: 0, scale: 0.9 }}
            animate={{ opacity: 1, scale: isDragged ? 1.04 : 1 }}
            transition={{ type: "spring", stiffness: 400, damping: 30 }}
            onPointerDown={(e) => onPointerDown(e, item)}
            onPointerMove={onPointerMove}
            onPointerUp={onPointerUp}
            onContextMenu={(e) => {
              if (e.target.closest("textarea")) return;
              e.preventDefault();
              invoke("widget_menu", { id: item.id });
            }}
          >
            <GlassBackdrop />
            <div className="widget-material" />
            <div className="relative h-full">
              <Body config={config} />
            </div>
          </motion.div>
        );
      })}
    </div>
  );
}

/* ================= widgets ================= */

function ClockWidget() {
  const now = useClock();
  const s = now.getSeconds();
  const m = now.getMinutes() + s / 60;
  const h = (now.getHours() % 12) + m / 60;
  const hand = (deg, len, w, cls) => (
    <line x1="50" y1="50" x2="50" y2={50 - len} strokeWidth={w} strokeLinecap="round" className={cls} transform={`rotate(${deg} 50 50)`} />
  );
  return (
    <div className="grid h-full place-items-center p-3">
      <svg viewBox="0 0 100 100" className="h-full w-full">
        <circle cx="50" cy="50" r="47" className="fill-white dark:fill-[#1c1c1e]" />
        {Array.from({ length: 12 }, (_, i) => (
          <text
            key={i}
            x={50 + 36 * Math.sin((Math.PI / 6) * (i + 1))}
            y={50 - 36 * Math.cos((Math.PI / 6) * (i + 1)) + 4}
            textAnchor="middle"
            className="fill-black/80 text-[10px] font-semibold dark:fill-white/85"
          >
            {i + 1}
          </text>
        ))}
        {hand(h * 30, 22, 3.6, "stroke-black dark:stroke-white")}
        {hand(m * 6, 33, 2.6, "stroke-black dark:stroke-white")}
        {hand(s * 6, 37, 1.2, "stroke-[#ff9500]")}
        <circle cx="50" cy="50" r="2.4" className="fill-[#ff9500]" />
      </svg>
    </div>
  );
}

function CalendarWidget() {
  const now = useClock();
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
          <span
            key={i}
            className={`mx-auto grid h-[15px] w-[15px] place-items-center rounded-full ${
              d === now.getDate() ? "bg-[#ff3b30] font-bold text-white" : ""
            }`}
          >
            {d ?? ""}
          </span>
        ))}
      </div>
    </div>
  );
}

const WEATHER = [
  [[0], "Clear", Sun],
  [[1, 2], "Partly Cloudy", CloudSun],
  [[3], "Cloudy", Cloud],
  [[45, 48], "Fog", CloudFog],
  [[51, 53, 55, 56, 57], "Drizzle", CloudDrizzle],
  [[61, 63, 65, 66, 67, 80, 81, 82], "Rain", CloudRain],
  [[71, 73, 75, 77, 85, 86], "Snow", CloudSnow],
  [[95, 96, 99], "Thunderstorm", CloudLightning],
];

function WeatherWidget({ config }) {
  const city = config.widgets?.city;
  const f = !!config.widgets?.fahrenheit;
  const [data, setData] = useState(null);
  useEffect(() => {
    if (!city) return;
    let alive = true;
    const load = async () => {
      try {
        const g = await fetch(`https://geocoding-api.open-meteo.com/v1/search?count=1&name=${encodeURIComponent(city)}`).then((r) => r.json());
        const place = g.results?.[0];
        if (!place) return alive && setData({ error: "City not found" });
        const unit = f ? "&temperature_unit=fahrenheit" : "";
        const w = await fetch(
          `https://api.open-meteo.com/v1/forecast?latitude=${place.latitude}&longitude=${place.longitude}&current=temperature_2m,weather_code,is_day&daily=temperature_2m_max,temperature_2m_min&timezone=auto&forecast_days=1${unit}`
        ).then((r) => r.json());
        if (alive) setData({ place: place.name, ...w });
      } catch {
        if (alive) setData({ error: "Offline" });
      }
    };
    load();
    const id = setInterval(load, 20 * 60_000);
    return () => {
      alive = false;
      clearInterval(id);
    };
  }, [city, f]);

  const sky = "bg-gradient-to-b from-[#3d8bfd] to-[#6fb3ff] text-white";
  if (!city || data?.error) {
    return (
      <div className={`flex h-full flex-col items-start justify-between p-4 ${sky}`}>
        <MapPin size={20} />
        <div>
          <div className="text-[14px] font-semibold">{data?.error ?? "Weather"}</div>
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
  if (!data?.current) return <div className={`h-full ${sky}`} />;
  const code = data.current.weather_code;
  const [, label, Icon0] = WEATHER.find(([codes]) => codes.includes(code)) ?? WEATHER[2];
  const Icon = code === 0 && !data.current.is_day ? Moon : Icon0;
  const night = !data.current.is_day;
  return (
    <div
      className={`flex h-full flex-col justify-between p-4 text-white ${
        night ? "bg-gradient-to-b from-[#0f1a3d] to-[#2b3a6b]" : "bg-gradient-to-b from-[#3d8bfd] to-[#6fb3ff]"
      }`}
    >
      <div>
        <div className="flex items-center gap-1 text-[13px] font-semibold">
          {data.place} <MapPin size={11} />
        </div>
        <div className="text-[40px] font-light leading-none">{Math.round(data.current.temperature_2m)}°</div>
      </div>
      <div>
        <Icon size={18} />
        <div className="mt-0.5 text-[12px] font-semibold">{label}</div>
        <div className="text-[11px] opacity-85">
          H:{Math.round(data.daily.temperature_2m_max[0])}° L:{Math.round(data.daily.temperature_2m_min[0])}°
        </div>
      </div>
    </div>
  );
}

function NotesWidget() {
  const [text, setText] = useState("");
  const timer = useRef(0);
  useEffect(() => {
    invoke("load_note", {}, localStorage.getItem("nortch.note") ?? "").then((t) => setText(t ?? ""));
  }, []);
  const onChange = (v) => {
    setText(v);
    clearTimeout(timer.current);
    timer.current = setTimeout(() => {
      if (isTauri) invoke("save_note", { text: v });
      else localStorage.setItem("nortch.note", v);
    }, 500);
  };
  return (
    <div className="flex h-full flex-col bg-[#fff7c2]/85 p-3.5 text-black dark:bg-[#3a3418]/85 dark:text-[#fff7c2]">
      <div className="text-[12px] font-bold text-[#c8a200] dark:text-[#ffd60a]">Notes</div>
      <textarea
        value={text}
        onChange={(e) => onChange(e.target.value)}
        placeholder="Write something…"
        spellCheck={false}
        className="mt-1 flex-1 resize-none bg-transparent text-[12.5px] leading-snug outline-none placeholder:text-black/35 dark:placeholder:text-white/35"
      />
    </div>
  );
}

function SystemWidget() {
  const [s, setS] = useState(null);
  useEffect(() => {
    const demo = () => ({ cpu: 18 + Math.random() * 20, memUsed: 9.2e9, memTotal: 16e9, diskFree: 210e9, diskTotal: 512e9, battery: { percent: 76, pluggedIn: true } });
    const poll = () => invoke("system_stats", {}, demo()).then((v) => v && setS(v));
    poll();
    const id = setInterval(poll, 2000);
    return () => clearInterval(id);
  }, []);
  const gb = (b) => `${(b / 1e9).toFixed(b > 100e9 ? 0 : 1)} GB`;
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
          <div className="relative grid place-items-center">
            <svg width="64" height="64" className="-rotate-90">
              <circle cx="32" cy="32" r="27" fill="none" stroke="currentColor" strokeOpacity=".12" strokeWidth="7" />
              <motion.circle
                cx="32"
                cy="32"
                r="27"
                fill="none"
                stroke={r.color}
                strokeWidth="7"
                strokeLinecap="round"
                strokeDasharray={2 * Math.PI * 27}
                initial={false}
                animate={{ strokeDashoffset: 2 * Math.PI * 27 * (1 - Math.min(1, Math.max(0, r.value))) }}
                transition={{ type: "spring", stiffness: 120, damping: 20 }}
              />
            </svg>
            <span className="absolute text-[11px] font-bold tabular-nums">{r.text}</span>
          </div>
          <span className="text-[11px] font-medium text-black/55 dark:text-white/60">{r.label}</span>
        </div>
      ))}
    </div>
  );
}

function MusicWidget() {
  const media = useNowPlaying();
  if (!media) {
    return (
      <div className="flex h-full items-center gap-4 px-5">
        <div className="grid h-[110px] w-[110px] shrink-0 place-items-center rounded-2xl bg-black/[0.06] text-[34px] dark:bg-white/[0.08]">♪</div>
        <div className="text-[13px] text-black/55 dark:text-white/55">Nothing playing. Play music in Spotify, YouTube or any app.</div>
      </div>
    );
  }
  const dur = media.durationMs;
  return (
    <div className="flex h-full items-center gap-4 p-4">
      <div className="h-[130px] w-[130px] shrink-0 overflow-hidden rounded-2xl bg-black/10 shadow-lg">
        {media.artUrl && <img src={media.artUrl} alt="" className="h-full w-full object-cover" draggable={false} />}
      </div>
      <div className="flex min-w-0 flex-1 flex-col justify-center gap-1">
        <div className="truncate text-[15px] font-semibold">{media.title}</div>
        <div className="truncate text-[12.5px] text-black/55 dark:text-white/55">{media.artist || media.source}</div>
        <div className="mt-2 h-1 overflow-hidden rounded-full bg-black/10 dark:bg-white/20">
          <div className="h-full rounded-full bg-black/60 dark:bg-white/80" style={{ width: `${dur ? (media.positionMs / dur) * 100 : 0}%` }} />
        </div>
        <div className="flex justify-between text-[10px] tabular-nums text-black/45 dark:text-white/45">
          <span>{dur ? mmss(media.positionMs) : ""}</span>
          <span>{dur ? `-${mmss(dur - media.positionMs)}` : ""}</span>
        </div>
        <div className="mt-1 flex items-center gap-5">
          <button onClick={media.previous} aria-label="Previous" className="opacity-80 hover:opacity-100">
            <svg width="20" height="20" viewBox="0 0 24 24" fill="currentColor">
              <path d="M21 6.2v11.6a.8.8 0 0 1-1.25.66L12 13.1v4.7a.8.8 0 0 1-1.25.66l-8.2-5.8a.8.8 0 0 1 0-1.32l8.2-5.8A.8.8 0 0 1 12 6.2v4.7l7.75-5.36A.8.8 0 0 1 21 6.2Z" />
            </svg>
          </button>
          <button onClick={media.toggle} aria-label="Play or pause">
            <PlayPause playing={media.playing} size={26} />
          </button>
          <button onClick={media.next} aria-label="Next" className="opacity-80 hover:opacity-100">
            <svg width="20" height="20" viewBox="0 0 24 24" fill="currentColor">
              <path d="M3 6.2v11.6a.8.8 0 0 0 1.25.66L12 13.1v4.7a.8.8 0 0 0 1.25.66l8.2-5.8a.8.8 0 0 0 0-1.32l-8.2-5.8A.8.8 0 0 0 12 6.2v4.7L4.25 5.54A.8.8 0 0 0 3 6.2Z" />
            </svg>
          </button>
        </div>
      </div>
    </div>
  );
}

const BODIES = {
  clock: ClockWidget,
  calendar: CalendarWidget,
  weather: WeatherWidget,
  notes: NotesWidget,
  system: SystemWidget,
  music: MusicWidget,
};
