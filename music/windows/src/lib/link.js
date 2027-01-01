/*
 * A link to a playlist, an album or a song on Spotify: its page says what's in it, and by whom.
 * (Only names are on it. The music comes from our cloud. Android: words/Link.kt.)
 */
const LINK = /(?:open\.spotify\.com\/(?:intl-[\w-]+\/)?(?:embed\/)?(?:user\/[^/\s]+\/)?|spotify:(?:user:[^:\s]+:)?)(playlist|album|track)[/:]([A-Za-z0-9]{22})/g;
/** The short ones the app makes now and then. */
const SHORT = /https?:\/\/(?:spotify\.link|spotify\.app\.link|spoti\.fi)\/[\w\-?=&%.$]+/;

/** -> [{ kind: playlist | album | track, id }]. The rest of a link only says who shared it: that isn't passed on. */
export const links = (text) => [...new Map([...(text || "").matchAll(LINK)].map((m) => [m[1] + m[2], { kind: m[1], id: m[2] }])).values()];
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
  const b = readPage(l, await call(`https://open.spotify.com/embed/${l.kind}/${l.id}`));
  if (!b || b.tracks.length < PART) return b;
  const n = +(await call(`https://open.spotify.com/${l.kind}/${l.id}`).catch(() => "")).match(/music:song_count" content="(\d+)/)?.[1] || 0;
  return { ...b, total: Math.max(n, b.tracks.length) };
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
    const songs = all.filter((l) => l.kind === "track").slice(0, 400), got = [];
    for (const l of all.filter((l) => l.kind !== "track").slice(0, 20)) got.push(await one(l));
    const single = [];
    let next = 0, done = 0;
    await Promise.all(Array.from({ length: 5 }, async () => { while (next < songs.length) { const i = next++; single[i] = await one(songs[i]).catch(() => null); part(++done / songs.length); } }));
    if (songs.length && !single.some(Boolean)) throw new Error("no answer");
    const lists = got.filter((b) => b?.tracks.length), few = single.flatMap((b) => b?.tracks || []);
    if (few.length) lists.push({ name: few.length === 1 ? few[0].title : "From Spotify", tracks: few, from: few.length === 1 ? `track:${songs[0].id}` : "", total: few.length });
    return { lists, why: lists.length ? "" : got.some(Boolean) ? "private" : "changed" };
  } catch (e) {
    console.warn("link", e);
    return { lists: [], why: "offline" };
  }
}
