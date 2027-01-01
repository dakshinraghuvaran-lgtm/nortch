/*
 * Playlists from Spotify: reads the files it gives you (the ZIP or JSON of "Download your data"),
 * CSV lists, or lines of text, and finds their songs in our cloud. (Android: words/Bring.kt; both
 * are checked with music/cloud/bring-check.json.)
 */
import { fromFileName } from "./names.js";
import { plain } from "./words.js";

/** -> [{ name, tracks: [{ title, artist }] }] */
export function readLists(file, text) {
  const t = text.replace(/^\uFEFF/, "").trim();
  if (/^[[{]/.test(t)) {
    const j = JSON.parse(t);
    const track = (x) => ({ title: x?.trackName || x?.track || x?.name || "", artist: x?.artistName || x?.artist || "" });
    if (Array.isArray(j.playlists)) return tidy(j.playlists.map((p) => ({ name: p.name, tracks: (p.items || []).map((i) => track(i.track)) })));
    if (Array.isArray(j.tracks)) return tidy([{ name: "Liked on Spotify", tracks: j.tracks.map(track) }]);
    return [];
  }
  const name = file.replace(/\.[a-z][a-z0-9]{1,4}$/i, "").replace(/_/g, " ");
  // What most players write a playlist to: "#EXTINF:215,Singer - Song", then where its file is.
  if (t.startsWith("#EXTM3U") || /\.m3u8?$/i.test(file)) {
    const tracks = [];
    let known = null;
    for (const l of t.split("\n").map((x) => x.trim()).filter(Boolean)) {
      if (l.startsWith("#EXTINF:")) { const [a, ...b] = l.slice(l.indexOf(",") + 1).trim().split(/\s+[-–]\s+/); known = { title: b.length ? b.join(" - ") : a, artist: b.length ? a : "", ms: Math.max(0, parseFloat(l.slice(8)) || 0) * 1000 }; }
      else if (!l.startsWith("#")) { tracks.push(known || fromFileName(l.replaceAll("\\", "/").split("/").pop())); known = null; }
    }
    return tidy([{ name, tracks }]);
  }
  const rows = csv(t);
  const head = rows[0].map((h) => plain(h));
  const at = (...names) => head.findIndex((h) => names.includes(h));
  const title = at("track name", "title", "song", "name", "track"), artist = at("artist name s", "artist names", "artist name", "artist", "artists", "singer");
  if (title >= 0 && rows.length > 1) return tidy([{ name, tracks: rows.slice(1).map((r) => ({ title: r[title] || "", artist: (artist >= 0 && r[artist]) || "" })) }]);
  // A song a line: "Singer - Song".
  return tidy([{ name, tracks: t.split("\n").map((l) => { const [a, ...b] = l.trim().replace(/^\d+[.)]\s*/, "").split(/\s+[-–]\s+/); return b.length ? { artist: a, title: b.join(" - ") } : { artist: "", title: a }; }) }]);
}
const tidy = (lists) => lists.map((l) => ({ name: (l.name || "Playlist").trim(), tracks: l.tracks.filter((x) => x.title).slice(0, 3000) })).filter((l) => l.tracks.length);

export function csv(t) {
  const rows = [[""]];
  let quoted = false;
  for (let i = 0; i < t.length; i++) {
    const c = t[i], row = rows.at(-1);
    if (quoted) { if (c !== '"') row[row.length - 1] += c; else if (t[i + 1] === '"') { row[row.length - 1] += c; i++; } else quoted = false; }
    else if (c === '"') quoted = true;
    else if (c === ",") row.push("");
    else if (c === "\n") rows.push([""]);
    else if (c !== "\r") row[row.length - 1] += c;
  }
  return rows.filter((r) => r.length > 1 || r[0]);
}

/** Spotify names songs like `Hukum - Thalaivar Alappara (From "Jailer")`: only the song's own name. */
const bare = (s) => plain((s || "").replace(/[([].*$/, "").replace(/\s[-–]\s.*$/, "")) || plain(s);
/** Tamil and Hindi names in English letters are spelled in many ways: Vaathi, Vathi. */
/** Without accents, spaces and the many ways to spell the same sound. */
export const ears = (t) => t.replace(/ /g, "").replace(/([a-z])\1+/g, "$1").replace(/(?<=[bcdgjklprstvz])h/g, "").replace(/ee/g, "i").replace(/oo/g, "u").replace(/w/g, "v").replace(/z/g, "l");
export const sound = (s) => ears(bare(s));
const words = (...s) => new Set(s.flatMap((x) => plain(x).split(" ")).filter((w) => w.length > 2));
const share = (a, b) => [...a].some((w) => b.has(w));

/** A function that finds a { title, artist } in `songs`: the song, or null. */
export function finder(songs) {
  const by = new Map();
  for (const s of songs) { const k = sound(s.title); (by.get(k) || by.set(k, []).get(k)).push([s, words(s.artist, s.album, s.title.replace(/^[^([]*/, "")), bare(s.title), !plain(s.artist)]); }
  return (t) => {
    const all = by.get(sound(t.title)) || [], who = words(t.artist, t.title.replace(/^.*?(?=[([]|\s[-–]\s|$)/, "")), exact = bare(t.title);
    const sure = all.filter((x) => share(who, x[1]));
    // The same name by someone else is another song, unless nobody says who sings it.
    const maybe = all.filter((x) => x[2] === exact && (x[3] || !plain(t.artist)));
    // (Films' songs are often under the composer there, and under the singer here: then it's the length that says so.)
    const off = (x) => Math.abs(x[0].ms - t.ms), near = (l) => (t.ms > 0 ? [...l].sort((a, b) => off(a) - off(b))[0] : l[0]);
    const long = t.ms > 0 ? near(all.filter((x) => x[0].ms > 0 && off(x) <= 4000)) : null;
    return ((near(sure.filter((x) => x[2] === exact)) || sure[0] || (maybe.length === 1 ? maybe[0] : null) || long) || [null])[0];
  };
}
export const wish = (t) => `${t.title}|${t.artist}`.slice(0, 200);
export const unwish = (w) => { const i = w.lastIndexOf("|"); return { title: w.slice(0, i), artist: w.slice(i + 1) }; };

/** The lists in a ZIP (what Spotify sends), or in one file. */
export async function readFile(file) {
  const data = new Uint8Array(await file.arrayBuffer());
  if (data[0] !== 0x50 || data[1] !== 0x4b) return readLists(file.name, new TextDecoder().decode(data));
  const v = new DataView(data.buffer), out = [];
  let end = data.length - 22;
  while (end > 0 && v.getUint32(end, true) !== 0x06054b50) end--;
  let p = v.getUint32(end + 16, true);
  for (let n = v.getUint16(end + 10, true); n > 0 && v.getUint32(p, true) === 0x02014b50; n--) {
    const how = v.getUint16(p + 10, true), size = v.getUint32(p + 20, true), len = v.getUint16(p + 28, true), at = v.getUint32(p + 42, true);
    const name = new TextDecoder().decode(data.subarray(p + 46, p + 46 + len)).split("/").pop();
    p += 46 + len + v.getUint16(p + 30, true) + v.getUint16(p + 32, true);
    if (!/^(Playlist\d*|YourLibrary)\.json$/i.test(name) && !/\.(csv|m3u8?)$/i.test(name)) continue;
    const from = at + 30 + v.getUint16(at + 26, true) + v.getUint16(at + 28, true), part = data.subarray(from, from + size);
    const text = await new Response(how ? new Blob([part]).stream().pipeThrough(new DecompressionStream("deflate-raw")) : part).text();
    try { out.push(...readLists(name, text)); } catch (e) { console.warn(name, e); }
  }
  return out;
}

/** Songs somebody asked for ("Singer - Song", "Song - Singer" or only the song): { open: [note], here: [[note, song]] }. */
export function wantedOf(notes, songs) {
  if (!notes.length) return { open: [], here: [] };
  const find = finder(songs);
  const of = (n) => { const m = n.text.match(/^(.*?)\s+(?:-|\u2013|by)\s+(.*)$/s), [a, b] = m ? [m[1].trim(), m[2].trim()] : []; return m ? find({ title: a, artist: b }) || find({ title: b, artist: a }) : find({ title: n.text, artist: "" }); };
  const got = notes.map((n) => [n, of(n)]);
  return { open: got.filter((x) => !x[1]).map((x) => x[0]), here: got.filter((x) => x[1]) };
}
