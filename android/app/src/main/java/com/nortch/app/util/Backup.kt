package com.nortch.app.util

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import com.nortch.app.BuildConfig
import com.nortch.app.CrashLog
import com.nortch.app.data.Apps
import com.nortch.app.data.Prefs
import com.nortch.app.island.Notes
import com.nortch.app.island.notesToJson
import com.nortch.app.island.parseNotes
import com.nortch.app.media.NotifEntry
import com.nortch.app.media.NotifHistory
import com.nortch.app.media.parseNotifLines
import org.json.JSONObject
import java.io.OutputStream
import java.util.concurrent.Executors

/**
 * Backup & restore: your messages and whole Nortch set-up (dock, home screen, widgets,
 * notes, to-dos, favourites, lyrics timing…) as one file you keep. Restoring adds the
 * messages and notes to the ones here; it never removes any.
 */
object Backup {
    private val io = Executors.newSingleThreadExecutor()
    private val main by lazy { Handler(Looper.getMainLooper()) }

    /** Saves to [uri]; [done] gets how many messages are in it, or null when it couldn't be saved. */
    fun write(context: Context, uri: Uri, done: (Int?) -> Unit) {
        val ctx = context.applicationContext
        val messages = NotifHistory.items.value
        val head = head()
        io.execute {
            val ok = try {
                ctx.contentResolver.openOutputStream(uri, "wt")?.use { put(it, head, messages) } != null
            } catch (e: Throwable) {
                CrashLog.line("backup: $e")
                false
            }
            main.post { done(if (ok) messages.size else null) }
        }
    }

    private fun head() = JSONObject()
        .put("app", "nortch-android")
        .put("version", BuildConfig.VERSION_NAME)
        .put("savedAt", System.currentTimeMillis())
        .put("settings", Prefs.now.toJson())
        .put("extras", JSONObject(Prefs.extras().filterKeys { it != AUTO && it != AUTO_FILE && it != AUTO_AT } as Map<*, *>))
        .put("notes", notesToJson(Notes.items.value))

    /** Written piece by piece, so 10,000 messages don't have to fit in memory twice. */
    internal fun put(out: OutputStream, head: JSONObject, messages: List<NotifEntry>) {
        val w = out.bufferedWriter()
        w.write(head.toString().removeSuffix("}"))
        w.write(",\"messages\":[\n")
        messages.forEachIndexed { i, e ->
            if (i > 0) w.write(",\n")
            w.write(NotifHistory.lineOf(e))
        }
        w.write("\n]}\n")
        w.flush()
    }

    /** The messages in a backup, newest first (none in backups from before 3.1). */
    internal fun messagesIn(o: JSONObject): List<NotifEntry> {
        val a = o.optJSONArray("messages") ?: return emptyList()
        return parseNotifLines((a.length() - 1 downTo 0).mapNotNull { a.optJSONObject(it)?.toString() })
    }

    /** Restores from [uri]; [done] gets how many messages it had, or null when it isn't a backup. */
    fun read(context: Context, uri: Uri, done: (Int?) -> Unit) {
        val ctx = context.applicationContext
        io.execute {
            val o = try {
                ctx.contentResolver.openInputStream(uri)?.use { JSONObject(it.readBytes().decodeToString()) }?.takeIf { it.optString("app") == "nortch-android" }
            } catch (_: Throwable) {
                null
            }
            val messages = o?.let(::messagesIn).orEmpty()
            main.post {
                val ok = o != null && try {
                    apply(o)
                    if (messages.isNotEmpty()) NotifHistory.merge(messages)
                    true
                } catch (e: Exception) {
                    CrashLog.line("restore: $e")
                    false
                }
                done(if (ok) messages.size else null)
            }
        }
    }

    private fun apply(o: JSONObject) {
        Prefs.replaceAll(o.getJSONObject("settings").toString())
        val notes = ArrayList(parseNotes(o.optJSONArray("notes")?.toString()))
        o.optJSONObject("extras")?.let { e ->
            e.keys().forEach { k ->
                // Backups from before 2.8 have the widgets' notes in here.
                if (k.startsWith("note:")) {
                    val t = e.optString(k)
                    if (t.isNotBlank()) notes += com.nortch.app.island.Note(Notes.widgetId(k.removePrefix("note:")), t, System.currentTimeMillis())
                } else Prefs.putStr(k, e.optString(k))
            }
        }
        Notes.merge(notes)
        Apps.clearAllIcons()
    }

    /* ---------------- by itself, once a day ---------------- */

    const val AUTO = "autoBackup"
    private const val AUTO_FILE = "autoBackupFile"
    private const val AUTO_AT = "autoBackupAt"

    /** Android 10 and newer can save to Downloads without asking for access to your files. */
    val canAuto get() = Build.VERSION.SDK_INT >= 29
    val auto get() = canAuto && Prefs.str(AUTO, "") == "1"
    val autoAt get() = Prefs.str(AUTO_AT, "0").toLongOrNull() ?: 0L

    fun setAuto(context: Context, on: Boolean, done: (Boolean) -> Unit = {}) {
        Prefs.putStr(AUTO, if (on) "1" else "")
        if (on) saveToDownloads(context, done)
    }

    /** Called now and then (when a message comes in): saves when the last one is a day old. */
    fun daily(context: Context) {
        val now = System.currentTimeMillis()
        if (now - lookedAt < 3_600_000L) return
        lookedAt = now
        if (auto && now - autoAt > 86_400_000L) saveToDownloads(context)
    }

    private var lookedAt = 0L

    /** One file, Downloads/Nortch/nortch-backup.json: it stays there when the app is removed. */
    private fun saveToDownloads(context: Context, done: (Boolean) -> Unit = {}) {
        if (Build.VERSION.SDK_INT < 29) return done(false)
        val ctx = context.applicationContext
        val messages = NotifHistory.items.value
        // Never replace a full backup with an empty one (the messages may still be loading).
        if (messages.isEmpty() && autoAt > 0) return done(false)
        Prefs.putStr(AUTO_AT, System.currentTimeMillis().toString())
        val head = head()
        val last = Prefs.str(AUTO_FILE, "")
        io.execute {
            val r = ctx.contentResolver
            var saved: Uri? = null
            if (last.isNotEmpty()) try {
                val u = Uri.parse(last)
                r.openOutputStream(u, "wt")?.use { put(it, head, messages) }?.let { saved = u }
            } catch (_: Throwable) {
                // Moved or deleted: a new one.
            }
            if (saved == null) try {
                val v = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, "nortch-backup.json")
                    put(MediaStore.Downloads.MIME_TYPE, "application/json")
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Nortch")
                }
                val u = r.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v)
                if (u != null) r.openOutputStream(u, "wt")?.use { put(it, head, messages) }?.let { saved = u }
            } catch (e: Throwable) {
                CrashLog.line("daily backup: $e")
            }
            main.post {
                saved?.let { Prefs.putStr(AUTO_FILE, it.toString()) } ?: Prefs.putStr(AUTO_AT, "0")
                done(saved != null)
            }
        }
    }
}
