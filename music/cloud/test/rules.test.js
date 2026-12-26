// The Firebase rules, as you, a friend, someone signed in without the code, and nobody.
import { test, before, after } from "node:test";
import { createHash } from "node:crypto";
import { readFileSync } from "node:fs";
import { initializeTestEnvironment, assertFails as no, assertSucceeds as yes } from "@firebase/rules-unit-testing";
import { doc, getDoc, setDoc, updateDoc, deleteDoc, writeBatch, collection, query, where, getDocs, arrayUnion, setLogLevel } from "firebase/firestore";

setLogLevel("silent");
const CODE = "ABCD-EFGH-JKLM";
let env, a, b, x, anon;
const join = (db, uid, code) => { const w = writeBatch(db); w.set(doc(db, "joins", uid), { code }); w.set(doc(db, "members", uid), { name: uid, hue: 1 }); return w.commit(); };
const song = (by) => ({ title: "One", artist: "A", by, file: `${by}/1.ogg`, at: 1, ms: 1000 });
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
test("songs", async () => {
  await yes(setDoc(doc(a, "songs", "1"), song("ann")));
  await no(setDoc(doc(b, "songs", "2"), song("ann")));
  await no(setDoc(doc(b, "songs", "2"), { ...song("bob"), file: "ann/1.ogg" }));
  await yes(getDocs(collection(b, "songs")));
  await yes(updateDoc(doc(b, "songs", "1"), { title: "Better name" }));
  await no(updateDoc(doc(b, "songs", "1"), { by: "bob" }));
  await no(updateDoc(doc(b, "songs", "1"), { file: "bob/x" }));
  await no(deleteDoc(doc(b, "songs", "1")));
  await yes(deleteDoc(doc(a, "songs", "1")));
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
    for (const c of ["members", "songs", "lists", "likes", "plays", "years", "lyrics", "joins"]) await no(getDocs(collection(db, c)));
    await no(setDoc(doc(db, "songs", "9"), song("stranger")));
    await no(setDoc(doc(db, "anything", "9"), { a: 1 }));
  }
});
