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
    private class Seen(var words: String, var time: Long, var at: Long, var gone: Long = 0L)

    private val seen = LinkedHashMap<String, Seen>(64, 0.75f, true)

    /** What's already in the shade when Nortch starts isn't new. */
    fun known(key: String, pkg: String, title: String, text: String, time: Long) {
        seen[key] = Seen(words(pkg, title, text), time, clock())
    }

    /**
     * Is this one new? [time] is when the message itself was sent, for apps that say (0 if not);
     * [mine] means the last message in it is your own.
     */
    fun isNew(key: String, pkg: String, title: String, text: String, time: Long, mine: Boolean): Boolean {
        val now = clock()
        val w = words(pkg, title, text)
        val was = seen[key]
        // The same words from the same app a moment ago, under another name (a copy for the
        // group, for a watch…).
        val twin = seen.entries.any { (k, s) -> k != key && s.words == w && now - s.at < TWIN && s.gone == 0L }
        val fresh = when {
            mine || twin -> false
            was == null -> true
            // The app says when each message was sent: only a later one is new. (After one is
            // deleted, the message before it is last again: that's not new either.)
            time > 0L && was.time > 0L -> time > was.time
            was.words != w -> true
            // The same words again: new only if the old one had been gone a while.
            else -> was.gone > 0L && now - was.gone > BACK
        }
        seen[key] = Seen(w, maxOf(time, was?.time ?: 0L), if (fresh || was == null) now else was.at)
        if (seen.size > MAX) seen.remove(seen.keys.first())
        return fresh
    }

    fun removed(key: String) {
        seen[key]?.gone = clock()
    }

    // "Priya (3 messages)" is still Priya.
    private fun words(pkg: String, title: String, text: String) = pkg + "\u0001" + title.replace(COUNT, "") + "\u0001" + text

    private companion object {
        const val MAX = 400
        const val TWIN = 2500L
        const val BACK = 15_000L
        val COUNT = Regex("""\s*\(\d+[^)]*\)\s*:?\s*$""")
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
