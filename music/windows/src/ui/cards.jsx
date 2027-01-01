/* Songs in groups (albums, artists, playlists), and the cards they're shown on. */
import { useEffect, useMemo, useRef, useState } from "react";
import { ChevronLeft, ChevronRight, Heart, Pause, Play } from "lucide-react";
import { cloud } from "../lib/cloud.js";
import { deck, playList, queue, toggle } from "../lib/player.js";
import { many } from "../lib/words.js";
import { counts, singers } from "../lib/wrapped.js";
import { songsOf } from "../lib/next.js";
import { spellings, who } from "../lib/recent.js";
import { calm, Cover, go, Mosaic } from "./bits.jsx";

const group = (songs, keys) => {
  const m = new Map();
  for (const s of songs) for (const k of keys(s)) (m.get(k) || m.set(k, []).get(k)).push(s);
  return [...m].map(([name, list]) => ({ name, songs: list }));
};
/** (One singer, however the songs spell the name.) */
export const useArtists = () => { const songs = cloud.use((v) => v.songs); return useMemo(() => { const names = spellings(songs.map((s) => s.artist)); return group(songs, (s) => new Set(singers(s.artist).map((a) => names.get(who(a))))).sort((a, b) => a.name.localeCompare(b.name)); }, [songs]); };
export const useAlbums = () => { const songs = cloud.use((v) => v.songs); return useMemo(() => group(songs, (s) => (s.album ? [s.album] : [])).sort((a, b) => a.name.localeCompare(b.name)), [songs]); };
/** My playlists, each with its songs (`all`); the ones that fill themselves too. */
export const useLists = () => {
  const lists = cloud.use((v) => v.lists), songs = cloud.use((v) => v.songs), song = cloud.use((v) => v.song), plays = cloud.use((v) => v.plays), liked = cloud.use((v) => v.liked);
  return useMemo(() => lists.map((l) => ({ ...l, all: songsOf(l, { songs, song, plays, liked }) })), [lists, songs, plays, liked]);
};
export const useLiked = () => { const songs = cloud.use((v) => v.songs), liked = cloud.use((v) => v.liked); return useMemo(() => songs.filter((s) => liked[s.id]).sort((a, b) => liked[b.id] - liked[a.id]), [songs, liked]); };
/** What was played lately, and what's played a lot this month (`n`: how often). */
export const useRecent = () => {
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
export const byTrack = (songs) => [...songs].sort((a, b) => (a.track || 999) - (b.track || 999) || a.title.localeCompare(b.title));
export const coverOf = (songs) => songs.find((s) => s.cover)?.cover;
/** An artist's picture: from a song of their own, before one they only join. */
export const faceOf = (name, songs) => songs.find((s) => s.cover && who(singers(s.artist)[0] || "") === who(name))?.cover || coverOf(songs);
export const byWho = (songs, n = 2) => [...new Set(songs.flatMap((s) => singers(s.artist)))].slice(0, n).join(", ");

/* ---------- pictures ---------- */

export const ListArt = ({ l, className }) => (l.cover ? <Cover path={l.cover} className={className} /> : <Mosaic songs={l.all} name={l.name} className={className} />);
export const LikedArt = ({ className = "" }) => <span className={`cover liked ${className}`}><Heart fill="currentColor" /></span>;

/** Is this playing? A list by its name, a song by itself. */
export const usePlaying = (label, id) => { const mine = queue.use((q) => (id ? q.now === id : !!q.now && q.from?.label === label)), on = deck.use((d) => d.on); return [mine, mine && on]; };
/** Plays a list (or one song of it, `id`); pauses it when it's on. */
export function PlayOn({ songs, from, id, className = "" }) {
  const [mine, on] = usePlaying(from.label, id);
  if (!songs.length) return null;
  return <button className={`play ${className}`} aria-label={on ? "Pause" : `Play ${id ? songs.find((s) => s.id === id)?.title : from.label}`} onClick={(e) => { e.stopPropagation(); if (mine) toggle(); else playList(songs.map((s) => s.id), id ?? null, from); }}>{on ? <Pause fill="currentColor" /> : <Play fill="currentColor" />}</button>;
}

/* ---------- cards ---------- */

export function Card({ title, sub, songs, view, round, art, menu, order = (x) => x }) {
  const [mine] = usePlaying(title);
  return (
    <div className={`card ${mine ? "now" : ""}`} onClick={() => go(view)} onContextMenu={menu}>
      <div className="pic">{art || (round ? <Cover path={faceOf(title, songs)} name={title} round /> : <Mosaic songs={songs} name={title} by={view.at === "album" ? byWho(songs) : ""} />)}<PlayOn songs={order(songs)} from={{ label: title, view }} /></div>
      <button className="t">{title}</button><small>{sub}</small>
    </div>
  );
}
export function SongCard({ s, all, label, view }) {
  const [mine] = usePlaying(null, s.id);
  return <div className={`card ${mine ? "now" : ""}`} onClick={() => (mine ? toggle() : playList(all.map((x) => x.id), s.id, { label, view }))}><div className="pic"><Cover s={s} /><PlayOn songs={all} id={s.id} from={{ label, view }} /></div><span className="t">{s.title}</span><small>{s.artist}</small></div>;
}
export const albumCard = (a) => <Card key={a.name} title={a.name} sub={byWho(a.songs)} songs={a.songs} order={byTrack} view={{ at: "album", id: a.name }} />;
export const artistCard = (a) => <Card key={a.name} title={a.name} sub={many(a.songs.length, "song")} songs={a.songs} round view={{ at: "artist", id: a.name }} />;
export const listCard = (l) => <Card key={l.id} title={l.name} sub={`${many(l.all.length, "song")}${l.rule ? ", fills itself" : ""}${l.together ? " · together" : ""}`} songs={l.all} art={<ListArt l={l} />} view={{ at: "list", id: l.id }} />;
export const LikedCard = ({ songs }) => <Card title="Liked songs" sub={many(songs.length, "song")} songs={songs} art={<LikedArt />} view={{ at: "liked" }} />;

/** A row that goes on to the side. The arrows are there when there's more. */
export function Shelf({ title, children, more, action, className = "" }) {
  const el = useRef(), [at, setAt] = useState([false, false]);
  const look = () => { const e = el.current; if (!e) return; const a = e.scrollLeft > 4, b = e.scrollLeft < e.scrollWidth - e.clientWidth - 4; setAt((v) => (v[0] === a && v[1] === b ? v : [a, b])); };
  useEffect(() => { look(); const o = new ResizeObserver(look); o.observe(el.current); return () => o.disconnect(); }, []);
  useEffect(look, [children]);
  const move = (d) => el.current.scrollBy({ left: d * (el.current.clientWidth - 120), behavior: calm() ? "auto" : "smooth" });
  return (
    <section className="shelf">
      <h2>{more ? <button className="all" title="Show all" onClick={() => go(more)}>{title}<ChevronRight /></button> : <span>{title}</span>}{action}
        {(at[0] || at[1]) && <span className="arrows"><button aria-label={`${title}: back`} disabled={!at[0]} onClick={() => move(-1)}><ChevronLeft /></button><button aria-label={`${title}: more`} disabled={!at[1]} onClick={() => move(1)}><ChevronRight /></button></span>}
      </h2>
      <div className={`line ${className}`} ref={el} onScroll={look}>{children}</div>
    </section>
  );
}
