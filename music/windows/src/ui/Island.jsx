/* The player: a small island at the bottom that grows to the whole window. (Android: ui/Bar.kt, ui/Player.kt.) */
import { useEffect, useLayoutEffect, useRef, useState } from "react";
import { AudioLines, ChevronDown, ChevronUp, Disc3, Headphones, ListMusic, MicVocal, Moon, MoreHorizontal, Pause, PictureInPicture2, Play, Repeat, Repeat1, Shuffle, SkipBack, SkipForward, Volume1, Volume2, VolumeX, X } from "lucide-react";
import { cloud } from "../lib/cloud.js";
import { alone, deck, previous, queue, repeat, seek, setVolume, shuffle, skip, sleepIn, toggle } from "../lib/player.js";
import { showLyrics } from "../lib/lyrics.js";
import { prefs } from "../lib/store.js";
import { clock } from "../lib/words.js";
import { calm, Cover, go, nav, openMenu, Slider, spring, Tap } from "./bits.jsx";
import { Artists, LikeButton, songMenu } from "./Songs.jsx";
import { useGlass } from "./glass.js";
import { openSound, Reactions } from "./Sound.jsx";
import { singing } from "./Sing.jsx";
import { mini } from "./Mini.jsx";
import { Lyrics, NoWords, useBare } from "./Words.jsx";
import { Queue } from "./Queue.jsx";
import { Stage } from "./Dance.jsx";
import { Art, Colors, lift, openLooks, useMoving } from "./art.jsx";

export const useSong = () => { const id = queue.use((q) => q.now); return cloud.use((v) => v.song[id]); };

function PlayButton({ big }) {
  const on = deck.use((d) => d.on), wait = deck.use((d) => d.wait);
  return <button className={`play ${big ? "big" : ""} ${wait ? "wait" : ""}`} aria-label={on ? "Pause" : "Play"} onClick={toggle}>{on ? <Pause fill="currentColor" /> : <Play fill="currentColor" />}</button>;
}
function Buttons({ big }) {
  const mixed = queue.use((q) => q.shuffle), again = queue.use((q) => q.repeat);
  return (
    <div className="buttons">
      <Tap label={mixed ? "Shuffle is on" : "Shuffle"} on={mixed} onClick={() => shuffle(!mixed)}><Shuffle /></Tap>
      <Tap label="Previous" onClick={previous}><SkipBack fill="currentColor" /></Tap>
      <PlayButton big={big} />
      <Tap label="Next" onClick={skip}><SkipForward fill="currentColor" /></Tap>
      <Tap label={{ off: "Repeat", all: "Repeating the list", one: "Repeating this song" }[again]} on={again !== "off"} onClick={repeat}>{again === "one" ? <Repeat1 /> : <Repeat />}</Tap>
    </div>
  );
}
/** `big`: the times are under the bar, the right one counts down. */
function Seek({ big }) {
  const ms = deck.use((d) => d.ms), known = deck.use((d) => d.length), s = useSong();
  const length = known || s?.ms || 0;
  return <div className={`seek ${big ? "big" : ""}`}><span>{clock(ms)}</span><Slider value={ms} max={length} step={5000} label="Position in the song" text={clock} onCommit={seek} /><span>{big ? `-${clock(Math.max(0, length - ms))}` : clock(length)}</span></div>;
}
function Volume() {
  const v = deck.use((d) => d.volume);
  const before = useRef(0.8);
  const Icon = v === 0 ? VolumeX : v < 0.5 ? Volume1 : Volume2;
  return (
    <div className="volume" onWheel={(e) => setVolume(v - Math.sign(e.deltaY) * 0.05)}>
      <Tap label={v ? "Mute" : "Sound on"} onClick={() => { if (v) { before.current = v; setVolume(0); } else setVolume(before.current); }}><Icon /></Tap>
      <Slider value={v} max={1} step={0.05} label="Volume" text={(x) => `${Math.round(x * 100)}%`} onChange={setVolume} />
    </div>
  );
}
const sleepMenu = (e) => openMenu(e, [
  ...[15, 30, 45, 60].map((m) => [<Moon />, `In ${m} minutes`, () => sleepIn(m)]),
  [<Moon />, "After this song", () => sleepIn("end")],
  ...(deck.get().sleep ? [[<X />, "Turn off", () => sleepIn(null)]] : []),
]);

/* ---------- the island ---------- */

export function Island() {
  const s = useSong();
  return s ? <Bar s={s} /> : null;
}
function Bar({ s }) {
  const open = nav.use((v) => v.now), glass = useGlass(30, 26);
  const show = (panel) => nav.set((v) => ({ now: true, panel: panel === undefined ? v.panel : panel }));
  return (
    <div className="island glass" ref={glass} inert={open}>
      <button className="what" onClick={() => show()} aria-label="Open the player" title="Open the player">
        <span className="lid"><Cover s={s} size={52} /><ChevronUp /></span>
        <span className="who"><b>{s.title}</b><small>{s.artist}</small></span>
      </button>
      <LikeButton id={s.id} />
      <div className="mid"><Buttons /><Seek /></div>
      <Tap label="Lyrics" onClick={() => show("lyrics")}><MicVocal /></Tap>
      <Tap label="Queue" onClick={() => show("queue")}><ListMusic /></Tap>
      <Tap label="Small window" onClick={() => mini(true)}><PictureInPicture2 /></Tap>
      <Volume />
    </div>
  );
}

/* ---------- the whole window ---------- */

export function Now() {
  const s = useSong(), open = nav.use((v) => v.now), dancer = prefs.use((p) => p.dancer);
  // (Still there while it closes.)
  const [here, setHere] = useState(false);
  if (open && s && !here) setHere(true);
  if (!s && here) setHere(false);
  useEffect(() => { if (!s && open) nav.set({ now: false }); }, [s, open]);
  // (The one that dances on the first page sings them too.)
  useEffect(() => { showLyrics(here || dancer ? s : null); if (!open) singing.set({ on: false }); }, [here, open, dancer, s?.id]);
  return here && s ? <Full s={s} open={open} gone={() => setHere(false)} /> : null;
}
/** The app behind it isn't drawn while it's covered. */
const cover = (on) => document.documentElement.classList.toggle("covered", on);

/** Nobody touched the mouse for a while: only the song stays. */
function useIdle(on, after = 5000) {
  const [idle, setIdle] = useState(false);
  useEffect(() => {
    if (!on) return setIdle(false);
    let t;
    const wake = () => { clearTimeout(t); setIdle(false); t = setTimeout(() => setIdle(!document.querySelector(".veil")), after); };
    wake();
    const all = ["pointermove", "pointerdown", "keydown", "wheel"];
    for (const k of all) addEventListener(k, wake, { passive: true });
    return () => { clearTimeout(t); for (const k of all) removeEventListener(k, wake); };
  }, [on]);
  return idle;
}

function Full({ s, open, gone }) {
  const open1 = nav.use((v) => v.panel), none = useBare(s), bare = open1 === "lyrics" && none, panel = bare ? null : open1, look = prefs.use((p) => p.look), moving = useMoving();
  const from = queue.use((q) => q.from), like = queue.use((q) => q.like && q.i >= q.order.indexOf(q.like)), mood = prefs.use((p) => p.mood !== "none" || p.speed !== 1), sleep = deck.use((d) => d.sleep), on = deck.use((d) => d.on);
  const idle = useIdle(open && on);
  const box = useRef(), flight = useRef(null);
  useLayoutEffect(() => {
    cover(false);
    if (flight.current) return flight.current.turn(open);
    const f = (flight.current = lift(box.current, open));
    f.done.then(() => {
      if (flight.current !== f) return;
      if (!nav.get().now) return gone(); // (and what holds it in place ends with it, below)
      flight.current = null;
      f.end();
      cover(true);
    });
  }, [open]);
  useLayoutEffect(() => () => { flight.current?.end(); cover(false); }, []);
  useEffect(() => {
    if (!open) return;
    const k = (e) => { if (e.key === "Escape" && !document.querySelector(".veil, .sing")) nav.set({ now: false }); };
    addEventListener("keydown", k);
    return () => removeEventListener("keydown", k);
  }, [open]);
  // Without a panel the cover is in the middle: it slides there.
  const was = useRef({});
  const spot = () => [...box.current.querySelectorAll(".side, .sleeve.full")];
  useLayoutEffect(() => {
    const x = Object.fromEntries(spot().map((e) => [e.className.split(" ")[0], e.offsetLeft + e.offsetWidth / 2]));
    if (!flight.current && !calm()) for (const e of spot()) { const d = (was.current[e.className.split(" ")[0]] ?? NaN) - x[e.className.split(" ")[0]]; if (Math.abs(d) > 1) e.animate([{ translate: `${d}px 0` }, { translate: "0 0" }], spring(10, 0.9, 800)); }
    was.current = x;
  }, [!panel]);
  const tab = (id, name) => <button className={open1 === id ? "on" : ""} aria-pressed={open1 === id} onClick={() => nav.set({ panel: open1 === id ? null : id })}>{name}</button>;
  return (
    <section className={`full ${look} ${panel ? "" : "alone"} ${idle ? "idle" : ""}`} ref={box} aria-label="Now playing" inert={!open}>
      <Colors path={s.cover} moving={moving} />
      {look === "full" && <Art s={s} look={look} />}
      <header>
        <Tap label="Close the player" onClick={() => nav.set({ now: false })}><ChevronDown /></Tap>
        {from && <button className="from" onClick={() => go(from.view)}><small>{like ? "More like" : "Playing from"}</small><b>{from.label}</b></button>}
        <span className="grow" />
        <Along />
        <Tap label="Player look" onClick={() => openLooks(s)}><Disc3 /></Tap>
        <Tap label="Sound" on={mood} onClick={openSound}><AudioLines /></Tap>
        <Tap label="Sleep timer" on={!!sleep} onClick={sleepMenu}><Moon /></Tap>
        <div className="tabs">{tab("lyrics", "Lyrics")}{tab("queue", "Queue")}{tab("dance", "Dance")}</div>
      </header>
      <div className="stage">
        <div className="side">
          {look !== "full" && <Art key={look} s={s} look={look} />}
          <div className="name"><div><h1>{s.title}</h1><Artists of={s.artist} /></div><LikeButton id={s.id} /><Tap label="More" onClick={(e) => openMenu(e, songMenu(s))}><MoreHorizontal /></Tap></div>
          <Seek big />
          <Buttons big />
          <Volume />
          {bare ? <NoWords s={s} why={bare} /> : <Reactions />}
        </div>
        {panel === "queue" ? <Queue /> : panel === "dance" ? <Stage s={s} /> : panel ? <Lyrics s={s} /> : null}
      </div>
    </section>
  );
}
function Along() {
  const id = deck.use((d) => d.along), members = cloud.use((v) => v.members);
  const m = id && members.find((x) => x.id === id);
  return m ? <button className="btn" onClick={alone}><Headphones />With {m.name.split(" ")[0]}<X /></button> : null;
}
