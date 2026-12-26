//! Nortch — one process, two transparent always-on-top surfaces and a settings window:
//!
//! * `island`   — Dynamic Island at the top centre: Now Playing (real system media),
//!   timer, clock; light/dark, tinted by the album art
//! * `dock`     — macOS dock at the bottom centre with the apps' real icons
//! * `widgets`  — desktop widgets (clock, calendar, weather, system, notes, music),
//!   on the desktop layer: app windows cover them
//! * `library`  — App Library: every installed app in a full-screen grid; also
//!   shows the dock's folders
//! * `settings` — a normal window: appearance, dock editor, island options. Opens when
//!   Nortch is started from the Start menu (not at sign-in) and from the tray.
//!
//! Window architecture follows crest (andrealo20/crest): frameless transparent
//! webviews that are click-through everywhere except over their visible shape
//! (see `hit_test.rs`).

mod apps;
mod backup;
mod assets;
mod clipboard;
mod config;
mod downloads;
mod control;
mod genie;
mod hit_test;
mod hud;
mod icons;
mod launcher;
mod log;
mod lrc;
mod lyric_find;
mod lyrics;
mod media;
mod music;
mod net;
mod spectrum;
mod netclock;
mod placement;
mod preview;
mod romanize;
mod search;
mod shelf;
mod system;
mod updater;
mod widget_media;
#[cfg(windows)]
mod win;

use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::Mutex;

use tauri::menu::{CheckMenuItem, Menu, MenuEvent, MenuItem, PredefinedMenuItem, Submenu};
use tauri::tray::TrayIconBuilder;
use tauri::{AppHandle, Emitter, Manager, RunEvent, State, WebviewUrl, WebviewWindow, WebviewWindowBuilder, Wry};
use tauri_plugin_autostart::{MacosLauncher, ManagerExt};

use config::ConfigState;
use hit_test::HitZones;

/// Transparent, click-through surfaces made at startup (hit-tested by hit_test.rs).
/// The widgets and library windows are only made when they're first needed.
const SURFACES: [&str; 2] = ["island", "dock"];
const ALL_PAGES: [&str; 8] = ["island", "dock", "widgets", "library", "settings", "lyrics", "search", "preview"];
/// Passed by the "Start with Windows" entry, so sign-in doesn't pop the settings window.
const AUTOSTART_ARG: &str = "--autostart";

fn set_visible(app: &AppHandle, label: &str, visible: bool) {
    if let Some(w) = app.get_webview_window(label) {
        app.state::<HitZones>().set_hidden(label, !visible);
        if w.is_visible().unwrap_or(false) == visible {
            return;
        }
        let _ = if visible { w.show() } else { w.hide() };
        if visible && (label == "island" || label == "lyrics") {
            // Showing can drop the topmost flag on Windows; set it again.
            // (The dock and widgets live on the desktop layer: hit_test.rs keeps them there.)
            let _ = w.set_always_on_top(true);
        }
    }
}

/// Tray check items, kept in step with the config whatever changed it.
struct TrayItems {
    island: CheckMenuItem<Wry>,
    dock: CheckMenuItem<Wry>,
    widgets: CheckMenuItem<Wry>,
    lyrics: CheckMenuItem<Wry>,
    autostart: CheckMenuItem<Wry>,
    themes: Vec<CheckMenuItem<Wry>>,
}

/// Applies the current config everywhere: visibility, tray ticks, positions, pages.
pub fn apply_config(app: &AppHandle) {
    let cfg = app.state::<ConfigState>().get();
    set_visible(app, "island", cfg.show_island);
    set_visible(app, "dock", cfg.show_dock);
    if cfg.widgets.enabled && !safe() {
        ensure_widgets(app);
    }
    set_visible(app, "widgets", cfg.widgets.enabled && !safe());
    if cfg.music.floating && !safe() {
        ensure_lyrics(app);
    }
    set_visible(app, "lyrics", cfg.music.floating && !safe());
    app.state::<HitZones>().set_dock_on_top(cfg.dock.always_on_top || safe());
    search::refresh_hotkey();
    apply_system(app);
    if let Some(items) = app.try_state::<TrayItems>() {
        let _ = items.island.set_checked(cfg.show_island);
        let _ = items.dock.set_checked(cfg.show_dock);
        let _ = items.widgets.set_checked(cfg.widgets.enabled);
        let _ = items.lyrics.set_checked(cfg.music.floating);
        for item in &items.themes {
            let _ = item.set_checked(item.id().as_ref() == format!("theme:{}", cfg.theme));
        }
    }
    if let Some(w) = app.get_webview_window("settings") {
        let _ = w.set_theme(theme_of(&cfg.theme));
    }
    placement::place_all(app);
    for label in ALL_PAGES {
        let _ = app.emit_to(label, "nortch://config", ());
        let _ = app.emit_to(label, "nortch://placement", ());
    }
}

fn theme_of(theme: &str) -> Option<tauri::Theme> {
    match theme {
        "light" => Some(tauri::Theme::Light),
        "dark" => Some(tauri::Theme::Dark),
        _ => None,
    }
}

/* ---------- Windows settings Nortch changes (and puts back) ---------- */

static HIDE_TASKBAR: AtomicBool = AtomicBool::new(false);

/// Set when the previous start didn't finish (see log.rs): this session keeps the dock
/// on top and skips the widgets, the minimize effect and taskbar hiding.
pub static SAFE_MODE: AtomicBool = AtomicBool::new(false);

fn safe() -> bool {
    SAFE_MODE.load(Ordering::Relaxed)
}

#[tauri::command]
fn safe_mode() -> bool {
    safe()
}

/// The note shown once in Settings when a feature was switched off because Nortch
/// didn't start with it (and clears it).
#[tauri::command]
fn take_labs_note(state: State<'_, ConfigState>) -> Option<String> {
    let note = state.get().labs_note;
    if note.is_some() {
        state.update(|c| c.labs_note = None);
    }
    note
}

/// A new feature was just switched on: if Nortch crashes now or fails to start
/// with it, the next start switches it off again (see `config.labs_pending`).
pub fn watch_new_feature(app: &AppHandle) {
    log::begin_start();
    log::finish_start_later();
    let handle = app.clone();
    std::thread::spawn(move || {
        std::thread::sleep(std::time::Duration::from_secs(25));
        let state = handle.state::<ConfigState>();
        if state.get().labs_pending.is_some() {
            state.update(|c| c.labs_pending = None);
        }
    });
}

#[tauri::command]
fn restart_app(app: AppHandle) {
    app.restart();
}

/// Minimize effect + taskbar hiding, as the config asks. What Windows had before is
/// remembered in `config.system`, so turning an option off (or quitting) restores it.
fn apply_system(app: &AppHandle) {
    let state = app.state::<ConfigState>();
    let cfg = state.get();
    let effect = cfg.dock.minimize_effect && cfg.show_dock && !safe();
    let hide = cfg.dock.hide_taskbar && !safe();
    genie::set_enabled(effect);
    genie::set_genie(cfg.dock.minimize_style != "scale");
    if effect {
        genie::spawn(); // only once, and only when switched on
    }
    HIDE_TASKBAR.store(hide, Ordering::Relaxed);
    if hide {
        spawn_taskbar_keeper();
    }
    #[cfg(windows)]
    {
        if effect {
            if cfg.system.prev_min_animate.is_none() {
                let prev = win::min_animate().unwrap_or(1);
                state.update(|c| c.system.prev_min_animate = Some(prev));
            }
            if win::min_animate() != Some(0) {
                win::set_min_animate(0);
            }
        } else if let Some(prev) = cfg.system.prev_min_animate {
            win::set_min_animate(prev);
            state.update(|c| c.system.prev_min_animate = None);
        }

        if hide {
            if cfg.system.taskbar_was_autohide.is_none() {
                let was = win::taskbar_autohide();
                state.update(|c| c.system.taskbar_was_autohide = Some(was));
                if !was {
                    // Auto-hide frees the strip the taskbar reserves, so maximized windows fill the screen.
                    win::set_taskbar_autohide(true);
                }
            }
            win::show_taskbar(false);
        } else if let Some(was) = cfg.system.taskbar_was_autohide {
            win::show_taskbar(true);
            if !was {
                win::set_taskbar_autohide(false);
            }
            state.update(|c| c.system.taskbar_was_autohide = None);
        } else if !win::taskbar_visible() {
            // Nortch was closed while hiding it (e.g. it crashed): bring it back.
            win::show_taskbar(true);
        }
    }
}

/// On quit: give Windows back its taskbar and minimize animation.
fn restore_system(app: &AppHandle) {
    #[cfg(windows)]
    {
        let state = app.state::<ConfigState>();
        let cfg = state.get();
        if let Some(prev) = cfg.system.prev_min_animate {
            win::set_min_animate(prev);
        }
        if let Some(was) = cfg.system.taskbar_was_autohide {
            win::show_taskbar(true);
            if !was {
                win::set_taskbar_autohide(false);
            }
        }
        // Forget what was changed (it's been put back), but remember the one-time switch-on.
        state.update(|c| {
            c.system = config::SystemState {
                autostart_set: c.system.autostart_set,
                taskbar_restored: c.system.taskbar_restored,
                ..Default::default()
            }
        });
    }
    #[cfg(not(windows))]
    let _ = app;
}

/// Explorer sometimes shows the taskbar again (e.g. after a display change): hide it again.
fn spawn_taskbar_keeper() {
    static STARTED: AtomicBool = AtomicBool::new(false);
    if STARTED.swap(true, Ordering::Relaxed) {
        return;
    }
    log::supervised("taskbar", || loop {
        std::thread::sleep(std::time::Duration::from_millis(1500));
        #[cfg(windows)]
        if HIDE_TASKBAR.load(Ordering::Relaxed) && win::taskbar_visible() {
            win::show_taskbar(false);
        }
    });
}

/* ---------- windows made on demand ---------- */

/// WebView2 options for every window (they must all be the same): Tauri's defaults,
/// plus letting the island's player start a song from a click in another window.
/// Keep in step with `additionalBrowserArgs` in tauri.conf.json.
pub const BROWSER_ARGS: &str =
    "--disable-features=msWebOOUI,msPdfOOUI,msSmartScreenProtection --autoplay-policy=no-user-gesture-required";

/// A transparent, frameless, click-through surface like the island and dock.
pub(crate) fn surface_builder<'a>(app: &'a AppHandle, label: &'a str, title: &str, on_top: bool) -> WebviewWindowBuilder<'a, Wry, AppHandle> {
    WebviewWindowBuilder::new(app, label, WebviewUrl::App("index.html".into()))
        .title(title)
        .inner_size(800.0, 600.0)
        .transparent(true)
        .decorations(false)
        .shadow(false)
        .resizable(false)
        .maximizable(false)
        .minimizable(false)
        .closable(false)
        .always_on_top(on_top)
        .skip_taskbar(true)
        .visible(false)
        .focused(false)
        .disable_drag_drop_handler()
        .additional_browser_args(BROWSER_ARGS)
}

/// A page whose web process crashes or hangs reloads by itself, instead of the window
/// staying blank or frozen. If WebView2 itself goes away, Nortch restarts (not in the
/// first minute, so a broken start can't loop).
pub(crate) fn guard_page(app: &AppHandle, w: &WebviewWindow) {
    #[cfg(windows)]
    {
        let label = w.label().to_string();
        let handle = app.clone();
        let _ = w.with_webview(move |pw| unsafe {
            use webview2_com::Microsoft::Web::WebView2::Win32::*;
            let Ok(core) = pw.controller().CoreWebView2() else { return };
            let handler = webview2_com::ProcessFailedEventHandler::create(Box::new(move |sender: Option<ICoreWebView2>, args: Option<ICoreWebView2ProcessFailedEventArgs>| {
                let mut kind = COREWEBVIEW2_PROCESS_FAILED_KIND::default();
                if let Some(a) = args.as_ref() {
                    let _ = a.ProcessFailedKind(&mut kind);
                }
                log::line(format!("page '{label}': its web process stopped (kind {}); recovering", kind.0));
                if kind == COREWEBVIEW2_PROCESS_FAILED_KIND_BROWSER_PROCESS_EXITED {
                    if started_at().elapsed() > std::time::Duration::from_secs(60) {
                        handle.restart();
                    }
                } else if kind == COREWEBVIEW2_PROCESS_FAILED_KIND_RENDER_PROCESS_EXITED
                    || kind == COREWEBVIEW2_PROCESS_FAILED_KIND_RENDER_PROCESS_UNRESPONSIVE
                    || kind == COREWEBVIEW2_PROCESS_FAILED_KIND_FRAME_RENDER_PROCESS_EXITED
                {
                    if let Some(wv) = sender {
                        let _ = wv.Reload();
                    }
                }
                Ok(())
            }));
            let mut token = 0i64;
            let _ = core.add_ProcessFailed(&handler, &mut token);
        });
    }
    #[cfg(not(windows))]
    let _ = (app, w);
}

fn started_at() -> std::time::Instant {
    static AT: std::sync::OnceLock<std::time::Instant> = std::sync::OnceLock::new();
    *AT.get_or_init(std::time::Instant::now)
}

/// Makes the widgets window the first time widgets are switched on.
/// Window creation goes through the event loop (never inside a command, which
/// would deadlock on Windows).
fn ensure_widgets(app: &AppHandle) {
    if app.get_webview_window("widgets").is_some() {
        return;
    }
    let handle = app.clone();
    let _ = app.run_on_main_thread(move || {
        if handle.get_webview_window("widgets").is_some() {
            return;
        }
        log::line("widgets: creating window");
        match surface_builder(&handle, "widgets", "Nortch Widgets", false).build() {
            Ok(w) => {
                guard_page(&handle, &w);
                placement::place_all(&handle);
                hit_test::track(&handle, w.clone());
                let cfg = handle.state::<ConfigState>().get();
                set_visible(&handle, "widgets", cfg.widgets.enabled && !safe());
            }
            Err(e) => log::line(format!("widgets: {e}")),
        }
    });
}

/* ---------- floating lyrics ---------- */

/// Makes the floating lyrics window the first time it's switched on: on top of every app,
/// where you left it (default: low in the middle of the screen, above the Dock).
fn ensure_lyrics(app: &AppHandle) {
    if app.get_webview_window("lyrics").is_some() {
        return;
    }
    let handle = app.clone();
    let _ = app.run_on_main_thread(move || {
        if handle.get_webview_window("lyrics").is_some() {
            return;
        }
        log::line("lyrics: creating floating window");
        let built = surface_builder(&handle, "lyrics", "Nortch Lyrics", true)
            .resizable(true)
            .min_inner_size(240.0, 64.0)
            .inner_size(760.0, 150.0)
            .build();
        match built {
            Ok(w) => {
                guard_page(&handle, &w);
                let cfg = handle.state::<ConfigState>().get();
                let rect = cfg.music.floating_rect.clone().filter(|r| r.len() == 4 && r[2] >= 120 && r[3] >= 40 && on_some_monitor(&w, r));
                if let Some(r) = rect {
                    let _ = w.set_size(tauri::PhysicalSize::new(r[2] as u32, r[3] as u32));
                    let _ = w.set_position(tauri::PhysicalPosition::new(r[0], r[1]));
                } else if let Ok(Some(mon)) = w.primary_monitor() {
                    let s = mon.scale_factor();
                    let (pw, ph) = ((760.0 * s) as i32, (150.0 * s) as i32);
                    let x = mon.position().x + (mon.size().width as i32 - pw) / 2;
                    let y = mon.position().y + mon.size().height as i32 - ph - (170.0 * s) as i32;
                    let _ = w.set_position(tauri::PhysicalPosition::new(x, y));
                }
                watch_lyrics_rect(&handle, &w);
                hit_test::track(&handle, w.clone());
                set_visible(&handle, "lyrics", cfg.music.floating && !safe());
            }
            Err(e) => log::line(format!("lyrics: {e}")),
        }
    });
}

/// Is a saved rect still on a connected monitor (a second screen may be gone)?
fn on_some_monitor(w: &WebviewWindow, r: &[i32]) -> bool {
    let (cx, cy) = (r[0] + r[2] / 2, r[1] + r[3] / 2);
    w.available_monitors().map_or(true, |list| {
        list.iter().any(|m| {
            let (p, sz) = (m.position(), m.size());
            cx >= p.x && cx < p.x + sz.width as i32 && cy >= p.y && cy < p.y + sz.height as i32
        })
    })
}

/// Saves where the floating lyrics are, a moment after you stop moving or sizing them
/// (one waiting thread at a time, however many move events a drag sends).
fn watch_lyrics_rect(app: &AppHandle, w: &WebviewWindow) {
    static WAITING: AtomicBool = AtomicBool::new(false);
    static LAST: Mutex<Option<std::time::Instant>> = Mutex::new(None);
    let handle = app.clone();
    let win = w.clone();
    w.on_window_event(move |e| {
        if !matches!(e, tauri::WindowEvent::Moved(_) | tauri::WindowEvent::Resized(_)) {
            return;
        }
        *LAST.lock().unwrap_or_else(std::sync::PoisonError::into_inner) = Some(std::time::Instant::now());
        if WAITING.swap(true, Ordering::Relaxed) {
            return;
        }
        let (handle, win) = (handle.clone(), win.clone());
        std::thread::spawn(move || {
            loop {
                std::thread::sleep(std::time::Duration::from_millis(250));
                let last = *LAST.lock().unwrap_or_else(std::sync::PoisonError::into_inner);
                if last.is_none_or(|t| t.elapsed() >= std::time::Duration::from_millis(700)) {
                    break;
                }
            }
            WAITING.store(false, Ordering::Relaxed);
            if !win.is_visible().unwrap_or(false) {
                return;
            }
            if let (Ok(p), Ok(sz)) = (win.outer_position(), win.outer_size()) {
                if sz.width >= 120 && sz.height >= 40 && p.x > -20000 {
                    handle
                        .state::<ConfigState>()
                        .update(|c| c.music.floating_rect = Some(vec![p.x, p.y, sz.width as i32, sz.height as i32]));
                }
            }
        });
    });
}

/// Move the floating lyrics with the mouse (from a press on them).
#[tauri::command]
fn lyrics_window_drag(window: WebviewWindow) -> Result<(), String> {
    window.start_dragging().map_err(|e| e.to_string())
}

/// Size the floating lyrics from an edge or corner: "n", "ne", "e", "se", "s", "sw", "w", "nw".
#[tauri::command]
fn lyrics_window_resize(window: tauri::Window, edge: String) -> Result<(), String> {
    use tauri_runtime::ResizeDirection as D;
    let dir = match edge.as_str() {
        "n" => D::North,
        "ne" => D::NorthEast,
        "e" => D::East,
        "se" => D::SouthEast,
        "s" => D::South,
        "sw" => D::SouthWest,
        "w" => D::West,
        _ => D::NorthWest,
    };
    window.start_resize_dragging(dir).map_err(|e| e.to_string())
}

/* ---------- App Library ---------- */

/// What the library window should show once its page has loaded (first open).
#[derive(Default)]
struct LibraryPending(Mutex<Option<serde_json::Value>>);

/// Shows the App Library (or one of the dock's folders when `folder` is its id).
/// `anchor` is where it zooms out of, in the library window's CSS px.
pub fn open_library(app: &AppHandle, open: Option<serde_json::Value>) {
    let payload = match open {
        Some(v @ serde_json::Value::Object(_)) => v,
        _ => serde_json::json!({ "folder": null, "anchor": null }),
    };
    if let Some(w) = app.get_webview_window("library") {
        placement::place_all(app);
        let _ = w.show();
        let _ = w.set_always_on_top(true);
        let _ = w.set_focus();
        let _ = app.emit_to("library", "library://open", payload);
        return;
    }
    // First time: make the window; its page asks for `payload` when it's ready.
    *app.state::<LibraryPending>().0.lock().unwrap_or_else(std::sync::PoisonError::into_inner) = Some(payload);
    let handle = app.clone();
    let _ = app.run_on_main_thread(move || {
        if handle.get_webview_window("library").is_some() {
            return;
        }
        log::line("library: creating window");
        match surface_builder(&handle, "library", "Nortch App Library", true).focused(true).build() {
            Ok(w) => {
                guard_page(&handle, &w);
                placement::place_all(&handle);
                hit_test::track_other(&handle, &w);
                let _ = w.show();
                let _ = w.set_focus();
            }
            Err(e) => log::line(format!("library: {e}")),
        }
    });
}

/// From the library page when it has loaded: what to open first.
#[tauri::command]
fn library_ready(state: State<'_, LibraryPending>) -> Option<serde_json::Value> {
    state.0.lock().unwrap_or_else(std::sync::PoisonError::into_inner).take()
}

#[derive(serde::Deserialize)]
struct Anchor {
    x: f64,
    y: f64,
    w: f64,
    h: f64,
}

/// From the dock: open the library / a folder, zooming out of the clicked icon.
#[tauri::command]
fn show_library(
    app: AppHandle,
    window: WebviewWindow,
    folder: Option<String>,
    panel: Option<String>,
    anchor: Option<Anchor>,
) {
    // The library covers the primary monitor: convert the anchor into its CSS px.
    let rel = anchor.and_then(|a| {
        let mon = window.primary_monitor().ok().flatten()?;
        let (from, scale) = (window.outer_position().ok()?, window.scale_factor().ok()?);
        let dx = (from.x - mon.position().x) as f64 / scale;
        let dy = (from.y - mon.position().y) as f64 / scale;
        Some(serde_json::json!({ "x": a.x + dx, "y": a.y + dy, "w": a.w, "h": a.h }))
    });
    open_library(&app, Some(serde_json::json!({ "folder": folder, "panel": panel, "anchor": rel })));
}

#[tauri::command]
fn hide_library(app: AppHandle) {
    if let Some(w) = app.get_webview_window("library") {
        let _ = w.hide();
    }
}

/// Re-read config.json from disk and apply it.
fn reload(app: &AppHandle) {
    app.state::<ConfigState>().reload();
    apply_config(app);
}

pub fn open_settings(app: &AppHandle) {
    open_settings_at(app, None);
}

/// Opens the settings window, optionally on a page ("general", "dock", "island", "widgets").
pub fn open_settings_at(app: &AppHandle, page: Option<&str>) {
    if let Some(w) = app.get_webview_window("settings") {
        let _ = w.unminimize();
        let _ = w.show();
        let _ = w.set_focus();
        if let Some(p) = page {
            let _ = app.emit_to("settings", "settings://page", p);
        }
        return;
    }
    let theme = theme_of(&app.state::<ConfigState>().get().theme);
    let url = match page {
        Some(p) => format!("index.html?page={p}"),
        None => "index.html".into(),
    };
    let built = WebviewWindowBuilder::new(app, "settings", WebviewUrl::App(url.into()))
        .title("Nortch")
        .inner_size(820.0, 680.0)
        .min_inner_size(680.0, 520.0)
        .center()
        .resizable(true)
        .theme(theme)
        .focused(true)
        .additional_browser_args(BROWSER_ARGS)
        .build();
    match built {
        Ok(w) => guard_page(app, &w),
        Err(e) => log::line(format!("settings window: {e}")),
    }
}

#[tauri::command]
async fn show_settings(app: AppHandle, page: Option<String>) {
    open_settings_at(&app, page.as_deref());
}

#[tauri::command(async)]
fn get_autostart(app: AppHandle) -> bool {
    app.autolaunch().is_enabled().unwrap_or(false) && !startup_blocked()
}

#[tauri::command(async)]
fn set_autostart(app: AppHandle, enabled: bool) -> Result<(), String> {
    let al = app.autolaunch();
    let r = if enabled { al.enable() } else { al.disable() };
    app.state::<ConfigState>().update(|c| c.start_with_windows = enabled);
    if let Some(items) = app.try_state::<TrayItems>() {
        let _ = items.autostart.set_checked(enabled && al.is_enabled().unwrap_or(false));
    }
    for label in ALL_PAGES {
        let _ = app.emit_to(label, "nortch://config", ());
    }
    log::line(format!("startup: Start with Windows {}", if enabled { "on" } else { "off" }));
    r.map_err(|e| e.to_string())
}

/// Windows keeps its own on/off for each startup app (Settings → Apps → Startup,
/// Task Manager → Startup apps) next to the Run entry. Registering Nortch sets it to "on".
#[cfg(windows)]
fn startup_blocked() -> bool {
    use windows_sys::Win32::System::Registry::{RegGetValueW, HKEY_CURRENT_USER, RRF_RT_REG_BINARY};
    const KEY: &str = r"Software\Microsoft\Windows\CurrentVersion\Explorer\StartupApproved\Run";
    let mut buf = [0u8; 12];
    let mut len = buf.len() as u32;
    let ok = unsafe {
        RegGetValueW(
            HKEY_CURRENT_USER,
            win::wide(KEY).as_ptr(),
            win::wide("Nortch").as_ptr(),
            RRF_RT_REG_BINARY,
            std::ptr::null_mut(),
            buf.as_mut_ptr().cast(),
            &mut len,
        )
    } == 0;
    // First byte: 2 or 6 = on, 3 or 7 = off.
    ok && len > 0 && buf[0] & 1 == 1
}

#[cfg(not(windows))]
fn startup_blocked() -> bool {
    false
}

/// Opens %APPDATA%\com.nortch.app (config.json, nortch.log) in File Explorer.
#[tauri::command(async)]
fn open_log_folder() {
    let _ = launcher::open(&log::dir().display().to_string(), None);
}

/// Opens nortch.log in Notepad (what went wrong, to send for a fix).
#[tauri::command(async)]
fn open_log_file() {
    let path = log::dir().join("nortch.log");
    #[cfg(windows)]
    let _ = launcher::open("notepad.exe", Some(&format!("\"{}\"", path.display())));
    #[cfg(not(windows))]
    let _ = launcher::open(&path.display().to_string(), None);
}

#[tauri::command]
fn open_config_file(state: State<'_, ConfigState>) {
    let path = state.path.clone();
    #[cfg(windows)]
    let _ = launcher::open("notepad.exe", Some(&format!("\"{}\"", path.display())));
    #[cfg(not(windows))]
    let _ = launcher::open(&path.display().to_string(), None);
}

/// Where the Photo widget's own pictures are kept.
pub fn photo_path(id: &str) -> std::path::PathBuf {
    let safe: String = id.chars().filter(|c| c.is_ascii_alphanumeric() || *c == '-' || *c == '_').collect();
    log::dir().join("photos").join(format!("{safe}.jpg"))
}

/// From Settings: a picture for a Photo widget (already scaled down by the page), as base64 JPEG.
#[tauri::command(async)]
fn save_widget_photo(id: String, data: String) -> Result<(), String> {
    use base64::Engine;
    let bytes = base64::engine::general_purpose::STANDARD
        .decode(data.trim_start_matches("data:image/jpeg;base64,"))
        .map_err(|e| e.to_string())?;
    let path = photo_path(&id);
    if let Some(dir) = path.parent() {
        let _ = std::fs::create_dir_all(dir);
    }
    std::fs::write(path, bytes).map_err(|e| e.to_string())
}

/// A note's file: the first Notes widget keeps `notes.txt`; each other one has its own.
fn note_path(app: &AppHandle, id: Option<&str>) -> Option<std::path::PathBuf> {
    let dir = app.path().app_config_dir().ok()?;
    match id.filter(|i| !i.is_empty() && *i != "notes") {
        None => Some(dir.join("notes.txt")),
        Some(i) => {
            let safe: String = i
                .chars()
                .map(|c| if c.is_ascii_alphanumeric() || c == '-' || c == '_' { c } else { '_' })
                .take(64)
                .collect();
            Some(dir.join("notes").join(format!("{safe}.txt")))
        }
    }
}

/// A Notes widget's text (its own file, so typing doesn't rewrite config.json).
#[tauri::command(async)]
fn load_note(app: AppHandle, id: Option<String>) -> String {
    note_path(&app, id.as_deref()).and_then(|p| std::fs::read_to_string(p).ok()).unwrap_or_default()
}

#[tauri::command(async)]
fn save_note(app: AppHandle, id: Option<String>, text: String) -> Result<(), String> {
    let path = note_path(&app, id.as_deref()).ok_or("no folder for notes")?;
    log::write_atomic(&path, text.as_bytes()).map_err(|e| {
        log::line(format!("notes: couldn't save: {e}"));
        e.to_string()
    })
}

/// A text box on a widget was clicked: make sure the keys go to this window.
#[tauri::command]
fn focus_window(window: WebviewWindow) {
    let _ = window.set_focus();
}

#[tauri::command]
fn quit_app(app: AppHandle) {
    app.exit(0);
}

/* ---------- dock & widget right-click menus ---------- */

/// The open-but-unpinned app a dock menu was shown for (menu events only carry an id).
#[derive(Default)]
struct MenuContext {
    running: Mutex<Option<launcher::OpenApp>>,
}

#[derive(serde::Deserialize)]
#[serde(rename_all = "camelCase")]
struct RunningArg {
    exe: String,
    path: String,
    name: String,
}

fn is_running(process: &Option<String>) -> bool {
    #[cfg(windows)]
    {
        let names: Vec<String> = process.as_deref().unwrap_or("").split('|').map(|n| n.trim().to_lowercase()).collect();
        win::app_windows().iter().any(|w| names.contains(&w.exe))
    }
    #[cfg(not(windows))]
    {
        let _ = process;
        false
    }
}

#[tauri::command]
async fn dock_menu(
    window: WebviewWindow,
    index: Option<usize>,
    running: Option<RunningArg>,
    state: State<'_, ConfigState>,
    ctx: State<'_, MenuContext>,
) -> Result<(), String> {
    let app = window.app_handle();
    let apps = state.get().dock.apps;
    let build = || -> tauri::Result<Option<Menu<Wry>>> {
        let menu = Menu::new(app)?;
        let item = |id: String, text: &str, enabled: bool| MenuItem::with_id(app, id, text, enabled, None::<&str>);
        let sep = || PredefinedMenuItem::separator(app);
        if let Some(r) = &running {
            *ctx.running.lock().unwrap_or_else(std::sync::PoisonError::into_inner) = Some(launcher::OpenApp { exe: r.exe.clone(), path: r.path.clone(), name: r.name.clone() });
            menu.append(&item("run:keep".into(), "Keep in Dock", true)?)?;
            menu.append(&item("run:quit".into(), "Quit", true)?)?;
        } else {
            let Some(i) = index else { return Ok(None) };
            let Some(entry) = apps.get(i) else { return Ok(None) };
            let kind = entry.kind.as_deref().unwrap_or("app");
            if kind != "separator" {
                menu.append(&item(format!("dock:open:{i}"), "Open", true)?)?;
                if kind == "app" && entry.process.is_some() && is_running(&entry.process) {
                    menu.append(&item(format!("dock:quit:{i}"), "Quit", true)?)?;
                }
                menu.append(&sep()?)?;
            }
            menu.append(&item(format!("dock:left:{i}"), "Move Left", i > 0)?)?;
            menu.append(&item(format!("dock:right:{i}"), "Move Right", i + 1 < apps.len())?)?;
            if kind == "app" && !entry.target.starts_with("nortch:") {
                let folders = Submenu::new(app, "Move to Folder", true)?;
                for (fi, f) in apps.iter().enumerate().filter(|(_, a)| a.kind.as_deref() == Some("folder")) {
                    folders.append(&item(format!("dock:tofolder:{i}:{fi}"), &f.name, true)?)?;
                }
                folders.append(&item(format!("dock:newfolder:{i}"), "New Folder", true)?)?;
                menu.append(&folders)?;
            }
            if kind == "folder" {
                menu.append(&item(format!("dock:ungroup:{i}"), "Ungroup Folder", true)?)?;
            }
            menu.append(&item(format!("dock:remove:{i}"), "Remove from Dock", true)?)?;
        }
        menu.append(&sep()?)?;
        menu.append(&item("dock:settings".into(), "Dock Settings…", true)?)?;
        Ok(Some(menu))
    };
    match build().map_err(|e| e.to_string())? {
        Some(menu) => window.popup_menu(&menu).map_err(|e| e.to_string()),
        None => Ok(()),
    }
}

#[tauri::command]
async fn widget_menu(window: WebviewWindow, id: String) -> Result<(), String> {
    let app = window.app_handle();
    let menu = (|| -> tauri::Result<Menu<Wry>> {
        let menu = Menu::new(app)?;
        menu.append(&MenuItem::with_id(app, format!("widget:remove:{id}"), "Remove Widget", true, None::<&str>)?)?;
        menu.append(&PredefinedMenuItem::separator(app)?)?;
        menu.append(&MenuItem::with_id(app, "widget:settings", "Edit Widgets…", true, None::<&str>)?)?;
        Ok(menu)
    })()
    .map_err(|e| e.to_string())?;
    window.popup_menu(&menu).map_err(|e| e.to_string())
}

fn on_menu(app: &AppHandle, event: &MenuEvent) {
    let id = event.id().as_ref();
    let state = app.state::<ConfigState>();
    if let Some(rest) = id.strip_prefix("widget:") {
        if rest == "settings" {
            open_settings_at(app, Some("widgets"));
        } else if let Some(wid) = rest.strip_prefix("remove:") {
            state.update(|c| c.widgets.items.retain(|w| w.id != wid));
            apply_config(app);
        }
        return;
    }
    if let Some(rest) = id.strip_prefix("run:") {
        let Some(r) = app.state::<MenuContext>().running.lock().unwrap_or_else(std::sync::PoisonError::into_inner).take() else { return };
        match rest {
            "keep" => {
                state.update(|c| {
                    let mut entry = config::DockApp {
                        id: format!("app-{}", r.exe.trim_end_matches(".exe")),
                        name: r.name.clone(),
                        icon: "auto".into(),
                        symbol: Some("app".into()),
                        target: r.path.clone(),
                        process: Some(r.exe.clone()),
                        ..Default::default()
                    };
                    while c.dock.apps.iter().any(|a| a.id == entry.id) {
                        entry.id.push('+');
                    }
                    let at = c.dock.apps.iter().position(|a| a.kind.as_deref() == Some("separator")).unwrap_or(c.dock.apps.len());
                    c.dock.apps.insert(at, entry);
                });
                apply_config(app);
            }
            "quit" => {
                let _ = launcher::quit_process(r.exe);
            }
            _ => {}
        }
        return;
    }
    let Some(rest) = id.strip_prefix("dock:") else { return };
    if rest == "settings" {
        open_settings_at(app, Some("dock"));
        return;
    }
    let mut parts = rest.split(':');
    let action = parts.next().unwrap_or("");
    let index = parts.next().and_then(|i| i.parse::<usize>().ok()).unwrap_or(usize::MAX);
    let extra = parts.next().and_then(|i| i.parse::<usize>().ok());
    let entry = state.get().dock.apps.get(index).cloned();
    match action {
        "open" => {
            if let Some(a) = entry {
                if a.kind.as_deref() == Some("folder") {
                    open_library(app, Some(serde_json::json!({ "folder": a.id })));
                } else {
                    let _ = launcher::launch_app(app.clone(), a.target, a.args, a.fallback, a.process);
                }
            }
        }
        "quit" => {
            if let Some(p) = entry.and_then(|a| a.process) {
                let _ = launcher::quit_process(p);
            }
        }
        "remove" | "left" | "right" | "tofolder" | "newfolder" | "ungroup" => {
            state.update(|c| {
                let apps = &mut c.dock.apps;
                if index >= apps.len() {
                    return;
                }
                match action {
                    "remove" => {
                        apps.remove(index);
                    }
                    "left" | "right" => {
                        let other = if action == "left" { index.wrapping_sub(1) } else { index + 1 };
                        if other < apps.len() {
                            apps.swap(index, other);
                        }
                    }
                    "tofolder" => {
                        if let Some(fi) = extra.filter(|&f| f < apps.len() && f != index) {
                            let item = apps.remove(index);
                            let fi = if fi > index { fi - 1 } else { fi };
                            apps[fi].apps.push(item);
                        }
                    }
                    "newfolder" => {
                        let item = apps.remove(index);
                        let mut id = "folder".to_string();
                        while apps.iter().any(|a| a.id == id) {
                            id.push('+');
                        }
                        apps.insert(
                            index,
                            config::DockApp {
                                id,
                                kind: Some("folder".into()),
                                name: "Folder".into(),
                                symbol: Some("folder".into()),
                                apps: vec![item],
                                ..Default::default()
                            },
                        );
                    }
                    "ungroup" => {
                        let folder = apps.remove(index);
                        for (k, child) in folder.apps.into_iter().enumerate() {
                            apps.insert(index + k, child);
                        }
                    }
                    _ => {}
                }
            });
            apply_config(app);
        }
        _ => {}
    }
}

/* ---------- tray ---------- */

fn build_tray(app: &AppHandle) -> tauri::Result<()> {
    let cfg = app.state::<ConfigState>().get();
    let settings = MenuItem::with_id(app, "settings", "Settings…", true, None::<&str>)?;
    let island = CheckMenuItem::with_id(app, "island", "Show Island", true, cfg.show_island, None::<&str>)?;
    let dock = CheckMenuItem::with_id(app, "dock", "Show Dock", true, cfg.show_dock, None::<&str>)?;
    let widgets = CheckMenuItem::with_id(app, "widgets", "Show Widgets", true, cfg.widgets.enabled, None::<&str>)?;
    let lyrics = CheckMenuItem::with_id(app, "lyrics", "Floating Lyrics", true, cfg.music.floating, None::<&str>)?;
    let library = MenuItem::with_id(app, "library", "App Library", true, None::<&str>)?;
    let autostart_on = app.state::<ConfigState>().get().start_with_windows;
    let autostart = CheckMenuItem::with_id(app, "autostart", "Start with Windows", true, autostart_on, None::<&str>)?;
    let mut themes = Vec::new();
    for (t, label) in [("system", "Match Windows"), ("light", "Light"), ("dark", "Dark")] {
        themes.push(CheckMenuItem::with_id(app, format!("theme:{t}"), label, true, cfg.theme == t, None::<&str>)?);
    }
    let appearance = Submenu::with_items(app, "Appearance", true, &[&themes[0], &themes[1], &themes[2]])?;
    let reload_item = MenuItem::with_id(app, "reload", "Reload", true, None::<&str>)?;
    let quit = MenuItem::with_id(app, "quit", "Quit Nortch", true, None::<&str>)?;
    let sep = || PredefinedMenuItem::separator(app);

    let menu = Menu::with_items(
        app,
        &[&settings, &library, &sep()?, &island, &dock, &widgets, &lyrics, &appearance, &sep()?, &autostart, &reload_item, &sep()?, &quit],
    )?;
    app.manage(TrayItems {
        island: island.clone(),
        dock: dock.clone(),
        widgets: widgets.clone(),
        lyrics: lyrics.clone(),
        autostart: autostart.clone(),
        themes,
    });

    let mut tray = TrayIconBuilder::with_id("nortch")
        .tooltip("Nortch")
        .menu(&menu)
        .show_menu_on_left_click(true)
        .on_menu_event(move |app, event| {
            let state = app.state::<ConfigState>();
            match event.id().as_ref() {
                "settings" => open_settings(app),
                "library" => open_library(app, None),
                "widgets" => {
                    let on = widgets.is_checked().unwrap_or(true);
                    state.update(|c| c.widgets.enabled = on);
                    apply_config(app);
                }
                "lyrics" => {
                    let on = lyrics.is_checked().unwrap_or(false);
                    state.update(|c| c.music.floating = on);
                    apply_config(app);
                }
                "island" => {
                    let on = island.is_checked().unwrap_or(true);
                    state.update(|c| c.show_island = on);
                    apply_config(app);
                }
                "dock" => {
                    let on = dock.is_checked().unwrap_or(true);
                    state.update(|c| c.show_dock = on);
                    apply_config(app);
                }
                "autostart" => {
                    let _ = set_autostart(app.clone(), autostart.is_checked().unwrap_or(false));
                }
                "reload" => reload(app),
                id if id.starts_with("theme:") => {
                    let theme = id.trim_start_matches("theme:").to_string();
                    state.update(|c| c.theme = theme);
                    apply_config(app);
                }
                "quit" => app.exit(0),
                _ => {}
            }
        });
    if let Some(icon) = app.default_window_icon() {
        tray = tray.icon(icon.clone());
    }
    tray.build(app)?;
    Ok(())
}

/// `nortch.exe --extract-icon <shell item> <out.png> <size>` (see main.rs).
pub fn extract_icon_cli(args: &[String]) -> i32 {
    let (Some(item), Some(out)) = (args.first(), args.get(1)) else { return 2 };
    let size = args.get(2).and_then(|s| s.parse().ok()).unwrap_or(64);
    #[cfg(windows)]
    unsafe {
        use windows::Win32::System::Com::{CoInitializeEx, COINIT_APARTMENTTHREADED};
        let _ = CoInitializeEx(None, COINIT_APARTMENTTHREADED);
    }
    match icons::imp::extract_with(item, size, true) {
        Some(png) if std::fs::write(out, &png).is_ok() => 0,
        _ => 1,
    }
}

#[cfg_attr(mobile, tauri::mobile_entry_point)]
pub fn run() {
    log::init_early();
    // An earlier Nortch that hangs would swallow every new start (the single-instance
    // plugin hands the launch to it and waits): end it first.
    #[cfg(windows)]
    win::end_stuck_instances();
    tauri::Builder::default()
        // Starting Nortch again while it runs opens its settings window.
        .plugin(tauri_plugin_single_instance::init(|app, args, _cwd| {
            if !args.iter().any(|a| a == AUTOSTART_ARG) {
                open_settings(app);
            }
        }))
        .plugin(tauri_plugin_autostart::init(MacosLauncher::LaunchAgent, Some(vec![AUTOSTART_ARG])))
        .manage(HitZones::default())
        .manage(media::MediaState::default())
        .manage(music::MusicState::default())
        .manage(icons::IconCache::default())
        .manage(apps::AppsState::default())
        .manage(apps::IconWorker::start())
        .manage(shelf::ShelfState::default())
        .manage(lyrics::LyricsState::default())
        .manage(clipboard::ClipState::default())
        .manage(MenuContext::default())
        .manage(LibraryPending::default())
        .register_asynchronous_uri_scheme_protocol("nortch", assets::handle_async)
        .on_menu_event(|app, event| on_menu(app, &event))
        .invoke_handler(tauri::generate_handler![
            hit_test::set_hit_rect,
            hit_test::set_hit_pinned,
            config::get_config,
            config::save_config,
            launcher::launch_app,
            launcher::running_processes,
            placement::get_placement,
            assets::wallpaper_info,
            media::media_now,
            media::media_control,
            media::local_media_update,
            media::media_open_app,
            music::music_library,
            music::music_pick_folder,
            music::local_control,
            lyrics_window_drag,
            lyrics_window_resize,
            spectrum::set_spectrum,
            clipboard::save_screenshot,
            updater::check_update,
            backup::backup_settings,
            preview::dock_preview,
            media::sleep_timer,
            media::sleep_state,
            preview::preview_activate,
            preview::preview_close,
            backup::restore_settings,
            search::search_files,
            search::open_url,
            search::fx_rate,
            search::hide_search,
            search::open_search,
            updater::install_update,
            focus_window,
            media::media_open_source,
            launcher::quick_action,
            netclock::network_time_offset,
            control::control_status,
            control::set_volume,
            control::set_mute,
            control::set_radio,
            control::wifi_networks,
            control::wifi_connect,
            control::wifi_disconnect,
            control::bluetooth_devices,
            icons::dock_icons,
            apps::installed_apps,
            dock_menu,
            widget_menu,
            show_settings,
            show_library,
            hide_library,
            launcher::open_apps,
            launcher::quit_process,
            hit_test::set_hit_rects,
            genie::set_dock_targets,
            system::system_stats,
            system::drives,
            system::net_bytes,
            widget_media::pick_widget_media,
            widget_media::remove_widget_media,
            shelf::shelf_list,
            shelf::shelf_add,
            shelf::shelf_remove,
            shelf::shelf_clear,
            shelf::shelf_open,
            shelf::shelf_reveal,
            shelf::shelf_copy,
            shelf::shelf_drag,
            shelf::shelf_reorder,
            lyrics::lyrics_now,
            lyrics::lyrics_fix,
            clipboard::clip_list,
            clipboard::clip_remove,
            clipboard::clip_clear,
            clipboard::clip_paste,
            save_note,
            load_note,
            save_widget_photo,
            safe_mode,
            restart_app,
            take_labs_note,
            library_ready,
            log::log_js,
            get_autostart,
            set_autostart,
            open_config_file,
            open_log_folder,
            open_log_file,
            quit_app,
        ])
        .setup(|app| {
            let handle = app.handle().clone();
            // Only the instance that actually starts gets here (a second launch is handed to
            // the running one by the single-instance plugin before this).
            let missed = log::begin_start();
            let failed_before = missed >= 1;
            // Safe mode only after two unfinished starts in a row: one alone is usually the
            // installer closing Nortch during an update, or a double launch.
            SAFE_MODE.store(missed >= 2, Ordering::Relaxed);
            log::line(format!(
                "start: Nortch {}{}",
                env!("CARGO_PKG_VERSION"),
                match missed {
                    0 => String::new(),
                    1 => " (the last start didn't finish; starting normally)".into(),
                    n => format!(" (SAFE MODE: the last {n} starts didn't finish)"),
                }
            ));
            app.manage(ConfigState::load(&handle));
            let cfg = handle.state::<ConfigState>().get();
            log::line("setup: config loaded");
            {
                let cfg = cfg.clone();
                std::thread::spawn(move || widget_media::prune(&cfg));
            }
            if failed_before {
                // A feature switched on just before the failed start is the likely cause: switch it off.
                if let Some(lab) = cfg.labs_pending.clone() {
                    log::line(format!("labs: '{lab}' was on when Nortch failed to start; switching it off"));
                    handle.state::<ConfigState>().update(|c| {
                        c.set_lab(&lab, false);
                        c.labs_pending = None;
                        c.labs_note = Some(lab.clone());
                    });
                }
            }
            let cfg = handle.state::<ConfigState>().get();
            // The island is made here (not from the config) so dropping files on it can be
            // switched on or off.
            if let Some(conf) = handle.config().app.windows.iter().find(|w| w.label == "island").cloned() {
                let mut b = WebviewWindowBuilder::from_config(&handle, &conf)?;
                if !cfg.island.shelf_drop || safe() {
                    b = b.disable_drag_drop_handler();
                }
                b.build()?;
            }
            log::line("setup: island created");

            // "Start with Windows" is a saved setting (on unless switched off in Settings or the
            // tray), written again at every start: installing an update removes Windows' entry,
            // and the path must point at this copy of nortch.exe.
            let al = handle.autolaunch();
            if cfg.start_with_windows && cfg.system.startup_unblocked && startup_blocked() {
                // Switched off in Windows' own Startup apps list since: that's the user's choice.
                handle.state::<ConfigState>().update(|c| c.start_with_windows = false);
                log::line("startup: switched off in Windows' Startup apps; leaving it off");
            } else if cfg.start_with_windows {
                // (This also clears an older "off" in that list, once.)
                match al.enable() {
                    Ok(()) => log::line("startup: Start with Windows is on"),
                    Err(e) => log::line(format!("startup: couldn't register Start with Windows: {e}")),
                }
                if !cfg.system.startup_unblocked {
                    handle.state::<ConfigState>().update(|c| {
                        c.system.startup_unblocked = true;
                        c.system.autostart_set = true;
                    });
                }
            } else if al.is_enabled().unwrap_or(false) {
                let _ = al.disable();
            }
            if std::env::args().any(|a| a == AUTOSTART_ARG) {
                log::line("startup: started by Windows at sign-in");
            }

            placement::place_all(&handle);
            log::line("setup: windows placed");

            started_at();
            let windows: Vec<WebviewWindow> = SURFACES.iter().filter_map(|l| handle.get_webview_window(l)).collect();
            for w in &windows {
                guard_page(&handle, w);
            }
            handle.state::<HitZones>().set_dock_on_top(cfg.dock.always_on_top || safe());
            hit_test::spawn(handle.clone(), windows, Vec::new());
            set_visible(&handle, "island", cfg.show_island);
            set_visible(&handle, "dock", cfg.show_dock);
            log::line("setup: surfaces shown");
            apply_system(&handle);
            log::line("setup: system settings applied");
            // Island-first layout: make sure the Windows taskbar shows (once; it can be
            // set to auto-hide again in Windows' settings).
            #[cfg(windows)]
            if !cfg.system.taskbar_restored {
                if !cfg.dock.hide_taskbar {
                    if win::taskbar_autohide() {
                        win::set_taskbar_autohide(false);
                    }
                    win::show_taskbar(true);
                }
                handle.state::<ConfigState>().update(|c| c.system.taskbar_restored = true);
                log::line("startup: Windows taskbar shown");
            }
            if cfg.widgets.enabled && !safe() {
                ensure_widgets(&handle);
            }
            if cfg.music.floating && !safe() {
                ensure_lyrics(&handle);
            }

            media::spawn(handle.clone());
            hud::spawn(handle.clone());
            updater::spawn(handle.clone());
            search::spawn(handle.clone());
            if !safe() {
                downloads::spawn(handle.clone());
            }
            shelf::load(&handle);
            if !safe() {
                clipboard::spawn(handle.clone());
            }
            build_tray(&handle)?;
            log::line("setup: tray ready");

            // Opened from the Start menu / desktop (not at sign-in): show the settings window,
            // so starting the app visibly does something.
            if !std::env::args().any(|a| a == AUTOSTART_ARG) || safe() {
                open_settings(&handle);
            }
            log::line("setup: done");
            log::finish_start_later();
            // A feature switched on last session has now survived a start: it's fine.
            if !failed_before && cfg.labs_pending.is_some() {
                watch_new_feature(&handle);
            }
            Ok(())
        })
        .on_window_event(|window, event| {
            // Monitor / DPI changes: put the surfaces back in place.
            if let tauri::WindowEvent::ScaleFactorChanged { .. } = event {
                let app = window.app_handle().clone();
                placement::place_all(&app);
                for label in SURFACES {
                    let _ = app.emit_to(label, "nortch://placement", ());
                }
            }
        })
        .build(tauri::generate_context!())
        .expect("error while starting Nortch")
        .run(|app, event| {
            if let RunEvent::Exit = event {
                restore_system(app);
                log::clean_exit();
            }
        });
}
