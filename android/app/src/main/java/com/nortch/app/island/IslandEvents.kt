package com.nortch.app.island

import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.coroutines.flow.MutableStateFlow

/** A short-lived island moment: a volume/brightness change, charging, a screenshot… */
sealed class Moment(val at: Long = System.currentTimeMillis()) {
    /** [kind]: "volume" | "brightness" | "ringer"; [level] 0–1; [label] e.g. "Vibrate". */
    class Hud(val kind: String, val level: Float, val label: String = "") : Moment()
    /** Plugged in, or ([low]) about to run out. */
    class Charging(val level: Int, val low: Boolean = false) : Moment()
    /** Earbuds, headphones or a speaker came ([on]) or went; [battery] 0–100, -1 = unknown. */
    class Device(val name: String, val on: Boolean, val battery: Int = -1) : Moment()
    class Shot(val uri: Uri, val image: ImageBitmap?) : Moment()
    /** [count] things saved to the shelf (0 = couldn't save). */
    class Saved(val count: Int) : Moment()
    /** A clipboard item was pasted into the app ([pasted]) or just copied. */
    class Copied(val pasted: Boolean) : Moment()
    /** "Nortch is on": shown when the island starts, so you can see where it is. */
    class Hello : Moment()
    /** The phone was just unlocked: a Face ID-style glyph turning into a tick. */
    class Unlock : Moment()
}

object IslandEvents {
    val moment = MutableStateFlow<Moment?>(null)
    /** The island is open (the big panel: Music, Search, Alerts, Shelf, Clips, Apps). */
    val expanded = MutableStateFlow(false)
    /** Which part of the open island: "club" (Real Madrid's own) | "music" | "controls" | "search" | "alerts" | "notes" | "shelf" | "clips" | "apps". */
    val tab = MutableStateFlow("music")
    /** Typing in the island (search, a reply): it takes the keyboard focus only then. */
    val typing = MutableStateFlow(false)

    /** A notification to reply to (its history id), opened from a long-press on a message. */
    val replyTo = MutableStateFlow(0L)

    /** Briefly take focus to read what was just copied (Android only lets a focused app read it). */
    val grab = MutableStateFlow(false)

    fun show(m: Moment) {
        moment.value = m
    }

    fun clear(m: Moment) {
        if (moment.value === m) moment.value = null
    }

    /** Moments nobody could see (the screen was off) don't pop up late. */
    fun forgetStale() {
        moment.value?.let { if (System.currentTimeMillis() - it.at > 6000) moment.value = null }
    }

    /** Opens the Notes tab, on [note] if given. */
    fun openNote(note: String?) {
        Notes.open.value = note
        open("notes")
    }

    fun open(tab: String? = null) {
        if (!expanded.value && GlassCapture.active.value) GlassCapture.snapIfStale()
        if (tab != null) this.tab.value = tab
        expanded.value = true
    }

    /**
     * A swipe down (from the top, an edge, or the quick-settings button): the island on the
     * music (else where you were), or straight into Search with the keyboard up.
     */
    fun pullOpen(search: Boolean = com.nortch.app.data.Prefs.now.island.pullOpens == "search") {
        if (search) {
            open("search")
            typing.value = true
        } else {
            val t = if (com.nortch.app.media.MediaHub.now.value != null) "music" else tab.value.let { if (it == "search") "apps" else it }
            open(t)
        }
    }

    /** Closes the island back to what's happening (the music stays while it plays). */
    fun close() {
        expanded.value = false
        typing.value = false
    }
}
