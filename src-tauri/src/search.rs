//! Nortch Search: a quick search box (Alt+Space by default) for apps, Windows
//! settings, your files, sums, unit and currency conversions, and the web.
//!
//! * a global hotkey on its own thread (re-registered when you pick another one)
//! * the "search" window, made the first time it's needed
//! * a small index of file *names* in your main folders (Desktop, Documents,
//!   Downloads, Pictures, Music, Videos), built in the background and refreshed
//!   every 10 minutes — nothing is read inside the files, nothing leaves the PC

use std::path::{Path, PathBuf};
use std::sync::atomic::{AtomicBool, AtomicU32, Ordering};
use std::sync::Mutex;
use std::time::{Duration, Instant, SystemTime};

use serde::Serialize;
use tauri::{AppHandle, Emitter, Manager, WebviewUrl, WebviewWindowBuilder};

static HOTKEY_THREAD: AtomicU32 = AtomicU32::new(0);
const WM_APP_REREGISTER: u32 = 0x8000 + 41;

#[derive(Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct FileHit {
    name: String,
    path: String,
    folder: String,
    dir: bool,
}

struct Entry {
    name_lower: String,
    name: String,
    path: PathBuf,
    dir: bool,
    modified: SystemTime,
}

static INDEX: Mutex<(Vec<Entry>, Option<Instant>)> = Mutex::new((Vec::new(), None));
static INDEXING: AtomicBool = AtomicBool::new(false);

fn roots() -> Vec<PathBuf> {
    let home = PathBuf::from(crate::launcher::expand_env("%USERPROFILE%"));
    let mut v: Vec<PathBuf> = ["Desktop", "Documents", "Pictures", "Music", "Videos"].iter().map(|d| home.join(d)).collect();
    v.push(crate::downloads::downloads_folder().unwrap_or_else(|| home.join("Downloads")));
    v.retain(|p| p.is_dir());
    v
}

fn build_index() {
    if INDEXING.swap(true, Ordering::Relaxed) {
        return;
    }
    std::thread::spawn(|| {
        let mut out = Vec::new();
        for root in roots() {
            walk(&root, 0, &mut out);
            if out.len() > 40_000 {
                break;
            }
        }
        crate::log::line(format!("search: indexed {} files and folders", out.len()));
        *INDEX.lock().unwrap_or_else(std::sync::PoisonError::into_inner) = (out, Some(Instant::now()));
        INDEXING.store(false, Ordering::Relaxed);
    });
}

fn walk(dir: &Path, depth: u32, out: &mut Vec<Entry>) {
    let Ok(rd) = std::fs::read_dir(dir) else { return };
    for e in rd.flatten() {
        if out.len() > 40_000 {
            return;
        }
        let name = e.file_name().to_string_lossy().to_string();
        if name.starts_with('.') || name.starts_with('~') || name.eq_ignore_ascii_case("desktop.ini") || name.eq_ignore_ascii_case("node_modules") {
            continue;
        }
        let Ok(meta) = e.metadata() else { continue };
        let dir = meta.is_dir();
        out.push(Entry {
            name_lower: name.to_lowercase(),
            name,
            path: e.path(),
            dir,
            modified: meta.modified().unwrap_or(SystemTime::UNIX_EPOCH),
        });
        if dir && depth < 3 {
            walk(&e.path(), depth + 1, out);
        }
    }
}

/// File and folder names matching `query` (best first).
#[tauri::command(async)]
pub fn search_files(query: String) -> Vec<FileHit> {
    let q = query.trim().to_lowercase();
    {
        let idx = INDEX.lock().unwrap_or_else(std::sync::PoisonError::into_inner);
        if idx.1.is_none_or(|t| t.elapsed() > Duration::from_secs(600)) {
            drop(idx);
            build_index();
        }
    }
    if q.chars().count() < 2 {
        return Vec::new();
    }
    let idx = INDEX.lock().unwrap_or_else(std::sync::PoisonError::into_inner);
    let mut hits: Vec<(i64, &Entry)> = idx
        .0
        .iter()
        .filter_map(|e| {
            let at = e.name_lower.find(&q)?;
            let age_days = SystemTime::now().duration_since(e.modified).map_or(9999, |d| d.as_secs() / 86_400) as i64;
            let mut score = 1000 - at as i64 * 10 - (e.name_lower.len() as i64 - q.len() as i64).min(200);
            if at == 0 {
                score += 400;
            }
            score -= age_days.min(365);
            Some((score, e))
        })
        .collect();
    hits.sort_by(|a, b| b.0.cmp(&a.0));
    hits.into_iter()
        .take(8)
        .map(|(_, e)| FileHit {
            name: e.name.clone(),
            path: e.path.display().to_string(),
            folder: e.path.parent().and_then(|p| p.file_name()).map(|n| n.to_string_lossy().to_string()).unwrap_or_default(),
            dir: e.dir,
        })
        .collect()
}

/// Opens a web address in the default browser (http/https only).
#[tauri::command(async)]
pub fn open_url(url: String) -> Result<(), String> {
    if !(url.starts_with("https://") || url.starts_with("http://")) {
        return Err("not a web address".into());
    }
    crate::launcher::open(&url, None)
}

/// How many `to` one `from` buys (currency codes like "USD", "INR"), from the
/// European Central Bank rates (frankfurter.app; only the two codes are sent).
#[tauri::command(async)]
pub fn fx_rate(from: String, to: String) -> Result<f64, String> {
    let ok = |c: &str| c.len() == 3 && c.chars().all(|ch| ch.is_ascii_alphabetic());
    if !ok(&from) || !ok(&to) {
        return Err("not a currency".into());
    }
    let (from, to) = (from.to_uppercase(), to.to_uppercase());
    let body = crate::net::get_text(&format!("https://api.frankfurter.app/latest?from={from}&to={to}"), Duration::from_secs(8)).ok_or("offline")?;
    let v: serde_json::Value = serde_json::from_str(&body).map_err(|e| e.to_string())?;
    v.get("rates").and_then(|r| r.get(&to)).and_then(|r| r.as_f64()).ok_or_else(|| "unknown currency".into())
}

#[tauri::command]
pub fn hide_search(app: AppHandle) {
    if let Some(w) = app.get_webview_window("search") {
        let _ = w.hide();
    }
}

#[tauri::command]
pub fn open_search(app: AppHandle) {
    toggle(&app, true);
}

/// Shows (or hides, if it's already up) the search box, in the middle of the screen.
pub fn toggle(app: &AppHandle, force_show: bool) {
    let handle = app.clone();
    let _ = app.run_on_main_thread(move || {
        let w = match handle.get_webview_window("search") {
            Some(w) => w,
            None => {
                let built = WebviewWindowBuilder::new(&handle, "search", WebviewUrl::App("index.html".into()))
                    .title("Nortch Search")
                    .inner_size(680.0, 470.0)
                    .transparent(true)
                    .decorations(false)
                    .shadow(false)
                    .resizable(false)
                    .always_on_top(true)
                    .skip_taskbar(true)
                    .visible(false)
                    .additional_browser_args(crate::BROWSER_ARGS)
                    .build();
                match built {
                    Ok(w) => {
                        crate::guard_page(&handle, &w);
                        crate::hit_test::track_other(&handle, &w);
                        w
                    }
                    Err(e) => {
                        crate::log::line(format!("search window: {e}"));
                        return;
                    }
                }
            }
        };
        if !force_show && w.is_visible().unwrap_or(false) {
            let _ = w.hide();
            return;
        }
        if let Ok(Some(mon)) = w.current_monitor().or_else(|_| w.primary_monitor()) {
            let s = mon.scale_factor();
            let (pw, ph) = ((680.0 * s) as i32, (470.0 * s) as i32);
            let x = mon.position().x + (mon.size().width as i32 - pw) / 2;
            let y = mon.position().y + (mon.size().height as i32 * 22 / 100).min(mon.size().height as i32 - ph);
            let _ = w.set_size(tauri::PhysicalSize::new(pw as u32, ph as u32));
            let _ = w.set_position(tauri::PhysicalPosition::new(x, y));
        }
        let _ = w.show();
        let _ = w.set_always_on_top(true);
        let _ = w.set_focus();
        let _ = w.emit("search://open", ());
        build_index();
    });
}

/// The hotkey from the config: (modifiers, virtual key).
fn hotkey_of(app: &AppHandle) -> Option<(u32, u32)> {
    let cfg = app.state::<crate::config::ConfigState>().get().search;
    if !cfg.enabled {
        return None;
    }
    const ALT: u32 = 0x1;
    const CTRL: u32 = 0x2;
    const SPACE: u32 = 0x20;
    Some(match cfg.hotkey.as_str() {
        "ctrl+space" => (CTRL, SPACE),
        "ctrl+alt+space" => (CTRL | ALT, SPACE),
        _ => (ALT, SPACE),
    })
}

/// The config changed: register the (maybe new) hotkey.
pub fn refresh_hotkey() {
    let tid = HOTKEY_THREAD.load(Ordering::Relaxed);
    if tid != 0 {
        #[cfg(windows)]
        unsafe {
            windows_sys::Win32::UI::WindowsAndMessaging::PostThreadMessageW(tid, WM_APP_REREGISTER, 0, 0);
        }
    }
}

pub fn spawn(app: AppHandle) {
    #[cfg(windows)]
    std::thread::spawn(move || unsafe {
        use windows_sys::Win32::System::Threading::GetCurrentThreadId;
        use windows_sys::Win32::UI::Input::KeyboardAndMouse::{RegisterHotKey, UnregisterHotKey, MOD_NOREPEAT};
        use windows_sys::Win32::UI::WindowsAndMessaging::{GetMessageW, MSG, WM_HOTKEY};
        HOTKEY_THREAD.store(GetCurrentThreadId(), Ordering::Relaxed);
        let register = |app: &AppHandle| {
            UnregisterHotKey(std::ptr::null_mut(), 1);
            if let Some((mods, vk)) = hotkey_of(app) {
                if RegisterHotKey(std::ptr::null_mut(), 1, mods | MOD_NOREPEAT, vk) == 0 {
                    crate::log::line("search: that shortcut is taken by another app");
                    let _ = app.emit("search://hotkey-taken", ());
                }
            }
        };
        register(&app);
        let mut msg: MSG = std::mem::zeroed();
        while GetMessageW(&mut msg, std::ptr::null_mut(), 0, 0) > 0 {
            if msg.message == WM_HOTKEY {
                let app = app.clone();
                let _ = std::panic::catch_unwind(std::panic::AssertUnwindSafe(move || toggle(&app, false)));
            } else if msg.message == WM_APP_REREGISTER {
                register(&app);
            }
        }
    });
    #[cfg(not(windows))]
    let _ = app;
}
