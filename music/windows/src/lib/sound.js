/* How it sounds: the equalizer, and moods (slowed with reverb, sped up, around your head, voice down). */

const BANDS = [60, 230, 910, 3600, 14000];
/** dB for each band. */
export const EQ = { flat: ["Off", [0, 0, 0, 0, 0]], bass: ["More bass", [6, 4, 0, 0, 1]], voice: ["Clear voices", [-3, 0, 4, 3, 0]], bright: ["Bright", [0, 0, 0, 3, 5]], party: ["Party", [5, 2, -1, 2, 4]], soft: ["Soft night", [1, 1, 0, -3, -5]] };
/** name, what it does, and how fast (the pitch goes with it, like a tape). */
export const MOODS = {
  none: ["Normal", "The song as it is", 1],
  slow: ["Slowed + reverb", "Late night, big room", 0.85],
  fast: ["Sped up", "Faster and higher", 1.2],
  round: ["8D", "Moves around your head. Best with earphones", 1],
  sing: ["Sing along", "The singer goes quiet, you take over", 1],
};
/** How fast, and whether the pitch stays: { rate, keep }. */
export const rateOf = (mood, speed) => { const r = MOODS[mood]?.[2] ?? 1; return r === 1 ? { rate: speed || 1, keep: true } : { rate: r, keep: false }; };

let g = null;
function build(players) {
  const c = new AudioContext({ latencyHint: "playback" });
  const f = BANDS.map((hz, i) => new BiquadFilterNode(c, { type: i ? (i === 4 ? "highshelf" : "peaking") : "lowshelf", frequency: hz, Q: 0.9 }));
  // Room for what's boosted, so it doesn't crackle.
  const room = new GainNode(c), end = [room, ...f].reduce((a, b) => a.connect(b));
  for (const p of players) c.createMediaElementSource(p.a).connect(room);
  return { c, f, room, end, ways: {} };
}
const gain = (v) => new GainNode(g.c, { gain: v });
const WAYS = {
  slow() {
    // A made-up hall: noise that dies away.
    const n = g.c.sampleRate * 2.8, hall = new AudioBuffer({ length: n, numberOfChannels: 2, sampleRate: g.c.sampleRate });
    for (let ch = 0; ch < 2; ch++) { const d = hall.getChannelData(ch); let low = 0; for (let i = 0; i < n; i++) { low += ((Math.random() * 2 - 1) - low) * 0.45; d[i] = low * (1 - i / n) ** 3.2; } }
    const into = gain(1);
    into.connect(gain(0.8)).connect(g.c.destination);
    into.connect(new BiquadFilterNode(g.c, { type: "highpass", frequency: 180 })).connect(new ConvolverNode(g.c, { buffer: hall })).connect(gain(0.55)).connect(g.c.destination);
    return into;
  },
  round() {
    const pan = new StereoPannerNode(g.c), turn = new OscillatorNode(g.c, { frequency: 0.09 });
    turn.connect(gain(0.85)).connect(pan.pan);
    turn.start();
    pan.connect(g.c.destination);
    // (Both sides end up in one ear: a little softer, so it doesn't crackle.)
    const into = gain(0.75);
    into.connect(pan);
    return into;
  },
  sing() {
    // A voice is the same left and right: left minus right takes it out. The low notes stay.
    const both = new ChannelSplitterNode(g.c, { numberOfOutputs: 2 }), all = gain(0.5), rest = gain(1), minus = gain(-1);
    both.connect(all, 0); both.connect(all, 1); both.connect(rest, 0); both.connect(minus, 1).connect(rest);
    all.connect(new BiquadFilterNode(g.c, { type: "lowpass", frequency: 170 })).connect(g.c.destination);
    rest.connect(new BiquadFilterNode(g.c, { type: "highpass", frequency: 170 })).connect(g.c.destination);
    const into = new GainNode(g.c, { channelCount: 2, channelCountMode: "explicit" });
    into.connect(both);
    return into;
  },
};
/** Made the first time it's needed: without it the sound goes straight out. */
export function tune(players, eq, mood) {
  const db = (EQ[eq] || EQ.flat)[1], way = WAYS[mood] ? mood : "";
  if (!g && !way && !db.some(Boolean)) return;
  g ??= build(players);
  g.room.gain.value = 10 ** (-Math.max(0, ...db) / 20);
  g.f.forEach((n, i) => { n.gain.value = db[i]; });
  if (g.way !== way) { g.end.disconnect(); g.end.connect(way ? (g.ways[way] ??= WAYS[way]()) : g.c.destination); g.way = way; }
  if (g.c.state === "suspended") g.c.resume().catch(() => {});
}
