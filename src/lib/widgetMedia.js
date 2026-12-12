import { assetUrl, isTauri } from "./tauri";

export const VIDEO_RE = /\.(mp4|m4v|webm|mov|mkv)$/i;

/** The widget's photos and videos (Settings → Customize → Add photos or videos). */
export function widgetMedia(item, opts) {
  const files = Array.isArray(opts.media) ? opts.media : [];
  const list = files.map((f) =>
    isTauri && !f.startsWith("data:")
      ? { key: f, src: assetUrl(`/wmedia/${encodeURIComponent(item.id)}/${encodeURIComponent(f)}`), video: VIDEO_RE.test(f) }
      : { key: f.slice(0, 64), src: f, video: f.startsWith("data:video") }
  );
  // The single picture of older versions.
  if (!list.length && opts.photo) {
    list.push({ key: "photo", src: isTauri ? assetUrl(`/photo/${encodeURIComponent(item.id)}?v=${opts.photo}`) : opts.photo, video: false });
  }
  return list;
}

