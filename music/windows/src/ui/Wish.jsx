/* Wishes: a wall for only the two of them, where both write. (Android: ui/Wish.kt.) */
import { useEffect, useState } from "react";
import { ChevronRight, Heart, X } from "lucide-react";
import { cloud, dropNote, seeNote, sendWish } from "../lib/cloud.js";
import { dayTitle } from "../lib/recent.js";
import { Empty, go, sure, Tap } from "./bits.jsx";
import { Face, feel, hearts, rain } from "./Hello.jsx";

/** The other one: who made something special for me, or who I made it for. */
export function useDear() {
  const { gift, gifts, members, notes, me } = cloud.use();
  const m = members.find((x) => x.id === gift?.from) || members.find((x) => gifts[x.id]);
  if (!m) return null;
  return { m, me, who: gifts[m.id]?.nick || m.name.split(" ")[0], all: notes.filter((n) => n.kind === "wish" && (n.from === m.id || n.to === m.id)) };
}
const IDEAS = ["Happy New Yearrr 🎉", "Youuu and only youuu ♡", "This year I wish for us ", "Happy birthdayyy 🎂", "Thank you for beinggg you 💕", "One day we will "];

/** On the first page. */
export function WishCard() {
  const x = useDear();
  if (!x) return null;
  const fresh = x.all.find((n) => n.to === x.me.id && !n.seen), last = fresh || x.all[0];
  return <button className={`wishcard ${fresh ? "fresh" : ""}`} onClick={() => go({ at: "wishes" })}><Heart fill="currentColor" /><span className="who"><b>{fresh ? `${x.who} wrote a wish for you` : "Our wishes"}</b><small>{last?.text || `Write the first one for ${x.who}`}</small></span><ChevronRight /></button>;
}

export function Wishes() {
  const x = useDear(), [text, setText] = useState("");
  const fresh = (x?.all || []).filter((n) => n.to === x.me.id && !n.seen).map((n) => n.id).join();
  useEffect(() => { if (fresh) { rain(12); fresh.split(",").forEach(seeNote); } }, [fresh]);
  if (!x) return <Empty title="Wishes are for two">Make something special for someone in Settings, and this page is for the two of you.</Empty>;
  const send = (e) => { if (!text.trim()) return; sendWish(x.m.id, text); setText(""); hearts(e.clientX || innerWidth / 2, e.clientY || innerHeight / 2, 16); rain(8); feel("happy", 5000); };
  return (
    <div className="page set wishes"><h1>Our wishes</h1><p className="soft">Only you and {x.who} can see these.</p>
      <textarea rows={3} maxLength={1000} aria-label="A wish" placeholder={`A wish for ${x.who}…`} value={text} onChange={(e) => setText(e.target.value)} />
      <div className="row ideas">{IDEAS.map((i) => <button key={i} className="btn small" onClick={() => setText(i)}>{i.trim()}</button>)}</div>
      <button className="btn main wide" disabled={!text.trim()} onClick={send}><Heart fill="currentColor" />Wish it</button>
      <div className="wall">{x.all.map((n) => { const mine = n.from === x.me.id; return <article key={n.id} className={mine ? "mine" : ""}><p>{n.text}</p><small>{mine ? "You" : x.who} · {dayTitle(n.at)}{mine && <Tap label="Delete this wish" onClick={() => sure("Delete this wish?", "It's gone for both of you.", "Delete", () => dropNote(n.id))}><X /></Tap>}</small></article>; })}</div>
      {!x.all.length && <p className="soft none"><Face name="hug" />Yours shows here, and on {x.who}'s phone.</p>}
    </div>
  );
}
