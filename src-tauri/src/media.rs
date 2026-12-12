//! Now Playing for the island, from Windows' System Media Transport Controls
//! (the same source as the volume flyout): Spotify, browsers (YouTube,
//! YouTube Music, SoundCloud…), Apple Music, Windows Media Player and others.
//!
//! A thread polls the current session once a second and sends `media://update`
//! to every window (island and widgets) when anything changes. Album art is kept in memory and served
//! at `nortch://localhost/media/art?v=<n>` (see assets.rs).

use std::sync::Mutex;

use serde::Serialize;

#[derive(Clone, Debug, Default, PartialEq, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct NowPlaying {
    pub title: String,
    pub artist: String,
    pub album: String,
    /// App that owns the session, e.g. "Spotify" or "Chrome" (for display).
    pub source: String,
    /// Its AppUserModelID as Windows reports it, e.g. "Spotify.exe", "Chrome",
    /// "308046B0AF4A39CB" (Firefox) or a Store app's id.
    pub source_id: String,
    pub playing: bool,
    pub position_ms: f64,
    pub duration_ms: f64,
    /// Unix ms when `position_ms` was measured (the page extrapolates from it).
    pub updated_at_ms: f64,
    /// 0 = no artwork; otherwise changes whenever the artwork does.
    pub art_version: u64,
    pub can_seek: bool,
}

#[derive(Default)]
pub struct MediaState {
    pub current: Mutex<Option<NowPlaying>>,
    pub art: Mutex<Option<(u64, Vec<u8>)>>,
}

#[tauri::command]
pub fn media_now(state: tauri::State<'_, MediaState>) -> Option<NowPlaying> {
    state.current.lock().unwrap().clone()
}

/// `action`: "toggle" | "next" | "previous" | "seek" (with `position_ms`).
#[tauri::command]
pub async fn media_control(action: String, position_ms: Option<f64>) -> Result<(), String> {
    imp::control(action, position_ms).await
}

pub fn spawn(app: tauri::AppHandle) {
    imp::spawn(app);
}

/// Brings up the app that's playing (clicking the song in the island).
#[tauri::command]
pub fn media_open_source(state: tauri::State<'_, MediaState>) -> Result<(), String> {
    let id = state.current.lock().unwrap().as_ref().map(|n| n.source_id.clone()).ok_or("nothing is playing")?;
    open_source(&id)
}

fn open_source(id: &str) -> Result<(), String> {
    let lower = id.to_ascii_lowercase();
    // Desktop apps report their exe; browsers report a short id.
    let mut names: Vec<String> = Vec::new();
    if lower.ends_with(".exe") {
        names.push(lower.rsplit(['\\', '/']).next().unwrap_or(&lower).to_string());
    }
    let known = [
        ("chrome", "chrome.exe"),
        ("msedge", "msedge.exe"),
        ("308046b0af4a39cb", "firefox.exe"),
        ("firefox", "firefox.exe"),
        ("brave", "brave.exe"),
        ("opera", "opera.exe"),
        ("vivaldi", "vivaldi.exe"),
        ("spotify", "spotify.exe"),
        ("vlc", "vlc.exe"),
    ];
    for (key, exe) in known {
        if lower.contains(key) {
            names.push(exe.into());
        }
    }
    if crate::launcher::activate_window_of(&names) {
        return Ok(());
    }
    // Store apps (Media Player, Apple Music, Spotify from the Store…): their id opens
    // (or brings up) the app through the shell.
    if lower.contains('!') || !lower.ends_with(".exe") {
        crate::launcher::open(&format!(r"shell:AppsFolder\{id}"), None)
    } else {
        Err(format!("couldn't find the window of {id}"))
    }
}

#[cfg(windows)]
mod imp {
    use super::{MediaState, NowPlaying};
    use std::thread;
    use std::time::Duration;
    use tauri::{AppHandle, Emitter, Manager};
    use windows::core::Result;
    use windows::Media::Control::{
        GlobalSystemMediaTransportControlsSession as Session,
        GlobalSystemMediaTransportControlsSessionManager as Manager_,
        GlobalSystemMediaTransportControlsSessionPlaybackStatus as Status,
    };
    use windows::Storage::Streams::DataReader;
    use windows::Win32::System::Com::{CoInitializeEx, COINIT_MULTITHREADED};

    /// 100 ns ticks between 1601-01-01 and 1970-01-01.
    const EPOCH_DIFF: i64 = 116_444_736_000_000_000;

    fn manager() -> Result<Manager_> {
        Manager_::RequestAsync()?.join()
    }

    fn read_art(session: &Session) -> Option<Vec<u8>> {
        let props = session.TryGetMediaPropertiesAsync().ok()?.join().ok()?;
        let thumb = props.Thumbnail().ok()?;
        let stream = thumb.OpenReadAsync().ok()?.join().ok()?;
        let size = stream.Size().ok()? as u32;
        if size == 0 || size > 16 * 1024 * 1024 {
            return None;
        }
        let reader = DataReader::CreateDataReader(&stream.GetInputStreamAt(0).ok()?).ok()?;
        reader.LoadAsync(size).ok()?.join().ok()?;
        let mut buf = vec![0u8; size as usize];
        reader.ReadBytes(&mut buf).ok()?;
        Some(buf)
    }

    fn snapshot(session: &Session) -> Result<NowPlaying> {
        let props = session.TryGetMediaPropertiesAsync()?.join()?;
        let info = session.GetPlaybackInfo()?;
        let tl = session.GetTimelineProperties()?;
        let start = tl.StartTime()?.Duration;
        let end = tl.EndTime()?.Duration;
        let pos = tl.Position()?.Duration;
        let updated = tl.LastUpdatedTime()?.UniversalTime;
        let controls = info.Controls()?;
        let source = session.SourceAppUserModelId()?.to_string();
        Ok(NowPlaying {
            title: props.Title()?.to_string(),
            artist: props.Artist()?.to_string(),
            album: props.AlbumTitle()?.to_string(),
            source: pretty_source(&source),
            source_id: source.clone(),
            playing: info.PlaybackStatus()? == Status::Playing,
            position_ms: ((pos - start).max(0)) as f64 / 10_000.0,
            duration_ms: ((end - start).max(0)) as f64 / 10_000.0,
            updated_at_ms: if updated > 0 { (updated - EPOCH_DIFF) as f64 / 10_000.0 } else { 0.0 },
            art_version: 0,
            can_seek: controls.IsPlaybackPositionEnabled().unwrap_or(false),
        })
    }

    /// "Spotify.exe" → "Spotify", "308046B0AF4A39CB" (Firefox) stays as is, AUMIDs keep the readable part.
    fn pretty_source(id: &str) -> String {
        let s = id.rsplit(['\\', '!']).next().unwrap_or(id);
        let s = s.strip_suffix(".exe").or_else(|| s.strip_suffix(".EXE")).unwrap_or(s);
        let s = s.split('.').next_back().unwrap_or(s);
        let mut c = s.chars();
        match c.next() {
            Some(f) => f.to_uppercase().collect::<String>() + c.as_str(),
            None => String::new(),
        }
    }

    pub fn spawn(app: AppHandle) {
        thread::spawn(move || {
            unsafe {
                let _ = CoInitializeEx(None, COINIT_MULTITHREADED);
            }
            let mut mgr = None;
            let mut last: Option<NowPlaying> = None;
            let mut art_key = String::new();
            let mut art_version = 0u64;
            let mut song_key = String::new();

            loop {
                if mgr.is_none() {
                    mgr = manager().ok();
                }
                let now = mgr
                    .as_ref()
                    .and_then(|m| m.GetCurrentSession().ok())
                    .and_then(|s| snapshot(&s).ok().map(|np| (s, np)));

                let next = match now {
                    Some((session, mut np)) if !np.title.is_empty() => {
                        let key = format!("{}\u{1}{}\u{1}{}", np.title, np.artist, np.album);
                        if key != art_key {
                            art_key = key;
                            let state = app.state::<MediaState>();
                            match read_art(&session) {
                                Some(bytes) => {
                                    art_version += 1;
                                    *state.art.lock().unwrap() = Some((art_version, bytes));
                                }
                                None => *state.art.lock().unwrap() = None,
                            }
                        }
                        np.art_version = app.state::<MediaState>().art.lock().unwrap().as_ref().map_or(0, |a| a.0);
                        Some(np)
                    }
                    _ => {
                        art_key.clear();
                        None
                    }
                };

                // A new song (or none): look up its lyrics.
                let key = next.as_ref().map(|n| format!("{}\u{1}{}", n.title, n.artist)).unwrap_or_default();
                if key != song_key {
                    song_key = key;
                    match &next {
                        Some(n) => crate::lyrics::track_changed(&app, &n.title, &n.artist, &n.album, n.duration_ms),
                        None => crate::lyrics::track_changed(&app, "", "", "", 0.0),
                    }
                }

                if next != last {
                    *app.state::<MediaState>().current.lock().unwrap() = next.clone();
                    // To every window: the island and the Now Playing widget both follow it.
                    let _ = app.emit("media://update", next.clone());
                    last = next;
                }
                thread::sleep(Duration::from_millis(if last.is_some() { 700 } else { 1500 }));
            }
        });
    }

    pub async fn control(action: String, position_ms: Option<f64>) -> std::result::Result<(), String> {
        // WinRT calls on a thread of our own with COM initialised.
        tauri::async_runtime::spawn_blocking(move || -> Result<()> {
            unsafe {
                let _ = CoInitializeEx(None, COINIT_MULTITHREADED);
            }
            let session = manager()?.GetCurrentSession()?;
            match action.as_str() {
                "toggle" => {
                    session.TryTogglePlayPauseAsync()?.join()?;
                }
                "next" => {
                    session.TrySkipNextAsync()?.join()?;
                }
                "previous" => {
                    session.TrySkipPreviousAsync()?.join()?;
                }
                "seek" => {
                    let start = session.GetTimelineProperties()?.StartTime()?.Duration;
                    let ticks = (position_ms.unwrap_or(0.0) * 10_000.0) as i64 + start;
                    session.TryChangePlaybackPositionAsync(ticks)?.join()?;
                }
                _ => {}
            }
            Ok(())
        })
        .await
        .map_err(|e| e.to_string())?
        .map_err(|e| e.to_string())
    }
}

#[cfg(not(windows))]
mod imp {
    pub fn spawn(_app: tauri::AppHandle) {}
    pub async fn control(_action: String, _position_ms: Option<f64>) -> Result<(), String> {
        Err("media controls are Windows-only".into())
    }
}
