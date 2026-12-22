package com.nortch.app.media

/*
 * What a notification really is: a new message or just an app refreshing the old one, a call
 * or a stopwatch. Plain logic, apart from Android, so tests can check it.
 */

/**
 * Tells a new message from an app posting the same one again. Chat apps do that all the time:
 * they rewrite every chat's notification when one gets a message, take one away and put it
 * straight back, and add your own reply to it. Each of those used to pop up as if new.
 */
internal class NewWords(private val clock: () -> Long) {
    private class Seen(var words: String, var time: Long, var at: Long, var count: Int = 0, var named: Boolean = false, var gone: Long = 0L)

    private val seen = LinkedHashMap<String, Seen>(64, 0.75f, true)

    /** Every message shown lately that says when it was sent: it never counts as new again, whatever the app does with it. */
    private val shown = object : LinkedHashMap<String, Boolean>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Boolean>?) = size > MAX
    }

    /** What's already in the shade when Nortch starts isn't new. */
    fun known(key: String, pkg: String, title: String, text: String, time: Long, count: Int = 0, from: String? = null) {
        seen[key] = Seen(words(pkg, title, text), time, clock(), count, from != null)
        if (time > 0L) shown[print(pkg, from, text, time)] = true
    }

    /**
     * Is this one new? [time] is when the message itself was sent, for apps that say (0 if not);
     * [mine] means the last message in it is your own. [count] is how many messages the chat's
     * notification holds, [from] who sent the last one (null: the app doesn't say, or it's you),
     * and [once] is the app asking not to be alerted again for an update.
     */
    fun isNew(key: String, pkg: String, title: String, text: String, time: Long, mine: Boolean, count: Int = 0, from: String? = null, once: Boolean = false): Boolean {
        val now = clock()
        val w = words(pkg, title, text)
        val was = seen[key]
        // The same words from the same app a moment ago, under another name (a copy for the
        // group, for a watch…).
        val twin = seen.entries.any { (k, s) -> k != key && s.words == w && now - s.at < TWIN && s.gone == 0L }
        val print = print(pkg, from, text, time)
        val fresh = when {
            // (In a chat where the others have names, the one without is you.)
            mine || twin || (time > 0L && from == null && was?.named == true) -> false
            time > 0L && shown.containsKey(print) -> false
            was == null -> true
            // The app says when each message was sent: only a later one is new. (After one is
            // deleted, the message before it is last again: that's not new either.) Two sent in
            // the same second: there's one more than before.
            time > 0L && was.time > 0L -> time > was.time || (time == was.time && count > was.count && was.count > 0)
            // Only an update to what's there, says the app itself.
            once && was.gone == 0L -> false
            was.words != w -> true
            // The same words again: new only if the old one had been gone a while.
            else -> was.gone > 0L && now - was.gone > BACK
        }
        if (time > 0L) shown[print] = true
        seen[key] = Seen(w, maxOf(time, was?.time ?: 0L), if (fresh || was == null) now else was.at, count, from != null || was?.named == true)
        if (seen.size > MAX) seen.remove(seen.keys.first())
        return fresh
    }

    fun removed(key: String) {
        seen[key]?.gone = clock()
    }

    // "Priya (3 messages)" is still Priya, and "Family (3 messages): Amma" still Amma in Family.
    private fun words(pkg: String, title: String, text: String) = pkg + "\u0001" + title.replace(COUNT, "") + "\u0001" + text

    private fun print(pkg: String, from: String?, text: String, time: Long) = "$pkg\u0001${from.orEmpty()}\u0001$time\u0001$text"

    private companion object {
        const val MAX = 400
        const val TWIN = 2500L
        const val BACK = 15_000L
        val COUNT = Regex("""\s*\(\d+[^)]*\)(?=\s*:|\s*$)""")
    }
}

/**
 * One popup per chat. A friend who sends five short messages in a row used to make the island
 * jump five times; now the popup that's up takes the new words in, and once it's gone the same
 * chat stays quiet for a while (its messages still count in the bubble and wait in Alerts).
 */
internal class OnePopup(private val clock: () -> Long) {
    private class Chat(var at: Long, var missed: Int = 0)

    private val chats = LinkedHashMap<String, Chat>()

    /**
     * May this chat pop up again? [mode]: "calm" (once in a while), "once" (not until you've
     * read it) or "every". A no is counted, for the next popup's "3 new".
     */
    fun may(key: String, mode: String): Boolean {
        val c = chats[key] ?: return true
        val ok = when (mode) {
            "every" -> true
            "once" -> false
            else -> clock() - c.at >= REST
        }
        if (!ok) c.missed++
        return ok
    }

    /** It's popping up now. Returns how many messages came quietly since the last time. */
    fun shown(key: String): Int {
        val missed = chats[key]?.missed ?: 0
        chats.remove(key)
        chats[key] = Chat(clock())
        if (chats.size > 200) chats.remove(chats.keys.first())
        return missed
    }

    /** Read (or cleared): its next message is a fresh start. */
    fun read(key: String) {
        chats.remove(key)
    }

    companion object {
        /** From one popup of a chat to its next. */
        const val REST = 30_000L
    }
}

/** How long after Android got it a message may still pop up. Later than this it's old news: it waits in Alerts. */
internal const val LATE = 8_000L

/** What a chat app posts besides messages ("WhatsApp Web is active", "Checking for new messages"…): quiet, and not a message. */
internal fun chatNoise(pkg: String, message: Boolean, quiet: Boolean) = !message && quiet && CHAT_APPS.any { pkg.startsWith(it) }

private val CHAT_APPS = listOf("com.whatsapp", "org.telegram", "org.thunderdog", "org.thoughtcrime.securesms", "com.facebook.orca", "com.instagram", "com.snapchat", "com.discord", "com.google.android.apps.messaging", "com.truecaller")

/**
 * When a message was sent: its own time if the app says, else the notification's, else when it
 * came. (Some apps leave it at zero, or give a time that can't be.)
 */
internal fun sentAt(message: Long, shown: Long, posted: Long, now: Long): Long {
    fun ok(t: Long) = t in (now - 30L * 86_400_000L)..(now + 60_000L)
    val t = when {
        ok(message) -> message
        ok(shown) -> shown
        ok(posted) -> posted
        else -> now
    }
    return t.coerceAtMost(now)
}

/** Just the time: "9:41 PM" or "21:41", as the phone is set. */
internal fun hourTime(t: Long, h24: Boolean, locale: java.util.Locale = java.util.Locale.getDefault()): String =
    java.text.SimpleDateFormat(if (h24) "HH:mm" else "h:mm a", locale).format(java.util.Date(t)).uppercase(locale)

/** The time on a message: "9:41 PM", or with its day if that wasn't today. */
internal fun clockTime(t: Long, h24: Boolean, now: Long = System.currentTimeMillis(), locale: java.util.Locale = java.util.Locale.getDefault()): String {
    val day = java.text.SimpleDateFormat("yyyyDDD", java.util.Locale.ROOT)
    val time = hourTime(t, h24, locale)
    return when (day.format(java.util.Date(t))) {
        day.format(java.util.Date(now)) -> time
        day.format(java.util.Date(now - 86_400_000L)) -> "Yesterday $time"
        else -> java.text.SimpleDateFormat("d MMM", locale).format(java.util.Date(t)) + " " + time
    }
}

/** What a notification shows about a possible call. */
internal class CallSigns(
    val pkg: String,
    /** Tagged as a call by the app (category, or Android's call style). */
    val tagged: Boolean,
    val ongoing: Boolean,
    /** It shows a running clock, counting up. */
    val counting: Boolean,
    /** Its buttons, in lower case. */
    val buttons: List<String>,
    /** The phone's sound is in call mode right now. */
    val inCall: Boolean,
    /** The phone app chosen in Android's settings ("" if unknown). */
    val phoneApp: String,
)

/**
 * Is it a call? The phone app itself tags only the *ringing* one: once you've answered, its
 * notification is just a running clock — which Nortch took for a stopwatch, so the call never
 * got smaller. So the phone app's running clock counts too, and so does another app's when it
 * has a hang-up button while the phone is in a call.
 */
internal fun looksLikeCall(s: CallSigns): Boolean {
    if (s.tagged) return true
    if (!s.ongoing) return false
    val phone = s.pkg == s.phoneApp || PHONE_APPS.any { s.pkg == it } || s.pkg.contains("incallui")
    val hangUp = s.buttons.any { b -> HANG_UP.any { b.contains(it) } }
    return if (phone) s.counting || hangUp || s.inCall else hangUp && (s.counting || s.inCall)
}

private val PHONE_APPS = listOf(
    "com.android.dialer", "com.google.android.dialer", "com.samsung.android.dialer", "com.samsung.android.incallui",
    "com.android.incallui", "com.android.phone", "com.android.server.telecom", "com.oneplus.dialer", "com.oplus.dialer",
    "com.asus.contacts", "com.huawei.contacts", "com.hihonor.contacts", "com.truecaller", "com.transsion.dialer", "com.sh.smart.caller",
)

private val HANG_UP = listOf("hang up", "end call", "hangup", "leave call", "disconnect", "कॉल काटें", "समाप्त", "துண்டி", "முடி")

/** Since when the call has been going: the app's own clock, else when Nortch first saw it answered. */
internal fun callStart(shown: Long, counting: Boolean, before: CallInfo?, key: String, pkg: String, now: Long): Long {
    // A running clock starts exactly when the call was answered.
    if (counting && shown in (now - 24 * 3600_000L)..(now + 1000L)) return shown.coerceAtMost(now)
    // Without one, an app may stamp each refresh with the time of the refresh: keep the first.
    if (before != null && !before.incoming && (before.key == key || before.pkg == pkg)) return before.since
    return now
}
