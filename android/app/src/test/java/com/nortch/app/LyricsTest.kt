package com.nortch.app

import com.nortch.app.lyrics.Hit
import com.nortch.app.lyrics.LLine
import com.nortch.app.lyrics.Lrc
import com.nortch.app.lyrics.LyricFind
import com.nortch.app.lyrics.LyricFind.cost
import com.nortch.app.lyrics.LyricFind.songOf
import com.nortch.app.lyrics.Lyrics
import com.nortch.app.lyrics.LyricsDoc
import com.nortch.app.lyrics.Romanize
import com.nortch.app.lyrics.Song
import com.nortch.app.lyrics.Variant
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The lyrics finder: the same checks as the Windows app's (made-up words only). */
class LyricsTest {
    private fun of(t: String, a: String) = songOf(t, a, "", 0.0).let { it.titles[0] to it.artists }
    private fun title(t: String, a: String) = of(t, a).first

    @Test fun plainNames() {
        assertEquals("Hukum" to listOf("Anirudh Ravichander", "Super Subu"), of("Hukum (From \"Jailer\")", "Anirudh Ravichander, Super Subu"))
        assertEquals(listOf("Jailer"), songOf("Hukum (From \"Jailer\")", "Anirudh", "", 0.0).tags)
        assertEquals(listOf("Coolie"), songOf("Monica - From \"Coolie\"", "Anirudh", "", 0.0).tags)
        assertEquals("Let It Be", title("Let It Be - Remastered 2009", "The Beatles"))
        assertEquals("Despacito", title("Despacito feat. Justin Bieber", "Luis Fonsi"))
        assertEquals("Don't Stop Me Now", title("Don't Stop Me Now", "Queen"))
        assertEquals("Love Song", title("Love Song", "Sara Bareilles"))
        assertEquals("Hello", title("Hello", "Adele"))
        assertEquals("நிலவே", title("நிலவே", "Someone"))
    }

    @Test fun videoNames() {
        val s = songOf("Naa Ready - Lyric Video | LEO | Thalapathy Vijay | Lokesh Kanagaraj | Anirudh Ravichander", "Sony Music South", "", 0.0)
        assertEquals("Naa Ready", s.titles[0])
        assertTrue(s.artists.isEmpty() && s.video)
        assertTrue("LEO" in s.tags && "Anirudh Ravichander" in s.tags)
        assertEquals(listOf("Naa Ready", "LEO"), songOf("LEO - Naa Ready Lyric Video | Thalapathy Vijay", "Sony Music South", "", 0.0).titles)
        assertEquals("Shape of You" to listOf("Ed Sheeran"), of("Ed Sheeran - Shape of You (Official Music Video)", "Ed Sheeran"))
        assertEquals("Lover", title("Taylor Swift - Lover (Official)", "TaylorSwiftVEVO"))
        assertEquals("Hukum" to listOf("Anirudh Ravichander"), of("Hukum", "Anirudh Ravichander - Topic"))
        assertEquals("I AM", title("IVE 아이브 'I AM' MV", "starshipTV"))
        assertEquals("Blueming", title("[MV] IU(아이유) _ Blueming(블루밍)", "1theK (원더케이)"))
        assertEquals("BIRDS OF A FEATHER" to listOf("Billie Eilish"), of("Billie Eilish - BIRDS OF A FEATHER (Official Music Video)", "BillieEilishVEVO"))
        assertEquals(listOf("Badass"), songOf("Badass - Lyric Video (Tamil) | Leo", "Sony Music South", "", 0.0).titles)
        assertEquals("Saiyaara", title("Saiyaara Title Song | Ahaan Panday", "YRF"))
        assertEquals("Kesariya", title("Kesariya - Full Video | Brahmastra | Ranbir Kapoor | Alia Bhatt", "Sony Music India"))
    }

    private fun hit(title: String, artist: String, dur: Double, album: String = "", plain: String = "words") = Hit("x:1", title, artist, album, dur, plain = plain)

    @Test fun sameSongOrNot() {
        var s = songOf("Hukum (From \"Jailer\")", "Anirudh Ravichander", "", 207.0)
        assertTrue(cost(s, hit("Hukum - Thalaivar Alappara", "Anirudh Ravichander, Super Subu", 207.5))!! < 3)
        assertNull(cost(s, hit("Kaavaalaa", "Anirudh Ravichander", 207.0)))
        assertNull(cost(s, hit("Hukum (Karaoke Version)", "Anirudh Ravichander", 207.0)))
        assertNull(cost(s, hit("Hukum", "Another Band", 240.0)))
        assertNotNull(cost(songOf("Monica", "Anirudh Ravichander", "", 215.0), hit("மோனிகா", "Anirudh", 215.0)))
        assertTrue(cost(songOf("Kadhal Rojave", "A.R. Rahman", "", 300.0), hit("Kaadhal Rojave", "A. R. Rahman", 301.0))!! < 4)
        // The same composer's older song with the same name, from another film.
        s = songOf("Love Birds (From \"New Film\")", "Young Band, Old Composer", "New Film", 155.0)
        assertNull(cost(s, hit("Love Birds", "Some Singer, Old Composer", 166.0, "Old Film")))
        assertNotNull(cost(s, hit("Love Birds", "Some Singer, Old Composer", 166.0, "New Film")))
        assertNull(cost(songOf("Raghukula Tilaka", "Bheems", "Reality", 225.0), hit("Raghukula Tilaka Rara", "Bheems", 245.0)))
        // From a channel: the composer in the title is enough.
        s = songOf("Naa Ready - Lyric Video | LEO | Anirudh Ravichander", "Sony Music South", "", 250.0)
        val h = hit("Naa Ready", "Anirudh Ravichander, Vijay", 243.0)
        assertTrue(cost(s, h) != null && LyricFind.timingFits(s, h))
        // Nobody known: only the same length will do.
        s = songOf("Hello", "", "", 180.0)
        assertNull(cost(s, hit("Hello", "Adele", 295.0)))
        assertNotNull(cost(s, hit("Hello", "Someone", 181.0)))
    }

    @Test fun rightLanguage() {
        val ta = hit("Hukum", "Anirudh Ravichander", 208.0, plain = "நிலவே நீ எங்கே")
        val te = hit("Hukum", "Anirudh Ravichander", 207.0, plain = "ప్రేమ నీవే")
        fun tamilFirst(s: Song) = cost(s, ta)!! < cost(s, te)!!
        assertTrue(tamilFirst(songOf("Hukum", "Anirudh Ravichander", "Jailer", 207.0)))
        assertTrue(!tamilFirst(songOf("Hukum", "Anirudh Ravichander", "Jailer (Telugu)", 207.0)))
    }

    @Test fun dropsCredits() {
        val l = LyricFind.tidyLrc("[00:00.00]作词 : Someone\n[00:01.00]作曲 : Someone\n[00:02.00]Produced by：X\n[00:10.00]First line here\n[00:14.00]She said: stay\n[00:18.00]Third\n[00:20.00]Fourth\n[00:30.00]Fifth", "Song")
        assertEquals(listOf("First line here", "She said: stay", "Third", "Fourth", "Fifth"), l.map { it.text })
        assertTrue(LyricFind.tidyLrc("[00:00.00]纯音乐，请欣赏", "Song").isEmpty())
    }

    @Test fun readsYouTube() {
        fun col(vararg t: String) = """{"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[${t.joinToString(",") { "{\"text\":\"$it\"}" }}]}}}"""
        val s = LyricFind.ytSongs(JSONObject("""{"a":[{"musicResponsiveListItemRenderer":{"playlistItemData":{"videoId":"abc"},"flexColumns":[${col("Hukum")},${col("Anirudh Ravichander", " & ", "Super Subu", " • ", "Jailer", " • ", "3:27")}]}}]}"""))[0]
        assertEquals(listOf("Hukum", "Anirudh Ravichander & Super Subu", "Jailer", 207.0), listOf(s.title, s.artist, s.album, s.dur))
        fun line(w: String, a: Int, b: Int) = """{"lyricLine":"$w","cueRange":{"startTimeMilliseconds":"$a","endTimeMilliseconds":"$b"}}"""
        assertEquals(listOf(1000L to "One", 2000L to "", 9000L to "Two"), LyricFind.ytTimed(JSONObject("""{"x":{"timedLyricsData":[${line("One", 1000, 2000)},${line("Two", 9000, 9900)}]}}""")).map { it.t to it.text })
    }

    @Test fun readsTimedText() {
        val l = Lrc.parse("[ar:Someone]\n[00:12.50] வணக்கம்\n[00:15.00][01:15.00] Hola <00:15.20>amigo\n[00:20.00]\n")
        assertEquals(listOf(12_500L to "வணக்கம்", 15_000L to "Hola amigo", 20_000L to "", 75_000L to "Hola amigo"), l.map { it.t to it.text })
        assertEquals(9_500L, Lrc.parse("[offset:500]\n[00:10.00]Hi")[0].t)
    }

    @Test fun readsWordTimings() {
        val f = "version: '1.0'\nmetadata:\n  title: X\nlines:\n- text: Hold on to me\n  start_ms: 1000\n  end_ms: 2500\n  words:\n  - text: 'Hold '\n    start_ms: 1000\n  - text: 'on '\n    start_ms: 1400\n  - text: to\n    start_ms: 1800\n  - text: me\n    start_ms: 2000\n" +
            "- text: \"It's a sun\\\"rise\"\n  start_ms: 9000\n  end_ms: 9900\n  words:\n  - text: 'It''s '\n    start_ms: 9000\n  - text: a\n    start_ms: 9200\n  - text: sun\n    start_ms: 9300\n  - text: '\"rise'\n    start_ms: 9500\nplain: |-\n  Hold on\n"
        val l = Lrc.parseWords(f)
        assertEquals(listOf("Hold on to me", "", "It's a sun\"rise"), l.map { it.text })
        assertEquals(listOf(1000L, 1400L, 1800L, 2000L), l[0].ws)
        assertEquals(listOf(9000L, 9200L, 9300L), l[2].ws) // sun"rise is one word in two pieces
        assertTrue(Lrc.parseWords("lines:\n- text: Hi there\n  start_ms: 5\n").isEmpty())
    }

    @Test fun languages() {
        assertEquals(listOf("ta", "te", "hi", ""), listOf("நிலவே", "ప్రేమ", "प्यार", "love").map(Lrc::languageOf))
        assertEquals("native", Lrc.scriptOf("Hey baby உன்னோடு வாழ்ந்தால் போதும்"))
        assertEquals("latin", Lrc.scriptOf("Bajo las estrellas, bailamos sin parar"))
    }

    @Test fun englishLetters() {
        for ((k, want) in listOf(
            "사랑해 널 이 느낌 이대로" to "Saranghae neol i neukkim idaero", "음악이 좋다" to "Eumagi jota", "감사합니다" to "Gamsahamnida",
            "설날 신라" to "Seollal silla", "강남스타일 Oppa" to "Gangnamseutail Oppa", "我爱你中国" to "Wo ai ni zhong guo",
            "Я люблю тебя" to "Ya lyublyu tebya", "انا بحبك" to "Ana bahabak",
        )) assertEquals(want, Romanize.line(k, false))
        assertEquals("Sayonara kyatto", Romanize.line("さよなら きゃっと", true))
        assertEquals("Boku wa gakkou e", Romanize.line("ぼく は がっこう へ", true))
        // Kanji: nothing on the phone knows how they're read, so the line stays as it is.
        assertNull(Romanize.line("君の名は", true))
        for (s in listOf("நிலவே நீ எங்கே", "Señorita déjà vu", "♪ 123 !")) assertNull(Romanize.line(s, false))
    }

    private fun shown(script: String, vararg v: Variant) = Lyrics.view(LyricsDoc("k", "found", v.toList()), script)!!

    @Test fun lettersToShow() {
        val ta = Variant("native", true, listOf(LLine(0, "நிலவே நீ எங்கே")), "")
        val tanglish = Variant("latin", true, listOf(LLine(0, "Nilave nee enge")), "")
        val ko = Variant("native", true, listOf(LLine(0, "감사합니다", en = "Gamsahamnida")), "")
        val hi = Variant("native", true, listOf(LLine(0, "प्यार")), "")
        // Automatic: Tamil stays Tamil, the others become English letters.
        assertEquals("நிலவே நீ எங்கே", shown("auto", tanglish, ta).lines[0].text)
        assertEquals("Nilave nee enge", shown("latin", tanglish, ta).lines[0].text)
        assertEquals("Gamsahamnida", shown("auto", ko).lines[0].text)
        assertEquals("감사합니다", shown("native", ko).lines[0].text)
        assertEquals("Gamsahamnida", shown("both", ko).lines[0].sub)
        assertTrue(shown("auto", hi).lines[0].text.all { it < '\u0080' })
        assertEquals("Gamsahamnida\nhello", shown("auto", Variant("native", false, emptyList(), "감사합니다\nhello", "Gamsahamnida\nhello")).plain)
    }

    @Test fun keptOnThePhone() {
        val h = Hit("LRCLIB:7", "A", "B", "C", 12.5, listOf(LLine(5, "hi you", listOf(5, 9)), LLine(9, "")), "p", false, "ta")
        assertEquals(h, Hit.of(JSONObject(h.toJson().toString())))
    }
}
