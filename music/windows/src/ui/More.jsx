import { useEffect, useRef, useState } from "react";
import { LookChips } from "./Gift.jsx";
import { lookOf, LOOKS } from "../lib/looks.js";
import { Check, CloudUpload, FolderOpen, Music2, RotateCcw } from "lucide-react";
import { ACCEPT, addFiles, again, clearDone, uploads } from "../lib/upload.js";
import { cleanUser, cloud, mayAdd, useBoth, useMayAdd, editMe, forgot, leave, quiet, setUser, showTime, uid } from "../lib/cloud.js";
import { deck, pause } from "../lib/player.js";
import { download, forget, saved, stopDownloads, waiting } from "../lib/files.js";
import { many, size } from "../lib/words.js";
import { prefs, toast } from "../lib/store.js";
import { go, Mark, sure } from "./bits.jsx";
import { openSound } from "./Sound.jsx";
import { COLORS, PINKS } from "./Gift.jsx";
import { Asked, askLink, AskPage } from "./Link.jsx";
import { LookPicker } from "./art.jsx";
import { useSong } from "./Island.jsx";
import { useDear } from "./Wish.jsx";

const ROOM = 10e9; // Cloudflare R2, free
const STEP = { wait: "Waiting", read: "Reading", shrink: "Making it smaller", send: "Sending", done: "In your cloud", have: "Already in your cloud", bad: "" };

export const Uploads = () => (useMayAdd() ? <Adding /> : <AskPage />);
function Adding() {
  const { items, busy } = uploads.use();
  const bytes = cloud.use((v) => v.songs).reduce((n, s) => n + (s.bytes || 0), 0);
  const quality = prefs.use((p) => p.quality), keeper = cloud.use((v) => v.keeper);
  const pick = useRef(), folder = useRef();
  const done = items.filter((x) => x.step === "done" || x.step === "have").length, bad = items.filter((x) => x.step === "bad").length;
  const took = (e) => { addFiles([...e.target.files]); e.target.value = ""; };
  return (
    <div className="page">
      <h1>{keeper ? "Your studio" : "Add songs"}</h1>{keeper && <p className="soft">Only you add songs here. Everyone in the app hears them.</p>}
      <Asked />
      <div className="well">
        <CloudUpload />
        <b>Drop songs or folders here</b>
        <span>MP3, M4A, FLAC, OGG and WAV. Names and covers are read from the files.</span>
        <div className="row"><button className="btn main" onClick={() => pick.current.click()}><Music2 />Choose songs</button><button className="btn" onClick={() => folder.current.click()}><FolderOpen />Choose a folder</button></div>
        <input ref={pick} id="pick" type="file" multiple accept={ACCEPT} hidden onChange={took} /><input ref={folder} type="file" webkitdirectory="" hidden onChange={took} />
      </div>
      <div className="split">
        <div><div className="meter"><i style={{ width: `${Math.min(100, (bytes / ROOM) * 100)}%` }} /></div><small className="soft">{size(bytes)} of {size(ROOM)} used</small></div>
        <select aria-label="Size" value={quality} onChange={(e) => prefs.set({ quality: e.target.value })}>
          <option value="original">Original files, best quality</option><option value="good">Smaller files, good quality</option><option value="small">Smallest files</option>
        </select>
      </div>
      {items.length > 0 && <>
        <div className="bar"><h2>{busy ? `${done} of ${items.length} done` : many(done, "song") + " done"}</h2><span className="grow" />{bad > 0 && !busy && <button className="btn" onClick={again}><RotateCcw />Try {bad} again</button>}{!busy && <button className="btn" onClick={clearDone}>Clear the list</button>}</div>
        <div className="ups">{items.map((x) => <div key={x.id} className={x.step}><span className="who"><b>{x.name}</b><small>{x.why || x.song?.artist || ""}</small></span><small>{x.step === "done" ? <Check /> : null}{STEP[x.step]}{["shrink", "send"].includes(x.step) ? ` ${Math.round(x.part * 100)}%` : ""}</small></div>)}</div>
      </>}
    </div>
  );
}

const Item = ({ name, about, children }) => <div className="item"><span><b>{name}</b>{about && <small>{about}</small>}</span>{children}</div>;

export function Settings() {
  const { me, members, songs, gift } = cloud.use(), two = useBoth(), dear = useDear();
  const p = prefs.use(), kept = saved.use(), busy = waiting.use((w) => w.n);
  const playing = useSong(), [name, setName] = useState(me.name || "");
  const [user, setMine] = useState(me.user || "");
  const [auto, setAuto] = useState(null);
  useEffect(() => setMine(me.user || ""), [me.user]);
  const takeUser = async () => { const u = cleanUser(user); if (u === me.user) return setMine(u); if (u.length < 3) { setMine(me.user || ""); return toast("Use at least 3 letters or numbers."); } try { toast((await setUser(u)) ? `You are @${u} now.` : `@${u} is taken.`); } catch { toast("That needs internet. Try again later."); } setMine(cloud.get().me.user || ""); };
  const inApp = !!window.__TAURI_INTERNALS__;
  const call = (c, a) => import("@tauri-apps/api/core").then((t) => t.invoke(c, a));
  useEffect(() => { if (inApp) call("autostart", {}).then(setAuto).catch(() => {}); }, []);
  const files = Object.entries(kept).filter(([, v]) => v);
  const own = files.filter(([, v]) => v.keep), loose = files.filter(([, v]) => !v.keep);
  const sum = (l) => l.reduce((n, [, v]) => n + v.bytes, 0);
  return (
    <div className="page set">
      <h1>Settings</h1>
      <h2>You</h2>
      <Item name="Name" about="What your friends see."><input value={name} maxLength={40} aria-label="Name" onChange={(e) => setName(e.target.value)} onBlur={() => name.trim() && name.trim() !== me.name && (editMe({ name: name.trim() }), toast("Name saved."))} /></Item>
      <Item name="Your @name" about="Only yours. Small letters, numbers, dots and _."><input value={user && "@" + user} maxLength={21} aria-label="Your @name" onChange={(e) => setMine(cleanUser(e.target.value))} onBlur={takeUser} onKeyDown={(e) => e.key === "Enter" && e.target.blur()} /></Item>
      <Item name="This device" about="What it's called in “Continue from…”."><input value={p.device} placeholder="Windows PC" maxLength={40} aria-label="Device name" onChange={(e) => prefs.set({ device: e.target.value })} /></Item>
      <Item name="Account" about={me.email}><div className="row"><button className="btn" onClick={() => forgot(me.email).then(() => toast("Check your email for the link."), () => toast("That didn't work. Try again later."))}>Change password</button><button className="btn" onClick={() => sure("Sign out?", "Downloaded songs stay on this PC.", "Sign out", () => { if (deck.get().on) pause(); leave(); })}>Sign out</button></div></Item>
      <Item name="In this cloud" about={members.map((m) => m.name + (m.id === uid() ? " (you)" : "")).join(", ")} />
      {mayAdd() && <Item name="Something special" about="A pink app, greetings, letters, special days and a hidden playlist for one person."><button className="btn" onClick={() => go({ at: "gift" })}>Make it</button></Item>}
      <h2>What friends see</h2>
      <Item name="Show what I'm playing" about="Friends can listen together with you."><input type="checkbox" checked={!me.quiet} aria-label="Show what I'm playing" onChange={(e) => quiet(!e.target.checked)} /></Item>
      <Item name="Show my listening time" about="Your time a day, for the last 30 days."><input type="checkbox" checked={!!me.time} aria-label="Show my listening time" onChange={(e) => showTime(e.target.checked)} /></Item>
      <h2>Playing</h2>
      <Item name="Blend songs into each other" about={p.fade ? `The next song starts ${p.fade} seconds early.` : "Off: one song after the other, without a gap."}><input type="range" min="0" max="10" value={p.fade} aria-label="Seconds" onChange={(e) => prefs.set({ fade: +e.target.value })} /></Item>
      <Item name="Keep the music going" about="When a list is over, songs like it go on."><input type="checkbox" checked={p.endless} aria-label="Keep the music going" onChange={(e) => prefs.set({ endless: e.target.checked })} /></Item>
      <Item name="Sound" about="Slowed + reverb, 8D, sing along, speed and the equalizer."><button className="btn" onClick={openSound}>Open</button></Item>
      <Item name="Same loudness for every song" about="Loud songs are turned down a little."><input type="checkbox" checked={p.level} aria-label="Same loudness" onChange={(e) => prefs.set({ level: e.target.checked })} /></Item>
      <Item name="Lyrics letters" about="Automatic: Tamil in Tamil, other languages in English letters."><select value={p.letters} aria-label="Lyrics letters" onChange={(e) => prefs.set({ letters: e.target.value })}><option value="auto">Automatic</option><option value="latin">English letters</option><option value="native">As written</option><option value="both">Both</option></select></Item>
      <h2>How it looks</h2>
      <Item name="The app's look" about={gift?.look && !p.theme ? "Yours was picked for you." : "Dark, or bright with white."}><LookChips pink={two} on={(two || p.theme !== "pink") && p.theme || lookOf(gift?.look)} set={(theme) => prefs.set({ theme, accent: "" })} /></Item>
      <Item name="Color" about={gift?.color && !p.accent ? "Yours was picked for you." : "The buttons, bars and hearts."}><div className="row swatches">{[["", "The app's own"], ["song", "From the cover"], ...COLORS.slice(1).filter((c) => two || !PINKS.includes(c)).map((c) => [c, c])].map(([c, n]) => <button key={c} aria-label={n} title={n.startsWith("#") ? undefined : n} aria-pressed={p.accent === c} className={`${p.accent === c ? "on" : ""} ${c === "song" ? "fromsong" : ""}`} style={c === "song" ? undefined : { background: c || gift?.color || LOOKS.find((l) => l[0] === lookOf(p.theme || gift?.look))[3] }} onClick={() => prefs.set({ accent: c })} />)}</div></Item>
      <Item name="The app's icon" about={inApp ? "In the app, on the taskbar and next to the clock." : "In the app."}><div className="iconpick">{[["pink", "Pink"], ["blue", "Blue"]].map(([c, n]) => <button key={c} className={(p.icon || "pink") === c ? "on" : ""} aria-label={n} title={n} aria-pressed={(p.icon || "pink") === c} onClick={() => prefs.set({ icon: c })}><Mark size={46} color={c} /></button>)}</div></Item>
      <Item name="Player look" about="How the cover shows in the big player." />
      <LookPicker s={playing || songs.find((s) => s.cover)} />
      <Item name="The figure that dances" about="It dances to your songs on the first page, and sings the words."><input type="checkbox" checked={p.dancer} aria-label="The figure that dances" onChange={(e) => prefs.set({ dancer: e.target.checked })} /></Item>
      {two && <Item name="Two figures" about={`You and ${dear?.who || "the other one"} dance together. Off: only one dances.`}><input type="checkbox" checked={p.duo ?? !gift} aria-label="Two figures" onChange={(e) => prefs.set({ duo: e.target.checked })} /></Item>}
      <Item name="Moving colors" about="The cover's colors drift behind the song."><input type="checkbox" checked={p.drift} aria-label="Moving colors" onChange={(e) => prefs.set({ drift: e.target.checked })} /></Item>
      <Item name="Pure black" about="No color in the background."><input type="checkbox" checked={p.black} aria-label="Pure black" onChange={(e) => prefs.set({ black: e.target.checked })} /></Item>
      <Item name="Liquid glass" about="Turn it off if this PC feels slow."><input type="checkbox" checked={p.glass} aria-label="Liquid glass" onChange={(e) => prefs.set({ glass: e.target.checked })} /></Item>
      {inApp && <><Item name="Keep playing when the window is closed" about="It stays next to the clock."><input type="checkbox" checked={p.tray} aria-label="Keep playing" onChange={(e) => { prefs.set({ tray: e.target.checked }); call("set_tray", { on: e.target.checked }); }} /></Item>
        {auto !== null && <Item name="Start with Windows"><input type="checkbox" checked={auto} aria-label="Start with Windows" onChange={(e) => { const on = e.target.checked; call("autostart", { on }).then(setAuto); }} /></Item>}</>}
      <h2>On this PC</h2>
      <Item name="Downloaded" about={`${many(own.length, "song")}, ${size(sum(own))}. ${busy ? `${busy} on the way.` : ""}`}><div className="row">{busy ? <button className="btn" onClick={stopDownloads}>Stop</button> : <button className="btn" onClick={() => { download(songs); toast("Downloading everything. You can keep listening."); }}>Download everything</button>}{own.length > 0 && <button className="btn" onClick={() => sure("Remove all downloads?", "The songs stay in your cloud.", "Remove", async () => { for (const [id] of own) await forget(id); })}>Remove all</button>}</div></Item>
      <Item name="Tidy up" about="Songs that are there twice, or miss a cover or a singer."><button className="btn" onClick={() => go({ at: "tidy" })}>Look</button></Item>
      <Item name="Playlists from Spotify or YouTube Music" about="Paste a link, and the playlist is here with the same name."><div className="row"><button className="btn" onClick={() => askLink()}>Paste a link</button><button className="btn" onClick={() => go({ at: "bring" })}>From a file</button></div></Item>
      <Item name="Kept because you played them" about={`${many(loose.length, "song")}, ${size(sum(loose))}. The oldest make room by themselves.`}>{loose.length > 0 && <button className="btn" onClick={async () => { for (const [id] of loose) await forget(id); }}>Clear</button>}</Item>
      <p className="soft">three4 {__VERSION__}. No ads, no tracking: only your cloud knows what you play.</p>
    </div>
  );
}
