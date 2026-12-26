#![allow(dead_code)]
#[path = "../../src/lrc.rs"]
mod lrc;
#[path = "../../src/lyric_find.rs"]
mod lyric_find;
#[path = "../../src/net.rs"]
mod net;
#[path = "../../src/romanize.rs"]
mod romanize;

const SONGS: [(&str, &str, f64); 4] = [
    ("Hukum (From \"Jailer\")", "Anirudh Ravichander", 207.0),
    ("COOLIE - Monica Lyric Video | Superstar Rajinikanth | Sun Pictures | Anirudh", "Sun TV", 0.0),
    ("BTS (방탄소년단) 'Dynamite' Official MV", "HYBE LABELS", 223.0),
    ("Shape of You", "Ed Sheeran", 233.0),
];

fn look((title, artist, seconds): (&str, &str, f64)) {
    let song = lyric_find::song_of(title, artist, "", seconds);
    let found = lyric_find::find(&song, &|_| {});
    let timed = found.hits.iter().filter(|h| h.synced()).count();
    println!("{} | online {} | {} found, {timed} timed, from {}", song.titles[0], found.online, found.hits.len(), found.hits.first().map_or("-", |h| h.source()));
}

/// Finding nothing (a service that's down) is fine here. A crash isn't: it ends the build before
/// anything is published. So this goes the way the app does: song after song, with quiet
/// moments in between where every request has ended, several at once, Japanese in between.
fn main() {
    for round in 1..=3 {
        println!("round {round}");
        // (On Windows, Japanese is read by Windows' own dictionary.)
        println!("japanese: {:?}", romanize::line("君の名は", true));
        println!("korean: {:?}", romanize::line("감사합니다", false));
        SONGS.into_iter().for_each(look);
        // Each kind of request: GET, and POST with a body and headers.
        let post = net::Req { url: "https://music.youtube.com/youtubei/v1/search?prettyPrint=false".into(), headers: vec![("Origin", "https://music.youtube.com".into())], json: Some(r#"{"context":{"client":{"clientName":"WEB_REMIX","clientVersion":"1.20261201.01.00"}},"query":"Shape of You"}"#.into()) };
        println!("youtube answered: {:?} characters", net::fetch(post, std::time::Duration::from_secs(9)).map(|s| s.len()));
        println!("plain get: {:?} characters", net::get_text("https://lrclib.net/api/search?q=hello", std::time::Duration::from_secs(9)).map(|s| s.len()));
        // Skipping through songs: all at the same time.
        let all: Vec<_> = SONGS.into_iter().map(|s| std::thread::spawn(move || look(s))).collect();
        all.into_iter().for_each(|t| t.join().expect("a look-up stopped"));
        // Every request ends (they take 9 seconds at most).
        std::thread::sleep(std::time::Duration::from_secs(12));
    }
    println!("all rounds done");
}
