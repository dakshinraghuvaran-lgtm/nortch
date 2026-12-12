import { useEffect, useLayoutEffect, useRef, useState } from "react";
import { AnimatePresence, motion, useAnimationControls } from "framer-motion";
import { MicVocal } from "lucide-react";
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

/** The small island while a song with synced lyrics plays: art · the line being sung · waveform. */
export function CompactLyrics({ media, lyrics }) {
  const intro = lyrics.index < 0 || !lyrics.line;
  return (
    <div className="flex h-full items-center gap-2.5 pl-[6px] pr-3.5 text-white">
      <Art url={media.artUrl} trackKey={trackKey(media)} size={26} radius={8} playing={media.playing} compact />
      <div className="relative h-full min-w-0 flex-1 overflow-hidden">
        <AnimatePresence mode="popLayout" initial={false}>
          <motion.div
            key={`${trackKey(media)}#${intro ? "intro" : lyrics.index}`}
            className="absolute inset-0 flex items-center"
            initial={{ y: 16, opacity: 0, filter: "blur(4px)" }}
            animate={{ y: 0, opacity: 1, filter: "blur(0px)" }}
            exit={{ y: -16, opacity: 0, filter: "blur(4px)" }}
            transition={{ type: "spring", stiffness: 260, damping: 26 }}
          >
            {intro ? (
              <span className="truncate text-[12px] font-medium text-white/70">
                {media.title}
                {media.artist ? ` · ${media.artist}` : ""}
              </span>
            ) : (
              <span dir="auto" className={`truncate font-semibold ${lyrics.line.length > 42 ? "text-[11.5px]" : "text-[13px]"}`}>
                {lyrics.line}
              </span>
            )}
          </motion.div>
        </AnimatePresence>
      </div>
      <Waveform playing={media.playing} color="#ffffff" height={13} bars={4} />
    </div>
  );
}

/**
 * The open island with lyrics: album art, song name and the words, scrolling
 * along with the song (the line being sung is bright, the rest fade back).
 * Click a line to jump there.
 */
export function LyricsPanel({ media, lyrics, onHold, onClassic }) {
  return (
    <div className="flex h-full flex-col px-5 pt-4 text-white">
      <div className="flex items-center gap-3">
        <button
          onClick={media.openSource}
          title={`Open ${media.source || "the app that's playing"}`}
          className="shrink-0 rounded-[12px] transition-transform active:scale-95"
        >
          <Art url={media.artUrl} trackKey={trackKey(media)} size={48} radius={12} playing={media.playing} />
        </button>
        <button onClick={media.openSource} className="min-w-0 flex-1 text-left" title={`Open ${media.source || "the app that's playing"}`}>
          <AnimatePresence mode="popLayout" initial={false}>
            <motion.div key={trackKey(media)} initial={{ opacity: 0, y: 8 }} animate={{ opacity: 1, y: 0 }} exit={{ opacity: 0, y: -8 }} transition={SPRING}>
              <Marquee className="text-[15px] font-bold leading-tight">{media.title}</Marquee>
              <Marquee className="mt-0.5 text-[12.5px] text-white/70">{media.artist || media.album || media.source}</Marquee>
            </motion.div>
          </AnimatePresence>
        </button>
        <div className="flex shrink-0 items-center gap-1">
          <SkipButton dir={-1} onClick={media.previous} label="Previous" small />
          <motion.button
            onClick={media.toggle}
            aria-label={media.playing ? "Pause" : "Play"}
            whileHover={{ scale: 1.06 }}
            whileTap={{ scale: 0.86 }}
            transition={SPRING}
            className="grid h-9 w-9 place-items-center rounded-full bg-white/20"
          >
            <PlayPause playing={media.playing} size={22} />
          </motion.button>
          <SkipButton dir={1} onClick={media.next} label="Next" small />
          <motion.button
            onClick={onClassic}
            whileHover={{ scale: 1.08 }}
            whileTap={{ scale: 0.9 }}
            title="Hide lyrics"
            className="ml-1 grid h-8 w-8 place-items-center rounded-full bg-white text-black/80"
          >
            <MicVocal size={15} strokeWidth={2.3} />
          </motion.button>
        </div>
      </div>

      {lyrics.synced ? (
        <SyncedLines media={media} lyrics={lyrics} />
      ) : (
        <div
          onWheel={(e) => e.stopPropagation()}
          className="mt-2 h-[136px] overflow-y-auto pr-1 text-[14px] font-semibold leading-relaxed text-white/85 [mask-image:linear-gradient(transparent,#000_10%,#000_88%,transparent)] [scrollbar-width:none]"
        >
          <div dir="auto" className="whitespace-pre-line py-2">
            {lyrics.plain}
          </div>
        </div>
      )}

      <Scrubber media={media} fill="#ffffff" onHold={onHold} onDark compact />
    </div>
  );
}

function SyncedLines({ media, lyrics }) {
  const box = useRef(null);
  const refs = useRef([]);
  const [y, setY] = useState(0);
  const { lines, index } = lyrics;
  const key = trackKey(media);

  useLayoutEffect(() => {
    const b = box.current;
    const el = refs.current[Math.max(0, index)];
    if (!b || !el) return;
    // The line being sung sits a bit above the middle, like Apple Music.
    setY(Math.round(b.clientHeight * 0.36 - el.offsetTop - el.offsetHeight / 2));
  }, [index, key, lines.length]);

  return (
    <div
      ref={box}
      className="relative mt-2 h-[136px] overflow-hidden [mask-image:linear-gradient(transparent,#000_18%,#000_80%,transparent)]"
    >
      <motion.div
        key={key}
        initial={{ opacity: 0, y: y + 30 }}
        animate={{ opacity: 1, y }}
        transition={{ y: { type: "spring", stiffness: 110, damping: 20, mass: 0.9 }, opacity: { duration: 0.35 } }}
      >
        {lines.map((l, i) => {
          const d = i - index;
          const current = d === 0;
          return (
            <motion.div
              key={i}
              ref={(el) => (refs.current[i] = el)}
              dir="auto"
              onClick={() => media.canSeek && media.seek(l.t)}
              className={`origin-left py-[5px] font-bold leading-snug ${media.canSeek ? "cursor-pointer" : ""} ${
                l.text.length > 60 ? "text-[15px]" : "text-[17.5px]"
              }`}
              animate={{
                opacity: current ? 1 : d > 0 ? Math.max(0.28, 0.55 - (d - 1) * 0.1) : 0.32,
                scale: current ? 1 : 0.94,
                filter: current || Math.abs(d) <= 1 ? "blur(0px)" : "blur(1.2px)",
              }}
              transition={{ type: "spring", stiffness: 200, damping: 24 }}
            >
              {l.text || <span className="tracking-[0.3em] opacity-80">♪ ♪ ♪</span>}
            </motion.div>
          );
        })}
      </motion.div>
    </div>
  );
}

/* ---------------- expanded ---------------- */

export function MediaPanel({ media, accent, onHold, onLyrics = null }) {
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
        {onLyrics ? (
          <motion.button
            onClick={onLyrics}
            whileHover={{ scale: 1.08 }}
            whileTap={{ scale: 0.9 }}
            title="Show lyrics"
            className="grid h-9 w-9 shrink-0 place-items-center rounded-full bg-black/[0.06] dark:bg-white/[0.12]"
            style={{ color: accent ?? undefined }}
          >
            <MicVocal size={17} strokeWidth={2.2} />
          </motion.button>
        ) : (
          <Waveform playing={media.playing} color={accent} height={22} bars={6} />
        )}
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

function SkipButton({ dir, onClick, label, small = false }) {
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
      className={`grid place-items-center rounded-full ${small ? "h-8 w-8" : "h-10 w-10"}`}
    >
      <motion.svg animate={controls} width={small ? 19 : 26} height={small ? 19 : 26} viewBox="0 0 24 24" fill="currentColor">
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
function Scrubber({ media, fill, onHold, onDark = false, compact = false }) {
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
    <div
      className={`flex items-center gap-2.5 text-[11px] font-medium tabular-nums ${compact ? "mt-1.5" : "mt-4"} ${
        onDark ? "text-white/65" : "text-black/45 dark:text-white/45"
      }`}
    >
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
          className={`relative w-full overflow-hidden rounded-full ${onDark ? "bg-white/25" : "bg-black/10 dark:bg-white/20"}`}
          animate={{ height: hover || drag != null ? 8 : compact ? 4 : 5 }}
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
