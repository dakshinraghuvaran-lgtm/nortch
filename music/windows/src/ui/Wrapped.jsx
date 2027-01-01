import { useEffect, useMemo, useState } from "react";
import { ChevronLeft, ChevronRight, Download } from "lucide-react";
import { cloud, friendYears, playsOf, shareYear } from "../lib/cloud.js";
import { compare, mood, yearOf } from "../lib/wrapped.js";
import { coverUrl } from "../lib/files.js";
import { playList } from "../lib/player.js";
import { many } from "../lib/words.js";
import { Cover, Empty, go, Mark } from "./bits.jsx";
import { Face } from "./Hello.jsx";
const MONTHS = ["January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December"];

const min = (ms) => Math.round(ms / 60000).toLocaleString("en-IN");
const day = (t) => new Date(t).toLocaleDateString("en-IN", { day: "numeric", month: "long", timeZone: "UTC" });
const hour = (h) => `${h % 12 || 12} ${h < 12 ? "am" : "pm"}`;

export function Wrapped({ id }) {
  const year = id || new Date().getFullYear();
  const song = cloud.use((v) => v.song), me = cloud.use((v) => v.me), gift = cloud.use((v) => v.gift), gifts = cloud.use((v) => v.gifts);
  const [plays, setPlays] = useState(null), [friends, setFriends] = useState([]);
  const [i, setI] = useState(0);
  useEffect(() => { let on = true; setPlays(null); setI(0); playsOf(year).then((p) => on && setPlays(p), () => on && setPlays([])); friendYears(year).then((f) => on && setFriends(f)).catch(() => {}); return () => { on = false; }; }, [year]);
  const y = useMemo(() => plays && yearOf(plays, (x) => song[x], year), [plays, song, year]);
  useEffect(() => { if (y?.ms) shareYear(year, y.share); }, [y?.ms]);
  const cards = useMemo(() => (y?.plays ? build(y, song, me, friends, year, gift, gifts) : []), [y, song, friends, gift]);
  useEffect(() => {
    const k = (e) => { if (document.querySelector(".veil, .full")) return; if (e.key === "ArrowRight" || e.key === "ArrowLeft") { e.preventDefault(); e.stopImmediatePropagation(); setI((v) => Math.max(0, Math.min(cards.length - 1, v + (e.key === "ArrowRight" ? 1 : -1)))); } };
    addEventListener("keydown", k, true);
    return () => removeEventListener("keydown", k, true);
  }, [cards.length]);
  if (!y) return <div className="page"><p className="lnote">Adding up your year…</p></div>;
  const over = Date.now() >= +new Date(year + 1, 0, 1);
  // (The year before, when there was music in it.)
  const before = plays.some((p) => p.at < +new Date(year, 0, 1)) && <button className="btn" onClick={() => go({ at: "wrapped", id: year - 1 })}>{year - 1}</button>;
  if (!cards.length) return <Empty title={`Your ${year} starts now`}>Play some music and this fills up: your top songs, your singers, the hours you listen.<br /><button className="btn" onClick={() => go({ at: "library" })}>Open the library</button> {before}</Empty>;
  const c = cards[Math.min(i, cards.length - 1)];
  return (
    <div className="wrapped" style={{ "--w": c.color }}>
      <div className="steps">{cards.map((x, n) => <button key={x.id} aria-label={`Card ${n + 1}`} className={n <= i ? "on" : ""} onClick={() => setI(n)} />)}</div>
      <article key={c.id} className={"wcard " + c.id}>{c.body}</article>
      <div className="wnav">
        <button className="btn" disabled={!i} onClick={() => setI(i - 1)}><ChevronLeft />Back</button>
        <small className="soft">{over ? year : `${year} so far`} {!over && before}</small>
        {i < cards.length - 1 ? <button className="btn main" onClick={() => setI(i + 1)}>Next<ChevronRight /></button> : <button className="btn main" onClick={() => picture(y, song, me, year)}><Download />Save as picture</button>}
      </div>
    </div>
  );
}

function build(y, song, me, friends, year, gift, gifts) {
  const s = (id) => song[id] || {};
  const top = y.topSongs[0], artist = y.topArtists[0];
  const peak = y.hours.indexOf(Math.max(...y.hours)), most = Math.max(...y.hours);
  const out = [];
  const add = (id, color, body) => out.push({ id, color, body });
  add("w-min", "#ff7a59", <><Face name="cool" className="bigface" /><p>{me.name}, in {year} you listened for</p><strong className="huge">{min(y.ms)}</strong><p>minutes. {y.ms > 864e5 ? `That's ${(y.ms / 864e5).toFixed(1)} whole days of music.` : `On ${many(y.days, "day")}, to ${many(y.songs, "different song")}.`}</p></>);
  if (y.first && song[y.first.song]) add("w-first", "#7db4ff", <><p>It started on {day(y.first.at + 19800000)} with</p><Cover s={s(y.first.song)} className="art" /><h1>{s(y.first.song).title}</h1><p>{s(y.first.song).artist}</p></>);
  if (artist) add("w-artist", "#ffc15e", <><p>The voice of your year</p><Cover s={s(artist.song)} round className="art" /><h1>{artist.key}</h1><p>{min(artist.ms)} minutes, {many(artist.songs, "song")}</p><ol className="also">{y.topArtists.slice(1, 5).map((a, n) => <li key={a.key}><i>{n + 2}</i>{a.key}<small>{min(a.ms)} min</small></li>)}</ol></>);
  if (top) add("w-song", s(top.key).color || "#e76f9a", <><p>The song you couldn't stop playing</p><Cover s={s(top.key)} className="art" /><h1>{s(top.key).title}</h1><p>{s(top.key).artist}, played {many(top.plays, "time")}</p></>);
  if (y.topSongs.length > 2) add("w-songs", "#7fd6a4", <><h1>Your top songs</h1><ol className="tops">{y.topSongs.slice(0, 5).map((x, n) => <li key={x.key}><i>{n + 1}</i><Cover s={s(x.key)} size={56} /><span className="who"><b>{s(x.key).title}</b><small>{s(x.key).artist}</small></span><small>{many(x.plays, "play")}</small></li>)}</ol><button className="btn" onClick={() => playList(y.topSongs.map((x) => x.key), null, { label: `Top songs of ${year}`, view: { at: "wrapped", id: year } })}>Play them</button></>);
  if (y.genres.length > 1) add("w-genres", "#4fb3d9", <><p>You went everywhere</p><h1>Your top {y.genres.length === 5 ? "five" : ""} genres</h1><div className="genres">{y.genres.map(([g, ms], n) => <div key={g} style={{ animationDelay: `${0.3 + n * 0.12}s` }}><i style={{ width: `${Math.max(12, (ms / y.genres[0][1]) * 100)}%` }} /><b>{g}</b><small>{min(ms)} min</small></div>)}</div></>);
  if (y.age) add("w-age", "#e8b04a", <><p>Your listening age is</p><strong className="huge">{y.age}</strong><p>{y.age < 25 ? "You live in the newest songs." : y.age < 40 ? "Your songs are from when people your listening age were 20." : "An old soul with good taste."} Half of what you played is from {year - y.age + 20} or before.</p></>);
  if (y.chapters.filter(Boolean).length > 1) add("w-book", "#c98b6b", <><p>Your year, as a book</p><h1>The chapters</h1><ol className="book">{y.chapters.map((id, m) => id && <li key={m}><small>{MONTHS[m]}</small><Cover s={s(id)} size={38} /><b>{s(id).title}</b></li>)}</ol></>);
  add("w-hours", "#a78bfa", <><p>You're a</p><h1>{mood(y.hours)}</h1><div className="clockbars" role="img" aria-label={`Most at ${hour(peak)}`}>{y.hours.map((v, h) => <i key={h} className={h === peak ? "peak" : ""} style={{ height: `${Math.max(3, (v / most) * 100)}%` }} title={`${hour(h)}: ${min(v)} min`} />)}</div><div className="clocklab"><span>12 am</span><span>6 am</span><span>12 pm</span><span>6 pm</span><span>11 pm</span></div><p>Mostly around {hour(peak)}.{y.streak.days > 2 ? ` And ${y.streak.days} days in a row without missing one.` : ""}</p></>);
  if (y.bigDay && y.days > 2) add("w-day", "#ff9d6c", <><p>Your biggest day was</p><h1>{day(y.bigDay.day)}</h1><p>{min(y.bigDay.ms)} minutes of music{y.topAlbum ? <>, and the album of your year is <b>{y.topAlbum.key}</b></> : ""}.</p></>);
  for (const f of friends) {
    const c = compare(y.share, f), dear = gift?.from === f.member.id || gifts[f.member.id];
    if (dear) { add("w-ours", "#ff7fa8", <><Face name="love" className="bigface" /><p>Our {year}</p><h1>You and {gifts[f.member.id]?.nick || f.member.name}</h1>{song[c.song] && <><Cover s={s(c.song)} className="art" /><p>The song you both kept playing: <b>{s(c.song).title}</b></p></>}<p>{min(y.ms + f.ms)} minutes of music between the two of you, {c.match}% the same taste.</p></>); continue; }
    add("w-friend" + f.member.id, "#5fd0d6", <><p>You and {f.member.name}</p><strong className="huge">{c.match}%</strong><p>the same taste.</p>{song[c.song] && <><Cover s={s(c.song)} className="art small" /><p>You both played <b>{s(c.song).title}</b>.</p></>}<p className="soft">{f.member.name}: {min(f.ms)} minutes. You: {min(y.ms)}.</p></>);
  }
  add("w-all", "#ff7a59", <div className="sum"><header><Mark size={24} /><b>{year}</b></header><div className="cols"><div><small>Top singers</small>{y.topArtists.slice(0, 5).map((a, n) => <p key={a.key}><i>{n + 1}</i>{a.key}</p>)}</div><div><small>Top songs</small>{y.topSongs.slice(0, 5).map((x, n) => <p key={x.key}><i>{n + 1}</i>{s(x.key).title}</p>)}</div></div><div className="cols"><div><small>Minutes</small><h1>{min(y.ms)}</h1></div><div><small>You are a</small><h1>{mood(y.hours)}</h1></div></div></div>);
  return out;
}

/** The last card as a picture to share. */
async function picture(y, song, me, year) {
  await document.fonts.ready;
  const W = 1080, H = 1920, cv = document.createElement("canvas");
  cv.width = W; cv.height = H;
  const g = cv.getContext("2d");
  const head = "'Bricolage Grotesque Variable', sans-serif", body = "'Figtree Variable', 'Nirmala UI', sans-serif";
  g.fillStyle = "#0e0d12"; g.fillRect(0, 0, W, H);
  const glow = g.createRadialGradient(W * 0.2, 0, 0, W * 0.2, 0, 1300);
  glow.addColorStop(0, "#ff7a59aa"); glow.addColorStop(1, "#ff7a5900");
  g.fillStyle = glow; g.fillRect(0, 0, W, H);
  const say = (t, x, yy, font, color = "#f3f0ea", w = W - x - 80) => { g.font = font; g.fillStyle = color; let s = t; while (g.measureText(s).width > w && s.length > 2) s = s.slice(0, -2).trimEnd() + "…"; g.fillText(s, x, yy); };
  say(`${me.name}'s ${year}`, 80, 170, `700 72px ${head}`);
  const url = await coverUrl(song[y.topSongs[0]?.key]?.cover).catch(() => null);
  if (url) { const im = new Image(); im.src = url; await im.decode().catch(() => {}); g.save(); g.beginPath(); g.roundRect(80, 240, 560, 560, 40); g.clip(); g.drawImage(im, 80, 240, 560, 560); g.restore(); }
  say("Minutes", 690, 330, `500 36px ${body}`, "#b9b3c0"); say(min(y.ms), 690, 420, `700 88px ${head}`);
  say("You are a", 690, 560, `500 36px ${body}`, "#b9b3c0"); say(mood(y.hours), 690, 625, `700 46px ${head}`);
  say("Top singers", 80, 920, `500 36px ${body}`, "#b9b3c0");
  y.topArtists.slice(0, 5).forEach((a, n) => { say(String(n + 1), 80, 1000 + n * 74, `700 44px ${head}`, "#ff7a59"); say(a.key, 140, 1000 + n * 74, `600 44px ${body}`); });
  say("Top songs", 80, 1420, `500 36px ${body}`, "#b9b3c0");
  y.topSongs.slice(0, 5).forEach((x, n) => { say(String(n + 1), 80, 1500 + n * 74, `700 44px ${head}`, "#ff7a59"); say(song[x.key]?.title || "", 140, 1500 + n * 74, `600 44px ${body}`); });
  const blob = await new Promise((ok) => cv.toBlob(ok, "image/png"));
  const a = document.createElement("a");
  a.href = URL.createObjectURL(blob);
  a.download = `Toggle ${year}.png`;
  a.click();
}
