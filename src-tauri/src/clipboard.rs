//! Clipboard history for the island's Shelf: the last 20 pieces of text copied
//! anywhere on the PC. Clicking one in the island pastes it into the app you were
//! using; the × removes it.
//!
//! A thread watches Windows' clipboard counter a few times a second. Text that
//! password managers mark as private (the standard "don't record this" clipboard
//! formats) is never kept. The list is saved to `clipboard.json` next to config.json.

use std::sync::atomic::{AtomicIsize, AtomicU64, Ordering};
use std::sync::Mutex;

use serde::{Deserialize, Serialize};
use tauri::{AppHandle, Emitter, Manager, State};

const MAX_ITEMS: usize = 20;
/// Very long copies are kept, but cut to this many characters.
const MAX_CHARS: usize = 50_000;

#[derive(Clone, Debug, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ClipItem {
    pub id: u64,
    pub text: String,
    /// Unix ms when it was copied.
    pub at: f64,
}

#[derive(Default)]
pub struct ClipState {
    items: Mutex<Vec<ClipItem>>,
    next_id: AtomicU64,
    /// The last window that wasn't Nortch's: where a paste from the island goes.
    target: AtomicIsize,
}

fn file() -> std::path::PathBuf {
    crate::log::dir().join("clipboard.json")
}

fn now_ms() -> f64 {
    std::time::SystemTime::now().duration_since(std::time::UNIX_EPOCH).map(|d| d.as_millis() as f64).unwrap_or(0.0)
}

impl ClipState {
    fn list(&self) -> Vec<ClipItem> {
        self.items.lock().unwrap_or_else(std::sync::PoisonError::into_inner).clone()
    }

    /// Adds text at the top (moving it up if it was already in the list).
    fn push(&self, text: String) -> bool {
        let text: String = if text.chars().count() > MAX_CHARS { text.chars().take(MAX_CHARS).collect() } else { text };
        if text.trim().is_empty() {
            return false;
        }
        let mut items = self.items.lock().unwrap_or_else(std::sync::PoisonError::into_inner);
        if items.first().is_some_and(|i| i.text == text) {
            return false;
        }
        items.retain(|i| i.text != text);
        let id = self.next_id.fetch_add(1, Ordering::Relaxed) + 1;
        items.insert(0, ClipItem { id, text, at: now_ms() });
        items.truncate(MAX_ITEMS);
        true
    }

    fn save(&self) {
        let items = self.list();
        if let Ok(json) = serde_json::to_string(&items) {
            let _ = std::fs::write(file(), json);
        }
    }

    fn load(&self) {
        let Ok(text) = std::fs::read_to_string(file()) else { return };
        let Ok(mut items) = serde_json::from_str::<Vec<ClipItem>>(&text) else { return };
        items.truncate(MAX_ITEMS);
        let max_id = items.iter().map(|i| i.id).max().unwrap_or(0);
        self.next_id.store(max_id, Ordering::Relaxed);
        *self.items.lock().unwrap_or_else(std::sync::PoisonError::into_inner) = items;
    }
}

fn changed(app: &AppHandle) {
    let state = app.state::<ClipState>();
    state.save();
    let _ = app.emit("clipboard://changed", state.list());
}

#[tauri::command]
pub fn clip_list(state: State<'_, ClipState>) -> Vec<ClipItem> {
    state.list()
}

#[tauri::command]
pub fn clip_remove(app: AppHandle, id: u64, state: State<'_, ClipState>) {
    state.items.lock().unwrap_or_else(std::sync::PoisonError::into_inner).retain(|i| i.id != id);
    changed(&app);
}

#[tauri::command]
pub fn clip_clear(app: AppHandle, state: State<'_, ClipState>) {
    state.items.lock().unwrap_or_else(std::sync::PoisonError::into_inner).clear();
    changed(&app);
}

/// Puts the item back on the clipboard and pastes it (Ctrl+V) into the app you were in.
#[tauri::command]
pub async fn clip_paste(app: AppHandle, id: u64, paste: Option<bool>) -> Result<(), String> {
    let state = app.state::<ClipState>();
    let text = state.items.lock().unwrap_or_else(std::sync::PoisonError::into_inner).iter().find(|i| i.id == id).map(|i| i.text.clone()).ok_or("not in the list")?;
    let target = state.target.load(Ordering::Relaxed);
    let paste = paste.unwrap_or(true);
    tauri::async_runtime::spawn_blocking(move || {
        imp::set_text(&text)?;
        if paste {
            imp::paste_into(target);
        }
        Ok::<_, String>(())
    })
    .await
    .map_err(|e| e.to_string())?
}

/// The last picture copied (as a .bmp), served to the island at `/shot?v=…`.
static SHOT: Mutex<Option<Vec<u8>>> = Mutex::new(None);
static SHOT_VERSION: AtomicU64 = AtomicU64::new(0);

#[derive(Clone, Serialize)]
#[serde(rename_all = "camelCase")]
struct Shot {
    version: u64,
    width: i32,
    height: i32,
}

/// Today's date, "2026-12-12" (local time).
pub fn today() -> String {
    imp::stamp().chars().take(10).collect()
}

pub fn shot_bytes() -> Option<Vec<u8>> {
    SHOT.lock().unwrap_or_else(std::sync::PoisonError::into_inner).clone()
}

/// Saves a screenshot (PNG from the island) to Pictures\Screenshots and returns its path.
#[tauri::command(async)]
pub fn save_screenshot(data: String) -> Result<String, String> {
    use base64::Engine;
    let b64 = data.split_once(',').map_or(data.as_str(), |(_, b)| b);
    let bytes = base64::engine::general_purpose::STANDARD.decode(b64).map_err(|e| e.to_string())?;
    let dir = std::path::PathBuf::from(crate::launcher::expand_env(r"%USERPROFILE%\Pictures\Screenshots"));
    std::fs::create_dir_all(&dir).map_err(|e| e.to_string())?;
    let mut path = dir.join(format!("Nortch {}.png", imp::stamp()));
    let mut n = 2;
    while path.exists() {
        path = dir.join(format!("Nortch {} ({n}).png", imp::stamp()));
        n += 1;
    }
    std::fs::write(&path, bytes).map_err(|e| e.to_string())?;
    Ok(path.display().to_string())
}

pub fn spawn(app: AppHandle) {
    app.state::<ClipState>().load();
    crate::log::supervised("clipboard", move || {
        let app = app.clone();
        let mut last_seq = imp::sequence();
        loop {
            std::thread::sleep(std::time::Duration::from_millis(250));
            let state = app.state::<ClipState>();
            if let Some(w) = imp::foreground_other_than_us() {
                state.target.store(w, Ordering::Relaxed);
            }
            let seq = imp::sequence();
            if seq == last_seq {
                continue;
            }
            last_seq = seq;
            let island = app.state::<crate::config::ConfigState>().get().island;
            // A screenshot (or any picture copied): the island shows it with Save / Open.
            if island.shot_preview {
                if let Some((bmp, w, h)) = imp::read_dib() {
                    let v = SHOT_VERSION.fetch_add(1, Ordering::Relaxed) + 1;
                    *SHOT.lock().unwrap_or_else(std::sync::PoisonError::into_inner) = Some(bmp);
                    let _ = app.emit_to("island", "shot://new", Shot { version: v, width: w, height: h });
                    continue;
                }
            }
            if !island.clipboard {
                continue;
            }
            if let Some(text) = imp::read_text() {
                if state.push(text) {
                    changed(&app);
                }
            }
        }
    });
}

#[cfg(windows)]
mod imp {
    use windows_sys::Win32::Foundation::HWND;
    use windows_sys::Win32::System::DataExchange::{
        CloseClipboard, EmptyClipboard, GetClipboardData, GetClipboardSequenceNumber, IsClipboardFormatAvailable, OpenClipboard,
        RegisterClipboardFormatW, SetClipboardData,
    };
    use windows_sys::Win32::System::Memory::{GlobalAlloc, GlobalLock, GlobalSize, GlobalUnlock, GMEM_MOVEABLE};
    use windows_sys::Win32::System::Ole::CF_UNICODETEXT;
    use windows_sys::Win32::System::Threading::GetCurrentProcessId;
    use windows_sys::Win32::UI::WindowsAndMessaging::{GetForegroundWindow, GetWindowThreadProcessId, IsWindow};

    fn wide(s: &str) -> Vec<u16> {
        s.encode_utf16().chain(std::iter::once(0)).collect()
    }

    pub fn sequence() -> u32 {
        unsafe { GetClipboardSequenceNumber() }
    }

    fn open() -> bool {
        for _ in 0..8 {
            if unsafe { OpenClipboard(std::ptr::null_mut()) } != 0 {
                return true;
            }
            std::thread::sleep(std::time::Duration::from_millis(25));
        }
        false
    }

    /// Password managers and private windows mark their copies with these formats.
    unsafe fn is_private() -> bool {
        for name in ["ExcludeClipboardContentFromMonitorProcessing", "Clipboard Viewer Ignore"] {
            let f = RegisterClipboardFormatW(wide(name).as_ptr());
            if f != 0 && IsClipboardFormatAvailable(f) != 0 {
                return true;
            }
        }
        // "CanIncludeInClipboardHistory" = 0: the app asks not to be kept in history.
        let f = RegisterClipboardFormatW(wide("CanIncludeInClipboardHistory").as_ptr());
        if f != 0 && IsClipboardFormatAvailable(f) != 0 {
            let h = GetClipboardData(f);
            if !h.is_null() {
                let p = GlobalLock(h) as *const u32;
                let allowed = p.is_null() || *p != 0;
                GlobalUnlock(h);
                if !allowed {
                    return true;
                }
            }
        }
        false
    }

    /// "2026-12-12 at 16.43.05" in local time.
    pub fn stamp() -> String {
        let mut t: windows_sys::Win32::Foundation::SYSTEMTIME = unsafe { std::mem::zeroed() };
        unsafe { windows_sys::Win32::System::SystemInformation::GetLocalTime(&mut t) };
        format!("{:04}-{:02}-{:02} at {:02}.{:02}.{:02}", t.wYear, t.wMonth, t.wDay, t.wHour, t.wMinute, t.wSecond)
    }

    /// The picture on the clipboard as a .bmp file (bytes, width, height).
    pub fn read_dib() -> Option<(Vec<u8>, i32, i32)> {
        const CF_DIB: u32 = 8;
        let dib = unsafe {
            if IsClipboardFormatAvailable(CF_DIB) == 0 || !open() {
                return None;
            }
            let got = (|| {
                let h = GetClipboardData(CF_DIB);
                if h.is_null() {
                    return None;
                }
                let p = GlobalLock(h) as *const u8;
                if p.is_null() {
                    return None;
                }
                let size = GlobalSize(h).min(256 * 1024 * 1024);
                let bytes = std::slice::from_raw_parts(p, size).to_vec();
                GlobalUnlock(h);
                Some(bytes)
            })();
            CloseClipboard();
            got?
        };
        if dib.len() < 40 {
            return None;
        }
        let u32_at = |o: usize| u32::from_le_bytes([dib[o], dib[o + 1], dib[o + 2], dib[o + 3]]);
        let header = u32_at(0) as usize;
        let (w, h) = (u32_at(4) as i32, u32_at(8) as i32);
        let bits = u16::from_le_bytes([dib[14], dib[15]]) as u32;
        let compression = u32_at(16);
        let used = u32_at(32) as usize;
        if !(40..=dib.len()).contains(&header) || w <= 0 || h == 0 || matches!(compression, 4 | 5) || bits == 0 {
            return None;
        }
        let colors = if bits <= 8 { if used > 0 { used } else { 1usize << bits } } else { used };
        let masks = if compression == 3 && header == 40 { 12 } else { 0 };
        let offset = 14 + header + masks + colors * 4;
        let mut bmp = Vec::with_capacity(14 + dib.len());
        bmp.extend_from_slice(b"BM");
        bmp.extend_from_slice(&((14 + dib.len()) as u32).to_le_bytes());
        bmp.extend_from_slice(&[0; 4]);
        bmp.extend_from_slice(&(offset as u32).to_le_bytes());
        bmp.extend_from_slice(&dib);
        Some((bmp, w, h.abs()))
    }

    pub fn read_text() -> Option<String> {
        unsafe {
            if IsClipboardFormatAvailable(CF_UNICODETEXT as u32) == 0 || !open() {
                return None;
            }
            let text = (|| {
                if is_private() {
                    return None;
                }
                let h = GetClipboardData(CF_UNICODETEXT as u32);
                if h.is_null() {
                    return None;
                }
                let p = GlobalLock(h) as *const u16;
                if p.is_null() {
                    return None;
                }
                let max = GlobalSize(h) / 2;
                let mut len = 0;
                while len < max && *p.add(len) != 0 {
                    len += 1;
                }
                let s = String::from_utf16_lossy(std::slice::from_raw_parts(p, len));
                GlobalUnlock(h);
                Some(s)
            })();
            CloseClipboard();
            text
        }
    }

    pub fn set_text(text: &str) -> Result<(), String> {
        let w = wide(text);
        unsafe {
            let mem = GlobalAlloc(GMEM_MOVEABLE, w.len() * 2);
            if mem.is_null() {
                return Err("out of memory".into());
            }
            let p = GlobalLock(mem) as *mut u16;
            std::ptr::copy_nonoverlapping(w.as_ptr(), p, w.len());
            GlobalUnlock(mem);
            if !open() {
                return Err("the clipboard is busy".into());
            }
            EmptyClipboard();
            let ok = !SetClipboardData(CF_UNICODETEXT as u32, mem).is_null();
            CloseClipboard();
            if ok {
                Ok(())
            } else {
                Err("couldn't set the clipboard".into())
            }
        }
    }

    pub fn foreground_other_than_us() -> Option<isize> {
        unsafe {
            let w = GetForegroundWindow();
            if w.is_null() {
                return None;
            }
            let mut pid = 0u32;
            GetWindowThreadProcessId(w, &mut pid);
            (pid != 0 && pid != GetCurrentProcessId()).then_some(w as isize)
        }
    }

    /// Back to the app you were typing in, then Ctrl+V.
    pub fn paste_into(target: isize) {
        use windows_sys::Win32::UI::Input::KeyboardAndMouse::VK_CONTROL;
        const VK_V: u16 = 0x56;
        let hwnd = target as HWND;
        if target != 0 && unsafe { IsWindow(hwnd) } != 0 && foreground_other_than_us() != Some(target) {
            crate::win::activate(hwnd);
            std::thread::sleep(std::time::Duration::from_millis(120));
        }
        crate::win::press_keys(&[VK_CONTROL, VK_V]);
    }
}

#[cfg(not(windows))]
mod imp {
    pub fn sequence() -> u32 {
        0
    }
    pub fn read_text() -> Option<String> {
        None
    }
    pub fn read_dib() -> Option<(Vec<u8>, i32, i32)> {
        None
    }
    pub fn stamp() -> String {
        String::new()
    }
    pub fn set_text(_text: &str) -> Result<(), String> {
        Err("Windows only".into())
    }
    pub fn foreground_other_than_us() -> Option<isize> {
        None
    }
    pub fn paste_into(_target: isize) {}
}
