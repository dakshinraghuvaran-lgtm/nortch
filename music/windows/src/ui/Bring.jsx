import { useMemo, useRef, useState } from "react";
import { Check, ChevronDown, Copy, FileUp, Link2 } from "lucide-react";
import { bring, cloud } from "../lib/cloud.js";
import { finder, readFile, readLists } from "../lib/bring.js";
import { many } from "../lib/words.js";
import { toast } from "../lib/store.js";
import { ask, go, shut } from "./bits.jsx";
import { askLink } from "./Link.jsx";

/** Playlists from Spotify: their song names, matched with the songs in our cloud. */
export function Bring() {
  const songs = cloud.use((v) => v.songs);
  const [lists, setLists] = useState([]), [made, setMade] = useState({});
  const pick = useRef();
  const find = useMemo(() => finder(songs), [songs]);
  const read = async (files) => {
    const got = [];
    for (const f of files) try { got.push(...(await readFile(f))); } catch (e) { console.warn(e); }
    if (got.length) { setLists(got); setMade({}); } else toast("No playlists in that file. Choose the ZIP from Spotify, a CSV list or an M3U file.");
  };
  const shown = lists.map((l) => { const seen = new Set(), here = [], want = []; for (const t of l.tracks) { const s = find(t); if (s) { if (!seen.has(s.id)) { seen.add(s.id); here.push(s); } } else want.push(t); } return { ...l, here, want }; });
  const make = (l, i) => { const id = bring(l.name, l, l.here.map((s) => s.id), l.want); setMade((m) => ({ ...m, [i]: id })); };
  return (
    <div className="page bring">
      <h1>Bring your playlists</h1>
      <div className="well linkwell"><Link2 /><b>Paste a link from Spotify or YouTube Music</b><span>In Spotify, YouTube Music or Echo: open the playlist, press Share, then Copy link. The playlist has to be public.</span><div className="row"><button className="btn main" onClick={() => askLink("", (l) => { setLists(l); setMade({}); })}>Paste the link</button></div></div>
      <div className="well" onDragOver={(e) => e.preventDefault()} onDrop={(e) => { e.preventDefault(); e.stopPropagation(); read([...e.dataTransfer.files]); }}>
        <FileUp /><b>Or all of them at once, from a file</b><span>The ZIP, a Playlist1.json, a CSV list, or a playlist file of another player (M3U). Only the names of songs are in it; the music comes from your cloud.</span>
        <div className="row"><button className="btn" onClick={() => pick.current.click()}>Choose the file</button><button className="btn" onClick={() => ask(<PasteList done={(l) => { setLists(l); setMade({}); }} />)}>Paste a list of songs</button></div>
        <input ref={pick} id="lists" type="file" multiple hidden accept=".zip,.json,.csv,.txt,.m3u,.m3u8" onChange={(e) => { read([...e.target.files]); e.target.value = ""; }} />
      </div>
      {!lists.length && <details className="how"><summary>How do I get that file?<ChevronDown /></summary><ol><li>Open spotify.com/account/privacy in a browser and sign in.</li><li>Under "Download your data", choose <b>Account data</b> and press the button.</li><li>Spotify emails you a link in a few days. Download the ZIP and choose it here.</li></ol></details>}
      {shown.length > 0 && <>
        <div className="bar"><h2>{many(shown.length, "playlist")}</h2><span className="grow" />{shown.length > 1 && <button className="btn main" onClick={() => shown.forEach((l, i) => made[i] || make(l, i))}>Bring them all</button>}</div>
        {shown.map((l, i) => (
          <details key={i} className="found">
            <summary><span className="who"><b>{l.name}</b><small>{l.here.length} of {l.tracks.length} are in your cloud</small></span><span className="meter"><i style={{ width: `${(l.here.length / l.tracks.length) * 100}%` }} /></span>
              {made[i] ? <button className="btn" onClick={(e) => { e.preventDefault(); go({ at: "list", id: made[i] }); }}><Check />Open</button> : <button className="btn" onClick={(e) => { e.preventDefault(); make(l, i); toast(`${l.name} is in your playlists.`); }}>Bring</button>}</summary>
            {l.want.length ? <><p className="soft">Not in your cloud yet. When you add them, they join this playlist by themselves. <button className="link" onClick={() => navigator.clipboard.writeText(l.want.map((t) => `${t.artist} - ${t.title}`).join("\n")).then(() => toast("Copied."))}><Copy />Copy the names</button></p><ul>{l.want.map((t, n) => <li key={n}>{t.title}<small>{t.artist}</small></li>)}</ul></> : <p className="soft">Every song is here.</p>}
          </details>
        ))}
      </>}
    </div>
  );
}
function PasteList({ done }) {
  const [text, setText] = useState("");
  return <><h2>Paste a list of songs</h2><textarea autoFocus rows={12} value={text} placeholder={"One song a line:\nSinger - Song"} onChange={(e) => setText(e.target.value)} /><div className="row end"><button className="btn" onClick={shut}>Cancel</button><button className="btn main" disabled={!text.trim()} onClick={() => { done(readLists("My list.txt", text)); shut(); }}>Find them</button></div></>;
}
