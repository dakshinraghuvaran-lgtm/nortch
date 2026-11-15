//! Click-through for the transparent island and dock windows.
//!
//! Same architecture as crest's notch (andrealo20/crest, `hit_test.rs`), written
//! fresh for this app: Tauri can only make a *whole* window ignore the mouse, so
//! each page reports the rect of its visible shape (`set_hit_rect`), and one
//! thread polls the global cursor:
//!
//! * cursor over the shape  → `set_ignore_cursor_events(false)` (clickable)
//! * anywhere else           → `set_ignore_cursor_events(true)` (clicks fall
//!   through to the desktop / the app below)
//!
//! A click-through WebView receives no pointer events at all, so hover is sent
//! to the page as the `hit://hover` event instead of relying on mouseenter/leave.

use std::collections::HashMap;
use std::sync::Mutex;
use std::thread;
use std::time::Duration;

use serde::Deserialize;
use tauri::{AppHandle, Emitter, Manager, State, WebviewWindow};

/// A rect in CSS px, relative to the window's top-left corner.
#[derive(Clone, Copy, Debug, Default, Deserialize)]
pub struct HitRect {
    pub x: f64,
    pub y: f64,
    pub w: f64,
    pub h: f64,
}

impl HitRect {
    pub fn contains(&self, x: f64, y: f64) -> bool {
        x >= self.x && x <= self.x + self.w && y >= self.y && y <= self.y + self.h
    }

    /// Distance from the point to the rect's edge (0 inside).
    pub fn distance(&self, x: f64, y: f64) -> f64 {
        let dx = (self.x - x).max(x - (self.x + self.w)).max(0.0);
        let dy = (self.y - y).max(y - (self.y + self.h)).max(0.0);
        dx.hypot(dy)
    }
}

#[derive(Clone, Copy, Default)]
struct Zone {
    rect: Option<HitRect>,
    /// While pinned the window stays clickable everywhere (e.g. during a drag).
    pinned: bool,
    /// Hidden from the tray: never take the pointer.
    hidden: bool,
}

#[derive(Default)]
pub struct HitZones {
    zones: Mutex<HashMap<String, Zone>>,
}

impl HitZones {
    pub fn set_hidden(&self, label: &str, hidden: bool) {
        self.zones.lock().unwrap().entry(label.to_string()).or_default().hidden = hidden;
    }

    fn get(&self, label: &str) -> Zone {
        self.zones.lock().unwrap().get(label).copied().unwrap_or_default()
    }
}

#[tauri::command]
pub fn set_hit_rect(window: WebviewWindow, rect: Option<HitRect>, state: State<'_, HitZones>) {
    state.zones.lock().unwrap().entry(window.label().to_string()).or_default().rect = rect;
}

#[tauri::command]
pub fn set_hit_pinned(window: WebviewWindow, pinned: bool, state: State<'_, HitZones>) {
    state.zones.lock().unwrap().entry(window.label().to_string()).or_default().pinned = pinned;
}

/// ~60 Hz near a shape, slower when the cursor is far from every shape.
const POLL: Duration = Duration::from_millis(16);
const POLL_FAR: Duration = Duration::from_millis(48);
const FAR: f64 = 180.0;

struct Tracked {
    window: WebviewWindow,
    label: String,
    #[cfg(windows)]
    hwnd: isize,
    last_ignore: Option<bool>,
    last_inside: Option<bool>,
    heartbeat: u32,
}

/// Cursor relative to the window, in CSS px.
///
/// On Windows read straight from Win32 so the poll never waits on the UI thread.
#[cfg(windows)]
fn cursor_in(t: &Tracked) -> Option<(f64, f64)> {
    use windows_sys::Win32::Foundation::{HWND, POINT, RECT};
    use windows_sys::Win32::UI::HiDpi::GetDpiForWindow;
    use windows_sys::Win32::UI::WindowsAndMessaging::{GetCursorPos, GetWindowRect};
    let hwnd = t.hwnd as HWND;
    let mut p = POINT { x: 0, y: 0 };
    let mut r = RECT { left: 0, top: 0, right: 0, bottom: 0 };
    unsafe {
        if GetCursorPos(&mut p) == 0 || GetWindowRect(hwnd, &mut r) == 0 {
            return None;
        }
        let dpi = GetDpiForWindow(hwnd);
        let scale = if dpi > 0 { dpi as f64 / 96.0 } else { 1.0 };
        Some(((p.x - r.left) as f64 / scale, (p.y - r.top) as f64 / scale))
    }
}

#[cfg(not(windows))]
fn cursor_in(t: &Tracked) -> Option<(f64, f64)> {
    let w = &t.window;
    let (Ok(c), Ok(o), Ok(s)) = (w.cursor_position(), w.outer_position(), w.scale_factor()) else {
        return None;
    };
    Some(((c.x - o.x as f64) / s, (c.y - o.y as f64) / s))
}

pub fn spawn(app: AppHandle, windows: Vec<WebviewWindow>) {
    let mut tracked: Vec<Tracked> = windows
        .into_iter()
        .filter_map(|window| {
            // Start fully click-through until the page reports its shape.
            let _ = window.set_ignore_cursor_events(true);
            Some(Tracked {
                label: window.label().to_string(),
                #[cfg(windows)]
                hwnd: window.hwnd().ok()?.0 as isize,
                window,
                last_ignore: Some(true),
                last_inside: None,
                heartbeat: 0,
            })
        })
        .collect();

    thread::spawn(move || {
        let mut far = false;
        loop {
            thread::sleep(if far { POLL_FAR } else { POLL });
            far = true;
            let zones = app.state::<HitZones>();

            for t in tracked.iter_mut() {
                let zone = zones.get(&t.label);
                let Some((x, y)) = cursor_in(t) else { continue };

                let inside = !zone.hidden && zone.rect.is_some_and(|r| r.contains(x, y));
                if zone.rect.is_some_and(|r| r.distance(x, y) < FAR) {
                    far = false;
                }
                let ignore = zone.hidden || (!inside && !zone.pinned);

                // Only on change: each call is a round trip through the event loop.
                if t.last_ignore != Some(ignore) {
                    let _ = t.window.set_ignore_cursor_events(ignore);
                    t.last_ignore = Some(ignore);
                }
                // On change, and again about once a second, so a page can never stay
                // stuck on a stale hover (e.g. after it reloads, or if an event is lost).
                t.heartbeat = t.heartbeat.wrapping_add(1);
                if t.last_inside != Some(inside) || t.heartbeat % 40 == 0 {
                    let _ = app.emit_to(t.label.as_str(), "hit://hover", inside);
                    t.last_inside = Some(inside);
                }
            }
        }
    });
}

#[cfg(test)]
mod tests {
    use super::*;

    const R: HitRect = HitRect { x: 10.0, y: 0.0, w: 100.0, h: 30.0 };

    #[test]
    fn contains_edges() {
        assert!(R.contains(10.0, 0.0) && R.contains(110.0, 30.0) && R.contains(60.0, 15.0));
        assert!(!R.contains(9.9, 15.0) && !R.contains(60.0, 30.1));
    }

    #[test]
    fn distance_outside() {
        assert_eq!(R.distance(60.0, 15.0), 0.0);
        assert_eq!(R.distance(0.0, 15.0), 10.0);
        assert_eq!(R.distance(113.0, 34.0), 5.0);
    }
}
