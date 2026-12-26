// Nortch Music: the song files, on Cloudflare. Paste this into a Worker.
// It needs: a variable PROJECT (the Firebase project's ID) and a store for the files, either an
// R2 bucket bound as SONGS (10 GB free) or a KV namespace bound as KV (1 GB free, no card).
// It has no secrets: whoever asks shows their Firebase sign-in, and Firebase says if they're a member.

const KEYS = "https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com";
const MAX = 60 * 1024 * 1024;
const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, content-type, range",
  "Access-Control-Allow-Methods": "GET, PUT, DELETE, OPTIONS",
  "Access-Control-Expose-Headers": "content-length, content-range, accept-ranges",
  "Access-Control-Max-Age": "86400",
};
const say = (status, text) => new Response(text, { status, headers: cors });
const bytes = (s) => Uint8Array.from(atob(s.replace(/-/g, "+").replace(/_/g, "/")), (c) => c.charCodeAt(0));
const json = (s) => JSON.parse(new TextDecoder().decode(bytes(s)));

let keys = { at: 0, list: [] };
async function keyFor(kid) {
  const have = () => keys.list.find((k) => k.kid === kid);
  // (Google changes them every few days.)
  if (Date.now() - keys.at > 3600e3 || (!have() && Date.now() - keys.at > 60e3)) {
    const r = await fetch(KEYS);
    if (r.ok) keys = { at: Date.now(), list: (await r.json()).keys };
  }
  const k = have();
  return k && crypto.subtle.importKey("jwk", k, { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" }, false, ["verify"]);
}

/** Who a Firebase sign-in belongs to; null when it isn't real, not ours or too old. */
export async function whoIs(token, project) {
  try {
    const [h, p, s] = token.split(".");
    const head = json(h);
    const t = json(p);
    const now = Date.now() / 1000;
    if (head.alg !== "RS256" || t.aud !== project || t.iss !== `https://securetoken.google.com/${project}`) return null;
    if (!(t.exp > now) || !(t.iat < now + 300) || !t.sub) return null;
    const key = await keyFor(head.kid);
    if (!key || !(await crypto.subtle.verify("RSASSA-PKCS1-v1_5", key, bytes(s), new TextEncoder().encode(`${h}.${p}`)))) return null;
    return t.sub;
  } catch {
    return null;
  }
}

const members = new Map(); // uid -> until when that's known
async function isMember(uid, token, env) {
  if (members.get(uid) > Date.now()) return true;
  const base = env.FIRESTORE || "https://firestore.googleapis.com";
  const r = await fetch(`${base}/v1/projects/${env.PROJECT}/databases/(default)/documents/members/${uid}`, { headers: { Authorization: `Bearer ${token}` } });
  if (!r.ok) return false;
  members.set(uid, Date.now() + 600e3);
  return true;
}

/** "bytes=0-99" of a file of `size`: { from, to } (both included), null for all of it, false when impossible. */
export function rangeOf(header, size) {
  const m = /^bytes=(\d*)-(\d*)$/.exec(header || "");
  if (!m || (!m[1] && !m[2])) return null;
  const from = m[1] ? +m[1] : Math.max(0, size - +m[2]);
  const to = m[1] && m[2] ? Math.min(+m[2], size - 1) : size - 1;
  return from <= to ? { from, to } : false;
}

export async function handle(req, env, check = whoIs) {
  if (req.method === "OPTIONS") return new Response(null, { headers: cors });
  const url = new URL(req.url);
  if (url.pathname === "/") return say(200, "Nortch Music is working.");
  const key = decodeURIComponent(url.pathname.slice(1));
  if (!/^[\w-]{1,128}\/[\w.-]{1,100}$/.test(key)) return say(404, "not found");

  const token = (req.headers.get("Authorization") || "").replace(/^Bearer /, "");
  const uid = await check(token, env.PROJECT);
  if (!uid) return say(401, "sign in first");
  if (!(await isMember(uid, token, env))) return say(403, "not a member");
  const mine = key.startsWith(uid + "/");

  if (req.method === "PUT") {
    if (!mine) return say(403, "not yours");
    const type = req.headers.get("Content-Type") || "";
    if (+req.headers.get("Content-Length") > MAX) return say(413, "too big");
    if (!/^(audio|image)\/[\w.+-]+$/.test(type)) return say(415, "songs and covers only");
    // (Read whole: some senders don't say how long it is, and songs are small.)
    const data = await req.arrayBuffer();
    const size = data.byteLength;
    if (!size || size > MAX) return say(413, "too big");
    if (env.SONGS) await env.SONGS.put(key, data, { httpMetadata: { contentType: type } });
    else {
      if (size > 25 * 1024 * 1024) return say(413, "too big");
      await env.KV.put(key, data, { metadata: { type, size } });
    }
    return say(200, "saved");
  }
  if (req.method === "DELETE") {
    if (!mine) return say(403, "not yours");
    await (env.SONGS || env.KV).delete(key);
    return say(200, "removed");
  }
  if (req.method !== "GET") return say(405, "no");

  const send = (body, size, type, r) =>
    new Response(body, {
      status: r ? 206 : 200,
      headers: {
        ...cors,
        "Content-Type": type || "application/octet-stream",
        "Accept-Ranges": "bytes",
        "Content-Length": String(r ? r.to - r.from + 1 : size),
        "Cache-Control": "private, max-age=31536000, immutable",
        ...(r ? { "Content-Range": `bytes ${r.from}-${r.to}/${size}` } : {}),
      },
    });
  const want = req.headers.get("Range");
  const bad = (size) => new Response("", { status: 416, headers: { ...cors, "Content-Range": `bytes */${size}` } });
  if (env.SONGS) {
    if (want) {
      const head = await env.SONGS.head(key);
      if (!head) return say(404, "not found");
      const r = rangeOf(want, head.size);
      if (r === false) return bad(head.size);
      if (r) {
        const part = await env.SONGS.get(key, { range: { offset: r.from, length: r.to - r.from + 1 } });
        return part ? send(part.body, head.size, head.httpMetadata?.contentType, r) : say(404, "not found");
      }
    }
    const f = await env.SONGS.get(key);
    return f ? send(f.body, f.size, f.httpMetadata?.contentType, null) : say(404, "not found");
  }
  const { value, metadata } = await env.KV.getWithMetadata(key, { type: "arrayBuffer", cacheTtl: 86400 });
  if (!value) return say(404, "not found");
  const r = rangeOf(want, value.byteLength);
  if (r === false) return bad(value.byteLength);
  return send(r ? value.slice(r.from, r.to + 1) : value, value.byteLength, metadata?.type, r);
}

export default {
  async fetch(req, env) {
    try {
      return await handle(req, env);
    } catch (e) {
      console.error(e);
      return say(500, "something went wrong");
    }
  },
};
