/* Songs that are in the cloud twice, or miss their cover or singer; and changing many at once. */
import { useMemo, useState } from "react";
import { ArrowDownToLine, CheckCheck, CircleCheck, ListEnd, ListPlus, ListX, Pencil, Trash2, X } from "lucide-react";
import { cloud, editSong, removeSong, takeFromList, uid } from "../lib/cloud.js";
import { addLast } from "../lib/player.js";
import { download, forget } from "../lib/files.js";
import { doubles } from "../lib/next.js";
import { sendCover } from "../lib/upload.js";
import { clock, many, size } from "../lib/words.js";
import { store, toast } from "../lib/store.js";
import { ask, Cover, Empty, go, shut, sure, Tap } from "./bits.jsx";
import { PickList, Songs } from "./Songs.jsx";

/* ---------- many at once ---------- */

/** Songs that are picked. on: tapping picks; last: for Shift. */
export const chosen = store({ on: false, ids: [], last: null, list: null });
export const unchoose = () => chosen.set({ on: false, ids: [], last: null, list: null });
/** `all`: the ids of the list it's in, for picking everything between two with Shift. */
export function choose(id, all, range, list) {
  chosen.set((v) => {
    let ids = v.ids;
    if (range && v.last && all.includes(v.last)) { const [a, b] = [all.indexOf(v.last), all.indexOf(id)].sort((x, y) => x - y); ids = [...new Set([...ids, ...all.slice(a, b + 1)])]; }
    else ids = ids.includes(id) ? ids.filter((x) => x !== id) : [...ids, id];
    return { on: ids.length > 0 || v.on, ids, last: id, list: list ?? null };
  });
}
export function Several() {
  const { on, ids, list } = chosen.use();
  const song = cloud.use((v) => v.song), lists = cloud.use((v) => v.lists);
  if (!on) return null;
  const songs = ids.map((x) => song[x]).filter(Boolean), l = lists.find((x) => x.id === list), own = songs.filter((s) => s.by === uid());
  const then = (f) => () => { f(); unchoose(); };
  return (
    <div className="several glass" role="toolbar" aria-label="Chosen songs">
      <b>{songs.length ? `${many(songs.length, "song")} chosen` : "Tap songs to choose them"}</b><span className="grow" />
      {songs.length > 0 && <>
        <Tap label="Add to queue" onClick={then(() => addLast(ids))}><ListEnd /></Tap>
        <Tap label="Add to playlist" onClick={then(() => ask(<PickList songs={ids} />))}><ListPlus /></Tap>
        <Tap label="Download" onClick={then(() => download(songs))}><ArrowDownToLine /></Tap>
        <Tap label="Edit details" onClick={() => ask(<EditMany songs={songs} />)}><Pencil /></Tap>
        {l && !l.rule && <Tap label={`Remove from ${l.name}`} onClick={then(() => ids.forEach((x) => takeFromList(l.id, x)))}><ListX /></Tap>}
        {own.length > 0 && <Tap label="Delete from cloud" onClick={() => sure(`Delete ${many(own.length, "song")}?`, `They're removed from the cloud for everyone, and from all playlists.${own.length < songs.length ? " Songs your friends added stay." : ""}`, "Delete", () => { unchoose(); wipe(own); })}><Trash2 /></Tap>}
      </>}
      <Tap label="Stop choosing" onClick={unchoose}><X /></Tap>
    </div>
  );
}
async function wipe(songs) {
  let bad = 0;
  for (const s of songs) await removeSong(s).then(() => forget(s.id), () => { bad++; });
  toast(bad ? `${many(bad, "song")} couldn't be deleted. Try again with internet.` : `Deleted ${many(songs.length, "song")}.`);
}
function EditMany({ songs }) {
  const [v, set] = useState({ artist: "", album: "", genre: "", year: "" }), [pic, setPic] = useState(null), [busy, setBusy] = useState(false);
  const same = (k) => (songs.every((s) => s[k] === songs[0][k]) ? String(songs[0][k] || "") : "Different ones");
  const field = (k, name, p) => <label>{name}<input value={v[k]} placeholder={same(k) || "Not set"} onChange={(e) => set({ ...v, [k]: e.target.value })} {...p} /></label>;
  const save = async (e) => {
    e.preventDefault();
    setBusy(true);
    const part = Object.fromEntries(Object.entries(v).map(([k, x]) => [k, x.trim()]).filter(([, x]) => x));
    if (part.year) part.year = +part.year || 0;
    if (pic) try { Object.assign(part, await sendCover(pic)); } catch { toast("The picture couldn't be sent. The rest is saved."); }
    if (Object.keys(part).length) for (const s of songs) editSong(s.id, part);
    toast(`Changed ${many(songs.length, "song")}.`);
    shut(); unchoose();
  };
  return (
    <form onSubmit={save}>
      <h2>Edit {many(songs.length, "song")}</h2><p>What you leave empty stays as it is.</p>
      {field("artist", "Artist", { autoFocus: true })}{field("album", "Album or film")}{field("genre", "Genre")}{field("year", "Year", { inputMode: "numeric", maxLength: 4 })}
      <label>Cover<input type="file" accept="image/*" onChange={(e) => setPic(e.target.files[0])} /></label>
      <div className="row end"><button type="button" className="btn" onClick={shut}>Cancel</button><button className="btn main" disabled={busy}>Save</button></div>
    </form>
  );
}

/* ---------- tidy up ---------- */

const MISSING = [["cover", "No cover"], ["artist", "No singer"], ["album", "No album"], ["year", "No year"], ["genre", "No genre"]];
export function Tidy({ tab = "twice" }) {
  const songs = cloud.use((v) => v.songs);
  const twice = useMemo(() => doubles(songs), [songs]);
  const miss = useMemo(() => Object.fromEntries(MISSING.map(([k]) => [k, songs.filter((s) => !s[k])])), [songs]);
  const tabs = [["twice", "Same song twice", twice.length], ...MISSING.map(([k, n]) => [k, n, miss[k].length])];
  const extra = twice.flatMap((g) => g.slice(1)).filter((s) => s.by === uid());
  return (
    <div className="page">
      <h1>Tidy up</h1>
      <div className="tabs wide">{tabs.map(([k, n, c]) => <button key={k} className={tab === k ? "on" : ""} onClick={() => go({ at: "tidy", tab: k })}>{n} {c > 0 && <small>{c}</small>}</button>)}</div>
      {tab === "twice" ? !twice.length ? <Empty title="Nothing twice" icon={<CircleCheck />}>Every song is in your cloud once.</Empty> : <>
        <div className="bar"><p className="soft">The biggest file of each song is kept. That's usually the best sound.</p><span className="grow" />{extra.length > 1 && <button className="btn" onClick={() => sure(`Delete ${many(extra.length, "extra copy").replace("copys", "copies")}?`, `The best copy of each song stays. This frees ${size(extra.reduce((n, s) => n + s.bytes, 0))}. Playlists lose the deleted copies.`, "Delete", () => wipe(extra))}><CheckCheck />Delete all extra copies</button>}</div>
        {twice.map((g) => <div key={g[0].id} className="panel twice">{g.map((s, n) => <div key={s.id} className="row"><Cover path={s.cover} size={44} /><span className="who"><b>{s.title}</b><small>{[s.artist, s.album].filter(Boolean).join(", ")}</small></span><small>{clock(s.ms)}, {size(s.bytes)}</small>{n === 0 ? <span className="keep"><CircleCheck />Stays</span> : s.by === uid() ? <button className="btn" onClick={() => sure(`Delete this "${s.title}"?`, "The other copy stays.", "Delete", () => wipe([s]))}><Trash2 />Delete</button> : <small>Added by a friend</small>}</div>)}</div>)}
      </> : !miss[tab].length ? <Empty title="All good" icon={<CircleCheck />}>Every song has one.</Empty> : <>
        <div className="bar"><p className="soft">Hold Ctrl and click to choose several, then change them together.</p><span className="grow" /><button className="btn" onClick={() => chosen.set({ on: true, ids: miss[tab].map((s) => s.id), last: null, list: null })}>Choose all {miss[tab].length}</button></div>
        <Songs songs={miss[tab]} from={{ label: "Tidy up", view: { at: "tidy", tab } }} />
      </>}
    </div>
  );
}
