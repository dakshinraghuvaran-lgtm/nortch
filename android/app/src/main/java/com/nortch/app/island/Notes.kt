package com.nortch.app.island

import android.content.Context
import com.nortch.app.CrashLog
import com.nortch.app.data.Prefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * A note. [task] gives it a circle to tick ([done]); [remindAt] (wall-clock ms, 0 = none)
 * is when to bring it up.
 */
data class Note(
    val id: String,
    val text: String,
    val at: Long,
    val pinned: Boolean = false,
    val task: Boolean = false,
    val done: Boolean = false,
    val remindAt: Long = 0L,
) {
    /** The first lines, for a row in the list (a very long note isn't laid out whole). */
    val short: String get() = text.trim().take(180)
}

/** Pinned first, ticked-off last, newest first. */
internal fun sortNotes(list: List<Note>): List<Note> =
    list.sortedWith(compareByDescending<Note> { it.pinned }.thenBy { it.task && it.done }.thenByDescending { it.at })

internal fun notesToJson(list: List<Note>): JSONArray = JSONArray().apply {
    list.forEach { n ->
        put(JSONObject().put("id", n.id).put("t", n.text).put("at", n.at).apply {
            if (n.pinned) put("pin", true)
            if (n.task) put("task", true)
            if (n.done) put("done", true)
            if (n.remindAt > 0) put("rem", n.remindAt)
        })
    }
}

/** Reads saved notes back; anything broken is skipped, not the whole list. */
internal fun parseNotes(text: String?): List<Note> {
    val a = try {
        JSONArray(text ?: return emptyList())
    } catch (_: Exception) {
        return emptyList()
    }
    return (0 until a.length()).mapNotNull { k ->
        val o = a.optJSONObject(k) ?: return@mapNotNull null
        val id = o.optString("id")
        val t = o.optString("t")
        if (id.isEmpty() || t.isBlank()) null
        else Note(id, t, o.optLong("at"), o.optBoolean("pin"), o.optBoolean("task"), o.optBoolean("done"), o.optLong("rem"))
    }.distinctBy { it.id }
}

/** [old] ("note:<widget>" → its text, from before 2.8) as notes, beside the ones in [list]. */
internal fun withWidgetNotes(list: List<Note>, old: Map<String, String>, now: Long): List<Note> {
    val add = old.map { (k, v) -> Note(Notes.widgetId(k.removePrefix("note:")), v.take(Notes.MAX_TEXT), now) }
    val ids = add.mapTo(HashSet()) { it.id }
    return list.filter { it.id !in ids } + add
}

/**
 * Your notes and to-dos: written in the island's Notes tab or a Notes widget on the home
 * screen (the same notes in both), kept only on this phone in a small file of their own.
 */
object Notes {
    /** Far more than anyone keeps by hand; past it new ones are refused, never old ones dropped. */
    const val MAX = 2000
    const val MAX_TEXT = 20_000

    private val state = MutableStateFlow<List<Note>>(emptyList())
    val items: StateFlow<List<Note>> = state

    /** A note to open in the Notes tab (from search, a reminder). */
    val open = MutableStateFlow<String?>(null)

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
    private var file: File? = null
    private var app: Context? = null
    private var saving: Job? = null

    /** The file is read once, on whoever needs it first (normally the background thread below). */
    private val loaded: Boolean by lazy {
        val f = file
        val saved = try {
            if (f != null && f.exists()) parseNotes(f.readText()) else emptyList()
        } catch (e: Exception) {
            CrashLog.line("notes read: $e")
            emptyList()
        }
        state.value = sortNotes(saved)
        true
    }

    fun init(context: Context) {
        if (app != null) return
        app = context.applicationContext
        file = File(context.filesDir, "notes.json")
        io.launch {
            loaded
            adoptWidgets()
            // (Android forgets alarms after a force stop: setting them again is harmless.)
            Reminders.rearm(context.applicationContext)
        }
    }

    fun widgetId(widget: String) = "w:$widget"

    /**
     * Before 2.8 each Notes widget kept its own text: bring those in as notes. The old copy
     * is cleared only once the notes file has them.
     */
    internal fun adoptWidgets() {
        val old = try {
            Prefs.extras().filter { (k, v) -> k.startsWith("note:") && v.isNotBlank() }
        } catch (_: Exception) {
            return
        }
        if (old.isEmpty()) return
        change { withWidgetNotes(it, old, System.currentTimeMillis()) }
        if (write()) old.keys.forEach { Prefs.putStr(it, "") }
    }

    @Synchronized
    private fun change(f: (List<Note>) -> List<Note>) {
        loaded
        val next = sortNotes(f(state.value))
        if (next == state.value) return
        state.value = next
        save()
    }

    /** Saved a moment after the last change, in the background (typing doesn't write every letter). */
    private fun save() {
        saving?.cancel()
        saving = io.launch {
            delay(250)
            write()
        }
    }

    /** Written beside the old file, then swapped in, so a crash halfway never loses the notes. */
    private fun write(): Boolean {
        val f = file ?: return false
        return try {
            val tmp = File(f.path + ".new")
            tmp.writeText(notesToJson(state.value).toString())
            if (!tmp.renameTo(f)) {
                f.writeText(tmp.readText())
                tmp.delete()
            }
            true
        } catch (e: Exception) {
            CrashLog.line("notes save: $e")
            false
        }
    }

    fun get(id: String): Note? {
        loaded
        return state.value.firstOrNull { it.id == id }
    }

    fun add(text: String, task: Boolean = false): Note? {
        val t = text.trim().take(MAX_TEXT)
        loaded
        if (t.isEmpty() || state.value.size >= MAX) return null
        val n = Note(System.nanoTime().toString(36), t, System.currentTimeMillis(), task = task)
        change { listOf(n) + it }
        return n
    }

    /** Sets a note's text (making it if it's new); an emptied note goes away. */
    fun put(id: String, text: String) {
        val t = text.take(MAX_TEXT)
        val had = get(id)
        if (t.isBlank()) {
            if (had != null) remove(id)
            return
        }
        if (had?.text == t) return
        change { list ->
            if (had == null) list + Note(id, t, System.currentTimeMillis())
            else list.map { if (it.id == id) it.copy(text = t, at = System.currentTimeMillis()) else it }
        }
    }

    fun togglePin(id: String) = change { l -> l.map { if (it.id == id) it.copy(pinned = !it.pinned) else it } }

    fun toggleTask(id: String) = change { l -> l.map { if (it.id == id) it.copy(task = !it.task, done = false) else it } }

    fun toggleDone(id: String) {
        val n = get(id) ?: return
        // Ticked off: its reminder isn't needed any more.
        if (!n.done && n.remindAt > 0) app?.let { Reminders.cancel(it, id) }
        change { l -> l.map { if (it.id == id) it.copy(done = !it.done, remindAt = if (!it.done) 0L else it.remindAt) else it } }
    }

    /** Reminds you of it at [at] (0 = no reminder). */
    fun remind(id: String, at: Long) {
        change { l -> l.map { if (it.id == id) it.copy(remindAt = at) else it } }
        app?.let { if (at > 0) Reminders.set(it, id, at) else Reminders.cancel(it, id) }
    }

    /** Removes it, and gives it back so it can be undone with [restore]. */
    fun remove(id: String): Note? {
        val n = get(id) ?: return null
        if (n.remindAt > 0) app?.let { Reminders.cancel(it, id) }
        change { l -> l.filter { it.id != id } }
        return n
    }

    fun restore(n: Note) {
        change { l -> if (l.any { it.id == n.id }) l else l + n }
        if (n.remindAt > System.currentTimeMillis()) app?.let { Reminders.set(it, n.id, n.remindAt) }
    }

    /** From a backup: these notes, plus any newer ones already here. */
    fun merge(list: List<Note>) {
        change { now ->
            val here = now.mapTo(HashSet()) { it.id }
            now + list.filter { it.id !in here }
        }
        app?.let { Reminders.rearm(it) }
    }

    /** Screenshots/tests only. */
    internal fun preview(list: List<Note>) {
        loaded
        state.value = sortNotes(list)
    }
}
