//! Opening dock targets and detecting which dock apps are running.

/// Expands `%VAR%` references (ShellExecute does not).
pub fn expand_env(input: &str) -> String {
    let mut out = String::with_capacity(input.len());
    let mut rest = input;
    while let Some(start) = rest.find('%') {
        out.push_str(&rest[..start]);
        let after = &rest[start + 1..];
        match after.find('%') {
            Some(end) => {
                let name = &after[..end];
                match std::env::var(name) {
                    Ok(v) if !name.is_empty() => out.push_str(&v),
                    _ => {
                        out.push('%');
                        out.push_str(name);
                        out.push('%');
                    }
                }
                rest = &after[end + 1..];
            }
            None => {
                out.push('%');
                rest = after;
            }
        }
    }
    out.push_str(rest);
    out
}

/// Open an .exe, file, folder, URL or URI (`ms-settings:`, `shell:Downloads`, …).
pub fn open(target: &str, args: Option<&str>) -> Result<(), String> {
    let target = expand_env(target.trim());
    if target.is_empty() {
        return Err("empty target".into());
    }
    open_impl(&target, args.map(expand_env).as_deref())
}

#[cfg(windows)]
fn open_impl(target: &str, args: Option<&str>) -> Result<(), String> {
    use std::ptr::null;
    use windows_sys::Win32::UI::Shell::ShellExecuteW;
    use windows_sys::Win32::UI::WindowsAndMessaging::SW_SHOWNORMAL;

    fn wide(s: &str) -> Vec<u16> {
        s.encode_utf16().chain(std::iter::once(0)).collect()
    }
    let verb = wide("open");
    let file = wide(target);
    let params = args.map(wide);
    let result = unsafe {
        ShellExecuteW(
            std::ptr::null_mut(),
            verb.as_ptr(),
            file.as_ptr(),
            params.as_ref().map_or(null(), |p| p.as_ptr()),
            null(),
            SW_SHOWNORMAL,
        )
    };
    // ShellExecute returns a value > 32 on success.
    if result as isize > 32 {
        Ok(())
    } else {
        Err(format!("ShellExecute failed ({}) for {target}", result as isize))
    }
}

#[cfg(not(windows))]
fn open_impl(target: &str, args: Option<&str>) -> Result<(), String> {
    let opener = if cfg!(target_os = "macos") { "open" } else { "xdg-open" };
    let mut cmd = std::process::Command::new(opener);
    cmd.arg(target);
    if let Some(a) = args {
        cmd.args(a.split_whitespace());
    }
    cmd.spawn().map(|_| ()).map_err(|e| e.to_string())
}

/// What a dock click did: "activated" an open window, "launched" the target, or "start".
#[tauri::command]
pub fn launch_app(
    target: String,
    args: Option<String>,
    fallback: Option<String>,
    process: Option<String>,
) -> Result<&'static str, String> {
    if target.trim().eq_ignore_ascii_case("nortch:start") {
        press_windows_key();
        return Ok("start");
    }
    // Like macOS: a running app comes to the front instead of starting again.
    if let Some(names) = process.as_deref() {
        let names: Vec<String> = names.split('|').map(|n| n.trim().to_lowercase()).filter(|n| !n.is_empty()).collect();
        if !names.is_empty() && activate_window_of(&names) {
            return Ok("activated");
        }
    }
    open(&target, args.as_deref())
        .or_else(|err| match fallback.as_deref() {
            Some(f) if !f.trim().is_empty() => {
                crate::log::line(format!("launch: {err}; trying fallback {f}"));
                open(f, None)
            }
            _ => Err(err),
        })
        .map(|_| "launched")
        .inspect_err(|e| crate::log::line(format!("launch failed: {e}")))
}

/// Opens the Start menu, as if the Windows key was pressed.
#[cfg(windows)]
pub fn press_windows_key() {
    use windows_sys::Win32::UI::Input::KeyboardAndMouse::{
        SendInput, INPUT, INPUT_0, INPUT_KEYBOARD, KEYBDINPUT, KEYEVENTF_KEYUP, VK_LWIN,
    };
    let key = |flags| INPUT {
        r#type: INPUT_KEYBOARD,
        Anonymous: INPUT_0 {
            ki: KEYBDINPUT { wVk: VK_LWIN, wScan: 0, dwFlags: flags, time: 0, dwExtraInfo: 0 },
        },
    };
    let inputs = [key(0), key(KEYEVENTF_KEYUP)];
    unsafe {
        SendInput(inputs.len() as u32, inputs.as_ptr(), std::mem::size_of::<INPUT>() as i32);
    }
}

#[cfg(not(windows))]
pub fn press_windows_key() {}

/// Brings the most recent real window of a process named in `names` to the front.
///
/// Skips hidden and *cloaked* windows: apps such as Settings or Calculator keep a
/// suspended, invisible window around after you close them, and "activating" that
/// would look like the click did nothing.
#[cfg(windows)]
fn activate_window_of(names: &[String]) -> bool {
    use windows_sys::Win32::Foundation::{CloseHandle, BOOL, HWND, LPARAM, RECT};
    use windows_sys::Win32::Graphics::Dwm::{DwmGetWindowAttribute, DWMWA_CLOAKED};
    use windows_sys::Win32::System::Threading::{
        OpenProcess, QueryFullProcessImageNameW, PROCESS_NAME_WIN32, PROCESS_QUERY_LIMITED_INFORMATION,
    };
    use windows_sys::Win32::UI::Input::KeyboardAndMouse::{
        SendInput, INPUT, INPUT_0, INPUT_KEYBOARD, KEYBDINPUT, KEYEVENTF_KEYUP, VK_MENU,
    };
    use windows_sys::Win32::UI::WindowsAndMessaging::{
        BringWindowToTop, EnumWindows, GetForegroundWindow, GetWindow, GetWindowLongPtrW, GetWindowRect,
        GetWindowTextLengthW, GetWindowThreadProcessId, IsIconic, IsWindowVisible, SetForegroundWindow, ShowWindow,
        GWL_EXSTYLE, GW_OWNER, SW_RESTORE, SW_SHOW, WS_EX_TOOLWINDOW,
    };

    struct Search<'a> {
        names: &'a [String],
        found: HWND,
    }

    fn exe_name(pid: u32) -> Option<String> {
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
                path.rsplit('\\').next().unwrap_or(&path).to_lowercase()
            })
        }
    }

    unsafe fn is_real_window(hwnd: HWND) -> bool {
        if IsWindowVisible(hwnd) == 0
            || !GetWindow(hwnd, GW_OWNER).is_null()
            || GetWindowTextLengthW(hwnd) == 0
            || (GetWindowLongPtrW(hwnd, GWL_EXSTYLE) as u32 & WS_EX_TOOLWINDOW) != 0
        {
            return false;
        }
        let mut cloaked: u32 = 0;
        let hr = DwmGetWindowAttribute(
            hwnd,
            DWMWA_CLOAKED as u32,
            &mut cloaked as *mut u32 as *mut _,
            std::mem::size_of::<u32>() as u32,
        );
        if hr == 0 && cloaked != 0 {
            return false;
        }
        let mut r = RECT { left: 0, top: 0, right: 0, bottom: 0 };
        GetWindowRect(hwnd, &mut r);
        IsIconic(hwnd) != 0 || (r.right - r.left > 0 && r.bottom - r.top > 0)
    }

    unsafe extern "system" fn visit(hwnd: HWND, lparam: LPARAM) -> BOOL {
        let search = &mut *(lparam as *mut Search);
        if is_real_window(hwnd) {
            let mut pid = 0u32;
            GetWindowThreadProcessId(hwnd, &mut pid);
            if pid != std::process::id() && exe_name(pid).is_some_and(|n| search.names.contains(&n)) {
                search.found = hwnd;
                return 0; // windows come in z-order: this is the most recent one
            }
        }
        1
    }

    let mut search = Search { names, found: std::ptr::null_mut() };
    unsafe {
        EnumWindows(Some(visit), &mut search as *mut Search as LPARAM);
        let hwnd = search.found;
        if hwnd.is_null() {
            return false;
        }
        if IsIconic(hwnd) != 0 {
            ShowWindow(hwnd, SW_RESTORE);
        } else {
            ShowWindow(hwnd, SW_SHOW);
        }
        if SetForegroundWindow(hwnd) == 0 || GetForegroundWindow() != hwnd {
            // Windows only lets the app that got the last input change the foreground;
            // a tap of Alt counts as input and lifts that lock.
            let alt = |flags| INPUT {
                r#type: INPUT_KEYBOARD,
                Anonymous: INPUT_0 { ki: KEYBDINPUT { wVk: VK_MENU, wScan: 0, dwFlags: flags, time: 0, dwExtraInfo: 0 } },
            };
            let inputs = [alt(0), alt(KEYEVENTF_KEYUP)];
            SendInput(2, inputs.as_ptr(), std::mem::size_of::<INPUT>() as i32);
            BringWindowToTop(hwnd);
            SetForegroundWindow(hwnd);
        }
        if GetForegroundWindow() != hwnd {
            crate::log::line(format!("activate: could not bring {names:?} to the front; launching instead"));
            return false;
        }
    }
    true
}

#[cfg(not(windows))]
fn activate_window_of(_names: &[String]) -> bool {
    false
}

/// Executable names of all running processes (e.g. `spotify.exe`), lower-cased.
#[tauri::command]
pub fn running_processes() -> Vec<String> {
    let mut names = process_names();
    names.sort_unstable();
    names.dedup();
    names
}

#[cfg(windows)]
fn process_names() -> Vec<String> {
    use windows_sys::Win32::Foundation::{CloseHandle, INVALID_HANDLE_VALUE};
    use windows_sys::Win32::System::Diagnostics::ToolHelp::{
        CreateToolhelp32Snapshot, Process32FirstW, Process32NextW, PROCESSENTRY32W, TH32CS_SNAPPROCESS,
    };
    let mut out = Vec::new();
    unsafe {
        let snap = CreateToolhelp32Snapshot(TH32CS_SNAPPROCESS, 0);
        if snap == INVALID_HANDLE_VALUE {
            return out;
        }
        let mut entry: PROCESSENTRY32W = std::mem::zeroed();
        entry.dwSize = std::mem::size_of::<PROCESSENTRY32W>() as u32;
        if Process32FirstW(snap, &mut entry) != 0 {
            loop {
                let len = entry.szExeFile.iter().position(|&c| c == 0).unwrap_or(entry.szExeFile.len());
                out.push(String::from_utf16_lossy(&entry.szExeFile[..len]).to_lowercase());
                if Process32NextW(snap, &mut entry) == 0 {
                    break;
                }
            }
        }
        CloseHandle(snap);
    }
    out
}

#[cfg(not(windows))]
fn process_names() -> Vec<String> {
    let Ok(dir) = std::fs::read_dir("/proc") else { return Vec::new() };
    dir.flatten()
        .filter_map(|e| std::fs::read_to_string(e.path().join("comm")).ok())
        .map(|s| s.trim().to_lowercase())
        .collect()
}

#[cfg(test)]
mod tests {
    use super::expand_env;

    #[test]
    fn expands_known_and_keeps_unknown() {
        std::env::set_var("NORTCH_TEST_VAR", "X");
        assert_eq!(expand_env("a%NORTCH_TEST_VAR%b"), "aXb");
        assert_eq!(expand_env("%NOPE_NOT_SET%\\x"), "%NOPE_NOT_SET%\\x");
        assert_eq!(expand_env("100%"), "100%");
    }
}
