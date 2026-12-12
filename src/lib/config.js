import { useEffect, useState } from "react";
import { invoke, listenHere } from "./tauri";

// Mirrors `Config::default()` in src-tauri/src/config.rs. The real values live in
// %APPDATA%\com.nortch.app\config.json (tray → "Edit dock apps…").
export const DEFAULT_CONFIG = {
  configVersion: 11,
  theme: "system",
  accent: "blue",
  glass: "normal",
  checkUpdates: true,
  search: { enabled: true, hotkey: "alt+space" },
  showIsland: true,
  startWithWindows: true,
  showDock: false,
  wallpaper: null,
  wallpaperFit: null,
  wallpaperBackground: null,
  island: {
    use24h: false,
    adaptiveColor: true,
    chime: true,
    shelfDrop: true,
    panels: ["media", "shelf", "apps", "shortcuts", "clock"],
    lyrics: true,
    liveLyrics: true,
    clipboard: true,
    lyricsScript: "latin",
    lyricsLook: "nortch",
    showAllApps: true,
    clockBg: "none",
    clockMedia: "",
    hud: true,
    beatGlow: true,
    shotPreview: true,
    downloads: true,
  },
  dock: {
    iconSize: 50,
    magnification: 1.75,
    shrink: false,
    collapsedApps: 3,
    alwaysOnTop: true,
    hideTaskbar: false,
    minimizeEffect: false,
    minimizeStyle: "genie",
    previews: true,
    albumTint: false,
    showRunning: true,
    webAppWindows: true,
    autoHide: true,
    iconStyle: "tiles",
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
      { id: "wifi", name: "Wi-Fi", icon: "auto", symbol: "wifi", target: "nortch:wifi" },
      { id: "bluetooth", name: "Bluetooth", icon: "auto", symbol: "bluetooth", target: "nortch:bluetooth" },
      { id: "volume", name: "Sound", icon: "auto", symbol: "volume", target: "nortch:volume" },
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
      { id: "digital", kind: "digital", x: 28, y: 28 },
      { id: "date", kind: "date", x: 214, y: 28 },
      { id: "quote", kind: "quote", x: 28, y: 214 },
      { id: "weather", kind: "weather", x: 28, y: 400 },
      { id: "notes", kind: "notes", x: 214, y: 400 },
    ],
  },
  music: {
    source: "auto",
    folder: "",
    shuffle: false,
    repeat: "all",
    inIsland: true,
    floating: false,
    floatingLocked: false,
    floatingLook: "glass",
    floatingNext: true,
    eq: "flat",
    smooth: false,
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
