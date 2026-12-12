import { useEffect, useRef, useState } from "react";
import { AnimatePresence, motion } from "framer-motion";
import { Lock, LockOpen, Palette, Rows2, SkipBack, SkipForward, X, Pause, Play } from "lucide-react";
import { FluidArt, trackKey } from "./IslandMedia";
import { paceOf } from "./MusicWidget";
import { useNowPlaying } from "../hooks/useNowPlaying";
import { lyricsScriptOf, useLyrics } from "../hooks/useLyrics";
import { useArtColor } from "../hooks/useArtColor";
import { useHitArea } from "../hooks/useHitArea";
import { invoke, isTauri, listenHere } from "../lib/tauri";

/*
 * Floating lyrics: a window that stays on top of every app, so the words are
 * there whatever you're doing. Drag it anywhere, size it from any edge (the text
 * grows and shrinks with it), pick a look, or lock it: then clicks go straight
 * through to the app underneath and only a small unlock button shows when you
 * point at it.
 */

const LOOKS = ["glass", "clear", "colour"];
const EDGES = [
  ["n", "top-0 left-3 right-3 h-[6px] cursor-n-resize"],
  ["s", "bottom-0 left-3 right-3 h-[6px] cursor-s-resize"],
  ["w", "left-0 top-3 bottom-3 w-[6px] cursor-w-resize"],
  ["e", "right-0 top-3 bottom-3 w-[6px] cursor-e-resize"],
  ["nw", "left-0 top-0 h-3 w-3 cursor-nw-resize"],
  ["ne", "right-0 top-0 h-3 w-3 cursor-ne-resize"],
  ["sw", "left-0 bottom-0 h-3 w-3 cursor-sw-resize"],
  ["se", "right-0 bottom-0 h-4 w-4 cursor-se-resize"],
];

const LINE = {
  slow: { from: { opacity: 0, y: "55%", scale: 0.86, filter: "blur(10px)" }, t: { type: "spring", stiffness: 170, damping: 20 } },
  mid: { from: { opacity: 0, y: "45%", scale: 0.92, filter: "blur(7px)" }, t: { type: "spring", stiffness: 240, damping: 24 } },
  fast: { from: { opacity: 0, y: "30%", scale: 0.97, filter: "blur(4px)" }, t: { type: "spring", stiffness: 340, damping: 30 } },
};

function useWindowSize() {
  const [size, setSize] = useState(() => [window.innerWidth, window.innerHeight]);
  useEffect(() => {
    const on = () => setSize([window.innerWidth, window.innerHeight]);
    window.addEventListener("resize", on);
    return () => window.removeEventListener("resize", on);
  }, []);
  return size;
}

/** Biggest font size (px) at which `text` fits the box in at most two lines. */
function fitSize(text, w, h, share) {
  const chars = Math.max(6, [...(text || "").trim()].length);
  const byHeight = h * share;
  const byWidth = (w * 2 * 0.92) / (chars * 0.56);
  const oneLine = (w * 0.92) / (chars * 0.56);
  // Short lines: one line, as big as the height allows. Long ones wrap to two.
  const fs = oneLine >= byHeight * 0.62 ? Math.min(byHeight, oneLine) : Math.min(byHeight * 0.56, byWidth);
  return Math.max(13, Math.min(150, fs));
}

export default function FloatingLyrics({ config }) {
  const media = useNowPlaying();
  const lyrics = useLyrics(media, true, lyricsScriptOf(config));
  const tint = useArtColor(media?.artUrl);
  const m = config.music ?? {};
  const locked = !!m.floatingLocked;
  const look = LOOKS.includes(m.floatingLook) ? m.floatingLook : "glass";
  const showNext = m.floatingNext !== false;
  const [W, H] = useWindowSize();
  const unlockRef = useRef(null);
  const [over, setOver] = useState(!isTauri);
  useEffect(() => listenHere("hit://over", (v) => setOver(!!v)), []);
  const { hovered, domHandlers } = useHitArea(() => {
    if (!locked) return { x: 0, y: 0, width: window.innerWidth, height: window.innerHeight };
    const el = unlockRef.current;
    return el ? el.getBoundingClientRect() : null;
  });
  const active = isTauri ? (locked ? over : hovered || over) : hovered;

  const save = (patch) => invoke("save_config", { config: { ...config, music: { ...(config.music ?? {}), ...patch } } });

  const synced = !!lyrics?.synced;
  const waiting = synced && (!!lyrics.gap || lyrics.index < 0 || !lyrics.line);
  const line = !media ? "" : synced ? (waiting ? "" : lyrics.line) : "";
  const next = synced && showNext ? lyrics.next : "";
  const pace = paceOf(lyrics?.span ?? 5000);
  const key = trackKey(media);
  const pad = Math.max(10, Math.min(28, H * 0.12));
  const fs = fitSize(line || "• • •", W - pad * 2, H - pad * 2, next ? 0.42 : 0.6);
  const nfs = Math.max(11, Math.min(fs * 0.5, H * 0.17));

  const textStyle =
    look === "clear"
      ? { filter: "drop-shadow(0 2px 2px rgb(0 0 0 / 0.85)) drop-shadow(0 0 14px rgb(0 0 0 / 0.55))" }
      : { filter: "drop-shadow(0 1px 8px rgb(0 0 0 / 0.25))" };

  const startDrag = (e) => {
    if (locked || e.button !== 0 || e.target.closest("button, [data-edge]")) return;
    invoke("lyrics_window_drag");
  };

  return (
    <div className="fixed inset-0 select-none text-white" onPointerDown={startDrag} {...domHandlers}>
      {/* Background */}
      <AnimatePresence>
        {(look !== "clear" || (active && !locked)) && (
          <motion.div
            className="absolute inset-[4px] overflow-hidden rounded-[22px] ring-1 ring-white/10"
            initial={{ opacity: 0 }}
            animate={{ opacity: look === "clear" ? 0.55 : 1 }}
            exit={{ opacity: 0 }}
            style={{ background: look === "colour" ? "#141418" : "rgb(18 18 22 / 0.72)" }}
          >
            {look === "colour" && (
              <>
                <FluidArt art={media?.artUrl} tint={tint} playing={media?.playing} />
                <div className="absolute inset-0 bg-black/30" />
              </>
            )}
          </motion.div>
        )}
      </AnimatePresence>

      {/* Words */}
      <div className="absolute inset-0 flex flex-col items-center justify-center text-center" style={{ padding: pad }}>
        {!media ? (
          <div className="text-[13px] font-semibold text-white/55" style={textStyle}>
            Nothing playing
          </div>
        ) : !lyrics || (!synced && !lyrics.plain) ? (
          <div className="min-w-0 max-w-full" style={textStyle}>
            <div className="truncate font-bold" style={{ fontSize: Math.min(fs, H * 0.3) }}>
              {media.title}
            </div>
            <div className="truncate text-white/65" style={{ fontSize: Math.max(11, Math.min(fs, H * 0.3) * 0.55) }}>
              {media.artist}
              {lyrics?.status === "missing" || !lyrics ? " · no lyrics for this song" : ""}
            </div>
          </div>
        ) : !synced ? (
          <div className="line-clamp-2 font-bold text-white/85" style={{ ...textStyle, fontSize: Math.min(fs, H * 0.25) }}>
            {media.title} — words without timings (open the island to read them)
          </div>
        ) : (
          <>
            <div className="relative grid w-full place-items-center" style={{ minHeight: fs * 1.2 }}>
              <AnimatePresence initial={false} mode="popLayout">
                <motion.div
                  key={`${key}#${waiting ? `w${lyrics.index}` : lyrics.index}`}
                  dir="auto"
                  className="col-start-1 row-start-1 w-full font-extrabold leading-[1.1] tracking-[-0.015em] [text-wrap:balance]"
                  style={{ ...textStyle, fontSize: fs }}
                  initial={LINE[pace].from}
                  animate={{ opacity: 1, y: 0, scale: 1, filter: "blur(0px)", transition: LINE[pace].t }}
                  exit={{ opacity: 0, y: "-40%", scale: 1.02, filter: "blur(6px)", transition: { duration: pace === "fast" ? 0.18 : 0.32 } }}
                >
                  {waiting ? (
                    <span className="text-white/60">• • •</span>
                  ) : (
                    <span className="lyric-word" style={{ "--p": `${Math.round(lyrics.progress * 100)}%` }}>
                      {line}
                    </span>
                  )}
                </motion.div>
              </AnimatePresence>
            </div>
            {lyrics.sub && !waiting && (
              <div className="mt-0.5 max-w-full truncate font-semibold text-white/75" style={{ ...textStyle, fontSize: nfs }}>
                {lyrics.sub}
              </div>
            )}
            {next && !lyrics.sub && H > 90 && (
              <AnimatePresence initial={false} mode="popLayout">
                <motion.div
                  key={`${key}#n${lyrics.index}`}
                  dir="auto"
                  className="mt-[0.35em] max-w-full truncate font-bold text-white/45"
                  style={{ ...textStyle, fontSize: nfs }}
                  initial={{ opacity: 0, y: 10 }}
                  animate={{ opacity: 1, y: 0 }}
                  exit={{ opacity: 0 }}
                  transition={{ type: "spring", stiffness: 260, damping: 26 }}
                >
                  {next}
                </motion.div>
              </AnimatePresence>
            )}
          </>
        )}
      </div>

      {/* Controls (pointing at it) */}
      <AnimatePresence>
        {active && !locked && (
          <motion.div
            className="absolute left-1/2 top-[8px] z-20 flex -translate-x-1/2 items-center gap-0.5 rounded-full bg-black/60 p-[3px] shadow-lg ring-1 ring-white/10 backdrop-blur-md"
            initial={{ opacity: 0, y: -6 }}
            animate={{ opacity: 1, y: 0 }}
            exit={{ opacity: 0, y: -6 }}
            transition={{ duration: 0.15 }}
          >
            {media && (
              <>
                <Btn label="Previous" onClick={() => media.previous()}>
                  <SkipBack size={13} fill="currentColor" />
                </Btn>
                <Btn label={media.playing ? "Pause" : "Play"} onClick={() => media.toggle()}>
                  {media.playing ? <Pause size={13} fill="currentColor" /> : <Play size={13} fill="currentColor" />}
                </Btn>
                <Btn label="Next" onClick={() => media.next()}>
                  <SkipForward size={13} fill="currentColor" />
                </Btn>
                {synced && (
                  <>
                    <span className="mx-0.5 h-4 w-px bg-white/20" />
                    <Btn label="Lyrics are early: show them later" onClick={() => lyrics.nudge(-500)} wide>
                      ‹
                    </Btn>
                    <button
                      onClick={lyrics.resetOffset}
                      title="Lyrics timing for this song (click to reset)"
                      className="h-6 rounded-full px-1.5 text-[11px] font-semibold tabular-nums text-white/80 hover:bg-white/15"
                    >
                      {lyrics.offset ? `${lyrics.offset > 0 ? "+" : "−"}${(Math.abs(lyrics.offset) / 1000).toFixed(1)}s` : "Timing"}
                    </button>
                    <Btn label="Lyrics are late: show them earlier" onClick={() => lyrics.nudge(500)} wide>
                      ›
                    </Btn>
                  </>
                )}
                <span className="mx-0.5 h-4 w-px bg-white/20" />
              </>
            )}
            <Btn label={`Look: ${look}`} onClick={() => save({ floatingLook: LOOKS[(LOOKS.indexOf(look) + 1) % LOOKS.length] })}>
              <Palette size={13} />
            </Btn>
            <Btn label={showNext ? "Hide the next line" : "Show the next line"} onClick={() => save({ floatingNext: !showNext })} on={showNext}>
              <Rows2 size={13} />
            </Btn>
            <Btn label="Lock: clicks go through to the app underneath" onClick={() => save({ floatingLocked: true })}>
              <Lock size={13} />
            </Btn>
            <Btn label="Close floating lyrics" onClick={() => save({ floating: false })}>
              <X size={14} />
            </Btn>
          </motion.div>
        )}
      </AnimatePresence>

      {/* Locked: just the unlock button, when pointed at */}
      {locked && (
        <button
          ref={unlockRef}
          onClick={() => save({ floatingLocked: false })}
          title="Unlock (move, size and control the lyrics)"
          className={`absolute right-[10px] top-[10px] z-20 flex h-7 items-center gap-1 rounded-full bg-black/65 px-2.5 text-[11.5px] font-semibold text-white shadow-lg ring-1 ring-white/15 backdrop-blur-md transition-opacity duration-200 ${active ? "opacity-100" : "opacity-0"}`}
        >
          <LockOpen size={12} /> Unlock
        </button>
      )}

      {/* Size it from any edge */}
      {!locked && EDGES.map(([edge, cls]) => <div key={edge} data-edge className={`absolute z-10 ${cls}`} onPointerDown={() => invoke("lyrics_window_resize", { edge })} />)}
    </div>
  );
}

function Btn({ label, onClick, children, wide = false, on = false }) {
  return (
    <button
      onClick={onClick}
      title={label}
      aria-label={label}
      className={`grid h-6 place-items-center rounded-full text-white transition hover:bg-white/20 ${wide ? "w-5 text-[15px] font-bold leading-none" : "w-6"} ${on ? "bg-white/15" : ""}`}
    >
      {children}
    </button>
  );
}
