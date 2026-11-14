//! User configuration: `%APPDATA%\com.nortch.app\config.json`.
//!
//! Written with defaults on first run; edit it from the tray ("Edit dock apps…")
//! and pick "Reload" to apply. A broken file is never overwritten — the
//! defaults are used until it parses again.

use std::path::PathBuf;
use std::sync::RwLock;

use serde::{Deserialize, Serialize};
use tauri::{AppHandle, Manager, State};

#[derive(Clone, Debug, Serialize, Deserialize)]
#[serde(default, rename_all = "camelCase")]
pub struct Config {
    /// Image used for the frosted glass. `null` = the current Windows wallpaper.
    pub wallpaper: Option<String>,
    /// How the wallpaper is laid out: "fill", "fit", "stretch", "center", "tile" or "span".
    /// `null` = read Windows' own setting (Settings → Personalization → Background).
    pub wallpaper_fit: Option<String>,
    /// Colour behind a "fit"/"center" wallpaper, e.g. "#8b8cd8". `null` = Windows' setting.
    pub wallpaper_background: Option<String>,
    pub island: IslandConfig,
    pub dock: DockConfig,
}

#[derive(Clone, Debug, Serialize, Deserialize)]
#[serde(default, rename_all = "camelCase")]
pub struct IslandConfig {
    pub use24h: bool,
    pub greeting: String,
    pub chime: bool,
}

#[derive(Clone, Debug, Serialize, Deserialize)]
#[serde(default, rename_all = "camelCase")]
pub struct DockConfig {
    /// Resting icon size in CSS px.
    pub icon_size: f64,
    /// Peak magnification under the cursor (1.0 = off).
    pub magnification: f64,
    pub apps: Vec<DockApp>,
}

#[derive(Clone, Debug, Default, Serialize, Deserialize)]
#[serde(default)]
pub struct DockApp {
    pub id: String,
    /// "separator" draws a gold divider instead of an icon.
    #[serde(skip_serializing_if = "Option::is_none")]
    pub kind: Option<String>,
    pub name: String,
    /// Built-in key (folder, globe, flame, terminal, code, music, notes, calc, image, settings,
    /// download, trash, mail, chat, camera, at, spark, slides, game, app, flute, lotus, peacock)
    /// or a path to a .png/.svg/.ico/.jpg/.webp file.
    pub icon: String,
    /// What to open: an .exe, a folder, a URL or a URI such as `ms-settings:`.
    /// `%VARS%` are expanded.
    pub target: String,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub args: Option<String>,
    /// Opened instead when `target` can't be opened (e.g. app not installed → website).
    #[serde(skip_serializing_if = "Option::is_none")]
    pub fallback: Option<String>,
    /// Executable name(s) that show the gold "running" dot, e.g. `Spotify.exe`
    /// (several separated by `|`).
    #[serde(skip_serializing_if = "Option::is_none")]
    pub process: Option<String>,
    /// Optional tile hue (0–360) for built-in icons.
    #[serde(skip_serializing_if = "Option::is_none")]
    pub hue: Option<f64>,
}

impl Default for IslandConfig {
    fn default() -> Self {
        Self { use24h: false, greeting: "Radhe Radhe".into(), chime: true }
    }
}

fn app(id: &str, name: &str, icon: &str, target: &str, process: Option<&str>) -> DockApp {
    DockApp {
        id: id.into(),
        name: name.into(),
        icon: icon.into(),
        target: target.into(),
        process: process.map(Into::into),
        ..Default::default()
    }
}

impl Default for DockConfig {
    fn default() -> Self {
        Self {
            icon_size: 52.0,
            magnification: 1.9,
            apps: vec![
                app("files", "File Explorer", "folder", "explorer.exe", None),
                app("chrome", "Chrome", "globe", "chrome.exe", Some("chrome.exe")),
                app("firefox", "Firefox", "flame", "firefox.exe", Some("firefox.exe")),
                app("whatsapp", "WhatsApp", "chat", "whatsapp:", Some("WhatsApp.exe|WhatsApp.Root.exe")),
                app("instagram", "Instagram", "camera", "https://www.instagram.com", None),
                app("x", "X", "at", "https://x.com", None),
                app("spotify", "Spotify", "music", "spotify:", Some("Spotify.exe")),
                DockApp {
                    fallback: Some("https://claude.ai".into()),
                    ..app("claude", "Claude", "spark", r"%LOCALAPPDATA%\AnthropicClaude\claude.exe", Some("claude.exe"))
                },
                app("powerpoint", "PowerPoint", "slides", "powerpnt.exe", Some("POWERPNT.EXE")),
                app("settings", "Settings", "settings", "ms-settings:", Some("SystemSettings.exe")),
                DockApp { id: "sep".into(), kind: Some("separator".into()), ..Default::default() },
                app("downloads", "Downloads", "download", "shell:Downloads", None),
                app("trash", "Recycle Bin", "trash", "shell:RecycleBinFolder", None),
            ],
        }
    }
}

impl Default for Config {
    fn default() -> Self {
        Self { wallpaper: None, wallpaper_fit: None, wallpaper_background: None, island: IslandConfig::default(), dock: DockConfig::default() }
    }
}

impl DockConfig {
    pub fn clamped(&self) -> (f64, f64) {
        (self.icon_size.clamp(28.0, 96.0), self.magnification.clamp(1.0, 2.6))
    }
}

pub struct ConfigState {
    pub path: PathBuf,
    pub current: RwLock<Config>,
}

impl ConfigState {
    pub fn load(app: &AppHandle) -> Self {
        let dir = app
            .path()
            .app_config_dir()
            .unwrap_or_else(|_| std::env::temp_dir().join("nortch"));
        let path = dir.join("config.json");
        let config = read_or_create(&path);
        Self { path, current: RwLock::new(config) }
    }

    pub fn reload(&self) {
        *self.current.write().unwrap() = read_or_create(&self.path);
    }

    pub fn get(&self) -> Config {
        self.current.read().unwrap().clone()
    }
}

fn read_or_create(path: &PathBuf) -> Config {
    match std::fs::read_to_string(path) {
        Ok(text) => serde_json::from_str(&text).unwrap_or_else(|e| {
            eprintln!("[nortch] {} is invalid ({e}); using defaults", path.display());
            Config::default()
        }),
        Err(_) => {
            let config = Config::default();
            if let Some(dir) = path.parent() {
                let _ = std::fs::create_dir_all(dir);
            }
            if let Ok(text) = serde_json::to_string_pretty(&config) {
                let _ = std::fs::write(path, text);
            }
            config
        }
    }
}

#[tauri::command]
pub fn get_config(state: State<'_, ConfigState>) -> Config {
    state.get()
}
