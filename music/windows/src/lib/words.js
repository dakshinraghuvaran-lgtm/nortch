/* Small helpers for names and numbers. */
export const clock = (ms) => {
  const s = Math.max(0, Math.floor((ms || 0) / 1000));
  const h = Math.floor(s / 3600), m = Math.floor((s % 3600) / 60);
  return (h ? `${h}:${String(m).padStart(2, "0")}` : m) + ":" + String(s % 60).padStart(2, "0");
};
export const long = (ms) => {
  const m = Math.round((ms || 0) / 60000);
  return m < 60 ? `${m} min` : `${Math.floor(m / 60)} hr ${m % 60} min`;
};
export const size = (b) => (b >= 1e9 ? `${(b / 1e9).toFixed(1)} GB` : `${Math.max(b ? 1 : 0, Math.round(b / 1e6))} MB`);
export const num = (n) => Math.round(n).toLocaleString("en-IN");
export const many = (n, word) => `${num(n)} ${word}${n === 1 ? "" : "s"}`;

/** For searching: small letters, no accents, no signs. */
export const plain = (s) => (s || "").toLowerCase().normalize("NFKD").replace(/[\u0300-\u036f]/g, "").replace(/[^\p{L}\p{M}\p{N}]+/gu, " ").trim();

/** Songs matching every word; the ones whose name starts with it first. */
export function search(songs, text) {
  const words = plain(text).split(" ").filter(Boolean);
  if (!words.length) return [];
  const all = words.join(" ");
  const found = [];
  for (const s of songs) {
    const title = plain(s.title), who = plain(s.artist), rest = plain(`${s.album} ${s.genre || ""}`);
    if (!words.every((w) => title.includes(w) || who.includes(w) || rest.includes(w))) continue;
    found.push([title.startsWith(all) ? 0 : title.includes(all) ? 1 : who.startsWith(all) ? 2 : 3, s]);
  }
  return found.sort((a, b) => a[0] - b[0] || a[1].title.localeCompare(b[1].title)).map((x) => x[1]);
}
