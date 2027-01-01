/*
 * Lyrics on the voice of the very file that plays. Nobody else's times are made for it: it may begin a little
 * earlier, or come from a video with a long start. So each song is listened to once (a few seconds, beside the
 * page), what was heard is kept on this PC, and its lines and words are put where they're sung (hear.js).
 */
import { fileOf } from "./files.js";

const RATE = 22050, KEEP = 500;
const box = () => caches.open("nm-heard");
/** (A new number here when the listener learns something new.) */
const at = (id) => `https://nortch.local/heard/1/${id}`;

let worker = null, n = 0;
const waits = new Map();
function ask(what, move = []) {
  if (!worker) {
    worker = new Worker(new URL("./ears.work.js", import.meta.url), { type: "module" });
    const end = (why) => { worker?.terminate(); worker = null; for (const w of waits.values()) w[1](new Error(why)); waits.clear(); };
    worker.onmessage = ({ data }) => { const w = waits.get(data.n); waits.delete(data.n); if (data.bad) w?.[1](new Error(data.bad)); else w?.[0](data.got); };
    worker.onerror = (e) => end(e.message || "the listener stopped");
  }
  return new Promise((ok, no) => { waits.set(++n, [ok, no]); worker.postMessage({ n, ...what }, move); });
}

const busy = new Map();
/** What's heard in this song: known from before, or listened to now. */
export function heard(song) {
  if (busy.has(song.id)) return busy.get(song.id);
  const job = (async () => {
    const c = await box(), have = await c.match(at(song.id));
    if (have) return new Int8Array(await have.arrayBuffer());
    if (song.ms > 15 * 60000) throw new Error("too long");
    const all = await new OfflineAudioContext(2, 1, RATE).decodeAudioData(await (await fileOf(song)).arrayBuffer());
    const l = all.getChannelData(0).slice(), r = all.numberOfChannels > 1 ? all.getChannelData(1).slice() : l.slice();
    const y = await ask({ l, r, rate: all.sampleRate }, [l.buffer, r.buffer]);
    await c.put(at(song.id), new Response(y.slice()));
    const old = await c.keys();
    for (const k of old.slice(0, Math.max(0, old.length - KEEP))) await c.delete(k);
    return y;
  })();
  busy.set(song.id, job);
  const done = () => busy.delete(song.id);
  job.then(done, done);
  return job;
}

const known = new Map();
const keyOf = (song, lines, how, diff, late) => JSON.stringify([song.id, how, Math.round(diff), late, lines.map((l) => [l.t, l.text])]);
/** The lines on the voice (see fit() in hear.js), when that's been done already. */
export const placed = (song, lines, how, diff = 0, late = 0) => known.get(keyOf(song, lines, how, diff, late));
export async function place(song, lines, how, diff = 0, late = 0) {
  const key = keyOf(song, lines, how, diff, late);
  if (!known.has(key)) {
    const got = await ask({ heard: await heard(song), lines, how, diff, late });
    known.set(key, got);
    while (known.size > 8) known.delete(known.keys().next().value);
  }
  return known.get(key);
}
