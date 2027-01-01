package com.nortch.music

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.view.View
import android.widget.ViewFlipper
import com.nortch.music.cloud.Cloud
import com.nortch.music.cloud.CloudState
import com.nortch.music.cloud.Member
import com.nortch.music.cloud.Phase
import com.nortch.music.cloud.Song
import com.nortch.music.play.Deck
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The dancing one, really put on a (pretend) home screen: what's there, and what a new line changes. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [30], qualifiers = "w360dp-h780dp-xhdpi")
class StageTest {
    @org.junit.After fun tidy() { runCatching { com.google.firebase.FirebaseApp.getInstance().delete() } }
    private val m get() = AppWidgetManager.getInstance(app)
    private fun calm() { repeat(12) { Thread.sleep(60); shadowOf(android.os.Looper.getMainLooper()).idle() } }
    private val s = Song("s", "Paper Boats", "Lina", ms = 200_000, color = 0xFF2E7F86.toInt())
    private fun come(on: Boolean) {
        val f = Cloud::class.java.getDeclaredField("_state"); f.isAccessible = true
        val me = Member("a", "Mimi", 300, null)
        @Suppress("UNCHECKED_CAST") (f.get(Cloud) as MutableStateFlow<CloudState>).value = CloudState(Phase.In, me, "", listOf(me, Member("b", "Duckkie", 190, null)), listOf(s), mapOf("s" to s), loaded = true)
        play(on)
    }
    private fun play(on: Boolean) { Deck.state.value = Deck.state.value.copy(song = "s", on = on) }
    private fun View.bits(id: Int) = (findViewById<android.widget.ImageView>(id).drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap

    /** What's drawn beside it is there. (The app itself doesn't get a turn meanwhile: nothing really plays here.) */
    private fun drawn() { kotlinx.coroutines.runBlocking(Widget.lane) { }; Thread.sleep(50) }
    @Test fun dances() {
        shadowOf(RuntimeEnvironment.getApplication()).grantPermissions("${app.packageName}.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION")
        calm()
        val id = shadowOf(m).createWidget(DanceWidget::class.java, R.layout.widget_dance)
        calm(); Singing.stop()
        // (A pretend home screen doesn't know small changes.)
        Dancing.part = { i, r -> r.reapply(app, shadowOf(m).getViewFor(i)) }
        come(true); Dancing.update(m, Cloud.now, true); drawn()
        val v = shadowOf(m).getViewFor(id)
        assertEquals(View.VISIBLE, v.findViewById<View>(R.id.dancer).visibility); assertEquals(View.GONE, v.findViewById<View>(R.id.stands).visibility)
        val flip = v.findViewById<ViewFlipper>(if (v.findViewById<View>(R.id.rise).visibility == View.VISIBLE) R.id.rise else R.id.flip)
        assertEquals("\u266a Paper Boats", flip.contentDescription)
        // A line that's sung comes out on the other side of the flipper, and the move goes on.
        val one = v.bits(R.id.d0); val side = flip.displayedChild
        Dancing.sing("hello there" to "x"); drawn()
        assertEquals("hello there", flip.contentDescription); assertEquals(1 - side, flip.displayedChild)
        assertEquals(one, v.bits(R.id.d0))
        // After a while it does something else.
        org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofSeconds(6))
        Dancing.sing("and another" to ""); drawn()
        assertNotSame(one, v.bits(R.id.d0))
        // Stopped: it stands there.
        play(false); Dancing.update(m, Cloud.now, false); drawn()
        val w = shadowOf(m).getViewFor(id)
        assertEquals(View.GONE, w.findViewById<View>(R.id.dancer).visibility); assertTrue(w.bits(R.id.stands) != null)
    }
}
