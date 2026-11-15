//! A small log file (`%APPDATA%\com.nortch.app\nortch.log`) for things worth
//! looking at when something doesn't work on a user's PC: startup steps,
//! crashes (panics), page errors, apps that won't open. Kept under ~256 KB.
//!
//! Also "safe mode": a marker file is written when Nortch starts and removed
//! once it has been running fine for a while. If the marker is still there at
//! the next start, the last start failed, so this one skips the riskier
//! features (see `crate::SAFE_MODE`).

use std::io::Write;
use std::path::PathBuf;
use std::sync::OnceLock;

static PATH: OnceLock<PathBuf> = OnceLock::new();

/// `%APPDATA%\com.nortch.app` — the same folder Tauri uses for config.json.
pub fn dir() -> PathBuf {
    std::env::var_os("APPDATA")
        .map(PathBuf::from)
        .unwrap_or_else(std::env::temp_dir)
        .join("com.nortch.app")
}

/// Call first thing: opens the log and records panics in it.
pub fn init_early() {
    let dir = dir();
    let _ = std::fs::create_dir_all(&dir);
    let path = dir.join("nortch.log");
    if std::fs::metadata(&path).is_ok_and(|m| m.len() > 256 * 1024) {
        let _ = std::fs::rename(&path, dir.join("nortch.old.log"));
    }
    let _ = PATH.set(path);
    std::panic::set_hook(Box::new(|info| {
        let thread = std::thread::current();
        line(format!("PANIC in thread '{}': {info}", thread.name().unwrap_or("?")));
    }));
    #[cfg(windows)]
    unsafe {
        windows_sys::Win32::System::Diagnostics::Debug::SetUnhandledExceptionFilter(Some(on_crash));
    }
}

/// Native crashes (access violations etc., e.g. inside a Windows component or a
/// third-party DLL) never reach Rust's panic hook: record which module crashed.
#[cfg(windows)]
unsafe extern "system" fn on_crash(info: *const windows_sys::Win32::System::Diagnostics::Debug::EXCEPTION_POINTERS) -> i32 {
    use windows_sys::Win32::System::LibraryLoader::{
        GetModuleFileNameW, GetModuleHandleExW, GET_MODULE_HANDLE_EX_FLAG_FROM_ADDRESS,
        GET_MODULE_HANDLE_EX_FLAG_UNCHANGED_REFCOUNT,
    };
    if info.is_null() || (*info).ExceptionRecord.is_null() {
        return 0;
    }
    let rec = &*(*info).ExceptionRecord;
    let addr = rec.ExceptionAddress as usize;
    let mut module: windows_sys::Win32::Foundation::HMODULE = std::ptr::null_mut();
    let mut name = String::from("?");
    let mut offset = 0usize;
    if GetModuleHandleExW(
        GET_MODULE_HANDLE_EX_FLAG_FROM_ADDRESS | GET_MODULE_HANDLE_EX_FLAG_UNCHANGED_REFCOUNT,
        addr as *const u16,
        &mut module,
    ) != 0
    {
        let mut buf = [0u16; 512];
        let n = GetModuleFileNameW(module, buf.as_mut_ptr(), buf.len() as u32) as usize;
        name = String::from_utf16_lossy(&buf[..n]);
        offset = addr.wrapping_sub(module as usize);
    }
    line(format!(
        "CRASH: exception 0x{:08X} in {} +0x{:X} (thread '{}')",
        rec.ExceptionCode as u32,
        name,
        offset,
        std::thread::current().name().unwrap_or("?")
    ));
    0 // EXCEPTION_CONTINUE_SEARCH: let Windows end the process as usual
}

pub fn line(msg: impl AsRef<str>) {
    let msg = msg.as_ref();
    eprintln!("[nortch] {msg}");
    let Some(path) = PATH.get() else { return };
    if let Ok(mut f) = std::fs::OpenOptions::new().create(true).append(true).open(path) {
        let secs = std::time::SystemTime::now()
            .duration_since(std::time::UNIX_EPOCH)
            .map(|d| d.as_secs())
            .unwrap_or(0);
        let _ = writeln!(f, "{secs} {msg}");
    }
}

fn marker() -> PathBuf {
    dir().join("starting.flag")
}

/// True if the previous start never finished. Marks this start as in progress.
pub fn begin_start() -> bool {
    let failed_before = marker().exists();
    let _ = std::fs::write(marker(), b"1");
    failed_before
}

/// This start went fine: clear the marker after Nortch has run for a while.
pub fn finish_start_later() {
    std::thread::spawn(|| {
        std::thread::sleep(std::time::Duration::from_secs(20));
        let _ = std::fs::remove_file(marker());
        line("startup: ok (running 20 s)");
    });
}

/// From the pages: errors in the island / dock / widgets / settings UI.
#[tauri::command]
pub fn log_js(window: tauri::WebviewWindow, message: String) {
    let msg: String = message.chars().take(2000).collect();
    line(format!("page '{}': {msg}", window.label()));
}
