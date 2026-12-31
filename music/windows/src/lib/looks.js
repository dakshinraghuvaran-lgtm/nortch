/* The app's looks (Android: ui/Base.kt). The colors themselves are in styles.css, under :root[data-look]. */
export const LOOKS = [["night", "Night", "#0e0d12", "#ff7a59", "#2a2634"], ["pink", "Pink & white", "#a93468", "#ffd3e3", "#f27bac"], ["sky", "Sky & white", "#2a5c9e", "#c9e1ff", "#6ba6ec"], ["violet", "Violet & white", "#5d3fa3", "#ddcfff", "#a080ea"]];
export const lookOf = (id) => (LOOKS.some((l) => l[0] === id) ? id : "night");
/** Puts it on, and remembers it so the next start doesn't begin dark and then change. */
export function wear(id) {
  document.documentElement.dataset.look = lookOf(id);
  try { localStorage.setItem("nm.look now", lookOf(id)); } catch {}
}
export const wore = () => { try { return localStorage.getItem("nm.look now"); } catch { return null; } };
