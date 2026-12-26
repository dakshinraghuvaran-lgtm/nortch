//! Timed lyrics text (LRC) → lines.

use serde::{Deserialize, Serialize};

#[derive(Clone, Debug, Default, Serialize, Deserialize, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct Line {
    /// When the line starts, in ms from the start of the song.
    pub t: f64,
    pub text: String,
    /// When each word starts (ms), for word-timed lyrics; empty for most songs.
    #[serde(default, skip_serializing_if = "Vec::is_empty")]
    pub ws: Vec<f64>,
    /// The line in English letters, for scripts the page can't convert itself (Korean,
    /// Japanese, Russian…; it does Tamil, Hindi… on its own).
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub en: Option<String>,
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
    // [offset:+500] = everything half a second earlier.
    let mut offset = 0.0;
    for raw in src.lines() {
        let mut rest = raw.trim();
        let mut stamps = Vec::new();
        while let Some(stripped) = rest.strip_prefix('[') {
            let Some(end) = stripped.find(']') else { break };
            let tag = &stripped[..end];
            rest = stripped[end + 1..].trim_start();
            if let Some(t) = stamp(tag) {
                stamps.push(t);
            } else if let Some(ms) = tag.strip_prefix("offset:").and_then(|x| x.trim().parse::<f64>().ok()) {
                offset = ms;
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
            out.push(Line { t, text: text.clone(), ws: ws.clone(), en: None });
        }
    }
    if offset != 0.0 {
        for l in &mut out {
            l.t = (l.t - offset).max(0.0);
            l.ws.iter_mut().for_each(|w| *w = (*w - offset).max(0.0));
        }
    }
    out.sort_by(|a: &Line, b| a.t.total_cmp(&b.t));
    out
}

/// LRCLIB's "lyricsfile" (YAML): lines with the moment each word is sung. Empty when it has
/// no word timings, or anything in it isn't as expected.
pub fn parse_words(file: &str) -> Vec<Line> {
    fn scalar(s: &str) -> Option<String> {
        let s = s.trim_start();
        match s.chars().next() {
            None => Some(String::new()),
            Some('"') => serde_json::from_str(s.trim_end()).ok(),
            Some('\'') => {
                let s = s.trim_end();
                (s.len() > 1 && s.ends_with('\'')).then(|| s[1..s.len() - 1].replace("''", "'"))
            }
            Some('|' | '>') if s.len() < 4 => None,
            _ => Some(s.to_string()),
        }
    }
    struct Row {
        t: Option<f64>,
        end: Option<f64>,
        text: String,
        parts: Vec<(String, f64)>,
    }
    let mut rows: Vec<Row> = Vec::new();
    let mut inside = false;
    for l in file.lines() {
        if !l.starts_with([' ', '-']) {
            if inside && !l.is_empty() {
                break;
            }
            inside |= l.trim_end() == "lines:";
            continue;
        }
        if !inside {
            continue;
        }
        let num = |s: &str| s.trim().parse::<f64>().ok();
        if let Some(x) = l.strip_prefix("- text:") {
            let Some(text) = scalar(x) else { return Vec::new() };
            rows.push(Row { t: None, end: None, text, parts: Vec::new() });
            continue;
        }
        let Some(row) = rows.last_mut() else { return Vec::new() };
        if let Some(x) = l.strip_prefix("  - text:") {
            let Some(text) = scalar(x) else { return Vec::new() };
            row.parts.push((text, f64::NAN));
        } else if let Some(x) = l.strip_prefix("    start_ms:") {
            if let (Some(p), Some(t)) = (row.parts.last_mut(), num(x)) {
                p.1 = t;
            }
        } else if let Some(x) = l.strip_prefix("  start_ms:") {
            row.t = num(x);
        } else if let Some(x) = l.strip_prefix("  end_ms:") {
            row.end = num(x);
        } else if l.contains("text:") || !l.contains(':') {
            return Vec::new(); // a wrapped line: not something we can read safely
        }
    }
    if !rows.iter().any(|r| r.parts.len() > 1) {
        return Vec::new();
    }
    let mut out: Vec<Line> = Vec::new();
    let mut last_end: Option<f64> = None;
    for r in rows {
        let Some(t) = r.t else { return Vec::new() };
        if let Some(e) = last_end.filter(|e| t - e > 5000.0) {
            out.push(Line { t: e, ..Default::default() });
        }
        last_end = r.end;
        let text = r.text.trim().to_string();
        // Where each piece starts in the line (a word can come in several pieces).
        let mut at = 0;
        let mut starts: Vec<(usize, f64)> = Vec::new();
        for (p, t) in &r.parts {
            let p = p.trim();
            if let Some(i) = text[at..].find(p).filter(|_| !p.is_empty() && !t.is_nan()) {
                starts.push((at + i, *t));
                at += i + p.len();
            }
        }
        let mut ws = Vec::new();
        let mut from = 0;
        for w in text.split_whitespace() {
            let a = from + text[from..].find(w).unwrap_or(0);
            from = a + w.len();
            if let Some((_, t)) = starts.iter().find(|(s, _)| (a..from).contains(s)).or(starts.iter().rev().find(|(s, _)| *s < a)) {
                ws.push(*t);
            }
        }
        if ws.len() != text.split_whitespace().count() || starts.len() < 2 && ws.len() > 1 {
            ws.clear();
        }
        out.push(Line { t, text, ws, en: None });
    }
    out
}

/// The language of a text, as far as its letters tell ("" for English letters).
pub fn language_of(text: &str) -> &'static str {
    const L: [(&str, char, char); 13] = [
        ("ta", '\u{B80}', '\u{BFF}'), ("te", '\u{C00}', '\u{C7F}'), ("kn", '\u{C80}', '\u{CFF}'), ("ml", '\u{D00}', '\u{D7F}'), ("hi", '\u{900}', '\u{97F}'),
        ("bn", '\u{980}', '\u{9FF}'), ("pa", '\u{A00}', '\u{A7F}'), ("gu", '\u{A80}', '\u{AFF}'), ("ko", '\u{AC00}', '\u{D7A3}'), ("ja", '\u{3041}', '\u{30FF}'),
        ("zh", '\u{4E00}', '\u{9FFF}'), ("ar", '\u{600}', '\u{6FF}'), ("ru", '\u{400}', '\u{4FF}'),
    ];
    let mut n = [0usize; 13];
    for c in text.chars() {
        if let Some(i) = L.iter().position(|(_, a, b)| (*a..=*b).contains(&c)) {
            n[i] += 1;
        }
    }
    let (i, most) = n.iter().enumerate().max_by_key(|(_, k)| **k).map_or((0, 0), |(i, k)| (i, *k));
    if most == 0 || script_of(text) == "latin" {
        ""
    } else {
        L[i].0
    }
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

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn parses_lrc() {
        let l = parse_lrc("[ar:Someone]\n[00:12.50] வணக்கம்\n[00:15.00][01:15.00] Hola <00:15.20>amigo\n[00:20.00]\n");
        assert_eq!(l.len(), 4);
        assert_eq!(l[0], Line { t: 12_500.0, text: "வணக்கம்".into(), ws: vec![], en: None });
        assert_eq!(l[1].text, "Hola amigo");
        assert_eq!(l[2].text, "");
        assert_eq!(l[3].t, 75_000.0);
        assert_eq!(parse_lrc("[offset:500]\n[00:10.00]Hi")[0].t, 9_500.0);
    }

    #[test]
    fn reads_word_timings() {
        let f = "version: '1.0'\nmetadata:\n  title: X\nlines:\n- text: Hold on to me\n  start_ms: 1000\n  end_ms: 2500\n  words:\n  - text: 'Hold '\n    start_ms: 1000\n  - text: 'on '\n    start_ms: 1400\n  - text: to\n    start_ms: 1800\n  - text: me\n    start_ms: 2000\n- text: \"It's a sun\\\"rise\"\n  start_ms: 9000\n  end_ms: 9900\n  words:\n  - text: 'It''s '\n    start_ms: 9000\n  - text: a\n    start_ms: 9200\n  - text: sun\n    start_ms: 9300\n  - text: '\"rise'\n    start_ms: 9500\nplain: |-\n  Hold on\n";
        let l = parse_words(f);
        assert_eq!(l.iter().map(|l| l.text.as_str()).collect::<Vec<_>>(), ["Hold on to me", "", "It's a sun\"rise"]);
        assert_eq!(l[0].ws, vec![1000.0, 1400.0, 1800.0, 2000.0]);
        assert_eq!(l[2].ws, vec![9000.0, 9200.0, 9300.0]); // "sun\"rise" is one word in two pieces
        assert!(parse_words("lines:\n- text: Hi there\n  start_ms: 5\n").is_empty());
    }

    #[test]
    fn tells_languages_apart() {
        assert_eq!((language_of("நிலவே"), language_of("ప్రేమ"), language_of("प्यार"), language_of("love")), ("ta", "te", "hi", ""));
    }

    #[test]
    fn tells_scripts_apart() {
        assert_eq!(script_of("Nilave nee enge"), "latin");
        assert_eq!(script_of("நிலவே நீ எங்கே"), "native");
        assert_eq!(script_of("Hey baby உன்னோடு வாழ்ந்தால் போதும்"), "native");
        assert_eq!(script_of("Bajo las estrellas, bailamos sin parar"), "latin");
    }
}
