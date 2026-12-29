/*
 * What plays, and what comes after it.
 *   order  the songs of the list being played, in playing order (shuffled or not)
 *   i      where in it we are
 *   extra  songs put in the queue by hand: they go first
 *   like   the first song the app added by itself, after the list was over
 *   now    the song playing (one from `extra` isn't at order[i])
 */
export const empty = { order: [], source: [], i: 0, extra: [], now: null, shuffle: false, repeat: "off", from: null, like: null };

export function mix(ids, rnd = Math.random) {
  const a = [...ids];
  for (let i = a.length - 1; i > 0; i--) {
    const j = Math.floor(rnd() * (i + 1));
    [a[i], a[j]] = [a[j], a[i]];
  }
  return a;
}

/** Play `ids` from song `start` (none: the first, or a random one when shuffling). */
export function begin(q, ids, start, from, rnd = Math.random) {
  if (!ids.length) return q;
  let order = ids;
  let i = Math.max(0, ids.indexOf(start));
  if (q.shuffle) {
    const first = start ?? ids[Math.floor(rnd() * ids.length)];
    order = [first, ...mix(ids.filter((x) => x !== first), rnd)];
    i = 0;
  }
  return { ...q, source: ids, order, i, now: order[i], from: from ?? null, like: null };
}

/** The song after this one; null at the end. `auto`: the song ended by itself (repeat one). */
export function peek(q, auto = false) {
  if (!q.now) return null;
  if (auto && q.repeat === "one") return q.now;
  if (q.extra.length) return q.extra[0];
  if (q.i + 1 < q.order.length) return q.order[q.i + 1];
  return q.repeat !== "off" && q.order.length ? q.order[0] : null;
}

export function next(q, auto = false) {
  const id = peek(q, auto);
  if (!id) return { ...q, now: null };
  if (auto && q.repeat === "one") return q;
  if (q.extra.length) return { ...q, now: id, extra: q.extra.slice(1) };
  return { ...q, now: id, i: q.i + 1 < q.order.length ? q.i + 1 : 0 };
}

export function back(q) {
  // Coming from a song put in by hand: back to where the list was.
  if (q.now !== q.order[q.i] && q.order.length) return { ...q, now: q.order[q.i] };
  const i = q.i > 0 ? q.i - 1 : q.repeat !== "off" ? q.order.length - 1 : 0;
  return { ...q, i, now: q.order[i] ?? q.now };
}

export function setShuffle(q, on, rnd = Math.random) {
  if (on === q.shuffle) return q;
  const here = q.order[q.i];
  if (!q.order.length) return { ...q, shuffle: on };
  if (on) return { ...q, shuffle: true, order: [here, ...mix(q.source.filter((x) => x !== here), rnd)], i: 0 };
  return { ...q, shuffle: false, order: q.source, i: Math.max(0, q.source.indexOf(here)) };
}

/** What's coming, in one row: the ones put in by hand, then the rest of the list. `move` and `drop` count in it. */
export const upcoming = (q) => [...q.extra, ...q.order.slice(q.i + 1)];

/** The song at place `a` goes to place `b`. Among the ones put in by hand it's one of them, else it's part of the list. */
export function move(q, a, b) {
  const all = upcoming(q), mine = a < q.extra.length;
  if (a === b || Math.min(a, b) < 0 || Math.max(a, b) >= all.length) return q;
  const [id] = all.splice(a, 1), n = q.extra.length - mine;
  all.splice(b, 0, id);
  // (Right between the two, it stays what it was.)
  const by = n + (b < n || (b === n && mine)), order = [...q.order.slice(0, q.i + 1), ...all.slice(by)];
  return { ...q, extra: all.slice(0, by), order, source: !q.shuffle ? order : q.source.includes(id) || by > n ? q.source : [...q.source, id] };
}

/** The song at place `k` isn't played after all. */
export function drop(q, k) {
  const n = q.extra.length, at = q.i + 1 + k - n;
  if (k < n) return { ...q, extra: q.extra.filter((_, j) => j !== k) };
  if (!(at in q.order)) return q;
  const order = q.order.filter((_, j) => j !== at), j = q.source.lastIndexOf(q.order[at]);
  return { ...q, order, source: q.shuffle ? q.source.filter((_, x) => x !== j) : order };
}

/** Songs that were removed from the library leave the queue too. */
export function without(q, exists) {
  if ([...q.order, ...q.source, ...q.extra].every(exists)) return q;
  const before = q.order.slice(0, q.i).filter(exists).length;
  return { ...q, order: q.order.filter(exists), source: q.source.filter(exists), extra: q.extra.filter(exists), i: Math.min(before, Math.max(0, q.order.filter(exists).length - 1)) };
}
