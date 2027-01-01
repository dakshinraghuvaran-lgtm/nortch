package com.nortch.music

import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.padding
import com.nortch.music.ui.rememberBeing
import com.nortch.music.ui.WEAR
import com.nortch.music.ui.POSES
import com.nortch.music.ui.Alive
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.layout.size
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import com.nortch.app.lyrics.LLine
import com.nortch.music.cloud.Phone
import com.nortch.music.cloud.Cloud
import com.nortch.music.cloud.CloudState
import com.nortch.music.cloud.Member
import com.nortch.music.cloud.Phase
import com.nortch.music.cloud.Playlist
import com.nortch.music.cloud.Song
import com.nortch.music.play.Deck
import com.nortch.music.play.DeckState
import com.nortch.music.ui.Hot
import com.nortch.music.ui.NIGHT
import com.nortch.music.ui.theme
import com.nortch.music.ui.themeOf
import com.nortch.music.ui.Chosen
import com.nortch.music.ui.Look
import com.nortch.music.ui.Nav
import com.nortch.music.ui.Ink
import com.nortch.music.ui.Lift
import com.nortch.music.ui.Looks
import com.nortch.music.ui.LyricsMenu
import androidx.compose.runtime.remember
import com.nortch.music.ui.Sheet
import com.nortch.music.ui.Slim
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.longClick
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

/** A third of the pictures each, so they can be made side by side. */
class Third(c: Class<*>) : RobolectricTestRunner(c) {
    override fun computeTestMethods() = super.computeTestMethods().sortedBy { it.name }.filterIndexed { i, _ -> i % 3 == testClass.javaClass.simpleName["Shots".length] - 'A' }
}
@RunWith(Third::class) class ShotsATest : Shots()
@RunWith(Third::class) class ShotsBTest : Shots()
@RunWith(Third::class) class ShotsCTest : Shots()

/** The main screens, drawn to pictures (into the folder in SHOTS). Made-up songs, drawn covers. */
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h780dp-xhdpi")
abstract class Shots {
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
        val me = Member("a", "Mimi", 300, null); val dax = Member("b", "Duckkie", 190, null)
        val lists = listOf(Playlist("p1", "a", "Road trip", true, songs.map { it.id }.take(7), now - 9000), Playlist("p2", "a", "Rainy evenings", false, listOf("s5", "s9", "s2", "s0"), now - 20_000))
        val plays = listOf(1, 4, 0, 5, 2, 8, 1, 4, 0, 1, 6, 9, 2, 5).mapIndexed { i, s -> Play("s$s", now - i * 5_000_000L, 180_000, "Phone") }
        return CloudState(Phase.In, me, "mimi@example.com", listOf(me, dax), songs, songs.associateBy { it.id }, lists, mapOf("s0" to now, "s4" to now - 1, "s5" to now - 2), plays, loaded = true)
    }

    @Suppress("UNCHECKED_CAST")
    private fun put(s: CloudState) { val f = Cloud::class.java.getDeclaredField("_state"); f.isAccessible = true; (f.get(Cloud) as MutableStateFlow<CloudState>).value = s }

    /** [lift]: how far the big player is up. [look]: which one. [wait]: how long the app is left alone first (ms). */
    private fun shot(name: String, v: View = View.Home, playing: Boolean = true, full: Boolean = false, swipes: Int = 0, type: String = "", state: CloudState? = null, glass: Boolean = true, look: String = "full", lift: Float? = null, wait: Long = 3000, before: () -> Unit = {}) {
        assumeTrue(out.isNotEmpty())
        Prefs.glass(glass); Prefs.look(look); Slim.on = false
        shadowOf(android.os.Looper.getMainLooper()).idle()
        put(state ?: demo())
        Deck.state.value = if (state != null) DeckState() else DeckState("s4", playing, false, listOf("s4", "s1", "s6", "s0"), 0, "Road trip")
        Nav.stack.clear(); Nav.stack.add(View.Home); if (v != View.Home) Nav.stack.add(v)
        theme = NIGHT; Hot = NIGHT.hot
        Nav.side = "song"; Nav.sheet = null; Nav.libraryTab = "all"; Nav.now = full; Chosen.stop(); Lift.hold(if (full) 1f else 0f)
        before()
        com.nortch.music.ui.Here.look()
        rule.mainClock.autoAdvance = false
        rule.setContent { Look { Box(Modifier.fillMaxSize().background(Ink)) { Inside() } } }
        // Covers come from another thread; give them a few turns of the clock.
        fun settle(ms: Long = 3000) = repeat(12) { rule.mainClock.advanceTimeBy(ms / 12); Thread.sleep(60) }
        settle(wait)
        repeat(swipes) { rule.onRoot().performTouchInput { swipeUp(startY = bottom * 0.7f, endY = bottom * 0.12f) }; settle() }
        if (type.isNotEmpty()) { rule.onNode(androidx.compose.ui.test.hasSetTextAction()).performTextInput(type); settle() }
        if (lift != null) { rule.runOnUiThread { Lift.hold(lift) }; repeat(3) { rule.mainClock.advanceTimeByFrame() }; Thread.sleep(200); rule.mainClock.advanceTimeByFrame() }
        after()
        keep(name)
    }
    private fun keep(name: String) {
        File(out).mkdirs()
        val view = (rule.onRoot().fetchSemanticsNode().root as androidx.compose.ui.platform.ViewRootForTest).view
        val b = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        // As a phone draws it (layers, blur and the lens in the glass).
        rule.runOnUiThread { Class.forName("org.robolectric.shadows.HardwareRenderingScreenshot").getDeclaredMethod("takeScreenshot", android.view.View::class.java, Bitmap::class.java).apply { isAccessible = true }.invoke(null, view, b) }
        File(out, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** A real library: many songs that came alone, and singers written in more than one way. */
    private fun big(fresh: Boolean = false): CloudState {
        val d = demo()
        val who = listOf("A.R. Mahesh", "A. R. Mahesh", "AR Mahesh", "Nila", "Nila, A.R. Mahesh", "Ravi Dev", "Tara Wells", "Tara Wells, Ravi Dev", "June Harbor", "Orin", "Bea Stone", "Kiran V", "Mo Field", "Yara", "Leo Marsh", "Zed", "Priya N", "Old Pier", "Hana", "Ilya", "Cass", "Dev & Asha")
        val names = listOf("Harbor", "Lantern", "Saffron", "Window Seat", "First Rain", "Mango Street", "Low Tide", "Paper Moon", "Tin Roof", "Long Way", "Hill Station", "Kite Season")
        val more = (0 until 170).map { i ->
            val a = who[(i * 7) % who.size]
            Song("b$i", names[i % 12] + if (i >= 12) " ${i / 12 + 1}" else "", a, if (i % 9 < 2) "Coast Road" else if (i % 4 == 0) "" else "Single $i", i, 2000 + i % 26, listOf("Pop", "Melody", "Folk")[i % 3], 200_000, "g$i", 5_000_000, "covers/art${(i * 5) % 8}.png", colors[(i * 5) % 8], by = if (fresh) "b" else "a", at = now - i * 1_300_000L)
        }
        val all = more + d.songs.map { if (fresh) it.copy(by = "b") else it }
        return d.copy(songs = all, song = all.associateBy { it.id }, plays = if (fresh) emptyList() else (0..60).map { i -> Play(if (i % 5 == 0) "b2" else "b${(i * 11) % 90}", now - i * 4_100_000L, 180_000, "Phone") } , liked = if (fresh) emptyMap() else mapOf("b2" to now, "b7" to now - 5), lists = if (fresh) emptyList() else d.lists)
    }
    @Test fun bigLibrary() = shot("big-library", View.Library, state = big())
    @Test fun bigAlbums() = shot("big-albums", View.Library, state = big()) { Nav.libraryTab = "albums" }
    @Test fun bigArtists() = shot("big-artists", View.Library, state = big()) { Nav.libraryTab = "artists" }
    @Test @Config(qualifiers = "w360dp-h1900dp-xhdpi") fun bigArtist() = shot("big-artist", View.Artist("AR Mahesh"), state = big())
    @Test fun recents() = shot("recents", View.Recent, state = big()) { Nav.recentTab = "played" }
    @Test fun recentsAdded() = shot("recents-added", View.Recent, state = big(true)) { Nav.recentTab = "added" }
    /** Someone new, whose friend brought all the songs. */
    @Test @Config(qualifiers = "w360dp-h1500dp-xhdpi") fun homeNew() = shot("home-new", state = big(true))
    private fun live() = demo().let { d -> val f = d.members[1].copy(now = com.nortch.music.cloud.Now("s2", 40_000, true, "Phone", now)); d.copy(members = listOf(d.members[0], f)) }
    @Test fun homeLive() = shot("home-live", state = live()) { online() }
    @Suppress("UNCHECKED_CAST") private fun online() { val f = Cloud::class.java.getDeclaredField("online"); f.isAccessible = true; (f.get(Cloud) as? MutableStateFlow<Boolean>)?.value = true }
    /** The heart on the card floats up; many quick taps go as one note. */
    @Test fun heartSent() = shot("heart-sent", state = live()) { online(); after = { rule.onNodeWithContentDescription("Send Duckkie a heart").performClick(); repeat(14) { rule.mainClock.advanceTimeByFrame() } } }
    @Test fun lyricsLit() = shot("lyrics-lit", full = true, wait = 1500) { words(); at(7000); Nav.side = "lyrics"; after = { rule.runOnUiThread { at(8100) }; repeat(26) { rule.mainClock.advanceTimeByFrame() } } }

    /* ---------------- the chat ---------------- */

    private fun tiny(k: Int): String { val b = Bitmap.createBitmap(16, 20, Bitmap.Config.ARGB_8888); b.eraseColor(colors[k]); return java.io.ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.JPEG, 50, it) }.toByteArray().let { android.util.Base64.encodeToString(it, 2) } }
    /** Everything there can be in one. */
    private fun talk(short: Boolean = false): com.nortch.music.cloud.Talk {
        fun m(ago: Long, mine: Boolean, text: String = "", song: String = "", a: Long = 0, b: Long = 0, pic: Int = -1, w: Int = 900, h: Int = 1200, re: String = "", seen: Long = 0, sending: Boolean = false, part: Float = 1f) =
            com.nortch.music.cloud.Msg("~m$ago", if (mine) "a" else "b", if (mine) "b" else "a", now - ago * 60_000L, text, song, a, b, if (pic >= 0) cover(pic) else "", w, h, if (pic >= 0) tiny(pic) else "", re, false, seen, sending, part)
        val all = listOf(
            m(1, true, pic = 2, sending = true, part = 0.6f), m(4, false, "\uD83E\uDD7A\u2764\uFE0F"), m(5, false, "This part is so us", "s4", 11_000, 22_000), m(9, true, "okay wait, listen to this one", seen = 5), m(10, true, "", "s1"),
            m(11, true, "Same hereee", re = "~m14"), m(14, false, "Can't stop playing the one you sent me yesterday, it's on repeat since I woke up"), m(15, false, "Good morninggg"), m(1500, true, pic = 1, w = 1200, h = 900), m(1501, false, "Show me where you are"),
        )
        val l = if (short) all.drop(1).take(4) else all
        return com.nortch.music.cloud.Talk("b", l, mapOf("~m14" to mapOf("a" to "\u2764\uFE0F"), "~m1500" to mapOf("b" to "\uD83D\uDE02")), if (short) 2 else 0, now - 9 * 60_000L)
    }
    private fun chat(t: com.nortch.music.cloud.Talk = talk()) { com.nortch.music.cloud.Chat.state.value = mapOf("b" to t); Prefs.put("chat read  b", "${now * 2}"); online(); words() }
    @Test fun chatPage() = shot("chat", View.Chat("b"), state = live()) { chat() }
    @Test fun chatPink() = shot("chat-pink", View.Chat("b"), state = hers().let { it.copy(members = live().members) }) { pink(); chat() }
    @Test fun chatSongs() = shot("chat-songs", View.Chat("b"), state = live()) { val t = talk(); chat(com.nortch.music.cloud.Talk("b", t.all.drop(1).take(5), t.faces)) }
    @Test @Config(qualifiers = "w360dp-h1500dp-xhdpi") fun chatTall() = shot("chat-tall", View.Chat("b"), state = live()) { chat() }
    @Test @Config(qualifiers = "w360dp-h1500dp-xhdpi") fun chatTallPink() = shot("chat-tall-pink", View.Chat("b"), state = hers().let { it.copy(members = live().members) }) { pink(); chat() }
    @Test fun chatMenu() = shot("chat-menu", View.Chat("b"), state = live()) { chat(); after = { rule.onNodeWithText("okay wait, listen to this one").performTouchInput { longClick() }; repeat(10) { rule.mainClock.advanceTimeByFrame() }; val s = Nav.sheet; rule.runOnUiThread { assertTrue(s != null) } } }
    @Test fun chatFirst() = shot("chat-first", View.Chat("b"), state = hers()) { pink(); chat(com.nortch.music.cloud.Talk("b")) }
    @Test fun chatHome() = shot("chat-home", state = hers()) { pink(); chat(talk(true)) }
    @Test fun chatFriends() = shot("chat-friends", View.Friends, state = live()) { chat(talk(true)) }
    @Test fun chatPhotos() = shot("chat-photos", View.Photos("b"), state = live()) { chat() }
    @Test fun chatBig() = sheet("chat-big", before = { chat(); com.nortch.music.ui.Big1.on = "b" to "~m1500" }) { Box(Modifier.fillMaxSize()) { com.nortch.music.ui.BigPhoto() } }
    @Test fun chatPanel() = shot("chat-panel", View.Chat("b"), state = live()) {
        chat()
        com.nortch.music.ui.Roll.recent = { List(12) { android.net.Uri.parse("content://photos/$it") } }
        com.nortch.music.ui.Roll.small = { u -> Bitmap.createBitmap(90, 90, Bitmap.Config.ARGB_8888).also { it.eraseColor(colors[u.lastPathSegment!!.toInt() % 8]) }.asImageBitmap() }
        shadowOf(RuntimeEnvironment.getApplication()).grantPermissions("android.permission.READ_MEDIA_IMAGES")
        after = { rule.onNodeWithContentDescription("Send a photo").performClick(); repeat(60) { rule.mainClock.advanceTimeByFrame(); Thread.sleep(8) } }
    }
    @Test fun chatSmall() { RuntimeEnvironment.setFontScale(1.4f); shot("chat-small", View.Chat("b"), state = live()) { chat() } }
    private fun sheet(name: String, state: CloudState = live(), before: () -> Unit = {}, what: @androidx.compose.runtime.Composable () -> Unit) {
        assumeTrue(out.isNotEmpty())
        shadowOf(android.os.Looper.getMainLooper()).idle()
        put(state); Deck.state.value = DeckState("s4", true, false, listOf("s4", "s1"), 0, "Road trip"); theme = NIGHT; Hot = NIGHT.hot; before(); com.nortch.music.ui.Here.look()
        rule.mainClock.autoAdvance = false
        rule.setContent { Look { Box(Modifier.fillMaxSize().background(Sheet).padding(top = 30.dp)) { what() } } }
        repeat(14) { rule.mainClock.advanceTimeBy(200); Thread.sleep(60) }
        keep(name)
    }
    @Test fun chatPart() = sheet("chat-part", before = { chat(); at(12_000) }) { com.nortch.music.ui.PickPart(Cloud.now.song.getValue("s4")) }
    @Test fun chatSend() = sheet("chat-send", before = { chat() }) { com.nortch.music.ui.SendSong(Cloud.now.song.getValue("s4")) }

    /** What it's like for whoever something special was made for: her side, and what the two of them share. */
    private fun hers(big: Boolean = false) = (if (big) big(true) else demo()).let { d ->
        fun wish(i: Int, from: String, text: String) = com.nortch.music.cloud.Note("w$i", from, if (from == "a") "b" else "a", "", text, now - i * 50_000_000L, true, "wish")
        d.copy(gift = com.nortch.music.cloud.Gift("b", "Star", com.nortch.music.words.SWEET, letter = com.nortch.music.words.letter(2027), look = "pink", days = com.nortch.music.words.sweetDays(2027), opened = 1), notes = listOf(wish(0, "b", "Happy New Yearrr Star \uD83C\uDF89\uD83D\uDC95 You and only you"), wish(1, "a", "This year I wish for us a long road trip with all these songs"), wish(3, "b", "One day we will sing this on a beach \u2661")))
    }
    private fun pink() { theme = themeOf("pink"); Hot = theme.hot }
    @Test fun pinkHome() = shot("pink-home", state = hers(true)) { pink() }
    /** Every way her face can look, and everything it wears. */
    private fun faces(name: String, t: com.nortch.music.ui.Theme) {
        assumeTrue(out.isNotEmpty())
        shadowOf(android.os.Looper.getMainLooper()).idle()
        put(hers()); theme = t; Hot = t.hot; com.nortch.music.ui.Here.look()
        rule.mainClock.autoAdvance = false
        rule.setContent { Look { androidx.compose.foundation.layout.FlowRow(Modifier.fillMaxSize().background(t.top ?: Ink)) {
            (POSES + WEAR.drop(1).map { "+" + it.first } + "^").forEach { p ->
                val b = rememberBeing { "calm" }
                androidx.compose.runtime.LaunchedEffect(Unit) { if (p == "^") { b.hat = true; b.be("happy") } else if (p.startsWith("+")) { b.wears = p.drop(1); b.be(listOf("calm", "love", "shy", "wink", "cat", "happy").let { l -> l[(WEAR.indexOfFirst { it.first == p.drop(1) } - 1) % l.size] }) } else b.be(p) }
                androidx.compose.foundation.layout.Column(Modifier.padding(6.dp, 10.dp)) { Alive(b, wide = 108.dp); com.nortch.music.ui.Small(p) }
            }
        } } }
        rule.mainClock.advanceTimeBy(200)
        keep(name)
    }
    /** Every move, as it is at two beats; with what it looks like for that kind of song. */
    private fun moves(name: String, t: com.nortch.music.ui.Theme, how: String, two: Boolean = false) {
        assumeTrue(out.isNotEmpty())
        shadowOf(android.os.Looper.getMainLooper()).idle()
        put(hers()); theme = t; Hot = t.hot; com.nortch.music.ui.Here.look()
        rule.mainClock.autoAdvance = false
        rule.setContent { Look { androidx.compose.foundation.layout.FlowRow(Modifier.fillMaxSize().background(t.top ?: Ink)) {
            (if (two) listOf("hands", "one heart", "five", "cuddle", "fold", "heart") else com.nortch.music.ui.MOVES.filter { it !in listOf("hands", "one heart", "five", "cuddle") }).forEach { p -> for (k in 0..1) {
                val a = rememberBeing { "calm" }; val b = rememberBeing { "calm" }; val f = androidx.compose.runtime.remember { com.nortch.music.ui.Flames() }
                androidx.compose.runtime.remember { for (x in listOf(a, b)) { x.limbs.apart = if (two) com.nortch.music.ui.APART else 0f }; b.limbs.mirror = true; a.pose(p, k, how, k == 1); b.pose(p, k, how); if (two) { a.wears = "phones"; b.wears = "bow"; a.pose(p, k, how); b.pose(p, k, how) }; 0 }
                androidx.compose.foundation.layout.Column(Modifier.padding(2.dp, 4.dp)) {
                    Box(Modifier.size(if (two) 170.dp else 84.dp, 112.dp)) {
                        val u = { h: Float -> h / 285f }
                        if (how == "fire") androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) { drawContext.transform.translate(size.width / 2, size.height - 158f * u(size.height)); drawContext.transform.scale(u(size.height), u(size.height), androidx.compose.ui.geometry.Offset.Zero); with(f) { draw(1.3f + k, 0.8f, 1f, if (two) 200f else 112f, 156f, -62f, com.nortch.music.ui.FLAME) } }
                        for (x in if (two) listOf(a, b) else listOf(a)) androidx.compose.foundation.Canvas(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }) { drawContext.transform.translate(size.width / 2 + (if (!two) 0f else if (x === a) -96f else 96f) * u(size.height), size.height - 158f * u(size.height)); drawContext.transform.scale(u(size.height), u(size.height), androidx.compose.ui.geometry.Offset.Zero); with(x) { whole(Color.White, Color(0xFFFF5C95), Color(0xFF17131C)) } }
                    }
                    if (k == 0) com.nortch.music.ui.Small(p, size = 11.sp)
                }
            } }
        } } }
        rule.mainClock.advanceTimeBy(200)
        keep(name)
    }
    @Test @Config(qualifiers = "w360dp-h1100dp-xhdpi") fun moves() = moves("moves", NIGHT, "party")
    @Test @Config(qualifiers = "w360dp-h1100dp-xhdpi") fun movesLove() = moves("moves-love", themeOf("pink"), "love")
    @Test @Config(qualifiers = "w360dp-h1100dp-xhdpi") fun movesFire() = moves("moves-fire", NIGHT, "fire")
    @Test fun movesTwo() = moves("moves-two", themeOf("pink"), "love", true)
    @Test fun movesTwoFire() = moves("moves-two-fire", NIGHT, "fire", true)
    @Test fun faces() = faces("faces", NIGHT)
    @Test fun facesPink() = faces("faces-pink", themeOf("pink"))

    private fun taken(vararg t: String) = com.nortch.music.ui.Jar.set(t.mapIndexed { i, x -> com.nortch.music.words.Taken(java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date(System.currentTimeMillis() - (t.size - 1 - i) * 86_400_000L)), x) })
    @Test fun herHome() = shot("her-home", state = hers(true), wait = 6000) { pink(); taken() }
    @Test fun herHomeNight() = shot("her-home-night", state = hers(true), wait = 6000) { taken() }
    @Test fun herJar() = shot("her-jar", state = hers(true), wait = 6000) { pink(); taken("One smile, please. Yesss, that one \u2661", "I saved you the best seat in my hearttt."); Prefs.wears("cat") }
    @Test fun herTap() = shot("her-tap", state = hers(true), wait = 5000) { pink(); taken(); Prefs.wears("bunny"); after = { rule.onNodeWithContentDescription("Happy New Yearrr 2027 Star \uD83C\uDF89\uD83D\uDC95 You and only you", true).performClick(); repeat(12) { rule.mainClock.advanceTimeBy(120) } } }
    @Test @Config(qualifiers = "w320dp-h620dp-xhdpi", fontScale = 1.3f) fun herSmall() = shot("her-small", state = hers(true), wait = 6000) { pink(); taken() }
    @Test fun herPlayer() = shot("her-player", full = true, look = "") { put(hers()); pink() }
    @Test fun herLooks() = sheet("her-looks") { Looks() }
    @Test @Config(qualifiers = "w360dp-h1100dp-xhdpi") fun herOurs() = shot("her-ours", View.Ours) { put(hers().let { it.copy(gift = it.gift!!.copy(ours = listOf("s1" to "The one from the bus", "s4" to ""))) }); pink(); taken("One smile, please. Yesss, that one \u2661") }
    @Test fun herNotes() = sheet("her-notes") { com.nortch.music.ui.Notes(com.nortch.music.ui.Here.gift!!) }
    @Test fun herDress() = sheet("her-dress") { com.nortch.music.ui.Dress() }
    @Test fun herLetter() = over("her-letter") { com.nortch.music.ui.Letter() }
    @Test fun herHug() = over("her-hug") { com.nortch.music.ui.Love.hugged = com.nortch.music.ui.Here.people[1]; com.nortch.music.ui.HugComes() }
    @Test @Config(qualifiers = "w360dp-h1900dp-xhdpi") fun specialHers() = shot("special-hers", View.Special("@star"))
    /** What lies over a page, or in a sheet, on its own. */
    private fun over(name: String, back: @androidx.compose.runtime.Composable () -> androidx.compose.ui.graphics.Color = { Ink }, what: @androidx.compose.runtime.Composable () -> Unit) {
        assumeTrue(out.isNotEmpty())
        shadowOf(android.os.Looper.getMainLooper()).idle()
        put(hers().let { it.copy(gift = it.gift!!.copy(opened = 0)) }); pink(); com.nortch.music.ui.Here.look()
        taken("One smile, please. Yesss, that one \u2661", "I saved you the best seat in my hearttt.", "You make normal days feel like Sundayyy.")
        rule.mainClock.autoAdvance = false
        rule.setContent { Look { Box(Modifier.fillMaxSize().background(back()).padding(top = 26.dp)) { what() } } }
        repeat(12) { rule.mainClock.advanceTimeBy(160); Thread.sleep(20) }
        keep(name)
    }
    private fun sheet(name: String, what: @androidx.compose.runtime.Composable () -> Unit) = over(name, { theme.sheet }, what)

    private fun turns(name: String, state: CloudState, ms: Long, before: () -> Unit = {}) {
        assumeTrue(out.isNotEmpty())
        shadowOf(android.os.Looper.getMainLooper()).idle()
        put(state); theme = NIGHT; Hot = NIGHT.hot; before(); com.nortch.music.ui.Here.look()
        rule.mainClock.autoAdvance = false
        rule.setContent { Look { Box(Modifier.fillMaxSize().background(Ink)) { com.nortch.music.ui.Turns(2027) {} } } }
        rule.mainClock.advanceTimeBy(ms)
        keep(name)
    }
    @Test fun yearTurns() = turns("year-turns", demo(), 1050)
    @Test fun yearNew() = turns("year-new", demo(), 5000)
    @Test fun yearPink() = turns("year-pink", hers(), 5500) { pink() }
    @Test fun wrappedNew() = shot("wrapped-new", View.Wrapped(2027))

    @Test fun pinkHomeSong() = shot("pink-home-song") { put(hers()); pink() }
    @Test fun pinkLibrary() = shot("pink-library", View.Library) { put(hers()); pink() }
    @Test fun pinkPlayer() = shot("pink-player", full = true) { put(hers()); pink() }
    @Test fun pinkLyrics() = shot("pink-lyrics", full = true, wait = 1500) { put(hers()); pink(); words(); at(7000); Nav.side = "lyrics"; after = { rule.runOnUiThread { at(8100) }; repeat(26) { rule.mainClock.advanceTimeByFrame() } } }
    @Test fun pinkAlbum() = shot("pink-album", View.Album("Side Streets")) { put(hers()); pink() }
    @Test fun pinkFriends() = shot("pink-friends", View.Friends) { put(hers()); pink() }
    @Test fun wishes() = shot("wishes", View.Wishes) { put(hers()); pink() }
    @Test @Config(qualifiers = "w360dp-h1900dp-xhdpi") fun specialNew() = shot("special-new", View.Special("@star"))
    @Test fun specialList() = shot("special-list", View.Special(null))
    @Test fun skyHome() = shot("sky-home") { theme = themeOf("sky"); Hot = theme.hot }
    @Test @Config(qualifiers = "w360dp-h1900dp-xhdpi") fun pinkSettings() = shot("pink-settings", View.Settings) { put(hers()); pink() }

    /** Songs on the phone, and somebody who brings the cloud's. [me]: who's looking, Mimi (who brings them) or Duckkie. */
    private fun near(me: String = "a", rest: Boolean = true): CloudState {
        val d = demo()
        com.nortch.music.cloud.KEEPER = com.nortch.music.cloud.hex(java.security.MessageDigest.getInstance("SHA-256").digest("mimi".toByteArray()))
        val members = listOf(d.members[0].copy(user = "mimi"), d.members[1].copy(user = "dax"))
        val own = listOf("Tin Roof Rain" to "Nila", "Mango Street" to "Ravi Dev", "Old Radio" to "", "Ferry Song" to "Tara Wells", "Hill Station" to "Nila", "Sunday Kite" to "June Harbor").mapIndexed { i, (t, a) -> Song("here$i", t, a, if (i % 2 == 0) "From my phone" else "", ms = 200_000, bytes = 7_300_000L + i * 900_000, cover = if (i == 2) null else "covers/art${(i * 3 + 1) % 8}.png", color = colors[(i * 3 + 1) % 8], at = now - i * 9_000_000L, here = "content://media/external/audio/media/$i") }
        val m = com.nortch.music.cloud.mingle(d.songs, com.nortch.music.cloud.Near(if (rest) own else emptyList(), emptyMap()))
        fun ask(i: Int, text: String) = com.nortch.music.cloud.Note("q$i", "b", "a", "", text, now - i * 30_000_000L, false, "ask")
        Phone.may.value = true
        return d.copy(me = members.first { it.id == me }, members = members, shared = d.songs, songs = m.all, song = m.song, notes = listOf(ask(0, "Firefly Road by Nila"), ask(1, "Lina Rao - Copper Rain"), ask(2, "sunday kite - june harbor"), ask(4, "that slow one from the trip, with the flute")))
    }
    @org.junit.After fun nobody() { com.nortch.music.cloud.KEEPER = "nobody"; com.nortch.music.cloud.Upload.items.value = emptyList(); Phone.may.value = false }
    @Test @Config(qualifiers = "w360dp-h1900dp-xhdpi") fun studio() = shot("studio", View.Add, state = near().let { c -> val two = c.shared[4].copy(id = "s4b", title = "Red Bicycle (Official Audio)", at = now - 90_000_000L); c.copy(shared = c.shared + two, song = c.song + (two.id to two)) }) {
        val s = com.nortch.music.cloud.Step.entries.associateBy { it.name }
        fun up(i: Int, name: String, step: String, part: Float = 0f, why: String = "", uri: String = "content://x/$i") = com.nortch.music.cloud.Up("u$i", android.net.Uri.parse(uri), name, "Somebody", s.getValue(step), part, why)
        com.nortch.music.cloud.Upload.items.value = listOf(up(1, "Rooftop.mp3", "Done", 1f), up(2, "Harbor Lights.flac", "Shrink", 0.4f), up(3, "Broken.mp3", "Bad", why = "This file can't be read."), up(4, "Ferry Song.mp3", "Send", 0.63f, uri = "content://media/external/audio/media/3"), up(5, "Paper Boats", "Have").copy(twin = "Paper Boats"), up(6, "Glass River Full Song", "Have").copy(twin = "Glass River"))
    }
    /** What a friend finds in the settings: no pink, no page for making something special. */
    @Test @Config(qualifiers = "w360dp-h1900dp-xhdpi") fun settingsFriend() = shot("settings-friend", View.Settings, state = near("b"))
    @Test @Config(qualifiers = "w360dp-h1900dp-xhdpi") fun settingsHis() = shot("settings-his", View.Settings, state = near("a"))
    /* A playlist from Spotify, a new one in one go, and songs without a cover. */
    private fun got(n: Int, gone: Int, kind: String = "playlist") = com.nortch.music.words.Got(listOf(com.nortch.music.words.Brought("Long drives", demo().songs.take(n).map { com.nortch.music.words.Want(it.title, it.artist, it.ms) } + List(gone) { com.nortch.music.words.Want(listOf("Far Lights", "Second Sunday", "Tin Roof")[it % 3] + " ${it + 1}", "Somebody New") }, "$kind:x", if (n + gone >= 15) 180 else n + gone)))
    private val link = "https://open.spotify.com/playlist/0123456789abcdefghijAB"
    @Test @Config(qualifiers = "w360dp-h900dp-xhdpi") fun widgets() = shot("widgets", View.Widgets, before = { Prefs.put("widget color", null) })
    @Test @Config(qualifiers = "w360dp-h900dp-xhdpi") fun widgetsPink() = shot("widgets-pink", View.Widgets, state = hers()) { pink(); Prefs.put("widget color", null) }
    @Test fun door() = over("door", { Ink }) { com.nortch.music.ui.Door(Phase.Out) }
    @Test fun linkAsk() = sheet("link-ask") { com.nortch.music.ui.FromLink() }
    @Test fun linkGot() = sheet("link-got") { com.nortch.music.ui.FromLink(link, got(8, 4)) }
    @Test fun linkMany() = sheet("link-many") { com.nortch.music.ui.FromLink(link, got(12, 3)) }
    @Test fun linkOne() = sheet("link-one") { com.nortch.music.ui.FromLink(link, got(0, 1, "track")) }
    @Test fun linkPrivate() = sheet("link-private") { com.nortch.music.ui.FromLink(link, com.nortch.music.words.Got(emptyList(), "private")) }
    @Test fun listMake() = sheet("list-make") { com.nortch.music.ui.MakeList() }
    @Test fun listAdd() = sheet("list-add") { com.nortch.music.ui.AddSongs("p2") }
    private fun bare() = demo().let { d ->
        val s = d.songs.mapIndexed { i, x -> if (i % 2 == 0) x.copy(cover = null, color = Lettered.shade(x.title), artist = if (i == 4) "" else x.artist) else x }
        d.copy(songs = s, song = s.associateBy { it.id }, lists = d.lists + Playlist("p3", "a", "Long drives", false, listOf("s0", "s2"), now, listOf("Far Lights|Somebody New", "Second Sunday|The Paper Cups"), from = "playlist:x") + Playlist("p4", "a", "Empty one", false, emptyList(), now))
    }
    /** The figure that dances: a moment of it, [n] pictures after the words began. */
    private fun dance(name: String, how: String, state: CloudState? = null, pink: Boolean = false, full: Boolean = true, look: String = "dance", said: Boolean = true, playing: Boolean = true) =
        shot(name, full = full, look = look, playing = playing, wait = 1500) { put(state ?: demo().copy(gift = null)); if (pink) pink(); Prefs.vibe("s4", how); if (said) words() else com.nortch.music.words.Lyrics.state.value = com.nortch.music.words.Words("s4", "none"); at(7000); after = { for (t in listOf(7400L, 7900L, 8500L, 8900L)) { rule.runOnUiThread { at(t) }; repeat(14) { rule.mainClock.advanceTimeByFrame(); Thread.sleep(4) } }; Prefs.vibe("s4", "") } }
    @Test fun danceHome() = dance("dance-home", "party", full = false, look = "")
    @Test fun danceHomeFire() = dance("dance-home-fire", "fire", full = false, look = "")
    @Test fun danceHomeWait() = dance("dance-home-wait", "calm", full = false, look = "", playing = false)
    @Test fun danceHomeTitle() = dance("dance-home-title", "calm", full = false, look = "", said = false)
    @Test fun danceHers() = dance("dance-hers", "love", hers(), true, false, "")
    @Test fun danceHersFire() = dance("dance-hers-fire", "fire", hers(), true, false, "")
    @Test fun danceStage() = dance("dance-stage", "party")
    @Test fun danceStageFire() = dance("dance-stage-fire", "fire")
    @Test fun danceStageSad() = dance("dance-stage-sad", "sad")
    @Test fun danceStageLove() = dance("dance-stage-love", "love", hers(), true)
    @Test fun danceStageTwoFire() = dance("dance-stage-two-fire", "fire", hers(), true)
    @Test fun danceCorner() = dance("dance-corner", "love", look = "full")
    @Test fun danceLooks() = sheet("dance-looks") { Looks() }
    private fun sent(n: Int, step: String, part: Float = 0f, why: String = "", twin: String = "") = com.nortch.music.cloud.Up("u$n", android.net.Uri.parse("content://x/$n"), listOf("Rooftop.mp3", "Harbor Lights.mp3", "Ferry Song.mp3", "Red Bicycle.mp3", "Broken.mp3")[n], step = com.nortch.music.cloud.Step.valueOf(step), part = part, why = why, twin = twin)
    @Test fun shareGoing() = sheet("share-going") { com.nortch.music.ui.Arriving((0..3).map { android.net.Uri.parse("content://x/$it") }.toSet(), listOf(sent(0, "Done", 1f), sent(1, "Send", 0.6f), sent(2, "Wait"), sent(3, "Bad", why = "Already in your cloud", twin = "s4"))) }
    @Test fun shareDone() = sheet("share-done") { com.nortch.music.ui.Arriving((0..2).map { android.net.Uri.parse("content://x/$it") }.toSet(), listOf(sent(0, "Done", 1f), sent(1, "Done", 1f), sent(2, "Done", 1f))) }
    @Test fun shareAsk() = sheet("share-ask") { com.nortch.music.ui.AskInstead(listOf("Rooftop.mp3")) }
    @Test fun bareHome() = shot("bare-home", state = bare())
    @Test fun bareSongs() = shot("bare-songs", View.Library, state = bare(), before = { Nav.libraryTab = "songs" })
    @Test fun bareLists() = shot("bare-lists", View.Library, state = bare(), before = { Nav.libraryTab = "lists" })
    @Test fun barePlayer() = shot("bare-player", full = true, state = bare()) { one("s2") }
    @Test fun bareHeart() = shot("bare-heart", full = true, state = bare(), look = "heart") { one("s2") }
    @Test fun bareFrame() = shot("bare-frame", full = true, state = bare(), look = "frame") { one("s2") }
    @Test fun bareRecord() = shot("bare-record", full = true, state = bare(), look = "record") { one("s2") }
    private fun one(id: String) { Deck.state.value = DeckState(id, true, false, listOf(id, "s1"), 0, "All songs"); val s = bare().song.getValue(id); Lyrics::class.java.getDeclaredField("song").apply { isAccessible = true }.set(Lyrics, s); Lyrics.show(s); Lyrics.state.value = Words(id, "none") }
    @Test fun bareLyrics() = shot("bare-lyrics", full = true, state = bare()) { one("s2"); Nav.side = "lyrics" }
    @Test fun noLyrics() = shot("no-lyrics", full = true, state = bare()) { one("s1"); Nav.side = "lyrics" }
    @Test fun bareList() = shot("bare-list", View.Tape("p3"), state = bare())
    @Test fun bareEmpty() = shot("bare-empty", View.Tape("p4"), state = bare())
    @Test fun looksFriend() = sheet("looks-friend") { remember { put(near("b")); com.nortch.music.ui.Here.look() }; Looks() }
    @Test fun studioFlat() = shot("studio-flat", View.Add, state = near(), glass = false)
    @Test fun studioEmpty() = shot("studio-empty", View.Add, state = near(rest = false).let { it.copy(songs = emptyList(), song = emptyMap(), shared = emptyList(), notes = emptyList()) }) { Phone.may.value = false }
    @Test fun askPage() = shot("ask", View.Add, state = near("b"))
    @Test fun phonePage() = shot("phone", View.Phone, state = near("b"))
    @Test fun phoneAsk() = shot("phone-ask", View.Phone, state = near("b", false)) { Phone.may.value = false }
    @Test @Config(qualifiers = "w360dp-h2000dp-xhdpi") fun homePhone() = shot("home-phone", state = near("b"))
    @Test fun libraryPhone() = shot("library-phone", View.Library, state = near("b"))
    @Test fun librarySongsPhone() = shot("library-songs-phone", View.Library, state = near("b")) { Nav.libraryTab = "songs" }
    @Test fun searchNone() = shot("search-none", View.Search, type = "firefly", state = near("b"))
    @Test fun emptyFriend() = shot("empty-friend", state = near("b", false).copy(songs = emptyList(), song = emptyMap(), shared = emptyList(), notes = emptyList(), lists = emptyList(), plays = emptyList()))

    @Test fun home() = shot("home")
    @Test fun homeFlat() = shot("home-flat", glass = false)
    @Test fun homeSlim() = shot("home-slim", swipes = 1)
    @Test @Config(sdk = [30]) fun homeOld() = shot("home-old", swipes = 1)
    @Test @Config(qualifiers = "w360dp-h2000dp-xhdpi") fun homeLong() = shot("home-long")
    @Test fun search() = shot("search", View.Search)
    @Test fun library() = shot("library", View.Library)
    @Test fun librarySongs() = shot("library-songs", View.Library) { Nav.libraryTab = "songs" }
    @Test fun playlist() = shot("playlist", View.Tape("p1"))
    @Test fun artist() = shot("artist", View.Artist("The Quiet Lanes"))
    @Test fun liked() = shot("liked", View.Liked)
    @Test fun friends() = shot("friends", View.Friends)
    @Test fun settings() = shot("settings", View.Settings)
    @Test fun settingsDown() = shot("settings-down", View.Settings, swipes = 1)
    @Test fun stats() = shot("stats", View.Stats)
    @Test fun order() = shot("order", View.Order("p1"))
    @Test fun mix() = shot("mix", View.Made("daily"))
    @Test fun chosen() = shot("chosen", View.Tape("p1")) { Chosen.start(listOf("s1", "s4")) }
    @Test fun player() = shot("player", full = true) { words() }
    @Test fun playerFrame() = shot("player-frame", full = true, look = "frame") { words() }
    @Test fun playerRecord() = shot("player-record", full = true, look = "record") { words() }
    @Test fun playerFlat() = shot("player-flat", full = true, glass = false, look = "frame") { words() }
    @Test @Config(sdk = [30]) fun playerOld() = shot("player-old", full = true) { words() }
    @Test fun lift1() = shot("lift-1", lift = 0.12f) { words() }
    @Test fun lift2() = shot("lift-2", lift = 0.4f) { words() }
    @Test fun lift3() = shot("lift-3", lift = 0.75f) { words() }
    @Test fun liftRecord() = shot("lift-record", look = "record", lift = 0.6f) { words() }
    @Test fun playerDown() = shot("player-down", full = true, swipes = 1) { words() }
    @Test fun playlistDown() = shot("playlist-down", View.Tape("p1"), swipes = 1)
    @Test fun searching() = shot("searching", View.Search, type = "lanes")
    @Test @Config(qualifiers = "w360dp-h1400dp-xhdpi") fun playerLong() = shot("player-long", full = true) { words() }
    @Test @Config(qualifiers = "w320dp-h620dp-xhdpi", fontScale = 1.3f) fun homeSmall() = shot("home-small")
    @Test @Config(qualifiers = "w320dp-h620dp-xhdpi", fontScale = 1.3f) fun homeSmallSlim() = shot("home-small-slim", swipes = 1)
    @Test @Config(qualifiers = "w320dp-h620dp-xhdpi", fontScale = 1.3f) fun playerSmall() = shot("player-small", full = true) { words() }

    @Test fun lyrics() = shot("lyrics", full = true, wait = 1500) { words(); Nav.side = "lyrics" }
    @Test fun lyricsAlone() = shot("lyrics-alone", full = true, wait = 9000) { words(); Nav.side = "lyrics" }
    /** In the middle of the song: where the player says it is, without a sound. */
    private fun at(ms: Long) {
        val was = Deck.state.value
        if (Deck.player.mediaItemCount == 0) Deck.player.setMediaItems(was.ids.map { androidx.media3.common.MediaItem.Builder().setMediaId(it).setUri("file:///none.mp3").build() }, was.index, ms) else Deck.player.seekTo(ms)
        shadowOf(android.os.Looper.getMainLooper()).idle()
        // (It isn't really playing; the app is told it is.)
        Deck.state.value = was
    }
    @Test fun lyricsMiddle() = shot("lyrics-middle", full = true, wait = 1500) { words(); at(9500); Nav.side = "lyrics" }
    @Test fun lyricsWords() = shot("lyrics-words", full = true, wait = 1500) { words(true); at(9900); Nav.side = "lyrics" }
    /** Too early or too late: put right by hand. */
    @Test fun lyricsTime() = sheet("lyrics-time") { remember { words(); Deck.state.value = DeckState("s4", true, false, listOf("s4"), 0, "Road trip"); at(9500) }; LyricsMenu(demo().song.getValue("s4")) }
    @Test fun lyricsDots() = shot("lyrics-dots", full = true, wait = 1500) { words(); at(22300); Nav.side = "lyrics" }
    /** The lines right after the song moved on: each one a little later than the one above. */
    @Test fun lyricsMoving() = shot("lyrics-moving", full = true, wait = 1500) {
        words(); at(7000); Nav.side = "lyrics"; after = { rule.runOnUiThread { at(8100) }; repeat(16) { rule.mainClock.advanceTimeByFrame() } }
    }
    private var after: () -> Unit = {}
    @Test fun queue() = shot("queue", full = true) { words(); Nav.side = "queue" }
    @Test fun empty() = shot("empty", playing = false, state = CloudState(Phase.In, Member("a", "Mimi", 300, null), loaded = true))
    @Test fun looks() {
        assumeTrue(out.isNotEmpty())
        Prefs.look("full")
        shadowOf(android.os.Looper.getMainLooper()).idle()
        put(demo()); Deck.state.value = DeckState("s4", true, false, listOf("s4"), 0, "Road trip")
        rule.mainClock.autoAdvance = false
        rule.setContent { Look { Box(Modifier.fillMaxSize().background(Sheet)) { Looks() } } }
        repeat(12) { rule.mainClock.advanceTimeBy(250); Thread.sleep(60) }
        keep("looks")
    }

    /** Not pictures: the new places to tap and swipe do what they say. */
    private fun open(full: Boolean) {
        assumeTrue(out.isNotEmpty())
        shadowOf(android.os.Looper.getMainLooper()).idle()
        put(demo()); words()
        Deck.state.value = DeckState("s4", false, false, listOf("s4", "s1", "s6", "s0"), 0, "Road trip")
        Nav.stack.clear(); Nav.stack.add(View.Home); Nav.side = "song"; Nav.sheet = null; Nav.libraryTab = "all"; Nav.now = full
        // (What another test typed is still in the search box.)
        com.nortch.music.ui.lastSearch = ""
        Lift.hold(if (full) 1f else 0f); Slim.on = false
        rule.setContent { Look { Inside() } }
        rule.waitForIdle()
    }
    /** (Pages that wait behind the open one have such words and buttons, too.) */
    private val here = androidx.compose.ui.test.SemanticsMatcher("is on the page") { it.layoutInfo.isPlaced }
    private fun seen(label: String) = rule.onNode(androidx.compose.ui.test.hasContentDescription(label) and here)
    private fun tap(text: String) {
        // (What's worked out beside the screen, like the kinds of music, may be a moment later.)
        rule.waitUntil(8000) { rule.onAllNodes(androidx.compose.ui.test.hasText(text) and here).fetchSemanticsNodes(false).isNotEmpty() }
        rule.onAllNodes(androidx.compose.ui.test.hasText(text) and here).onFirst().performClick(); rule.waitForIdle()
    }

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
    /** The small player, on the page. */
    private fun small() = rule.onNode(androidx.compose.ui.test.SemanticsMatcher("opens the player") { it.config.getOrElseNullable(androidx.compose.ui.semantics.SemanticsActions.OnClick) { null }?.label == "Open the player" }).fetchSemanticsNode().boundsInRoot
    /** The arrow takes the page down in one piece: cover, title and buttons all go the same way, the small player stays, and the song goes on. */
    @Test fun theArrowTakesThePageDown() {
        open(true); at(5000)
        rule.runOnUiThread { Nav.now = false; Lift.hold(0f) }; rule.waitForIdle()
        val small = small()
        rule.runOnUiThread { Nav.now = true }; rule.waitForIdle()
        assertEquals(1f, Lift.at)
        val parts = listOf("Close", "Shuffle", "Where the song is")
        fun tops() = parts.map { rule.onNodeWithContentDescription(it, useUnmergedTree = true).fetchSemanticsNode().positionInRoot.y }
        val before = tops()
        val song = Deck.player.currentMediaItem?.mediaId
        rule.mainClock.autoAdvance = false
        rule.onNodeWithContentDescription("Close").performClick()
        var last = 0f
        var seen = 0
        repeat(40) {
            rule.mainClock.advanceTimeByFrame()
            if (!Lift.moves) return@repeat
            val gone = tops().zip(before) { a, b -> a - b }
            assertTrue("$gone", gone.max() - gone.min() < 1.5f && gone[0] >= last - 0.5f)
            last = gone[0]; seen++
            assertEquals(small, small())
        }
        assertTrue("$seen $last", seen in 12..32 && last > rule.onRoot().fetchSemanticsNode().size.height * 0.9f)
        rule.mainClock.autoAdvance = true; rule.waitForIdle()
        assertFalse(Nav.now); assertEquals(0f, Lift.at)
        assertEquals(song, Deck.player.currentMediaItem?.mediaId); assertEquals(song, Deck.state.value.song)
        assertEquals(small, small())
    }
    @Test fun theSmallPlayerIsPulledUp() {
        open(false)
        val small = small()
        assertTrue("$small", small.height > 60 && small.top > 900)
        // A little, slowly: it falls back.
        rule.onRoot().performTouchInput { swipe(small.center, small.center.copy(y = small.center.y - 90f), 900) }; rule.waitForIdle()
        assertFalse(Nav.now); assertEquals(0f, Lift.at)
        rule.onRoot().performTouchInput { swipe(small.center, small.center.copy(y = 300f), 500) }; rule.waitForIdle()
        assertTrue(Nav.now); assertEquals(1f, Lift.at)
        // And a short pull on the big one: it stays.
        rule.onRoot().performTouchInput { swipe(Offset(centerX, 60f), Offset(centerX, 200f), 1200) }; rule.waitForIdle()
        assertTrue(Nav.now); assertEquals(1f, Lift.at)
        rule.onRoot().performTouchInput { swipe(Offset(centerX, 60f), Offset(centerX, 900f), 400) }; rule.waitForIdle()
        assertFalse(Nav.now); assertEquals(0f, Lift.at)
    }
    @Test fun coversFollowTheFinger() {
        open(true); at(5000)
        fun side(from: Float, to: Float) { rule.onRoot().performTouchInput { swipe(Offset(width * from, height * 0.3f), Offset(width * to, height * 0.3f), 250) }; rule.waitForIdle(); shadowOf(android.os.Looper.getMainLooper()).idle(); rule.waitForIdle() }
        side(0.8f, 0.2f); assertEquals("s1", Deck.player.currentMediaItem?.mediaId)
        side(0.8f, 0.2f); assertEquals("s6", Deck.player.currentMediaItem?.mediaId)
        side(0.2f, 0.8f); assertEquals("s1", Deck.player.currentMediaItem?.mediaId)
        side(0.2f, 0.8f); assertEquals("s4", Deck.player.currentMediaItem?.mediaId)
        // Nothing before the first one.
        side(0.2f, 0.8f); assertEquals("s4", Deck.player.currentMediaItem?.mediaId)
        assertTrue(Nav.now)
        // The small player: the same.
        rule.runOnUiThread { Nav.now = false }; rule.waitForIdle()
        val y = small().center.y
        rule.onRoot().performTouchInput { swipe(Offset(width * 0.6f, y), Offset(width * 0.2f, y), 200) }; rule.waitForIdle()
        assertEquals("s1", Deck.player.currentMediaItem?.mediaId)
    }
    @Test fun thePlayerLeavesWithTheMusic() {
        open(true)
        rule.runOnUiThread { Deck.state.value = DeckState() }; rule.waitForIdle()
        assertFalse(Nav.now); assertEquals(0f, Lift.at)
        // The next song starts in the small one.
        rule.runOnUiThread { Deck.state.value = DeckState("s1", true, false, listOf("s1"), 0, "Home") }; rule.waitForIdle()
        assertFalse(Nav.now); assertEquals(0f, Lift.at)
    }
    @Test fun theQueueIsDragged() {
        open(true); at(0)
        rule.runOnUiThread { Nav.side = "queue" }; rule.waitForIdle()
        val from = rule.onNodeWithContentDescription("Move Late Bus Home", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.center
        rule.onRoot().performTouchInput { down(from); for (i in 1..13) { moveTo(from.copy(y = from.y + i * 20f)); advanceEventTime(30) }; up() }; rule.waitForIdle()
        shadowOf(android.os.Looper.getMainLooper()).idle(); rule.waitForIdle()
        assertEquals(listOf("s4", "s6", "s0", "s1"), List(Deck.player.mediaItemCount) { Deck.player.getMediaItemAt(it).mediaId })
        rule.onAllNodesWithContentDescription("Remove").onFirst().performClick(); rule.waitForIdle()
        assertEquals(listOf("s4", "s0", "s1"), List(Deck.player.mediaItemCount) { Deck.player.getMediaItemAt(it).mediaId })
    }
    @Test fun theBarMakesRoom() {
        open(false)
        rule.onRoot().performTouchInput { swipeUp(startY = bottom * 0.6f, endY = bottom * 0.2f, durationMillis = 400) }; rule.waitForIdle()
        assertTrue(Slim.on)
        rule.onRoot().performTouchInput { swipeDown(startY = bottom * 0.3f, endY = bottom * 0.5f, durationMillis = 400) }; rule.waitForIdle()
        assertFalse(Slim.on)
        rule.onRoot().performTouchInput { swipeUp(startY = bottom * 0.6f, endY = bottom * 0.2f, durationMillis = 400) }; rule.waitForIdle()
        // The drop opens the bar again; it doesn't go anywhere.
        rule.onNodeWithContentDescription("Home").performClick(); rule.waitForIdle()
        assertFalse(Slim.on)
        rule.onNodeWithContentDescription("Library").performClick(); rule.waitForIdle()
        assertEquals(View.Library, Nav.stack.last())
    }
    @Test fun lyricsCardOpensTheLyrics() {
        open(true)
        rule.onNodeWithText("Lyrics").performScrollTo().performClick(); rule.waitForIdle()
        assertEquals("lyrics", Nav.side)
    }
    @Test fun tilesAndTabsLead() {
        open(false)
        tap("Liked songs"); assertEquals(View.Liked, Nav.stack.last())
        seen("Search").performClick(); rule.waitForIdle(); assertEquals(View.Search, Nav.stack.last())
        tap("Pop"); assertEquals(View.Genre("Pop"), Nav.stack.last())
        tap("Library"); assertEquals(View.Library, Nav.stack.last())
        tap("Artists"); assertEquals("artists", Nav.libraryTab)
        tap("Kavi"); assertEquals(View.Artist("Kavi"), Nav.stack.last())
        tap("Home"); assertEquals(View.Home, Nav.stack.last())
    }

    /** [each]: with a time for every word. */
    private fun words(each: Boolean = false) {
        // (The finder is told it already looked, so it asks nobody on the internet.)
        val s4 = demo().song.getValue("s4")
        Lyrics::class.java.getDeclaredField("song").apply { isAccessible = true }.set(Lyrics, s4)
        Lyrics.show(s4)
        Lyrics.state.value = Words("s4", "found", listOf("We painted it the colour of June", "and rode it past the river", "the bell was broken anyway", "you sang instead", "all the way down the hill", "", "Nobody asked us where we'd been", "the lamps came on like fireflies", "and you were humming, out of tune").mapIndexed { i, t -> LLine(i * 4000L, t, if (each) t.split(' ').mapIndexed { k, _ -> i * 4000L + k * 520L } else emptyList()) }, source = "test")
    }
}
