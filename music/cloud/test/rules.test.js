// The Firebase rules, as you, a friend, someone signed in without the code, and nobody.
import { test, before, after } from "node:test";
import assert from "node:assert/strict";
import { createHash } from "node:crypto";
import { readFileSync } from "node:fs";
import { initializeTestEnvironment, assertFails as no, assertSucceeds as yes } from "@firebase/rules-unit-testing";
import { doc, getDoc, setDoc, updateDoc, deleteDoc, writeBatch, collection, query, where, getDocs, arrayUnion, deleteField, setLogLevel, orderBy, documentId, startAt, endBefore } from "firebase/firestore";

setLogLevel("silent");
const CODE = "ABCD-EFGH-JKLM";
let env, a, b, x, anon;
const join = (db, uid, code) => { const w = writeBatch(db); w.set(doc(db, "joins", uid), { code }); w.set(doc(db, "members", uid), { name: uid, hue: 1 }); return w.commit(); };
before(async () => {
  const rules = readFileSync("../firestore.rules", "utf8").replace("INVITE_SHA256", createHash("sha256").update(CODE).digest("hex"));
  env = await initializeTestEnvironment({ projectId: "demo-nortch", firestore: { rules, host: "127.0.0.1", port: 8090 } });
  await env.clearFirestore();
  [a, b, x] = ["ann", "bob", "stranger"].map((u) => env.authenticatedContext(u).firestore());
  anon = env.unauthenticatedContext().firestore();
});
after(() => env.cleanup());

test("joining needs the code", async () => {
  await no(join(a, "ann", "WRONG"));
  await no(setDoc(doc(a, "members", "ann"), { name: "Ann" }));
  await no(join(a, "bob", CODE));
  await yes(getDoc(doc(a, "members", "ann")));
  await yes(join(a, "ann", CODE));
  await yes(join(b, "bob", CODE));
  await no(getDoc(doc(b, "joins", "ann")));
  await yes(getDocs(collection(b, "members")));
  await no(updateDoc(doc(b, "members", "ann"), { name: "hacked" }));
  await yes(updateDoc(doc(b, "members", "bob"), { now: { song: "1", ms: 5 } }));
});
test("@names", async () => {
  const take = (db, uid, user) => { const w = writeBatch(db); w.set(doc(db, "names", user), { by: uid }); w.update(doc(db, "members", uid), { user }); return w.commit(); };
  await yes(getDoc(doc(a, "names", "ann.1")));
  await no(updateDoc(doc(a, "members", "ann"), { user: "ann.1" }));
  await yes(take(a, "ann", "ann.1"));
  await yes(updateDoc(doc(a, "members", "ann"), { quiet: true }));
  await no(take(b, "bob", "ann.1"));
  await no(updateDoc(doc(b, "members", "bob"), { user: "ann.1" }));
  await no(take(b, "bob", "Bad Name"));
  await no(deleteDoc(doc(b, "names", "ann.1")));
  const w = writeBatch(a); w.delete(doc(a, "names", "ann.1")); w.set(doc(a, "names", "ann_2"), { by: "ann" }); w.update(doc(a, "members", "ann"), { user: "ann_2" });
  await yes(w.commit());
  await yes(take(b, "bob", "ann.1"));
  // All at once, on the way in.
  const c = env.authenticatedContext("cat").firestore(), j = writeBatch(c);
  j.set(doc(c, "joins", "cat"), { code: CODE }); j.set(doc(c, "names", "cat"), { by: "cat" }); j.set(doc(c, "members", "cat"), { name: "Cat", hue: 1, user: "cat" });
  await yes(j.commit());
});
test("song shelves", async () => {
  const put = (db, id, by, songs) => setDoc(doc(db, "songs", id), { by, s: songs }, { merge: true });
  await yes(put(a, "ann_0", "ann", { 1: "one" }));
  await yes(put(a, "ann_0", "ann", { 2: "two" }));
  await no(put(b, "ann_1", "ann", { 3: "x" }));
  await no(put(b, "ann_1", "bob", { 3: "x" }));
  await yes(getDocs(collection(b, "songs")));
  await yes(updateDoc(doc(b, "songs", "ann_0"), { "s.1": "better" }));
  await no(updateDoc(doc(b, "songs", "ann_0"), { "s.9": "added" }));
  await no(updateDoc(doc(b, "songs", "ann_0"), { "s.1": deleteField() }));
  await no(updateDoc(doc(b, "songs", "ann_0"), { by: "bob" }));
  await no(deleteDoc(doc(b, "songs", "ann_0")));
  await yes(updateDoc(doc(a, "songs", "ann_0"), { "s.1": deleteField() }));
  await yes(deleteDoc(doc(a, "songs", "ann_0")));
});
test("taste, notes and gifts", async () => {
  const c = env.authenticatedContext("cat").firestore();
  await yes(setDoc(doc(a, "taste", "ann"), { ms: 1 }));
  await yes(getDoc(doc(b, "taste", "ann")));
  await no(setDoc(doc(b, "taste", "ann"), { ms: 2 }));
  await yes(setDoc(doc(a, "mine", "ann"), { now: null }));
  await no(getDoc(doc(b, "mine", "ann")));
  await yes(setDoc(doc(a, "notes", "n"), { from: "ann", to: "bob", song: "1", text: "for you", at: 1 }));
  await no(setDoc(doc(c, "notes", "m"), { from: "ann", to: "bob", song: "1", text: "fake", at: 1 }));
  await no(getDoc(doc(c, "notes", "n")));
  await yes(getDocs(query(collection(b, "notes"), where("to", "==", "bob"))));
  await yes(getDocs(query(collection(a, "notes"), where("from", "==", "ann"))));
  await no(getDocs(query(collection(c, "notes"), where("to", "==", "bob"))));
  await no(updateDoc(doc(b, "notes", "n"), { text: "changed" }));
  await yes(updateDoc(doc(b, "notes", "n"), { seen: 5 }));
  await yes(deleteDoc(doc(b, "notes", "n")));
  // Bob makes something for Cat.
  await yes(getDoc(doc(b, "gifts", "cat")));
  await yes(setDoc(doc(b, "gifts", "cat"), { from: "bob", nick: "C" }));
  await no(setDoc(doc(b, "gifts", "bob"), { from: "bob" }));
  await yes(getDoc(doc(c, "gifts", "cat")));
  await yes(getDocs(query(collection(b, "gifts"), where("from", "==", "bob"))));
  await no(getDoc(doc(a, "gifts", "cat")));
  await no(getDocs(collection(a, "gifts")));
  await no(updateDoc(doc(a, "gifts", "cat"), { nick: "X" }));
  await no(setDoc(doc(a, "gifts", "cat"), { from: "ann" }));
  await no(updateDoc(doc(c, "gifts", "cat"), { nick: "X" }));
  await yes(updateDoc(doc(c, "gifts", "cat"), { opened: 1 }));
  await no(deleteDoc(doc(c, "gifts", "cat")));
  await yes(deleteDoc(doc(b, "gifts", "cat")));
  // For somebody who isn't here yet: it waits under their @name, only Bob sees it, and moves to them when they join.
  await yes(setDoc(doc(b, "gifts", "@star"), { from: "bob", nick: "Star", look: "pink" }));
  await yes(getDocs(query(collection(b, "gifts"), where("from", "==", "bob"))));
  for (const db of [a, c]) { await no(getDoc(doc(db, "gifts", "@star"))); await no(setDoc(doc(db, "gifts", "@star"), { from: "ann" })); await no(deleteDoc(doc(db, "gifts", "@star"))); }
  await yes(setDoc(doc(b, "gifts", "cat"), { from: "bob", nick: "Star", look: "pink" }));
  await yes(deleteDoc(doc(b, "gifts", "@star")));
  await yes(getDoc(doc(c, "gifts", "cat")));
  await yes(deleteDoc(doc(b, "gifts", "cat")));
  // A wish: the two of them read it, whoever it's for marks it as seen, a third one never sees it.
  await yes(setDoc(doc(b, "notes", "w"), { from: "bob", to: "cat", song: "", kind: "wish", text: "a good year", at: 1, seen: 0 }));
  await yes(getDoc(doc(c, "notes", "w")));
  await yes(updateDoc(doc(c, "notes", "w"), { seen: 2 }));
  await no(getDoc(doc(a, "notes", "w")));
  await yes(deleteDoc(doc(b, "notes", "w")));
});
test("the chat: only the two who talk", async () => {
  const c = env.authenticatedContext("cat").firestore();
  const notes = (db) => collection(db, "notes");
  const name = (t) => "~" + t.toString(36).padStart(9, "0");
  const say = (db, from, to, t, more = {}) => setDoc(doc(db, "notes", name(t) + "abcdef"), { from, to, kind: "chat", text: "", song: "", at: t, seen: 0, ...more });
  const T = 1767225600000;
  const ask = (db, side, who, ...k) => getDocs(query(notes(db), where(side, "==", who), orderBy(documentId()), ...k));
  // Words, a song, a part of one, a photo, and a face for it.
  await yes(say(a, "ann", "bob", T, { text: "hi" }));
  await yes(say(a, "ann", "bob", T + 1000, { song: "1", a: 42000, b: 65000 }));
  await yes(say(b, "bob", "ann", T + 2000, { pic: "bob/p_1.jpg", w: 1200, h: 1600, tiny: "x".repeat(900) }));
  await yes(say(a, "ann", "bob", T + 3000, { kind: "react", re: name(T + 2000) + "abcdef", text: "\u2764" }));
  await yes(setDoc(doc(a, "notes", "zzzOld"), { from: "ann", to: "bob", song: "1", text: "from before", at: 1, seen: 0 }));
  await no(say(c, "ann", "bob", T + 4000, { text: "not me" }));
  await no(say(a, "ann", "bob", T + 5000, { text: "x".repeat(1001) }));
  // Both sides ask only for what's new, and never get the old ones with it (or the other way round).
  const ids = async (q) => (await q).docs.map((d) => d.data().at - T);
  assert.deepEqual(await ids(ask(b, "to", "bob", startAt(name(T)))), [0, 1000, 3000]);
  assert.deepEqual(await ids(ask(b, "to", "bob", startAt(name(T + 1500)))), [3000]);
  assert.deepEqual(await ids(ask(b, "from", "bob", startAt(name(T)))), [2000]);
  assert.deepEqual(await ids(ask(b, "to", "bob", startAt(name(T)), endBefore(name(T + 1000)))), [0]);
  assert.deepEqual((await ask(b, "to", "bob", endBefore("~"))).docs.map((d) => d.id), ["zzzOld"]);
  // Nobody else reads, answers or changes it.
  await no(ask(c, "to", "bob", startAt(name(T))));
  await no(ask(c, "from", "ann", startAt(name(T))));
  await no(getDoc(doc(c, "notes", name(T) + "abcdef")));
  await no(updateDoc(doc(a, "notes", name(T) + "abcdef"), { seen: 9 }));
  await yes(updateDoc(doc(b, "notes", name(T) + "abcdef"), { seen: 9 }));
  await no(updateDoc(doc(b, "notes", name(T) + "abcdef"), { text: "changed" }));
  await no(deleteDoc(doc(c, "notes", name(T) + "abcdef")));
  await yes(deleteDoc(doc(a, "notes", name(T) + "abcdef")));
  for (const d of (await ask(b, "to", "bob")).docs) await yes(deleteDoc(d.ref));
  for (const d of (await ask(b, "from", "bob")).docs) await yes(deleteDoc(d.ref));
});
test("playlists", async () => {
  await yes(setDoc(doc(a, "lists", "p"), { owner: "ann", name: "Mine", together: false, songs: [] }));
  await no(getDoc(doc(b, "lists", "p")));
  await no(getDocs(collection(b, "lists")));
  await no(updateDoc(doc(b, "lists", "p"), { songs: arrayUnion("1") }));
  await yes(updateDoc(doc(a, "lists", "p"), { together: true }));
  await yes(getDocs(query(collection(b, "lists"), where("together", "==", true))));
  await yes(getDocs(query(collection(b, "lists"), where("owner", "==", "bob"))));
  await yes(updateDoc(doc(b, "lists", "p"), { songs: arrayUnion("1") }));
  await no(updateDoc(doc(b, "lists", "p"), { name: "stolen" }));
  await no(updateDoc(doc(a, "lists", "p"), { owner: "bob" }));
  await no(deleteDoc(doc(b, "lists", "p")));
  await yes(deleteDoc(doc(a, "lists", "p")));
});
test("likes, plays, years, lyrics", async () => {
  await yes(setDoc(doc(a, "likes", "ann"), { songs: { 1: 5 } }));
  await no(getDoc(doc(b, "likes", "ann")));
  await yes(getDoc(doc(a, "plays", "ann_2026-12")));
  await yes(setDoc(doc(a, "plays", "ann_2026-12"), { by: "ann", p: arrayUnion("1|2|3") }, { merge: true }));
  await yes(getDocs(query(collection(a, "plays"), where("by", "==", "ann"))));
  await no(getDoc(doc(b, "plays", "ann_2026-12")));
  await no(setDoc(doc(b, "plays", "ann_2026-11"), { by: "bob", p: [] }));
  await yes(setDoc(doc(a, "years", "ann_2026"), { by: "ann", ms: 5 }));
  await yes(getDoc(doc(b, "years", "ann_2026")));
  await no(setDoc(doc(b, "years", "ann_2026"), { by: "bob", ms: 5 }));
  await yes(setDoc(doc(a, "lyrics", "1"), { by: "ann", body: "la la" }));
  await yes(setDoc(doc(b, "lyrics", "1"), { by: "bob", body: "la la la" }));
  await no(setDoc(doc(b, "lyrics", "1"), { by: "ann", body: "x" }));
});
test("without the code nothing opens", async () => {
  for (const db of [x, anon]) {
    for (const c of ["members", "songs", "lists", "likes", "plays", "years", "lyrics", "joins", "names", "taste", "mine", "notes", "gifts"]) await no(getDocs(collection(db, c)));
    await no(setDoc(doc(db, "songs", "stranger_0"), { by: "stranger", s: {} }));
    await no(setDoc(doc(db, "anything", "9"), { a: 1 }));
  }
});
