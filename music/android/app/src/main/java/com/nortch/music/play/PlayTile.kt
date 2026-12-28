package com.nortch.music.play

import android.annotation.SuppressLint
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.nortch.music.Widget
import com.nortch.music.cloud.Cloud
import com.nortch.music.work
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/** Play and pause next to Wi-Fi and the torch. */
@SuppressLint("NewApi")
class PlayTile : TileService() {
    private var watch: Job? = null
    override fun onStartListening() {
        watch = work.launch(Dispatchers.Main) {
            combine(Deck.state, Cloud.state) { d, c -> d.on to c.song[d.song]?.title }.distinctUntilChanged().collect { (on, title) ->
                qsTile?.apply { state = if (on) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE; label = title ?: "Nortch Music"; if (Build.VERSION.SDK_INT >= 29) subtitle = if (on) "Playing" else "Tap to play"; updateTile() }
            }
        }
    }
    override fun onStopListening() { watch?.cancel() }
    override fun onClick() { runCatching { Widget.play().send() } }
}
