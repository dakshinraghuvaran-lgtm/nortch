import { useEffect, useRef, useState } from "react";
import { Check, CloudUpload, FolderOpen, Music2, RotateCcw } from "lucide-react";
import { ACCEPT, addFiles, again, clearDone, uploads } from "../lib/upload.js";
import { cloud, editMe, forgot, leave, uid } from "../lib/cloud.js";
import { deck, pause } from "../lib/player.js";
import { download, forget, saved, stopDownloads, waiting } from "../lib/files.js";
import { many, size } from "../lib/words.js";
import { prefs, toast } from "../lib/store.js";
import { sure } from "./bits.jsx";

const ROOM = 10e9; // Cloudflare R2, free
const STEP = { wait: "Waiting", read: "Reading", shrink: "Making it smaller", send: "Sending", done: "In your cloud", have: "Already in your cloud", bad: "" };

export function Uploads() {
  const { items, busy } = uploads.use();
  const bytes = cloud.use((v) => v.songs).reduce((n, s) => n + (s.bytes || 0), 0);
  const quality = prefs.use((p) => p.quality);
  const pick = useRef(), folder = useRef();
  const done = items.filter((x) => x.step === "done" || x.step === "have").length, bad = items.filter((x) => x.step === "bad").length;
  const took = (e) => { addFiles([...e.target.files]); e.target.value = ""; };
  return (
    <div className="page">
      <h1>Add songs</h1>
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
          <option value="small">Smallest files</option><option value="good">Good quality (recommended)</option><option value="original">Original files, no change</option>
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
  const { me, members, songs } = cloud.use();
  const p = prefs.use(), kept = saved.use(), busy = waiting.use((w) => w.n);
  const [name, setName] = useState(me.name || "");
  const [auto, setAuto] = useState(null);
  const inApp = !!window.__TAURI_INTERNALS__;
  const call = (c, a) => import("@tauri-apps/api/core").then((t) => t.invoke(c, a));
  useEffect(() => { if (inApp) { call("autostart", {}).then(setAuto).catch(() => {}); call("set_tray", { on: p.tray }).catch(() => {}); } }, []);
  const files = Object.entries(kept).filter(([, v]) => v);
  const own = files.filter(([, v]) => v.keep), loose = files.filter(([, v]) => !v.keep);
  const sum = (l) => l.reduce((n, [, v]) => n + v.bytes, 0);
  return (
    <div className="page set">
      <h1>Settings</h1>
      <h2>You</h2>
      <Item name="Name" about="What your friends see."><input value={name} maxLength={40} aria-label="Name" onChange={(e) => setName(e.target.value)} onBlur={() => name.trim() && name.trim() !== me.name && (editMe({ name: name.trim() }), toast("Name saved."))} /></Item>
      <Item name="This device" about="What it's called in “Continue from…”."><input value={p.device} placeholder="Windows PC" maxLength={40} aria-label="Device name" onChange={(e) => prefs.set({ device: e.target.value })} /></Item>
      <Item name="Account" about={me.email}><div className="row"><button className="btn" onClick={() => forgot(me.email).then(() => toast("Check your email for the link."), () => toast("That didn't work. Try again later."))}>Change password</button><button className="btn" onClick={() => sure("Sign out?", "Downloaded songs stay on this PC.", "Sign out", () => { if (deck.get().on) pause(); leave(); })}>Sign out</button></div></Item>
      <Item name="In this cloud" about={members.map((m) => m.name + (m.id === uid() ? " (you)" : "")).join(", ")} />
      <h2>Playing</h2>
      <Item name="Blend songs into each other" about={p.fade ? `The next song starts ${p.fade} seconds early.` : "Off: one song after the other, without a gap."}><input type="range" min="0" max="10" value={p.fade} aria-label="Seconds" onChange={(e) => prefs.set({ fade: +e.target.value })} /></Item>
      <Item name="Lyrics letters" about="Automatic: Tamil in Tamil, other languages in English letters."><select value={p.letters} aria-label="Lyrics letters" onChange={(e) => prefs.set({ letters: e.target.value })}><option value="auto">Automatic</option><option value="latin">English letters</option><option value="native">As written</option><option value="both">Both</option></select></Item>
      {inApp && <><Item name="Keep playing when the window is closed" about="It stays next to the clock."><input type="checkbox" checked={p.tray} aria-label="Keep playing" onChange={(e) => { prefs.set({ tray: e.target.checked }); call("set_tray", { on: e.target.checked }); }} /></Item>
        {auto !== null && <Item name="Start with Windows"><input type="checkbox" checked={auto} aria-label="Start with Windows" onChange={(e) => { const on = e.target.checked; call("autostart", { on }).then(setAuto); }} /></Item>}</>}
      <h2>On this PC</h2>
      <Item name="Downloaded" about={`${many(own.length, "song")}, ${size(sum(own))}. ${busy ? `${busy} on the way.` : ""}`}><div className="row">{busy ? <button className="btn" onClick={stopDownloads}>Stop</button> : <button className="btn" onClick={() => { download(songs); toast("Downloading everything. You can keep listening."); }}>Download everything</button>}{own.length > 0 && <button className="btn" onClick={() => sure("Remove all downloads?", "The songs stay in your cloud.", "Remove", async () => { for (const [id] of own) await forget(id); })}>Remove all</button>}</div></Item>
      <Item name="Kept because you played them" about={`${many(loose.length, "song")}, ${size(sum(loose))}. The oldest make room by themselves.`}>{loose.length > 0 && <button className="btn" onClick={async () => { for (const [id] of loose) await forget(id); }}>Clear</button>}</Item>
      <p className="soft">Nortch Music {__VERSION__}. No ads, no tracking: only your cloud knows what you play.</p>
    </div>
  );
}
