//! Nortch — one process, two transparent always-on-top windows:
//!
//! * `island` — Dynamic Island at the top centre: Now Playing (real system media),
//!   timer, clock; light/dark, tinted by the album art
//! * `dock`   — macOS dock at the bottom centre with the apps' real icons
//!
//! Window architecture follows crest (andrealo20/crest): frameless transparent
//! webviews that are click-through everywhere except over their visible shape
//! (see `hit_test.rs`).

mod assets;
mod config;
mod hit_test;
mod icons;
mod launcher;
mod media;
mod placement;
#[cfg(windows)]
mod win;

use tauri::menu::{CheckMenuItem, Menu, MenuItem, PredefinedMenuItem, Submenu};
use tauri::tray::TrayIconBuilder;
use tauri::{AppHandle, Emitter, Manager, WebviewWindow};
use tauri_plugin_autostart::{MacosLauncher, ManagerExt};

use config::ConfigState;
use hit_test::HitZones;

const SURFACES: [&str; 2] = ["island", "dock"];

fn surface(app: &AppHandle, label: &str) -> Option<WebviewWindow> {
    app.get_webview_window(label)
}

fn set_visible(app: &AppHandle, label: &str, visible: bool) {
    if let Some(w) = surface(app, label) {
        app.state::<HitZones>().set_hidden(label, !visible);
        let _ = if visible { w.show() } else { w.hide() };
        if visible {
            // Showing can drop the topmost flag on Windows; set it again.
            let _ = w.set_always_on_top(true);
        }
    }
}

/// Re-read config.json, re-place the windows and tell both pages.
fn reload(app: &AppHandle) {
    app.state::<ConfigState>().reload();
    placement::place_all(app);
    for label in SURFACES {
        let _ = app.emit_to(label, "nortch://config", ());
        let _ = app.emit_to(label, "nortch://placement", ());
    }
}

fn build_tray(app: &AppHandle) -> tauri::Result<()> {
    let island = CheckMenuItem::with_id(app, "island", "Show Island", true, true, None::<&str>)?;
    let dock = CheckMenuItem::with_id(app, "dock", "Show Dock", true, true, None::<&str>)?;
    let autostart_on = app.autolaunch().is_enabled().unwrap_or(false);
    let autostart = CheckMenuItem::with_id(app, "autostart", "Start with Windows", true, autostart_on, None::<&str>)?;
    let theme = app.state::<ConfigState>().get().theme;
    let themes = ["system", "light", "dark"].map(|t| {
        let label = match t {
            "light" => "Light",
            "dark" => "Dark",
            _ => "Match Windows",
        };
        CheckMenuItem::with_id(app, format!("theme:{t}"), label, true, theme == t, None::<&str>)
    });
    let [t_sys, t_light, t_dark] = themes;
    let (t_sys, t_light, t_dark) = (t_sys?, t_light?, t_dark?);
    let appearance = Submenu::with_items(app, "Appearance", true, &[&t_sys, &t_light, &t_dark])?;
    let theme_items = [t_sys.clone(), t_light.clone(), t_dark.clone()];
    let edit = MenuItem::with_id(app, "edit", "Edit dock apps…", true, None::<&str>)?;
    let reload_item = MenuItem::with_id(app, "reload", "Reload (config + wallpaper)", true, None::<&str>)?;
    let quit = MenuItem::with_id(app, "quit", "Quit Nortch", true, None::<&str>)?;
    let sep = || PredefinedMenuItem::separator(app);

    let menu = Menu::with_items(
        app,
        &[&island, &dock, &appearance, &sep()?, &edit, &reload_item, &autostart, &sep()?, &quit],
    )?;

    let island_c = island.clone();
    let dock_c = dock.clone();
    let autostart_c = autostart.clone();

    let mut tray = TrayIconBuilder::with_id("nortch")
        .tooltip("Nortch — Island & Dock")
        .menu(&menu)
        .show_menu_on_left_click(true)
        .on_menu_event(move |app, event| match event.id().as_ref() {
            "island" => set_visible(app, "island", island_c.is_checked().unwrap_or(true)),
            "dock" => set_visible(app, "dock", dock_c.is_checked().unwrap_or(true)),
            "autostart" => {
                let al = app.autolaunch();
                let want = autostart_c.is_checked().unwrap_or(false);
                let _ = if want { al.enable() } else { al.disable() };
            }
            "edit" => {
                let path = app.state::<ConfigState>().path.clone();
                #[cfg(windows)]
                let _ = launcher::open("notepad.exe", Some(&format!("\"{}\"", path.display())));
                #[cfg(not(windows))]
                let _ = launcher::open(&path.display().to_string(), None);
            }
            "reload" => reload(app),
            id if id.starts_with("theme:") => {
                let theme = id.trim_start_matches("theme:").to_string();
                for item in &theme_items {
                    let _ = item.set_checked(item.id().as_ref() == id);
                }
                app.state::<ConfigState>().update(|c| c.theme = theme);
                for label in SURFACES {
                    let _ = app.emit_to(label, "nortch://config", ());
                }
            }
            "quit" => app.exit(0),
            _ => {}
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
        // A second launch just re-shows the surfaces of the running one.
        .plugin(tauri_plugin_single_instance::init(|app, _args, _cwd| {
            for label in SURFACES {
                set_visible(app, label, true);
            }
        }))
        .plugin(tauri_plugin_autostart::init(MacosLauncher::LaunchAgent, None))
        .manage(HitZones::default())
        .manage(media::MediaState::default())
        .manage(icons::IconCache::default())
        .register_uri_scheme_protocol("nortch", assets::handle)
        .invoke_handler(tauri::generate_handler![
            hit_test::set_hit_rect,
            hit_test::set_hit_pinned,
            config::get_config,
            launcher::launch_app,
            launcher::running_processes,
            placement::get_placement,
            assets::wallpaper_info,
            media::media_now,
            media::media_control,
            icons::dock_icons,
        ])
        .setup(|app| {
            let handle = app.handle().clone();
            app.manage(ConfigState::load(&handle));

            placement::place_all(&handle);

            let windows: Vec<WebviewWindow> = SURFACES.iter().filter_map(|l| surface(&handle, l)).collect();
            hit_test::spawn(handle.clone(), windows.clone());
            for w in &windows {
                let _ = w.show();
                let _ = w.set_always_on_top(true);
            }

            media::spawn(handle.clone());
            build_tray(&handle)?;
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
