import Island from "./components/Island";
import Dock from "./components/Dock";
import { WallpaperProvider } from "./components/GlassBackdrop";
import { useConfig } from "./lib/config";
import { DEMO_LAYOUT, demoWallpaper } from "./lib/demoWallpaper";
import { surfaceLabel } from "./lib/tauri";

/*
 * One bundle, two transparent windows. Rust creates the windows labelled
 * "island" and "dock" (tauri.conf.json); each renders only its surface.
 * In a normal browser (`npm run dev`) both render over a demo wallpaper.
 */
export default function App() {
  const surface = surfaceLabel();
  const config = useConfig();

  return (
    <WallpaperProvider>
      {surface === "preview" && (
        <div
          className="fixed inset-0 bg-contain bg-center bg-no-repeat"
          style={{ backgroundImage: `url("${demoWallpaper()}")`, backgroundColor: DEMO_LAYOUT.background }}
        />
      )}
      {(surface === "island" || surface === "preview") && <Island config={config} />}
      {(surface === "dock" || surface === "preview") && <Dock config={config} />}
    </WallpaperProvider>
  );
}
