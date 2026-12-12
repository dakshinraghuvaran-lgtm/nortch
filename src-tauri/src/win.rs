//! Win32 helpers shared by several modules.

use windows_sys::Win32::Foundation::{CloseHandle, BOOL, HWND, LPARAM, POINT, RECT};
use windows_sys::Win32::UI::WindowsAndMessaging::*;

/* ---------------- registry ---------------- */

#[derive(Clone, Copy)]
pub enum Root {
    CurrentUser,
    LocalMachine,
    ClassesRoot,
}

/// A REG_SZ / REG_EXPAND_SZ value (`None` = the key's default value).
pub fn reg_string(root: Root, key: &str, value: Option<&str>) -> Option<String> {
    use windows_sys::Win32::System::Registry::{
        RegGetValueW, HKEY_CLASSES_ROOT, HKEY_CURRENT_USER, HKEY_LOCAL_MACHINE, RRF_NOEXPAND, RRF_RT_REG_EXPAND_SZ,
        RRF_RT_REG_SZ,
    };
    let hkey = match root {
        Root::CurrentUser => HKEY_CURRENT_USER,
        Root::LocalMachine => HKEY_LOCAL_MACHINE,
        Root::ClassesRoot => HKEY_CLASSES_ROOT,
    };
    let k = wide(key);
    let v = value.map(wide);
    let mut buf = vec![0u16; 2048];
    let mut size = (buf.len() * 2) as u32;
    let rc = unsafe {
        RegGetValueW(
            hkey,
            k.as_ptr(),
            v.as_ref().map_or(std::ptr::null(), |v| v.as_ptr()),
            RRF_RT_REG_SZ | RRF_RT_REG_EXPAND_SZ | RRF_NOEXPAND,
            std::ptr::null_mut(),
            buf.as_mut_ptr().cast(),
            &mut size,
        )
    };
    (rc == 0).then(|| from_wide(&buf))
}

pub fn wide(s: &str) -> Vec<u16> {
    s.encode_utf16().chain(std::iter::once(0)).collect()
}

pub fn from_wide(buf: &[u16]) -> String {
    let len = buf.iter().position(|&c| c == 0).unwrap_or(buf.len());
    String::from_utf16_lossy(&buf[..len])
}

/* ---------------- keyboard ---------------- */

/// Presses `keys` together (in order) and releases them (in reverse), e.g. Win+D.
pub fn press_keys(keys: &[u16]) {
    use windows_sys::Win32::UI::Input::KeyboardAndMouse::{
        MapVirtualKeyW, SendInput, INPUT, INPUT_0, INPUT_KEYBOARD, KEYBDINPUT, KEYEVENTF_EXTENDEDKEY, KEYEVENTF_KEYUP,
        MAPVK_VK_TO_VSC, VK_LWIN, VK_RWIN,
    };
    let key = |vk: u16, up: bool| {
        // The Windows keys are "extended" keys; marking them so makes the shell treat
        // the press exactly like a real keyboard's.
        let mut flags = if up { KEYEVENTF_KEYUP } else { 0 };
        if vk == VK_LWIN || vk == VK_RWIN {
            flags |= KEYEVENTF_EXTENDEDKEY;
        }
        INPUT {
            r#type: INPUT_KEYBOARD,
            Anonymous: INPUT_0 {
                ki: KEYBDINPUT {
                    wVk: vk,
                    wScan: unsafe { MapVirtualKeyW(vk as u32, MAPVK_VK_TO_VSC) } as u16,
                    dwFlags: flags,
                    time: 0,
                    dwExtraInfo: 0,
                },
            },
        }
    };
    let mut inputs: Vec<INPUT> = keys.iter().map(|&k| key(k, false)).collect();
    inputs.extend(keys.iter().rev().map(|&k| key(k, true)));
    let sent = unsafe { SendInput(inputs.len() as u32, inputs.as_ptr(), std::mem::size_of::<INPUT>() as i32) };
    if sent as usize != inputs.len() {
        crate::log::line(format!("keys: only {sent} of {} key events were accepted", inputs.len()));
    }
}

/// Show desktop / bring the windows back, like the taskbar's corner button.
pub fn toggle_desktop() {
    // The taskbar's own command (it exists even while the taskbar is hidden).
    const TOGGLE_DESKTOP: usize = 407;
    let tray = unsafe { FindWindowW(wide("Shell_TrayWnd").as_ptr(), std::ptr::null()) };
    if tray.is_null() || unsafe { PostMessageW(tray, WM_COMMAND, TOGGLE_DESKTOP, 0) } == 0 {
        use windows_sys::Win32::UI::Input::KeyboardAndMouse::{VK_D, VK_LWIN};
        press_keys(&[VK_LWIN, VK_D]);
    }
}

/* ---------------- windows & processes ---------------- */

fn class_of(hwnd: HWND) -> String {
    let mut buf = [0u16; 128];
    let n = unsafe { GetClassNameW(hwnd, buf.as_mut_ptr(), buf.len() as i32) };
    String::from_utf16_lossy(&buf[..n.max(0) as usize])
}

pub fn is_cloaked(hwnd: HWND) -> bool {
    use windows_sys::Win32::Graphics::Dwm::{DwmGetWindowAttribute, DWMWA_CLOAKED};
    let mut cloaked: u32 = 0;
    let hr = unsafe {
        DwmGetWindowAttribute(hwnd, DWMWA_CLOAKED as u32, &mut cloaked as *mut u32 as *mut _, std::mem::size_of::<u32>() as u32)
    };
    hr == 0 && cloaked != 0
}

/// Shell windows that look like app windows but aren't.
const NOT_APPS: &[&str] = &[
    "Progman",
    "WorkerW",
    "Shell_TrayWnd",
    "Shell_SecondaryTrayWnd",
    "Windows.UI.Core.CoreWindow",
    "TopLevelWindowForOverflowXamlIsland",
    "XamlExplorerHostIslandWindow",
    "Windows.Internal.Shell.TabProxyWindow",
    "ApplicationManager_ImmersiveShellWindow",
    "EdgeUiInputTopWndClass",
    "NotifyIconOverflowWindow",
    "Xaml_WindowedPopupClass",
];

/// A window the user would call "an app's window": visible, titled, not a tool or
/// shell window, not cloaked (suspended Store apps keep invisible cloaked windows).
pub fn is_app_window(hwnd: HWND) -> bool {
    unsafe {
        if IsWindowVisible(hwnd) == 0
            || !GetWindow(hwnd, GW_OWNER).is_null()
            || GetWindowTextLengthW(hwnd) == 0
            || (GetWindowLongPtrW(hwnd, GWL_EXSTYLE) as u32 & WS_EX_TOOLWINDOW) != 0
            || is_cloaked(hwnd)
        {
            return false;
        }
        if NOT_APPS.contains(&class_of(hwnd).as_str()) {
            return false;
        }
        let mut r = RECT { left: 0, top: 0, right: 0, bottom: 0 };
        GetWindowRect(hwnd, &mut r);
        IsIconic(hwnd) != 0 || (r.right - r.left > 0 && r.bottom - r.top > 0)
    }
}

/// (lower-case exe name, full path) of a process.
pub fn process_of_pid(pid: u32) -> Option<(String, String)> {
    use windows_sys::Win32::System::Threading::{
        OpenProcess, QueryFullProcessImageNameW, PROCESS_NAME_WIN32, PROCESS_QUERY_LIMITED_INFORMATION,
    };
    unsafe {
        let h = OpenProcess(PROCESS_QUERY_LIMITED_INFORMATION, 0, pid);
        if h.is_null() {
            return None;
        }
        let mut buf = [0u16; 1024];
        let mut len = buf.len() as u32;
        let ok = QueryFullProcessImageNameW(h, PROCESS_NAME_WIN32, buf.as_mut_ptr(), &mut len);
        CloseHandle(h);
        (ok != 0).then(|| {
            let path = String::from_utf16_lossy(&buf[..len as usize]);
            (path.rsplit('\\').next().unwrap_or(&path).to_lowercase(), path)
        })
    }
}

/// The process behind a window. Store apps live in ApplicationFrameHost's frame;
/// the real app is the process of the CoreWindow inside it.
pub fn process_of_window(hwnd: HWND) -> Option<(String, String)> {
    let mut pid = 0u32;
    unsafe { GetWindowThreadProcessId(hwnd, &mut pid) };
    let (name, path) = process_of_pid(pid)?;
    if name == "applicationframehost.exe" {
        let class = wide("Windows.UI.Core.CoreWindow");
        let core = unsafe { FindWindowExW(hwnd, std::ptr::null_mut(), class.as_ptr(), std::ptr::null()) };
        if !core.is_null() {
            let mut cpid = 0u32;
            unsafe { GetWindowThreadProcessId(core, &mut cpid) };
            if let Some(p) = process_of_pid(cpid) {
                return Some(p);
            }
        }
    }
    Some((name, path))
}

pub struct AppWindow {
    pub hwnd: HWND,
    pub exe: String,
    pub path: String,
}

/// App windows of other processes, front to back.
pub fn app_windows() -> Vec<AppWindow> {
    unsafe extern "system" fn visit(hwnd: HWND, lparam: LPARAM) -> BOOL {
        let _ = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
            let out = &mut *(lparam as *mut Vec<AppWindow>);
            if is_app_window(hwnd) {
                let mut pid = 0u32;
                GetWindowThreadProcessId(hwnd, &mut pid);
                if pid != std::process::id() {
                    if let Some((exe, path)) = process_of_window(hwnd) {
                        out.push(AppWindow { hwnd, exe, path });
                    }
                }
            }
        }));
        1
    }
    let mut out: Vec<AppWindow> = Vec::new();
    unsafe { EnumWindows(Some(visit), &mut out as *mut _ as LPARAM) };
    out
}

/// Brings a window to the front (restoring it if minimized). True if it got there.
pub fn activate(hwnd: HWND) -> bool {
    use windows_sys::Win32::UI::Input::KeyboardAndMouse::VK_MENU;
    unsafe {
        if IsIconic(hwnd) != 0 {
            ShowWindow(hwnd, SW_RESTORE);
        } else {
            ShowWindow(hwnd, SW_SHOW);
        }
        if SetForegroundWindow(hwnd) == 0 || GetForegroundWindow() != hwnd {
            // Windows only lets the app that got the last input change the foreground;
            // a tap of Alt counts as input and lifts that lock.
            press_keys(&[VK_MENU]);
            BringWindowToTop(hwnd);
            SetForegroundWindow(hwnd);
        }
        GetForegroundWindow() == hwnd
    }
}

/// Asks every window of the named processes to close (like File → Exit).
pub fn close_windows_of(names: &[String]) -> usize {
    let wins: Vec<HWND> = app_windows().into_iter().filter(|w| names.contains(&w.exe)).map(|w| w.hwnd).collect();
    for &h in &wins {
        unsafe { PostMessageW(h, WM_CLOSE, 0, 0) };
    }
    wins.len()
}

/* ---------------- z-order: "on the desktop" ---------------- */

/// The window holding the desktop icons (the desktop surface windows sit just above).
fn desktop_host() -> HWND {
    unsafe {
        let progman = FindWindowW(wide("Progman").as_ptr(), std::ptr::null());
        let defview = wide("SHELLDLL_DefView");
        if !progman.is_null() && !FindWindowExW(progman, std::ptr::null_mut(), defview.as_ptr(), std::ptr::null()).is_null() {
            return progman;
        }
        let mut found: HWND = std::ptr::null_mut();
        unsafe extern "system" fn visit(hwnd: HWND, lparam: LPARAM) -> BOOL {
            let defview = wide("SHELLDLL_DefView");
            if class_of(hwnd) == "WorkerW"
                && !FindWindowExW(hwnd, std::ptr::null_mut(), defview.as_ptr(), std::ptr::null()).is_null()
            {
                *(lparam as *mut HWND) = hwnd;
                return 0;
            }
            1
        }
        EnumWindows(Some(visit), &mut found as *mut HWND as LPARAM);
        if found.is_null() {
            progman
        } else {
            found
        }
    }
}

const SWP_QUIET: SET_WINDOW_POS_FLAGS = SWP_NOMOVE | SWP_NOSIZE | SWP_NOACTIVATE | SWP_NOOWNERZORDER;

/// Keeps `hwnd` just above the desktop: every app window covers it (fully or partly),
/// and it shows wherever the desktop shows. `ours` are Nortch's other windows, which
/// don't count as "something in between".
///
/// Returns false if the window could not be kept above the desktop (it would be
/// invisible); the caller then keeps it on top instead.
pub fn pin_above_desktop(hwnd: HWND, ours: &[isize]) -> bool {
    unsafe {
        let desk = desktop_host();
        if desk.is_null() {
            return false;
        }
        if GetWindowLongPtrW(hwnd, GWL_EXSTYLE) as u32 & WS_EX_TOPMOST != 0 {
            SetWindowPos(hwnd, HWND_NOTOPMOST, 0, 0, 0, 0, SWP_QUIET);
        }
        // Already in place? (only invisible windows or our own between us and the desktop)
        let mut next = GetWindow(hwnd, GW_HWNDNEXT);
        while !next.is_null() && next != desk && (IsWindowVisible(next) == 0 || ours.contains(&(next as isize))) {
            next = GetWindow(next, GW_HWNDNEXT);
        }
        if next != desk {
            let mut above = GetWindow(desk, GW_HWNDPREV);
            while !above.is_null() && (above == hwnd || ours.contains(&(above as isize))) {
                above = GetWindow(above, GW_HWNDPREV);
            }
            let after = if above.is_null() { HWND_TOP } else { above };
            SetWindowPos(hwnd, after, 0, 0, 0, 0, SWP_QUIET);
        }
        is_above(hwnd, desk)
    }
}

/// Is `desk` somewhere below `hwnd` in the z-order (so `hwnd` can be seen)?
fn is_above(hwnd: HWND, desk: HWND) -> bool {
    unsafe {
        let mut w = GetWindow(hwnd, GW_HWNDNEXT);
        let mut steps = 0;
        while !w.is_null() && steps < 5000 {
            if w == desk {
                return true;
            }
            w = GetWindow(w, GW_HWNDNEXT);
            steps += 1;
        }
        false
    }
}

pub fn set_topmost(hwnd: HWND, on: bool) {
    unsafe { SetWindowPos(hwnd, if on { HWND_TOPMOST } else { HWND_NOTOPMOST }, 0, 0, 0, 0, SWP_QUIET) };
}

/// Is screen point (x, y) covered by another app's window lying above `hwnd`?
pub fn occluded(hwnd: HWND, x: i32, y: i32, ours: &[isize]) -> bool {
    unsafe {
        let mut w = GetWindow(hwnd, GW_HWNDPREV);
        let pt = POINT { x, y };
        while !w.is_null() {
            if !ours.contains(&(w as isize))
                && IsWindowVisible(w) != 0
                && (GetWindowLongPtrW(w, GWL_EXSTYLE) as u32 & WS_EX_TRANSPARENT) == 0
                && !is_cloaked(w)
            {
                let mut r = RECT { left: 0, top: 0, right: 0, bottom: 0 };
                GetWindowRect(w, &mut r);
                if pt.x >= r.left && pt.x < r.right && pt.y >= r.top && pt.y < r.bottom && IsIconic(w) == 0 {
                    return true;
                }
            }
            w = GetWindow(w, GW_HWNDPREV);
        }
        false
    }
}

/* ---------------- taskbar ---------------- */

fn taskbars() -> Vec<HWND> {
    let mut out = Vec::new();
    unsafe {
        let main = FindWindowW(wide("Shell_TrayWnd").as_ptr(), std::ptr::null());
        if !main.is_null() {
            out.push(main);
        }
        let class = wide("Shell_SecondaryTrayWnd");
        let mut after: HWND = std::ptr::null_mut();
        loop {
            after = FindWindowExW(std::ptr::null_mut(), after, class.as_ptr(), std::ptr::null());
            if after.is_null() {
                break;
            }
            out.push(after);
        }
    }
    out
}

pub fn taskbar_visible() -> bool {
    taskbars().first().is_some_and(|&h| unsafe { IsWindowVisible(h) } != 0)
}

pub fn show_taskbar(show: bool) {
    for h in taskbars() {
        unsafe { ShowWindow(h, if show { SW_SHOWNA } else { SW_HIDE }) };
    }
}

pub fn taskbar_autohide() -> bool {
    use windows_sys::Win32::UI::Shell::{SHAppBarMessage, ABM_GETSTATE, ABS_AUTOHIDE, APPBARDATA};
    let mut abd: APPBARDATA = unsafe { std::mem::zeroed() };
    abd.cbSize = std::mem::size_of::<APPBARDATA>() as u32;
    (unsafe { SHAppBarMessage(ABM_GETSTATE, &mut abd) } as u32 & ABS_AUTOHIDE) != 0
}

pub fn set_taskbar_autohide(on: bool) {
    use windows_sys::Win32::UI::Shell::{SHAppBarMessage, ABM_SETSTATE, ABS_ALWAYSONTOP, ABS_AUTOHIDE, APPBARDATA};
    let mut abd: APPBARDATA = unsafe { std::mem::zeroed() };
    abd.cbSize = std::mem::size_of::<APPBARDATA>() as u32;
    abd.hWnd = unsafe { FindWindowW(wide("Shell_TrayWnd").as_ptr(), std::ptr::null()) };
    abd.lParam = if on { ABS_AUTOHIDE } else { ABS_ALWAYSONTOP } as LPARAM;
    unsafe { SHAppBarMessage(ABM_SETSTATE, &mut abd) };
}

/* ---------------- minimize animation setting ---------------- */

pub fn min_animate() -> Option<i32> {
    let mut ai = ANIMATIONINFO { cbSize: std::mem::size_of::<ANIMATIONINFO>() as u32, iMinAnimate: 0 };
    let ok = unsafe { SystemParametersInfoW(SPI_GETANIMATION, ai.cbSize, &mut ai as *mut _ as *mut _, 0) };
    (ok != 0).then_some(ai.iMinAnimate)
}

pub fn set_min_animate(value: i32) {
    let mut ai = ANIMATIONINFO { cbSize: std::mem::size_of::<ANIMATIONINFO>() as u32, iMinAnimate: value };
    unsafe {
        SystemParametersInfoW(SPI_SETANIMATION, ai.cbSize, &mut ai as *mut _ as *mut _, SPIF_UPDATEINIFILE | SPIF_SENDCHANGE)
    };
}

/* ---------------- stuck copies of Nortch ---------------- */

/// Ends older Nortch processes that are hung (a window that stopped responding) or
/// that never got as far as making a window. Otherwise a stuck copy swallows every
/// new start: the single-instance check hands the launch to it and waits forever.
pub fn end_stuck_instances() {
    use windows_sys::Win32::System::Threading::{
        GetCurrentProcessId, OpenProcess, TerminateProcess, PROCESS_TERMINATE,
    };
    use windows_sys::Win32::System::Diagnostics::ToolHelp::{
        CreateToolhelp32Snapshot, Process32FirstW, Process32NextW, PROCESSENTRY32W, TH32CS_SNAPPROCESS,
    };
    use windows_sys::Win32::Foundation::INVALID_HANDLE_VALUE;

    let me = unsafe { GetCurrentProcessId() };
    let my_exe = std::env::current_exe()
        .ok()
        .and_then(|p| p.file_name().map(|n| n.to_string_lossy().to_lowercase()))
        .unwrap_or_else(|| "nortch.exe".into());

    // Other processes with our exe name.
    let mut pids = Vec::new();
    unsafe {
        let snap = CreateToolhelp32Snapshot(TH32CS_SNAPPROCESS, 0);
        if snap == INVALID_HANDLE_VALUE {
            return;
        }
        let mut e: PROCESSENTRY32W = std::mem::zeroed();
        e.dwSize = std::mem::size_of::<PROCESSENTRY32W>() as u32;
        if Process32FirstW(snap, &mut e) != 0 {
            loop {
                if e.th32ProcessID != me && from_wide(&e.szExeFile).to_lowercase() == my_exe {
                    pids.push(e.th32ProcessID);
                }
                if Process32NextW(snap, &mut e) == 0 {
                    break;
                }
            }
        }
        CloseHandle(snap);
    }
    if pids.is_empty() {
        return;
    }

    // Their top-level windows, and whether any of them is hung.
    struct Scan {
        pids: Vec<u32>,
        has_window: Vec<bool>,
        hung: Vec<bool>,
    }
    unsafe extern "system" fn visit(hwnd: HWND, lparam: LPARAM) -> BOOL {
        let scan = &mut *(lparam as *mut Scan);
        let mut pid = 0u32;
        GetWindowThreadProcessId(hwnd, &mut pid);
        if let Some(i) = scan.pids.iter().position(|&p| p == pid) {
            scan.has_window[i] = true;
            if IsHungAppWindow(hwnd) != 0 {
                scan.hung[i] = true;
            }
        }
        1
    }
    let n = pids.len();
    let mut scan = Scan { pids, has_window: vec![false; n], hung: vec![false; n] };
    unsafe { EnumWindows(Some(visit), &mut scan as *mut Scan as LPARAM) };

    for i in 0..n {
        let pid = scan.pids[i];
        // A healthy copy always has windows (even hidden ones) and answers them.
        if scan.hung[i] || !scan.has_window[i] {
            if is_young(pid) {
                continue; // just starting up (e.g. launched twice at once): leave it
            }
            unsafe {
                let h = OpenProcess(PROCESS_TERMINATE, 0, pid);
                if !h.is_null() {
                    TerminateProcess(h, 1);
                    CloseHandle(h);
                    crate::log::line(format!(
                        "start: ended a stuck earlier Nortch (pid {pid}, {})",
                        if scan.hung[i] { "not responding" } else { "no windows" }
                    ));
                }
            }
        }
    }
}

/// Started less than 45 seconds ago? (A first start after an update can be slow.)
fn is_young(pid: u32) -> bool {
    use windows_sys::Win32::Foundation::FILETIME;
    use windows_sys::Win32::System::SystemInformation::GetSystemTimeAsFileTime;
    use windows_sys::Win32::System::Threading::{GetProcessTimes, OpenProcess, PROCESS_QUERY_LIMITED_INFORMATION};
    let ft = |f: FILETIME| ((f.dwHighDateTime as u64) << 32) | f.dwLowDateTime as u64;
    unsafe {
        let h = OpenProcess(PROCESS_QUERY_LIMITED_INFORMATION, 0, pid);
        if h.is_null() {
            return false;
        }
        let z = FILETIME { dwLowDateTime: 0, dwHighDateTime: 0 };
        let (mut created, mut exited, mut kernel, mut user) = (z, z, z, z);
        let ok = GetProcessTimes(h, &mut created, &mut exited, &mut kernel, &mut user) != 0;
        CloseHandle(h);
        let mut now = z;
        GetSystemTimeAsFileTime(&mut now);
        ok && ft(now).saturating_sub(ft(created)) < 45 * 10_000_000
    }
}

/// Does another app's window cover a good part of this screen rect (e.g. a
/// maximized window over the dock)?
pub fn covered_by_app(l: i32, t: i32, r: i32, b: i32) -> bool {
    let area = ((r - l).max(0) as i64) * ((b - t).max(0) as i64);
    if area == 0 {
        return false;
    }
    app_windows().into_iter().any(|w| unsafe {
        if IsIconic(w.hwnd) != 0 {
            return false;
        }
        let mut wr = RECT { left: 0, top: 0, right: 0, bottom: 0 };
        GetWindowRect(w.hwnd, &mut wr);
        let ix = (r.min(wr.right) - l.max(wr.left)).max(0) as i64;
        let iy = (b.min(wr.bottom) - t.max(wr.top)).max(0) as i64;
        ix * iy * 4 >= area // at least a quarter of it
    })
}
