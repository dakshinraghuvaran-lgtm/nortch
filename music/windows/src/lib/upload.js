/*
 * Songs from this PC into the cloud: reads their name, singer and cover, and sends them as they
 * are (or smaller, as Opus, when that's chosen).
 */
import { store, prefs, toast } from "./store.js";
import { cloud, mayAdd, newId, addSong, putAway } from "./cloud.js";
import { sendFile, keepCopy } from "./files.js";
import { cleanTag, fromFileName, nameless, properly, star } from "./names.js";
import { already } from "./next.js";
import { singers } from "./wrapped.js";
import { plain } from "./words.js";

const RATE = { small: 96000, good: 144000 };
const KINDS = { mp3: "audio/mpeg", m4a: "audio/mp4", mp4: "audio/mp4", aac: "audio/aac", ogg: "audio/ogg", opus: "audio/ogg", oga: "audio/ogg", flac: "audio/flac", wav: "audio/wav", weba: "audio/webm", webm: "audio/webm" };
export const ACCEPT = Object.keys(KINDS).map((k) => "." + k).join(",") + ",audio/*";
const kind = (f) => KINDS[f.name.split(".").pop().toLowerCase()] || (f.type.startsWith("audio/") ? f.type : null);

/** items: { id, name, step: wait|read|shrink|send|done|have|bad, part, why, song } */
export const uploads = store({ items: [], busy: false });
const set = (id, part) => uploads.set((v) => ({ items: v.items.map((x) => (x.id === id ? { ...x, ...part } : x)) }));
const files = new Map();

export function addFiles(list) {
  if (!mayAdd()) return toast(`${cloud.get().members.find((m) => m.id === cloud.get().keeper)?.name || "Somebody else"} brings the songs here.`);
  const items = [];
  for (const f of list) {
    if (!kind(f)) continue;
    const id = newId();
    files.set(id, f);
    items.push({ id, name: f.name, step: "wait", part: 0 });
  }
  if (!items.length) return toast("No songs in there. MP3, M4A, FLAC, OGG and WAV files work.");
  uploads.set((v) => ({ items: [...v.items.filter((x) => x.step !== "done" && x.step !== "have"), ...items] }));
  work();
}
export const clearDone = () => uploads.set((v) => ({ items: v.items.filter((x) => !["done", "have", "bad"].includes(x.step)) }));
export function again() {
  uploads.set((v) => ({ items: v.items.map((x) => (x.step === "bad" && files.has(x.id) ? { ...x, step: "wait", part: 0 } : x)) }));
  work();
}

async function work() {
  if (uploads.get().busy) return;
  uploads.set({ busy: true });
  // Two at a time: one is made smaller while the other is sent.
  const run = async () => {
    for (let x; (x = uploads.get().items.find((i) => i.step === "wait")); ) {
      set(x.id, { step: "read" });
      try {
        await one(x.id, files.get(x.id));
        files.delete(x.id);
      } catch (e) {
        console.warn(e);
        set(x.id, { step: "bad", why: e.status === 413 ? "Too big for the cloud." : e.message === "network" || !navigator.onLine ? "No internet. Try again later." : "Couldn't be uploaded." });
      }
    }
  };
  await Promise.all([run(), run()]);
  putAway();
  uploads.set({ busy: false });
  const { items } = uploads.get();
  const n = items.filter((x) => x.step === "done").length;
  if (n) toast(n === 1 ? "The song is in your cloud." : `${n} songs are in your cloud.`);
}

const hex = (b) => [...new Uint8Array(b)].map((x) => x.toString(16).padStart(2, "0")).join("");
const hashes = new Set();
/** On their way right now: chosen twice at once, the second one finds the first. */
const going = new Map();

async function one(id, file) {
  const data = await file.arrayBuffer();
  const hash = hex(await crypto.subtle.digest("SHA-256", data));
  // (What's already there isn't known in the first second after signing in.)
  while (!cloud.get().loaded && navigator.onLine) await new Promise((r) => setTimeout(r, 200));
  if (hashes.has(hash) || cloud.get().songs.some((s) => s.hash === hash)) return set(id, { step: "have" });
  hashes.add(hash);
  try {
    const info = await tags(file), twin = already(info, [...cloud.get().songs, ...going.values()]);
    if (twin) { hashes.delete(hash); return set(id, { step: "have", song: twin, name: info.title }); }
    going.set(id, { id, ...info });
    set(id, { song: info, name: info.title });
    let blob = new Blob([data], { type: kind(file) });
    const want = RATE[prefs.get().quality];
    const rate = info.ms ? (blob.size * 8000) / info.ms : 0;
    const loud = await loudness(data).catch(() => 0);
    // (Files the cloud wouldn't take whole are made smaller whatever was chosen.)
    if ((want && rate > want * 1.25) || blob.size > 48e6) {
      set(id, { step: "shrink", part: 0 });
      const smaller = await shrink(blob, want || 192000, (p) => set(id, { part: p })).catch((e) => (console.warn("shrink", e), null));
      if (smaller && smaller.size < blob.size) blob = smaller;
    }
    if (blob.size > 50e6) throw Object.assign(new Error("big"), { status: 413 });
    set(id, { step: "send", part: 0 });
    let cover = null, color = null;
    if (info.picture) ({ cover, color } = await sendCover(info.picture).catch(() => ({ cover: null, color: null })));
    const ext = { "audio/mpeg": "mp3", "audio/mp4": "m4a", "audio/ogg": "ogg", "audio/flac": "flac", "audio/wav": "wav", "audio/aac": "aac", "audio/webm": "webm" }[blob.type] || "bin";
    const path = await sendFile(blob, `${id}.${ext}`, (p) => set(id, { part: p }));
    await keepCopy(id, blob, blob.type).catch(() => {});
    const { picture, ...rest } = info;
    setTimeout(() => going.delete(id), 30000); // (by then it's in the cloud's own list)
    addSong(id, { ...rest, file: path, mime: blob.type, bytes: blob.size, cover, color, hash, loud });
    set(id, { step: "done", part: 1 });
  } catch (e) {
    hashes.delete(hash);
    going.delete(id);
    throw e;
  }
}

/**
 * How loud a song is, in dB: the average of its louder parts. The player turns the loud ones down
 * a little, so songs from different years sound as loud as each other.
 */
let turnOf = Promise.resolve();
function loudness(data) {
  // One at a time, and at a low rate: a whole song decoded takes a lot of memory.
  const job = turnOf.then(async () => {
    const b = await new OfflineAudioContext(1, 1, 11025).decodeAudioData(data.slice(0));
    return Math.round(level(b.getChannelData(0), 4410) * 10) / 10;
  });
  turnOf = job.catch(() => {});
  return job;
}
export function level(x, block) {
  const e = [];
  for (let i = 0; i + block <= x.length; i += block) { let s = 0; for (let j = i; j < i + block; j++) s += x[j] * x[j]; e.push(s / block); }
  const mean = (l) => l.reduce((a, b) => a + b, 0) / (l.length || 1);
  const heard = e.filter((v) => v > 1e-5), m = mean(heard.filter((v) => v > mean(heard) / 10));
  return m > 0 ? 10 * Math.log10(m) : 0;
}

/** Is that one a singer? The well-known ones, and who's in the cloud already. */
let names = null, namesOf = null;
function singer(name) {
  const { songs } = cloud.get();
  if (namesOf !== songs) { namesOf = songs; names = new Set(songs.flatMap((s) => singers(s.artist)).map(plain).filter((n) => n.length > 2)); }
  return star(name) || names.has(plain(name));
}
async function tags(file) {
  const { parseBlob, selectCover } = await import("music-metadata");
  const m = await parseBlob(file, { duration: true }).catch(() => null);
  const guess = fromFileName(file.name, singer);
  const t = m?.common || {};
  let ms = Math.round((m?.format?.duration || 0) * 1000);
  if (!ms) ms = await lengthOf(file);
  const said = nameless(t.title) ? "" : t.title, sung = cleanTag((t.artists?.length > 1 ? t.artists.join(", ") : t.artist) || "");
  const { title, artist } = said ? properly(said, sung || guess.artist, singer) : { title: guess.title, artist: sung || guess.artist };
  const pic = t.picture?.length ? selectCover(t.picture) : null;
  return {
    title: title.slice(0, 300), artist: artist.slice(0, 300), album: cleanTag(t.album).slice(0, 300),
    track: t.track?.no || null, year: t.year || null, genre: (t.genre?.[0] || "").slice(0, 60), ms,
    picture: pic ? new Blob([pic.data], { type: pic.format?.includes("/") ? pic.format : "image/jpeg" }) : null,
  };
}
const lengthOf = (file) =>
  new Promise((ok) => {
    const a = new Audio(), u = URL.createObjectURL(file);
    const end = (v) => { URL.revokeObjectURL(u); ok(v); };
    a.onloadedmetadata = () => end(Number.isFinite(a.duration) ? Math.round(a.duration * 1000) : 0);
    a.onerror = () => end(0);
    a.src = u;
  });

async function shrink(blob, bitrate, onPart) {
  const { Input, Output, Conversion, BlobSource, BufferTarget, OggOutputFormat, ALL_FORMATS } = await import("mediabunny");
  const input = new Input({ source: new BlobSource(blob), formats: ALL_FORMATS });
  const output = new Output({ format: new OggOutputFormat(), target: new BufferTarget() });
  const c = await Conversion.init({ input, output, video: { discard: true }, audio: { codec: "opus", bitrate, sampleRate: 48000, numberOfChannels: 2 } });
  if (!c.isValid) return null;
  c.onProgress = onPart;
  await c.execute();
  return new Blob([output.target.buffer], { type: "audio/ogg" });
}

/** A cover: made 600 px at most, sent once however many songs share it; and its main color. */
const sent = new Map();
export async function sendCover(picture) {
  const bmp = await createImageBitmap(picture);
  const side = Math.min(600, Math.min(bmp.width, bmp.height)), from = Math.min(bmp.width, bmp.height);
  const cv = new OffscreenCanvas(side, side);
  const g = cv.getContext("2d");
  g.drawImage(bmp, (bmp.width - from) / 2, (bmp.height - from) / 2, from, from, 0, 0, side, side);
  const color = mainColor(g.getImageData(0, 0, side, side).data);
  const jpg = await cv.convertToBlob({ type: "image/jpeg", quality: 0.86 });
  const name = `c_${hex(await crypto.subtle.digest("SHA-256", await picture.arrayBuffer())).slice(0, 20)}.jpg`;
  const have = cloud.get().songs.find((s) => s.cover?.endsWith("/" + name));
  if (have) return { cover: have.cover, color };
  if (!sent.has(name)) {
    sent.set(name, sendFile(jpg, name));
    sent.get(name).catch(() => sent.delete(name));
  }
  return { cover: await sent.get(name), color };
}

/** The color a cover is remembered by: the strongest one, not grey, black or white. */
export function mainColor(px) {
  const bins = new Map();
  for (let i = 0; i < px.length; i += 4 * 37) {
    const r = px[i], g = px[i + 1], b = px[i + 2];
    const hi = Math.max(r, g, b), lo = Math.min(r, g, b);
    const weight = 0.02 + ((hi - lo) / 255) * (hi / 255);
    const k = `${r >> 5},${g >> 5},${b >> 5}`;
    const x = bins.get(k) || [0, 0, 0, 0];
    x[0] += r * weight; x[1] += g * weight; x[2] += b * weight; x[3] += weight;
    bins.set(k, x);
  }
  const [r, g, b, w] = [...bins.values()].sort((a, b) => b[3] - a[3])[0];
  return "#" + [r, g, b].map((v) => Math.round(v / w).toString(16).padStart(2, "0")).join("");
}
