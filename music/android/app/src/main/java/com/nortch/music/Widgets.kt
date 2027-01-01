package com.nortch.music

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import com.nortch.music.cloud.Cloud
import com.nortch.music.cloud.Files
import com.nortch.music.cloud.Known
import com.nortch.music.cloud.Phase
import com.nortch.music.cloud.Song
import com.nortch.music.cloud.both
import com.nortch.music.play.Deck
import com.nortch.music.ui.albums

import com.nortch.music.ui.quicks
import com.nortch.music.words.num
import com.nortch.music.words.FACES
import com.nortch.music.words.daysSince
import kotlin.math.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

// The other things for the home screen: lyrics as large as they go, covers that play with one tap, and one for the two.

/** The lyrics, large, with the song below them. */
class WordsWidget : Widget()

/** What was played lately, and playlists: a tap plays. */
class PicksWidget : AppWidgetProvider() {
    override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) = wait { More.update(true) }
    override fun onAppWidgetOptionsChanged(c: Context, m: AppWidgetManager, id: Int, b: Bundle) = wait { More.update(true) }
    override fun onReceive(c: Context, i: Intent) { if (i.action == PICK) i.getStringExtra("key").orEmpty().let { k -> wait { More.play(k) } } else super.onReceive(c, i) }
}
/** The days together, a hug, and what the other one is hearing. Only there for the two. */
class TwoWidget : AppWidgetProvider() {
    override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) = wait { More.update(true) }
    override fun onAppWidgetOptionsChanged(c: Context, m: AppWidgetManager, id: Int, b: Bundle) = wait { More.update(true) }
}
private const val PICK = Widget.OURS + "pick"
/** Once it's known what there is: with the app closed that takes a moment. */
internal fun AppWidgetProvider.wait(what: () -> Unit) {
    val end = goAsync()
    work.launch(Dispatchers.Main) {
        withTimeoutOrNull(8000) { Cloud.state.first { it.loaded } }
        runCatching(what)
        // (Until it's drawn, or plays.)
        delay(1600)
        runCatching { end?.finish() }
    }
}

internal object More {
    /** One cover on it. */
    class Pick(val key: String, val title: String, val cover: String?, val liked: Boolean = false)
    fun picks(c: Known) = quicks(c, albums(c)).map { Pick(it.key, it.title, it.cover, it.liked) }
    fun play(key: String) {
        val c = Cloud.now
        val q = quicks(c, albums(c)).firstOrNull { it.key == key } ?: return
        val from = if (q.song != null) "Home" else q.title
        val d = Deck.state.value
        Deck.connect(app)
        when {
            // (It's what plays already: then it's play and pause.)
            if (q.song != null) d.song == q.song else d.from == q.title && d.song != null -> Deck.toggle()
            q.liked -> Deck.play(c.songs.filter { it.id in c.liked }.sortedByDescending { c.liked[it.id] }, null, from)
            q.song != null -> Deck.play(c.songs, q.song, from)
            else -> Deck.play(q.songs, null, from)
        }
    }

    /* ---------------- where things are ---------------- */

    /** [w] x [h] dp, with [n] covers to show. */
    class Grid(val w: Int, val h: Int, val u: Float, n: Int) {
        val glass = RectF(3.5f * u, 2.5f * u, w * u - 3.5f * u, h * u - 5.5f * u)
        val round = min(28 * u, glass.height() / 2)
        val head = h >= 142 && w >= 190
        val cols = (if (w < 180) 2 else if (w < 262) 3 else if (w < 440) 4 else 5).coerceAtMost(n.coerceAtLeast(1))
        private val pad = 12 * u
        private val top = glass.top + (if (head) 42 * u else 11 * u)
        private val gap = 9 * u
        private val cw = (glass.width() - 2 * pad - (cols - 1) * gap) / cols
        private val room = glass.bottom - 10 * u - top
        val rows = (((room + gap) / (cw * 0.72f + 17 * u + gap)).toInt()).coerceIn(1, 2).coerceAtMost((n + cols - 1) / cols).coerceAtLeast(1)
        private val ch = (room - (rows - 1) * gap) / rows
        val names = ch >= 62 * u && ch - 17 * u >= min(cw, ch) * 0.62f
        private val edge = min(cw, ch - if (names) 17 * u else 0f)
        /** All of them, for the taps. */
        val area = RectF(glass.left + pad - gap / 2, top - gap / 2, glass.right - pad + gap / 2, top + rows * ch + (rows - 1) * gap + gap / 2)
        val count = min(n, rows * cols)
        fun cell(i: Int): RectF { val x = glass.left + pad + (i % cols) * (cw + gap); val y = top + (i / cols) * (ch + gap); return RectF(x, y, x + cw, y + ch) }
        fun art(i: Int): RectF { val c = cell(i); val y = c.top + (ch - edge - if (names) 17 * u else 0f) / 2; return RectF(c.centerX() - edge / 2, y, c.centerX() + edge / 2, y + edge) }
    }

    /* ---------------- drawing ---------------- */

    private val CELLS = intArrayOf(R.id.p0, R.id.p1, R.id.p2, R.id.p3, R.id.p4, R.id.p5, R.id.p6, R.id.p7, R.id.p8, R.id.p9)
    private fun bitmap(w: Int, h: Int, u: Float) = Bitmap.createBitmap((w * u).toInt().coerceAtLeast(40), (h * u).toInt().coerceAtLeast(30), Bitmap.Config.ARGB_8888)
    /** [covers]: in the order of [all]. [on]: which one plays. */
    fun makePicks(c: Known, f: Face, all: List<Pick>, covers: List<Bitmap?>, w: Int, h: Int, hello: Pair<String, String>, on: String? = null): RemoteViews {
        val x = Grid(w, h, Widget.sharp(w, h), all.size)
        val u = x.u
        val b = bitmap(w, h, u)
        val g = Canvas(b)
        val k = f.inks
        Plate.glass(g, x.glass, x.round, u, f.tint, f.thick, f.light, art = f.art)
        if (x.head) {
            val p = Plate.pen(Plate.bold, 17 * u, k.main, k); val q = Plate.pen(Plate.faces, 14 * u, k.hot, k)
            val face = q.measureText(hello.second) + 8 * u
            val t = Plate.cut(hello.first, p, x.glass.width() - 32 * u - face)
            g.drawText(t, x.glass.left + 16 * u, x.glass.top + 28 * u, p)
            g.drawText(hello.second, x.glass.left + 16 * u + p.measureText(t) + 8 * u, x.glass.top + 27 * u, q)
        }
        if (all.isEmpty()) { val p = Plate.pen(Plate.half, 14 * u, k.soft, k); val t = "Play something, and it's here"; g.drawText(t, x.glass.centerX() - p.measureText(t) / 2, x.glass.centerY() + (if (x.head) 16 else 5) * u, p) }
        for (i in 0 until x.count) {
            val r = x.art(i)
            val one = all[i]
            if (one.liked) heart(g, r, u) else Plate.cover(g, covers.getOrNull(i) ?: Lettered.picture(Song("", one.title, "", color = Lettered.shade(one.title)), 260), r, 13 * u, u, f.hue)
            if (one.key == on) bars(g, r, u)
            if (x.names) { val p = Plate.pen(Plate.half, 11.5f * u, if (one.key == on) k.hot else k.main, k); val t = Plate.cut(one.title, p, x.cell(i).width()); g.drawText(t, r.centerX() - p.measureText(t) / 2, r.bottom + 13.5f * u, p) }
        }
        val v = RemoteViews(app.packageName, R.layout.widget_picks)
        v.setImageViewBitmap(R.id.plate, b)
        val z = app.resources.displayMetrics.density / u
        v.setViewPadding(R.id.cells, (x.area.left * z).toInt(), (x.area.top * z).toInt(), ((w * u - x.area.right) * z).toInt(), ((h * u - x.area.bottom) * z).toInt())
        v.setViewVisibility(R.id.row2, if (x.rows > 1) View.VISIBLE else View.GONE)
        for (r in 0..1) for (i in 0..4) {
            val n = r * x.cols + i
            val id = CELLS[r * 5 + i]
            v.setViewVisibility(id, if (i >= x.cols || r >= x.rows) View.GONE else if (n < x.count) View.VISIBLE else View.INVISIBLE)
            if (i < x.cols && n < x.count) {
                v.setContentDescription(id, (if (all[n].key == on) "Pause " else "Play ") + all[n].title)
                v.setOnClickPendingIntent(id, PendingIntent.getBroadcast(app, 60 + n, Intent(app, PicksWidget::class.java).setAction(PICK).putExtra("key", all[n].key), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
            }
        }
        v.setOnClickPendingIntent(R.id.widget, Widget.open(6, ""))
        return v
    }
    /** A heart between [l] and [r]. */
    private fun love(x: Float, y: Float, s: Float) = Path().apply { moveTo(x, y + s * 0.42f); cubicTo(x - s * 0.75f, y - s * 0.02f, x - s * 0.5f, y - s * 0.56f, x, y - s * 0.2f); cubicTo(x + s * 0.5f, y - s * 0.56f, x + s * 0.75f, y - s * 0.02f, x, y + s * 0.42f); close() }
    private fun heart(c: Canvas, r: RectF, u: Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(r.left, r.top, r.right, r.bottom, 0xFFFF7A59.toInt(), 0xFFB5315F.toInt(), Shader.TileMode.CLAMP)
        c.drawRoundRect(r, 13 * u, 13 * u, p)
        p.shader = null; p.color = Color.WHITE
        c.drawPath(love(r.centerX(), r.centerY(), r.width() * 0.5f), p)
    }
    private fun bars(c: Canvas, r: RectF, u: Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = 0x8C000000.toInt()
        c.drawRoundRect(r, 13 * u, 13 * u, p)
        p.color = Color.WHITE
        val s = r.width() * 0.42f
        listOf(0.55f, 1f, 0.4f, 0.75f).forEachIndexed { i, h -> val x = r.centerX() - s / 2 + i * s / 3.4f; c.drawRoundRect(x, r.centerY() + s / 2 - s * h, x + s / 6, r.centerY() + s / 2, s / 12, s / 12, p) }
    }

    /** For the two: [who] is the other one, [n] the days so far. */
    fun makeTwo(c: Known, f: Face, w: Int, h: Int, who: String, n: Int, line: Pair<String, String>, hears: String): RemoteViews {
        val u = Widget.sharp(w, h)
        val b = bitmap(w, h, u)
        val g = Canvas(b)
        val k = f.inks
        val r = RectF(3.5f * u, 2.5f * u, w * u - 3.5f * u, h * u - 5.5f * u)
        val low = h < 98
        val tile = w < 200 && !low
        Plate.glass(g, r, min(30 * u, r.height() / 2), u, f.tint, f.thick, f.light, art = f.art)
        // Hearts that fly up through the glass.
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        listOf(0.55f to 0.3f to 15f, 0.64f to 0.68f to 9f, 0.74f to 0.24f to 20f, 0.84f to 0.52f to 11f, 0.93f to 0.2f to 14f, 0.48f to 0.82f to 8f).forEachIndexed { i, (at, s) -> p.color = androidx.core.graphics.ColorUtils.setAlphaComponent(if (f.light) f.hue else Color.WHITE, if (i % 2 == 0) 44 else 66); g.save(); g.rotate(if (i % 2 == 0) -12f else 14f, r.left + r.width() * at.first, r.top + r.height() * at.second); g.drawPath(love(r.left + r.width() * at.first, r.top + r.height() * at.second, s * u), p); g.restore() }
        val left = r.left + 17 * u
        val drop = (if (low) min(21 * u, r.height() / 2 - 7 * u) else 23 * u)
        val hx = r.right - drop - 11 * u
        val hy = if (low) r.centerY() else r.bottom - drop - 11 * u
        val wide = (if (low) hx - drop - 8 * u else r.right - 16 * u) - left
        val small = Plate.pen(Plate.half, 13.5f * u, k.soft, k)
        val about = if (n > 0) "days with $who" else "You and $who"
        if (low) {
            val big = Plate.pen(Plate.bold, 27 * u, k.main, k)
            val num = if (n > 0) num(n.toLong()) else ""
            val side = if (num.isEmpty()) 0f else big.measureText(num) + 9 * u
            if (num.isNotEmpty()) g.drawText(num, left, r.centerY() + 9.5f * u, big)
            g.drawText(Plate.cut(about, Plate.pen(Plate.bold, 14.5f * u, k.main, k), wide - side), left + side, r.centerY() - 2 * u, Plate.pen(Plate.bold, 14.5f * u, k.main, k))
            g.drawText(Plate.cut(hears.ifEmpty { line.first }, small, wide - side), left + side, r.centerY() + 15 * u, small)
        } else {
            val large = min(if (tile) 40f else 50f, (h - 78) * 0.52f).coerceAtLeast(26f)
            val big = Plate.pen(Plate.bold, large * u, k.main, k)
            var y = r.top + (large + 6) * u
            if (n > 0) { g.drawText(num(n.toLong()), left, y, big); y += 18 * u; g.drawText(Plate.cut(about, Plate.pen(Plate.half, 15 * u, k.main, k), wide), left, y, Plate.pen(Plate.half, 15 * u, k.main, k)) }
            else { val m = Plate.pen(Plate.bold, 24 * u, k.main, k); y = r.top + 36 * u; g.drawText(Plate.cut(about, m, wide), left, y, m) }
            // The words at the bottom, left of the hug.
            val room = hx - drop - 8 * u - left
            val t = Plate.pen(Plate.bold, 15 * u, k.hot, k)
            val l = android.text.StaticLayout.Builder.obtain(line.first, 0, line.first.length, t, room.toInt().coerceAtLeast(1)).setMaxLines(if (h > 190) 3 else if (h > 150) 2 else 1).setEllipsize(android.text.TextUtils.TruncateAt.END).setIncludePad(false).build()
            val end = r.bottom - 14 * u - if (hears.isNotEmpty() && !tile) 18 * u else 0f
            if (end - l.height > y + 2 * u) { g.save(); g.translate(left, end - l.height); l.draw(g); g.restore() }
            if (hears.isNotEmpty() && !tile) g.drawText(Plate.cut(hears, small, room), left, r.bottom - 15 * u, small)
        }
        Plate.drop(g, hx, hy, drop, u, f.light, 0xFFFF6F9C.toInt())
        p.color = Color.WHITE
        g.drawPath(love(hx, hy + drop * 0.05f, drop * 1.02f), p)
        val v = RemoteViews(app.packageName, R.layout.widget_two)
        v.setImageViewBitmap(R.id.plate, b)
        v.setContentDescription(R.id.widget, if (n > 0) "$n $about" else about)
        val z = app.resources.displayMetrics.density / u
        v.setViewPadding(R.id.hug_at, ((hx - drop) * z).toInt(), ((hy - drop) * z).toInt(), ((w * u - hx - drop) * z).toInt(), ((h * u - hy - drop) * z).toInt())
        v.setContentDescription(R.id.hug, "Send $who a hug")
        v.setOnClickPendingIntent(R.id.hug, PendingIntent.getBroadcast(app, 41, Intent(app, Widget::class.java).setAction(Widget.OURS + "love"), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
        v.setOnClickPendingIntent(R.id.widget, Widget.open(6, ""))
        return v
    }

    /* ---------------- putting them there ---------------- */

    private var wasPicks = ""
    private var wasTwo = ""
    private var two: Boolean? = null
    suspend fun covers(all: List<Pick>, most: Int) = all.take(most).map { p -> p.cover?.let { withTimeoutOrNull(2500) { runCatching { Files.coverBitmap(it) }.getOrNull() } }?.let { Bitmap.createScaledBitmap(it, 300, 300, true) } }
    /** Who it is, how many days, the words, and what they're hearing. */
    fun together(c: Known): Pair<Pair<String, Int>, Pair<Pair<String, String>, String>>? {
        val o = Widget.other(c) ?: return null
        val g = c.gift ?: c.gifts[o.id]
        val name = (c.gifts[o.id]?.nick?.ifEmpty { null } ?: o.name).substringBefore(' ')
        val song = o.now?.takeIf { it.on && System.currentTimeMillis() - it.at < 15 * 60_000 }?.let { c.song[it.song]?.title }
        return (name to daysSince(g?.since.orEmpty())) to ((Widget.moment ?: if (c.gift != null) Widget.hello(c) else ("You and only youuu \u2661" to FACES["cute"]!!.first)) to (if (song != null) "$name hears $song" else ""))
    }
    /** (On the screen's thread; what takes time is done beside it.) */
    fun update(all: Boolean = false) {
        val m = AppWidgetManager.getInstance(app) ?: return
        val c = Cloud.now
        Dancing.update(m, c, all)
        if (!c.loaded || c.phase != Phase.In) return
        if (two != both(c)) { two = both(c); runCatching { app.packageManager.setComponentEnabledSetting(ComponentName(app, TwoWidget::class.java), if (two == true) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DEFAULT, PackageManager.DONT_KILL_APP) } }
        fun ids(k: Class<*>) = runCatching { m.getAppWidgetIds(ComponentName(app, k)) }.getOrNull()?.associateWith { Widget.size(m, it) }.orEmpty()
        val picks = ids(PicksWidget::class.java)
        val pair = if (two == true) ids(TwoWidget::class.java) else emptyMap()
        if (picks.isEmpty() && pair.isEmpty()) return
        val d = Deck.state.value
        val s = d.song?.let { c.song[it] } ?: Widget.last()
        val look = "${Widget.color(c)} ${Widget.thick()} ${s?.id} ${s?.color}"
        work.launch(Widget.lane) {
            if (picks.isNotEmpty()) runCatching {
                val l = picks(c)
                val on = if (!d.on) null else l.firstOrNull { it.key == "s${d.song}" }?.key ?: l.firstOrNull { it.title == d.from }?.key
                val hello = Widget.hello(c)
                val key = "$picks $look $hello $on ${l.map { "${it.key} ${it.title} ${it.cover}" }}"
                if (!all && key == wasPicks) return@runCatching
                wasPicks = key
                val f = Widget.face(c, s, Widget.picture(s), on = d.on)
                val arts = covers(l, 10)
                for ((id, z) in picks) m.updateAppWidget(id, makePicks(c, f, l, arts, z.first, z.second, hello, on))
                // (Some are still coming from the cloud.)
                if (l.indices.any { it < arts.size && arts[it] == null && l[it].cover != null }) { wasPicks = ""; main.postDelayed({ update() }, 9000) }
            }.onFailure { android.util.Log.w("NortchMusic", it) }
            if (pair.isNotEmpty()) runCatching {
                val t = together(c) ?: return@runCatching
                val key = "$pair $look $t"
                if (!all && key == wasTwo) return@runCatching
                wasTwo = key
                val f = Widget.face(c, s, Widget.picture(s), on = d.on)
                for ((id, z) in pair) m.updateAppWidget(id, makeTwo(c, f, z.first, z.second, t.first.first, t.first.second, t.second.first, t.second.second))
            }.onFailure { android.util.Log.w("NortchMusic", it) }
        }
    }
}
