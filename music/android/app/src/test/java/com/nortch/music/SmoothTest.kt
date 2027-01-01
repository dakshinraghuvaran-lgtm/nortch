@file:OptIn(androidx.compose.runtime.InternalComposeTracingApi::class)

package com.nortch.music

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composer
import androidx.compose.runtime.CompositionTracer
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import com.nortch.music.cloud.*
import com.nortch.music.play.Deck
import com.nortch.music.play.DeckState
import com.nortch.music.ui.*
import com.nortch.music.ui.View
import com.nortch.music.words.Play
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * How much the app has to do while it's used, with a big library: how many pieces are built again and
 * how long each picture takes to get ready. (Here on a computer; a phone is slower, but it shows what's heavy.)
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [30], qualifiers = "w360dp-h780dp-xhdpi")
class SmoothTest {
    @get:Rule val rule = createComposeRule()
    private val now = System.currentTimeMillis()
    @org.junit.After fun tidy() { Composer.setTracer(none); runCatching { com.google.firebase.FirebaseApp.getInstance().delete() } }

    private val none = object : CompositionTracer { override fun isTraceInProgress() = false; override fun traceEventStart(key: Int, dirty1: Int, dirty2: Int, info: String) {}; override fun traceEventEnd() {} }
    /** What was built, by name. */
    private val built = HashMap<String, Int>()
    private val count = object : CompositionTracer {
        override fun isTraceInProgress() = true
        override fun traceEventStart(key: Int, dirty1: Int, dirty2: Int, info: String) { val n = info.substringBefore(" ("); built[n] = (built[n] ?: 0) + 1 }
        override fun traceEventEnd() {}
    }

    private fun library(): CloudState {
        val dir = File(RuntimeEnvironment.getApplication().filesDir, "covers").apply { mkdirs() }
        val covers = (0 until 60).map { k ->
            val b = Bitmap.createBitmap(600, 600, Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.HSVToColor(floatArrayOf(k * 6f, 0.6f, 0.7f))) }
            "covers/c$k.jpg".also { n -> File(dir, n.replace('/', '_')).outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 80, it) } }
        }
        val songs = (0 until 1500).map { i -> Song("s$i", "Song number $i", "Singer ${i * 7 % 120}", if (i % 3 == 0) "" else "Album ${i % 200}", i, 2000 + i % 26, "Pop", 200_000, "f$i", 5_000_000, covers[i % 60], 0xFF884466.toInt() + i * 40, by = if (i % 2 == 0) "a" else "b", at = now - i * 600_000L) }
        val me = Member("a", "Mimi", 300, null)
        val lists = (0 until 12).map { Playlist("p$it", "a", "List $it", it % 2 == 0, songs.drop(it * 30).take(30).map { s -> s.id }, now - it) }
        val plays = (0 until 900).map { i -> Play("s${i * 13 % 400}", now - i * 3_000_000L, 180_000, "Phone") }
        return CloudState(Phase.In, me, "mimi@example.com", listOf(me) + (0 until 9).map { friend(it, 0) }, songs, songs.associateBy { it.id }, lists, songs.take(80).associate { it.id to now }, plays, loaded = true)
    }
    private fun friend(i: Int, beat: Int) = Member("f$i", "Friend $i", i * 40, Now("s${i + 20}", 30_000L + beat * 30_000, true, "Phone", now + beat))
    @Suppress("UNCHECKED_CAST") private fun put(s: CloudState) { val f = Cloud::class.java.getDeclaredField("_state"); f.isAccessible = true; (f.get(Cloud) as MutableStateFlow<CloudState>).value = s }

    private val out = StringBuilder()
    private fun view() = (rule.onRoot().fetchSemanticsNode().root as androidx.compose.ui.platform.ViewRootForTest).view
    /** One picture: what has to be built, measured and written down for the screen (ms). What's done between two pictures (rows got ready ahead) is counted by itself: a phone does as much of it as fits. */
    private fun frame(): Double {
        val t = System.nanoTime()
        rule.mainClock.advanceTimeByFrame()
        val u = System.nanoTime()
        shadowOf(android.os.Looper.getMainLooper()).idle()
        between += (System.nanoTime() - u) / 1e6
        return (u - t) / 1e6
    }
    private var between = 0.0
    private fun step(name: String, frames: Int = 30, act: () -> Unit = {}) {
        built.clear()
        between = 0.0
        val t = System.nanoTime()
        rule.runOnUiThread { act() }
        val first = (System.nanoTime() - t) / 1e6
        val l = List(frames) { frame() }.let { listOf(it[0] + first) + it.drop(1) }
        val s = l.sorted()
        val all = built.values.sum()
        out.append("%-26s built %6d  worst %6.1f  second %6.1f  middle %5.2f  sum %7.1f  between %6.1f   %s\n".format(name, all, s.last(), s[s.size - 2], s[s.size / 2], l.sum(), between, built.entries.sortedByDescending { it.value }.take(7).joinToString { "${it.key.substringAfterLast("ui.").substringAfterLast('.')} ${it.value}" }))
    }
    /** How long the phone's drawing part takes for the picture as it is (on this computer's processor). */
    private fun paint(name: String) {
        val v = view()
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        val m = Class.forName("org.robolectric.shadows.HardwareRenderingScreenshot").getDeclaredMethod("takeScreenshot", android.view.View::class.java, Bitmap::class.java).apply { isAccessible = true }
        val l = List(7) { val t = System.nanoTime(); rule.runOnUiThread { m.invoke(null, v, b) }; (System.nanoTime() - t) / 1e6 }.sorted()
        out.append("%-26s painted in %6.1f ms\n".format(name, l[3]))
    }

    private fun run(glass: Boolean) {
        assumeTrue(System.getProperty("shots").orEmpty().isNotEmpty())
        Prefs.glass(glass); Prefs.look("full"); Slim.on = false
        shadowOf(android.os.Looper.getMainLooper()).idle()
        val lib = library()
        put(lib)
        Deck.state.value = DeckState("s4", true, false, lib.songs.take(40).map { it.id }, 4, "Road trip")
        Nav.stack.clear(); Nav.stack.add(View.Home); Nav.side = "song"; Nav.sheet = null; Nav.now = false; Lift.hold(0f)
        rule.mainClock.autoAdvance = false
        Here.look()
        Composer.setTracer(count)
        val t = System.nanoTime()
        rule.setContent { Look { Box(Modifier.fillMaxSize().background(Ink)) { Inside() } } }
        out.append("first picture %.0f ms, built %d\n".format((System.nanoTime() - t) / 1e6, built.values.sum()))
        repeat(80) { frame(); if (it % 8 == 0) Thread.sleep(20) }
        // The other places and the big player are built ahead, while nothing else goes on.
        step("getting the rest ready", 620)
        val ready = out.length
        // (Twice: the first round is mostly the computer warming up.)
        for (round in 1..3) {
            if (round < 3) out.setLength(ready)
            step("nothing, song playing 3 s", 180)
            step("a friend's song goes on", 20) { put(Cloud.now.copy(members = Cloud.now.members.map { if (it.id == "f1") friend(1, round) else it })) }
            step("my own beat", 20) { put(Cloud.now.copy(mine = Now("s4", 30_000L * round, true, "Phone", now + round))) }
            step("a like", 20) { put(Cloud.now.copy(liked = if ("s4" in Cloud.now.liked) Cloud.now.liked - "s4" else Cloud.now.liked + ("s4" to now))) }
            scroll("scroll the first page")
            paint("first page")
            step("to Library", 24) { Nav.go(View.Library) }
            step("to Home", 24) { Nav.go(View.Home) }
            step("to Search", 24) { Nav.go(View.Search) }
            step("to Library again", 24) { Nav.go(View.Library) }
            step("songs", 24) { Nav.libraryTab = "songs" }
            scroll("scroll the songs")
            step("everything", 24) { Nav.libraryTab = "all" }
            step("next song", 40) { Deck.state.value = Deck.state.value.copy(song = "s${5 + round}", index = 5 + round) }
            step("player up", 50) { Nav.now = true }
            step("player, 2 s", 120)
            step("player down", 50) { Nav.now = false }
            step("resting", 80)
            step("player up again", 50) { Nav.now = true }
            step("player down again", 50) { Nav.now = false }
            step("to Home", 24) { Nav.go(View.Home) }
            step("an album", 24) { Nav.go(View.Album("Album 5")) }
            step("its artist", 24) { Nav.go(View.Artist("Singer 5")) }
            step("back", 24) { Nav.back() }
            step("back home", 24) { Nav.back() }
        }
        println("==== glass $glass\n$out")
        System.getProperty("shots").let { File(it).mkdirs(); File(it, "smooth-${if (glass) "glass" else "flat"}.txt").writeText(out.toString()) }
    }
    /** A finger going up over the page, then letting go. */
    private fun scroll(name: String) {
        val root = rule.onRoot()
        built.clear()
        between = 0.0
        val l = ArrayList<Double>()
        root.performTouchInput { down(Offset(centerX, height * 0.7f)) }
        val slow = ArrayList<Triple<Double, Int, Map<String, Int>>>()
        fun one(i: Int, before: Double = 0.0) { val had = HashMap(built); val ms = before + frame(); l += ms; slow += Triple(ms, i, built.mapValues { (k, v) -> v - (had[k] ?: 0) }.filterValues { it > 0 }) }
        // (The finger's move also runs what was waiting between two pictures. That's counted by itself as well.)
        val touch = ArrayList<Double>()
        repeat(14) { i ->
            val t = System.nanoTime()
            root.performTouchInput { moveTo(Offset(centerX, height * (0.7f - 0.035f * (i + 1))), 0) }
            touch += (System.nanoTime() - t) / 1e6
            one(i)
        }
        root.performTouchInput { up() }
        repeat(70) { one(14 + it) }
        if (System.getenv("SLOWEST") != null) slow.sortedByDescending { it.first }.take(4).forEach { (ms, n, what) -> out.append("   frame %2d %5.1f ms  built %4d  %s\n".format(n, ms, what.values.sum(), what.entries.sortedByDescending { it.value }.take(16).joinToString { "${it.key.substringAfterLast("ui.").substringAfterLast('.')} ${it.value}" })) }
        if (System.getenv("SLOWEST") != null) out.append("   touches ${touch.joinToString(" ") { "%.1f".format(it) }}\n")
        val s = l.sorted()
        out.append("%-26s built %6d  worst %6.1f  tenth %6.1f  middle %5.2f  sum %7.1f  between %6.1f   %s\n".format(name, built.values.sum(), s.last(), s[s.size - 10], s[s.size / 2], l.sum(), between, built.entries.sortedByDescending { it.value }.take(7).joinToString { "${it.key.substringAfterLast("ui.").substringAfterLast('.')} ${it.value}" }))
    }
    @Test fun glass() = run(true)
    @Test fun flat() = run(false)
}
