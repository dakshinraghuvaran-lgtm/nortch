/* The first time the app opens in a new year, the old one turns over. Once a year, and only while it's new. (Android: ui/NewYear.kt.) */
import { useEffect, useState } from "react";
import { cloud } from "../lib/cloud.js";
import { kept } from "../lib/store.js";
import { calm } from "./bits.jsx";
import { rain } from "./Hello.jsx";

const seen = kept("new year", { y: 0 });
export function NewYear() {
  const d = new Date(), y = d.getFullYear(), done = seen.use((v) => v.y === y), loaded = cloud.use((v) => v.loaded);
  return done || d.getMonth() || d.getDate() > 20 || !loaded ? null : <Turns y={y} end={() => seen.set({ y })} />;
}
function Turns({ y, end }) {
  const { gift, me } = cloud.use(), who = gift?.nick || me.name.split(" ")[0], [gone, setGone] = useState(false);
  // (For whoever somebody made something special for, in that somebody's words.)
  const text = gift ? `Happy New Yearrr ${who} 💕` : `Happy New Year, ${who}`, under = gift ? "You and only youuu ♡" : "Fresh year, fresh songs.";
  const go = () => { if (gone) return; setGone(true); setTimeout(end, calm() ? 0 : 320); };
  useEffect(() => { const t = setTimeout(() => rain(gift ? 20 : 12), 980); const k = (e) => { if (["Escape", "Enter", " "].includes(e.key)) { e.preventDefault(); e.stopImmediatePropagation(); go(); } }; addEventListener("keydown", k, true); return () => { clearTimeout(t); removeEventListener("keydown", k, true); }; }, []);
  const typed = (t, from) => <span aria-label={t}>{[...new Intl.Segmenter().segment(t)].map((x, i) => <i key={i} aria-hidden style={{ animationDelay: `${from + i * 45}ms` }}>{x.segment === " " ? "\u00a0" : x.segment}</i>)}</span>;
  const old = `${y - 1}`, start = 1700, next = start + text.length * 45;
  return (
    <section className={`newyear ${gone ? "gone" : ""}`} role="dialog" aria-label={`${y}`} onClick={go}>
      <h1 aria-hidden>{[...`${y}`].map((c, i) => <span key={i}>{old[i] === c ? <b>{c}</b> : <><b className="off">{old[i]}</b><b className="on">{c}</b></>}</span>)}</h1>
      <p>{typed(text, start)}</p><p className="under">{typed(under, next)}</p>
      <button className="btn main" style={{ animationDelay: `${next + 600}ms` }}>Let's go</button>
    </section>
  );
}
