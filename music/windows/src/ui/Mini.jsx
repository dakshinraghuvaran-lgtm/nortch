/* A small window that stays on top of everything: the cover, the line that's being sung, the buttons. */
import { useEffect } from "react";
import { Maximize2, Pause, Play, SkipBack, SkipForward } from "lucide-react";
import { deck, previous, skip, toggle } from "../lib/player.js";
import { lineAt } from "../lib/lrc.js";
import { lyrics, showLyrics } from "../lib/lyrics.js";
import { store, toast } from "../lib/store.js";
import { Cover, nav, Tap } from "./bits.jsx";
import { useSong } from "./Island.jsx";
import { LikeButton } from "./Songs.jsx";

export const small = store({ on: false });
export async function mini(on) {
  if (window.__TAURI_INTERNALS__) try { await (await import("@tauri-apps/api/core")).invoke("mini", { on }); } catch (e) { console.warn(e); return toast("The small window didn't work on this PC."); }
  small.set({ on });
  if (on) nav.set({ now: false });
}
export function Mini() {
  const s = useSong(), on = deck.use((d) => d.on), l = lyrics.use((v) => v.shown), lines = l?.synced ? l.lines : [];
  const line = deck.use((d) => lines[lineAt(lines, d.ms + 250)]?.text || ""), part = deck.use((d) => (d.length ? Math.round((d.ms / d.length) * 200) / 2 : 0));
  useEffect(() => { showLyrics(s); return () => showLyrics(null); }, [s?.id]);
  if (!s) return <div className="mini"><p>Nothing is playing.</p><Tap label="Back to the big window" onClick={() => mini(false)}><Maximize2 /></Tap></div>;
  return (
    <div className="mini" data-tauri-drag-region>
      <Cover path={s.cover} size={104} />
      <div data-tauri-drag-region>
        <b data-tauri-drag-region>{s.title}</b><small data-tauri-drag-region>{s.artist}</small>
        <p key={line} data-tauri-drag-region>{line || "\u00a0"}</p>
        <div className="row"><Tap label="Previous" onClick={previous}><SkipBack fill="currentColor" /></Tap><button className="play" aria-label={on ? "Pause" : "Play"} onClick={toggle}>{on ? <Pause fill="currentColor" /> : <Play fill="currentColor" />}</button><Tap label="Next" onClick={skip}><SkipForward fill="currentColor" /></Tap><LikeButton id={s.id} /><span className="grow" /><Tap label="Back to the big window" onClick={() => mini(false)}><Maximize2 /></Tap></div>
      </div>
      <i className="line" style={{ width: `${part}%` }} />
    </div>
  );
}
