import { useEffect, useState } from "react";
import { MotionConfig } from "framer-motion";
import Island from "./components/Island";
import Dock from "./components/Dock";
import Settings from "./components/Settings";
import Library from "./components/Library";
import Widgets from "./components/Widgets";
import FloatingLyrics from "./components/FloatingLyrics";
import SearchWindow from "./components/Search";
import Previews from "./components/Previews";
import { WallpaperProvider } from "./components/GlassBackdrop";
import { useConfig } from "./lib/config";
import { DEMO_LAYOUT, demoWallpaper } from "./lib/demoWallpaper";
import { isTauri, surfaceLabel } from "./lib/tauri";
import { Guard } from "./lib/errors";
import { setClockOffset, setZone } from "./lib/zone";
import { invoke } from "./lib/tauri";
import { useTheme } from "./hooks/useTheme";
import { useNowPlaying } from "./hooks/useNowPlaying";
import { accentFor, useArtColor } from "./hooks/useArtColor";

/* Accent colours (light, dark) and glass strength (tint, blur) — Settings → General. */
const ACCENTS = {
  blue: ["#007aff", "#0a84ff"],
  purple: ["#af52de", "#bf5af2"],
  pink: ["#ff2d55", "#ff375f"],
  red: ["#ff3b30", "#ff453a"],
  orange: ["#ff9500", "#ff9f0a"],
  green: ["#28cd41", "#30d158"],
  graphite: ["#8e8e93", "#98989d"],
};
const GLASS = { clear: [0.45, 0.6], normal: [1, 1], frosted: [1.6, 1.45] };

function setVar(name, value) {
  if (value == null) document.documentElement.style.removeProperty(name);
  else document.documentElement.style.setProperty(name, value);
}

/** The accent follows the album art of the song playing. */
function AlbumAccent() {
  const media = useNowPlaying();
  const rgb = useArtColor(media?.artUrl);
  useEffect(() => {
    if (!rgb) {
      setVar("--accent", ACCENTS.blue[0]);
      setVar("--accent-dark", ACCENTS.blue[1]);
      return;
    }
    setVar("--accent", accentFor(rgb, "light"));
    setVar("--accent-dark", accentFor(rgb, "dark"));
  }, [rgb]);
  return null;
}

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
  // Accent colour and glass strength, in every window.
  const accent = config.accent ?? "blue";
  useEffect(() => {
    const [a, b] = ACCENTS[accent] ?? ACCENTS.blue;
    if (accent !== "album") {
      setVar("--accent", a);
      setVar("--accent-dark", b);
    }
    const [tint, blur] = GLASS[config.glass] ?? GLASS.normal;
    setVar("--glass", String(tint));
    setVar("--glass-blur", String(blur));
  }, [accent, config.glass]);
  const albumAccent = accent === "album" ? <AlbumAccent /> : null;

  if (surface === "settings")
    return (
      <Guard name="settings" fallback={<SettingsCrashed />}>
        {albumAccent}
        <Settings theme={theme} />
      </Guard>
    );

  return (
    <MotionConfig reducedMotion="never">
    <WallpaperProvider>
      {albumAccent}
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
      {surface === "preview" && (
        <Guard name="previews">
          <Previews />
        </Guard>
      )}
      {surface === "search" && (
        <Guard name="search">
          <SearchWindow />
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
