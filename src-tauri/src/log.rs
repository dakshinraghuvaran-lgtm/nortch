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

/// Runs `body` on its own named thread and keeps it running: if it stops with an
/// error (a panic) it's logged and started again a moment later, so one bad case
/// (an odd song tag, a missing window…) can't switch a feature off or close Nortch.
/// `body` returning normally ends the thread.
pub fn supervised(name: &'static str, body: impl Fn() + Send + 'static) {
    let spawned = std::thread::Builder::new().name(name.into()).spawn(move || {
        let mut restarts = 0u32;
        loop {
            match std::panic::catch_unwind(std::panic::AssertUnwindSafe(&body)) {
                Ok(()) => break,
                Err(_) => {
                    restarts += 1;
                    line(format!("{name}: stopped by an error; starting it again (#{restarts})"));
                    // Back off if it keeps failing.
                    let wait = if restarts < 5 { 1 } else if restarts < 20 { 5 } else { 30 };
                    std::thread::sleep(std::time::Duration::from_secs(wait));
                }
            }
        }
    });
    if let Err(e) = spawned {
        line(format!("{name}: couldn't start: {e}"));
    }
}

/// Writes `text` to `path` safely: to a temporary file first, then swapped in, so a
/// crash or power cut mid-write can never leave the file half-written or empty.
pub fn write_atomic(path: &std::path::Path, text: &[u8]) -> std::io::Result<()> {
    if let Some(dir) = path.parent() {
        std::fs::create_dir_all(dir)?;
    }
    let tmp = path.with_extension("tmp");
    {
        let mut f = std::fs::File::create(&tmp)?;
        f.write_all(text)?;
        f.sync_all()?;
    }
    std::fs::rename(&tmp, path)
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

/// How many starts in a row never finished (0 = the last one went fine). Marks this
/// start as in progress. A start counts as finished after 20 s, or when Nortch is
/// quit normally (see `clean_exit`); being closed by the installer during an update
/// or a double launch is a single miss, so safe mode needs two in a row.
pub fn begin_start() -> u32 {
    let before = std::fs::read_to_string(marker())
        .ok()
        .map(|s| s.trim().parse::<u32>().unwrap_or(1))
        .unwrap_or(0);
    let _ = std::fs::write(marker(), (before + 1).to_string());
    before
}

/// Nortch is closing normally: that start wasn't a failed one.
pub fn clean_exit() {
    let _ = std::fs::remove_file(marker());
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
