package com.nortch.app.media

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors

/** One notification kept in the island's history. */
data class NotifEntry(
    val id: Long,
    val key: String,
    val pkg: String,
    val title: String,
    val text: String,
    val at: Long,
    /** The sender's picture (a contact photo…), kept for this session only. */
    val icon: ImageBitmap? = null,
)

/**
 * Your last [MAX] notifications, from every app, newest first — shown in the island's
 * Alerts tab. Kept in a small file on the phone (never sent anywhere); the pictures and
 * tap actions live only while Nortch runs.
 */
object NotifHistory {
    const val MAX = 100

    val items = MutableStateFlow<List<NotifEntry>>(emptyList())

    /** What tapping an entry opens (main thread only). */
    private val taps = HashMap<Long, PendingIntent>()
    private var file: File? = null
    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private var lastId = 0L
    private val saver = Runnable { save() }

    fun init(ctx: Context) {
        if (file != null) return
        val f = File(ctx.filesDir, "notif_history.json")
        file = f
        io.execute {
            val loaded = try {
                if (f.exists()) parseNotifHistory(f.readText()) else emptyList()
            } catch (_: Throwable) {
                emptyList()
            }
            main.post {
                // Anything that arrived while loading stays on top.
                val merged = (items.value + loaded).distinctBy { it.id }.sortedByDescending { it.at }.take(MAX)
                items.value = merged
                lastId = maxOf(lastId, merged.maxOfOrNull { it.id } ?: 0L)
            }
        }
    }

    /** Adds a notification (main thread). Returns its id, or null if it's the same message again. */
    fun add(key: String, pkg: String, title: String, text: String, tap: PendingIntent?): Long? {
        val now = System.currentTimeMillis()
        val list = items.value
        val t = title.take(200)
        val body = text.take(600)
        // Apps re-post a notification to update its time or count: the same words aren't new.
        val last = list.firstOrNull { it.key == key }
        if (last != null && last.title == t && last.text == body && now - last.at < 30 * 60_000L) {
            tap?.let { taps[last.id] = it }
            return null
        }
        val id = maxOf(now, lastId + 1)
        lastId = id
        val next = ArrayList<NotifEntry>(minOf(list.size + 1, MAX))
        next += NotifEntry(id, key, pkg, t, body, now)
        for (e in list) {
            if (next.size >= MAX) break
            next += e
        }
        items.value = next
        tap?.let { taps[id] = it }
        if (taps.size > MAX) {
            val keep = next.mapTo(HashSet()) { it.id }
            taps.keys.retainAll(keep)
        }
        scheduleSave()
        return id
    }

    /** Screenshots/tests only. */
    internal fun preview(list: List<NotifEntry>) {
        items.value = list
    }

    fun setIcon(id: Long, icon: ImageBitmap) {
        items.value = items.value.map { if (it.id == id) it.copy(icon = icon) else it }
    }

    fun remove(id: Long) {
        items.value = items.value.filter { it.id != id }
        taps.remove(id)
        scheduleSave()
    }

    fun clear() {
        items.value = emptyList()
        taps.clear()
        scheduleSave()
    }

    /** Opens what the notification opens; else the app it came from. */
    fun open(ctx: Context, e: NotifEntry) {
        val pi = taps[e.id] ?: Notifs.service?.let { s ->
            try {
                s.getActiveNotifications(arrayOf(e.key))?.firstOrNull()?.notification?.contentIntent
            } catch (_: Exception) {
                null
            }
        }
        if (pi != null && Notifs.send(pi)) return
        try {
            ctx.packageManager.getLaunchIntentForPackage(e.pkg)?.let { ctx.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        } catch (_: Exception) {
        }
    }

    private fun scheduleSave() {
        main.removeCallbacks(saver)
        main.postDelayed(saver, 1500)
    }

    private fun save() {
        val f = file ?: return
        val snapshot = items.value
        io.execute {
            try {
                val arr = JSONArray()
                for (e in snapshot) {
                    arr.put(JSONObject().put("id", e.id).put("key", e.key).put("pkg", e.pkg).put("title", e.title).put("text", e.text).put("at", e.at))
                }
                val tmp = File(f.parentFile, f.name + ".tmp")
                tmp.writeText(arr.toString())
                if (!tmp.renameTo(f)) {
                    f.writeText(arr.toString())
                    tmp.delete()
                }
            } catch (_: Throwable) {
            }
        }
    }
}

/** Reads the saved history (bad or old entries are skipped). */
internal fun parseNotifHistory(text: String): List<NotifEntry> {
    val arr = JSONArray(text)
    val out = ArrayList<NotifEntry>(arr.length())
    for (k in 0 until arr.length()) {
        val o = arr.optJSONObject(k) ?: continue
        val id = o.optLong("id", 0L)
        val pkg = o.optString("pkg")
        if (id == 0L || pkg.isEmpty()) continue
        out += NotifEntry(id, o.optString("key"), pkg, o.optString("title"), o.optString("text"), o.optLong("at", id))
    }
    return out.take(NotifHistory.MAX)
}
