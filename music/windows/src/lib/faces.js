/* The greeting at the top: "Hi (name) ><". Text faces that blink and dance. (Android: words/Faces.kt.) */

/** A face: how it looks, how it looks for a moment now and then (a blink), and what taps turn it into. */
export const FACES = {
  hi: ["><", '"-"'], morning: ["(˶ᵔ ᵕ ᵔ˶)", "(˶- ᵕ -˶)"], late: ["(¬_¬)", "(-_-)"], missed: ["(｡•́︿•̀｡)", "(｡-︿-｡)"],
  offline: ["(╥﹏╥)", "(-﹏-)"], love: ["(づ｡◕‿‿◕｡)づ ♡", "(づ｡-‿‿-｡)づ ♡"], dance: ["♪ ┌(^-^)┘ ♪", "♪ └(^-^)┐ ♪"],
  liked: ["(♡‿♡)", "(-‿-)"], night: ["(-_-) zZ", "(-_-) Zz"], nolyrics: ["¯\\_(ツ)_/¯", "¯\\_(ツ)_/¯"], cool: ["(⌐■_■)", "( •_•)"],
};
/** Tapping goes through these. */
export const TAPS = [">.<", "(˶˃ ᵕ ˂˶)", "(♡‿♡)", "(≧◡≦)", "><"];

const pick = (l, n) => l[Math.abs(n) % l.length];
/**
 * What to say now. `name`; `hour` 0–23; `online`; `away`: days since the app was last open; `gift`: her
 * own things, if someone made her some; `today` "12-27"; `n`: changes every time the app opens.
 */
export function greeting({ name, hour, online = true, away = 0, gift = null, today = "", n = 0 }) {
  const who = gift?.nick || name;
  const day = gift?.days?.find((d) => d.d === today && d.t);
  const own = (gift?.hellos || []).filter((h) => h.trim());
  const say = (text, face) => ({ text, name: who, face });
  if (!online) return say("No internet,", "offline");
  // (Her own words carry the name where she's meant to be named, or not at all.)
  if (day) return { text: day.t.replaceAll("{name}", who), name: "", face: "love", special: true };
  if (away >= 3) return say("I missed you", "missed");
  if (own.length && n % 4 !== 3) return { text: pick(own, n - Math.floor(n / 4)).replaceAll("{name}", who), name: "", face: "hi" };
  if (hour < 5) return say("Still awake,", "late");
  if (hour < 11 && n % 3 !== 2) return say("Good morning", "morning");
  if (n % 3 === 1) return say(hour < 17 ? (hour < 11 ? "Good morning" : "Good afternoon") : "Good evening", hour < 11 ? "morning" : "hi");
  return say("Hi", "hi");
}
