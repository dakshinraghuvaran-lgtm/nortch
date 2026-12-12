//! Your own music: the songs in a folder (Windows' Music folder unless you pick
//! another), played by Nortch itself.
//!
//! The folder is scanned for audio files; titles, artists, albums and covers come
//! from the files' tags (lofty). The list is cached in `music-library.json`, so a big
//! folder isn't read again at every start (only new or changed files are).
//! Songs are served as `/localaudio/<id>` (in pieces, so seeking is instant) and
//! covers as `/localart/<id>`; only files found in the chosen folder are ever served.
//! The player itself is an <audio> element in the island (LocalPlayer.jsx), which
//! reports what it plays with `local_media_update` (media.rs).

use std::borrow::Cow;
use std::collections::HashMap;
use std::path::{Path, PathBuf};
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::Mutex;

use serde::{Deserialize, Serialize};
use tauri::http::{Response, StatusCode};
use tauri::{AppHandle, Emitter, Manager};

use crate::config::ConfigState;
use crate::log;

/// Formats the island's web view can play.
const AUDIO_EXT: &[&str] = &["mp3", "m4a", "aac", "flac", "wav", "ogg", "oga", "opus", "webm", "mp4", "m4v"];
const MAX_TRACKS: usize = 20_000;
const MAX_DEPTH: usize = 8;

#[derive(Clone, Debug, Default, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Track {
    pub id: String,
    pub path: String,
    pub title: String,
    pub artist: String,
    pub album: String,
    pub track: u32,
    pub duration_ms: f64,
    /// Seconds since 1970 the file was last changed (also "recently added").
    pub modified: u64,
    pub size: u64,
}

#[derive(Clone, Debug, Default, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Library {
    pub folder: String,
    pub tracks: Vec<Track>,
}

#[derive(Default)]
pub struct MusicState {
    lib: Mutex<Library>,
    loaded: AtomicBool,
    scanning: AtomicBool,
    covers: Mutex<HashMap<String, Option<Vec<u8>>>>,
}

fn cache_path() -> PathBuf {
    log::dir().join("music-library.json")
}

/// The folder to play from: the chosen one, else Windows' Music folder.
pub fn folder_of(app: &AppHandle) -> PathBuf {
    let chosen = app.state::<ConfigState>().get().music.folder;
    if !chosen.trim().is_empty() {
        return PathBuf::from(crate::launcher::expand_env(chosen.trim()));
    }
    imp::music_folder().unwrap_or_else(|| PathBuf::from(crate::launcher::expand_env(r"%USERPROFILE%\Music")))
}

/// Short stable id for a file (FNV-1a of its path).
fn id_of(path: &Path) -> String {
    let mut h: u64 = 0xcbf2_9ce4_8422_2325;
    for b in path.to_string_lossy().to_lowercase().bytes() {
        h ^= b as u64;
        h = h.wrapping_mul(0x0100_0000_01b3);
    }
    format!("{h:016x}")
}

fn is_audio(p: &Path) -> bool {
    p.extension()
        .and_then(|e| e.to_str())
        .is_some_and(|e| AUDIO_EXT.contains(&e.to_ascii_lowercase().as_str()))
}

fn files_in(root: &Path) -> Vec<PathBuf> {
    let mut out = Vec::new();
    let mut stack = vec![(root.to_path_buf(), 0usize)];
    while let Some((dir, depth)) = stack.pop() {
        let Ok(entries) = std::fs::read_dir(&dir) else { continue };
        for e in entries.flatten() {
            let name = e.file_name().to_string_lossy().to_string();
            if name.starts_with('.') || name.starts_with('$') {
                continue;
            }
            let Ok(ft) = e.file_type() else { continue };
            let p = e.path();
            if ft.is_dir() {
                if depth < MAX_DEPTH {
                    stack.push((p, depth + 1));
                }
            } else if is_audio(&p) {
                out.push(p);
                if out.len() >= MAX_TRACKS {
                    return out;
                }
            }
        }
    }
    out
}

/// "03 - Artist - Song name" → ("Artist", "Song name"); "Song name" → ("", "Song name").
fn from_file_name(path: &Path) -> (String, String) {
    let stem = path.file_stem().map(|s| s.to_string_lossy().to_string()).unwrap_or_default();
    let mut s = stem.trim();
    // Leading track number: "03 ", "03. ", "03 - ".
    let digits = s.chars().take_while(|c| c.is_ascii_digit()).count();
    if digits > 0 && digits <= 3 {
        let rest = s[digits..].trim_start_matches([' ', '.', '-', '_']).trim_start();
        if !rest.is_empty() {
            s = rest;
        }
    }
    match s.split_once(" - ") {
        Some((a, t)) if !a.trim().is_empty() && !t.trim().is_empty() => (a.trim().to_string(), t.trim().to_string()),
        _ => (String::new(), s.replace('_', " ").to_string()),
    }
}

fn read_track(path: &Path, modified: u64, size: u64) -> Track {
    use lofty::config::ParseOptions;
    use lofty::prelude::*;
    use lofty::probe::Probe;

    let (name_artist, name_title) = from_file_name(path);
    let mut t = Track {
        id: id_of(path),
        path: path.to_string_lossy().to_string(),
        title: name_title,
        artist: name_artist,
        modified,
        size,
        ..Default::default()
    };
    let read = std::panic::catch_unwind(|| {
        Probe::open(path)
            .ok()?
            .options(ParseOptions::new().read_cover_art(false))
            .read()
            .ok()
    });
    if let Ok(Some(file)) = read {
        t.duration_ms = file.properties().duration().as_secs_f64() * 1000.0;
        if let Some(tag) = file.primary_tag().or_else(|| file.first_tag()) {
            if let Some(v) = tag.title().filter(|v| !v.trim().is_empty()) {
                t.title = v.trim().to_string();
            }
            if let Some(v) = tag.artist().filter(|v| !v.trim().is_empty()) {
                t.artist = v.trim().to_string();
            }
            if let Some(v) = tag.album().filter(|v| !v.trim().is_empty()) {
                t.album = v.trim().to_string();
            }
            t.track = tag.track().unwrap_or(0);
        }
    }
    t
}

fn scan(folder: &Path, old: &Library) -> Library {
    let known: HashMap<&str, &Track> = old.tracks.iter().map(|t| (t.path.as_str(), t)).collect();
    let mut tracks = Vec::new();
    let mut fresh = 0;
    for p in files_in(folder) {
        let meta = std::fs::metadata(&p).ok();
        let size = meta.as_ref().map_or(0, |m| m.len());
        let modified = meta
            .and_then(|m| m.modified().ok())
            .and_then(|t| t.duration_since(std::time::UNIX_EPOCH).ok())
            .map_or(0, |d| d.as_secs());
        let key = p.to_string_lossy().to_string();
        match known.get(key.as_str()) {
            Some(t) if t.size == size && t.modified == modified => tracks.push((*t).clone()),
            _ => {
                fresh += 1;
                tracks.push(read_track(&p, modified, size));
            }
        }
    }
    tracks.sort_by(|a, b| {
        a.title
            .to_lowercase()
            .cmp(&b.title.to_lowercase())
            .then_with(|| a.artist.to_lowercase().cmp(&b.artist.to_lowercase()))
    });
    log::line(format!("music: {} songs in {} ({fresh} read)", tracks.len(), folder.display()));
    Library { folder: folder.to_string_lossy().to_string(), tracks }
}

fn load_cache(state: &MusicState) {
    if state.loaded.swap(true, Ordering::SeqCst) {
        return;
    }
    if let Ok(text) = std::fs::read_to_string(cache_path()) {
        if let Ok(lib) = serde_json::from_str::<Library>(&text) {
            *state.lib.lock().unwrap_or_else(std::sync::PoisonError::into_inner) = lib;
        }
    }
}

/// The songs in your music folder. Scans when asked, when the folder changed, or
/// the first time (afterwards only changed files are read again).
#[tauri::command]
pub async fn music_library(app: AppHandle, rescan: Option<bool>) -> Result<Library, String> {
    let folder = folder_of(&app);
    let state = app.state::<MusicState>();
    load_cache(&state);
    let current = state.lib.lock().unwrap_or_else(std::sync::PoisonError::into_inner).clone();
    let same_folder = current.folder == folder.to_string_lossy();
    if same_folder && !rescan.unwrap_or(false) && !current.tracks.is_empty() {
        return Ok(current);
    }
    if state.scanning.swap(true, Ordering::SeqCst) {
        // Already scanning: answer with what's there.
        return Ok(current);
    }
    let handle = app.clone();
    let lib = tauri::async_runtime::spawn_blocking(move || {
        let old = if same_folder { current } else { Library::default() };
        scan(&folder, &old)
    })
    .await
    .map_err(|e| e.to_string());
    let state = handle.state::<MusicState>();
    state.scanning.store(false, Ordering::SeqCst);
    let lib = lib?;
    *state.lib.lock().unwrap_or_else(std::sync::PoisonError::into_inner) = lib.clone();
    state.covers.lock().unwrap_or_else(std::sync::PoisonError::into_inner).clear();
    if let Ok(text) = serde_json::to_string(&lib) {
        let _ = std::fs::write(cache_path(), text);
    }
    let _ = handle.emit("music://library", lib.tracks.len());
    Ok(lib)
}

/// Lets you choose the folder with your music (Windows' folder picker).
/// Returns the new folder, or None when cancelled.
#[tauri::command]
pub async fn music_pick_folder(app: AppHandle) -> Result<Option<String>, String> {
    let owner = ["widgets", "settings", "island"]
        .iter()
        .find_map(|l| app.get_webview_window(l).filter(|w| w.is_visible().unwrap_or(false)))
        .and_then(|w| w.hwnd().ok())
        .map(|h| h.0 as isize)
        .unwrap_or(0);
    let start = folder_of(&app);
    let picked = tauri::async_runtime::spawn_blocking(move || imp::pick_folder(owner, &start))
        .await
        .map_err(|e| e.to_string())??;
    let Some(dir) = picked else { return Ok(None) };
    let text = dir.to_string_lossy().to_string();
    app.state::<ConfigState>().update(|c| {
        c.music.folder = text.clone();
        c.music.source = "local".into();
    });
    let cfg = app.state::<ConfigState>().get();
    let _ = app.emit("nortch://config", cfg);
    log::line(format!("music: folder {text}"));
    Ok(Some(text))
}

/// Path of a song in the library (only those are ever played or read).
pub fn path_of<R: tauri::Runtime>(app: &AppHandle<R>, id: &str) -> Option<PathBuf> {
    let state = app.state::<MusicState>();
    load_cache(&state);
    let lib = state.lib.lock().unwrap_or_else(std::sync::PoisonError::into_inner);
    lib.tracks.iter().find(|t| t.id == id).map(|t| PathBuf::from(&t.path))
}

/// The cover of a song: the picture in its tags, else a cover image in its folder.
pub fn cover<R: tauri::Runtime>(app: &AppHandle<R>, id: &str) -> Option<Vec<u8>> {
    let state = app.state::<MusicState>();
    if let Some(hit) = state.covers.lock().unwrap_or_else(std::sync::PoisonError::into_inner).get(id) {
        return hit.clone();
    }
    let found = path_of(app, id).and_then(|p| cover_from_tags(&p).or_else(|| cover_from_folder(&p)));
    let mut cache = state.covers.lock().unwrap_or_else(std::sync::PoisonError::into_inner);
    if cache.len() > 96 {
        cache.clear();
    }
    cache.insert(id.to_string(), found.clone());
    found
}

fn cover_from_tags(path: &Path) -> Option<Vec<u8>> {
    use lofty::picture::PictureType;
    use lofty::prelude::*;
    let file = std::panic::catch_unwind(|| lofty::read_from_path(path).ok()).ok()??;
    let mut best: Option<Vec<u8>> = None;
    for tag in file.tags() {
        for pic in tag.pictures() {
            if pic.data().is_empty() {
                continue;
            }
            if pic.pic_type() == PictureType::CoverFront {
                return Some(pic.data().to_vec());
            }
            if best.is_none() {
                best = Some(pic.data().to_vec());
            }
        }
    }
    best
}

fn cover_from_folder(path: &Path) -> Option<Vec<u8>> {
    let dir = path.parent()?;
    let names = ["cover", "folder", "front", "album", "albumart", "albumartsmall"];
    let mut images: Vec<PathBuf> = std::fs::read_dir(dir)
        .ok()?
        .flatten()
        .map(|e| e.path())
        .filter(|p| {
            p.extension()
                .and_then(|e| e.to_str())
                .is_some_and(|e| matches!(e.to_ascii_lowercase().as_str(), "jpg" | "jpeg" | "png" | "webp"))
        })
        .collect();
    images.sort_by_key(|p| {
        let stem = p.file_stem().map(|s| s.to_string_lossy().to_lowercase()).unwrap_or_default();
        names.iter().position(|n| stem.starts_with(n)).unwrap_or(names.len())
    });
    let first = images.first()?;
    let stem = first.file_stem().map(|s| s.to_string_lossy().to_lowercase()).unwrap_or_default();
    // A named cover, or the only picture in the folder.
    if names.iter().any(|n| stem.starts_with(n)) || images.len() == 1 {
        std::fs::read(first).ok().filter(|b| b.len() < 16 << 20)
    } else {
        None
    }
}

/// Song files that can carry a picture track (music videos).
pub fn is_video(path: &Path) -> bool {
    matches!(
        path.extension().and_then(|e| e.to_str()).map(|e| e.to_ascii_lowercase()).as_deref(),
        Some("mp4" | "m4v" | "webm")
    )
}

fn video_type(path: &Path) -> &'static str {
    match path.extension().and_then(|e| e.to_str()).map(|e| e.to_ascii_lowercase()).as_deref() {
        Some("webm") => "video/webm",
        _ => "video/mp4",
    }
}

fn audio_type(path: &Path) -> &'static str {
    match path.extension().and_then(|e| e.to_str()).map(|e| e.to_ascii_lowercase()).as_deref() {
        Some("mp3") => "audio/mpeg",
        Some("m4a" | "mp4" | "m4v" | "aac") => "audio/mp4",
        Some("flac") => "audio/flac",
        Some("wav") => "audio/wav",
        Some("ogg" | "oga" | "opus") => "audio/ogg",
        Some("webm") => "audio/webm",
        _ => "application/octet-stream",
    }
}

pub fn image_type(bytes: &[u8]) -> &'static str {
    if bytes.starts_with(&[0x89, b'P', b'N', b'G']) {
        "image/png"
    } else if bytes.starts_with(b"RIFF") && bytes.get(8..12) == Some(b"WEBP") {
        "image/webp"
    } else if bytes.starts_with(b"GIF8") {
        "image/gif"
    } else {
        "image/jpeg"
    }
}

/// `/localaudio/<id>`, `/localvideo/<id>` (the picture of a video song) and `/localart/<id>`.
pub fn serve<R: tauri::Runtime>(app: &AppHandle<R>, path: &str, range: Option<&str>) -> Response<Cow<'static, [u8]>> {
    use crate::widget_media::{serve_path, status};
    if let Some(id) = path.strip_prefix("/localaudio/") {
        return match path_of(app, id) {
            Some(p) => serve_path(&p, audio_type(&p), range),
            None => status(StatusCode::NOT_FOUND),
        };
    }
    if let Some(id) = path.strip_prefix("/localvideo/") {
        return match path_of(app, id).filter(|p| is_video(p)) {
            Some(p) => serve_path(&p, video_type(&p), range),
            None => status(StatusCode::NOT_FOUND),
        };
    }
    if let Some(id) = path.strip_prefix("/localart/") {
        return match cover(app, id) {
            Some(bytes) => Response::builder()
                .status(StatusCode::OK)
                .header("Content-Type", image_type(&bytes))
                .header("Access-Control-Allow-Origin", "*")
                .header("Cache-Control", "max-age=86400")
                .body(Cow::Owned(bytes))
                .unwrap(),
            None => status(StatusCode::NOT_FOUND),
        };
    }
    status(StatusCode::NOT_FOUND)
}

/// Asks the player in the island to do something: "play" (with `id`), "toggle",
/// "next", "previous", "seek" (with `position_ms`), "stop".
#[tauri::command]
pub fn local_control(app: AppHandle, action: String, id: Option<String>, position_ms: Option<f64>) {
    let _ = app.emit_to(
        "island",
        "local://control",
        serde_json::json!({ "action": action, "id": id, "positionMs": position_ms }),
    );
}

#[cfg(windows)]
mod imp {
    use std::path::{Path, PathBuf};
    use windows::core::{w, HSTRING};
    use windows::Win32::Foundation::HWND;
    use windows::Win32::System::Com::{
        CoCreateInstance, CoInitializeEx, CoTaskMemFree, CoUninitialize, CLSCTX_INPROC_SERVER, COINIT_APARTMENTTHREADED,
        COINIT_DISABLE_OLE1DDE,
    };
    use windows::Win32::UI::Shell::{
        FileOpenDialog, FOLDERID_Music, IFileOpenDialog, IShellItem, SHCreateItemFromParsingName, SHGetKnownFolderPath,
        FOS_FORCEFILESYSTEM, FOS_PICKFOLDERS, KNOWN_FOLDER_FLAG, SIGDN_FILESYSPATH,
    };

    pub fn music_folder() -> Option<PathBuf> {
        unsafe {
            let p = SHGetKnownFolderPath(&FOLDERID_Music, KNOWN_FOLDER_FLAG(0), None).ok()?;
            let s = p.to_string().ok();
            CoTaskMemFree(Some(p.0 as *const _));
            s.map(PathBuf::from)
        }
    }

    pub fn pick_folder(owner: isize, start: &Path) -> Result<Option<PathBuf>, String> {
        unsafe {
            let init = CoInitializeEx(None, COINIT_APARTMENTTHREADED | COINIT_DISABLE_OLE1DDE);
            let r = show(owner, start);
            if init.is_ok() {
                CoUninitialize();
            }
            r
        }
    }

    unsafe fn show(owner: isize, start: &Path) -> Result<Option<PathBuf>, String> {
        let dlg: IFileOpenDialog = CoCreateInstance(&FileOpenDialog, None, CLSCTX_INPROC_SERVER).map_err(|e| e.to_string())?;
        let opts = dlg.GetOptions().map_err(|e| e.to_string())?;
        dlg.SetOptions(opts | FOS_PICKFOLDERS | FOS_FORCEFILESYSTEM).map_err(|e| e.to_string())?;
        let _ = dlg.SetTitle(w!("Choose the folder with your music"));
        let _ = dlg.SetOkButtonLabel(w!("Use this folder"));
        if start.is_dir() {
            if let Ok(item) = SHCreateItemFromParsingName::<_, _, IShellItem>(&HSTRING::from(start.as_os_str()), None) {
                let _ = dlg.SetFolder(&item);
            }
        }
        let parent = (owner != 0).then(|| HWND(owner as *mut _));
        if let Err(e) = dlg.Show(parent) {
            return if e.code().0 as u32 == 0x8007_04C7 { Ok(None) } else { Err(e.to_string()) };
        }
        let item = dlg.GetResult().map_err(|e| e.to_string())?;
        let name = item.GetDisplayName(SIGDN_FILESYSPATH).map_err(|e| e.to_string())?;
        let s = name.to_string().ok();
        CoTaskMemFree(Some(name.0 as *const _));
        Ok(s.map(PathBuf::from))
    }
}

#[cfg(not(windows))]
mod imp {
    use std::path::{Path, PathBuf};
    pub fn music_folder() -> Option<PathBuf> {
        None
    }
    pub fn pick_folder(_owner: isize, _start: &Path) -> Result<Option<PathBuf>, String> {
        Ok(None)
    }
}
