/* How it sounds: moods, speed and the equalizer; and the things to do while listening together. */
import { useEffect, useRef, useState } from "react";
import { MessageCircle, Minus, Plus, X } from "lucide-react";
import { cloud, sayNow } from "../lib/cloud.js";
import { alone, company, deck, EQ, MOODS } from "../lib/player.js";
import { prefs, store } from "../lib/store.js";
import { ask, shut, Tap } from "./bits.jsx";
import { hearts } from "./Hello.jsx";

export const openSound = () => ask(<Sound />);
export function Sound() {
  const mood = prefs.use((p) => p.mood), speed = prefs.use((p) => p.speed), eq = prefs.use((p) => p.eq), along = deck.use((d) => d.along);
  const own = (MOODS[mood]?.[2] ?? 1) === 1;
  const set = (v) => { alone(); prefs.set(v); };
  const to = (x) => set({ speed: Math.max(0.5, Math.min(2, Math.round(x * 20) / 20)) });
  return (
    <>
      <h2>Sound</h2>
      {along && <p>You hear what your friend hears. Pick something here and you're on your own again.</p>}
      <div className="moods">{Object.entries(MOODS).map(([k, [name, about]]) => <button key={k} className={mood === k ? "on" : ""} aria-pressed={mood === k} onClick={() => set({ mood: k })}><b>{name}</b><small>{about}</small></button>)}</div>
      <div className="item"><span><b>Speed</b><small>{own ? "The voices keep their pitch." : `${MOODS[mood][0]} has its own speed.`}</small></span>
        <div className="row"><Tap label="Slower" disabled={!own || speed <= 0.5} onClick={() => to(speed - 0.05)}><Minus /></Tap><button className="speed" disabled={!own} title="Back to normal" onClick={() => to(1)}>{own ? speed.toFixed(2).replace(/0$/, "") : MOODS[mood][2]}×</button><Tap label="Faster" disabled={!own || speed >= 2} onClick={() => to(speed + 0.05)}><Plus /></Tap></div></div>
      <div className="item"><span><b>Equalizer</b></span><select value={eq} aria-label="Equalizer" onChange={(e) => prefs.set({ eq: e.target.value })}>{Object.entries(EQ).map(([k, [n]]) => <option key={k} value={k}>{n}</option>)}</select></div>
      <div className="row end"><button className="btn main" onClick={shut}>Done</button></div>
    </>
  );
}

/* ---------- listening together ---------- */

const SAY = ["♥", "(♡‿♡)", "(≧◡≦)", "┌(^-^)┘", "(╥﹏╥)", "(⌐■_■)"];
const said = store({ list: [] });
/** Shows what someone says for a few seconds. */
function pop(name, x) {
  const id = Math.random();
  said.set((v) => ({ list: [...v.list, { id, name, x }].slice(-4) }));
  if (x === "♥") hearts(innerWidth / 2, innerHeight - 170, 10);
  setTimeout(() => said.set((v) => ({ list: v.list.filter((s) => s.id !== id) })), 5000);
}
const say = (x) => { if (!x.trim()) return; sayNow(x.trim()); pop("You", x.trim()); };

/** Always there: what friends who listen with me say right now. */
export function Said() {
  const { list } = said.use();
  const members = cloud.use((v) => v.members), seen = useRef(null);
  useEffect(() => {
    const first = !seen.current, was = (seen.current ??= {});
    const near = new Set(company().map((m) => m.id));
    for (const m of members) {
      if (!m.say || was[m.id] === m.say.at) continue;
      was[m.id] = m.say.at;
      if (!first && near.has(m.id)) pop(m.name.split(" ")[0], m.say.x);
    }
  }, [members]);
  return <div className="said" role="status">{list.map((s) => <p key={s.id}><small>{s.name}</small>{s.x}</p>)}</div>;
}
/** The buttons in the player, while someone is listening with me. */
export function Reactions() {
  const with1 = cloud.use((v) => company(v).map((m) => m.name.split(" ")[0]).join(", "));
  deck.use((d) => d.along);
  const [open, setOpen] = useState(false), [text, setText] = useState("");
  if (!with1) return null;
  return (
    <div className="react">
      <small>Listening with {with1}</small>
      <div className="row">{SAY.map((x) => <button key={x} className="face" aria-label={`Send ${x}`} onClick={() => say(x)}>{x}</button>)}<Tap label="Write something" on={open} onClick={() => setOpen(!open)}>{open ? <X /> : <MessageCircle />}</Tap></div>
      {open && <form onSubmit={(e) => { e.preventDefault(); say(text); setText(""); }}><input autoFocus maxLength={80} aria-label="Say something" placeholder="Say something" value={text} onChange={(e) => setText(e.target.value)} /></form>}
    </div>
  );
}
