package com.nortch.app.island

import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.coroutines.flow.MutableStateFlow

/** A short-lived island moment: a volume/brightness change, charging, a screenshot. */
sealed class Moment(val at: Long = System.currentTimeMillis()) {
    /** [kind]: "volume" | "brightness" | "ringer"; [level] 0–1; [label] e.g. "Vibrate". */
    class Hud(val kind: String, val level: Float, val label: String = "") : Moment()
    class Charging(val level: Int) : Moment()
    class Shot(val uri: Uri, val image: ImageBitmap?) : Moment()
}

object IslandEvents {
    val moment = MutableStateFlow<Moment?>(null)
    /** The user tapped the island open (shows the big player). */
    val expanded = MutableStateFlow(false)

    fun show(m: Moment) {
        moment.value = m
    }

    fun clear(m: Moment) {
        if (moment.value === m) moment.value = null
    }
}
