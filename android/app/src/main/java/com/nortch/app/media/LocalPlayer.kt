package com.nortch.app.media

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.MediaPlayer
import android.media.audiofx.Equalizer
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.nortch.app.CrashLog
import com.nortch.app.data.Prefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.ln
import kotlin.random.Random

/** Equalizer presets: gain (dB) at 60 Hz, 230 Hz, 910 Hz, 3.6 kHz, 14 kHz (same as Windows). */
object EqPresets {
    val bands = doubleArrayOf(60.0, 230.0, 910.0, 3600.0, 14000.0)
    val list = linkedMapOf(
        "flat" to ("Flat" to doubleArrayOf(0.0, 0.0, 0.0, 0.0, 0.0)),
        "bass" to ("Bass boost" to doubleArrayOf(6.0, 3.5, 0.0, 0.0, 0.0)),
        "vocal" to ("Vocals" to doubleArrayOf(-2.0, -1.0, 3.0, 3.5, 1.0)),
        "treble" to ("Treble" to doubleArrayOf(0.0, 0.0, 0.0, 3.0, 5.5)),
        "loud" to ("Loud" to doubleArrayOf(5.0, 2.0, -1.0, 2.0, 4.5)),
    )

    /** Gain at any frequency, interpolated on a log scale between the five bands. */
    fun gainAt(preset: String, hz: Double): Double {
        val g = list[preset]?.second ?: return 0.0
        if (hz <= bands[0]) return g[0]
        if (hz >= bands[4]) return g[4]
        for (i in 0 until 4) {
            if (hz <= bands[i + 1]) {
                val t = (ln(hz) - ln(bands[i])) / (ln(bands[i + 1]) - ln(bands[i]))
                return g[i] + (g[i + 1] - g[i]) * t
            }
        }
        return 0.0
    }
}

/**
 * Nortch's own music player for the songs on the phone: a queue (Up Next), shuffle,
 * repeat, favourites, recently played, the equalizer, smooth fades between songs,
 * and a media session so the lock screen, headphones and other apps can control it.
 */
object LocalPlayer {
    data class State(
        val song: Song? = null,
        val playing: Boolean = false,
        val positionMs: Long = 0,
        val positionAt: Long = 0,
        val queue: List<Long> = emptyList(),
        val index: Int = -1,
    )

    private lateinit var ctx: Context
    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val st = MutableStateFlow(State())
    val state: StateFlow<State> = st

    val favs = MutableStateFlow<List<Long>>(emptyList())
    val recent = MutableStateFlow<List<Long>>(emptyList())

    private var player: MediaPlayer? = null
    private var eq: Equalizer? = null
    private var session: MediaSession? = null
    private var prepared = false
    private var fadeJob: Job? = null
    private val history = ArrayDeque<Int>()
    private var focus: AudioFocusRequest? = null
    private var resumeOnFocus = false
    private var noisyRegistered = false
    val audioSession: Int get() = try { player?.audioSessionId ?: 0 } catch (_: Exception) { 0 }

    fun init(context: Context) {
        if (::ctx.isInitialized) return
        ctx = context.applicationContext
        favs.value = longs(Prefs.str("favs", "[]"))
        recent.value = longs(Prefs.str("recent", "[]"))
        // Restore Up Next (paused) once the library has loaded.
        scope.launch {
            MusicLibrary.songs.collect { list ->
                if (list.isEmpty() || st.value.song != null) return@collect
                try {
                    val o = JSONObject(Prefs.str("queue", "{}"))
                    val ids = longs(o.optJSONArray("ids")?.toString() ?: "[]").filter { MusicLibrary.get(it) != null }
                    val idx = o.optInt("index", -1)
                    if (ids.isNotEmpty() && idx in ids.indices) {
                        st.value = State(MusicLibrary.get(ids[idx]), false, o.optLong("pos", 0), SystemClock.elapsedRealtime(), ids, idx)
                    }
                } catch (_: Exception) {
                }
            }
        }
        scope.launch { Prefs.settings.collect { applyEq(it.music.eq) } }
    }

    private fun longs(json: String): List<Long> = try {
        val a = JSONArray(json)
        (0 until a.length()).map { a.getLong(it) }
    } catch (_: Exception) {
        emptyList()
    }

    /* ---------------- lists ---------------- */

    fun toggleFav(id: Long) {
        val l = favs.value
        favs.value = if (id in l) l - id else listOf(id) + l
        Prefs.putStr("favs", JSONArray(favs.value).toString())
    }

    private fun addRecent(id: Long) {
        recent.value = (listOf(id) + recent.value.filter { it != id }).take(60)
        Prefs.putStr("recent", JSONArray(recent.value).toString())
    }

    private fun saveQueue() {
        val s = st.value
        Prefs.putStr("queue", JSONObject().put("ids", JSONArray(s.queue.take(2000))).put("index", s.index).put("pos", position()).toString())
    }

    fun position(): Long {
        val s = st.value
        return if (s.playing) s.positionMs + (SystemClock.elapsedRealtime() - s.positionAt) else s.positionMs
    }

    /* ---------------- playing ---------------- */

    /** Plays [ids] starting at [start] (the new Up Next). */
    fun playList(ids: List<Long>, start: Int) {
        if (ids.isEmpty()) return
        history.clear()
        st.value = st.value.copy(queue = ids, index = start.coerceIn(ids.indices))
        startCurrent(0)
    }

    fun playNext(id: Long) {
        val s = st.value
        if (s.song == null) return playList(listOf(id), 0)
        val q = s.queue.toMutableList()
        val at = (s.index + 1).coerceAtMost(q.size)
        q.add(at, id)
        st.value = s.copy(queue = q)
        saveQueue()
    }

    fun addToQueue(id: Long) {
        val s = st.value
        if (s.song == null) return playList(listOf(id), 0)
        st.value = s.copy(queue = s.queue + id)
        saveQueue()
    }

    fun removeAt(i: Int) {
        val s = st.value
        if (i !in s.queue.indices || i == s.index) return
        val q = s.queue.toMutableList().apply { removeAt(i) }
        st.value = s.copy(queue = q, index = if (i < s.index) s.index - 1 else s.index)
        saveQueue()
    }

    fun jumpTo(i: Int) {
        val s = st.value
        if (i !in s.queue.indices) return
        st.value = s.copy(index = i)
        startCurrent(0)
    }

    private fun startCurrent(seekTo: Long) {
        val s = st.value
        val song = s.queue.getOrNull(s.index)?.let { MusicLibrary.get(it) } ?: return
        val smooth = Prefs.now.music.smooth && s.playing && player != null
        fadeJob?.cancel()
        fadeJob = scope.launch {
            if (smooth) fade(1f, 0f, 350)
            open(song, seekTo, autoplay = true)
        }
    }

    private suspend fun open(song: Song, seekTo: Long, autoplay: Boolean) {
        releasePlayer()
        val mp = MediaPlayer()
        player = mp
        prepared = false
        mp.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
        mp.setWakeMode(ctx, android.os.PowerManager.PARTIAL_WAKE_LOCK)
        mp.setOnCompletionListener { onComplete() }
        mp.setOnErrorListener { _, what, extra ->
            CrashLog.line("player error $what/$extra on ${song.id}")
            main.post { skipBroken() }
            true
        }
        val ok = withContext(Dispatchers.IO) {
            try {
                mp.setDataSource(ctx, song.uri)
                mp.prepare()
                true
            } catch (e: Exception) {
                CrashLog.line("player open ${song.id}: $e")
                false
            }
        }
        if (player !== mp) return
        if (!ok) return skipBroken()
        prepared = true
        if (seekTo > 0) mp.seekTo(seekTo.toInt())
        st.value = st.value.copy(song = song, positionMs = seekTo, positionAt = SystemClock.elapsedRealtime())
        attachEq(mp.audioSessionId)
        addRecent(song.id)
        if (autoplay) play(fadeIn = Prefs.now.music.smooth) else publish()
        saveQueue()
    }

    private var broken = 0
    private fun skipBroken() {
        broken++
        if (broken > 5) {
            broken = 0
            pause()
            return
        }
        next(auto = true)
    }

    private fun onComplete() {
        broken = 0
        if (Prefs.now.music.repeat == "one") {
            player?.seekTo(0)
            player?.start()
            st.value = st.value.copy(positionMs = 0, positionAt = SystemClock.elapsedRealtime())
            return
        }
        next(auto = true)
    }

    private suspend fun fade(from: Float, to: Float, ms: Long) {
        val steps = 10
        for (i in 0..steps) {
            val v = from + (to - from) * i / steps
            try {
                player?.setVolume(v, v)
            } catch (_: Exception) {
            }
            delay(ms / steps)
        }
    }

    fun play(fadeIn: Boolean = false) {
        val s = st.value
        if (s.song == null) return
        val mp = player
        if (mp == null || !prepared) {
            // Restored queue, not opened yet.
            fadeJob?.cancel()
            fadeJob = scope.launch { open(s.song, s.positionMs, autoplay = true) }
            return
        }
        if (!requestFocus()) return
        try {
            if (fadeIn) mp.setVolume(0f, 0f) else mp.setVolume(1f, 1f)
            mp.start()
        } catch (_: Exception) {
            return
        }
        if (fadeIn) scope.launch { fade(0f, 1f, 450) }
        st.value = s.copy(playing = true, positionMs = mp.currentPosition.toLong(), positionAt = SystemClock.elapsedRealtime())
        registerNoisy(true)
        publish()
        MusicService.start(ctx)
    }

    fun pause() {
        val s = st.value
        val mp = player
        if (!s.playing) return
        try {
            if (mp != null && prepared) mp.pause()
        } catch (_: Exception) {
        }
        st.value = s.copy(playing = false, positionMs = try { mp?.currentPosition?.toLong() ?: s.positionMs } catch (_: Exception) { s.positionMs }, positionAt = SystemClock.elapsedRealtime())
        registerNoisy(false)
        publish()
        saveQueue()
    }

    fun toggle() = if (st.value.playing) pause() else play()

    fun next(auto: Boolean = false) {
        val s = st.value
        if (s.queue.isEmpty()) return
        val m = Prefs.now.music
        val nextIndex = when {
            m.shuffle && s.queue.size > 1 -> {
                var r: Int
                do r = Random.nextInt(s.queue.size) while (r == s.index)
                r
            }
            s.index + 1 < s.queue.size -> s.index + 1
            m.repeat == "all" || !auto -> 0
            else -> -1
        }
        if (nextIndex < 0) {
            pause()
            seek(0)
            return
        }
        history.addLast(s.index)
        if (history.size > 100) history.removeFirst()
        st.value = s.copy(index = nextIndex, playing = s.playing || auto)
        startCurrent(0)
    }

    fun previous() {
        val s = st.value
        if (position() > 3000) return seek(0)
        val prev = history.removeLastOrNull() ?: if (s.index > 0) s.index - 1 else s.queue.size - 1
        st.value = s.copy(index = prev.coerceIn(s.queue.indices))
        startCurrent(0)
    }

    fun seek(ms: Long) {
        val s = st.value
        try {
            if (prepared) player?.seekTo(ms.toInt())
        } catch (_: Exception) {
        }
        st.value = s.copy(positionMs = ms, positionAt = SystemClock.elapsedRealtime())
        publish()
    }

    fun stop() {
        pause()
        releasePlayer()
        st.value = State(queue = st.value.queue, index = st.value.index, song = st.value.song, positionMs = st.value.positionMs)
        abandonFocus()
        session?.isActive = false
    }

    private fun releasePlayer() {
        try {
            eq?.release()
        } catch (_: Exception) {
        }
        eq = null
        try {
            player?.release()
        } catch (_: Exception) {
        }
        player = null
        prepared = false
    }

    /* ---------------- equalizer ---------------- */

    private fun attachEq(sessionId: Int) {
        try {
            eq?.release()
            eq = Equalizer(0, sessionId)
            applyEq(Prefs.now.music.eq)
        } catch (e: Exception) {
            eq = null
        }
    }

    private fun applyEq(preset: String) {
        val e = eq ?: return
        try {
            val range = e.bandLevelRange
            for (b in 0 until e.numberOfBands) {
                val hz = e.getCenterFreq(b.toShort()) / 1000.0
                val mb = (EqPresets.gainAt(preset, hz) * 100).toInt().coerceIn(range[0].toInt(), range[1].toInt())
                e.setBandLevel(b.toShort(), mb.toShort())
            }
            e.enabled = preset != "flat"
        } catch (_: Exception) {
        }
    }

    /* ---------------- audio focus & headphones ---------------- */

    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS -> {
                resumeOnFocus = false
                pause()
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                resumeOnFocus = st.value.playing
                pause()
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> try {
                player?.setVolume(0.25f, 0.25f)
            } catch (_: Exception) {
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                try {
                    player?.setVolume(1f, 1f)
                } catch (_: Exception) {
                }
                if (resumeOnFocus) play()
                resumeOnFocus = false
            }
        }
    }

    private fun requestFocus(): Boolean {
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val r = if (Build.VERSION.SDK_INT >= 26) {
            val req = focus ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                .setOnAudioFocusChangeListener(focusListener, main)
                .build().also { focus = it }
            am.requestAudioFocus(req)
        } else @Suppress("DEPRECATION") am.requestAudioFocus(focusListener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
        return r == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }

    private fun abandonFocus() {
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        if (Build.VERSION.SDK_INT >= 26) focus?.let { am.abandonAudioFocusRequest(it) } else @Suppress("DEPRECATION") am.abandonAudioFocus(focusListener)
    }

    private val noisy = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            if (i.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) pause()
        }
    }

    private fun registerNoisy(on: Boolean) {
        try {
            if (on && !noisyRegistered) {
                ctx.registerReceiver(noisy, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY))
                noisyRegistered = true
            } else if (!on && noisyRegistered) {
                ctx.unregisterReceiver(noisy)
                noisyRegistered = false
            }
        } catch (_: Exception) {
        }
    }

    /* ---------------- media session ---------------- */

    fun session(): MediaSession {
        session?.let { return it }
        val s = MediaSession(ctx, "Nortch")
        s.setCallback(object : MediaSession.Callback() {
            override fun onPlay() = play()
            override fun onPause() = pause()
            override fun onSkipToNext() = next()
            override fun onSkipToPrevious() = previous()
            override fun onSeekTo(pos: Long) = seek(pos)
            override fun onStop() = pause()
        }, main)
        session = s
        return s
    }

    private var lastMetaId = -1L

    private fun publish() {
        val s = st.value
        val song = s.song ?: return
        val ses = session()
        try {
            if (lastMetaId != song.id) {
                lastMetaId = song.id
                val meta = MediaMetadata.Builder()
                    .putString(MediaMetadata.METADATA_KEY_TITLE, song.title)
                    .putString(MediaMetadata.METADATA_KEY_ARTIST, song.artist)
                    .putString(MediaMetadata.METADATA_KEY_ALBUM, song.album)
                    .putLong(MediaMetadata.METADATA_KEY_DURATION, song.durationMs)
                ses.setMetadata(meta.build())
                // The cover, once decoded.
                scope.launch {
                    val art = withContext(Dispatchers.IO) { MusicLibrary.artBitmap(ctx, song, 512) }
                    if (art != null && st.value.song?.id == song.id) ses.setMetadata(MediaMetadata.Builder(meta.build()).putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, art).build())
                    MusicService.refresh(ctx)
                }
            }
            ses.setPlaybackState(
                PlaybackState.Builder()
                    .setActions(PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS or PlaybackState.ACTION_SEEK_TO or PlaybackState.ACTION_STOP)
                    .setState(if (s.playing) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED, position(), if (s.playing) 1f else 0f, SystemClock.elapsedRealtime())
                    .build()
            )
            ses.isActive = true
        } catch (_: Exception) {
        }
        MusicService.refresh(ctx)
    }

    /** Small helper for lists: is [id] the song playing now. */
    fun isCurrent(id: Long) = st.value.song?.id == id

    @Suppress("unused")
    private fun near(a: Long, b: Long) = abs(a - b) < 1500
}
