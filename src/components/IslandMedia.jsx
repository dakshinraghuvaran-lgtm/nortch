import { useEffect, useLayoutEffect, useRef, useState } from "react";
import { AnimatePresence, motion, useAnimationControls } from "framer-motion";
import { mmss } from "../hooks/useNowPlaying";
import { setHitPinned } from "../hooks/useHitArea";

const SPRING = { type: "spring", stiffness: 420, damping: 32 };

/* ---------------- compact (Live Activity) ---------------- */

export function CompactMedia({ media, accent }) {
  return (
    <div className="flex h-full items-center justify-between pl-[5px] pr-3">
      <Art url={media.artUrl} trackKey={trackKey(media)} size={22} radius={6} playing={media.playing} compact />
      <Waveform playing={media.playing} color={accent} height={13} bars={5} />
    </div>
  );
}

/* ---------------- expanded ---------------- */

export function MediaPanel({ media, accent, onHold }) {
  const fill = accent ?? "currentColor";
  return (
    <div className="flex h-full flex-col px-[22px] pt-[18px]">
      <div className="flex items-center gap-3.5">
        <button
          onClick={media.openSource}
          title={`Open ${media.source || "the app that's playing"}`}
          className="shrink-0 rounded-[14px] transition-transform active:scale-95"
        >
          <Art url={media.artUrl} trackKey={trackKey(media)} size={60} radius={14} playing={media.playing} />
        </button>
        <button
          onClick={media.openSource}
          title={`Open ${media.source || "the app that's playing"}`}
          className="min-w-0 flex-1 text-left"
        >
          <AnimatePresence mode="popLayout" initial={false}>
            <motion.div
              key={trackKey(media)}
              initial={{ opacity: 0, y: 8 }}
              animate={{ opacity: 1, y: 0 }}
              exit={{ opacity: 0, y: -8 }}
              transition={SPRING}
            >
              <Marquee className="text-[15px] font-semibold leading-tight">{media.title}</Marquee>
              <Marquee className="mt-0.5 text-[13px] text-black/55 dark:text-white/55">
                {media.artist || media.album || media.source}
              </Marquee>
            </motion.div>
          </AnimatePresence>
        </button>
        <Waveform playing={media.playing} color={accent} height={22} bars={6} />
      </div>

      <Scrubber media={media} fill={fill} onHold={onHold} />

      <div className="mt-1.5 flex items-center justify-center gap-9">
        <SkipButton dir={-1} onClick={media.previous} label="Previous" />
        <motion.button
          onClick={media.toggle}
          aria-label={media.playing ? "Pause" : "Play"}
          whileHover={{ scale: 1.06 }}
          whileTap={{ scale: 0.86 }}
          transition={SPRING}
          className="grid h-12 w-12 place-items-center rounded-full bg-black/[0.06] dark:bg-white/[0.12]"
        >
          <PlayPause playing={media.playing} size={30} />
        </motion.button>
        <SkipButton dir={1} onClick={media.next} label="Next" />
      </div>
    </div>
  );
}

/* ---------------- pieces ---------------- */

export function trackKey(m) {
  return `${m?.title ?? ""}\u0001${m?.artist ?? ""}`;
}

/** Play ⇄ pause: the two pause bars morph into the two halves of the triangle. */
const SHAPES = {
  pause: ["M6.5 5 L10 5 L10 19 L6.5 19 Z", "M14 5 L17.5 5 L17.5 19 L14 19 Z"],
  play: ["M7 4.5 L12.75 8.25 L12.75 15.75 L7 19.5 Z", "M12.75 8.25 L18.75 12 L18.75 12 L12.75 15.75 Z"],
};

export function PlayPause({ playing, size = 28 }) {
  const shape = playing ? SHAPES.pause : SHAPES.play;
  return (
    <svg width={size} height={size} viewBox="0 0 24 24" className="overflow-visible">
      {shape.map((d, i) => (
        <motion.path
          key={i}
          initial={false}
          animate={{ d }}
          transition={{ type: "spring", stiffness: 520, damping: 34 }}
          fill="currentColor"
          stroke="currentColor"
          strokeWidth={1.4}
          strokeLinejoin="round"
        />
      ))}
    </svg>
  );
}

function SkipButton({ dir, onClick, label }) {
  const controls = useAnimationControls();
  return (
    <motion.button
      aria-label={label}
      onClick={() => {
        controls.start({ x: [0, dir * 7, 0], transition: { duration: 0.32, ease: [0.32, 0.72, 0, 1] } });
        onClick();
      }}
      whileHover={{ scale: 1.08 }}
      whileTap={{ scale: 0.84 }}
      transition={SPRING}
      className="grid h-10 w-10 place-items-center rounded-full"
    >
      <motion.svg animate={controls} width="26" height="26" viewBox="0 0 24 24" fill="currentColor">
        {dir > 0 ? (
          <path d="M3 6.2v11.6a.8.8 0 0 0 1.25.66L12 13.1v4.7a.8.8 0 0 0 1.25.66l8.2-5.8a.8.8 0 0 0 0-1.32l-8.2-5.8A.8.8 0 0 0 12 6.2v4.7L4.25 5.54A.8.8 0 0 0 3 6.2Z" />
        ) : (
          <path d="M21 6.2v11.6a.8.8 0 0 1-1.25.66L12 13.1v4.7a.8.8 0 0 1-1.25.66l-8.2-5.8a.8.8 0 0 1 0-1.32l8.2-5.8A.8.8 0 0 1 12 6.2v4.7l7.75-5.36A.8.8 0 0 1 21 6.2Z" />
        )}
      </motion.svg>
    </motion.button>
  );
}

/** Album art: cross-fades on track change and settles back a little while paused (like Apple Music). */
export function Art({ url, trackKey: key, size, radius, playing, compact = false }) {
  return (
    <motion.div
      className="relative shrink-0"
      style={{ width: size, height: size }}
      animate={{ scale: playing || compact ? 1 : 0.9 }}
      transition={SPRING}
    >
      <AnimatePresence initial={false}>
        <motion.div
          key={key + (url ?? "")}
          className="absolute inset-0 overflow-hidden bg-black/10 dark:bg-white/15"
          style={{ borderRadius: radius }}
          initial={{ opacity: 0, scale: 0.7, rotate: -6 }}
          animate={{ opacity: 1, scale: 1, rotate: 0 }}
          exit={{ opacity: 0, scale: 1.15 }}
          transition={{ type: "spring", stiffness: 300, damping: 26 }}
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
        </motion.div>
      </AnimatePresence>
      {!compact && (
        <motion.div
          className="pointer-events-none absolute -inset-1 -z-10 rounded-[18px] blur-md"
          animate={{ opacity: playing ? 0.55 : 0 }}
          style={{ backgroundImage: url ? `url(${url})` : undefined, backgroundSize: "cover" }}
        />
      )}
    </motion.div>
  );
}

/**
 * Lively equaliser bars. There is no audio level to read, so each bar springs
 * to a new random height a few times a second while playing — it reads as
 * "music" the way the iPhone's waveform does — and rests low when paused.
 */
export function Waveform({ playing, color, height, bars = 6 }) {
  const [levels, setLevels] = useState(() => Array.from({ length: bars }, () => 0.3));
  useEffect(() => {
    if (!playing) {
      setLevels(Array.from({ length: bars }, () => 0.22));
      return;
    }
    const tick = () =>
      setLevels((prev) =>
        prev.map((_, i) => {
          const centre = 1 - Math.abs(i - (bars - 1) / 2) / bars; // middle bars a bit taller
          return Math.min(1, 0.25 + Math.random() * 0.75 * (0.6 + centre * 0.6));
        })
      );
    tick();
    const id = setInterval(tick, 170);
    return () => clearInterval(id);
  }, [playing, bars]);

  return (
    <div className="flex items-center gap-[2.5px]" style={{ height }}>
      {levels.map((l, i) => (
        <motion.span
          key={i}
          className="w-[3px] rounded-full"
          style={{ height: "100%", background: color ?? "currentColor", originY: 0.5 }}
          animate={{ scaleY: l }}
          transition={{ type: "spring", stiffness: 380, damping: 14, mass: 0.5 }}
        />
      ))}
    </div>
  );
}

/** Progress bar: thickens on hover, shows a knob, click or drag to seek. */
function Scrubber({ media, fill, onHold }) {
  const dur = media.durationMs;
  const [drag, setDrag] = useState(null); // fraction while dragging
  const [hover, setHover] = useState(false);
  const barRef = useRef(null);
  const canSeek = media.canSeek && dur > 0;

  const fraction = drag ?? (dur > 0 ? Math.min(1, media.positionMs / dur) : 0);
  const shownPos = drag != null ? drag * dur : media.positionMs;

  const at = (e) => {
    const r = barRef.current.getBoundingClientRect();
    return Math.min(1, Math.max(0, (e.clientX - r.left) / r.width));
  };

  return (
    <div className="mt-4 flex items-center gap-2.5 text-[11px] font-medium tabular-nums text-black/45 dark:text-white/45">
      <span className="w-9">{dur > 0 ? mmss(shownPos) : "--:--"}</span>
      <div
        ref={barRef}
        className="relative flex h-4 flex-1 items-center"
        onPointerEnter={() => setHover(true)}
        onPointerLeave={() => setHover(false)}
        onPointerDown={(e) => {
          if (!canSeek) return;
          e.currentTarget.setPointerCapture(e.pointerId);
          setHitPinned(true); // keep the window clickable while dragging past its edge
          onHold?.(true);
          setDrag(at(e));
        }}
        onPointerMove={(e) => drag != null && setDrag(at(e))}
        onPointerUp={(e) => {
          if (drag == null) return;
          const f = at(e);
          setDrag(null);
          setHitPinned(false);
          onHold?.(false);
          media.seek(f * dur);
        }}
      >
        <motion.div
          className="relative w-full overflow-hidden rounded-full bg-black/10 dark:bg-white/20"
          animate={{ height: hover || drag != null ? 8 : 5 }}
          transition={SPRING}
        >
          <div
            className={`absolute inset-y-0 left-0 rounded-full ${drag != null ? "" : "transition-[width] duration-200 ease-linear"}`}
            style={{ width: `${fraction * 100}%`, background: fill }}
          />
        </motion.div>
        {canSeek && (
          <motion.div
            className="absolute top-1/2 h-3.5 w-3.5 rounded-full bg-white shadow-[0_1px_4px_rgb(0_0_0/0.35)]"
            style={{ left: `${fraction * 100}%`, x: "-50%", y: "-50%" }}
            animate={{ scale: hover || drag != null ? 1 : 0, opacity: hover || drag != null ? 1 : 0 }}
            transition={SPRING}
          />
        )}
      </div>
      <span className="w-9 text-right">{dur > 0 ? `-${mmss(dur - shownPos)}` : "--:--"}</span>
    </div>
  );
}

/** Text that scrolls sideways when it doesn't fit (like the Dynamic Island's track title). */
function Marquee({ children, className = "" }) {
  const box = useRef(null);
  const text = useRef(null);
  const [overflow, setOverflow] = useState(0);
  useLayoutEffect(() => {
    const b = box.current;
    const t = text.current;
    if (!b || !t) return;
    // Re-measure as the island springs open (it starts narrow).
    const measure = () => setOverflow(Math.max(0, Math.round(t.scrollWidth - b.clientWidth)));
    measure();
    const ro = new ResizeObserver(measure);
    ro.observe(b);
    return () => ro.disconnect();
  }, [children]);
  const speed = 28; // px per second
  return (
    <div
      ref={box}
      className={`overflow-hidden whitespace-nowrap ${className}`}
      style={
        overflow
          ? { maskImage: "linear-gradient(90deg, transparent, #000 6%, #000 94%, transparent)" }
          : undefined
      }
    >
      <motion.span
        ref={text}
        className="inline-block"
        animate={overflow ? { x: [0, 0, -overflow - 12, -overflow - 12, 0] } : { x: 0 }}
        transition={
          overflow
            ? {
                duration: (overflow + 12) / speed + 3,
                times: [0, 0.2, 0.75, 0.9, 1],
                repeat: Infinity,
                ease: "easeInOut",
              }
            : { duration: 0 }
        }
      >
        {children}
      </motion.span>
    </div>
  );
}
