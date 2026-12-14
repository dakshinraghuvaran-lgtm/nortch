package com.nortch.app.media

import android.app.Notification
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Icon
import android.os.Build
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.nortch.app.data.Badges
import kotlinx.coroutines.flow.MutableStateFlow

/** A notification worth showing in the island for a moment. */
data class Alert(val id: String, val pkg: String, val title: String, val text: String, val icon: ImageBitmap?, val at: Long, val key: String)

/** Something in progress (a download, an upload, an export…) from a notification's progress bar. */
data class Progress(val key: String, val pkg: String, val title: String, val progress: Int, val max: Int, val indeterminate: Boolean, val done: Boolean = false)

/** A phone or WhatsApp call: ringing ([incoming]) or going on (since [since]). */
data class CallInfo(
    val key: String,
    val pkg: String,
    val name: String,
    val incoming: Boolean,
    val since: Long,
    val icon: ImageBitmap?,
    val answer: android.app.PendingIntent?,
    val decline: android.app.PendingIntent?,
    val open: android.app.PendingIntent?,
)

/**
 * A timer (counting down to [endsAt]) or stopwatch (counting up from [base]), wall-clock ms.
 * [fixed] is the time shown while it's paused (or when the app shows only text).
 */
data class TimerInfo(val key: String, val pkg: String, val title: String, val endsAt: Long, val base: Long, val countDown: Boolean, val open: android.app.PendingIntent?, val fixed: String? = null)

object Notifs {
    val alert = MutableStateFlow<Alert?>(null)
    val progress = MutableStateFlow<Progress?>(null)
    val call = MutableStateFlow<CallInfo?>(null)
    val timer = MutableStateFlow<TimerInfo?>(null)

    fun send(pi: android.app.PendingIntent?) {
        try {
            pi?.send()
        } catch (_: Exception) {
        }
    }
    var service: NotifListener? = null

    /** Opens the app behind an alert (its own tap action). */
    fun open(alert: Alert) {
        val s = service ?: return
        try {
            s.getActiveNotifications(arrayOf(alert.key)).firstOrNull()?.notification?.contentIntent?.send()
        } catch (_: Exception) {
        }
    }
}

/**
 * Notification access: lets Nortch see what's playing in other apps (media sessions),
 * count unread notifications for the icon badges, show new messages and download
 * progress in the island. Nothing is stored or sent anywhere.
 */
class NotifListener : NotificationListenerService() {
    private val seen = HashSet<String>()
    /** Pictures are decoded off the main thread; the island shows first, the picture fills in. */
    private val bg = java.util.concurrent.Executors.newSingleThreadExecutor()
    private val main = android.os.Handler(android.os.Looper.getMainLooper())

    override fun onListenerConnected() {
        Notifs.service = this
        MediaHub.listenerReady()
        recount()
        // What's already there isn't new.
        try {
            activeNotifications?.forEach { seen += it.key }
        } catch (_: Exception) {
        }
    }

    override fun onListenerDisconnected() {
        if (Notifs.service == this) Notifs.service = null
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        sbn ?: return
        recount()
        val n = sbn.notification ?: return
        if (sbn.packageName == packageName) return
        val extras = n.extras
        // Calls → answer / decline in the island, then the call timer.
        if (isCall(n)) {
            val c = callOf(sbn, n)
            Notifs.call.value = c
            bg.execute {
                val icon = iconOf(n) ?: return@execute
                main.post { if (Notifs.call.value?.key == c.key && Notifs.call.value?.icon == null) Notifs.call.value = Notifs.call.value?.copy(icon = icon) }
            }
            return
        }
        // Timers and stopwatches (Clock apps, cooking/workout timers…).
        val tm = timerOf(sbn, n)
        if (tm != null) {
            Notifs.timer.value = tm
            return
        } else if (Notifs.timer.value?.key == sbn.key) Notifs.timer.value = null
        // Progress bars → the island's live activity.
        val max = extras.getInt(Notification.EXTRA_PROGRESS_MAX, 0)
        val indeterminate = extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE, false)
        if ((max > 0 || indeterminate) && n.category != Notification.CATEGORY_TRANSPORT) {
            val p = extras.getInt(Notification.EXTRA_PROGRESS, 0)
            Notifs.progress.value = Progress(sbn.key, sbn.packageName, title(n), p, max, indeterminate)
            return
        }
        val prev = Notifs.progress.value
        if (prev != null && prev.key == sbn.key) {
            // Same notification, no bar any more: it finished.
            Notifs.progress.value = prev.copy(done = true, progress = prev.max)
        }
        // New, real messages → a short alert in the island.
        val fresh = seen.add(sbn.key) || (n.flags and Notification.FLAG_ONLY_ALERT_ONCE == 0 && n.`when` > System.currentTimeMillis() - 3000)
        val quiet = sbn.isOngoing || n.flags and Notification.FLAG_GROUP_SUMMARY != 0 ||
            n.category == Notification.CATEGORY_TRANSPORT || n.category == Notification.CATEGORY_SERVICE ||
            n.category == Notification.CATEGORY_PROGRESS || n.category == Notification.CATEGORY_SYSTEM
        if (!fresh || quiet) return
        val ranking = Ranking()
        val important = try {
            // Every app's messages (quiet ones too), but not silent ones, and not during Do Not Disturb.
            currentRanking.getRanking(sbn.key, ranking) && ranking.importance >= android.app.NotificationManager.IMPORTANCE_LOW && !ranking.isAmbient && ranking.matchesInterruptionFilter()
        } catch (_: Exception) {
            true
        }
        if (!important) return
        val t = title(n)
        val text = bodyOf(n)
        if (t.isBlank() && text.isBlank()) return
        val a = Alert(sbn.key + n.`when`, sbn.packageName, t, text, null, System.currentTimeMillis(), sbn.key)
        Notifs.alert.value = a
        bg.execute {
            val icon = iconOf(n) ?: return@execute
            main.post { if (Notifs.alert.value?.id == a.id) Notifs.alert.value = a.copy(icon = icon) }
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        sbn ?: return
        seen.remove(sbn.key)
        recount()
        if (Notifs.call.value?.key == sbn.key) Notifs.call.value = null
        if (Notifs.timer.value?.key == sbn.key) Notifs.timer.value = null
        lastLook.remove(sbn.key)
        val prev = Notifs.progress.value
        if (prev != null && prev.key == sbn.key && !prev.done) {
            // A bar that went away near the end usually means it finished.
            val nearly = prev.max > 0 && prev.progress >= prev.max * 0.9
            Notifs.progress.value = if (nearly) prev.copy(done = true, progress = prev.max) else null
        }
    }

    /* ---------------- timers ---------------- */

    private val timeRe = Regex("""(?<![\d:])(\d{1,2}:)?\d{1,2}:\d{2}(?![\d:])""")
    private val lastLook = HashMap<String, Pair<Long, TimerInfo?>>()

    private fun timerOf(sbn: StatusBarNotification, n: Notification): TimerInfo? {
        val e = n.extras
        val pkg = sbn.packageName
        val chrono = e.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER, false) && n.category != Notification.CATEGORY_TRANSPORT
        val clocky = pkg.contains("clock", true) || pkg.contains("timer", true) || pkg.contains("alarm", true) ||
            n.category == "stopwatch" || (n.category == Notification.CATEGORY_ALARM && sbn.isOngoing)
        if (!chrono && !(clocky && sbn.isOngoing)) return null
        val actions = n.actions?.map { it.title?.toString()?.lowercase().orEmpty() } ?: emptyList()
        val paused = actions.any { it.contains("resume") || it == "start" || it.contains("continue") } && actions.none { it.contains("pause") }
        val label = title(n).ifBlank { "Timer" }
        val texts = listOfNotNull(e.getCharSequence(Notification.EXTRA_TITLE), e.getCharSequence(Notification.EXTRA_TEXT), e.getCharSequence(Notification.EXTRA_SUB_TEXT)).joinToString(" ")
        if (chrono) {
            val down = e.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN, false)
            return TimerInfo(sbn.key, pkg, label, if (down) n.`when` else 0L, n.`when`, down, n.contentIntent, if (paused) timeRe.find(texts)?.value else null)
        }
        // Custom layouts (Google, Samsung, Xiaomi Clock…): look inside for the ticking clock.
        // Throttled: at most every 1.5 s per notification, unless pause/resume changed.
        val now = System.currentTimeMillis()
        lastLook[sbn.key]?.let { (at, info) -> if (now - at < 1500 && info != null && (info.fixed != null) == paused) return info }
        var base = 0L
        var down = false
        var shown: String? = null
        val rv = n.bigContentView ?: n.contentView ?: n.headsUpContentView
        if (rv != null) try {
            val root = android.widget.FrameLayout(this)
            val v = rv.apply(this, root)
            fun walk(x: android.view.View) {
                if (x is android.widget.Chronometer && base == 0L) {
                    base = x.base
                    if (Build.VERSION.SDK_INT >= 24) down = x.isCountDown
                    shown = x.text?.toString()
                } else if (x is android.widget.TextView && shown == null) {
                    timeRe.find(x.text ?: "")?.let { shown = it.value }
                }
                if (x is android.view.ViewGroup) for (k in 0 until x.childCount) walk(x.getChildAt(k))
            }
            walk(v)
        } catch (_: Throwable) {
        }
        if (shown == null) shown = timeRe.find(texts)?.value
        val info = when {
            base != 0L && !paused -> {
                // The chronometer counts on the elapsed-time clock: convert to wall-clock time.
                val wall = now + (base - android.os.SystemClock.elapsedRealtime())
                TimerInfo(sbn.key, pkg, label, if (down) wall else 0L, wall, down, n.contentIntent)
            }
            shown != null -> TimerInfo(sbn.key, pkg, label, 0L, 0L, false, n.contentIntent, shown)
            clocky -> TimerInfo(sbn.key, pkg, label, 0L, 0L, false, n.contentIntent, if (paused) "Paused" else "")
            else -> null
        }
        lastLook[sbn.key] = now to info
        if (lastLook.size > 20) lastLook.keys.firstOrNull()?.let { lastLook.remove(it) }
        return info
    }

    /** The message text, whichever way the app wrote it (plain, big text, inbox, chat). */
    private fun bodyOf(n: Notification): String {
        val e = n.extras
        e.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.takeIf { it.isNotBlank() }?.let { return it }
        e.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.takeIf { it.isNotBlank() }?.let { return it }
        e.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.lastOrNull()?.toString()?.takeIf { it.isNotBlank() }?.let { return it }
        @Suppress("DEPRECATION")
        val msgs = e.getParcelableArray(Notification.EXTRA_MESSAGES)
        (msgs?.lastOrNull() as? android.os.Bundle)?.getCharSequence("text")?.toString()?.let { return it }
        return ""
    }

    private fun isCall(n: Notification): Boolean {
        if (n.category == Notification.CATEGORY_CALL) return true
        if (Build.VERSION.SDK_INT >= 31 && n.extras.containsKey(Notification.EXTRA_CALL_TYPE)) return true
        return n.extras.getString(Notification.EXTRA_TEMPLATE)?.contains("CallStyle") == true
    }

    private val answerWords = listOf("answer", "accept", "pick up", "उठाएं", "ஏற்க", "பதில்")
    private val declineWords = listOf("decline", "reject", "hang up", "end", "dismiss", "अस्वीकार", "நிராகரி", "துண்டி")

    private fun callOf(sbn: StatusBarNotification, n: Notification): CallInfo {
        val actions = n.actions ?: emptyArray()
        fun find(words: List<String>) = actions.firstOrNull { a -> val t = a.title?.toString()?.lowercase().orEmpty(); words.any { t.contains(it) } }?.actionIntent
        var answer = find(answerWords)
        var decline = find(declineWords)
        val type = if (Build.VERSION.SDK_INT >= 31) n.extras.getInt(Notification.EXTRA_CALL_TYPE, 0) else 0
        // Call style: incoming = 1 (decline first, answer last), ongoing = 2.
        val incoming = when (type) {
            1, 3 -> true
            2 -> false
            else -> answer != null || (!sbn.isOngoing && n.fullScreenIntent != null)
        }
        if (incoming && answer == null && actions.size >= 2) answer = actions.last().actionIntent
        if (decline == null && actions.isNotEmpty()) decline = actions.first().actionIntent
        val name = when {
            Build.VERSION.SDK_INT >= 33 -> n.extras.getParcelable(Notification.EXTRA_CALL_PERSON, android.app.Person::class.java)?.name?.toString()
            Build.VERSION.SDK_INT >= 31 -> @Suppress("DEPRECATION") n.extras.getParcelable<android.app.Person>(Notification.EXTRA_CALL_PERSON)?.name?.toString()
            else -> null
        }
        return CallInfo(
            sbn.key, sbn.packageName, (name ?: title(n)).ifBlank { "Call" }, incoming,
            if (n.`when` > 0) n.`when` else System.currentTimeMillis(), null,
            if (incoming) answer else null, decline, n.contentIntent ?: n.fullScreenIntent,
        )
    }

    private fun title(n: Notification): String =
        (n.extras.getCharSequence(Notification.EXTRA_TITLE) ?: n.extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE))?.toString().orEmpty()

    private fun iconOf(n: Notification): ImageBitmap? = try {
        val icon: Icon? = n.getLargeIcon()
        val d = icon?.loadDrawable(this) ?: return null
        val size = (40 * resources.displayMetrics.density).toInt()
        val b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        d.setBounds(0, 0, size, size)
        d.draw(Canvas(b))
        b.asImageBitmap()
    } catch (_: Exception) {
        null
    }

    /** Unread notifications per app, for the icon badges. */
    private fun recount() {
        val list = try {
            activeNotifications ?: return
        } catch (_: Exception) {
            return
        }
        val counts = HashMap<String, Int>()
        for (s in list) {
            val n = s.notification ?: continue
            if (s.isOngoing || n.flags and Notification.FLAG_GROUP_SUMMARY != 0) continue
            if (Build.VERSION.SDK_INT >= 26) {
                val r = Ranking()
                if (currentRanking.getRanking(s.key, r) && !r.canShowBadge()) continue
            }
            val num = if (n.number > 0) n.number else 1
            counts[s.packageName] = (counts[s.packageName] ?: 0) + num
        }
        Badges.counts.value = counts
    }
}
