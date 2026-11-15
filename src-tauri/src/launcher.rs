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

/// What a dock click did: "activated" an open window or "launched" the target.
#[tauri::command]
pub fn launch_app(
    target: String,
    args: Option<String>,
    fallback: Option<String>,
    process: Option<String>,
) -> Result<&'static str, String> {
    // Like macOS: a running app comes to the front instead of starting again.
    if let Some(names) = process.as_deref() {
        let names: Vec<String> = names.split('|').map(|n| n.trim().to_lowercase()).filter(|n| !n.is_empty()).collect();
        if !names.is_empty() && activate_window_of(&names) {
            return Ok("activated");
        }
    }
    open(&target, args.as_deref())
        .or_else(|err| match fallback.as_deref() {
            Some(f) if !f.trim().is_empty() => open(f, None),
            _ => Err(err),
        })
        .map(|_| "launched")
}

/// Brings the first normal top-level window of a process named in `names` to the front.
#[cfg(windows)]
fn activate_window_of(names: &[String]) -> bool {
    use windows_sys::Win32::Foundation::{CloseHandle, BOOL, HWND, LPARAM};
    use windows_sys::Win32::System::Threading::{
        OpenProcess, QueryFullProcessImageNameW, PROCESS_NAME_WIN32, PROCESS_QUERY_LIMITED_INFORMATION,
    };
    use windows_sys::Win32::UI::WindowsAndMessaging::{
        EnumWindows, GetWindow, GetWindowLongPtrW, GetWindowTextLengthW, GetWindowThreadProcessId, IsIconic,
        IsWindowVisible, SetForegroundWindow, ShowWindow, GWL_EXSTYLE, GW_OWNER, SW_RESTORE, WS_EX_TOOLWINDOW,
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

    unsafe extern "system" fn visit(hwnd: HWND, lparam: LPARAM) -> BOOL {
        let search = &mut *(lparam as *mut Search);
        let app_window = IsWindowVisible(hwnd) != 0
            && GetWindow(hwnd, GW_OWNER).is_null()
            && GetWindowTextLengthW(hwnd) > 0
            && (GetWindowLongPtrW(hwnd, GWL_EXSTYLE) as u32 & WS_EX_TOOLWINDOW) == 0;
        if app_window {
            let mut pid = 0u32;
            GetWindowThreadProcessId(hwnd, &mut pid);
            if pid != std::process::id() && exe_name(pid).is_some_and(|n| search.names.contains(&n)) {
                search.found = hwnd;
                return 0; // stop: windows come in z-order, so this is the most recent one
            }
        }
        1
    }

    let mut search = Search { names, found: std::ptr::null_mut() };
    unsafe {
        EnumWindows(Some(visit), &mut search as *mut Search as LPARAM);
        if search.found.is_null() {
            return false;
        }
        if IsIconic(search.found) != 0 {
            ShowWindow(search.found, SW_RESTORE);
        }
        SetForegroundWindow(search.found);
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
