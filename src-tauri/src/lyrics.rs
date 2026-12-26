//! Song lyrics for the island and the Now Playing widget.
//!
//! When the track changes, media.rs calls `track_changed`. The lyrics come from several
//! free services (lyric_find.rs), preferring time-synced ones so the island can show the
//! line being sung, and are kept on this PC: the next time the song plays they're there at
//! once, also offline. A song without lyrics is looked up again when it plays later (new
//! songs get theirs after some days), and you can paste your own.
//!
//! Every window gets `lyrics://update`; `lyrics_now` returns the latest.

use std::collections::HashMap;
use std::path::PathBuf;
use std::sync::{Mutex, MutexGuard, PoisonError};
use std::time::{Duration, Instant};

use serde::{Deserialize, Serialize};
use tauri::{AppHandle, Emitter, Manager};

use crate::lrc::{parse_lrc, script_of, Line};
use crate::lyric_find::{self, Hit, Song};

/// One version of a song's lyrics. A song can have several, e.g. Tamil script and
/// Tanglish (English letters), synced or not.
#[derive(Clone, Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct Variant {
    /// "latin" (English letters) or "native" (Tamil, Devanagari, …).
    pub script: String,
    pub synced: bool,
    /// Time-synced lines (when `synced`).
    pub lines: Vec<Line>,
    /// Untimed lyrics (when not `synced`).
    pub plain: String,
    /// `plain` in English letters, for scripts the page can't convert itself.
    #[serde(skip_serializing_if = "Option::is_none")]
    pub plain_en: Option<String>,
    /// Timings of another version of the song (longer or shorter): they can be a bit off.
    #[serde(default)]
    pub rough: bool,
    /// Where it's from, e.g. "LRCLIB".
    pub source: String,
}

#[derive(Clone, Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct Lyrics {
    /// Which track these are for: "title\u{1}artist" (same as the page's trackKey).
    pub key: String,
    /// "loading" | "found" | "instrumental" | "none" | "off"
    pub status: String,
    /// The best version of each kind (latin/native × synced/plain); the page picks one.
    pub variants: Vec<Variant>,
    /// How many other lyrics there are to try, if these aren't right.
    pub others: usize,
}

impl Lyrics {
    fn status(key: &str, status: &str) -> Self {
        Self { key: key.into(), status: status.into(), variants: Vec::new(), others: 0 }
    }
}

/// What's kept for a song, in memory and in the lyrics folder.
#[derive(Clone, Debug, Default, Serialize, Deserialize)]
struct Saved {
    key: String,
    hits: Vec<Hit>,
    /// "Not the right lyrics": these are left out.
    #[serde(default)]
    skip: Vec<String>,
    /// Lyrics you pasted yourself.
    #[serde(default)]
    mine: String,
    /// When they were looked up (unix seconds).
    #[serde(default)]
    at: u64,
    /// How long the player said the song is, then. (0: saved before 2.4.2, or it didn't say.)
    #[serde(default)]
    ms: f64,
}

impl Saved {
    /// Looked up with about this length. Lyrics are picked by it, and players often give the
    /// last song's (or an ad's) length first: what was found with that one doesn't count.
    fn same_length(&self, ms: f64) -> bool {
        (self.ms - ms).abs() < 1500.0
    }
}

/// How often a song is looked up on the web while it plays, when its length keeps changing
/// (ads before it, or a live stream that only gets longer).
const MOST_LOOKUPS: u32 = 6;

/// The song playing now, as media.rs reports it.
#[derive(Clone, Debug, Default)]
struct Playing {
    key: String,
    title: String,
    artist: String,
    album: String,
    ms: f64,
    /// Goes up with every new search; an older one still running then stops.
    run: u64,
    /// Web searches so far for this song.
    lookups: u32,
}

#[derive(Default)]
pub struct LyricsState {
    current: Mutex<Option<Lyrics>>,
    cache: Mutex<HashMap<String, Saved>>,
    /// Songs nobody had lyrics for, and when that was.
    missing: Mutex<HashMap<String, (Instant, f64)>>,
    /// The song playing (so a slow answer for an old one is dropped).
    playing: Mutex<Playing>,
}

fn lock<T>(m: &Mutex<T>) -> MutexGuard<'_, T> {
    m.lock().unwrap_or_else(PoisonError::into_inner)
}

#[tauri::command]
pub fn lyrics_now(state: tauri::State<'_, LyricsState>) -> Option<Lyrics> {
    lock(&state.current).clone()
}

fn publish(app: &AppHandle, lyrics: Lyrics) {
    let state = app.state::<LyricsState>();
    if lock(&state.playing).key != lyrics.key {
        return; // the song changed while we were looking
    }
    *lock(&state.current) = Some(lyrics.clone());
    let _ = app.emit("lyrics://update", lyrics);
}

/// Called by media.rs whenever the song changes (or stops: empty title).
pub fn track_changed(app: &AppHandle, title: &str, artist: &str, album: &str, duration_ms: f64) {
    let key = format!("{title}\u{1}{artist}");
    let state = app.state::<LyricsState>();
    let run = {
        let mut p = lock(&state.playing);
        let run = p.run + 1;
        *p = Playing { key: key.clone(), title: title.into(), artist: artist.into(), album: album.into(), ms: duration_ms, run, lookups: 0 };
        run
    };
    if title.trim().is_empty() {
        *lock(&state.current) = None;
        let _ = app.emit("lyrics://update", Option::<Lyrics>::None);
        return;
    }
    if !app.state::<crate::config::ConfigState>().get().island.lyrics {
        publish(app, Lyrics::status(&key, "off"));
        return;
    }
    publish(app, Lyrics::status(&key, "loading"));
    let app = app.clone();
    std::thread::spawn(move || look_up(&app, key, run, false));
}

/// Players often say how long a song is only a moment after it starts (browsers send the
/// last song's length first). The length decides which lyrics fit, so look again.
pub fn length_changed(app: &AppHandle, key: &str, duration_ms: f64) {
    let state = app.state::<LyricsState>();
    let run = {
        let mut p = lock(&state.playing);
        if p.key != key || (p.ms - duration_ms).abs() < 1500.0 {
            return;
        }
        p.ms = duration_ms;
        p.run += 1;
        p.run
    };
    if !app.state::<crate::config::ConfigState>().get().island.lyrics {
        return;
    }
    let (app, key) = (app.clone(), key.to_string());
    std::thread::spawn(move || look_up(&app, key, run, false));
}

/// The song `key` and its length, unless another song or a newer search took over.
fn song_now(app: &AppHandle, key: &str, run: Option<u64>) -> Option<(Song, f64)> {
    let p = lock(&app.state::<LyricsState>().playing).clone();
    (p.key == key && run.map_or(true, |r| r == p.run)).then(|| (lyric_find::song_of(&p.title, &p.artist, &p.album, p.ms / 1000.0), p.ms))
}

/// Finds and shows the lyrics of the song `key`: the saved ones, or from the web.
fn look_up(app: &AppHandle, key: String, run: u64, again: bool) {
    let state = app.state::<LyricsState>();
    let saved = load(app, &key);
    let Some((song, ms)) = song_now(app, &key, Some(run)) else { return };
    if let Some(s) = saved.as_ref().filter(|_| !again) {
        let l = lyrics_of(s, &song);
        // Words without timings are looked up again after some days: timed ones may be out by then.
        // (Or right away, when they were looked up with another length.)
        let timed = l.variants.iter().any(|v| v.synced && !v.rough) || l.status == "instrumental" || !s.mine.is_empty();
        let fresh = now().saturating_sub(s.at) < 3 * 86_400 && s.same_length(ms);
        if l.status != "none" && (timed || fresh) {
            publish(app, l);
            return;
        }
        if l.status != "none" {
            publish(app, l);
        }
    }
    let known = || saved.as_ref().map(|s| lyrics_of(s, &song)).filter(|l| l.status != "none");
    if !again && lock(&state.missing).get(&key).is_some_and(|(t, m)| t.elapsed() < Duration::from_secs(600) && (m - ms).abs() < 1500.0) {
        publish(app, known().unwrap_or_else(|| Lyrics::status(&key, "none")));
        return;
    }
    // Offline (or every service down): try again a little later while the song plays.
    for wait in [0, 12, 40] {
        // (A moment for the player to say how long the song is.)
        std::thread::sleep(if wait == 0 { Duration::from_millis(700) } else { Duration::from_secs(wait) });
        let Some((song, ms)) = song_now(app, &key, Some(run)) else { return };
        {
            let mut p = lock(&state.playing);
            if p.lookups >= MOST_LOOKUPS && !again {
                drop(p);
                publish(app, known().unwrap_or_else(|| Lyrics::status(&key, "none")));
                return;
            }
            p.lookups += 1;
        }
        let old = saved.clone().unwrap_or_default();
        let keep = |hits: &[Hit], at: u64| Saved { key: key.clone(), hits: hits.to_vec(), skip: old.skip.clone(), mine: old.mine.clone(), at, ms };
        let early = |hits: &[Hit]| {
            let l = lyrics_of(&keep(hits, 0), &song);
            if l.status == "found" && song_now(app, &key, Some(run)).is_some() {
                publish(app, l);
            }
        };
        // (An error while reading an answer counts as "couldn't look it up".)
        let got = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| lyric_find::find(&song, &early)));
        let Ok(got) = got else { continue };
        if !got.online {
            continue;
        }
        // Another song, or its real length came in while looking: that search is running now.
        // (What this one found was picked for the wrong length.)
        if song_now(app, &key, Some(run)).is_none() {
            return;
        }
        let s = keep(&got.hits, now());
        let l = lyrics_of(&s, &song);
        crate::log::line(format!("lyrics: {} ({} found, from {})", l.status, s.hits.len(), l.variants.first().map_or("-", |v| v.source.as_str())));
        if s.hits.is_empty() && old.hits.is_empty() && old.mine.is_empty() {
            let mut m = lock(&state.missing);
            if m.len() > 500 {
                m.clear();
            }
            m.insert(key.clone(), (Instant::now(), ms));
        } else if !s.hits.is_empty() {
            save(app, &s);
        }
        // Nothing new: what was saved stays.
        if l.status == "none" && !old.hits.is_empty() {
            publish(app, lyrics_of(&old, &song));
        } else {
            publish(app, l);
        }
        return;
    }
    crate::log::line("lyrics: couldn't reach the lyrics services");
    if song_now(app, &key, Some(run)).is_some() {
        publish(app, known().unwrap_or_else(|| Lyrics::status(&key, "none")));
    }
}

/// The best version of each kind: English letters or the song's own script, synced or not.
fn lyrics_of(s: &Saved, song: &Song) -> Lyrics {
    if !s.mine.trim().is_empty() {
        let lines = parse_lrc(&s.mine);
        let v = if lines.iter().filter(|l| !l.text.is_empty()).count() > 1 { variant(lines, String::new(), "You") } else { variant(Vec::new(), s.mine.trim().to_string(), "You") };
        return Lyrics { key: s.key.clone(), status: "found".into(), variants: vec![v], others: 0 };
    }
    let mut hits: Vec<Hit> = s.hits.iter().filter(|h| !s.skip.contains(&h.id) && lyric_find::cost(song, h).is_some()).cloned().collect();
    lyric_find::sort(song, &mut hits);
    let mut variants: Vec<Variant> = Vec::new();
    for h in &hits {
        let v = if h.synced() && lyric_find::timing_fits(song, h) {
            variant(h.lines.clone(), String::new(), h.source())
        } else if h.synced() {
            // Another recording: the words are right, the timings aren't.
            variant(Vec::new(), h.lines.iter().map(|l| l.text.as_str()).collect::<Vec<_>>().join("\n"), h.source())
        } else if !h.plain.is_empty() {
            variant(Vec::new(), h.plain.clone(), h.source())
        } else {
            continue;
        };
        if !variants.iter().any(|x| x.script == v.script && x.synced == v.synced) {
            variants.push(v);
        }
    }
    // Nobody has timings for this exact recording: those of a longer or shorter one still follow
    // the song (one click in the island lines them up).
    if !variants.iter().any(|v| v.synced) {
        if let Some(h) = hits.iter().find(|h| lyric_find::timing_near(song, h)) {
            variants.push(Variant { rough: true, ..variant(h.lines.clone(), String::new(), h.source()) });
        }
    }
    let others = hits.len().saturating_sub(1);
    let status = if !variants.is_empty() {
        "found"
    } else if hits.iter().any(|h| h.instrumental) {
        "instrumental"
    } else {
        "none"
    };
    Lyrics { key: s.key.clone(), status: status.into(), variants, others }
}

fn variant(mut lines: Vec<Line>, plain: String, source: &str) -> Variant {
    let synced = !lines.is_empty();
    let all = if synced { lines.iter().map(|l| l.text.as_str()).collect::<Vec<_>>().join(" ") } else { plain.clone() };
    let mut plain_en = None;
    if crate::romanize::can(&all) {
        let ja = crate::romanize::is_japanese(&all);
        for l in &mut lines {
            l.en = crate::romanize::line(&l.text, ja);
        }
        if !synced {
            plain_en = Some(plain.lines().map(|l| crate::romanize::line(l, ja).unwrap_or_else(|| l.to_string())).collect::<Vec<_>>().join("\n"));
        }
    }
    Variant { script: script_of(&all).into(), synced, lines, plain, plain_en, source: source.into(), rough: false }
}

/// Settings → Lyrics, for the song playing: "next" (not the right lyrics, try others),
/// "reset" (look it up again from scratch), "paste" (use `text`: plain words or LRC).
/// Returns what to tell you when it couldn't.
#[tauri::command(async)]
pub fn lyrics_fix(app: AppHandle, action: String, text: Option<String>) -> Option<String> {
    let state = app.state::<LyricsState>();
    let key = lock(&state.playing).key.clone();
    let Some((song, _)) = song_now(&app, &key, None).filter(|_| !key.trim_matches('\u{1}').is_empty()) else { return Some("Play the song first.".into()) };
    let mut s = load(&app, &key).unwrap_or(Saved { key: key.clone(), ..Default::default() });
    match action.as_str() {
        "next" => {
            // What's showing is left out from now on.
            s.mine.clear();
            let mut left: Vec<Hit> = s.hits.iter().filter(|h| !s.skip.contains(&h.id) && lyric_find::cost(&song, h).is_some()).cloned().collect();
            lyric_find::sort(&song, &mut left);
            if let Some(h) = left.iter().find(|h| h.synced() && lyric_find::timing_fits(&song, h)).or(left.iter().find(|h| lyric_find::timing_near(&song, h))).or(left.first()) {
                s.skip.push(h.id.clone());
            }
            save(&app, &s);
            publish(&app, lyrics_of(&s, &song));
        }
        "paste" => {
            let text = text.unwrap_or_default();
            if text.trim().chars().count() < 10 {
                return Some("Paste the song's words first.".into());
            }
            s.mine = text.chars().take(40_000).collect();
            save(&app, &s);
            publish(&app, lyrics_of(&s, &song));
        }
        _ => {
            forget(&app, &key);
            lock(&state.missing).remove(&key);
            let run = {
                let mut p = lock(&state.playing);
                p.run += 1;
                p.run
            };
            publish(&app, Lyrics::status(&key, "loading"));
            std::thread::spawn(move || look_up(&app, key, run, true));
        }
    }
    None
}

/* ---------------- kept on this PC ---------------- */

fn now() -> u64 {
    std::time::SystemTime::now().duration_since(std::time::UNIX_EPOCH).map_or(0, |d| d.as_secs())
}

fn file_of(app: &AppHandle, key: &str) -> Option<PathBuf> {
    // FNV-1a: a short file name for any title.
    let h = key.bytes().fold(0xcbf2_9ce4_8422_2325u64, |h, b| (h ^ b as u64).wrapping_mul(0x0100_0000_01b3));
    Some(app.path().app_local_data_dir().ok()?.join("lyrics").join(format!("{h:016x}.json")))
}

fn load(app: &AppHandle, key: &str) -> Option<Saved> {
    let state = app.state::<LyricsState>();
    if let Some(s) = lock(&state.cache).get(key) {
        return Some(s.clone());
    }
    let s: Saved = serde_json::from_str(&std::fs::read_to_string(file_of(app, key)?).ok()?).ok()?;
    if s.key != key {
        return None;
    }
    remember(&state, &s);
    Some(s)
}

fn remember(state: &LyricsState, s: &Saved) {
    let mut c = lock(&state.cache);
    if c.len() > 100 {
        c.clear();
    }
    c.insert(s.key.clone(), s.clone());
}

fn save(app: &AppHandle, s: &Saved) {
    remember(&app.state::<LyricsState>(), s);
    let Some(path) = file_of(app, &s.key) else { return };
    let new = !path.exists();
    if let Ok(text) = serde_json::to_string(s) {
        let _ = crate::log::write_atomic(&path, text.as_bytes());
    }
    // Keep the 3,000 most recent songs (looked at now and then).
    if new && s.at % 50 == 0 {
        if let Some(rd) = path.parent().and_then(|d| std::fs::read_dir(d).ok()) {
            let mut files: Vec<_> = rd.flatten().filter_map(|e| Some((e.metadata().ok()?.modified().ok()?, e.path()))).collect();
            if files.len() > 3000 {
                files.sort();
                for (_, p) in files.iter().take(files.len() - 3000) {
                    let _ = std::fs::remove_file(p);
                }
            }
        }
    }
}

fn forget(app: &AppHandle, key: &str) {
    lock(&app.state::<LyricsState>().cache).remove(key);
    if let Some(p) = file_of(app, key) {
        let _ = std::fs::remove_file(p);
    }
}
