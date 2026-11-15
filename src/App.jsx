import { useState } from "react";
import Island from "./components/Island";
import Dock from "./components/Dock";
import Settings from "./components/Settings";
import Library from "./components/Library";
import Widgets from "./components/Widgets";
import { WallpaperProvider } from "./components/GlassBackdrop";
import { useConfig } from "./lib/config";
import { DEMO_LAYOUT, demoWallpaper } from "./lib/demoWallpaper";
import { isTauri, surfaceLabel } from "./lib/tauri";
import { useTheme } from "./hooks/useTheme";

/*
 * One bundle, three windows: the transparent "island" and "dock" surfaces
 * (tauri.conf.json) and the "settings" window (opened from Rust). Each renders
 * only its own part. Also "widgets" (desktop widgets) and "library" (App Library).
 * In a normal browser (`npm run dev`) the island, dock and widgets render over a
 * demo wallpaper; add ?surface=settings or ?surface=library to see those.
 */
export default function App() {
  const surface = surfaceLabel();
  const config = useConfig();
  const preview = surface === "preview";
  const [previewTheme, setPreviewTheme] = useState(
    () => new URLSearchParams(location.search).get("theme") ?? "system"
  );
  const theme = useTheme(!isTauri ? previewTheme : config.theme);

  if (surface === "settings") return <Settings theme={theme} />;

  return (
    <WallpaperProvider>
      {(preview || (!isTauri && surface !== "settings")) && (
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
      {(surface === "widgets" || preview) && <Widgets config={config} />}
      {(surface === "island" || preview) && <Island config={config} theme={theme} />}
      {(surface === "dock" || preview) && <Dock config={config} />}
      {surface === "library" && <Library config={config} theme={theme} />}
    </WallpaperProvider>
  );
}
