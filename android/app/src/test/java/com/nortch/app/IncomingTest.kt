package com.nortch.app

import com.nortch.app.data.Clubs
import com.nortch.app.island.buzzPattern
import com.nortch.app.media.CallInfo
import com.nortch.app.media.CallSigns
import com.nortch.app.media.NewWords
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
