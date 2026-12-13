package com.nortch.app.media

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.media.MediaMetadata
import android.os.Build
import android.os.IBinder
import com.nortch.app.R
import com.nortch.app.ui.player.PlayerActivity

/**
 * Keeps Nortch's own player going with the screen off: a media notification
 * (with the lock-screen controls), shown while a song is playing or paused.
 */
class MusicService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Android requires startForeground soon after every startForegroundService, so it comes first.
        val n = build(this) ?: placeholder(this)
        try {
            if (Build.VERSION.SDK_INT >= 29) startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK) else startForeground(ID, n)
        } catch (_: Exception) {
        }
        when (intent?.action) {
            ACT_TOGGLE -> LocalPlayer.toggle()
            ACT_NEXT -> LocalPlayer.next()
            ACT_PREV -> LocalPlayer.previous()
        }
        if (intent?.action == ACT_CLOSE || LocalPlayer.state.value.song == null) {
            if (intent?.action == ACT_CLOSE) LocalPlayer.stop()
            running = false
            stopForegroundCompat(true)
            stopSelf()
            return START_NOT_STICKY
        }
        if (!LocalPlayer.state.value.playing) stopForegroundCompat(false)
        return START_NOT_STICKY
    }

    @Suppress("DEPRECATION")
    private fun stopForegroundCompat(remove: Boolean) {
        if (Build.VERSION.SDK_INT >= 24) stopForeground(if (remove) STOP_FOREGROUND_REMOVE else STOP_FOREGROUND_DETACH) else stopForeground(remove)
    }

    companion object {
        private const val ID = 7
        private const val CHANNEL = "music"
        private const val ACT_TOGGLE = "toggle"
        private const val ACT_NEXT = "next"
        private const val ACT_PREV = "prev"
        private const val ACT_CLOSE = "close"
        private var running = false

        fun start(context: Context) {
            running = true
            try {
                val i = Intent(context, MusicService::class.java)
                if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(i) else context.startService(i)
            } catch (_: Exception) {
                // Not allowed from the background right now: the music still plays while Nortch is open.
            }
        }

        /** Updates the notification (if it's showing). */
        fun refresh(context: Context) {
            if (!running) return
            val s = LocalPlayer.state.value
            if (s.song == null) return
            val nm = context.getSystemService(NotificationManager::class.java)
            if (s.playing) start(context) else build(context)?.let {
                try {
                    nm.notify(ID, it)
                } catch (_: Exception) {
                }
            }
        }

        private fun action(context: Context, act: String, req: Int): PendingIntent {
            val i = Intent(context, MusicService::class.java).setAction(act)
            val f = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            return if (Build.VERSION.SDK_INT >= 26) PendingIntent.getForegroundService(context, req, i, f) else PendingIntent.getService(context, req, i, f)
        }

        private fun placeholder(context: Context): Notification {
            val nm = context.getSystemService(NotificationManager::class.java)
            if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CHANNEL) == null) {
                nm.createNotificationChannel(NotificationChannel(CHANNEL, "Music", NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) })
            }
            val b = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(context, CHANNEL) else @Suppress("DEPRECATION") Notification.Builder(context)
            return b.setSmallIcon(R.drawable.ic_notification).setContentTitle("Nortch").build()
        }

        fun build(context: Context): Notification? {
            val s = LocalPlayer.state.value
            val song = s.song ?: return null
            val nm = context.getSystemService(NotificationManager::class.java)
            if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CHANNEL) == null) {
                nm.createNotificationChannel(NotificationChannel(CHANNEL, "Music", NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) })
            }
            val session = LocalPlayer.session()
            val art = session.controller.metadata?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            val open = PendingIntent.getActivity(context, 0, Intent(context, PlayerActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE)
            val b = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(context, CHANNEL) else @Suppress("DEPRECATION") Notification.Builder(context)
            b.setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(song.title)
                .setContentText(song.artist.ifEmpty { song.album })
                .setLargeIcon(art)
                .setContentIntent(open)
                .setDeleteIntent(action(context, ACT_CLOSE, 4))
                .setOngoing(s.playing)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setShowWhen(false)
                .addAction(Notification.Action.Builder(Icon.createWithResource(context, android.R.drawable.ic_media_previous), "Previous", action(context, ACT_PREV, 1)).build())
                .addAction(
                    Notification.Action.Builder(
                        Icon.createWithResource(context, if (s.playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play),
                        if (s.playing) "Pause" else "Play", action(context, ACT_TOGGLE, 2),
                    ).build()
                )
                .addAction(Notification.Action.Builder(Icon.createWithResource(context, android.R.drawable.ic_media_next), "Next", action(context, ACT_NEXT, 3)).build())
                .setStyle(Notification.MediaStyle().setMediaSession(session.sessionToken).setShowActionsInCompactView(0, 1, 2))
            return b.build()
        }
    }
}
