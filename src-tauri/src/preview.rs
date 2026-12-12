//! Dock window previews: point at an open app in the Dock and its windows show
//! above the icon as live pictures (like the taskbar's previews). Click one to
//! switch to it, × to close it.
//!
//! Two windows, stacked exactly: the "preview" web page draws the cards (title,
//! close button) and takes the clicks; on top of it a plain click-through overlay
//! (a "sheet of glass", like the minimize effect's) shows the live DWM thumbnails
//! in the cards' picture slots. All of it runs on the main thread.

use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::Mutex;
use std::time::{Duration, Instant};

use serde::{Deserialize, Serialize};
use tauri::{AppHandle, Emitter, Manager, WebviewWindow};

#[derive(Deserialize)]
pub struct CssRect {
    x: f64,
    y: f64,
    w: f64,
    h: f64,
}

#[derive(Clone, Serialize)]
#[serde(rename_all = "camelCase")]
struct Card {
    hwnd: isize,
    title: String,
    exe_path: String,
    /// Card and its picture slot, CSS px inside the preview window.
    x: f64,
    y: f64,
    w: f64,
    h: f64,
    tx: f64,
    ty: f64,
    tw: f64,
    th: f64,
}

#[derive(Clone, Serialize)]
#[serde(rename_all = "camelCase")]
struct Layout {
    cards: Vec<Card>,
    width: f64,
    height: f64,
    more: usize,
}

#[derive(Default)]
struct State {
    visible: bool,
    process: String,
    /// The preview window and the dock icon, physical screen px (l, t, r, b).
    rect: (i32, i32, i32, i32),
    icon: (i32, i32, i32, i32),
    thumbs: Vec<isize>,
    overlay: isize,
    away_since: Option<Instant>,
}

static STATE: Mutex<Option<State>> = Mutex::new(None);
static WATCHING: AtomicBool = AtomicBool::new(false);

fn with<T>(f: impl FnOnce(&mut State) -> T) -> T {
    let mut g = STATE.lock().unwrap_or_else(std::sync::PoisonError::into_inner);
    f(g.get_or_insert_with(State::default))
}

const PAD: f64 = 10.0;
const GAP: f64 = 10.0;
const INNER: f64 = 8.0;
const TITLE: f64 = 22.0;
const THUMB_H: f64 = 112.0;
const MAX: usize = 5;

/// From the Dock: show previews for the app at `anchor` (its icon, dock CSS px).
#[tauri::command]
pub fn dock_preview(app: AppHandle, window: WebviewWindow, process: String, anchor: CssRect) {
    if !app.state::<crate::config::ConfigState>().get().dock.previews {
        return;
    }
    let (Ok(pos), Ok(scale)) = (window.outer_position(), window.scale_factor()) else { return };
    let icon = (
        pos.x + (anchor.x * scale) as i32,
        pos.y + (anchor.y * scale) as i32,
        pos.x + ((anchor.x + anchor.w) * scale) as i32,
        pos.y + ((anchor.y + anchor.h) * scale) as i32,
    );
    #[cfg(windows)]
    imp::show(&app, process, icon, scale);
    #[cfg(not(windows))]
    let _ = (process, icon);
}

/// Switch to a window from its preview.
#[tauri::command]
pub fn preview_activate(app: AppHandle, hwnd: isize) {
    hide(&app);
    #[cfg(windows)]
    std::thread::spawn(move || {
        crate::win::activate(hwnd as _);
    });
    #[cfg(not(windows))]
    let _ = hwnd;
}

/// Close a window from its preview (it may ask to save first, as usual).
#[tauri::command]
pub fn preview_close(app: AppHandle, hwnd: isize) {
    #[cfg(windows)]
    unsafe {
        use windows_sys::Win32::UI::WindowsAndMessaging::{PostMessageW, WM_CLOSE};
        PostMessageW(hwnd as _, WM_CLOSE, 0, 0);
    }
    #[cfg(not(windows))]
    let _ = hwnd;
    let handle = app.clone();
    std::thread::spawn(move || {
        std::thread::sleep(Duration::from_millis(450));
        // Show what's left of the app's windows (or nothing).
        let again = with(|s| s.visible.then(|| (s.process.clone(), s.icon)));
        if let Some((process, icon)) = again {
            let scale = handle.get_webview_window("dock").and_then(|w| w.scale_factor().ok()).unwrap_or(1.0);
            #[cfg(windows)]
            imp::show(&handle, process, icon, scale);
            #[cfg(not(windows))]
            let _ = (process, icon, scale);
        }
    });
}

pub fn hide(app: &AppHandle) {
    let handle = app.clone();
    let _ = app.run_on_main_thread(move || {
        let (thumbs, overlay) = with(|s| {
            s.visible = false;
            s.away_since = None;
            (std::mem::take(&mut s.thumbs), s.overlay)
        });
        #[cfg(windows)]
        imp::clear(&thumbs, overlay);
        #[cfg(not(windows))]
        let _ = (thumbs, overlay);
        if let Some(w) = handle.get_webview_window("preview") {
            set_shown(&w, false);
        }
    });
}

/// Shows or hides a window without activating it (pointing at the Dock mustn't take
/// the keyboard away from the app you're typing in).
fn set_shown(w: &WebviewWindow, on: bool) {
    #[cfg(windows)]
    if let Ok(h) = w.hwnd() {
        use windows_sys::Win32::UI::WindowsAndMessaging::{ShowWindow, SW_HIDE, SW_SHOWNOACTIVATE};
        unsafe { ShowWindow(h.0 as _, if on { SW_SHOWNOACTIVATE } else { SW_HIDE }) };
        return;
    }
    let _ = if on { w.show() } else { w.hide() };
}

/// While previews show: hide them once the pointer has left both the icon and
/// the previews (and the gap between) for a moment.
fn watch(app: AppHandle) {
    if WATCHING.swap(true, Ordering::Relaxed) {
        return;
    }
    std::thread::spawn(move || loop {
        std::thread::sleep(Duration::from_millis(60));
        let (visible, rect, icon) = with(|s| (s.visible, s.rect, s.icon));
        if !visible {
            continue;
        }
        let Some((x, y)) = cursor() else { continue };
        let inside = |r: (i32, i32, i32, i32), m: i32| x >= r.0 - m && x < r.2 + m && y >= r.1 - m && y < r.3 + m;
        // The column from the icon up to the previews counts too.
        let bridge = (icon.0.max(rect.0), rect.3 - 4, icon.2.min(rect.2), icon.1 + 4);
        let over = inside(rect, 6) || inside(icon, 6) || (bridge.0 < bridge.2 && inside(bridge, 0));
        let gone = with(|s| {
            if over {
                s.away_since = None;
                false
            } else {
                s.away_since.get_or_insert_with(Instant::now).elapsed() > Duration::from_millis(280)
            }
        });
        if gone {
            hide(&app);
        }
    });
}

fn cursor() -> Option<(i32, i32)> {
    #[cfg(windows)]
    unsafe {
        let mut p = windows_sys::Win32::Foundation::POINT { x: 0, y: 0 };
        (windows_sys::Win32::UI::WindowsAndMessaging::GetCursorPos(&mut p) != 0).then_some((p.x, p.y))
    }
    #[cfg(not(windows))]
    None
}

#[cfg(windows)]
mod imp {
    use super::*;
    use windows_sys::Win32::Foundation::{HWND, RECT};
    use windows_sys::Win32::Graphics::Dwm::{
        DwmGetWindowAttribute, DwmRegisterThumbnail, DwmUnregisterThumbnail, DwmUpdateThumbnailProperties, DWMWA_EXTENDED_FRAME_BOUNDS,
        DWM_THUMBNAIL_PROPERTIES, DWM_TNP_OPACITY, DWM_TNP_RECTDESTINATION, DWM_TNP_SOURCECLIENTAREAONLY, DWM_TNP_VISIBLE,
    };
    use windows_sys::Win32::Graphics::Gdi::{GetStockObject, BLACK_BRUSH};
    use windows_sys::Win32::System::LibraryLoader::GetModuleHandleW;
    use windows_sys::Win32::UI::WindowsAndMessaging::*;

    fn title_of(h: HWND) -> String {
        unsafe {
            let mut buf = [0u16; 256];
            let n = GetWindowTextW(h, buf.as_mut_ptr(), buf.len() as i32).max(0) as usize;
            String::from_utf16_lossy(&buf[..n])
        }
    }

    fn aspect_of(h: HWND) -> f64 {
        unsafe {
            let mut r = RECT { left: 0, top: 0, right: 0, bottom: 0 };
            if IsIconic(h) != 0 {
                let mut wp: WINDOWPLACEMENT = std::mem::zeroed();
                wp.length = std::mem::size_of::<WINDOWPLACEMENT>() as u32;
                if GetWindowPlacement(h, &mut wp) != 0 {
                    r = wp.rcNormalPosition;
                }
            } else if DwmGetWindowAttribute(h, DWMWA_EXTENDED_FRAME_BOUNDS as u32, &mut r as *mut _ as *mut _, std::mem::size_of::<RECT>() as u32) != 0 {
                GetWindowRect(h, &mut r);
            }
            let (w, hh) = ((r.right - r.left).max(1) as f64, (r.bottom - r.top).max(1) as f64);
            (w / hh).clamp(0.5, 2.6)
        }
    }

    unsafe fn overlay() -> HWND {
        let existing = with(|s| s.overlay);
        if existing != 0 && IsWindow(existing as HWND) != 0 {
            return existing as HWND;
        }
        let class = crate::win::wide("NortchPreviewOverlay");
        let title = crate::win::wide("Nortch previews");
        let hinst = GetModuleHandleW(std::ptr::null());
        let wc = WNDCLASSW { lpfnWndProc: Some(DefWindowProcW), hInstance: hinst, lpszClassName: class.as_ptr(), hbrBackground: GetStockObject(BLACK_BRUSH) as _, ..std::mem::zeroed() };
        RegisterClassW(&wc);
        let h = CreateWindowExW(
            WS_EX_TOPMOST | WS_EX_TOOLWINDOW | WS_EX_NOACTIVATE | WS_EX_TRANSPARENT | WS_EX_LAYERED,
            class.as_ptr(),
            title.as_ptr(),
            WS_POPUP,
            0,
            0,
            1,
            1,
            std::ptr::null_mut(),
            std::ptr::null_mut(),
            hinst,
            std::ptr::null(),
        );
        if !h.is_null() {
            // Its black background is keyed out (invisible and click-through): only the
            // live pictures DWM draws on it show; clicks reach the cards underneath.
            SetLayeredWindowAttributes(h, 0, 255, LWA_COLORKEY);
        }
        with(|s| s.overlay = h as isize);
        h
    }

    pub fn clear(thumbs: &[isize], overlay: isize) {
        unsafe {
            for &t in thumbs {
                DwmUnregisterThumbnail(t);
            }
            if overlay != 0 {
                ShowWindow(overlay as HWND, SW_HIDE);
            }
        }
    }

    pub fn show(app: &AppHandle, process: String, icon: (i32, i32, i32, i32), scale: f64) {
        let handle = app.clone();
        let _ = app.run_on_main_thread(move || unsafe {
            let names: Vec<String> = process.split('|').map(|p| p.trim().to_lowercase()).filter(|p| !p.is_empty()).collect();
            let wins: Vec<crate::win::AppWindow> = crate::win::app_windows().into_iter().filter(|w| names.contains(&w.exe)).collect();
            // Old thumbnails go first.
            let (old, ov) = with(|s| (std::mem::take(&mut s.thumbs), s.overlay));
            for t in old {
                DwmUnregisterThumbnail(t);
            }
            if wins.is_empty() {
                with(|s| s.visible = false);
                clear(&[], ov);
                if let Some(w) = handle.get_webview_window("preview") {
                    set_shown(&w, false);
                }
                return;
            }
            // Cards side by side, each picture as wide as its window's shape.
            let mut cards = Vec::new();
            let mut x = PAD;
            for w in wins.iter().take(MAX) {
                let tw = (THUMB_H * aspect_of(w.hwnd)).clamp(84.0, 220.0);
                let (cw, ch) = (tw + INNER * 2.0, THUMB_H + TITLE + INNER * 2.0);
                cards.push(Card {
                    hwnd: w.hwnd as isize,
                    title: title_of(w.hwnd),
                    exe_path: w.path.clone(),
                    x,
                    y: PAD,
                    w: cw,
                    h: ch,
                    tx: x + INNER,
                    ty: PAD + INNER + TITLE,
                    tw,
                    th: THUMB_H,
                });
                x += cw + GAP;
            }
            let width = x - GAP + PAD;
            let height = THUMB_H + TITLE + INNER * 2.0 + PAD * 2.0;
            let layout = Layout { cards: cards.clone(), width, height, more: wins.len().saturating_sub(MAX) };

            // Where: centred above the icon, inside the monitor.
            let (pw, ph) = ((width * scale).round() as i32, (height * scale).round() as i32);
            let cx = (icon.0 + icon.2) / 2;
            let (ml, mr) = monitor_x(cx, icon.1);
            let left = (cx - pw / 2).clamp(ml + 8, (mr - pw - 8).max(ml + 8));
            let top = icon.1 - ph - (6.0 * scale) as i32;

            let Some(win) = handle.get_webview_window("preview").or_else(|| build(&handle)) else { return };
            let _ = win.set_size(tauri::PhysicalSize::new(pw as u32, ph as u32));
            let _ = win.set_position(tauri::PhysicalPosition::new(left, top));
            let _ = win.emit("preview://show", layout);
            set_shown(&win, true);
            if let Ok(h) = win.hwnd() {
                SetWindowPos(h.0 as _, HWND_TOPMOST, 0, 0, 0, 0, SWP_NOMOVE | SWP_NOSIZE | SWP_NOACTIVATE);
            }

            // The live pictures, on the overlay right above the cards.
            let ov = overlay();
            if ov.is_null() {
                return;
            }
            SetWindowPos(ov, HWND_TOPMOST, left, top, pw, ph, SWP_NOACTIVATE | SWP_SHOWWINDOW);
            let mut thumbs = Vec::new();
            for c in &cards {
                let mut t: isize = 0;
                if DwmRegisterThumbnail(ov, c.hwnd as HWND, &mut t) != 0 {
                    continue;
                }
                let r = RECT {
                    left: (c.tx * scale).round() as i32,
                    top: (c.ty * scale).round() as i32,
                    right: ((c.tx + c.tw) * scale).round() as i32,
                    bottom: ((c.ty + c.th) * scale).round() as i32,
                };
                let props = DWM_THUMBNAIL_PROPERTIES {
                    dwFlags: DWM_TNP_RECTDESTINATION | DWM_TNP_VISIBLE | DWM_TNP_OPACITY | DWM_TNP_SOURCECLIENTAREAONLY,
                    rcDestination: r,
                    rcSource: RECT { left: 0, top: 0, right: 0, bottom: 0 },
                    opacity: 255,
                    fVisible: 1,
                    fSourceClientAreaOnly: 0,
                };
                DwmUpdateThumbnailProperties(t, &props);
                thumbs.push(t);
            }
            with(|s| {
                s.thumbs = thumbs;
                s.visible = true;
                s.process = process.clone();
                s.icon = icon;
                s.rect = (left, top, left + pw, top + ph);
                s.away_since = None;
            });
            watch(handle.clone());
        });
    }

    fn monitor_x(x: i32, y: i32) -> (i32, i32) {
        use windows_sys::Win32::Foundation::POINT;
        use windows_sys::Win32::Graphics::Gdi::{GetMonitorInfoW, MonitorFromPoint, MONITORINFO, MONITOR_DEFAULTTONEAREST};
        unsafe {
            let mut mi: MONITORINFO = std::mem::zeroed();
            mi.cbSize = std::mem::size_of::<MONITORINFO>() as u32;
            GetMonitorInfoW(MonitorFromPoint(POINT { x, y }, MONITOR_DEFAULTTONEAREST), &mut mi);
            (mi.rcMonitor.left, mi.rcMonitor.right)
        }
    }

    fn build(app: &AppHandle) -> Option<WebviewWindow> {
        match crate::surface_builder(app, "preview", "Nortch Previews", true).build() {
            Ok(w) => {
                crate::guard_page(app, &w);
                crate::hit_test::track_other(app, &w);
                Some(w)
            }
            Err(e) => {
                crate::log::line(format!("previews: {e}"));
                None
            }
        }
    }
}
