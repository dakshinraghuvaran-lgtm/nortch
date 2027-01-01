//! A page of Spotify's, as text: a page of ours may not ask for it by itself. What's in it is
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

#[cfg(test)]
mod tests {
    #[test]
    fn only_spotify() {
        assert!(super::fine("https://open.spotify.com/embed/playlist/0000000000000000000000"));
        for no in ["http://open.spotify.com/x", "https://open.spotify.com.example.org/", "https://example.org/?https://open.spotify.com/", "https://open.spotify.com/a b", "file:///etc/passwd"] {
            assert!(!super::fine(no), "{no}");
        }
    }
}
