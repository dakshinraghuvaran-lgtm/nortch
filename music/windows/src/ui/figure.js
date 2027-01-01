/*
 * The face with a body: (  ) for a head and for a body, two arms, two legs, hands that can do things.
 * All of it hangs on springs, and every beat of the song gives it the next place to be.
 * (Android: ui/Alive.kt, ui/Body.kt and what's around it in ui/Dance.kt. The numbers are the same.)
 */
const { PI, abs, min, max, sin, cos, sqrt, hypot, atan2, random, floor } = Math;
const clip = (v, a, b) => min(b, max(a, v));
const mix = (a, b, t) => a + (b - a) * t;

/* ---------------- where everything is ---------------- */

// An arm is a line from the shoulder, bent by two points, to the hand. Then the feet, the hip, the
// head, and how far it's off the ground.
const LA = 0, RA = 6, LF = 12, RF = 14, HIP = 16, LEAN = 18, NOD = 19, HX = 20, HY = 21, HOP = 22, MANY = 23;
/** Where the ground is, and how far from each other two stand. */
export const FLOOR = 152, APART = 192;

/** An arm on the right; the other one is its mirror. */
const DOWN = [42, 70, 50, 92, 43, 110], HIPS = [62, 62, 66, 92, 31, 95], UP = [72, 62, 112, 34, 106, -30], HIGH = [78, 58, 124, 10, 92, -66], OUT = [54, 70, 92, 72, 122, 48];
const FIST = [60, 78, 72, 96, 48, 66], FLEX = [70, 74, 118, 76, 98, 24], CROWN = [122, 46, 104, -118, 5, -60], CHEEK = [60, 80, 88, 64, 63, 27], SELF = [60, 74, 46, 100, -17, 76];
/** Folded: one arm lies on the other, its hand on the other's sleeve. */
const OVER = [64, 78, 46, 108, -31, 74], INTO = [64, 78, 50, 100, -14, 91];
const CLAP = [56, 80, 42, 92, 5, 72], MIC = [58, 84, 60, 62, 25, 40], ACROSS = [50, 80, 20, 92, -46, 64], LIPS = [62, 82, 62, 50, 15, 28], GIVE = [58, 70, 92, 58, 124, 22], DAB = [70, 48, 104, 4, 132, -40], FACE = [58, 62, 74, 26, 30, 2];

/** One place of a move: p: the numbers, l and r: what the hands do, face: what the face does meanwhile. */
function st(right, left, r = "m", l = r, { feet = 23, lf = 0, rf = 0, lx = 0, rx = 0, hip = 0, dip = 0, lean = 0, nod = 0, x = 0, y = 0, hop = 0, face = null } = {}) {
  const p = new Float32Array(MANY);
  for (let i = 0; i < 6; i++) { p[LA + i] = i % 2 ? left[i] : -left[i]; p[RA + i] = right[i]; }
  p[LF] = -feet + lx; p[LF + 1] = FLOOR - lf; p[RF] = feet + rx; p[RF + 1] = FLOOR - rf;
  p[HIP] = hip; p[HIP + 1] = dip; p[LEAN] = lean; p[NOD] = nod; p[HX] = x; p[HY] = y; p[HOP] = -hop;
  return { p, l, r, face };
}
function flip(s) {
  const { p } = s, q = Float32Array.from(p);
  for (let i = 0; i < 6; i++) { q[LA + i] = i % 2 ? p[RA + i] : -p[RA + i]; q[RA + i] = i % 2 ? p[LA + i] : -p[LA + i]; }
  q[LF] = -p[RF]; q[LF + 1] = p[RF + 1]; q[RF] = -p[LF]; q[RF + 1] = p[LF + 1];
  for (const i of [HIP, LEAN, NOD, HX]) q[i] = -p[i];
  return { p: q, l: s.r, r: s.l, face: s.face };
}
const REST = st(DOWN, DOWN);
/** One thing to dance: what it does on each beat. */
const move = (name, ...at) => ({ name, at }), twice = (name, a) => move(name, a, flip(a));

const GROOVE = twice("groove", st(FIST, DOWN, "f", "m", { rf: 9, hip: 7, dip: 2, lean: 4, nod: 6, x: 5 }));
const WAVE = move("wave", st(UP, OUT, "o", "o", { hip: 8, lean: 5, nod: 7, x: 5, lf: 8 }), st(OUT, UP, "o", "o", { hip: -8, lean: -5, nod: -7, x: -5, rf: 8 }));
const RAISE = move("raise", st(HIGH, HIGH, "o", "o", { hop: 17, feet: 26, face: "laugh" }), st(FIST, FIST, "f", "f", { dip: 9, feet: 30, y: 5 }));
const DISCO = move("disco", st(DAB, HIPS, "p", "f", { hip: 10, lean: 6, nod: 8, x: 3, lf: 5 }), st(ACROSS, HIPS, "p", "f", { hip: -9, lean: -4, nod: -6, x: -3, dip: 4 }));
const CLAPS = move("clap", st(CLAP, CLAP, "o", "o", { hip: 6, lean: 3, nod: 5, rf: 8 }), st(OUT, OUT, "o", "o", { dip: 3 }), st(CLAP, CLAP, "o", "o", { hip: -6, lean: -3, nod: -5, lf: 8 }), st(OUT, OUT, "o", "o", { dip: 3 }));
const dab = (a, b, s, more) => st(a, b, "f", "f", { feet: 30, lean: s * (9 + more), nod: s * (17 + 1.5 * more), x: -s * (9 + more), y: 7 + more, dip: 5 + more, face: "smirk" });
const DABS = move("dab", dab(DAB, FACE, 1, 0), dab(DAB, FACE, 1, 2), dab(FACE, DAB, -1, 0), dab(FACE, DAB, -1, 2));
const KICK = twice("kick", st(UP, FIST, "f", "f", { rx: 30, rf: 36, hip: -6, lean: -7, nod: -5, hop: 5 }));
/** Arms folded, and a look that says it all. */
const fold = (nod, y, lean) => st(OVER, INTO, "t", "n", { feet: 32, nod, y, lean, face: "smirk" });
const FOLD = move("fold", fold(4, 5, 2), fold(0, -1, 0), fold(-4, 5, -2), fold(0, -1, 0));
const ROCK = move("rock", st(HIGH, UP, "r", "r", { hop: 9, feet: 30, nod: 9, y: 6, face: "fierce" }), st(UP, HIGH, "r", "r", { feet: 34, dip: 8, nod: -7, y: -2, face: "fierce" }));
const FLEXES = move("flex", st(FLEX, FLEX, "f", "f", { feet: 34, dip: 5, y: 3, face: "fierce" }), st(FLEX, FLEX, "f", "f", { feet: 34, y: -3, hop: 4, face: "fierce" }));
const YOU = twice("you", st(GIVE, HIPS, "p", "f", { feet: 30, hip: 6, lean: 5, nod: 9, x: 6, face: "smirk" }));
/** Arms over the head: a heart. */
const HEARTS = move("heart", st(CROWN, CROWN, "n", "n", { hip: 9, lean: 5, nod: 7, x: 6, face: "love" }), st(CROWN, CROWN, "n", "n", { hip: -9, lean: -5, nod: -7, x: -6, face: "love" }));
const CHEEKS = move("cheeks", st(CHEEK, CHEEK, "m", "m", { hip: 7, lean: 5, nod: 9, x: 4, feet: 14, face: "shy" }), st(CHEEK, CHEEK, "m", "m", { hip: -7, lean: -5, nod: -9, x: -4, feet: 14, face: "shy" }));
const FINGER = twice("finger", st(GIVE, HIPS, "h", "f", { hip: 7, lean: 6, nod: 8, x: 4, face: "wink" }));
const KISS = move("kiss", st(LIPS, HIPS, "m", "f", { nod: 4, y: 2, hip: -4, face: "kiss" }), st(GIVE, HIPS, "o", "f", { nod: 8, x: 6, hip: 7, lean: 5, face: "love" }));
const HUGS = move("hugs", st(OUT, OUT, "o", "o", { hip: 5, lean: 3, nod: 4, face: "happy" }), st(SELF, SELF, "t", "t", { hip: -4, lean: -4, nod: -8, y: 4, face: "shy" }));
const SWAY = twice("sway", st(DOWN, DOWN, "m", "m", { hip: 8, lean: 4, nod: 8, x: 6 }));
const SNAP = twice("snap", st(FLEX, DOWN, "p", "m", { hip: 6, lean: 3, nod: 7, x: 4 }));
const SING = move("sing", st(MIC, OUT, "k", "o", { hip: 6, lean: -4, nod: -6 }), st(MIC, UP, "k", "o", { hip: -5, lean: 3, nod: 5, lf: 6 }));
const HELD = move("held", st(SELF, SELF, "t", "t", { hip: 4, lean: 3, nod: 9, y: 5, feet: 15, face: "sad" }), st(SELF, SELF, "t", "t", { hip: -4, lean: -2, nod: 4, y: 5, feet: 15, face: "sad" }));

// For two: the right one is the left one's mirror.
const A = APART / 2;
const hold = (y) => [40, 76, A - 16, y + 8, A - 2, y];
const HANDS = move("hands", st(hold(74), HIPS, "m", "f", { hip: 6, lean: 3, nod: 8, x: 2, face: "happy" }), st(hold(104), HIPS, "m", "f", { hip: -5, lean: -3, nod: -5, x: -3, face: "love" }));
/** Hand in hand, and the outer arms make one big heart around both. */
const ring = [48, 82, A - 16, 104, A - 2, 96], bow = (y) => [172, -12, 78, -216, -A, y];
const HEART = move("one heart", st(ring, bow(-74), "m", "n", { hip: 5, lean: 3, nod: 7, x: 2, face: "love" }), st(ring, bow(-82), "m", "n", { hip: -3, lean: -1, nod: -3, x: -2, y: 2, face: "happy" }));
/** Cheek to cheek, an arm around each other. */
const near = [52, 76, A, 92, A + 22, 84];
const CUDDLE = move("cuddle", st(near, CHEEK, "t", "m", { hip: 9, lean: 5, nod: 12, x: 2, y: 3, face: "shy" }), st(near, CHEEK, "t", "m", { hip: 4, lean: 4, nod: 8, x: 1, face: "love" }));
const FIVE = move("five", st([56, 60, A - 26, 20, A - 3, -30], FIST, "o", "f", { hop: 14, lean: 5, nod: 6, face: "laugh" }), st(FIST, FIST, "f", "f", { dip: 7, y: 4 }));

const SHOWS = { love: [HEARTS, CHEEKS, FINGER, KISS, HUGS, SWAY, SING], fire: [FOLD, ROCK, FLEXES, DABS, YOU, KICK, FOLD], party: [RAISE, WAVE, DISCO, CLAPS, KICK, DABS, GROOVE, SING], calm: [SWAY, SNAP, GROOVE, SING, WAVE, FOLD], sad: [HELD, SWAY, SING] };
const ALONE = { love: [HANDS, HEART, CUDDLE], sad: [HANDS, HEART, CUDDLE], fire: [] }, TOGETHER = [HANDS, FIVE, HEART];
/** What's danced to such a song, by one or by two. */
export const movesOf = (vibe, two) => { const t = two ? ALONE[vibe] || TOGETHER : []; return [...SHOWS[vibe], ...t, ...(t.length > 2 ? t : [])]; };

/* ---------------- how the face can look ---------------- */

// A line of five points: an eye or the mouth. Any of them can turn into any other.
const DOT = [-1.2, 0, -0.6, 0, 0, 0, 0.6, 0, 1.2, 0], GLAD = [-11, 5, -7, -3, 0, -6.5, 7, -3, 11, 5], LOW = [-11, -3, -7, 3.5, 0, 6.5, 7, 3.5, 11, -3], TIGHT = [-9, -9.5, -0.5, -5, 8.5, 0, -0.5, 5, -9, 9.5];
const SMILE = [-10, -2.5, -5.6, 2.8, 0, 4.8, 5.6, 2.8, 10, -2.5], GRIN = [-17, -4, -10, 5, 0, 8.5, 10, 5, 17, -4], CAT = [-13, -3, -6.6, 5, 0, -3, 6.6, 5, 13, -3], SAD = [-10, 5.5, -5.6, 0.4, 0, -1.6, 5.6, 0.4, 10, 5.5], SMALL = [-3, 1, -1.5, 1, 0, 1, 1.5, 1, 3, 1];
const other = (a) => a.map((v, i) => (i % 2 ? v : -v));
const EL = 0, ER = 10, WIDE_L = 20, WIDE_R = 21, MOUTH = 22, THICK = 32, OPEN = 33, LOVE = 34, BLUSH = 35, TILT = 36, Y = 37, BIG = 38, TEAR = 39, ALL = 40;
function pose({ left = DOT, right = other(left), wide = 15, wideR = wide, mouth = SMILE, thick = 5.5, open = 0, love = 0, blush = 0.45, tilt = 0, y = 0, big = 1, tear = 0 } = {}) {
  const p = new Float32Array(ALL);
  p.set(left, EL); p.set(right, ER); p.set(mouth, MOUTH);
  p[WIDE_L] = wide; p[WIDE_R] = wideR; p[THICK] = thick; p[OPEN] = open; p[LOVE] = love; p[BLUSH] = blush; p[TILT] = tilt; p[Y] = y; p[BIG] = big; p[TEAR] = tear;
  return p;
}
const LOOKS = {
  calm: pose(),
  happy: pose({ left: GLAD, wide: 6, mouth: GRIN, blush: 0.8 }),
  laugh: pose({ left: TIGHT, wide: 6, mouth: GRIN, open: 1, blush: 0.9 }),
  love: pose({ love: 1, wide: 0, mouth: GRIN, blush: 1 }),
  shy: pose({ left: LOW, wide: 6, mouth: CAT, blush: 1, tilt: -7, y: 2 }),
  wink: pose({ right: GLAD, wideR: 6, mouth: GRIN, blush: 0.8, tilt: 7 }),
  kiss: pose({ left: GLAD, wide: 6, mouth: SMALL, thick: 9, blush: 1, tilt: 5 }),
  oh: pose({ wide: 21, mouth: SMALL, thick: 12, blush: 0.5, y: -4 }),
  cat: pose({ mouth: CAT, blush: 0.7 }),
  smirk: pose({ left: [-10, 0.5, -5, -1.5, 0, -2, 5, -1.5, 10, 0.5], wide: 8, mouth: [-9, 2.5, -4, 3.4, 1, 2.6, 6, -0.6, 10, -5.5], blush: 0.2 }),
  fierce: pose({ left: [-11, -6.5, -5.5, -3.6, 0, -1, 5, 1.6, 10, 4.4], wide: 8.5, mouth: GRIN, open: 0.45, blush: 0.15 }),
  sad: pose({ wide: 17, mouth: SAD, blush: 0.35, tear: 1, tilt: -4, y: 3 }),
};
const MOOD = { love: "love", fire: "smirk", sad: "sad", calm: "calm" };

/* ---------------- drawing ---------------- */

const heart = new Path2D("M0 9C-15 -1.5 -9 -13 0 -5.5C9 -13 15 -1.5 0 9Z");
const INK = "#17131c", CHEEKS2 = "#ff5c95";
/** A pen for one canvas: lines with round ends, circles, and what's cut out. */
function pen(g) {
  const line = (c, w, cap = "round") => { g.strokeStyle = c; g.lineWidth = w; g.lineCap = cap; g.lineJoin = "round"; };
  return {
    g, line,
    from(x, y) { g.beginPath(); g.moveTo(x, y); },
    draw(c, w, cap) { line(c, w, cap); g.stroke(); },
    dot(c, r, x = 0, y = 0) { g.fillStyle = c; g.beginPath(); g.arc(x, y, max(0, r), 0, 7); g.fill(); },
    oval(c, x, y, w, h) { g.fillStyle = c; g.beginPath(); g.ellipse(x + w / 2, y + h / 2, max(0, w / 2), max(0, h / 2), 0, 0, 7); g.fill(); },
    stick(c, w, x, y, a, b) { g.beginPath(); g.moveTo(x, y); g.lineTo(a, b); line(c, w); g.stroke(); },
    /** In its own place. `turn` in degrees. */
    at(x, y, turn, z, f) { g.save(); g.translate(x, y); if (turn) g.rotate((turn * PI) / 180); if (z !== 1) g.scale(z, z); f(); g.restore(); },
    cut(f) { g.globalCompositeOperation = "destination-out"; f(); g.globalCompositeOperation = "source-over"; },
    faint(a, f) { const was = g.globalAlpha; g.globalAlpha = was * clip(a, 0, 1); f(); g.globalAlpha = was; },
  };
}
const SIDES = [-1, 1];

export class Being {
  now = Float32Array.from(LOOKS.calm); v = new Float32Array(ALL); want = LOOKS.calm; until = 0;
  p = Float32Array.from(REST.p); pv = new Float32Array(MANY); to = REST; move = GROOVE; left = 0; beat = 0; hl = "m"; hr = "m";
  vibe = "party"; two = false; mirror = false; dancing = false; thump = 0; level = 0; voice = 0; rosy = 0; shades = 0; fire = 0; clock = 0; wears = ""; floats = []; shutAt = 0; blink = 1500; shut = 0;

  /** A feeling for a while, then how it was. */
  feel(name, ms, t) { this.want = LOOKS[name]; this.until = t + ms; this.v[BIG] += 2.2; }
  float(what, n, t) { for (let i = 0; i < n; i++) this.floats.push({ what, x: 36 + random() * 34, y: -16, from: t + i * 190, side: random() - 0.3, z: 0.8 + random() * 0.5 }); }
  poke(t) { const p = ["laugh", "love", "wink", "oh", "kiss", "cat"][floor(random() * 6)]; this.feel(p, 1100, t); this.v[Y] += 130; this.float(p === "love" || p === "kiss" ? "h" : "n", p === "love" || p === "kiss" ? 4 : 2, t); }
  rest() { this.to = REST; this.left = this.beat = 0; }
  /** How long it waits between two places, at least (seconds). */
  get slow() { return { love: 0.62, sad: 0.62, calm: 0.5 }[this.vibe] || 0.3; }
  /** A beat falls, this strong. */
  step(s) {
    if (this.left <= 0) {
      const from = movesOf(this.vibe, this.two).filter((m) => m !== this.move);
      this.move = from[floor(random() * from.length)];
      this.beat = 0;
      this.left = this.move.at.length > 2 || ["love", "calm", "sad"].includes(this.vibe) ? 8 : 6;
    }
    this.to = this.move.at[this.beat % this.move.at.length];
    this.beat++; this.left--;
    this.bump(s);
  }
  /** The same as the other one, as in a mirror. */
  same(o, s) { this.move = o.move; this.to = flip(o.to); this.bump(s); }
  bump(s) { this.pv[HY] += 60 * s; if (this.vibe === "party") this.pv[HOP] -= 46 * s; this.v[BIG] += 0.9 * s; this.v[Y] += 50 * s; }
  calmly() { return LOOKS[this.dancing ? this.to.face || MOOD[this.vibe] || "happy" : "calm"]; }
  /** (For pictures, and where nothing moves: there at once.) */
  be(name, k, vibe, dancing = true) {
    this.vibe = vibe; this.dancing = dancing;
    const m = movesOf(vibe, this.two).find((x) => x.name === name) || SWAY, at = dancing ? m.at[k % m.at.length] : REST;
    this.to = this.mirror ? flip(at) : at; this.p.set(this.to.p); this.hl = this.to.l; this.hr = this.to.r; this.pv.fill(0);
    this.want = this.calmly(); this.now.set(this.want); this.v.fill(0);
    this.rosy = dancing && vibe === "love" ? 1 : 0; this.fire = dancing && vibe === "fire" ? 1 : 0; this.shades = this.fire && this.to.face === "smirk" ? 1 : 0; this.level = 0.8; this.thump = 0.7;
  }

  /** A moment goes by: dt in seconds, t in ms; e: what's heard; age: how long ago a word was sung. */
  go(dt, t, e, age) {
    this.clock += dt;
    this.thump += ((this.dancing ? e.low : 0) - this.thump) * min(1, dt * 22);
    this.level += ((this.dancing ? e.all : 0) - this.level) * min(1, dt * 14);
    this.voice = this.dancing && age >= 0 && age <= 110 ? min(1, this.voice + dt * 16) : max(this.dancing && age >= 0 && age <= 260 ? 0.35 : 0, this.voice - dt * 5.5);
    const ease = (k, on, q) => { this[k] += ((on ? 1 : 0) - this[k]) * min(1, dt * q); };
    ease("rosy", this.dancing && this.vibe === "love", 4);
    ease("fire", this.dancing && this.vibe === "fire", 3.5);
    ease("shades", this.dancing && this.vibe === "fire" && this.to.face === "smirk", 11);
    if (t >= this.until) this.want = this.calmly();
    if (t >= this.blink) { this.shutAt = t; this.blink = t + 2300 + random() * 2600; }
    this.shut = t - this.shutAt < 190 ? sin(((t - this.shutAt) / 190) * PI) : 0;
    const n = dt > 0.02 ? 3 : dt > 0.012 ? 2 : 1;
    for (let i = 0; i < n; i++) this.spring(dt / n);
    if (this.floats.length) this.floats = this.floats.filter((f) => t - f.from < 1700);
  }
  spring(dt) {
    const { now, v, want, p, pv, to } = this;
    for (let i = 0; i < ALL; i++) {
      // What the whole face does swings; eyes and mouth hurry.
      const s = i === TILT || i === Y || i === BIG, aim = want[i] + (i === OPEN ? max(0, this.voice - want[OPEN]) : 0);
      v[i] += ((s ? 210 : 420) * (aim - now[i]) - (s ? 11 : 34) * v[i]) * dt;
      now[i] += v[i] * dt;
    }
    const soft = this.vibe === "love" || this.vibe === "sad" || this.vibe === "calm";
    for (let i = 0; i < MANY; i++) {
      const k = i < LF ? (soft ? 95 : 210) : i < HIP ? (soft ? 130 : 300) : soft ? 80 : 190, d = i < LF ? (soft ? 14 : 18) : i < HIP ? (soft ? 18 : 25) : soft ? 13 : 16;
      pv[i] += (k * (to.p[i] - p[i]) - d * pv[i]) * dt;
      p[i] += pv[i] * dt;
    }
    if (p[HOP] > 3) { p[HOP] = 3; pv[HOP] = 0; }
    // (A hand changes what it does when it's nearly there.)
    if (this.hl !== to.l && abs(to.p[LA + 4] - p[LA + 4]) + abs(to.p[LA + 5] - p[LA + 5]) < 46) this.hl = to.l;
    if (this.hr !== to.r && abs(to.p[RA + 4] - p[RA + 4]) + abs(to.p[RA + 5] - p[RA + 5]) < 46) this.hr = to.r;
  }
  /** Nothing of it moves any more. */
  still() {
    if (this.dancing || this.floats.length || this.shut > 0.01 || this.rosy > 0.01 || this.fire > 0.01 || this.shades > 0.01) return false;
    for (let i = 0; i < MANY; i++) if (abs(this.to.p[i] - this.p[i]) > 0.15 || abs(this.pv[i]) > 1.2) return false;
    for (let i = 0; i < ALL; i++) if (abs(this.want[i] - this.now[i]) > 0.05 || abs(this.v[i]) > 0.4) return false;
    return true;
  }

  get headX() { return this.p[HX] + this.p[LEAN] * 0.7 + this.p[HIP] * 0.3; }
  get headY() { return this.p[HY] + this.p[HIP + 1] * 0.8; }
  /** Where its mouth is, from the middle of its face. */
  mouth() { return [this.headX, 18 + this.headY + this.now[Y] + this.p[HOP]]; }

  /* ---------------- drawn ---------------- */

  shoulder(s) { const { p } = this; return [s * 23 + p[LEAN] * 0.55 + p[HIP] * 0.25, 62 + p[HIP + 1] * 0.8 + s * p[LEAN] * 0.35]; }
  /** Legs and the body: under everything else. */
  under(q, c) {
    const { g } = q, { p } = this, hx = p[HIP], hy = p[HIP + 1];
    for (const s of SIDES) {
      const i = s < 0 ? LF : RF, ax = hx + s * 11, ay = 99 + hy, bx = p[i], by = p[i + 1];
      // (The shorter the way down, the more the knee is bent.)
      const bend = clip((56 - hypot(bx - ax, by - ay)) * 0.9, 0, 26) + 2.5;
      q.from(ax, ay); g.quadraticCurveTo((ax + bx) / 2 + s * bend, (ay + by) / 2 - bend * 0.15, bx, by - 3); q.draw(c, 7);
      q.stick(c, 10, bx - s, by - 2.5, bx + s * 11, by - 1.5);
    }
    // ( and ), smaller.
    for (const s of SIDES) { const [ax, ay] = this.shoulder(s), bx = hx + s * 18, by = 102 + hy; q.from(ax, ay); g.bezierCurveTo(ax + s * 8, ay + 13, bx + s * 9, by - 13, bx, by); q.draw(c, 7); }
    // Its heart beats with the low notes.
    q.at(((this.shoulder(1)[0] + this.shoulder(-1)[0]) / 2) * 0.6 + hx * 0.4 + 1, 80 + hy, 0, 0.5 + 0.42 * this.thump, () => { g.fillStyle = CHEEKS2; g.fill(heart); });
  }
  /** Arms and hands: over everything else, with a gap around them. */
  over(q, c) {
    const { g } = q, { p } = this;
    for (const s of SIDES) {
      const i = s < 0 ? LA : RA, [ax, ay] = this.shoulder(s), x = [ax, p[i], p[i + 2], p[i + 4]], y = [ay, p[i + 1], p[i + 3], p[i + 5]];
      // (The gap begins a little after the shoulder: there it's one line with the body.)
      const part = ([a, b, d, e]) => { const m = (u, v) => mix(u, v, 0.24), r = m(b, d), w = m(d, e), z = m(r, w); return [m(m(m(a, b), r), z), z, w, e]; };
      const X = part(x), V = part(y);
      q.cut(() => { q.from(X[0], V[0]); g.bezierCurveTo(X[1], V[1], X[2], V[2], X[3], V[3]); q.draw("#000", 14.5, "butt"); });
      q.from(ax, ay); g.bezierCurveTo(x[1], y[1], x[2], y[2], x[3], y[3]); q.draw(c, 7);
      q.at(x[3], y[3], (atan2(y[3] - y[2], x[3] - x[2]) * 180) / PI + 90, 1, () => this.hand(q, s < 0 ? this.hl : this.hr, s, c));
    }
  }
  /** A hand that points up. `s`: -1 is the left one. */
  hand(q, what, s, c) {
    const { g } = q, finger = (deg, long, w = 5, from = 5) => { const a = (deg * PI) / 180, x = sin(a), y = -cos(a); q.stick(c, w, x * from, y * from, x * (from + long), y * (from + long)); };
    if (what === "o") { q.dot(c, 8); for (let f = 0; f < 4; f++) finger(-30 + 20 * f, f % 3 ? 13.5 : 11); finger(-s * 78, 9, 5.4); }
    else if (what === "f") { g.fillStyle = c; g.beginPath(); g.roundRect(-9.5, -11, 19, 18, 7.5); g.fill(); q.cut(() => { for (let f = -1; f < 2; f++) q.stick("#000", 1.7, f * 4.7, -12, f * 4.7, -6.5); }); }
    else if (what === "p") { q.dot(c, 8.5); finger(s * 6, 17, 5.6); finger(-s * 74, 7, 5.2); }
    else if (what === "r") { q.dot(c, 8.8); finger(-27, 15, 5.4); finger(27, 14, 5.4); finger(-s * 84, 7, 5.2); }
    else if (what === "h") { q.dot(c, 8.5); finger(-10, 9, 5.2); finger(16, 9, 5.2); q.at(0, -27, 0, 0.95 + 0.2 * this.thump, () => { g.fillStyle = CHEEKS2; g.fill(heart); }); }
    else if (what === "k") { q.stick(c, 6.5, -s * 3, 12, s * 3, -9); q.dot(c, 8); q.cut(() => q.dot("#000", 11, s * 5, -17)); q.dot(CHEEKS2, 8, s * 5, -17); }
    else if (what === "n") q.dot(c, 5);
    else if (what === "t") q.dot(c, 7);
    else { q.dot(c, 7.5); finger(-s * 62, 6); }
  }
  /** A soft line through five points. */
  soft(q, i, x, y, w, c) {
    if (w < 0.3) return;
    const { now } = this, X = (k) => x + now[i + 2 * k], V = (k) => y + now[i + 2 * k + 1];
    q.from(X(0), V(0));
    for (let k = 0; k < 4; k++) { const a = max(0, k - 1), b = min(4, k + 2); q.g.bezierCurveTo(X(k) + (X(k + 1) - X(a)) / 6, V(k) + (V(k + 1) - V(a)) / 6, X(k + 1) - (X(b) - X(k)) / 6, V(k + 1) - (V(b) - V(k)) / 6, X(k + 1), V(k + 1)); }
    q.draw(c, w);
  }
  eye(q, i, x, y, w, c) {
    const { g } = q, l = clip(this.now[LOVE], 0, 1.3), { shut } = this;
    // (Shut, a dot is a line.)
    if (w > 9 && shut > 0.02) { g.save(); g.translate(x, y); g.scale(1 + 0.35 * shut, 1 - 0.86 * shut); this.soft(q, i, 0, 0, w, c); g.restore(); } else this.soft(q, i, x, y, w, c);
    if (w > 11 && shut < 0.5) q.dot("#ffffffe6", w * 0.15, x - w * 0.16, y - w * 0.2);
    if (l > 0.03) q.at(x, y, 0, l * 1.12 * (1 + 0.08 * sin(this.clock * 17)), () => { g.fillStyle = c; g.fill(heart); });
  }
  head(q, c) {
    const { g } = q, { now, clock } = this;
    g.save();
    g.translate(0, now[Y] + 36); g.rotate((now[TILT] * PI) / 180); g.scale(now[BIG], now[BIG]); g.translate(0, -30);
    for (const s of SIDES) { q.from(s * 62, -39); g.bezierCurveTo(s * 84, -17, s * 84, 17, s * 62, 39); q.draw(c, 7); }
    if (this.rosy > 0.02) for (const s of SIDES) { q.faint(0.3 * this.rosy, () => q.oval(CHEEKS2, s * 45 - 15, 7, 30, 19)); q.faint(0.34 * this.rosy, () => q.oval(CHEEKS2, s * 45 - 10, 10.5, 20, 12)); }
    q.faint(now[BLUSH], () => { for (const s of SIDES) for (const k of [0, 1]) q.stick(CHEEKS2, 4, s * 49 + k * 7 - 3, 13, s * 49 + k * 7 - 7, 20); });
    if (this.shades < 0.6) { this.eye(q, EL, -31, -7, now[WIDE_L], c); this.eye(q, ER, 31, -7, now[WIDE_R], c); }
    const tear = clip(now[TEAR], 0, 1);
    if (tear > 0.05) q.faint(tear, () => { for (const s of SIDES) q.dot("#9fd3ff", 4.2 * tear, s * 34, 9 + 3 * sin(clock * 7 + s)); });
    // The mouth, and how wide it's open.
    const o = clip(now[OPEN], 0, 1.2);
    if (o <= 0.04) this.soft(q, MOUTH, 0, 16, now[THICK], c);
    // (A sad song comes out of a round, small mouth.)
    else if (this.dancing && this.vibe === "sad") { q.oval(c, -8 - 2 * o, 13, 16 + 4 * o, 7 + 15 * o); q.oval(CHEEKS2, -4, 15 + 8 * o, 8, 6 * o); }
    else {
      q.from(-12.5, 13); g.quadraticCurveTo(0, 17, 12.5, 13); g.bezierCurveTo(12.5, 16 + 20 * o, -12.5, 16 + 20 * o, -12.5, 13); g.closePath();
      g.fillStyle = c; g.fill(); q.draw(c, 4);
      if (o > 0.4) q.dot(CHEEKS2, 5 * o, 0, 16 + 9.5 * o);
    }
    this.wear(q, c);
    if (this.shades > 0.02) q.faint(this.shades, () => q.at(0, -7 - 46 * (1 - this.shades), 0, 1, () => {
      for (const s of SIDES) { q.from(s * 7, -11); g.lineTo(s * 57, -14); g.bezierCurveTo(s * 58, 4, s * 49, 14, s * 32, 14); g.bezierCurveTo(s * 15, 14, s * 8, 3, s * 7, -11); g.closePath(); g.fillStyle = "#0b080d"; g.fill(); q.draw(c, 4.6); }
      q.stick(c, 6.5, -10, -10.5, 10, -10.5);
      for (const s of SIDES) { q.stick("#ffffffe6", 3.4, s * 31 - 9, 5, s * 31, -6); q.stick("#ffffffb3", 2.2, s * 31 + 1, 5, s * 31 + 7, -2.5); }
    }));
    g.restore();
  }
  /** What it wears: "" | bow | flower | cat | phones | crown. */
  wear(q, c) {
    const { g } = q, shape = (fill, w, f) => { g.beginPath(); f(); g.fillStyle = fill; g.fill(); if (w) q.draw(c, w); };
    if (this.wears === "bow") q.at(40, -42, 16, 1, () => { for (const s of SIDES) shape(CHEEKS2, 3.6, () => { g.moveTo(0, 0); g.bezierCurveTo(s * 8, -13, s * 24, -15, s * 23, -2); g.bezierCurveTo(s * 24, 13, s * 8, 11, 0, 0); g.closePath(); }); q.dot(c, 5.2); });
    else if (this.wears === "flower") q.at(44, -40, 10, 1, () => { for (let i = 0; i < 5; i++) { const a = (i * 2 * PI) / 5 - PI / 2; q.dot(c, 8.6, cos(a) * 9.5, sin(a) * 9.5); q.dot(CHEEKS2, 6.2, cos(a) * 9.5, sin(a) * 9.5); } q.dot("#ffd36e", 5.6); });
    else if (this.wears === "cat") for (const s of SIDES) q.at(s * 36, -37, s * 14, 1, () => { shape(INK, 5, () => { g.moveTo(-15, 7); g.quadraticCurveTo(-9, -18, s * 3, -21); g.quadraticCurveTo(11, -14, 15, 7); }); shape(CHEEKS2, 0, () => { g.moveTo(-6, 3); g.quadraticCurveTo(-3, -9, s * 2, -11); g.quadraticCurveTo(5, -7, 7, 3); g.closePath(); }); });
    else if (this.wears === "crown") q.at(0, -45, 0, 1, () => { shape("#ffd36e", 4, () => { g.moveTo(-22, 5); for (const [x, y] of [[-25, -15], [-12, -5], [0, -21], [12, -5], [25, -15], [22, 5]]) g.lineTo(x, y); g.closePath(); }); q.dot(CHEEKS2, 3.4, 0, -4); });
    else if (this.wears === "phones") { q.from(-73, -4); g.bezierCurveTo(-70, -60, 70, -60, 73, -4); q.draw(c, 6); for (const s of SIDES) { g.beginPath(); g.roundRect(s * 74 - 9, -12, 18, 33, 8); g.fillStyle = CHEEKS2; g.fill(); q.draw(c, 4); } }
  }
  /** All of it, the middle of its face at 0, 0. */
  draw(q, c, t) {
    const { g } = q;
    g.save(); g.translate(0, this.p[HOP]);
    this.under(q, c);
    g.save(); g.translate(this.headX, this.headY); g.translate(0, 46); g.rotate(((this.p[NOD] * 0.8 + this.p[LEAN] * 0.4) * PI) / 180); g.translate(0, -46); this.head(q, c); g.restore();
    this.over(q, c);
    g.restore();
    // What goes up from it: hearts and notes.
    for (const f of this.floats) {
      const p = (t - f.from) / 1600;
      if (p < 0 || p > 1) continue;
      q.faint(1.5 - 1.5 * p, () => q.at(f.x + f.side * 34 * p + 4 * sin(p * 9), f.y - 46 * p, 0, f.z * min(1, p * 5), () => {
        if (f.what === "h") { g.fillStyle = c; g.fill(heart); } else { q.dot(c, 4.6, -3, 7); q.from(1, 7); g.lineTo(1, -10); g.quadraticCurveTo(8, -8, 9, -1); q.draw(c, 3.2); }
      }));
    }
  }
}

/* ---------------- what's around them ---------------- */

const seeds = (n, k) => Array.from({ length: n }, (_, i) => { const x = sin(i * k + 1.7) * 43758.5453; return x - floor(x); });
const S = seeds(64, 12.9898), HOT = ["#e8322e", "#ff7a22", "#ffd25e", "#190a10"], FADE = [[0.1, 0.75, 0.97], [0.1, 0.75, 0.97], [0.1, 0.75, 0.97], [0.35, 0.8, 0.86]];
const clear = (c, a) => c + floor(clip(a, 0, 1) * 255).toString(16).padStart(2, "0");
/** Flames that stand around it, higher the louder it gets: four skins, one in the other; the last one is dark, so what stands in it is seen. */
export function flames(g, t, power, k, w, low, high) {
  if (k < 0.01) return;
  for (let l = 0; l < 4; l++) {
    const z = [1, 0.9, 0.81, 0.73][l], n = 13, base = low - l * 3;
    const edge = (i) => { const a = i / n; return [(a * 2 - 1) * w * z, base - sin(a * PI) * (base - high) * 0.66 * z]; };
    const [x0, y0] = edge(0);
    g.beginPath(); g.moveTo(x0, y0);
    for (let i = 0; i < n; i++) {
      const [ax, ay] = edge(i), [bx, by] = edge(i + 1), [mx, my] = edge(i + 0.5), r = S[(i * 3 + l * 5) % 40], wide = bx - ax;
      const lick = 0.5 + 0.5 * sin(t * (5.5 + 2.6 * r + l * 1.4) + r * 20) * sin(t * (2.3 + r) + i);
      const tall = w * (0.26 + 0.34 * lick + 0.36 * power) * z * (0.55 + 0.9 * sin(((i + 0.5) / n) * PI)) * k, side = mx * 0.12 + sin(t * 3.1 + i * 1.7) * w * 0.05, tx = mx + side, ty = my - tall;
      // (Each tongue leans and ends in a point.)
      g.bezierCurveTo(ax - wide * 0.25 + side * 0.3, ay - tall * 0.42, tx - side * 0.4 - wide * 0.1, ty + tall * 0.34, tx, ty);
      g.bezierCurveTo(tx + wide * 0.14, ty + tall * 0.42, bx + wide * 0.16, by - tall * 0.3, bx, by);
    }
    g.bezierCurveTo(w * z * 0.7, base + 9, -w * z * 0.7, base + 9, x0, y0);
    g.closePath();
    const f = g.createLinearGradient(0, high - w * 0.62, 0, base);
    FADE[l].forEach((a, i) => f.addColorStop(i / 2, clear(HOT[l], a * k)));
    g.fillStyle = f; g.fill();
  }
}
/** A warm glow with small hearts, sparks over the flames, lamps that turn, or rain. */
export function air(g, how, a, two) {
  const t = a.clock, w = two ? 190 : 112, { rosy: love, thump, fire } = a, q = pen(g);
  const glow = (c, y, r, stops) => { const f = g.createRadialGradient(0, y, 0, 0, y, r); for (const [at, v] of stops) f.addColorStop(at, clear(c, v)); g.fillStyle = f; g.beginPath(); g.arc(0, y, r, 0, 7); g.fill(); };
  q.oval("#00000038", -w * 0.62, FLOOR - 3, w * 1.24, 17);
  if (love > 0.01) {
    glow("#ff6fa5", 30, w * (1.5 + 0.16 * thump), [[0, 0.42 * love], [0.55, 0.16 * love], [1, 0]]);
    for (let i = 0; i < 9; i++) { const k = (t * (0.13 + 0.1 * S[i]) + S[i + 20]) % 1, x = (S[i + 9] * 2 - 1) * w * 1.05 + sin(t * 1.3 + i) * 9; q.faint(sin(k * PI) * 0.75 * love, () => q.at(x, FLOOR - 15 - k * 250, 0, 0.45 + 0.65 * S[i + 30], () => { g.fillStyle = "#ff8db8"; g.fill(heart); })); }
  }
  if (fire > 0.01) {
    glow("#ff6a2b", 60, w * 1.5, [[0, 0.4 * fire], [1, 0]]);
    for (let i = 0; i < 16; i++) { const k = (t * (0.3 + 0.35 * S[i]) + S[i + 20]) % 1, x = (S[i + 9] * 2 - 1) * w * 1.1 + sin(t * 2.3 + i * 2) * 11 * k; q.faint((1 - k) * fire, () => q.dot(`rgb(255 ${floor(mix(224, 90, k))} ${floor(mix(138, 54, k))})`, (1 - k) * (2 + 3 * S[i + 30]), x, FLOOR - 20 - k * 265)); }
  }
  if (how === "party" && a.dancing) for (const i of [0, 1]) {
    const lean = sin(t * 1.15 + i * 2.6) * 84, s = i ? 1 : -1, f = g.createLinearGradient(0, -150, 0, FLOOR);
    f.addColorStop(0, clear(i ? "#8fb8ff" : "#ff7a59", 0.3 + 0.16 * thump)); f.addColorStop(1, clear(i ? "#8fb8ff" : "#ff7a59", 0));
    g.beginPath(); g.moveTo(s * w * 0.95, -150); g.lineTo(s * w * 0.1 + lean - 56, FLOOR + 6); g.lineTo(s * w * 0.1 + lean + 56, FLOOR + 6); g.closePath(); g.fillStyle = f; g.fill();
  }
  if (how === "sad" && a.dancing) for (let i = 0; i < 16; i++) { const k = (t * (0.7 + 0.4 * S[i]) + S[i + 20]) % 1, x = (S[i + 9] * 2 - 1) * w * 1.15, y = -130 + k * 282; q.faint(0.34 * sin(k * PI), () => q.stick("#9fc6ff", 2.4, x, y, x - 2.5, y + 13)); }
  if (how === "calm") glow("#ffffff", 30, w * 1.4, [[0, 0.12 + 0.05 * thump], [1, 0]]);
}
export { pen };
