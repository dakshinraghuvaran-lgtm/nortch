/* Guess the song: a few seconds, four names. The sooner you know it, the more points. */
import { useEffect, useMemo, useRef, useState } from "react";
import { AudioLines, Check, Play, RotateCcw, Trophy, X } from "lucide-react";
import { cloud, editMe, mayAdd } from "../lib/cloud.js";
import { clip } from "../lib/player.js";
import { points, quiz } from "../lib/next.js";
import { num } from "../lib/words.js";
import { prefs, toast } from "../lib/store.js";
import { Cover, Empty, go } from "./bits.jsx";
import { Face, hearts } from "./Hello.jsx";
import { Person } from "./Friends.jsx";

const TIME = 10000;
export function Guess() {
  const { songs, song, plays, liked, me, members } = cloud.use();
  const [from, setFrom] = useState("known"), [game, setGame] = useState(null);
  const known = useMemo(() => { const ids = new Set([...plays.map((p) => p.song), ...Object.keys(liked)]); return songs.filter((s) => ids.has(s.id)); }, [songs, plays, liked]);
  const pool = from === "known" ? known : songs;
  const board = [...members].filter((m) => m.best > 0).sort((a, b) => b.best - a.best);
  if (songs.length < 4) return <div className="page"><h1>Guess the song</h1><Empty title="A few more songs first">The game needs at least four songs in your cloud.{mayAdd() && <><br /><button className="btn" onClick={() => go({ at: "upload" })}>Add songs</button></>}</Empty></div>;
  if (game) return <Game key={game.key} rounds={game.rounds} me={me} again={() => start()} stop={() => setGame(null)} />;
  function start() { const key = "q" + Date.now(), rounds = quiz(pool, songs, key); if (rounds.length) setGame({ key, rounds }); else toast("Play or like a few songs first, or pick all songs."); }
  return (
    <div className="page guess">
      <Face name="cool" className="bigface" /><h1>Guess the song</h1><p className="soft">Ten songs, a few seconds each. The sooner you know it, the more points.</p>
      <div className="tabs"><button className={from === "known" ? "on" : ""} onClick={() => setFrom("known")}>Songs I know</button><button className={from === "all" ? "on" : ""} onClick={() => setFrom("all")}>All songs</button></div>
      <button className="btn main" onClick={start}><Play fill="currentColor" />Start</button>
      {board.length > 0 && <div className="board best"><h2>Best scores</h2>{board.map((m, n) => <div key={m.id}><Person m={m} size={36} /><b>{m.id === me.id ? "You" : m.name}</b><span className="grow" /><small>{n === 0 && <Trophy />}{num(m.best)}</small></div>)}</div>}
    </div>
  );
}
function Game({ rounds, me, again, stop }) {
  const [i, setI] = useState(0), [said, setSaid] = useState(null), [score, setScore] = useState(0), [right, setRight] = useState(0), [state, setState] = useState("load");
  const off = useRef(), t0 = useRef(0), timer = useRef(), r = rounds[i];
  useEffect(() => {
    if (!r) return;
    let on = true;
    setSaid(null); setState("load");
    clip(r.song, r.start, () => { t0.current = Date.now(); }).then((s) => { if (!on) return s(); off.current = s; setState("on"); timer.current = setTimeout(() => answer(null), TIME); }, () => { if (!on) return; toast("That song couldn't be loaded. Next one."); setI((x) => x + 1); });
    return () => { on = false; clearTimeout(timer.current); off.current?.(); off.current = null; };
  }, [i]);
  const answer = (s, e) => {
    if (said || state !== "on") return;
    clearTimeout(timer.current);
    const good = s?.id === r.song.id;
    if (good) { setScore((x) => x + points(Date.now() - t0.current, TIME)); setRight((x) => x + 1); if (e) hearts(e.clientX, e.clientY, 5); }
    setSaid(s || {});
    setState("told");
    setTimeout(() => setI((x) => x + 1), 1900);
  };
  useEffect(() => { const k = (e) => { if (/^[1-4]$/.test(e.key)) answer(r?.choices[e.key - 1]); }; addEventListener("keydown", k); return () => removeEventListener("keydown", k); });
  const best = useRef(me.best || prefs.get().best || 0).current;
  useEffect(() => { if (!r && score > best) { prefs.set({ best: score }); editMe({ best: score }); } }, [r]);
  if (!r) return (
    <div className="page guess"><Face name={right > rounds.length * 0.6 ? "liked" : right > rounds.length * 0.3 ? "hi" : "missed"} className="bigface" /><small>{right} of {rounds.length} right</small><strong className="huge">{num(score)}</strong>
      <p className="soft">{score > best ? (best ? `Your best ever. It was ${num(best)}.` : "Your first score. Your friends can see it now.") : `Your best is ${num(best)}.`}</p>
      <div className="row"><button className="btn main" onClick={again}><RotateCcw />Again</button><button className="btn" onClick={stop}>Done</button></div></div>
  );
  return (
    <div className="page guess play1">
      <div className="steps">{rounds.map((_, n) => <span key={n} className={n < i ? "on" : n === i ? "at" : ""} />)}</div>
      <div className="disc">{state === "told" ? <Cover s={r.song} size={200} /> : <span className={`cover ${state}`}><AudioLines /></span>}</div>
      <div className="clock">{state === "on" && <i style={{ animationDuration: `${TIME}ms` }} />}</div>
      <p className="soft">{state === "load" ? "Getting the song…" : state === "on" ? "Which one is it?" : said.id === r.song.id ? "Yes!" : said.id ? `No, it's ${r.song.title}` : `Too late. It's ${r.song.title}`}</p>
      <div className="answers">{r.choices.map((s, n) => <button key={s.id} disabled={state === "load"} className={state === "told" ? (s.id === r.song.id ? "yes" : s.id === said.id ? "no" : "off") : ""} onClick={(e) => answer(s, e)}><i>{n + 1}</i><span className="who"><b>{s.title}</b><small>{s.artist}</small></span>{state === "told" && s.id === r.song.id && <Check />}{state === "told" && s.id === said.id && s.id !== r.song.id && <X />}</button>)}</div>
      <div className="row"><b>{num(score)} points</b><button className="link" onClick={stop}>Stop</button></div>
    </div>
  );
}
