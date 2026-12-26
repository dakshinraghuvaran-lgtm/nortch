// The file server, in Cloudflare's own runtime, with real signatures from a made-up Google.
import { test, before, after } from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { generateKeyPairSync, createSign } from "node:crypto";
import { Miniflare, Response } from "miniflare";

const good = generateKeyPairSync("rsa", { modulusLength: 2048 }), evil = generateKeyPairSync("rsa", { modulusLength: 2048 });
const b64 = (o) => Buffer.from(JSON.stringify(o)).toString("base64url");
const now = () => Math.floor(Date.now() / 1000);
function token(uid, { key = good, project = "p1", exp = 3600, alg = "RS256" } = {}) {
  const body = `${b64({ alg, kid: "k1" })}.${b64({ aud: project, iss: `https://securetoken.google.com/${project}`, sub: uid, iat: now(), exp: now() + exp })}`;
  return alg === "none" ? body + "." : `${body}.${createSign("RSA-SHA256").update(body).sign(key.privateKey, "base64url")}`;
}
const google = (req) => {
  const u = new URL(req.url);
  if (u.hostname === "www.googleapis.com") return Response.json({ keys: [{ ...good.publicKey.export({ format: "jwk" }), kid: "k1", alg: "RS256", use: "sig" }] });
  if (u.hostname === "firestore.googleapis.com") return new Response("{}", { status: /members\/(ann|bob)$/.test(u.pathname) ? 200 : 403 });
  return new Response("", { status: 500 });
};
const base = { modules: true, script: readFileSync("../worker.js", "utf8"), compatibilityDate: "2026-01-01", bindings: { PROJECT: "p1" }, outboundService: google };
const file = Buffer.from(Array.from({ length: 5000 }, (_, i) => i % 251));
for (const [name, extra] of [["R2", { r2Buckets: ["SONGS"] }], ["KV", { kvNamespaces: ["KV"] }]]) {
  test(name, async (t) => {
    const mf = new Miniflare({ ...base, ...extra });
    t.after(() => mf.dispose());
    const ask = async (method, path, tok, { body, headers } = {}) => {
      const r = await mf.dispatchFetch("https://w.dev" + path, { method, body, headers: { ...(tok ? { Authorization: "Bearer " + tok } : {}), ...headers } });
      return { status: r.status, body: Buffer.from(await r.arrayBuffer()), h: r.headers };
    };
    const put = (path, tok, type = "audio/ogg", body = file) => ask("PUT", path, tok, { body, headers: { "Content-Type": type } });
    const ann = token("ann"), bob = token("bob");
    assert.equal((await ask("GET", "/")).status, 200);
    assert.equal((await put("/ann/1.ogg", ann)).status, 200);
    const all = await ask("GET", "/ann/1.ogg", bob);
    assert.equal(all.status, 200);
    assert.deepEqual(all.body, file);
    assert.equal(all.h.get("content-type"), "audio/ogg");
    const part = await ask("GET", "/ann/1.ogg", bob, { headers: { Range: "bytes=1000-1999" } });
    assert.equal(part.status, 206);
    assert.equal(part.h.get("content-range"), "bytes 1000-1999/5000");
    assert.deepEqual(part.body, file.subarray(1000, 2000));
    assert.deepEqual((await ask("GET", "/ann/1.ogg", bob, { headers: { Range: "bytes=4990-" } })).body, file.subarray(4990));
    assert.deepEqual((await ask("GET", "/ann/1.ogg", bob, { headers: { Range: "bytes=-7" } })).body, file.subarray(4993));
    assert.equal((await ask("GET", "/ann/1.ogg", bob, { headers: { Range: "bytes=9000-" } })).status, 416);
    // Not allowed.
    assert.equal((await ask("GET", "/ann/1.ogg")).status, 401);
    for (const bad of [token("ann", { key: evil }), token("ann", { alg: "none" }), token("ann", { exp: -5 }), token("ann", { project: "p2" }), "a.b.c"]) assert.equal((await ask("GET", "/ann/1.ogg", bad)).status, 401);
    assert.equal((await ask("GET", "/ann/1.ogg", token("stranger"))).status, 403);
    assert.equal((await put("/ann/2.ogg", bob)).status, 403);
    assert.equal((await ask("DELETE", "/ann/1.ogg", bob)).status, 403);
    assert.equal((await put("/ann/x.html", ann, "text/html")).status, 415);
    assert.equal((await put("/ann/../bob/1", ann)).status !== 200, true);
    assert.equal((await ask("GET", "/ann/none.ogg", ann)).status, 404);
    assert.equal((await ask("DELETE", "/ann/1.ogg", ann)).status, 200);
    assert.equal((await ask("GET", "/ann/1.ogg", ann)).status, 404);
  });
}
