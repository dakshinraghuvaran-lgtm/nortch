import { useEffect, useRef, useState } from "react";
import { AudioLines, ChevronDown, Headphones, ListMusic, MicVocal, Moon, MoreHorizontal, Pause, PictureInPicture2, Play, Repeat, Repeat1, Shuffle, SkipBack, SkipForward, Volume1, Volume2, VolumeX, X } from "lucide-react";
import { cloud, dropLyrics, saveLyrics } from "../lib/cloud.js";
import { alone, clearExtra, deck, dropExtra, previous, queue, repeat, seek, setVolume, shuffle, skip, skipTo, sleepIn, toggle } from "../lib/player.js";
import { another, lookAgain, lyrics, showLyrics } from "../lib/lyrics.js";
import { lineAt, openLyrics, toLrc } from "../lib/lrc.js";
import { prefs, toast } from "../lib/store.js";
import { clock } from "../lib/words.js";
import { ask, Cover, go, nav, openMenu, shut, Slider, sure, Tap } from "./bits.jsx";
import { Artists, LikeButton, songMenu } from "./Songs.jsx";
import { Face } from "./Hello.jsx";
import { useGlass } from "./glass.js";
import { coverUrl } from "../lib/files.js";
import { openSound, Reactions } from "./Sound.jsx";
import { openCard, singing } from "./Sing.jsx";
import { mini } from "./Mini.jsx";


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
function Seek() {
  const ms = deck.use((d) => d.ms), known = deck.use((d) => d.length), s = useSong();
  const length = known || s?.ms || 0;
  return <div className="seek"><span>{clock(ms)}</span><Slider value={ms} max={length} step={5000} label="Position in the song" text={clock} onCommit={seek} /><span>{clock(length)}</span></div>;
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

/** The player at the bottom: a small island that opens to the whole window. */
export function Island() {
  const s = useSong();
  const open = nav.use((v) => v.now);
  const glass = useGlass(30, 26);
  const show = (panel) => nav.set((v) => ({ now: true, panel: panel ?? v.panel ?? "lyrics" }));
  if (!s || open) return null;
  return (
    <div className="island glass" ref={glass}>
      <button className="what" onClick={() => show()} aria-label="Open the player">
        <Cover path={s.cover} size={52} />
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

/** The whole window: cover and buttons on one side, lyrics or the queue on the other. */
export function Now() {
  const s = useSong();
  const open = nav.use((v) => v.now), panel = nav.use((v) => v.panel) || "lyrics";
  const from = queue.use((q) => q.from), like = queue.use((q) => q.like && q.i >= q.order.indexOf(q.like)), mood = prefs.use((p) => p.mood !== "none" || p.speed !== 1), sleep = deck.use((d) => d.sleep);
  useEffect(() => { showLyrics(open ? s : null); if (!open) singing.set({ on: false }); }, [open, s?.id]);
  useEffect(() => {
    if (!open) return;
    const k = (e) => { if (e.key === "Escape" && !document.querySelector(".veil, .sing")) nav.set({ now: false }); };
    addEventListener("keydown", k);
    return () => removeEventListener("keydown", k);
  }, [open]);
  if (!open || !s) return null;
  return (
    <section className="full" aria-label="Now playing">
      <Flow path={s.cover} />
      <div className="melt" key={s.cover}><Cover path={s.cover} /></div>
      <header>
        <Tap label="Close the player" onClick={() => nav.set({ now: false })}><ChevronDown /></Tap>
        {from && <button className="from" onClick={() => go(from.view)}>{like ? <>More like <b>{from.label}</b></> : <>Playing from <b>{from.label}</b></>}</button>}
        <span className="grow" />
        <Along />
        <Tap label="Sound" on={mood} onClick={openSound}><AudioLines /></Tap>
        <Tap label="Sleep timer" on={!!sleep} onClick={sleepMenu}><Moon /></Tap>
        <div className="tabs"><button className={panel === "lyrics" ? "on" : ""} onClick={() => nav.set({ panel: "lyrics" })}>Lyrics</button><button className={panel === "queue" ? "on" : ""} onClick={() => nav.set({ panel: "queue" })}>Queue</button></div>
      </header>
      <div className="stage">
        <div className="side">
          <div className="name"><div><h1>{s.title}</h1><Artists of={s.artist} /></div><LikeButton id={s.id} /><Tap label="More" onClick={(e) => openMenu(e, songMenu(s))}><MoreHorizontal /></Tap></div>
          <Seek />
          <Buttons big />
          <Volume />
          <Reactions />
        </div>
        {panel === "queue" ? <QueuePanel /> : <Lyrics s={s} />}
      </div>
    </section>
  );
}

/** The cover's own colors, slowly moving behind everything. */
function Flow({ path }) {
  const [url, setUrl] = useState(null);
  useEffect(() => { let on = true; coverUrl(path).then((u) => on && setUrl(u), () => on && setUrl(null)); return () => { on = false; }; }, [path]);
  return <div className="flow" aria-hidden>{url && <div key={url}><img src={url} alt="" /><img src={url} alt="" /><img src={url} alt="" /></div>}</div>;
}
function Along() {
  const id = deck.use((d) => d.along), members = cloud.use((v) => v.members);
  const m = id && members.find((x) => x.id === id);
  return m ? <button className="btn" onClick={alone}><Headphones />With {m.name.split(" ")[0]}<X /></button> : null;
}

function QueuePanel() {
  const q = queue.use();
  const song = cloud.use((v) => v.song);
  const rest = q.order.slice(q.i + 1, q.i + 101);
  const Item = ({ id, extra, i }) => {
    const s = song[id];
    if (!s) return null;
    return <div className="qrow"><button onClick={() => skipTo(id, extra)}><Cover path={s.cover} size={40} /><span className="who"><b>{s.title}</b><small>{s.artist}</small></span></button>{extra && <Tap label="Remove" onClick={() => dropExtra(i)}><X /></Tap>}</div>;
  };
  return (
    <div className="queue">
      {q.extra.length > 0 && <><h2>Next in the queue <button className="link" onClick={clearExtra}>Clear</button></h2>{q.extra.map((id, i) => <Item key={id + i} id={id} extra i={i} />)}</>}
      <h2>{!q.from ? "Next" : q.like && q.i + 1 >= q.order.indexOf(q.like) ? `More like ${q.from.label}` : `Next from ${q.from.label}`}</h2>
      {rest.length ? rest.map((id, i) => <Item key={id + i} id={id} />) : <p className="soft">Nothing after this song.</p>}
    </div>
  );
}

/* ---------- lyrics ---------- */

function Lyrics({ s }) {
  const l = lyrics.use();
  const size = prefs.use((p) => p.lyricSize), mode = prefs.use((p) => p.letters);
  const paste = () => ask(<Paste s={s} />);
  const text = l.shown && (l.shown.synced ? l.shown.lines.map((x) => x.text).join("\n") : l.shown.plain);
  const lines = l.shown ? (l.shown.synced ? l.shown.lines.map((x) => x.text) : l.shown.plain.split("\n")) : [];
  const card = () => { const all = lines.map((x) => x.trim()), i = l.shown.synced ? Math.max(0, lineAt(l.shown.lines, deck.get().ms)) : 0; openCard(s, lines, all.slice(0, i).filter(Boolean).length); };
  const tools = (e) => openMenu(e, [
    ...(text ? [["", "Make a lyrics card", card], null] : []),
    ["", "Paste my own lyrics", paste],
    ...(text && (!l.shown.synced || l.mine) ? [["", l.shown.guess ? "Tap along to time them exactly" : "Time them myself", () => ask(<TapSync s={s} text={text} />)]] : []),
    ...(l.mine ? [["", "Remove my lyrics", () => sure("Remove these lyrics?", "They go away for everyone in your cloud. The app then looks online for others.", "Remove", () => dropLyrics(s.id))]] : []),
    ...(!l.mine && l.others > 0 ? [["", "Not right, try another", another]] : []),
    ...(!l.mine ? [["", "Look online again", lookAgain]] : []),
    ...(l.modes?.length ? [null, ...l.modes.map((m) => ["", `${m === mode ? "✓ " : ""}${{ auto: "Letters: automatic", latin: "Letters: English", mixed: "Letters: Tamil + English words", native: "Letters: as written", both: "Letters: both" }[m]}`, () => prefs.set({ letters: m })])] : []),
    null,
    ["", "Bigger", () => prefs.set({ lyricSize: Math.min(1.6, size + 0.15) })],
    ["", "Smaller", () => prefs.set({ lyricSize: Math.max(0.7, size - 0.15) })],
  ]);
  return (
    <div className="lyrics" style={{ "--ls": size }}>
      <div className="ltools">{l.shown?.synced && <Tap label="Sing along" onClick={() => singing.set({ on: true })}><MicVocal /></Tap>}<Tap label="Lyrics options" onClick={tools}><MoreHorizontal /></Tap></div>
      {l.state === "load" ? <p className="lnote">Looking for the lyrics…</p>
        : !l.shown ? (
          <div className="lnote">
            {l.state === "instrumental" ? <p>No words in this one. Just the music.</p>
              : l.state === "offline" ? <p>Lyrics need internet the first time. They'll show here once you're online.</p>
              : <><Face name="nolyrics" className="bigface" /><p>Lyrics aren't available right now. We'll update them once they're available.</p></>}
            <button className="btn" onClick={paste}>Paste lyrics</button>
          </div>
        ) : l.shown.synced ? <Timed key={s.id} lines={l.shown.lines} /> : <div className="words">{l.shown.plain.split("\n").map((x, i) => <p key={i}>{x || "\u00a0"}</p>)}</div>}
    </div>
  );
}

function Timed({ lines }) {
  // (A little early: that's how singing along feels right.)
  const i = deck.use((d) => lineAt(lines, d.ms + 250));
  const el = useRef(), free = useRef(0);
  useEffect(() => {
    if (Date.now() < free.current) return;
    const row = el.current?.children[Math.max(0, i)];
    if (row) el.current.scrollTo({ top: row.offsetTop - el.current.clientHeight * 0.38, behavior: matchMedia("(prefers-reduced-motion: reduce)").matches ? "auto" : "smooth" });
  }, [i, lines]);
  const hold = () => { free.current = Date.now() + 4000; };
  return (
    <div className="timed" ref={el} onWheel={hold} onPointerDown={hold}>
      {lines.map((l, n) => (
        <button key={n} className={n === i ? "on" : n < i ? "was" : ""} style={{ "--far": Math.min(4, Math.abs(n - i)) }} onClick={() => { free.current = 0; seek(l.t); }}>
          {n === i && l.ws?.length ? <Words l={l} /> : l.text || "♪"}
          {l.sub && <small>{l.sub}</small>}
        </button>
      ))}
    </div>
  );
}
function Words({ l }) {
  const words = l.text.split(/\s+/);
  const n = deck.use((d) => l.ws.filter((t) => t <= d.ms + 120).length);
  return words.map((w, i) => <span key={i} className={i < n ? "sung" : "unsung"}>{w} </span>);
}

function Paste({ s }) {
  const [text, setText] = useState("");
  useEffect(() => { navigator.clipboard?.readText?.().then((t) => t && t.length < 60000 && t.includes("\n") && setText((v) => v || t)).catch(() => {}); }, []);
  const l = openLyrics(text);
  const save = () => { if (!text.trim()) return; saveLyrics(s.id, text.trim()); toast("Lyrics saved for everyone."); shut(); };
  return (
    <>
      <h2>Lyrics for {s.title}</h2>
      <textarea autoFocus rows={13} value={text} onChange={(e) => setText(e.target.value)} placeholder={"Paste the words here.\nTimed lyrics work too: [01:02.34] words"} />
      <p className="soft">{!text.trim() ? "They're saved in your cloud, for every device." : l.synced ? `Timed lyrics, ${l.lines.length} lines.` : "They'll move with the song by a guess. Tap along to make it exact."}</p>
      <div className="row end"><button className="btn" onClick={shut}>Cancel</button>{text.trim() && !l.synced && <button className="btn" onClick={() => { save(); ask(<TapSync s={s} text={text} />); }}>Save and time them</button>}<button className="btn main" disabled={!text.trim()} onClick={save}>Save</button></div>
    </>
  );
}

/** Tap (or space) at the start of each line while the song plays: that's its timing. */
function TapSync({ s, text }) {
  const lines = useRef(text.split("\n").map((x) => x.trim()).filter(Boolean)).current;
  const [at, setAt] = useState([]);
  const el = useRef();
  const begin = () => { setAt([]); seek(0); if (!deck.get().on) toggle(); };
  useEffect(begin, []);
  const tap = () => setAt((v) => (v.length < lines.length ? [...v, Math.max(0, deck.get().ms - 150)] : v));
  useEffect(() => {
    const k = (e) => { if (e.code === "Space") { e.preventDefault(); e.stopPropagation(); if (!e.repeat) tap(); } else if (e.key === "Backspace") { e.preventDefault(); setAt((v) => { const w = v.slice(0, -1); seek(Math.max(0, (w.at(-1) ?? 0) - 1000)); return w; }); } };
    addEventListener("keydown", k, true);
    return () => removeEventListener("keydown", k, true);
  }, []);
  useEffect(() => { el.current?.children[at.length]?.scrollIntoView({ block: "center", behavior: "smooth" }); }, [at.length]);
  const done = at.length === lines.length;
  return (
    <>
      <h2>Tap at the start of each line</h2>
      <p className="soft">Press the space bar, or the button. Backspace goes one line back.</p>
      <div className="tapsync" ref={el}>{lines.map((l, i) => <p key={i} className={i < at.length ? "was" : i === at.length ? "on" : ""}>{l}</p>)}</div>
      <div className="row end">
        <button className="btn" onClick={begin}>Start over</button>
        {done && <button className="btn main" onClick={() => { saveLyrics(s.id, toLrc(at.map((t, i) => ({ t, text: lines[i] })))); toast("Timed lyrics saved."); shut(); }}>Save</button>}
        {!done && <button className="btn main" onClick={tap}>Now ({at.length}/{lines.length})</button>}
      </div>
    </>
  );
}
