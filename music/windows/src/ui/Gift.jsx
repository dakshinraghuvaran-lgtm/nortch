/* Something special for one person: made by a friend, seen only by the two of them. */
import { useEffect, useState } from "react";
import { ArrowDown, ArrowUp, Heart, Play, Plus, Trash2, X } from "lucide-react";
import { cloud, dropGift, openedGift, saveGift } from "../lib/cloud.js";
import { playList, queue } from "../lib/player.js";
import { toast } from "../lib/store.js";
import { many } from "../lib/words.js";
import { Cover, Empty, go, sure, Tap } from "./bits.jsx";
import { Face, hearts } from "./Hello.jsx";
import { Person } from "./Friends.jsx";

export const COLORS = ["", "#ff8fb1", "#ff6f8f", "#c79bff", "#8fb4ff", "#6fd3c1", "#ffc857", "#ff9b6a"];
const blank = { nick: "", hellos: [], color: "", letter: "", days: [], ours: [], name: "" };
/** Adds a song to someone's hidden playlist (song menu). */
export function addOurs(to, song) {
  const g = cloud.get().gifts[to];
  if (g.ours?.some((x) => x.s === song)) return toast("It's already in there.");
  const { id, ...rest } = g;
  saveGift(to, { ...rest, ours: [...(g.ours || []), { s: song, n: "" }] });
  toast(`Hidden in ${g.nick || "their"} playlist. Add a few words in Settings.`);
}

export function GiftMaker({ id }) {
  const { members, me, gifts, song } = cloud.use();
  const to = members.find((m) => m.id === id);
  const saved = gifts[id];
  const [g, set] = useState(() => ({ ...blank, ...saved }));
  const [line, setLine] = useState((saved?.hellos || []).join("\n"));
  const [dirty, setDirty] = useState(false);
  // Songs added from a song's menu meanwhile.
  useEffect(() => { if (saved && !dirty) { set({ ...blank, ...saved }); setLine((saved.hellos || []).join("\n")); } }, [saved]);
  const put = (part) => { set((v) => ({ ...v, ...part })); setDirty(true); };
  if (!id) return (
    <div className="page set"><h1>Something special</h1><p className="soft">Their own greetings, a letter, special days and a hidden playlist. Only the two of you can see it.</p>
      <div className="choose tall">{members.filter((m) => m.id !== me.id).map((m) => <button key={m.id} onClick={() => go({ at: "gift", id: m.id })}><Person m={m} size={44} /><span className="who"><b>{gifts[m.id]?.nick || m.name}</b><small>{gifts[m.id] ? (gifts[m.id].opened ? "Opened" : "Made, not opened yet") : m.user ? "@" + m.user : ""}</small></span></button>)}</div>
      {members.length < 2 && <p className="soft">They need to join first: send them the app and the invite code.</p>}</div>
  );
  if (!to) return <Empty title="They aren't in your cloud">Send them the app and the invite code first.</Empty>;
  const who = g.nick || to.name.split(" ")[0];
  const save = () => { const { id: _, opened, ...rest } = g; saveGift(id, { ...rest, hellos: line.split("\n").map((x) => x.trim()).filter(Boolean).slice(0, 60), days: g.days.filter((d) => d.d && d.t.trim()), ...(opened && rest.letter === saved?.letter ? { opened } : {}) }); setDirty(false); toast(`Saved. ${who} sees it the next time the app opens.`); };
  const ours = (i, part) => put({ ours: g.ours.map((x, n) => (n === i ? { ...x, ...part } : x)) });
  const move = (i, d) => { const l = [...g.ours]; const [x] = l.splice(i, 1); l.splice(i + d, 0, x); put({ ours: l }); };
  return (
    <div className="page set gift" style={g.color ? { "--hot": g.color } : undefined}>
      <h1>Special for {who}</h1>
      <p className="soft">Only you and {to.name} can see this.</p>
      <h2>What you call them</h2>
      <input value={g.nick} maxLength={40} aria-label="What you call them" placeholder={to.name.split(" ")[0]} onChange={(e) => put({ nick: e.target.value })} />
      <h2>Their greetings</h2><p className="soft">One a line. The app picks a different one each time. {"{name}"} becomes {who}.</p>
      <textarea rows={5} aria-label="Greetings" value={line} placeholder={"Hi {name} ♡\nDid you eat, {name}?\nThis app is for you"} onChange={(e) => { setLine(e.target.value); setDirty(true); }} />
      <h2>A letter</h2><p className="soft">It opens over the whole app, once. Later it's in the hidden playlist.</p>
      <textarea rows={7} aria-label="Letter" value={g.letter} onChange={(e) => put({ letter: e.target.value })} />
      <h2>Their color</h2>
      <div className="row swatches">{COLORS.map((c) => <button key={c} aria-label={c || "The app's own"} aria-pressed={g.color === c} className={g.color === c ? "on" : ""} style={{ background: c || "#ff7a59" }} onClick={() => put({ color: c })} />)}</div>
      <h2>Special days</h2><p className="soft">On that day the app greets them with these words, every year.</p>
      {g.days.map((d, i) => <div key={i} className="row day"><input type="date" aria-label="Day" value={d.d ? `${new Date().getFullYear()}-${d.d}` : ""} onChange={(e) => put({ days: g.days.map((x, n) => (n === i ? { ...x, d: e.target.value.slice(5) } : x)) })} /><input value={d.t} maxLength={120} aria-label="Words" placeholder="Happy birthday, {name}" onChange={(e) => put({ days: g.days.map((x, n) => (n === i ? { ...x, t: e.target.value } : x)) })} /><Tap label="Remove" onClick={() => put({ days: g.days.filter((_, n) => n !== i) })}><X /></Tap></div>)}
      <button className="btn" onClick={() => put({ days: [...g.days, { d: "", t: "" }] })}><Plus />Add a day</button>
      <h2>The hidden playlist</h2><p className="soft">They find it by tapping the face in the greeting five times. Add songs from a song's menu: "Hide for {who}".</p>
      <input value={g.name} maxLength={60} aria-label="Playlist name" placeholder="Our songs" onChange={(e) => put({ name: e.target.value })} />
      {g.ours.map((x, i) => song[x.s] && <div key={x.s} className="row our"><Cover path={song[x.s].cover} size={48} /><span className="who"><b>{song[x.s].title}</b><input value={x.n} maxLength={300} aria-label={`Words for ${song[x.s].title}`} placeholder="A few words about this one" onChange={(e) => ours(i, { n: e.target.value })} /></span><Tap label="Up" disabled={!i} onClick={() => move(i, -1)}><ArrowUp /></Tap><Tap label="Down" disabled={i === g.ours.length - 1} onClick={() => move(i, 1)}><ArrowDown /></Tap><Tap label="Remove" onClick={() => put({ ours: g.ours.filter((_, n) => n !== i) })}><Trash2 /></Tap></div>)}
      <div className="row end"><>{saved && <button className="btn" onClick={() => sure("Take it all away?", `${who}'s greetings, letter and hidden playlist are deleted.`, "Delete", () => { dropGift(id); go({ at: "settings" }); })}>Delete</button>}</><button className="btn main" onClick={save}><Heart fill="currentColor" />Save</button></div>
    </div>
  );
}

/** The letter, the first time they open the app. */
export function Letter() {
  const gift = cloud.use((v) => v.gift), members = cloud.use((v) => v.members);
  const [open, setOpen] = useState(false);
  if (!gift?.letter?.trim() || gift.opened) return null;
  const from = members.find((m) => m.id === gift.from);
  return (
    <section className="letter" aria-label="A letter for you">
      {!open ? <button className="sealed" onClick={(e) => { setOpen(true); hearts(e.clientX, e.clientY, 18); }}><Heart fill="currentColor" /><b>For {gift.nick || "you"}</b><small>From {from?.name || "a friend"}. Tap to open.</small></button>
        : <article><Face name="love" /><Words text={gift.letter} /><button className="btn main" onClick={openedGift}>Open my music</button></article>}
    </section>
  );
}
const Words = ({ text }) => text.split("\n").map((l, i) => <p key={i} style={{ animationDelay: `${300 + i * 260}ms` }}>{l || "\u00a0"}</p>);

/** The hidden playlist. */
export function Ours() {
  const { gift, song, members } = cloud.use();
  const now = queue.use((q) => q.now);
  const [read, setRead] = useState(false);
  const list = (gift?.ours || []).filter((x) => song[x.s]);
  if (!gift) return null;
  const name = gift.name || "Our songs", ids = list.map((x) => x.s), from = { label: name, view: { at: "ours" } };
  return (
    <div className="page ours">
      <header><Face name="love" className="bigface" /><h1>{name}</h1><p className="soft">{many(list.length, "song")}, from {members.find((m) => m.id === gift.from)?.name}</p>
        <div className="row"><button className="btn main" onClick={() => playList(ids, null, from)}><Play fill="currentColor" />Play</button>{gift.letter && <button className="btn" onClick={() => setRead(!read)}>{read ? "Close the letter" : "Read the letter"}</button>}</div></header>
      {read && <article className="again"><Words text={gift.letter} /></article>}
      {list.map((x) => <button key={x.s} className={`ourrow ${now === x.s ? "now" : ""}`} onClick={() => playList(ids, x.s, from)}><Cover path={song[x.s].cover} size={92} /><span className="who"><b>{song[x.s].title}</b><small>{song[x.s].artist}</small>{x.n && <p>{x.n}</p>}</span></button>)}
    </div>
  );
}
