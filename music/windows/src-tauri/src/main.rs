//! three4's window. The app itself is the page (../../src); this keeps it running next to
//! the clock when its window is closed, and looks up lyrics (a page may not ask those services).
#![cfg_attr(not(debug_assertions), windows_subsystem = "windows")]

use std::sync::{
    atomic::{AtomicBool, Ordering},
    Mutex,
};

use tauri::{
    menu::{Menu, MenuItem, PredefinedMenuItem},
    tray::{MouseButton, MouseButtonState, TrayIconBuilder, TrayIconEvent},
    AppHandle, Emitter, LogicalSize, Manager, PhysicalPosition, PhysicalSize, WebviewWindow, WindowEvent,
};
use tauri_plugin_autostart::{MacosLauncher, ManagerExt};

mod crowd;
mod google;
mod links;
mod words;

// Nortch's lyrics finder, the same files.
#[allow(dead_code)]
#[path = "../../../../src-tauri/src/lrc.rs"]
mod lrc;
#[allow(dead_code)]
#[path = "../../../../src-tauri/src/lyric_find.rs"]
mod lyric_find;
#[allow(dead_code)]
#[path = "../../../../src-tauri/src/net.rs"]
mod net;
#[allow(dead_code)]
#[path = "../../../../src-tauri/src/romanize.rs"]
mod romanize;

/// Started by Windows itself: stay next to the clock.
const QUIET: &str = "--autostart";

/// Closing the window keeps the music going (Settings).
struct Stay(AtomicBool);

#[tauri::command]
fn set_tray(state: tauri::State<Stay>, on: bool) {
    state.0.store(on, Ordering::Relaxed);
}

/// Whether it starts with Windows; `on` changes that first.
#[tauri::command]
fn autostart(app: AppHandle, on: Option<bool>) -> Result<bool, String> {
    let a = app.autolaunch();
    match on {
        Some(true) => a.enable().map_err(|e| e.to_string())?,
        // (Turning off what isn't on is an error to Windows.)
        Some(false) if a.is_enabled().unwrap_or(false) => a.disable().map_err(|e| e.to_string())?,
        _ => {}
    }
    a.is_enabled().map_err(|e| e.to_string())
}

/// The icon on the taskbar and next to the clock: pink, or blue (Settings).
#[tauri::command]
fn color(app: AppHandle, blue: bool) -> Result<(), String> {
    let icon = if blue { Some(tauri::include_image!("icons/blue.png")) } else { app.default_window_icon().cloned() }.ok_or("no icon")?;
    if let Some(w) = app.get_webview_window("main") {
        w.set_icon(icon.clone()).map_err(|e| e.to_string())?;
    }
    if let Some(t) = app.tray_by_id("tray") {
        t.set_icon(Some(icon)).map_err(|e| e.to_string())?;
    }
    Ok(())
}

/// The window as it was before it became the small one: size, place, filled the screen.
#[derive(Default)]
struct Before(Mutex<Option<(PhysicalSize<u32>, PhysicalPosition<i32>, bool)>>);

/// The small window that stays on top: no frame, in the corner of the screen. And back.
#[tauri::command]
fn mini(w: WebviewWindow, before: tauri::State<Before>, on: bool) -> Result<(), String> {
    let mut old = before.0.lock().map_err(|e| e.to_string())?;
    let mut go = || -> tauri::Result<()> {
        if on {
            if old.is_none() {
                let full = w.is_maximized()?;
                if full {
                    w.unmaximize()?;
                }
                *old = Some((w.inner_size()?, w.outer_position()?, full));
            }
            w.set_min_size(None::<LogicalSize<f64>>)?;
            w.set_decorations(false)?;
            w.set_resizable(false)?;
            w.set_size(LogicalSize::new(400.0, 132.0))?;
            w.set_always_on_top(true)?;
            if let Some(m) = w.current_monitor()? {
                let s = m.scale_factor();
                let (at, size) = (m.position(), m.size());
                // Above the taskbar.
                w.set_position(PhysicalPosition::new(at.x + size.width as i32 - (416.0 * s) as i32, at.y + size.height as i32 - (200.0 * s) as i32))?;
            }
        } else {
            w.set_always_on_top(false)?;
            w.set_decorations(true)?;
            w.set_resizable(true)?;
            if let Some((size, at, full)) = old.take() {
                w.set_size(size)?;
                w.set_position(at)?;
                if full {
                    w.maximize()?;
                }
            }
            w.set_min_size(Some(LogicalSize::new(720.0, 560.0)))?;
        }
        Ok(())
    };
    go().map_err(|e| e.to_string())
}

fn show(app: &AppHandle) {
    if let Some(w) = app.get_webview_window("main") {
        let _ = w.show();
        let _ = w.unminimize();
        let _ = w.set_focus();
    }
}

fn main() {
    tauri::Builder::default()
        // Opened twice: the one that's running comes to the front.
        .plugin(tauri_plugin_single_instance::init(|app, _, _| show(app)))
        .plugin(tauri_plugin_autostart::init(MacosLauncher::LaunchAgent, Some(vec![QUIET])))
        .manage(Stay(AtomicBool::new(true)))
        .manage(Before::default())
        .invoke_handler(tauri::generate_handler![set_tray, autostart, mini, words::find_lyrics, google::sign_in, links::spotify, links::tube, color])
        .setup(|app| {
            let h = app.handle();
            let item = |id: &str, name: &str| MenuItem::with_id(h, id, name, true, None::<&str>);
            let menu = Menu::with_items(h, &[&item("open", "Open")?, &PredefinedMenuItem::separator(h)?, &item("toggle", "Play / Pause")?, &item("next", "Next song")?, &item("previous", "Previous song")?, &PredefinedMenuItem::separator(h)?, &item("quit", "Quit")?])?;
            let mut tray = TrayIconBuilder::with_id("tray").tooltip("three4").menu(&menu).show_menu_on_left_click(false);
            if let Some(icon) = app.default_window_icon() {
                tray = tray.icon(icon.clone());
            }
            tray.on_menu_event(|app, e| match e.id().as_ref() {
                "open" => show(app),
                "quit" => app.exit(0),
                what => {
                    let _ = app.emit("tray", what);
                }
            })
            .on_tray_icon_event(|tray, e| {
                if let TrayIconEvent::Click { button: MouseButton::Left, button_state: MouseButtonState::Up, .. } = e {
                    show(tray.app_handle());
                }
            })
            .build(app)?;
            if !std::env::args().any(|a| a == QUIET) {
                show(h);
            }
            Ok(())
        })
        .on_window_event(|w, e| {
            if let WindowEvent::CloseRequested { api, .. } = e {
                if w.state::<Stay>().0.load(Ordering::Relaxed) {
                    api.prevent_close();
                    let _ = w.hide();
                }
            }
        })
        .run(tauri::generate_context!())
        .expect("three4 couldn't start");
}
