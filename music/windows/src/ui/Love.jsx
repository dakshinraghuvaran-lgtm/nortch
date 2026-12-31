/* Hearts for a friend, live. (Android: ui/Love.kt.) */
import { useEffect, useRef, useState } from "react";
import { Headphones, Heart } from "lucide-react";
import { cloud, dropNote, sendNote } from "../lib/cloud.js";
import { follow } from "../lib/player.js";
import { HEART, hearty } from "../lib/recent.js";
import { toast } from "../lib/store.js";
import { Cover, Tap } from "./bits.jsx";
import { feel, hearts } from "./Hello.jsx";
import { Person } from "./Friends.jsx";

const first = (m) => m?.name?.split(" ")[0] || "A friend";
const waiting = {};
/** Many quick taps go as one. */
export function sendHeart(m, e) {
  hearts(e.clientX, e.clientY, 6);
  feel("liked");
  waiting[m.id] = (waiting[m.id] || 0) + 1;
  if (waiting[m.id] > 1) return;
  setTimeout(() => {
    const n = Math.min(20, waiting[m.id]);
    delete waiting[m.id];
    sendNote(m.id, cloud.get().members.find((x) => x.id === m.id)?.now?.song || "", HEART.repeat(n));
    toast(n === 1 ? `Sent ${first(m)} a heart.` : `Sent ${first(m)} ${n} hearts.`);
  }, 1200);
}
export const LoveButton = ({ m }) => <Tap label={`Send ${first(m)} a heart`} onClick={(e) => { e.stopPropagation(); sendHeart(m, e); }}><Heart className="beat" fill="currentColor" /></Tap>;

/** Hearts from others: they float up over everything, once. */
export function LoveComes() {
  const notes = cloud.use((v) => v.notes), me = cloud.use((v) => v.me), had = useRef(new Set());
  const [here, setHere] = useState(!document.hidden);
  useEffect(() => { const f = () => setHere(!document.hidden); document.addEventListener("visibilitychange", f); return () => document.removeEventListener("visibilitychange", f); }, []);
  useEffect(() => {
    // (In the tray they wait until someone looks.)
    if (!here) return;
    const come = notes.filter((n) => n.to === me?.id && !n.seen && !n.kind && hearty(n.text) && !had.current.has(n.id));
    if (!come.length) return;
    const { members, song } = cloud.get(), from = {};
    let all = 0;
    for (const n of come) { had.current.add(n.id); (from[n.from] ??= { n: 0, song: n.song }).n += n.text.length; all += n.text.length; dropNote(n.id); }
    for (const [id, x] of Object.entries(from)) toast(`${first(members.find((m) => m.id === id))} sent you ${x.n === 1 ? "a heart" : `${x.n} hearts`} ${HEART}${song[x.song] ? ` during ${song[x.song].title}` : ""}`);
    feel("liked", 5000);
    for (let i = 0; i < Math.min(14, 4 + all); i++) setTimeout(() => hearts(innerWidth * (0.1 + 0.8 * Math.random()), innerHeight * (0.7 + 0.22 * Math.random()), 4), i * 170);
  }, [notes, me, here]);
  return null;
}

/** A friend who's listening right now: hear it with them, or send a heart. */
export function LiveCard({ m }) {
  const s = cloud.use((v) => v.song)[m.now?.song];
  if (!s) return null;
  return (
    <div className="livecard" onClick={() => follow(m.id)} title={`Listen together with ${m.name}`}>
      <span className="lid"><Cover path={s.cover} size={58} /><Person m={m} size={24} /></span>
      <span className="who"><small><span className="bars"><i /><i /><i /></span>{first(m)} is listening</small><b>{s.title}</b><small>{s.artist}</small></span>
      <LoveButton m={m} /><Tap label="Listen together" onClick={(e) => { e.stopPropagation(); follow(m.id); }}><Headphones /></Tap>
    </div>
  );
}
