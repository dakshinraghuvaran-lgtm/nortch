package com.nortch.app

import com.nortch.app.island.since
import com.nortch.app.media.parseNotifHistory
import org.junit.Assert.assertEquals
import org.junit.Test

class IslandLogicTest {
    @Test
    fun historyFileReadsBackAndSkipsBadEntries() {
        val text = """[
            {"id": 1700000000002, "key": "k1", "pkg": "com.whatsapp", "title": "Priya", "text": "Coming?", "at": 1700000000002},
            {"id": 0, "pkg": "bad"},
            {"id": 1700000000001, "key": "k2", "pkg": "", "title": "no app"},
            "junk",
            {"id": 1700000000000, "key": "k3", "pkg": "com.google.android.gm", "title": "Mail", "text": ""}
        ]"""
        val list = parseNotifHistory(text)
        assertEquals(2, list.size)
        assertEquals("Priya", list[0].title)
        assertEquals("Coming?", list[0].text)
        assertEquals(1700000000000, list[1].at)
    }

    @Test
    fun historyKeepsSevenHundred() {
        val text = (1..900).joinToString(",", "[", "]") { """{"id": $it, "key": "k$it", "pkg": "p", "title": "t$it", "text": "x"}""" }
        assertEquals(700, parseNotifHistory(text).size)
        assertEquals(700, com.nortch.app.media.NotifHistory.MAX)
    }

    @Test
    fun daysGetHeadings() {
        val cal = java.util.Calendar.getInstance().apply { set(2026, 11, 14, 20, 0, 0) }
        val now = cal.timeInMillis
        fun e(id: Long, ago: Long) = com.nortch.app.media.NotifEntry(id, "k$id", "p", "t", "x", now - ago)
        val rows = com.nortch.app.island.withDays(listOf(e(5, 60_000), e(4, 3_600_000), e(3, 24 * 3_600_000L), e(2, 25 * 3_600_000L), e(1, 5 * 86_400_000L)), now)
        val heads = rows.filterIsInstance<com.nortch.app.island.DayHead>()
        assertEquals(listOf("Today", "Yesterday"), heads.take(2).map { it.label })
        assertEquals(3, heads.size)
        assertEquals(8, rows.size)
        // Heading keys are unique (the first notification's id).
        assertEquals(heads.size, heads.map { it.first }.toSet().size)
    }

    @Test
    fun searchTextIsLowercaseWords() {
        val e = com.nortch.app.media.NotifEntry(1, "k", "p", "Priya", "Coming to Marina, 6 PM?", 0)
        assertEquals("priya coming to marina 6 pm", e.find)
    }

    @Test
    fun timeAgoIsShort() {
        val now = 10_000_000_000L
        assertEquals("now", since(now - 20_000, now))
        assertEquals("5m", since(now - 5 * 60_000, now))
        assertEquals("3h", since(now - 3 * 3600_000, now))
        assertEquals("yesterday", since(now - 30 * 3600_000L, now))
        assertEquals("4d", since(now - 4 * 86400_000L, now))
    }
}
