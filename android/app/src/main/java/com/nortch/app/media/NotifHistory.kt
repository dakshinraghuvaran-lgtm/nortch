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
) {
    /** Lower-case words only, for searching (worked out once, when first searched). */
    val find: String by lazy(LazyThreadSafetyMode.PUBLICATION) { "$title $text".lowercase().filter { it.isLetterOrDigit() || it == ' ' } }

    /** Who it's from (the same person in the same app shares one picture). */
    val sender get() = "$pkg|$title"
}

/**
 * Your last [MAX] notifications, from every app, newest first — shown in the island's
 * Alerts tab. Kept in a file on the phone (never sent anywhere): each new one is added to
 * the end of the file (no rewriting 10,000 entries for every message), and the file is
 * tidied once it grows well past the limit. Pictures (contact photos) are kept for the
 * most recent people only, and tap actions only while Nortch runs, so even 10,000 stay
 * light on memory.
 */
object NotifHistory {
    const val MAX = 10_000

    /** Tap actions kept in memory (older ones open through the app instead). */
    private const val TAPS = 300

    val items = MutableStateFlow<List<NotifEntry>>(emptyList())

    /** Pictures by sender, the most recent [com.nortch.app.util.Device.senderPictures] people. */
    val pictures = MutableStateFlow<Map<String, ImageBitmap>>(emptyMap())
    private val pictureOrder = LinkedHashMap<String, ImageBitmap>(64, 0.75f, true)

    /** What tapping an entry opens (main thread only). */
    private val taps = HashMap<Long, PendingIntent>()

    /** The app's own reply button for an entry, when it has one (main thread only). */
    private val replies = HashMap<Long, android.app.Notification.Action>()
    private var file: File? = null
    private val io = Executors.newSingleThreadExecutor()
    private val main by lazy { Handler(Looper.getMainLooper()) }
    private var lastId = 0L
    private val saver = Runnable { save() }

    /** The saved messages are in [items] (until then the file is only added to, never rewritten). */
    @Volatile private var ready = false

    /** What to do once they are (clearing or restoring right after the start). */
    private val whenReady = ArrayList<() -> Unit>()

    /** Cleared messages, kept [KEEP_CLEARED] days so they can be brought back: how many. */
    val cleared = MutableStateFlow(0)
    private var bin: File? = null
    const val KEEP_CLEARED = 30

    /** Lines in the file (it's tidied when this runs well past [MAX]). Touched on [io] only. */
    private var lines = 0

    fun init(ctx: Context) {
        if (file != null) return
        val f = File(ctx.filesDir, "notif_history.jsonl")
        file = f
        bin = File(ctx.filesDir, "notif_cleared.jsonl").also { b ->
            io.execute {
                if (b.exists() && System.currentTimeMillis() - b.lastModified() > KEEP_CLEARED * 86_400_000L) b.delete()
                val n = try {
                    if (b.exists()) parseNotifLines(b.readLines()).size else 0
                } catch (_: Throwable) {
                    0
                }
                main.post { cleared.value = n }
            }
        }
        io.execute {
            var failed = false
            val loaded = try {
                val old = File(ctx.filesDir, "notif_history.json")
                when {
                    f.exists() -> {
                        val all = f.readLines()
                        lines = all.size
                        parseNotifLines(all)
                    }
                    // From before 2.5: one big list. Move it over once.
                    old.exists() -> parseNotifHistory(old.readText()).also { list ->
                        if (writeAll(f, list)) old.delete()
                    }
                    else -> emptyList()
                }
            } catch (e: Throwable) {
                // Couldn't be read now: leave the file exactly as it is (new ones are still added to it).
                failed = true
                com.nortch.app.CrashLog.line("messages: couldn't read them ($e)")
                emptyList()
            }
            if (!failed && lines > MAX + 2000) writeAll(f, loaded)
            main.post {
                // Anything that arrived while loading stays on top.
                val merged = (items.value + loaded).distinctBy { it.id }.sortedByDescending { it.id }.take(MAX)
                items.value = merged
                lastId = maxOf(lastId, merged.maxOfOrNull { it.id } ?: 0L)
                if (!failed) {
                    ready = true
                    whenReady.forEach { it() }
                }
                whenReady.clear()
            }
        }
    }

    /** Adds a notification (main thread). Returns its id, or null if it's the same message again. */
    fun add(key: String, pkg: String, title: String, text: String, tap: PendingIntent?, reply: android.app.Notification.Action? = null, at: Long = System.currentTimeMillis()): Long? {
        val now = System.currentTimeMillis()
        val list = items.value
        val t = title.take(200)
        val body = text.take(500)
        // Apps re-post a notification to update its time or count: the same words aren't new.
        val last = list.firstOrNull { it.key == key }
        if (last != null && last.title == t && last.text == body && (last.at == at || now - last.id < 30 * 60_000L)) {
            refresh(key, tap, reply)
            return null
        }
        val id = maxOf(now, lastId + 1)
        lastId = id
        val next = ArrayList<NotifEntry>(minOf(list.size + 1, MAX))
        next += NotifEntry(id, key, pkg, t, body, at)
        for (e in list) {
            if (next.size >= MAX) break
            next += e
        }
        items.value = next
        tap?.let { taps[id] = it }
        reply?.let { replies[id] = it }
        if (taps.size > TAPS + 50 || replies.size > TAPS + 50) {
            val keep = HashSet<Long>(TAPS * 2)
            for (k in 0 until minOf(TAPS, next.size)) keep += next[k].id
            taps.keys.retainAll(keep)
            replies.keys.retainAll(keep)
        }
        append(next[0])
        return id
    }

    /** The same message posted again: only what tapping it or answering it does may have changed. */
    fun refresh(key: String, tap: PendingIntent?, reply: android.app.Notification.Action?) {
        val last = items.value.firstOrNull { it.key == key } ?: return
        tap?.let { taps[last.id] = it }
        reply?.let { replies[last.id] = it }
    }

    /** Adds one line to the end of the file; tidies the file when it's grown well past [MAX]. */
    private fun append(e: NotifEntry) {
        val f = file ?: return
        io.execute {
            try {
                java.io.FileWriter(f, true).use { it.write(lineOf(e) + "\n") }
                lines++
                if (ready && lines > MAX + 2000) writeAll(f, items.value)
            } catch (_: Throwable) {
            }
        }
    }

    /** One entry as it's saved (also in a backup). */
    internal fun lineOf(e: NotifEntry) =
        JSONObject().put("id", e.id).put("key", e.key).put("pkg", e.pkg).put("title", e.title).put("text", e.text).put("at", e.at).toString()

    /** Rewrites the whole file, oldest first (on [io]). False when it couldn't: the file is then as it was. */
    private fun writeAll(f: File, newestFirst: List<NotifEntry>): Boolean {
        return try {
            val tmp = File(f.parentFile, f.name + ".tmp")
            tmp.bufferedWriter().use { w ->
                for (k in newestFirst.indices.reversed()) {
                    w.write(lineOf(newestFirst[k]))
                    w.write("\n")
                }
            }
            if (!tmp.renameTo(f)) {
                tmp.copyTo(f, overwrite = true)
                tmp.delete()
            }
            lines = newestFirst.size
            true
        } catch (e: Throwable) {
            com.nortch.app.CrashLog.line("messages: couldn't save them ($e)")
            false
        }
    }

    /** Keeps [icon] as [sender]'s picture (only the most recent people's are kept). */
    fun setPicture(sender: String, icon: ImageBitmap) {
        pictureOrder[sender] = icon
        val max = com.nortch.app.util.Device.senderPictures
        while (pictureOrder.size > max) pictureOrder.remove(pictureOrder.keys.first())
        pictures.value = HashMap(pictureOrder)
    }

    /** Screenshots/tests only. */
    internal fun preview(list: List<NotifEntry>) {
        items.value = list
    }

    fun remove(id: Long) {
        items.value = items.value.filter { it.id != id }
        taps.remove(id)
        scheduleSave()
    }

    /** Removes a chat's messages together. */
    fun removeAll(ids: Set<Long>) {
        keep(items.value.filter { it.id in ids })
        items.value = items.value.filter { it.id !in ids }
        taps.keys.removeAll(ids)
        replies.keys.removeAll(ids)
        scheduleSave()
    }

    /** Removes everything from one app. */
    fun removeApp(pkg: String) {
        val out = items.value.filter { it.pkg == pkg }
        keep(out)
        val gone = out.mapTo(HashSet()) { it.id }
        items.value = items.value.filter { it.pkg != pkg }
        taps.keys.removeAll(gone)
        scheduleSave()
    }

    fun clear() {
        if (!ready) {
            whenReady += ::clear
            return
        }
        keep(items.value)
        items.value = emptyList()
        taps.clear()
        scheduleSave()
    }

    /** Puts removed messages in the bin (at most [MAX]; the newest clearing decides when it's emptied). */
    private fun keep(out: List<NotifEntry>) {
        val b = bin ?: return
        if (out.isEmpty()) return
        cleared.value = minOf(cleared.value + out.size, MAX)
        io.execute {
            try {
                java.io.FileWriter(b, true).buffered().use { w -> out.asReversed().forEach { w.write(lineOf(it) + "\n") } }
                val all = b.readLines()
                if (all.size > MAX + 2000) b.writeText(all.takeLast(MAX).joinToString("\n", postfix = "\n"))
            } catch (_: Throwable) {
            }
        }
    }

    /** Brings the cleared messages back. */
    fun bringBack() {
        val b = bin ?: return
        io.execute {
            val old = try {
                if (b.exists()) parseNotifLines(b.readLines()) else emptyList()
            } catch (_: Throwable) {
                return@execute
            }
            main.post {
                merge(old) {
                    io.execute { b.delete() }
                    cleared.value = 0
                }
            }
        }
    }

    /** Adds messages from a backup (or the bin) to the ones here, each once (main thread). */
    fun merge(more: List<NotifEntry>, done: () -> Unit = {}) {
        if (!ready) {
            whenReady += { merge(more, done) }
            return
        }
        items.value = mergeNotifs(items.value, more)
        lastId = maxOf(lastId, items.value.firstOrNull()?.id ?: 0L)
        val f = file ?: return
        val snapshot = items.value
        main.removeCallbacks(saver)
        io.execute {
            // (Not saved, a full phone for example: what they came from is kept.)
            if (writeAll(f, snapshot)) main.post(done)
        }
    }

    /** Deletes the cleared messages for good. */
    fun emptyBin() {
        val b = bin ?: return
        cleared.value = 0
        io.execute { b.delete() }
    }

    /** This one can be answered right here (the app gave a reply button). */
    fun canReply(id: Long) = replies[id]?.let { a -> a.remoteInputs?.isNotEmpty() == true } == true

    /** Sends [text] through the app's own reply button — like replying from Android's notification shade. */
    fun reply(id: Long, text: String): Boolean = replies[id]?.let { Notifs.reply(it, text) } == true

    /** The newest entry for a notification [key] (to reply to a message that just came). */
    fun newestFor(key: String): NotifEntry? = items.value.firstOrNull { it.key == key }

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
        main.postDelayed(saver, 3000)
    }

    /** After removing some: the file is rewritten (a little later, once). */
    private fun save() {
        val f = file ?: return
        if (!ready) {
            whenReady += ::scheduleSave
            return
        }
        val snapshot = items.value
        io.execute { writeAll(f, snapshot) }
    }
}

/** Two lists of messages as one, newest first: the same message (also with another number) only once. */
internal fun mergeNotifs(here: List<NotifEntry>, more: List<NotifEntry>): List<NotifEntry> {
    val ids = here.mapTo(HashSet(here.size * 2)) { it.id }
    val same = here.mapTo(HashSet(here.size * 2)) { "${it.pkg}|${it.at}|${it.title}|${it.text}" }
    val out = ArrayList(here)
    for (e in more) {
        if (!same.add("${e.pkg}|${e.at}|${e.title}|${e.text}")) continue
        var id = e.id
        while (!ids.add(id)) id++
        out += if (id == e.id) e else e.copy(id = id)
    }
    out.sortByDescending { it.id }
    return if (out.size > NotifHistory.MAX) ArrayList(out.subList(0, NotifHistory.MAX)) else out
}

/** Reads the saved history: one entry per line, oldest first → newest first, at most [NotifHistory.MAX]. */
internal fun parseNotifLines(lines: List<String>): List<NotifEntry> {
    val out = ArrayList<NotifEntry>(minOf(lines.size, NotifHistory.MAX))
    for (k in lines.indices.reversed()) {
        if (out.size >= NotifHistory.MAX) break
        val l = lines[k]
        if (l.isBlank()) continue
        val o = try {
            JSONObject(l)
        } catch (_: Exception) {
            continue
        }
        val id = o.optLong("id", 0L)
        val pkg = o.optString("pkg")
        if (id == 0L || pkg.isEmpty()) continue
        out += NotifEntry(id, o.optString("key"), pkg, o.optString("title"), o.optString("text"), o.optLong("at", id))
    }
    return out.distinctBy { it.id }
}

/** Reads the saved history from before 2.5 (one list; bad or old entries are skipped). */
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
