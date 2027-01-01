import { useEffect, useRef, useState } from "react";
import { Wishes } from "./Wish.jsx";
import { wear } from "../lib/looks.js";
import { ArrowDownToLine, ArrowLeft, ArrowRight, ChartNoAxesColumn, Heart, House, LibraryBig, Plus, Search as Glass, Users, Settings as Gear, Sparkles, Upload as Up, WifiOff } from "lucide-react";
import { cloud, useBoth, useMayAdd, forgot, google, googleReady, join, leave, myName, signIn, useCode, why } from "../lib/cloud.js";
import { deck, leftover, previous, seek, setVolume, skip, toggle } from "../lib/player.js";
import { tidy, waiting } from "../lib/files.js";
import { prefs } from "../lib/store.js";
import { addFiles, uploads } from "../lib/upload.js";
import { isLink } from "../lib/link.js";
import { askLink } from "./Link.jsx";
import { NewYear } from "./NewYear.jsx";
import { Dialog, go, Mark, Menu, nav, step, Tap, Toasts } from "./bits.jsx";
import { Home } from "./Home.jsx";
import { Search } from "./Find.jsx";
import { Collection, Library, makeList } from "./Lists.jsx";
import { Artist } from "./Artist.jsx";
import { Recent } from "./Recent.jsx";
import { LoveComes } from "./Love.jsx";
import { hearty } from "../lib/recent.js";
import { LikedArt, ListArt, useLiked, useLists } from "./cards.jsx";
import { Island, Now, useSong } from "./Island.jsx";
import { Settings, Uploads } from "./More.jsx";
import { Wrapped } from "./Wrapped.jsx";
import { Blend, Friends } from "./Friends.jsx";
import { Bring } from "./Bring.jsx";
import { GiftMaker, Letter, Ours, PINKS } from "./Gift.jsx";
import { Stats } from "./Stats.jsx";
import { Guess } from "./Guess.jsx";
import { Several, Tidy, unchoose } from "./Tidy.jsx";
import { Said } from "./Sound.jsx";
import { Sing } from "./Sing.jsx";
import { Mini, small } from "./Mini.jsx";

export default function App() {
  const phase = cloud.use((v) => v.phase);
  return <>{phase === "loading" ? <div className="hello"><Mark size={92} write /></div> : phase === "in" ? <Main /> : <Door phase={phase} />}<Toasts /></>;
}

/* ---------- the door ---------- */

function Door({ phase }) {
  const [mode, setMode] = useState("in");
  const [v, set] = useState({ email: "", password: "", name: "", code: "" });
  const [busy, setBusy] = useState(false), [err, setErr] = useState(null), [ok, setOk] = useState(null);
  const code = phase === "code";
  useEffect(() => { if (code) set((x) => ({ ...x, name: x.name || myName() })); }, [code]);
  const field = (k, p) => <input required value={v[k]} onChange={(e) => set({ ...v, [k]: e.target.value })} {...p} />;
  const run = async (e, f) => {
    e?.preventDefault();
    setBusy(true); setErr(null); setOk(null);
    try { await f(); } catch (x) { console.warn(x); setErr(why(x)); }
    setBusy(false);
  };
  if (phase === "setup") return <div className="door"><Mark size={84} write /><h1>three4</h1><p>This copy isn't connected to a cloud yet.</p></div>;
  return (
    <div className="door">
      <Mark size={84} write />
      <h1>{code ? "One more thing" : mode === "in" ? "Your music, everywhere" : "Join the cloud"}</h1>
      <form onSubmit={(e) => run(e, () => (code ? useCode(v.code, v.name) : mode === "in" ? signIn(v.email, v.password) : join(v.email, v.password, v.name, v.code)))}>
        {(code || mode === "join") && <><label>Your name{field("name", { maxLength: 40, autoFocus: true })}</label><label>Invite code{field("code", { placeholder: "XXXX-XXXX-XXXX", spellCheck: false })}</label></>}
        {!code && <><label>Email{field("email", { type: "email", autoComplete: "email", autoFocus: mode === "in" })}</label><label>Password{field("password", { type: "password", minLength: 6, autoComplete: mode === "in" ? "current-password" : "new-password" })}</label></>}
        {!code && googleReady && <p className="or"><button type="button" className="btn wide" disabled={busy} onClick={() => run(null, google)}><Google />Continue with Google</button><span>or</span></p>}
        {err && <p className="err" role="alert">{err}</p>}{ok && <p className="fine">{ok}</p>}
        <button className="btn main wide" disabled={busy}>{busy ? "One moment…" : code ? "Open" : mode === "in" ? "Sign in" : "Create account"}</button>
      </form>
      <div className="row">
        {code ? <button className="link" onClick={leave}>Use another account</button>
          : mode === "in" ? <><button className="link" onClick={() => { setMode("join"); setErr(null); }}>I have an invite code</button><button className="link" onClick={() => (v.email ? run(null, async () => { await forgot(v.email); setOk("Check your email for a link to set a new password."); }) : setErr("Type your email first, then tap this again."))}>Forgot password</button></>
          : <button className="link" onClick={() => { setMode("in"); setErr(null); }}>I already have an account</button>}
      </div>
    </div>
  );
}

const Google = () => <svg viewBox="0 0 24 24" aria-hidden><path fill="#4285f4" d="M23 12.3c0-.8-.1-1.6-.2-2.3H12v4.5h6.2a5.3 5.3 0 0 1-2.3 3.5v2.9h3.7c2.2-2 3.4-5 3.4-8.6Z" /><path fill="#34a853" d="M12 23.5c3.1 0 5.7-1 7.6-2.8l-3.7-2.9a7 7 0 0 1-10.4-3.6H1.7v3A11.5 11.5 0 0 0 12 23.5Z" /><path fill="#fbbc05" d="M5.5 14.2a6.9 6.9 0 0 1 0-4.400v-3H1.700a11.5 11.5 0 0 0 0 10.400Z" /><path fill="#ea4335" d="M12 5.100c1.7 0 3.2.6 4.4 1.700l3.3-3.300A11.5 11.5 0 0 0 1.7 6.800l3.8 3A6.9 6.9 0 0 1 12 5.100Z" /></svg>;

/* ---------- the app ---------- */

function Link({ to, icon, children, n }) {
  const on = nav.use((v) => { const x = v.stack[v.i]; return x.at === to.at && (!to.id || to.id === x.id); });
  return <button aria-label={typeof children === "string" ? children : undefined} title={typeof children === "string" ? children : undefined} className={on ? "on" : ""} onClick={() => go(to)}>{icon}<span>{children}</span>{n > 0 && <em>{n}</em>}</button>;
}

const VIEWS = { home: Home, search: Search, library: Library, upload: Uploads, settings: Settings, wrapped: Wrapped, friends: Friends, blend: Blend, bring: Bring, gift: GiftMaker, ours: Ours, stats: Stats, guess: Guess, tidy: Tidy, recent: Recent, artist: Artist, wishes: Wishes };

function Main() {
  const { stack, i } = nav.use();
  const view = stack[i];
  const s = useSong();
  const lists = useLists(), likes = useLiked().length, open = nav.use((v) => v.now), online = cloud.use((v) => v.online), me = cloud.use((v) => v.me), gift = cloud.use((v) => v.gift);
  const seen = cloud.use((v) => v.notes.filter((n) => n.to === v.me?.id && !n.seen && !n.kind && !hearty(n.text)).length);
  const glassy = prefs.use((p) => p.glass), accent = prefs.use((p) => p.accent), look = prefs.use((p) => p.theme), black = prefs.use((p) => p.black);
  const mini = small.use((v) => v.on);
  const busy = uploads.use((u) => u.items.filter((x) => !["done", "have", "bad"].includes(x.step)).length), down = waiting.use((w) => w.n);
  const [drop, setDrop] = useState(false);
  // The menu next to the clock.
  useEffect(() => {
    if (!window.__TAURI_INTERNALS__) return;
    const off = import("@tauri-apps/api/event").then((t) => t.listen("tray", (e) => ({ toggle, next: skip, previous })[e.payload]?.()));
    import("@tauri-apps/api/core").then((t) => t.invoke("set_tray", { on: prefs.get().tray }));
    return () => { off.then((f) => f()); };
  }, []);
  // The icon's color, on the taskbar too. (It starts with the pink one.)
  const icon = prefs.use((p) => p.icon), blue = useRef(false);
  useEffect(() => {
    if (!window.__TAURI_INTERNALS__ || (icon === "blue") === blue.current) return;
    blue.current = icon === "blue";
    import("@tauri-apps/api/core").then((t) => t.invoke("color", { blue: blue.current })).catch((e) => console.warn(e));
  }, [icon]);
  useEffect(() => { leftover(); const t = setTimeout(tidy, 20000); return () => clearTimeout(t); }, []);
  useEffect(() => { document.documentElement.style.setProperty("--song", s?.color || "#5a4a78"); }, [s?.color]);
  // The color: picked in Settings, else her own if someone gave her one. ("song": the cover's.)
  const two = useBoth(), may = useMayAdd();
  const hot = accent && !two && PINKS.includes(accent) ? "" : accent === "song" ? "color-mix(in oklab, var(--song) 62%, #fff)" : accent || gift?.color;
  useEffect(() => { const e = document.documentElement.style; if (hot) e.setProperty("--hot", hot); else e.removeProperty("--hot"); return () => e.removeProperty("--hot"); }, [hot]);
  // (The pink one is only for the two of them.)
  const worn = (!two && look === "pink" ? "" : look) || gift?.look;
  useEffect(() => wear(worn), [worn]);
  useEffect(() => { document.documentElement.classList.toggle("black", black); return () => document.documentElement.classList.remove("black"); }, [black]);
  useEffect(unchoose, [view]);
  useEffect(() => { document.documentElement.classList.toggle("noglass", !glassy); }, [glassy]);
  useEffect(() => { document.title = s ? `${s.title} · ${s.artist}` : "three4"; }, [s]);
  useEffect(() => { document.querySelector("main")?.scrollTo(0, 0); }, [view]);
  useEffect(() => {
    const k = (e) => {
      const typing = e.target.closest?.("input, textarea, select");
      if (e.ctrlKey && (e.key === "f" || e.key === "k")) { e.preventDefault(); go({ at: "search" }); document.getElementById("find")?.focus(); return; }
      if (e.altKey && (e.key === "ArrowLeft" || e.key === "ArrowRight")) { e.preventDefault(); return step(e.key === "ArrowLeft" ? -1 : 1); }
      if (typing || document.querySelector(".veil")) return;
      if (e.key === "Escape") return unchoose();
      if (e.code === "Space" && !(e.target.closest?.("button"))) { e.preventDefault(); toggle(); }
      else if (e.ctrlKey && e.key === "ArrowRight") skip();
      else if (e.ctrlKey && e.key === "ArrowLeft") previous();
      else if (e.key === "ArrowRight") seek(Math.min(deck.get().length, deck.get().ms + 5000));
      else if (e.key === "ArrowLeft") seek(Math.max(0, deck.get().ms - 5000));
      else if (e.ctrlKey && e.key === "ArrowUp") { e.preventDefault(); setVolume(deck.get().volume + 0.05); }
      else if (e.ctrlKey && e.key === "ArrowDown") { e.preventDefault(); setVolume(deck.get().volume - 0.05); }
    };
    const mouse = (e) => { if (e.button === 3) step(-1); if (e.button === 4) step(1); };
    addEventListener("keydown", k);
    // A link from Spotify or YouTube, pasted anywhere.
    const paste = (e) => { const t = e.clipboardData?.getData("text"); if (!e.target.closest?.("input, textarea") && !document.querySelector(".veil") && isLink(t)) askLink(t); };
    addEventListener("paste", paste);
    addEventListener("mouseup", mouse);
    return () => { removeEventListener("keydown", k); removeEventListener("paste", paste); removeEventListener("mouseup", mouse); };
  }, []);
  const View = VIEWS[view.at] || Collection;
  if (mini) return <Mini />;
  return (
    <div className="app" onDragEnter={(e) => may && e.dataTransfer.types.includes("Files") && setDrop(true)} onDragOver={(e) => e.preventDefault()} onDrop={async (e) => { e.preventDefault(); setDrop(false); const t = e.dataTransfer.getData("text"); if (isLink(t)) return askLink(t); if (!may) return; const f = await dropped(e.dataTransfer); if (f.length) { addFiles(f); go({ at: "upload" }); } }}>
      <nav className="rail" inert={open}>
        <div className="brand"><Mark size={26} /><b>three4</b></div>
        <Link to={{ at: "home" }} icon={<House />}>Home</Link>
        <Link to={{ at: "search" }} icon={<Glass />}>Search</Link>
        <Link to={{ at: "library" }} icon={<LibraryBig />}>Library</Link>
        <Link to={{ at: "friends" }} icon={<Users />} n={seen}>Friends</Link>
        <Link to={{ at: "upload" }} icon={may ? <Up /> : <Heart />} n={busy}>{may ? "Add songs" : "Ask for a song"}</Link>
        <Link to={{ at: "wrapped", id: new Date().getFullYear() }} icon={<Sparkles />}>Wrapped</Link>
        <Link to={{ at: "stats" }} icon={<ChartNoAxesColumn />}>Stats</Link>
        <h2>Playlists <Tap label="New playlist" onClick={makeList}><Plus /></Tap></h2>
        <div className="mine">
          {likes > 0 && <button className={view.at === "liked" ? "on" : ""} onClick={() => go({ at: "liked" })}><LikedArt className="tiny" /><span>Liked songs</span></button>}
          {lists.map((l) => <button key={l.id} className={view.id === l.id ? "on" : ""} onClick={() => go({ at: "list", id: l.id })}><ListArt l={l} className="tiny" /><span>{l.name}</span></button>)}
          {!lists.length && !likes && <p className="soft">Your playlists show here.</p>}
        </div>
        {down > 0 && <p className="status"><ArrowDownToLine />Downloading {down}</p>}
        {!online && <p className="status"><WifiOff />Offline. Downloaded songs still play.</p>}
        <Link to={{ at: "settings" }} icon={<Gear />}>{me.name}</Link>
      </nav>
      <main inert={open}>
        <div className="top"><div id="spot" /><Tap label="Back" disabled={!i} onClick={() => step(-1)}><ArrowLeft /></Tap><Tap label="Forward" disabled={i >= stack.length - 1} onClick={() => step(1)}><ArrowRight /></Tap></div>
        <View key={view.at + (view.id || "")} {...view} />
      </main>
      <Several />
      <Island />
      <Now />
      <Sing />
      <Said />
      <Menu />
      <Dialog />
      <Letter />
      <LoveComes />
      <NewYear />
      {drop && <div className="dropzone" onDragLeave={() => setDrop(false)}><Up /><b>Drop your songs</b><span>Folders work too</span></div>}
    </div>
  );
}

/** Dropped files, also the ones inside folders. */
async function dropped(dt) {
  const out = [];
  const walk = async (e) => {
    if (e.isFile) return out.push(await new Promise((ok, no) => e.file(ok, no)));
    const r = e.createReader();
    for (let part; (part = await new Promise((ok, no) => r.readEntries(ok, no))).length; ) for (const x of part) await walk(x);
  };
  const entries = [...dt.items].map((x) => x.webkitGetAsEntry?.()).filter(Boolean);
  if (!entries.length) return [...dt.files];
  for (const e of entries) await walk(e).catch(() => {});
  return out;
}
