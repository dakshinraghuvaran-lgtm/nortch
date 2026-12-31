/*
 * The cloud: accounts and everything that syncs (Firebase). Firestore keeps its own copy on the
 * PC, so all of it is there offline, and what's done offline is sent when there's internet again.
 */
import { initializeApp } from "firebase/app";
import {
  initializeAuth, indexedDBLocalPersistence, onAuthStateChanged, signInWithEmailAndPassword,
  createUserWithEmailAndPassword, sendPasswordResetEmail, signOut, connectAuthEmulator, deleteUser, GoogleAuthProvider, signInWithCredential,
} from "firebase/auth";
import {
  initializeFirestore, persistentLocalCache, persistentSingleTabManager, connectFirestoreEmulator, collection, doc,
  onSnapshot, query, where, setDoc, updateDoc, deleteDoc, writeBatch, arrayUnion, arrayRemove, deleteField,
  serverTimestamp, getDocs, getDoc, FieldPath, CACHE_SIZE_UNLIMITED,
} from "firebase/firestore";
import config from "../../../cloud/config.json";
import { store, toast, prefs } from "./store.js";
import { openPlay, packPlay } from "./wrapped.js";
import { daysOf, lastDays, tasteOf } from "./mix.js";
import { finder, unwish, wish } from "./bring.js";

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
 * songs: all of them, newest first; song: by id; liked: id -> when; plays: this month's and last's;
 * left: what was playing last, on any device; notes: songs sent with a few words, to me and from me;
 * gift: what someone made for me; gifts: what I made for others (by their id).
 */
const nothing = { me: null, members: [], songs: [], song: {}, lists: [], liked: {}, plays: [], loaded: false, mine: null, notes: [], gift: null, gifts: {} };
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
  "auth/account-exists-with-different-credential": "That email already has an account with a password. Sign in with that.",
  "permission-denied": "That invite code isn't right.",
  google: "Google sign-in didn't finish. Try again.",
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
/**
 * "Continue with Google": Google wants a real browser for this, so the sign-in happens on our file
 * server's page, which hands it back to this app, locked with a key made up here (`s`).
 */
export const googleReady = !!FILES;
export async function google() {
  const raw = crypto.getRandomValues(new Uint8Array(32)), b64 = (b) => btoa(String.fromCharCode(...b)).replace(/\+/g, "-").replace(/\//g, "_").replace(/=/g, "");
  const page = `${FILES}/sign-in#k=${conf.apiKey}&p=${conf.projectId}&s=${b64(raw)}&to=`;
  const got = window.__signIn ? await window.__signIn(page) : await (await import("@tauri-apps/api/core")).invoke("sign_in", { page }).catch(() => { throw { code: "google" }; });
  const box = Uint8Array.from(atob(got.replace(/-/g, "+").replace(/_/g, "/")), (c) => c.charCodeAt(0));
  const key = await crypto.subtle.importKey("raw", raw, "AES-GCM", false, ["decrypt"]);
  const id = new TextDecoder().decode(await crypto.subtle.decrypt({ name: "AES-GCM", iv: box.subarray(0, 12) }, key, box.subarray(12)));
  return (await signInWithCredential(auth, GoogleAuthProvider.credential(id))).user;
}
export const myName = () => auth.currentUser?.displayName || "";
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
    if (!member) { member = true; everything(me, on); if (!d.data().user) firstName(d.data().name); }
  });
}

function everything(me, on) {
  const rows = (s) => s.docs.map((d) => ({ id: d.id, ...d.data() }));
  on(collection(db, "members"), (s) => { cloud.set({ members: rows(s) }); arrived(); });
  on(collection(db, "songs"), (s) => {
    shelves = Object.fromEntries(s.docs.map((d) => [d.id, d.data()]));
    const old = cloud.get().song, songs = [];
    for (const [shelf, d] of Object.entries(shelves)) for (const [id, x] of Object.entries(d.s || {})) try { songs.push(old[id]?.raw === x && old[id].by === d.by ? old[id] : openSong(id, x, d.by, shelf)); } catch (e) { console.warn(id, e); }
    songs.sort((a, b) => b.at - a.at || a.track - b.track);
    cloud.set({ songs, song: Object.fromEntries(songs.map((x) => [x.id, x])), loaded: cloud.get().loaded || !s.metadata.fromCache || !s.empty || !navigator.onLine });
    grant();
  });
  const mine = { a: [], b: [] };
  const lists = () => cloud.set({ lists: [...new Map([...mine.a, ...mine.b].map((l) => [l.id, l])).values()].sort((a, b) => (b.at || 0) - (a.at || 0)) });
  on(query(collection(db, "lists"), where("owner", "==", me)), (s) => { mine.a = rows(s); lists(); grant(); });
  on(query(collection(db, "lists"), where("together", "==", true)), (s) => { mine.b = rows(s); lists(); });
  on(ref("likes", me), (d) => cloud.set({ liked: d.data()?.songs || {} }));
  on(ref("mine", me), (d) => cloud.set({ mine: d.data() || null }));
  const notes = { a: [], b: [] };
  const post = () => cloud.set({ notes: [...notes.a, ...notes.b].sort((a, b) => b.at - a.at) });
  on(query(collection(db, "notes"), where("to", "==", me)), (s) => { notes.a = rows(s); post(); });
  on(query(collection(db, "notes"), where("from", "==", me)), (s) => { notes.b = rows(s); post(); });
  on(ref("gifts", me), (d) => cloud.set({ gift: d.data() || null }));
  on(query(collection(db, "gifts"), where("from", "==", me)), (s) => { cloud.set({ gifts: Object.fromEntries(rows(s).map((g) => [g.id, g])) }); arrived(); });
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

/* ---------- the songs: many to a document (a "shelf"), each packed small ---------- */

const ROOM = 200; // songs a shelf
let shelves = {};
const KEYS = { title: "t", artist: "a", album: "l", track: "k", year: "y", genre: "g", ms: "m", mime: "u", bytes: "b", cover: "c", color: "o", hash: "h", loud: "v", at: "d" };
export function packSong(s) {
  const o = { f: s.file.split("/").pop() };
  for (const [k, p] of Object.entries(KEYS)) if (s[k]) o[p] = s[k];
  return JSON.stringify(o);
}
export function openSong(id, raw, by, shelf) {
  const o = JSON.parse(raw);
  return { id, raw, by, shelf, file: `${by}/${o.f}`, title: o.t || "Song", artist: o.a || "", album: o.l || "", track: o.k || 0, year: o.y || 0, genre: o.g || "", ms: o.m || 0, mime: o.u || "", bytes: o.b || 0, cover: o.c || null, color: o.o || null, hash: o.h || "", loud: o.v || 0, at: o.d || 0 };
}
let fresh = {}, soon = null;
/** Added a few at a time, so everyone's app isn't told about every single song. */
export function addSong(id, s) {
  fresh[id] = packSong({ ...s, at: Date.now() });
  clearTimeout(soon);
  if (Object.keys(fresh).length >= 12) putAway(); else soon = setTimeout(putAway, 4000);
}
export function putAway() {
  clearTimeout(soon);
  const me = uid();
  let left = Object.entries(fresh);
  fresh = {};
  for (let n = 0; left.length && me; n++) {
    const id = `${me}_${n}`, here = Object.keys(shelves[id]?.s || {}).length, part = left.slice(0, Math.max(0, ROOM - here));
    if (!part.length) continue;
    left = left.slice(part.length);
    shelves[id] = { by: me, s: { ...shelves[id]?.s, ...Object.fromEntries(part) } };
    send(setDoc(ref("songs", id), { by: me, s: Object.fromEntries(part) }, { merge: true }));
  }
}
export function editSong(id, part) {
  const s = cloud.get().song[id];
  if (s) send(updateDoc(ref("songs", s.shelf), new FieldPath("s", id), packSong({ ...s, ...part })));
}
export async function removeSong(s) {
  await updateDoc(ref("songs", s.shelf), new FieldPath("s", s.id), deleteField());
  const t = await token();
  fetch(`${FILES}/${s.file}`, { method: "DELETE", headers: { Authorization: `Bearer ${t}` } }).catch(() => {});
}

/* ---------- playlists ---------- */

/** `more`: a rule (it fills itself, next.js), a cover, a few words about it. `want`: songs that aren't in the cloud yet (see wish); they join the playlist once they are. */
export function newList(name, songs = [], together = false, want = [], more = {}) {
  const id = newId();
  send(setDoc(ref("lists", id), { owner: uid(), name: name.trim().slice(0, 120) || "New playlist", about: "", together, songs, want: want.slice(0, 1500), at: Date.now(), ...more }));
  return id;
}
export const editList = (id, part) => send(updateDoc(ref("lists", id), { ...part, at: Date.now() }));
export const removeList = (id) => send(deleteDoc(ref("lists", id)));
export const addToList = (id, songs) => send(updateDoc(ref("lists", id), { songs: arrayUnion(...songs), at: Date.now() }));
export const takeFromList = (id, song) => send(updateDoc(ref("lists", id), { songs: arrayRemove(song), at: Date.now() }));

let granting = null;
function grant() {
  clearTimeout(granting);
  granting = setTimeout(() => {
    const { lists, songs } = cloud.get();
    const open = lists.filter((l) => l.owner === uid() && l.want?.length);
    if (!open.length || !songs.length) return;
    const find = finder(songs);
    for (const l of open) {
      const got = l.want.map((w) => [w, find(unwish(w))]).filter((x) => x[1]);
      if (!got.length) continue;
      send(updateDoc(ref("lists", l.id), { want: arrayRemove(...got.map((x) => x[0])), songs: arrayUnion(...got.map((x) => x[1].id)) }));
      toast(got.length === 1 ? `${got[0][1].title} joined ${l.name}.` : `${got.length} songs joined ${l.name}.`);
    }
  }, 3000);
}
export { wish };

/* ---------- what's playing, and what was played ---------- */

export function played(p) {
  send(setDoc(ref("plays", page(new Date(p.at))), { by: uid(), p: arrayUnion(packPlay({ ...p, device: device() })) }, { merge: true }));
  if (Date.now() - told > 10 * 60000) { told = Date.now(); setTimeout(tellTaste, 3000); }
}
let told = 0;
/** What friends' apps need for Blend, and how long I listen a day if I show that. */
export function tellTaste() {
  const { plays, song, me } = cloud.get();
  if (!me?.name || !uid() || !plays.length) return;
  const days = me.time ? Object.fromEntries(lastDays(daysOf(plays), 30).list.filter((d) => d.ms).map((d) => [d.day, d.ms])) : null;
  send(setDoc(ref("taste", uid()), { ...tasteOf(plays, song), days, at: Date.now() }));
}
/** Everyone's: { id: { ms, artists, songs, days } } */
export async function tastes() {
  const s = await getDocs(collection(db, "taste"));
  return Object.fromEntries(s.docs.map((d) => [d.id, d.data()]));
}
export const device = () => prefs.get().device || "Windows PC";
export function playingNow(song, ms, on) {
  if (!uid() || cloud.get().phase !== "in") return;
  const now = { song, ms: Math.round(ms), on, device: device(), at: Date.now(), mood: prefs.get().mood, speed: prefs.get().speed };
  if (cloud.get().me.quiet) send(setDoc(ref("mine", uid()), { now }));
  else send(updateDoc(ref("members", uid()), { now }));
}
/** Where I left off, on any device. */
export const left = ({ me, mine }) => (me?.quiet ? mine?.now : me?.now) || null;
/** Friends don't see what I play. */
export const quiet = (on) => editMe(on ? { quiet: true, now: null } : { quiet: false });
export function showTime(on) { editMe({ time: on }); cloud.set((v) => ({ me: { ...v.me, time: on } })); tellTaste(); }
export const editMe = (part) => send(updateDoc(ref("members", uid()), part));

/** To whoever is listening with me: a face, or a few words. */
export const sayNow = (x) => editMe({ say: { x: x.slice(0, 80), at: Date.now() } });
/** Puts a song in the queue of the friend I'm listening with. */
export const askFor = (to, song) => editMe({ ask: { to, song, at: Date.now() } });

/* ---------- @names ---------- */

export const cleanUser = (s) => s.toLowerCase().replace(/^@/, "").replace(/[^a-z0-9_.]/g, "").slice(0, 20);
/** Takes an @name. False when someone has it. */
export async function setUser(user) {
  const old = cloud.get().me.user;
  if (user === old) return true;
  if ((await getDoc(ref("names", user))).exists()) return false;
  const w = writeBatch(db);
  if (old) w.delete(ref("names", old));
  w.set(ref("names", user), { by: uid() });
  w.update(ref("members", uid()), { user });
  await w.commit();
  return true;
}
/** Everyone gets one from their name; it can be changed in Settings. */
async function firstName(name) {
  let base = cleanUser(name.replace(/\s+/g, "")).slice(0, 16);
  if (base.length < 3) base += "music";
  for (const more of ["", 1, 2, 3, Math.floor(Math.random() * 9000 + 1000)]) try { if (await setUser(base + more)) return; } catch (e) { return console.warn("name", e); }
}

/* ---------- songs sent with a few words, and something special for one person ---------- */

export const sendNote = (to, song, text) => send(setDoc(ref("notes", newId()), { from: uid(), to, song, text: text.trim().slice(0, 1000), at: Date.now(), seen: 0 }));
/** A wish, for only the two of them. */
export const sendWish = (to, text) => send(setDoc(ref("notes", newId()), { from: uid(), to, song: "", kind: "wish", text: text.trim().slice(0, 1000), at: Date.now(), seen: 0 }));
export const seeNote = (id) => send(updateDoc(ref("notes", id), { seen: Date.now() }));
export const dropNote = (id) => send(deleteDoc(ref("notes", id)));
/** { nick, hellos, color, letter, look, days: [{d: "02-14", t}], ours: [{s: song, n: words}], name } */
export const saveGift = (to, g) => send(setDoc(ref("gifts", to), { ...g, from: uid(), at: Date.now() }));
/** Something made for a @name before they joined: it's theirs once they're here. */
function arrived() {
  const { gifts, members } = cloud.get();
  for (const [to, { id, ...g }] of Object.entries(gifts)) {
    const m = to.startsWith("@") && members.find((x) => x.user === to.slice(1) && x.id !== uid());
    if (!m) continue;
    if (!gifts[m.id]) { saveGift(m.id, g); toast(`${g.nick || m.name} is here! What you made is on its way.`); }
    dropGift(to);
  }
}
export const dropGift = (to) => send(deleteDoc(ref("gifts", to)));
export const openedGift = () => send(updateDoc(ref("gifts", uid()), { opened: Date.now() }));

/* ---------- lyrics someone pasted ---------- */

export const watchLyrics = (song, f) => onSnapshot(ref("lyrics", song), (d) => f(d.data() || null), () => f(null));
export const saveLyrics = (song, body) => send(setDoc(ref("lyrics", song), { by: uid(), body: body.slice(0, 60000), at: Date.now() }));
/** Everyone's pasted lyrics: { song: words }, for finding a song by a line. */
export const pastedLyrics = async () => Object.fromEntries((await getDocs(collection(db, "lyrics"))).docs.map((d) => [d.id, d.data().body || ""]));
export const dropLyrics = (song) => send(deleteDoc(ref("lyrics", song)));

/* ---------- Wrapped ---------- */

const allPlays = () => getDocs(query(collection(db, "plays"), where("by", "==", uid())));
/** Everything I ever played, newest first. */
export const playsEver = async () => (await allPlays()).docs.flatMap((d) => d.data().p || []).map(openPlay).filter(Boolean).sort((a, b) => b.at - a.at);
export async function playsOf(year) {
  const s = await allPlays();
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
