/* What was played, and what came into the cloud, day by day. (Android: ui/Recent.kt.) */
import { useMemo } from "react";
import { cloud } from "../lib/cloud.js";
import { addedDays, playedDays } from "../lib/recent.js";
import { Empty, go } from "./bits.jsx";
import { Songs } from "./Songs.jsx";
import { Face } from "./Hello.jsx";
import { Person } from "./Friends.jsx";

const clock = (at) => new Date(at).toLocaleTimeString("en-US", { hour: "numeric", minute: "2-digit" }).toLowerCase();
export function Recent({ tab = "played" }) {
  const songs = cloud.use((v) => v.songs), song = cloud.use((v) => v.song), plays = cloud.use((v) => v.plays), members = cloud.use((v) => v.members);
  const played = useMemo(() => playedDays(plays, (id) => song[id]), [plays, song]), added = useMemo(() => addedDays(songs), [songs]);
  return (
    <div className="page">
      <h1>Recents</h1>
      <div className="chips">{[["played", "Played"], ["added", "Added"]].map(([id, name]) => <button key={id} aria-pressed={tab === id} className={tab === id ? "on" : ""} onClick={() => go({ at: "recent", tab: id })}>{name}</button>)}</div>
      {tab === "added" ? added.map(([day, l]) => <section key={day} className="day"><h2>{day}</h2><Songs songs={l} from={{ label: `Added ${day.toLowerCase()}`, view: { at: "recent", tab } }} tag={(s) => { const m = members.find((x) => x.id === s.by); return m && <span title={`From ${m.name}`}><Person m={m} size={22} /></span>; }} /></section>)
        : played.length ? played.map(([day, l]) => { const of = Object.fromEntries(l.map((x) => [x.song, x])); return <section key={day} className="day"><h2>{day}</h2><Songs songs={l.map((x) => song[x.song])} from={{ label: "Recently played", view: { at: "recent", tab } }} tag={(s) => <small className="when">{of[s.id].times > 1 && <b>{of[s.id].times}×</b>}{clock(of[s.id].at)}</small>} /></section>; })
        : <Empty title="Nothing played yet"><Face name="dance" className="bigface" /><br />Every song you play shows here, day by day.</Empty>}
    </div>
  );
}
