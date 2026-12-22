package com.nortch.app

import androidx.compose.runtime.MonotonicFrameClock
import com.nortch.app.island.Note
import com.nortch.app.island.notesToJson
import com.nortch.app.island.parseNotes
import com.nortch.app.island.reminderTimes
import com.nortch.app.island.sortNotes
import com.nortch.app.island.timerText
import com.nortch.app.util.Awake
import com.nortch.app.util.frames
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class NotesTest {
    @Test
    fun notesReadBackTheSame() {
        val list = listOf(
            Note("a", "Buy milk\n\"2 litres\" & eggs 🥚", 100, task = true, done = true),
            Note("w:x1", "வணக்கம்", 200, pinned = true, remindAt = 5_000),
            Note("c", "plain", 300),
        )
        assertEquals(list, parseNotes(notesToJson(list).toString()))
    }

    @Test
    fun brokenNotesAreSkippedNotLost() {
        val text = """[{"id":"a","t":"keep","at":1}, "junk", {"t":"no id"}, {"id":"b","t":"  "}, {"id":"a","t":"twice"}, {"id":"c","t":"also"}]"""
        assertEquals(listOf("keep", "also"), parseNotes(text).map { it.text })
        assertEquals(emptyList<Note>(), parseNotes("not json"))
        assertEquals(emptyList<Note>(), parseNotes(null))
    }

    @Test
    fun widgetNotesFromBeforeComeAlong() {
        val here = listOf(Note("a", "mine", 5, pinned = true))
        val all = com.nortch.app.island.withWidgetNotes(here, mapOf("note:n1" to "Shopping\nmilk", "note:n2" to "Ideas"), 9)
        assertEquals(listOf("mine", "Shopping\nmilk", "Ideas"), all.map { it.text })
        // The widget finds its own note by its id, and doing it twice doesn't double them.
        assertEquals("Ideas", all.first { it.id == com.nortch.app.island.Notes.widgetId("n2") }.text)
        assertEquals(3, com.nortch.app.island.withWidgetNotes(all, mapOf("note:n1" to "Shopping", "note:n2" to "Ideas"), 10).size)
    }

    @Test
    fun pinnedFirstDoneLast() {
        val sorted = sortNotes(
            listOf(
                Note("old", "x", 1), Note("done", "x", 9, task = true, done = true), Note("new", "x", 5),
                Note("pin", "x", 0, pinned = true), Note("todo", "x", 7, task = true),
            )
        )
        assertEquals(listOf("pin", "todo", "new", "old", "done"), sorted.map { it.id })
    }

    @Test
    fun remindersAreAlwaysAhead() {
        for (hour in 0..23) for (minute in listOf(0, 29, 31, 59)) {
            val now = Calendar.getInstance().apply { set(2026, Calendar.DECEMBER, 31, hour, minute, 30) }.timeInMillis
            val times = reminderTimes(now)
            assertTrue(times.all { it.second > now })
            assertEquals("Tonight at $hour:$minute", hour < 19 || (hour == 19 && minute < 30), times.any { it.first.startsWith("Tonight") })
        }
    }

    @Test
    fun timerReadsLikeAClock() {
        assertEquals("5:00", timerText(300_000))
        assertEquals("5:00", timerText(299_001))
        assertEquals("0:01", timerText(1))
        assertEquals("1:00:05", timerText(3_605_000))
        assertEquals("0:00", timerText(-50))
    }

    /** A 120 Hz screen, counting how many frames it's asked for. */
    private class Screen(val hz: Int) : MonotonicFrameClock {
        var asked = 0
        override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R {
            asked++
            val every = 1_000_000_000L / hz
            val next = (System.nanoTime() / every + 1) * every
            while (System.nanoTime() < next) delay(1)
            return onFrame(next)
        }
    }

    @Test
    fun animationsLetTheScreenRest() = runBlocking {
        for ((step, most) in listOf(50L to 21, 33L to 31)) {
            val screen = Screen(120)
            var drawn = 0
            val job = launch(screen) { frames(step) { drawn++ } }
            delay(2000)
            job.cancelAndJoin()
            println("step $step ms on 120 Hz: ${screen.asked / 2} frames asked for a second, ${drawn / 2} drawn")
            assertTrue("asked ${screen.asked} in 2 s", screen.asked <= most * 2 + 2)
            assertTrue("drew only $drawn in 2 s", drawn >= most)
        }
    }

    @Test
    fun nothingIsDrawnWhileTheScreenIsOff() = runBlocking {
        val screen = Screen(60)
        var drawn = 0
        val job = launch(screen) { frames(33) { drawn++ } }
        delay(200)
        Awake.set(false)
        delay(80)
        val then = drawn
        delay(400)
        assertEquals(then, drawn)
        Awake.set(true)
        delay(200)
        job.cancelAndJoin()
        assertTrue(drawn > then)
    }
}
