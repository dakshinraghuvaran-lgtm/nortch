package com.nortch.app

import com.nortch.app.lyrics.Hit
import com.nortch.app.lyrics.LLine
import com.nortch.app.lyrics.LyricFind
import com.nortch.app.lyrics.LyricFind.songOf
import com.nortch.app.lyrics.Lyrics
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicInteger

/** Players often give the wrong length first (the last song's, or an ad's): the timings must survive that. */
class LyricsLengthTest {
    private val asked = AtomicInteger()
    private var timed = true
    private val dir = File(System.getProperty("java.io.tmpdir"), "nortch-lyrics-${System.nanoTime()}").apply { mkdirs() }

    private fun words(t: String) = Hit("JioSaavn:1", t, "Some Singer", "", 0.0, plain = "la la\nla")
    private fun lines(t: String, dur: Double = 207.0) = Hit("LRCLIB:1", t, "Some Singer", "", dur, (0..6).map { LLine(it * 28_000L, "la") })

    @Before fun start() {
        Lyrics::class.java.getDeclaredField("dir").apply { isAccessible = true }.set(Lyrics, dir)
        // A service with words, and timings for a 207 s recording; picks by length like the real one.
        Lyrics.finder = { song, _ ->
            asked.incrementAndGet()
            delay(400)
            val t = song.titles[0]
            LyricFind.Answer(LyricFind.sorted(song, listOfNotNull(words(t), lines(t).takeIf { timed }).filter { LyricFind.cost(song, it) != null }), true)
        }
    }

    @After fun end() {
        Lyrics.trackChanged("", "", "", 0)
        Lyrics.finder = { song, early -> LyricFind.find(song, early) }
        dir.deleteRecursively()
    }

    private fun play(t: String, sec: Int) = Lyrics.trackChanged(t, "Some Singer", "", sec * 1000L)
    private fun length(t: String, sec: Int) = Lyrics.lengthChanged("$t\u0001Some Singer", sec * 1000L)
    private fun kinds() = Lyrics.current.value!!.variants.joinToString("+") { if (it.rough) "rough" else if (it.synced) "timed" else "words" }
    private fun after(ms: Long = 1500) = Thread.sleep(ms).let { kinds() }

    @Test fun rightLength() {
        play("Alpha Song", 207)
        assertTrue("timed" in after())
        assertEquals(1, asked.get())
    }

    @Test fun lengthAfterTheSearch() {
        play("Bravo Song", 30)
        assertEquals("words", after())
        length("Bravo Song", 207)
        assertTrue("timed" in after())
        // Again later: from the phone, without asking.
        play("Bravo Song", 207)
        assertTrue("timed" in after(300))
        assertEquals(2, asked.get())
    }

    @Test fun lengthDuringTheSearch() {
        play("Charlie Song", 412)
        Thread.sleep(850)
        length("Charlie Song", 207)
        assertTrue("timed" in after())
    }

    @Test fun savedByAnOlderVersion() {
        val key = "Delta Song\u0001Some Singer"
        val name = MessageDigest.getInstance("MD5").digest(key.toByteArray()).joinToString("") { "%02x".format(it) }
        File(dir, "$name.json").writeText(JSONObject().put("key", key).put("hits", JSONArray(listOf(words("Delta Song").toJson()))).put("at", System.currentTimeMillis()).toString())
        play("Delta Song", 207)
        assertTrue("timed" in after())
    }

    @Test fun anotherVersionsTimings() {
        play("Echo Song", 245)
        assertEquals("words+rough", after())
        val s = songOf("Echo Song", "Some Singer", "", 240.0)
        assertTrue(LyricFind.timingNear(s, lines("Echo Song")))
        assertTrue(!LyricFind.timingNear(s, lines("Echo Song (Slowed)", 240.0)))
        assertTrue(!LyricFind.timingNear(s, lines("Echo Song", 330.0)))
        assertTrue(!LyricFind.timingNear(songOf("Echo Song", "Some Singer", "", 100.0), lines("Echo Song")))
    }

    @Test fun reallyNoTimings() {
        timed = false
        play("Foxtrot Song", 207)
        assertEquals("words", after())
        play("Foxtrot Song", 207)
        assertEquals("words", after())
        assertEquals(1, asked.get())
    }

    @Test fun aLiveStreamDoesntAskForever() {
        play("Golf Song", 100)
        for (i in 1..12) {
            Thread.sleep(750)
            length("Golf Song", 100 + 3 * i)
        }
        Thread.sleep(1200)
        assertTrue(asked.get() <= 6)
    }

    @Test fun yourOwnTimings() {
        timed = false
        play("Hotel Song", 207)
        assertEquals("words", after())
        val key = "Hotel Song\u0001Some Singer"
        val rows = Lyrics.view(Lyrics.current.value, "auto")!!.rows
        assertEquals(listOf("la la" to "la la", "la" to "la"), rows)
        Lyrics.useTimings(key, rows, listOf(65_432, 70_000))
        assertEquals("timed", after(300))
        assertEquals(listOf(65_430L to "la la", 70_000L to "la"), Lyrics.current.value!!.variants[0].lines.map { it.t to it.text })
        // "This line is being sung now": it shows as that line.
        Lyrics.match(key, 70_000, 50_000)
        assertEquals(1, Lyrics.at(Lyrics.view(Lyrics.current.value, "auto")!!, 50_000, Lyrics.offset(key)).index)
        Lyrics.setOffset(key, 0)
    }
}
