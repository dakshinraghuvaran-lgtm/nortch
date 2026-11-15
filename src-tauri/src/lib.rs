//! Nortch — one process, two transparent always-on-top surfaces and a settings window:
//!
//! * `island`   — Dynamic Island at the top centre: Now Playing (real system media),
//!   timer, clock; light/dark, tinted by the album art
//! * `dock`     — macOS dock at the bottom centre with the apps' real icons
//! * `settings` — a normal window: appearance, dock editor, island options. Opens when
//!   Nortch is started from the Start menu (not at sign-in) and from the tray.
//!
//! Window architecture follows crest (andrealo20/crest): frameless transparent
//! webviews that are click-through everywhere except over their visible shape
//! (see `hit_test.rs`).

mod apps;
mod assets;
mod config;
mod hit_test;
mod icons;
mod launcher;
mod log;
mod media;
mod placement;
#[cfg(windows)]
mod win;

use tauri::menu::{CheckMenuItem, Menu, MenuEvent, MenuItem, PredefinedMenuItem, Submenu};
use tauri::tray::TrayIconBuilder;
use tauri::{AppHandle, Emitter, Manager, State, WebviewUrl, WebviewWindow, WebviewWindowBuilder, Wry};
use tauri_plugin_autostart::{MacosLauncher, ManagerExt};

use config::ConfigState;
use hit_test::HitZones;

const SURFACES: [&str; 2] = ["island", "dock"];
const ALL_PAGES: [&str; 3] = ["island", "dock", "settings"];
/// Passed by the "Start with Windows" entry, so sign-in doesn't pop the settings window.
const AUTOSTART_ARG: &str = "--autostart";

fn set_visible(app: &AppHandle, label: &str, visible: bool) {
    if let Some(w) = app.get_webview_window(label) {
        app.state::<HitZones>().set_hidden(label, !visible);
        let _ = if visible { w.show() } else { w.hide() };
        if visible {
            // Showing can drop the topmost flag on Windows; set it again.
            let _ = w.set_always_on_top(true);
        }
    }
}

/// Tray check items, kept in step with the config whatever changed it.
struct TrayItems {
    island: CheckMenuItem<Wry>,
    dock: CheckMenuItem<Wry>,
    autostart: CheckMenuItem<Wry>,
    themes: Vec<CheckMenuItem<Wry>>,
}

/// Applies the current config everywhere: visibility, tray ticks, positions, pages.
pub fn apply_config(app: &AppHandle) {
    let cfg = app.state::<ConfigState>().get();
    set_visible(app, "island", cfg.show_island);
    set_visible(app, "dock", cfg.show_dock);
    if let Some(items) = app.try_state::<TrayItems>() {
        let _ = items.island.set_checked(cfg.show_island);
        let _ = items.dock.set_checked(cfg.show_dock);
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

/// Re-read config.json from disk and apply it.
fn reload(app: &AppHandle) {
    app.state::<ConfigState>().reload();
    apply_config(app);
}

pub fn open_settings(app: &AppHandle) {
    if let Some(w) = app.get_webview_window("settings") {
        let _ = w.unminimize();
        let _ = w.show();
        let _ = w.set_focus();
        return;
    }
    let theme = theme_of(&app.state::<ConfigState>().get().theme);
    let built = WebviewWindowBuilder::new(app, "settings", WebviewUrl::App("index.html".into()))
        .title("Nortch")
        .inner_size(820.0, 680.0)
        .min_inner_size(680.0, 520.0)
        .center()
        .resizable(true)
        .theme(theme)
        .focused(true)
        .build();
    if let Err(e) = built {
        log::line(format!("settings window: {e}"));
    }
}

#[tauri::command]
async fn show_settings(app: AppHandle) {
    open_settings(&app);
}

#[tauri::command]
fn get_autostart(app: AppHandle) -> bool {
    app.autolaunch().is_enabled().unwrap_or(false)
}

#[tauri::command]
fn set_autostart(app: AppHandle, enabled: bool) -> Result<(), String> {
    let al = app.autolaunch();
    let r = if enabled { al.enable() } else { al.disable() };
    if let Some(items) = app.try_state::<TrayItems>() {
        let _ = items.autostart.set_checked(al.is_enabled().unwrap_or(false));
    }
    r.map_err(|e| e.to_string())
}

#[tauri::command]
fn open_config_file(state: State<'_, ConfigState>) {
    let path = state.path.clone();
    #[cfg(windows)]
    let _ = launcher::open("notepad.exe", Some(&format!("\"{}\"", path.display())));
    #[cfg(not(windows))]
    let _ = launcher::open(&path.display().to_string(), None);
}

#[tauri::command]
fn quit_app(app: AppHandle) {
    app.exit(0);
}

/* ---------- dock right-click menu ---------- */

#[tauri::command]
async fn dock_menu(window: WebviewWindow, index: usize, state: State<'_, ConfigState>) -> Result<(), String> {
    let apps = state.get().dock.apps;
    let Some(entry) = apps.get(index) else { return Ok(()) };
    let app = window.app_handle();
    let is_sep = entry.kind.as_deref() == Some("separator");
    let build = || -> tauri::Result<Menu<Wry>> {
        let menu = Menu::new(app)?;
        if !is_sep {
            menu.append(&MenuItem::with_id(app, format!("dock:open:{index}"), format!("Open {}", entry.name), true, None::<&str>)?)?;
            menu.append(&PredefinedMenuItem::separator(app)?)?;
        }
        menu.append(&MenuItem::with_id(app, format!("dock:left:{index}"), "Move Left", index > 0, None::<&str>)?)?;
        menu.append(&MenuItem::with_id(app, format!("dock:right:{index}"), "Move Right", index + 1 < apps.len(), None::<&str>)?)?;
        menu.append(&MenuItem::with_id(app, format!("dock:remove:{index}"), "Remove from Dock", true, None::<&str>)?)?;
        menu.append(&PredefinedMenuItem::separator(app)?)?;
        menu.append(&MenuItem::with_id(app, "dock:settings", "Dock Settings…", true, None::<&str>)?)?;
        Ok(menu)
    };
    let menu = build().map_err(|e| e.to_string())?;
    window.popup_menu(&menu).map_err(|e| e.to_string())
}

fn on_dock_menu(app: &AppHandle, event: &MenuEvent) {
    let id = event.id().as_ref();
    let Some(rest) = id.strip_prefix("dock:") else { return };
    if rest == "settings" {
        open_settings(app);
        return;
    }
    let (action, index) = match rest.split_once(':') {
        Some((a, i)) => (a, i.parse::<usize>().unwrap_or(usize::MAX)),
        None => return,
    };
    let state = app.state::<ConfigState>();
    match action {
        "open" => {
            if let Some(a) = state.get().dock.apps.get(index) {
                let _ = launcher::launch_app(a.target.clone(), a.args.clone(), a.fallback.clone(), a.process.clone());
            }
        }
        "remove" => {
            state.update(|c| {
                if index < c.dock.apps.len() {
                    c.dock.apps.remove(index);
                }
            });
            apply_config(app);
        }
        "left" | "right" => {
            state.update(|c| {
                let other = if action == "left" { index.wrapping_sub(1) } else { index + 1 };
                if index < c.dock.apps.len() && other < c.dock.apps.len() {
                    c.dock.apps.swap(index, other);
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
    let autostart_on = app.autolaunch().is_enabled().unwrap_or(false);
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
        &[&settings, &sep()?, &island, &dock, &appearance, &sep()?, &autostart, &reload_item, &sep()?, &quit],
    )?;
    app.manage(TrayItems { island: island.clone(), dock: dock.clone(), autostart: autostart.clone(), themes });

    let mut tray = TrayIconBuilder::with_id("nortch")
        .tooltip("Nortch")
        .menu(&menu)
        .show_menu_on_left_click(true)
        .on_menu_event(move |app, event| {
            let state = app.state::<ConfigState>();
            match event.id().as_ref() {
                "settings" => open_settings(app),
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

#[cfg_attr(mobile, tauri::mobile_entry_point)]
pub fn run() {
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
        .manage(icons::IconCache::default())
        .manage(apps::AppsState::default())
        .manage(apps::IconWorker::start())
        .register_asynchronous_uri_scheme_protocol("nortch", assets::handle_async)
        .on_menu_event(|app, event| on_dock_menu(app, &event))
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
            icons::dock_icons,
            apps::installed_apps,
            dock_menu,
            show_settings,
            get_autostart,
            set_autostart,
            open_config_file,
            quit_app,
        ])
        .setup(|app| {
            let handle = app.handle().clone();
            if let Ok(dir) = handle.path().app_config_dir() {
                log::init(dir);
            }
            app.manage(ConfigState::load(&handle));
            let cfg = handle.state::<ConfigState>().get();

            // Re-register "Start with Windows" so it carries --autostart (older builds didn't).
            let al = handle.autolaunch();
            if al.is_enabled().unwrap_or(false) {
                let _ = al.enable();
            }

            placement::place_all(&handle);

            let windows: Vec<WebviewWindow> = SURFACES.iter().filter_map(|l| handle.get_webview_window(l)).collect();
            hit_test::spawn(handle.clone(), windows.clone());
            set_visible(&handle, "island", cfg.show_island);
            set_visible(&handle, "dock", cfg.show_dock);

            media::spawn(handle.clone());
            build_tray(&handle)?;

            // Opened from the Start menu / desktop (not at sign-in): show the settings window,
            // so starting the app visibly does something.
            if !std::env::args().any(|a| a == AUTOSTART_ARG) {
                open_settings(&handle);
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
        .run(tauri::generate_context!())
        .expect("error while running Nortch");
}
