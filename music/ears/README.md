# How three4 puts lyrics on the voice

Lyrics from the internet are timed for somebody else's file. So three4 listens to the file that plays:

1. A tiny listener (28,937 numbers, 30 KB) hears, 50 times a second, if somebody sings, if a word begins and
   what kind of sound it is (a, e/i, o/u, s/sh, p/t/k, m/n/l/r, h/f).
2. All lines move together to where they fit best, then each line and each word goes to where it's sung. What the
   letters of a word sound like is known for Latin, Cyrillic and the Indian scripts (Tamil too).
3. Lines that were timed well already hardly move. Lines moved by hand ("Too early", "Too late") stay where they were put.

The sums are in `windows/src/lib/hear.js` and `android/.../play/Hear.kt`; both are checked with `cloud/ears-check.json`.

## How well it does

79 songs (English, German, French, Spanish) with every word timed by hand. Each song was tried with a listener that
had never heard it. The lines went in about 0.1 s off, like the ones on the internet:

| | before | after |
| --- | --- | --- |
| words, the one in the middle | 0.48 s off | 0.05 s off |
| words within 0.3 s | 40 % | 84 % |
| lines within 0.5 s | 100 % | 100 % |
| lines within 0.5 s, file 3 to 12 s longer than theirs (63 songs) | 0 % | 98 % |

Words without any times land within a second in 3 of 4 lines; they only move when the listener is rather sure.
Times that were already very good (0.04 s off) got worse by more than 0.05 s in 5 of 79 songs.
Not measured: Tamil and other languages that aren't in those songs (the listener only knows kinds of sound, not languages).

## Teaching it again

The songs and their times are [JamendoLyrics](https://github.com/f90/jamendolyrics) (times: MIT licence; songs: Creative
Commons, each by its own artist). They aren't in here. With `numpy`, `jax`, `optax` and `ffmpeg`:

    export SONGS=/path/to/jamendolyrics; mkdir f
    python feat.py 0 1                  # what's heard in every song
    python train2.py all 4500 all.pkl   # (0, 1, 2 or 3 instead of "all": leaves every fourth song out, to test on)
    python pack.py all.pkl hear.bin     # goes to windows/src/lib/ and android/app/src/main/res/raw/
