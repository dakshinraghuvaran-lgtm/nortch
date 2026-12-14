package com.nortch.app.island

import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.coroutines.flow.MutableStateFlow

/** A short-lived island moment: a volume/brightness change, charging, a screenshot… */
sealed class Moment(val at: Long = System.currentTimeMillis()) {
    /** [kind]: "volume" | "brightness" | "ringer"; [level] 0–1; [label] e.g. "Vibrate". */
    class Hud(val kind: String, val level: Float, val label: String = "") : Moment()
    class Charging(val level: Int) : Moment()
    class Shot(val uri: Uri, val image: ImageBitmap?) : Moment()
    /** [count] things saved to the shelf (0 = couldn't save). */
    class Saved(val count: Int) : Moment()
    /** A clipboard item was pasted into the app ([pasted]) or just copied. */
    class Copied(val pasted: Boolean) : Moment()
    /** "Nortch is on": shown when the island starts, so you can see where it is. */
    class Hello : Moment()
}

object IslandEvents {
    val moment = MutableStateFlow<Moment?>(null)
    /** The island is open (the big panel with Music, Shelf, Clipboard and Apps). */
    val expanded = MutableStateFlow(false)
    /** Which part of the open island: "music" | "shelf" | "clips" | "apps". */
    val tab = MutableStateFlow("music")
    /** Briefly take focus to read what was just copied (Android only lets a focused app read it). */
    val grab = MutableStateFlow(false)

    fun show(m: Moment) {
        moment.value = m
    }

    fun clear(m: Moment) {
        if (moment.value === m) moment.value = null
    }

    fun open(tab: String? = null) {
        if (tab != null) this.tab.value = tab
        expanded.value = true
    }

    /** A song you put away (swiped up or closed): its pill stays hidden until the next song. */
    val dismissed = MutableStateFlow("")

    /** Closes the island; [dismiss] also keeps the music pill away until the next song. */
    fun close(dismiss: Boolean = true) {
        expanded.value = false
        if (dismiss) com.nortch.app.media.MediaHub.now.value?.let { dismissed.value = it.key }
    }

    fun dismissMusic() {
        com.nortch.app.media.MediaHub.now.value?.let { dismissed.value = it.key }
    }
}
