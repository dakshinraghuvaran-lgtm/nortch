import { useEffect, useRef, useState } from "react";
import { motion } from "framer-motion";
import { ArrowBigUp, CheckCircle2, Download, ExternalLink, FolderOpen, Save, Sparkles, Sun, Volume1, Volume2, VolumeX, X } from "lucide-react";
import { assetUrl, invoke, isTauri, listenHere } from "../lib/tauri";
import { useBassPulse, useSpectrum } from "./Visualizer";

/*
 * More things the island does (Rust sends them; see hud.rs, clipboard.rs,
 * downloads.rs, updater.rs):
 *   HUD          volume / brightness / Caps Lock as a bar in the pill
 *   screenshot   a picture you just copied pops out with Save / Open
 *   downloads    a download in progress as a Live Activity; Open when done
 *   update       a new version of Nortch, one click to install
 *   beat glow    the island glows with the bass while music plays
 */

const SPRING = { type: "spring", stiffness: 420, damping: 32 };
/** Browser preview only: ?demo=volume|brightness|caps|shot|download|done|update shows that state. */
const DEMO = !isTauri ? new URLSearchParams(location.search).get("demo") : null;

/* ---------------- HUD ---------------- */

export function useHud(enabled) {
  const [hud, setHud] = useState(() =>
    DEMO === "volume" ? { kind: "volume", level: 0.62, on: false } : DEMO === "brightness" ? { kind: "brightness", level: 0.8 } : DEMO === "caps" ? { kind: "caps", on: true } : null
  );
  const timer = useRef(0);
  useEffect(() => {
    if (!enabled) return;
    return listenHere("hud://show", (v) => {
      if (!v) return;
      setHud({ ...v, at: Date.now() });
      clearTimeout(timer.current);
      timer.current = setTimeout(() => setHud(null), 1600);
    });
  }, [enabled]);
  return hud;
}

export function HudView({ hud }) {
  if (hud.kind === "caps") {
    return (
      <div className="flex h-full items-center justify-between px-3.5">
        <span className="flex items-center gap-2 text-[13px] font-semibold">
          <ArrowBigUp size={17} strokeWidth={2.2} className={hud.on ? "text-[#30d158]" : "opacity-60"} fill={hud.on ? "currentColor" : "none"} />
          Caps Lock
        </span>
        <span className={`text-[12.5px] font-semibold ${hud.on ? "text-[#30d158]" : "opacity-60"}`}>{hud.on ? "On" : "Off"}</span>
      </div>
    );
  }
  const muted = hud.kind === "volume" && hud.on;
  const level = muted ? 0 : Math.max(0, Math.min(1, hud.level));
  const Icon = hud.kind === "brightness" ? Sun : muted || level === 0 ? VolumeX : level < 0.5 ? Volume1 : Volume2;
  return (
    <div className="flex h-full items-center gap-3 px-3.5">
      <Icon size={17} strokeWidth={2.3} className={hud.kind === "brightness" ? "text-[#ffd60a]" : ""} />
      <div className="relative h-[6px] flex-1 overflow-hidden rounded-full bg-current/20">
        <motion.div
          className={`absolute inset-y-0 left-0 rounded-full ${hud.kind === "brightness" ? "bg-[#ffd60a]" : "bg-current"}`}
          initial={false}
          animate={{ width: `${level * 100}%` }}
          transition={{ type: "spring", stiffness: 500, damping: 40 }}
        />
      </div>
      <span className="w-8 text-right text-[12px] font-semibold tabular-nums opacity-80">{muted ? "Mute" : Math.round(level * 100)}</span>
    </div>
  );
}

/* ---------------- screenshot ---------------- */

export function useShot(enabled) {
  const [shot, setShot] = useState(() => (DEMO === "shot" ? { version: 1, width: 1920, height: 1080, url: "/app-icon.png", at: Date.now() + 1e9 } : null));
  useEffect(() => {
    if (!enabled) return;
    return listenHere("shot://new", (v) => v && setShot({ ...v, url: assetUrl(`/shot?v=${v.version}`), at: Date.now() }));
  }, [enabled]);
  return [shot, setShot];
}

async function toPng(url) {
  const img = new Image();
  img.crossOrigin = "anonymous";
  img.src = url;
  await img.decode();
  const c = document.createElement("canvas");
  c.width = img.naturalWidth;
  c.height = img.naturalHeight;
  c.getContext("2d").drawImage(img, 0, 0);
  return c.toDataURL("image/png");
}

export function ShotCard({ shot, onDone }) {
  const [saved, setSaved] = useState(null);
  const [busy, setBusy] = useState(false);
  const hover = useRef(false);
  // Goes away by itself unless you're pointing at it.
  useEffect(() => {
    const t = setInterval(() => !hover.current && Date.now() - shot.at > 7000 && onDone(), 500);
    return () => clearInterval(t);
  }, [shot, onDone]);
  const save = async () => {
    if (saved || busy) return saved;
    setBusy(true);
    try {
      const path = await invoke("save_screenshot", { data: await toPng(shot.url) });
      setSaved(path);
      return path;
    } catch {
      return null;
    } finally {
      setBusy(false);
    }
  };
  const ratio = shot.width / Math.max(1, shot.height);
  return (
    <div className="flex h-full items-center gap-3 px-3" onPointerEnter={() => (hover.current = true)} onPointerLeave={() => (hover.current = false)}>
      <motion.img
        src={shot.url}
        alt=""
        draggable={false}
        className="h-[84px] shrink-0 rounded-[12px] object-cover shadow-lg ring-1 ring-white/15"
        style={{ width: Math.min(150, Math.max(64, 84 * ratio)) }}
        initial={{ scale: 1.6, rotate: -6, opacity: 0 }}
        animate={{ scale: 1, rotate: 0, opacity: 1 }}
        transition={{ type: "spring", stiffness: 260, damping: 20 }}
      />
      <div className="min-w-0 flex-1">
        <div className="text-[13px] font-semibold">{saved ? "Saved to Screenshots" : "Screenshot copied"}</div>
        <div className="truncate text-[11.5px] opacity-60">
          {shot.width} × {shot.height} · ready to paste
        </div>
        <div className="mt-2 flex gap-1.5">
          <Pill onClick={save} Icon={saved ? CheckCircle2 : Save} label={busy ? "Saving…" : saved ? "Saved" : "Save"} />
          <Pill
            onClick={async () => {
              const p = saved ?? (await save());
              if (p) invoke("shelf_open", { path: p });
            }}
            Icon={ExternalLink}
            label="Open"
          />
          <Pill onClick={onDone} Icon={X} label="" />
        </div>
      </div>
    </div>
  );
}

function Pill({ onClick, Icon, label }) {
  return (
    <motion.button
      onClick={onClick}
      whileTap={{ scale: 0.9 }}
      className={`flex h-7 items-center gap-1 rounded-full bg-current/15 text-[11.5px] font-semibold transition hover:bg-current/25 ${label ? "px-2.5" : "w-7 justify-center"}`}
    >
      <Icon size={13} strokeWidth={2.4} />
      {label}
    </motion.button>
  );
}

/* ---------------- downloads ---------------- */

const mb = (b) => (b >= 1e9 ? `${(b / 1e9).toFixed(2)} GB` : b >= 1e6 ? `${(b / 1e6).toFixed(1)} MB` : `${Math.max(1, Math.round(b / 1e3))} KB`);

export function useDownloads(enabled) {
  const [active, setActive] = useState(() => (DEMO === "download" ? [{ name: "Leo (Original Motion Picture Soundtrack).zip", bytes: 48_200_000, speed: 3_400_000 }] : []));
  const [done, setDone] = useState(() => (DEMO === "done" ? { name: "Nortch_2.3.0_x64-setup.exe", path: "C:/x", bytes: 2_830_000, at: Date.now() + 1e9 } : null));
  useEffect(() => {
    if (!enabled) return;
    return listenHere("download://update", (v) => {
      if (!v) return;
      setActive(v.active ?? []);
      if (v.done) setDone({ ...v.done, at: Date.now() });
    });
  }, [enabled]);
  return { active, done, clearDone: () => setDone(null) };
}

export function CompactDownload({ active }) {
  const d = active[0];
  const more = active.length - 1;
  return (
    <div className="flex h-full items-center gap-2 px-3 text-sys-blue dark:text-sys-blue-dark">
      <motion.span animate={{ y: [-2, 2, -2] }} transition={{ duration: 1.1, repeat: Infinity, ease: "easeInOut" }}>
        <Download size={14} strokeWidth={2.6} />
      </motion.span>
      <span className="min-w-0 flex-1 truncate text-[12px] font-semibold text-black/80 dark:text-white/85">
        {d.name}
        {more > 0 ? ` +${more}` : ""}
      </span>
      <span className="shrink-0 text-[11.5px] font-semibold tabular-nums">{d.speed > 0 ? `${mb(d.speed)}/s` : mb(d.bytes)}</span>
    </div>
  );
}

export function DoneCard({ done, onDone }) {
  const hover = useRef(false);
  useEffect(() => {
    const t = setInterval(() => !hover.current && Date.now() - done.at > 6500 && onDone(), 500);
    return () => clearInterval(t);
  }, [done, onDone]);
  return (
    <div className="flex h-full items-center gap-3 px-4" onPointerEnter={() => (hover.current = true)} onPointerLeave={() => (hover.current = false)}>
      <motion.div className="grid h-11 w-11 shrink-0 place-items-center rounded-full bg-[#30d158]/20 text-[#30d158]" initial={{ scale: 0.3 }} animate={{ scale: 1 }} transition={SPRING}>
        <CheckCircle2 size={24} strokeWidth={2.2} />
      </motion.div>
      <div className="min-w-0 flex-1">
        <div className="text-[12.5px] font-semibold text-[#30d158]">Downloaded · {mb(done.bytes)}</div>
        <div className="truncate text-[14px] font-semibold leading-tight">{done.name}</div>
      </div>
      <Pill onClick={() => (invoke("shelf_open", { path: done.path }), onDone())} Icon={ExternalLink} label="Open" />
      <Pill onClick={() => (invoke("shelf_reveal", { path: done.path }), onDone())} Icon={FolderOpen} label="" />
    </div>
  );
}

/* ---------------- update ---------------- */

export function useUpdate() {
  const [info, setInfo] = useState(() => (DEMO === "update" ? { version: "2.3.0", url: "", at: Date.now() + 1e9 } : null));
  useEffect(() => listenHere("update://available", (v) => v && setInfo({ ...v, at: Date.now() })), []);
  return [info, setInfo];
}

export function UpdateCard({ info, onDone }) {
  const [state, setState] = useState("idle");
  const hover = useRef(false);
  useEffect(() => {
    const t = setInterval(() => state === "idle" && !hover.current && Date.now() - info.at > 12_000 && onDone(), 500);
    return () => clearInterval(t);
  }, [info, onDone, state]);
  const go = async () => {
    setState("working");
    try {
      await invoke("install_update", { url: info.url });
    } catch (e) {
      setState(String(e || "Couldn't update"));
    }
  };
  return (
    <div className="flex h-full items-center gap-3 px-4" onPointerEnter={() => (hover.current = true)} onPointerLeave={() => (hover.current = false)}>
      <motion.div className="grid h-11 w-11 shrink-0 place-items-center rounded-full bg-sys-blue/20 text-sys-blue dark:text-sys-blue-dark" initial={{ scale: 0.3, rotate: -30 }} animate={{ scale: 1, rotate: 0 }} transition={SPRING}>
        <Sparkles size={22} strokeWidth={2.2} />
      </motion.div>
      <div className="min-w-0 flex-1">
        <div className="text-[12.5px] font-semibold text-sys-blue dark:text-sys-blue-dark">Update available</div>
        <div className="truncate text-[14px] font-semibold leading-tight">
          {state === "working" ? "Downloading… Nortch will reopen" : state === "idle" ? `Nortch ${info.version}` : state}
        </div>
      </div>
      {state === "idle" && (
        <>
          <motion.button onClick={go} whileTap={{ scale: 0.92 }} className="h-8 rounded-full bg-sys-blue px-3.5 text-[12.5px] font-semibold text-white dark:bg-sys-blue-dark">
            Update
          </motion.button>
          <Pill onClick={onDone} Icon={X} label="" />
        </>
      )}
    </div>
  );
}

/* ---------------- beat glow ---------------- */

/** A soft glow around the island that throbs with the bass (behind the pill). */
export function BeatGlow({ on, rgb, radius = 20 }) {
  const spec = useSpectrum(on && isTauri);
  const ref = useRef(null);
  useBassPulse(spec, ref, (el, b) => {
    el.style.opacity = String(Math.min(0.9, b * 1.1));
    el.style.transform = `scale(${1 + b * 0.12}, ${1 + b * 0.35})`;
  });
  if (!on) return null;
  const c = rgb ? `${rgb[0]} ${rgb[1]} ${rgb[2]}` : "255 255 255";
  return (
    <div
      ref={ref}
      aria-hidden
      className="pointer-events-none absolute inset-0 opacity-0"
      style={{ borderRadius: radius, boxShadow: `0 0 22px 6px rgb(${c} / 0.55), 0 0 46px 14px rgb(${c} / 0.25)`, transition: "border-radius 0.3s" }}
    />
  );
}
