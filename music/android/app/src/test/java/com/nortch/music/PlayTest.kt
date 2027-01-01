package com.nortch.music

import kotlinx.coroutines.launch
import kotlinx.coroutines.cancel
import com.nortch.music.play.DeckState
import android.net.ConnectivityManager
import com.nortch.music.cloud.Cloud
import com.nortch.music.cloud.CloudState
import com.nortch.music.cloud.Files
import com.nortch.music.cloud.Member
import com.nortch.music.cloud.Near
import com.nortch.music.cloud.Phase
import com.nortch.music.cloud.Song
import com.nortch.music.cloud.mingle
import com.nortch.music.play.Deck
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** What the player does when a song can't be reached: in the cloud, and on the phone. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class PlayTest {
    @Suppress("UNCHECKED_CAST") private val state get() = Cloud::class.java.getDeclaredField("_state").apply { isAccessible = true }.get(Cloud) as MutableStateFlow<CloudState>
    private fun until(what: String, f: () -> Boolean) { val end = System.currentTimeMillis() + 15_000; while (!f()) { if (System.currentTimeMillis() > end) throw AssertionError("$what, but: ${Deck.state.value} ${uri()} ${Deck.player.playbackState} ${Deck.player.playerError?.errorCodeName}"); step() } }
    /** Everything the player went through since a list was started. (Nothing is really heard here: on a busy computer a whole song can be over between two looks.) */
    private val went = java.util.concurrent.CopyOnWriteArrayList<Pair<DeckState, String?>>()
    private fun play(all: List<Song>, id: String) { went.clear(); Deck.play(all, id, "Test") }
    private fun saw(what: String, song: String, from: String? = null): DeckState {
        fun it() = went.firstOrNull { (d, u) -> d.song == song && d.on && !d.wait && (from == null || u == from) }
        until("$what, and not only ${went.map { (d, u) -> "${d.song} ${d.on} ${d.wait} $u" }}") { it() != null }
        return it()!!.first
    }
    /** (The made-up phone's clock only goes on when it's told to.) */
    private fun step() { shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(50)); Thread.sleep(10) }
    private fun uri() = Deck.player.currentMediaItem?.localConfiguration?.uri?.toString()
    /** A minute of nothing, as a WAV file. */
    private fun file(name: String) = File(app.filesDir, name).apply {
        val n = 8000 * 60
        writeBytes(ByteBuffer.allocate(44 + n).order(ByteOrder.LITTLE_ENDIAN).put("RIFF".toByteArray()).putInt(36 + n).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(1).putInt(8000).putInt(8000).putShort(1).putShort(8).put("data".toByteArray()).putInt(n).put(ByteArray(n) { -128 }).array())
    }.let { android.net.Uri.fromFile(it).toString() }
    private fun net(on: Boolean) {
        val cm = app.getSystemService(ConnectivityManager::class.java)
        shadowOf(cm).setActiveNetworkInfo(if (on) org.robolectric.shadows.ShadowNetworkInfo.newInstance(android.net.NetworkInfo.DetailedState.CONNECTED, ConnectivityManager.TYPE_WIFI, 0, true, android.net.NetworkInfo.State.CONNECTED) else null)
        Cloud.look()
        assertEquals(on, Cloud.online.value)
    }

    @Test fun itGoesOn() {
        val watch = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined)
        try {
            until("the sign-in") { Cloud.now.phase == Phase.Out }
            watch.launch { Deck.state.collect { went += it to uri() } }
            val cloud = listOf(Song("c1", "Firefly", "Nila", ms = 60_000, bytes = 500, file = "c1.mp3"), Song("c2", "Low Tide", "Orin", ms = 60_000, bytes = 900, file = "c2.mp3"), Song("c3", "Kite", "Orin", ms = 60_000, bytes = 700, file = "c3.mp3"))
            val a = Song("h1", "Firefly", "Nila", ms = 60_000, bytes = 400, here = file("a.wav")); val b = Song("h2", "Low Tide", "Orin", ms = 60_000, bytes = 900, here = file("b.wav")); val own = Song("h9", "Own", "Me", ms = 60_000, bytes = 1, here = file("o.wav"))
            val m = mingle(cloud, Near(listOf(a, b, own), mapOf("h1" to "c1", "h2" to "c2")))
            assertEquals(setOf("c1", "c2"), m.copies.keys)
            state.value = CloudState(Phase.In, Member("a", "Mimi", 300, null), songs = m.all, song = m.song, shared = cloud, copies = m.copies, loaded = true)
            val (c1, c2, c3) = cloud

            // The very same file is on the phone: it plays from there at once.
            net(true)
            play(listOf(c2), c2.id)
            assertEquals(b.here, uri())
            saw("it plays", "c2", b.here)

            // Another file of the song: only when the cloud can't be reached. (Nobody is signed in here, so it can't.)
            net(false)
            play(listOf(c1, c3), c1.id)
            assertEquals("nm://song/c1", uri())
            assertEquals(listOf("c1", "c3"), saw("the phone's own file", "c1", a.here).ids.take(2))

            // Not on the phone, and no internet: on with one that is.
            play(listOf(c3, own), c3.id)
            saw("the next one that's here", "h9")
            assertEquals(listOf("c3", "h9"), went.mapNotNull { it.first.song }.dropWhile { it != "c3" }.distinct().take(2))

            // None that is: it waits, and tries again once there's internet.
            play(listOf(c3), c3.id)
            until("it waits") { Deck.player.playerError != null && Deck.state.value.wait }
            assertTrue(Deck.state.value.on)
            net(true)
            until("it tries again") { Deck.player.playerError == null }
            // Pause while it waits: it's over.
            net(false)
            until("it waits again") { Deck.player.playerError != null && Deck.state.value.wait }
            Deck.toggle()
            assertFalse(Deck.state.value.on); assertFalse(Deck.state.value.wait); assertFalse(Deck.player.playWhenReady)
            net(true)
            repeat(60) { step() }
            assertFalse(Deck.state.value.on)
            assertTrue(Files.plays("c1")); assertTrue(Files.plays("h9")); assertFalse(Files.plays("c3"))

            // The phone's file is gone, and there's internet: the cloud's again.
            File(app.filesDir, "b.wav").delete()
            play(listOf(c2), c2.id)
            assertEquals(b.here, uri())
            until("the cloud's") { uri() == "nm://song/c2" || went.any { it.second == "nm://song/c2" } }
        } finally {
            watch.cancel()
            Deck.player.stop()
            runCatching { com.google.firebase.FirebaseApp.getInstance().delete() }
        }
    }
}
