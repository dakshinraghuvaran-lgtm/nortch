package com.nortch.app

import com.nortch.app.lyrics.Translit
import org.junit.Assert.assertEquals
import org.junit.Test

/** The Kotlin port gives exactly what the Windows app's translit.js gives (cases made by running the JS). */
class TranslitTest {
    @Test
    fun matchesTheWindowsVersion() {
        val rows = javaClass.getResourceAsStream("/translit_cases.tsv")!!.bufferedReader(Charsets.UTF_8).readLines().filter { it.isNotEmpty() }
        var bad = 0
        val examples = StringBuilder()
        for (row in rows) {
            val (src, latin, mixed) = row.split("\t").let { Triple(it[0], it.getOrElse(1) { "" }, it.getOrElse(2) { "" }) }
            val l = Translit.toLatin(src)
            val m = Translit.toMixed(src)
            if (l != latin || m != mixed) {
                bad++
                if (bad <= 15) examples.append("\n$src → [$l | $m] want [$latin | $mixed]")
            }
        }
        assertEquals("mismatches of ${rows.size}:$examples", 0, bad)
    }
}
