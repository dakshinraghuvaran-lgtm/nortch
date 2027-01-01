//! Lyrics from everyone, compared (the phone app's Crowd.kt and LyricFind.compare).
//!
//! Many people wrote down the same song: one of them along with the music video, one made mistakes,
//! most copied somebody. What most of them agree on, in words and in time, is most likely right. So
//! every answer gets a share of the votes, a line that's out of time is put where the others have it,
//! and one with the right words but another timing (the Tamil letters typed for a longer video) takes
//! the time of the best.

use std::collections::HashMap;
use std::sync::mpsc;
use std::time::{Duration, Instant};

use crate::lrc::{script_of, Line};
use crate::lyric_find::{self as lf, cost, timing_fits, Hit, Job, Song};

pub struct Answer {
    /// The ones that are this song, best first.
    pub hits: Vec<Hit>,
    pub online: bool,
    /// Who it turned out to be, when only the name was known.
    pub who: Option<Song>,
}

/* ---------------- asking ---------------- */

/// Everyone is asked at the same time, and what they say is compared. `early` gets the first good
/// one as soon as it's there.
pub fn compare(song: &Song, early: &dyn Fn(&Song, &[Hit])) -> Answer {
    let good = |a: &Answer, s: &Song| a.hits.iter().any(|h| h.synced() && timing_fits(s, h));
    // Only the name is known: many songs are called "Closer", so first whose it is.
    let named = if song.artists.is_empty() { whose(song) } else { None };
    if let Some(who) = &named {
        let a = ask(who, true, early);
        if good(&a, who) {
            return Answer { who: named, ..a };
        }
    }
    let first = ask(song, true, early);
    if good(&first, song) || named.is_some() {
        return first;
    }
    // (Or what's said to be the singer is somebody else.)
    let Some(other) = whose(song) else { return first };
    let second = ask(&other, false, early);
    if good(&second, &other) {
        return Answer { who: Some(other), online: true, ..second };
    }
    let mut hits = first.hits;
    for h in second.hits {
        if !hits.iter().any(|x| x.id == h.id) {
            hits.push(h);
        }
    }
    Answer { hits, online: first.online || second.online, who: None }
}

fn ask(song: &Song, all: bool, early: &dyn Fn(&Song, &[Hit])) -> Answer {
    let (tx, rx) = mpsc::channel::<(bool, Option<Vec<Hit>>)>();
    let mut left = 0;
    let mut run = |first: bool, jobs: Vec<Job>| {
        for job in jobs {
            left += 1;
            let tx = tx.clone();
            std::thread::spawn(move || {
                let got = std::panic::catch_unwind(std::panic::AssertUnwindSafe(job)).ok().flatten();
                let _ = tx.send((first, got));
            });
        }
    };
    run(true, lf::lrclib_jobs(song));
    if all {
        run(false, vec![lf::youtube_job(song), lf::kugou_job(song), lf::netease_job(song), lf::saavn_job(song)]);
    }
    let start = Instant::now();
    let (mut hits, mut online, mut told) = (Vec::<Hit>::new(), false, false);
    while left > 0 && start.elapsed() < Duration::from_secs(if told { 9 } else { 20 }) {
        let Ok((first, got)) = rx.recv_timeout(Duration::from_millis(250)) else { continue };
        left -= 1;
        let Some(list) = got else { continue };
        online |= first || !list.is_empty();
        for h in list {
            if !hits.iter().any(|x| x.id == h.id) && cost(song, &h).is_some() {
                hits.push(h);
            }
        }
        if !told && hits.iter().any(|h| h.synced() && timing_fits(song, h) && cost(song, h).is_some_and(|c| c < 4.0)) {
            told = true;
            early(song, &sorted(song, hits.iter().map(|h| (h.clone(), 0.0)).collect()));
        }
    }
    Answer { hits: weigh(song, hits), online, who: None }
}

/// The song with this name that's as long, in YouTube Music's list: the best known one.
fn whose(song: &Song) -> Option<Song> {
    let q = lf::searches(song, 1).into_iter().next()?;
    let same = |h: &Hit| {
        lf::off(song, h).is_some_and(|d| d <= 2.5)
            && song.titles.iter().any(|a| lf::alike(a, &h.title) >= 0.8 || lf::song_of(&h.title, &h.artist, "", 0.0).titles.iter().any(|b| lf::alike(a, b) >= 0.85))
    };
    let h = lf::youtube_search(&q)?.into_iter().find(same)?;
    Some(lf::song_of(&h.title, &h.artist, &h.album, song.dur))
}

/* ---------------- comparing ---------------- */

/// What all the votes weigh against a name or length that's a little off (`cost`).
const WORTH: f64 = 8.0;

fn sorted(song: &Song, hits: Vec<(Hit, f64)>) -> Vec<Hit> {
    let mut all: Vec<(f64, Hit)> = hits.into_iter().map(|(h, sure)| (cost(song, &h).unwrap_or(99.0) - WORTH * sure, h)).collect();
    all.sort_by(|a, b| a.0.total_cmp(&b.0));
    all.into_iter().map(|(_, h)| h).collect()
}

fn has_words(l: &Line) -> bool {
    !l.text.is_empty()
}
fn script(h: &Hit) -> &'static str {
    script_of(&h.lines.iter().map(|l| l.text.as_str()).collect::<Vec<_>>().join(" "))
}
/// When each line with words starts. (KuGou's are a little late.)
fn starts(h: &Hit) -> Vec<i64> {
    let late = if h.source() == "KuGou" { 180 } else { 0 };
    h.lines.iter().filter(|l| has_words(l)).map(|l| l.t as i64 - late).collect()
}
fn official(h: &Hit) -> bool {
    h.source() == "YouTube Music"
}

fn middle(mut l: Vec<i64>) -> i64 {
    l.sort_unstable();
    l.get(l.len() / 2).copied().unwrap_or(0)
}
/// The middle of some values that don't all count the same.
fn middle_of(mut l: Vec<(i64, f64)>, half: f64) -> i64 {
    l.sort_by_key(|x| x.0);
    let mut sum = 0.0;
    for (v, w) in &l {
        sum += w;
        if sum >= half {
            return *v;
        }
    }
    l.last().map_or(0, |x| x.0)
}

/// One answer, with its copies: the same lines at the same time, but for a few.
struct Page {
    h: Hit,
    /// Which of its lines have words.
    at: Vec<usize>,
    /// When each of them starts: where most of the copies have it.
    t: Vec<i64>,
    key: Vec<String>,
    ear: Vec<Vec<char>>,
    much: usize,
    /// YouTube Music's come from who sells the songs; a copy of a copy says little.
    weight: f64,
}
impl Page {
    fn new(copies: Vec<Hit>) -> Page {
        let all: Vec<(Vec<i64>, f64)> = copies.iter().map(|c| (starts(c), if official(c) { 3.0 } else { 1.0 })).collect();
        let half = all.iter().map(|x| x.1).sum::<f64>() / 2.0;
        let weight = if copies.iter().any(official) { 3.0 } else { 1.0 } + (copies.len() as f64).ln() * 0.72;
        let h = copies.into_iter().next().unwrap_or_default();
        let at: Vec<usize> = (0..h.lines.len()).filter(|&i| has_words(&h.lines[i])).collect();
        let t = (0..at.len()).map(|i| middle_of(all.iter().map(|(t, w)| (t[i], *w)).collect(), half)).collect();
        let key = at.iter().map(|&i| lf::norm(&h.lines[i].text)).collect();
        let ear: Vec<Vec<char>> = at.iter().map(|&i| lf::sound(&h.lines[i].text).chars().take(14).collect()).collect();
        Page { much: ear.iter().map(Vec::len).sum(), h, at, t, key, ear, weight }
    }
    fn n(&self) -> usize {
        self.at.len()
    }
}

/// Answers that were copied from each other are one.
fn together(hits: Vec<Hit>) -> Vec<Page> {
    let mut groups: Vec<(Vec<i64>, &'static str, Vec<Hit>)> = Vec::new();
    for h in hits {
        let (t, s) = (starts(&h), script(&h));
        let same = |o: &[i64]| o.len() == t.len() && t.iter().zip(o).filter(|(a, b)| (*a - *b).abs() <= 120).count() as f64 >= t.len() as f64 * 0.9;
        match groups.iter_mut().find(|g| g.1 == s && same(&g.0)) {
            Some(g) => g.2.push(h),
            None => groups.push((t, s, vec![h])),
        }
    }
    groups.into_iter().map(|g| Page::new(g.2)).collect()
}

/// Lines two pages both have, in order: (line of a, line of b).
struct Pairs {
    x: Vec<usize>,
    y: Vec<usize>,
    /// How much later b's are, as a rule; how far single lines are from that; which part of the lines both have.
    off: i64,
    loose: i64,
    share: f64,
}
impl Pairs {
    /// `guess`: a's times are made up.
    fn new(a: &Page, b: &Page, far: i64, guess: bool) -> Pairs {
        let (mut x, mut y) = pair_up(a, b, |i, j| (a.t[i] - b.t[j]).abs() <= far);
        let later = |x: &[usize], y: &[usize]| x.iter().zip(y).map(|(&i, &j)| b.t[j] - a.t[i]).collect::<Vec<i64>>();
        let first = middle(later(&x, &y));
        // (A line that's sung again and again: the one at the right time.)
        if !x.is_empty() && !guess {
            (x, y) = pair_up(a, b, |i, j| (b.t[j] - a.t[i] - first).abs() <= 2500);
        }
        let d = later(&x, &y);
        let off = middle(d.clone());
        let loose = middle(d.iter().map(|v| (v - off).abs()).collect());
        let share = if x.len() < 3 { 0.0 } else { x.len() as f64 / a.n().min(b.n()).max(1) as f64 };
        Pairs { x, y, off, loose, share }
    }
}

fn pair_up(a: &Page, b: &Page, near: impl Fn(usize, usize) -> bool) -> (Vec<usize>, Vec<usize>) {
    let w = b.n() + 1;
    let mut best = vec![0.0f64; (a.n() + 1) * w];
    let mut same = vec![0.0f64; (a.n() + 1) * w];
    for i in (0..a.n()).rev() {
        for j in (0..b.n()).rev() {
            let s = if near(i, j) { alike(a, i, b, j) } else { 0.0 };
            same[i * w + j] = s;
            let both = if s > 0.0 { best[(i + 1) * w + j + 1] + s } else { 0.0 };
            best[i * w + j] = best[(i + 1) * w + j].max(best[i * w + j + 1]).max(both);
        }
    }
    let (mut x, mut y, mut i, mut j) = (Vec::new(), Vec::new(), 0, 0);
    while i < a.n() && j < b.n() {
        let (s, v) = (same[i * w + j], best[i * w + j]);
        if s > 0.0 && v == best[(i + 1) * w + j + 1] + s {
            x.push(i);
            y.push(j);
            i += 1;
            j += 1;
        } else if v == best[(i + 1) * w + j] {
            i += 1;
        } else {
            j += 1;
        }
    }
    (x, y)
}

/// The start of two lines, by letters or by sound (Tamil letters and English ones sound the same).
fn alike(a: &Page, i: usize, b: &Page, j: usize) -> f64 {
    if a.key[i] == b.key[j] {
        return if a.key[i].chars().count() > 5 { 1.0 } else { 0.6 };
    }
    let (p, q) = (&a.ear[i], &b.ear[j]);
    let n = p.len().min(q.len()).min(12);
    if n < 4 {
        return 0.0;
    }
    let d = lf::distance(&p[..n].iter().collect::<String>(), &q[..n].iter().collect::<String>()) as f64 / n as f64;
    if d <= 0.34 { 1.0 - d } else { 0.0 }
}

/// How much b speaks for a.
fn agree(p: &Pairs, b: &Page) -> f64 {
    let fall = |v: i64, over: f64| 1.0 - ((v as f64 - 150.0) / over).clamp(0.0, 1.0);
    b.weight * fall(p.off.abs(), 450.0) * fall(p.loose, 600.0) * (p.share / 0.8).min(1.0)
}

/// `hits` in the order of their votes, the lines where most have them, without copies.
pub fn weigh(song: &Song, hits: Vec<Hit>) -> Vec<Hit> {
    let (mut timed, rest): (Vec<Hit>, Vec<Hit>) = hits.into_iter().partition(|h| h.synced() && timing_fits(song, h) && cost(song, h).is_some());
    if timed.len() < 2 {
        timed.extend(rest);
        return sorted(song, timed.into_iter().map(|h| (h, 0.0)).collect());
    }
    let price = |h: &Hit| cost(song, h).unwrap_or(99.0);
    timed.sort_by(|a, b| price(a).total_cmp(&price(b)));
    let mut pages = together(timed);
    pages.truncate(16);
    let n = pages.len();
    let pairs: Vec<Vec<Option<Pairs>>> = (0..n).map(|i| (0..n).map(|j| (i != j).then(|| Pairs::new(&pages[i], &pages[j], 20_000, false))).collect()).collect();
    let all: f64 = pages.iter().map(|p| p.weight).sum();
    // (One that stops half way, or has every line twice.)
    let much = middle(pages.iter().map(|p| p.much as i64).collect()).max(1) as f64;
    let sure: Vec<f64> = (0..n)
        .map(|i| {
            let votes = (pages[i].weight + (0..n).filter_map(|j| pairs[i][j].as_ref().map(|p| agree(p, &pages[j]))).sum::<f64>()) / all;
            let part = pages[i].much as f64 / much;
            votes * if part < 0.8 { part / 0.8 } else if part > 1.5 { 1.5 / part } else { 1.0 }
        })
        .collect();
    let score = |i: usize| price(&pages[i].h) - WORTH * sure[i];
    let top = (0..n).min_by(|&a, &b| score(a).total_cmp(&score(b))).unwrap_or(0);
    let best = Page::new(vec![mend(&pages, top, &pairs[top])]);
    let mut out: Vec<(Hit, f64)> = Vec::new();
    for (i, p) in pages.iter().enumerate() {
        out.push(if i == top {
            (best.h.clone(), sure[i])
        } else {
            match follow(p, &best) {
                Some(h) => (h, sure[i].max(sure[top] * 0.9)),
                None => (p.h.clone(), sure[i]),
            }
        });
    }
    // Words without times, in other letters than all the timed ones: they can take the best's, too.
    let have: Vec<&str> = out.iter().map(|(h, _)| script(h)).collect();
    let told = rest.iter().filter(|h| !h.plain.trim().is_empty() && !h.synced() && !have.contains(&script_of(&h.plain))).take(3).find_map(|h| with_times(h, &best));
    if let Some(h) = told {
        out.push((h, sure[top] * 0.8));
    }
    for r in rest {
        if !out.iter().any(|(h, _)| h.id == r.id) {
            out.push((r, 0.0));
        }
    }
    sorted(song, out)
}

/// The one most agree with: moved to the middle of them, and single lines that are off put right.
fn mend(pages: &[Page], me: usize, pairs: &[Option<Pairs>]) -> Hit {
    let a = &pages[me];
    let with: Vec<(&Page, &Pairs)> = pages.iter().zip(pairs).filter_map(|(b, p)| p.as_ref().filter(|p| agree(p, b) > 0.0).map(|p| (b, p))).collect();
    if with.is_empty() {
        return moved(a, a.t.clone());
    }
    let mut offs: Vec<(i64, f64)> = with.iter().map(|(b, p)| (p.off, b.weight)).collect();
    offs.push((0, a.weight));
    let shift = middle_of(offs, (with.iter().map(|(b, _)| b.weight).sum::<f64>() + a.weight) / 2.0);
    let mut t: Vec<i64> = a.t.iter().map(|v| v + shift).collect();
    for (i, now) in t.iter_mut().enumerate() {
        let say: Vec<(i64, f64)> = with.iter().filter_map(|(b, p)| p.x.iter().position(|&x| x == i).map(|k| (b.t[p.y[k]] + shift - p.off, b.weight))).collect();
        let sum: f64 = say.iter().map(|s| s.1).sum();
        if say.len() < 2 || sum < 2.5 {
            continue;
        }
        let m = middle_of(say.clone(), sum / 2.0);
        // (Only when the others are of one mind.)
        if (m - *now).abs() > 350 && say.iter().filter(|s| (s.0 - m).abs() <= 250).map(|s| s.1).sum::<f64>() >= sum * 0.7 {
            *now = m;
        }
    }
    moved(a, t)
}

/// The same words with another timing: b's, when it isn't already. None when they don't have much in common.
fn follow(a: &Page, b: &Page) -> Option<Hit> {
    let p = Pairs::new(a, b, 100_000, false);
    if p.share < 0.45 || p.x.len() < 5 {
        return None;
    }
    let mut t = a.t.clone();
    if p.off.abs() <= 150 && p.loose <= 200 {
        // In time already, but for single lines.
        for (&i, &j) in p.x.iter().zip(&p.y) {
            if (b.t[j] - p.off - a.t[i]).abs() > 350 {
                t[i] = b.t[j];
            }
        }
    } else {
        for (i, now) in t.iter_mut().enumerate() {
            // As far as the nearest line both have.
            let k = (0..p.x.len()).min_by_key(|&k| p.x[k].abs_diff(i))?;
            *now = a.t[i] + b.t[p.y[k]] - a.t[p.x[k]];
        }
    }
    Some(moved(a, t))
}

/// Words without times take b's, line by line; None when too many of them aren't there.
fn with_times(h: &Hit, b: &Page) -> Option<Hit> {
    let rows: Vec<&str> = h.plain.lines().map(str::trim).filter(|l| !l.is_empty()).collect();
    let (&from, &to) = (b.t.first()?, b.t.last()?);
    if rows.len() < 5 {
        return None;
    }
    // (Made up, in the same pace: only the order matters.)
    let each = (to - from) / (rows.len() as i64 - 1);
    let lines = rows.iter().enumerate().map(|(i, r)| Line { t: (from + i as i64 * each) as f64, text: r.to_string(), ws: vec![], en: None }).collect();
    let a = Page::new(vec![Hit { lines, ..h.clone() }]);
    let p = Pairs::new(&a, b, 200_000, true);
    if (p.x.len() as f64) < a.n() as f64 * 0.6 {
        return None;
    }
    let t = (0..a.n())
        .map(|i| match p.x.binary_search(&i) {
            Ok(k) => b.t[p.y[k]],
            Err(next) => {
                let x0 = if next > 0 { p.x[next - 1] as i64 } else { -1 };
                let x1 = p.x.get(next).map_or(a.n() as i64, |&x| x as i64);
                let t0 = if next > 0 { b.t[p.y[next - 1]] } else { (b.t[p.y[0]] - 4000 * (x1 + 1)).max(0) };
                let t1 = if next < p.x.len() { b.t[p.y[next]] } else { t0 + 4000 * (x1 - x0) };
                t0 + (t1 - t0) * (i as i64 - x0) / (x1 - x0).max(1)
            }
        })
        .collect();
    Some(Hit { plain: String::new(), ..moved(&a, t) })
}

/// `a` with its lines at `t`, still one after the other; what's between them goes with the line before.
fn moved(a: &Page, mut t: Vec<i64>) -> Hit {
    for i in 1..t.len() {
        if t[i] < t[i - 1] {
            t[i] = t[i - 1] + 50;
        }
    }
    let at: HashMap<usize, i64> = a.at.iter().copied().zip(t.iter().map(|v| (*v).max(0))).collect();
    let mut by = t.first().map_or(0, |v| v - a.h.lines[a.at[0]].t as i64);
    let mut h = a.h.clone();
    for (k, l) in h.lines.iter_mut().enumerate() {
        if let Some(v) = at.get(&k) {
            by = v - l.t as i64;
        }
        if by != 0 {
            l.t = (l.t + by as f64).max(0.0);
            l.ws.iter_mut().for_each(|w| *w = (*w + by as f64).max(0.0));
        }
    }
    h.lines.sort_by(|a, b| a.t.total_cmp(&b.t));
    h
}

#[cfg(test)]
mod tests {
    use super::*;

    const ROWS: [&str; 6] = ["Paper lantern in the rain", "Carry me along the river", "Every window has a story", "Morning comes before we know it", "Hold the thread and let it wander", "Nobody can tell us where to go"];
    fn rows() -> Vec<String> {
        (0..24).map(|i| format!("{} {}", ROWS[i % 6], ["once", "twice", "again", "still"][i / 6])).collect()
    }
    fn hit(id: &str, by: i64, dur: f64, from: &[String], off: impl Fn(usize) -> i64) -> Hit {
        let lines = from.iter().enumerate().map(|(i, r)| Line { t: (10_000 + i as i64 * 7000 + by + off(i)) as f64, text: r.clone(), ws: vec![], en: None }).collect();
        Hit { id: id.into(), title: "Paper Lantern".into(), artist: "The Made Up".into(), dur, lines, ..Default::default() }
    }
    fn near(h: &Hit, far: f64) {
        for (i, l) in h.lines.iter().enumerate() {
            let want = 10_000.0 + i as f64 * 7000.0;
            assert!((l.t - want).abs() <= far, "{} line {i}: {} instead of {want}", h.id, l.t);
        }
    }
    fn of<'a>(l: &'a [Hit], id: &str) -> &'a Hit {
        l.iter().find(|h| h.id == id).expect(id)
    }

    /// The same as the phone app's SumsTest.
    #[test]
    fn most_are_right() {
        let song = lf::song_of("Paper Lantern", "The Made Up", "", 200.0);
        let all = rows();
        // One upload is 17 seconds off, and fits the length best: the others win.
        let bad = hit("LRCLIB:1", 17_000, 200.0, &all, |_| 0);
        let a = weigh(&song, vec![bad.clone(), hit("LRCLIB:2", 40, 201.0, &all, |_| 0), hit("YouTube Music:3", 0, 201.0, &all, |_| 0), hit("NetEase:4", -60, 201.0, &all, |_| 0)]);
        assert_ne!(a[0].id, "LRCLIB:1");
        near(&a[0], 60.0);
        // (The bad one has the right words: it takes the time of the best.)
        near(of(&a, "LRCLIB:1"), 100.0);
        // A single line that's out of time is put right.
        let b = weigh(&song, vec![hit("LRCLIB:2", 0, 200.0, &all, |i| if i == 9 { 1800 } else { 0 }), hit("YouTube Music:3", 30, 201.0, &all, |_| 0), hit("NetEase:4", -30, 201.0, &all, |_| 0), hit("KuGou:5", 180, 201.0, &all, |_| 0)]);
        near(of(&b, "LRCLIB:2"), 100.0);
        // Nobody to compare with: as it is.
        assert_eq!(weigh(&song, vec![bad]).len(), 1);
    }

    /// Only words, in Tamil letters: each line gets the time of the one that sounds the same.
    #[test]
    fn tamil_letters_get_times() {
        let song = lf::song_of("Paper Lantern", "The Made Up", "", 200.0);
        let tamil = ["மழை வருது மழை வருது", "குடை கொண்டு வா", "மானே உன் மாராப்பிலே", "வெயில் வருது வெயில் வருது", "நிழல் கொண்டு வா", "மன்னா உன் பேரன்பிலே"];
        let latin = ["mazhai varudhu mazhai varudhu", "kudai kondu vaa", "maane un maaraappile", "veyil varudhu veyil varudhu", "nizhal kondu vaa", "manna un peranbile"].map(String::from);
        let words = Hit { id: "JioSaavn:8".into(), title: "Paper Lantern".into(), artist: "The Made Up".into(), dur: 200.0, plain: tamil.join("\n"), ..Default::default() };
        let c = weigh(&song, vec![hit("LRCLIB:6", 0, 200.0, &latin, |_| 0), hit("NetEase:7", 20, 200.0, &latin, |_| 0), words]);
        let t = of(&c, "JioSaavn:8");
        assert_eq!(t.lines.iter().map(|l| l.text.as_str()).collect::<Vec<_>>(), tamil);
        near(t, 60.0);
    }
}
