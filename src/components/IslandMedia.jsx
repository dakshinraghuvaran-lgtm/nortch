import { useEffect, useLayoutEffect, useRef, useState } from "react";
import { AnimatePresence, motion, useAnimationControls } from "framer-motion";
import { MicVocal, PictureInPicture2 } from "lucide-react";
import { mmss } from "../hooks/useNowPlaying";
import { setHitPinned } from "../hooks/useHitArea";
import { invoke } from "../lib/tauri";
import { stamp } from "../lib/lyricsPick";
import { scriptInfo } from "../hooks/useLyrics";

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
            {lyrics.gap && (lyrics.intro || !lyrics.line) ? (
              <span className="flex min-w-0 items-center gap-2.5">
                <Dots progress={lyrics.gap.progress} size={6} />
                <span className="truncate text-[12px] font-medium text-white/65">
                  {lyrics.intro ? `${media.title}${media.artist ? ` · ${media.artist}` : ""}` : ""}
                </span>
              </span>
            ) : intro ? (
              <span className="truncate text-[12px] font-medium text-white/70">
                {media.title}
                {media.artist ? ` · ${media.artist}` : ""}
              </span>
            ) : (
              <span className="min-w-0 truncate">
                <span
                  dir="auto"
                  className={`lyric-fill font-semibold ${lyrics.line.length > 42 ? "text-[11.5px]" : "text-[13px]"}`}
                  style={{ "--p": `${Math.round(lyrics.progress * 100)}%` }}
                >
                  {lyrics.line}
                </span>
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
export function LyricsPanel({ media, lyrics, onHold, onClassic, onScript, onFloat, floating = false, look = "nortch" }) {
  // "" | "match" (click the line being sung) | "tap" (time the words yourself)
  const [mode, setMode] = useState("");
  const key = trackKey(media);
  useEffect(() => setMode(""), [key, lyrics.synced]);
  useEffect(() => {
    if (mode !== "tap") return;
    onHold?.(true); // stays open until every line is timed
    return () => onHold?.(false);
  }, [mode]); // eslint-disable-line react-hooks/exhaustive-deps
  if (mode === "tap") return <TapTimings media={media} lyrics={lyrics} onDone={() => setMode("")} />;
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
          {lyrics.modes?.length > 1 && onScript && <ScriptButton lyrics={lyrics} onScript={onScript} />}
          {onFloat && (
            <motion.button
              onClick={onFloat}
              whileHover={{ scale: 1.08 }}
              whileTap={{ scale: 0.9 }}
              title={floating ? "Close floating lyrics" : "Floating lyrics: keep the words on top of every app"}
              className={`ml-1 grid h-8 w-8 place-items-center rounded-full ${floating ? "bg-white text-black/80" : "bg-white/20 text-white"}`}
            >
              <PictureInPicture2 size={15} strokeWidth={2.3} />
            </motion.button>
          )}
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

      <div className="group relative">
        {lyrics.synced ? (
          <SyncedLines
            media={media}
            lyrics={lyrics}
            look={look}
            onPick={
              mode === "match"
                ? (l) => {
                    lyrics.match(l.t);
                    setMode("");
                  }
                : null
            }
          />
        ) : (
          <PlainLines media={media} text={lyrics.plain} />
        )}
        <LyricsTiming lyrics={lyrics} matching={mode === "match"} onMatch={() => setMode((m) => (m ? "" : "match"))} onTap={() => setMode("tap")} />
      </div>

      <Scrubber media={media} fill="#ffffff" onHold={onHold} onDark compact wavy={look === "echo"} />
    </div>
  );
}

/** Words without timings: they move along with the song (until you scroll them yourself). */
function PlainLines({ media, text }) {
  const box = useRef(null);
  const byHand = useRef(false);
  const f = media.durationMs > 0 ? Math.min(1, media.positionMs / media.durationMs) : 0;
  useEffect(() => {
    byHand.current = false;
  }, [text]);
  useEffect(() => {
    const b = box.current;
    if (b && !byHand.current) b.scrollTo({ top: f * b.scrollHeight - b.clientHeight / 2, behavior: "smooth" });
  }, [Math.round(f * 100), text]); // eslint-disable-line react-hooks/exhaustive-deps
  return (
    <div
      ref={box}
      onWheel={(e) => {
        e.stopPropagation();
        byHand.current = true;
      }}
      className="mt-2 h-[136px] overflow-y-auto pr-1 text-[14px] font-semibold leading-relaxed text-white/85 [mask-image:linear-gradient(transparent,#000_10%,#000_88%,transparent)] [scrollbar-width:none]"
    >
      <div dir="auto" className="whitespace-pre-line py-2">
        {text}
      </div>
    </div>
  );
}

/** In the corner of the lyrics: move them earlier or later, line them up, or time them yourself. */
function LyricsTiming({ lyrics, matching, onMatch, onTap }) {
  const b = "rounded-full px-2 py-[3px] hover:bg-white/20";
  const pill = "absolute bottom-0 right-0 flex items-center gap-0.5 rounded-full bg-black/45 p-0.5 text-[11px] font-semibold text-white/90 backdrop-blur-md transition-opacity";
  if (!lyrics.synced) {
    return lyrics.rows.length > 1 ? (
      <div className={pill}>
        <button className={b} onClick={onTap} title="Nobody has timings for this song yet. Make them once by tapping along.">
          Add timings
        </button>
      </div>
    ) : null;
  }
  if (matching) {
    return (
      <div className={pill}>
        <span className="pl-2">Click the line you hear now</span>
        <button className={b} onClick={onMatch}>
          Cancel
        </button>
      </div>
    );
  }
  const o = lyrics.offset ?? 0;
  return (
    <div className={`${pill} ${lyrics.rough ? "" : "opacity-0 focus-within:opacity-100 group-hover:opacity-100"}`}>
      <button className={b} onClick={() => lyrics.nudge(-500)} title="Lyrics are early: show them later">
        ‹
      </button>
      <button className={`${b} tabular-nums`} onClick={lyrics.resetOffset} title="Lyrics timing for this song (click to reset)">
        {o ? `${o > 0 ? "+" : "−"}${(Math.abs(o) / 1000).toFixed(1)}s` : "Timing"}
      </button>
      <button className={b} onClick={() => lyrics.nudge(500)} title="Lyrics are late: show them earlier">
        ›
      </button>
      <button className={b} onClick={onMatch} title="Line the words up with the song: click the line you hear">
        Match
      </button>
    </div>
  );
}

/** Time the words yourself: click when each line starts. Saved for this song on this PC. */
function TapTimings({ media, lyrics, onDone }) {
  // (The words as they are now: they don't change while you're at it.)
  const [rows] = useState(lyrics.rows);
  const [times, setTimes] = useState([]);
  const [problem, setProblem] = useState("");
  const n = times.length;
  const tap = () => {
    if (!media.playing || n >= rows.length) return;
    const t = Math.max(media.positionNow?.() ?? media.positionMs, n ? times[n - 1] + 10 : 0);
    const next = [...times, t];
    setTimes(next);
    if (next.length === rows.length) {
      lyrics.resetOffset();
      invoke("lyrics_fix", { action: "paste", text: rows.map((r, i) => `[${stamp(next[i])}]${r.text}`).join("\n") }, "Couldn't save the timings.").then((p) =>
        p ? setProblem(p) : onDone()
      );
    }
  };
  const back = () => {
    const left = times.slice(0, -1);
    setTimes(left);
    setProblem("");
    if (media.canSeek) media.seek(Math.max(0, (left.at(-1) ?? 0) - 1500));
  };
  const b = "h-8 shrink-0 rounded-full bg-white/20 px-3 text-[12px] font-semibold hover:bg-white/30 disabled:opacity-40";
  return (
    <div className="flex h-full flex-col px-5 pb-[50px] pt-4 text-white">
      <div className="flex items-center gap-2">
        <div className="min-w-0 flex-1">
          <div className="truncate text-[14px] font-bold">Click when each line starts</div>
          <div className="truncate text-[12px] text-white/70">{problem || (media.playing ? `${n} of ${rows.length} lines` : "Play the song first")}</div>
        </div>
        {media.canSeek && n === 0 && (
          <button className={b} onClick={() => media.seek(0)}>
            From the start
          </button>
        )}
        {!media.playing && (
          <button className={b} onClick={media.toggle}>
            Play
          </button>
        )}
        <button className={b} disabled={!n} onClick={back}>
          Undo
        </button>
        <button className={b} onClick={onDone}>
          Cancel
        </button>
      </div>
      <button onPointerDown={(e) => e.button === 0 && tap()} className="mt-3 min-h-0 flex-1 overflow-hidden rounded-[18px] bg-white/10 px-4 text-left transition-colors active:bg-white/25">
        <div dir="auto" className="truncate text-[13px] font-semibold text-white/45">
          {n ? rows[n - 1].show : " "}
        </div>
        <div dir="auto" className="my-1.5 line-clamp-2 text-[19px] font-bold leading-snug">
          {rows[n]?.show ?? "Done"}
        </div>
        <div dir="auto" className="truncate text-[13px] font-semibold text-white/45">
          {rows[n + 1]?.show ?? " "}
        </div>
      </button>
    </div>
  );
}

/** Lyrics letters: English letters → Tamil + English → the song's own letters → both lines. */
export function ScriptButton({ lyrics, onScript, className = "ml-1 h-8 min-w-8 bg-white/20 text-[12.5px]" }) {
  const modes = lyrics.modes ?? [];
  const at = Math.max(0, modes.indexOf(lyrics.script));
  const next = modes[(at + 1) % modes.length];
  return (
    <motion.button
      onClick={() => onScript(next)}
      whileHover={{ scale: 1.08 }}
      whileTap={{ scale: 0.9 }}
      title={`Letters: ${scriptInfo(lyrics.script, lyrics.tamil)?.name ?? ""}. Click for ${scriptInfo(next, lyrics.tamil)?.name ?? ""}`}
      className={`grid place-items-center rounded-full px-1.5 font-bold ${className}`}
    >
      <AnimatePresence mode="popLayout" initial={false}>
        <motion.span
          key={lyrics.script}
          initial={{ opacity: 0, y: 6, scale: 0.8 }}
          animate={{ opacity: 1, y: 0, scale: 1 }}
          exit={{ opacity: 0, y: -6, scale: 0.8 }}
          transition={SPRING}
        >
          {scriptInfo(lyrics.script, lyrics.tamil)?.short ?? "A"}
        </motion.span>
      </AnimatePresence>
    </motion.button>
  );
}

/**
 * The lyrics, scrolling with the song. `look`: "nortch" (Apple Music-like, the line
 * being sung a little larger) or "echo" (big bold words, the rest dim and soft).
 */
export function SyncedLines({ media, lyrics, look = "nortch", className = "mt-2 h-[136px]", large = false, small = false, onPick = null }) {
  const echo = look === "echo";
  const box = useRef(null);
  const refs = useRef([]);
  const [y, setY] = useState(0);
  const key = trackKey(media);
  // A waiting row before the first line when the song has an intro.
  const introRow = lyrics.intro && lyrics.gap;
  const rows = introRow ? [{ t: 0, text: "", intro: true }, ...lyrics.lines] : lyrics.lines;
  const index = introRow ? lyrics.index + 1 : lyrics.index;

  const list = useRef(null);
  const indexRef = useRef(index);
  indexRef.current = index;
  useLayoutEffect(() => {
    // The line being sung sits a bit above the middle, like Apple Music. Measured again
    // whenever the size changes (the island is still growing when the lyrics appear, and
    // lines wrap differently as it widens).
    const measure = () => {
      const b = box.current;
      const el = refs.current[Math.max(0, indexRef.current)];
      if (b && el) setY(Math.round(b.clientHeight * 0.36 - el.offsetTop - el.offsetHeight / 2));
    };
    measure();
    const ro = new ResizeObserver(measure);
    if (box.current) ro.observe(box.current);
    if (list.current) ro.observe(list.current);
    return () => ro.disconnect();
  }, [index, key, rows.length, lyrics.script]);

  return (
    <div
      ref={box}
      className={`relative overflow-hidden [mask-image:linear-gradient(transparent,#000_18%,#000_80%,transparent)] ${className}`}
    >
      <motion.div
        ref={list}
        key={key}
        initial={{ opacity: 0, y: y + 30 }}
        animate={{ opacity: 1, y }}
        transition={{
          y: echo ? { type: "spring", stiffness: 70, damping: 16, mass: 1 } : { type: "spring", stiffness: 110, damping: 20, mass: 0.9 },
          opacity: { duration: 0.35 },
        }}
      >
        {rows.map((l, i) => {
          const d = i - index;
          const current = d === 0;
          const long = l.text.length > 60;
          const size = small
            ? long ? "text-[12.5px]" : "text-[14.5px]"
            : echo
            ? large
              ? long ? "text-[22px]" : "text-[28px]"
              : long ? "text-[17px]" : "text-[21px]"
            : large
              ? long ? "text-[19px]" : "text-[23px]"
              : long ? "text-[15px]" : "text-[17.5px]";
          return (
            <motion.div
              key={i}
              ref={(el) => (refs.current[i] = el)}
              dir="auto"
              onClick={() => !l.intro && (onPick ? onPick(l) : media.canSeek && media.seek(l.t))}
              className={`origin-left leading-snug ${small ? "py-[4px] font-extrabold" : echo ? "py-[7px] font-extrabold tracking-[-0.01em]" : "py-[5px] font-bold"} ${
                media.canSeek || onPick ? "cursor-pointer" : ""
              } ${size}`}
              animate={
                echo
                  ? {
                      opacity: current ? 1 : d > 0 ? 0.34 : 0.22,
                      scale: 1,
                      x: current ? 0 : -2,
                      filter: current ? "blur(0px)" : `blur(${Math.min(2.4, Math.abs(d) * 0.8)}px)`,
                    }
                  : {
                      opacity: current ? 1 : d > 0 ? Math.max(0.28, 0.55 - (d - 1) * 0.1) : 0.32,
                      scale: current ? 1 : 0.94,
                      filter: current || Math.abs(d) <= 1 ? "blur(0px)" : "blur(1.2px)",
                    }
              }
              transition={echo ? { type: "spring", stiffness: 120, damping: 22 } : { type: "spring", stiffness: 200, damping: 24 }}
            >
              {!l.text ? (
                <span className="inline-flex h-[24px] items-center">
                  <Dots progress={current ? lyrics.gap?.progress ?? 0 : 0} size={9} still={!current} />
                </span>
              ) : current ? (
                <span className={`lyric-fill ${echo ? "lyric-glow" : ""}`} style={{ "--p": `${Math.round(lyrics.progress * 100)}%` }}>
                  {l.text}
                </span>
              ) : (
                l.text
              )}
              {l.sub && <span className="mt-0.5 block text-[0.66em] font-semibold leading-snug opacity-75">{l.sub}</span>}
            </motion.div>
          );
        })}
      </motion.div>
    </div>
  );
}

/** Three dots that fill one by one while the music plays before the next line (like Apple Music). */
export function Dots({ progress = 0, size = 8, still = false }) {
  return (
    <motion.span
      className="inline-flex items-center"
      style={{ gap: size * 0.7 }}
      animate={still ? { scale: 1 } : { scale: [1, 1.12, 1] }}
      transition={still ? { duration: 0 } : { duration: 2.4, repeat: Infinity, ease: "easeInOut" }}
    >
      {[0, 1, 2].map((i) => {
        const f = Math.min(1, Math.max(0, progress * 3 - i));
        return (
          <span
            key={i}
            className="rounded-full bg-white transition-[opacity,transform] duration-300"
            style={{ width: size, height: size, opacity: 0.3 + f * 0.7, transform: `scale(${0.8 + f * 0.25})` }}
          />
        );
      })}
    </motion.span>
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

export function SkipButton({ dir, onClick, label, small = false }) {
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
export function Scrubber({ media, fill, onHold, onDark = false, compact = false, wavy = false }) {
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
        {wavy ? (
          // Echo-style: a gently moving wave up to where the song is, a thin line after.
          <div className="relative h-2 w-full">
            <div
              className="absolute right-0 top-1/2 h-[2px] -translate-y-1/2 rounded-full bg-white/30"
              style={{ left: `calc(${fraction * 100}% + 6px)` }}
            />
            <div
              className={`wavy-fill absolute inset-y-0 left-0 ${media.playing && drag == null ? "" : "wavy-still"} ${
                drag != null ? "" : "transition-[width] duration-200 ease-linear"
              }`}
              style={{ width: `${fraction * 100}%` }}
            />
            <motion.div
              className="absolute top-1/2 w-[4px] rounded-full bg-white shadow-[0_0_6px_rgb(255_255_255/0.5)]"
              style={{ left: `${fraction * 100}%`, x: "-50%", y: "-50%" }}
              animate={{ height: hover || drag != null ? 16 : 12 }}
              transition={SPRING}
            />
          </div>
        ) : (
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
        )}
        {canSeek && !wavy && (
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

/**
 * Echo-style moving background: the album art, blown up and blurred, slowly
 * turning in two layers so its colours flow into each other.
 */
export function FluidArt({ art, tint, playing = true }) {
  const base = tint ? `rgb(${tint.join(" ")})` : "#2c2c2e";
  const spin = (dur, dir) =>
    playing ? { rotate: dir > 0 ? [0, 360] : [360, 0], transition: { duration: dur, repeat: Infinity, ease: "linear" } } : {};
  return (
    <div className="pointer-events-none absolute inset-0 overflow-hidden rounded-[inherit]" style={{ background: base }}>
      <AnimatePresence initial={false}>
        {art && (
          <motion.div
            key={art}
            className="absolute inset-0 blur-[38px] saturate-[1.8]"
            initial={{ opacity: 0 }}
            animate={{ opacity: 1 }}
            exit={{ opacity: 0 }}
            transition={{ duration: 0.9 }}
          >
            <motion.img
              src={art}
              alt=""
              draggable={false}
              className="absolute left-[-35%] top-[-60%] aspect-square w-[110%] max-w-none rounded-full object-cover"
              animate={spin(36, 1)}
            />
            <motion.img
              src={art}
              alt=""
              draggable={false}
              className="absolute bottom-[-70%] right-[-30%] aspect-square w-[100%] max-w-none rounded-full object-cover opacity-90 mix-blend-screen"
              animate={spin(48, -1)}
            />
            <motion.img
              src={art}
              alt=""
              draggable={false}
              className="absolute left-[30%] top-[10%] aspect-square w-[55%] max-w-none rounded-full object-cover opacity-70"
              animate={spin(28, 1)}
            />
          </motion.div>
        )}
      </AnimatePresence>
      <div className="absolute inset-0 bg-gradient-to-b from-black/20 via-black/25 to-black/45" />
    </div>
  );
}

/** Text that scrolls sideways when it doesn't fit (like the Dynamic Island's track title). */
export function Marquee({ children, className = "" }) {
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
