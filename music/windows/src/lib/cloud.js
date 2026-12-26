/*
 * The cloud: accounts and everything that syncs (Firebase). Firestore keeps its own copy on the
 * PC, so all of it is there offline, and what's done offline is sent when there's internet again.
 */
import { initializeApp } from "firebase/app";
import {
  initializeAuth, indexedDBLocalPersistence, onAuthStateChanged, signInWithEmailAndPassword,
  createUserWithEmailAndPassword, sendPasswordResetEmail, signOut, connectAuthEmulator, deleteUser,
} from "firebase/auth";
import {
  initializeFirestore, persistentLocalCache, persistentSingleTabManager, connectFirestoreEmulator, collection, doc,
  onSnapshot, query, where, setDoc, updateDoc, deleteDoc, writeBatch, arrayUnion, arrayRemove, deleteField,
  serverTimestamp, getDocs, getDoc, CACHE_SIZE_UNLIMITED,
} from "firebase/firestore";
import config from "../../../cloud/config.json";
import { store, toast, prefs } from "./store.js";
import { openPlay, packPlay } from "./wrapped.js";

const test = import.meta.env.VITE_TEST_CLOUD; // the emulators
const conf = test ? { apiKey: "test", projectId: "demo-nortch", appId: "1:1:web:1", files: "http://127.0.0.1:8791" } : config;
export const ready = !!conf.apiKey;
export const FILES = conf.files.replace(/\/$/, "");

const app = initializeApp({ apiKey: conf.apiKey || "none", projectId: conf.projectId || "none", appId: conf.appId || "1:1:web:1", authDomain: `${conf.projectId}.firebaseapp.com` });
const auth = initializeAuth(app, { persistence: indexedDBLocalPersistence });
const db = initializeFirestore(app, {
  ignoreUndefinedProperties: true,
  localCache: persistentLocalCache({ tabManager: persistentSingleTabManager({ forceOwnership: true }), cacheSizeBytes: CACHE_SIZE_UNLIMITED }),
});
if (test) {
  connectAuthEmulator(auth, "http://127.0.0.1:9099", { disableWarnings: true });
  connectFirestoreEmulator(db, "127.0.0.1", 8090);
}

/**
 * phase: loading | out (not signed in) | code (signed in, invite code still needed) | in
 * songs: all of them, newest first; song: by id; liked: id -> when; plays: this month's and last's.
 */
const nothing = { me: null, members: [], songs: [], song: {}, lists: [], liked: {}, plays: [], loaded: false };
export const cloud = store({ phase: ready ? "loading" : "setup", online: navigator.onLine, ...nothing });
addEventListener("online", () => cloud.set({ online: true }));
addEventListener("offline", () => cloud.set({ online: false }));

export const uid = () => auth.currentUser?.uid;
export const token = () => auth.currentUser?.getIdToken();
export const newId = () => doc(collection(db, "songs")).id;

const ref = (c, id) => doc(db, c, id);
/** Writes are saved on the PC at once; only a refusal is worth telling. */
const send = (p) => p.catch((e) => { console.error(e); if (e.code === "permission-denied") toast("The cloud didn't accept that change."); });

/* ---------- signing in ---------- */

const WHY = {
  "auth/invalid-credential": "That email and password don't match.",
  "auth/wrong-password": "That email and password don't match.",
  "auth/user-not-found": "There's no account with that email yet.",
  "auth/email-already-in-use": "That email already has an account. Sign in instead.",
  "auth/invalid-email": "That doesn't look like an email address.",
  "auth/weak-password": "Use at least 6 characters for the password.",
  "auth/missing-password": "Type a password too.",
  "auth/too-many-requests": "Too many tries. Wait a few minutes, then try again.",
  "auth/network-request-failed": "No internet right now.",
  "auth/operation-not-allowed": "Email sign-in is still switched off in Firebase.",
  "permission-denied": "That invite code isn't right.",
};
export const why = (e) => WHY[e?.code] || "That didn't work. Try again in a moment.";

export const signIn = (email, password) => signInWithEmailAndPassword(auth, email.trim(), password);
export const forgot = (email) => sendPasswordResetEmail(auth, email.trim());
export async function useCode(code, name) {
  const me = uid();
  const w = writeBatch(db);
  w.set(ref("joins", me), { code: code.trim().toUpperCase() });
  w.set(ref("members", me), { name: name.trim().slice(0, 40), hue: [...name].reduce((h, c) => (h * 31 + c.codePointAt(0)) % 360, 7), since: serverTimestamp() });
  await w.commit();
}
let joining = false;
export async function join(email, password, name, code) {
  joining = true;
  try {
    const { user } = await createUserWithEmailAndPassword(auth, email.trim(), password);
    try {
      await useCode(code, name);
    } catch (e) {
      if (e.code === "permission-denied") await deleteUser(user).catch(() => {}); // so the email can be used again
      throw e;
    }
  } finally {
    joining = false;
  }
  start(auth.currentUser);
}
export async function leave() {
  await signOut(auth);
}

/* ---------- what syncs ---------- */

let stops = [];
const page = (d) => `${uid()}_${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}`;

function start(user) {
  stops.forEach((f) => f());
  stops = [];
  if (!user) return cloud.set({ phase: "out", ...nothing });
  const me = user.uid;
  const on = (q, f) => stops.push(onSnapshot(q, f, (e) => console.warn("sync", e.code)));
  let member = null;
  on(ref("members", me), (d) => {
    if (!d.exists()) {
      // (From the PC's copy while offline: don't ask for the code again.)
      if (!d.metadata.fromCache) cloud.set({ phase: "code", me: { id: me, email: user.email } });
      return;
    }
    cloud.set({ phase: "in", me: { id: me, email: user.email, ...d.data() } });
    if (!member) { member = true; everything(me, on); }
  });
}

function everything(me, on) {
  const rows = (s) => s.docs.map((d) => ({ id: d.id, ...d.data() }));
  on(collection(db, "members"), (s) => cloud.set({ members: rows(s) }));
  on(collection(db, "songs"), (s) => {
    const songs = rows(s).sort((a, b) => (b.at || 0) - (a.at || 0) || (a.track || 0) - (b.track || 0));
    cloud.set({ songs, song: Object.fromEntries(songs.map((x) => [x.id, x])), loaded: cloud.get().loaded || !s.metadata.fromCache || !s.empty || !navigator.onLine });
  });
  const mine = { a: [], b: [] };
  const lists = () => cloud.set({ lists: [...new Map([...mine.a, ...mine.b].map((l) => [l.id, l])).values()].sort((a, b) => (b.at || 0) - (a.at || 0)) });
  on(query(collection(db, "lists"), where("owner", "==", me)), (s) => { mine.a = rows(s); lists(); });
  on(query(collection(db, "lists"), where("together", "==", true)), (s) => { mine.b = rows(s); lists(); });
  on(ref("likes", me), (d) => cloud.set({ liked: d.data()?.songs || {} }));
  const now = new Date();
  const months = { now: [], last: [] };
  const plays = () => cloud.set({ plays: [...months.last, ...months.now].map(openPlay).filter(Boolean).sort((a, b) => b.at - a.at) });
  on(ref("plays", page(now)), (d) => { months.now = d.data()?.p || []; plays(); });
  on(ref("plays", page(new Date(now.getFullYear(), now.getMonth() - 1, 1))), (d) => { months.last = d.data()?.p || []; plays(); });
}
if (ready) onAuthStateChanged(auth, (u) => { if (!joining) start(u); });

/* ---------- changes ---------- */

export function like(song, on) {
  cloud.set((v) => { const liked = { ...v.liked }; if (on) liked[song] = Date.now(); else delete liked[song]; return { liked }; });
  send(setDoc(ref("likes", uid()), { songs: { [song]: on ? Date.now() : deleteField() } }, { merge: true }));
}
export function addSong(id, s) {
  return send(setDoc(ref("songs", id), { ...s, by: uid(), at: Date.now() }));
}
export const editSong = (id, part) => send(updateDoc(ref("songs", id), part));
export async function removeSong(s) {
  await deleteDoc(ref("songs", s.id));
  const t = await token();
  fetch(`${FILES}/${s.file}`, { method: "DELETE", headers: { Authorization: `Bearer ${t}` } }).catch(() => {});
}
export function newList(name, songs = [], together = false) {
  const id = newId();
  send(setDoc(ref("lists", id), { owner: uid(), name: name.trim().slice(0, 120) || "New playlist", about: "", together, songs, at: Date.now() }));
  return id;
}
export const editList = (id, part) => send(updateDoc(ref("lists", id), { ...part, at: Date.now() }));
export const removeList = (id) => send(deleteDoc(ref("lists", id)));
export const addToList = (id, songs) => send(updateDoc(ref("lists", id), { songs: arrayUnion(...songs), at: Date.now() }));
export const takeFromList = (id, song) => send(updateDoc(ref("lists", id), { songs: arrayRemove(song), at: Date.now() }));

export function played(p) {
  send(setDoc(ref("plays", page(new Date(p.at))), { by: uid(), p: arrayUnion(packPlay({ ...p, device: device() })) }, { merge: true }));
}
export const device = () => prefs.get().device || "Windows PC";
export function playingNow(song, ms, on) {
  if (!uid() || cloud.get().phase !== "in") return;
  send(updateDoc(ref("members", uid()), { now: { song, ms: Math.round(ms), on, device: device(), at: Date.now() } }));
}
export const editMe = (part) => send(updateDoc(ref("members", uid()), part));

/* ---------- lyrics someone pasted ---------- */

export const watchLyrics = (song, f) => onSnapshot(ref("lyrics", song), (d) => f(d.data() || null), () => f(null));
export const saveLyrics = (song, body) => send(setDoc(ref("lyrics", song), { by: uid(), body: body.slice(0, 60000), at: Date.now() }));
export const dropLyrics = (song) => send(deleteDoc(ref("lyrics", song)));

/* ---------- Wrapped ---------- */

export async function playsOf(year) {
  const s = await getDocs(query(collection(db, "plays"), where("by", "==", uid())));
  return s.docs.filter((d) => d.id.includes(`_${year}-`) || d.id.endsWith(`_${year + 1}-01`) || d.id.endsWith(`_${year - 1}-12`)).flatMap((d) => d.data().p || []).map(openPlay).filter(Boolean);
}
export const shareYear = (year, share) => send(setDoc(ref("years", `${uid()}_${year}`), { by: uid(), year, ...share, at: Date.now() }));
export async function friendYears(year) {
  const out = [];
  for (const m of cloud.get().members.filter((m) => m.id !== uid())) {
    const d = await getDoc(ref("years", `${m.id}_${year}`)).catch(() => null);
    if (d?.exists()) out.push({ member: m, ...d.data() });
  }
  return out;
}
