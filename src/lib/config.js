import { useEffect, useState } from "react";
import { invoke, listenHere } from "./tauri";

// Mirrors `Config::default()` in src-tauri/src/config.rs. The real values live in
// %APPDATA%\com.nortch.app\config.json (tray → "Edit dock apps…").
export const DEFAULT_CONFIG = {
  configVersion: 5,
  theme: "system",
  showIsland: true,
  showDock: true,
  wallpaper: null,
  wallpaperFit: null,
  wallpaperBackground: null,
  island: { use24h: false, adaptiveColor: true, chime: true, shelfDrop: false },
  dock: {
    iconSize: 50,
    magnification: 1.75,
    shrink: false,
    collapsedApps: 3,
    alwaysOnTop: true,
    hideTaskbar: false,
    minimizeEffect: false,
    showRunning: false,
    webAppWindows: true,
    apps: [
      { id: "start", name: "Start", icon: "auto", symbol: "windows", target: "nortch:start" },
      { id: "taskview", name: "Task View", icon: "auto", symbol: "taskview", target: "nortch:taskview" },
      { id: "files", name: "File Explorer", icon: "auto", symbol: "folder", target: "explorer.exe", process: "explorer.exe" },
      { id: "chrome", name: "Google Chrome", icon: "auto", symbol: "globe", target: "chrome.exe", process: "chrome.exe" },
      { id: "firefox", name: "Firefox", icon: "auto", symbol: "globe", target: "firefox.exe", process: "firefox.exe" },
      { id: "whatsapp", name: "WhatsApp", icon: "auto", symbol: "chat", target: "whatsapp:", process: "WhatsApp.exe|WhatsApp.Root.exe" },
      { id: "spotify", name: "Spotify", icon: "auto", symbol: "music", target: "spotify:", process: "Spotify.exe" },
      { id: "claude", name: "Claude", icon: "auto", symbol: "app", target: "%LOCALAPPDATA%\\AnthropicClaude\\claude.exe", fallback: "https://claude.ai", process: "claude.exe" },
      { id: "powerpoint", name: "PowerPoint", icon: "auto", symbol: "slides", target: "powerpnt.exe", process: "POWERPNT.EXE" },
      { id: "settings", name: "Settings", icon: "auto", symbol: "settings", target: "ms-settings:", process: "SystemSettings.exe" },
      { id: "sep", kind: "separator" },
      { id: "library", name: "App Library", icon: "auto", symbol: "library", target: "nortch:library" },
      { id: "downloads", name: "Downloads", icon: "auto", symbol: "download", target: "shell:Downloads" },
      { id: "desktop", name: "Show Desktop", icon: "auto", symbol: "desktop", target: "nortch:desktop" },
      { id: "trash", name: "Recycle Bin", icon: "auto", symbol: "trash", target: "shell:RecycleBinFolder" },
    ],
  },
  widgets: {
    enabled: false,
    city: null,
    fahrenheit: false,
    items: [
      { id: "clock", kind: "clock", x: 28, y: 28 },
      { id: "calendar", kind: "calendar", x: 214, y: 28 },
      { id: "weather", kind: "weather", x: 28, y: 214 },
      { id: "notes", kind: "notes", x: 214, y: 214 },
      { id: "system", kind: "system", x: 28, y: 400 },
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
