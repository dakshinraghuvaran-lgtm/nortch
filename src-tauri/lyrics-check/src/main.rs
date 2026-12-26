#![allow(dead_code)]
#[path = "../../src/lrc.rs"]
mod lrc;
#[path = "../../src/lyric_find.rs"]
mod lyric_find;
#[path = "../../src/net.rs"]
mod net;
#[path = "../../src/romanize.rs"]
mod romanize;

fn main() {
    // (On Windows, Japanese is read by Windows' own dictionary.)
    println!("japanese: {:?}", romanize::line("君の名は", true));
    println!("korean: {:?}", romanize::line("감사합니다", false));
    for (title, artist, seconds) in [
        ("Hukum (From \"Jailer\")", "Anirudh Ravichander", 207.0),
        ("COOLIE - Monica Lyric Video | Superstar Rajinikanth | Sun Pictures | Anirudh", "Sun TV", 0.0),
        ("BTS (방탄소년단) 'Dynamite' Official MV", "HYBE LABELS", 223.0),
        ("Shape of You", "Ed Sheeran", 233.0),
    ] {
        let song = lyric_find::song_of(title, artist, "", seconds);
        let found = lyric_find::find(&song, &|_| {});
        println!("{} | online {} | {:?}", song.titles[0], found.online, found.hits.iter().map(|h| format!("{} lines {} words {}", h.source(), h.lines.len(), h.lines.iter().filter(|l| !l.ws.is_empty()).count())).collect::<Vec<_>>());
    }
    // Each kind of request: GET, and POST with a body and headers.
    let post = net::Req { url: "https://music.youtube.com/youtubei/v1/search?prettyPrint=false".into(), headers: vec![("Origin", "https://music.youtube.com".into())], json: Some(r#"{"context":{"client":{"clientName":"WEB_REMIX","clientVersion":"1.20261201.01.00"}},"query":"Shape of You"}"#.into()) };
    println!("youtube answered: {:?} characters", net::fetch(post, std::time::Duration::from_secs(9)).map(|s| s.len()));
}
