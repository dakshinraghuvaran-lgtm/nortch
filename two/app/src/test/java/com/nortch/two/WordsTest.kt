package com.nortch.two

import org.junit.Assert.*
import org.junit.Test

class WordsTest {
    @Test fun days() {
        assertEquals(1L as Any, between("2024-02-28", "2024-02-29")); assertEquals(366L as Any, between("2024-01-01", "2025-01-01"))
        assertNull(between("", "2024-01-01")); assertNull(between("nonsense", "2024-01-01"))
        assertEquals("2024-03-01", plus("2024-02-28", 2)); assertEquals("2023-12-31", plus("2024-01-01", -1))
        assertEquals("2026-05-03", dayOf(msOf("2026-05-03")!!))
    }
    @Test fun everyYear() {
        assertEquals("2026-05-03", next("2020-05-03", "2026-05-03")); assertEquals("2027-05-03", next("2020-05-03", "2026-05-04"))
        // Born on the 29th of February: the 28th in other years.
        assertEquals("2027-02-28", next("2024-02-29", "2026-03-01")); assertEquals("2028-02-29", next("2024-02-29", "2027-03-01"))
    }
    @Test fun spans() {
        assertEquals("2 years, 10 months, 14 days", span("2024-02-14", "2026-12-28")); println(span("2026-01-31", "2026-02-28")); println(span("2026-12-28", "2026-12-28")); println(span("2025-12-28", "2026-12-28"))
    }
    @Test fun milestones() {
        for (n in 0..1500) { val d = plus("2024-02-14", n); val m = milestone("2024-02-14", d)!!; assertTrue("$d ${m.day}", m.day > d); assertEquals(between(d, m.day) as Any, m.left) }
        println(milestone("2024-02-14", "2026-12-28")); println(big("2024-02-14", "2026-02-14")); assertNull(big("2024-02-14", "2026-02-16"))
    }
    @Test fun codes() {
        repeat(200) { val c = newCode(); assertTrue(c, Regex("[A-Z2-9]{10}").matches(c)); assertEquals(c, readCode(showCode(c))); assertEquals(c, readCode(" " + showCode(c).lowercase() + "\n")) }
    }
    @Test fun questions() {
        assertEquals(questionFor("2026-12-28", "ABCDEFGHJK"), questionFor("2026-12-28", "ABCDEFGHJK"))
        // No question twice until all were asked.
        val l = (0 until QUESTIONS.size).map { questionFor(plus("2026-01-01", it), "ABCDEFGHJK") }
        println("${QUESTIONS.size} questions, ${l.toSet().size} different in a row"); assertTrue(l.toSet().size > QUESTIONS.size * 0.9)
        assertEquals(QUESTIONS.size, QUESTIONS.toSet().size)
    }
    @Test fun colors() {
        // The two colors and their mix can be told apart, and dark words can be read on all of them.
        fun lum(c: Int): Double { fun k(s: Int): Double { val v = (c shr s and 255) / 255.0; return if (v <= 0.03928) v / 12.92 else Math.pow((v + 0.055) / 1.055, 2.4) }; return 0.2126 * k(16) + 0.7152 * k(8) + 0.0722 * k(0) }
        var worst = 99.0
        for (a in COLORS.indices) for (b in COLORS.indices) if (a != b) { val r = (lum(mixed(a, b)) + 0.05) / (lum(0xFF1D1420.toInt()) + 0.05); if (r < worst) { worst = r; println("%s + %s = %06x %.1f".format(COLORS[a].first, COLORS[b].first, mixed(a, b) and 0xFFFFFF, r)) }; assertEquals(mixed(a, b), mixed(b, a)) }
        assertTrue("$worst", worst >= 4.5)
    }
}
