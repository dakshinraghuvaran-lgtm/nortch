package com.nortch.app.island

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import com.nortch.app.CrashLog
import com.nortch.app.R
import com.nortch.app.data.Prefs
import com.nortch.app.media.Alert
import com.nortch.app.media.Notifs
import com.nortch.app.media.TimerInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Wakes Nortch at a given moment, even if the phone is asleep. */
internal object Wake {
    fun at(ctx: Context, time: Long, pi: PendingIntent) {
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        try {
            if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, pi)
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, pi)
        } catch (e: Exception) {
            CrashLog.line("alarm: $e")
        }
    }

    fun cancel(ctx: Context, pi: PendingIntent) {
        try {
            (ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(pi)
        } catch (_: Exception) {
        }
    }

    /** [id] makes each alarm its own (Android tells them apart by the address). */
    fun intent(ctx: Context, action: String, id: String = ""): PendingIntent = PendingIntent.getBroadcast(
        ctx, 0,
        Intent(ctx, AlarmReceiver::class.java).setAction(action).setData(Uri.fromParts("nortch", action, id)),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
}

/**
 * The island's own timer: started from the Controls tab, ticking in the island (or in its
 * bubble beside the music). It rings on time even if the phone was asleep or Nortch was
 * restarted. One at a time.
 */
object IslandTimer {
    private val state = MutableStateFlow<TimerInfo?>(null)
    /** Running or paused; null when there's none. */
    val now: StateFlow<TimerInfo?> = state

    /** Time's up and ringing. */
    val ringing = MutableStateFlow(false)

    private var app: Context? = null
    private val main by lazy { Handler(Looper.getMainLooper()) }
    private val finish = Runnable { app?.let { fire(it) } }
    private val quiet = Runnable { app?.let { hush(it) } }
    private var endsAt = 0L
    private var left = 0L

    const val MAX = 23 * 3600_000L + 59 * 60_000L

    /** How long it rings if nobody stops it. */
    const val RINGS = 30_000L

    fun init(context: Context) {
        if (app != null) return
        app = context.applicationContext
        endsAt = Prefs.long("timerEnd")
        left = Prefs.long("timerLeft")
        // Ended while Nortch wasn't running: a few minutes late still rings (the alarm brings
        // it here), longer ago is forgotten.
        val now = System.currentTimeMillis()
        if (endsAt in 1..(now - 10 * 60_000L)) endsAt = 0L
        publish(save = false)
        if (endsAt > 0L) arm(context, atLeast = 1500L)
    }

    fun start(ctx: Context, ms: Long) {
        hush(ctx)
        left = 0L
        endsAt = System.currentTimeMillis() + ms.coerceIn(1000L, MAX)
        arm(ctx)
        publish()
    }

    /** Adds time to it (running or paused). */
    fun add(ctx: Context, ms: Long) {
        when {
            left > 0L -> left = (left + ms).coerceAtMost(MAX)
            endsAt > 0L -> {
                endsAt = (endsAt + ms).coerceAtMost(System.currentTimeMillis() + MAX)
                arm(ctx)
            }
            else -> return
        }
        publish()
    }

    fun pause(ctx: Context) {
        if (endsAt == 0L) return
        left = (endsAt - System.currentTimeMillis()).coerceAtLeast(1000L)
        endsAt = 0L
        disarm(ctx)
        publish()
    }

    fun resume(ctx: Context) {
        if (left == 0L) return
        start(ctx, left)
    }

    fun stop(ctx: Context) {
        endsAt = 0L
        left = 0L
        disarm(ctx)
        publish()
    }

    private fun arm(ctx: Context, atLeast: Long = 0L) {
        Wake.at(ctx, endsAt, Wake.intent(ctx, AlarmReceiver.TIMER))
        // While the phone is awake this is on time to the moment.
        main.removeCallbacks(finish)
        main.postDelayed(finish, (endsAt - System.currentTimeMillis()).coerceAtLeast(atLeast))
    }

    private fun disarm(ctx: Context) {
        Wake.cancel(ctx, Wake.intent(ctx, AlarmReceiver.TIMER))
        main.removeCallbacks(finish)
    }

    private fun publish(save: Boolean = true) {
        if (save) {
            Prefs.putLong("timerEnd", endsAt)
            Prefs.putLong("timerLeft", left)
        }
        state.value = when {
            // (+999: a 5-minute timer starts at 5:00 and reaches 0:00 exactly when it rings.)
            endsAt > 0L -> TimerInfo(KEY, "", "Timer", endsAt + 999, 0L, true, null)
            left > 0L -> TimerInfo(KEY, "", "Timer", 0L, 0L, true, null, timerText(left))
            else -> null
        }
    }

    /** Time's up. (The alarm and the timer above both land here; the second finds nothing to do.) */
    internal fun fire(ctx: Context) {
        if (endsAt == 0L) return
        val early = endsAt - System.currentTimeMillis()
        if (early > 400L) {
            arm(ctx)
            return
        }
        stop(ctx)
        ringing.value = true
        Ringer.start(ctx)
        main.removeCallbacks(quiet)
        main.postDelayed(quiet, RINGS)
        // The island shows it and has the Stop button. Hidden (a full-screen video): Android does.
        if (IslandHost.current?.showing != true) Reminders.notify(ctx, "timer", "Time's up", "Tap to stop", Wake.intent(ctx, AlarmReceiver.STOP), pop = true)
    }

    /** Stops the ringing. */
    fun hush(ctx: Context) {
        main.removeCallbacks(quiet)
        // (Always, even if it shouldn't be ringing: nothing may keep buzzing.)
        Ringer.stop()
        if (!ringing.value) return
        ringing.value = false
        Reminders.unnotify(ctx, "timer")
    }

    /** Screenshots/tests only. */
    internal fun preview(t: TimerInfo?) {
        state.value = t
    }

    private const val KEY = "nortch:timer"
}

/** 65 000 ms → "1:05" (rounded up, so a paused timer reads the same as it did running). */
internal fun timerText(ms: Long): String {
    val t = ((ms.coerceAtLeast(0) + 999) / 1000).toInt()
    return if (t >= 3600) "%d:%02d:%02d".format(t / 3600, t / 60 % 60, t % 60) else "%d:%02d".format(t / 60, t % 60)
}

/** The alarm sound and buzz, at the alarm volume. */
private object Ringer {
    private var tone: Ringtone? = null

    /**
     * The very vibrator that's buzzing. Android only stops a buzz for the object that started
     * it, and hands every screen and service its own: asking for a new one to stop with left
     * the phone buzzing after Stop.
     */
    private var buzz: Vibrator? = null

    fun start(ctx: Context) {
        stop()
        val app = ctx.applicationContext
        try {
            val uri = RingtoneManager.getActualDefaultRingtoneUri(app, RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM) ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            tone = RingtoneManager.getRingtone(app, uri)?.apply {
                audioAttributes = SOUND
                if (Build.VERSION.SDK_INT >= 28) isLooping = true
                play()
            }
        } catch (e: Exception) {
            CrashLog.line("timer sound: $e")
        }
        if (Prefs.now.island.timerBuzz) try {
            @Suppress("DEPRECATION")
            val v = app.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            buzz = v
            // Written out for as long as it rings, never "repeat until told": whatever goes
            // wrong, the buzz ends by itself.
            val beat = buzzPattern(IslandTimer.RINGS)
            when {
                Build.VERSION.SDK_INT >= 33 -> v?.vibrate(VibrationEffect.createWaveform(beat, -1), android.os.VibrationAttributes.createForUsage(android.os.VibrationAttributes.USAGE_ALARM))
                Build.VERSION.SDK_INT >= 26 -> @Suppress("DEPRECATION") v?.vibrate(VibrationEffect.createWaveform(beat, -1), SOUND)
                else -> @Suppress("DEPRECATION") v?.vibrate(beat, -1, SOUND)
            }
        } catch (_: Exception) {
        }
    }

    fun stop() {
        try {
            tone?.stop()
        } catch (_: Exception) {
        }
        tone = null
        try {
            buzz?.cancel()
        } catch (_: Exception) {
        }
        buzz = null
    }

    private val SOUND: AudioAttributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
}

/** Two buzzes and a rest, over and over for at most [ms] (wait, buzz, wait, buzz…). */
internal fun buzzPattern(ms: Long): LongArray {
    val out = ArrayList<Long>()
    out += 0L
    var t = 0L
    while (t + 350 + 250 + 350 <= ms) {
        if (t > 0) out += 900L
        out += 350L; out += 250L; out += 350L
        t += 350 + 250 + 350 + 900
    }
    return out.toLongArray()
}

/** Notes that come back when you asked: in the island, and kept in the notification shade. */
object Reminders {
    private const val QUIET = "reminders"
    private const val POP = "reminders_pop"
    private const val ID = 21

    fun set(ctx: Context, id: String, at: Long) = Wake.at(ctx, at, Wake.intent(ctx, AlarmReceiver.NOTE, id))

    fun cancel(ctx: Context, id: String) {
        Wake.cancel(ctx, Wake.intent(ctx, AlarmReceiver.NOTE, id))
        unnotify(ctx, id)
    }

    /** After a restart Android forgets alarms: set them again (one missed while off comes now). */
    fun rearm(ctx: Context) {
        val now = System.currentTimeMillis()
        Notes.get("") // (makes sure the notes are read)
        Notes.items.value.filter { it.remindAt > 0 }.forEach { set(ctx, it.id, it.remindAt.coerceAtLeast(now + 5000)) }
    }

    internal fun fire(ctx: Context, id: String) {
        val n = Notes.get(id) ?: return
        if (n.remindAt == 0L) return
        Notes.remind(id, 0L)
        val now = System.currentTimeMillis()
        val showing = IslandHost.current?.showing == true
        val tap = PendingIntent.getActivity(
            ctx, 0,
            Intent(ctx, OpenIslandActivity::class.java).setAction("note").setData(Uri.fromParts("nortch", "note", id)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        if (showing) Notifs.post(Alert("note:$id:$now", ctx.packageName, "Reminder", n.short, null, now, "note:$id", tap, hold = 9000))
        notify(ctx, id, "Reminder", n.short, tap, pop = !showing)
    }

    /** [pop]: drop down over the screen (only when the island isn't there to show it). */
    internal fun notify(ctx: Context, tag: String, title: String, text: String, tap: PendingIntent, pop: Boolean) {
        try {
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val ch = if (pop) POP else QUIET
            if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(ch) == null) nm.createNotificationChannel(
                if (pop) NotificationChannel(ch, "Reminders and timer (island hidden)", NotificationManager.IMPORTANCE_HIGH)
                else NotificationChannel(ch, "Reminders", NotificationManager.IMPORTANCE_DEFAULT)
            )
            val b = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(ctx, ch)
            else @Suppress("DEPRECATION") Notification.Builder(ctx).setPriority(if (pop) Notification.PRIORITY_HIGH else Notification.PRIORITY_DEFAULT).setDefaults(Notification.DEFAULT_SOUND)
            nm.notify(
                tag, ID,
                b.setSmallIcon(R.drawable.ic_notification).setContentTitle(title).setContentText(text)
                    .setStyle(Notification.BigTextStyle().bigText(text)).setCategory(Notification.CATEGORY_REMINDER)
                    .setContentIntent(tap).setAutoCancel(true).build(),
            )
        } catch (e: Exception) {
            CrashLog.line("reminder: $e")
        }
    }

    internal fun unnotify(ctx: Context, tag: String) {
        try {
            (ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(tag, ID)
        } catch (_: Exception) {
        }
    }
}

/** The timer and reminders, when their moment comes. */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val ctx = context.applicationContext
        when (intent.action) {
            TIMER -> IslandTimer.fire(ctx)
            STOP -> IslandTimer.hush(ctx)
            NOTE -> intent.data?.fragment?.let { Reminders.fire(ctx, it) }
        }
    }

    companion object {
        const val TIMER = "timer"
        const val STOP = "stop"
        const val NOTE = "note"
    }
}

/** The camera light, on or off (no permission needed). */
object Torch {
    val on = MutableStateFlow(false)
    private var cam: String? = null
    private var looked = false

    private fun manager(ctx: Context) = ctx.getSystemService(Context.CAMERA_SERVICE) as android.hardware.camera2.CameraManager

    private fun find(ctx: Context): String? {
        if (looked) return cam
        cam = try {
            val m = manager(ctx)
            m.cameraIdList.firstOrNull { m.getCameraCharacteristics(it).get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
        } catch (_: Throwable) {
            null
        }
        looked = cam != null
        return cam
    }

    private val watcher = object : android.hardware.camera2.CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
            if (cameraId == cam) on.value = enabled
        }
    }

    /** Follows the light while the Controls tab is open (it can be switched from quick settings too). */
    fun watch(ctx: Context) {
        try {
            find(ctx)
            manager(ctx).registerTorchCallback(watcher, Handler(Looper.getMainLooper()))
        } catch (_: Throwable) {
        }
    }

    fun unwatch(ctx: Context) {
        try {
            manager(ctx).unregisterTorchCallback(watcher)
        } catch (_: Throwable) {
        }
    }

    /** False if there's no light, or the camera is in use. */
    fun toggle(ctx: Context): Boolean = try {
        val id = find(ctx)
        if (id == null) false
        else {
            manager(ctx).setTorchMode(id, !on.value)
            on.value = !on.value
            true
        }
    } catch (_: Throwable) {
        false
    }
}
