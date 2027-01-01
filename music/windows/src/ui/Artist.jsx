/* Everything of one singer, sorted out. (Android: ui/Artist.kt.) */
import { useMemo, useState } from "react";
import { cloud } from "../lib/cloud.js";
import { playList } from "../lib/player.js";
import { long, many, plain } from "../lib/words.js";
import { counts, singers } from "../lib/wrapped.js";
import { dayTitle, sings, who } from "../lib/recent.js";
import { Cover, Empty } from "./bits.jsx";
import { artistCard, byTrack, Card, faceOf, PlayOn, Shelf, SongCard, useArtists } from "./cards.jsx";
import { Colors, deep } from "./art.jsx";
import { Actions } from "./Lists.jsx";
import { Songs } from "./Songs.jsx";

export function Artist({ id }) {
  const songs = cloud.use((v) => v.songs), song = cloud.use((v) => v.song), plays = cloud.use((v) => v.plays), liked = cloud.use((v) => v.liked), loaded = cloud.use((v) => v.loaded), artists = useArtists();
  const key = who(id), title = artists.find((a) => who(a.name) === key)?.name || id, [more, setMore] = useState(false);
  const x = useMemo(() => {
    const all = songs.filter((s) => sings(s.artist, id)), ids = new Set(all.map((s) => s.id)), n = {};
    let heard = 0;
    for (const p of plays) if (ids.has(p.song)) { heard += p.ms; if (counts(p.ms, song[p.song]?.ms)) n[p.song] = (n[p.song] || 0) + 1; }
    const top = [...all].sort((a, b) => (n[b.id] || 0) * 2 + !!liked[b.id] - (n[a.id] || 0) * 2 - !!liked[a.id] || (b.at || 0) - (a.at || 0));
    const own = all.filter((s) => who(singers(s.artist)[0]) === key), joins = all.filter((s) => !own.includes(s)), by = {};
    for (const s of own) if (s.album) (by[s.album] ??= []).push(s);
    const albums = Object.entries(by).filter(([, l]) => l.length > 1).map(([name, l]) => ({ name, songs: byTrack(l), year: Math.max(...l.map((s) => s.year || 0)) })).sort((a, b) => b.year - a.year);
    const inside = new Set(albums.flatMap((a) => a.songs.map((s) => s.id)));
    const singles = own.filter((s) => !inside.has(s.id)).sort((a, b) => (b.at || 0) - (a.at || 0));
    const beside = new Set(all.flatMap((s) => singers(s.artist).map(who))), genres = new Set(all.map((s) => plain(s.genre)).filter(Boolean));
    const near = artists.filter((a) => who(a.name) !== key).map((a) => [a, (beside.has(who(a.name)) ? 100 : 0) + a.songs.filter((s) => genres.has(plain(s.genre))).length]).filter((a) => a[1] > 0).sort((a, b) => b[1] - a[1]).slice(0, 12).map((a) => a[0]);
    return { all, n, heard, top, albums, singles, joins, near, latest: all.reduce((a, b) => ((b.at || 0) > (a?.at || 0) ? b : a), null) };
  }, [songs, plays, liked, id, artists]);
  const view = { at: "artist", id }, from = { label: title, view }, face = faceOf(title, x.all);
  if (!x.all.length) return loaded ? <Empty title={`No songs by ${title}`}>They were removed, or got another name.</Empty> : null;
  return (
    <div className="page">
      <Colors path={face} className="glow" />
      <header className="head"><Cover path={face} name={title} round className="xl" /><div><small>Artist</small><h1 className={title.length > 24 ? "long" : ""}>{title}</h1><p>{[many(x.all.length, "song"), x.albums.length && many(x.albums.length, "album"), x.heard > 60000 && `you listened ${long(x.heard)}`].filter(Boolean).join(" · ")}</p></div></header>
      <Actions songs={x.top} from={from} color={deep(x.all[0].color, 0.1)} />
      <div className={x.all.length > 2 ? "artisttop" : ""}>
        {x.all.length > 2 && <section><h2>Newest here</h2><div className="latest" onClick={() => playList(x.top.map((s) => s.id), x.latest.id, from)}><span className="lid"><Cover s={x.latest} /><PlayOn songs={x.top} id={x.latest.id} from={from} /></span><b>{x.latest.title}</b><small>{x.latest.album || "Single"} · added {dayTitle(x.latest.at || 0).replace(/^(Today|Yesterday)$/, (d) => d.toLowerCase())}</small></div></section>}
        <section><h2>Top songs</h2><Songs songs={more ? x.top : x.top.slice(0, 5)} from={from} />{x.top.length > 5 && <button className="link showall" onClick={() => setMore(!more)}>{more ? "Show less" : `Show all ${x.top.length}`}</button>}</section>
      </div>
      {x.albums.length > 0 && <Shelf title="Albums">{x.albums.map((a) => <Card key={a.name} title={a.name} sub={[a.year || null, many(a.songs.length, "song")].filter(Boolean).join(" · ")} songs={a.songs} view={{ at: "album", id: a.name }} />)}</Shelf>}
      {x.singles.length > 0 && (x.albums.length > 0 || x.singles.length > 5) && <Shelf title="Singles">{x.singles.map((s) => <SongCard key={s.id} s={s} all={x.singles} label={title} view={view} />)}</Shelf>}
      {x.joins.length > 0 && <Shelf title="With others">{x.joins.map((s) => <SongCard key={s.id} s={s} all={x.joins} label={title} view={view} />)}</Shelf>}
      {x.near.length > 0 && <Shelf title="You might also like">{x.near.map(artistCard)}</Shelf>}
    </div>
  );
}
