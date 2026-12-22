package com.nortch.app.island

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.usage.UsageStatsManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.view.WindowManager
import com.nortch.app.CrashLog
import com.nortch.app.R
import com.nortch.app.data.Prefs
import com.nortch.app.ui.settings.SettingsActivity

/**
 * The always-on island: when "Enable Nortch" is on, this keeps the island on screen
 * over every app — even after you close Nortch, and again after a restart. Uses
 * Android's "Display over other apps" permission. (If the island's accessibility
 * service is on, that one shows the island instead.)
 */
class IslandOverlayService : Service() {
    private var host: IslandHost? = null
    private val main = Handler(Looper.getMainLooper())

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        goForeground()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        goForeground()
        if (intent?.action == ACT_STOP || !wanted(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (host == null) {
            // Android 8+ draws over apps with the overlay window type; Android 7 with the older one.
            @Suppress("DEPRECATION")
            val type = if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else WindowManager.LayoutParams.TYPE_PHONE
            host = IslandHost(this, type).also { it.start() }
            running = true
            pollRecents()
        }
        return START_STICKY
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        host?.onConfigurationChanged(newConfig)
    }

    override fun onDestroy() {
        running = false
        main.removeCallbacksAndMessages(null)
        host?.stop()
        host = null
        super.onDestroy()
    }

    /** Recent apps without the accessibility service: from Android's app usage (if allowed). */
    private fun pollRecents() {
        main.postDelayed({
            if (host == null) return@postDelayed
            // Screen off: nothing is being opened, so don't wake the phone to look.
            val awake = try {
                (getSystemService(POWER_SERVICE) as android.os.PowerManager).isInteractive
            } catch (_: Exception) {
                true
            }
            if (!awake) {
                pollRecents()
                return@postDelayed
            }
            try {
                val um = getSystemService(USAGE_STATS_SERVICE) as UsageStatsManager
                val now = System.currentTimeMillis()
                val events = um.queryEvents(now - 15_000, now)
                val e = android.app.usage.UsageEvents.Event()
                while (events.hasNextEvent()) {
                    events.getNextEvent(e)
                    @Suppress("DEPRECATION")
                    if (e.eventType == android.app.usage.UsageEvents.Event.MOVE_TO_FOREGROUND) Recents.opened(e.packageName)
                }
            } catch (_: Exception) {
            }
            pollRecents()
        }, 10_000)
    }

    private fun goForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Dynamic Island", NotificationManager.IMPORTANCE_MIN).apply {
                setShowBadge(false)
                description = "Keeps the island on screen. You can hide this notification in Android's settings."
            })
        }
        val open = PendingIntent.getActivity(this, 0, Intent(this, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE)
        val b = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, CHANNEL) else @Suppress("DEPRECATION") Notification.Builder(this)
        val n = b.setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Nortch island is on")
            .setContentText("Tap to change it")
            .setContentIntent(open)
            .setOngoing(true)
            .setShowWhen(false)
            .build()
        try {
            if (Build.VERSION.SDK_INT >= 34) startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            else startForeground(ID, n)
        } catch (e: Exception) {
            CrashLog.line("island service: $e")
        }
    }

    companion object {
        private const val ID = 11
        private const val CHANNEL = "island"
        private const val ACT_STOP = "stop"
        @Volatile
        var running = false
            private set

        /** Should this service show the island: enabled, allowed, and the accessibility service isn't showing it. */
        fun wanted(context: Context): Boolean {
            val i = Prefs.now.island
            if (!i.enabled || i.mode == "accessibility") return false
            if (!com.nortch.app.util.Perms.overlay(context)) return false
            return i.mode == "overlay" || IslandService.instance?.showing != true
        }

        /** Starts the always-on island if Nortch is enabled, allowed to draw over apps, and the accessibility island isn't on. */
        fun startIfEnabled(context: Context) {
            if (!wanted(context)) return
            try {
                val i = Intent(context, IslandOverlayService::class.java)
                if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(i) else context.startService(i)
            } catch (e: Exception) {
                CrashLog.line("island start: $e")
            }
        }

        fun stop(context: Context) {
            if (!running) return
            try {
                context.stopService(Intent(context, IslandOverlayService::class.java))
            } catch (_: Exception) {
            }
        }
    }
}

/** After a restart (or an update), the island comes back by itself. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            // (The timer and reminders set themselves again as Nortch starts.)
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> IslandOverlayService.startIfEnabled(context)
        }
    }
}
