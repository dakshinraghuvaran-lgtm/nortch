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
    fun historyKeepsTenThousand() {
        assertEquals(10_000, com.nortch.app.media.NotifHistory.MAX)
        // The file: one line each, oldest first. Reading it back gives the newest 10,000, newest first.
        val lines = (1..10_500).map { """{"id": $it, "key": "k$it", "pkg": "p", "title": "t$it", "text": "x", "at": $it}""" } + listOf("", "not json", """{"id": 0, "pkg": "bad"}""")
        val list = com.nortch.app.media.parseNotifLines(lines)
        assertEquals(10_000, list.size)
        assertEquals(10_500L, list.first().id)
        assertEquals(501L, list.last().id)
        // The old (before 2.5) single-list file still reads.
        val old = (1..30).joinToString(",", "[", "]") { """{"id": $it, "key": "k$it", "pkg": "p", "title": "t$it", "text": "x"}""" }
        assertEquals(30, parseNotifHistory(old).size)
    }

    @Test
    fun alertsListIsBuiltWithFilter() {
        val now = System.currentTimeMillis()
        val list = (1..50).map { com.nortch.app.media.NotifEntry(it.toLong(), "k$it", if (it % 3 == 0) "wa" else "gm", "t", "x", now - it * 60_000L) }
        val all = com.nortch.app.island.alertsView(list, null)
        assertEquals(listOf("gm", "wa"), all.top)
        assertEquals(50, all.shown.size)
        val wa = com.nortch.app.island.alertsView(list, "wa")
        assertEquals(16, wa.shown.size)
        org.junit.Assert.assertTrue(wa.rows.first() is com.nortch.app.island.DayHead)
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

    private fun song(gapMs: Long, letters: Int, count: Int = 12): com.nortch.app.lyrics.Shown {
        val word = "a".repeat(letters)
        val lines = (0 until count).map { com.nortch.app.lyrics.LLine(10_000L + it * gapMs, word) }
        return com.nortch.app.lyrics.Shown("latin", true, lines, "", false, emptyList())
    }

    @Test
    fun lyricFillFollowsTheSongsPace() {
        // Fast song: 20 letters every 1.4 s → about 70 ms a letter.
        val fast = song(1400, 20)
        assertEquals(70.0, com.nortch.app.lyrics.Lyrics.pace(fast.lines), 0.5)
        // Half way through the line's time, the fill is about half way (the 250 ms lead included).
        val mid = com.nortch.app.lyrics.Lyrics.at(fast, 10_000L + 1400 * 3 + 400, 0)
        assertEquals(3, mid.index)
        org.junit.Assert.assertTrue("fast mid ${mid.progress}", mid.progress in 0.4f..0.6f)
        // Slow song: lines 4 s apart, 20 letters → about 200 ms a letter, capped at 150.
        val slow = song(4000, 20)
        assertEquals(150.0, com.nortch.app.lyrics.Lyrics.pace(slow.lines), 0.5)
    }

    @Test
    fun lyricFillIsFullBeforeALongPause() {
        val lines = (0 until 10).map { com.nortch.app.lyrics.LLine(10_000L + it * 1600, "b".repeat(20)) } +
            com.nortch.app.lyrics.LLine(26_000, "c".repeat(20)) + com.nortch.app.lyrics.LLine(46_000, "d".repeat(20))
        val shown = com.nortch.app.lyrics.Shown("latin", true, lines, "", false, emptyList())
        // The line before a 20 s break is fully lit after ~2 s, not dragged across the break.
        val st = com.nortch.app.lyrics.Lyrics.at(shown, 26_000L + 2_400, 0)
        assertEquals(10, st.index)
        assertEquals(1f, st.progress, 0.001f)
        // The timing adjustment moves it: 2 s "earlier" means the next line already shows.
        assertEquals(11, com.nortch.app.lyrics.Lyrics.at(shown, 44_000L, 2_000).index)
    }

    private fun playing(pos: Long, at: Long, title: String = "Song", on: Boolean = true) =
        com.nortch.app.media.NowPlaying(title, "Artist", "", 200_000, pos, at, 1f, on, "pkg", false, null, 0)

    @Test
    fun repeatedPlayerReportsAreNotNews() {
        val a = playing(10_000, 1_000)
        // Same song, still playing, position exactly where it should be 0.5 s later: nothing changed.
        org.junit.Assert.assertTrue(com.nortch.app.media.practicallySame(a, playing(10_500, 1_500)))
        // A seek, a pause and a new song are all news.
        org.junit.Assert.assertFalse(com.nortch.app.media.practicallySame(a, playing(60_000, 1_500)))
        org.junit.Assert.assertFalse(com.nortch.app.media.practicallySame(a, playing(10_500, 1_500, on = false)))
        org.junit.Assert.assertFalse(com.nortch.app.media.practicallySame(a, playing(10_500, 1_500, title = "Other")))
        org.junit.Assert.assertFalse(com.nortch.app.media.practicallySame(null, a))
        org.junit.Assert.assertTrue(com.nortch.app.media.practicallySame(null, null))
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
