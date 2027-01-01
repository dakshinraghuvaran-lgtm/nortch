//! Finding a song's lyrics on the web. Several free lyric services are asked (no account,
//! only the song's name and artist are sent), because none of them has every song:
//!
//!   LRCLIB         the open lyrics library: asked first
//!   YouTube Music  new songs, Indian films, line timings for many
//!   KuGou, NetEase big libraries of timed lyrics, also for non-Chinese songs
//!   JioSaavn       Tamil, Telugu, Hindi…, words without timings
//!
//! What's playing often has a messy name ("Naa Ready - Lyric Video | LEO | Anirudh", from
//! the channel "Sony Music South"), so the song, singers and film are worked out first
//! (`song_of`), and every answer is checked against them and the length (`cost`): no
//! lyrics is better than another song's.

use std::sync::mpsc;
use std::time::{Duration, Instant};

use serde::{Deserialize, Serialize};
use serde_json::{json, Value};

use crate::lrc::{language_of, parse_lrc, parse_words, Line};
use crate::net::{fetch, Req};

const WAIT: Duration = Duration::from_secs(9);

/// What's playing, worked out from its (often messy) name.
#[derive(Clone, Debug, Default)]
pub struct Song {
    /// Possible names of the song, most likely first.
    pub titles: Vec<String>,
    /// Who sings it (from the artist field, or "feat."). Empty when only a channel or label is known.
    pub artists: Vec<String>,
    /// Other names in the title: the film, the composer, the actor…
    pub tags: Vec<String>,
    pub album: String,
    /// Seconds; 0 when the player doesn't say.
    pub dur: f64,
    /// A video (YouTube…): often a bit longer than the song.
    pub video: bool,
    raw: String,
    /// The language its name says it's in ("Hukum (Telugu)"), "" when it doesn't.
    lang: &'static str,
}

/// Lyrics some service has for a song.
#[derive(Clone, Debug, Default, Serialize, Deserialize)]
pub struct Hit {
    /// Where it's from and its number there ("LRCLIB:123").
    pub id: String,
    pub title: String,
    #[serde(default)]
    pub artist: String,
    #[serde(default)]
    pub album: String,
    #[serde(default)]
    pub dur: f64,
    #[serde(default)]
    pub lines: Vec<Line>,
    #[serde(default)]
    pub plain: String,
    #[serde(default)]
    pub instrumental: bool,
    /// "ta", "te", "hi"… when the service says so (else its letters tell).
    #[serde(default)]
    pub lang: String,
}

impl Hit {
    /// Its language ("" unknown: in English letters).
    fn language(&self) -> &str {
        if !self.lang.is_empty() {
            return &self.lang;
        }
        let all = if self.lines.is_empty() { self.plain.clone() } else { self.lines.iter().map(|l| l.text.as_str()).collect::<Vec<_>>().join(" ") };
        match language_of(&all) {
            "" => language_of(&format!("{} {}", self.title, self.album)),
            l => l,
        }
    }
    /// Timed word by word.
    fn by_word(&self) -> bool {
        self.lines.iter().filter(|l| !l.ws.is_empty()).count() * 2 > self.lines.len()
    }
    pub fn source(&self) -> &str {
        self.id.split(':').next().unwrap_or("")
    }
    pub fn synced(&self) -> bool {
        self.lines.len() > 3
    }
}

/* ---------------- what song is it? ---------------- */

/// Words around a song's name in video titles.
const NOISE: &[&str] = &[
    "official music video", "official lyric video", "official lyrical video", "official lyrics video", "official video song", "official full video", "official video",
    "official audio", "official visualizer", "official visualiser", "official song", "official mv", "official m/v", "full video song", "full song video", "full song",
    "full video", "full audio", "video song", "audio song", "lyric video", "lyrics video", "lyrical video", "lyrical song", "lyric song", "video lyrics", "lyrical",
    "with lyrics", "lyrics", "music video", "visualizer", "visualiser", "performance video", "dance practice", "first single", "second single", "third single", "title song",
    "1st single", "2nd single", "3rd single", "first look", "title track", "jukebox", "m/v", "4k video", "4k", "8k", "uhd", "hdr", "1080p", "remastered", "remaster", "radio edit",
];
/// Only noise when the title is clearly a video's.
const WEAK: &[&str] = &["video", "audio", "song", "songs", "hd", "mv", "official", "tamil", "telugu", "hindi", "malayalam", "kannada", "punjabi", "new", "latest", "trending", "exclusive"];
/// A channel or a company, not a singer.
const LABEL: &[&str] = &[
    "records", "recordz", "music", "musik", "muzik", "entertainment", "entertainments", "films", "film", "series", "tseries", "studio", "studios", "productions", "production",
    "pictures", "channel", "media", "tv", "network", "company", "sony", "saregama", "tips", "zee", "aditya", "lahari", "divo", "audio", "audios", "digital", "movies", "cinema",
    "cinemas", "lyrics", "songs", "official", "label", "labels", "hybe", "smtown", "1thek", "youtube",
];
/// Another take of a song: its words may differ, its timing does.
const TAKES: &[&str] = &["remix", "live", "cover", "acoustic", "unplugged", "reprise", "lofi", "lo-fi", "slowed", "sped up", "speed up", "nightcore", "mashup", "8d", "reverb", "demo", "duet", "english ver", "english version", "japanese ver", "japanese version", "korean ver", "korean version"];
const NO_VOICE: &[&str] = &["karaoke", "instrumental", "bgm", "theme music", "piano version", "ringtone", "teaser", "trailer"];

/// Films come in several languages, with the same singers, name and length.
const LANGS: &[(&str, &str)] = &[("tamil", "ta"), ("telugu", "te"), ("hindi", "hi"), ("kannada", "kn"), ("malayalam", "ml"), ("bengali", "bn"), ("punjabi", "pa")];

fn named_language(s: &str) -> &'static str {
    LANGS.iter().find(|(n, _)| word_at(s, n).is_some()).map_or("", |(_, l)| l)
}

pub fn song_of(title: &str, artist: &str, album: &str, dur: f64) -> Song {
    let raw: String = title
        .chars()
        .map(|c| match c {
            '｜' | '¦' | '│' => '|',
            '–' | '—' | '−' | '‐' => '-',
            '“' | '”' | '„' | '「' | '」' | '『' | '』' => '"',
            '‘' | '’' | '`' => '\'',
            '【' | '〔' | '［' | '（' => '(',
            '】' | '〕' | '］' | '）' => ')',
            '[' | '{' => '(',
            ']' | '}' => ')',
            c => c,
        })
        .collect();
    let mut s = Song { raw: raw.to_lowercase(), album: album.trim().to_string(), dur, ..Default::default() };
    s.lang = match named_language(&format!("{title} {album}")) {
        // (Japanese, Korean… names are often half in other letters: they tell nothing.)
        "" => Some(language_of(&format!("{title} {album}"))).filter(|l| LANGS.iter().any(|(_, x)| x == l)).unwrap_or(""),
        l => l,
    };

    // Who: "A. R. Rahman, Shreya Ghoshal", "Anirudh - Topic", "TaylorSwiftVEVO", "Sony Music South".
    let topic = strip_end_ci(artist.trim(), " - topic");
    let vevo = strip_end_ci(topic, "vevo");
    let who = if vevo.len() < topic.len() { apart(vevo) } else { strip_end_ci(topic, " official").trim().to_string() };
    let label = topic.len() == artist.trim().len() && is_label(&who);
    if label {
        s.video = true;
    } else {
        s.artists = people(&who);
    }

    // (…) parts: the film, a guest, or the name in other letters.
    let mut also = Vec::new();
    let mut t = raw.clone();
    while let Some(a) = t.find('(') {
        let Some(len) = t[a..].find(')') else {
            t.truncate(a);
            break;
        };
        let inner = t[a + 1..a + len].trim().to_string();
        t.replace_range(a..=a + len, " ");
        if let Some(film) = after_ci(&inner, "from ") {
            push(&mut s.tags, unquote(film));
        } else if let Some(g) = guests(&inner) {
            s.artists.extend(people(g));
        } else {
            let (rest, had) = strip_noise(&inner, false);
            s.video |= had || norm(&inner) == "mv";
            let weak = words(&rest).iter().all(|w| WEAK.contains(&w.as_str()) || w == "version" || w == "ver");
            if !weak && !rest.is_empty() && !had && !has_any(&rest, TAKES) && !has_any(&rest, NO_VOICE) {
                also.push(rest);
            }
        }
    }

    // "Song | Film | Actor | Composer"
    let t = t.replace(" _ ", " - ");
    let mut segs = t.split(['|', '•']).flat_map(|x| x.split(" // ")).map(str::trim).filter(|x| !x.is_empty());
    let head = segs.next().unwrap_or("").to_string();
    let rest: Vec<String> = segs.map(str::to_string).collect();
    s.video |= !rest.is_empty();
    let (_, noisy) = strip_noise(&head, false);
    s.video |= noisy || word_at(&head, "mv").is_some();
    let video = s.video;

    // "Artist - Song", "Film - Song Lyric Video", "Song - Lyric Video", "Song - Remastered 2011"
    let mut pieces: Vec<String> = Vec::new();
    for (i, p) in head.split(" - ").enumerate() {
        let mut p = p.trim().to_string();
        if let Some(film) = after_ci(&p, "from ").filter(|_| i > 0) {
            push(&mut s.tags, unquote(film));
            continue;
        }
        if let Some((a, g)) = split_guests(&p) {
            s.artists.extend(people(&g));
            p = a;
        }
        let (clean, had) = strip_noise(&p, video);
        // "Remastered 2011", "2009 Mix": nothing of a name left.
        if !clean.is_empty() && !(i > 0 && had && clean.chars().all(|c| !c.is_alphabetic())) {
            pieces.push(clean);
        }
    }
    let known = |p: &str, s: &Song| s.artists.iter().any(|a| same_person(a, p));
    match pieces.as_slice() {
        [] => {}
        [one] => push(&mut s.titles, one.clone()),
        [a, b, more @ ..] => {
            let (a, b) = (a.clone(), b.clone());
            if known(&a, &s) || people(&a).iter().any(|x| known(x, &s)) {
                push(&mut s.titles, b);
                s.artists.extend(people(&a));
            } else if known(&b, &s) || people(&b).iter().any(|x| known(x, &s)) {
                push(&mut s.titles, a);
                s.artists.extend(people(&b));
            } else if video {
                // The channel isn't the singer: "Film - Song" or "Singer - Song" is the usual order.
                push(&mut s.titles, b.clone());
                push(&mut s.titles, a.clone());
                push(&mut s.tags, a);
                push(&mut s.tags, b);
            } else {
                push(&mut s.titles, a);
                push(&mut s.tags, b);
            }
            for m in more {
                push(&mut s.tags, m.clone());
            }
        }
    }
    // Singer 'Song' MV: the quoted part is the song.
    if video {
        if let Some((q, before)) = quoted(&head) {
            s.titles.insert(0, q);
            s.tags.extend(people(&strip_noise(&before, true).0));
        }
    }
    for r in rest {
        let r = strip_noise(&r, true).0;
        for p in people(&r) {
            push(&mut s.tags, p);
        }
    }
    for a in also {
        push(&mut s.titles, a);
    }
    if s.titles.is_empty() {
        s.titles.push(title.trim().to_string());
    }
    let mut seen: Vec<String> = Vec::new();
    s.titles.retain(|t| !t.is_empty() && once(&mut seen, t));
    seen.clear();
    s.artists.retain(|t| !t.is_empty() && once(&mut seen, t));
    s.tags.retain(|t| !t.is_empty() && !is_label(t) && once(&mut seen, t));
    s
}

/// "BillieEilish" → "Billie Eilish".
fn apart(s: &str) -> String {
    let mut out = String::new();
    let mut small = false;
    for c in s.chars() {
        if small && c.is_uppercase() {
            out.push(' ');
        }
        small = c.is_lowercase();
        out.push(c);
    }
    out.trim().to_string()
}

fn once(seen: &mut Vec<String>, x: &str) -> bool {
    let n = norm(x);
    let new = !n.is_empty() && !seen.contains(&n);
    seen.push(n);
    new
}

fn push(v: &mut Vec<String>, x: String) {
    let x = x.trim().to_string();
    if !x.is_empty() {
        v.push(x);
    }
}

fn unquote(s: &str) -> String {
    s.trim().trim_matches(|c| c == '"' || c == '\'').trim().to_string()
}

/// "IVE 아이브 'I AM' MV" → ("I AM", "IVE 아이브 ").
fn quoted(s: &str) -> Option<(String, String)> {
    for q in ['"', '\''] {
        let Some(a) = s.find(q) else { continue };
        // (Not the apostrophe in "Don't".)
        if q == '\'' && a > 0 && !s[..a].ends_with(' ') {
            continue;
        }
        let tail = &s[a + 1..];
        let end = tail.match_indices(q).find(|(i, _)| tail[i + 1..].chars().next().map_or(true, |c| !c.is_alphanumeric())).map(|(i, _)| i);
        if let Some(b) = end.filter(|&b| b > 0) {
            return Some((tail[..b].trim().to_string(), s[..a].to_string()));
        }
    }
    None
}

fn guests(s: &str) -> Option<&str> {
    ["feat. ", "feat ", "ft. ", "ft ", "featuring ", "with "].iter().find_map(|m| after_ci(s, m))
}

/// "Song ft. Someone" → ("Song", "Someone").
fn split_guests(s: &str) -> Option<(String, String)> {
    [" feat. ", " feat ", " ft. ", " ft ", " featuring "].iter().find_map(|m| find_ci(s, m).map(|i| (s[..i].trim().to_string(), s[i + m.len()..].to_string())))
}

/// The people in "A, B & C feat. D".
pub fn people(s: &str) -> Vec<String> {
    let mut out = vec![s.to_string()];
    for sep in [",", " & ", " x ", " feat. ", " feat ", " ft. ", " ft ", ";", " and ", "/", "、", " with ", " vs "] {
        out = out
            .iter()
            .flat_map(|p| {
                let mut v = Vec::new();
                let mut rest = p.as_str();
                while let Some(i) = find_ci(rest, sep) {
                    v.push(rest[..i].to_string());
                    rest = &rest[i + sep.len()..];
                }
                v.push(rest.to_string());
                v
            })
            .collect();
    }
    out.iter().map(|p| p.trim().trim_matches(['"', '-', ':']).trim().to_string()).filter(|p| !p.is_empty()).collect()
}

fn is_label(who: &str) -> bool {
    who.is_empty() || words(who).iter().any(|w| LABEL.contains(&w.as_str())) || norm(who) == "tseries"
}

/// Takes the video words out of a name. (what's left, was there any)
fn strip_noise(s: &str, video: bool) -> (String, bool) {
    let mut t = format!(" {} ", s.replace('"', " \" "));
    let mut had = false;
    let mut cut = |list: &[&str], t: &mut String| {
        for n in list {
            while let Some(i) = word_at(t, n) {
                t.replace_range(i..i + n.len(), " ");
                had = true;
            }
        }
    };
    cut(NOISE, &mut t);
    if video {
        let before = t.clone();
        cut(WEAK, &mut t);
        // "Love Song", "Video": the word is the name.
        if words(&t).is_empty() || words(&before).len() - words(&t).len() == 1 && word_at(&before, "song").is_some() && !NOISE.iter().any(|n| word_at(&format!(" {s} "), n).is_some()) {
            t = before;
        }
    }
    let t = t.split_whitespace().collect::<Vec<_>>().join(" ").replace("\" ", "\"").replace(" \"", "\"");
    (t.trim_matches(|c: char| c.is_whitespace() || "-:|,.~\"'#*/".contains(c)).to_string(), had)
}

/// Where `needle` stands as words of its own.
fn word_at(hay: &str, needle: &str) -> Option<usize> {
    let mut from = 0;
    while let Some(i) = find_ci(&hay[from..], needle) {
        let i = from + i;
        let before = hay[..i].chars().last().map_or(true, |c| !c.is_alphanumeric());
        let after = hay[i + needle.len()..].chars().next().map_or(true, |c| !c.is_alphanumeric());
        if before && after {
            return Some(i);
        }
        from = i + needle.len();
    }
    None
}

fn has_any(s: &str, list: &[&str]) -> bool {
    list.iter().any(|w| word_at(s, w).is_some())
}

fn after_ci<'a>(s: &'a str, lead: &str) -> Option<&'a str> {
    (find_ci(s, lead) == Some(0)).then(|| s[lead.len()..].trim())
}

fn strip_end_ci<'a>(s: &'a str, end: &str) -> &'a str {
    let at = s.len().saturating_sub(end.len());
    if s.len() > end.len() && s.is_char_boundary(at) && s[at..].eq_ignore_ascii_case(end) {
        &s[..at]
    } else {
        s
    }
}

/// Where `needle` (plain ASCII) first appears in `hay`, ignoring letter case — as a
/// byte index into `hay` itself. (Searching a lowercased copy instead can give an
/// index that falls inside a letter of the original, e.g. with "İ".)
fn find_ci(hay: &str, needle: &str) -> Option<usize> {
    let (h, n) = (hay.as_bytes(), needle.as_bytes());
    if n.is_empty() || n.len() > h.len() {
        return None;
    }
    (0..=h.len() - n.len()).find(|&i| hay.is_char_boundary(i) && h[i..i + n.len()].eq_ignore_ascii_case(n))
}

/* ---------------- is this the same song? ---------------- */

/// Letters and digits only, lower case, accents dropped ("Beyoncé" = "Beyonce").
pub fn norm(s: &str) -> String {
    let mut out = String::new();
    for c in s.chars().filter(|c| c.is_alphanumeric() || is_mark(*c)) {
        if ('\u{C0}'..='\u{24F}').contains(&c) {
            out.push_str(&any_ascii::any_ascii_char(c).to_lowercase());
        } else {
            out.extend(c.to_lowercase());
        }
    }
    out
}

/// Vowel signs of the Indian scripts (letters to us, "marks" to Unicode).
fn is_mark(c: char) -> bool {
    ('\u{900}'..='\u{D7F}').contains(&c)
}

fn words(s: &str) -> Vec<String> {
    s.split(|c: char| !(c.is_alphanumeric() || is_mark(c) || c == '\'')).map(norm).filter(|w| !w.is_empty()).collect()
}

/// How a name sounds, roughly: consonants only, close ones the same. Matches spellings
/// ("Kadhal" = "Kaadhal") and scripts ("மோனிகா" = "Monica").
pub fn sound(s: &str) -> String {
    let ascii: String = s.chars().flat_map(|c| any_ascii::any_ascii_char(c).chars()).flat_map(|c| c.to_lowercase()).filter(|c| c.is_ascii_alphanumeric()).collect();
    let ascii = ascii.replace("zh", "l").replace("ck", "k").replace("ph", "p").replace("sh", "s").replace("ch", "s").replace('x', "ks");
    let mut out = String::new();
    for c in ascii.chars() {
        let c = match c {
            'a' | 'e' | 'i' | 'o' | 'u' | 'y' | 'h' => continue,
            'g' | 'c' | 'q' => 'k',
            'd' => 't',
            'b' | 'f' => 'p',
            'j' | 'z' => 's',
            'w' => 'v',
            c => c,
        };
        if !out.ends_with(c) {
            out.push(c);
        }
    }
    out
}

pub fn distance(a: &str, b: &str) -> usize {
    let (a, b): (Vec<char>, Vec<char>) = (a.chars().collect(), b.chars().collect());
    let mut row: Vec<usize> = (0..=b.len()).collect();
    for i in 1..=a.len() {
        let mut prev = row[0];
        row[0] = i;
        for j in 1..=b.len() {
            let cur = row[j];
            row[j] = (prev + usize::from(a[i - 1] != b[j - 1])).min(cur + 1).min(row[j - 1] + 1);
            prev = cur;
        }
    }
    row[b.len()]
}

/// How alike two names are, 0 to 1.
pub fn alike(a: &str, b: &str) -> f64 {
    let (na, nb) = (norm(a), norm(b));
    if na.is_empty() || nb.is_empty() {
        return 0.0;
    }
    if na == nb {
        return 1.0;
    }
    let (la, lb) = (na.chars().count(), nb.chars().count());
    let mut best = 1.0 - distance(&na, &nb) as f64 / la.max(lb) as f64;
    // One is the start or a whole part of the other: "Hukum" in "Hukum - Thalaivar Alappara".
    let (wa, wb) = (words(a), words(b));
    let (short, long) = if wa.len() <= wb.len() { (&wa, &wb) } else { (&wb, &wa) };
    if !short.is_empty() && long.windows(short.len()).any(|w| w == short.as_slice()) {
        best = best.max(if long.starts_with(short) { 0.86 } else { 0.76 });
    }
    let (sa, sb) = (sound(a), sound(b));
    if sa.len() >= 3 && sa == sb {
        best = best.max(0.9);
    }
    best
}

fn same_person(a: &str, b: &str) -> bool {
    let (na, nb) = (norm(a), norm(b));
    if na.is_empty() || nb.is_empty() {
        return false;
    }
    let (short, long) = if na.len() <= nb.len() { (&na, &nb) } else { (&nb, &na) };
    na == nb || short.chars().count() >= 4 && long.contains(short.as_str()) || short.chars().count() >= 6 && distance(&na, &nb) <= 2 || {
        let (sa, sb) = (sound(a), sound(b));
        sa.len() >= 4 && sa == sb
    }
}

/// How far off the lengths are, when both are known.
pub fn off(song: &Song, hit: &Hit) -> Option<f64> {
    (song.dur > 1.0 && hit.dur > 1.0).then(|| (song.dur - hit.dur).abs())
}

/// The timings fit this recording. (Videos often have a few seconds before or after the song.)
pub fn timing_fits(song: &Song, hit: &Hit) -> bool {
    let fits = off(song, hit).map_or(true, |d| d <= if song.video { 10.0 } else { 6.0 });
    // Lines after the song has ended: another recording.
    fits && (song.dur <= 1.0 || hit.lines.last().map_or(true, |l| l.t / 1000.0 <= song.dur + 8.0))
}

/// Timings of a longer or shorter version of this song: not exact, but better than none.
pub fn timing_near(song: &Song, hit: &Hit) -> bool {
    let raw = hit.title.to_lowercase();
    // (A slowed or live version is sung at another pace.)
    let same_take = TAKES.iter().all(|w| word_at(&raw, w).is_some() == word_at(&song.raw, w).is_some());
    hit.synced() && same_take && off(song, hit).map_or(true, |d| d <= 60.0) && (song.dur <= 1.0 || hit.lines.last().map_or(true, |l| l.t / 1000.0 <= song.dur + 8.0))
}

/// What an unasked-for other Indian language costs: it may be a dubbed version.
const DUB: f64 = 5.0;

/// How good a match `hit` is (0 is perfect), or None: probably another song.
pub fn cost(song: &Song, hit: &Hit) -> Option<f64> {
    let theirs = song_of(&hit.title, &hit.artist, "", 0.0);
    // (The second name of a video is often the film or the singer: a little less sure.)
    let (name, which) = song
        .titles
        .iter()
        .enumerate()
        .flat_map(|(i, a)| theirs.titles.iter().chain(std::iter::once(&hit.title)).map(move |b| (alike(a, b) - if i > 0 { 0.06 } else { 0.0 }, a)))
        .max_by(|a, b| a.0.total_cmp(&b.0))
        .unwrap_or((0.0, &song.titles[0]));
    let mut them = people(&hit.artist);
    them.extend(theirs.artists.iter().cloned());
    let singer = song.artists.iter().any(|a| them.iter().any(|b| same_person(a, b)));
    // The film, composer or singer named in the video's title.
    let film = |x: &str| same_person(x, &hit.album) || theirs.tags.iter().any(|b| same_person(x, b));
    let mut tags = song.tags.iter().filter(|t| norm(t) != norm(which));
    // (In "Maari 2 - Rowdy Baby" the film is where the singer should be.)
    let hint = tags.any(|a| film(a) || them.iter().any(|b| same_person(a, b))) || !singer && song.artists.iter().any(|a| norm(a) != norm(which) && film(a));
    let who = singer || hint;
    let d = off(song, hit);

    let raw = hit.title.to_lowercase();
    if has_any(&raw, NO_VOICE) && !has_any(&song.raw, NO_VOICE) {
        return None;
    }
    let take = TAKES.iter().any(|w| word_at(&raw, w).is_some() != word_at(&song.raw, w).is_some());

    let ok = if who {
        match d {
            Some(d) if d <= 3.0 => name >= 0.55,
            // (Close names of one singer's songs: only with about the right length.)
            Some(d) if name < 0.93 => name >= 0.75 && d <= if song.video { 20.0 } else { 10.0 },
            // Another length: the same film, or the same main singer (a longer or shorter cut).
            Some(d) if d > if song.video { 20.0 } else { 6.0 } => {
                let first = song.artists.first().zip(them.first()).is_some_and(|(a, b)| same_person(a, b));
                let same_film = song.tags.iter().chain(std::iter::once(&song.album)).any(|t| film(t)) && !song.album.is_empty() | !song.tags.is_empty();
                d <= 90.0 && (first || same_film)
            }
            _ => name >= 0.75,
        }
    } else if song.artists.is_empty() || hit.artist.trim().is_empty() {
        // The singer isn't known: the name and the length must agree.
        name >= 0.86 && d.is_some_and(|d| d <= if song.video { 5.0 } else { 3.0 })
    } else {
        // Another singer's name: only when all the rest is the same (names are written in many ways).
        name >= 0.95 && d.is_some_and(|d| d <= 2.0) && norm(&hit.title).chars().count() >= 4
    };
    // The right language: the one the song says, else Tamil before the film's other versions.
    let theirs = match named_language(&format!("{} {}", hit.title, hit.album)) {
        "" => hit.language(),
        l => l,
    };
    let lang = if theirs.is_empty() {
        0.0
    } else if !song.lang.is_empty() {
        if song.lang == theirs { 0.0 } else { 9.0 }
    } else if matches!(theirs, "te" | "kn" | "ml" | "hi") {
        DUB
    } else {
        0.0
    };
    let word = if hit.by_word() { -1.0 } else { 0.0 };
    // (Lengths are rounded: a second is nothing.)
    ok.then(|| lang + word + d.map_or(4.0, |d| (d - 1.0).max(0.0)).min(20.0) + (1.0 - name) * 10.0 + if singer { 0.0 } else if hint { 1.0 } else { 5.0 } + if take { 6.0 } else { 0.0 })
}

/* ---------------- asking around ---------------- */

pub struct Answer {
    /// The hits that are this song, best first.
    pub hits: Vec<Hit>,
    /// At least one service answered (false: offline).
    pub online: bool,
}

pub type Job = Box<dyn FnOnce() -> Option<Vec<Hit>> + Send>;

/// Looks `song` up everywhere. `early` gets what LRCLIB has when the others still have to be asked.
pub fn find(song: &Song, early: &dyn Fn(&[Hit])) -> Answer {
    let (tx, rx) = mpsc::channel::<(bool, Option<Vec<Hit>>)>();
    let run = |first: bool, jobs: Vec<Job>| -> usize {
        let n = jobs.len();
        for job in jobs {
            let tx = tx.clone();
            std::thread::spawn(move || {
                let got = std::panic::catch_unwind(std::panic::AssertUnwindSafe(job)).ok().flatten();
                let _ = tx.send((first, got));
            });
        }
        n
    };
    let start = Instant::now();
    let mut waiting_first = run(true, lrclib_jobs(song));
    let mut waiting = 0;
    let mut others = false;
    let mut hits: Vec<Hit> = Vec::new();
    let mut online = false;
    let mut good_since: Option<Instant> = None;
    loop {
        // LRCLIB has it, timed and surely this song: done. Else ask the others (also when it's slow).
        let sure = hits.iter().any(|h| (h.synced() && timing_fits(song, h) || h.instrumental) && cost(song, h).is_some_and(|c| c < 6.0));
        if sure && good_since.is_none() {
            good_since = Some(Instant::now());
        }
        if !others && !sure && (waiting_first == 0 || start.elapsed() > Duration::from_millis(2500)) {
            others = true;
            if !hits.is_empty() {
                early(&hits);
            }
            waiting += run(false, vec![youtube_job(song), kugou_job(song), netease_job(song), saavn_job(song)]);
        }
        // Good timed lyrics: a moment more for a better one, then show them.
        let grace = good_since.is_some_and(|g| g.elapsed() > Duration::from_millis(1200));
        if waiting_first + waiting == 0 || grace || start.elapsed() > Duration::from_secs(25) {
            break;
        }
        if let Ok((first, got)) = rx.recv_timeout(Duration::from_millis(200)) {
            if first {
                waiting_first -= 1;
            } else {
                waiting -= 1;
            }
            if let Some(list) = got {
                online = true;
                for h in list {
                    if cost(song, &h).is_some() && !hits.iter().any(|x| x.id == h.id) {
                        hits.push(h);
                    }
                }
            }
        }
    }
    sort(song, &mut hits);
    keep_few(song, &mut hits);
    Answer { hits, online }
}

/// The best few of each kind (language, timed or not): popular songs have dozens of the same.
fn keep_few(song: &Song, hits: &mut Vec<Hit>) {
    let mut n: std::collections::HashMap<(String, bool), usize> = Default::default();
    hits.retain(|h| {
        let k = n.entry((h.language().to_string(), h.synced() && timing_fits(song, h))).or_default();
        *k += 1;
        *k <= 3
    });
}

pub fn sort(song: &Song, hits: &mut [Hit]) {
    hits.sort_by(|a, b| cost(song, a).unwrap_or(99.0).total_cmp(&cost(song, b).unwrap_or(99.0)));
}

/// "song singer" searches, best first.
pub fn searches(song: &Song, max: usize) -> Vec<String> {
    let mut out: Vec<String> = Vec::new();
    let mut add = |q: String| {
        let q = q.trim().to_string();
        if !q.is_empty() && !out.iter().any(|x| norm(x) == norm(&q)) {
            out.push(q);
        }
    };
    let title = &song.titles[0];
    let tags: Vec<&String> = song.tags.iter().filter(|t| norm(t) != norm(title)).collect();
    if let Some(a) = song.artists.first() {
        add(format!("{title} {a}"));
        if let Some(t) = song.titles.get(1) {
            add(format!("{t} {a}"));
        }
        if let Some(film) = tags.first() {
            add(format!("{title} {film}"));
        }
    } else {
        // "Song | Film | Actor | … | Composer": the film and the composer help, the actors don't.
        if let Some(t) = tags.first() {
            add(format!("{title} {t}"));
        }
        if let Some(t) = tags.last() {
            add(format!("{title} {t}"));
        }
        add(title.clone());
        if let Some(t) = song.titles.get(1) {
            add(format!("{t} {}", tags.iter().find(|x| norm(x) != norm(t)).map_or("", |s| s.as_str())));
        }
    }
    out.truncate(max);
    out
}

fn get(url: String) -> Option<Value> {
    ask(Req { url, headers: vec![("User-Agent", concat!("Nortch/", env!("CARGO_PKG_VERSION")).into())], json: None })
}

fn ask(req: Req) -> Option<Value> {
    serde_json::from_str(&fetch(req, WAIT)?).ok()
}

fn text(v: &Value, k: &str) -> String {
    match v.get(k) {
        Some(Value::String(s)) => unescape(s.trim()),
        Some(Value::Number(n)) => n.to_string(),
        _ => String::new(),
    }
}

fn unescape(s: &str) -> String {
    s.replace("&quot;", "\"").replace("&#039;", "'").replace("&#39;", "'").replace("&apos;", "'").replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&")
}

/* LRCLIB */

pub fn lrclib_jobs(song: &Song) -> Vec<Job> {
    const API: &str = "https://lrclib.net/api";
    let mut urls: Vec<String> = Vec::new();
    let title = song.titles[0].clone();
    if let Some(a) = song.artists.first() {
        // The exact one (this also makes LRCLIB look further for a song it doesn't have yet).
        let mut u = format!("{API}/get?track_name={}&artist_name={}", enc(&title), enc(a));
        if !song.album.is_empty() {
            u += &format!("&album_name={}", enc(&song.album));
        }
        if song.dur > 1.0 {
            u += &format!("&duration={}", song.dur.round());
        }
        urls.push(u);
        for t in song.titles.iter().take(2) {
            urls.push(format!("{API}/search?track_name={}&artist_name={}", enc(t), enc(a)));
        }
    }
    for q in searches(song, 4) {
        urls.push(format!("{API}/search?q={}", enc(&q)));
    }
    urls.into_iter()
        .map(|u| {
            Box::new(move || {
                let v = get(u.clone());
                // (An unknown song is an error answer to /get, not "offline".)
                let list = match v {
                    Some(Value::Array(a)) => a,
                    Some(o) => vec![o],
                    None if u.contains("/get?") => return None,
                    None => return None,
                };
                Some(list.iter().filter_map(lrclib_hit).collect())
            }) as Job
        })
        .collect()
}

fn lrclib_hit(r: &Value) -> Option<Hit> {
    let id = r.get("id")?.as_i64()?;
    let mut h = Hit {
        id: format!("LRCLIB:{id}"),
        title: text(r, "trackName"),
        artist: text(r, "artistName"),
        album: text(r, "albumName"),
        dur: r.get("duration").and_then(Value::as_f64).unwrap_or(0.0),
        plain: text(r, "plainLyrics"),
        instrumental: r.get("instrumental").and_then(Value::as_bool).unwrap_or(false),
        ..Default::default()
    };
    // Word by word when it has that ("lyricsfile"), else line by line.
    if r.get("hasWordSync").and_then(Value::as_bool) == Some(true) {
        h.lines = parse_words(r.get("lyricsfile").and_then(Value::as_str).unwrap_or(""));
    }
    if !h.synced() {
        h.lines = parse_lrc(&text(r, "syncedLyrics"));
    }
    done(h)
}

/// Only hits that have words (or say there are none).
fn done(h: Hit) -> Option<Hit> {
    (h.synced() || !h.plain.trim().is_empty() || h.instrumental).then_some(h)
}

/* YouTube Music */

fn youtube(path: &str, client: &str, version: &str, body: Value) -> Option<Value> {
    let mut b = json!({ "context": { "client": { "clientName": client, "clientVersion": version, "hl": "en" } } });
    if let (Value::Object(b), Value::Object(more)) = (&mut b, body) {
        b.extend(more);
    }
    ask(Req {
        url: format!("https://music.youtube.com/youtubei/v1/{path}?prettyPrint=false"),
        headers: vec![("Origin", "https://music.youtube.com".into())],
        json: Some(b.to_string()),
    })
}

/// Songs called `q`. (It often answers with an empty page: ask again, a little later, up to 6 times.)
pub fn youtube_search(q: &str) -> Option<Vec<Hit>> {
    let mut answered = false;
    for i in 0..6u64 {
        std::thread::sleep(Duration::from_millis(150 * i));
        // (The params: songs only, no videos or albums.)
        let Some(v) = youtube("search", "WEB_REMIX", YT_WEB, json!({ "query": q, "params": "EgWKAQIIAWoKEAkQBRAKEAMQBA==" })) else { continue };
        answered = true;
        let songs = youtube_songs(&v);
        if !songs.is_empty() {
            return Some(songs);
        }
    }
    answered.then(Vec::new)
}

const YT_WEB: &str = "1.20261201.01.00";

pub fn youtube_job(song: &Song) -> Job {
    let song = song.clone();
    Box::new(move || {
        let mut answered = false;
        let mut out: Vec<Hit> = Vec::new();
        for q in searches(&song, 2) {
            let Some(songs) = youtube_search(&q) else { continue };
            answered = true;
            let mut found: Vec<Hit> = songs.into_iter().filter(|h| cost(&song, h).is_some() && !out.iter().any(|x| x.id == h.id)).collect();
            sort(&song, &mut found);
            for mut h in found.into_iter().take(3) {
                if youtube_lyrics(&mut h).is_some() {
                    let good = h.synced();
                    out.push(h);
                    if good {
                        return Some(out);
                    }
                }
            }
            if !out.is_empty() {
                break;
            }
        }
        answered.then_some(out)
    })
}

/// The songs in a search answer.
fn youtube_songs(v: &Value) -> Vec<Hit> {
    let mut rows = Vec::new();
    collect(v, "musicResponsiveListItemRenderer", &mut rows);
    rows.iter()
        .filter_map(|r| {
            let id = r.pointer("/playlistItemData/videoId")?.as_str()?;
            let runs = |i: usize| -> Vec<String> {
                r.pointer(&format!("/flexColumns/{i}/musicResponsiveListItemFlexColumnRenderer/text/runs"))
                    .and_then(Value::as_array)
                    .map(|a| a.iter().map(|x| text(x, "text")).collect())
                    .unwrap_or_default()
            };
            let title = runs(0).join("");
            // "Singer & Singer • Album • 3:45"
            let about = runs(1).iter().map(|s| if s == "•" || s == "&" || s == "," { format!(" {s} ") } else { s.clone() }).collect::<String>();
            let parts: Vec<&str> = about.split('•').map(str::trim).collect();
            let dur = parts.iter().rev().find_map(|p| clock(p)).unwrap_or(0.0);
            let named: Vec<&&str> = parts.iter().filter(|p| clock(p).is_none() && !p.is_empty() && **p != "Song").collect();
            Some(Hit {
                id: format!("YouTube Music:{id}"),
                title,
                artist: named.first().map(|s| s.to_string()).unwrap_or_default(),
                album: named.get(1).map(|s| s.to_string()).unwrap_or_default(),
                dur,
                ..Default::default()
            })
        })
        .collect()
}

fn clock(s: &str) -> Option<f64> {
    let p: Vec<&str> = s.trim().split(':').collect();
    if p.len() < 2 || p.len() > 3 {
        return None;
    }
    p.iter().try_fold(0.0, |t, x| x.parse::<u32>().ok().map(|n| t * 60.0 + n as f64))
}

/// Fills in a song's words: timed when there are timings.
fn youtube_lyrics(h: &mut Hit) -> Option<()> {
    let video = h.id.split_once(':')?.1.to_string();
    let next = youtube("next", "WEB_REMIX", YT_WEB, json!({ "videoId": video, "isAudioOnly": true }))?;
    let mut ids = Vec::new();
    collect(&next, "browseId", &mut ids);
    let page = ids.iter().filter_map(|v| v.as_str()).find(|s| s.starts_with("MPLYt"))?.to_string();
    if let Some(v) = youtube("browse", "ANDROID_MUSIC", "7.21.50", json!({ "browseId": page })) {
        h.lines = youtube_timed(&v);
        if h.synced() {
            return Some(());
        }
        // Words without timings.
        let mut rows = Vec::new();
        collect(&v, "lyricLine", &mut rows);
        h.plain = rows.iter().filter_map(|r| r.as_str()).collect::<Vec<_>>().join("\n").trim().to_string();
        if !h.plain.is_empty() {
            return Some(());
        }
    }
    let v = youtube("browse", "WEB_REMIX", YT_WEB, json!({ "browseId": page }))?;
    let mut shelf = Vec::new();
    collect(&v, "musicDescriptionShelfRenderer", &mut shelf);
    let words: String = shelf.first()?.pointer("/description/runs")?.as_array()?.iter().map(|r| text(r, "text")).collect::<Vec<_>>().join("");
    h.plain = words.trim().to_string();
    (!h.plain.is_empty()).then_some(())
}

fn youtube_timed(v: &Value) -> Vec<Line> {
    let mut found = Vec::new();
    collect(v, "timedLyricsData", &mut found);
    let Some(rows) = found.first().and_then(|v| v.as_array()) else { return Vec::new() };
    let ms = |r: &Value, k: &str| r.pointer(&format!("/cueRange/{k}")).and_then(|x| x.as_str().and_then(|s| s.parse::<f64>().ok()).or(x.as_f64()));
    let mut out: Vec<Line> = Vec::new();
    let mut last_end = None::<f64>;
    for r in rows {
        let Some(t) = ms(r, "startTimeMilliseconds") else { return Vec::new() };
        // A long pause between lines: the dots, not the old line.
        if let Some(e) = last_end.filter(|e| t - e > 5000.0) {
            out.push(Line { t: e, text: String::new(), ws: vec![], en: None });
        }
        let words = text(r, "lyricLine");
        out.push(Line { t, text: if words == "♪" { String::new() } else { words }, ws: vec![], en: None });
        last_end = ms(r, "endTimeMilliseconds");
    }
    out
}

/// Every value stored under `key`, anywhere in `v`.
fn collect<'a>(v: &'a Value, key: &str, out: &mut Vec<&'a Value>) {
    match v {
        Value::Object(o) => {
            for (k, x) in o {
                if k == key {
                    out.push(x);
                } else {
                    collect(x, key, out);
                }
            }
        }
        Value::Array(a) => a.iter().for_each(|x| collect(x, key, out)),
        _ => {}
    }
}

/* KuGou */

pub fn kugou_job(song: &Song) -> Job {
    let song = song.clone();
    Box::new(move || {
        let mut answered = false;
        // (It wants "Singer - Song".)
        let who = song.artists.first().or(song.tags.last()).cloned().unwrap_or_default();
        let named: Vec<String> = song.titles.iter().take(2).map(|t| if who.is_empty() { t.clone() } else { format!("{who} - {t}") }).collect();
        for q in named {
            let ms = if song.dur > 1.0 { format!("{}", (song.dur * 1000.0).round()) } else { String::new() };
            let Some(v) = get(format!("https://lyrics.kugou.com/search?ver=1&man=yes&client=mobi&hash=&keyword={}&duration={ms}", enc(&q))) else { continue };
            answered = true;
            let mut found: Vec<(Hit, String, String)> = Vec::new();
            for c in v.get("candidates").and_then(Value::as_array).into_iter().flatten() {
                let (id, key) = (text(c, "id"), text(c, "accesskey"));
                let h = Hit {
                    id: format!("KuGou:{id}"),
                    title: text(c, "song"),
                    artist: text(c, "singer"),
                    dur: c.get("duration").and_then(Value::as_f64).unwrap_or(0.0) / 1000.0,
                    ..Default::default()
                };
                if !id.is_empty() && cost(&song, &h).is_some() {
                    found.push((h, id, key));
                }
            }
            found.sort_by(|a, b| cost(&song, &a.0).unwrap_or(99.0).total_cmp(&cost(&song, &b.0).unwrap_or(99.0)));
            let mut out = Vec::new();
            for (mut h, id, key) in found.into_iter().take(2) {
                let Some(d) = get(format!("https://lyrics.kugou.com/download?ver=1&client=pc&id={}&accesskey={}&fmt=lrc&charset=utf8", enc(&id), enc(&key))) else { continue };
                use base64::Engine;
                let Ok(raw) = base64::engine::general_purpose::STANDARD.decode(text(&d, "content")) else { continue };
                h.lines = tidy_lrc(&String::from_utf8_lossy(&raw), &h.title);
                out.extend(done(h));
            }
            if !out.is_empty() {
                return Some(out);
            }
        }
        answered.then(Vec::new)
    })
}

/* NetEase */

pub fn netease_job(song: &Song) -> Job {
    let song = song.clone();
    Box::new(move || {
        let mut answered = false;
        for q in searches(&song, 2) {
            let Some(v) = get(format!("https://music.163.com/api/search/get?type=1&limit=10&offset=0&s={}", enc(&q))) else { continue };
            answered = true;
            let mut found: Vec<Hit> = Vec::new();
            for r in v.pointer("/result/songs").and_then(Value::as_array).into_iter().flatten() {
                let h = Hit {
                    id: format!("NetEase:{}", text(r, "id")),
                    title: text(r, "name"),
                    artist: r.get("artists").and_then(Value::as_array).map(|a| a.iter().map(|x| text(x, "name")).collect::<Vec<_>>().join(", ")).unwrap_or_default(),
                    album: r.pointer("/album/name").and_then(Value::as_str).unwrap_or("").into(),
                    dur: r.get("duration").and_then(Value::as_f64).unwrap_or(0.0) / 1000.0,
                    ..Default::default()
                };
                if cost(&song, &h).is_some() {
                    found.push(h);
                }
            }
            sort(&song, &mut found);
            let mut out = Vec::new();
            for mut h in found.into_iter().take(3) {
                let id = h.id.trim_start_matches("NetEase:").to_string();
                let Some(d) = get(format!("https://music.163.com/api/song/lyric?id={id}&lv=1")) else { continue };
                let lrc = d.pointer("/lrc/lyric").and_then(Value::as_str).unwrap_or("");
                h.lines = tidy_lrc(lrc, &h.title);
                if !h.synced() && !lrc.contains("纯音乐") {
                    h.plain = lrc.lines().filter(|l| !l.trim_start().starts_with('[') && !credit(l)).collect::<Vec<_>>().join("\n").trim().to_string();
                }
                out.extend(done(h));
            }
            if !out.is_empty() {
                return Some(out);
            }
        }
        answered.then(Vec::new)
    })
}

/// Timed lyrics without the credits these two put at the start ("作词 : …", "Song - Singer").
fn tidy_lrc(lrc: &str, title: &str) -> Vec<Line> {
    if lrc.contains("纯音乐") {
        return Vec::new(); // "just music, enjoy"
    }
    let lines = parse_lrc(lrc);
    let n = lines.len();
    lines
        .into_iter()
        .enumerate()
        .filter(|(i, l)| {
            let head = *i < 30 && l.t < 60_000.0;
            let name = *i < 4 && l.text.contains(" - ") && norm(&l.text).contains(&norm(&song_of(title, "", "", 0.0).titles[0]));
            !(name || (head || *i + 6 > n) && credit(&l.text))
        })
        .map(|(_, l)| l)
        .collect()
}

/// "作词 : Someone", "Produced by：Someone", rights notes.
fn credit(s: &str) -> bool {
    let s = s.trim();
    if ["著作权", "未经许可", "未经授权", "翻唱", "享有"].iter().any(|w| s.contains(w)) {
        return true;
    }
    let Some(i) = s.find([':', '：']) else { return false };
    let who = s[..i].trim().to_lowercase();
    const HAN: &[&str] = &["词", "曲", "詞", "编", "編", "制作", "製作", "混音", "母带", "母帶", "录音", "錄音", "监制", "監製", "和声", "和聲", "吉他", "贝斯", "鼓", "键盘", "弦乐", "出品", "发行", "企划", "统筹", "原唱", "演唱", "歌手", "专辑", "配唱", "钢琴", "人声"];
    const EN: &[&str] = &[
        "lyrics by", "lyrics", "lyricist", "written by", "composed by", "composer", "composers", "music by", "produced by", "producer", "producers", "arranged by", "mixed by", "mastered by", "mixing engineer",
        "mastering engineer", "recorded by", "singer", "singers", "vocals", "vocals by", "guitar", "guitars", "bass", "drums", "keyboards", "piano", "strings", "programming", "executive producer", "co-producer", "publisher", "label",
        "ofc", "op", "sp", "artist", "album", "title",
    ];
    who.chars().count() <= 24 && (EN.contains(&who.as_str()) || HAN.iter().any(|w| who.contains(w)))
}

/* JioSaavn */

pub fn saavn_job(song: &Song) -> Job {
    const API: &str = "https://www.jiosaavn.com/api.php?_format=json&_marker=0&api_version=4&ctx=web6dot0";
    let song = song.clone();
    Box::new(move || {
        let mut answered = false;
        for q in searches(&song, 2) {
            let Some(v) = get(format!("{API}&__call=search.getResults&p=1&n=10&q={}", enc(&q))) else { continue };
            answered = true;
            let mut found: Vec<Hit> = Vec::new();
            for r in v.get("results").and_then(Value::as_array).into_iter().flatten() {
                let info = r.get("more_info").cloned().unwrap_or(Value::Null);
                if text(&info, "has_lyrics") != "true" {
                    continue;
                }
                let names = |k: &str| {
                    info.pointer(&format!("/artistMap/{k}")).and_then(Value::as_array).map(|a| a.iter().map(|x| text(x, "name")).collect::<Vec<_>>().join(", ")).unwrap_or_default()
                };
                let h = Hit {
                    id: format!("JioSaavn:{}", text(r, "id")),
                    title: text(r, "title"),
                    artist: [names("primary_artists"), names("featured_artists"), names("artists")].join(", "),
                    album: text(&info, "album"),
                    dur: text(&info, "duration").parse().unwrap_or(0.0),
                    lang: named_language(&text(r, "language")).into(),
                    ..Default::default()
                };
                if cost(&song, &h).is_some() {
                    found.push(h);
                }
            }
            sort(&song, &mut found);
            for mut h in found.into_iter().take(2) {
                let id = h.id.trim_start_matches("JioSaavn:").to_string();
                let Some(d) = get(format!("{API}&__call=lyrics.getLyrics&lyrics_id={}", enc(&id))) else { continue };
                h.plain = text(&d, "lyrics").replace("<br/>", "\n").replace("<br />", "\n").replace("<br>", "\n").trim().to_string();
                if let Some(h) = done(h) {
                    return Some(vec![h]);
                }
            }
        }
        answered.then(Vec::new)
    })
}

/// Percent-encoding for a query value.
pub fn enc(s: &str) -> String {
    let mut out = String::new();
    for b in s.bytes() {
        match b {
            b'A'..=b'Z' | b'a'..=b'z' | b'0'..=b'9' | b'-' | b'_' | b'.' | b'~' => out.push(b as char),
            _ => out.push_str(&format!("%{b:02X}")),
        }
    }
    out
}

#[cfg(test)]
mod tests {
    use super::*;

    fn of(t: &str, a: &str) -> (String, Vec<String>) {
        let s = song_of(t, a, "", 0.0);
        (s.titles[0].clone(), s.artists.clone())
    }

    #[test]
    fn plain_names() {
        assert_eq!(of("Hukum (From \"Jailer\")", "Anirudh Ravichander, Super Subu"), ("Hukum".into(), vec!["Anirudh Ravichander".into(), "Super Subu".into()]));
        assert_eq!(song_of("Hukum (From \"Jailer\")", "Anirudh", "", 0.0).tags, vec!["Jailer"]);
        assert_eq!(song_of("Monica - From \"Coolie\"", "Anirudh", "", 0.0).tags, vec!["Coolie"]);
        assert_eq!(of("Let It Be - Remastered 2009", "The Beatles").0, "Let It Be");
        assert_eq!(of("Despacito feat. Justin Bieber", "Luis Fonsi").0, "Despacito");
        assert_eq!(of("Don't Stop Me Now", "Queen").0, "Don't Stop Me Now");
        assert_eq!(of("Love Song", "Sara Bareilles").0, "Love Song");
        assert_eq!(of("Hello", "Adele").0, "Hello");
        assert_eq!(of("நிலவே", "Someone").0, "நிலவே");
    }

    #[test]
    fn video_names() {
        let s = song_of("Naa Ready - Lyric Video | LEO | Thalapathy Vijay | Lokesh Kanagaraj | Anirudh Ravichander", "Sony Music South", "", 0.0);
        assert_eq!(s.titles[0], "Naa Ready");
        assert!(s.artists.is_empty() && s.video);
        assert!(s.tags.contains(&"LEO".to_string()) && s.tags.contains(&"Anirudh Ravichander".to_string()));

        let s = song_of("LEO - Naa Ready Lyric Video | Thalapathy Vijay", "Sony Music South", "", 0.0);
        assert_eq!(s.titles, vec!["Naa Ready", "LEO"]);

        assert_eq!(of("Ed Sheeran - Shape of You (Official Music Video)", "Ed Sheeran"), ("Shape of You".into(), vec!["Ed Sheeran".into()]));
        assert_eq!(of("Taylor Swift - Lover (Official)", "TaylorSwiftVEVO").0, "Lover");
        assert_eq!(of("Hukum", "Anirudh Ravichander - Topic"), ("Hukum".into(), vec!["Anirudh Ravichander".into()]));
        assert_eq!(of("IVE 아이브 'I AM' MV", "starshipTV").0, "I AM");
        assert_eq!(of("[MV] IU(아이유) _ Blueming(블루밍)", "1theK (원더케이)").0, "Blueming");
        assert_eq!(of("Billie Eilish - BIRDS OF A FEATHER (Official Music Video)", "BillieEilishVEVO"), ("BIRDS OF A FEATHER".into(), vec!["Billie Eilish".into()]));
        assert_eq!(song_of("Badass - Lyric Video (Tamil) | Leo", "Sony Music South", "", 0.0).titles, vec!["Badass"]);
        assert_eq!(of("Saiyaara Title Song | Ahaan Panday", "YRF").0, "Saiyaara");
        assert_eq!(of("Kesariya - Full Video | Brahmastra | Ranbir Kapoor | Alia Bhatt", "Sony Music India").0, "Kesariya");
    }

    fn hit(title: &str, artist: &str, dur: f64) -> Hit {
        Hit { id: "x:1".into(), title: title.into(), artist: artist.into(), dur, plain: "words".into(), ..Default::default() }
    }

    #[test]
    fn same_song_or_not() {
        let s = song_of("Hukum (From \"Jailer\")", "Anirudh Ravichander", "", 207.0);
        assert!(cost(&s, &hit("Hukum - Thalaivar Alappara", "Anirudh Ravichander, Super Subu", 207.5)).unwrap() < 3.0);
        assert!(cost(&s, &hit("Kaavaalaa", "Anirudh Ravichander", 207.0)).is_none());
        assert!(cost(&s, &hit("Hukum (Karaoke Version)", "Anirudh Ravichander", 207.0)).is_none());
        // The same name by someone else, another length.
        assert!(cost(&s, &hit("Hukum", "Another Band", 240.0)).is_none());
        // Written in Tamil, or spelled another way.
        let s = song_of("Monica", "Anirudh Ravichander", "", 215.0);
        assert!(cost(&s, &hit("மோனிகா", "Anirudh", 215.0)).is_some());
        let s = song_of("Kadhal Rojave", "A.R. Rahman", "", 300.0);
        assert!(cost(&s, &hit("Kaadhal Rojave", "A. R. Rahman", 301.0)).unwrap() < 4.0);
        // The same composer's older song with the same name, from another film.
        let s = song_of("Love Birds (From \"New Film\")", "Young Band, Old Composer", "New Film", 155.0);
        let mut h = hit("Love Birds", "Some Singer, Old Composer", 166.0);
        h.album = "Old Film".into();
        assert!(cost(&s, &h).is_none());
        h.album = "New Film".into();
        assert!(cost(&s, &h).is_some());
        let s = song_of("Raghukula Tilaka", "Bheems", "Reality", 225.0);
        assert!(cost(&s, &hit("Raghukula Tilaka Rara", "Bheems", 245.0)).is_none());
        // From a channel: the composer in the title is enough.
        let s = song_of("Naa Ready - Lyric Video | LEO | Anirudh Ravichander", "Sony Music South", "", 250.0);
        let h = hit("Naa Ready", "Anirudh Ravichander, Vijay", 243.0);
        assert!(cost(&s, &h).is_some() && timing_fits(&s, &h));
        // Nobody known: only the same length will do.
        let s = song_of("Hello", "", "", 180.0);
        assert!(cost(&s, &hit("Hello", "Adele", 295.0)).is_none());
        assert!(cost(&s, &hit("Hello", "Someone", 181.0)).is_some());
    }

    #[test]
    fn near_timings() {
        let timed = |title: &str, dur: f64| Hit { lines: (0..6).map(|i| Line { t: i as f64 * 30_000.0, text: "la".into(), ..Default::default() }).collect(), ..hit(title, "Anirudh Ravichander", dur) };
        let s = song_of("Hukum", "Anirudh Ravichander", "", 240.0);
        let h = timed("Hukum", 206.0);
        assert!(!timing_fits(&s, &h) && timing_near(&s, &h));
        assert!(!timing_near(&s, &timed("Hukum (Slowed)", 240.0)));
        assert!(!timing_near(&s, &timed("Hukum", 330.0)));
        // Lines after the end: not this one.
        assert!(!timing_near(&song_of("Hukum", "Anirudh Ravichander", "", 100.0), &h));
        assert!(!timing_near(&s, &hit("Hukum", "Anirudh Ravichander", 240.0)));
    }

    #[test]
    fn right_language() {
        let mut ta = hit("Hukum", "Anirudh Ravichander", 208.0);
        ta.plain = "நிலவே நீ எங்கே".into();
        let mut te = hit("Hukum", "Anirudh Ravichander", 207.0);
        te.plain = "ప్రేమ నీవే".into();
        let c = |s: &Song| (cost(s, &ta).unwrap(), cost(s, &te).unwrap());
        let (a, e) = c(&song_of("Hukum", "Anirudh Ravichander", "Jailer", 207.0));
        assert!(a < e);
        let (a, e) = c(&song_of("Hukum", "Anirudh Ravichander", "Jailer (Telugu)", 207.0));
        assert!(e < a);
    }

    #[test]
    fn drops_credits() {
        let l = tidy_lrc("[00:00.00]作词 : Someone\n[00:01.00]作曲 : Someone\n[00:02.00]Produced by：X\n[00:10.00]First line here\n[00:14.00]She said: stay\n[00:18.00]Third\n[00:20.00]Fourth\n[00:30.00]Fifth", "Song");
        assert_eq!(l.iter().map(|l| l.text.as_str()).collect::<Vec<_>>(), ["First line here", "She said: stay", "Third", "Fourth", "Fifth"]);
        assert!(tidy_lrc("[00:00.00]纯音乐，请欣赏", "Song").is_empty());
    }

    #[test]
    fn reads_youtube() {
        let v = json!({ "a": [{ "musicResponsiveListItemRenderer": { "playlistItemData": { "videoId": "abc" }, "flexColumns": [
            { "musicResponsiveListItemFlexColumnRenderer": { "text": { "runs": [{ "text": "Hukum" }] } } },
            { "musicResponsiveListItemFlexColumnRenderer": { "text": { "runs": [{ "text": "Anirudh Ravichander" }, { "text": " & " }, { "text": "Super Subu" }, { "text": " • " }, { "text": "Jailer" }, { "text": " • " }, { "text": "3:27" }] } } }
        ] } }] });
        let s = &youtube_songs(&v)[0];
        assert_eq!((s.title.as_str(), s.artist.contains("Super Subu"), s.album.as_str(), s.dur), ("Hukum", true, "Jailer", 207.0));
        let v = json!({ "x": { "timedLyricsData": [
            { "lyricLine": "One", "cueRange": { "startTimeMilliseconds": "1000", "endTimeMilliseconds": "2000" } },
            { "lyricLine": "Two", "cueRange": { "startTimeMilliseconds": "9000", "endTimeMilliseconds": "9900" } }
        ] } });
        assert_eq!(youtube_timed(&v).iter().map(|l| (l.t, l.text.as_str())).collect::<Vec<_>>(), [(1000.0, "One"), (2000.0, ""), (9000.0, "Two")]);
    }

    #[test]
    fn encodes() {
        assert_eq!(enc("a b&c"), "a%20b%26c");
        assert_eq!(enc("வ"), "%E0%AE%B5");
    }
}
