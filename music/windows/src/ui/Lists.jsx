/* The library, and one playlist, album or artist of it. (Android: ui/Shelves.kt, ui/Page.kt.) */
import { Fragment, useEffect, useMemo, useRef, useState } from "react";
import { createPortal } from "react-dom";
import { ArrowDownToLine, ArrowDownUp, CircleCheck, Eraser, Check, LayoutGrid, Link2, Search as Glass, LibraryBig, ListChecks, ListEnd, ListPlus, MoreHorizontal, Pencil, Pin, PinOff, Play, Plus, Rows3, Shuffle, Trash2, Upload, Users, WandSparkles, X } from "lucide-react";
import { addToList, cloud, editList, newList, removeList, takeFromList, mayAdd, uid, useMayAdd } from "../lib/cloud.js";
import { addLast, playList, queue, shuffle } from "../lib/player.js";
import { download, saved } from "../lib/files.js";
import { long, many, plain, search } from "../lib/words.js";
import { singers } from "../lib/wrapped.js";
import { unwish } from "../lib/bring.js";
import { picks } from "../lib/mix.js";
import { who as singer } from "../lib/recent.js";
import { mixes } from "../lib/mix.js";
import { RULE, smart } from "../lib/next.js";
import { sendCover } from "../lib/upload.js";
import { prefs, toast } from "../lib/store.js";
import { ask, Cover, Empty, go, Mosaic, openMenu, shut, sure, Tap } from "./bits.jsx";
import { byTrack, byWho, Card, coverOf, faceOf, LikedArt, ListArt, PlayOn, useAlbums, useArtists, useLiked, useLists, usePlaying, useRecent } from "./cards.jsx";
import { Colors, deep } from "./art.jsx";
import { Songs } from "./Songs.jsx";
import { Face } from "./Hello.jsx";
import { chosen } from "./Tidy.jsx";
import { Ask, askLink } from "./Link.jsx";

/* ---------- library ---------- */

const TABS = [["playlists", "Playlists"], ["songs", "Songs"], ["albums", "Albums"], ["artists", "Artists"], ["downloads", "Downloaded"]];
const SORTS = { new: ["Newest first", null], name: ["By name", (a, b) => a.title.localeCompare(b.title)], artist: ["By artist", (a, b) => a.artist.localeCompare(b.artist) || a.title.localeCompare(b.title)] };
const AllArt = () => <span className="cover allsongs"><LibraryBig /></span>;
const DownArt = ({ className = "" }) => <span className={`cover down ${className}`}><ArrowDownToLine /></span>;

const letter = (t) => { const c = [...t.trim()].find((x) => /[\p{L}\p{N}]/u.test(x))?.toUpperCase() || "#"; return /\p{L}/u.test(c) ? c : "#"; };
/** Playlists, albums and artists as one list: my pins, then what was played last, or A to Z. `head`: what begins there. */
function useThings(tab, az) {
  const pins = prefs.use((p) => p.pins) || [];
  const songs = cloud.use((v) => v.songs), plays = cloud.use((v) => v.plays), kept = saved.use();
  const lists = useLists(), albums = useAlbums(), artists = useArtists(), likes = useLiked();
  return useMemo(() => {
    const played = {}, out = [], down = songs.filter((s) => kept[s.id]?.keep);
    for (const p of plays) played[p.song] ??= p.at;
    const last = (l, or) => Math.max(0, ...l.map((s) => played[s.id] || 0)) || or || 0, added = (l) => Math.max(0, ...l.map((s) => s.at || 0));
    if (tab === "all") out.push({ key: "songs", pin: true, title: "All songs", sub: many(songs.length, "song"), songs, art: <AllArt />, view: { at: "library", tab: "songs" } });
    if (tab === "all" || tab === "playlists") {
      out.push({ key: "liked", pin: true, title: "Liked songs", sub: `Playlist · ${many(likes.length, "song")}`, songs: likes, art: <LikedArt />, view: { at: "liked" } });
      if (down.length) out.push({ key: "down", pin: true, title: "Downloaded", sub: `On this PC · ${many(down.length, "song")}`, songs: down, art: <DownArt />, view: { at: "library", tab: "downloads" } });
      for (const l of lists) out.push({ key: "l" + l.id, title: l.name, sub: `${l.together ? "Together" : l.rule ? "Fills itself" : "Playlist"} · ${many(l.all.length, "song")}`, songs: l.all, art: <ListArt l={l} />, view: { at: "list", id: l.id }, at: last(l.all, l.at) });
    }
    // (A song that came alone would fill the page with an album and an artist of one song. They're under Albums and Artists.)
    if (tab === "all" || tab === "albums") for (const a of albums) if (tab !== "all" || a.songs.length > 1) out.push({ key: "a" + a.name, title: a.name, sub: `${a.songs.length > 1 ? "Album" : "Single"} · ${byWho(a.songs)}`, by: byWho(a.songs), songs: byTrack(a.songs), view: { at: "album", id: a.name }, at: last(a.songs, added(a.songs)) });
    if (tab === "all" || tab === "artists") for (const a of artists) if (tab !== "all" || a.songs.length > 1 || artists.length < 13) out.push({ key: "r" + singer(a.name), title: a.name, sub: `Artist · ${many(a.songs.length, "song")}`, songs: a.songs, round: true, view: { at: "artist", id: a.name }, at: last(a.songs, added(a.songs)) });
    const place = (x) => { const i = pins.indexOf(x.key); return i < 0 ? 999 : i; }, alone = (x) => tab === "albums" && x.songs.length === 1;
    out.sort((a, b) => !!b.pin - !!a.pin || place(a) - place(b) || alone(a) - alone(b) || (az ? a.title.localeCompare(b.title) : (b.at || 0) - (a.at || 0)));
    const split = out.some(alone) && out.some((x) => x.songs.length > 1);
    let was = "";
    for (const x of out) {
      x.pinned = pins.includes(x.key);
      if (x.pin || x.pinned) continue;
      const h = split ? (alone(x) ? "Singles" : "Albums") : az && out.length > 12 ? letter(x.title) : "";
      if (h && h !== was) x.head = h;
      was = h;
    }
    return out;
  }, [tab, az, songs, plays, kept, lists, albums, artists, likes, pins]);
}
const pin = (key) => { const l = prefs.get().pins || []; prefs.set({ pins: l.includes(key) ? l.filter((k) => k !== key) : [...l, key] }); };
const thingMenu = (x) => (e) => { const from = { label: x.title, view: x.view }, ids = x.songs.map((s) => s.id); openMenu(e, [
  ...(ids.length ? [[<Play />, "Play", () => playList(ids, null, from)], [<Shuffle />, "Shuffle", () => { shuffle(true); playList(ids, null, from); }], [<ListEnd />, "Add to queue", () => addLast(ids)], [<ArrowDownToLine />, "Download", () => download(x.songs)]] : []),
  ...(!x.pin ? [null, [x.pinned ? <PinOff /> : <Pin />, x.pinned ? "Unpin" : "Pin to the top", () => pin(x.key)]] : []),
]); };
const Sub = ({ x }) => <>{x.pinned && <Pin className="pinned" fill="currentColor" aria-label="Pinned" />}{x.sub}</>;
function Thing({ x }) {
  const [mine] = usePlaying(x.title);
  return <div className={`thing ${mine ? "now" : ""}`} onClick={() => go(x.view)} onContextMenu={thingMenu(x)}><span className="lid">{x.art || <Cover path={x.round ? faceOf(x.title, x.songs) : coverOf(x.songs)} name={x.title} by={x.by} round={x.round} />}<PlayOn songs={x.songs} from={{ label: x.title, view: x.view }} /></span><span className="who"><button className="t">{x.title}</button><small><Sub x={x} /></small></span></div>;
}
const newThing = (e) => openMenu(e, [
  [<ListPlus />, "Playlist", makeList],
  [<WandSparkles />, "Playlist that fills itself", () => ask(<ListForm rule={{ ...RULE }} />)],
  [<Link2 />, "Playlist from Spotify", () => askLink()],
  ...(mayAdd() ? [null, [<Upload />, "Songs from this PC", () => go({ at: "upload" })]] : []),
]);

export function Library({ tab = "all" }) {
  const songs = cloud.use((v) => v.songs), kept = saved.use(), order = prefs.use((p) => p.order) || {}, az = order[tab] ?? (tab === "albums" || tab === "artists"), rows = prefs.use((p) => p.rows), sort = prefs.use((p) => p.sort) || "new";
  const shown = useMemo(() => (SORTS[sort][1] ? [...songs].sort(SORTS[sort][1]) : songs), [songs, sort]);
  const down = useMemo(() => shown.filter((s) => kept[s.id]?.keep), [shown, kept]);
  const things = useThings(tab, az), flat = tab === "songs" || tab === "downloads", list = tab === "songs" ? shown : down;
  const from = { label: tab === "songs" ? "All songs" : "Downloaded", view: { at: "library", tab } };
  return (
    <div className="page">
      <div className="split"><h1>Your Library</h1><button className="btn" onClick={() => go({ at: "tidy" })}><Eraser />Tidy up</button><button className="btn" onClick={newThing}><Plus />New</button></div>
      <div className="chips">
        {tab !== "all" && <Tap label="Show everything" onClick={() => go({ at: "library" })}><X /></Tap>}
        {TABS.map(([id, name]) => <button key={id} aria-pressed={tab === id} className={tab === id ? "on" : ""} onClick={() => go(tab === id ? { at: "library" } : { at: "library", tab: id })}>{name}</button>)}
        <span className="grow" />
        {flat ? <select aria-label="Order" value={sort} onChange={(e) => prefs.set({ sort: e.target.value })}>{Object.entries(SORTS).map(([k, [n]]) => <option key={k} value={k}>{n}</option>)}</select>
          : <span className="how2"><button className="by" onClick={() => prefs.set({ order: { ...order, [tab]: !az } })}><ArrowDownUp />{az ? "A to Z" : "Recents"}</button><Tap label={rows ? "As squares" : "As a list"} onClick={() => prefs.set({ rows: !rows })}>{rows ? <LayoutGrid /> : <Rows3 />}</Tap></span>}
      </div>
      {!flat ? <>
        {rows ? <div className="things">{things.map((x) => <Fragment key={x.key}>{x.head && <h2 className="abc">{x.head}</h2>}<Thing x={x} /></Fragment>)}</div>
          : <div className="grid">{things.map((x) => <Fragment key={x.key}>{x.head?.length > 1 && <h2 className="abc">{x.head}</h2>}<Card title={x.title} sub={<Sub x={x} />} songs={x.songs} view={x.view} round={x.round} art={x.art} menu={thingMenu(x)} /></Fragment>)}</div>}
        {things.length < 3 && <p className="soft">Playlists you make show here. Press New to add one.</p>}
      </> : list.length ? <><Actions songs={list} from={from} /><Songs songs={list} from={from} head /></>
        : tab === "songs" ? <NoSongs title="No songs yet" />
        : <Empty title="Nothing downloaded" icon={<ArrowDownToLine />}>Downloaded songs play without internet. Use the arrow on a song, an album or a playlist.</Empty>}
    </div>
  );
}

/* ---------- play, shuffle, download… ---------- */

/** Scrolled past the big play button: the name and a small one stay at the top. */
function Stuck({ el, title, color, children }) {
  const [on, setOn] = useState(false);
  useEffect(() => {
    const o = new IntersectionObserver(([e]) => setOn(e.intersectionRatio < 0.5 && e.boundingClientRect.top < 100), { root: document.querySelector("main"), rootMargin: "-56px 0px 0px", threshold: [0, 0.5] });
    o.observe(el.current);
    return () => o.disconnect();
  }, []);
  const spot = document.getElementById("spot");
  return spot && createPortal(<div className={`stuck ${on ? "on" : ""}`} style={{ "--c": color }} inert={!on}>{children}<b>{title}</b></div>, spot);
}
export function Actions({ songs, from, color, children }) {
  const ids = songs.map((s) => s.id), mixed = queue.use((q) => q.shuffle), kept = saved.use(), el = useRef();
  const all = songs.length > 0 && songs.every((s) => kept[s.id]?.keep);
  if (!songs.length) return <div className="bar">{children}</div>;
  return (
    <div className="bar" ref={el}>
      <PlayOn songs={songs} from={from} className="big" />
      <Tap label="Shuffle" on={mixed} onClick={() => shuffle(!mixed)}><Shuffle /></Tap>
      <Tap label={all ? "All downloaded" : "Download all"} on={all} onClick={() => !all && download(songs)}>{all ? <CircleCheck /> : <ArrowDownToLine />}</Tap>
      <Tap label="Add all to queue" onClick={() => addLast(ids)}><ListEnd /></Tap>
      <Tap label="Choose several" onClick={() => chosen.set((v) => ({ on: !v.on, ids: [], last: null, list: from.view.at === "list" ? from.view.id : null }))}><ListChecks /></Tap>
      {children}
      <span className="grow" />
      <span className="soft">{many(songs.length, "song")}, {long(songs.reduce((n, s) => n + (s.ms || 0), 0))}</span>
      <Stuck el={el} title={from.label} color={color || "#1b1922"}><PlayOn songs={songs} from={from} /></Stuck>
    </div>
  );
}

/* ---------- making a playlist ---------- */

/** The cloud is empty: who brings the songs can do something about it. */
export function NoSongs({ title = "Your cloud is empty" }) {
  const may = useMayAdd();
  return may ? <Empty title={title} icon={<Upload />}>Add songs from this PC. They're then on every device where you're signed in.<br /><button className="btn main" onClick={() => go({ at: "upload" })}>Add songs</button></Empty>
    : <Empty title={title} icon={<LibraryBig />}>The songs show here as soon as they're added.<br /><button className="btn main" onClick={() => go({ at: "upload" })}>Ask for a song</button></Empty>;
}

export function makeList() { ask(<MakeList />); }
const nextName = (lists) => { const n = new Set(lists.map((l) => l.name)); for (let i = 1; ; i++) if (!n.has(`My playlist ${i}`)) return `My playlist ${i}`; };
/** Songs to tick: the ones that go well with `like` first, or what you like and play. */
function Ticks({ has, like = [], tap }) {
  const v = cloud.use(), { songs } = v, [q, setQ] = useState("");
  const all = useMemo(() => {
    const n = {}; for (const s of like) for (const a of singers(s.artist)) n[singer(a)] = (n[singer(a)] || 0) + 1;
    const first = new Map(picks(v).map((s, i) => [s.id, 30 - i]));
    return songs.map((s, i) => [s, singers(s.artist).reduce((m, a) => m + (n[singer(a)] || 0), 0) * 40 + (v.liked[s.id] ? 8 : 0) + (first.get(s.id) || 0) - i / 1000]).sort((a, b) => b[1] - a[1]).map((x) => x[0]);
  }, [songs]);
  const some = q.trim() ? search(songs, q) : all;
  return (
    <>
      <span className="linkbox"><Glass /><input value={q} placeholder="Search your songs" aria-label="Search your songs" onChange={(e) => setQ(e.target.value)} onKeyDown={(e) => { if (e.key === "Enter") { e.preventDefault(); if (q.trim() && some[0]) { tap(some[0]); setQ(""); } } }} />{q && <Tap label="Clear" onClick={() => setQ("")}><X /></Tap>}</span>
      <div className="ticks">{some.slice(0, 120).map((s) => { const on = has.has(s.id); return <button type="button" key={s.id} aria-pressed={on} onClick={() => tap(s)}><Cover s={s} size={42} /><span className="who"><b>{s.title}</b><small>{s.artist}</small></span><i className={on ? "on" : ""}>{on ? <Check /> : <Plus />}</i></button>; })}{!some.length && <p>{songs.length ? "Nothing called that." : "No songs here yet."}</p>}</div>
    </>
  );
}
/** A new playlist in one go: its name, its songs, done. */
function MakeList() {
  const lists = cloud.use((v) => v.lists), made = useMemo(() => nextName(lists), []);
  const [name, setName] = useState(""), [ids, setIds] = useState([]), [together, setTogether] = useState(false);
  const save = (e) => { e.preventDefault(); go({ at: "list", id: newList(name.trim() || made, ids, together) }); shut(); };
  return (
    <form className="makelist" onSubmit={save}>
      <div className="row"><h2>New playlist</h2><span className="grow" /><button type="button" className="link" onClick={() => askLink()}><Link2 />From Spotify</button></div>
      <input autoFocus value={name} placeholder={made} aria-label="Name" maxLength={120} onChange={(e) => setName(e.target.value)} />
      <Ticks has={new Set(ids)} tap={(s) => setIds((l) => (l.includes(s.id) ? l.filter((x) => x !== s.id) : [...l, s.id]))} />
      <label className="check"><input type="checkbox" checked={together} onChange={(e) => setTogether(e.target.checked)} /><span>Together<small>Friends see it, and can add songs.</small></span></label>
      <div className="row end"><button type="button" className="btn" onClick={shut}>Cancel</button><button className="btn main">{ids.length ? `Create with ${many(ids.length, "song")}` : "Create"}</button></div>
    </form>
  );
}
/** Puts songs in a playlist that's there already; each click counts at once. */
function AddSongs({ id }) {
  const l = cloud.use((v) => v.lists).find((x) => x.id === id), song = cloud.use((v) => v.song), like = useMemo(() => (l?.songs || []).map((x) => song[x]).filter(Boolean), []);
  if (!l) return null;
  return <div className="makelist"><h2>Add to {l.name}</h2><Ticks has={new Set(l.songs)} like={like} tap={(s) => (l.songs.includes(s.id) ? takeFromList(l.id, s.id) : addToList(l.id, [s.id]))} /><div className="row end"><span className="soft">{many(l.songs.length, "song")} in it</span><span className="grow" /><button className="btn main" onClick={shut}>Done</button></div></div>;
}
const ORDERS = { new: "Newest first", plays: "Most played first", name: "By name", mix: "Mixed, new every day" };
const PLAYED = { any: "Played or not", often: "Played more than once", never: "Not played lately" };
const DAYS = { 0: "Any time", 7: "Last 7 days", 30: "Last 30 days", 90: "Last 3 months", 365: "Last year" };
/** `rule`: a playlist that fills itself (next.js). */
function ListForm({ l, rule: first = l?.rule }) {
  const [v, set] = useState({ name: l?.name || "", together: !!l?.together }), [rule, setRule] = useState(first && { ...RULE, ...first });
  const [pic, setPic] = useState(null), [busy, setBusy] = useState(false);
  const { songs, song, plays, liked } = cloud.use();
  const fits = useMemo(() => (rule ? smart(rule, { songs, song, plays, liked }).length : 0), [rule, songs, plays, liked]);
  const genres = useMemo(() => [...new Set(songs.map((s) => s.genre).filter(Boolean))].sort(), [songs]), who = useMemo(() => [...new Set(songs.flatMap((s) => singers(s.artist)))].sort(), [songs]);
  const put = (part) => setRule((r) => ({ ...r, ...part }));
  const pickFrom = (o, k) => <select value={rule[k]} onChange={(e) => put({ [k]: k === "days" ? +e.target.value : e.target.value })}>{Object.entries(o).map(([x, n]) => <option key={x} value={x}>{n}</option>)}</select>;
  const save = async (e) => {
    e.preventDefault();
    setBusy(true);
    const name = v.name.trim() || (rule ? rule.who || rule.genre || "Fills itself" : "New playlist"), more = rule ? { rule } : {};
    if (pic) try { more.cover = (await sendCover(pic)).cover; } catch { toast("The picture couldn't be sent. The rest is saved."); }
    if (l) editList(l.id, { name, together: v.together, ...more }); else go({ at: "list", id: newList(name, [], v.together, [], more) });
    shut();
  };
  return (
    <form onSubmit={save}>
      <h2>{l ? "Edit playlist" : rule ? "A playlist that fills itself" : "New playlist"}</h2>
      <label>Name<input autoFocus value={v.name} onChange={(e) => set({ ...v, name: e.target.value })} /></label>
      {rule && <div className="rules">
        <label>Singer<input list="who" value={rule.who} placeholder="Anyone" onChange={(e) => put({ who: e.target.value })} /></label><datalist id="who">{who.map((x) => <option key={x} value={x} />)}</datalist>
        <label>Genre<input list="genres" value={rule.genre} placeholder="Any" onChange={(e) => put({ genre: e.target.value })} /></label><datalist id="genres">{genres.map((x) => <option key={x} value={x} />)}</datalist>
        <label>From year<input inputMode="numeric" maxLength={4} value={rule.from || ""} placeholder="Any" onChange={(e) => put({ from: +e.target.value.replace(/\D/g, "") })} /></label>
        <label>To year<input inputMode="numeric" maxLength={4} value={rule.to || ""} placeholder="Any" onChange={(e) => put({ to: +e.target.value.replace(/\D/g, "") })} /></label>
        <label>Added{pickFrom(DAYS, "days")}</label><label>Played{pickFrom(PLAYED, "played")}</label>
        <label>Order{pickFrom(ORDERS, "order")}</label><label>At most<select value={rule.max} onChange={(e) => put({ max: +e.target.value })}>{[25, 50, 100, 250, 0].map((n) => <option key={n} value={n}>{n ? `${n} songs` : "All of them"}</option>)}</select></label>
        <label className="check"><input type="checkbox" checked={rule.liked} onChange={(e) => put({ liked: e.target.checked })} /><span>Only songs I like</span></label>
        <p>{many(fits, "song")} right now. New songs that fit join by themselves.</p>
      </div>}
      <label>Cover<input type="file" accept="image/*" onChange={(e) => setPic(e.target.files[0])} /></label>
      {l?.cover && <button type="button" className="link" onClick={() => { editList(l.id, { cover: "" }); shut(); }}>Use the songs' covers again</button>}
      <label className="check"><input type="checkbox" checked={v.together} onChange={(e) => set({ ...v, together: e.target.checked })} /><span>Together<small>{rule ? "Everyone in your cloud sees it, filled with their own likes and plays." : "Everyone in your cloud sees it and can add songs."}</small></span></label>
      <div className="row end"><button type="button" className="btn" onClick={shut}>Cancel</button><button className="btn main" disabled={busy}>{l ? "Save" : "Create"}</button></div>
    </form>
  );
}

/* ---------- one album, artist, playlist… ---------- */

/** The picture, with its own colors behind the whole top. `tint`: a color instead. */
function Head({ kind, title, by, sub, songs, art, tint, cover = coverOf(songs) }) {
  return (
    <>
      {tint || !cover ? <span className="glow plain" style={{ "--c": tint || deep(songs[0]?.color, 0.14) }} /> : <Colors path={cover} className="glow" />}
      <header className="head">{art || <Mosaic songs={songs} name={title} by={by} className="xl" />}<div><small>{kind}</small><h1 className={title.length > 24 ? "long" : ""}>{title}</h1>{sub && <p>{sub}</p>}</div></header>
    </>
  );
}
export function Collection({ at, id }) {
  const { songs, song, liked, members, loaded, plays } = cloud.use(), lists = useLists(), likes = useLiked();
  const mix = useMemo(() => at === "mix" && mixes({ songs, song, plays, liked }).find((m) => m.id === id), [at, id, songs]);
  const { often, n } = useRecent();
  const view = { at, id };
  if (at === "list") {
    const l = lists.find((x) => x.id === id);
    if (!l) return loaded ? <Empty title="This playlist is gone">It was deleted, or isn't shared any more.</Empty> : null;
    const own = l.owner === uid(), may = own || l.together, all = l.all, who = members.find((m) => m.id === l.owner)?.name, from = { label: l.name, view };
    return (
      <div className="page">
        <Head art={l.cover && <Cover path={l.cover} className="xl" />} cover={l.cover || coverOf(all)} kind={`${l.rule ? "Fills itself" : "Playlist"}${l.together ? ", together" : ""}`} title={l.name} sub={own ? null : `By ${who || "a friend"}`} songs={all} />
        <Actions songs={all} from={from} color={deep(all[0]?.color, 0.1)}>
          {may && !l.rule && <Tap label="Add songs" onClick={() => ask(<AddSongs id={l.id} />)}><Plus /></Tap>}
          {own && <Tap label="More" onClick={(e) => openMenu(e, [[<Pencil />, "Edit playlist", () => ask(<ListForm l={l} />)], [<Users />, l.together ? "Make it only mine" : "Share with everyone here", () => editList(l.id, { together: !l.together })], null, [<Trash2 />, "Delete playlist", () => sure(`Delete "${l.name}"?`, "The songs stay in your cloud.", "Delete", () => { go({ at: "library", tab: "playlists" }); removeList(l.id); }), "bad"]])}><MoreHorizontal /></Tap>}
        </Actions>
        {all.length ? <Songs songs={all} from={from} list={l.rule ? undefined : l} head /> : l.want?.length ? null : <Empty title="No songs yet">{l.rule ? "Nothing fits right now. Songs join by themselves once they do." : "Add some from your cloud, or bring a playlist from Spotify."}{may && !l.rule && <><br /><span className="row"><button className="btn main" onClick={() => ask(<AddSongs id={l.id} />)}><Plus />Add songs</button><button className="btn" onClick={() => askLink()}><Link2 />Playlist from Spotify</button></span></>}</Empty>}
        {l.want?.length > 0 && <details className="found" open={!all.length || l.want.length < 13}><summary><span className="who"><b>{many(l.want.length, "song")} not here yet</b><small>{l.want.length === 1 ? "It joins by itself once it's added." : "They join by themselves once they're added."}</small></span></summary><ul>{l.want.map((w) => { const t = unwish(w); return <li key={w}><span className="who"><b>{t.title}</b><small>{t.artist}</small></span><Ask w={t} small /></li>; })}</ul></details>}
        {own && !l.rule && all.length > 2 && <p className="soft hint">Drag a song to move it.</p>}
      </div>
    );
  }
  if (at === "mix" && !mix) return <Empty title="This mix is gone">New ones come every day.</Empty>;
  const kinds = {
    mix: () => ["Made for you", mix.name, mix.songs, `${mix.sub}. New every day.`],
    album: () => { const all = byTrack(songs.filter((s) => s.album === id)), year = all.find((s) => s.year > 0)?.year; return ["Album", id, all, byWho(all, 4) + (year ? ` · ${year}` : "")]; },
    liked: () => ["Playlist", "Liked songs", likes],
    often: () => ["Made for you", "On repeat", often, "What you play most this month"],
    genre: () => ["Genre", id, songs.filter((s) => plain(s.genre) === plain(id))],
    decade: () => ["Years", `${id}s`, songs.filter((s) => s.year >= id && s.year < +id + 10)],
  };
  const [kind, title, all, sub] = kinds[at](), from = { label: title, view };
  return (
    <div className="page">
      <Head kind={kind} title={title} by={at === "album" ? byWho(all) : ""} sub={sub} songs={all} art={at === "liked" && <LikedArt className="xl" />} tint={at === "liked" ? deep("#b5315f", 0.12) : null} />
      <Actions songs={all} from={from} color={deep(at === "liked" ? "#b5315f" : all[0]?.color, 0.1)} />
      {all.length ? <Songs songs={all} from={from} plays={at === "often" ? n : null} album={at === "album"} head /> : <Empty title="Nothing here yet"><Face name="nolyrics" className="bigface" /><br />{at === "liked" ? "Tap the heart on a song to keep it here." : at === "often" ? "Play some music first." : "No songs with this any more."}</Empty>}
    </div>
  );
}
