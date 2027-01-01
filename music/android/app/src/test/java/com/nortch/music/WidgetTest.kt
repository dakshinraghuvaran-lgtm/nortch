package com.nortch.music

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.view.View
import android.widget.FrameLayout
import com.nortch.app.lyrics.LLine
import com.nortch.music.cloud.CloudState
import com.nortch.music.cloud.Gift
import com.nortch.music.cloud.Member
import com.nortch.music.cloud.Phase
import com.nortch.music.cloud.Song
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The widget as a home screen shows it: real RemoteViews, put on a wallpaper. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [30], qualifiers = "w360dp-h780dp-xxhdpi")
class WidgetTest {
    @org.junit.After fun tidy() { runCatching { com.google.firebase.FirebaseApp.getInstance().delete() } }
    private val out = System.getProperty("shots").orEmpty()
    private val u get() = app.resources.displayMetrics.density

    private val song = Song("s4", "Red Bicycle", "The Quiet Lanes", ms = 218_000, color = 0xFF2E7F86.toInt())
    private val long = Song("s5", "The Long Way Home Through Every Small Town We Know", "June Harbor, Lina Rao", ms = 254_000, color = 0xFF8A4FA8.toInt())
    private fun state(hers: Boolean = false, his: Boolean = false): CloudState {
        val me = Member("a", "Mimi", 300, null); val other = Member("b", "Duckkie", 190, null)
        val g = Gift(from = "b", nick = "Star", hellos = listOf("Youuu and only youuu \u2661", "Hiiii {name} \uD83D\uDC95"), look = "pink")
        return CloudState(Phase.In, me, "", listOf(me, other), listOf(song), mapOf("s4" to song, "s5" to long), liked = mapOf("s4" to 1L), loaded = true, gift = if (hers) g else null, gifts = if (his) mapOf("b" to g.copy(from = "a")) else emptyMap())
    }
    private fun cover(k: Int = 0): Bitmap = Bitmap.createBitmap(600, 600, Bitmap.Config.ARGB_8888).also { b ->
        val c = Canvas(b); val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = if (k == 0) LinearGradient(0f, 0f, 600f, 600f, 0xFF1F7A86.toInt(), 0xFFD0702C.toInt(), Shader.TileMode.CLAMP) else LinearGradient(0f, 600f, 600f, 0f, 0xFF3A2A7A.toInt(), 0xFFE25B9A.toInt(), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, 600f, 600f, p); p.shader = null; p.color = 0xFFF5E6C8.toInt()
        if (k == 0) c.drawPath(Path().apply { moveTo(300f, 140f); lineTo(480f, 450f); lineTo(120f, 450f); close() }, p) else for (i in 0..4) c.drawRoundRect(120f + i * 76, 430f - i * 62, 168f + i * 76, 450f, 24f, 24f, p)
    }
    /** Made-up wallpapers: an evening with hills, a bright one, and a dark one with lights. */
    private fun wall(k: Int, w: Int, h: Int): Bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { b ->
        val c = Canvas(b); val p = Paint(Paint.ANTI_ALIAS_FLAG)
        fun sky(vararg x: Int) { p.shader = LinearGradient(0f, 0f, w * 0.3f, h.toFloat(), x, null, Shader.TileMode.CLAMP); c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p); p.shader = null }
        fun ball(x: Float, y: Float, r: Float, col: Int) { p.shader = RadialGradient(x * w, y * h, r * w, col, col and 0xFFFFFF, Shader.TileMode.CLAMP); c.drawCircle(x * w, y * h, r * w, p); p.shader = null }
        when (k) {
            0 -> {
                sky(0xFF2B2A63.toInt(), 0xFF9A4B8C.toInt(), 0xFFF28A5B.toInt(), 0xFFFFD08A.toInt()); ball(0.68f, 0.44f, 0.2f, 0xFFFFF1C9.toInt())
                listOf(0xFF6B3A72 to 0.55f, 0xFF44295E to 0.7f, 0xFF241A3F to 0.84f).forEachIndexed { i, (col, y) -> p.color = col.toInt(); c.drawPath(Path().apply { moveTo(0f, h * y); for (x in 0..10) lineTo(w * x / 10f, h * (y + 0.05f * kotlin.math.sin(x * 1.3f + i * 2f))); lineTo(w.toFloat(), h.toFloat()); lineTo(0f, h.toFloat()); close() }, p) }
            }
            1 -> { sky(0xFFFDF3E7.toInt(), 0xFFFBD9E2.toInt(), 0xFFD9E7FB.toInt()); ball(0.2f, 0.3f, 0.35f, 0xFFFFFFFF.toInt()); ball(0.8f, 0.6f, 0.4f, 0xFFBFE3F2.toInt()); ball(0.5f, 0.9f, 0.3f, 0xFFFFE3A8.toInt()); p.color = 0x55E58AA5; for (i in 0..9) c.drawCircle(w * (0.07f + 0.1f * i), h * (0.2f + 0.07f * ((i * 7) % 10)), w * 0.025f, p) }
            else -> { sky(0xFF05060C.toInt(), 0xFF101225.toInt()); ball(0.15f, 0.25f, 0.42f, 0xCC3B2BD9.toInt()); ball(0.85f, 0.5f, 0.45f, 0xB3D9277C.toInt()); ball(0.45f, 0.85f, 0.4f, 0xB30FA3A3.toInt()); p.maskFilter = BlurMaskFilter(2f, BlurMaskFilter.Blur.NORMAL); p.color = Color.WHITE; for (i in 0..60) c.drawCircle(w * ((i * 37 % 100) / 100f), h * ((i * 61 % 100) / 100f), 1.5f + i % 3, p) }
        }
    }
    private class One(val w: Int, val h: Int, val c: CloudState, val s: Song?, val color: String, val text: Pair<String, String>? = null, val on: Boolean = true, val cover: Int? = 0, val thick: Float = 0.45f)
    private fun put(parent: FrameLayout, o: One): View {
        val x = Widget.plan(o.c, o.w, o.h, o.text != null)
        val f = Widget.face(o.c, o.s, o.cover?.let(::cover), o.color, o.thick, o.on)
        return Widget.make(o.c, x, f, o.s?.id, o.on, o.text).apply(app, parent)
    }
    /** [all]: one under the other on a wallpaper. */
    private fun sheet(name: String, wall: Int, all: List<One>) {
        val gap = 14
        val w = (360 * u).toInt(); val h = ((all.sumOf { it.h + gap } + gap) * u).toInt()
        val page = FrameLayout(RuntimeEnvironment.getApplication())
        var y = gap
        for (o in all) { page.addView(put(page, o), FrameLayout.LayoutParams((o.w * u).toInt(), (o.h * u).toInt()).apply { leftMargin = ((360 - o.w) / 2 * u).toInt(); topMargin = (y * u).toInt() }); y += o.h + gap }
        page.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)); page.layout(0, 0, w, h)
        val b = wall(wall, w, h)
        page.draw(Canvas(b))
        if (out.isNotEmpty()) File(out).let { it.mkdirs(); File(it, "$name.png").outputStream().use { o -> b.compress(Bitmap.CompressFormat.PNG, 90, o) } }
    }
    private val sung = "the bell was broken anyway" to "you sang instead"
    private val tamil = "\u0BAE\u0BB4\u0BC8 \u0BB5\u0BB0\u0BC1\u0BAE\u0BCD \u0BA8\u0BC7\u0BB0\u0BAE\u0BCD" to "\u0BA8\u0BC0\u0BAF\u0BC1\u0BAE\u0BCD \u0BA8\u0BBE\u0BA9\u0BC1\u0BAE\u0BCD"

    @Test fun sizes() = sheet("widget-sizes", 0, listOf(One(344, 72, state(), song, "song", sung), One(344, 176, state(), song, "song", sung), One(344, 300, state(), song, "song", sung), One(160, 170, state(), song, "song")))
    @Test fun clear() = sheet("widget-clear", 0, listOf(One(344, 72, state(), song, "clear", sung), One(344, 160, state(), long, "clear", "and rode it past the river, all the way down the hill until the morning" to "", cover = 1), One(344, 290, state(), long, "clear", sung, cover = 1)))
    @Test fun bright() = sheet("widget-bright", 1, listOf(One(344, 72, state(), song, "milk", sung), One(344, 176, state(), song, "milk", tamil), One(344, 300, state(), song, "#8fb4ff", tamil), One(344, 72, state(), song, "#ffc857")))
    @Test fun dark() = sheet("widget-dark", 2, listOf(One(344, 72, state(), song, "night", sung), One(344, 176, state(), song, "#c79bff", sung), One(344, 300, state(), song, "#6fd3c1", sung), One(344, 72, state(), null, "clear", on = false, cover = null)))
    @Test fun hers() = sheet("widget-hers", 0, listOf(One(344, 72, state(true), song, "#ff8fb1", sung), One(344, 176, state(true), song, "#ff8fb1", on = false), One(344, 300, state(true), song, "#ff8fb1", sung), One(344, 176, state(true), song, "clear", sung)))

    /** Two rows on a phone with small ones. */
    @Test fun low() = sheet("widget-low", 2, listOf(One(344, 118, state(), song, "song", sung), One(344, 140, state(true), song, "#ff8fb1", sung), One(344, 118, state(), long, "clear", cover = 1), One(250, 112, state(), song, "#8fb4ff", sung), One(344, 60, state(), song, "#c79bff", "and rode it past the river, all the way down the hill" to ""), One(344, 92, state(), song, "night", sung), One(130, 130, state(), song, "milk")))

    /** Which line is on the home screen at a moment. */
    @Test fun theRightLine() {
        val l = listOf(LLine(4000, "one"), LLine(8000, "two", sub = "(two)"), LLine(12_000, ""), LLine(20_000, "three"))
        assertEquals("\u266a" to "one", lineAt(l, 0))
        assertEquals("one" to "two", lineAt(l, 4000))
        assertEquals("two" to "(two)", lineAt(l, 11_999))
        assertEquals("\u266a" to "three", lineAt(l, 13_000))
        assertEquals("three" to "", lineAt(l, 90_000))
        assertEquals(null, lineAt(emptyList(), 5))
    }
    /** Pink and the hug button: only for the two. */
    @Test fun onlyForTheTwo() {
        val pink = listOf("#ff8fb1", "#ff6f8f")
        assertTrue(Widget.colors(state(true)).containsAll(pink)); assertTrue(Widget.colors(state(his = true)).containsAll(pink))
        assertTrue(Widget.colors(state()).none { it in pink })
        Prefs.put("widget color", "#ff8fb1")
        assertEquals("song", Widget.color(state())); assertEquals("#ff8fb1", Widget.color(state(true)))
        Prefs.put("widget color", null)
        assertEquals("#ff8fb1", Widget.color(state(true))); assertEquals("song", Widget.color(state()))
        for (h in listOf(72, 170, 300)) { assertTrue("love" in Widget.plan(state(true), 344, h).keys); assertFalse("love" in Widget.plan(state(), 344, h).keys) }
    }
    /** Every size a home screen may ask for: nothing lies over something else, and it all fits. */
    @Test fun fitsEverySize() {
        for (w in 70..420 step 25) for (h in 40..420 step 20) for (sung in listOf(true, false)) {
            val x = Widget.plan(state(), w, h, sung)
            val f = Widget.face(state(), long, null, "song", 0.5f, true)
            Plate.draw(x, f); Plate.line(x, f.inks, "and rode it past the river, all the way down the hill until the morning", "you sang instead")
            if (w < 180 && h < 100 || h < 56) continue
            assertTrue("$w x $h ${x.kind} line ${x.line}", x.kind == "tile" || x.line.height() > 11 * x.u && x.line.width() > 30 * x.u)
            assertTrue("$w x $h ${x.kind}: ${x.line} over ${x.row}", x.kind == "tile" || x.line.bottom <= x.row.top + 1 || x.line.right <= x.row.left + 1)
            assertTrue("$w x $h ${x.kind}: the row leaves the glass", x.row.right <= x.glass.right && x.row.bottom <= x.glass.bottom)
        }
    }
}
