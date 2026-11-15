import { useEffect, useState } from "react";
import { invoke, listenHere } from "./tauri";

// Mirrors `Config::default()` in src-tauri/src/config.rs. The real values live in
// %APPDATA%\com.nortch.app\config.json (tray → "Edit dock apps…").
export const DEFAULT_CONFIG = {
  theme: "system",
  wallpaper: null,
  wallpaperFit: null,
  wallpaperBackground: null,
  island: { use24h: false, adaptiveColor: true, chime: true },
  dock: {
    iconSize: 50,
    magnification: 1.75,
    apps: [
      { id: "files", name: "File Explorer", icon: "auto", symbol: "folder", target: "explorer.exe" },
      { id: "chrome", name: "Google Chrome", icon: "auto", symbol: "globe", target: "chrome.exe", process: "chrome.exe" },
      { id: "firefox", name: "Firefox", icon: "auto", symbol: "globe", target: "firefox.exe", process: "firefox.exe" },
      { id: "whatsapp", name: "WhatsApp", icon: "auto", symbol: "chat", target: "whatsapp:", process: "WhatsApp.exe|WhatsApp.Root.exe" },
      { id: "instagram", name: "Instagram", icon: "auto", symbol: "camera", target: "https://www.instagram.com" },
      { id: "x", name: "X", icon: "auto", symbol: "at", target: "https://x.com" },
      { id: "spotify", name: "Spotify", icon: "auto", symbol: "music", target: "spotify:", process: "Spotify.exe" },
      { id: "claude", name: "Claude", icon: "auto", symbol: "app", target: "%LOCALAPPDATA%\\AnthropicClaude\\claude.exe", fallback: "https://claude.ai", process: "claude.exe" },
      { id: "powerpoint", name: "PowerPoint", icon: "auto", symbol: "slides", target: "powerpnt.exe", process: "POWERPNT.EXE" },
      { id: "settings", name: "Settings", icon: "auto", symbol: "settings", target: "ms-settings:", process: "SystemSettings.exe" },
      { id: "sep", kind: "separator" },
      { id: "downloads", name: "Downloads", icon: "auto", symbol: "download", target: "shell:Downloads" },
      { id: "trash", name: "Recycle Bin", icon: "auto", symbol: "trash", target: "shell:RecycleBinFolder" },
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
