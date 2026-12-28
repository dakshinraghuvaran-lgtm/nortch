package com.nortch.two

import android.graphics.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.nortch.two.ui.*
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Every screen, drawn to a picture (into the folder in SHOTS). Made-up people, drawn photos. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h780dp-xhdpi")
class ShotsTest {
    @get:Rule val rule = createComposeRule()
    private val out = System.getProperty("shots").orEmpty()

    private fun photo(k: Int, w: Int, h: Int): Bitmap {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val c = Canvas(b); val p = Paint(1)
        val sky = listOf(0xFFFFB37A to 0xFF6C5BA8, 0xFF9AD6F5 to 0xFFE9F6FA, 0xFF1B2147 to 0xFF52488A, 0xFFF7D9A8 to 0xFFE88D7A, 0xFFBFE3C0 to 0xFFF4F2D0)[k % 5]
        p.shader = LinearGradient(0f, 0f, 0f, h * .7f, sky.first.toInt(), sky.second.toInt(), Shader.TileMode.CLAMP); c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p); p.shader = null
        p.color = Color.argb(230, 255, 246, 220); c.drawCircle(w * (.3f + k * .11f % .5f), h * .3f, w * .09f, p)
        listOf(0x884B5D73, 0xCC3A5A58, 0xFF24403F).forEachIndexed { i, col -> p.color = col.toInt(); val q = Path(); q.moveTo(0f, h.toFloat()); for (x in 0..20) q.lineTo(w * x / 20f, h * (.55f + i * .13f) + Math.sin(x * .55 + k * 2 + i * 1.7).toFloat() * h * .06f); q.lineTo(w.toFloat(), h.toFloat()); c.drawPath(q, p) }
        return b
    }
    private fun drawing(): Bitmap { val b = Bitmap.createBitmap(800, 800, Bitmap.Config.ARGB_8888); val c = Canvas(b); c.drawColor(Color.WHITE); val p = Paint(1).apply { style = Paint.Style.STROKE; strokeWidth = 18f; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
        p.color = argb(5); c.drawPath(Path().apply { moveTo(400f, 640f); cubicTo(60f, 420f, 150f, 120f, 400f, 300f); cubicTo(650f, 120f, 740f, 420f, 400f, 640f) }, p); p.color = argb(0); c.drawArc(280f, 360f, 360f, 430f, 200f, 150f, false, p); c.drawArc(440f, 360f, 520f, 430f, 200f, 150f, false, p); c.drawArc(330f, 420f, 470f, 520f, 20f, 140f, false, p); return b }
    private val now = System.currentTimeMillis()
    private val H = 3_600_000L
    private fun pic(i: Int, by: String, day: String, text: String, w: Int, h: Int, love: Set<String> = emptySet(), drawn: Boolean = false): Pic { val r = Pics.ready(if (drawn) drawing() else photo(i, w, h)); Pics.keep("p$i", r.big); return Pic("p$i", by, drawn, day, text, now - i * 5 * H, r.ratio, r.small, love) }
    private fun demo(): State {
        val t = today()
        return State(Phase.In, "a", "mia@example.com", "KM4PX7TRQ2", plus(t, -1048), Person("a", "Mia", 0, "^_^", now - H), Person("b", "Leo", 5, "♡_♡", now - H, asked = t),
            listOf(pic(0, "b", plus(t, -1), "The hill behind the station", 1200, 900, setOf("a")), pic(1, "a", plus(t, -2), "", 900, 1200), pic(2, "b", plus(t, -3), "for you", 800, 800, setOf("a", "b"), true), pic(3, "a", plus(t, -6), "First snow", 1200, 800), pic(4, "b", plus(t, -40), "", 1000, 1000), pic(5, "a", plus(t, -41), "Long way home", 900, 1200), pic(6, "a", plus(t, -42), "", 1200, 900), pic(7, "b", plus(t, -44), "", 1600, 900)), false,
            listOf(Note("n1", "b", "I saw a dog that walks exactly like you", now - 2 * H, love = true), Note("n2", "a", "", now - 5 * H, true, plus(t, 12)), Note("n3", "a", "Good luck today ♡", now - 20 * H), Note("n4", "b", "Dear Mia,\n\nI'm not good at saying this out loud, so here it is on paper. The bad days are smaller since you're here. Go drink some water, put on the song with the silly intro, and call me when you're ready.\n\nI'm on your side. Always.", now - 30 * H, true, "", "you had a bad day"), Note("n5", "b", "Thank you for staying up with me last night. I know you had to be up at six. I made it through the whole exam and I kept thinking about what you said.", now - 50 * H), Note("n6", "a", "You. Me. Noodles. Friday.", now - 70 * H), Note("n7", "b", "old", now - 900 * H, true, "", "you can't sleep", now - 400 * H)),
            listOf(Wish("w1", "a", "See the sea at night", now), Wish("w2", "b", "Learn one song on the guitar together", now - 1), Wish("w3", "a", "Take a train without knowing where it goes", now - 2), Wish("w4", "b", "Cook something with more than six ingredients", now - 9, plus(t, -20))),
            listOf(Day("d1", "a", "our trip", plus(t, 23), false), Day("d2", "b", "Leo's birthday", plus(t, 71), true)),
            listOf(Ask(plus(t, -1), "What small thing made you smile this week?", mapOf("a" to "You trying to fold the map.", "b" to "Your voice note with the rain in it"))), loaded = true)
    }
    private fun shot(name: String, s: State, look: String, v: View) {
        if (out.isEmpty()) return
        rule.setContent { app = RuntimeEnvironment.getApplication() as App; Look(s.me?.color ?: 0, s.them?.color ?: 5, look) { Root(s, true) {} } }
        rule.waitForIdle(); Thread.sleep(500); rule.waitForIdle()
        File(out).mkdirs()
        val view = (rule.onRoot().fetchSemanticsNode().root as androidx.compose.ui.platform.ViewRootForTest).view
        val b = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { view.draw(Canvas(b)) }
        b.compress(Bitmap.CompressFormat.PNG, 100, File(out, "$name.png").outputStream())
    }
    private fun go(name: String, look: String = "light", v: View, change: (State) -> State = { it }) { app = RuntimeEnvironment.getApplication() as App; shooting = true; Nav.reset(); if (v != View.Today) Nav.stack.add(v); val s = change(demo()); Us.show(s); shot(name, s, look, v) }

    @Test fun today1() = go("today", v = View.Today)
    @Test @Config(qualifiers = "w360dp-h2300dp-xhdpi") fun todayLong() = go("today-long", v = View.Today)
    @Test @Config(qualifiers = "w360dp-h2300dp-xhdpi") fun todayLongDark() = go("today-long-dark", "dark", View.Today) { it.copy(me = it.me!!.copy(color = 7), them = it.them!!.copy(color = 2)) }
    @Test fun todayNew() = go("today-new", v = View.Today) { State(Phase.Waiting, "a", "", "KM4PX7TRQ2", "", it.me, loaded = true) }
    @Test fun memories() = go("memories", v = View.Memories)
    @Test fun memoriesDark() = go("memories-dark", "dark", View.Memories)
    @Test fun notes() = go("notes", v = View.Notes)
    @Test fun notesDark() = go("notes-dark", "dark", View.Notes)
    @Test fun plans() = go("plans", v = View.Plans)
    @Test fun look() = go("look", v = View.Look("p0"))
    @Test fun letter() = go("letter", v = View.Letter("n4"))
    @Test fun write() = go("write", v = View.WriteLetter)
    @Test fun draw() = go("draw", v = View.Draw)
    @Test fun answers() = go("answers", v = View.Answers)
    @Test @Config(qualifiers = "w360dp-h1250dp-xhdpi") fun settings() = go("settings", v = View.Settings)
    @Test fun door() = go("door", v = View.Today) { State(Phase.Out) }
    @Test @Config(qualifiers = "w360dp-h900dp-xhdpi") fun pair() = go("pair", v = View.Today) { State(Phase.Alone, "a") }
    /** Sheets are windows of their own; here they're drawn on the plain back. */
    private fun sheet(name: String, look: String, f: @androidx.compose.runtime.Composable (State) -> Unit) {
        if (out.isEmpty()) return
        app = RuntimeEnvironment.getApplication() as App; shooting = true; val s = demo(); Us.show(s)
        rule.setContent { Look(0, 5, look) { Box(Modifier.fillMaxSize().background(skin.back)) { f(s) } } }
        rule.waitForIdle(); val view = (rule.onRoot().fetchSemanticsNode().root as androidx.compose.ui.platform.ViewRootForTest).view
        val b = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888); rule.runOnUiThread { view.draw(Canvas(b)) }; b.compress(Bitmap.CompressFormat.PNG, 100, File(out, "$name.png").outputStream())
    }
    @Test fun feeling() = sheet("feeling", "light") { Feeling(it) }
    @Test fun sure() = sheet("sure", "dark") { Sure("Is it time?", "This one is for when you had a bad day. You can always keep it closed for later.", "Open it") {} }
    @Test @Config(qualifiers = "w320dp-h1400dp-xhdpi", fontScale = 1.4f) fun todayBig() = go("today-big", v = View.Today) { it.copy(them = it.them!!.copy(name = "Maximiliana Rose")) }
    @Test @Config(qualifiers = "w320dp-h1100dp-xhdpi", fontScale = 1.4f) fun notesBig() = go("notes-big", v = View.Notes)
    @Test @Config(qualifiers = "w320dp-h1100dp-xhdpi", fontScale = 1.4f) fun plansBig() = go("plans-big", "dark", v = View.Plans)
    @Test @Config(qualifiers = "w320dp-h1100dp-xhdpi", fontScale = 1.4f) fun drawBig() = go("draw-big", v = View.Draw)
    @Test fun todayDone() = go("today-done", v = View.Today) { it.copy(asks = listOf(Ask(today(), "What is something you used to believe?", mapOf("a" to "That the moon followed our car.", "b" to "That teachers lived at school."))) + it.asks, days = emptyList()) }
    @Test fun icons() {
        if (out.isEmpty()) return
        app = RuntimeEnvironment.getApplication() as App
        val b = Bitmap.createBitmap(1000, 420, Bitmap.Config.ARGB_8888); val c = Canvas(b); c.drawColor(0xFF7A8A99.toInt())
        c.save(); c.translate(20f, 20f); c.clipPath(Path().apply { addCircle(160f, 160f, 160f, Path.Direction.CW) }); app.getDrawable(R.mipmap.ic_launcher)!!.apply { setBounds(0, 0, 320, 320); draw(c) }; c.restore()
        app.getDrawable(R.drawable.ic_two)!!.apply { setBounds(360, 40, 456, 136); draw(c) }
        val v = android.widget.RemoteViews(app.packageName, R.layout.widget_days).apply { setImageViewBitmap(R.id.two, Widgets.circles(0, 5)); setTextViewText(R.id.number, "1,048"); setTextViewText(R.id.text, "days of us") }.apply(app, android.widget.FrameLayout(app))
        v.measure(android.view.View.MeasureSpec.makeMeasureSpec(300, 1 shl 30), android.view.View.MeasureSpec.makeMeasureSpec(300, 1 shl 30)); v.layout(0, 0, 300, 300); c.translate(500f, 40f); v.draw(c)
        b.compress(Bitmap.CompressFormat.PNG, 100, File(out, "icons.png").outputStream())
    }
    @Test fun empty() = go("empty", v = View.Memories) { it.copy(pics = emptyList()) }
}
