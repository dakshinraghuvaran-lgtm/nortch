import { useState } from "react";
import Island from "./components/Island";
import Dock from "./components/Dock";
import { WallpaperProvider } from "./components/GlassBackdrop";
import { useConfig } from "./lib/config";
import { DEMO_LAYOUT, demoWallpaper } from "./lib/demoWallpaper";
import { surfaceLabel } from "./lib/tauri";
import { useTheme } from "./hooks/useTheme";

/*
 * One bundle, two transparent windows. Rust creates the windows labelled
 * "island" and "dock" (tauri.conf.json); each renders only its surface.
 * In a normal browser (`npm run dev`) both render over a demo wallpaper.
 */
export default function App() {
  const surface = surfaceLabel();
  const config = useConfig();
  const preview = surface === "preview";
  const [previewTheme, setPreviewTheme] = useState(
    () => new URLSearchParams(location.search).get("theme") ?? "system"
  );
  const theme = useTheme(preview ? previewTheme : config.theme);

  return (
    <WallpaperProvider>
      {preview && (
        <>
          <div
            className="fixed inset-0 bg-contain bg-center bg-no-repeat"
            style={{ backgroundImage: `url("${demoWallpaper()}")`, backgroundColor: DEMO_LAYOUT.background }}
          />
          <div className="fixed bottom-4 left-4 flex gap-1 rounded-full bg-black/30 p-1 text-[12px] text-white backdrop-blur">
            {["system", "light", "dark"].map((t) => (
              <button
                key={t}
                onClick={() => setPreviewTheme(t)}
                className={`rounded-full px-3 py-1 capitalize ${previewTheme === t ? "bg-white/25" : ""}`}
              >
                {t}
              </button>
            ))}
          </div>
        </>
      )}
      {(surface === "island" || preview) && <Island config={config} theme={theme} />}
      {(surface === "dock" || preview) && <Dock config={config} />}
    </WallpaperProvider>
  );
}
