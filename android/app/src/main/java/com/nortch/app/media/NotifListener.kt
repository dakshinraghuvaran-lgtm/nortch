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
import com.nortch.app.data.Prefs
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * A notification worth showing in the island for a moment. [at] is when it was sent (the time
 * it shows), [came] when Nortch got it, [count] how many messages from this chat it stands for.
 */
data class Alert(
    val id: String, val pkg: String, val title: String, val text: String, val icon: ImageBitmap?, val at: Long, val key: String,
    val tap: android.app.PendingIntent? = null, val hold: Long = 4500, val count: Int = 1, val came: Long = System.currentTimeMillis(),
)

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

    /**
     * Messages that came while something else was in the island (music, a timer, a call):
     * shown, and then kept as a little bubble beside it until you look. [waiting] is the
     * newest, [waitingCount] how many came.
     */
    val waiting = MutableStateFlow<Alert?>(null)
    val waitingCount = MutableStateFlow(0)

    /**
     * Several messages at once: each chat gets its moment (at least [MIN_SHOW]) before the next
     * slides in. One popup per chat: more from the same one go into it (see [OnePopup]).
     */
    private val queue = ArrayDeque<Alert>()
    private var shownAt = 0L
    private val handler by lazy { android.os.Handler(android.os.Looper.getMainLooper()) }
    private const val MIN_SHOW = 1700L
    private val advance = Runnable { next() }
    private val popups = OnePopup { android.os.SystemClock.elapsedRealtime() }

    /** Shows [a], unless its chat has popped up enough. */
    fun post(a: Alert, mode: String = "every") {
        val now = android.os.SystemClock.uptimeMillis()
        val cur = alert.value
        // Its chat is on screen right now: the new words go into the same popup.
        if (cur != null && cur.key == a.key) {
            alert.value = a.copy(id = cur.id, icon = a.icon ?: cur.icon, count = cur.count + a.count)
            return
        }
        // Or it's about to be.
        val k = queue.indexOfFirst { it.key == a.key }
        if (k >= 0) {
            queue[k] = a.copy(icon = a.icon ?: queue[k].icon, count = queue[k].count + a.count)
            return
        }
        if (!popups.may(a.key, mode)) return
        val b = a.copy(count = a.count + popups.shown(a.key))
        if (cur == null || now - shownAt >= MIN_SHOW) {
            show(b)
            return
        }
        queue.addLast(b)
        while (queue.size > 4) queue.removeFirst()
        handler.removeCallbacks(advance)
        handler.postAtTime(advance, shownAt + MIN_SHOW)
    }

    private fun show(a: Alert) {
        alert.value = a
        shownAt = android.os.SystemClock.uptimeMillis()
        if (queue.isNotEmpty()) {
            handler.removeCallbacks(advance)
            handler.postAtTime(advance, shownAt + MIN_SHOW)
        }
    }

    private fun next() {
        val now = System.currentTimeMillis()
        // (One that waited too long is old news.)
        while (queue.isNotEmpty()) {
            val n = queue.removeFirst()
            if (now - n.came <= LATE + 2000) {
                show(n)
                return
            }
        }
    }

    /** The screen was off: messages from back then don't pop up late (they're in Alerts). */
    fun forgetStale() {
        val now = System.currentTimeMillis()
        queue.removeAll { now - it.came > LATE }
        alert.value?.let { if (now - it.came > LATE) alert.value = null }
    }

    /** A picture decoded after the message was posted: fill it in, showing or waiting. */
    fun fillIcon(key: String, icon: ImageBitmap) {
        alert.value?.let { if (it.key == key && it.icon == null) alert.value = it.copy(icon = icon) }
        val k = queue.indexOfFirst { it.key == key }
        if (k >= 0 && queue[k].icon == null) queue[k] = queue[k].copy(icon = icon)
    }

    /** Read, or cleared, somewhere else: its bubble (and its turn in the queue) goes too. */
    fun gone(key: String) {
        queue.removeAll { it.key == key }
        popups.read(key)
        if (waiting.value?.key == key) seen()
    }

    private val hangUp = Runnable { call.value = null }

    /** A call as its app shows it now. The picture found earlier stays while it's refreshed. */
    fun call(c: CallInfo) {
        handler.removeCallbacks(hangUp)
        val was = call.value
        call.value = if (c.icon == null && was != null && was.name == c.name) c.copy(icon = was.icon) else c
    }

    /** It's over — unless the app is only swapping its notification, and is back in a moment. */
    fun callEnded(key: String) {
        if (call.value?.key != key) return
        handler.removeCallbacks(hangUp)
        handler.postDelayed(hangUp, 600)
    }

    fun unseen(a: Alert) {
        waiting.value = a
        waitingCount.value = waitingCount.value + 1
    }

    fun seen() {
        waiting.value = null
        waitingCount.value = 0
    }

    /** The app, for sending tap actions when the listener isn't connected. */
    var app: android.content.Context? = null

    /**
     * Runs a notification's action (open the chat, answer the call…). On Android 14+ the
     * island says it may open the app from the background, so taps always work.
     */
    fun send(pi: android.app.PendingIntent?): Boolean {
        pi ?: return false
        return try {
            val c = service ?: app
            if (Build.VERSION.SDK_INT >= 34 && c != null) {
                val o = android.app.ActivityOptions.makeBasic()
                @Suppress("DEPRECATION")
                o.setPendingIntentBackgroundActivityStartMode(android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
                pi.send(c, 0, null, null, null, null, o.toBundle())
            } else pi.send()
            true
        } catch (_: Exception) {
            false
        }
    }
    var service: NotifListener? = null

    /**
     * Answers through a notification's own reply button ([action] has a text box): the words go
     * into the app exactly as if you'd typed them in Android's notification shade.
     */
    fun reply(action: Notification.Action, text: String): Boolean {
        val c = service ?: app ?: return false
        val inputs = action.remoteInputs ?: return false
        if (inputs.isEmpty() || text.isBlank()) return false
        return try {
            val intent = android.content.Intent().addFlags(android.content.Intent.FLAG_RECEIVER_FOREGROUND)
            val results = android.os.Bundle()
            for (ri in inputs) results.putCharSequence(ri.resultKey, text)
            android.app.RemoteInput.addResultsToIntent(inputs, intent, results)
            if (Build.VERSION.SDK_INT >= 28) android.app.RemoteInput.setResultsSource(intent, android.app.RemoteInput.SOURCE_FREE_FORM_INPUT)
            action.actionIntent.send(c, 0, intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    /** Opens the app behind an alert (its own tap action), else the app itself. */
    fun open(alert: Alert) {
        val pi = alert.tap ?: try {
            service?.getActiveNotifications(arrayOf(alert.key))?.firstOrNull()?.notification?.contentIntent
        } catch (_: Exception) {
            null
        }
        if (send(pi)) return
        val c = service ?: app ?: return
        try {
            c.packageManager.getLaunchIntentForPackage(alert.pkg)?.let { c.startActivity(it.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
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
    /** Pictures are decoded off the main thread; the island shows first, the picture fills in. */
    private val bg = java.util.concurrent.Executors.newSingleThreadExecutor()
    private val main = android.os.Handler(android.os.Looper.getMainLooper())

    override fun onListenerConnected() {
        Notifs.service = this
        MediaHub.listenerReady()
        recount()
        // What's already there isn't new.
        try {
            activeNotifications?.forEach { sb ->
                val nn = sb.notification ?: return@forEach
                val last = lastMessage(nn)
                words.known(sb.key, sb.packageName, title(nn), bodyOf(nn), last.sent, last.count, last.from)
                // A call already going on when Nortch starts.
                if (sb.packageName != packageName && Notifs.call.value == null && isCall(sb, nn)) Notifs.call(callOf(sb, nn))
            }
        } catch (_: Exception) {
        }
    }

    override fun onListenerDisconnected() {
        if (Notifs.service == this) Notifs.service = null
        main.removeCallbacks(recountRun)
        counting = false
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        sbn ?: return
        goneSoon.remove(sbn.key)?.let { main.removeCallbacks(it) }
        recountSoon()
        val n = sbn.notification ?: return
        if (sbn.packageName == packageName) return
        val extras = n.extras
        // Calls → answer / decline in the island, then the call timer.
        if (isCall(sbn, n)) {
            val c = callOf(sbn, n)
            Notifs.call(c)
            if (Notifs.timer.value?.key == sbn.key) Notifs.timer.value = null
            if (Notifs.call.value?.icon == null) bg.execute {
                val icon = iconOf(n) ?: return@execute
                main.post { if (Notifs.call.value?.key == c.key && Notifs.call.value?.icon == null) Notifs.call.value = Notifs.call.value?.copy(icon = icon) }
            }
            return
        }
        // It was a call, and now isn't ("Missed call").
        Notifs.callEnded(sbn.key)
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
        val finished = prev != null && prev.key == sbn.key
        // Same notification, no bar any more: it finished.
        if (finished && prev?.done == false) Notifs.progress.value = prev.copy(done = true, progress = prev.max)
        // New, real messages → a short alert in the island, and the history.
        val quiet = sbn.isOngoing || n.flags and Notification.FLAG_GROUP_SUMMARY != 0 ||
            n.category == Notification.CATEGORY_TRANSPORT || n.category == Notification.CATEGORY_SERVICE ||
            n.category == Notification.CATEGORY_PROGRESS || n.category == Notification.CATEGORY_SYSTEM
        if (quiet) return
        val t = title(n)
        val text = bodyOf(n)
        if (t.isBlank() && text.isBlank()) return
        // A new message, or only an app refreshing the old one (see [NewWords])?
        val last = lastMessage(n)
        val once = n.flags and Notification.FLAG_ONLY_ALERT_ONCE != 0
        val fresh = words.isNew(sbn.key, sbn.packageName, t, text, last.sent, last.mine, last.count, last.from, once)
        val now = System.currentTimeMillis()
        // When it was really sent: that's the time it shows, here and in Alerts.
        val sent = sentAt(last.sent, n.`when`, sbn.postTime, now)
        // History: every app's notifications (quiet ones too). The same message again, or your
        // own reply, isn't another one.
        val replyBtn = replyOf(n)
        val kept = when {
            !Prefs.now.island.history -> null
            fresh -> NotifHistory.add(sbn.key, sbn.packageName, t, text, n.contentIntent, replyBtn, sent)
            else -> {
                NotifHistory.refresh(sbn.key, n.contentIntent, replyBtn)
                null
            }
        }
        if (kept != null) com.nortch.app.util.Backup.daily(this)
        var a: Alert? = null
        // (A finished download already says "Done" in the island. And one that Android handed
        // over late — the phone was asleep — isn't news any more: it waits in Alerts.)
        if (fresh && !finished && now - sbn.postTime < LATE) {
            val ranking = Ranking()
            val always = Prefs.now.island.alertsAlways
            val message = last.count > 0 || n.category == Notification.CATEGORY_MESSAGE || replyBtn != null
            val important = try {
                // Every app's messages — silenced and minimised ones too, and (unless turned off
                // in Settings) during Do Not Disturb: the island may be the only place you see them.
                // Only apps whose notifications are blocked are left out, and what a chat app
                // says about itself ("WhatsApp Web is active").
                !currentRanking.getRanking(sbn.key, ranking) ||
                    (ranking.importance != android.app.NotificationManager.IMPORTANCE_NONE && (always || ranking.matchesInterruptionFilter()) &&
                        !chatNoise(sbn.packageName, message, ranking.importance <= android.app.NotificationManager.IMPORTANCE_LOW))
            } catch (_: Exception) {
                true
            }
            if (important) {
                // Android shows its own popup for this one as well (Settings can help stop that).
                if (message && Build.VERSION.SDK_INT >= 24 && ranking.importance >= android.app.NotificationManager.IMPORTANCE_HIGH) {
                    Doubles.saw(sbn.packageName, if (Build.VERSION.SDK_INT >= 26) n.channelId else null)
                }
                // The sender's picture, if we already have it, goes in straight away.
                val pic = NotifHistory.pictures.value["${sbn.packageName}|${t.take(200)}"]
                a = Alert(sbn.key + now, sbn.packageName, t, text, pic, sent, sbn.key, n.contentIntent, came = now)
                Notifs.post(a, Prefs.now.island.chatPopups)
                Notifs.unseen(a)
            }
        }
        // The picture (a contact photo…) is decoded off the main thread, then filled in —
        // once per person for the history (a busy group doesn't decode it every message).
        val sender = "${sbn.packageName}|${t.take(200)}"
        val known = NotifHistory.pictures.value[sender]
        val needPicture = kept != null && known == null
        if (!needPicture && (a == null || known != null)) return
        bg.execute {
            val icon = iconOf(n) ?: return@execute
            main.post {
                if (a != null) Notifs.fillIcon(a.key, icon)
                if (kept != null) NotifHistory.setPicture(sender, icon)
            }
        }
    }

    /** The app's own "reply" button, if it has one with a text box (WhatsApp, Messages, Telegram…). */
    private fun replyOf(n: Notification): Notification.Action? {
        fun ok(a: Notification.Action?) = a?.remoteInputs?.any { it.allowFreeFormInput } == true
        n.actions?.firstOrNull { ok(it) }?.let { return it }
        return try {
            Notification.WearableExtender(n).actions.firstOrNull { ok(it) }
        } catch (_: Throwable) {
            null
        }
    }

    private val words = NewWords { android.os.SystemClock.elapsedRealtime() }

    /** The last message in a chat's notification: when it was [sent] (0 if the app doesn't say), who it's [from], and how many the notification holds. */
    private class Last(val sent: Long, val mine: Boolean, val from: String?, val count: Int)

    private fun lastMessage(n: Notification): Last = try {
        @Suppress("DEPRECATION")
        val all = n.extras.getParcelableArray(Notification.EXTRA_MESSAGES)?.mapNotNull { it as? android.os.Bundle }.orEmpty()
        fun from(b: android.os.Bundle) = b.getCharSequence("sender")?.toString()?.takeIf { it.isNotBlank() }
        val last = all.lastOrNull()
        // Your own have no sender — believed only when the others do have one.
        Last(last?.getLong("time") ?: 0L, last != null && from(last) == null && all.any { from(it) != null }, last?.let { from(it) }, all.size)
    } catch (_: Throwable) {
        Last(0L, false, null, 0)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        sbn ?: return
        words.removed(sbn.key)
        val key = sbn.key
        goneSoon.remove(key)?.let { main.removeCallbacks(it) }
        // Taken away for good (read, or cleared), not just swapped for a newer one?
        val r = Runnable {
            goneSoon.remove(key)
            Notifs.gone(key)
        }
        goneSoon[key] = r
        main.postDelayed(r, 1500)
        recountSoon()
        Notifs.callEnded(key)
        if (Notifs.timer.value?.key == sbn.key) Notifs.timer.value = null
        lastLook.remove(sbn.key)
        textSeen.remove(sbn.key)
        latest.remove(sbn.key)
        recheck.remove(sbn.key)?.let { main.removeCallbacks(it) }
        val prev = Notifs.progress.value
        if (prev != null && prev.key == sbn.key && !prev.done) {
            // A bar that went away near the end usually means it finished.
            val nearly = prev.max > 0 && prev.progress >= prev.max * 0.9
            Notifs.progress.value = if (nearly) prev.copy(done = true, progress = prev.max) else null
        }
    }

    /* ---------------- timers ---------------- */

    private val timeRe = Regex("""(?<![\d:])(\d{1,2}:)?\d{1,2}:\d{2}(?![\d:])""")
    private val clockWords = Regex("""(?i)\b(am|pm)\b|a\.m\.|p\.m\.""")
    private val lastLook = HashMap<String, Pair<Long, TimerInfo?>>()
    /** Timers that only show text: the last reading (seconds, when, counting down?). */
    private val textSeen = HashMap<String, Triple<Int, Long, Boolean?>>()
    /** A look skipped by the throttle is done a moment later, so no change is ever missed. */
    private val latest = HashMap<String, StatusBarNotification>()
    private val recheck = HashMap<String, Runnable>()

    private fun later(sbn: StatusBarNotification, wait: Long) {
        latest[sbn.key] = sbn
        if (recheck.containsKey(sbn.key)) return
        val key = sbn.key
        val r = Runnable {
            recheck.remove(key)
            val s = latest.remove(key) ?: return@Runnable
            lastLook.remove(key)
            val info = try {
                timerOf(s, s.notification ?: return@Runnable)
            } catch (_: Throwable) {
                null
            } ?: return@Runnable
            val cur = Notifs.timer.value
            if (cur == null || cur.key == key) Notifs.timer.value = info
        }
        recheck[key] = r
        main.postDelayed(r, wait.coerceIn(50, 1600))
    }

    private fun seconds(t: String): Int {
        val p = t.split(':').map { it.toIntOrNull() ?: 0 }
        return when (p.size) {
            3 -> p[0] * 3600 + p[1] * 60 + p[2]
            2 -> p[0] * 60 + p[1]
            else -> 0
        }
    }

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
            // Android draws these with a Chronometer from `when` (wall clock): exact.
            val down = e.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN, false)
            return TimerInfo(sbn.key, pkg, label, if (down) n.`when` else 0L, n.`when`, down, n.contentIntent, if (paused) timeRe.find(texts)?.value else null)
        }
        // Custom layouts (Google, Samsung, Xiaomi Clock…): look inside for the ticking clock.
        // Throttled to every 1.5 s per notification (unless pause/resume changed); a skipped
        // look is done right after, so the time is never left stale.
        val now = System.currentTimeMillis()
        lastLook[sbn.key]?.let { (at, info) ->
            if (now - at < 1500 && info != null && (info.fixed != null) == paused) {
                later(sbn, 1500 - (now - at) + 20)
                return info
            }
        }
        var base = 0L
        var down = false
        var shown: String? = null
        var shownLine = ""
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
                    val line = x.text?.toString().orEmpty()
                    timeRe.find(line)?.let {
                        shown = it.value
                        shownLine = line
                    }
                }
                if (x is android.view.ViewGroup) for (k in 0 until x.childCount) walk(x.getChildAt(k))
            }
            walk(v)
        } catch (_: Throwable) {
        }
        if (shown == null) timeRe.find(texts)?.let {
            shown = it.value
            shownLine = texts
        }
        val info = when {
            base != 0L && !paused -> {
                // The chronometer counts on the elapsed-time clock: convert to wall-clock time.
                val wall = now + (base - android.os.SystemClock.elapsedRealtime())
                TimerInfo(sbn.key, pkg, label, if (down) wall else 0L, wall, down, n.contentIntent)
            }
            shown != null -> textTimer(sbn, n, label, shown!!, shownLine, paused, now)
            clocky -> TimerInfo(sbn.key, pkg, label, 0L, 0L, false, n.contentIntent, if (paused) "Paused" else "")
            else -> null
        }
        lastLook[sbn.key] = now to info
        if (lastLook.size > 20) lastLook.keys.firstOrNull()?.let { lastLook.remove(it) }
        return info
    }

    /**
     * A timer that only shows its time as text: once two readings show it moving, the
     * island ticks it by itself (in step with the app), else it shows the text as is.
     */
    private fun textTimer(sbn: StatusBarNotification, n: Notification, label: String, shown: String, line: String, paused: Boolean, now: Long): TimerInfo {
        val fixed = TimerInfo(sbn.key, sbn.packageName, label, 0L, 0L, false, n.contentIntent, shown)
        // "7:30 AM" is a time of day, not a timer.
        if (paused || clockWords.containsMatchIn(line)) {
            textSeen.remove(sbn.key)
            return fixed
        }
        val secs = seconds(shown)
        val at = android.os.SystemClock.elapsedRealtime()
        val prev = textSeen[sbn.key]
        var dir = prev?.third
        if (prev != null && secs != prev.first && at - prev.second in 300..8000) dir = secs < prev.first
        textSeen[sbn.key] = Triple(secs, at, dir)
        if (textSeen.size > 20) textSeen.keys.firstOrNull { it != sbn.key }?.let { textSeen.remove(it) }
        // When this reading became true: the moment the app posted it.
        val t0 = sbn.postTime.takeIf { it in (now - 4000)..now } ?: now
        return when (dir) {
            true -> TimerInfo(sbn.key, sbn.packageName, label, t0 + secs * 1000L + 999, 0L, true, n.contentIntent)
            false -> TimerInfo(sbn.key, sbn.packageName, label, 0L, t0 - secs * 1000L, false, n.contentIntent)
            null -> fixed
        }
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

    /** Notifications just taken away, to see whether they come straight back. */
    private val goneSoon = HashMap<String, Runnable>()

    private val audio by lazy { getSystemService(AUDIO_SERVICE) as android.media.AudioManager }

    /** The phone's sound is in call mode (a phone call, or an app's). */
    private fun inCall() = try {
        audio.mode == android.media.AudioManager.MODE_IN_CALL || audio.mode == android.media.AudioManager.MODE_IN_COMMUNICATION
    } catch (_: Exception) {
        false
    }

    private val phoneApp: String by lazy {
        try {
            (getSystemService(TELECOM_SERVICE) as android.telecom.TelecomManager).defaultDialerPackage.orEmpty()
        } catch (_: Throwable) {
            ""
        }
    }

    /** A clock counting up from when something started (a call, a stopwatch). */
    private fun counting(n: Notification) = n.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER, false) &&
        !n.extras.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN, false)

    private fun isCall(sbn: StatusBarNotification, n: Notification): Boolean = looksLikeCall(
        CallSigns(
            sbn.packageName,
            tagged = n.category == Notification.CATEGORY_CALL ||
                (Build.VERSION.SDK_INT >= 31 && n.extras.containsKey(Notification.EXTRA_CALL_TYPE)) ||
                n.extras.getString(Notification.EXTRA_TEMPLATE)?.contains("CallStyle") == true,
            ongoing = sbn.isOngoing,
            counting = counting(n),
            buttons = n.actions?.map { it.title?.toString()?.lowercase().orEmpty() } ?: emptyList(),
            inCall = inCall(),
            phoneApp = phoneApp,
        )
    )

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
            // (Its clock is running: answered, whatever else it offers.)
            else -> !counting(n) && (answer != null || (n.fullScreenIntent != null && !inCall()))
        }
        if (incoming && answer == null && actions.size >= 2) answer = actions.last().actionIntent
        if (incoming && decline == null && actions.isNotEmpty()) decline = actions.first().actionIntent
        val name = when {
            Build.VERSION.SDK_INT >= 33 -> n.extras.getParcelable(Notification.EXTRA_CALL_PERSON, android.app.Person::class.java)?.name?.toString()
            Build.VERSION.SDK_INT >= 31 -> @Suppress("DEPRECATION") n.extras.getParcelable<android.app.Person>(Notification.EXTRA_CALL_PERSON)?.name?.toString()
            else -> null
        }
        return CallInfo(
            sbn.key, sbn.packageName, (name ?: title(n)).ifBlank { "Call" }, incoming,
            callStart(n.`when`, counting(n), Notifs.call.value, sbn.key, sbn.packageName, System.currentTimeMillis()), null,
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

    private val recountRun = Runnable { recount() }

    /**
     * Downloads and timers update their notification several times a second, and counting
     * means asking Android for every active notification: do it once after a burst settles.
     */
    private fun recountSoon() {
        if (counting) return
        counting = true
        main.postDelayed(recountRun, 350)
    }

    private var counting = false

    /** Unread notifications per app, for the icon badges. */
    private fun recount() {
        counting = false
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

/**
 * Chat apps that Android pops up by itself too, so every message shows twice: once in Nortch
 * and once from Android. Only you can turn Android's off (no app may), so Settings lists them
 * with a button to the right page.
 */
object Doubles {
    val apps = MutableStateFlow<Map<String, String>>(emptyMap())

    fun saw(pkg: String, channel: String?) {
        val c = channel.orEmpty()
        if (apps.value[pkg] != c) apps.value += pkg to c
    }

    /** Android's page for that app's messages, where "Pop on screen" is. */
    fun open(ctx: android.content.Context, pkg: String): Boolean {
        val channel = apps.value[pkg].orEmpty()
        val tries = ArrayList<android.content.Intent>()
        if (Build.VERSION.SDK_INT >= 26) {
            if (channel.isNotEmpty()) tries += android.content.Intent(android.provider.Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, pkg).putExtra(android.provider.Settings.EXTRA_CHANNEL_ID, channel)
            tries += android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, pkg)
        }
        tries += android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:$pkg"))
        for (i in tries) try {
            ctx.startActivity(i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
            return true
        } catch (_: Exception) {
        }
        return false
    }
}
