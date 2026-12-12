//! Photos and videos for the Photo widget's slideshow.
//!
//! Settings → Widgets → Photo → "Add photos or videos" opens Windows' own file
//! picker (several files at once). Each file is linked (no extra disk space, same
//! drive) or copied into `%APPDATA%\com.nortch.app\widget-media\<widget id>\`, so
//! the slideshow keeps working if the original is moved. The page lists the file
//! names in the widget's `opts.media`; they're served as `/wmedia/<id>/<file>`,
//! in pieces for videos (HTTP range requests), so a long video never sits in memory.

use std::borrow::Cow;
use std::path::PathBuf;

use tauri::http::{Response, StatusCode};
use tauri::{AppHandle, Manager};

use crate::config::Config;
use crate::log;

/// At most this many photos and videos per widget.
const MAX_ITEMS: usize = 80;
/// Largest piece of a video sent per request.
const CHUNK: u64 = 4 << 20;

const IMAGE_EXT: &[&str] = &["jpg", "jpeg", "png", "gif", "webp", "bmp", "avif"];
const VIDEO_EXT: &[&str] = &["mp4", "m4v", "webm", "mov", "mkv"];

fn safe_id(id: &str) -> String {
    id.chars().filter(|c| c.is_ascii_alphanumeric() || *c == '-' || *c == '_').collect()
}

fn safe_file(name: &str) -> bool {
    !name.is_empty()
        && !name.starts_with('.')
        && name.len() < 120
        && name.chars().all(|c| c.is_ascii_alphanumeric() || matches!(c, '-' | '_' | '.'))
}

fn root() -> PathBuf {
    log::dir().join("widget-media")
}

fn dir(id: &str) -> PathBuf {
    root().join(safe_id(id))
}

fn ext_of(p: &std::path::Path) -> Option<String> {
    let e = p.extension()?.to_str()?.to_ascii_lowercase();
    (IMAGE_EXT.contains(&e.as_str()) || VIDEO_EXT.contains(&e.as_str())).then_some(e)
}

/// Opens the picker (owned by the settings window) and brings in what was chosen.
/// Returns the new file names, in the order picked; empty when cancelled.
#[tauri::command]
pub async fn pick_widget_media(
    app: AppHandle,
    window: tauri::WebviewWindow,
    id: String,
    have: Option<usize>,
) -> Result<Vec<String>, String> {
    // From Settings the dialog belongs to it; from a widget on the desktop it stands alone
    // (owned by the desktop layer it would open behind your windows).
    let owner = if window.label() == "settings" {
        app.get_webview_window("settings").and_then(|w| w.hwnd().ok()).map(|h| h.0 as isize).unwrap_or(0)
    } else {
        0
    };
    let room = MAX_ITEMS.saturating_sub(have.unwrap_or(0));
    tauri::async_runtime::spawn_blocking(move || {
        let picked = imp::pick(owner)?;
        if picked.is_empty() {
            return Ok(Vec::new());
        }
        let dir = dir(&id);
        std::fs::create_dir_all(&dir).map_err(|e| e.to_string())?;
        let stamp = std::time::SystemTime::now()
            .duration_since(std::time::UNIX_EPOCH)
            .map(|d| d.as_millis())
            .unwrap_or(0);
        let mut out = Vec::new();
        for (i, src) in picked.iter().take(room).enumerate() {
            let Some(ext) = ext_of(src) else { continue };
            let name = format!("{stamp}-{i}.{ext}");
            let dest = dir.join(&name);
            // Same drive: a hard link (instant, no extra space). Else a copy.
            let r = std::fs::hard_link(src, &dest).or_else(|_| std::fs::copy(src, &dest).map(|_| ()));
            match r {
                Ok(()) => out.push(name),
                Err(e) => log::line(format!("widget media: couldn't add {}: {e}", src.display())),
            }
        }
        log::line(format!("widget media: added {} to {id}", out.len()));
        Ok(out)
    })
    .await
    .map_err(|e| e.to_string())?
}

/// Deletes one photo or video of a widget (the original file is never touched).
#[tauri::command(async)]
pub fn remove_widget_media(id: String, file: String) {
    if safe_file(&file) {
        let _ = std::fs::remove_file(dir(&id).join(file));
    }
}

pub const ISLAND_CLOCK: &str = "island-clock";

/// At start: drops folders of removed widgets and files no longer in a slideshow.
pub fn prune(cfg: &Config) {
    let Ok(entries) = std::fs::read_dir(root()) else { return };
    for entry in entries.flatten() {
        let name = entry.file_name().to_string_lossy().to_string();
        // The island clock's own video or photo (Settings → Dynamic Island).
        if name == ISLAND_CLOCK {
            let keep = cfg.island.clock_media.clone();
            if let Ok(files) = std::fs::read_dir(entry.path()) {
                for f in files.flatten() {
                    if f.file_name().to_string_lossy() != keep.as_str() {
                        let _ = std::fs::remove_file(f.path());
                    }
                }
            }
            continue;
        }
        let item = cfg.widgets.items.iter().find(|w| safe_id(&w.id) == name);
        let mut keep: Vec<String> = item
            .and_then(|w| w.opts.get("media"))
            .and_then(|m| m.as_array())
            .map(|a| a.iter().filter_map(|v| v.as_str().map(String::from)).collect())
            .unwrap_or_default();
        // The Music widget's videos chosen for songs.
        if let Some(videos) = item.and_then(|w| w.opts.get("videos")).and_then(|v| v.as_object()) {
            keep.extend(videos.values().filter_map(|v| v.as_str().map(String::from)));
        }
        if item.is_none() {
            let _ = std::fs::remove_dir_all(entry.path());
            continue;
        }
        if let Ok(files) = std::fs::read_dir(entry.path()) {
            for f in files.flatten() {
                let fname = f.file_name().to_string_lossy().to_string();
                if !keep.contains(&fname) {
                    let _ = std::fs::remove_file(f.path());
                }
            }
        }
    }
}

fn content_type(ext: &str) -> &'static str {
    match ext {
        "jpg" | "jpeg" => "image/jpeg",
        "png" => "image/png",
        "gif" => "image/gif",
        "webp" => "image/webp",
        "bmp" => "image/bmp",
        "avif" => "image/avif",
        "webm" | "mkv" => "video/webm",
        // QuickTime files are usually H.264 inside, which plays as MP4.
        _ => "video/mp4",
    }
}

pub fn status(code: StatusCode) -> Response<Cow<'static, [u8]>> {
    Response::builder()
        .status(code)
        .header("Access-Control-Allow-Origin", "*")
        .body(Cow::Borrowed(&[][..]))
        .unwrap()
}

/// `/wmedia/<id>/<file>`, honouring `Range: bytes=a-b`.
pub fn serve(rest: &str, range: Option<&str>) -> Response<Cow<'static, [u8]>> {
    let decoded = crate::apps::percent_decode(rest);
    let Some((id, file)) = decoded.split_once('/') else { return status(StatusCode::NOT_FOUND) };
    if !safe_file(file) {
        return status(StatusCode::NOT_FOUND);
    }
    let path = dir(id).join(file);
    let Some(ext) = ext_of(&path) else { return status(StatusCode::NOT_FOUND) };
    serve_path(&path, content_type(&ext), range)
}

/// Sends a file, in pieces when the page asks for a range (videos, songs).
pub fn serve_path(path: &std::path::Path, mime: &'static str, range: Option<&str>) -> Response<Cow<'static, [u8]>> {
    use std::io::{Read, Seek, SeekFrom};
    let Ok(mut f) = std::fs::File::open(path) else { return status(StatusCode::NOT_FOUND) };
    let len = f.metadata().map(|m| m.len()).unwrap_or(0);

    let wanted = range.and_then(|r| r.trim().strip_prefix("bytes=")).and_then(|r| {
        let (a, b) = r.split(',').next()?.split_once('-')?;
        let (a, b) = (a.trim(), b.trim());
        if a.is_empty() {
            // Last n bytes.
            let n: u64 = b.parse().ok()?;
            Some((len.saturating_sub(n), len.saturating_sub(1)))
        } else {
            let a: u64 = a.parse().ok()?;
            let b = if b.is_empty() { len.saturating_sub(1) } else { b.parse::<u64>().ok()?.min(len.saturating_sub(1)) };
            Some((a, b))
        }
    });

    match wanted {
        Some((a, _)) if a >= len => Response::builder()
            .status(StatusCode::RANGE_NOT_SATISFIABLE)
            .header("Content-Range", format!("bytes */{len}"))
            .header("Access-Control-Allow-Origin", "*")
            .body(Cow::Borrowed(&[][..]))
            .unwrap(),
        Some((a, b)) => {
            let b = b.min(a + CHUNK - 1).max(a);
            let mut buf = vec![0u8; (b - a + 1) as usize];
            if f.seek(SeekFrom::Start(a)).is_err() || f.read_exact(&mut buf).is_err() {
                return status(StatusCode::INTERNAL_SERVER_ERROR);
            }
            Response::builder()
                .status(StatusCode::PARTIAL_CONTENT)
                .header("Content-Type", mime)
                .header("Content-Range", format!("bytes {a}-{b}/{len}"))
                .header("Content-Length", buf.len().to_string())
                .header("Accept-Ranges", "bytes")
                .header("Access-Control-Allow-Origin", "*")
                .header("Cache-Control", "max-age=604800")
                .body(Cow::Owned(buf))
                .unwrap()
        }
        None => {
            let mut buf = Vec::with_capacity(len as usize);
            if f.read_to_end(&mut buf).is_err() {
                return status(StatusCode::INTERNAL_SERVER_ERROR);
            }
            Response::builder()
                .status(StatusCode::OK)
                .header("Content-Type", mime)
                .header("Accept-Ranges", "bytes")
                .header("Access-Control-Allow-Origin", "*")
                .header("Cache-Control", "max-age=604800")
                .body(Cow::Owned(buf))
                .unwrap()
        }
    }
}

#[cfg(windows)]
mod imp {
    use std::path::PathBuf;
    use windows::core::w;
    use windows::Win32::Foundation::HWND;
    use windows::Win32::System::Com::{
        CoCreateInstance, CoInitializeEx, CoTaskMemFree, CoUninitialize, CLSCTX_INPROC_SERVER, COINIT_APARTMENTTHREADED,
        COINIT_DISABLE_OLE1DDE,
    };
    use windows::Win32::UI::Shell::Common::COMDLG_FILTERSPEC;
    use windows::Win32::UI::Shell::{
        FileOpenDialog, IFileOpenDialog, FOS_ALLOWMULTISELECT, FOS_FILEMUSTEXIST, FOS_FORCEFILESYSTEM, SIGDN_FILESYSPATH,
    };

    pub fn pick(owner: isize) -> Result<Vec<PathBuf>, String> {
        unsafe {
            let init = CoInitializeEx(None, COINIT_APARTMENTTHREADED | COINIT_DISABLE_OLE1DDE);
            let r = show(owner);
            if init.is_ok() {
                CoUninitialize();
            }
            r
        }
    }

    unsafe fn show(owner: isize) -> Result<Vec<PathBuf>, String> {
        let dlg: IFileOpenDialog = CoCreateInstance(&FileOpenDialog, None, CLSCTX_INPROC_SERVER).map_err(|e| e.to_string())?;
        let opts = dlg.GetOptions().map_err(|e| e.to_string())?;
        dlg.SetOptions(opts | FOS_ALLOWMULTISELECT | FOS_FILEMUSTEXIST | FOS_FORCEFILESYSTEM).map_err(|e| e.to_string())?;
        let specs = [
            COMDLG_FILTERSPEC {
                pszName: w!("Photos and videos"),
                pszSpec: w!("*.jpg;*.jpeg;*.png;*.gif;*.webp;*.bmp;*.avif;*.mp4;*.m4v;*.webm;*.mov;*.mkv"),
            },
            COMDLG_FILTERSPEC { pszName: w!("Photos"), pszSpec: w!("*.jpg;*.jpeg;*.png;*.gif;*.webp;*.bmp;*.avif") },
            COMDLG_FILTERSPEC { pszName: w!("Videos"), pszSpec: w!("*.mp4;*.m4v;*.webm;*.mov;*.mkv") },
        ];
        let _ = dlg.SetFileTypes(&specs);
        let _ = dlg.SetTitle(w!("Add photos or videos"));
        let _ = dlg.SetOkButtonLabel(w!("Add"));
        let parent = (owner != 0).then(|| HWND(owner as *mut _));
        if let Err(e) = dlg.Show(parent) {
            // 0x800704C7: the user pressed Cancel.
            return if e.code().0 as u32 == 0x8007_04C7 { Ok(Vec::new()) } else { Err(e.to_string()) };
        }
        let items = dlg.GetResults().map_err(|e| e.to_string())?;
        let n = items.GetCount().map_err(|e| e.to_string())?;
        let mut out = Vec::new();
        for i in 0..n {
            let Ok(item) = items.GetItemAt(i) else { continue };
            let Ok(name) = item.GetDisplayName(SIGDN_FILESYSPATH) else { continue };
            if let Ok(s) = name.to_string() {
                out.push(PathBuf::from(s));
            }
            CoTaskMemFree(Some(name.0 as *const _));
        }
        Ok(out)
    }
}

#[cfg(not(windows))]
mod imp {
    pub fn pick(_owner: isize) -> Result<Vec<std::path::PathBuf>, String> {
        Ok(Vec::new())
    }
}
