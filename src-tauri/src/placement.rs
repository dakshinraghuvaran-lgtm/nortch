//! Positions the windows: island at the top centre of the primary monitor,
//! dock at the bottom centre of the screen (where the taskbar is).

use serde::Serialize;
use tauri::{AppHandle, LogicalSize, Manager, PhysicalPosition, WebviewWindow};

use crate::config::ConfigState;

pub const ISLAND_W: f64 = 600.0;
pub const ISLAND_H: f64 = 300.0;

/// Window size the dock needs for its icons at full magnification + label.
/// Keep in sync with `Dock.jsx` (DOCK_GAP, DOCK_PAD, SEP_WIDTH, BOTTOM_GAP, LABEL_ROOM).
fn dock_size(app: &AppHandle) -> (f64, f64) {
    let cfg = app.state::<ConfigState>().get().dock;
    let (base, mag) = cfg.clamped();
    let gap = (base * 0.08).round();
    let pad = (base * 0.11).round();
    let n_icons = cfg.apps.iter().filter(|a| a.kind.as_deref() != Some("separator")).count() as f64;
    let n_seps = cfg.apps.len() as f64 - n_icons;
    let rest = n_icons * base + n_seps * 17.0 + gap * (cfg.apps.len().max(1) - 1) as f64 + pad * 2.0;
    // Under the cursor ~3 icons grow; allow for their combined growth on either side
    // (the dock grows towards the side with more icons, like a Mac), and for a few
    // open-but-unpinned apps after the divider.
    let running = if cfg.show_running { base * 6.0 } else { 0.0 };
    let width = rest + running + base * (mag - 1.0) * 5.0 + 40.0;
    let height = base * mag + pad + 6.0 + 44.0 + 14.0;
    (width.ceil(), height.ceil())
}

fn monitor(w: &WebviewWindow) -> Option<tauri::Monitor> {
    w.primary_monitor().ok().flatten().or_else(|| w.current_monitor().ok().flatten())
}

pub fn place_all(app: &AppHandle) {
    if let Some(w) = app.get_webview_window("island") {
        if let Err(e) = place_island(&w) {
            eprintln!("[nortch] place island: {e}");
        }
    }
    if let Some(w) = app.get_webview_window("dock") {
        if let Err(e) = place_dock(app, &w) {
            eprintln!("[nortch] place dock: {e}");
        }
    }
    // Widgets cover the whole monitor (the Desktop music player too, under the taskbar's
    // spot); the page keeps its controls inside the work area (`Placement::work`).
    for (label, work_area) in [("widgets", false), ("library", false)] {
        if let Some(w) = app.get_webview_window(label) {
            if let Err(e) = cover_monitor(&w, work_area) {
                eprintln!("[nortch] place {label}: {e}");
            }
        }
    }
}

/// Fills the primary monitor (or just its work area, which leaves the taskbar free).
fn cover_monitor(w: &WebviewWindow, work_area: bool) -> tauri::Result<()> {
    let Some(mon) = monitor(w) else { return Ok(()) };
    let (pos, size) = if work_area {
        let a = mon.work_area();
        (a.position, a.size)
    } else {
        (*mon.position(), *mon.size())
    };
    w.set_size(tauri::PhysicalSize::new(size.width, size.height))?;
    w.set_position(PhysicalPosition::new(pos.x, pos.y))
}

fn place_island(w: &WebviewWindow) -> tauri::Result<()> {
    let Some(mon) = monitor(w) else { return Ok(()) };
    let scale = mon.scale_factor();
    w.set_size(LogicalSize::new(ISLAND_W, ISLAND_H))?;
    let pw = (ISLAND_W * scale).round() as i32;
    let x = mon.position().x + (mon.size().width as i32 - pw) / 2;
    w.set_position(PhysicalPosition::new(x, mon.position().y))
}

fn place_dock(app: &AppHandle, w: &WebviewWindow) -> tauri::Result<()> {
    let Some(mon) = monitor(w) else { return Ok(()) };
    // The very bottom of the screen, where the taskbar sits (not above it): when the
    // taskbar pops up it covers the dock until it hides again.
    let scale = mon.scale_factor();
    let (pos, size) = (*mon.position(), *mon.size());
    let (lw, lh) = dock_size(app);
    let max_w = size.width as f64 / scale;
    let lw = lw.min(max_w);
    w.set_size(LogicalSize::new(lw, lh))?;
    let pw = (lw * scale).round() as i32;
    let ph = (lh * scale).round() as i32;
    let x = pos.x + (size.width as i32 - pw) / 2;
    let y = pos.y + size.height as i32 - ph;
    w.set_position(PhysicalPosition::new(x, y))
}

#[derive(Serialize)]
pub struct Rect {
    x: f64,
    y: f64,
    w: f64,
    h: f64,
}

#[derive(Serialize)]
pub struct Point {
    x: f64,
    y: f64,
}

#[derive(Serialize)]
pub struct Placement {
    /// Monitor bounds in this window's CSS px (same space as `window`).
    monitor: Rect,
    /// The monitor's work area (without the taskbar), in the same CSS px.
    work: Rect,
    /// Window top-left in CSS px.
    window: Point,
    /// Device pixels per CSS px (wallpaper "center"/"tile" are drawn at native pixel size).
    scale: f64,
}

/// Where this window sits on its monitor, so the page can line the wallpaper up behind its glass.
#[tauri::command]
pub fn get_placement(window: WebviewWindow) -> Option<Placement> {
    let mon = window.current_monitor().ok().flatten().or_else(|| monitor(&window))?;
    let s = window.scale_factor().ok()?;
    let pos = window.outer_position().ok()?;
    Some(Placement {
        monitor: Rect {
            x: mon.position().x as f64 / s,
            y: mon.position().y as f64 / s,
            w: mon.size().width as f64 / s,
            h: mon.size().height as f64 / s,
        },
        work: Rect {
            x: mon.work_area().position.x as f64 / s,
            y: mon.work_area().position.y as f64 / s,
            w: mon.work_area().size.width as f64 / s,
            h: mon.work_area().size.height as f64 / s,
        },
        window: Point { x: pos.x as f64 / s, y: pos.y as f64 / s },
        scale: s,
    })
}
