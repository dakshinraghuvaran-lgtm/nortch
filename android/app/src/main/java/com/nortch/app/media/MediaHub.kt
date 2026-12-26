package com.nortch.app.media

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.nortch.app.CrashLog
import com.nortch.app.data.Accents
import com.nortch.app.data.Prefs
import com.nortch.app.lyrics.Lyrics
import com.nortch.app.ui.player.PlayerActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.max

/** What's playing right now, from any app (or Nortch's own player). */
data class NowPlaying(
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val positionMs: Long,
    /** SystemClock.elapsedRealtime() when [positionMs] was read. */
    val positionAt: Long,
    val speed: Float,
    val playing: Boolean,
    val pkg: String,
    val local: Boolean,
    val art: ImageBitmap?,
    /** A strong colour from the album art (ARGB), for tints and glows. */
    val color: Int,
    val songId: Long = -1,
) {
    val key get() = "$title\u0001$artist"

    /** Where the song is now (moves on by itself while playing). */
    fun position(now: Long = SystemClock.elapsedRealtime()): Long {
        val p = if (playing) positionMs + ((now - positionAt) * speed).toLong() else positionMs
        return if (durationMs > 0) p.coerceIn(0, durationMs) else max(0, p)
    }
}

/**
 * Follows every app that plays music (Spotify, YouTube Music, JioSaavn, the browser…)
 * through Android's media sessions — needs Notification access — plus Nortch's own
 * player. "Pause" pauses everything that's playing, so stopping from the island,
 * a widget or the lock screen really stops the music.
 */
object MediaHub {
    private lateinit var ctx: Context
    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val state = MutableStateFlow<NowPlaying?>(null)
    val now: StateFlow<NowPlaying?> = state

    /**
     * When the music last stopped playing (or changed song while stopped), on the
     * elapsed-time clock — the island keeps the song up for a moment after.
     */
    val stoppedAt = MutableStateFlow(0L)

    /** Apps seen playing music (package names), for the "music from" setting. */
    val sources = MutableStateFlow<List<String>>(emptyList())

    private var manager: MediaSessionManager? = null
    private val controllers = LinkedHashMap<MediaSession2Key, MediaController>()
    private val callbacks = HashMap<MediaSession2Key, MediaController.Callback>()
    private val lastPlayed = HashMap<String, Long>()

    /** Tapped play/pause: show it straight away for a moment, whatever the app reports. */
    private var optimistic: Pair<Boolean, Long>? = null

    private data class MediaSession2Key(val pkg: String, val token: Any)

    // Album art is decoded and coloured once per song.
    private var artKey = ""
    private var artCache: ImageBitmap? = null
    private var artColor = 0xFF0A84FF.toInt()

    /** Sleep timer: wall-clock ms to stop at, -1 = at the end of this song, 0 = off. */
    val sleepAt = MutableStateFlow(0L)

    /** Screenshots/tests only. */
    internal fun preview(np: NowPlaying?) {
        state.value = np
    }

    fun init(context: Context) {
        if (::ctx.isInitialized) return
        ctx = context.applicationContext
        manager = ctx.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
        scope.launch { LocalPlayer.state.collect { recompute() } }
        scope.launch { Prefs.settings.collect { recompute() } }
        // The once-a-second check only runs while there's a sleep timer to watch — not forever.
        scope.launch {
            sleepAt.collectLatest { at ->
                // (-1 = "end of this song": that's handled when the song changes.)
                while (at > 0L) {
                    delay(1000)
                    checkSleep()
                }
            }
        }
        listenerReady()
    }

    private val sessionsChanged = MediaSessionManager.OnActiveSessionsChangedListener { list -> main.post { setControllers(list ?: emptyList()) } }
    private var listening = false

    /** Notification access was given (or the listener reconnected): start following sessions. */
    fun listenerReady() {
        val m = manager ?: return
        val comp = ComponentName(ctx, NotifListener::class.java)
        try {
            if (!listening) {
                m.addOnActiveSessionsChangedListener(sessionsChanged, comp, main)
                listening = true
            }
            setControllers(m.getActiveSessions(comp))
        } catch (_: SecurityException) {
            // No notification access yet.
        } catch (e: Exception) {
            CrashLog.line("media sessions: $e")
        }
    }

    private fun setControllers(list: List<MediaController>) {
        val keep = list.filter { it.packageName != ctx.packageName }
        val keys = keep.map { MediaSession2Key(it.packageName, it.sessionToken) }.toSet()
        // Drop the gone ones.
        controllers.keys.filter { it !in keys }.forEach { k ->
            callbacks.remove(k)?.let { cb -> controllers[k]?.unregisterCallback(cb) }
            controllers.remove(k)
        }
        keep.forEach { c ->
            val k = MediaSession2Key(c.packageName, c.sessionToken)
            if (k !in controllers) {
                val cb = object : MediaController.Callback() {
                    override fun onPlaybackStateChanged(state: PlaybackState?) = recompute()
                    override fun onMetadataChanged(metadata: MediaMetadata?) = recompute()
                    override fun onSessionDestroyed() {
                        controllers.remove(k)
                        callbacks.remove(k)
                        recompute()
                    }
                }
                try {
                    c.registerCallback(cb, main)
                    controllers[k] = c
                    callbacks[k] = cb
                } catch (_: Exception) {
                }
            }
        }
        sources.value = (sources.value + keep.map { it.packageName }).distinct()
        recompute()
    }

    private fun isPlaying(c: MediaController): Boolean {
        val s = c.playbackState?.state ?: return false
        return s == PlaybackState.STATE_PLAYING || s == PlaybackState.STATE_BUFFERING || s == PlaybackState.STATE_FAST_FORWARDING || s == PlaybackState.STATE_REWINDING
    }

    /** The app to follow: the chosen one, else whatever is playing, else the last one that played. */
    private fun pick(): MediaController? {
        val want = Prefs.now.music.source
        val all = controllers.values.filter { it.metadata != null }
        val pool = if (want != "auto") all.filter { it.packageName == want } else all
        pool.forEach { if (isPlaying(it)) lastPlayed[it.packageName] = SystemClock.elapsedRealtime() }
        return pool.firstOrNull { isPlaying(it) } ?: pool.maxByOrNull { lastPlayed[it.packageName] ?: 0L }
    }

    private fun current(): MediaController? = pick()

    fun recompute() {
        if (!::ctx.isInitialized) return
        val local = LocalPlayer.state.value
        val c = pick()
        val useLocal = local.song != null && (local.playing || c == null || !isPlaying(c))
        val next: NowPlaying? = if (useLocal) {
            val s = local.song!!
            val art = artFor("local:${s.id}") { MusicLibrary.artBitmap(ctx, s, 512) }
            NowPlaying(s.title, s.artist, s.album, s.durationMs, local.positionMs, local.positionAt, 1f, local.playing, ctx.packageName, true, art, artColor, s.id)
        } else if (c != null) {
            val md = c.metadata
            val ps = c.playbackState
            val title = md?.getString(MediaMetadata.METADATA_KEY_TITLE) ?: md?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE) ?: ""
            val artist = md?.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: md?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
                ?: md?.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE) ?: ""
            val album = md?.getString(MediaMetadata.METADATA_KEY_ALBUM) ?: ""
            val dur = md?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
            val art = artFor("${c.packageName}:$title\u0001$artist") { artOf(md) }
            NowPlaying(
                title, artist, album, max(0, dur),
                ps?.position ?: 0L,
                ps?.lastPositionUpdateTime?.takeIf { it > 0 } ?: SystemClock.elapsedRealtime(),
                ps?.playbackSpeed?.takeIf { it > 0f } ?: 1f,
                isPlaying(c), c.packageName, false, art, artColor,
            )
        } else null

        val shown = optimistic?.let { (playing, until) ->
            if (SystemClock.elapsedRealtime() < until && next != null) next.copy(playing = playing, positionMs = next.position(), positionAt = SystemClock.elapsedRealtime())
            else {
                optimistic = null
                next
            }
        } ?: next
        val before = state.value
        if (shown != null && !shown.playing && before != null && (before.playing || before.key != shown.key)) stoppedAt.value = SystemClock.elapsedRealtime()
        if (!practicallySame(before, shown)) state.value = shown
        if (shown != null && shown.key == before?.key) Lyrics.lengthChanged(shown.key, shown.durationMs)
        if (shown?.key != before?.key) {
            if (shown != null && shown.title.isNotBlank()) Lyrics.trackChanged(shown.title, shown.artist, shown.album, shown.durationMs)
            else Lyrics.trackChanged("", "", "", 0)
            if (sleepAt.value == -1L && before != null) {
                // "End of this song": the song changed, so stop now.
                sleepAt.value = 0
                pauseEverything()
            }
        }
    }

    /** The art for [key]; decoded off the main thread the first time (then the state updates). */
    private fun artFor(key: String, load: () -> Bitmap?): ImageBitmap? {
        if (key == artKey) return artCache
        artKey = key
        artCache = null
        scope.launch {
            val bmp = withContext(Dispatchers.IO) {
                try {
                    load()
                } catch (_: Throwable) {
                    null
                }
            }
            if (artKey != key) return@launch
            artColor = bmp?.let { withContext(Dispatchers.Default) { ArtColor.of(it) } } ?: 0xFF0A84FF.toInt()
            artCache = bmp?.asImageBitmap()
            if (Prefs.now.accent == "album") Accents.dynamic = artColor
            recompute()
        }
        return null
    }

    private fun artOf(md: MediaMetadata?): Bitmap? {
        md ?: return null
        val bmp = md.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) ?: md.getBitmap(MediaMetadata.METADATA_KEY_ART) ?: md.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
        if (bmp != null) return scaled(bmp, 512)
        val uri = md.getString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI) ?: md.getString(MediaMetadata.METADATA_KEY_ART_URI) ?: return null
        if (!uri.startsWith("content:") && !uri.startsWith("file:") && !uri.startsWith("android.resource:")) return null
        return try {
            ctx.contentResolver.openInputStream(Uri.parse(uri))?.use { BitmapFactory.decodeStream(it) }?.let { scaled(it, 512) }
        } catch (_: Exception) {
            null
        }
    }

    fun scaled(b: Bitmap, maxSide: Int): Bitmap {
        val side = max(b.width, b.height)
        if (side <= maxSide) return b
        val f = maxSide.toFloat() / side
        return try {
            Bitmap.createScaledBitmap(b, (b.width * f).toInt().coerceAtLeast(1), (b.height * f).toInt().coerceAtLeast(1), true)
        } catch (_: Exception) {
            b
        }
    }

    /* ---------------- controls ---------------- */

    private fun showOptimistic(playing: Boolean) {
        optimistic = playing to SystemClock.elapsedRealtime() + 2500
        recompute()
        main.postDelayed({ recompute() }, 2600)
    }

    fun toggle() {
        val n = state.value ?: return
        if (n.playing) pause() else play()
    }

    fun play() {
        val n = state.value ?: return
        showOptimistic(true)
        if (n.local) LocalPlayer.play() else current()?.transportControls?.play()
    }

    /** Pauses everything that's playing: every app and Nortch's own player. */
    fun pause() {
        showOptimistic(false)
        pauseEverything()
    }

    fun pauseEverything() {
        controllers.values.forEach { c ->
            try {
                if (isPlaying(c)) c.transportControls.pause()
            } catch (_: Exception) {
            }
        }
        LocalPlayer.pause()
    }

    fun next() {
        val n = state.value ?: return
        if (n.local) LocalPlayer.next() else current()?.transportControls?.skipToNext()
    }

    fun previous() {
        val n = state.value ?: return
        if (n.local) LocalPlayer.previous() else current()?.transportControls?.skipToPrevious()
    }

    fun seek(ms: Long) {
        val n = state.value ?: return
        if (n.local) LocalPlayer.seek(ms) else current()?.transportControls?.seekTo(ms)
        state.value = n.copy(positionMs = ms, positionAt = SystemClock.elapsedRealtime())
    }

    /** Opens the app that's playing (Nortch's player for its own songs). */
    fun openApp(context: Context) {
        val n = state.value
        try {
            if (n == null || n.local) {
                context.startActivity(Intent(context, PlayerActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return
            }
            val c = current()
            val pi = c?.sessionActivity
            if (pi != null) pi.send() else context.packageManager.getLaunchIntentForPackage(n.pkg)?.let { context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        } catch (_: Exception) {
            context.packageManager.getLaunchIntentForPackage(n?.pkg ?: return)?.let {
                try {
                    context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } catch (_: Exception) {
                }
            }
        }
    }

    /* ---------------- sleep timer ---------------- */

    fun sleepIn(minutes: Int) {
        sleepAt.value = when {
            minutes < 0 -> -1
            minutes == 0 -> 0
            else -> System.currentTimeMillis() + minutes * 60_000L
        }
    }

    private fun checkSleep() {
        val at = sleepAt.value
        if (at > 0 && System.currentTimeMillis() >= at) {
            sleepAt.value = 0
            pauseEverything()
        }
        if (optimistic != null) recompute()
    }
}

/**
 * Some players report their state every half second with the same song, the same pause/play
 * and a position that's just where it would be anyway. That's not news: not telling the
 * island saves it from redoing its layout over and over.
 */
internal fun practicallySame(a: NowPlaying?, b: NowPlaying?): Boolean {
    if (a == null || b == null) return a == null && b == null
    if (a.copy(positionMs = 0, positionAt = 0) != b.copy(positionMs = 0, positionAt = 0)) return false
    return kotlin.math.abs(a.position() - b.position()) < 400
}

/** A lively colour from an album cover (no library: a small vibrant-colour vote). */
object ArtColor {
    fun of(src: Bitmap): Int {
        val b = try {
            Bitmap.createScaledBitmap(src, 24, 24, true)
        } catch (_: Exception) {
            return 0xFF0A84FF.toInt()
        }
        val hsv = FloatArray(3)
        val buckets = HashMap<Int, FloatArray>() // hue bucket → (weight, r, g, b)
        for (y in 0 until b.height) for (x in 0 until b.width) {
            val p = b.getPixel(x, y)
            android.graphics.Color.colorToHSV(p, hsv)
            val s = hsv[1]
            val v = hsv[2]
            if (v < 0.18f || s < 0.22f) continue
            val w = s * s * v
            val k = (hsv[0] / 24f).toInt()
            val acc = buckets.getOrPut(k) { FloatArray(4) }
            acc[0] += w
            acc[1] += android.graphics.Color.red(p) * w
            acc[2] += android.graphics.Color.green(p) * w
            acc[3] += android.graphics.Color.blue(p) * w
        }
        if (b != src) b.recycle()
        val best = buckets.values.maxByOrNull { it[0] } ?: return 0xFF8E8E93.toInt()
        val r = (best[1] / best[0]).toInt()
        val g = (best[2] / best[0]).toInt()
        val bl = (best[3] / best[0]).toInt()
        // Bright enough to read on dark glass.
        android.graphics.Color.RGBToHSV(r, g, bl, hsv)
        hsv[2] = hsv[2].coerceAtLeast(0.75f)
        hsv[1] = hsv[1].coerceIn(0.45f, 0.9f)
        return android.graphics.Color.HSVToColor(hsv)
    }
}
