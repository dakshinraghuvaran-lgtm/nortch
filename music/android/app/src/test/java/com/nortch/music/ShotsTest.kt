package com.nortch.music

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import com.nortch.app.lyrics.LLine
import com.nortch.music.cloud.Cloud
import com.nortch.music.cloud.CloudState
import com.nortch.music.cloud.Member
import com.nortch.music.cloud.Phase
import com.nortch.music.cloud.Playlist
import com.nortch.music.cloud.Song
import com.nortch.music.play.Deck
import com.nortch.music.play.DeckState
import com.nortch.music.ui.Look
import com.nortch.music.ui.Nav
import com.nortch.music.ui.NowPlaying
import com.nortch.music.ui.View
import com.nortch.music.words.Lyrics
import com.nortch.music.words.Play
import com.nortch.music.words.Words
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assume.assumeTrue
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.assertIsDisplayed
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The main screens, drawn to pictures (into the folder in SHOTS). Made-up songs, drawn covers. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h780dp-xhdpi")
class ShotsTest {
    @get:Rule val rule = createComposeRule()
    private val out = System.getProperty("shots").orEmpty()
    private val now = System.currentTimeMillis()

    private val colors = listOf(0xFFB5432F, 0xFF1F7A8C, 0xFF6D4BB0, 0xFF2F8F5B, 0xFFC2702B, 0xFF9A3466, 0xFF3E5BA9, 0xFF7A6A2F).map { it.toInt() }
    /** The next test starts the app again, and Firebase only starts once. */
    @org.junit.After fun tidy() { runCatching { com.google.firebase.FirebaseApp.getInstance().delete() } }

    /** A drawn cover, kept where the app keeps the ones it fetched. */
    private fun cover(k: Int): String {
        val b = Bitmap.createBitmap(600, 600, Bitmap.Config.ARGB_8888); val c = Canvas(b); val p = Paint(1)
        p.shader = LinearGradient(0f, 0f, 600f, 600f, colors[k % 8], colors[(k + 3) % 8], Shader.TileMode.CLAMP); c.drawRect(0f, 0f, 600f, 600f, p); p.shader = null
        p.color = 0xE6FFF1D6.toInt()
        when (k % 4) {
            0 -> c.drawCircle(300f, 250f, 120f, p)
            1 -> c.drawPath(Path().apply { moveTo(300f, 110f); lineTo(480f, 430f); lineTo(120f, 430f); close() }, p)
            2 -> { p.style = Paint.Style.STROKE; p.strokeWidth = 46f; for (r in 1..3) c.drawCircle(300f, 300f, r * 80f, p) }
            else -> for (i in 0..4) c.drawRoundRect(110f + i * 84f, 420f - (i * 67 % 260), 160f + i * 84f, 500f, 26f, 26f, p)
        }
        val name = "covers/art$k.png"
        val f = File(File(RuntimeEnvironment.getApplication().filesDir, "covers").apply { mkdirs() }, name.replace('/', '_'))
        f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return name
    }

    private fun demo(): CloudState {
        val names = listOf(
            Triple("Paper Boats", "Lina Rao", "Blue Hour"), Triple("Late Bus Home", "The Quiet Lanes", "Side Streets"), Triple("Neon Garden", "Miro Sun", "Neon Garden"),
            Triple("Morning Tide", "Lina Rao, Kavi", "Blue Hour"), Triple("Red Bicycle", "The Quiet Lanes", "Side Streets"), Triple("\u0bae\u0bb4\u0bc8 \u0ba8\u0bc7\u0bb0\u0bae\u0bcd", "Kavi", "Monsoon Tapes"),
            Triple("Glass River", "The Quiet Lanes", "Side Streets"), Triple("Slow Kite", "Miro Sun", "Neon Garden"), Triple("Copper Rain", "Lina Rao", "Blue Hour"),
            Triple("Night Tram", "Kavi", "Monsoon Tapes"), Triple("Little Engines", "Asha & Co", ""), Triple("A very long song name that goes on and on past the edge", "Somebody With A Long Name", ""),
        )
        val covers = (0..7).map { cover(it) }
        val songs = names.mapIndexed { i, (t, a, al) ->
            val k = mapOf("Blue Hour" to 0, "Side Streets" to 1, "Neon Garden" to 2, "Monsoon Tapes" to 3)[al] ?: (4 + i % 4)
            Song("s$i", t, a, al, i + 1, if (i % 3 == 0) 2014 else 2023, listOf("Pop", "Indie", "Melody", "Lo-fi")[i % 4], 190_000L + i * 7000, "f$i", 4_000_000, covers[k], colors[k], by = "a", at = now - i * 3_600_000L)
        }
        val me = Member("a", "Mimi", 300, null); val dax = Member("b", "Dax", 190, null)
        val lists = listOf(Playlist("p1", "a", "Road trip", true, songs.map { it.id }.take(7), now - 9000), Playlist("p2", "a", "Rainy evenings", false, listOf("s5", "s9", "s2", "s0"), now - 20_000))
        val plays = listOf(1, 4, 0, 5, 2, 8, 1, 4, 0, 1, 6, 9, 2, 5).mapIndexed { i, s -> Play("s$s", now - i * 5_000_000L, 180_000, "Phone") }
        return CloudState(Phase.In, me, "mimi@example.com", listOf(me, dax), songs, songs.associateBy { it.id }, lists, mapOf("s0" to now, "s4" to now - 1, "s5" to now - 2), plays, loaded = true)
    }

    @Suppress("UNCHECKED_CAST")
    private fun put(s: CloudState) { val f = Cloud::class.java.getDeclaredField("_state"); f.isAccessible = true; (f.get(Cloud) as MutableStateFlow<CloudState>).value = s }

    private fun shot(name: String, v: View = View.Home, playing: Boolean = true, full: Boolean = false, swipes: Int = 0, type: String = "", state: CloudState? = null, before: () -> Unit = {}) {
        assumeTrue(out.isNotEmpty())
        Prefs.glass(false)
        shadowOf(android.os.Looper.getMainLooper()).idle()
        put(state ?: demo())
        Deck.state.value = if (state != null) DeckState() else DeckState("s4", playing, false, listOf("s4", "s1", "s6", "s0"), 0, "Road trip")
        Nav.stack.clear(); Nav.stack.add(View.Home); if (v != View.Home) Nav.stack.add(v)
        Nav.side = "song"; Nav.sheet = null; Nav.libraryTab = "all"
        before()
        rule.mainClock.autoAdvance = false
        rule.setContent { Look { if (full) NowPlaying() else Inside() } }
        // Covers come from another thread; give them a few turns of the clock.
        fun settle() = repeat(12) { rule.mainClock.advanceTimeBy(250); Thread.sleep(60) }
        settle()
        repeat(swipes) { rule.onRoot().performTouchInput { swipeUp(startY = bottom * 0.8f, endY = bottom * 0.12f) }; settle() }
        if (type.isNotEmpty()) { rule.onNode(androidx.compose.ui.test.hasSetTextAction()).performTextInput(type); settle() }
        File(out).mkdirs()
        val view = (rule.onRoot().fetchSemanticsNode().root as androidx.compose.ui.platform.ViewRootForTest).view
        val b = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { view.draw(Canvas(b)) }
        File(out, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun home() = shot("home")
    @Test @Config(qualifiers = "w360dp-h2000dp-xhdpi") fun homeLong() = shot("home-long")
    @Test fun search() = shot("search", View.Search)
    @Test fun library() = shot("library", View.Library)
    @Test fun librarySongs() = shot("library-songs", View.Library) { Nav.libraryTab = "songs" }
    @Test fun playlist() = shot("playlist", View.Tape("p1"))
    @Test fun artist() = shot("artist", View.Artist("The Quiet Lanes"))
    @Test fun liked() = shot("liked", View.Liked)
    @Test fun player() = shot("player", full = true) { words() }
    @Test fun playerDown() = shot("player-down", full = true, swipes = 1) { words() }
    @Test fun playlistDown() = shot("playlist-down", View.Tape("p1"), swipes = 1)
    @Test fun searching() = shot("searching", View.Search, type = "lanes")
    @Test @Config(qualifiers = "w360dp-h1400dp-xhdpi") fun playerLong() = shot("player-long", full = true) { words() }
    @Test @Config(qualifiers = "w320dp-h620dp-xhdpi", fontScale = 1.3f) fun homeSmall() = shot("home-small")
    @Test @Config(qualifiers = "w320dp-h620dp-xhdpi", fontScale = 1.3f) fun playerSmall() = shot("player-small", full = true) { words() }

    @Test fun lyrics() = shot("lyrics", full = true) { words(); Nav.side = "lyrics" }
    @Test fun queue() = shot("queue", full = true) { words(); Nav.side = "queue" }
    @Test fun empty() = shot("empty", playing = false, state = CloudState(Phase.In, Member("a", "Mimi", 300, null), loaded = true))

    /** Not pictures: the new places to tap and swipe do what they say. */
    private fun open(full: Boolean) {
        assumeTrue(out.isNotEmpty())
        shadowOf(android.os.Looper.getMainLooper()).idle()
        put(demo()); words()
        Deck.state.value = DeckState("s4", false, false, listOf("s4", "s1", "s6", "s0"), 0, "Road trip")
        Nav.stack.clear(); Nav.stack.add(View.Home); Nav.side = "song"; Nav.sheet = null; Nav.libraryTab = "all"; Nav.now = full
        rule.setContent { Look { if (full) NowPlaying() else Inside() } }
        rule.waitForIdle()
    }
    private fun tap(text: String) { rule.onAllNodesWithText(text).onFirst().performClick(); rule.waitForIdle() }

    @Test fun pullsThePlayerDown() {
        open(true)
        rule.onRoot().performTouchInput { swipeUp(startY = bottom * 0.8f, endY = bottom * 0.2f) }; rule.waitForIdle()
        rule.onNodeWithText("More from The Quiet Lanes").assertIsDisplayed()
        // Down again from there only scrolls back; the player stays.
        rule.onRoot().performTouchInput { swipeDown(startY = bottom * 0.3f, endY = bottom * 0.75f, durationMillis = 900) }; rule.waitForIdle()
        assertTrue(Nav.now)
        rule.onRoot().performTouchInput { swipeDown(startY = bottom * 0.3f, endY = bottom * 0.95f, durationMillis = 900) }; rule.waitForIdle()
        rule.onRoot().performTouchInput { swipeDown(startY = bottom * 0.3f, endY = bottom * 0.95f, durationMillis = 900) }; rule.waitForIdle()
        assertFalse(Nav.now)
    }
    @Test fun lyricsCardOpensTheLyrics() {
        open(true)
        rule.onNodeWithText("Lyrics").performScrollTo().performClick(); rule.waitForIdle()
        assertEquals("lyrics", Nav.side)
    }
    @Test fun tilesAndTabsLead() {
        open(false)
        tap("Liked songs"); assertEquals(View.Liked, Nav.stack.last())
        tap("Search"); assertEquals(View.Search, Nav.stack.last())
        tap("Pop"); assertEquals(View.Genre("Pop"), Nav.stack.last())
        tap("Library"); assertEquals(View.Library, Nav.stack.last())
        tap("Artists"); assertEquals("artists", Nav.libraryTab)
        tap("Kavi"); assertEquals(View.Artist("Kavi"), Nav.stack.last())
        tap("Home"); assertEquals(View.Home, Nav.stack.last())
    }

    private fun words() {
        // (The finder is told it already looked, so it asks nobody on the internet.)
        Lyrics.show(demo().song.getValue("s4"))
        Lyrics.state.value = Words("s4", "found", listOf("We painted it the colour of June", "and rode it past the river", "the bell was broken anyway", "you sang instead", "all the way down the hill").mapIndexed { i, t -> LLine(i * 4000L, t) }, source = "test")
    }
}
