// Only Us: the first, the second, and someone who'd like to look in.
import { test, before, after } from "node:test";
import { createHash } from "node:crypto";
import { readFileSync } from "node:fs";
import { initializeTestEnvironment, assertFails as no, assertSucceeds as yes } from "@firebase/rules-unit-testing";
import { doc, getDoc, setDoc, updateDoc, deleteDoc, collection, query, where, orderBy, limit, getDocs, arrayUnion, arrayRemove, Bytes, setLogLevel } from "firebase/firestore";

setLogLevel("silent");
const CODE = "ABCD-EFGH-JKLM", P = "KM4PX7TRQ2";
let env, a, b, x, anon;
const at = (db, ...p) => doc(db, "pairs", P, ...p);
before(async () => {
  const rules = readFileSync("../firestore.rules", "utf8").replace("INVITE_SHA256", createHash("sha256").update(CODE).digest("hex"));
  env = await initializeTestEnvironment({ projectId: "demo-two", firestore: { rules, host: "127.0.0.1", port: 8090 } });
  await env.clearFirestore();
  [a, b, x] = ["ann", "bob", "eve"].map((u) => env.authenticatedContext(u).firestore());
  anon = env.unauthenticatedContext().firestore();
});
after(() => env.cleanup());
const pair = (by) => ({ a: by, b: "", since: "", made: 1 });
const me = (name) => ({ name, color: 1, face: "^_^", faceAt: 1, news: [] });

test("becoming two", async () => {
  await yes(getDoc(doc(a, "homes", "ann")));
  await no(getDoc(doc(b, "homes", "ann")));
  await no(setDoc(at(a), pair("ann")));
  await no(setDoc(doc(a, "joins", "ann"), { code: "WRONG" }));
  await yes(setDoc(doc(a, "joins", "ann"), { code: CODE }));
  await no(setDoc(at(a), pair("bob")));
  await no(setDoc(at(a), { ...pair("ann"), b: "bob" }));
  await no(setDoc(doc(a, "pairs", "short"), pair("ann")));
  await yes(setDoc(at(a), pair("ann")));
  await yes(setDoc(at(a, "people", "ann"), me("Ann")));
  await yes(setDoc(doc(a, "homes", "ann"), { pair: P }));
  await yes(updateDoc(at(a), { since: "2024-02-14" }));
  await no(updateDoc(at(a), { b: "ann" }));
  // The code lets the second one look, and come in.
  await yes(getDoc(at(b)));
  await no(getDoc(at(anon)));
  await no(getDocs(collection(b, "pairs")));
  await no(getDocs(collection(b, "pairs", P, "people")));
  await no(updateDoc(at(b), { b: "eve" }));
  await no(updateDoc(at(b), { b: "bob", since: "2020-01-01" }));
  await yes(updateDoc(at(b), { b: "bob" }));
  await yes(setDoc(at(b, "people", "bob"), me("Bob")));
  await yes(getDocs(collection(b, "pairs", P, "people")));
  // Then the door is shut, also with the code.
  await no(getDoc(at(x)));
  await no(updateDoc(at(x), { b: "eve" }));
  await no(updateDoc(at(x), { b: "" }));
  await no(updateDoc(at(b), { b: "eve" }));
  await no(deleteDoc(at(a)));
  await yes(updateDoc(at(b), { since: "2024-02-15" }));
});
test("you", async () => {
  await yes(updateDoc(at(a, "people", "ann"), { face: "T_T", hold: 5 }));
  await no(updateDoc(at(b, "people", "ann"), { face: ">_<" }));
  await no(setDoc(at(x, "people", "eve"), me("Eve")));
});
test("pictures", async () => {
  const p = (by, n = 9) => ({ by, k: "photo", day: "2026-12-28", md: "12-28", key: "2026-12-28 1", x: "", at: 1, r: 1, b: Bytes.fromUint8Array(new Uint8Array(n)) });
  await yes(setDoc(at(a, "full", "1"), { by: "ann", b: Bytes.fromUint8Array(new Uint8Array(900000)) }));
  await yes(setDoc(at(a, "pics", "1"), p("ann", 60000)));
  await no(setDoc(at(a, "pics", "2"), p("bob")));
  await no(setDoc(at(a, "pics", "2"), p("ann", 90000)));
  await yes(getDoc(at(b, "full", "1")));
  await yes(getDocs(query(collection(b, "pairs", P, "pics"), orderBy("key", "desc"), limit(60))));
  await yes(getDocs(query(collection(b, "pairs", P, "pics"), where("md", "==", "12-28"), limit(40))));
  await yes(updateDoc(at(b, "pics", "1"), { love: arrayUnion("bob") }));
  await no(updateDoc(at(b, "pics", "1"), { love: arrayUnion("ann") }));
  await yes(updateDoc(at(a, "pics", "1"), { love: arrayUnion("ann") }));
  await no(updateDoc(at(a, "pics", "1"), { love: arrayRemove("bob") }));
  await yes(updateDoc(at(b, "pics", "1"), { love: arrayRemove("bob") }));
  await yes(updateDoc(at(b, "pics", "1"), { x: "The hill" }));
  await no(updateDoc(at(b, "pics", "1"), { by: "bob" }));
  await no(deleteDoc(at(b, "pics", "1")));
  await no(deleteDoc(at(b, "full", "1")));
  for (const db of [x, anon]) { await no(getDoc(at(db, "full", "1"))); await no(getDocs(collection(db, "pairs", P, "pics"))); await no(setDoc(at(db, "pics", "9"), p("eve"))); }
  await yes(deleteDoc(at(a, "full", "1"))); await yes(deleteDoc(at(a, "pics", "1")));
});
test("notes, plans", async () => {
  await yes(setDoc(at(a, "notes", "1"), { by: "ann", x: "hi", at: 1, letter: true, open: "", when: "you miss me" }));
  await no(setDoc(at(a, "notes", "2"), { by: "bob", x: "hi", at: 1 }));
  await no(updateDoc(at(a, "notes", "1"), { read: 5 }));
  await yes(updateDoc(at(b, "notes", "1"), { read: 5 })); await yes(updateDoc(at(b, "notes", "1"), { love: true }));
  await no(updateDoc(at(b, "notes", "1"), { x: "other words" }));
  await no(deleteDoc(at(b, "notes", "1")));
  await no(getDoc(at(x, "notes", "1")));
  await yes(setDoc(at(a, "wishes", "1"), { by: "ann", x: "sea", at: 1, done: "" }));
  await yes(updateDoc(at(b, "wishes", "1"), { done: "2026-12-28" }));
  await yes(deleteDoc(at(b, "wishes", "1")));
  await yes(setDoc(at(a, "days", "1"), { by: "ann", name: "trip", day: "2027-01-01", yearly: false }));
  await yes(updateDoc(at(b, "days", "1"), { name: "our trip" }));
  await no(getDoc(at(x, "days", "1")));
});
test("the question of the day", async () => {
  const D = "2026-12-28", s = (by, t) => ({ by, q: "Why?", x: t });
  await yes(getDoc(at(a, "sealed", D + "_ann")));
  await yes(setDoc(at(a, "sealed", D + "_ann"), s("ann", "because")));
  await no(updateDoc(at(a, "sealed", D + "_ann"), { x: "no" }));
  // Not before giving yours.
  await no(getDoc(at(b, "sealed", D + "_ann")));
  await no(setDoc(at(b, "asks", D), { day: D, q: "Why?", said: { ann: "guess", bob: "x" } }));
  await no(setDoc(at(b, "sealed", D + "_ann"), s("bob", "x")));
  await yes(setDoc(at(b, "sealed", D + "_bob"), s("bob", "so")));
  await yes(getDoc(at(b, "sealed", D + "_ann")));
  await no(setDoc(at(b, "asks", D), { day: D, q: "Why?", said: { ann: "something else", bob: "so" } }));
  await yes(setDoc(at(b, "asks", D), { day: D, q: "Why?", said: { ann: "because", bob: "so" } }));
  await yes(setDoc(at(a, "asks", D), { day: D, q: "Why?", said: { ann: "because", bob: "so" } }));
  await yes(getDocs(query(collection(a, "pairs", P, "asks"), orderBy("day", "desc"), limit(60))));
  await no(getDoc(at(x, "asks", D))); await no(getDoc(at(x, "sealed", D + "_ann")));
});
