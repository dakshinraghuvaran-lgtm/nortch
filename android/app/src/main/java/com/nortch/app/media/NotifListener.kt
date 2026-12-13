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

object Notifs {
    val alert = MutableStateFlow<Alert?>(null)
    val progress = MutableStateFlow<Progress?>(null)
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
            currentRanking.getRanking(sbn.key, ranking) && ranking.importance >= android.app.NotificationManager.IMPORTANCE_DEFAULT && !ranking.isAmbient
        } catch (_: Exception) {
            true
        }
        if (!important) return
        val t = title(n)
        val text = (extras.getCharSequence(Notification.EXTRA_TEXT) ?: extras.getCharSequence(Notification.EXTRA_BIG_TEXT))?.toString().orEmpty()
        if (t.isBlank() && text.isBlank()) return
        Notifs.alert.value = Alert(sbn.key + n.`when`, sbn.packageName, t, text, iconOf(n), System.currentTimeMillis(), sbn.key)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        sbn ?: return
        seen.remove(sbn.key)
        recount()
        val prev = Notifs.progress.value
        if (prev != null && prev.key == sbn.key && !prev.done) {
            // A bar that went away near the end usually means it finished.
            val nearly = prev.max > 0 && prev.progress >= prev.max * 0.9
            Notifs.progress.value = if (nearly) prev.copy(done = true, progress = prev.max) else null
        }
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
