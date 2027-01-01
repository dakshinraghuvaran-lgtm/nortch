/* A link from Spotify or YouTube Music becomes a playlist, and songs that aren't here yet. (Android: ui/Link.kt, ui/Studio.kt.) */
import { useEffect, useMemo, useState } from "react";
import { Check, Copy, Link2, Music2, Play, Plus, RotateCcw, X } from "lucide-react";
import { askSong, bring, cloud, dropNote, mayAdd, studio } from "../lib/cloud.js";
import { finder, wantedOf } from "../lib/bring.js";
import { fetchLinks, isLink } from "../lib/link.js";
import { playList } from "../lib/player.js";
import { dayTitle } from "../lib/recent.js";
import { many } from "../lib/words.js";
import { store, toast } from "../lib/store.js";
import { ask, Cover, go, Mosaic, shut, Tap } from "./bits.jsx";
import { Face, feel } from "./Hello.jsx";
import { Person } from "./Friends.jsx";
import { PickList } from "./Songs.jsx";

/* ---------- the link ---------- */

/** `first`: the link, when it's known already. `many`: what to do with several lists at once. */
export function FromLink({ first = "", several }) {
  const [text, setText] = useState(first), [got, setGot] = useState(null), [part, setPart] = useState(0), [again, setAgain] = useState(0);
  const link = isLink(text);
  useEffect(() => {
    setGot(null); setPart(0);
    if (!link) return;
    let on = true;
    fetchLinks(text, (p) => on && setPart(p)).then((g) => { if (!on) return; if (g.lists.length > 1 && several) { shut(); several(g.lists); } else setGot(g); });
    return () => { on = false; };
  }, [text, again]);
  if (got?.lists.length) return <Ready b={got.lists[0]} />;
  const there = /youtu/.test(text) ? "YouTube Music" : "Spotify";
  const no = { private: "That playlist is private", offline: `${there} can't be reached`, changed: "Nothing found behind that link" }[got?.why];
  if (no) return (
    <div className="fromlink"><h2>{no} <Face name={got.why === "offline" ? "offline" : "sad"} /></h2>
      {got.why === "private" ? <ol><li>Open the playlist in {there}.</li><li>{there === "Spotify" ? <>Press the three dots, then <b>Make public</b>.</> : <>Press the pencil, then choose <b>Public</b> or <b>Unlisted</b>.</>}</li><li>Come back and try again.</li></ol>
        : <p>{got.why === "offline" ? "Check the internet, then try again." : "Copy the link of a playlist, an album or a song: Share, then Copy link."}</p>}
      <div className="row end"><button className="btn" onClick={() => setText("")}>Another link</button><button className="btn main" onClick={() => setAgain(again + 1)}><RotateCcw />Try again</button></div>
    </div>
  );
  if (link) return <div className="fromlink"><h2>Getting your songs…</h2><div className="meter"><i className={part ? "" : "going"} style={part ? { width: `${part * 100}%` } : undefined} /></div><p>Their names come from {there}.</p></div>;
  return (
    <div className="fromlink"><h2>From a link</h2><p>In Spotify, YouTube Music or Echo: open the playlist, press Share, then Copy link. Paste it here.</p>
      <span className="linkbox"><Link2 /><input autoFocus value={text} placeholder="open.spotify.com/playlist/…" aria-label="Link of the playlist" spellCheck={false} onChange={(e) => setText(e.target.value)} /></span>
      {text.trim().length > 8 && <p className="err">That's not a link from Spotify or YouTube Music.</p>}
      <div className="row end"><button className="link" onClick={() => { shut(); go({ at: "bring" }); }}>You have a file instead?</button><span className="grow" /><button className="btn" onClick={shut}>Cancel</button></div>
    </div>
  );
}
export const askLink = (first, several) => ask(<FromLink first={first} several={several} />);

/** What came of it: what's here, and what isn't yet. */
function Ready({ b }) {
  const { songs, lists, me } = cloud.use();
  const x = useMemo(() => { const find = finder(songs), here = new Map(), want = []; for (const t of b.tracks) { const s = find(t); if (s) here.set(s.id, s); else want.push(t); } return { here: [...here.values()], want }; }, [b, songs]);
  const kind = b.from.split(":")[0], tube = kind.startsWith("yt"), old = lists.find((l) => l.owner === me.id && b.from && l.from === b.from);
  const [name, setName] = useState(old?.name || b.name);
  if (kind === "track" || kind === "ytsong") {
    const s = x.here[0], w = b.tracks[0];
    return (
      <div className="fromlink"><div className="lsong">{s ? <Cover s={s} size={72} /> : <Cover name={w.title} by={w.artist} size={72} />}<span className="who"><b>{s?.title || w.title}</b><small>{s?.artist || w.artist}</small></span></div>
        {s ? <div className="row end"><button className="btn" onClick={() => ask(<PickList songs={[s.id]} />)}><Plus />Add to playlist</button><button className="btn main" onClick={() => { shut(); playList([s.id], s.id, { label: "Search", view: { at: "search" } }); }}><Play fill="currentColor" />Play it</button></div>
          : <><p>It isn't in your cloud yet.</p><div className="row end"><button className="btn" onClick={shut}>Close</button><Ask w={w} /></div></>}
      </div>
    );
  }
  const n = b.tracks.length - x.want.length;
  const make = (e) => { e.preventDefault(); const id = bring(name, b, x.here.map((s) => s.id), x.want, old?.id); shut(); go({ at: "list", id }); toast(`${name.trim() || b.name} is in your playlists.`); };
  return (
    <form className="fromlink" onSubmit={make}>
      <div className="lsong"><span className="pic">{x.here.length ? <Mosaic songs={x.here} name={b.name} /> : <Cover name={b.name} />}</span><span className="who"><b>{b.name}</b><small>{kind === "album" ? "Album" : "Playlist"} {b.from ? `from ${tube ? "YouTube Music" : "Spotify"}` : ""} · {many(b.tracks.length, "song")}</small></span></div>
      <label>Its name here<input autoFocus value={name} placeholder={b.name} maxLength={120} onFocus={(e) => e.target.select()} onChange={(e) => setName(e.target.value)} /></label>
      <div className="meter"><i style={{ width: `${(n / b.tracks.length) * 100}%` }} /></div>
      <p>{!x.want.length ? "All of them are here. They play right away." : !n ? "None of these songs are in your cloud yet. Their names wait in the playlist, and each one joins by itself once it's added." : `${n} ${n === 1 ? "is" : "are"} here and ${n === 1 ? "plays" : "play"} right away. The other ${x.want.length} wait in the playlist, and join by themselves once they're added.`}</p>
      {b.total > b.tracks.length && <p>Spotify only shows the first {b.tracks.length} of its {b.total} songs from outside. For the rest, make a second playlist there.</p>}
      {x.want.length > 0 && <details className="missing"><summary>See what's missing</summary><ul>{x.want.slice(0, 200).map((t, i) => <li key={i}>{t.title}<small>{t.artist}</small></li>)}</ul></details>}
      <div className="row end"><button type="button" className="btn" onClick={shut}>Cancel</button><button className="btn main"><Check />{old ? `Update ${old.name}` : "Make the playlist"}</button></div>
    </form>
  );
}

/* ---------- songs that aren't here yet ---------- */

/** The ones that were asked for already, while the app is open. */
const asked = store({ all: [] });
const lineOf = (w) => [w.artist, w.title].filter(Boolean).join(" - ");
/** Who brings the songs takes its name along; everyone else asks for it. */
export function Ask({ w, small }) {
  const v = cloud.use(), line = lineOf(w), here = asked.use((a) => a.all.includes(line)), may = mayAdd(v);
  const done = here || v.notes.some((n) => n.kind === "ask" && n.from === v.me?.id && n.text === line.slice(0, 200) && !n.seen);
  const who = v.members.find((m) => m.id === v.keeper)?.name.split(" ")[0];
  const act = () => { if (may) navigator.clipboard.writeText(line).then(() => toast("Copied its name. Find the song, then add it here.")); else if (!done) { asked.set((a) => ({ all: [...a.all, line] })); askSong(line); } };
  const text = may ? "Copy its name" : done ? "Asked" : `Ask ${who || "for it"}`;
  return small ? <button className="link" aria-label={`${text}: ${line}`} onClick={act}>{may ? <Copy /> : done ? <Check /> : <Plus />}{may ? "" : done ? "Asked" : "Ask"}</button>
    : <button className="btn main" onClick={act}>{may ? <Copy /> : done ? <Check /> : <Plus />}{text}</button>;
}

/** What was asked for: by me, or of me. */
export const useWanted = () => { const v = cloud.use(), notes = useMemo(() => v.notes.filter((n) => n.kind === "ask" && !n.seen), [v.notes]); return useMemo(() => wantedOf(notes, v.songs), [notes, v.songs]); };
const Came = ({ n, s }) => <button className="came" onClick={() => { dropNote(n.id); playList([s.id], s.id, { label: "You asked for it", view: { at: "home" } }); }}><Cover s={s} size={52} /><span className="who"><small>You asked for it. It's here!</small><b>{s.title}</b><small>{s.artist}</small></span><Play fill="currentColor" /></button>;
/** On the first page: something I asked for came. */
export function CameHere() {
  const me = cloud.use((v) => v.me), l = useWanted().here.filter(([n]) => n.from === me.id).slice(0, 3);
  return l.length ? <div className="cames">{l.map(([n, s]) => <Came key={n.id} n={n} s={s} />)}</div> : null;
}

/** For everyone who doesn't bring the songs. */
export function AskPage() {
  const { me, members, keeper } = cloud.use(), k = members.find((m) => m.id === keeper), who = k?.name.split(" ")[0] || "Your friend";
  const w = useWanted(), open = w.open.filter((n) => n.from === me.id), came = w.here.filter(([n]) => n.from === me.id);
  const [text, setText] = useState("");
  return (
    <div className="page set askpage">
      <h1>Ask for a song</h1>
      <div className="askbox">{k && <Person m={k} size={72} />}<p>{who} brings the songs, and everyone hears them. Which one is missing?</p>
        <form className="row" onSubmit={(e) => { e.preventDefault(); if (!text.trim()) return; if (isLink(text)) { askLink(text); return setText(""); } askSong(text); feel("happy"); setText(""); }}><input autoFocus value={text} maxLength={300} aria-label="Song and singer" placeholder="Song and singer" onChange={(e) => setText(e.target.value)} /><button className="btn main" disabled={!text.trim()}>Ask {who}</button></form></div>
      {came.length > 0 && <div className="cames">{came.map(([n, s]) => <Came key={n.id} n={n} s={s} />)}</div>}
      {open.length > 0 && <><h2>On its way</h2>{open.map((n) => <div key={n.id} className="row our"><span className="who"><b>{n.text}</b><small>Asked {((d) => (/^(Today|Yesterday)$/.test(d) ? d.toLowerCase() : d))(dayTitle(n.at))}</small></span><Tap label="Never mind" onClick={() => dropNote(n.id)}><X /></Tap></div>)}</>}
    </div>
  );
}
/** For who brings them: what the others would like to hear. */
export function Asked() {
  const v = cloud.use(), w = useWanted(), name = (id) => v.members.find((m) => m.id === id)?.name.split(" ")[0] || "A friend";
  if (!studio(v) || !w.open.length) return null;
  return <section className="askedfor"><h2>They ask for</h2>{w.open.map((n) => <div key={n.id} className="row our"><Music2 /><span className="who"><b>{n.text}</b><small>{name(n.from)}, {dayTitle(n.at)}</small></span><Tap label="Copy its name" onClick={() => navigator.clipboard.writeText(n.text).then(() => toast("Copied."))}><Copy /></Tap><Tap label="Take it off the list" onClick={() => dropNote(n.id)}><X /></Tap></div>)}</section>;
}
