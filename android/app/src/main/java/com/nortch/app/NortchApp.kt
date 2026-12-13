package com.nortch.app

import android.app.Application
import com.nortch.app.data.Apps
import com.nortch.app.data.Prefs
import com.nortch.app.lyrics.Lyrics
import com.nortch.app.media.LocalPlayer
import com.nortch.app.media.MediaHub
import com.nortch.app.media.MusicLibrary

/** Starts the shared pieces once: settings, the app list, music, lyrics. */
class NortchApp : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashLog.install(this)
        Prefs.init(this)
        Apps.init(this)
        Lyrics.init(this)
        LocalPlayer.init(this)
        MediaHub.init(this)
        MusicLibrary.load(this)
    }
}
