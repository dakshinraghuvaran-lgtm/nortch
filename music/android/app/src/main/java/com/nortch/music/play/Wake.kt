@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.nortch.music.play

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.nortch.music.MainActivity
import com.nortch.music.Prefs
import com.nortch.music.R
import com.nortch.music.WakeActivity
import com.nortch.music.app
import com.nortch.music.cloud.Cloud
import com.nortch.music.cloud.Files
import com.nortch.music.cloud.Song
import com.nortch.music.main
import com.nortch.music.ui.all
import com.nortch.music.work
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.util.Calendar

/** [days]: 1 (Sunday) to 7; none: just once. [from]: "liked", "all", "list:id" or "song:id". [next]: the song it will be, already on the phone. */
data class Alarm(val on: Boolean = false, val hour: Int = 7, val minute: Int = 0, val days: Set<Int> = emptySet(), val from: String = "liked", val next: String = "")

/** Wakes you with a song, slowly louder. */
object Wake {
    val alarm by lazy { MutableStateFlow(runCatching { JSONObject(Prefs.get("alarm")!!).run { Alarm(getBoolean("on"), getInt("h"), getInt("m"), getString("days").split(",").mapNotNull { it.toIntOrNull() }.toSet(), getString("from"), getString("next")) } }.getOrDefault(Alarm())) }
    private val clock get() = app.getSystemService(AlarmManager::class.java)

    /** When it rings next. */
    fun at(a: Alarm = alarm.value, now: Long = System.currentTimeMillis()): Long {
        val c = Calendar.getInstance().apply { timeInMillis = now; set(Calendar.HOUR_OF_DAY, a.hour); set(Calendar.MINUTE, a.minute); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }
        while (c.timeInMillis <= now || (a.days.isNotEmpty() && c.get(Calendar.DAY_OF_WEEK) !in a.days)) c.add(Calendar.DAY_OF_YEAR, 1)
        return c.timeInMillis
    }
    /** Phones with Android 12 can forbid it. */
    fun may() = Build.VERSION.SDK_INT < 31 || clock.canScheduleExactAlarms()

    fun set(a: Alarm) {
        unsnooze()
        // The song is picked now, so it can be on the phone by then.
        val s = if (a.on) pick(a.from) else null
        if (s != null && s.here.isEmpty()) Files.download(listOf(s))
        alarm.value = a.copy(next = s?.id.orEmpty())
        alarm.value.run { Prefs.put("alarm", JSONObject().put("on", on).put("h", hour).put("m", minute).put("days", days.joinToString(",")).put("from", from).put("next", next).toString()) }
        plan()
    }
    fun songs(from: String): List<Song> {
        val c = Cloud.now
        return when {
            from.startsWith("song:") -> listOfNotNull(c.song[from.drop(5)])
            from.startsWith("list:") -> c.lists.firstOrNull { it.id == from.drop(5) }?.all(c).orEmpty()
            from == "liked" -> c.songs.filter { it.id in c.liked }
            else -> c.songs
        }.ifEmpty { c.songs }
    }
    private fun pick(from: String) = songs(from).let { l -> l.filter { it.id != alarm.value.next }.ifEmpty { l }.randomOrNull() }

    private fun ring(id: Int) = PendingIntent.getBroadcast(app, id, Intent(app, WakeReceiver::class.java).setAction(RING), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    private fun put(at: Long, id: Int) {
        val show = PendingIntent.getActivity(app, 8, Intent(app, MainActivity::class.java).putExtra("do", "wake"), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        runCatching { clock.setAlarmClock(AlarmManager.AlarmClockInfo(at, show), ring(id)) }.onFailure { clock.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, ring(id)) }
    }
    /** Tells the phone (again after a restart, or when the clock was changed). */
    fun plan() { if (alarm.value.on) put(at(), 7) else clock.cancel(ring(7)) }
    fun snooze() { put(System.currentTimeMillis() + SNOOZE * 60_000L, 9); WakeService.stop() }
    fun unsnooze() = clock.cancel(ring(9))
    /** It rang: on to the next day, or it was just once. */
    fun rang() { val a = alarm.value; if (a.on) if (a.days.isEmpty()) { alarm.value = a.copy(on = false); Prefs.put("alarm", JSONObject(Prefs.get("alarm")!!).put("on", false).toString()) } else plan() }

    const val RING = "com.nortch.music.WAKE"
    const val SNOOZE = 9
}

class WakeReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action == Wake.RING) ContextCompat.startForegroundService(c, Intent(c, WakeService::class.java)) else Wake.plan()
    }
}

/** What's ringing right now. */
class WakeService : Service() {
    private var p: ExoPlayer? = null
    private var tone: MediaPlayer? = null
    private var since = 0L
    private var pushed = false
    private val sound get() = getSystemService(AudioManager::class.java)

    override fun onBind(i: Intent?) = null
    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
        if (i?.action == "stop") { end(); return START_NOT_STICKY }
        if (i?.action == "snooze") { Wake.snooze(); return START_NOT_STICKY }
        val a = Wake.alarm.value
        ServiceCompat.startForeground(this, 77, note(null), if (Build.VERSION.SDK_INT >= 29) android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK else 0)
        if (since > 0) return START_NOT_STICKY
        me = this
        since = SystemClock.elapsedRealtime()
        ringing.value = Ringing(null)
        Wake.rang()
        if (Deck.player.playWhenReady) Deck.player.pause()
        @Suppress("DEPRECATION") sound.requestAudioFocus(null, AudioManager.STREAM_ALARM, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
        // (An alarm nobody hears is no alarm.)
        if (sound.getStreamVolume(AudioManager.STREAM_ALARM) < 2) runCatching { sound.setStreamVolume(AudioManager.STREAM_ALARM, (sound.getStreamMaxVolume(AudioManager.STREAM_ALARM) * 0.6).toInt(), 0); pushed = true }
        work.launch(Dispatchers.Main) {
            withTimeoutOrNull(6000) { Cloud.state.first { it.songs.isNotEmpty() } }
            if (since == 0L) return@launch
            val here = Files.saved.value
            val all = Wake.songs(a.from)
            val s = Cloud.now.song[a.next] ?: all.filter { (here[it.id] ?: 0f) >= 1f || it.here.isNotEmpty() }.randomOrNull() ?: all.randomOrNull()
            if (s == null) beep() else song(s)
        }
        main.post(louder)
        return START_NOT_STICKY
    }
    private fun song(s: Song) {
        ringing.value = Ringing(s)
        getSystemService(NotificationManager::class.java).notify(77, note(s))
        p = Deck.maker(this, C.USAGE_ALARM, false) { "none" }.setWakeMode(C.WAKE_MODE_NETWORK).build().apply {
            volume = 0.05f
            repeatMode = Player.REPEAT_MODE_ONE
            addListener(object : Player.Listener {
                override fun onPlayerError(e: PlaybackException) = beep()
                // It came after all: the song takes over from the phone's sound.
                override fun onIsPlayingChanged(on: Boolean) { if (on) { tone?.release(); tone = null } }
            })
            setMediaItem(Deck.item(s))
            prepare()
            play()
        }
        // Slow, or no internet and not on the phone: the phone's own alarm sound until the song is there.
        main.postDelayed({ if (since > 0 && p?.isPlaying == false) beep() }, 9000)
    }
    private fun beep() {
        if (tone != null || since == 0L) return
        val u = RingtoneManager.getActualDefaultRingtoneUri(this, RingtoneManager.TYPE_ALARM) ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE) ?: return
        tone = runCatching { MediaPlayer().apply { setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build()); setDataSource(this@WakeService, u); isLooping = true; prepare(); setVolume(0.1f, 0.1f); start() } }.getOrNull()
    }
    /** Full after 40 seconds; after ten minutes nobody's there. */
    private val louder = object : Runnable {
        override fun run() {
            if (since == 0L) return
            val t = SystemClock.elapsedRealtime() - since
            if (t > 600_000) return Wake.snooze()
            val v = (0.05f + 0.95f * (t / 40_000f) * (t / 40_000f)).coerceAtMost(1f)
            p?.volume = v
            tone?.setVolume(v, v)
            main.postDelayed(this, 400)
        }
    }
    private fun act(name: String, id: Int) = PendingIntent.getService(this, id, Intent(this, WakeService::class.java).setAction(name), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    private fun note(s: Song?): Notification {
        if (Build.VERSION.SDK_INT >= 26) getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel("wake", "Alarm", NotificationManager.IMPORTANCE_HIGH).apply { setSound(null, null); lockscreenVisibility = Notification.VISIBILITY_PUBLIC })
        val full = PendingIntent.getActivity(this, 10, Intent(this, WakeActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, "wake").setSmallIcon(R.drawable.ic_note).setContentTitle("Your alarm").setContentText(s?.let { "${it.title}, ${it.artist}" } ?: "Time to wake up")
            .setCategory(NotificationCompat.CATEGORY_ALARM).setPriority(NotificationCompat.PRIORITY_MAX).setVisibility(NotificationCompat.VISIBILITY_PUBLIC).setOngoing(true).setSilent(false)
            .setContentIntent(full).setFullScreenIntent(full, true).addAction(0, "${Wake.SNOOZE} more minutes", act("snooze", 11)).addAction(0, "I'm awake", act("stop", 12)).build()
    }
    /** @return where the song was, to go on with it. */
    private fun end(): Pair<Song, Long>? {
        val was = ringing.value?.song?.let { it to (p?.currentPosition ?: 0) }
        since = 0
        main.removeCallbacks(louder)
        p?.release(); p = null
        tone?.release(); tone = null
        @Suppress("DEPRECATION") sound.abandonAudioFocus(null)
        ringing.value = null
        me = null
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
        return was
    }
    override fun onDestroy() { if (since > 0) end(); super.onDestroy() }

    class Ringing(val song: Song?)
    companion object {
        private var me: WakeService? = null
        val ringing = MutableStateFlow<Ringing?>(null)
        fun stop() = me?.end()
    }
}
