//! User configuration: `%APPDATA%\com.nortch.app\config.json`.
//!
//! Written with defaults on first run; changed from the settings window, or by
//! hand (then pick "Reload" in the tray). A broken file is never overwritten — the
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
    /// Open Nortch (island, widgets, everything) when you sign in to Windows.
    pub start_with_windows: bool,
    /// Time zone the clocks show (IANA name), e.g. "Asia/Kolkata".
    pub time_zone: String,
    pub show_dock: bool,
    /// Image sampled for the dock's frosted glass. `null` = the current Windows wallpaper.
    pub wallpaper: Option<String>,
    /// "fill" | "fit" | "stretch" | "center" | "tile" | "span"; `null` = Windows' own setting.
    pub wallpaper_fit: Option<String>,
    /// Colour around a "fit"/"center" wallpaper, e.g. "#8b8cd8"; `null` = Windows' setting.
    pub wallpaper_background: Option<String>,
    pub island: IslandConfig,
    pub dock: DockConfig,
    pub widgets: WidgetsConfig,
    /// Where the music in the island and the Music widget comes from.
    pub music: MusicConfig,
    /// Windows settings Nortch changed, so they can be put back (not user-facing).
    pub system: SystemState,
    /// A new feature that was just switched on and hasn't yet survived a restart.
    /// If Nortch then fails to start, that feature is switched off again.
    pub labs_pending: Option<String>,
    /// Set when a feature was switched off that way (shown once in Settings).
    pub labs_note: Option<String>,
    /// Nortch Search (a quick search box for apps, settings, sums and the web).
    pub search: SearchConfig,
    /// Accent colour: "blue", "purple", "pink", "red", "orange", "green", "graphite" or "album".
    pub accent: String,
    /// Glass of the island, dock and widgets: "clear", "normal" or "frosted".
    pub glass: String,
    /// Look for a new version of Nortch now and then.
    pub check_updates: bool,
}

#[derive(Clone, Debug, Serialize, Deserialize)]
#[serde(default, rename_all = "camelCase")]
pub struct SearchConfig {
    pub enabled: bool,
    /// "alt+space" | "ctrl+space" | "ctrl+alt+space" | "win+alt+space"
    pub hotkey: String,
}

impl Default for SearchConfig {
    fn default() -> Self {
        Self { enabled: true, hotkey: "alt+space".into() }
    }
}

/// The newer features, each off by default ("Labs" in Settings).
pub const LABS: [&str; 6] = ["widgets", "desktopDock", "openApps", "shelfDrop", "minimizeEffect", "hideTaskbar"];

impl Config {
    pub fn lab(&self, name: &str) -> bool {
        match name {
            "widgets" => self.widgets.enabled,
            "desktopDock" => !self.dock.always_on_top,
            "openApps" => self.dock.show_running,
            "shelfDrop" => self.island.shelf_drop,
            "minimizeEffect" => self.dock.minimize_effect,
            "hideTaskbar" => self.dock.hide_taskbar,
            _ => false,
        }
    }

    pub fn set_lab(&mut self, name: &str, on: bool) {
        match name {
            "widgets" => self.widgets.enabled = on,
            "desktopDock" => self.dock.always_on_top = !on,
            "openApps" => self.dock.show_running = on,
            "shelfDrop" => self.island.shelf_drop = on,
            "minimizeEffect" => self.dock.minimize_effect = on,
            "hideTaskbar" => self.dock.hide_taskbar = on,
            _ => {}
        }
    }
}

#[derive(Clone, Debug, Default, Serialize, Deserialize)]
#[serde(default, rename_all = "camelCase")]
pub struct SystemState {
    /// Windows' own "animate windows when minimizing" before the dock effect turned it off.
    pub prev_min_animate: Option<i32>,
    /// Whether the taskbar was already set to auto-hide before "hide taskbar" turned it on.
    pub taskbar_was_autohide: Option<bool>,
    /// "Start with Windows" has been switched on once (after that it's the user's choice).
    pub autostart_set: bool,
    /// Windows' own "startup apps" switch for Nortch has been cleared once (v1.9).
    pub startup_unblocked: bool,
    /// The Windows taskbar has been brought back once for the island-first layout (v8).
    pub taskbar_restored: bool,
}

#[derive(Clone, Debug, Serialize, Deserialize)]
#[serde(default, rename_all = "camelCase")]
pub struct MusicConfig {
    /// "auto" (whatever's playing), "spotify", "applemusic", "browser" (YouTube…) or
    /// "local" (your own music files, played by Nortch).
    pub source: String,
    /// Folder with your music; empty = Windows' Music folder.
    pub folder: String,
    pub shuffle: bool,
    /// "off" | "all" | "one"
    pub repeat: String,
    /// Show the music in the Dynamic Island (off: only in the Music widget).
    pub in_island: bool,
    /// Floating lyrics: a lyrics window on top of every app, moved and sized as you like.
    pub floating: bool,
    /// Clicks go through it to the app underneath (it only shows an unlock button when pointed at).
    pub floating_locked: bool,
    /// Where you left it: x, y, width, height in physical px (owned by Rust).
    #[serde(skip_serializing_if = "Option::is_none")]
    pub floating_rect: Option<Vec<i32>>,
    /// "glass" | "clear" | "colour"
    pub floating_look: String,
    /// Show the next line under the one being sung.
    pub floating_next: bool,
    /// Your music files: equalizer preset ("flat", "bass", "vocal", "treble", "loud").
    pub eq: String,
    /// Your music files: fade out and in between songs.
    pub smooth: bool,
}

impl Default for MusicConfig {
    fn default() -> Self {
        Self {
            source: "auto".into(),
            folder: String::new(),
            shuffle: false,
            repeat: "all".into(),
            in_island: true,
            floating: false,
            floating_locked: false,
            floating_rect: None,
            floating_look: "glass".into(),
            floating_next: true,
            eq: "flat".into(),
            smooth: false,
        }
    }
}

#[derive(Clone, Debug, Serialize, Deserialize)]
#[serde(default, rename_all = "camelCase")]
pub struct WidgetsConfig {
    pub enabled: bool,
    /// City for the weather widget (looked up with Open-Meteo); `null` = not set.
    pub city: Option<String>,
    pub fahrenheit: bool,
    pub items: Vec<WidgetItem>,
}

#[derive(Clone, Debug, Default, Serialize, Deserialize)]
#[serde(default, rename_all = "camelCase")]
pub struct WidgetItem {
    pub id: String,
    /// clock | calendar | weather | system | notes | music
    pub kind: String,
    /// Position in CSS px from the top-left of the screen's work area.
    pub x: f64,
    pub y: f64,
    /// The widget's own options (colours, city, title…), kept as the page sends them.
    #[serde(skip_serializing_if = "serde_json::Value::is_null")]
    pub opts: serde_json::Value,
}

impl Default for WidgetsConfig {
    fn default() -> Self {
        let w = |id: &str, x: f64, y: f64| WidgetItem { id: id.into(), kind: id.into(), x, y, opts: serde_json::Value::Null };
        Self {
            enabled: false,
            city: None,
            fahrenheit: false,
            items: vec![
                w("digital", 28.0, 28.0),
                w("date", 214.0, 28.0),
                w("quote", 28.0, 214.0),
                w("weather", 28.0, 400.0),
                w("notes", 214.0, 400.0),
            ],
        }
    }
}

#[derive(Clone, Debug, Serialize, Deserialize)]
#[serde(default, rename_all = "camelCase")]
pub struct IslandConfig {
    pub use24h: bool,
    /// Tint the island, waveform and progress bar with the album art's colour.
    pub adaptive_color: bool,
    /// Play a short sound when a timer finishes.
    pub chime: bool,
    /// Accept files dropped on the island (the Shelf). Takes effect after a restart.
    pub shelf_drop: bool,
    /// The open island's panels, in order: media, apps, shortcuts, clock, timer, shelf.
    pub panels: Vec<String>,
    /// Look up and show song lyrics.
    pub lyrics: bool,
    /// Show the line being sung in the small island while music plays.
    pub live_lyrics: bool,
    /// Keep the last 20 copied texts on the Shelf.
    pub clipboard: bool,
    /// Lyrics letters: "auto" (Tamil in Tamil, other languages in English letters), "latin"
    /// (all in English letters / Tanglish), "mixed", "native" or "both".
    pub lyrics_script: String,
    /// Lyrics view: "nortch" (default) or "echo" (big words over moving album colours).
    pub lyrics_look: String,
    /// Your own apps in the island's Apps panel (like dock entries); `null` = the dock's apps.
    #[serde(skip_serializing_if = "Option::is_none")]
    pub apps: Option<Vec<serde_json::Value>>,
    /// Show the "All Apps" tile in the Apps panel.
    pub show_all_apps: bool,
    /// Behind the island's clock: "none", an animation ("aurora", "waves", "stars",
    /// "rain", "sunset", "matrix") or "media" (your own video or photo).
    pub clock_bg: String,
    /// The video or photo for "media" (a file in widget-media/island-clock).
    pub clock_media: String,
    /// Volume, brightness and Caps Lock show as a bar in the island.
    pub hud: bool,
    /// The island glows to the beat while music plays.
    pub beat_glow: bool,
    /// A screenshot (or a copied picture) pops out of the island with Save / Open.
    pub shot_preview: bool,
    /// Downloads in progress show as a Live Activity; a finished one offers Open.
    pub downloads: bool,
}

fn default_panels() -> Vec<String> {
    ["media", "shelf", "apps", "shortcuts", "clock"].map(String::from).to_vec()
}

#[derive(Clone, Debug, Serialize, Deserialize)]
#[serde(default, rename_all = "camelCase")]
pub struct DockConfig {
    /// Resting icon size in CSS px.
    pub icon_size: f64,
    /// Peak magnification under the cursor (1.0 = off).
    pub magnification: f64,
    /// Rest as a small pill (Start + a few apps) and open fully when the pointer comes near.
    pub shrink: bool,
    /// How many apps (besides Start) the small pill shows.
    pub collapsed_apps: u32,
    /// Keep the dock above all windows. Off = it sits on the desktop: windows cover it,
    /// and pushing the pointer to the bottom edge brings it up.
    pub always_on_top: bool,
    /// Hide the Windows taskbar while Nortch runs (shown again when Nortch quits).
    pub hide_taskbar: bool,
    /// Windows shrink into their dock icon when minimized (turns off Windows' own animation).
    pub minimize_effect: bool,
    /// "genie" (the window pours into its icon) or "scale" (it shrinks into it).
    pub minimize_style: String,
    /// Point at an open app in the Dock to see live previews of its windows.
    pub previews: bool,
    /// The Dock takes on the colours of the album art while music plays.
    pub album_tint: bool,
    /// Show open apps that aren't pinned, after the divider (like a Mac).
    pub show_running: bool,
    /// Open websites in their own app window (Microsoft Edge app mode) instead of a browser tab.
    pub web_app_windows: bool,
    /// Slide away when a window (e.g. a maximized app) covers the dock; point at the
    /// bottom of the screen to bring it back.
    pub auto_hide: bool,
    /// "tiles": every app icon sits on a rounded square; "original": icons as they are.
    pub icon_style: String,
    pub apps: Vec<DockApp>,
}

#[derive(Clone, Debug, Default, Serialize, Deserialize)]
#[serde(default, rename_all = "camelCase")]
pub struct DockApp {
    pub id: String,
    /// "separator" draws a divider; "folder" holds `apps` (opens as a grid).
    #[serde(skip_serializing_if = "Option::is_none")]
    pub kind: Option<String>,
    /// Apps inside a folder.
    #[serde(skip_serializing_if = "Vec::is_empty")]
    pub apps: Vec<DockApp>,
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
        Self {
            use24h: false,
            adaptive_color: true,
            chime: true,
            shelf_drop: true,
            panels: default_panels(),
            lyrics: true,
            live_lyrics: true,
            clipboard: true,
            lyrics_script: "auto".into(),
            lyrics_look: "nortch".into(),
            apps: None,
            show_all_apps: true,
            clock_bg: "none".into(),
            clock_media: String::new(),
            hud: true,
            beat_glow: true,
            shot_preview: true,
            downloads: true,
        }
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
            shrink: false,
            collapsed_apps: 3,
            always_on_top: true,
            hide_taskbar: false,
            minimize_effect: false,
            minimize_style: "genie".into(),
            previews: true,
            album_tint: false,
            show_running: true,
            web_app_windows: true,
            auto_hide: true,
            icon_style: "tiles".into(),
            apps: vec![
                start_button(),
                task_view(),
                app("files", "File Explorer", "explorer.exe", Some("explorer.exe"), "folder"),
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
                status_item("wifi", "Wi-Fi"),
                status_item("bluetooth", "Bluetooth"),
                status_item("volume", "Sound"),
                app_library(),
                app("downloads", "Downloads", "shell:Downloads", None, "download"),
                show_desktop(),
                app("trash", "Recycle Bin", "shell:RecycleBinFolder", None, "trash"),
            ],
        }
    }
}

/// Opens the Start menu (presses the Windows key).
fn start_button() -> DockApp {
    app("start", "Start", "nortch:start", None, "windows")
}

fn task_view() -> DockApp {
    app("taskview", "Task View", "nortch:taskview", None, "taskview")
}

fn show_desktop() -> DockApp {
    app("desktop", "Show Desktop", "nortch:desktop", None, "desktop")
}

fn status_item(id: &str, name: &str) -> DockApp {
    app(id, name, &format!("nortch:{id}"), None, id)
}

fn app_library() -> DockApp {
    app("library", "App Library", "nortch:library", None, "library")
}

const CONFIG_VERSION: u32 = 12;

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
        if self.config_version < 3 {
            // v3: Task View, App Library, Show Desktop; File Explorer comes forward when open.
            let apps = &mut self.dock.apps;
            let has = |apps: &Vec<DockApp>, id: &str| apps.iter().any(|a| a.id == id);
            if !has(apps, "taskview") {
                let at = apps.iter().position(|a| a.id == "start").map_or(0, |i| i + 1);
                apps.insert(at, task_view());
            }
            if let Some(files) = apps.iter_mut().find(|a| a.id == "files" && a.process.is_none()) {
                files.process = Some("explorer.exe".into());
            }
            if !has(apps, "library") {
                let at = apps.iter().position(|a| a.kind.as_deref() == Some("separator")).map_or(apps.len(), |i| i + 1);
                apps.insert(at, app_library());
            }
            if !has(apps, "desktop") {
                let at = apps.iter().position(|a| a.id == "trash").unwrap_or(apps.len());
                apps.insert(at, show_desktop());
            }
        }
        if self.config_version < 4 {
            // v4: the newer features start switched off (Settings → Labs turns them on).
            for lab in LABS {
                self.set_lab(lab, false);
            }
        }
        if self.config_version < 8 {
            // v8: island-first. The Windows taskbar is back and the Nortch dock is off
            // (Settings → General turns it on); apps live in the island's Apps panel.
            self.show_dock = false;
            self.dock.hide_taskbar = false;
            if self.island.panels.is_empty() || self.island.panels.iter().any(|p| p == "shelf") {
                self.island.panels = default_panels();
            }
        }
        if self.config_version < 7 {
            // v7: Wi-Fi, Bluetooth and Sound in the dock; open apps shown; dock slides
            // away under windows; icons on rounded tiles.
            let apps = &mut self.dock.apps;
            let at = apps.iter().position(|a| a.kind.as_deref() == Some("separator")).map_or(apps.len(), |i| i + 1);
            for (k, (id, name)) in [("wifi", "Wi-Fi"), ("bluetooth", "Bluetooth"), ("volume", "Sound")].into_iter().enumerate() {
                if !apps.iter().any(|a| a.id == id) {
                    apps.insert((at + k).min(apps.len()), status_item(id, name));
                }
            }
            self.dock.show_running = true;
            self.dock.auto_hide = true;
            if self.dock.icon_style.is_empty() {
                self.dock.icon_style = "tiles".into();
            }
        }
        if self.config_version < 9 {
            // v9: lyrics, and the Shelf is back as files + clipboard history, with
            // dropping files on the island on. (If Nortch then fails to start, the
            // drop feature switches itself off again, like any new feature.)
            if !self.island.panels.iter().any(|p| p == "shelf") {
                let at = self.island.panels.iter().position(|p| p == "media").map_or(0, |i| i + 1);
                self.island.panels.insert(at.min(self.island.panels.len()), "shelf".into());
            }
            if !self.island.shelf_drop {
                self.island.shelf_drop = true;
                self.labs_pending = Some("shelfDrop".into());
            }
            self.island.lyrics = true;
            self.island.live_lyrics = true;
            self.island.clipboard = true;
        }
        if self.config_version < 11 {
            // v11: music sources, island apps and clock backgrounds (new fields, defaults
            // filled in when read). Nothing to change in what's there.
            if self.music.source.is_empty() {
                self.music = MusicConfig::default();
            }
        }
        if self.config_version < 12 && matches!(self.island.lyrics_script.as_str(), "" | "latin" | "native") {
            // v12: Tamil songs stay in Tamil, other foreign languages in English letters.
            self.island.lyrics_script = "auto".into();
        }
        if self.config_version < 10 {
            // v10: starting with Windows is a saved setting, re-applied at every start
            // (updating Nortch used to remove it). Lyrics in English letters by default.
            self.start_with_windows = true;
            if self.island.lyrics_script.is_empty() {
                self.island.lyrics_script = "latin".into();
            }
        }
        if self.config_version < 5 {
            // v5: the dock stays full size (shrinking to a pill is an option in Settings).
            self.dock.shrink = false;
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
            start_with_windows: true,
            time_zone: "Asia/Kolkata".into(),
            show_dock: false,
            theme: "system".into(),
            wallpaper: None,
            wallpaper_fit: None,
            wallpaper_background: None,
            island: IslandConfig::default(),
            dock: DockConfig::default(),
            widgets: WidgetsConfig::default(),
            music: MusicConfig::default(),
            system: SystemState::default(),
            labs_pending: None,
            labs_note: None,
            search: SearchConfig::default(),
            accent: "blue".into(),
            glass: "normal".into(),
            check_updates: true,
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
        *self.current.write().unwrap_or_else(std::sync::PoisonError::into_inner) = config;
        *self.writable.write().unwrap_or_else(std::sync::PoisonError::into_inner) = ok;
    }

    pub fn get(&self) -> Config {
        self.current.read().unwrap_or_else(std::sync::PoisonError::into_inner).clone()
    }

    /// Change a setting from the app (tray, settings window, dock menu) and save it.
    pub fn update(&self, change: impl FnOnce(&mut Config)) {
        let mut cfg = self.current.write().unwrap_or_else(std::sync::PoisonError::into_inner);
        change(&mut cfg);
        if !*self.writable.read().unwrap_or_else(std::sync::PoisonError::into_inner) {
            // The file was broken: saving from the app replaces it (a backup is kept).
            let _ = std::fs::copy(&self.path, self.path.with_extension("json.broken"));
            *self.writable.write().unwrap_or_else(std::sync::PoisonError::into_inner) = true;
        }
        write(&self.path, &cfg);
    }
}

fn write(path: &PathBuf, cfg: &Config) {
    if let Some(dir) = path.parent() {
        let _ = std::fs::create_dir_all(dir);
    }
    if let Ok(text) = serde_json::to_string_pretty(cfg) {
        // Never half-written, even if Nortch or the PC stops mid-save.
        if let Err(e) = crate::log::write_atomic(path, text.as_bytes()) {
            crate::log::line(format!("config: couldn't save: {e}"));
        }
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
        let system = c.system.clone(); // owned by Rust, never by the page
        let floating_rect = c.music.floating_rect.clone(); // likewise (moving the window saves it)
        // A feature that's being switched on now is "pending" until Nortch has
        // restarted fine with it.
        let turned_on = LABS.iter().find(|&&l| !c.lab(l) && config.lab(l)).map(|l| l.to_string());
        let pending = turned_on.or(c.labs_pending.clone());
        *c = config;
        c.config_version = version.max(c.config_version);
        c.system = system;
        c.music.floating_rect = floating_rect;
        c.labs_pending = pending;
    });
    if state.get().labs_pending.is_some() {
        crate::watch_new_feature(&app);
    }
    crate::apply_config(&app);
}
