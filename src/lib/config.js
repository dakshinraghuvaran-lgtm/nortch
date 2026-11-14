import { useEffect, useState } from "react";
import { invoke, listenHere } from "./tauri";

// Mirrors `Config::default()` in src-tauri/src/config.rs. The real values live in
// %APPDATA%\com.nortch.app\config.json (tray → "Edit dock apps…").
export const DEFAULT_CONFIG = {
  wallpaper: null,
  wallpaperFit: null,
  wallpaperBackground: null,
  island: { use24h: false, greeting: "Radhe Radhe", chime: true },
  dock: {
    iconSize: 52,
    magnification: 1.9,
    apps: [
      { id: "files", name: "File Explorer", icon: "folder", target: "explorer.exe" },
      { id: "chrome", name: "Chrome", icon: "globe", target: "chrome.exe", process: "chrome.exe" },
      { id: "firefox", name: "Firefox", icon: "flame", target: "firefox.exe", process: "firefox.exe" },
      { id: "whatsapp", name: "WhatsApp", icon: "chat", target: "whatsapp:", process: "WhatsApp.exe|WhatsApp.Root.exe" },
      { id: "instagram", name: "Instagram", icon: "camera", target: "https://www.instagram.com" },
      { id: "x", name: "X", icon: "at", target: "https://x.com" },
      { id: "spotify", name: "Spotify", icon: "music", target: "spotify:", process: "Spotify.exe" },
      { id: "claude", name: "Claude", icon: "spark", target: "%LOCALAPPDATA%\\AnthropicClaude\\claude.exe", fallback: "https://claude.ai", process: "claude.exe" },
      { id: "powerpoint", name: "PowerPoint", icon: "slides", target: "powerpnt.exe", process: "POWERPNT.EXE" },
      { id: "settings", name: "Settings", icon: "settings", target: "ms-settings:", process: "SystemSettings.exe" },
      { id: "sep", kind: "separator" },
      { id: "downloads", name: "Downloads", icon: "download", target: "shell:Downloads" },
      { id: "trash", name: "Recycle Bin", icon: "trash", target: "shell:RecycleBinFolder" },
    ],
  },
};

export function useConfig() {
  const [config, setConfig] = useState(DEFAULT_CONFIG);
  useEffect(() => {
    const load = () =>
      invoke("get_config", {}, DEFAULT_CONFIG).then((c) => c && setConfig(c));
    load();
    return listenHere("nortch://config", load);
  }, []);
  return config;
}
