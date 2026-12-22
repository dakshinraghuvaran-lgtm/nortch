package com.nortch.app.island

import android.app.Activity
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.nortch.app.ui.settings.SettingsActivity

/** "Nortch search" in Android's quick settings: tap it to open the island's Search, ready to type. */
class NortchTile : TileService() {
    override fun onStartListening() {
        qsTile?.apply {
            state = Tile.STATE_INACTIVE
            label = "Nortch search"
            updateTile()
        }
    }

    override fun onClick() {
        val i = Intent(this, OpenIslandActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            if (Build.VERSION.SDK_INT >= 34) startActivityAndCollapse(PendingIntent.getActivity(this, 3, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            else @Suppress("DEPRECATION") startActivityAndCollapse(i)
        } catch (_: Exception) {
        }
    }
}

/** Closes the quick settings and opens the island's Search, or a note from its reminder (or Nortch, if the island isn't on). */
class OpenIslandActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (IslandHost.current != null) {
            if (intent?.action == "note") IslandEvents.openNote(intent?.data?.fragment) else IslandEvents.pullOpen(search = true)
        }
        else startActivity(Intent(this, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
        @Suppress("DEPRECATION") overridePendingTransition(0, 0)
    }
}
