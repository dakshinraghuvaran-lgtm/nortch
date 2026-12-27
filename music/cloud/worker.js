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

/**
 * "Continue with Google" for the apps: Google doesn't allow signing in inside an app's own window,
 * so the app opens this page in the browser. What it needs is after the # (never sent anywhere):
 * k (Firebase's public web key), p (the project), to (the app, or its port on the PC), s (a secret
 * the app made up). The sign-in goes back locked with that secret, so only that app can use it.
 */
const PAGE = `<!doctype html><html lang="en"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>Nortch Music</title>
<style>:root{color-scheme:dark}body{margin:0;min-height:100vh;display:grid;place-content:center;justify-items:center;gap:18px;text-align:center;font:17px/1.5 system-ui,sans-serif;color:#f3f0ea;background:radial-gradient(900px 600px at 50% -10%,#ff7a5966,transparent 70%),#0e0d12;padding:24px;box-sizing:border-box}h1{font-size:30px;margin:0}p{margin:0;color:#c9c3d0;max-width:26em}button,a{font:600 17px system-ui,sans-serif;color:#21100a;background:#ff7a59;border:0;border-radius:99px;padding:14px 28px;cursor:pointer;text-decoration:none}[hidden]{display:none}</style>
<h1>Nortch Music</h1><p id="t">Sign in with your Google account, then you go straight back to the app.</p><button id="b" disabled>Continue with Google</button><a id="a" hidden>Back to the app</a>
<script type="module">
const q = new URLSearchParams(location.hash.slice(1)), t = document.getElementById("t"), b = document.getElementById("b"), a = document.getElementById("a");
history.replaceState(null, "", location.pathname);
const V = "https://www.gstatic.com/firebasejs/13.5.1/";
try {
  const [{ initializeApp }, { getAuth, inMemoryPersistence, setPersistence, GoogleAuthProvider, signInWithPopup, signOut }] = await Promise.all([import(V + "firebase-app.js"), import(V + "firebase-auth.js")]);
  const project = q.get("p"), auth = getAuth(initializeApp({ apiKey: q.get("k"), projectId: project, authDomain: project + ".firebaseapp.com" }));
  await setPersistence(auth, inMemoryPersistence);
  b.disabled = false;
  b.onclick = async () => {
    b.disabled = true;
    try {
      const google = new GoogleAuthProvider();
      google.setCustomParameters({ prompt: "select_account" });
      const id = GoogleAuthProvider.credentialFromResult(await signInWithPopup(auth, google)).idToken;
      signOut(auth);
      const raw = (s) => Uint8Array.from(atob(s.replace(/-/g, "+").replace(/_/g, "/")), (c) => c.charCodeAt(0));
      const key = await crypto.subtle.importKey("raw", raw(q.get("s")), "AES-GCM", false, ["encrypt"]);
      const iv = crypto.getRandomValues(new Uint8Array(12)), box = new Uint8Array(await crypto.subtle.encrypt({ name: "AES-GCM", iv }, key, new TextEncoder().encode(id)));
      const sent = btoa(String.fromCharCode(...iv, ...box)).replace(/\\+/g, "-").replace(/\\//g, "_").replace(/=/g, "");
      const to = q.get("to"), url = /^\\d{4,5}$/.test(to) ? "http://127.0.0.1:" + to + "/?t=" + sent : "nortchmusic://sign-in?t=" + sent;
      t.textContent = "You're signed in. Going back to the app\u2026";
      b.hidden = true; a.hidden = false; a.href = url;
      location.href = url;
    } catch (e) {
      console.error(e);
      b.disabled = false;
      t.textContent = { "auth/operation-not-allowed": "Google sign-in isn't switched on in Firebase yet.", "auth/unauthorized-domain": "This address isn't in Firebase's list of authorized domains yet: " + location.hostname, "auth/popup-closed-by-user": "The Google window was closed. Try again.", "auth/cancelled-popup-request": "The Google window was closed. Try again.", "auth/popup-blocked": "Your browser blocked the Google window. Allow pop-ups here, then try again." }[e.code] || "That didn't work. Try again in a moment.";
    }
  };
} catch (e) {
  console.error(e);
  t.textContent = q.get("k") ? "Google can't be reached right now. Check the internet, then try again from the app." : "Open this from the app: Continue with Google.";
  b.hidden = true;
}
</script></html>`;

export async function handle(req, env, check = whoIs) {
  if (req.method === "OPTIONS") return new Response(null, { headers: cors });
  const url = new URL(req.url);
  if (url.pathname === "/") return say(200, "Nortch Music is working.");
  if (url.pathname === "/sign-in") return new Response(PAGE, { headers: { "Content-Type": "text/html; charset=utf-8", "Referrer-Policy": "strict-origin", "X-Frame-Options": "DENY" } });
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
