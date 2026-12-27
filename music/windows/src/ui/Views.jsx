import { useDeferredValue, useEffect, useMemo, useRef, useState } from "react";
import { ArrowDownToLine, CircleCheck, Heart, ListEnd, FileUp, MoreHorizontal, Pause, Pencil, Play, Plus, Search as Glass, Shuffle, Trash2, Upload, Users } from "lucide-react";
import { cloud, device, editList, left, newList, removeList, uid } from "../lib/cloud.js";
import { addLast, deck, follow, playList, queue, shuffle, takeOver, toggle } from "../lib/player.js";
import { download, saved } from "../lib/files.js";
import { clock, long, many, search } from "../lib/words.js";
import { counts, singers } from "../lib/wrapped.js";
import { ask, Cover, Empty, go, Mosaic, openMenu, shut, sure, Tap } from "./bits.jsx";
import { Songs } from "./Songs.jsx";
import { Face, Hello } from "./Hello.jsx";
import { Note, Person } from "./Friends.jsx";
import { mixes } from "../lib/mix.js";
import { prefs } from "../lib/store.js";

/* ---------- groups ---------- */

const group = (songs, keys) => {
  const m = new Map();
  for (const s of songs) for (const k of keys(s)) (m.get(k) || m.set(k, []).get(k)).push(s);
  return [...m].map(([name, list]) => ({ name, songs: list }));
};
export const useArtists = () => { const songs = cloud.use((v) => v.songs); return useMemo(() => group(songs, (s) => singers(s.artist)).sort((a, b) => a.name.localeCompare(b.name)), [songs]); };
export const useAlbums = () => { const songs = cloud.use((v) => v.songs); return useMemo(() => group(songs, (s) => (s.album ? [s.album] : [])).sort((a, b) => a.name.localeCompare(b.name)), [songs]); };
const useRecent = () => {
  const plays = cloud.use((v) => v.plays), song = cloud.use((v) => v.song);
  return useMemo(() => {
    const seen = [...new Set(plays.map((p) => p.song))].filter((id) => song[id]);
    const n = {};
    const since = Date.now() - 30 * 864e5;
    for (const p of plays) if (p.at > since && song[p.song] && counts(p.ms, song[p.song].ms)) n[p.song] = (n[p.song] || 0) + 1;
    const often = Object.entries(n).filter(([, c]) => c > 1).sort((a, b) => b[1] - a[1]).slice(0, 30);
    return { recent: seen.map((id) => song[id]), often: often.map(([id]) => song[id]), n };
  }, [plays, song]);
};
const byTrack = (songs) => [...songs].sort((a, b) => (a.track || 999) - (b.track || 999) || a.title.localeCompare(b.title));

/* ---------- cards ---------- */

function Card({ title, sub, songs, view, round, art, order = (x) => x }) {
  const from = { label: title, view };
  const mine = queue.use((q) => q.from?.label === title && q.now), on = deck.use((d) => d.on);
  return (
    <div className="card" onClick={() => go(view)}>
      <div className="pic">{art || (round ? <Cover path={songs.find((s) => s.cover)?.cover} round /> : <Mosaic songs={songs} />)}
        {songs.length > 0 && <button className="play" aria-label={`Play ${title}`} onClick={(e) => { e.stopPropagation(); if (mine) toggle(); else playList(order(songs).map((s) => s.id), null, from); }}>{mine && on ? <Pause fill="currentColor" /> : <Play fill="currentColor" />}</button>}
      </div>
      <button className="t">{title}</button><small>{sub}</small>
    </div>
  );
}
function Shelf({ title, children, more }) {
  return <section className="shelf"><h2>{title}{more && <button className="link" onClick={() => go(more)}>Show all</button>}</h2><div className="line">{children}</div></section>;
}
const albumCard = (a) => <Card key={a.name} title={a.name} sub={[...new Set(a.songs.flatMap((s) => singers(s.artist)))].slice(0, 2).join(", ")} songs={a.songs} order={byTrack} view={{ at: "album", id: a.name }} />;
const artistCard = (a) => <Card key={a.name} title={a.name} sub={many(a.songs.length, "song")} songs={a.songs} round view={{ at: "artist", id: a.name }} />;
const listCard = (l, song) => <Card key={l.id} title={l.name} sub={`${many(l.songs.filter((id) => song[id]).length, "song")}${l.together ? " · together" : ""}`} songs={l.songs.map((id) => song[id]).filter(Boolean)} view={{ at: "list", id: l.id }} />;

/* ---------- home ---------- */

export function Home() {
  const { songs, song, me, mine, lists, loaded, members, liked, notes, plays } = cloud.use();
  const { recent, often } = useRecent();
  const made = useMemo(() => mixes({ songs, song, plays, liked }), [songs, plays, liked]);
  const albums = useAlbums(), artists = useArtists();
  if (!songs.length) {
    return <div className="page"><Hello />{!loaded ? <p className="lnote">Getting your music…</p> : <Empty title="Your cloud is empty" icon={<Upload />}>Add songs from this PC. They're then on every device where you're signed in.<br /><button className="btn main" onClick={() => go({ at: "upload" })}>Add songs</button></Empty>}</div>;
  }
  const last = left({ me, mine });
  const other = last?.song && last.device !== device() && Date.now() - last.at < 12 * 36e5 && song[last.song] ? last : null;
  const sent = notes.filter((n) => n.to === me.id && !n.seen && song[n.song]).slice(0, 3);
  const others = members.filter((m) => m.id !== me.id);
  const friends = members.filter((m) => m.id !== me.id && m.now?.on && Date.now() - m.now.at < 100000 && song[m.now.song]);
  const recentAlbums = [...albums].sort((a, b) => Math.max(...b.songs.map((s) => s.at || 0)) - Math.max(...a.songs.map((s) => s.at || 0))).slice(0, 12);
  const likes = songs.filter((s) => liked[s.id]);
  const quick = recent.slice(0, 6).length >= 3 ? recent.slice(0, 6) : songs.slice(0, 6);
  const year = new Date().getFullYear();
  return (
    <div className="page">
      <Hello />
      {sent.map((n) => <Note key={n.id} n={n} big />)}
      {(other || friends.length > 0) && <div className="live">
        {other && <button className="chip" onClick={() => takeOver(other)}><Play fill="currentColor" /><span>Continue <b>{song[other.song].title}</b> from {other.device} at {clock(other.ms)}</span></button>}
        {friends.map((f) => <button key={f.id} className="chip" onClick={() => follow(f.id)} title={`Listen together with ${f.name}`}><Person m={f} size={26} /><span>{f.name} is listening to <b>{song[f.now.song].title}</b></span></button>)}
      </div>}
      <div className="quick">{quick.map((s) => <button key={s.id} onClick={() => playList(quick.map((x) => x.id), s.id, { label: "Home", view: { at: "home" } })}><Cover path={s.cover} size={64} /><b>{s.title}</b></button>)}</div>
      {(made.length > 0 || others.length > 0) && <Shelf title="Made for you">{made.map((m) => <MixCard key={m.id} m={m} />)}{others.slice(0, 4).map((m) => <div key={m.id} className="card mixcard" onClick={() => go({ at: "blend", id: m.id })}><div className="pic"><span className="cover blendart"><Person m={me} size={70} /><Person m={m} size={70} /></span></div><button className="t">You + {m.name.split(" ")[0]}</button><small>Blend</small></div>)}</Shelf>}
      {(new Date().getMonth() === 11 || new Date().getMonth() === 0) && recent.length > 0 && <button className="wrapcall" onClick={() => go({ at: "wrapped", id: new Date().getMonth() ? year : year - 1 })}><b>Your {new Date().getMonth() ? year : year - 1} Wrapped</b><span>See what you played this year</span></button>}
      {often.length > 3 && <Shelf title="On repeat">{[<Card key="r" title="On repeat" sub="What you play most this month" songs={often} view={{ at: "often" }} />, ...often.slice(0, 10).map((s) => <SongCard key={s.id} s={s} all={often} label="On repeat" view={{ at: "often" }} />)]}</Shelf>}
      <Shelf title="New in your cloud" more={{ at: "library" }}>{songs.slice(0, 14).map((s) => <SongCard key={s.id} s={s} all={songs} label="All songs" view={{ at: "library" }} />)}</Shelf>
      {(lists.length > 0 || likes.length > 0) && <Shelf title="Your playlists" more={{ at: "library", tab: "playlists" }}>{likes.length > 0 && <LikedCard songs={likes} />}{lists.slice(0, 12).map((l) => listCard(l, song))}</Shelf>}
      {recentAlbums.length > 1 && <Shelf title="Albums" more={{ at: "library", tab: "albums" }}>{recentAlbums.map(albumCard)}</Shelf>}
      {artists.length > 1 && <Shelf title="Artists" more={{ at: "library", tab: "artists" }}>{[...artists].sort((a, b) => b.songs.length - a.songs.length).slice(0, 12).map(artistCard)}</Shelf>}
    </div>
  );
}
/** A mix looks like its first cover, out of focus, with its name on it. */
const HUES = { daily: 14, again: 265, fresh: 160 };
function MixCard({ m }) {
  const mine = queue.use((q) => q.from?.label === m.name && q.now), on = deck.use((d) => d.on);
  const view = { at: "mix", id: m.id };
  const hue = HUES[m.id] ?? [...m.id].reduce((h, c) => (h * 31 + c.codePointAt(0)) % 360, 7);
  return <div className="card mixcard" onClick={() => go(view)}><div className="pic"><span className="cover mixart" style={{ "--h": hue }}><Cover path={m.songs.find((s) => s.cover)?.cover} /><b>{m.name}</b></span><button className="play" aria-label={`Play ${m.name}`} onClick={(e) => { e.stopPropagation(); if (mine) toggle(); else playList(m.songs.map((s) => s.id), null, { label: m.name, view }); }}>{mine && on ? <Pause fill="currentColor" /> : <Play fill="currentColor" />}</button></div><button className="t">{m.name}</button><small>{m.sub}</small></div>;
}
function SongCard({ s, all, label, view }) {
  const mine = queue.use((q) => q.now === s.id), on = deck.use((d) => d.on);
  const play = () => (mine ? toggle() : playList(all.map((x) => x.id), s.id, { label, view }));
  return <div className="card" onClick={play}><div className="pic"><Cover path={s.cover} /><button className="play" aria-label={`Play ${s.title}`} onClick={(e) => { e.stopPropagation(); play(); }}>{mine && on ? <Pause fill="currentColor" /> : <Play fill="currentColor" />}</button></div><span className="t">{s.title}</span><small>{s.artist}</small></div>;
}
const LikedArt = () => <span className="cover liked"><Heart fill="currentColor" /></span>;
const LikedCard = ({ songs }) => <Card title="Liked songs" sub={many(songs.length, "song")} songs={songs} art={<LikedArt />} view={{ at: "liked" }} />;

/* ---------- search ---------- */

export function Search() {
  const songs = cloud.use((v) => v.songs), lists = cloud.use((v) => v.lists), song = cloud.use((v) => v.song);
  const [text, setText] = useState(Search.last || "");
  Search.last = text;
  const q = useDeferredValue(text);
  const artists = useArtists(), albums = useAlbums();
  const found = useMemo(() => search(songs, q), [songs, q]);
  const names = (all) => search(all.map((a) => ({ ...a, title: a.name })), q).slice(0, 6);
  const el = useRef();
  useEffect(() => { el.current?.focus(); el.current?.select(); }, []);
  const a = q.trim() ? names(artists) : [], b = q.trim() ? names(albums) : [], c = q.trim() ? names(lists) : [];
  return (
    <div className="page">
      <label className="find"><Glass /><input ref={el} id="find" value={text} onChange={(e) => setText(e.target.value)} placeholder="Songs, artists, films, playlists" aria-label="Search" /></label>
      {!q.trim() ? <section className="shelf"><h2>Artists</h2><div className="grid">{artists.slice(0, 40).map(artistCard)}</div></section>
        : !found.length && !a.length && !b.length && !c.length ? <Empty title={`Nothing called "${q.trim()}"`}>Check the spelling, or add the song to your cloud.<br /><button className="btn" onClick={() => go({ at: "upload" })}>Add songs</button></Empty>
        : <>
          {found.length > 0 && <section><h2>Songs</h2><Songs songs={found.slice(0, 60)} from={{ label: `"${q.trim()}"`, view: { at: "search" } }} /></section>}
          {a.length > 0 && <Shelf title="Artists">{a.map(artistCard)}</Shelf>}
          {b.length > 0 && <Shelf title="Albums">{b.map(albumCard)}</Shelf>}
          {c.length > 0 && <Shelf title="Playlists">{c.map((l) => listCard(l, song))}</Shelf>}
        </>}
    </div>
  );
}

/* ---------- library ---------- */

const TABS = [["songs", "Songs"], ["playlists", "Playlists"], ["albums", "Albums"], ["artists", "Artists"], ["downloads", "Downloaded"]];
const SORTS = { new: ["Newest first", null], name: ["By name", (a, b) => a.title.localeCompare(b.title)], artist: ["By artist", (a, b) => a.artist.localeCompare(b.artist) || a.title.localeCompare(b.title)] };
export function Library({ tab = "songs" }) {
  const { songs, lists, song, liked } = cloud.use();
  const kept = saved.use();
  const artists = useArtists(), albums = useAlbums();
  const sort = prefs.use((p) => p.sort) || "new";
  const shown = useMemo(() => (SORTS[sort][1] ? [...songs].sort(SORTS[sort][1]) : songs), [songs, sort]);
  const down = shown.filter((s) => kept[s.id]?.keep);
  const likes = songs.filter((s) => liked[s.id]);
  const from = { label: "All songs", view: { at: "library" } };
  return (
    <div className="page">
      <h1>Library</h1>
      <div className="tabs wide">{TABS.map(([id, name]) => <button key={id} className={tab === id ? "on" : ""} onClick={() => go({ at: "library", tab: id })}>{name}</button>)}</div>
      {tab === "songs" && <><Bar songs={shown} from={from} right={<select aria-label="Order" value={sort} onChange={(e) => prefs.set({ sort: e.target.value })}>{Object.entries(SORTS).map(([k, [n]]) => <option key={k} value={k}>{n}</option>)}</select>} /><Songs songs={shown} from={from} /></>}
      {tab === "playlists" && <div className="grid"><div className="card" onClick={makeList}><div className="pic"><span className="cover add"><Plus /></span></div><button className="t">New playlist</button><small>Yours, or together</small></div><div className="card" onClick={() => go({ at: "bring" })}><div className="pic"><span className="cover add"><FileUp /></span></div><button className="t">Bring from Spotify</button><small>Your playlists there</small></div><LikedCard songs={likes} />{lists.map((l) => listCard(l, song))}</div>}
      {tab === "albums" && <div className="grid">{albums.map(albumCard)}</div>}
      {tab === "artists" && <div className="grid">{artists.map(artistCard)}</div>}
      {tab === "downloads" && (down.length ? <><Bar songs={down} from={{ label: "Downloaded", view: { at: "library", tab: "downloads" } }} /><Songs songs={down} from={{ label: "Downloaded", view: { at: "library", tab: "downloads" } }} /></>
        : <Empty title="Nothing downloaded" icon={<ArrowDownToLine />}>Downloaded songs play without internet. Use the arrow on a song, an album or a playlist.</Empty>)}
    </div>
  );
}

/** Play, shuffle, download… for a list of songs. */
function Bar({ songs, from, right, children }) {
  const ids = songs.map((s) => s.id);
  const mine = queue.use((q) => q.from?.label === from.label && q.now && ids.includes(q.now)), on = deck.use((d) => d.on);
  const mixed = queue.use((q) => q.shuffle);
  const kept = saved.use();
  const all = songs.length > 0 && songs.every((s) => kept[s.id]?.keep);
  if (!songs.length) return <div className="bar">{children}</div>;
  return (
    <div className="bar">
      <button className="play big" aria-label={mine && on ? "Pause" : "Play"} onClick={() => (mine ? toggle() : playList(ids, null, from))}>{mine && on ? <Pause fill="currentColor" /> : <Play fill="currentColor" />}</button>
      <Tap label="Shuffle" on={mixed} onClick={() => shuffle(!mixed)}><Shuffle /></Tap>
      <Tap label={all ? "All downloaded" : "Download all"} on={all} onClick={() => !all && download(songs)}>{all ? <CircleCheck /> : <ArrowDownToLine />}</Tap>
      <Tap label="Add all to queue" onClick={() => addLast(ids)}><ListEnd /></Tap>
      {children}
      <span className="grow" />
      <span className="soft">{many(songs.length, "song")}, {long(songs.reduce((n, s) => n + (s.ms || 0), 0))}</span>
      {right}
    </div>
  );
}

/* ---------- one album, artist, playlist… ---------- */

export function makeList() { ask(<ListForm />); }
function ListForm({ l }) {
  const [v, set] = useState({ name: l?.name || "", together: !!l?.together });
  return (
    <form onSubmit={(e) => { e.preventDefault(); const name = v.name.trim() || "New playlist"; if (l) editList(l.id, { name, together: v.together }); else go({ at: "list", id: newList(name, [], v.together) }); shut(); }}>
      <h2>{l ? "Edit playlist" : "New playlist"}</h2>
      <label>Name<input autoFocus value={v.name} onChange={(e) => set({ ...v, name: e.target.value })} /></label>
      <label className="check"><input type="checkbox" checked={v.together} onChange={(e) => set({ ...v, together: e.target.checked })} /><span>Together<small>Everyone in your cloud sees it and can add songs.</small></span></label>
      <div className="row end"><button type="button" className="btn" onClick={shut}>Cancel</button><button className="btn main">{l ? "Save" : "Create"}</button></div>
    </form>
  );
}
function Head({ kind, title, sub, songs, art, round }) {
  return <header className="head">{art || (round ? <Cover path={songs.find((s) => s.cover)?.cover} round className="xl" /> : <Mosaic songs={songs} className="xl" />)}<div><small>{kind}</small><h1>{title}</h1>{sub && <p>{sub}</p>}</div></header>;
}
export function Collection({ at, id }) {
  const { songs, song, lists, liked, members, loaded, plays } = cloud.use();
  const mix = useMemo(() => at === "mix" && mixes({ songs, song, plays, liked }).find((m) => m.id === id), [at, id, songs]);
  const { often, n } = useRecent();
  const albums = useAlbums();
  const view = { at, id };
  if (at === "list") {
    const l = lists.find((x) => x.id === id);
    if (!l) return loaded ? <Empty title="This playlist is gone">It was deleted, or isn't shared any more.</Empty> : null;
    const own = l.owner === uid();
    const all = l.songs.map((x) => song[x]).filter(Boolean);
    const who = members.find((m) => m.id === l.owner)?.name;
    return (
      <div className="page">
        <Head kind={l.together ? "Playlist, together" : "Playlist"} title={l.name} sub={own ? null : `By ${who || "a friend"}`} songs={all} />
        <Bar songs={all} from={{ label: l.name, view }}>
          {own && <Tap label="More" onClick={(e) => openMenu(e, [[<Pencil />, "Edit playlist", () => ask(<ListForm l={l} />)], [<Users />, l.together ? "Make it only mine" : "Share with everyone here", () => editList(l.id, { together: !l.together })], null, [<Trash2 />, "Delete playlist", () => sure(`Delete "${l.name}"?`, "The songs stay in your cloud.", "Delete", () => { go({ at: "library", tab: "playlists" }); removeList(l.id); }), "bad"]])}><MoreHorizontal /></Tap>}
        </Bar>
        {l.want?.length > 0 && <details className="found"><summary><span className="who"><b>{many(l.want.length, "song")} not in your cloud yet</b><small>They join by themselves once you add them.</small></span></summary><ul>{l.want.map((w) => <li key={w}>{w.slice(0, w.lastIndexOf("|"))}<small>{w.slice(w.lastIndexOf("|") + 1)}</small></li>)}</ul></details>}
        {all.length ? <Songs songs={all} from={{ label: l.name, view }} list={l} /> : <Empty title="No songs yet">Right-click a song, then Add to playlist.</Empty>}
      </div>
    );
  }
  if (at === "artist") {
    const all = songs.filter((s) => singers(s.artist).includes(id));
    const theirs = albums.filter((a) => a.songs.some((s) => all.includes(s)));
    return <div className="page"><Head kind="Artist" title={id} songs={all} round /><Bar songs={all} from={{ label: id, view }} /><Songs songs={all} from={{ label: id, view }} />{theirs.length > 0 && <Shelf title="Albums">{theirs.map(albumCard)}</Shelf>}</div>;
  }
  if (at === "mix" && !mix) return <Empty title="This mix is gone">New ones come every day.</Empty>;
  const kinds = {
    mix: () => ["Made for you", mix.name, mix.songs, `${mix.sub}. New every day.`],
    album: () => { const all = byTrack(songs.filter((s) => s.album === id)); return ["Album", id, all, [...new Set(all.flatMap((s) => singers(s.artist)))].slice(0, 4).join(", ") + (all[0]?.year ? ` · ${all[0].year}` : "")]; },
    liked: () => ["Playlist", "Liked songs", songs.filter((s) => liked[s.id]).sort((a, b) => liked[b.id] - liked[a.id]), null, <span className="cover xl liked"><Heart fill="currentColor" /></span>],
    often: () => ["Made for you", "On repeat", often, "What you play most this month"],
  };
  const [kind, title, all, sub, art] = kinds[at]();
  return <div className="page"><Head kind={kind} title={title} sub={sub} songs={all} art={art} /><Bar songs={all} from={{ label: title, view }} />{all.length ? <Songs songs={all} from={{ label: title, view }} plays={at === "often" ? n : null} album={at === "album"} /> : <Empty title="Nothing here yet"><Face name="nolyrics" className="bigface" /><br />{at === "liked" ? "Tap the heart on a song to keep it here." : "Play some music first."}</Empty>}</div>;
}
