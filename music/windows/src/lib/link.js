/*
 * A link to a playlist, an album or a song on Spotify or YouTube Music (that's what Echo Music and
 * others like it share, too): its page says what's in it, and by whom.
 * (Only names are on it. The music comes from our cloud. Android: words/Link.kt.)
 */
import { properly } from "./names.js";

const LINK = /(?:open\.spotify\.com\/(?:intl-[\w-]+\/)?(?:embed\/)?(?:user\/[^/\s]+\/)?|spotify:(?:user:[^:\s]+:)?)(playlist|album|track)[/:]([A-Za-z0-9]{22})/g;
const TUBE_LIST = /youtube\.com\/playlist\?(?:[^\s#]*&)?list=((?:PL|OLAK5uy_|RDCLAK5uy_|VL)[\w-]{8,80})/g, TUBE_SONG = /(?:youtube\.com\/(?:watch\?(?:[^\s#]*&)?v=|shorts\/)|youtu\.be\/)([\w-]{11})(?![\w-])/g;
/** The short ones the app makes now and then. */
const SHORT = /https?:\/\/(?:spotify\.link|spotify\.app\.link|spoti\.fi)\/[\w\-?=&%.$]+/;

/** -> [{ kind: playlist | album | track; yt | ytsong on YouTube, id }]. The rest of a link only says who shared it: that isn't passed on. */
export function links(text) {
  const t = text || "", all = [...[...t.matchAll(LINK)].map((m) => [m[1], m[2]]), ...[...t.matchAll(TUBE_LIST)].map((m) => ["yt", m[1].replace(/^VL/, "")]), ...[...t.matchAll(TUBE_SONG)].map((m) => ["ytsong", m[1]])];
  return [...new Map(all.map(([kind, id]) => [kind + id, { kind, id }])).values()];
}
/** The link of what a playlist came from, to look at it again; null when it has none. */
export const linkOf = (from) => { const [kind, id] = (from || "").split(":"); return kind === "playlist" && id ? `https://open.spotify.com/playlist/${id}` : kind === "yt" && id ? `https://music.youtube.com/playlist?list=${id}` : null; };
export const isLink = (text) => links(text).length > 0 || SHORT.test(text || "");

/** What's on the page of a link: { name, tracks: [{ title, artist, ms }], from, total }; null: nothing that's known. No tracks: the page isn't there for everyone. */
export function readPage(l, html) {
  try {
    const p = JSON.parse(html.match(/<script id="__NEXT_DATA__"[^>]*>([^]*?)<\/script>/)[1]).props.pageProps;
    if ([401, 403, 404].includes(p.status)) return { name: "", tracks: [], from: "", total: 0 };
    const e = p.state.data.entity, s = (x) => (x || "").toString().replaceAll("\u00a0", " ").trim(), name = s(e.name) || s(e.title);
    const tracks = l.kind === "track" ? [{ title: name, artist: (e.artists || []).map((a) => s(a.name)).join(", "), ms: e.duration || 0 }]
      : (e.trackList || []).map((t) => ({ title: s(t.title), artist: s(t.subtitle), ms: t.duration || 0 }));
    return { name: name.slice(0, 120) || "From Spotify", tracks: tracks.filter((t) => t.title), from: `${l.kind}:${l.id}`, total: tracks.length };
  } catch { return null; }
}

// (A page may not ask Spotify by itself: the app does, main.rs.)
const call = (url) => (window.__TAURI_INTERNALS__ ? import("@tauri-apps/api/core").then((t) => t.invoke("spotify", { url })) : window.__spotify ? window.__spotify(url) : Promise.reject(new Error("only in the app")));
/** It shows a hundred songs at most; how many there are is on the large page. */
const PART = 100;
async function one(l) {
  if (l.kind === "yt") return tubeList(l);
  if (l.kind === "ytsong") return readTubeSong(l, await tube({ song: l.id }));
  const b = readPage(l, await call(`https://open.spotify.com/embed/${l.kind}/${l.id}`));
  if (!b || b.tracks.length < PART) return b;
  const n = +(await call(`https://open.spotify.com/${l.kind}/${l.id}`).catch(() => "")).match(/music:song_count" content="(\d+)/)?.[1] || 0;
  return { ...b, total: Math.max(n, b.tracks.length) };
}
/* ---------- YouTube Music: the names in a playlist ---------- */

/** Everything called `key` in it, however deep. */
function deep(o, key, out = []) {
  if (o && typeof o === "object") for (const [k, v] of Object.entries(o)) { if (k === key && v && typeof v === "object") out.push(v); deep(v, key, out); }
  return out;
}
const said = (t) => (t?.runs || []).map((r) => r.text || "").join("").replaceAll("\u00a0", " ").trim();
/** A video is often called more than its song is. */
const named = (title, by, ms) => { const p = properly(title, by); return { title: p.title || title, artist: p.artist, ms }; };
/** Its songs, and where the rest of them is: { tracks, next }. */
export function readTube(page) {
  // (Under a playlist there are songs that would fit it: those aren't in it.)
  const box = deep(page, "musicPlaylistShelfRenderer")[0] || deep(page, "musicPlaylistShelfContinuation")[0] || page?.onResponseReceivedActions || deep(page, "musicShelfRenderer")[0];
  const tracks = deep(box, "musicResponsiveListItemRenderer").flatMap((x) => {
    const t = (i) => said(x.flexColumns?.[i]?.musicResponsiveListItemFlexColumnRenderer?.text), long = said(x.fixedColumns?.[0]?.musicResponsiveListItemFixedColumnRenderer?.text);
    // ("Singer & Singer"; on an album without one, it's the same for all.)
    return t(0) ? [named(t(0), t(1).replaceAll(" & ", ", "), long.split(":").reduce((a, b) => a * 60 + (+b || 0), 0) * 1000)] : [];
  });
  return { tracks, next: deep(deep(box, "continuationItemRenderer")[0], "continuationCommand")[0]?.token || null };
}
export function readTubeSong(l, text) {
  try { const j = JSON.parse(text), by = j.author_name || "", t = named(j.title, by.endsWith(" - Topic") ? by.slice(0, -8) : "", 0); return { name: t.title, tracks: [t], from: `ytsong:${l.id}`, total: 1 }; } catch { return null; }
}
// { list } | { more } | { song }: which page of YouTube's (links.rs asks for it, and for nothing else).
const tube = (what) => (window.__TAURI_INTERNALS__ ? import("@tauri-apps/api/core").then((t) => t.invoke("tube", what)) : window.__tube ? window.__tube(what) : Promise.reject(new Error("only in the app")));
async function tubeList(l) {
  const first = JSON.parse(await tube({ list: l.id })), name = [...deep(first, "musicResponsiveHeaderRenderer"), ...deep(first, "musicDetailHeaderRenderer")].map((x) => said(x.title)).find(Boolean) || "";
  const all = readTube(first);
  for (let n = 0; all.next && n < 20; n++) { const more = readTube(JSON.parse(await tube({ more: all.next }))); if (!more.tracks.length) break; all.tracks.push(...more.tracks); all.next = more.next; }
  const tracks = [...new Map(all.tracks.map((t) => [`${t.title}|${t.artist}|${t.ms}`, t])).values()];
  return { name: name.slice(0, 120) || "From YouTube", tracks, from: `yt:${l.id}`, total: tracks.length };
}

/**
 * Everything behind the links in `text`: { lists, why }; why: "" | private | offline | changed (the page isn't as it was).
 * Songs by themselves (copied from a playlist) come as one list. `part`: how far it is.
 */
export async function fetchLinks(text, part = () => {}) {
  try {
    let all = links(text);
    if (!all.length && SHORT.test(text)) { const t = await call(text.match(SHORT)[0]); all = links(t.replaceAll("\\/", "/")); if (!all.length) try { all = links(decodeURIComponent(t.slice(0, 2e5).replace(/%(?![0-9a-f]{2})/gi, "%25"))); } catch { /* not in there */ } all = all.slice(0, 1); }
    if (!all.length) return { lists: [], why: "changed" };
    const lone = (l) => l.kind === "track" || l.kind === "ytsong", songs = all.filter(lone).slice(0, 400), got = [];
    for (const l of all.filter((l) => !lone(l)).slice(0, 20)) got.push(await one(l));
    const single = [];
    let next = 0, done = 0;
    await Promise.all(Array.from({ length: 5 }, async () => { while (next < songs.length) { const i = next++; single[i] = await one(songs[i]).catch(() => null); part(++done / songs.length); } }));
    if (songs.length && !single.some(Boolean)) throw new Error("no answer");
    const lists = got.filter((b) => b?.tracks.length), few = single.flatMap((b) => b?.tracks || []);
    if (few.length) lists.push({ name: few.length === 1 ? few[0].title : "From Spotify", tracks: few, from: few.length === 1 ? `${songs[0].kind}:${songs[0].id}` : "", total: few.length });
    return { lists, why: lists.length ? "" : got.some(Boolean) ? "private" : "changed" };
  } catch (e) {
    console.warn("link", e);
    return { lists: [], why: "offline" };
  }
}
