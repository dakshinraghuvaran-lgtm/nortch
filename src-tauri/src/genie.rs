//! "Minimize into the Dock" (beta): when a window starts to minimize, live DWM
//! thumbnails of it pour into that app's dock icon on a click-through overlay:
//! the Genie effect (the window is cut into thin strips that bend into a funnel,
//! bottom edge first) or the simpler Scale effect. Windows' own minimize animation is
//! turned off while this is on (see `apply_minimize_effect` in lib.rs), so the
//! two don't play at once.
//!
//! The dock page reports where each app's icon is (`set_dock_targets`).

use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::Mutex;

use serde::Deserialize;
use tauri::WebviewWindow;

static ENABLED: AtomicBool = AtomicBool::new(false);
static GENIE: AtomicBool = AtomicBool::new(true);

/// Screen rects (physical px) of dock icons, with the processes they stand for.
struct Target {
    exes: Vec<String>,
    rect: (i32, i32, i32, i32),
}

static TARGETS: Mutex<Vec<Target>> = Mutex::new(Vec::new());
/// Where windows of apps without an icon go (the middle of the dock).
static FALLBACK: Mutex<Option<(i32, i32, i32, i32)>> = Mutex::new(None);

pub fn set_enabled(on: bool) {
    ENABLED.store(on, Ordering::Relaxed);
}

pub fn set_genie(on: bool) {
    GENIE.store(on, Ordering::Relaxed);
}

#[derive(Deserialize)]
pub struct DockTarget {
    /// Executable names separated by `|` (lower-case not required).
    process: String,
    x: f64,
    y: f64,
    w: f64,
    h: f64,
}

#[derive(Deserialize)]
pub struct CssRect {
    x: f64,
    y: f64,
    w: f64,
    h: f64,
}

/// From the dock page: icon rects in its CSS px.
#[tauri::command]
pub fn set_dock_targets(window: WebviewWindow, targets: Vec<DockTarget>, fallback: Option<CssRect>) {
    let (Ok(pos), Ok(scale)) = (window.outer_position(), window.scale_factor()) else { return };
    let to_screen = |x: f64, y: f64, w: f64, h: f64| {
        let l = pos.x + (x * scale).round() as i32;
        let t = pos.y + (y * scale).round() as i32;
        (l, t, l + (w * scale).round() as i32, t + (h * scale).round() as i32)
    };
    *TARGETS.lock().unwrap_or_else(std::sync::PoisonError::into_inner) = targets
        .into_iter()
        .map(|t| Target {
            exes: t.process.split('|').map(|p| p.trim().to_lowercase()).filter(|p| !p.is_empty()).collect(),
            rect: to_screen(t.x, t.y, t.w, t.h),
        })
        .collect();
    *FALLBACK.lock().unwrap_or_else(std::sync::PoisonError::into_inner) = fallback.map(|r| to_screen(r.x, r.y, r.w, r.h));
}

/// Starts the minimize watcher (once; only when the effect is first switched on).
pub fn spawn() {
    static STARTED: AtomicBool = AtomicBool::new(false);
    if STARTED.swap(true, Ordering::Relaxed) {
        return;
    }
    #[cfg(windows)]
    imp::spawn();
}

#[cfg(windows)]
mod imp {
    use super::{ENABLED, FALLBACK, GENIE, TARGETS};
    use std::sync::atomic::Ordering;
    use std::time::{Duration, Instant};
    use windows_sys::Win32::Foundation::{HWND, RECT, SIZE};
    use windows_sys::Win32::Graphics::Dwm::{
        DwmExtendFrameIntoClientArea, DwmFlush, DwmGetWindowAttribute, DwmQueryThumbnailSourceSize, DwmRegisterThumbnail,
        DwmUnregisterThumbnail, DwmUpdateThumbnailProperties, DWMWA_EXTENDED_FRAME_BOUNDS, DWM_THUMBNAIL_PROPERTIES,
        DWM_TNP_OPACITY, DWM_TNP_RECTDESTINATION, DWM_TNP_RECTSOURCE, DWM_TNP_SOURCECLIENTAREAONLY, DWM_TNP_VISIBLE,
    };
    use windows_sys::Win32::Graphics::Gdi::{GetMonitorInfoW, GetStockObject, MonitorFromWindow, BLACK_BRUSH, MONITORINFO, MONITOR_DEFAULTTONEAREST};
    use windows_sys::Win32::System::LibraryLoader::GetModuleHandleW;
    use windows_sys::Win32::UI::Accessibility::{SetWinEventHook, HWINEVENTHOOK};
    use windows_sys::Win32::UI::Controls::MARGINS;
    use windows_sys::Win32::UI::WindowsAndMessaging::*;

    static mut OVERLAY: HWND = std::ptr::null_mut();

    pub fn spawn() {
        std::thread::spawn(|| unsafe {
            OVERLAY = create_overlay();
            SetWinEventHook(
                EVENT_SYSTEM_MINIMIZESTART,
                EVENT_SYSTEM_MINIMIZESTART,
                std::ptr::null_mut(),
                Some(on_event),
                0,
                0,
                WINEVENT_OUTOFCONTEXT | WINEVENT_SKIPOWNPROCESS,
            );
            let mut msg: MSG = std::mem::zeroed();
            while GetMessageW(&mut msg, std::ptr::null_mut(), 0, 0) > 0 {
                TranslateMessage(&msg);
                DispatchMessageW(&msg);
            }
        });
    }

    /// A transparent, click-through, never-activated popup the thumbnail is drawn on.
    unsafe fn create_overlay() -> HWND {
        let class = crate::win::wide("NortchMinimizeOverlay");
        let title = crate::win::wide("Nortch");
        let hinst = GetModuleHandleW(std::ptr::null());
        let wc = WNDCLASSW {
            lpfnWndProc: Some(DefWindowProcW),
            hInstance: hinst,
            lpszClassName: class.as_ptr(),
            hbrBackground: GetStockObject(BLACK_BRUSH) as _,
            ..std::mem::zeroed()
        };
        RegisterClassW(&wc);
        let hwnd = CreateWindowExW(
            WS_EX_TOPMOST | WS_EX_TOOLWINDOW | WS_EX_NOACTIVATE | WS_EX_TRANSPARENT,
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
        if !hwnd.is_null() {
            // "Sheet of glass": black paints as fully transparent.
            let m = MARGINS { cxLeftWidth: -1, cxRightWidth: -1, cyTopHeight: -1, cyBottomHeight: -1 };
            DwmExtendFrameIntoClientArea(hwnd, &m);
        }
        hwnd
    }

    unsafe extern "system" fn on_event(
        _hook: HWINEVENTHOOK,
        _event: u32,
        hwnd: HWND,
        id_object: i32,
        _id_child: i32,
        _thread: u32,
        _time: u32,
    ) {
        // Called by Windows: an error in here must never close Nortch.
        let _ = std::panic::catch_unwind(|| on_minimize(hwnd, id_object));
    }

    unsafe fn on_minimize(hwnd: HWND, id_object: i32) {
        if id_object != 0 /* OBJID_WINDOW */ || !ENABLED.load(Ordering::Relaxed) || OVERLAY.is_null() {
            return;
        }
        if GetWindowLongPtrW(hwnd, GWL_STYLE) as u32 & WS_CHILD != 0 {
            return;
        }
        let Some((exe, _)) = crate::win::process_of_window(hwnd) else { return };
        let target = TARGETS
            .lock()
            .unwrap_or_else(std::sync::PoisonError::into_inner)
            .iter()
            .find(|t| t.exes.contains(&exe))
            .map(|t| t.rect)
            .or(*FALLBACK.lock().unwrap_or_else(std::sync::PoisonError::into_inner));
        let (Some(target), Some(start)) = (target, start_rect(hwnd)) else { return };
        if !(GENIE.load(Ordering::Relaxed) && genie(hwnd, start, target)) {
            animate(hwnd, start, target);
        }
    }

    /// The window's on-screen rect before it minimized.
    unsafe fn start_rect(hwnd: HWND) -> Option<(i32, i32, i32, i32)> {
        if IsIconic(hwnd) == 0 {
            let mut r = RECT { left: 0, top: 0, right: 0, bottom: 0 };
            if DwmGetWindowAttribute(hwnd, DWMWA_EXTENDED_FRAME_BOUNDS as u32, &mut r as *mut _ as *mut _, std::mem::size_of::<RECT>() as u32) == 0
                && r.right > r.left
            {
                return Some((r.left, r.top, r.right, r.bottom));
            }
        }
        let mut wp: WINDOWPLACEMENT = std::mem::zeroed();
        wp.length = std::mem::size_of::<WINDOWPLACEMENT>() as u32;
        if GetWindowPlacement(hwnd, &mut wp) == 0 {
            return None;
        }
        let mut mi: MONITORINFO = std::mem::zeroed();
        mi.cbSize = std::mem::size_of::<MONITORINFO>() as u32;
        GetMonitorInfoW(MonitorFromWindow(hwnd, MONITOR_DEFAULTTONEAREST), &mut mi);
        let w = mi.rcWork;
        if wp.flags & WPF_RESTORETOMAXIMIZED != 0 {
            return Some((w.left, w.top, w.right, w.bottom));
        }
        // rcNormalPosition is in workspace coordinates (relative to the work area).
        let (dx, dy) = (w.left - mi.rcMonitor.left, w.top - mi.rcMonitor.top);
        let n = wp.rcNormalPosition;
        Some((n.left + dx, n.top + dy, n.right + dx, n.bottom + dy))
    }

    fn lerp(a: i32, b: i32, t: f64) -> i32 {
        (a as f64 + (b - a) as f64 * t).round() as i32
    }

    fn smooth(t: f64) -> f64 {
        let t = t.clamp(0.0, 1.0);
        t * t * (3.0 - 2.0 * t)
    }

    /// The Genie effect. The window is drawn as STRIPS horizontal slices (one DWM
    /// thumbnail each). Each slice has its own progress: the edge nearest the dock
    /// sets off first and the far edge last, so the window stretches; slices also
    /// narrow to the icon's width faster than they travel, which bends the sides into
    /// a funnel. Slices fade as they reach the icon. False if it couldn't start.
    unsafe fn genie(src: HWND, start: (i32, i32, i32, i32), target: (i32, i32, i32, i32)) -> bool {
        const STRIPS: usize = 40;
        let overlay = OVERLAY;
        let (fw, fh) = ((start.2 - start.0) as f64, (start.3 - start.1) as f64);
        if fw < 40.0 || fh < 40.0 {
            return false;
        }
        let pad = 8;
        let (bl, bt) = (start.0.min(target.0) - pad, start.1.min(target.1) - pad);
        let (br, bb) = (start.2.max(target.2) + pad, start.3.max(target.3) + pad);

        let mut thumbs = [0isize; STRIPS];
        for t in thumbs.iter_mut() {
            if DwmRegisterThumbnail(overlay, src, t) != 0 {
                thumbs.iter().filter(|&&t| t != 0).for_each(|&t| {
                    DwmUnregisterThumbnail(t);
                });
                return false;
            }
        }
        // The thumbnail's source is the whole window, invisible resize borders included:
        // find where the visible frame sits inside it.
        let mut size = SIZE { cx: 0, cy: 0 };
        DwmQueryThumbnailSourceSize(thumbs[0], &mut size);
        let (sw, sh) = (size.cx.max(1) as f64, size.cy.max(1) as f64);
        let bx = ((sw - fw) / 2.0).max(0.0);
        let by = ((sh - fh) - bx).max(0.0);
        let (cw, ch) = ((sw - 2.0 * bx).max(1.0), (sh - by - bx.min(sh - fh)).max(1.0));

        // Where the whole window ends: the icon's size, keeping its shape.
        let (tw, th) = ((target.2 - target.0) as f64, (target.3 - target.1) as f64);
        let k = (tw / fw).min(th / fh).max(0.01) * 0.9;
        let (ew, eh) = (fw * k, fh * k);
        let (ecx, ecy) = ((target.0 + target.2) as f64 / 2.0, (target.1 + target.3) as f64 / 2.0);
        let (el, et) = (ecx - ew / 2.0, ecy - eh / 2.0);
        // Dock below the window (usual): the bottom edge leads. Above: the top edge.
        let down = ecy >= (start.1 + start.3) as f64 / 2.0;

        SetWindowPos(overlay, HWND_TOPMOST, bl, bt, br - bl, bb - bt, SWP_NOACTIVATE | SWP_SHOWWINDOW);

        // Row edges v = 0 (top) … 1 (bottom): screen y, left, right, progress.
        let row = |v: f64, t: f64| {
            let lead = if down { v } else { 1.0 - v };
            let p = (t * 2.0 - (1.0 - lead)).clamp(0.0, 1.0);
            let ey = smooth(p).powf(1.25);
            let eb = smooth(p * 1.7);
            let y = (start.1 as f64 + v * fh) + ((et + v * eh) - (start.1 as f64 + v * fh)) * ey;
            let l = start.0 as f64 + (el - start.0 as f64) * eb;
            let r = start.2 as f64 + ((el + ew) - start.2 as f64) * eb;
            (y, l, r, p)
        };

        let total = Duration::from_millis(600);
        let t0 = Instant::now();
        loop {
            let t = (t0.elapsed().as_secs_f64() / total.as_secs_f64()).min(1.0);
            let mut prev = row(0.0, t);
            for (i, &thumb) in thumbs.iter().enumerate() {
                let next = row((i + 1) as f64 / STRIPS as f64, t);
                let (top, bottom) = if prev.0 <= next.0 { (prev.0, next.0) } else { (next.0, prev.0) };
                let left = (prev.1 + next.1) / 2.0;
                let right = (prev.2 + next.2) / 2.0;
                let p = (prev.3 + next.3) / 2.0;
                let opacity = if p < 0.8 { 255.0 } else { 255.0 * (1.0 - (p - 0.8) / 0.2) };
                let s_top = by + ch * i as f64 / STRIPS as f64;
                let s_bottom = by + ch * (i + 1) as f64 / STRIPS as f64;
                let dest = RECT {
                    left: left.round() as i32 - bl,
                    top: top.floor() as i32 - bt,
                    right: (right.round() as i32 - bl).max(left.round() as i32 - bl + 1),
                    // Overlap the next slice by a pixel so no seams show.
                    bottom: (bottom.ceil() as i32 - bt + 1).max(top.floor() as i32 - bt + 1),
                };
                let props = DWM_THUMBNAIL_PROPERTIES {
                    dwFlags: DWM_TNP_RECTDESTINATION | DWM_TNP_RECTSOURCE | DWM_TNP_VISIBLE | DWM_TNP_OPACITY | DWM_TNP_SOURCECLIENTAREAONLY,
                    rcDestination: dest,
                    rcSource: RECT {
                        left: bx.round() as i32,
                        top: s_top.round() as i32,
                        right: (bx + cw).round() as i32,
                        bottom: (s_bottom.round() as i32).max(s_top.round() as i32 + 1),
                    },
                    opacity: opacity.clamp(0.0, 255.0) as u8,
                    fVisible: (opacity > 0.5) as i32,
                    fSourceClientAreaOnly: 0,
                };
                DwmUpdateThumbnailProperties(thumb, &props);
                prev = next;
            }
            if t >= 1.0 {
                break;
            }
            if DwmFlush() != 0 {
                std::thread::sleep(Duration::from_millis(8));
            }
        }
        for t in thumbs {
            DwmUnregisterThumbnail(t);
        }
        ShowWindow(overlay, SW_HIDE);
        true
    }

    unsafe fn animate(src: HWND, start: (i32, i32, i32, i32), target: (i32, i32, i32, i32)) {
        let overlay = OVERLAY;
        // Overlay covers just the path of the animation.
        let pad = 8;
        let (bl, bt) = (start.0.min(target.0) - pad, start.1.min(target.1) - pad);
        let (br, bb) = (start.2.max(target.2) + pad, start.3.max(target.3) + pad);
        SetWindowPos(overlay, HWND_TOPMOST, bl, bt, br - bl, bb - bt, SWP_NOACTIVATE | SWP_SHOWWINDOW);

        let mut thumb: isize = 0;
        if DwmRegisterThumbnail(overlay, src, &mut thumb) != 0 {
            ShowWindow(overlay, SW_HIDE);
            return;
        }
        // Squeeze to the icon's width but keep the window's aspect at the end.
        let (tw, th) = ((target.2 - target.0) as f64, (target.3 - target.1) as f64);
        let (sw, sh) = ((start.2 - start.0) as f64, (start.3 - start.1) as f64);
        let k = (tw / sw).min(th / sh).max(0.01);
        let (ew, eh) = ((sw * k).round() as i32, (sh * k).round() as i32);
        let (ecx, ecy) = ((target.0 + target.2) / 2, (target.1 + target.3) / 2);
        let end = (ecx - ew / 2, ecy - eh / 2, ecx + (ew - ew / 2), ecy + (eh - eh / 2));

        let total = Duration::from_millis(380);
        let t0 = Instant::now();
        loop {
            let t = (t0.elapsed().as_secs_f64() / total.as_secs_f64()).min(1.0);
            // Accelerate into the dock; the bottom edge leads, like being pulled in.
            let e = t * t * (3.0 - 2.0 * t) * 0.35 + t * t * 0.65;
            let eb = 1.0 - (1.0 - t).powf(1.6);
            let r = RECT {
                left: lerp(start.0, end.0, e) - bl,
                top: lerp(start.1, end.1, e) - bt,
                right: lerp(start.2, end.2, e) - bl,
                bottom: lerp(start.3, end.3, eb) - bt,
            };
            let opacity = if t < 0.7 { 255.0 } else { 255.0 * (1.0 - (t - 0.7) / 0.3) };
            let props = DWM_THUMBNAIL_PROPERTIES {
                dwFlags: DWM_TNP_RECTDESTINATION | DWM_TNP_VISIBLE | DWM_TNP_OPACITY | DWM_TNP_SOURCECLIENTAREAONLY,
                rcDestination: RECT { left: r.left, top: r.top, right: r.right.max(r.left + 1), bottom: r.bottom.max(r.top + 1) },
                rcSource: RECT { left: 0, top: 0, right: 0, bottom: 0 },
                opacity: opacity.clamp(0.0, 255.0) as u8,
                fVisible: 1,
                fSourceClientAreaOnly: 0,
            };
            DwmUpdateThumbnailProperties(thumb, &props);
            if t >= 1.0 {
                break;
            }
            if DwmFlush() != 0 {
                std::thread::sleep(Duration::from_millis(16));
            }
        }
        DwmUnregisterThumbnail(thumb);
        ShowWindow(overlay, SW_HIDE);
    }
}
