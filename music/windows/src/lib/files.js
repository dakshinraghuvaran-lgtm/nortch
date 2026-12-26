/*
 * The song files on this PC. Every song that's played is kept here, so it starts at once next
 * time and works offline. Ones downloaded on purpose stay; the others make room when it gets full.
 */
import { FILES, token, cloud, uid } from "./cloud.js";
import { kept, store } from "./store.js";

const LIMIT = 3e9; // for songs that weren't downloaded on purpose
/** id -> { bytes, at, keep } */
export const saved = kept("saved", {});
/** What's downloading: id -> 0..1 */
export const getting = store({});
const box = () => caches.open("nm-songs");
const pics = () => caches.open("nm-covers");
const at = (id) => `https://nortch.local/${id}`;

async function fetchFile(path, onPart) {
  const t = await token();
  const r = await fetch(`${FILES}/${path}`, { headers: { Authorization: `Bearer ${t}` } });
  if (!r.ok) throw Object.assign(new Error("file " + r.status), { status: r.status });
  const total = +r.headers.get("Content-Length") || 0;
  if (!onPart || !total || !r.body) return r.blob();
  const parts = [];
  let got = 0;
  for (const reader = r.body.getReader(); ; ) {
    const { done, value } = await reader.read();
    if (done) break;
    parts.push(value);
    got += value.length;
    onPart(got / total);
  }
  return new Blob(parts, { type: r.headers.get("Content-Type") || "" });
}

const busy = new Map();
/** The song's file; from this PC when it's here. `keep`: don't clear it to make room. */
export function fileOf(song, keep) {
  if (busy.has(song.id)) return busy.get(song.id);
  const job = (async () => {
    const have = await (await box()).match(at(song.id));
    if (have) {
      const blob = await have.blob();
      saved.set({ [song.id]: { bytes: blob.size, at: Date.now(), keep: keep || !!saved.get()[song.id]?.keep } });
      return blob;
    }
    try {
      const blob = await fetchFile(song.file, (p) => getting.set({ [song.id]: p }));
      await (await box()).put(at(song.id), new Response(blob, { headers: { "Content-Type": song.mime || blob.type } }));
      saved.set({ [song.id]: { bytes: blob.size, at: Date.now(), keep: !!keep } });
      return blob;
    } finally {
      getting.set({ [song.id]: undefined });
      busy.delete(song.id);
    }
  })();
  busy.set(song.id, job);
  job.then(() => busy.delete(song.id), () => busy.delete(song.id));
  return job;
}

export async function forget(id) {
  await (await box()).delete(at(id));
  saved.set({ [id]: undefined });
}

/** Makes room: songs only kept because they were played, oldest first. Also ones removed from the cloud. */
export async function tidy() {
  const { song, loaded, online } = cloud.get();
  const all = Object.entries(saved.get()).filter(([, v]) => v);
  if (loaded && online && Object.keys(song).length) for (const [id] of all) if (!song[id]) await forget(id);
  const loose = all.filter(([, v]) => !v.keep).sort((a, b) => a[1].at - b[1].at);
  let sum = loose.reduce((n, [, v]) => n + v.bytes, 0);
  for (const [id, v] of loose) {
    if (sum <= LIMIT) break;
    await forget(id);
    sum -= v.bytes;
  }
}

let line = [];
let working = 0;
export const waiting = store({ n: 0 });
/** Downloads songs to keep, two at a time. */
export function download(songs) {
  navigator.storage?.persist?.();
  for (const s of songs) {
    if (saved.get()[s.id]) saved.set({ [s.id]: { ...saved.get()[s.id], keep: true } });
    else if (!line.some((x) => x.id === s.id)) line.push(s);
  }
  waiting.set({ n: line.length + working });
  pump();
}
export function stopDownloads() {
  line = [];
  waiting.set({ n: working });
}
async function pump() {
  if (working >= 2 || !line.length) return;
  const s = line.shift();
  working++;
  pump();
  try {
    await fileOf(s, true);
  } catch (e) {
    console.warn(e);
    if (!navigator.onLine) line = [];
  }
  working--;
  waiting.set({ n: line.length + working });
  pump();
}
export const isKept = (id) => !!saved.get()[id]?.keep;

/* ---------- covers ---------- */

const urls = new Map();
export function coverUrl(path) {
  if (!path) return Promise.resolve(null);
  if (!urls.has(path)) {
    const job = (async () => {
      const c = await pics();
      const key = at(path);
      let r = await c.match(key);
      if (!r) {
        const blob = await fetchFile(path);
        await c.put(key, new Response(blob));
        return URL.createObjectURL(blob);
      }
      return URL.createObjectURL(await r.blob());
    })();
    urls.set(path, job);
    job.catch(() => setTimeout(() => urls.delete(path), 20000));
  }
  return urls.get(path);
}

/* ---------- sending ---------- */

/** Sends a file to the cloud. `onPart(0..1)`. Resolves to where it is there. */
export async function sendFile(blob, name, onPart, type = blob.type) {
  const t = await token();
  const path = `${uid()}/${name}`;
  await new Promise((ok, no) => {
    const x = new XMLHttpRequest();
    x.open("PUT", `${FILES}/${path}`);
    x.setRequestHeader("Authorization", `Bearer ${t}`);
    x.setRequestHeader("Content-Type", type);
    x.upload.onprogress = (e) => e.total && onPart?.(e.loaded / e.total);
    x.onload = () => (x.status === 200 ? ok() : no(Object.assign(new Error("upload " + x.status), { status: x.status })));
    x.onerror = () => no(new Error("network"));
    x.send(blob);
  });
  return path;
}
/** A file that was just uploaded from here needn't be downloaded. */
export async function keepCopy(id, blob, type) {
  await (await box()).put(at(id), new Response(blob, { headers: { "Content-Type": type } }));
  saved.set({ [id]: { bytes: blob.size, at: Date.now(), keep: false } });
}
