/*
 * When the beats of a song fall, and how loud it is meanwhile: what the figure dances to. The whole
 * song is listened to once, beside the player (its own sound isn't touched), so every beat is known
 * to the millisecond before it's heard. (Android listens while it plays: play/Beat.kt.)
 */
const RATE = 8000;
/** Mono sound (-1 to 1) -> { ms: how long a part is, low, all: 0 to 1 for each part, hit: how strong a beat falls in it, or 0, drive: how much it pushes }. */
export function beats(x, rate = RATE) {
  const size = Math.round(rate / 43), n = Math.floor(x.length / size), ms = (size * 1000) / rate, k = (2 * Math.PI * 130) / rate;
  const low = new Float32Array(n), all = new Float32Array(n), hit = new Float32Array(n);
  let bass = 0, deep = 0, was = 0, mean = 0, top = 0.02, topAll = 0.05, last = -1000, sum = 0;
  for (let p = 0; p < n; p++) {
    let l = 0, a = 0;
    for (let i = p * size, e = i + size; i < e; i++) { const v = x[i]; bass += (v - bass) * k; deep += (bass - deep) * k; l += deep * deep; a += v * v; }
    l = Math.sqrt(l / size); a = Math.sqrt(a / size);
    top = Math.max(top * 0.9992, l, 0.012); topAll = Math.max(topAll * 0.9992, a, 0.03);
    mean += (l - mean) * 0.045;
    const rise = l - was, at = p * ms;
    was = l;
    if (rise > 0.13 * top && l > mean * 1.18 && at - last > 265) { last = at; hit[p] = Math.min(1, Math.max(0.4, 0.45 + (0.55 * rise) / (0.6 * top))); sum += hit[p]; }
    low[p] = Math.min(1, l / top); all[p] = Math.min(1, a / topAll);
  }
  return { ms, low, all, hit, drive: n ? (sum * 1000) / (n * ms) : 0 };
}

const known = new Map();
/** The beats of a song, when they're known: null until then, and for one that can't be read. */
export const beatsOf = (id) => known.get(id)?.beats || null;
/** Listens to it, once. `done` when something new is known. */
export async function listen(song, done) {
  if (!song || known.has(song.id) || song.ms > 15 * 60000) return;
  const k = { beats: null };
  known.set(song.id, k);
  while (known.size > 6) known.delete(known.keys().next().value);
  try {
    const { fileOf } = await import("./files.js");
    const all = await new OfflineAudioContext(1, 1, RATE).decodeAudioData(await (await fileOf(song)).arrayBuffer());
    const x = all.getChannelData(0), y = all.numberOfChannels > 1 ? all.getChannelData(1) : null;
    if (y) for (let i = 0; i < x.length; i++) x[i] = (x[i] + y[i]) / 2;
    k.beats = beats(x, all.sampleRate);
    done?.();
  } catch (e) { console.warn("beat", e); setTimeout(() => known.get(song.id) === k && known.delete(song.id), 20000); }
}

/** What's heard at `t` (ms) in the song, since the last look: { low, all, hit, there }. */
export function ear() {
  const x = { low: 0, all: 0, hit: 0, there: false };
  let seen = -1, of = null;
  return (b, t) => {
    x.hit = 0;
    x.there = !!b;
    if (!b) { x.low *= 0.9; x.all *= 0.9; return x; }
    const i = Math.min(b.hit.length - 1, Math.floor(t / b.ms));
    // (Somewhere else in the song, or another one: what was between isn't danced.)
    if (of !== b || i < seen || i - seen > 20) { of = b; seen = i - 1; }
    while (seen < i) { seen++; x.hit = Math.max(x.hit, b.hit[seen]); x.low += (b.low[seen] - x.low) * 0.6; x.all += (b.all[seen] - x.all) * 0.5; }
    return x;
  };
}
