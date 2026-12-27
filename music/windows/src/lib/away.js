/* How long the app wasn't opened, and how many times it was: for the greeting. */
import { kept } from "./store.js";
const seen = kept("seen", { at: 0, n: 0 });
export const away = seen.get().at ? (Date.now() - seen.get().at) / 864e5 : 0;
export const opened = seen.get().n;
seen.set({ at: Date.now(), n: opened + 1 });
setInterval(() => document.visibilityState === "visible" && seen.set({ at: Date.now() }), 60000);
