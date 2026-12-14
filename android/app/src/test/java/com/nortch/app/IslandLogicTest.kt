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
    fun historyKeepsAtMostHundred() {
        val text = (1..150).joinToString(",", "[", "]") { """{"id": $it, "key": "k$it", "pkg": "p", "title": "t$it", "text": "x"}""" }
        assertEquals(100, parseNotifHistory(text).size)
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
