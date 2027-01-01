/* Something special for one person: made by a friend, seen only by the two of them. */
import { useEffect, useState } from "react";
import { ArrowDown, ArrowUp, Heart, Lock, Mail, MailOpen, Play, Plus, Trash2, X } from "lucide-react";
import { cloud, mayAdd, dropGift, openedGift, saveGift } from "../lib/cloud.js";
import { playList, queue } from "../lib/player.js";
import { daysSince, nextDay } from "../lib/next.js";
import { dayName } from "../lib/mix.js";
import { kept, toast } from "../lib/store.js";
import { many, num } from "../lib/words.js";
import { LETTER, PET, SWEET, SWEET_DAYS } from "../lib/faces.js";
import { lookOf, LOOKS } from "../lib/looks.js";
import { ask, Cover, Empty, go, shut, sure, Tap } from "./bits.jsx";
import { Face, hearts, rain } from "./Hello.jsx";
import { Person } from "./Friends.jsx";

export const COLORS = ["", "#ff8fb1", "#ff6f8f", "#c79bff", "#8fb4ff", "#6fd3c1", "#ffc857", "#ff9b6a"];
/** Only for the two of them. */
export const PINKS = ["#ff8fb1", "#ff6f8f"];
/** What the app looks like: chips in the look's own colors. */
export const LookChips = ({ on, set, pink = true }) => <div className="row lookchips">{LOOKS.filter((l) => pink || l[0] !== "pink").map(([id, name, ink, hot, top]) => <button key={id} aria-pressed={on === id} className={on === id ? "on" : ""} style={{ background: `linear-gradient(${top}, ${ink})` }} onClick={() => set(id)}><i style={{ background: hot }} />{name}</button>)}</div>;
/** Their username, for somebody who isn't here yet. */
const clean = (t) => t.toLowerCase().replace(/^@/, "").replace(/[^a-z0-9._]/g, "").slice(0, 20);
const blank = { nick: "", hellos: [], color: "", letter: "", days: [], ours: [], name: "", since: "", opens: [], look: "" };
const sweet = (nick) => ({ ...blank, nick, hellos: SWEET, look: "pink", letter: LETTER, days: SWEET_DAYS });
/** The letters that were opened here. */
const read = kept("letters", {});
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
  const saved = gifts[id], coming = id?.startsWith("@") ? id.slice(1) : "";
  const to = coming ? { id, name: coming[0].toUpperCase() + coming.slice(1), user: coming } : members.find((m) => m.id === id);
  const [name, setName] = useState("");
  const [g, set] = useState(() => (saved ? { ...blank, ...saved } : sweet(coming ? to.name : "")));
  const [line, setLine] = useState((saved?.hellos || SWEET).join("\n"));
  const [dirty, setDirty] = useState(false);
  // Songs added from a song's menu meanwhile.
  useEffect(() => { if (saved && !dirty) { set({ ...blank, ...saved }); setLine((saved.hellos || []).join("\n")); } }, [saved]);
  const put = (part) => { set((v) => ({ ...v, ...part })); setDirty(true); };
  if (!mayAdd()) return <Empty title="This isn't here">It's made by who brings the songs.</Empty>;
  if (!id) return (
    <div className="page set"><h1>Something special</h1><p className="soft">Their own greetings, a letter, special days and a hidden playlist. Only the two of you can see it.</p>
      <div className="choose tall">{members.filter((m) => m.id !== me.id).map((m) => <button key={m.id} onClick={() => go({ at: "gift", id: m.id })}><Person m={m} size={44} /><span className="who"><b>{gifts[m.id]?.nick || m.name}</b><small>{gifts[m.id] ? (gifts[m.id].opened ? "Opened" : "Made, not opened yet") : m.user ? "@" + m.user : ""}</small></span></button>)}</div>
      {Object.values(gifts).filter((x) => x.id.startsWith("@")).map((x) => <div key={x.id} className="choose tall"><button onClick={() => go({ at: "gift", id: x.id })}><Heart fill="currentColor" /><span className="who"><b>{x.nick || x.id}</b><small>Waiting for {x.id} to join</small></span></button></div>)}
      <h2>Not here yet?</h2><p className="soft">Make it now. The moment someone joins with this username, it's theirs, and nobody else's.</p>
      <form className="row" onSubmit={(e) => { e.preventDefault(); const u = clean(name), here = members.find((m) => m.user === u && m.id !== me.id); if (u.length > 2 && u !== me.user) go({ at: "gift", id: here ? here.id : "@" + u }); }}><input value={name} aria-label="Their username" placeholder="Their username" onChange={(e) => setName(e.target.value)} /><button className="btn main" disabled={clean(name).length < 3}><Heart fill="currentColor" />Make it</button></form></div>
  );
  if (!to) return <Empty title="They aren't in your cloud">Send them the app and the invite code first.</Empty>;
  const who = g.nick || to.name.split(" ")[0];
  const save = () => { const { id: _, opened, ...rest } = g; saveGift(id, { ...rest, hellos: line.split("\n").map((x) => x.trim()).filter(Boolean).slice(0, 60), days: g.days.filter((d) => d.d && d.t.trim()), opens: (g.opens || []).filter((x) => x.w.trim() && x.t.trim()), ...(opened && rest.letter === saved?.letter ? { opened } : {}) }); setDirty(false); toast(coming ? `Saved. It waits for @${coming}. Keep Toggle open while they join.` : `Saved. ${who} sees it the next time the app opens.`); };
  const ours = (i, part) => put({ ours: g.ours.map((x, n) => (n === i ? { ...x, ...part } : x)) });
  const move = (i, d) => { const l = [...g.ours]; const [x] = l.splice(i, 1); l.splice(i + d, 0, x); put({ ours: l }); };
  return (
    <div className="page set gift" style={g.color ? { "--hot": g.color } : undefined}>
      <h1>Special for {who}</h1>
      <p className="soft">Only you and {to.name} can see this.</p>
      <h2>What you call them</h2>
      <input value={g.nick} maxLength={40} aria-label="What you call them" placeholder={to.name.split(" ")[0]} onChange={(e) => put({ nick: e.target.value })} />
      <h2>What they call you</h2><p className="soft">That's your name in their app. Everyone else sees {me.name.split(" ")[0]}.</p>
      <input aria-label="What they call you" value={g.call ?? PET} maxLength={40} placeholder={PET} onChange={(e) => put({ call: e.target.value })} />
      <h2>How their app looks</h2><LookChips on={lookOf(g.look)} set={(look) => put({ look })} />
      <h2>Their greetings</h2><p className="soft">One a line. The app picks a different one each time. {"{name}"} becomes {who}.</p>
      <textarea rows={8} aria-label="Greetings" value={line} placeholder={"Hi {name} ♡\nDid you eat, {name}?\nThis app is for you"} onChange={(e) => { setLine(e.target.value); setDirty(true); }} />
      <h2>A letter</h2><p className="soft">It opens over the whole app, once. Later it's in the hidden playlist. Make it your own words.</p>
      <textarea rows={11} aria-label="Letter" value={g.letter} onChange={(e) => put({ letter: e.target.value })} />
      <h2>Their color</h2>
      <div className="row swatches">{COLORS.map((c) => <button key={c} aria-label={c || "The app's own"} aria-pressed={g.color === c} className={g.color === c ? "on" : ""} style={{ background: c || "#ff7a59" }} onClick={() => put({ color: c })} />)}</div>
      <h2>Special days</h2><p className="soft">On that day the app greets them with these words, every year.</p>
      {g.days.map((d, i) => <div key={i} className="row day"><input type="date" aria-label="Day" value={d.d ? `${new Date().getFullYear()}-${d.d}` : ""} onChange={(e) => put({ days: g.days.map((x, n) => (n === i ? { ...x, d: e.target.value.slice(5) } : x)) })} /><input value={d.t} maxLength={120} aria-label="Words" placeholder="Happy birthday, {name}" onChange={(e) => put({ days: g.days.map((x, n) => (n === i ? { ...x, t: e.target.value } : x)) })} /><Tap label="Remove" onClick={() => put({ days: g.days.filter((_, n) => n !== i) })}><X /></Tap></div>)}
      <button className="btn" onClick={() => put({ days: [...g.days, { d: "", t: "" }] })}><Plus />Add a day</button>
      <h2>Since when</h2><p className="soft">The day it all began. Both of you see how many days it is, and what's next.</p>
      <div className="row"><input type="date" aria-label="Since when" value={g.since} max={dayName(Date.now())} onChange={(e) => put({ since: e.target.value })} />{g.since && <small>{num(daysSince(g.since))} days</small>}</div>
      <h2>Open when…</h2><p className="soft">Letters for later, in the hidden playlist. With a date, one stays closed until that day, and shows on the first page then.</p>
      {(g.opens || []).map((x, i) => { const at = (part) => put({ opens: g.opens.map((y, n) => (n === i ? { ...y, ...part } : y)) }); return <div key={x.id} className="open1"><div className="row"><span>Open when</span><input value={x.w} maxLength={80} aria-label="Open when" placeholder="you miss me" onChange={(e) => at({ w: e.target.value })} /><Tap label="Remove" onClick={() => put({ opens: g.opens.filter((_, n) => n !== i) })}><X /></Tap></div><textarea rows={3} maxLength={5000} aria-label="The words inside" placeholder="The words inside" value={x.t} onChange={(e) => at({ t: e.target.value })} /><div className="row"><label>Not before<input type="date" value={x.d || ""} onChange={(e) => at({ d: e.target.value })} /></label><label>With a song<select value={x.s || ""} onChange={(e) => at({ s: e.target.value })}><option value="">None</option>{[...cloud.get().songs].sort((a, b) => a.title.localeCompare(b.title)).map((s) => <option key={s.id} value={s.id}>{s.title}, {s.artist}</option>)}</select></label></div></div>; })}
      <button className="btn" onClick={() => put({ opens: [...(g.opens || []), { id: Math.random().toString(36).slice(2, 10), w: "", t: "", d: "", s: "" }] })}><Plus />Add a letter</button>
      <h2>The hidden playlist</h2><p className="soft">They find it by tapping the face in the greeting five times. Add songs from a song's menu: "Hide for {who}".</p>
      <input value={g.name} maxLength={60} aria-label="Playlist name" placeholder="Our songs" onChange={(e) => put({ name: e.target.value })} />
      {g.ours.map((x, i) => song[x.s] && <div key={x.s} className="row our"><Cover s={song[x.s]} size={48} /><span className="who"><b>{song[x.s].title}</b><input value={x.n} maxLength={300} aria-label={`Words for ${song[x.s].title}`} placeholder="A few words about this one" onChange={(e) => ours(i, { n: e.target.value })} /></span><Tap label="Up" disabled={!i} onClick={() => move(i, -1)}><ArrowUp /></Tap><Tap label="Down" disabled={i === g.ours.length - 1} onClick={() => move(i, 1)}><ArrowDown /></Tap><Tap label="Remove" onClick={() => put({ ours: g.ours.filter((_, n) => n !== i) })}><Trash2 /></Tap></div>)}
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
      {!open ? <button className="sealed" onClick={(e) => { setOpen(true); hearts(e.clientX, e.clientY, 18); rain(12); }}><Heart fill="currentColor" /><b>For {gift.nick || "you"}</b><small>From {from?.name || "a friend"}. Tap to open.</small></button>
        : <article><Face name="hearts" /><Words text={named(gift)} /><button className="btn main" onClick={openedGift}>Open my music</button></article>}
    </section>
  );
}
const named = (g) => g.letter.replaceAll("{name}", g.nick || cloud.get().me?.name?.split(" ")[0] || "you");
const Words = ({ text }) => text.split("\n").map((l, i) => <p key={i} style={{ animationDelay: `${300 + i * 260}ms` }}>{l || "\u00a0"}</p>);

/* ---------- letters for later ---------- */

const locked = (x) => x.d && x.d > dayName(Date.now());
const day = (d) => new Date(d + "T00:00").toLocaleDateString("en-IN", { day: "numeric", month: "long", year: d.slice(0, 4) === dayName(Date.now()).slice(0, 4) ? undefined : "numeric" });
function openOne(x) {
  if (locked(x)) return toast(`This one opens on ${day(x.d)}.`);
  read.set({ [x.id]: Date.now() });
  const s = cloud.get().song[x.s];
  ask(<div className="openone"><Face name="love" /><h2>Open when {x.w}</h2><article><Words text={x.t} /></article>{s && <button className="chip" onClick={() => playList([s.id], s.id, { label: `Open when ${x.w}`, view: { at: "ours" } })}><Cover s={s} size={44} /><span className="who"><b>{s.title}</b><small>{s.artist}</small></span><Play fill="currentColor" /></button>}<div className="row end"><button className="btn main" onClick={shut}>Close</button></div></div>);
}
function Opens({ list }) {
  const seen = read.use();
  if (!list?.length) return null;
  return <section className="opens">{list.map((x) => <button key={x.id} className={locked(x) ? "locked" : seen[x.id] ? "seen" : ""} onClick={(e) => { if (!locked(x) && !seen[x.id]) hearts(e.clientX, e.clientY, 12); openOne(x); }}>{locked(x) ? <Lock /> : seen[x.id] ? <MailOpen /> : <Mail />}<small>{locked(x) ? `Opens ${day(x.d)}` : "Open when"}</small><b>{x.w}</b></button>)}</section>;
}

/** On the first page, for the two of them: how many days, what's next, and a letter whose day it is. */
export function ForTwo() {
  const { gift, gifts, members, me } = cloud.use();
  const seen = read.use();
  const [g, other] = gift?.since || gift?.days?.length || gift?.opens?.length ? [gift, gift.from] : (() => { const x = Object.values(gifts).find((y) => y.since || y.days?.length); return [x, x?.id]; })();
  if (!g) return null;
  const who = other === g.from ? members.find((m) => m.id === other)?.name.split(" ")[0] : g.nick || members.find((m) => m.id === other)?.name.split(" ")[0];
  const next = nextDay(g), n = daysSince(g.since), mine = g === gift;
  const due = mine && (g.opens || []).find((x) => x.d && !locked(x) && !seen[x.id]);
  const name = next && (next.since ? `${+dayName(Date.now() + next.left * 864e5).slice(0, 4) - +g.since.slice(0, 4)} years` : next.t.replaceAll("{name}", g.nick || me.name.split(" ")[0]));
  if (!n && !next && !due) return null;
  return (
    <div className="fortwo" style={g.color ? { "--hot": g.color } : undefined}>
      {n > 0 && <span className="chip"><Heart fill="currentColor" /><span><b>{num(n)}</b> days with {who}</span></span>}
      {next && next.left <= 60 && <span className="chip"><span>{next.left === 0 ? <>Today: <b>{name}</b></> : <><b>{many(next.left, "day")}</b> to {next.since || !mine ? name : <i>a surprise</i>}</>}</span></span>}
      {due && <button className="chip due" onClick={(e) => { hearts(e.clientX, e.clientY, 16); openOne(due); }}><Mail /><span>A letter from {who} to open</span></button>}
    </div>
  );
}

/** The hidden playlist. */
export function Ours() {
  const { gift, song, members } = cloud.use();
  const now = queue.use((q) => q.now);
  const [reading, setReading] = useState(false);
  const list = (gift?.ours || []).filter((x) => song[x.s]);
  if (!gift) return null;
  const name = gift.name || "Our songs", ids = list.map((x) => x.s), from = { label: name, view: { at: "ours" } };
  return (
    <div className="page ours">
      <header><Face name="love" className="bigface" /><h1>{name}</h1><p className="soft">{many(list.length, "song")}, from {members.find((m) => m.id === gift.from)?.name}</p>
        <div className="row">{ids.length > 0 && <button className="btn main" onClick={() => playList(ids, null, from)}><Play fill="currentColor" />Play</button>}{gift.letter && <button className="btn" onClick={() => setReading(!reading)}>{reading ? "Close the letter" : "Read the letter"}</button>}</div></header>
      <Opens list={gift.opens} />
      {reading && <article className="again"><Words text={named(gift)} /></article>}
      {list.map((x) => <button key={x.s} className={`ourrow ${now === x.s ? "now" : ""}`} onClick={() => playList(ids, x.s, from)}><Cover s={song[x.s]} size={92} /><span className="who"><b>{song[x.s].title}</b><small>{song[x.s].artist}</small>{x.n && <p>{x.n}</p>}</span></button>)}
    </div>
  );
}
