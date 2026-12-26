//! Lyrics in English letters, for the scripts the page doesn't convert itself (it does the
//! Indian ones, translit.js): Korean, Japanese, Chinese, Russian, Greek, Arabic, Thai…
//!
//! Korean follows how it's sung ("사랑해" → "saranghae"), Japanese is read by Windows' own
//! phonetic dictionary ("君の名は" → "kimi no na wa"), the rest letter by letter (AnyAscii).

/// Letters of a script the page converts by itself (Devanagari … Malayalam).
fn indic(c: char) -> bool {
    ('\u{900}'..='\u{D7F}').contains(&c)
}

fn hangul(c: char) -> bool {
    ('\u{AC00}'..='\u{D7A3}').contains(&c)
}

fn kana(c: char) -> bool {
    ('\u{3041}'..='\u{30FF}').contains(&c) && c != '\u{30FB}'
}

fn han(c: char) -> bool {
    ('\u{4E00}'..='\u{9FFF}').contains(&c) || ('\u{3400}'..='\u{4DBF}').contains(&c) || c == '々'
}

/// Arabic, Persian, Urdu and Hebrew write few vowels.
fn few_vowels(c: char) -> bool {
    ('\u{590}'..='\u{6FF}').contains(&c) || ('\u{750}'..='\u{77F}').contains(&c) || ('\u{FB1D}'..='\u{FEFC}').contains(&c)
}

fn latin(c: char) -> bool {
    c.is_ascii() || ('\u{C0}'..='\u{24F}').contains(&c) || ('\u{1E00}'..='\u{1EFF}').contains(&c)
}

/// True if `text` has letters this turns into English ones.
pub fn can(text: &str) -> bool {
    text.chars().any(|c| c.is_alphabetic() && !latin(c) && !indic(c))
}

/// Is this song Japanese? (Kana somewhere: its kanji are then read the Japanese way.)
pub fn is_japanese(text: &str) -> bool {
    text.chars().any(kana)
}

/// One line in English letters. `japanese`: the song is Japanese, so a line of only kanji is too.
/// None when there's nothing to convert, or it can't be done properly.
pub fn line(text: &str, japanese: bool) -> Option<String> {
    if !can(text) {
        return None;
    }
    if japanese && text.chars().any(|c| kana(c) || han(c)) {
        let read = if text.chars().any(han) { yomi(text)? } else { text.to_string() };
        return Some(tidy(&romaji(&read)));
    }
    let mut out = String::with_capacity(text.len());
    let chars: Vec<char> = text.chars().collect();
    let mut i = 0;
    while i < chars.len() {
        let c = chars[i];
        let run = |f: fn(char) -> bool| chars[i..].iter().take_while(|&&x| f(x)).count();
        if hangul(c) {
            let n = run(hangul);
            out.push_str(&korean(&chars[i..i + n]));
            i += n;
        } else if han(c) {
            let n = run(han);
            if out.chars().last().is_some_and(|p| p.is_alphanumeric()) {
                out.push(' ');
            }
            // "WoAiNi" → "wo ai ni"
            for (k, h) in chars[i..i + n].iter().enumerate() {
                if k > 0 {
                    out.push(' ');
                }
                out.push_str(&any_ascii::any_ascii_char(*h).to_lowercase());
            }
            i += n;
            if i < chars.len() && chars[i].is_alphanumeric() {
                out.push(' ');
            }
        } else if few_vowels(c) {
            let n = run(few_vowels);
            out.push_str(&semitic(&chars[i..i + n]));
            i += n;
        } else if latin(c) || indic(c) {
            out.push(c);
            i += 1;
        } else {
            out.push_str(any_ascii::any_ascii_char(c));
            i += 1;
        }
    }
    Some(tidy(&out))
}

/// One space between words, and a capital to start.
fn tidy(s: &str) -> String {
    let s = s.split_whitespace().collect::<Vec<_>>().join(" ");
    let mut out = String::with_capacity(s.len());
    let mut done = false;
    for c in s.chars() {
        if !done && c.is_alphabetic() {
            out.extend(c.to_uppercase());
            done = true;
        } else {
            out.push(c);
        }
    }
    out
}

/* ---------------- Korean ---------------- */

const INITIAL: [&str; 19] = ["g", "kk", "n", "d", "tt", "r", "m", "b", "pp", "s", "ss", "", "j", "jj", "ch", "k", "t", "p", "h"];
const VOWEL: [&str; 21] = ["a", "ae", "ya", "yae", "eo", "e", "yeo", "ye", "o", "wa", "wae", "oe", "yo", "u", "wo", "we", "wi", "yu", "eu", "ui", "i"];
/// How a syllable's last consonant sounds at the end, and what moves to the next syllable
/// when that one starts with a vowel ("음악이" → "eumagi"): (stays, moves).
const FINAL: [(&str, &str, &str); 28] = [
    ("", "", ""), ("k", "", "g"), ("k", "", "kk"), ("k", "k", "s"), ("n", "", "n"), ("n", "n", "j"), ("n", "", "n"), ("t", "", "d"),
    ("l", "", "r"), ("k", "l", "g"), ("m", "l", "m"), ("l", "l", "b"), ("l", "l", "s"), ("l", "l", "t"), ("p", "l", "p"), ("l", "", "r"),
    ("m", "", "m"), ("p", "", "b"), ("p", "p", "s"), ("t", "", "s"), ("t", "", "ss"), ("ng", "ng", ""), ("t", "", "j"), ("t", "", "ch"),
    ("k", "", "k"), ("t", "", "t"), ("p", "", "p"), ("", "", ""),
];

fn korean(word: &[char]) -> String {
    let parts: Vec<(usize, usize, usize)> = word
        .iter()
        .map(|&c| {
            let n = c as usize - 0xAC00;
            (n / 588, (n % 588) / 28, n % 28)
        })
        .collect();
    let mut out = String::new();
    let mut start: Option<&str> = None; // what the last syllable's end made of this one's start
    for (i, &(ini, vow, fin)) in parts.iter().enumerate() {
        out.push_str(start.take().unwrap_or(INITIAL[ini]));
        out.push_str(VOWEL[vow]);
        let (alone, stays, moves) = FINAL[fin];
        let Some(&(next, _, _)) = parts.get(i + 1) else {
            out.push_str(alone);
            continue;
        };
        match next {
            // Starts with a vowel: the consonant moves over.
            11 => {
                out.push_str(stays);
                start = Some(moves);
            }
            // l and n: "설날" → "seollal".
            2 if alone == "l" => {
                out.push('l');
                start = Some("l");
            }
            // k t p soften before n and m: "입니다" → "imnida".
            2 | 6 => out.push_str(match alone {
                "k" => "ng",
                "t" => "n",
                "p" => "m",
                x => x,
            }),
            // l meets n or r: "ll".
            5 if alone == "l" || alone == "n" => {
                out.push('l');
                start = Some("l");
            }
            5 if alone == "m" || alone == "ng" => {
                out.push_str(alone);
                start = Some("n");
            }
            // An h at the end makes the next one airy: "좋다" → "jota".
            _ if matches!(fin, 27 | 6 | 15) && matches!(next, 0 | 3 | 12) => {
                out.push_str(match fin {
                    6 => "n",
                    15 => "l",
                    _ => "",
                });
                start = Some(match next {
                    0 => "k",
                    3 => "t",
                    _ => "ch",
                });
            }
            _ => out.push_str(alone),
        }
    }
    out
}

/* ---------------- Japanese ---------------- */

/// Kana to English letters (spaces kept; は and へ on their own are the "wa" and "e" of grammar).
fn romaji(text: &str) -> String {
    let words: Vec<String> = text
        .split_whitespace()
        .map(|w| match w {
            "は" => "wa".into(),
            "へ" => "e".into(),
            "を" => "o".into(),
            w => kana_word(w),
        })
        .collect();
    words.join(" ")
}

fn kana_word(w: &str) -> String {
    // Katakana to hiragana, so one table does both.
    let cs: Vec<char> = w.chars().map(|c| if ('\u{30A1}'..='\u{30F6}').contains(&c) { char::from_u32(c as u32 - 0x60).unwrap_or(c) } else { c }).collect();
    let mut out = String::new();
    let mut double = false;
    let mut i = 0;
    while i < cs.len() {
        let c = cs[i];
        if c == 'っ' {
            double = true;
            i += 1;
            continue;
        }
        if c == 'ー' {
            if let Some(v) = out.chars().last().filter(|v| "aiueo".contains(*v)) {
                out.push(v);
            }
            i += 1;
            continue;
        }
        let mut r = syllable(c).map(str::to_string).unwrap_or_else(|| if kana(c) { any_ascii::any_ascii_char(c).to_string() } else { c.to_string() });
        // きゃ → kya, しゃ → sha, ふぁ → fa
        if let Some(&n) = cs.get(i + 1) {
            let small = match n {
                'ゃ' => "ya",
                'ゅ' => "yu",
                'ょ' => "yo",
                'ぁ' => "a",
                'ぃ' => "i",
                'ぅ' => "u",
                'ぇ' => "e",
                'ぉ' => "o",
                _ => "",
            };
            if !small.is_empty() && r.len() > 1 {
                r.pop();
                if small.len() == 2 {
                    r.push_str(if matches!(r.as_str(), "sh" | "ch" | "j") { &small[1..] } else { small });
                } else {
                    r.push_str(small);
                }
                i += 1;
            }
        }
        if double {
            if r.starts_with("ch") {
                out.push('t');
            } else if let Some(f) = r.chars().next().filter(|f| f.is_ascii_lowercase()) {
                out.push(f);
            }
            double = false;
        }
        out.push_str(&r);
        i += 1;
    }
    out
}

fn syllable(c: char) -> Option<&'static str> {
    const T: &[(&str, &str)] = &[
        ("あいうえお", "a i u e o"),
        ("かきくけこ", "ka ki ku ke ko"),
        ("がぎぐげご", "ga gi gu ge go"),
        ("さしすせそ", "sa shi su se so"),
        ("ざじずぜぞ", "za ji zu ze zo"),
        ("たちつてと", "ta chi tsu te to"),
        ("だぢづでど", "da ji zu de do"),
        ("なにぬねの", "na ni nu ne no"),
        ("はひふへほ", "ha hi fu he ho"),
        ("ばびぶべぼ", "ba bi bu be bo"),
        ("ぱぴぷぺぽ", "pa pi pu pe po"),
        ("まみむめも", "ma mi mu me mo"),
        ("やゆよ", "ya yu yo"),
        ("らりるれろ", "ra ri ru re ro"),
        ("わをんゔ", "wa o n vu"),
        ("ぁぃぅぇぉ", "a i u e o"),
        ("ゃゅょ", "ya yu yo"),
        ("、。「」『』！？　", ", . \" \" \" \" ! ?  "),
    ];
    T.iter().find_map(|(k, v)| k.chars().position(|x| x == c).and_then(|i| v.split(' ').nth(i)))
}

/// How a Japanese line is read, in kana with spaces between words ("君の名は" → "きみ の な は").
#[cfg(windows)]
fn yomi(text: &str) -> Option<String> {
    use windows::core::HSTRING;
    use windows::Globalization::JapanesePhoneticAnalyzer;
    use windows::Win32::System::Com::{CoInitializeEx, COINIT_APARTMENTTHREADED};
    // (It only works on a thread set up like a window's, so it gets one of its own.)
    crate::net::stay_loaded();
    let text = text.to_string();
    std::thread::spawn(move || {
        unsafe {
            let _ = CoInitializeEx(None, COINIT_APARTMENTTHREADED);
        }
        let run = || -> windows::core::Result<String> {
            let mut out = String::new();
            for w in JapanesePhoneticAnalyzer::GetWords(&HSTRING::from(text.as_str()))? {
                let shown = w.DisplayText()?.to_string();
                let read = w.YomiText()?.to_string();
                if !out.is_empty() {
                    out.push(' ');
                }
                out.push_str(if read.is_empty() { &shown } else { &read });
            }
            Ok(out)
        };
        run().ok()
    })
    .join()
    .ok()
    .flatten()
    .filter(|s| !s.is_empty() && !s.chars().any(han))
}

#[cfg(not(windows))]
fn yomi(_text: &str) -> Option<String> {
    None
}

/* ---------------- Arabic, Urdu, Hebrew ---------------- */

/// Their short vowels aren't written: an "a" goes between consonants so it can be read at all.
fn semitic(word: &[char]) -> String {
    let mut out = String::new();
    for (i, &c) in word.iter().enumerate() {
        let r = match c {
            'ا' | 'أ' | 'إ' | 'آ' | 'ى' | 'ة' | 'א' => "a",
            'ع' | 'ע' => "a",
            'و' | 'ו' => if i == 0 { "w" } else { "o" },
            'ي' | 'ی' | 'י' => if i == 0 { "y" } else { "i" },
            'ے' | 'ۓ' => "e",
            'ء' | 'ئ' | 'ؤ' => "",
            'ں' => "n",
            'خ' | 'ח' => "kh",
            'ش' | 'ש' => "sh",
            'چ' => "ch",
            'غ' => "gh",
            'ث' => "th",
            'ذ' | 'ظ' => "z",
            'ح' | 'ہ' | 'ه' | 'ھ' | 'ה' => "h",
            _ => any_ascii::any_ascii_char(c),
        };
        let vowel = |s: &str| s.starts_with(['a', 'e', 'i', 'o', 'u']);
        let clean: String = r.chars().filter(|c| c.is_ascii_alphanumeric()).flat_map(|c| c.to_lowercase()).collect();
        if clean.is_empty() {
            continue;
        }
        let after_consonant = out.chars().last().is_some_and(|p| p.is_alphabetic() && !"aeiou".contains(p));
        if after_consonant && !vowel(&clean) {
            out.push('a');
        }
        if clean == "a" && out.ends_with('a') {
            continue;
        }
        out.push_str(&clean);
    }
    out
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn korean_as_sung() {
        for (k, want) in [
            ("사랑해 널 이 느낌 이대로", "Saranghae neol i neukkim idaero"),
            ("음악이 좋다", "Eumagi jota"),
            ("감사합니다", "Gamsahamnida"),
            ("설날 신라", "Seollal silla"),
            ("강남스타일 Oppa", "Gangnamseutail Oppa"),
        ] {
            assert_eq!(line(k, false).as_deref(), Some(want));
        }
    }

    #[test]
    fn the_others() {
        assert_eq!(line("我爱你中国", false).as_deref(), Some("Wo ai ni zhong guo"));
        assert_eq!(line("Я люблю тебя", false).as_deref(), Some("Ya lyublyu tebya"));
        assert_eq!(line("انا بحبك", false).as_deref(), Some("Ana bahabak"));
        assert_eq!(line("さよなら きゃっと", true).as_deref(), Some("Sayonara kyatto"));
        assert_eq!(line("ぼく は がっこう へ", true).as_deref(), Some("Boku wa gakkou e"));
    }

    #[test]
    fn leaves_what_the_page_does() {
        assert_eq!(line("நிலவே நீ எங்கே", false), None);
        assert_eq!(line("Señorita déjà vu", false), None);
        assert_eq!(line("♪ 123 !", false), None);
    }
}
