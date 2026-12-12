//! Downloads as a Live Activity: while a browser downloads into your Downloads
//! folder (Chrome/Edge write `.crdownload`, Firefox `.part`), the island shows the
//! file growing and its speed; when it's done it offers Open / Show in folder.
//!
//! Only the folder's own files are looked at (not subfolders), once a second.

use std::collections::HashMap;
use std::path::{Path, PathBuf};
use std::time::{Duration, Instant, SystemTime};

use serde::Serialize;
use tauri::{AppHandle, Emitter, Manager};

#[derive(Clone, Serialize, PartialEq)]
#[serde(rename_all = "camelCase")]
struct Active {
    name: String,
    bytes: u64,
    /// Bytes per second over the last few seconds.
    speed: u64,
}

#[derive(Clone, Serialize)]
#[serde(rename_all = "camelCase")]
struct Update {
    active: Vec<Active>,
    /// A download that just finished.
    done: Option<Done>,
}

#[derive(Clone, Serialize)]
#[serde(rename_all = "camelCase")]
struct Done {
    name: String,
    path: String,
    bytes: u64,
}

const TEMP_EXT: &[&str] = &["crdownload", "part", "partial", "download", "opdownload"];

fn is_temp(p: &Path) -> bool {
    p.extension().and_then(|e| e.to_str()).is_some_and(|e| TEMP_EXT.contains(&e.to_ascii_lowercase().as_str()))
}

/// "Unconfirmed 123.crdownload" → None; "song.mp3.crdownload" → "song.mp3".
fn shown_name(p: &Path) -> String {
    let stem = p.file_stem().map(|s| s.to_string_lossy().to_string()).unwrap_or_default();
    if stem.to_ascii_lowercase().starts_with("unconfirmed ") {
        "A download".into()
    } else {
        stem
    }
}

pub fn downloads_folder() -> Option<PathBuf> {
    #[cfg(windows)]
    unsafe {
        use windows::Win32::System::Com::CoTaskMemFree;
        use windows::Win32::UI::Shell::{FOLDERID_Downloads, SHGetKnownFolderPath, KNOWN_FOLDER_FLAG};
        let p = SHGetKnownFolderPath(&FOLDERID_Downloads, KNOWN_FOLDER_FLAG(0), None).ok()?;
        let s = p.to_string().ok();
        CoTaskMemFree(Some(p.0 as *const _));
        s.map(PathBuf::from)
    }
    #[cfg(not(windows))]
    None
}

pub fn spawn(app: AppHandle) {
    crate::log::supervised("downloads", move || run(&app));
}

fn run(app: &AppHandle) {
    let Some(dir) = downloads_folder() else { return };
    // temp file → (size last seen, when, smoothed speed in bytes/s)
    let mut temps: HashMap<PathBuf, (u64, Instant, f64)> = HashMap::new();
    let mut last_sent: Vec<Active> = Vec::new();
    loop {
        std::thread::sleep(Duration::from_millis(1000));
        if !app.state::<crate::config::ConfigState>().get().island.downloads {
            temps.clear();
            std::thread::sleep(Duration::from_secs(3));
            continue;
        }
        let Ok(entries) = std::fs::read_dir(&dir) else { continue };
        let now = Instant::now();
        let mut seen = Vec::new();
        let mut newest: Option<(PathBuf, SystemTime, u64)> = None;
        for e in entries.flatten() {
            let path = e.path();
            let Ok(meta) = e.metadata() else { continue };
            if !meta.is_file() {
                continue;
            }
            if is_temp(&path) {
                let size = meta.len();
                let entry = temps.entry(path.clone()).or_insert((size, now, 0.0));
                let dt = now.duration_since(entry.1).as_secs_f64();
                if dt > 0.2 {
                    let instant = size.saturating_sub(entry.0) as f64 / dt;
                    entry.2 = if entry.2 == 0.0 { instant } else { entry.2 * 0.6 + instant * 0.4 };
                    entry.0 = size;
                    entry.1 = now;
                }
                seen.push(path);
            } else if let Ok(modified) = meta.modified() {
                if newest.as_ref().is_none_or(|(_, t, _)| modified > *t) {
                    newest = Some((path, modified, meta.len()));
                }
            }
        }
        // Finished: a temp file went away; the file just written is the download.
        let gone: Vec<PathBuf> = temps.keys().filter(|p| !seen.contains(p)).cloned().collect();
        let mut done = None;
        if !gone.is_empty() {
            for p in &gone {
                temps.remove(p);
            }
            if let Some((path, modified, bytes)) = newest {
                let fresh = SystemTime::now().duration_since(modified).map_or(true, |d| d < Duration::from_secs(10));
                if fresh {
                    done = Some(Done { name: path.file_name().map(|n| n.to_string_lossy().to_string()).unwrap_or_default(), path: path.display().to_string(), bytes });
                }
            }
        }
        let active: Vec<Active> = temps
            .iter()
            .map(|(p, &(size, _, speed))| Active { name: shown_name(p), bytes: size, speed: speed as u64 })
            .collect();
        if active != last_sent || done.is_some() {
            let _ = app.emit_to("island", "download://update", Update { active: active.clone(), done });
            last_sent = active;
        }
    }
}
