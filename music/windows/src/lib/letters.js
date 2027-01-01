/* A song without a picture: its name is the picture. (Android: Lettered.kt.) */
const SHADES = ["#b0452e", "#2c7355", "#5b46b0", "#22689e", "#a8376b", "#94671a", "#1f7078", "#7c4391", "#4b6b2a", "#9c4a4a"];
/** Always the same color for the same name, and the same one as on the phone. */
export const shade = (name) => { let h = 0; const t = (name || "").trim().toLowerCase(); for (let i = 0; i < t.length; i++) h = (Math.imul(h, 31) + t.charCodeAt(i)) | 0; return SHADES[((h % 10) + 10) % 10]; };
/** The first letters of its first two words. (Vowel signs belong to their letter.) */
export const first = (name) => (name || "").split(/[ \-_.]/).map((w) => w.match(/[\p{L}\p{Nd}](?:\p{M}|\u200d.?)*/u)?.[0]).filter(Boolean).slice(0, 2).join("").toUpperCase() || "\u266a";
