package com.nortch.app

import com.nortch.app.data.Clubs
import com.nortch.app.island.buzzPattern
import com.nortch.app.media.CallInfo
import com.nortch.app.media.CallSigns
import com.nortch.app.media.NewWords
import com.nortch.app.media.OnePopup
import com.nortch.app.media.chatNoise
import com.nortch.app.media.clockTime
import com.nortch.app.media.sentAt
import com.nortch.app.media.callStart
import com.nortch.app.media.looksLikeCall
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What pops up as a new message, what counts as a call, and how long the timer buzzes. */
class IncomingTest {
    private var now = 100_000L
    private val words = NewWords { now }
    private fun post(key: String, text: String, sent: Long = 0L, mine: Boolean = false, title: String = "Priya", pkg: String = "chat") = words.isNew(key, pkg, title, text, sent, mine)

    @Test
    fun aMessagePopsUpOnce() {
        assertTrue(post("a", "Hi"))
        now += 500
        assertFalse("the app refreshed it", post("a", "Hi"))
        now += 500
        assertFalse("only the count changed", post("a", "Hi", title = "Priya (2 messages)"))
        now += 500
        assertTrue("the next one", post("a", "Where are you?"))
    }

    @Test
    fun takenAwayAndPutBackIsNotNew() {
        assertTrue(post("a", "Hi"))
        now += 4000
        words.removed("a")
        now += 300
        assertFalse(post("a", "Hi"))
        // Read, and an hour later the same word again: that's a message.
        words.removed("a")
        now += 3600_000
        assertTrue(post("a", "Hi"))
    }

    @Test
    fun chatsThatSayWhenEachWasSent() {
        assertTrue(post("a", "ok", sent = 1000))
        now += 5000
        assertTrue("the same word, sent again", post("a", "ok", sent = 6000))
        now += 5000
        assertFalse("a message was deleted: the one before it shows again", post("a", "see you", sent = 1000))
        words.removed("a")
        now += 60_000
        assertFalse("an old one put back a minute later", post("a", "ok", sent = 6000))
        assertTrue(post("a", "ok", sent = 70_000))
    }

    @Test
    fun yourOwnReplyDoesNotPopUp() {
        assertTrue(post("a", "Coming?", sent = 1000))
        now += 3000
        assertFalse(post("a", "Yes, 5 minutes", sent = 4000, mine = true))
        now += 3000
        assertTrue(post("a", "Great", sent = 7000))
    }

    @Test
    fun copiesAndWhatWasAlreadyThere() {
        assertTrue(post("a", "Hi"))
        now += 100
        assertFalse("the same message under another name", post("a-group", "Hi"))
        assertTrue("someone else's", post("b", "Hi", title = "Amma"))
        words.known("c", "chat", "Ravi", "Old one", 0L)
        now += 5000
        assertFalse(post("c", "Old one", title = "Ravi"))
    }

    /** WhatsApp's way: a chat's notification holds its unread messages, each with a sender and a time. */
    private fun chat(key: String, text: String, sent: Long, count: Int, from: String? = "Priya", title: String = "Priya", mine: Boolean = false) =
        words.isNew(key, "com.whatsapp", title, text, sent, mine, count, from)

    @Test
    fun whatsAppPostingTheSameMessageAgain() {
        assertTrue(chat("p", "Hi", 50_000, 1))
        // Amma writes: WhatsApp posts both chats again.
        now += 20_000
        assertTrue(chat("a", "Dinner?", 118_000, 1, from = "Amma", title = "Amma"))
        assertFalse(chat("p", "Hi", 50_000, 1))
        // Swiped away, and put back five minutes later under another name.
        words.removed("p")
        now += 300_000
        assertFalse("the same message, whatever it's called now", chat("p2", "Hi", 50_000, 1))
        // Two in the same second.
        assertTrue(chat("a", "At 8", 118_000, 2, from = "Amma", title = "Amma (2 messages)"))
        assertFalse("edited, not another one", chat("a", "At 9", 118_000, 2, from = "Amma", title = "Amma (2 messages)"))
    }

    @Test
    fun yourAnswerAloneInTheNotification() {
        assertTrue(chat("p", "Coming?", 50_000, 1))
        now += 5000
        assertFalse("only your own words are left in it", chat("p", "Yes", 55_000, 1, from = null))
        now += 5000
        assertTrue(chat("p", "Good", 60_000, 2))
    }

    @Test
    fun anAppAskingNotToAlertAgain() {
        assertTrue(words.isNew("o", "food", "Your order", "Being prepared", 0, false, once = true))
        now += 60_000
        assertFalse(words.isNew("o", "food", "Your order", "On its way", 0, false, once = true))
        words.removed("o")
        now += 60_000
        assertTrue(words.isNew("o", "food", "Your order", "Delivered", 0, false, once = true))
    }

    @Test
    fun aChattyFriendPopsUpOnce() {
        val p = OnePopup { now }
        assertTrue(p.may("priya", "calm"))
        assertEquals(0, p.shown("priya"))
        for (k in 1..4) {
            now += 6000
            assertFalse("message ${k + 1}, seconds later", p.may("priya", "calm"))
        }
        assertTrue("someone else", p.may("amma", "calm"))
        now += 10_000
        assertTrue("later on", p.may("priya", "calm"))
        assertEquals("with what came in between", 4, p.shown("priya"))
        now += 1000
        assertTrue(p.may("priya", "every"))
        p.read("priya")
        assertTrue("read: the next one is a fresh start", p.may("priya", "calm"))
        p.shown("priya")
        now += 3600_000
        assertFalse(p.may("priya", "once"))
    }

    @Test
    fun whatAChatAppSaysAboutItself() {
        assertTrue("WhatsApp Web is active", chatNoise("com.whatsapp", message = false, quiet = true))
        assertFalse(chatNoise("com.whatsapp", message = true, quiet = true))
        assertFalse("a missed call", chatNoise("com.whatsapp", message = false, quiet = false))
        assertFalse(chatNoise("com.bank", message = false, quiet = true))
    }

    @Test
    fun theTimeItWasSent() {
        val n = 1_760_000_000_000L
        assertEquals("the message's own", n - 90_000, sentAt(n - 90_000, n - 5000, n - 100, n))
        assertEquals("else the notification's", n - 5000, sentAt(0, n - 5000, n - 100, n))
        assertEquals("else when it came", n - 100, sentAt(0, 0, n - 100, n))
        assertEquals("a time in seconds can't be", n - 100, sentAt(1_760_000_000L, 0, n - 100, n))
        assertEquals("never in the future", n, sentAt(n + 20_000, 0, n, n))

        val cal = java.util.Calendar.getInstance().apply { set(2026, 5, 10, 21, 41, 0) }
        val t = cal.timeInMillis
        assertEquals("9:41 PM", clockTime(t, false, t + 60_000, java.util.Locale.ENGLISH))
        assertEquals("21:41", clockTime(t, true, t + 60_000, java.util.Locale.ENGLISH))
        assertEquals("Yesterday 9:41 PM", clockTime(t, false, t + 12 * 3600_000L, java.util.Locale.ENGLISH))
        assertEquals("10 Jun 9:41 PM", clockTime(t, false, t + 4 * 86_400_000L, java.util.Locale.ENGLISH))
    }

    @Test
    fun aChatIsOneRowADay() {
        val n = System.currentTimeMillis().let { it - it % 86_400_000L + 43_200_000L }
        fun e(id: Long, key: String, at: Long) = com.nortch.app.media.NotifEntry(id, key, "wa", key, "m$id", at)
        val rows = com.nortch.app.island.withDays(listOf(e(5, "p", n - 1000), e(4, "a", n - 2000), e(3, "p", n - 3000), e(2, "p", n - 86_400_000L), e(1, "a", n - 90_000_000L)), n, together = true)
        assertEquals("Today, Priya (2), Amma, Yesterday, Priya, Amma", 6, rows.size)
        assertEquals(listOf(3L), (rows[1] as com.nortch.app.island.ChatRow).before.map { it.id })
        assertEquals(5L, com.nortch.app.island.entryOf(rows[1])!!.id)
        assertEquals(4L, com.nortch.app.island.entryOf(rows[2])!!.id)
    }

    private fun signs(pkg: String, tagged: Boolean = false, ongoing: Boolean = true, counting: Boolean = false, inCall: Boolean = false, vararg buttons: String) =
        CallSigns(pkg, tagged, ongoing, counting, buttons.toList(), inCall, "com.vendor.phone")

    @Test
    fun aCallIsACallAfterItIsAnswered() {
        // Android's own phone app: tagged while ringing, then only a running clock.
        assertTrue(looksLikeCall(signs("com.android.dialer", tagged = true)))
        assertTrue(looksLikeCall(signs("com.android.dialer", counting = true, inCall = true, buttons = arrayOf("speaker", "mute", "hang up"))))
        assertTrue("the phone app chosen in Settings", looksLikeCall(signs("com.vendor.phone", counting = true)))
        assertTrue("an app's call", looksLikeCall(signs("org.chat", inCall = true, buttons = arrayOf("hang up"))))
    }

    @Test
    fun aStopwatchIsNotACall() {
        assertFalse(looksLikeCall(signs("com.android.deskclock", counting = true, buttons = arrayOf("pause", "lap"))))
        assertFalse("a stopwatch running during a call", looksLikeCall(signs("com.android.deskclock", counting = true, inCall = true, buttons = arrayOf("pause", "lap"))))
        assertFalse("missed call", looksLikeCall(signs("com.android.dialer", ongoing = false, buttons = arrayOf("call back"))))
        assertFalse(looksLikeCall(signs("com.fitness", counting = true, buttons = arrayOf("pause"))))
    }

    @Test
    fun theCallClockNeverStartsOver() {
        val t = 1_000_000_000L
        assertEquals("the app's own clock", t - 60_000, callStart(t - 60_000, true, null, "k", "p", t))
        val going = CallInfo("k", "p", "Amma", false, t - 30_000, null, null, null, null)
        assertEquals("a refresh stamped with now", t - 30_000, callStart(t, false, going, "k", "p", t))
        assertEquals("answered just now", t, callStart(t - 9000, false, going.copy(incoming = true), "k", "p", t))
        assertEquals("a nonsense clock", t, callStart(12_345, true, null, "k", "p", t))
    }

    @Test
    fun theTimerBuzzEndsByItself() {
        val b = buzzPattern(30_000)
        assertTrue("${b.sum()} ms", b.sum() in 25_000..30_000)
        assertEquals("wait, buzz, wait, buzz…", 0, b.size % 2)
        assertEquals(0L, b[0])
    }

    @Test
    fun clubColoursCanBeRead() {
        for (c in Clubs.list + listOf(Clubs.own("Juve", "#000000", "#FFFFFF", "stripes"), Clubs.own("Dark", "#132257", "#000000", "plain"), Clubs.own("", "junk", "", "plain"))) {
            assertTrue("${c.name}: the lit tab on black", Clubs.light(c.glow) >= 0.15)
            assertTrue("${c.name}: white words on a button", Clubs.light(c.accent) <= 0.34)
        }
        assertEquals("KBF", Clubs.initials("Kerala Blasters FC"))
        assertEquals("ARS", Clubs.initials("Arsenal"))
    }
}
