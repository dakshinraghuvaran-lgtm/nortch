@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.nortch.music.play

import android.content.ComponentName
import android.content.Context
import android.os.SystemClock
import androidx.compose.runtime.Immutable
import androidx.core.net.toUri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.nortch.music.Prefs
import com.nortch.music.cloud.Cloud
import com.nortch.music.cloud.Files
import com.nortch.music.cloud.Now
import com.nortch.music.cloud.Song
import com.nortch.music.main
import com.nortch.music.say
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

@Immutable data class DeckState(
    val song: String? = null, val on: Boolean = false, val wait: Boolean = false, val ids: List<String> = emptyList(), val index: Int = 0,
    /** "Playing from…" */ val from: String = "", val shuffle: Boolean = false, val repeat: Int = Player.REPEAT_MODE_OFF,
    /** When the sleep timer ends, or -1: after this song. */ val sleep: Long = 0,
    /** The friend this phone plays along with. */ val along: String? = null,
)

/** The player. Its list is always the real order to come (shuffled or not). For the screen's thread. */
object Deck {
    lateinit var player: ExoPlayer
        private set
    val state = MutableStateFlow(DeckState())
    /** The list as it was, for when shuffle is turned off. */
    private var base = emptyList<String>()

    fun start(c: Context) {
        player = ExoPlayer.Builder(c)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true)
            .setHandleAudioBecomingNoisy(true).setWakeMode(C.WAKE_MODE_NETWORK)
            .setMediaSourceFactory(DefaultMediaSourceFactory(c).setDataSourceFactory(Files.source()))
            .setLoadControl(DefaultLoadControl.Builder().setBufferDurationsMs(50_000, 120_000, 700, 2000).build())
            .build()
        player.addListener(object : Player.Listener {
            override fun onEvents(p: Player, e: Player.Events) {
                if (e.containsAny(Player.EVENT_TIMELINE_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION)) listed()
                state.value = state.value.copy(song = p.currentMediaItem?.mediaId, index = p.currentMediaItemIndex, on = p.playWhenReady && p.playbackState != Player.STATE_ENDED && p.playbackState != Player.STATE_IDLE, wait = p.playWhenReady && p.playbackState == Player.STATE_BUFFERING, repeat = p.repeatMode)
                if (e.containsAny(Player.EVENT_IS_PLAYING_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION)) {
                    main.removeCallbacks(beat)
                    if (p.isPlaying) { last = SystemClock.elapsedRealtime(); main.post(beat) } else tick()
                    tell()
                    save()
                }
                if (e.contains(Player.EVENT_MEDIA_ITEM_TRANSITION)) sound()
                com.nortch.music.Widget.update()
            }
            override fun onPlayWhenReadyChanged(on: Boolean, why: Int) { if (!following) alone(); if (why == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) sleepIn(0) }
            // The same song again (repeat) is another play.
            override fun onPositionDiscontinuity(a: Player.PositionInfo, b: Player.PositionInfo, why: Int) { if (why == Player.DISCONTINUITY_REASON_AUTO_TRANSITION && a.mediaItemIndex == b.mediaItemIndex) { tick(); flush() } }
            override fun onPlayerError(e: PlaybackException) = failed(e)
        })
        leftover()
        com.nortch.music.work.launch(kotlinx.coroutines.Dispatchers.Main) { Cloud.state.map { c -> c.members }.distinctUntilChanged().collect { keepUp() } }
    }

    /* ---------------- how it sounds ---------------- */

    /** dB for low to high. */
    val EQ = linkedMapOf("flat" to ("Off" to listOf(0, 0, 0, 0, 0)), "bass" to ("More bass" to listOf(6, 4, 0, 0, 1)), "voice" to ("Clear voices" to listOf(-3, 0, 4, 3, 0)), "bright" to ("Bright" to listOf(0, 0, 0, 3, 5)), "party" to ("Party" to listOf(5, 2, -1, 2, 4)), "soft" to ("Soft night" to listOf(1, 1, 0, -3, -5)))
    private val AT = listOf(60, 230, 910, 3600, 14000)
    private var eq: android.media.audiofx.Equalizer? = null
    /** Loud songs are turned down to match the rest; the equalizer is only made when it's wanted. */
    fun sound() {
        val db = EQ[Prefs.eq.value]?.second ?: return
        val loud = Cloud.now.song[player.currentMediaItem?.mediaId]?.loud?.takeIf { it < 0 } ?: -11f
        // (Room for what's boosted, so it doesn't crackle.)
        player.volume = (if (Prefs.level.value) Math.pow(10.0, (-14.0 - loud) / 20).coerceAtMost(1.0) else 1.0).toFloat() * Math.pow(10.0, -maxOf(0, db.max()) / 40.0).toFloat()
        if (db.all { it == 0 }) { eq?.enabled = false; return }
        runCatching {
            val e = eq ?: android.media.audiofx.Equalizer(0, player.audioSessionId).also { eq = it }
            val (low, high) = e.bandLevelRange.let { it[0].toInt() to it[1].toInt() }
            for (b in 0 until e.numberOfBands) {
                val hz = Math.log((e.getCenterFreq(b.toShort()) / 1000.0).coerceIn(60.0, 14000.0))
                val i = AT.indexOfLast { Math.log(it.toDouble()) <= hz + 1e-9 }.coerceIn(0, 3)
                val a = Math.log(AT[i].toDouble())
                val k = (hz - a) / (Math.log(AT[i + 1].toDouble()) - a)
                e.setBandLevel(b.toShort(), ((db[i] + (db[i + 1] - db[i]) * k) * 100).toInt().coerceIn(low, high).toShort())
            }
            e.enabled = true
        }.onFailure { android.util.Log.w("NortchMusic", it); eq = null }
    }

    /* ---------------- listening together: this phone does what a friend's does ---------------- */

    private var following = false
    private var heardOf = 0L
    /** Touching the player yourself ends it. */
    fun follow(id: String) { state.value = state.value.copy(along = id); heardOf = 0; keepUp() }
    fun alone() { if (state.value.along != null) state.value = state.value.copy(along = null) }
    private fun keepUp() {
        val f = Cloud.now.members.firstOrNull { it.id == (state.value.along ?: return) } ?: return
        val n = f.now ?: return
        if (n.at == heardOf) return
        heardOf = n.at
        val s = Cloud.now.song[n.song] ?: return
        val at = n.ms + if (n.on) (System.currentTimeMillis() - n.at).coerceIn(0, 90_000) else 0
        following = true
        try {
            if (player.currentMediaItem?.mediaId != s.id) {
                base = listOf(s.id)
                state.value = state.value.copy(from = "${f.name}, together", shuffle = false)
                player.setMediaItems(listOf(item(s)), 0, at)
                player.prepare()
                player.playWhenReady = n.on
            } else if (n.on != player.playWhenReady) { if (n.on) { player.seekTo(at); player.prepare() }; player.playWhenReady = n.on }
            else if (n.on && kotlin.math.abs(player.currentPosition - at) > 3500) player.seekTo(at)
        } finally {
            // (What it changed is told a moment later.)
            main.postDelayed({ following = false }, 300)
        }
    }

    /* ---------------- the list ---------------- */

    private fun item(id: String): MediaItem? = Cloud.now.song[id]?.let(::item)
    fun item(s: Song): MediaItem = MediaItem.Builder().setMediaId(s.id).setUri(Files.songUri(s.id)).setCustomCacheKey(s.id).setMediaMetadata(
        MediaMetadata.Builder().setTitle(s.title).setArtist(s.artist).setAlbumTitle(s.album.ifEmpty { null }).setDurationMs(s.ms.takeIf { it > 0 }).setIsPlayable(true).setIsBrowsable(false)
            .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC).setArtworkUri(s.cover?.let { "nm://cover/$it".toUri() }).build(),
    ).build()

    private fun listed() {
        val ids = List(player.mediaItemCount) { player.getMediaItemAt(it).mediaId }
        if (ids != state.value.ids) state.value = state.value.copy(ids = ids)
    }

    /** Plays [songs] from [first] (null: from the top, or anywhere when shuffled). */
    fun play(songs: List<Song>, first: String?, from: String, at: Long = 0) {
        if (songs.isEmpty()) return
        alone()
        base = songs.map { it.id }
        val mix = state.value.shuffle
        val start = first ?: if (mix) base.random() else base[0]
        val ids = if (mix) listOf(start) + (base - start).shuffled() else base
        state.value = state.value.copy(from = from)
        val by = songs.associateBy { it.id }
        player.setMediaItems(ids.map { item(by.getValue(it)) }, ids.indexOf(start).coerceAtLeast(0), at)
        player.prepare()
        player.play()
    }
    fun toggle() {
        alone()
        if (player.mediaItemCount == 0) return
        if (player.playWhenReady && player.playbackState != Player.STATE_ENDED && player.playbackState != Player.STATE_IDLE) return player.pause()
        if (player.playbackState == Player.STATE_ENDED) player.seekTo(0, 0)
        player.prepare()
        player.play()
    }
    fun next() { alone(); if (player.hasNextMediaItem()) { player.seekToNextMediaItem(); player.prepare(); player.play() } }
    fun previous() { alone(); if (player.currentPosition > 4000 || !player.hasPreviousMediaItem()) player.seekTo(0) else player.seekToPreviousMediaItem(); player.prepare(); player.play() }
    fun goTo(index: Int) { alone(); player.seekTo(index, 0); player.prepare(); player.play() }
    fun seek(ms: Long) { alone(); player.seekTo(ms.coerceAtLeast(0)) }

    fun shuffle(on: Boolean) {
        state.value = state.value.copy(shuffle = on)
        val now = player.currentMediaItem?.mediaId ?: return
        // Only around the song that's playing: it goes on undisturbed.
        val i = player.currentMediaItemIndex
        val ids = if (on) (base - now).shuffled() else base
        val before = if (on) emptyList() else ids.subList(0, ids.indexOf(now).coerceAtLeast(0))
        val after = if (on) ids else ids.subList(ids.indexOf(now) + 1, ids.size)
        if (i + 1 < player.mediaItemCount) player.removeMediaItems(i + 1, player.mediaItemCount)
        if (i > 0) player.removeMediaItems(0, i)
        player.addMediaItems(after.mapNotNull(::item))
        if (before.isNotEmpty()) player.addMediaItems(0, before.mapNotNull(::item))
        save()
    }
    fun repeat() {
        player.repeatMode = when (player.repeatMode) { Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL; Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE; else -> Player.REPEAT_MODE_OFF }
        save()
    }
    fun playNext(songs: List<Song>) {
        if (player.mediaItemCount == 0) return play(songs, null, "Queue")
        player.addMediaItems(player.currentMediaItemIndex + 1, songs.map(::item))
        say(if (songs.size == 1) "Plays next." else "${songs.size} songs play next.")
        save()
    }
    fun playLast(songs: List<Song>) {
        if (player.mediaItemCount == 0) return play(songs, null, "Queue")
        player.addMediaItems(songs.map(::item))
        say("Added to the queue.")
        save()
    }
    fun drop(index: Int) { if (index in 0 until player.mediaItemCount) { player.removeMediaItem(index); save() } }
    fun move(from: Int, to: Int) { player.moveMediaItem(from, to); save() }
    /** Going on with what another device was playing. */
    fun takeOver(n: Now) {
        val s = Cloud.now.song[n.song] ?: return
        play(Cloud.now.songs, s.id, "All songs", n.ms + if (n.on) (System.currentTimeMillis() - n.at).coerceIn(0, 100_000) else 0)
    }

    /** [minutes] 0: off, -1: after this song. */
    fun sleepIn(minutes: Int) {
        player.pauseAtEndOfMediaItems = minutes == -1
        state.value = state.value.copy(sleep = if (minutes > 0) System.currentTimeMillis() + minutes * 60_000L else minutes.toLong())
    }

    /* ---------------- what goes wrong ---------------- */

    private var fails = 0
    private fun failed(e: PlaybackException) {
        android.util.Log.w("NortchMusic", e)
        val title = Cloud.now.song[player.currentMediaItem?.mediaId]?.title ?: "This song"
        if (!Cloud.online.value) return say("$title isn't on this phone, and there's no internet.")
        // One bad song doesn't stop the music.
        if (++fails < 4 && player.hasNextMediaItem()) { say("$title couldn't be played."); next() } else { fails = 0; say("$title couldn't be played. Try again in a moment.") }
    }

    /* ---------------- listening time (Wrapped) ---------------- */

    private var heard: String? = null
    private var since = 0L
    private var ms = 0L
    private var last = 0L
    private var told = 0L
    private var kept = 0L
    private val beat = object : Runnable { override fun run() { tick(); if (player.isPlaying) main.postDelayed(this, 1000) } }

    private fun tick() {
        val t = SystemClock.elapsedRealtime()
        val id = player.currentMediaItem?.mediaId
        val step = if (last > 0) (t - last).coerceAtMost(5000) else 0
        last = if (player.isPlaying) t else 0
        if (heard != null) ms += step
        if (heard != id) {
            flush()
            if (id != null && player.isPlaying) { heard = id; since = System.currentTimeMillis(); ms = 0 }
        }
        if (ms > 5000) fails = 0
        if (t - kept > 10_000) { kept = t; heard?.let { Prefs.put("heard", "$it|$since|$ms") }; save() }
        if (player.isPlaying && t - told > 80_000) tell()
        val s = state.value.sleep
        if (s > 0 && System.currentTimeMillis() > s) { sleepIn(0); player.pause(); say("Sleep timer: paused. Good night.") }
    }
    private fun flush() {
        heard?.let { if (ms >= 5000) Cloud.played(it, since, ms) }
        heard = null
        ms = 0
        Prefs.put("heard", null)
    }
    /** What was playing when the app was closed. */
    private fun leftover() {
        val h = Prefs.get("heard")?.split("|") ?: return
        Prefs.put("heard", null)
        // (Once it's known whose it is.)
        main.postDelayed({ if (h.size == 3 && h[2].toLong() >= 5000 && Cloud.now.me != null) Cloud.played(h[0], h[1].toLong(), h[2].toLong()) }, 4000)
    }
    private fun tell() {
        told = SystemClock.elapsedRealtime()
        player.currentMediaItem?.mediaId?.let { Cloud.playingNow(it, player.currentPosition, player.isPlaying) }
    }

    /* ---------------- the same song next time ---------------- */

    private fun save() {
        if (player.mediaItemCount == 0) return
        val s = state.value
        // (Around the song: a list of thousands isn't written every few seconds.)
        val from = (player.currentMediaItemIndex - 50).coerceAtLeast(0)
        val ids = List(minOf(player.mediaItemCount - from, 400)) { player.getMediaItemAt(from + it).mediaId }
        Prefs.put("queue", JSONObject().put("ids", JSONArray(ids)).put("i", player.currentMediaItemIndex - from).put("ms", player.currentPosition).put("from", s.from).put("shuffle", s.shuffle).put("repeat", player.repeatMode).put("base", JSONArray(base.take(3000))).toString())
    }
    class Saved(val items: List<MediaItem>, val index: Int, val ms: Long)
    fun saved(): Saved? = runCatching {
        val o = JSONObject(Prefs.get("queue") ?: return null)
        val ids = o.getJSONArray("ids").let { a -> List(a.length(), a::getString) }
        val now = ids[o.getInt("i")]
        val here = ids.filter { it in Cloud.now.song }
        if (now !in here) return null
        base = o.getJSONArray("base").let { a -> List(a.length(), a::getString) }
        state.value = state.value.copy(from = o.getString("from"), shuffle = o.getBoolean("shuffle"))
        player.repeatMode = o.getInt("repeat")
        Saved(here.mapNotNull(::item), here.indexOf(now), o.getLong("ms"))
    }.getOrNull()
    /** Puts the last song back, paused. */
    fun restore() {
        if (player.mediaItemCount > 0) return
        val s = saved() ?: return
        player.setMediaItems(s.items, s.index, s.ms)
    }
    fun clear() { player.stop(); player.clearMediaItems(); Prefs.put("queue", null) }

    /* ---------------- the service ---------------- */

    private var link: ListenableFuture<MediaController>? = null
    /** While the app is open it's tied to the service, which then stays on by itself while music plays. */
    fun connect(c: Context) { if (link == null) link = MediaController.Builder(c, SessionToken(c, ComponentName(c, PlayService::class.java))).buildAsync() }
    fun disconnect() { link?.let(MediaController::releaseFuture); link = null }
}
