// The Cloudflare file server for trying the app here: the real code, files kept in memory,
// and sign-ins from the Firebase emulator (which aren't signed).
import { createServer } from "node:http";
import { handle } from "../../cloud/worker.js";

const box = new Map();
const SONGS = {
  put: async (k, v, o) => void box.set(k, { v: Buffer.from(v), t: o.httpMetadata }),
  head: async (k) => { const f = box.get(k); return f && { size: f.v.length, httpMetadata: f.t }; },
  get: async (k, o) => { const f = box.get(k); return f && { size: f.v.length, httpMetadata: f.t, body: o?.range ? f.v.subarray(o.range.offset, o.range.offset + o.range.length) : f.v }; },
  delete: async (k) => void box.delete(k),
};
const env = { SONGS, PROJECT: "demo-nortch", FIRESTORE: "http://127.0.0.1:8090" };
const who = async (t) => { try { return JSON.parse(Buffer.from(t.split(".")[1], "base64url")).sub; } catch { return null; } };
createServer(async (q, s) => {
  const parts = [];
  for await (const p of q) parts.push(p);
  const r = await handle(new Request("http://127.0.0.1:8791" + q.url, { method: q.method, headers: q.headers, body: parts.length ? Buffer.concat(parts) : undefined }), env, who);
  s.writeHead(r.status, Object.fromEntries(r.headers));
  s.end(Buffer.from(await r.arrayBuffer()));
}).listen(8791, () => console.log("files ready"));
