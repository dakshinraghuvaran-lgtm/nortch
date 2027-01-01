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
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.nortch.music.Prefs
import com.nortch.music.cloud.Cloud
import com.nortch.music.cloud.Files
import com.nortch.music.cloud.Now
import com.nortch.music.cloud.Song
import com.nortch.music.cloud.known
import com.nortch.music.main
import com.nortch.music.say
import com.nortch.music.words.radio
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** What the player says: at one moment ([DeckState]), or as the screen sees it, part by part ([com.nortch.music.ui.Tune]). */
interface Heard {
    val song: String?
    val on: Boolean
    val wait: Boolean
    val ids: List<String>
    val index: Int
    /** "Playing from…" */
    val from: String
    val shuffle: Boolean
    val repeat: Int
    /** When the sleep timer ends, or -1: after this song. */
    val sleep: Long
    /** The friend this phone plays along with. */
    val along: String?
    /** The first song the app added by itself, after the list was over. */
    val like: String?
}
@Immutable data class DeckState(
    override val song: String? = null, override val on: Boolean = false, override val wait: Boolean = false, override val ids: List<String> = emptyList(), override val index: Int = 0,
    override val from: String = "", override val shuffle: Boolean = false, override val repeat: Int = Player.REPEAT_MODE_OFF,
    override val sleep: Long = 0, override val along: String? = null, override val like: String? = null,
) : Heard

/** The player. Its list is always the real order to come (shuffled or not). For the screen's thread. */
object Deck {
    lateinit var player: ExoPlayer
        private set
    val state = MutableStateFlow(DeckState())
    /** The list as it was, for when shuffle is turned off. */
    private var base = emptyList<String>()

    fun start(c: Context) {
        player = maker(c, C.USAGE_MEDIA, true, ear = true)
            .setHandleAudioBecomingNoisy(true).setWakeMode(C.WAKE_MODE_NETWORK)
            .setLoadControl(DefaultLoadControl.Builder().setBufferDurationsMs(50_000, 120_000, 700, 2000).build())
            .build()
        player.addListener(object : Player.Listener {
            override fun onEvents(p: Player, e: Player.Events) {
                if (e.containsAny(Player.EVENT_TIMELINE_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION)) listed()
                state.value = state.value.copy(song = p.currentMediaItem?.mediaId, index = p.currentMediaItemIndex, on = p.playWhenReady && p.playbackState != Player.STATE_ENDED && (p.playbackState != Player.STATE_IDLE || hoping), wait = p.playWhenReady && (p.playbackState == Player.STATE_BUFFERING || hoping), repeat = p.repeatMode)
                if (e.containsAny(Player.EVENT_IS_PLAYING_CHANGED, Player.EVENT_PLAYBACK_PARAMETERS_CHANGED)) Beat.run(p.isPlaying, p.playbackParameters.speed)
                if (e.containsAny(Player.EVENT_IS_PLAYING_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION)) {
                    main.removeCallbacks(beat)
                    if (p.isPlaying) { last = SystemClock.elapsedRealtime(); main.post(beat); goOn(); p.nextMediaItemIndex.let { n -> Files.ahead(if (n < 0) emptyList() else (n until minOf(n + 2, p.mediaItemCount)).map { p.getMediaItemAt(it).mediaId }) } } else tick()
                    tell()
                    save()
                }
                if (e.contains(Player.EVENT_MEDIA_ITEM_TRANSITION)) { sound(); if (p.currentMediaItem?.mediaId != unsure) { unsure = null; tried.clear(); tries = 0 } }
                com.nortch.music.Widget.update()
            }
            override fun onPlayWhenReadyChanged(on: Boolean, why: Int) { if (!following) alone(); if (!on) { unmix(); giveUp() }; if (why == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) sleepIn(0) }
            // The same song again (repeat) is another play.
            override fun onPositionDiscontinuity(a: Player.PositionInfo, b: Player.PositionInfo, why: Int) { if (why != Player.DISCONTINUITY_REASON_AUTO_TRANSITION) Beat.jump(); if (why == Player.DISCONTINUITY_REASON_SEEK && !mixing) unmix(); if (why == Player.DISCONTINUITY_REASON_AUTO_TRANSITION && a.mediaItemIndex == b.mediaItemIndex) { tick(); flush() } }
            override fun onPlayerError(e: PlaybackException) = failed(e)
        })
        leftover()
        com.nortch.music.work.launch(kotlinx.coroutines.Dispatchers.Main) { Cloud.state.map { c -> c.members }.distinctUntilChanged().collect { keepUp(); asked(it) } }
    }
    /** A player for our songs. [focus]: other apps' sound stops for it. */
    fun maker(c: Context, usage: Int, focus: Boolean, ear: Boolean = false, feel: () -> String = { how().first }) = ExoPlayer.Builder(c, Moods.Factory(c, feel, ear))
        .setAudioAttributes(AudioAttributes.Builder().setUsage(usage).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), focus)
        .setMediaSourceFactory(DefaultMediaSourceFactory(c, Exact).setDataSourceFactory(Files.source()).setLoadErrorHandlingPolicy(PATIENT))
    /** On weak internet it tries a few more times before the song stops; without any it doesn't. */
    private val PATIENT = object : DefaultLoadErrorHandlingPolicy(6) {
        override fun getRetryDelayMsFor(i: LoadErrorHandlingPolicy.LoadErrorInfo): Long = if (!Cloud.online.value && i.errorCount > 1 || status(i.exception) in listOf(401, 404)) C.TIME_UNSET else super.getRetryDelayMsFor(i)
    }
    /** What the file server said, if it said something. */
    private fun status(e: Throwable?): Int { var x = e; while (x != null) { if (x is HttpDataSource.InvalidResponseCodeException) return x.responseCode; x = x.cause }; return 0 }

    /* ---------------- how it sounds ---------------- */

    /** dB for low to high. */
    val EQ = linkedMapOf("flat" to ("Off" to listOf(0, 0, 0, 0, 0)), "bass" to ("More bass" to listOf(6, 4, 0, 0, 1)), "voice" to ("Clear voices" to listOf(-3, 0, 4, 3, 0)), "bright" to ("Bright" to listOf(0, 0, 0, 3, 5)), "party" to ("Party" to listOf(5, 2, -1, 2, 4)), "soft" to ("Soft night" to listOf(1, 1, 0, -3, -5)))
    private val AT = listOf(60, 230, 910, 3600, 14000)
    private var eq: android.media.audiofx.Equalizer? = null
    /** The mood and the speed; listening together it's the friend's, so it sounds the same for both. */
    @Volatile private var feel = "none" to 1f
    private fun how() = feel
    /** How fast songs go by. */
    var pace = 1f
        private set
    /** Loud songs are turned down to match the rest; the equalizer is only made when it's wanted. */
    fun sound() {
        val f = state.value.along?.let { id -> Cloud.now.members.firstOrNull { it.id == id }?.now }
        feel = if (f != null) f.mood to f.speed else Prefs.mood.value to Prefs.speed.value
        val own = MOODS[feel.first]?.rate ?: 1f
        pace = if (own == 1f) feel.second else own
        PlaybackParameters(pace, if (own == 1f) 1f else own).let { if (player.playbackParameters != it) player.playbackParameters = it }
        val db = EQ[Prefs.eq.value]?.second ?: return
        val loud = Cloud.now.song[player.currentMediaItem?.mediaId]?.loud?.takeIf { it < 0 } ?: -11f
        // (Room for what's boosted, so it doesn't crackle.)
        player.volume = (if (Prefs.level.value) Math.pow(10.0, (-14.0 - loud) / 20).coerceAtMost(1.0) else 1.0).toFloat() * Math.pow(10.0, -maxOf(0, db.max()) / 40.0).toFloat() * into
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

    /** Mood or speed changed here: whoever follows hears it too. */
    fun told() { if (player.isPlaying) tell() }

    /* ---------------- one song runs into the next ---------------- */

    /** Plays the end of the old song, while [player] already starts the next. */
    private var tail: ExoPlayer? = null
    private var step = 0
    private var stepAt = 0L
    private var tailAt = 0L
    private var tailLoud = 1f
    /** How far the new song has come in (0 to 1). */
    private var into = 1f
    /** The app itself is skipping to the next song. */
    private var mixing = false

    private fun mayMix() {
        val long = Prefs.fade.value * 1000L
        val s = state.value
        if (long == 0L || tail != null || s.along != null || s.sleep == -1L || player.repeatMode == Player.REPEAT_MODE_ONE || !player.hasNextMediaItem() || !player.isPlaying || player.duration < long * 3) return
        val at = player.duration - (long * pace).toLong()
        if (at - player.currentPosition !in 0..(6000 * pace).toLong()) return
        tailAt = at
        step = 0
        tail = maker(com.nortch.music.app, C.USAGE_MEDIA, false).setWakeMode(C.WAKE_MODE_NETWORK).build().apply {
            audioSessionId = player.audioSessionId
            playbackParameters = player.playbackParameters
            volume = player.volume
            setMediaItem(player.currentMediaItem!!, at)
            prepare()
        }
        main.postDelayed(mixer, 100)
    }
    private val mixer = object : Runnable {
        override fun run() {
            val t = tail ?: return
            val now = SystemClock.elapsedRealtime()
            when (step) {
                0 -> if (player.currentPosition >= tailAt) {
                    if (t.playbackState == Player.STATE_READY) { tailLoud = player.volume; t.volume = tailLoud; t.play(); step = 1; stepAt = now }
                    // (Not in time: the songs just follow each other.)
                    else if (player.currentPosition > tailAt + 1500) return unmix()
                }
                1 -> if (t.isPlaying && now - stepAt > 90) {
                    into = 0f
                    mixing = true
                    player.volume = 0f
                    player.seekToNextMediaItem()
                    mixing = false
                    step = 2
                    stepAt = now
                } else if (now - stepAt > 1200) return unmix()
                else -> {
                    val k = (now - stepAt) / (Prefs.fade.value * 1000f).coerceAtLeast(1f)
                    if (k >= 1 || t.playbackState == Player.STATE_ENDED) return unmix()
                    t.volume = tailLoud * Math.cos(k * Math.PI / 2).toFloat()
                    into = Math.sin(k * Math.PI / 2).toFloat()
                    sound()
                }
            }
            main.postDelayed(this, if (step == 0) 40 else 60)
        }
    }
    private fun unmix() {
        val t = tail ?: return
        main.removeCallbacks(mixer)
        tail = null
        t.release()
        into = 1f
        sound()
    }

    /* ---------------- songs like these ---------------- */

    private var finding: Job? = null
    /** The list is nearly over: songs like these go on (Settings). */
    private fun goOn() {
        val s = state.value
        if (!Prefs.endless.value || s.along != null || player.repeatMode != Player.REPEAT_MODE_OFF || player.hasNextMediaItem() || player.mediaItemCount == 0 || finding?.isActive == true) return
        val c = Cloud.now
        val ids = List(player.mediaItemCount) { player.getMediaItemAt(it).mediaId }
        finding = com.nortch.music.work.launch(Dispatchers.Main) {
            val more = withContext(Dispatchers.Default) {
                val near = if (Cloud.online.value) c.known() else Files.saved.value.let { h -> c.songs.filter { (h[it.id] ?: 0f) >= 1f || it.here.isNotEmpty() || it.id in c.copies } }
                radio(ids.takeLast(3).mapNotNull { c.song[it] }, near, c.song, c.plays, System.currentTimeMillis().toString(), 20, ids.takeLast(minOf(80, near.size / 2)).toSet())
            }
            if (more.isEmpty() || player.hasNextMediaItem() || player.mediaItemCount == 0 || player.getMediaItemAt(player.mediaItemCount - 1).mediaId != ids.last()) return@launch
            base = base + more.map { it.id }
            state.value = state.value.copy(like = state.value.like ?: more[0].id)
            player.addMediaItems(more.map(::item))
            save()
        }
    }
    /** Starts from one song and goes on with ones like it. */
    fun radioOf(s: Song) {
        val c = Cloud.now
        com.nortch.music.work.launch(Dispatchers.Main) {
            val more = withContext(Dispatchers.Default) { radio(listOf(s), c.known(), c.song, c.plays, s.id + System.currentTimeMillis(), 40) }
            if (state.value.shuffle) shuffle(false)
            play(listOf(s) + more, s.id, "${s.title} radio")
        }
    }

    /** Who's listening with me: the friend I follow, or whoever follows me. */
    fun company(c: com.nortch.music.cloud.Known, along: String?, song: String?): List<com.nortch.music.cloud.Member> {
        fun fresh(m: com.nortch.music.cloud.Member) = m.now?.on == true && System.currentTimeMillis() - m.now.at < 100_000
        if (along != null) return c.members.filter { it.id == along || it.id != c.me?.id && it.with == along && fresh(it) }
        return c.members.filter { it.id != c.me?.id && it.with == c.me?.id && fresh(it) && song != null && song == it.now?.song }
    }
    private var askedAt = System.currentTimeMillis()
    /** A friend who's listening with me puts a song in my queue. */
    private fun asked(all: List<com.nortch.music.cloud.Member>) {
        if (!state.value.on || state.value.along != null) return
        for (m in all) {
            val a = m.asks ?: continue
            if (a.to != Cloud.now.me?.id || a.at <= askedAt || System.currentTimeMillis() - a.at > 120_000) continue
            askedAt = a.at
            val s = Cloud.now.song[a.song] ?: continue
            player.addMediaItem(player.currentMediaItemIndex + 1, item(s))
            save()
            say("${m.name} put ${s.title} in the queue.")
        }
    }

    private var following = false
    private var heardOf = 0L
    /** Touching the player yourself ends it. */
    fun follow(id: String) { state.value = state.value.copy(along = id); Cloud.with(id); heardOf = 0; keepUp() }
    fun alone() { if (state.value.along != null) { state.value = state.value.copy(along = null); Cloud.with(null); sound() } }
    private fun keepUp() {
        val f = Cloud.now.members.firstOrNull { it.id == (state.value.along ?: return) } ?: return
        val n = f.now ?: return
        if (n.at == heardOf) return
        heardOf = n.at
        val s = Cloud.now.song[n.song] ?: return
        sound()
        val at = n.ms + if (n.on) ((System.currentTimeMillis() - n.at).coerceIn(0, 90_000) * pace).toLong() else 0
        following = true
        try {
            if (player.currentMediaItem?.mediaId != s.id) {
                base = listOf(s.id)
                state.value = state.value.copy(from = "${f.name}, together", shuffle = false, like = null)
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
    fun item(s: Song): MediaItem = MediaItem.Builder().setMediaId(s.id).apply { Files.uriOf(s).let { u -> setUri(u); if (u.scheme == "nm") setCustomCacheKey(s.id) } }.setMediaMetadata(
        MediaMetadata.Builder().setTitle(s.title).setArtist(s.artist).setAlbumTitle(s.album.ifEmpty { null }).setDurationMs(s.ms.takeIf { it > 0 }).setIsPlayable(true).setIsBrowsable(false)
            .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC).setArtworkUri((s.cover?.let { "nm://cover/$it" } ?: "nm://word/${s.id}").toUri()).build(),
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
        state.value = state.value.copy(from = from, like = null)
        val by = songs.associateBy { it.id }
        player.setMediaItems(ids.map { item(by.getValue(it)) }, ids.indexOf(start).coerceAtLeast(0), at)
        player.prepare()
        player.play()
    }
    fun toggle() {
        alone()
        if (player.mediaItemCount == 0) return
        if (hoping) { giveUp(); return player.pause() }
        if (player.playWhenReady && player.playbackState != Player.STATE_ENDED && player.playbackState != Player.STATE_IDLE) return player.pause()
        if (player.playbackState == Player.STATE_ENDED) player.seekTo(0, 0)
        player.prepare()
        player.play()
    }
    /** How far the song is (ms), and whether it's really moving. */
    fun at(): Long = if (::player.isInitialized) player.currentPosition.coerceAtLeast(0) else 0
    fun playing() = ::player.isInitialized && player.isPlaying
    fun next() { alone(); if (player.hasNextMediaItem()) { player.seekToNextMediaItem(); player.prepare(); player.play() } }
    fun previous() { alone(); if (player.currentPosition > 4000 || !player.hasPreviousMediaItem()) player.seekTo(0) else player.seekToPreviousMediaItem(); player.prepare(); player.play() }
    /** The song before this one, also in the middle of a song. */
    fun before() { alone(); if (player.hasPreviousMediaItem()) player.seekToPreviousMediaItem() else player.seekTo(0); player.prepare(); player.play() }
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

    /* ---------------- a few seconds of a song (the guessing game) ---------------- */

    private var clip: ExoPlayer? = null
    fun clip(s: Song, from: Long, ready: () -> Unit, loud: Float = 0.6f, bad: () -> Unit) {
        clipOff()
        if (player.playWhenReady) player.pause()
        clip = maker(com.nortch.music.app, C.USAGE_MEDIA, true) { "none" }.build().apply {
            setMediaItem(item(s), from)
            var told = false
            addListener(object : Player.Listener {
                override fun onIsPlayingChanged(on: Boolean) { if (on && !told) { told = true; ready() } }
                override fun onPlayerError(e: PlaybackException) { if (!told) { told = true; bad() } }
            })
            volume = loud
            prepare()
            play()
        }
    }
    fun clipAt(): Long = clip?.currentPosition ?: 0
    fun clipLoud(v: Float) { clip?.volume = v }
    fun clipOff() { clip?.release(); clip = null }

    /* ---------------- what goes wrong ---------------- */

    private var fails = 0
    /** The song something went wrong with, where it was tried from, and how often. */
    private var unsure: String? = null
    private val tried = HashSet<String>()
    private var tries = 0
    /** It's the way to the cloud that failed, not the song. */
    private var line = false
    /** The song that's on, from somewhere else. */
    private fun swap(now: MediaItem, to: android.net.Uri) {
        val i = player.currentMediaItemIndex
        val at = player.currentPosition
        player.replaceMediaItem(i, now.buildUpon().setUri(to).setCustomCacheKey(if (to.scheme == "nm") now.mediaId else null).build())
        player.seekTo(i, at)
    }
    /** It tries again by itself in a moment, or when there's internet again. */
    private var hoping = false
    private val retry = Runnable { if (hoping) { hoping = false; player.prepare() } }
    private var hope: Job? = null
    private fun giveUp() { if (!hoping) return; hoping = false; main.removeCallbacks(retry); hope?.cancel(); state.value = state.value.copy(on = false, wait = false) }

    private fun failed(e: PlaybackException) {
        android.util.Log.w("NortchMusic", e)
        Cloud.look()
        val now = player.currentMediaItem ?: return
        val s = Cloud.now.song[now.mediaId]
        val title = s?.title ?: "This song"
        unsure = now.mediaId
        val from = now.localConfiguration?.uri
        from?.let { tried += it.toString() }
        // The same song from somewhere else: its file on this phone, or the one in the cloud.
        val other = if (s == null || s.here.isNotEmpty()) null else if (from?.scheme == "nm") Cloud.now.copies[s.id]?.here?.toUri() else Files.songUri(s.id)
        val code = status(e)
        if (code == 401) Cloud.stale = true
        val cloud = s != null && s.here.isEmpty()
        // (A file that's broken, or a kind this phone can't play, won't get better by waiting.)
        if (cloud && from?.scheme == "nm") line = e.errorCode in listOf(PlaybackException.ERROR_CODE_IO_UNSPECIFIED, PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED, PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT, PlaybackException.ERROR_CODE_TIMEOUT) || code == 401 || code == 403 || code == 429 || code >= 500
        if (other != null && tried.add(other.toString())) { swap(now, other); return player.prepare() }
        if (cloud && line && player.playWhenReady) {
            val online = Cloud.online.value
            // Without internet, what's on the phone goes first.
            if (!online) (player.currentMediaItemIndex + 1 until player.mediaItemCount).firstOrNull { Files.plays(player.getMediaItemAt(it).mediaId) }?.let { i ->
                say("No internet. On with the songs that are on your phone.")
                player.seekTo(i, 0)
                return player.prepare()
            }
            if (!online || ++tries < 8) {
                if (from?.scheme != "nm") swap(now, Files.songUri(s!!.id))
                if (tries <= 1) say(if (online) "The internet is weak. Still trying\u2026" else "No internet, and $title isn't downloaded. It plays as soon as you're back online.")
                hoping = true
                state.value = state.value.copy(on = true, wait = true)
                main.removeCallbacks(retry)
                hope?.cancel()
                if (online) main.postDelayed(retry, 1000L * minOf(1 shl tries, 12))
                else hope = com.nortch.music.work.launch(Dispatchers.Main) { Cloud.online.first { it }; kotlinx.coroutines.delay(800); retry.run() }
                return
            }
        }
        tries = 0
        tried.clear()
        val why = if (s == null) "That song isn't in the cloud any more." else if (code == 404) "$title is missing in the cloud. It has to be added again." else if (line && cloud) "$title can't be reached right now. Try again in a moment." else "$title couldn't be played."
        say(why)
        // One bad song doesn't stop the music.
        if (++fails < 4 && player.hasNextMediaItem()) next() else fails = 0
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
        if (ms > 5000) { fails = 0; tries = 0; if (tried.isNotEmpty()) tried.clear() }
        mayMix()
        if (player.isPlaying && player.duration - player.currentPosition < 40_000) goOn()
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
        Prefs.put("queue", JSONObject().put("ids", JSONArray(ids)).put("i", player.currentMediaItemIndex - from).put("ms", player.currentPosition).put("from", s.from).put("like", s.like).put("shuffle", s.shuffle).put("repeat", player.repeatMode).put("base", JSONArray(base.take(3000))).toString())
    }
    class Saved(val items: List<MediaItem>, val index: Int, val ms: Long)
    fun saved(): Saved? = runCatching {
        val o = JSONObject(Prefs.get("queue") ?: return null)
        val ids = o.getJSONArray("ids").let { a -> List(a.length(), a::getString) }
        val now = ids[o.getInt("i")]
        val here = ids.filter { it in Cloud.now.song }
        if (now !in here) return null
        base = o.getJSONArray("base").let { a -> List(a.length(), a::getString) }
        state.value = state.value.copy(from = o.getString("from"), like = o.optString("like").ifEmpty { null }, shuffle = o.getBoolean("shuffle"))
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
