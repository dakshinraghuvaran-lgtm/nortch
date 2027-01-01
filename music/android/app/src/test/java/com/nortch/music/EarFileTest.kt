package com.nortch.music

import com.nortch.app.lyrics.Hit
import com.nortch.app.lyrics.LLine
import com.nortch.music.cloud.Song
import com.nortch.music.play.Hear
import com.nortch.music.play.Hear.How
import com.nortch.music.words.Ears
import com.nortch.music.words.Lyrics
import com.nortch.music.words.Words
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowMediaCodec

/** Lyrics on the voice: the way from a file on the phone to its lines. (An Android no other test here starts the whole app on: it can only be started once.) */
@RunWith(RobolectricTestRunner::class) @Config(sdk = [33])
class EarFileTest {
    /** A made-up sound: what's left and right at moment [i]. */
    private fun sound(rate: Int, i: Int): Pair<Float, Float> {
        val s = i.toDouble() / rate
        val a = 0.3 * sin(2 * PI * 220 * s) * (1 + sin(2 * PI * 3 * s)) / 2
        return (a + 0.1 * sin(2 * PI * 1310 * s)).toFloat() to (a + 0.05 * sin(2 * PI * 523 * s * (1 + s / 9))).toFloat()
    }
    private val net = Hear.Listener.of(File("src/main/res/raw/hear.bin").readBytes())

    /** From a file on the phone to its lines: read, decoded, heard, kept. (The decoder here hands on what it gets, so it's a WAV.) */
    @Test fun fromAFile() = runBlocking {
        ShadowMediaCodec.addDecoder("audio/raw", ShadowMediaCodec.CodecConfig(65536, 65536) { a, b -> b.put(a) })
        val rate = 44100
        val n = rate * 24
        val f = File(app.filesDir, "made.wav")
        f.writeBytes(ByteBuffer.allocate(44 + n * 4).order(ByteOrder.LITTLE_ENDIAN).put("RIFF".toByteArray()).putInt(36 + n * 4).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(2).putInt(rate).putInt(rate * 4).putShort(4).putShort(16).put("data".toByteArray()).putInt(n * 4)
            .apply { for (i in 0 until n) sound(rate, i).let { (l, r) -> putShort((l * 32767).toInt().toShort()); putShort((r * 32767).toInt().toShort()) } }.array())
        val s = Song("h9", "Made up", "Nobody", ms = 24_000, here = android.net.Uri.fromFile(f).toString())
        val y = Ears.hear(s)
        val want = net.hear(Hear.Sound(rate).apply { for (k in 0 until n) sound(rate, k).let { (l, r) -> add(l, r) } }.done())
        assertEquals(want.size, y.size)
        assertTrue(y.indices.all { abs(y[it] - want[it]) <= 1 })
        // It's known from now on, without the file.
        f.delete()
        assertTrue(Ears.hear(s).contentEquals(y))
        val l = List(6) { LLine(1000L + it * 3500, "paper lanterns over $it") }
        val a = Ears.place(s, l, How.TIMED, 0.0)!!
        val b = Ears.known(s, l, How.TIMED, 0.0)!!
        assertEquals(a.lines, b.lines); assertEquals(a.by, b.by)
        assertNull(Ears.known(s, l.drop(1), How.TIMED, 0.0))

        // The whole way: found online, then put on what's sung in the file; moved by hand; and as they were found.
        val (song, rows) = Song("h10", "Paper Lantern", "The Made Up", ms = 24_000, here = s.here) to l.map { it.copy(t = it.t + 300) }
        File(app.filesDir, "heard/h9.1").copyTo(File(app.filesDir, "heard/h10.1"))
        File(app.filesDir, "lyrics").mkdirs()
        File(app.filesDir, "lyrics/h10.json").writeText(JSONObject().put("v", 2).put("at", System.currentTimeMillis()).put("skip", 0).put("who", "").put("hits", JSONArray().put(Hit("test:1", "Paper Lantern", "The Made Up", dur = 24.0, lines = rows).toJson())).toString())
        fun until(what: String, f: (Words) -> Boolean): Words { val end = System.currentTimeMillis() + 15_000; while (!f(Lyrics.state.value)) { if (System.currentTimeMillis() > end) throw AssertionError("$what, but ${Lyrics.state.value}"); shadowOf(android.os.Looper.getMainLooper()).idle(); Thread.sleep(10) }; return Lyrics.state.value }
        Lyrics.show(song)
        val heard = until("put on the voice") { it.heard }
        val own = Ears.known(song, rows, How.TIMED, 0.0)!!
        assertEquals(own.lines, heard.lines); assertEquals(own.by, heard.late); assertTrue(heard.lines.all { it.ws.size == 4 })
        Lyrics.move(song, heard.late + 200)
        val moved = until("moved by hand") { it.heard && it.late == heard.late + 200 }
        assertEquals(heard.lines.map { it.copy(t = it.t + 200, ws = it.ws.map { w -> w + 200 }) }, moved.lines)
        Lyrics.move(song, 0)
        assertEquals(heard.lines, until("heard again") { it.heard && it.late == heard.late }.lines)
        Lyrics.asFound(song, true)
        assertEquals(rows, until("as found") { !it.heard }.lines)
        Lyrics.asFound(song, false)
        until("and back") { it.heard }
        Lyrics.show(null)
    }
}
