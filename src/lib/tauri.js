// Thin bridge over the Tauri API that degrades gracefully in a plain browser,
// so `npm run dev` shows a full preview (island + dock over a demo wallpaper).

export const isTauri =
  typeof window !== "undefined" && !!window.__TAURI_INTERNALS__;

export const isWindowsHost =
  typeof navigator !== "undefined" && /Windows/i.test(navigator.userAgent);

let coreP, eventP, windowP;
const core = () => (coreP ??= import("@tauri-apps/api/core"));
const events = () => (eventP ??= import("@tauri-apps/api/webviewWindow"));
const win = () => (windowP ??= import("@tauri-apps/api/window"));

/** Call a Rust command. Outside Tauri returns `fallback`. */
export async function invoke(cmd, args, fallback = null) {
  if (!isTauri) return fallback;
  try {
    const { invoke } = await core();
    return await invoke(cmd, args);
  } catch (err) {
    console.warn(`[nortch] ${cmd} failed`, err);
    return fallback;
  }
}

/** Listen to an event addressed to this window. Returns an unlisten fn. */
export function listenHere(event, handler) {
  if (!isTauri) return () => {};
  let off = () => {};
  let dead = false;
  events().then(({ getCurrentWebviewWindow }) =>
    getCurrentWebviewWindow()
      .listen(event, (e) => handler(e.payload))
      .then((un) => (dead ? un() : (off = un)))
  );
  return () => {
    dead = true;
    off();
  };
}

/** Which surface this webview renders: "island", "dock" or "preview" (browser). */
export function surfaceLabel() {
  const q = new URLSearchParams(location.search).get("surface");
  if (q) return q;
  if (!isTauri) return "preview";
  return window.__TAURI_INTERNALS__?.metadata?.currentWindow?.label ?? "island";
}

export async function currentLabelAsync() {
  if (!isTauri) return surfaceLabel();
  const { getCurrentWindow } = await win();
  return getCurrentWindow().label;
}

/** URL of a file served by the Rust `nortch://` protocol (wallpaper, custom dock icons). */
export function assetUrl(path) {
  if (!isTauri) return null;
  const base = isWindowsHost ? "http://nortch.localhost" : "nortch://localhost";
  return `${base}${path}`;
}
