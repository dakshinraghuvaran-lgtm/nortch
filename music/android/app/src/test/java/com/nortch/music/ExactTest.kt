@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.nortch.music

import androidx.media3.common.C
import androidx.media3.common.DataReader
import androidx.media3.common.Format
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.extractor.DefaultExtractorInput
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.TrackOutput
import androidx.media3.extractor.mp3.Mp3Extractor
import com.nortch.music.play.Varied
import com.nortch.music.play.varies
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** After a jump in an MP3 whose rate changes, the clock and the sound are at the same place. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class ExactTest {
    private val rates = intArrayOf(0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320)
    private fun frame(rate: Int) = ByteArray(144_000 * rates[rate] / 44100).also { it[0] = -1; it[1] = 0xFB.toByte(); it[2] = (rate shl 4).toByte() }
    private fun ByteArray.int(at: Int, v: Int) { for (k in 0..3) this[at + k] = (v ushr (24 - 8 * k)).toByte() }
    /** Three minutes: quiet, loud, quiet, … Each frame has its number in it. [name]: "Xing" or "Info"; with a cover of 50 KB first. */
    private fun song(name: String): ByteArray {
        val n = 6900
        val frames = List(n) { i -> frame(if (name == "Info") 9 else if (i / 900 % 2 == 0) 5 else 14).also { it.int(40, i) } }
        val starts = frames.runningFold(0) { a, f -> a + f.size }
        val first = frame(9).also { f ->
            name.forEachIndexed { k, c -> f[36 + k] = c.code.toByte() }
            f.int(40, 7); f.int(44, n); f.int(48, starts.last() + f.size)
            for (k in 0 until 100) f[52 + k] = (256L * (starts[n * k / 100] + f.size) / (starts.last() + f.size)).toInt().coerceAtMost(255).toByte()
        }
        val cover = 50_000
        return ByteArrayOutputStream().apply {
            write(byteArrayOf('I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(), 3, 0, 0, 0, (cover shr 14 and 127).toByte(), (cover shr 7 and 127).toByte(), (cover and 127).toByte()))
            write(ByteArray(cover)); write(first); frames.forEach(::write)
        }.toByteArray()
    }
    private fun input(b: ByteArray, from: Long): DefaultExtractorInput { var at = from.toInt(); return DefaultExtractorInput(DataReader { to, off, n -> if (at >= b.size) C.RESULT_END_OF_INPUT else minOf(n, b.size - at).also { b.copyInto(to, off, at, at + it); at += it } }, from, b.size.toLong()) }

    /** Plays a little, jumps to [to] ms: how far the clock is beside what's heard then (ms). */
    private fun off(b: ByteArray, x: Extractor, to: Long): Long {
        lateinit var map: SeekMap
        val seen = ArrayList<Pair<Long, Int>>()
        val data = ByteArrayOutputStream()
        val track = object : TrackOutput {
            override fun format(f: Format) {}
            override fun sampleData(input: DataReader, length: Int, end: Boolean, part: Int): Int { val a = ByteArray(length); val n = input.read(a, 0, length); if (n > 0) data.write(a, 0, n); return n }
            override fun sampleData(d: ParsableByteArray, length: Int, part: Int) { val a = ByteArray(length); d.readBytes(a, 0, length); data.write(a) }
            override fun sampleMetadata(us: Long, flags: Int, size: Int, offset: Int, crypto: TrackOutput.CryptoData?) { val a = data.toByteArray(); val o = a.size - offset - size; seen += us to ((a[o + 40].toInt() and 255 shl 24) or (a[o + 41].toInt() and 255 shl 16) or (a[o + 42].toInt() and 255 shl 8) or (a[o + 43].toInt() and 255)); data.reset() }
        }
        x.init(object : ExtractorOutput { override fun track(id: Int, type: Int) = track; override fun endTracks() {}; override fun seekMap(m: SeekMap) { map = m } })
        var i = input(b, 0)
        assertTrue(x.sniff(i)); i.resetPeekPosition()
        val at = PositionHolder()
        fun more(n: Int) { val want = seen.size + n; while (seen.size < want) when (x.read(i, at)) { Extractor.RESULT_SEEK -> i = input(b, at.position); Extractor.RESULT_END_OF_INPUT -> return } }
        more(20)
        seen.forEach { (us, n) -> assertEquals(n * 1152_000L / 44100, us / 1000) }
        assertTrue(map.isSeekable)
        assertEquals(180.2, map.durationUs / 1e6, 0.2)
        val p = map.getSeekPoints(to * 1000).first
        x.seek(p.position, to * 1000)
        i = input(b, p.position)
        seen.clear(); data.reset()
        more(600)
        // (The player skips what comes before the place it was sent to.)
        val (us, n) = seen.first { it.first >= to * 1000 }
        assertTrue("$us", us / 1000 - to < 60)
        return n * 1152_000L / 44100 - us / 1000
    }
    @Test fun jumps() {
        val b = song("Xing")
        assertTrue(varies(input(b, 0)))
        for (to in listOf(171_000L, 47_000L, 30_000L, 100_500L, 5_000L)) {
            val here = off(b, Varied(), to)
            println("to $to ms: Media3 alone ${off(b, Mp3Extractor(), to)} ms beside, here $here ms")
            assertTrue(Math.abs(here) < 30)
        }
    }
    /** The others are opened as always. */
    @Test fun steady() {
        val b = song("Info")
        assertTrue(!varies(input(b, 0)) && !Varied().sniff(input(b, 0)) && !varies(input(ByteArray(5), 0)) && !varies(input(ByteArray(9000), 0)))
        assertTrue(Math.abs(off(b, Mp3Extractor(), 90_000)) < 30)
    }
}
