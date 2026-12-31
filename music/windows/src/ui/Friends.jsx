import { useEffect, useMemo, useState } from "react";
import { Gamepad2, Headphones, Heart, ListPlus, Play, Send, Shuffle, Trash2, X } from "lucide-react";
import { cloud, dropNote, newList, seeNote, sendNote, showTime, tastes, uid } from "../lib/cloud.js";
import { alone, deck, follow, playList } from "../lib/player.js";
import { blend, dayName, daysOf, lastDays, tasteOf } from "../lib/mix.js";
import { compare } from "../lib/wrapped.js";
import { long, many, num } from "../lib/words.js";
import { toast } from "../lib/store.js";
import { ask, Cover, Empty, go, openMenu, shut, Tap } from "./bits.jsx";
import { Songs } from "./Songs.jsx";
import { Face } from "./Hello.jsx";
import { hearty } from "../lib/recent.js";
import { LoveButton } from "./Love.jsx";

/** A person: their first letter in their color. */
export const Person = ({ m, size = 44 }) => <span className="person" style={{ "--h": m?.hue || 0, width: size, height: size, fontSize: size * 0.44 }} aria-hidden>{[...(m?.name || "?")][0].toUpperCase()}</span>;
const live = (m, song) => (m.now?.on && Date.now() - m.now.at < 100000 && song[m.now.song]) || null;
const useTastes = () => { const [t, set] = useState(null); useEffect(() => { let on = true; tastes().then((x) => on && set(x), () => on && set({})); return () => { on = false; }; }, []); return t; };
const least = (ms) => (ms > 0 && ms < 60000 ? "1 min" : long(ms));

export function Friends() {
  const { members, me, song, plays, notes } = cloud.use();
  const along = deck.use((d) => d.along);
  const all = useTastes();
  const friends = members.filter((m) => m.id !== me.id).sort((a, b) => !!live(b, song) - !!live(a, song) || a.name.localeCompare(b.name));
  const champ = members.filter((m) => m.best > 0).sort((a, b) => b.best - a.best)[0];
  const inbox = notes.filter((n) => song[n.song] && !hearty(n.text));
  return (
    <div className="page">
      <h1>Friends</h1>
      {!friends.length && <p className="soft">Nobody else is here yet. Send your friends the app and the invite code.</p>}
      <button className="gamecall" onClick={() => go({ at: "guess" })}><Gamepad2 /><span className="who"><b>Guess the song</b><small>{champ ? `${champ.id === me.id ? "You lead" : `${champ.name} leads`} with ${num(champ.best)} points` : "Who knows the songs best?"}</small></span><Play fill="currentColor" /></button>
      <div className="people">
        {friends.map((m) => {
          const s = live(m, song);
          return (
            <div key={m.id} className={s ? "on" : ""}>
              <Person m={m} size={52} />
              <span className="who"><b>{m.name}</b><small>{s ? <><span className="bars"><i /><i /><i /></span>{s.title}, {s.artist}</> : m.user ? "@" + m.user : ""}</small></span>
              <LoveButton m={m} />
              {along === m.id ? <button className="btn" onClick={alone}><X />Stop following</button> : s && <button className="btn main" onClick={() => { follow(m.id); toast(`You're listening with ${m.name}. It ends when you press something in the player.`); }}><Headphones />Listen together</button>}
              <button className="btn" onClick={() => go({ at: "blend", id: m.id })}><Shuffle />Blend</button>
            </div>
          );
        })}
        {friends.length > 1 && <button className="link" onClick={() => go({ at: "blend", id: friends.map((m) => m.id).join(",") })}>Blend with everyone</button>}
      </div>
      <Time me={me} plays={plays} members={members} all={all} />
      {inbox.length > 0 && <section className="shelf"><h2>Songs you sent each other</h2>{inbox.map((n) => <Note key={n.id} n={n} />)}</section>}
    </div>
  );
}

/* ---------- listening time ---------- */

function Time({ me, plays, members, all }) {
  const [span, setSpan] = useState(7);
  const days = useMemo(() => daysOf(plays), [plays]);
  const { list, ms } = lastDays(days, span), most = Math.max(1, ...list.map((d) => d.ms));
  const now = dayName(Date.now());
  const rows = [{ m: me, days }, ...members.filter((m) => m.id !== me.id && m.time && all?.[m.id]?.days).map((m) => ({ m, days: all[m.id].days }))].map((r) => ({ ...r, today: r.days[now] || 0, week: lastDays(r.days, 7).ms, month: lastDays(r.days, 30).ms })).sort((a, b) => b.week - a.week);
  const top = Math.max(1, ...rows.map((r) => r.week));
  return (
    <section className="shelf time">
      <h2>Listening time</h2>
      <div className="panel">
        <div className="stats"><div><small>Today</small><strong>{least(days[now] || 0)}</strong></div><div><small>Last 7 days</small><strong>{least(lastDays(days, 7).ms)}</strong></div><div><small>Last 30 days</small><strong>{least(lastDays(days, 30).ms)}</strong></div>
          <div className="tabs">{[[7, "Week"], [30, "Month"]].map(([n, t]) => <button key={n} className={span === n ? "on" : ""} onClick={() => setSpan(n)}>{t}</button>)}</div></div>
        <div className={`days ${span > 7 ? "many" : ""}`} role="img" aria-label={`${least(ms)} in ${span} days`}>{list.map((d) => { const at = new Date(d.at), name = at.toLocaleDateString("en-IN", { weekday: "short", day: "numeric", month: "short" }); return <div key={d.day} title={`${name}: ${least(d.ms)}`}><i style={{ "--v": d.ms / most }} className={d.day === now ? "now" : ""} /><span>{span > 7 ? (at.getDate() % 5 === 0 ? at.getDate() : "") : at.toLocaleDateString("en-IN", { weekday: "short" })}</span></div>; })}</div>
      </div>
      <label className="check"><input type="checkbox" checked={!!me.time} onChange={(e) => showTime(e.target.checked)} /><span>Show my listening time to friends<small>{me.time ? "They see your time a day, for the last 30 days." : "Off: only you see it."}</small></span></label>
      {rows.length > 1 && <div className="board">{rows.map((r) => <div key={r.m.id}><Person m={r.m} size={36} /><b>{r.m.id === me.id ? "You" : r.m.name}</b><span className="meter"><i style={{ width: `${(r.week / top) * 100}%` }} /></span><small>{least(r.today)} today</small><small>{least(r.week)} this week</small></div>)}</div>}
    </section>
  );
}

/* ---------- Blend ---------- */

export function Blend({ id }) {
  const { members, me, songs, song, plays } = cloud.use();
  const all = useTastes();
  const who = id.split(",").map((x) => members.find((m) => m.id === x)).filter(Boolean);
  const people = [me, ...who];
  const mine = useMemo(() => tasteOf(plays, song), [plays, song]);
  const seed = [...id.split(","), me.id].sort().join() + dayName(Date.now());
  const list = useMemo(() => all && blend([mine, ...who.map((m) => all[m.id] || {})], songs, seed), [all, songs, seed]);
  const name = "You + " + who.map((m) => m.name.split(" ")[0]).join(" + ");
  if (!list) return <div className="page"><p className="lnote">Mixing…</p></div>;
  const quietOnes = who.filter((m) => !all[m.id]?.ms), match = who.length === 1 && !quietOnes.length && Math.min(mine.ms, all[who[0].id].ms) > 6e5 ? compare(mine, all[who[0].id]) : null;
  const mix = list.map((x) => x.song), by = Object.fromEntries(list.map((x) => [x.song.id, x.who]));
  const from = { label: name, view: { at: "blend", id } };
  return (
    <div className="page">
      <header className="head"><div className="faces">{people.map((m) => <Person key={m.id} m={m} size={who.length > 2 ? 84 : 112} />)}</div><div><small>Blend, new every day</small><h1>{name}</h1>{match && <p>{match.match}% the same taste{song[match.song] ? <>. The song you share: <b>{song[match.song].title}</b></> : ""}</p>}{quietOnes.length > 0 && <p>{quietOnes.map((m) => m.name).join(" and ")} {quietOnes.length > 1 ? "haven't" : "hasn't"} played much yet, so this is mostly you.</p>}</div></header>
      {mix.length ? <>
        <div className="bar"><button className="play big" aria-label="Play" onClick={() => playList(mix.map((s) => s.id), null, from)}><Play fill="currentColor" /></button><button className="btn" onClick={() => { go({ at: "list", id: newList(name, mix.map((s) => s.id), true) }); toast("Saved as a playlist you share."); }}><ListPlus />Keep as a playlist</button><span className="grow" /><span className="soft">{many(mix.length, "song")}</span></div>
        <div className="legend">{people.map((m, i) => <span key={m.id}><Person m={m} size={20} />{i ? m.name.split(" ")[0] : "You"}</span>)}<span><Heart fill="currentColor" />Both</span></div>
        <Songs songs={mix} from={from} tag={(s) => (by[s.id] < 0 ? <Heart className="both" fill="currentColor" aria-label="Both" /> : <Person m={people[by[s.id]]} size={20} />)} />
      </> : <Empty title="Nothing to mix yet"><Face name="nolyrics" className="bigface" /><br />Play some songs first. Then this fills with what you both like.</Empty>}
    </div>
  );
}

/* ---------- a song with a few words ---------- */

export const sendSong = (s) => ask(<SendSong s={s} />);
function SendSong({ s }) {
  const { members, me } = cloud.get();
  const friends = members.filter((m) => m.id !== me.id);
  const [to, setTo] = useState(friends.length === 1 ? friends[0].id : null), [text, setText] = useState("");
  return (
    <form onSubmit={(e) => { e.preventDefault(); if (!to) return; sendNote(to, s.id, text); toast(`Sent to ${friends.find((m) => m.id === to).name}.`); shut(); }}>
      <h2>Send {s.title}</h2>
      {friends.length ? <div className="choose">{friends.map((m) => <button type="button" key={m.id} className={to === m.id ? "on" : ""} aria-pressed={to === m.id} onClick={() => setTo(m.id)}><Person m={m} size={34} />{m.name}</button>)}</div> : <p>Nobody else is in your cloud yet.</p>}
      <label>A few words<textarea rows={3} maxLength={1000} value={text} placeholder="This one made me think of you" onChange={(e) => setText(e.target.value)} /></label>
      <div className="row end"><button type="button" className="btn" onClick={shut}>Cancel</button><button className="btn main" disabled={!to}><Send />Send</button></div>
    </form>
  );
}
export function Note({ n, big }) {
  const { members, song, gift } = cloud.use();
  const mine = n.from === uid(), other = members.find((m) => m.id === (mine ? n.to : n.from)), s = song[n.song];
  const dear = !mine && gift?.from === n.from;
  if (!s) return null;
  const play = () => { if (!mine && !n.seen) seeNote(n.id); playList([s.id], s.id, { label: `From ${mine ? "you" : other?.name}`, view: { at: "friends" } }); };
  return (
    <div className={`note ${big ? "bignote" : ""} ${dear ? "dear" : ""}`}>
      <button className="pic" aria-label={`Play ${s.title}`} onClick={play}><Cover path={s.cover} size={big ? 84 : 56} /><Play fill="currentColor" /></button>
      <span className="who"><small>{mine ? `You sent ${other?.name || "a friend"}` : `${other?.name || "A friend"} sent you${dear ? " ♡" : ""}`}</small><b>{s.title}</b>{n.text && <p>{n.text}</p>}</span>
      {big ? <Tap label="Close" onClick={() => seeNote(n.id)}><X /></Tap> : <Tap label="Remove" onClick={(e) => openMenu(e, [[<Trash2 />, "Remove this message", () => dropNote(n.id), "bad"]])}><Trash2 /></Tap>}
    </div>
  );
}
