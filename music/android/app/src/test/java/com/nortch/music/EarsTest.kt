package com.nortch.music

import com.nortch.app.lyrics.LLine
import com.nortch.music.play.Hear
import com.nortch.music.play.Hear.How
import java.io.File
import java.util.Base64
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Lyrics on the voice of the file that plays: the same example as the Windows app (music/cloud/ears-check.json). */
class EarsTest {
    private val c = JSONObject(File("../../cloud/ears-check.json").readText())
    private fun longs(a: JSONArray) = List(a.length()) { a.getLong(it) }
    private fun bytes(t: String) = Base64.getDecoder().decode(t)
    private fun lines(a: JSONArray) = List(a.length()) { i -> a.getJSONObject(i).let { o -> LLine(o.getLong("t"), o.getString("text"), o.optJSONArray("ws")?.let(::longs).orEmpty()) } }
    private val net = Hear.Listener.of(File("src/main/res/raw/hear.bin").readBytes())

    @Test fun theSameAsThePC() {
        assertTrue(File("src/main/res/raw/hear.bin").readBytes().contentEquals(File("../../windows/src/lib/hear.bin").readBytes()))
        c.getJSONArray("words").let { a -> for (i in 0 until a.length()) a.getJSONArray(i).let { assertEquals(it.getString(0), it.getString(1), Hear.sounds(it.getString(0)).joinToString("")) } }
        val h = Hear.Heard(bytes(c.getString("heard")))
        val asks = c.getJSONArray("asks")
        for (i in 0 until asks.length()) {
            val a = asks.getJSONObject(i)
            val want = a.getJSONObject("want")
            val got = Hear.fit(h, lines(a.getJSONArray("lines")), How.valueOf(a.getString("how").uppercase()), a.getDouble("longer"), a.getInt("late"))!!
            val what = "${a.getString("how")} ($i)"
            assertEquals(what, longs(want.getJSONArray("t")), got.lines.map { it.t })
            assertEquals(what, want.getJSONArray("ws").let { w -> List(w.length()) { longs(w.getJSONArray(it)) } }, got.lines.map { it.ws })
            assertEquals(what, want.getInt("by"), got.by)
            assertEquals(what, want.getDouble("sure"), got.sure, 2e-3)
            assertEquals(what, How.valueOf(want.getString("how").uppercase()), got.how)
        }
        assertNull(Hear.fit(h, lines(asks.getJSONObject(0).getJSONArray("lines")).take(3), How.TIMED))
    }

    /** A made-up sound: what's left and right at moment [i]. */
    private fun sound(rate: Int, i: Int): Pair<Float, Float> {
        val s = i.toDouble() / rate
        val a = 0.3 * sin(2 * PI * 220 * s) * (1 + sin(2 * PI * 3 * s)) / 2
        return (a + 0.1 * sin(2 * PI * 1310 * s)).toFloat() to (a + 0.05 * sin(2 * PI * 523 * s * (1 + s / 9))).toFloat()
    }
    @Test fun itHearsTheSame() {
        val ears = c.getJSONArray("ears")
        for (i in 0 until ears.length()) {
            val rate = ears.getJSONObject(i).getInt("rate")
            val want = bytes(ears.getJSONObject(i).getString("want"))
            val got = net.hear(Hear.Sound(rate).apply { for (k in 0 until rate * 3) sound(rate, k).let { (l, r) -> add(l, r) } }.done())
            assertEquals(want.size, got.size)
            assertTrue("$rate", got.indices.all { abs(got[it] - want[it]) <= 1 })
        }
        // (Twice as fine: the same sound, near enough.)
        val fine = net.hear(Hear.Sound(96000).apply { for (k in 0 until 96000 * 3) sound(96000, k).let { (l, r) -> add(l, r) } }.done())
        val want = bytes(ears.getJSONObject(1).getString("want"))
        assertEquals(want.size, fine.size)
        assertTrue(fine.indices.count { abs(fine[it] - want[it]) <= 4 } > fine.size * 0.95)
    }
}
