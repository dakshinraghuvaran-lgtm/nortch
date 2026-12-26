//! Now Playing for the island, from Windows' System Media Transport Controls
//! (the same source as the volume flyout): Spotify, browsers (YouTube,
//! YouTube Music, SoundCloud…), Apple Music, Windows Media Player and others.
//!
//! A thread polls the sessions about once a second and sends `media://update`
//! to every window (island and widgets) when anything changes. Album art is kept in memory and served
//! at `nortch://localhost/media/art?v=<n>` (see assets.rs).
//!
//! Settings → Music source picks which app to follow: "auto" (whatever's playing),
//! Spotify, Apple Music, a browser (YouTube…), or "local": your own music files,
//! played by Nortch (music.rs, LocalPlayer.jsx), which reports through
//! `local_media_update` and is controlled through `local://control`.

use std::sync::Mutex;

use serde::{Deserialize, Serialize};
use tauri::{AppHandle, Emitter, Manager};

use crate::config::ConfigState;

/// `source_id` of songs played by Nortch itself.
pub const LOCAL_ID: &str = "nortch.local";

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
    /// Your music files: the song's id in the library (`/localvideo/<id>` for its video).
    #[serde(skip_serializing_if = "Option::is_none")]
    pub track_id: Option<String>,
    /// The file can hold a video (an .mp4, .m4v or .webm song).
    #[serde(skip_serializing_if = "std::ops::Not::not")]
    pub video: bool,
}

#[derive(Default)]
pub struct MediaState {
    pub current: Mutex<Option<NowPlaying>>,
    pub art: Mutex<Option<(u64, Vec<u8>)>>,
    /// What Nortch's own player is playing (and the song's id in the library).
    local: Mutex<Option<(NowPlaying, String)>>,
    published: Mutex<Published>,
}

#[derive(Default)]
struct Published {
    last: Option<NowPlaying>,
    song_key: String,
    art_key: String,
    art_version: u64,
}

/// Sends what's playing to every window (when it changed), with its album art and lyrics.
fn publish(app: &AppHandle, next: Option<NowPlaying>, read_art: &dyn Fn() -> Option<Vec<u8>>) {
    let state = app.state::<MediaState>();
    let mut p = state.published.lock().unwrap_or_else(std::sync::PoisonError::into_inner);
    let next = match next {
        Some(mut np) if !np.title.is_empty() => {
            let key = format!("{}\u{1}{}\u{1}{}\u{1}{}", np.source_id, np.title, np.artist, np.album);
            if key != p.art_key {
                p.art_key = key;
                match read_art() {
                    Some(bytes) => {
                        p.art_version += 1;
                        *state.art.lock().unwrap_or_else(std::sync::PoisonError::into_inner) = Some((p.art_version, bytes));
                    }
                    None => *state.art.lock().unwrap_or_else(std::sync::PoisonError::into_inner) = None,
                }
            }
            np.art_version = state.art.lock().unwrap_or_else(std::sync::PoisonError::into_inner).as_ref().map_or(0, |a| a.0);
            Some(np)
        }
        _ => {
            p.art_key.clear();
            None
        }
    };
    // A new song (or none): look up its lyrics.
    let key = next.as_ref().map(|n| format!("{}\u{1}{}", n.title, n.artist)).unwrap_or_default();
    if key != p.song_key {
        p.song_key = key;
        match &next {
            Some(n) => crate::lyrics::track_changed(app, &n.title, &n.artist, &n.album, n.duration_ms),
            None => crate::lyrics::track_changed(app, "", "", "", 0.0),
        }
    } else if let Some(n) = &next {
        crate::lyrics::length_changed(app, &p.song_key, n.duration_ms);
    }
    if next != p.last {
        *state.current.lock().unwrap_or_else(std::sync::PoisonError::into_inner) = next.clone();
        // To every window: the island and the Now Playing widget both follow it.
        let _ = app.emit("media://update", next.clone());
        p.last = next;
    }
}

/// The music source chosen in Settings (or the Music widget's menu).
fn source_of(app: &AppHandle) -> String {
    let s = app.state::<ConfigState>().get().music.source;
    if s.is_empty() { "auto".into() } else { s }
}

/// Whether Nortch's own player is the one to show now.
fn local_first(source: &str, local: Option<&NowPlaying>) -> bool {
    match source {
        "local" => true,
        "auto" => local.is_some_and(|l| l.playing),
        _ => false,
    }
}

/// What Nortch's own player reports: the song (from the library), playing or not, where.
#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct LocalNow {
    pub id: String,
    pub title: String,
    pub artist: String,
    pub album: String,
    pub playing: bool,
    pub position_ms: f64,
    pub duration_ms: f64,
}

#[tauri::command]
pub fn local_media_update(app: AppHandle, now: Option<LocalNow>) {
    let now_ms = std::time::SystemTime::now()
        .duration_since(std::time::UNIX_EPOCH)
        .map_or(0.0, |d| d.as_millis() as f64);
    let local = now.map(|n| {
        (
            NowPlaying {
                title: n.title,
                artist: n.artist,
                album: n.album,
                source: "My music".into(),
                source_id: LOCAL_ID.into(),
                playing: n.playing,
                position_ms: n.position_ms.max(0.0),
                duration_ms: n.duration_ms.max(0.0),
                updated_at_ms: now_ms,
                art_version: 0,
                can_seek: true,
                video: crate::music::path_of(&app, &n.id).is_some_and(|p| crate::music::is_video(&p)),
                track_id: Some(n.id.clone()),
            },
            n.id,
        )
    });
    let state = app.state::<MediaState>();
    *state.local.lock().unwrap_or_else(std::sync::PoisonError::into_inner) = local.clone();
    // Shown right away when it's the source (the poll loop catches up otherwise).
    let source = source_of(&app);
    if local_first(&source, local.as_ref().map(|l| &l.0)) {
        publish_local(&app, local);
    }
}

fn publish_local(app: &AppHandle, local: Option<(NowPlaying, String)>) {
    match local {
        Some((np, id)) => {
            let handle = app.clone();
            publish(app, Some(np), &move || crate::music::cover(&handle, &id));
        }
        None => publish(app, None, &|| None),
    }
}

#[tauri::command]
pub fn media_now(state: tauri::State<'_, MediaState>) -> Option<NowPlaying> {
    state.current.lock().unwrap_or_else(std::sync::PoisonError::into_inner).clone()
}

/// `action`: "toggle" | "next" | "previous" | "seek" (with `position_ms`).
/// Goes to the app whose song is shown (Nortch's own player for your music files).
#[tauri::command]
pub async fn media_control(app: AppHandle, action: String, position_ms: Option<f64>) -> Result<(), String> {
    let state = app.state::<MediaState>();
    let (shown, shown_playing) = state
        .current
        .lock()
        .unwrap_or_else(std::sync::PoisonError::into_inner)
        .as_ref()
        .map_or((None, false), |n| (Some(n.source_id.clone()), n.playing));
    let local_playing = state.local.lock().unwrap_or_else(std::sync::PoisonError::into_inner).as_ref().is_some_and(|(n, _)| n.playing);
    let is_local = shown.as_deref() == Some(LOCAL_ID) || (shown.is_none() && source_of(&app) == "local");
    // Older pages send "toggle": decide from what's shown.
    let action = match action.as_str() {
        "toggle" if shown_playing || local_playing => "pause".to_string(),
        "toggle" => "play".to_string(),
        _ => action,
    };
    let result = if action == "pause" {
        // Pause means quiet: every app that's playing pauses (Spotify, a browser, Apple
        // Music…), and Nortch's own player too — from the widget, the island, anywhere.
        if local_playing || is_local {
            crate::music::local_control(app.clone(), "pause".into(), None, None);
        }
        imp::pause_all().await
    } else if is_local {
        crate::music::local_control(app.clone(), action, None, position_ms);
        Ok(())
    } else {
        imp::control(shown, source_of(&app), action, position_ms).await
    };
    refresh_soon();
    result
}

/// Pauses everything that's playing (the sleep timer).
pub async fn pause_everything(app: AppHandle) {
    crate::music::local_control(app.clone(), "pause".into(), None, None);
    let _ = imp::pause_all().await;
    refresh_soon();
}

/* ---------------- sleep timer ---------------- */

/// When the sleep timer stops the music (unix ms; 0 = off).
static SLEEP_AT: std::sync::atomic::AtomicU64 = std::sync::atomic::AtomicU64::new(0);

fn unix_ms() -> u64 {
    std::time::SystemTime::now().duration_since(std::time::UNIX_EPOCH).map_or(0, |d| d.as_millis() as u64)
}

/// Sleep timer: stop the music in `minutes` (or when this song ends); `None` cancels.
/// Works whatever is playing. Returns when it'll stop (unix ms, 0 = off).
#[tauri::command]
pub fn sleep_timer(app: AppHandle, minutes: Option<f64>, end_of_song: Option<bool>) -> u64 {
    use std::sync::atomic::Ordering;
    let at = if end_of_song == Some(true) {
        let now = app.state::<MediaState>().current.lock().unwrap_or_else(std::sync::PoisonError::into_inner).clone();
        match now {
            Some(n) if n.duration_ms > 0.0 => {
                let pos = n.position_ms + if n.playing && n.updated_at_ms > 0.0 { unix_ms() as f64 - n.updated_at_ms } else { 0.0 };
                unix_ms() + (n.duration_ms - pos).max(1000.0) as u64
            }
            _ => 0,
        }
    } else {
        minutes.filter(|m| *m > 0.0).map_or(0, |m| unix_ms() + (m * 60_000.0) as u64)
    };
    SLEEP_AT.store(at, Ordering::Relaxed);
    let _ = app.emit("sleep://state", at);
    if at != 0 {
        start_sleep_watch(app);
    }
    at
}

#[tauri::command]
pub fn sleep_state() -> u64 {
    SLEEP_AT.load(std::sync::atomic::Ordering::Relaxed)
}

fn start_sleep_watch(app: AppHandle) {
    use std::sync::atomic::{AtomicBool, Ordering};
    static RUNNING: AtomicBool = AtomicBool::new(false);
    if RUNNING.swap(true, Ordering::Relaxed) {
        return;
    }
    crate::log::supervised("sleep-timer", move || loop {
        std::thread::sleep(std::time::Duration::from_secs(1));
        let at = SLEEP_AT.load(Ordering::Relaxed);
        if at != 0 && unix_ms() >= at {
            SLEEP_AT.store(0, Ordering::Relaxed);
            crate::log::line("sleep timer: stopping the music");
            let handle = app.clone();
            tauri::async_runtime::block_on(pause_everything(handle));
            let _ = app.emit("sleep://state", 0u64);
        }
    });
}

/// Wakes the Now Playing watcher early, so every window shows the new state right away.
pub static KICK: std::sync::atomic::AtomicBool = std::sync::atomic::AtomicBool::new(false);

fn refresh_soon() {
    use std::sync::atomic::Ordering;
    std::thread::spawn(|| {
        // Apps take a moment to report the change: look now, and again a little later.
        for ms in [120, 450, 900] {
            std::thread::sleep(std::time::Duration::from_millis(ms));
            KICK.store(true, Ordering::Relaxed);
        }
    });
}

pub fn spawn(app: tauri::AppHandle) {
    imp::spawn(app);
}

/// Brings up the app that's playing (clicking the song in the island).
#[tauri::command]
pub fn media_open_source(state: tauri::State<'_, MediaState>) -> Result<(), String> {
    let id = state.current.lock().unwrap_or_else(std::sync::PoisonError::into_inner).as_ref().map(|n| n.source_id.clone()).ok_or("nothing is playing")?;
    if id == LOCAL_ID {
        return Ok(());
    }
    open_source(&id)
}

/// Opens the app of a music source that isn't running yet ("Open Spotify" in the widget).
#[tauri::command(async)]
pub fn media_open_app(source: String) -> Result<(), String> {
    match source.as_str() {
        "spotify" => crate::launcher::open("spotify:", None)
            .or_else(|_| crate::launcher::open(r"shell:AppsFolder\SpotifyAB.SpotifyMusic_zpdnekdrzrea0!Spotify", None)),
        "applemusic" => crate::launcher::open(r"shell:AppsFolder\AppleInc.AppleMusicWin_nzyj5cx40ttqa!App", None)
            .or_else(|_| crate::launcher::open("https://music.apple.com", None)),
        "browser" => crate::launcher::open("https://music.youtube.com", None),
        _ => Err("unknown source".into()),
    }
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
    use tauri::{AppHandle, Manager};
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
            track_id: None,
            video: false,
        })
    }

    /// The last timeline read of the shown track.
    struct Timeline {
        key: String,
        pos: f64,
        stamp: f64,
        /// The player moves the position without moving its timestamp.
        live: bool,
        /// Our clock when the position last changed.
        seen_at: f64,
    }
    static LAST_TIMELINE: std::sync::Mutex<Option<Timeline>> = std::sync::Mutex::new(None);

    /// Some players move the position without moving its timestamp (or stamp it in the
    /// future): extrapolating from that runs the lyrics ahead of the song. For those the
    /// position counts from when we saw it change.
    fn fix_clock(np: &mut NowPlaying) {
        let now = std::time::SystemTime::now()
            .duration_since(std::time::UNIX_EPOCH)
            .map_or(0.0, |d| d.as_millis() as f64);
        let key = format!("{}\u{1}{}\u{1}{}", np.source_id, np.title, np.artist);
        let (pos, stamp) = (np.position_ms, np.updated_at_ms);
        let mut guard = LAST_TIMELINE.lock().unwrap_or_else(std::sync::PoisonError::into_inner);
        let t = match guard.as_mut() {
            Some(t) if t.key == key => {
                let moved = (pos - t.pos).abs() > 150.0;
                let restamped = (stamp - t.stamp).abs() >= 1.0;
                if moved {
                    t.seen_at = now;
                }
                if restamped {
                    t.live = false;
                } else if moved && np.playing {
                    t.live = true;
                }
                t.pos = pos;
                t.stamp = stamp;
                t
            }
            _ => guard.insert(Timeline { key, pos, stamp, live: false, seen_at: now }),
        };
        if t.live {
            np.updated_at_ms = t.seen_at;
        }
        let ahead = np.position_ms + (now - np.updated_at_ms);
        if np.updated_at_ms > now + 1000.0 || (np.duration_ms > 0.0 && np.playing && ahead > np.duration_ms + 3000.0) {
            np.updated_at_ms = now;
        }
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

    fn sessions(mgr: &Manager_) -> Vec<Session> {
        let Ok(list) = mgr.GetSessions() else { return Vec::new() };
        let n = list.Size().unwrap_or(0);
        (0..n).filter_map(|i| list.GetAt(i).ok()).collect()
    }

    fn id_of(s: &Session) -> String {
        s.SourceAppUserModelId().map(|h| h.to_string()).unwrap_or_default()
    }

    fn is_playing(s: &Session) -> bool {
        s.GetPlaybackInfo().and_then(|i| i.PlaybackStatus()).is_ok_and(|st| st == Status::Playing)
    }

    /// Does a session belong to the chosen source?
    fn matches(source: &str, id: &str) -> bool {
        let l = id.to_ascii_lowercase();
        match source {
            "spotify" => l.contains("spotify"),
            "applemusic" => l.contains("applemusic") || l.contains("itunes") || l.contains("appleinc"),
            "browser" => ["chrome", "msedge", "firefox", "308046b0af4a39cb", "brave", "opera", "vivaldi", "arc", "zen", "browser"]
                .iter()
                .any(|k| l.contains(k)),
            _ => true,
        }
    }

    /// Nortch's own web view (its player can show up as a session too).
    fn is_own(id: &str) -> bool {
        let l = id.to_ascii_lowercase();
        l.contains("nortch") || l.contains("webview2")
    }

    /// The session to show for a source: for "auto" Windows' current one (else one that's
    /// playing); otherwise the source's playing session, else its paused one.
    fn pick(mgr: &Manager_, source: &str) -> Option<Session> {
        if source == "auto" {
            if let Ok(cur) = mgr.GetCurrentSession() {
                if !is_own(&id_of(&cur)) {
                    return Some(cur);
                }
            }
            let all: Vec<Session> = sessions(mgr).into_iter().filter(|s| !is_own(&id_of(s))).collect();
            return all.iter().find(|s| is_playing(s)).cloned().or_else(|| all.into_iter().next());
        }
        let all: Vec<Session> = sessions(mgr).into_iter().filter(|s| matches(source, &id_of(s))).collect();
        all.iter().find(|s| is_playing(s)).cloned().or_else(|| all.into_iter().next())
    }

    pub fn spawn(app: AppHandle) {
        // Kept running: an error in one read starts the watcher again.
        crate::log::supervised("media", move || {
            let app = app.clone();
            unsafe {
                let _ = CoInitializeEx(None, COINIT_MULTITHREADED);
            }
            let mut mgr = None;
            loop {
                if mgr.is_none() {
                    mgr = manager().ok();
                }
                let source = super::source_of(&app);
                let local = app.state::<MediaState>().local.lock().unwrap_or_else(std::sync::PoisonError::into_inner).clone();
                if super::local_first(&source, local.as_ref().map(|l| &l.0)) {
                    super::publish_local(&app, local);
                } else {
                    let now = mgr
                        .as_ref()
                        .and_then(|m| pick(m, &source))
                        .and_then(|s| snapshot(&s).ok().filter(|np| !np.title.is_empty()).map(|np| (s, np)));
                    match now {
                        Some((session, mut np)) => {
                            fix_clock(&mut np);
                            super::publish(&app, Some(np), &|| read_art(&session))
                        }
                        // Nothing else: show your own music, paused.
                        None if source == "auto" && local.is_some() => super::publish_local(&app, local),
                        None => super::publish(&app, None, &|| None),
                    }
                }
                let busy = app.state::<MediaState>().current.lock().unwrap_or_else(std::sync::PoisonError::into_inner).is_some();
                // Sleep until the next look — or sooner when a button was pressed.
                let until = std::time::Instant::now() + Duration::from_millis(if busy { 700 } else { 1500 });
                while std::time::Instant::now() < until && !super::KICK.swap(false, std::sync::atomic::Ordering::Relaxed) {
                    thread::sleep(Duration::from_millis(30));
                }
            }
        });
    }

    /// Pauses every app that's playing (not Nortch's own web views).
    pub async fn pause_all() -> std::result::Result<(), String> {
        tauri::async_runtime::spawn_blocking(move || -> Result<()> {
            unsafe {
                let _ = CoInitializeEx(None, COINIT_MULTITHREADED);
            }
            let mgr = manager()?;
            for session in sessions(&mgr) {
                if is_own(&id_of(&session)) || !is_playing(&session) {
                    continue;
                }
                let paused = session.TryPauseAsync().and_then(|op| op.join()).unwrap_or(false);
                if !paused && is_playing(&session) {
                    let _ = session.TryTogglePlayPauseAsync().and_then(|op| op.join());
                }
            }
            Ok(())
        })
        .await
        .map_err(|e| e.to_string())?
        .map_err(|e| e.to_string())
    }

    pub async fn control(
        shown: Option<String>,
        source: String,
        action: String,
        position_ms: Option<f64>,
    ) -> std::result::Result<(), String> {
        // WinRT calls on a thread of our own with COM initialised.
        tauri::async_runtime::spawn_blocking(move || -> Result<()> {
            unsafe {
                let _ = CoInitializeEx(None, COINIT_MULTITHREADED);
            }
            let mgr = manager()?;
            // The session whose song is shown, else the source's own.
            let session = shown
                .and_then(|id| sessions(&mgr).into_iter().find(|s| id_of(s) == id))
                .or_else(|| pick(&mgr, &source));
            let Some(session) = session else { return Ok(()) };
            match action.as_str() {
                "toggle" => {
                    session.TryTogglePlayPauseAsync()?.join()?;
                }
                "play" => {
                    // Some apps only answer toggle: fall back to it if play is refused.
                    if !session.TryPlayAsync()?.join()? && !is_playing(&session) {
                        session.TryTogglePlayPauseAsync()?.join()?;
                    }
                }
                "pause" => {
                    if !session.TryPauseAsync()?.join()? && is_playing(&session) {
                        session.TryTogglePlayPauseAsync()?.join()?;
                    }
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
    pub async fn control(_shown: Option<String>, _source: String, _action: String, _position_ms: Option<f64>) -> Result<(), String> {
        Err("media controls are Windows-only".into())
    }
    pub async fn pause_all() -> Result<(), String> {
        Err("media controls are Windows-only".into())
    }
}
