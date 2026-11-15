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
    /// Bumped when defaults change in a way existing files should pick up (see `migrate`).
    #[serde(default)]
    pub config_version: u32,
    /// "system" (follow Windows' app mode), "light" or "dark".
    pub theme: String,
    pub show_island: bool,
    pub show_dock: bool,
    /// Image sampled for the dock's frosted glass. `null` = the current Windows wallpaper.
    pub wallpaper: Option<String>,
    /// "fill" | "fit" | "stretch" | "center" | "tile" | "span"; `null` = Windows' own setting.
    pub wallpaper_fit: Option<String>,
    /// Colour around a "fit"/"center" wallpaper, e.g. "#8b8cd8"; `null` = Windows' setting.
    pub wallpaper_background: Option<String>,
    pub island: IslandConfig,
    pub dock: DockConfig,
}

#[derive(Clone, Debug, Serialize, Deserialize)]
#[serde(default, rename_all = "camelCase")]
pub struct IslandConfig {
    pub use24h: bool,
    /// Tint the island, waveform and progress bar with the album art's colour.
    pub adaptive_color: bool,
    /// Play a short sound when a timer finishes.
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
#[serde(default, rename_all = "camelCase")]
pub struct DockApp {
    pub id: String,
    /// "separator" draws a divider instead of an icon.
    #[serde(skip_serializing_if = "Option::is_none")]
    pub kind: Option<String>,
    pub name: String,
    /// "auto" = the app's real Windows icon, or a path to a .png/.svg/.ico/.jpg/.webp file.
    pub icon: String,
    /// Where "auto" takes the icon from when `target` alone doesn't say, as shell parsing
    /// names separated by `|` (a path, `shell:Downloads`, `shell:AppsFolder\<AppUserModelID>`).
    #[serde(skip_serializing_if = "Option::is_none")]
    pub icon_source: Option<String>,
    /// Symbol tile used when no icon is found: windows, globe, camera, at, chat, music, folder,
    /// terminal, code, notes, calc, image, settings, download, trash, mail, video, slides, app.
    #[serde(skip_serializing_if = "Option::is_none")]
    pub symbol: Option<String>,
    /// What to open: an .exe, a folder, a URL, a URI such as `ms-settings:`, an installed app as
    /// `shell:AppsFolder\<AppUserModelID>`, or `nortch:start` (the Start menu). `%VARS%` are expanded.
    pub target: String,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub args: Option<String>,
    /// Opened instead when `target` can't be opened (e.g. app not installed → website).
    #[serde(skip_serializing_if = "Option::is_none")]
    pub fallback: Option<String>,
    /// Executable name(s) of the running app, separated by `|`. Shows the dot under the
    /// icon, and clicking brings its window forward instead of starting it again.
    #[serde(skip_serializing_if = "Option::is_none")]
    pub process: Option<String>,
}

impl Default for IslandConfig {
    fn default() -> Self {
        Self { use24h: false, adaptive_color: true, chime: true }
    }
}

fn app(id: &str, name: &str, target: &str, process: Option<&str>, symbol: &str) -> DockApp {
    DockApp {
        id: id.into(),
        name: name.into(),
        icon: "auto".into(),
        target: target.into(),
        process: process.map(Into::into),
        symbol: Some(symbol.into()),
        ..Default::default()
    }
}

impl Default for DockConfig {
    fn default() -> Self {
        Self {
            icon_size: 50.0,
            magnification: 1.75,
            apps: vec![
                start_button(),
                app("files", "File Explorer", "explorer.exe", None, "folder"),
                app("chrome", "Google Chrome", "chrome.exe", Some("chrome.exe"), "globe"),
                app("firefox", "Firefox", "firefox.exe", Some("firefox.exe"), "globe"),
                DockApp {
                    icon_source: Some(r"shell:AppsFolder\5319275A.WhatsAppDesktop_cv1g1gvanyjgm!App".into()),
                    ..app("whatsapp", "WhatsApp", "whatsapp:", Some("WhatsApp.exe|WhatsApp.Root.exe"), "chat")
                },
                DockApp {
                    icon_source: Some(r"shell:AppsFolder\SpotifyAB.SpotifyMusic_zpdnekdrzrea0!Spotify".into()),
                    ..app("spotify", "Spotify", "spotify:", Some("Spotify.exe"), "music")
                },
                DockApp {
                    fallback: Some("https://claude.ai".into()),
                    ..app("claude", "Claude", r"%LOCALAPPDATA%\AnthropicClaude\claude.exe", Some("claude.exe"), "app")
                },
                app("powerpoint", "PowerPoint", "powerpnt.exe", Some("POWERPNT.EXE"), "slides"),
                DockApp {
                    icon_source: Some(
                        r"shell:AppsFolder\windows.immersivecontrolpanel_cw5n1h2txyewy!microsoft.windows.immersivecontrolpanel".into(),
                    ),
                    ..app("settings", "Settings", "ms-settings:", Some("SystemSettings.exe"), "settings")
                },
                DockApp { id: "sep".into(), kind: Some("separator".into()), ..Default::default() },
                app("downloads", "Downloads", "shell:Downloads", None, "download"),
                app("trash", "Recycle Bin", "shell:RecycleBinFolder", None, "trash"),
            ],
        }
    }
}

/// Opens the Start menu (presses the Windows key).
fn start_button() -> DockApp {
    app("start", "Start", "nortch:start", None, "windows")
}

const CONFIG_VERSION: u32 = 2;

impl Config {
    /// One-time updates to an existing config.json when the defaults change.
    /// Returns true if anything changed.
    fn migrate(&mut self) -> bool {
        if self.config_version >= CONFIG_VERSION {
            return false;
        }
        if self.config_version < 2 {
            // v2: Start button in, Instagram + X out.
            self.dock.apps.retain(|a| a.id != "instagram" && a.id != "x");
            if !self.dock.apps.iter().any(|a| a.id == "start") {
                self.dock.apps.insert(0, start_button());
            }
        }
        self.config_version = CONFIG_VERSION;
        true
    }
}

impl Default for Config {
    fn default() -> Self {
        Self {
            config_version: CONFIG_VERSION,
            show_island: true,
            show_dock: true,
            theme: "system".into(),
            wallpaper: None,
            wallpaper_fit: None,
            wallpaper_background: None,
            island: IslandConfig::default(),
            dock: DockConfig::default(),
        }
    }
}

impl DockConfig {
    pub fn clamped(&self) -> (f64, f64) {
        (self.icon_size.clamp(28.0, 96.0), self.magnification.clamp(1.0, 2.6))
    }
}

pub struct ConfigState {
    pub path: PathBuf,
    current: RwLock<Config>,
    /// False while config.json fails to parse: then nothing is written back to it.
    writable: RwLock<bool>,
}

impl ConfigState {
    pub fn load(app: &AppHandle) -> Self {
        let dir = app
            .path()
            .app_config_dir()
            .unwrap_or_else(|_| std::env::temp_dir().join("nortch"));
        let path = dir.join("config.json");
        let (config, ok) = read_or_create(&path);
        Self { path, current: RwLock::new(config), writable: RwLock::new(ok) }
    }

    pub fn reload(&self) {
        let (config, ok) = read_or_create(&self.path);
        *self.current.write().unwrap() = config;
        *self.writable.write().unwrap() = ok;
    }

    pub fn get(&self) -> Config {
        self.current.read().unwrap().clone()
    }

    /// Change a setting from the app (tray, settings window, dock menu) and save it.
    pub fn update(&self, change: impl FnOnce(&mut Config)) {
        let mut cfg = self.current.write().unwrap();
        change(&mut cfg);
        if !*self.writable.read().unwrap() {
            // The file was broken: saving from the app replaces it (a backup is kept).
            let _ = std::fs::copy(&self.path, self.path.with_extension("json.broken"));
            *self.writable.write().unwrap() = true;
        }
        write(&self.path, &cfg);
    }
}

fn write(path: &PathBuf, cfg: &Config) {
    if let Some(dir) = path.parent() {
        let _ = std::fs::create_dir_all(dir);
    }
    if let Ok(text) = serde_json::to_string_pretty(cfg) {
        let _ = std::fs::write(path, text);
    }
}

fn read_or_create(path: &PathBuf) -> (Config, bool) {
    match std::fs::read_to_string(path) {
        Ok(text) => match serde_json::from_str::<Config>(&text) {
            Ok(mut cfg) => {
                if cfg.migrate() {
                    write(path, &cfg);
                }
                (cfg, true)
            }
            Err(e) => {
                eprintln!("[nortch] {} is invalid ({e}); using defaults", path.display());
                (Config::default(), false)
            }
        },
        Err(_) => {
            let config = Config::default();
            write(path, &config);
            (config, true)
        }
    }
}

#[tauri::command]
pub fn get_config(state: State<'_, ConfigState>) -> Config {
    state.get()
}

/// Saves the whole config from the settings window and applies it.
#[tauri::command]
pub fn save_config(app: AppHandle, config: Config, state: State<'_, ConfigState>) {
    state.update(|c| {
        let version = c.config_version;
        *c = config;
        c.config_version = version.max(c.config_version);
    });
    crate::apply_config(&app);
}
