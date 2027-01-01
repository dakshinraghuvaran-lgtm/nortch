//! Lyrics for a song: everything the free services have that fits it, best first. The page picks
//! what to show (letters) and keeps it.

use serde::Serialize;
use tauri::Emitter;

use crate::lrc::{script_of, Line};
use crate::lyric_find::{Hit, Song};
use crate::{crowd, lyric_find, romanize};

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct Found {
    /// A service answered (false: no internet).
    online: bool,
    instrumental: bool,
    hits: Vec<Variant>,
}

/// One set of lyrics, in the shape Nortch's page code knows (src/lib/lyricsPick.js).
#[derive(Serialize, Clone)]
#[serde(rename_all = "camelCase")]
struct Variant {
    script: &'static str,
    synced: bool,
    lines: Vec<Line>,
    plain: String,
    /// `plain` in English letters.
    #[serde(skip_serializing_if = "Option::is_none")]
    plain_en: Option<String>,
    source: String,
    /// How long the song is that they were timed for (seconds; 0: nobody knows).
    dur: f64,
    /// The timed lines of another recording: the page listens whether they fit this file after all (ears.js).
    #[serde(skip_serializing_if = "Vec::is_empty")]
    far: Vec<Line>,
}

fn variant(mut lines: Vec<Line>, plain: String, source: &str) -> Variant {
    let synced = !lines.is_empty();
    let all = if synced { lines.iter().map(|l| l.text.as_str()).collect::<Vec<_>>().join(" ") } else { plain.clone() };
    let mut plain_en = None;
    if romanize::can(&all) {
        let ja = romanize::is_japanese(&all);
        for l in &mut lines {
            l.en = romanize::line(&l.text, ja);
        }
        if !synced {
            plain_en = Some(plain.lines().map(|l| romanize::line(l, ja).unwrap_or_else(|| l.to_string())).collect::<Vec<_>>().join("\n"));
        }
    }
    Variant { script: script_of(&all), synced, lines, plain, plain_en, source: source.into(), dur: 0.0, far: Vec::new() }
}

/// Everyone is asked, and what they say is compared (crowd.rs). The first good answer is sent at once
/// (`lyrics-early`), so the words are there before the slowest service is.
#[tauri::command(async)]
pub fn find_lyrics(app: tauri::AppHandle, id: Option<String>, title: String, artist: String, album: String, seconds: f64) -> Found {
    let song = lyric_find::song_of(&title, &artist, &album, seconds);
    let early = |song: &Song, hits: &[Hit]| {
        if let Some(id) = &id {
            let _ = app.emit("lyrics-early", Early { id: id.clone(), hits: variants(song, hits) });
        }
    };
    // A mistake in one service's answer is no reason to show nothing.
    let Ok(got) = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| crowd::compare(&song, &early))) else {
        return Found { online: true, instrumental: false, hits: Vec::new() };
    };
    let song = got.who.as_ref().unwrap_or(&song);
    Found { online: got.online, instrumental: got.hits.iter().any(|h| h.instrumental), hits: variants(song, &got.hits) }
}

#[derive(Serialize, Clone)]
struct Early {
    id: String,
    hits: Vec<Variant>,
}

/// The ones that are this song, in the order they came.
fn variants(song: &Song, hits: &[Hit]) -> Vec<Variant> {
    hits.iter()
        .filter(|h| lyric_find::cost(song, h).is_some())
        .filter_map(|h| {
            if h.synced() && lyric_find::timing_fits(song, h) {
                Some(Variant { dur: h.dur, ..variant(h.lines.clone(), String::new(), h.source()) })
            } else if h.synced() {
                // Another recording: the words are right, the timings aren't.
                let words = variant(Vec::new(), h.lines.iter().map(|l| l.text.as_str()).collect::<Vec<_>>().join("\n"), h.source());
                Some(Variant { dur: h.dur, far: h.lines.clone(), ..words })
            } else {
                (!h.plain.is_empty()).then(|| variant(Vec::new(), h.plain.clone(), h.source()))
            }
        })
        .take(12)
        .collect()
}
