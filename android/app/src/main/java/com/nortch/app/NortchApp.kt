package com.nortch.app

import android.app.Application
import com.nortch.app.data.Apps
import com.nortch.app.data.Prefs
import com.nortch.app.island.Clips
import com.nortch.app.island.IslandOverlayService
import com.nortch.app.island.Recents
import com.nortch.app.island.Shelf
import com.nortch.app.lyrics.Lyrics
import com.nortch.app.media.LocalPlayer
import com.nortch.app.media.MediaHub
import com.nortch.app.media.MusicLibrary
import com.nortch.app.media.NotifHistory
import com.nortch.app.media.Notifs

/** Starts the shared pieces once: settings, the app list, music, lyrics. */
class NortchApp : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashLog.install(this)
        com.nortch.app.util.Device.init(this)
        Prefs.init(this)
        Apps.init(this)
        Lyrics.init(this)
        LocalPlayer.init(this)
        MediaHub.init(this)
        MusicLibrary.load(this)
        Shelf.init(this)
        Clips.init()
        Recents.init(this)
        Notifs.app = this
        NotifHistory.init(this)
        // "Enable Nortch" is on: put the island back on screen.
        IslandOverlayService.startIfEnabled(this)
    }
}
