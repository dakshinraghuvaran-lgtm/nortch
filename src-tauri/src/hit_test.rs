//! Click-through and pointer awareness for Nortch's transparent windows.
//!
//! Same architecture as crest's notch (andrealo20/crest, `hit_test.rs`), written
//! fresh for this app: Tauri can only make a *whole* window ignore the mouse, so
//! each page reports the rects of its visible shapes (`set_hit_rects`), and one
//! thread polls the global cursor:
//!
//! * cursor over a shape   → `set_ignore_cursor_events(false)` (clickable)
//! * anywhere else          → `set_ignore_cursor_events(true)` (clicks fall through)
//!
//! A click-through WebView receives no pointer events, so the thread also tells
//! the pages what the pointer is doing:
//!
//! * `hit://hover`  — over a shape (all surfaces)
//! * `hit://near`   — close to the dock (it opens up from its small pill)
//! * `hit://drag`   — files are being dragged near the island (drop zone)
//!
//! The dock and the widgets sit *on the desktop* (unless the dock is set to stay
//! on top): app windows cover them, a covered part doesn't count as "over a
//! shape", and pushing the pointer to the bottom edge raises the dock above
//! everything until the pointer leaves it again.

use std::collections::HashMap;
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::Mutex;
use std::thread;
use std::time::{Duration, Instant};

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

    fn grown(&self, m: f64) -> HitRect {
        HitRect { x: self.x - m, y: self.y, w: self.w + 2.0 * m, h: self.h + m }
    }
}

#[derive(Clone, Default)]
struct Zone {
    rects: Vec<HitRect>,
    /// While pinned the window stays clickable everywhere (e.g. during a drag).
    pinned: bool,
    /// Hidden from settings/tray: never take the pointer.
    hidden: bool,
}

impl Zone {
    fn contains(&self, x: f64, y: f64) -> bool {
        self.rects.iter().any(|r| r.contains(x, y))
    }
    fn distance(&self, x: f64, y: f64) -> f64 {
        self.rects.iter().map(|r| r.distance(x, y)).fold(f64::INFINITY, f64::min)
    }
}

#[derive(Default)]
pub struct HitZones {
    zones: Mutex<HashMap<String, Zone>>,
    /// Windows made after startup (widgets), picked up by the poll thread.
    incoming: Mutex<Vec<WebviewWindow>>,
    /// Nortch's other windows made after startup (library): never "covering" the dock.
    incoming_others: Mutex<Vec<isize>>,
    /// config.dock.always_on_top, mirrored here so the poll needn't read the config.
    dock_on_top: AtomicBool,
}

impl HitZones {
    pub fn set_hidden(&self, label: &str, hidden: bool) {
        self.zones.lock().unwrap_or_else(std::sync::PoisonError::into_inner).entry(label.to_string()).or_default().hidden = hidden;
    }

    pub fn set_dock_on_top(&self, on: bool) {
        self.dock_on_top.store(on, Ordering::Relaxed);
    }

    fn get(&self, label: &str) -> Zone {
        self.zones.lock().unwrap_or_else(std::sync::PoisonError::into_inner).get(label).cloned().unwrap_or_default()
    }
}

#[tauri::command]
pub fn set_hit_rect(window: WebviewWindow, rect: Option<HitRect>, state: State<'_, HitZones>) {
    state.zones.lock().unwrap_or_else(std::sync::PoisonError::into_inner).entry(window.label().to_string()).or_default().rects = rect.into_iter().collect();
}

#[tauri::command]
pub fn set_hit_rects(window: WebviewWindow, rects: Vec<HitRect>, state: State<'_, HitZones>) {
    state.zones.lock().unwrap_or_else(std::sync::PoisonError::into_inner).entry(window.label().to_string()).or_default().rects = rects;
}

#[tauri::command]
pub fn set_hit_pinned(window: WebviewWindow, pinned: bool, state: State<'_, HitZones>) {
    state.zones.lock().unwrap_or_else(std::sync::PoisonError::into_inner).entry(window.label().to_string()).or_default().pinned = pinned;
}

/// ~60 Hz near a shape, slower when the cursor is far from every shape.
const POLL: Duration = Duration::from_millis(16);
const POLL_FAR: Duration = Duration::from_millis(45);
const FAR: f64 = 200.0;
/// The dock opens from its pill when the pointer comes this close (CSS px).
const NEAR: f64 = 90.0;
/// Files dragged this close to the island open its drop zone.
const DRAG_NEAR: f64 = 150.0;
/// …and the island takes the drop this far around its shape.
const DROP_MARGIN: f64 = 70.0;
/// Pointer held at the bottom edge this long raises a covered dock.
const REVEAL_AFTER: Duration = Duration::from_millis(90);
/// A raised dock goes back onto the desktop this long after the pointer leaves it.
const LOWER_AFTER: Duration = Duration::from_millis(650);

#[derive(Clone, Copy, PartialEq)]
enum Kind {
    Island,
    Dock,
    Widgets,
    /// Floating lyrics: always on top; also told when the pointer is anywhere over it
    /// (`hit://over`), so a locked, click-through window can still show its unlock button.
    Lyrics,
}

struct Tracked {
    window: WebviewWindow,
    label: String,
    kind: Kind,
    hwnd: isize,
    last_ignore: Option<bool>,
    last_inside: Option<bool>,
    last_near: Option<bool>,
    last_drag: Option<bool>,
    last_over: Option<bool>,
    heartbeat: u32,
    // dock / widgets: z-order
    raised: bool,
    edge_since: Option<Instant>,
    away_since: Option<Instant>,
    last_pin: Instant,
    on_top_applied: Option<bool>,
    /// The desktop layer didn't work on this PC: keep this window on top instead.
    pin_failed: bool,
    /// Dock: is an app window covering it (it then slides away until pointed at)?
    covered: Option<bool>,
    last_cover_check: Instant,
}

/// Pointer relative to a window.
struct Pointer {
    /// CSS px from the window's top-left.
    x: f64,
    y: f64,
    /// Physical screen px.
    sx: i32,
    sy: i32,
    /// The window's rect in physical screen px (left, top, right, bottom).
    win: (i32, i32, i32, i32),
    /// Device px per CSS px.
    scale: f64,
}

#[cfg(windows)]
fn pointer(hwnd: isize) -> Option<Pointer> {
    use windows_sys::Win32::Foundation::{HWND, POINT, RECT};
    use windows_sys::Win32::UI::HiDpi::GetDpiForWindow;
    use windows_sys::Win32::UI::WindowsAndMessaging::{GetCursorPos, GetWindowRect};
    let hwnd = hwnd as HWND;
    let mut p = POINT { x: 0, y: 0 };
    let mut r = RECT { left: 0, top: 0, right: 0, bottom: 0 };
    unsafe {
        if GetCursorPos(&mut p) == 0 || GetWindowRect(hwnd, &mut r) == 0 {
            return None;
        }
        let dpi = GetDpiForWindow(hwnd);
        let scale = if dpi > 0 { dpi as f64 / 96.0 } else { 1.0 };
        Some(Pointer {
            x: (p.x - r.left) as f64 / scale,
            y: (p.y - r.top) as f64 / scale,
            sx: p.x,
            sy: p.y,
            win: (r.left, r.top, r.right, r.bottom),
            scale,
        })
    }
}

#[cfg(not(windows))]
#[allow(dead_code)]
fn pointer(_hwnd: isize) -> Option<Pointer> {
    None
}

#[cfg(windows)]
fn primary_button_down() -> bool {
    use windows_sys::Win32::UI::Input::KeyboardAndMouse::{GetAsyncKeyState, VK_LBUTTON, VK_RBUTTON};
    use windows_sys::Win32::UI::WindowsAndMessaging::{GetSystemMetrics, SM_SWAPBUTTON};
    unsafe {
        let key = if GetSystemMetrics(SM_SWAPBUTTON) != 0 { VK_RBUTTON } else { VK_LBUTTON };
        GetAsyncKeyState(key as i32) as u16 & 0x8000 != 0
    }
}

#[cfg(not(windows))]
fn primary_button_down() -> bool {
    false
}

#[cfg(windows)]
mod z {
    pub fn occluded(hwnd: isize, x: i32, y: i32, ours: &[isize]) -> bool {
        crate::win::occluded(hwnd as _, x, y, ours)
    }
    pub fn pin(hwnd: isize, ours: &[isize]) -> bool {
        crate::win::pin_above_desktop(hwnd as _, ours)
    }
    pub fn topmost(hwnd: isize, on: bool) {
        crate::win::set_topmost(hwnd as _, on)
    }
}

#[cfg(not(windows))]
mod z {
    pub fn occluded(_: isize, _: i32, _: i32, _: &[isize]) -> bool {
        false
    }
    pub fn pin(_: isize, _: &[isize]) -> bool {
        true
    }
    pub fn topmost(_: isize, _: bool) {}
}

fn hwnd_of(window: &WebviewWindow) -> Option<isize> {
    #[cfg(windows)]
    {
        window.hwnd().ok().map(|h| h.0 as isize)
    }
    #[cfg(not(windows))]
    {
        let _ = window;
        Some(0)
    }
}

#[cfg(windows)]
fn cover_check(l: i32, t: i32, r: i32, b: i32) -> bool {
    crate::win::covered_by_app(l, t, r, b)
}

#[cfg(not(windows))]
fn cover_check(_: i32, _: i32, _: i32, _: i32) -> bool {
    false
}

/// The desktop layer can't be used on this PC (the window would end up hidden):
/// keep the window on top instead, like the island.
fn pin_failed(t: &mut Tracked) {
    if !t.pin_failed {
        crate::log::line(format!("z-order: couldn't keep '{}' on the desktop layer; keeping it on top", t.label));
        t.pin_failed = true;
        t.on_top_applied = None;
        // The dock stays usable on top; widgets just stop being pushed down.
        z::topmost(t.hwnd, t.kind == Kind::Dock);
    }
}

/// Starts hit-testing a surface made after startup (the widgets window).
pub fn track(app: &AppHandle, window: WebviewWindow) {
    let _ = window.set_ignore_cursor_events(true);
    app.state::<HitZones>().incoming.lock().unwrap_or_else(std::sync::PoisonError::into_inner).push(window);
}

/// Registers another Nortch window made after startup (the library).
pub fn track_other(app: &AppHandle, window: &WebviewWindow) {
    if let Some(h) = hwnd_of(window) {
        app.state::<HitZones>().incoming_others.lock().unwrap_or_else(std::sync::PoisonError::into_inner).push(h);
    }
}

fn new_tracked(window: WebviewWindow) -> Option<Tracked> {
    let kind = match window.label() {
        "island" => Kind::Island,
        "dock" => Kind::Dock,
        "widgets" => Kind::Widgets,
        "lyrics" => Kind::Lyrics,
        _ => return None,
    };
    // Start fully click-through until the page reports its shape.
    let _ = window.set_ignore_cursor_events(true);
    Some(Tracked {
        label: window.label().to_string(),
        kind,
        hwnd: hwnd_of(&window)?,
        window,
        last_ignore: Some(true),
        last_inside: None,
        last_near: None,
        last_drag: None,
        last_over: None,
        heartbeat: 0,
        raised: false,
        edge_since: None,
        away_since: None,
        last_pin: Instant::now() - Duration::from_secs(5),
        on_top_applied: None,
        pin_failed: false,
        covered: None,
        last_cover_check: Instant::now() - Duration::from_secs(5),
    })
}

/// `windows`: the island, dock and widgets windows. `others`: Nortch's other windows
/// (library, settings), which never count as covering the dock.
pub fn spawn(app: AppHandle, windows: Vec<WebviewWindow>, others: Vec<WebviewWindow>) {
    // Kept running: after an error it starts again with whatever windows exist then.
    let _ = (windows, others);
    crate::log::supervised("hit-test", move || run(app.clone()));
}

fn run(app: AppHandle) {
    let all: Vec<WebviewWindow> = app.webview_windows().into_values().collect();
    let mut ours: Vec<isize> = all.iter().filter_map(hwnd_of).collect();
    let mut tracked: Vec<Tracked> = all.into_iter().filter_map(new_tracked).collect();
    {
        let mut far = false;
        // Global drag tracking (for the island's drop zone).
        let mut was_down = false;
        let mut press_at: Option<(i32, i32)> = None;
        let mut press_on_us = false;
        let mut dragging = false;

        loop {
            thread::sleep(if far { POLL_FAR } else { POLL });
            far = true;
            let zones = app.state::<HitZones>();
            // Windows made since the last pass (widgets, library).
            for w in std::mem::take(&mut *zones.incoming.lock().unwrap_or_else(std::sync::PoisonError::into_inner)) {
                if let Some(t) = new_tracked(w) {
                    ours.push(t.hwnd);
                    tracked.retain(|x| x.label != t.label);
                    tracked.push(t);
                }
            }
            ours.extend(std::mem::take(&mut *zones.incoming_others.lock().unwrap_or_else(std::sync::PoisonError::into_inner)));
            let dock_on_top = zones.dock_on_top.load(Ordering::Relaxed);
            let now = Instant::now();

            // Is the user dragging something (e.g. files from Explorer)?
            let down = primary_button_down();
            if down && !was_down {
                press_at = pointer(tracked.first().map_or(0, |t| t.hwnd)).map(|p| (p.sx, p.sy));
                press_on_us = tracked.iter().any(|t| {
                    let z = zones.get(&t.label);
                    pointer(t.hwnd).is_some_and(|p| z.contains(p.x, p.y))
                });
                dragging = false;
            } else if !down {
                press_at = None;
                dragging = false;
            }
            if let (true, Some((px, py))) = (down, press_at) {
                if let Some(p) = pointer(tracked.first().map_or(0, |t| t.hwnd)) {
                    dragging |= !press_on_us && ((p.sx - px).pow(2) + (p.sy - py).pow(2)) > 64;
                }
            }
            was_down = down;

            for t in tracked.iter_mut() {
                let zone = zones.get(&t.label);
                let Some(p) = pointer(t.hwnd) else { continue };
                let dist = zone.distance(p.x, p.y);
                if dist < FAR || dragging || t.raised {
                    far = false;
                }

                let mut inside = !zone.hidden && zone.contains(p.x, p.y);
                let mut near = false;
                let mut drag_near = false;

                match t.kind {
                    Kind::Lyrics => {
                        let (l, tp, r, b) = p.win;
                        let over = !zone.hidden && p.sx >= l && p.sx < r && p.sy >= tp && p.sy < b;
                        if over {
                            far = false;
                        }
                        if t.last_over != Some(over) || t.heartbeat % 40 == 0 {
                            let _ = app.emit_to(t.label.as_str(), "hit://over", over);
                            t.last_over = Some(over);
                        }
                    }
                    Kind::Island => {
                        drag_near = dragging && !zone.hidden && dist < DRAG_NEAR;
                        if dragging && !zone.hidden {
                            inside |= zone.rects.iter().any(|r| r.grown(DROP_MARGIN).contains(p.x, p.y));
                        }
                    }
                    Kind::Dock | Kind::Widgets => {
                        let on_top = t.kind == Kind::Dock && (dock_on_top || t.pin_failed);
                        if t.on_top_applied != Some(on_top) {
                            z::topmost(t.hwnd, on_top);
                            if !on_top && !t.pin_failed && !z::pin(t.hwnd, &ours) {
                                pin_failed(t);
                            }
                            t.raised = false;
                            t.on_top_applied = Some(on_top || (t.pin_failed && t.kind == Kind::Dock));
                        }
                        if t.kind == Kind::Dock && !on_top && !zone.hidden {
                            // Bottom-edge reveal for a covered dock.
                            let (l, _, r, b) = p.win;
                            let at_edge = p.sx >= l && p.sx < r && p.sy >= b - 3;
                            if !t.raised {
                                if at_edge {
                                    let since = *t.edge_since.get_or_insert(now);
                                    if now - since >= REVEAL_AFTER && z::occluded(t.hwnd, p.sx, b - 8, &ours) {
                                        z::topmost(t.hwnd, true);
                                        t.raised = true;
                                        t.away_since = None;
                                        let _ = app.emit_to("dock", "dock://raised", true);
                                    }
                                } else {
                                    t.edge_since = None;
                                }
                            }
                        }

                        // A part covered by another window doesn't count (only checked near a shape).
                        let covered = !on_top && !t.raised && dist < NEAR && z::occluded(t.hwnd, p.sx, p.sy, &ours);
                        if covered {
                            inside = false;
                        }
                        if t.kind == Kind::Dock {
                            near = !zone.hidden && (t.raised || (dist < NEAR && !covered));
                            // Is a window (e.g. a maximized app) over the dock's strip of screen?
                            if on_top && now - t.last_cover_check > Duration::from_millis(300) {
                                t.last_cover_check = now;
                                let (l, _, r, b) = p.win;
                                let strip = (90.0 * p.scale) as i32;
                                let c = cover_check(l, b - strip, r, b);
                                if t.covered != Some(c) {
                                    let _ = app.emit_to("dock", "dock://covered", c);
                                    t.covered = Some(c);
                                }
                            }
                        }

                        if t.raised {
                            if inside || near {
                                t.away_since = None;
                            } else if now - *t.away_since.get_or_insert(now) >= LOWER_AFTER {
                                z::topmost(t.hwnd, false);
                                z::pin(t.hwnd, &ours);
                                t.raised = false;
                                t.edge_since = None;
                                let _ = app.emit_to("dock", "dock://raised", false);
                            }
                        } else if !on_top && !t.pin_failed && now - t.last_pin > Duration::from_millis(400) {
                            // Something (a click, Win+D…) may have moved it; put it back on the desktop.
                            if !z::pin(t.hwnd, &ours) {
                                pin_failed(t);
                            }
                            t.last_pin = now;
                        }
                    }
                }

                let ignore = zone.hidden || (!inside && !zone.pinned);
                // Only on change: each call is a round trip through the event loop.
                if t.last_ignore != Some(ignore) {
                    let _ = t.window.set_ignore_cursor_events(ignore);
                    t.last_ignore = Some(ignore);
                }
                // On change, and again about once a second, so a page can never stay
                // stuck on a stale state (e.g. after it reloads, or if an event is lost).
                t.heartbeat = t.heartbeat.wrapping_add(1);
                let beat = t.heartbeat % 40 == 0;
                if t.last_inside != Some(inside) || beat {
                    let _ = app.emit_to(t.label.as_str(), "hit://hover", inside);
                    t.last_inside = Some(inside);
                }
                if t.kind == Kind::Dock && (t.last_near != Some(near) || beat) {
                    let _ = app.emit_to(t.label.as_str(), "hit://near", near);
                    t.last_near = Some(near);
                }
                if t.kind == Kind::Island && (t.last_drag != Some(drag_near) || (beat && drag_near)) {
                    let _ = app.emit_to(t.label.as_str(), "hit://drag", drag_near);
                    t.last_drag = Some(drag_near);
                }
            }
        }
    }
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

    #[test]
    fn zone_uses_all_rects() {
        let z = Zone { rects: vec![R, HitRect { x: 200.0, y: 0.0, w: 10.0, h: 10.0 }], ..Default::default() };
        assert!(z.contains(205.0, 5.0) && !z.contains(150.0, 5.0));
        assert_eq!(z.distance(215.0, 5.0), 5.0);
    }
}
