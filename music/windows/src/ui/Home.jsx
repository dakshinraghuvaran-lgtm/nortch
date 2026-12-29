/* The first page. (Android: ui/Home.kt.) */
import { useMemo } from "react";
import { Play, Upload } from "lucide-react";
import { cloud, device, left } from "../lib/cloud.js";
import { follow, playList, takeOver, toggle } from "../lib/player.js";
import { mixes, picks } from "../lib/mix.js";
import { clock } from "../lib/words.js";
import { Cover, Empty, go, Mark, Mosaic, openMenu } from "./bits.jsx";
import { albumCard, artistCard, byTrack, coverOf, LikedArt, LikedCard, listCard, ListArt, PlayOn, Shelf, SongCard, useAlbums, useArtists, useLiked, useLists, usePlaying, useRecent } from "./cards.jsx";
import { deep } from "./art.jsx";
import { Artists, LikeButton, songMenu } from "./Songs.jsx";
import { Face, Hello } from "./Hello.jsx";
import { Note, Person } from "./Friends.jsx";
import { ForTwo } from "./Gift.jsx";

const HOME = { label: "Home", view: { at: "home" } };
/** Tiles to jump back in: liked songs, what was played lately (as its album, if there is one), then playlists and new songs. */
function quicks({ songs, song, plays }, albums, lists, likes) {
  const out = new Map(), album = new Map(albums.map((a) => [a.name, a]));
  const one = (s) => ({ key: "s" + s.id, title: s.title, art: <Cover path={s.cover} />, songs, id: s.id, from: HOME });
  const put = (q) => out.has(q.key) || out.set(q.key, q);
  if (likes.length) put({ key: "liked", title: "Liked songs", art: <LikedArt />, songs: likes, from: { label: "Liked songs", view: { at: "liked" } } });
  for (const p of plays) {
    if (out.size >= 6) break;
    const s = song[p.song], a = s && album.get(s.album);
    if (s) put(a?.songs.length > 2 ? { key: "a" + a.name, title: a.name, art: <Cover path={coverOf(a.songs)} />, songs: byTrack(a.songs), from: { label: a.name, view: { at: "album", id: a.name } } } : one(s));
  }
  for (const l of lists.slice(0, 2)) put({ key: "l" + l.id, title: l.name, art: <ListArt l={l} />, songs: l.all, from: { label: l.name, view: { at: "list", id: l.id } } });
  for (const s of songs) { if (out.size >= 8) break; put(one(s)); }
  return [...out.values()].slice(0, Math.floor(Math.min(8, out.size) / 2) * 2);
}
function Tile({ q }) {
  const [mine, on] = usePlaying(q.from.label, q.id);
  const open = () => (!q.id ? go(q.from.view) : mine ? toggle() : playList(q.songs.map((s) => s.id), q.id, q.from));
  return <div className={`tile ${mine ? "now" : ""}`} onClick={open}>{q.art}<button className="t">{q.title}</button>{on && <span className="bars"><i /><i /><i /></span>}<PlayOn songs={q.songs} id={q.id} from={q.from} /></div>;
}

/** A tall card: a picture that melts into the card's own color, with the words on it. */
function Tall({ name, sub, color, view, songs, children }) {
  const [mine] = usePlaying(name);
  return (
    <div className={`tall ${mine ? "now" : ""}`} style={{ "--c": color }} onClick={() => go(view)}>
      <div className="pic">{children}</div>
      <div><button className="t">{name}</button><small>{sub}</small></div>
      {songs && <PlayOn songs={songs} from={{ label: name, view }} />}
    </div>
  );
}
function MixCard({ m }) {
  // The color of what's at the bottom of the picture.
  const all = [...new Map(m.songs.filter((s) => s.cover).map((s) => [s.cover, s])).values()];
  return <Tall name={m.name} sub={m.sub} color={deep((all.length > 3 ? all[2] : all[0] || m.songs[0]).color, 0.09)} view={{ at: "mix", id: m.id }} songs={m.songs}><Mosaic songs={m.songs} /><Mark size={16} /></Tall>;
}
const FaceCard = ({ face, a, b, ...p }) => <Tall {...p} color={b}><span className="cover flat" style={{ background: `linear-gradient(140deg, ${a}, ${b})` }}><Face name={face} /></span></Tall>;

/** A song in the quick picks. */
function Pick({ s, all }) {
  const [mine] = usePlaying(null, s.id), from = { label: "Quick picks", view: { at: "home" } };
  return (
    <div className={`pick ${mine ? "now" : ""}`} onClick={() => (mine ? toggle() : playList(all.map((x) => x.id), s.id, from))} onContextMenu={(e) => openMenu(e, songMenu(s))}>
      <span className="lid"><Cover path={s.cover} size={50} /><PlayOn songs={all} id={s.id} from={from} /></span>
      <span className="who"><b>{s.title}</b><Artists of={s.artist} /></span><LikeButton id={s.id} />
    </div>
  );
}

export function Home() {
  const v = cloud.use(), { songs, song, me, mine, loaded, members, liked, notes, plays } = v, lists = useLists(), likes = useLiked();
  const { recent, often } = useRecent();
  const made = useMemo(() => mixes({ songs, song, plays, liked }), [songs, plays, liked]);
  const albums = useAlbums(), artists = useArtists();
  const quick = useMemo(() => quicks(v, albums, lists, likes), [songs, plays, liked, lists, albums]);
  // (Not after every song: a list that changes while you look at it is no help.)
  const first = useMemo(() => picks(v), [songs, liked, Math.floor(Date.now() / 108e5)]);
  if (!songs.length) {
    return <div className="page"><Hello /><ForTwo />{!loaded ? <p className="lnote">Getting your music…</p> : <Empty title="Your cloud is empty" icon={<Upload />}>Add songs from this PC. They're then on every device where you're signed in.<br /><button className="btn main" onClick={() => go({ at: "upload" })}>Add songs</button></Empty>}</div>;
  }
  const last = left({ me, mine });
  const other = last?.song && last.device !== device() && Date.now() - last.at < 12 * 36e5 && song[last.song] ? last : null;
  const sent = notes.filter((n) => n.to === me.id && !n.seen && song[n.song]).slice(0, 3);
  const others = members.filter((m) => m.id !== me.id);
  const friends = others.filter((m) => m.now?.on && Date.now() - m.now.at < 100000 && song[m.now.song]);
  const fresh = [...albums].sort((a, b) => Math.max(...b.songs.map((s) => s.at || 0)) - Math.max(...a.songs.map((s) => s.at || 0))).slice(0, 12);
  const now = new Date(), year = now.getFullYear() - (now.getMonth() ? 0 : 1), RECENT = { label: "Recently played", view: { at: "home" } };
  return (
    <div className="page home">
      <Hello />
      <ForTwo />
      {sent.map((n) => <Note key={n.id} n={n} big />)}
      {(other || friends.length > 0) && <div className="live">
        {other && <button className="chip" onClick={() => takeOver(other)}><Play fill="currentColor" /><span>Continue <b>{song[other.song].title}</b> from {other.device} at {clock(other.ms)}</span></button>}
        {friends.map((f) => <button key={f.id} className="chip" onClick={() => follow(f.id)} title={`Listen together with ${f.name}`}><Person m={f} size={26} /><span>{f.name} is listening to <b>{song[f.now.song].title}</b></span></button>)}
      </div>}
      <div className="tiles">{quick.map((q) => <Tile key={q.key} q={q} />)}</div>
      {(made.length > 0 || others.length > 0) && <Shelf title="Made for you" className="talls">
        {made.map((m) => <MixCard key={m.id} m={m} />)}
        {others.slice(0, 4).map((m) => <Tall key={m.id} name={`You + ${m.name.split(" ")[0]}`} sub="What you both like, in one list" color={`hsl(${m.hue || 0} 45% 20%)`} view={{ at: "blend", id: m.id }}><span className="cover flat blendart" style={{ background: `linear-gradient(140deg, hsl(${me.hue || 0} 50% 42%), hsl(${m.hue || 0} 45% 20%))` }}><Person m={me} size={82} /><Person m={m} size={82} /></span></Tall>)}
        {songs.length > 3 && <FaceCard name="Guess the song" sub="Ten songs, a few seconds each" face="cool" a="#b4552f" b="#3b1b2b" view={{ at: "guess" }} />}
        {plays.length > 0 && <FaceCard name="Your stats" sub="Goal, streak and badges" face="dance" a="#2f7f86" b="#14283c" view={{ at: "stats" }} />}
      </Shelf>}
      {first.length > 7 && <Shelf title="Quick picks" className="picksline" action={<button className="btn small" onClick={() => playList(first.map((s) => s.id), null, { label: "Quick picks", view: { at: "home" } })}><Play fill="currentColor" />Play all</button>}>{first.map((s) => <Pick key={s.id} s={s} all={first} />)}</Shelf>}
      {(now.getMonth() === 11 || now.getMonth() === 0) && recent.length > 0 && <button className="wrapcall" onClick={() => go({ at: "wrapped", id: year })}><b>Your {year} Wrapped</b><span>See what you played this year</span></button>}
      {recent.length > 2 && <Shelf title="Recently played">{recent.slice(0, 14).map((s) => <SongCard key={s.id} s={s} all={recent.slice(0, 14)} {...RECENT} />)}</Shelf>}
      {often.length > 3 && <Shelf title="On repeat" more={{ at: "often" }}>{often.slice(0, 12).map((s) => <SongCard key={s.id} s={s} all={often} label="On repeat" view={{ at: "often" }} />)}</Shelf>}
      {(lists.length > 0 || likes.length > 0) && <Shelf title="Your playlists" more={{ at: "library", tab: "playlists" }}>{likes.length > 0 && <LikedCard songs={likes} />}{lists.slice(0, 12).map(listCard)}</Shelf>}
      <Shelf title="New in your cloud" more={{ at: "library", tab: "songs" }}>{songs.slice(0, 14).map((s) => <SongCard key={s.id} s={s} all={songs} label="All songs" view={{ at: "library", tab: "songs" }} />)}</Shelf>
      {fresh.length > 1 && <Shelf title="Albums" more={{ at: "library", tab: "albums" }}>{fresh.map(albumCard)}</Shelf>}
      {artists.length > 1 && <Shelf title="Artists" more={{ at: "library", tab: "artists" }}>{[...artists].sort((a, b) => b.songs.length - a.songs.length).slice(0, 12).map(artistCard)}</Shelf>}
    </div>
  );
}
