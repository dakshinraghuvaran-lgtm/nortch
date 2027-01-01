package com.nortch.music

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import android.widget.RemoteViews
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.nortch.music.cloud.Cloud
import com.nortch.music.cloud.Files
import com.nortch.music.cloud.Known
import com.nortch.music.cloud.both
import com.nortch.music.cloud.duo
import com.nortch.music.play.Deck
import com.nortch.music.ui.APART
import com.nortch.music.ui.FLOOR
import com.nortch.music.ui.Painted
import com.nortch.music.ui.movesOf
import com.nortch.music.ui.vibeNow
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.launch

// One more for the home screen: the figure that dances there, and sings the song.

/** The one that dances, with the lyrics coming out of its mouth. */
class DanceWidget : AppWidgetProvider() {
    override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) = wait { Widget.update(true) }
    override fun onAppWidgetOptionsChanged(c: Context, m: AppWidgetManager, id: Int, b: Bundle) = wait { Widget.update(true) }
}

/** Where it stands on a widget of [w] x [h] dp, with [u] pixels in one. */
internal class Floor(val w: Int, val h: Int, val u: Float, val two: Boolean) {
    val glass = RectF(3.5f * u, 2.5f * u, w * u - 3.5f * u, h * u - 5.5f * u)
    val round = min(30 * u, glass.height() / 2)
    /** The words above it, not beside it. */
    val tall = w < 215 && h >= 130
    /** There's room for the song's name and a button. */
    val foot = h >= if (tall) 164 else 128
    /** Pixels for one of its own. */
    val f = if (tall) min(glass.height() * (if (foot) 0.46f else 0.56f) / 232f, glass.width() * 0.9f / (if (two) 440f else 250f)) else min(glass.height() / 250f, glass.width() * (if (two) 0.5f else 0.39f) / (if (two) APART + 190f else 206f))
    private val off = if (two) APART / 2 * f else 0f
    private val drop = 18 * u
    /** The button, and the song's name left of it. */
    val play = RectF(glass.right - 9 * u - 2 * drop, glass.bottom - 9 * u - 2 * drop, glass.right - 9 * u, glass.bottom - 9 * u)
    val x = if (tall) glass.centerX() else glass.left + off + 112f * f + 4 * u
    val y = (if (tall && foot) play.top - 3 * u else glass.bottom - 8f * f) - FLOOR * f
    val name = RectF(if (tall) glass.left + (if (w < 130) 9 else 15) * u else x + off + 122f * f, play.top, play.left - 6 * u, play.bottom)
    /** What it says. */
    val room = if (tall) RectF(glass.left + 12 * u, glass.top + 9 * u, glass.right - 12 * u, y - 70f * f) else RectF(x + off + 108f * f, glass.top + 9 * u, glass.right - 13 * u, if (foot) play.top - 3 * u else glass.bottom - 9 * u)
    /** The pictures of it: no larger than what moves. */
    val stage = RectF(x - off - 152f * f, y - 132f * f, x + off + 152f * f, y + (FLOOR + 9f) * f).also { it.intersect(glass); it.left = kotlin.math.ceil(it.left); it.top = kotlin.math.ceil(it.top); it.right = it.right.toInt().toFloat(); it.bottom = it.bottom.toInt().toFloat() }
}

/** A word as it's written, and a row of them. */
private class Sung(val t: String, val p: android.text.TextPaint, val w: Float)
private class SungRow(val all: List<Sung>) {
    val gap = all[0].p.textSize * 0.25f
    val low: Float = all.maxOf { o -> o.p.fontMetrics.descent }
    val tall: Float = all.maxOf { o -> -o.p.fontMetrics.ascent } * 0.96f + low
    val wide: Float = all.fold(0f) { n, o -> n + o.w } + (all.size - 1) * gap
}

internal object Dancing {
    private class On(val x: Floor, val face: Face, val vibe: String, val her: Boolean) { var side = 0; var text: String? = null; var since = 0L; var move = "" }
    /** (Only on [Widget.lane].) */
    private val shown = HashMap<Int, On>()
    private var was = ""
    private fun ids(m: AppWidgetManager) = runCatching { m.getAppWidgetIds(ComponentName(app, DanceWidget::class.java)) }.getOrNull() ?: IntArray(0)
    fun there() = AppWidgetManager.getInstance(app)?.let { ids(it).isNotEmpty() } == true

    /* ---------------- drawing ---------------- */

    private fun paint(b: Bitmap, left: Float, top: Float, x: Floor, draw: DrawScope.() -> Unit) = Canvas(b).let { c ->
        // (Flames and light stay in the glass.)
        c.translate(-left, -top)
        c.clipPath(Path().apply { addRoundRect(RectF(x.glass).apply { inset(1.6f * x.u, 1.6f * x.u) }, x.round - 1.6f * x.u, x.round - 1.6f * x.u, Path.Direction.CW) })
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, androidx.compose.ui.graphics.Canvas(c), Size(x.w * x.u, x.h * x.u)) { translate(x.x, x.y) { scale(x.f, x.f, Offset.Zero) { draw() } } }
    }
    /** What stays while the song does. */
    private fun plate(x: Floor, f: Face, p: Painted, vibe: String, on: Boolean): Bitmap {
        val b = Bitmap.createBitmap((x.w * x.u).toInt().coerceAtLeast(40), (x.h * x.u).toInt().coerceAtLeast(30), Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val u = x.u
        Plate.glass(c, x.glass, x.round, u, f.tint, f.thick, f.light, art = f.art)
        p.pose(if (on) movesOf(vibe, x.two).first() else "", 0, 0f, vibe, false, 2.3f)
        paint(b, 0f, 0f, x) { with(p) { behind(if (on) vibe else "") } }
        if (x.foot) {
            val k = f.inks
            val n = Plate.pen(Plate.bold, 13.5f * u, k.main, k); val s = Plate.pen(Plate.half, 11.5f * u, k.soft, k)
            c.drawText(Plate.cut(f.title, n, x.name.width()), x.name.left, x.name.centerY() - 1.5f * u, n)
            c.drawText(Plate.cut(f.artist, s, x.name.width()), x.name.left, x.name.centerY() + 13.5f * u, s)
            Plate.drop(c, x.play.centerX(), x.play.centerY(), x.play.width() / 2, u, f.light)
        }
        return b
    }
    /** One move: four pictures of it, or one of it standing there. */
    private fun move(x: Floor, f: Face, p: Painted, vibe: String, name: String, sung: Boolean, one: Boolean = false): List<Bitmap> = List(if (one) 1 else 4) { i ->
        val b = Bitmap.createBitmap(x.stage.width().toInt().coerceAtLeast(8), x.stage.height().toInt().coerceAtLeast(8), Bitmap.Config.ARGB_8888)
        p.pose(name, i / 2, if (i % 2 == 0) 0f else 0.55f, vibe, sung && i % 2 == 0, 0.9f + i * 0.13f)
        paint(b, x.stage.left, x.stage.top, x) { with(p) { if (f.light) draw(androidx.compose.ui.graphics.Color(f.inks.main)) else draw() } }
        b
    }
    /**
     * What it says: small where it comes out of the mouth, larger the further it is. [small]: under it.
     * Without a song's words: what's playing, or a hello.
     */
    fun words(x: Floor, k: Inks, text: String, small: String = ""): Bitmap {
        val u = x.u
        val w = x.room.width().toInt().coerceAtLeast(8); val h = x.room.height().toInt().coerceAtLeast(8)
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val all = text.split(' ').filter { it.isNotEmpty() }
        if (all.isEmpty()) return b
        // (Beside it, its breath: three strokes that fan out from the mouth.)
        val side = if (x.tall) 0f else 15 * u
        // (And it leans: that takes a bit of the height.)
        val low = if (x.tall) 9 * u else w * 0.03f
        var size = min(40f, h / u * 0.44f).coerceAtLeast(11f)
        var lines: List<SungRow>
        var under: android.text.TextPaint
        while (true) {
            val out = ArrayList<SungRow>(); var row = ArrayList<Sung>(); var at = 0f
            all.forEachIndexed { i, t ->
                val z = if (all.size == 1) 1f else 0.74f + 0.36f * i / (all.size - 1)
                val p = Plate.pen(Plate.bold, size * z * u, k.main, k)
                val one = Sung(t, p, p.measureText(t))
                if (row.isNotEmpty() && at + p.textSize * 0.25f + one.w > w - side - 3 * u) { out.add(SungRow(row)); row = ArrayList(); at = 0f }
                row.add(one); at += one.w + if (row.size > 1) p.textSize * 0.25f else 0f
            }
            out.add(SungRow(row)); lines = out
            under = Plate.pen(Plate.half, max(11f, size * 0.5f) * u, k.soft, k)
            val tall = out.fold(0f) { n, o -> n + o.tall } + (if (small.isEmpty()) 0f else under.textSize * 1.3f) + low
            if (size <= 10.5f || tall <= h && out.all { it.wide <= w - side - 3 * u } && (out.size <= 4)) break
            size -= 0.75f
        }
        var y = (if (x.tall) 0f else low * 0.7f) + (h - low - lines.fold(0f) { n, o -> n + o.tall } - if (small.isEmpty()) 0f else under.textSize * 1.3f) / 2
        if (!x.tall) c.rotate(-2.2f, 0f, h * 0.6f)
        lines.forEachIndexed { i, l ->
            y += l.tall
            // (Each line begins a little further away than the one under it: a fan.)
            var at = if (x.tall) (w - l.wide) / 2 else min(side + (lines.size - 1 - i) * 1.5f * u, max(side, w - l.wide - 2 * u))
            l.all.forEach { o -> c.drawText(Plate.cut(o.t, o.p, w - at), at, y - l.low, o.p); at += o.w + o.p.textSize * 0.25f }
        }
        if (small.isNotEmpty()) { val t = Plate.cut(small, under, w - side - 3 * u); c.drawText(t, if (x.tall) (w - under.measureText(t)) / 2 else side, y + under.textSize, under) }
        return b
    }
    /** The strokes between the mouth and the words. */
    private fun breath(x: Floor, k: Inks, p: Painted): (Canvas) -> Unit = { c ->
        val q = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2.1f * x.u; strokeCap = Paint.Cap.ROUND; color = k.hot }
        val m = p.mouth
        val mx = x.x + m.x * x.f; val my = x.y + m.y * x.f
        for (i in -1..1) {
            val a = (if (x.tall) -90.0 else -8.0) + i * (if (x.tall) 17.0 else 15.0)
            val r = Math.toRadians(a); val from = (if (x.tall) 92f else 84f) * x.f; val to = from + (if (i == 0) 8 else 6) * x.u
            c.drawLine(mx + (Math.cos(r) * from).toFloat(), my + (Math.sin(r) * from).toFloat(), mx + (Math.cos(r) * to).toFloat(), my + (Math.sin(r) * to).toFloat(), q)
        }
    }

    /* ---------------- putting it there ---------------- */

    private val FRAMES = intArrayOf(R.id.d0, R.id.d1, R.id.d2, R.id.d3)
    /** How long each picture of a move is there. */
    private fun pace(vibe: String) = when (vibe) { "party" -> 235; "fire" -> 215; "calm" -> 330; "sad" -> 420; else -> 360 }
    private fun said(c: Known, text: Pair<String, String>?, f: Face, on: Boolean): Pair<String, String> = when {
        text != null -> text.first to ""
        Widget.moment != null -> Widget.moment!!
        on -> "\u266a ${f.title}" to f.artist
        else -> Widget.hello(c).let { it.first to "" }
    }
    private fun say(v: RemoteViews, x: Floor, f: Face, said: Pair<String, String>, side: Int) {
        v.setImageViewBitmap(if (x.tall) (if (side == 0) R.id.three else R.id.four) else if (side == 0) R.id.one else R.id.two, words(x, f.inks, said.first, if (x.foot) "" else said.second))
        v.setDisplayedChild(if (x.tall) R.id.rise else R.id.flip, side)
        v.setContentDescription(if (x.tall) R.id.rise else R.id.flip, said.first)
    }
    private fun step(v: RemoteViews, x: Floor, f: Face, vibe: String, her: Boolean, name: String, sung: Boolean) = move(x, f, Painted(x.two, her, both(Cloud.now)), vibe, name, sung).forEachIndexed { i, b -> v.setImageViewBitmap(FRAMES[i], b) }

    /** (Two of them only for the two, if they like: everyone else has one.) */
    fun floor(c: Known, w: Int, h: Int) = Floor(w, h, Widget.sharp(w, h), duo(c) && w >= 150)
    /** Everything on it. */
    fun make(c: Known, x: Floor, f: Face, vibe: String, on: Boolean, text: Pair<String, String>?, side: Int = 0, name: String = movesOf(vibe, x.two).first()): RemoteViews {
        val v = RemoteViews(app.packageName, R.layout.widget_dance)
        val z = app.resources.displayMetrics.density / x.u
        fun box(id: Int, r: RectF) = v.setViewPadding(id, (r.left * z).toInt(), (r.top * z).toInt(), ((x.w * x.u - r.right) * z).toInt(), ((x.h * x.u - r.bottom) * z).toInt())
        val her = c.gift != null
        val p = Painted(x.two, her, both(c))
        v.setImageViewBitmap(R.id.plate, plate(x, f, p, vibe, on).also { b -> if (text != null || on) { p.pose(name, 0, 0f, vibe, true, 1f); breath(x, f.inks, p)(Canvas(b)) } })
        v.setContentDescription(R.id.widget, "${f.title}, ${f.artist}")
        box(R.id.stage, x.stage); box(R.id.sung, x.room)
        v.setViewVisibility(R.id.stands, if (on) View.GONE else View.VISIBLE)
        v.setViewVisibility(R.id.dancer, if (on) View.VISIBLE else View.GONE)
        if (on) { v.setInt(R.id.dancer, "setFlipInterval", pace(vibe)); step(v, x, f, vibe, her, name, text != null) } else v.setImageViewBitmap(R.id.stands, move(x, f, p, vibe, "", false, true)[0])
        v.setViewVisibility(R.id.flip, if (x.tall) View.GONE else View.VISIBLE)
        v.setViewVisibility(R.id.rise, if (x.tall) View.VISIBLE else View.GONE)
        say(v, x, f, said(c, text, f, on), side)
        v.setViewVisibility(R.id.play_at, if (x.foot) View.VISIBLE else View.GONE)
        if (x.foot) {
            box(R.id.play_at, RectF(x.play).apply { inset(8.5f * x.u, 8.5f * x.u) })
            v.setImageViewResource(R.id.play, if (on) R.drawable.ic_pause else R.drawable.ic_play)
            v.setInt(R.id.play, "setColorFilter", f.inks.main)
            v.setContentDescription(R.id.play, if (on) "Pause" else "Play")
            v.setOnClickPendingIntent(R.id.play, Widget.play())
        }
        v.setContentDescription(R.id.stage, if (on) "Pause" else "Play")
        v.setOnClickPendingIntent(R.id.stage, Widget.play())
        v.setOnClickPendingIntent(R.id.widget, Widget.open(if (f.ms > 0) 5 else 6, if (f.ms > 0) "song" else ""))
        for (id in intArrayOf(R.id.flip, R.id.rise)) v.setOnClickPendingIntent(id, Widget.open(if (text != null) 7 else if (f.ms > 0) 5 else 6, if (text != null) "lyrics" else if (f.ms > 0) "song" else ""))
        return v
    }

    /** (On the screen's thread.) */
    fun update(m: AppWidgetManager, c: Known, all: Boolean) {
        val ids = ids(m)
        if (ids.isEmpty()) { was = ""; return }
        val d = Deck.state.value
        val s = d.song?.let { c.song[it] } ?: Widget.last()
        val vibe = vibeNow(s)
        val sizes = ids.associateWith { Widget.size(m, it) }
        val key = "$sizes ${s?.id} ${s?.title} ${s?.artist} ${s?.cover} ${s?.color} ${d.on} $vibe ${Widget.color(c)} ${Widget.thick()} ${Widget.sings()} ${both(c)} ${duo(c)} ${c.gift?.color} ${Prefs.wears.value} ${Widget.moment} ${if (d.on) "" else Widget.hello(c)}"
        if (!all && key == was) return
        was = key
        val now = Singing.now(s)
        work.launch(Widget.lane) {
            val cover = Widget.picture(s)
            if (cover == null && s?.cover != null) work.launch { if (runCatching { Files.coverBitmap(s.cover) }.getOrNull() != null) main.post { if (was == key) update(m, Cloud.now, true) } }
            shown.keys.retainAll(sizes.keys)
            for ((id, z) in sizes) runCatching {
                val x = floor(c, z.first, z.second)
                val f = Widget.face(c, s, cover, on = d.on)
                val name = movesOf(vibe, x.two).random()
                val side = shown[id]?.side ?: 0
                m.updateAppWidget(id, make(c, x, f, vibe, d.on, now, side, name))
                if (d.on) shown[id] = On(x, f, vibe, c.gift != null).also { it.side = side; it.text = now?.first; it.since = SystemClock.elapsedRealtime(); it.move = name } else shown.remove(id)
            }.onFailure { android.util.Log.w("NortchMusic", it) }
        }
    }
    /** Only what's new on one that's there. (The tests have a home screen of their own.) */
    internal var part: (Int, RemoteViews) -> Unit = { id, v -> AppWidgetManager.getInstance(app)?.partiallyUpdateAppWidget(id, v) }
    /** The next line comes out, and it goes on to something else. null: nothing is sung. */
    fun sing(text: Pair<String, String>?) {
        work.launch(Widget.lane) {
            if (shown.isEmpty()) return@launch
            val t = SystemClock.elapsedRealtime()
            for ((id, o) in shown) runCatching {
                val new = o.text != text?.first
                val next = t - o.since > 5200
                if (!new && !next) return@runCatching
                val v = RemoteViews(app.packageName, R.layout.widget_dance)
                if (new) { o.side = 1 - o.side; o.text = text?.first; say(v, o.x, o.face, said(Cloud.now, text, o.face, true), o.side) }
                if (next) { o.since = t; o.move = movesOf(o.vibe, o.x.two).filter { it != o.move }.random(); step(v, o.x, o.face, o.vibe, o.her, o.move, text != null) }
                part(id, v)
            }
        }
    }
}
