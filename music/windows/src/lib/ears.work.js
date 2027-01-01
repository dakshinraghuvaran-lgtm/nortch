/* Listening to a song and fitting its lyrics, beside the page, so nothing on it ever waits. (Asked by ears.js.) */
import { even, features, fit, learned, listen, ready } from "./hear.js";
import numbers from "./hear.bin?url";

let net = null;
const teach = () => (net ??= fetch(numbers).then((r) => { if (!r.ok) throw new Error("numbers " + r.status); return r.arrayBuffer(); }).then((b) => learned(new Uint8Array(b))).catch((e) => { net = null; throw e; }));
self.onmessage = async ({ data: { n, l, r, rate, heard, lines, how, diff, late } }) => {
  try {
    if (l) { const y = listen(even(features(l, r, rate)), await teach()); return self.postMessage({ n, got: y }, [y.buffer]); }
    self.postMessage({ n, got: fit(ready(heard), lines, how, diff, late) });
  } catch (e) { self.postMessage({ n, bad: String(e) }); }
};
