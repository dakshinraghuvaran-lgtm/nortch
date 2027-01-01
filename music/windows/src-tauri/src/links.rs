//! A page of Spotify's or YouTube Music's, as text: a page of ours may not ask for it by itself. What's in it is
//! read in src/lib/link.js. (Only names of songs are; the music comes from our cloud.)

use std::time::Duration;

use crate::net::{fetch, Req};

/// Only these. (The short ones lead to the first.)
const HOSTS: [&str; 4] = ["https://open.spotify.com/", "https://spotify.link/", "https://spotify.app.link/", "https://spoti.fi/"];
fn fine(url: &str) -> bool {
    HOSTS.iter().any(|h| url.starts_with(h)) && url.len() < 400 && url.bytes().all(|b| b.is_ascii_graphic() && !b"\"<>\\^`{|}".contains(&b))
}

#[tauri::command(async)]
pub fn spotify(url: String) -> Result<String, String> {
    if !fine(&url) {
        return Err("not a link of Spotify's".into());
    }
    let headers = vec![("User-Agent", "Mozilla/5.0".to_string()), ("Accept", "text/html".to_string())];
    // (Gone or private: the page still says so itself, in the one that's meant for other sites.)
    fetch(Req { url, headers, json: None }, Duration::from_secs(20)).ok_or_else(|| "no answer".into())
}

/// What's in a playlist on YouTube Music (`list`), the rest of a long one (`more`), or what one song is called (`song`).
#[tauri::command(async)]
pub fn tube(list: Option<String>, more: Option<String>, song: Option<String>) -> Result<String, String> {
    let req = ask(list, more, song).ok_or("not a playlist of YouTube's")?;
    fetch(req, Duration::from_secs(20)).ok_or_else(|| "no answer".into())
}
/// Only letters, numbers and what's between them in a name of YouTube's.
fn plain(s: &str, most: usize) -> bool {
    !s.is_empty() && s.len() <= most && s.bytes().all(|b| b.is_ascii_alphanumeric() || b"-_%=".contains(&b))
}
fn ask(list: Option<String>, more: Option<String>, song: Option<String>) -> Option<Req> {
    if let Some(id) = song {
        return (id.len() == 11 && plain(&id, 11)).then(|| Req { url: format!("https://www.youtube.com/oembed?format=json&url=https%3A%2F%2Fwww.youtube.com%2Fwatch%3Fv%3D{id}"), ..Req::default() });
    }
    let (key, what) = match (list, more) {
        (Some(id), _) if plain(&id, 90) => ("browseId", format!("VL{id}")),
        (_, Some(next)) if plain(&next, 6000) => ("continuation", next),
        _ => return None,
    };
    let body = serde_json::json!({ key: what, "context": { "client": { "clientName": "WEB_REMIX", "clientVersion": "1.20261201.01.00", "hl": "en" } } });
    Some(Req { url: "https://music.youtube.com/youtubei/v1/browse?prettyPrint=false".into(), headers: vec![("Origin", "https://music.youtube.com".to_string()), ("User-Agent", "three4".to_string())], json: Some(body.to_string()) })
}

#[cfg(test)]
mod tests {
    #[test]
    fn only_spotify() {
        assert!(super::fine("https://open.spotify.com/embed/playlist/0000000000000000000000"));
        for no in ["http://open.spotify.com/x", "https://open.spotify.com.example.org/", "https://example.org/?https://open.spotify.com/", "https://open.spotify.com/a b", "file:///etc/passwd"] {
            assert!(!super::fine(no), "{no}");
        }
    }
    #[test]
    fn only_youtube() {
        let s = |x: &str| Some(x.to_string());
        let r = super::ask(s("PLabc-_123"), None, None).unwrap();
        assert!(r.url.starts_with("https://music.youtube.com/") && r.json.unwrap().contains("\"browseId\":\"VLPLabc-_123\""));
        assert!(super::ask(None, s("4qmF_%3D%3D"), None).unwrap().json.unwrap().contains("\"continuation\""));
        assert!(super::ask(None, None, s("aB3-_6789xY")).unwrap().url.ends_with("v%3DaB3-_6789xY"));
        assert!(super::ask(s("a&b"), None, None).is_none() && super::ask(None, None, s("too short")).is_none() && super::ask(None, None, None).is_none());
    }
}
