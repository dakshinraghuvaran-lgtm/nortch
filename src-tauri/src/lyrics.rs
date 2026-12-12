//! Song lyrics for the island and the Now Playing widget.
//!
//! When the track changes, media.rs calls `track_changed`. The lyrics are looked
//! up on LRCLIB (lrclib.net, a free open lyrics database, no account needed),
//! preferring time-synced lyrics so the island can show the line being sung.
//! Lyrics come in whatever language and script the song is written in (Tamil,
//! Hindi, English, Spanish…), exactly as stored in the database.
//!
//! Every window gets `lyrics://update`; `lyrics_now` returns the latest.

use std::collections::HashMap;
use std::sync::Mutex;
use std::time::Duration;

use serde::Serialize;
use tauri::{AppHandle, Emitter, Manager};

#[derive(Clone, Debug, Serialize, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct Line {
    /// When the line starts, in ms from the start of the song.
    pub t: f64,
    pub text: String,
    /// When each word starts (ms), for word-timed lyrics; empty for most songs.
    #[serde(skip_serializing_if = "Vec::is_empty")]
    pub ws: Vec<f64>,
}

/// One version of a song's lyrics. A song can have several in the library, e.g.
/// Tamil script and Tanglish (English letters), synced or not.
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
}

impl Lyrics {
    fn status(key: &str, status: &str) -> Self {
        Self { key: key.into(), status: status.into(), variants: Vec::new() }
    }
}

#[derive(Default)]
pub struct LyricsState {
    current: Mutex<Option<Lyrics>>,
    cache: Mutex<HashMap<String, Lyrics>>,
    /// The track being looked up right now (so a slow answer for an old track is dropped).
    wanted: Mutex<String>,
}

#[tauri::command]
pub fn lyrics_now(state: tauri::State<'_, LyricsState>) -> Option<Lyrics> {
    state.current.lock().unwrap_or_else(std::sync::PoisonError::into_inner).clone()
}

fn publish(app: &AppHandle, lyrics: Lyrics) {
    let state = app.state::<LyricsState>();
    if *state.wanted.lock().unwrap_or_else(std::sync::PoisonError::into_inner) != lyrics.key {
        return; // the song changed while we were looking
    }
    *state.current.lock().unwrap_or_else(std::sync::PoisonError::into_inner) = Some(lyrics.clone());
    let _ = app.emit("lyrics://update", lyrics);
}

/// Called by media.rs whenever the song changes (or stops: empty title).
pub fn track_changed(app: &AppHandle, title: &str, artist: &str, album: &str, duration_ms: f64) {
    let key = format!("{title}\u{1}{artist}");
    let state = app.state::<LyricsState>();
    *state.wanted.lock().unwrap_or_else(std::sync::PoisonError::into_inner) = key.clone();
    if title.trim().is_empty() {
        *state.current.lock().unwrap_or_else(std::sync::PoisonError::into_inner) = None;
        let _ = app.emit("lyrics://update", Option::<Lyrics>::None);
        return;
    }
    if !app.state::<crate::config::ConfigState>().get().island.lyrics {
        publish(app, Lyrics::status(&key, "off"));
        return;
    }
    if let Some(hit) = state.cache.lock().unwrap_or_else(std::sync::PoisonError::into_inner).get(&key).cloned() {
        publish(app, hit);
        return;
    }
    publish(app, Lyrics::status(&key, "loading"));

    let app = app.clone();
    let (title, artist, album) = (title.to_string(), artist.to_string(), album.to_string());
    std::thread::spawn(move || {
        // An error while reading the answer counts as "couldn't look it up".
        let found = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| find(&title, &artist, &album, duration_ms))).unwrap_or(Lookup::Failed);
        let lyrics = match found {
            Lookup::Found(mut l) => {
                l.key = key.clone();
                l
            }
            Lookup::NotFound => Lyrics::status(&key, "none"),
            // Offline or the site is down: don't remember the miss, try again next time.
            Lookup::Failed => {
                publish(&app, Lyrics::status(&key, "none"));
                return;
            }
        };
        {
            let state = app.state::<LyricsState>();
            let mut cache = state.cache.lock().unwrap_or_else(std::sync::PoisonError::into_inner);
            if cache.len() > 200 {
                cache.clear();
            }
            cache.insert(key, lyrics.clone());
        }
        publish(&app, lyrics);
    });
}

enum Lookup {
    Found(Lyrics),
    NotFound,
    Failed,
}

/* ---------------- lookup ---------------- */

fn find(title: &str, artist: &str, album: &str, duration_ms: f64) -> Lookup {
    let dur = duration_ms / 1000.0;
    let clean = clean_title(title);
    let first = first_artist(artist);

    let mut queries: Vec<String> = Vec::new();
    let mut push = |q: String| {
        if !queries.contains(&q) {
            queries.push(q);
        }
    };
    if !artist.is_empty() {
        push(format!("track_name={}&artist_name={}", enc(title), enc(artist)));
        push(format!("track_name={}&artist_name={}", enc(&clean), enc(&first)));
    }
    push(format!("q={}", enc(&format!("{clean} {first}").trim().to_string())));
    let _ = album; // the album name often differs between services; matching on duration is safer

    // Results from every search are pooled: the first search may only find the Tamil-script
    // version, a broader one the Tanglish one (or the other way round).
    let mut any_answer = false;
    let mut pool: Vec<serde_json::Value> = Vec::new();
    let mut found: Option<Lyrics> = None;
    for q in queries {
        let url = format!("https://lrclib.net/api/search?{q}");
        let Some(body) = http_get(&url) else { continue };
        any_answer = true;
        let Ok(serde_json::Value::Array(results)) = serde_json::from_str::<serde_json::Value>(&body) else { continue };
        for r in results {
            let id = r.get("id").and_then(|v| v.as_i64());
            if id.is_none() || !pool.iter().any(|p| p.get("id").and_then(|v| v.as_i64()) == id) {
                pool.push(r);
            }
        }
        found = best(&pool, &clean, dur);
        // Synced lyrics in both scripts (or synced English letters for a song in a Latin-script
        // language): nothing better to find.
        let has = |script: &str| found.as_ref().is_some_and(|l| l.variants.iter().any(|v| v.synced && v.script == script));
        if has("latin") && (has("native") || !found.as_ref().unwrap().variants.iter().any(|v| v.script == "native")) {
            break;
        }
    }
    match found {
        Some(l) => Lookup::Found(l),
        None if any_answer => Lookup::NotFound,
        None => {
            crate::log::line("lyrics: couldn't reach lrclib.net");
            Lookup::Failed
        }
    }
}

/// Keeps results whose length matches the song (so we don't show another song's
/// words), and returns the best of each kind: English letters or the song's own
/// script, synced or not.
fn best(results: &[serde_json::Value], clean: &str, dur: f64) -> Option<Lyrics> {
    let wanted = norm(clean);
    let mut scored: Vec<(f64, &serde_json::Value)> = results
        .iter()
        .filter_map(|r| {
            let d = r.get("duration").and_then(|v| v.as_f64()).unwrap_or(0.0);
            let diff = if dur > 1.0 && d > 1.0 { (d - dur).abs() } else { 0.0 };
            if dur > 1.0 && d > 1.0 && diff > 6.0 {
                return None;
            }
            let name = norm(r.get("trackName").and_then(|v| v.as_str()).unwrap_or(""));
            let title_ok = name == wanted || name.contains(&wanted) || wanted.contains(&name);
            if dur <= 1.0 && !title_ok {
                return None; // no length to check against: insist on the title
            }
            Some((diff + if title_ok { 0.0 } else { 3.0 }, r))
        })
        .collect();
    scored.sort_by(|a, b| a.0.total_cmp(&b.0));

    let mut variants: Vec<Variant> = Vec::new();
    let mut instrumental = false;
    for (_, r) in &scored {
        let text = |k: &str| r.get(k).and_then(|v| v.as_str()).unwrap_or("").trim().to_string();
        let synced = text("syncedLyrics");
        let plain = text("plainLyrics");
        let v = if let lines @ [_, ..] = parse_lrc(&synced).as_slice() {
            let all: String = lines.iter().map(|l| l.text.as_str()).collect::<Vec<_>>().join(" ");
            Variant { script: script_of(&all).into(), synced: true, lines: lines.to_vec(), plain: String::new() }
        } else if !plain.is_empty() {
            Variant { script: script_of(&plain).into(), synced: false, lines: Vec::new(), plain }
        } else {
            instrumental |= r.get("instrumental").and_then(|v| v.as_bool()).unwrap_or(false);
            continue;
        };
        if !variants.iter().any(|x| x.script == v.script && x.synced == v.synced) {
            variants.push(v);
        }
    }
    if !variants.is_empty() {
        Some(Lyrics { key: String::new(), status: "found".into(), variants })
    } else if instrumental {
        Some(Lyrics::status("", "instrumental"))
    } else {
        None
    }
}

/// "latin" if the words are mostly in English letters (Tanglish, English, Spanish…),
/// otherwise "native" (Tamil, Hindi, Japanese… script).
pub fn script_of(text: &str) -> &'static str {
    let (mut latin, mut other) = (0usize, 0usize);
    for c in text.chars().filter(|c| c.is_alphabetic()) {
        if c.is_ascii_alphabetic() || ('\u{C0}'..='\u{24F}').contains(&c) {
            latin += 1;
        } else {
            other += 1;
        }
    }
    if other * 10 > (latin + other) * 3 {
        "native"
    } else {
        "latin"
    }
}

/// "[01:02.34] words" (a line can carry several stamps: "[00:12.00][01:12.00] words").
pub fn parse_lrc(src: &str) -> Vec<Line> {
    let mut out = Vec::new();
    for raw in src.lines() {
        let mut rest = raw.trim();
        let mut stamps = Vec::new();
        while let Some(stripped) = rest.strip_prefix('[') {
            let Some(end) = stripped.find(']') else { break };
            let tag = &stripped[..end];
            rest = stripped[end + 1..].trim_start();
            if let Some(t) = stamp(tag) {
                stamps.push(t);
            }
        }
        // Word-timed ("enhanced") LRC: the <00:12.34> marks before each word give exact
        // karaoke timing; the shown text drops them.
        let text = strip_word_stamps(rest).trim().to_string();
        let mut ws = word_times(rest);
        let words = text.split_whitespace().count();
        if ws.len() < words || words == 0 {
            ws.clear();
        } else {
            ws.truncate(words);
        }
        for t in stamps {
            out.push(Line { t, text: text.clone(), ws: ws.clone() });
        }
    }
    out.sort_by(|a, b| a.t.total_cmp(&b.t));
    out
}

fn stamp(tag: &str) -> Option<f64> {
    let (m, s) = tag.split_once(':')?;
    let m: f64 = m.trim().parse().ok()?;
    let s: f64 = s.trim().replace(',', ".").parse().ok()?;
    Some((m * 60.0 + s) * 1000.0)
}

/// The <mm:ss.xx> marks in a line, in order (ms).
fn word_times(s: &str) -> Vec<f64> {
    let mut out = Vec::new();
    let mut rest = s;
    while let Some(a) = rest.find('<') {
        let after = &rest[a + 1..];
        let Some(b) = after.find('>') else { break };
        if let Some(t) = stamp(&after[..b]) {
            out.push(t);
        }
        rest = &after[b + 1..];
    }
    out
}

fn strip_word_stamps(s: &str) -> String {
    let mut out = String::with_capacity(s.len());
    let mut chars = s.chars().peekable();
    while let Some(c) = chars.next() {
        if c == '<' {
            let tail: String = chars.clone().take_while(|&x| x != '>').collect();
            if stamp(&tail).is_some() {
                for _ in 0..=tail.chars().count() {
                    chars.next();
                }
                continue;
            }
        }
        out.push(c);
    }
    out
}

/// "Hukum (From \"Jailer\")" → "Hukum"; "Song - Remastered 2011" → "Song"; drops "feat. …".
pub fn clean_title(title: &str) -> String {
    let mut t = title.to_string();
    for (open, close) in [('(', ')'), ('[', ']')] {
        while let Some(a) = t.find(open) {
            let Some(len) = t[a..].find(close) else { break };
            t.replace_range(a..=a + len, " ");
        }
    }
    if let Some(i) = t.find(" - ") {
        t.truncate(i);
    }
    for marker in [" feat.", " ft.", " feat ", " featuring "] {
        if let Some(i) = find_ascii_ci(&t, marker) {
            t.truncate(i);
            break;
        }
    }
    let t = t.split_whitespace().collect::<Vec<_>>().join(" ");
    if t.is_empty() {
        title.trim().to_string()
    } else {
        t
    }
}

/// "A. R. Rahman, Shreya Ghoshal" → "A. R. Rahman".
pub fn first_artist(artist: &str) -> String {
    let mut cut = artist.len();
    for sep in [",", " & ", " x ", " feat", " ft.", ";", " and "] {
        if let Some(i) = find_ascii_ci(artist, sep) {
            cut = cut.min(i);
        }
    }
    artist[..cut].trim().to_string()
}

/// Where `needle` (plain ASCII) first appears in `hay`, ignoring letter case — as a
/// byte index into `hay` itself. (Searching a lowercased copy instead can give an
/// index that falls inside a letter of the original, e.g. with "İ".)
fn find_ascii_ci(hay: &str, needle: &str) -> Option<usize> {
    let (h, n) = (hay.as_bytes(), needle.as_bytes());
    if n.is_empty() || n.len() > h.len() {
        return None;
    }
    (0..=h.len() - n.len()).find(|&i| hay.is_char_boundary(i) && h[i..i + n.len()].eq_ignore_ascii_case(n))
}

fn norm(s: &str) -> String {
    s.chars().filter(|c| c.is_alphanumeric()).flat_map(|c| c.to_lowercase()).collect()
}

/// Percent-encoding for a query value.
fn enc(s: &str) -> String {
    let mut out = String::new();
    for b in s.bytes() {
        match b {
            b'A'..=b'Z' | b'a'..=b'z' | b'0'..=b'9' | b'-' | b'_' | b'.' | b'~' => out.push(b as char),
            _ => out.push_str(&format!("%{b:02X}")),
        }
    }
    out
}

/* ---------------- HTTP ---------------- */

/// GET a URL as text (None on any error, a 404, or after 10 s).
fn http_get(url: &str) -> Option<String> {
    let (tx, rx) = std::sync::mpsc::channel();
    let url = url.to_string();
    std::thread::spawn(move || {
        let _ = tx.send(imp::get(&url));
    });
    rx.recv_timeout(Duration::from_secs(10)).ok().flatten()
}

#[cfg(windows)]
mod imp {
    use windows::core::HSTRING;
    use windows::Foundation::Uri;
    use windows::Web::Http::HttpClient;
    use windows::Win32::System::Com::{CoInitializeEx, COINIT_MULTITHREADED};

    pub fn get(url: &str) -> Option<String> {
        unsafe {
            let _ = CoInitializeEx(None, COINIT_MULTITHREADED);
        }
        let run = || -> windows::core::Result<String> {
            let client = HttpClient::new()?;
            let headers = client.DefaultRequestHeaders()?;
            // LRCLIB asks apps to say who they are.
            let _ = headers.UserAgent()?.TryParseAdd(&HSTRING::from(concat!("Nortch/", env!("CARGO_PKG_VERSION"))));
            let uri = Uri::CreateUri(&HSTRING::from(url))?;
            Ok(client.GetStringAsync(&uri)?.join()?.to_string())
        };
        run().ok()
    }
}

#[cfg(not(windows))]
mod imp {
    pub fn get(_url: &str) -> Option<String> {
        None
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn parses_lrc() {
        let l = parse_lrc("[ar:Someone]\n[00:12.50] வணக்கம்\n[00:15.00][01:15.00] Hola <00:15.20>amigo\n[00:20.00]\n");
        assert_eq!(l.len(), 4);
        assert_eq!(l[0], Line { t: 12_500.0, text: "வணக்கம்".into(), ws: vec![] });
        assert_eq!(l[1].text, "Hola amigo");
        assert_eq!(l[2].text, "");
        assert_eq!(l[3].t, 75_000.0);
    }

    #[test]
    fn cleans_titles() {
        assert_eq!(clean_title("Hukum (From \"Jailer\")"), "Hukum");
        assert_eq!(clean_title("Let It Be - Remastered 2009"), "Let It Be");
        assert_eq!(clean_title("Despacito feat. Justin Bieber"), "Despacito");
        assert_eq!(first_artist("A. R. Rahman, Shreya Ghoshal"), "A. R. Rahman");
        assert_eq!(first_artist("Anirudh Ravichander"), "Anirudh Ravichander");
    }

    #[test]
    fn tells_scripts_apart() {
        assert_eq!(script_of("Nilave nee enge"), "latin");
        assert_eq!(script_of("நிலவே நீ எங்கே"), "native");
        assert_eq!(script_of("Hey baby உன்னோடு வாழ்ந்தால் போதும்"), "native");
        assert_eq!(script_of("Bajo las estrellas, bailamos sin parar"), "latin");
    }

    #[test]
    fn encodes() {
        assert_eq!(enc("a b&c"), "a%20b%26c");
        assert_eq!(enc("வ"), "%E0%AE%B5");
    }
}
