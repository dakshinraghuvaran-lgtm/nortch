package com.nortch.app

import com.nortch.app.media.NotifEntry
import com.nortch.app.media.NotifHistory
import com.nortch.app.media.mergeNotifs
import com.nortch.app.media.parseNotifLines
import com.nortch.app.util.Backup
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

/** Your messages: nothing is lost by saving, restoring or bringing them back. */
class MessagesTest {
    private fun messages(n: Int, from: Long = 1) = (n - 1 downTo 0).map { i -> NotifEntry(from + i, "key$i", "com.app${i % 7}", "Friend \"$i\"", "Line one\nதமிழ் 😀 $i", 1_700_000_000_000L + i * 1000) }

    private fun saved(list: List<NotifEntry>) = ByteArrayOutputStream().also { Backup.put(it, JSONObject().put("app", "nortch-android").put("settings", JSONObject()), list) }.toString("UTF-8")

    @Test fun aBackupHasEveryMessage() {
        for (n in listOf(0, 1, 3_500, NotifHistory.MAX)) {
            val o = JSONObject(saved(messages(n)))
            assertEquals("nortch-android", o.getString("app"))
            assertEquals(messages(n), Backup.messagesIn(o))
        }
    }

    @Test fun oldBackupsStillWork() = assertTrue(Backup.messagesIn(JSONObject("""{"app":"nortch-android","settings":{}}""")).isEmpty())

    @Test fun restoringAddsAndNeverRemoves() {
        val here = messages(100, from = 5_000).map { it.copy(title = "New") }
        val old = messages(3_500)
        val all = mergeNotifs(here, old)
        assertEquals(3_600, all.size)
        assertTrue(all.containsAll(here) && all.containsAll(old))
        // Twice is the same as once.
        assertEquals(all, mergeNotifs(all, old))
        assertEquals(old, mergeNotifs(emptyList(), old))
    }

    @Test fun twoMessagesWithTheSameNumberBothStay() {
        val a = NotifEntry(5, "k", "p", "A", "one", 10)
        val b = NotifEntry(5, "k", "p", "B", "two", 11)
        val all = mergeNotifs(listOf(a), listOf(b))
        assertEquals(setOf("one", "two"), all.map { it.text }.toSet())
        assertEquals(2, all.map { it.id }.toSet().size)
    }

    @Test fun theSavedFileReadsBack() {
        val list = messages(3_500)
        assertEquals(list, parseNotifLines(list.asReversed().map(NotifHistory::lineOf)))
        // A line cut short (the phone switched off while writing) costs only itself.
        val cut = list.asReversed().map(NotifHistory::lineOf).toMutableList().also { it[it.size - 1] = it.last().take(20) }
        assertEquals(list.drop(1), parseNotifLines(cut))
    }
}
