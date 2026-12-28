/* What you listened to: any week, month or year, with a goal for the day and badges. */
import { useEffect, useMemo, useState } from "react";
import { AudioLines, Bird, CalendarCheck, Check, Compass, Flame, Hourglass, Moon, Play, Repeat, Target, Users } from "lucide-react";
import { cloud, playsEver } from "../lib/cloud.js";
import { playList } from "../lib/player.js";
import { badges, spanOf, streak } from "../lib/next.js";
import { dayName, daysOf } from "../lib/mix.js";
import { long, many } from "../lib/words.js";
import { prefs } from "../lib/store.js";
import { Cover, Empty, go } from "./bits.jsx";
import { Face } from "./Hello.jsx";

const least = (ms) => (ms > 0 && ms < 60000 ? "1 min" : long(ms));
const hour = (h) => `${h % 12 || 12} ${h < 12 ? "am" : "pm"}`;
const date = (d, o) => new Date(d).toLocaleDateString("en-IN", o);
const midnight = (t = Date.now()) => new Date(t).setHours(0, 0, 0, 0);
const TABS = { week: "Week", month: "Month", year: "Year", ever: "All time" };
/** From when, and the bars: [{ name, from, to }]. */
function parts(span, first) {
  const now = new Date(), t0 = midnight();
  const days = (n) => Array.from({ length: n }, (_, i) => { const d = new Date(t0); d.setDate(d.getDate() - (n - 1 - i)); const e = new Date(d); e.setDate(e.getDate() + 1); return { from: +d, to: +e, name: date(d, { weekday: "short", day: "numeric", month: "short" }), short: n > 7 ? (d.getDate() % 5 === 0 ? d.getDate() : "") : date(d, { weekday: "short" }) }; });
  const months = (n) => Array.from({ length: n }, (_, i) => { const d = new Date(now.getFullYear(), now.getMonth() - (n - 1 - i), 1); return { from: +d, to: +new Date(d.getFullYear(), d.getMonth() + 1, 1), name: date(d, { month: "long", year: "numeric" }), short: date(d, { month: "short" }) }; });
  if (span === "week") return days(7);
  if (span === "month") return days(30);
  if (span === "year") return months(12);
  const f = new Date(first || Date.now());
  return months(Math.min(36, Math.max(6, (now.getFullYear() - f.getFullYear()) * 12 + now.getMonth() - f.getMonth() + 1)));
}
const ICONS = { hour: Hourglass, ten: AudioLines, hundred: AudioLines, three: Flame, week: Flame, month: CalendarCheck, again: Repeat, wide: Compass, voices: Users, owl: Moon, bird: Bird };

export function Stats() {
  const { song, plays } = cloud.use();
  const [all, setAll] = useState(null), [span, setSpan] = useState(Stats.span || "week"), [tip, setTip] = useState(null), [at, setAt] = useState(null);
  const goal = prefs.use((p) => p.goal);
  Stats.span = span;
  useEffect(() => { let on = true; playsEver().then((p) => on && setAll(p), () => on && setAll(plays)); return () => { on = false; }; }, [plays.length]);
  const v = useMemo(() => {
    if (!all) return null;
    const bars = parts(span, all.at(-1)?.at), from = bars[0].from;
    const s = spanOf(all, song, span === "ever" ? 0 : from, Infinity), before = span === "ever" ? 0 : spanOf(all, song, from - (Date.now() - from), from).ms;
    for (const b of bars) b.ms = 0;
    for (const p of all) { const b = bars.find((x) => p.at >= x.from && p.at < x.to); if (b) b.ms += p.ms; }
    return { ...s, bars, before };
  }, [all, song, span]);
  const days = useMemo(() => daysOf(all || []), [all]);
  if (!v) return <div className="page"><h1>Your stats</h1><p className="lnote">Adding it up…</p></div>;
  if (!all.length) return <div className="page"><h1>Your stats</h1><Empty title="Nothing here yet"><Face name="nolyrics" className="bigface" /><br />Play some music and come back.</Empty></div>;
  const today = days[dayName(Date.now())] || 0, row = streak(days), done = Math.min(1, today / (goal * 60000)), most = Math.max(1, ...v.bars.map((b) => b.ms)), top = Math.max(1, ...v.hours);
  const mine = badges(all, song), won = mine.filter((b) => b.have >= b.goal);
  const change = v.before > 6e5 ? Math.round((v.ms / v.before - 1) * 100) : null;
  const pick = v.songs.filter((x) => song[x.id]);
  return (
    <div className="page statpage">
      <h1>Your stats</h1>
      <div className="tabs wide">{Object.entries(TABS).map(([k, n]) => <button key={k} className={span === k ? "on" : ""} onClick={() => { setSpan(k); setTip(null); }}>{n}</button>)}</div>
      <div className="heads">
        <div className="panel hero"><small>{{ week: "Last 7 days", month: "Last 30 days", year: "Last 12 months", ever: "Since you started" }[span]}</small><strong>{least(v.ms)}</strong><p>{many(v.plays, "song")} played, {many(v.artists.length, "singer")}{change ? `. ${Math.abs(change)}% ${change > 0 ? "more" : "less"} than the time before` : ""}</p></div>
        <div className="panel goal"><svg viewBox="0 0 80 80" role="img" aria-label={`${least(today)} of ${goal} minutes today`}><circle cx="40" cy="40" r="34" />{done > 0 && <circle className="part" cx="40" cy="40" r="34" pathLength="100" strokeDasharray={`${done * 100} 100`} transform="rotate(-90 40 40)" />}</svg><span>{done >= 1 ? <Check /> : <Target />}</span>
          <div><small>Today</small><strong>{least(today)}</strong><label>of <select aria-label="Goal for the day" value={goal} onChange={(e) => prefs.set({ goal: +e.target.value })}>{[15, 30, 45, 60, 90, 120, 180].map((n) => <option key={n} value={n}>{n} min</option>)}</select></label></div></div>
        <div className="panel"><small>In a row</small><strong>{many(row.now, "day")}</strong><p>{row.now ? row.now === row.best && row.best > 2 ? "Your best ever. Keep going." : `Your best: ${many(row.best, "day")}` : "Play something today to start one."}</p></div>
      </div>
      <section className="panel chart">
        <header><h2>{["week", "month"].includes(span) ? "Day by day" : "Month by month"}</h2><span aria-live="polite">{tip !== null ? <><b>{least(v.bars[tip].ms)}</b> {v.bars[tip].name}</> : `Most: ${least(most === 1 ? 0 : most)}`}</span></header>
        <div className={`days ${v.bars.length > 14 ? "many" : ""}`} onPointerLeave={() => setTip(null)}>{v.bars.map((b, i) => <div key={b.from} tabIndex={0} aria-label={`${b.name}: ${least(b.ms)}`} className={tip === i ? "on" : ""} onPointerEnter={() => setTip(i)} onFocus={() => setTip(i)} onBlur={() => setTip(null)}><i className={i === v.bars.length - 1 ? "now" : ""} style={{ "--v": b.ms / most }} /><span>{b.short}</span></div>)}</div>
      </section>
      <div className="two">
        <section className="panel"><header><h2>Top songs</h2>{pick.length > 1 && <button className="btn" onClick={() => playList(pick.slice(0, 50).map((x) => x.id), null, { label: "Your top songs", view: { at: "stats" } })}><Play fill="currentColor" />Play</button>}</header><ol className="tops">{pick.slice(0, 8).map((x, n) => <li key={x.id}><i>{n + 1}</i><button onClick={() => playList(pick.slice(0, 50).map((y) => y.id), x.id, { label: "Your top songs", view: { at: "stats" } })}><Cover path={song[x.id].cover} size={44} /><span className="who"><b>{song[x.id].title}</b><small>{song[x.id].artist}</small></span></button><small>{many(x.plays, "play")}</small></li>)}</ol></section>
        <section className="panel"><header><h2>Top singers</h2></header><ol className="tops">{v.artists.slice(0, 8).map((x, n) => <li key={x.id}><i>{n + 1}</i><button onClick={() => go({ at: "artist", id: x.id })}><Cover path={song[x.song]?.cover} size={44} round /><span className="who"><b>{x.id}</b></span></button><small>{least(x.ms)}</small></li>)}</ol></section>
      </div>
      <section className="panel chart">
        <header><h2>When you listen</h2><span aria-live="polite">{at !== null ? <><b>{least(v.hours[at])}</b> from {hour(at)} to {hour((at + 1) % 24)}</> : v.ms ? `Mostly around ${hour(v.hours.indexOf(top))}` : ""}</span></header>
        <div className="days hours many" onPointerLeave={() => setAt(null)}>{v.hours.map((ms, h) => <div key={h} tabIndex={0} aria-label={`${hour(h)}: ${least(ms)}`} onPointerEnter={() => setAt(h)} onFocus={() => setAt(h)} onBlur={() => setAt(null)}><i className={ms === top ? "now" : ""} style={{ "--v": ms / top }} /><span>{h % 6 === 0 ? hour(h) : ""}</span></div>)}</div>
      </section>
      <Year days={days} />
      <section className="panel"><header><h2>Badges</h2><span>{won.length} of {mine.length}</span></header>
        <div className="badges">{mine.map((b) => { const I = ICONS[b.id], has = b.have >= b.goal; return <div key={b.id} className={has ? "has" : ""}><span><I /></span><b>{b.name}</b><small>{has ? b.about : `${b.about}: ${Math.floor(b.have * 10) / 10} so far`}</small><span className="meter"><i style={{ width: `${(b.have / b.goal) * 100}%` }} /></span></div>; })}</div></section>
    </div>
  );
}

/** Every day of the last year as a small square: the more music, the stronger. */
function Year({ days }) {
  const [tip, setTip] = useState(null);
  const weeks = useMemo(() => {
    const end = new Date(midnight()), d = new Date(end);
    d.setDate(d.getDate() - 52 * 7 - ((d.getDay() + 6) % 7));
    const out = [];
    while (d <= end) { if ((d.getDay() + 6) % 7 === 0) out.push([]); out.at(-1).push({ at: +d, ms: days[dayName(+d)] || 0 }); d.setDate(d.getDate() + 1); }
    return out;
  }, [days]);
  const level = (ms) => (!ms ? 0 : ms < 15 * 6e4 ? 1 : ms < 45 * 6e4 ? 2 : ms < 90 * 6e4 ? 3 : 4);
  const some = weeks.flat().filter((d) => d.ms);
  return (
    <section className="panel chart"><header><h2>Your year in days</h2><span aria-live="polite">{tip ? <><b>{tip.ms ? least(tip.ms) : "No music"}</b> {date(tip.at, { weekday: "short", day: "numeric", month: "short" })}</> : `Music on ${many(some.length, "day")}`}</span></header>
      <div className="heat" role="img" aria-label={`Music on ${many(some.length, "day")} in the last year`} onPointerLeave={() => setTip(null)}>
        {weeks.map((w, n) => { const f = new Date(w[0].at), named = f.getDate() <= 7; return <div key={n}><small>{named ? date(f, { month: "short" }) : ""}</small>{w.map((d) => <i key={d.at} data-l={level(d.ms)} className={tip?.at === d.at ? "on" : ""} onPointerEnter={() => setTip(d)} />)}</div>; })}
      </div>
      <p className="key">Less {[0, 1, 2, 3, 4].map((l) => <i key={l} data-l={l} />)} More</p>
    </section>
  );
}
