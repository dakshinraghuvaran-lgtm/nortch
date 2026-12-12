import { useEffect, useState } from "react";
import { MotionConfig } from "framer-motion";
import Island from "./components/Island";
import Dock from "./components/Dock";
import Settings from "./components/Settings";
import Library from "./components/Library";
import Widgets from "./components/Widgets";
import FloatingLyrics from "./components/FloatingLyrics";
import { WallpaperProvider } from "./components/GlassBackdrop";
import { useConfig } from "./lib/config";
import { DEMO_LAYOUT, demoWallpaper } from "./lib/demoWallpaper";
import { isTauri, surfaceLabel } from "./lib/tauri";
import { Guard } from "./lib/errors";
import { setClockOffset, setZone } from "./lib/zone";
import { invoke } from "./lib/tauri";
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
  setZone(config.timeZone || "Asia/Kolkata");
  // Correct for a PC clock that has drifted: ask a time server now and every 30 minutes.
  useEffect(() => {
    const sync = () => invoke("network_time_offset", {}, null).then((ms) => ms != null && setClockOffset(ms));
    sync();
    const id = setInterval(sync, 30 * 60_000);
    return () => clearInterval(id);
  }, []);
  const preview = surface === "preview";
  const [previewTheme, setPreviewTheme] = useState(
    () => new URLSearchParams(location.search).get("theme") ?? "system"
  );
  const theme = useTheme(!isTauri ? previewTheme : config.theme);

  if (surface === "settings")
    return (
      <Guard name="settings" fallback={<SettingsCrashed />}>
        <Settings theme={theme} />
      </Guard>
    );

  return (
    <MotionConfig reducedMotion="never">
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
      {(surface === "widgets" || preview) && (
        <Guard name="widgets">
          <Widgets config={config} />
        </Guard>
      )}
      {(surface === "island" || preview) && (
        <Guard name="island">
          <Island config={config} theme={theme} />
        </Guard>
      )}
      {(surface === "dock" || preview) && (
        <Guard name="dock">
          <Dock config={config} />
        </Guard>
      )}
      {surface === "lyrics" && (
        <Guard name="lyrics">
          <FloatingLyrics config={config} />
        </Guard>
      )}
      {surface === "library" && (
        <Guard name="library">
          <Library config={config} theme={theme} />
        </Guard>
      )}
    </WallpaperProvider>
    </MotionConfig>
  );
}

function SettingsCrashed() {
  return (
    <div className="fixed inset-0 grid place-items-center bg-[#f5f5f7] p-8 text-center text-[14px] text-black/70">
      <div>
        <div className="mb-2 text-[17px] font-semibold text-black">Something went wrong in Settings</div>
        <div>It was written to nortch.log. Close this window and open it again from the tray.</div>
      </div>
    </div>
  );
}
