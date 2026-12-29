import { useMemo, useState } from "react";
import { ArrowDownToLine, Check, CircleCheck, Clock3, Disc3, Heart, ListEnd, ListPlus, ListStart, ListChecks, MoreHorizontal, Pause, Pencil, Play, Plus, Radio, Send, Sparkles, Trash2, User, X } from "lucide-react";
import { addToList, askFor, cloud, editList, editSong, like, newList, removeSong, takeFromList, uid } from "../lib/cloud.js";
import { addLast, addNext, deck, playList, queue, radioOf, toggle } from "../lib/player.js";
import { download, forget, getting, saved } from "../lib/files.js";
import { sendCover } from "../lib/upload.js";
import { clock } from "../lib/words.js";
import { singers } from "../lib/wrapped.js";
import { toast } from "../lib/store.js";
import { ask, Cover, go, openMenu, shut, sure, Tap } from "./bits.jsx";
import { feel, hearts } from "./Hello.jsx";
import { sendSong } from "./Friends.jsx";
import { addOurs } from "./Gift.jsx";
import { choose, chosen } from "./Tidy.jsx";

export const songMenu = (s, extra = []) => {
  const v = cloud.get();
  const own = s.by === uid();
  const here = saved.get()[s.id]?.keep;
  const host = v.members.find((m) => m.id === deck.get().along);
  return [
    [<ListStart />, "Play next", () => addNext([s.id])],
    [<ListEnd />, "Add to queue", () => addLast([s.id])],
    ...(host ? [[<ListPlus />, `Put in ${host.name.split(" ")[0]}'s queue`, () => { askFor(host.id, s.id); toast(`${host.name} gets it in the queue.`); }]] : []),
    [<Radio />, "Start radio", () => radioOf(s)],
    [<ListPlus />, "Add to playlist", () => ask(<PickList songs={[s.id]} />)],
    [<Heart />, v.liked[s.id] ? "Remove from liked" : "Like", () => like(s.id, !v.liked[s.id])],
    [<Send />, "Send to a friend", () => sendSong(s)],
    ...Object.values(v.gifts).map((g) => [<Sparkles />, `Hide for ${g.nick || v.members.find((m) => m.id === g.id)?.name || "them"}`, () => addOurs(g.id, s.id)]),
    null,
    ...singers(s.artist).slice(0, 3).map((a) => [<User />, `Go to ${a}`, () => go({ at: "artist", id: a })]),
    ...(s.album ? [[<Disc3 />, "Go to album", () => go({ at: "album", id: s.album })]] : []),
    null,
    here ? [<X />, "Remove download", () => forget(s.id)] : [<ArrowDownToLine />, "Download", () => download([s])],
    [<ListChecks />, "Choose several", () => chosen.set({ on: true, ids: [s.id], last: s.id, list: null })],
    [<Pencil />, "Edit details", () => ask(<EditSong s={s} />)],
    ...extra,
    ...(own ? [[<Trash2 />, "Delete from cloud", () => sure(`Delete "${s.title}"?`, "It's removed from the cloud for everyone, and from all playlists.", "Delete", () => removeSong(s).then(() => { forget(s.id); toast("Deleted."); }, () => toast("Couldn't delete it. Try again with internet."))), "bad"]] : []),
  ];
};

export function PickList({ songs }) {
  const all = cloud.use((v) => v.lists), lists = all.filter((l) => !l.rule);
  const [name, setName] = useState("");
  const add = (l) => {
    const fresh = songs.filter((id) => !l.songs.includes(id));
    if (fresh.length) addToList(l.id, fresh);
    toast(fresh.length ? `Added to ${l.name}.` : `Already in ${l.name}.`);
    shut();
  };
  return (
    <>
      <h2>Add to playlist</h2>
      <form className="row" onSubmit={(e) => { e.preventDefault(); newList(name || "New playlist", songs); toast(`Added to ${name || "New playlist"}.`); shut(); }}>
        <input autoFocus placeholder="New playlist" value={name} onChange={(e) => setName(e.target.value)} />
        <button className="btn main"><Plus />Create</button>
      </form>
      <div className="picks">
        {lists.map((l) => <button key={l.id} onClick={() => add(l)}><b>{l.name}</b><small>{l.songs.length} {l.together ? "· together" : ""}</small></button>)}
      </div>
    </>
  );
}

function EditSong({ s }) {
  const [v, set] = useState({ title: s.title, artist: s.artist, album: s.album, genre: s.genre || "", year: s.year || "" });
  const [pic, setPic] = useState(null);
  const [busy, setBusy] = useState(false);
  const save = async (e) => {
    e.preventDefault();
    setBusy(true);
    let more = {};
    if (pic) try { more = await sendCover(pic); } catch { toast("The picture couldn't be sent. The rest is saved."); }
    editSong(s.id, { title: v.title.trim() || s.title, artist: v.artist.trim(), album: v.album.trim(), genre: v.genre.trim(), year: +v.year || 0, ...more });
    shut();
  };
  return (
    <form onSubmit={save}>
      <h2>Edit details</h2>
      <label>Title<input autoFocus value={v.title} onChange={(e) => set({ ...v, title: e.target.value })} /></label>
      <label>Artist<input value={v.artist} placeholder="Several: separate them with commas" onChange={(e) => set({ ...v, artist: e.target.value })} /></label>
      <label>Album or film<input value={v.album} onChange={(e) => set({ ...v, album: e.target.value })} /></label>
      <div className="pair"><label>Genre<input value={v.genre} onChange={(e) => set({ ...v, genre: e.target.value })} /></label><label>Year<input value={v.year} inputMode="numeric" maxLength={4} onChange={(e) => set({ ...v, year: e.target.value.replace(/\D/g, "") })} /></label></div>
      <label>Cover<input type="file" accept="image/*" onChange={(e) => setPic(e.target.files[0])} /></label>
      <div className="row end"><button type="button" className="btn" onClick={shut}>Cancel</button><button className="btn main" disabled={busy}>Save</button></div>
    </form>
  );
}

export function LikeButton({ id }) {
  const on = cloud.use((v) => !!v.liked[id]);
  return <Tap label={on ? "Remove from liked" : "Like"} on={on} className="like" onClick={(e) => { e.stopPropagation(); like(id, !on); if (!on) { const r = e.currentTarget.getBoundingClientRect(); hearts(r.left + r.width / 2, r.top + r.height / 2); feel("liked"); } }}><Heart fill={on ? "currentColor" : "none"} /></Tap>;
}

/** Own playlists: a song is dragged to another place. */
function moveTo(list, id, before) {
  const l = list.songs.filter((x) => x !== id), i = l.indexOf(before);
  if (id === before || i < 0) return;
  // (Dragged down, it lands after the one it's dropped on.)
  l.splice(list.songs.indexOf(id) < list.songs.indexOf(before) ? i + 1 : i, 0, id);
  editList(list.id, { songs: l });
}
function Row({ s, i, ids, from, list, plays, album, tag }) {
  const picking = chosen.use((c) => c.on), picked = chosen.use((c) => c.ids.includes(s.id));
  const [over, setOver] = useState(false);
  const can = list && list.owner === uid() && !picking;
  const now = queue.use((q) => q.now === s.id);
  const on = deck.use((d) => now && d.on);
  const kept = saved.use((v) => !!v[s.id]?.keep);
  const part = getting.use((v) => v[s.id]);
  const play = () => (now ? toggle() : playList(ids, s.id, from));
  const pick = (e) => choose(s.id, ids, e.shiftKey, list?.id);
  const extra = list ? [[<X />, "Remove from this playlist", () => takeFromList(list.id, s.id)]] : [];
  return (
    <div className={`song ${now ? "now" : ""} ${picked ? "picked" : ""} ${over ? "over" : ""}`} onDoubleClick={() => !picking && play()} onContextMenu={(e) => openMenu(e, songMenu(s, extra))}
      onClickCapture={(e) => { if (picking || e.ctrlKey || e.shiftKey) { e.preventDefault(); e.stopPropagation(); pick(e); } }}
      draggable={can || undefined} onDragStart={can ? (e) => { e.dataTransfer.setData("nortch/song", s.id); e.dataTransfer.effectAllowed = "move"; } : undefined}
      onDragOver={can ? (e) => { if (e.dataTransfer.types.includes("nortch/song")) { e.preventDefault(); setOver(true); } } : undefined} onDragLeave={can ? () => setOver(false) : undefined}
      onDrop={can ? (e) => { const id = e.dataTransfer.getData("nortch/song"); setOver(false); if (id) { e.preventDefault(); e.stopPropagation(); moveTo(list, id, s.id); } } : undefined}>
      <button className="num" role={picking ? "checkbox" : undefined} aria-checked={picking ? picked : undefined} aria-label={picking ? s.title : on ? "Pause" : `Play ${s.title}`} onClick={play}>
        {picking ? <span className="box">{picked && <Check />}</span> : <><span className="n">{on ? <span className="bars"><i /><i /><i /></span> : i + 1}</span>
        <span className="p">{on ? <Pause fill="currentColor" /> : <Play fill="currentColor" />}</span></>}
      </button>
      {!album && <Cover path={s.cover} size={42} />}
      <span className="who"><b>{s.title}</b><Artists of={s.artist} /></span>
      <span className="alb">{tag ? tag(s) : plays ? `${plays} plays` : s.album && <button onClick={() => go({ at: "album", id: s.album })}>{s.album}</button>}</span>
      <span className="state">{part !== undefined ? <span className="ring" style={{ "--p": part }} title="Downloading" /> : kept ? <CircleCheck className="here" aria-label="Downloaded" /> : null}</span>
      <LikeButton id={s.id} />
      <span className="len">{clock(s.ms)}</span>
      <Tap label="More" onClick={(e) => openMenu(e, songMenu(s, extra))}><MoreHorizontal /></Tap>
    </div>
  );
}

export function Artists({ of }) {
  const names = singers(of);
  return <span className="artists">{names.map((a, i) => <span key={a + i}>{i > 0 && ", "}<button onClick={(e) => { e.stopPropagation(); go({ at: "artist", id: a }); }}>{a}</button></span>)}</span>;
}

/** `head`: with the names of the columns above. */
export function Songs({ songs, from, list, plays, album, tag, head }) {
  const ids = useMemo(() => songs.map((s) => s.id), [songs]);
  return <div className="songs">{head && <div className="names" aria-hidden><span>#</span><span>Title</span><span>{plays ? "Played" : "Album"}</span><Clock3 /></div>}{songs.map((s, i) => <Row key={s.id} s={s} i={i} ids={ids} from={from} list={list} plays={plays?.[s.id]} album={album} tag={tag} />)}</div>;
}
