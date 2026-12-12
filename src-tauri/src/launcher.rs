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

/// What a dock click did: "activated" an open window, "launched" the target,
/// or "action" (Start menu, Task View, Show Desktop, App Library).
#[tauri::command(async)]
pub fn launch_app(
    app: tauri::AppHandle,
    target: String,
    args: Option<String>,
    fallback: Option<String>,
    process: Option<String>,
) -> Result<&'static str, String> {
    let t = target.trim().to_ascii_lowercase();
    if let Some(action) = t.strip_prefix("nortch:") {
        system_action(&app, action);
        return Ok("action");
    }
    // Like macOS: a running app comes to the front instead of starting again.
    if let Some(names) = process.as_deref() {
        let names: Vec<String> = names.split('|').map(|n| n.trim().to_lowercase()).filter(|n| !n.is_empty()).collect();
        if !names.is_empty() && activate_window_of(&names) {
            return Ok("activated");
        }
    }
    // Websites can open as their own app window (Edge app mode: no tabs or address bar).
    if (t.starts_with("https://") || t.starts_with("http://")) && args.is_none() {
        use tauri::Manager;
        let as_app = app.state::<crate::config::ConfigState>().get().dock.web_app_windows;
        if as_app && open("msedge.exe", Some(&format!("--app=\"{}\"", target.trim()))).is_ok() {
            return Ok("launched");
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

/// Dock buttons that aren't apps.
fn system_action(app: &tauri::AppHandle, action: &str) {
    #[cfg(windows)]
    {
        use windows_sys::Win32::UI::Input::KeyboardAndMouse::{VK_LWIN, VK_TAB};
        match action {
            "start" => crate::win::press_keys(&[VK_LWIN]),
            "taskview" => crate::win::press_keys(&[VK_LWIN, VK_TAB]),
            "desktop" => crate::win::toggle_desktop(),
            "library" => crate::open_library(app, None),
            _ => {}
        }
    }
    #[cfg(not(windows))]
    if action == "library" {
        crate::open_library(app, None);
    }
}

#[cfg(windows)]
pub(crate) fn activate_window_of(names: &[String]) -> bool {
    if names.is_empty() {
        return false;
    }
    let Some(w) = crate::win::app_windows().into_iter().find(|w| names.contains(&w.exe)) else { return false };
    if crate::win::activate(w.hwnd) {
        true
    } else {
        crate::log::line(format!("activate: could not bring {names:?} to the front; launching instead"));
        false
    }
}

#[cfg(not(windows))]
pub(crate) fn activate_window_of(_names: &[String]) -> bool {
    false
}

/// The island's Shortcuts panel.
#[tauri::command(async)]
pub fn quick_action(app: tauri::AppHandle, name: String) -> Result<(), String> {
    // A screenshot from the island: get the island out of the picture first.
    if name == "screenshot" {
        use tauri::Manager;
        if let Some(island) = app.get_webview_window("island") {
            let _ = island.hide();
            std::thread::spawn(move || {
                std::thread::sleep(std::time::Duration::from_millis(350));
                #[cfg(windows)]
                {
                    use windows_sys::Win32::UI::Input::KeyboardAndMouse::{VK_LWIN, VK_SHIFT};
                    crate::win::press_keys(&[VK_LWIN, VK_SHIFT, 0x53]);
                }
                // The snipping overlay has frozen the screen by now: bring the island back.
                std::thread::sleep(std::time::Duration::from_millis(1200));
                let _ = island.show();
                let _ = island.set_always_on_top(true);
            });
            return Ok(());
        }
    }
    #[cfg(windows)]
    {
        use windows_sys::Win32::UI::Input::KeyboardAndMouse::{VK_LWIN, VK_OEM_PERIOD, VK_SHIFT, VK_TAB};
        const VK_S: u16 = 0x53;
        const VK_V: u16 = 0x56;
        match name.as_str() {
            "screenshot" => crate::win::press_keys(&[VK_LWIN, VK_SHIFT, VK_S]),
            "clipboard" => crate::win::press_keys(&[VK_LWIN, VK_V]),
            "emoji" => crate::win::press_keys(&[VK_LWIN, VK_OEM_PERIOD]),
            "desktop" => crate::win::toggle_desktop(),
            "taskview" => crate::win::press_keys(&[VK_LWIN, VK_TAB]),
            "lock" => unsafe {
                windows_sys::Win32::System::Shutdown::LockWorkStation();
            },
            "settings" => return open("ms-settings:", None),
            "explorer" => return open("explorer.exe", None),
            "calculator" => return open("calculator:", None),
            "notepad" => return open("notepad.exe", None),
            _ => return Err(format!("unknown action {name}")),
        }
        Ok(())
    }
    #[cfg(not(windows))]
    {
        let _ = name;
        Ok(())
    }
}

/// Apps with an open window right now (front to back), one entry per app.
#[derive(Clone, serde::Serialize)]
#[serde(rename_all = "camelCase")]
pub struct OpenApp {
    /// Lower-case executable name, e.g. "chrome.exe".
    pub exe: String,
    pub path: String,
    pub name: String,
}

#[tauri::command]
pub async fn open_apps() -> Vec<OpenApp> {
    tauri::async_runtime::spawn_blocking(open_apps_now).await.unwrap_or_default()
}

#[cfg(windows)]
fn open_apps_now() -> Vec<OpenApp> {
    use std::collections::HashMap;
    use std::sync::Mutex;
    // Friendly names ("Google Chrome") come from the exe's file description; cached.
    static NAMES: Mutex<Option<HashMap<String, String>>> = Mutex::new(None);
    let mut seen = std::collections::HashSet::new();
    let wins: Vec<_> = crate::win::app_windows().into_iter().filter(|w| seen.insert(w.exe.clone())).collect();
    let mut cache = NAMES.lock().unwrap_or_else(std::sync::PoisonError::into_inner);
    let cache = cache.get_or_insert_with(HashMap::new);
    wins.into_iter()
        .map(|w| {
            let name = cache.entry(w.path.clone()).or_insert_with(|| describe_exe(&w.path, &w.exe)).clone();
            OpenApp { exe: w.exe, path: w.path, name }
        })
        .collect()
}

/// "Google Chrome" for chrome.exe: the FileDescription in the exe's version
/// resource (plain file reading, no shell or COM), else the capitalised name.
#[cfg(windows)]
fn describe_exe(path: &str, exe: &str) -> String {
    use windows_sys::Win32::Storage::FileSystem::{GetFileVersionInfoSizeW, GetFileVersionInfoW, VerQueryValueW};
    let fallback = || {
        let stem = exe.trim_end_matches(".exe");
        let mut c = stem.chars();
        c.next().map(|f| f.to_uppercase().collect::<String>() + c.as_str()).unwrap_or_default()
    };
    let wpath = crate::win::wide(path);
    unsafe {
        let mut handle = 0u32;
        let size = GetFileVersionInfoSizeW(wpath.as_ptr(), &mut handle);
        if size == 0 {
            return fallback();
        }
        let mut buf = vec![0u8; size as usize];
        if GetFileVersionInfoW(wpath.as_ptr(), 0, size, buf.as_mut_ptr().cast()) == 0 {
            return fallback();
        }
        let mut ptr: *mut core::ffi::c_void = std::ptr::null_mut();
        let mut len = 0u32;
        let translation = crate::win::wide("\\VarFileInfo\\Translation");
        if VerQueryValueW(buf.as_ptr().cast(), translation.as_ptr(), &mut ptr, &mut len) == 0 || len < 4 || ptr.is_null() {
            return fallback();
        }
        let lang = *(ptr as *const u16);
        let cp = *(ptr as *const u16).add(1);
        let key = crate::win::wide(&format!("\\StringFileInfo\\{lang:04x}{cp:04x}\\FileDescription"));
        if VerQueryValueW(buf.as_ptr().cast(), key.as_ptr(), &mut ptr, &mut len) == 0 || len == 0 || ptr.is_null() {
            return fallback();
        }
        let text = std::slice::from_raw_parts(ptr as *const u16, len as usize);
        let s = crate::win::from_wide(text).trim().to_string();
        if s.is_empty() {
            fallback()
        } else {
            s
        }
    }
}

#[cfg(not(windows))]
fn open_apps_now() -> Vec<OpenApp> {
    Vec::new()
}

/// Asks an app to quit (closes its windows, like File → Exit).
#[tauri::command(async)]
pub fn quit_process(process: String) -> usize {
    let names: Vec<String> = process.split('|').map(|n| n.trim().to_lowercase()).filter(|n| !n.is_empty()).collect();
    #[cfg(windows)]
    {
        crate::win::close_windows_of(&names)
    }
    #[cfg(not(windows))]
    {
        let _ = names;
        0
    }
}

/// Executable names of all running processes (e.g. `spotify.exe`), lower-cased.
#[tauri::command(async)]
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
