/* Search: places to look around in, or what was found. (Android: ui/Find.kt.) */
import { useDeferredValue, useEffect, useMemo, useRef, useState } from "react";
import { Gamepad2, History, Play, Search as Glass, X } from "lucide-react";
import { cloud, useMayAdd } from "../lib/cloud.js";
import { playList } from "../lib/player.js";
import { saved } from "../lib/files.js";
import { inLyrics } from "../lib/find.js";
import { many, plain, search } from "../lib/words.js";
import { prefs } from "../lib/store.js";
import { Cover, Empty, go, Tap } from "./bits.jsx";
import { albumCard, artistCard, coverOf, faceOf, listCard, PlayOn, Shelf, useAlbums, useArtists, useLiked, useLists, useRecent } from "./cards.jsx";
import { Songs } from "./Songs.jsx";
import { isLink } from "../lib/link.js";
import { askLink } from "./Link.jsx";

const SHADES = ["#b5432f", "#2f6b52", "#5b3e99", "#1f5c8b", "#9a3466", "#8a6417", "#2e5f66", "#6b4334", "#44509e", "#7a2f45"];
/** Your own lists first, then what the songs are tagged with. */
function useDoors() {
  const songs = cloud.use((v) => v.songs), kept = saved.use(), likes = useLiked(), { often } = useRecent();
  return useMemo(() => {
    const by = (key) => { const m = new Map(); for (const s of songs) { const k = key(s); if (k) (m.get(k) || m.set(k, []).get(k)).push(s); } return [...m]; };
    return [
      ["Liked songs", likes, { at: "liked" }], ["Downloaded", songs.filter((s) => kept[s.id]?.keep), { at: "library", tab: "downloads" }],
      ["On repeat", often, { at: "often" }], ["Artists", songs.slice(1), { at: "library", tab: "artists" }],
      ...by((s) => plain(s.genre)).sort((a, b) => b[1].length - a[1].length).slice(0, 12).map(([, l]) => [l[0].genre, l, { at: "genre", id: l[0].genre }]),
      ...by((s) => s.year > 1900 && Math.floor(s.year / 10) * 10).sort((a, b) => b[0] - a[0]).slice(0, 6).map(([y, l]) => [`${y}s`, l, { at: "decade", id: y }]),
      ["Guess the song", songs.slice(2), { at: "guess" }], ["Albums", songs.slice(3), { at: "library", tab: "albums" }],
    ];
  }, [songs, kept, likes, often]);
}
const Doors = () => useDoors().map(([name, songs, view], i) => <button key={name} className="door2" style={{ background: SHADES[i % SHADES.length] }} onClick={() => go(view)}><b>{name}</b>{view.at === "guess" ? <span className="cover"><Gamepad2 /></span> : <Cover path={coverOf(songs)} name={songs[0]?.title} />}</button>);

/** The best match, large. */
const Top = ({ cover, round, title, by, sub, onClick, play }) => <section className="best1"><h2>Top result</h2><div className="topcard" onClick={onClick}><Cover path={cover} name={title} by={by} round={round} size={104} /><button className="t">{title}</button><small>{sub}</small>{play}</div></section>;

let text0 = "";
export function Search() {
  const songs = cloud.use((v) => v.songs), song = cloud.use((v) => v.song), lists = useLists(), artists = useArtists(), albums = useAlbums();
  const [text, setText] = useState(text0), old = prefs.use((p) => p.searched), q = useDeferredValue(text).trim();
  text0 = text;
  // (A link from Spotify or YouTube isn't something to look for: it opens.)
  useEffect(() => { if (isLink(text)) { askLink(text); setText(""); } }, [text]);
  const may = useMayAdd();
  const found = useMemo(() => search(songs, q), [songs, q]);
  const names = (all) => (q ? search(all.map((a) => ({ ...a, title: a.name })), q).slice(0, 8) : []);
  const [lines, setLines] = useState([]), [more, setMore] = useState(false);
  useEffect(() => { setLines([]); setMore(false); if (q.length < 5) return; let on = true; const t = setTimeout(() => inLyrics(q).then((x) => on && setLines(x)), 250); return () => { on = false; clearTimeout(t); }; }, [q]);
  const said = lines.filter((x) => song[x.id]).slice(0, 12), a = names(artists), b = names(albums), c = names(lists);
  const el = useRef();
  useEffect(() => { el.current?.focus(); el.current?.select(); }, []);
  /** Something found was opened: the words that found it stay for next time. */
  const used = () => { const w = text.trim(); if (w) prefs.set((p) => ({ searched: [w, ...p.searched.filter((x) => x.toLowerCase() !== w.toLowerCase())].slice(0, 6) })); };
  const from = { label: "Search", view: { at: "search" } }, singer = a.find((x) => plain(x.name).startsWith(plain(q))), s = found[0];
  return (
    <div className="page">
      <form className="find" onSubmit={(e) => { e.preventDefault(); used(); }}><Glass /><input ref={el} id="find" value={text} onChange={(e) => setText(e.target.value)} onKeyDown={(e) => e.key === "Escape" && text && (e.stopPropagation(), setText(""))} placeholder="What do you want to hear? Or paste a link from Spotify" aria-label="Search" autoComplete="off" />{text && <Tap label="Clear" type="button" onClick={() => { setText(""); el.current.focus(); }}><X /></Tap>}</form>
      {!q ? <>
        {old.length > 0 && <section className="shelf"><h2><span>Recent searches</span><button className="link" onClick={() => prefs.set({ searched: [] })}>Clear</button></h2><div className="olds">{old.map((x) => <span key={x}><button onClick={() => { setText(x); el.current.focus(); }}><History />{x}</button><button aria-label={`Remove ${x}`} onClick={() => prefs.set({ searched: old.filter((y) => y !== x) })}><X /></button></span>)}</div></section>}
        <section className="shelf"><h2>Browse all</h2><div className="doors"><Doors /></div></section>
      </> : !found.length && !a.length && !b.length && !c.length && !said.length ? <Empty title={`Nothing called "${q}"`}>{may ? "Check the spelling, or add the song to your cloud." : "Check the spelling, or ask for the song."} Lines are found in lyrics you opened before, or downloaded.<br /><button className="btn" onClick={() => go({ at: "upload" })}>{may ? "Add songs" : "Ask for it"}</button></Empty>
        : <div onClickCapture={(e) => e.target.closest("button, .card, .topcard") && used()}>
          <div className="results">
            {singer ? <Top cover={faceOf(singer.name, singer.songs)} round title={singer.name} sub={`Artist · ${many(singer.songs.length, "song")}`} onClick={() => go({ at: "artist", id: singer.name })} play={<PlayOn songs={singer.songs} from={{ label: singer.name, view: { at: "artist", id: singer.name } }} />} />
              : s && <Top cover={s.cover} title={s.title} by={s.artist} sub={`Song · ${s.artist}`} onClick={() => playList(found.map((x) => x.id), s.id, from)} play={<PlayOn songs={found} id={s.id} from={from} />} />}
            {found.length > 0 && <section><h2><span>Songs</span>{found.length > 4 && <button className="link" onClick={() => setMore(!more)}>{more ? "Show less" : `All ${found.length}`}</button>}</h2><Songs songs={found.slice(0, more ? 80 : 4)} from={from} /></section>}
          </div>
          {said.length > 0 && <section><h2>In the lyrics</h2><div className="lines">{said.map((x) => <button key={x.id} onClick={() => playList([x.id], x.id, from, Math.max(0, x.t - 1500))}><Cover s={song[x.id]} size={48} /><span className="who"><b>“{x.text}”</b><small>{song[x.id].title}, {song[x.id].artist}</small></span><Play fill="currentColor" /></button>)}</div></section>}
          {a.length > 0 && <Shelf title="Artists">{a.map(artistCard)}</Shelf>}
          {b.length > 0 && <Shelf title="Albums">{b.map(albumCard)}</Shelf>}
          {c.length > 0 && <Shelf title="Playlists">{c.map(listCard)}</Shelf>}
        </div>}
    </div>
  );
}
