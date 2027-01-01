@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.nortch.music.play

import android.app.PendingIntent
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.util.BitmapLoader
import androidx.media3.session.CacheBitmapLoader
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import com.nortch.music.MainActivity
import com.nortch.music.R
import com.nortch.music.cloud.Cloud
import com.nortch.music.cloud.Files
import com.nortch.music.work
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private val LIKE = SessionCommand("like", Bundle.EMPTY)

/** The music with the app closed: the notification, the lock screen, headset and car buttons. */
class PlayService : MediaSessionService() {
    private var session: MediaSession? = null
    private var hearts: Job? = null

    override fun onCreate() {
        super.onCreate()
        setMediaNotificationProvider(DefaultMediaNotificationProvider.Builder(this).build().apply { setSmallIcon(R.drawable.ic_note) })
        session = MediaSession.Builder(this, Deck.player)
            .setSessionActivity(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).putExtra("now", true), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            .setBitmapLoader(CacheBitmapLoader(Covers)).setCallback(Calls).build()
        hearts = work.launch(Dispatchers.Main) {
            combine(Deck.state, Cloud.state) { d, c -> d.song != null && d.song in c.liked }.distinctUntilChanged().collect { session?.setCustomLayout(listOf(heart(it))) }
        }
    }
    private fun heart(on: Boolean) = CommandButton.Builder().setDisplayName(if (on) "Unlike" else "Like").setIconResId(if (on) R.drawable.ic_heart else R.drawable.ic_heart_off).setSessionCommand(LIKE).build()

    override fun onGetSession(c: MediaSession.ControllerInfo) = session

    /** Swiped away from the recent apps: the music goes on; when it's paused, that's the end. */
    override fun onTaskRemoved(i: Intent?) { if (!Deck.state.value.on) stopSelf() }
    override fun onDestroy() {
        hearts?.cancel()
        session?.release()
        session = null
        super.onDestroy()
    }

    private object Calls : MediaSession.Callback {
        override fun onConnect(s: MediaSession, c: MediaSession.ControllerInfo) = MediaSession.ConnectionResult.AcceptedResultBuilder(s)
            .setAvailableSessionCommands(MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon().add(LIKE).build()).build()
        override fun onCustomCommand(s: MediaSession, c: MediaSession.ControllerInfo, k: SessionCommand, a: Bundle): ListenableFuture<SessionResult> {
            if (k.customAction == "like") Deck.state.value.song?.let { Cloud.like(it, it !in Cloud.now.liked) }
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }
        /** Play on the headset or in the notification with the app closed. */
        override fun onPlaybackResumption(s: MediaSession, c: MediaSession.ControllerInfo): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            val f = SettableFuture.create<MediaSession.MediaItemsWithStartPosition>()
            work.launch(Dispatchers.Main) {
                withTimeoutOrNull(6000) { Cloud.state.first { it.songs.isNotEmpty() } }
                val q = Deck.saved()
                if (q == null) f.setException(UnsupportedOperationException()) else f.set(MediaSession.MediaItemsWithStartPosition(q.items, q.index, q.ms))
            }
            return f
        }
        /** Other apps may only control what's playing, not bring their own. */
        override fun onAddMediaItems(s: MediaSession, c: MediaSession.ControllerInfo, l: MutableList<MediaItem>): ListenableFuture<MutableList<MediaItem>> =
            Futures.immediateFuture(l.mapNotNull { Cloud.now.song[it.mediaId]?.let(Deck::item) }.toMutableList())
    }

    /** Covers for the notification and the lock screen (and Nortch). */
    private object Covers : BitmapLoader {
        override fun supportsMimeType(m: String) = m.startsWith("image/")
        override fun decodeBitmap(d: ByteArray): ListenableFuture<Bitmap> = Futures.immediateFuture(BitmapFactory.decodeByteArray(d, 0, d.size))
        override fun loadBitmap(u: Uri): ListenableFuture<Bitmap> {
            val f = SettableFuture.create<Bitmap>()
            work.launch(Dispatchers.IO) {
                try { f.set(if (u.host == "word") com.nortch.music.Lettered.picture(Cloud.now.song[u.lastPathSegment]!!) else Files.coverBitmap(u.toString().removePrefix("nm://cover/"))!!) } catch (e: Exception) { f.setException(e) }
            }
            return f
        }
    }
}
