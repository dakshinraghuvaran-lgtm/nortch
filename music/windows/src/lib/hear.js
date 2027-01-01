/*
 * Lyrics that fit this very file: a tiny listener hears when somebody sings, when a word begins and
 * what kind of sound it is; then all lines move to where they fit best, and every line and word is put on the
 * voice. Only sums: who calls them is ears.js. (Android does the same: play/Hear.kt. How the listener was
 * taught, and how well it does: music/ears/README.md.)
 */
export const HOP = 20; // ms
const clip = (v, a, b) => (v < a ? a : v > b ? b : v);
const MID = 40, SIDE = 10, ALL = MID + SIDE, LO = 80, HI = 7600;

/* ---------- what's heard ---------- */

const hz = (m) => 700 * (10 ** (m / 2595) - 1), mel = (f) => 2595 * Math.log10(1 + f / 700);
function bank(rate, n, k) {
  const e = Array.from({ length: k + 2 }, (_, i) => hz(mel(LO) + ((mel(HI) - mel(LO)) * i) / (k + 1))), out = [];
  for (let i = 0; i < k; i++) {
    const [a, b, c] = e.slice(i, i + 3);
    let from = -1, w = [], sum = 0, near = 0;
    for (let j = 0; j <= n / 2; j++) {
      const f = (j * rate) / n, v = Math.max(0, Math.min((f - a) / (b - a), (c - f) / (c - b)));
      if (Math.abs(f - b) < Math.abs((near * rate) / n - b)) near = j;
      if (v > 0) { if (from < 0) from = j; w.push(v); sum += v; } else if (from >= 0) break;
    }
    if (sum < 1e-9) { from = near; w = [1]; sum = 1; }
    out.push({ from, w: Float64Array.from(w, (v) => v / sum) });
  }
  return out;
}
function turner(n) {
  const cos = new Float64Array(n / 2), sin = new Float64Array(n / 2), rev = new Uint32Array(n), bits = Math.log2(n);
  for (let i = 0; i < n / 2; i++) { cos[i] = Math.cos((2 * Math.PI * i) / n); sin[i] = Math.sin((2 * Math.PI * i) / n); }
  for (let i = 0; i < n; i++) { let r = 0; for (let b = 0; b < bits; b++) if (i & (1 << b)) r |= 1 << (bits - 1 - b); rev[i] = r; }
  return (re, im) => {
    for (let i = 0; i < n; i++) { const j = rev[i]; if (j > i) { let t = re[i]; re[i] = re[j]; re[j] = t; t = im[i]; im[i] = im[j]; im[j] = t; } }
    for (let s = 2; s <= n; s *= 2) {
      const h = s / 2, q = n / s;
      for (let a = 0; a < n; a += s) for (let k = 0, w = 0; k < h; k++, w += q) {
        const i = a + k, j = i + h, x = re[j] * cos[w] + im[j] * sin[w], y = im[j] * cos[w] - re[j] * sin[w];
        re[j] = re[i] - x; im[j] = im[i] - y; re[i] += x; im[i] += y;
      }
    }
  };
}
/** Two channels of sound (-1 to 1; the same twice for mono) -> 50 numbers for every 20 ms. */
export function features(l, r, rate) {
  const hop = Math.round(rate * 0.02), win = Math.round(rate * 0.04), n = rate > 24000 ? 2048 : 1024, T = Math.floor(l.length / hop), half = win >> 1;
  const w = Float64Array.from({ length: win }, (_, i) => 0.5 - 0.5 * Math.cos((2 * Math.PI * i) / win)), sum = w.reduce((a, b) => a + b, 0);
  const bm = bank(rate, n, MID), bs = bank(rate, n, SIDE), turn = turner(n), re = new Float64Array(n), im = new Float64Array(n), pm = new Float64Array(n / 2 + 1), ps = new Float64Array(n / 2 + 1), out = new Float32Array(T * ALL);
  for (let t = 0; t < T; t++) {
    re.fill(0); im.fill(0);
    for (let i = 0, p = t * hop - half; i < win; i++, p++) if (p >= 0 && p < l.length) { const g = w[i] / sum; re[i] = (l[p] + r[p]) * g; im[i] = (l[p] - r[p]) * g; }
    turn(re, im);
    // (Both at once: the middle went in as real numbers, the sides as imaginary ones.)
    for (let k = 0; k <= n / 2; k++) {
      const j = (n - k) % n, a = (re[k] + re[j]) / 2, b = (im[k] - im[j]) / 2, c = (im[k] + im[j]) / 2, d = (re[j] - re[k]) / 2;
      pm[k] = a * a + b * b; ps[k] = c * c + d * d;
    }
    const put = (bank, p, at) => bank.forEach((b, i) => { let v = 0; for (let k = 0; k < b.w.length; k++) v += b.w[k] * p[b.from + k]; out[t * ALL + at + i] = Math.log(v + 1e-8); });
    put(bm, pm, 0); put(bs, ps, MID);
  }
  return out;
}
/** Loud or soft, bright or dull: all songs come out alike. */
export function even(x) {
  const T = x.length / ALL, mean = new Float64Array(T);
  for (let t = 0; t < T; t++) { let s = 0; for (let i = 0; i < MID; i++) s += x[t * ALL + i]; mean[t] = s / MID; }
  const sorted = mean.slice().sort(), q = (T - 1) * 0.9, a = Math.floor(q), floor = sorted[a] + (sorted[Math.min(T - 1, a + 1)] - sorted[a]) * (q - a) - 9, mu = new Float64Array(ALL);
  for (let t = 0; t < T; t++) for (let i = 0; i < ALL; i++) { const k = t * ALL + i; if (x[k] < floor) x[k] = floor; mu[i] += x[k] / T; }
  let mid = 0;
  for (let i = 0; i < MID; i++) mid += mu[i] / MID;
  mu.fill(mid, MID);
  for (let t = 0; t < T; t++) for (let i = 0; i < ALL; i++) x[t * ALL + i] = (x[t * ALL + i] - mu[i]) / 3;
  return x;
}

/* ---------- the listener ---------- */

const WIDE = 5, STEPS = [1, 2, 4, 8, 16];
/** Its numbers, as they're kept: for every layer and what comes out of it, how large, then small whole numbers. */
export function learned(bytes, H = 32) {
  const v = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength), layers = [];
  let p = 0;
  for (const [k, c, h] of [...STEPS.map((_, i) => [WIDE, i ? H : ALL, H]), [1, H, 9]]) {
    const w = new Float32Array(k * c * h), b = new Float32Array(h), by = new Float32Array(h);
    for (let o = 0; o < h; o++) { by[o] = v.getFloat32(p, true); b[o] = v.getFloat32(p + 4, true); p += 8; }
    for (let i = 0; i < w.length; i++) w[i] = v.getInt8(p++) * by[i % h];
    layers.push({ k, c, h, w, b });
  }
  return layers;
}
/** For every 20 ms, 9 numbers: how sure it is that somebody sings, that a word begins (0: it could be either), and what kind of sound it is. Small enough to keep: a byte for each. */
export function listen(x, layers) {
  const T = x.length / ALL;
  let y = x;
  layers.forEach(({ k, c, h, w, b }, i) => {
    const d = STEPS[i] || 1, mid = k >> 1, out = new Float32Array(T * h);
    for (let t = 0; t < T; t++) {
      const o = t * h;
      for (let n = 0; n < h; n++) out[o + n] = b[n];
      for (let j = 0; j < k; j++) {
        const s = t + (j - mid) * d;
        if (s < 0 || s >= T) continue;
        for (let m = 0, q = s * c, r = j * c * h; m < c; m++, q++, r += h) { const v = y[q]; if (v !== 0) for (let n = 0; n < h; n++) out[o + n] += v * w[r + n]; }
      }
      if (i < STEPS.length) for (let n = 0; n < h; n++) out[o + n] = Math.max(0, out[o + n]) + (i ? y[o + n] : 0);
    }
    y = out;
  });
  return Int8Array.from(y, (v) => clip(Math.round(v * 8), -127, 127));
}

/* ---------- what a word sounds like ---------- */

// 0 a  1 e i y  2 o u  3 s z sh ch j x  4 p t k b d g  5 m n l r v w  6 h f  7 could be anything
const KINDS = ["aая", "eiyеэиыіє", "ouоуюё", "szxjSсзшщжчц", "ptkbdgcqптkбдгкD", "mnlrvwмнлрв", "hfхф"], OF = new Map(KINDS.flatMap((g, i) => [...g].map((c) => [c, i])));
/** Tamil, Hindi, Telugu and the others next to them: their letters are all in the same order. */
function indic(w) {
  const o = [], V = { 5: [0], 6: [0], 7: [1], 8: [1], 9: [2], 10: [2], 14: [1], 15: [1], 16: [0, 1], 18: [2], 19: [2], 20: [0, 2], 62: [0], 63: [1], 64: [1], 65: [2], 66: [2], 70: [1], 71: [1], 72: [0, 1], 74: [2], 75: [2], 76: [0, 2] };
  let open = false;
  for (const ch of w) {
    const c = ch.codePointAt(0);
    if (c < 0x900 || c > 0xd7f) { if (open) o.push(0); open = false; o.push(...latin(ch)); continue; }
    const x = c & 127;
    if (x >= 21 && x <= 57) { if (open) o.push(0); open = true; const r = x < 36 ? (x - 21) % 5 : x < 41 ? x - 36 : x === 41 ? 4 : x < 47 ? x - 42 : -1; o.push(x === 47 ? 1 : x >= 54 && x <= 56 ? 3 : x === 57 ? 6 : r === 4 || x > 47 ? 5 : x >= 26 && x <= 29 ? 3 : 4); }
    else if (x === 77) open = false;
    else if (V[x]) { open = false; o.push(...V[x]); }
    else if (x === 2) { if (open) o.push(0); open = false; o.push(5); }
  }
  if (open) o.push(0);
  return o;
}
function latin(w) {
  w = w.toLowerCase().replace(/ß/g, "ss").replace(/œ/g, "oe").replace(/æ/g, "ae").normalize("NFD").replace(/[^\p{L}]/gu, "");
  w = w.replace(/tch|sch|ch|sh|th(?=s)/g, "S").replace(/th/g, "D").replace(/ph/g, "f").replace(/qu/g, "k").replace(/ck/g, "k").replace(/c(?=[eiy])/g, "s").replace(/ng$/, "n");
  return [...w].map((c) => OF.get(c) ?? 7);
}
/** The sounds of a word, one after the other. */
export function sounds(w) { const o = (/[\u0900-\u0d7f]/.test(w) ? indic(w) : latin(w)).filter((k, i, a) => k !== a[i - 1]); return o.length ? o : [7]; }

/* ---------- where they belong ---------- */

export const P = { wC: 0.35, wV: 0.057, wO: 1.47, rest: 0.25, gap: 9.7, sl: 0.24, wl: 3.9, cap: 120, near: 0.05, W: 1.2, v: 4, lead: -0.055, stay: 0.03 };
/** For words that have no times at all: anywhere within half a minute of a guess. */
export const FREE = { ...P, wC: 0.31, wV: 0.056, wO: 0.9, rest: 0.2, gap: 5, wl: 0, near: 0, W: 35, v: 3, stay: 0.013 };
/** What the listener said (from listen), ready for the sums. */
export function ready(y) {
  const T = y.length / 9, V = new Float32Array(T), O = new Float32Array(T), S = Array.from({ length: 8 }, () => new Float32Array(T)), usual = new Float64Array(7);
  const mid = (a) => Float64Array.from(a).sort()[T >> 1] || 0, p = new Float64Array(7);
  let all = 0;
  for (let t = 0; t < T; t++) {
    let top = -1e9, sum = 0;
    for (let k = 0; k < 7; k++) top = Math.max(top, y[t * 9 + 2 + k] / 8);
    for (let k = 0; k < 7; k++) sum += p[k] = Math.exp(y[t * 9 + 2 + k] / 8 - top);
    const g = 1 / (1 + Math.exp(-y[t * 9] / 8));
    for (let k = 0; k < 7; k++) { p[k] = Math.max(p[k] / sum, 0.003); S[k][t] = Math.log(p[k]); usual[k] += p[k] * g; }
    all += g;
  }
  const mv = 0.3 * mid(V.map((_, t) => y[t * 9] / 8));
  for (let t = 0; t < T; t++) { V[t] = clip(y[t * 9] / 8 - mv, -5, 5); O[t] = clip(y[t * 9 + 1] / 8, -5, 3); for (let k = 0; k < 7; k++) S[k][t] -= Math.log(usual[k] / all + 1e-3); }
  const mo = mid(O);
  for (let t = 0; t < T; t++) O[t] -= mo;
  return { T, V, O, S };
}
/** The states a song goes through: for each line a rest before it, then the sounds of its words, with a breath between two words if there is one. */
export function plan(words, p = P) {
  const kind = [], line = [], head = []; // kind: 0-7 a sound, 8 a rest, 9 a breath (may be left out); head: 1 a line begins, 2 a word begins
  words.forEach((ws, i) => {
    kind.push(8); line.push(i); head.push(0);
    ws.forEach((w, k) => {
      if (k) { kind.push(9); line.push(i); head.push(0); }
      w.forEach((s, j) => { for (let n = s < 3 || s === 7 ? p.v : 1; n > 0; n--) { kind.push(s); line.push(i); head.push(j || n < (s < 3 || s === 7 ? p.v : 1) ? 0 : k ? 2 : 1); } });
    });
  });
  kind.push(8); line.push(words.length); head.push(0);
  return { kind: Uint8Array.from(kind), line: Uint16Array.from(line), head: Uint8Array.from(head) };
}
/**
 * starts: when the lines begin (ms), words: their words' sounds (or what plan() made of them). -> { at: when each word
 * of each line begins (ms), score }: the best way through all of it, with every line near where it was.
 */
export function align(h, starts, words, p = P, way = plan(words, p), only = false) {
  const { T, V, O, S } = h, { kind, line, head } = way, N = starts.length, W = Math.round((p.W * 1000) / HOP), fr = (ms) => Math.round(ms / HOP), n = kind.length;
  const ends = (i) => (i + 1 < N ? fr(starts[i + 1]) : Math.min(T - 1, fr(starts[i]) + 500));
  const back = only ? null : new Array(n), from = new Int32Array(n);
  let a1 = 0, s1 = null, a2 = 0, s2 = null; // the state before, and the one before that
  for (let s = 0; s < n; s++) {
    const k = kind[s], i = line[s];
    let a = k === 8 ? (i ? fr(starts[i - 1]) - W : Math.max(0, fr(starts[0]) - W - 100)) : fr(starts[i]) - W, b = k === 8 ? (i < N ? fr(starts[i]) + W : T - 1) : ends(i) + W;
    if (k === 8 && i === N) b = Math.min(T - 1, ends(N - 1) + W + 50);
    if (head[s] === 1) b = Math.min(b, fr(starts[i]) + W);
    a = clip(a, 0, T - 2); b = clip(b, a + 1, T - 1);
    const now = new Float32Array(b - a + 1), bk = only ? null : new Uint8Array(b - a + 1), E = k < 8 ? S[k] : null, skip = s > 1 && kind[s - 1] >= 8;
    const stay = k < 8 && k > 2 && k !== 7 ? p.stay : 0;
    let was = -1e12;
    for (let t = a; t <= b; t++) {
      let v = was - stay, c = 0;
      if (s === 0) v = t === a ? 0 : was;
      else {
        let x = t - 1 - a1, y = x >= 0 && x < s1.length ? s1[x] : -1e12, z = 1;
        if (skip) { x = t - 1 - a2; const y2 = x >= 0 && x < s2.length ? s2[x] : -1e12; if (y2 >= y) { y = y2; z = 2; } }
        if (k === 9) y -= p.gap;
        else if (head[s]) { y += p.wO * O[t]; if (head[s] === 1) { const d = (t * HOP - starts[i]) / 1000 - p.lead, q = d / p.sl; y -= p.wl * Math.min(p.cap, (q * q) / 2) + p.near * Math.abs(q); } }
        if (y > v) { v = y; c = z; }
      }
      v += k >= 8 ? -p.wV * V[t] + p.rest : p.wV * V[t] + p.wC * E[t];
      now[t - a] = was = v;
      if (bk) bk[t - a] = c;
    }
    if (back) back[s] = bk;
    from[s] = a; a2 = a1; s2 = s1; a1 = a; s1 = now;
  }
  let j = s1.length - 1, s = n - 1;
  if (s2) for (let q = 0; q < s1.length; q++) if (s1[q] > s1[j]) j = q;
  const score = s1[j];
  if (only) return { score };
  const flat = [];
  let t = from[s] + j;
  while (s >= 0 && t >= 0) { const c = back[s][t - from[s]]; if (c === 0) { if (s === 0 || t === from[s]) break; t--; continue; } if (head[s]) flat.push(t * HOP); s -= c; t--; }
  flat.reverse();
  let q = 0;
  return { at: words.map((ws) => ws.map(() => flat[q++])), score };
}

/* ---------- all of them together ---------- */

/** For finding how far all lines are off: a little other weights do best. */
const SHIFT = { ...P, wC: 0.33, wV: 0.14, wO: 1.35, rest: 0.15, gap: 3.5, v: 3, lead: -0.05, stay: 0 }, ROUGH = { W: 0.7, sl: 0.5, wl: 0.6, near: 0, cap: 4 }, CLOSE = { W: 0.5, sl: 0.25, wl: 1.5, near: 0.05, cap: 6 };
/**
 * How much later (ms) all lines belong: tried all over [from, to], then closer where it fits best.
 * -> { list: [{ d, score }], the best first, here: the one where they are now }. Scores are per word.
 */
export function shiftOf(h, starts, words, from, to, p = SHIFT) {
  const way = plan(words, p), n = words.reduce((a, w) => a + w.length, 0);
  const tries = (q) => { const seen = new Map(); return (d) => { d = Math.round(d / 20) * 20; if (!seen.has(d)) seen.set(d, align(h, starts.map((s) => s + d), words, q, way, true).score / n); return { d, score: seen.get(d) }; }; };
  const rough = tries({ ...p, ...ROUGH }), close = tries({ ...p, ...CLOSE }), better = (a, b) => (b.score > a.score ? b : a);
  const all = [];
  for (let d = Math.ceil(from / 400) * 400; d <= to; d += 400) all.push(rough(d));
  all.sort((a, b) => b.score - a.score);
  const top = [];
  for (const x of all) { if (top.every((y) => Math.abs(y.d - x.d) > 900)) top.push(x); if (top.length === 3) break; }
  const fine = (d) => {
    let x = close(d);
    for (const k of [-500, -400, -300, -200, -100, 100, 200, 300, 400, 500]) x = better(x, close(d + k));
    for (const k of [60, 20]) { const c = x.d; x = better(better(x, close(c - k)), close(c + k)); }
    return x;
  };
  return { list: top.map((x) => fine(x.d)).sort((a, b) => b.score - a.score), here: fine(0), here0: close(0).score };
}

/**
 * The lines of a song ({ t, text, ws: when each word starts, if that's known }) on the voice in its file.
 * how: "timed": they have times, maybe a little off, or from a file that begins elsewhere ([diff]: how much longer
 * (ms) this file is than the song they were made for, if that's known); "far": from a longer or shorter version, which may
 * be sung differently; "set": somebody put them [late] ms later by hand, so as a whole
 * that's where they are; "free": only words, no times. -> { lines, by: how much later they all are, sure: 0 to 1 } or null.
 */
export function fit(h, lines, how = "timed", diff = 0, late = 0) {
  const at = lines.map((l, i) => i).filter((i) => lines[i].text.trim()), rows = at.map((i) => lines[i]);
  if (rows.length < 4 || h.T < 1000) return null;
  const to = (d) => (l) => ({ ...l, t: Math.max(0, l.t + d), ...(l.ws ? { ws: l.ws.map((t) => Math.max(0, t + d)) } : {}) });
  if (how === "set") {
    // The same as without a hand, but moved by it. (Unless that's somewhere else altogether.)
    let a = fit(h, lines, "timed", diff);
    if (Math.abs(a.by - late) > 1000) { const b = fit(h, lines.map(to(late))); a = { ...b, by: b.by + late }; }
    return { lines: a.lines.map(to(late - a.by)), by: late, sure: 1, how };
  }
  const texts = rows.map((l) => l.text.trim().split(/\s+/)), words = texts.map((w) => w.map(sounds)), n = words.reduce((a, w) => a + w.length, 0);
  let starts = rows.map((l) => l.t), by = 0, sure = 1, trust = 1, out;
  if (how === "far") {
    // The words alone find their places too. Do both ways agree?
    const a = fit(h, lines, "timed", diff), b = fit(h, lines, "free"), same = at.filter((i) => Math.abs(a.lines[i].t - b.lines[i].t) < 700).length / at.length;
    return same < 0.6 ? b : late ? { lines: a.lines.map(to(late - a.by)), by: late, sure: same, how: "set" } : { ...a, sure: same };
  }
  if (how === "free") {
    const guess = (w) => { const k = w.map((l) => l.reduce((a, x) => a + x.length, 3)), all = k.reduce((a, b) => a + b, 0), len = h.T * HOP; let c = 0; return k.map((x) => { const t = len * (0.07 + (0.86 * c) / all); c += x; return t; }); };
    const go = (w) => align(h, guess(w), w, FREE), m = words.length >> 1;
    out = go(words);
    // (Does it fit any better than the same lines in another order?)
    sure = clip((out.score - Math.max(go(words.slice().reverse()).score, go([...words.slice(m), ...words.slice(0, m)]).score)) / n, 0, 1);
  } else {
    // Far off: only when that fits clearly better. A little off: as much as it fits better.
    const { list, here, here0 } = shiftOf(h, starts, words, Math.min(0, diff) - 1600, Math.max(0, diff) + 1600), best = list[0];
    if (best && Math.abs(best.d) > 700 && best.score - here.score >= 0.1) by = best.d - 50;
    else { trust = clip((here.score - here0) / 0.1, 0, 1); by = Math.round((here.d - 50) * trust); }
    starts = starts.map((t) => t + by);
    out = align(h, starts, words);
    // How well were they timed? The better, the less a single line may move.
    const off = out.at.map((w, i) => w[0] - starts[i]), mid = (a) => a.slice().sort((x, y) => x - y)[a.length >> 1], m = mid(off), loose = mid(off.map((d) => Math.abs(d - m)));
    const more = Math.round(m * trust);
    starts = starts.map((t) => t + more);
    out = align(h, starts, words, { ...P, sl: clip(loose / 500, 0.06, 0.3) });
  }
  const res = lines.map((l) => ({ ...l }));
  at.forEach((i, k) => {
    const l = rows[k], w = out.at[k].map((t) => Math.max(0, Math.round(t))), real = l.ws?.length === w.length && w.length > 1;
    // (Words that were timed by somebody keep their pace.)
    res[i].ws = real ? l.ws.map((t) => Math.max(0, t + w[0] - l.t)) : w;
    res[i].t = w[0];
  });
  // What's between them (a rest) goes with the line before it.
  let last = by;
  res.forEach((l, i) => { if (lines[i].text.trim()) last = l.t - lines[i].t; else l.t = Math.max(0, lines[i].t + last); });
  for (let i = 1; i < res.length; i++) if (res[i].t < res[i - 1].t) res[i].t = res[i - 1].t;
  // (By how much they moved as a whole: the one in the middle.)
  by = at.map((i) => res[i].t - lines[i].t).sort((a, b) => a - b)[at.length >> 1];
  return { lines: res, by, sure, how };
}
