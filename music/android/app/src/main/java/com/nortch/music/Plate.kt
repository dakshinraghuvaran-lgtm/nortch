package com.nortch.music

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.ColorUtils
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min

// The widget's glass, drawn. (A home screen doesn't let an app blur what's behind its widget, so this is
// clear glass: what makes it look like glass is its edge, which catches the light, and what shines through.)

/** What's written on the glass, and in which color. */
internal class Inks(val main: Int, val soft: Int, /** Text faces. */ val hot: Int, /** Behind the letters, so they can be read on any picture. */ val shade: Int)

/** Where everything is on a widget of this size (in pixels). [u]: pixels in one dp. */
internal class Plan(val w: Int, val h: Int, val u: Float, /** The song has lines: they get more room than its name. */ val sung: Boolean, two: Boolean, /** The one where the lyrics have nearly all of it. */ words: Boolean = false) {
    private val wide = w / u
    private val high = h / u
    /** bar: one row; low: two small ones; card: two; page: three and more; tile: a small square; words: lyrics, large. */
    val kind = when { words && wide >= 190 && high >= 126 -> "words"; wide < 200 && high >= 100 -> "tile"; high < 98 -> "bar"; high < 156 -> "low"; high < 222 -> "card"; else -> "page" }
    /** Its name is one small line while it's sung. */
    val slim = kind == "bar" || kind == "low"
    val glass = RectF(3.5f * u, 2.5f * u, w - 3.5f * u, h - 5.5f * u)
    val round = min(if (kind == "bar" && glass.height() < 72 * u) 40 * u else 30 * u, glass.height() / 2)
    /** Which buttons, from the left. */
    val keys: List<String> = when {
        kind == "tile" -> listOf("play")
        kind == "words" -> if (wide < 270) listOf("play", "next") else listOf(if (two) "love" else "like", "play", "next")
        kind == "low" && wide < 300 -> listOf(if (two) "love" else "back", "play", "next")
        kind == "bar" -> if (wide < 250) listOf("play") else if (two && wide > 330) listOf("love", "play", "next") else listOf("play", "next")
        else -> listOf("like", "back", "play", "next", if (two) "love" else "words")
    }
    val row: RectF
    val cover: RectF
    /** The song's name and singer. */
    val name: RectF
    /** The line that's sung, or a hello. */
    val line: RectF
    val bar: RectF?
    val drop: Float
    init {
        val g = glass
        when (kind) {
            "tile" -> {
                cover = RectF(g)
                drop = 17 * u
                val b = RectF(g.left + 7 * u, g.bottom - 7 * u - 46 * u, g.right - 7 * u, g.bottom - 7 * u)
                row = RectF(b.right - 42 * u, b.top + 2 * u, b.right - 4 * u, b.bottom - 2 * u)
                name = RectF(b.left + 13 * u, b.top + 6 * u, row.left - 4 * u, b.bottom - 6 * u)
                line = RectF(g.left + 14 * u, g.top + 10 * u, g.right - 14 * u, g.top + 34 * u)
                bar = null
            }
            "bar" -> {
                val c = g.height() - 14 * u
                cover = RectF(g.left + 7 * u, g.top + 7 * u, g.left + 7 * u + c, g.top + 7 * u + c)
                drop = min(21 * u, g.height() / 2 - 7 * u)
                val k = (if (keys.size > 2) 38 else 43) * u
                row = RectF(g.right - 7 * u - k * keys.size, g.top, g.right - 7 * u, g.bottom)
                val mid = g.centerY()
                val half = min(if (sung) 25 * u else 21 * u, g.height() / 2 - 5 * u)
                name = RectF(cover.right + 11 * u, mid - half, row.left - 3 * u, if (sung) mid - half + 15 * u else mid)
                line = RectF(name.left, name.bottom + 0.5f * u, name.right, mid + half + 1.5f * u)
                bar = null
            }
            "words" -> {
                val c = 42 * u
                cover = RectF(g.left + 12 * u, g.bottom - 12 * u - c, g.left + 12 * u + c, g.bottom - 12 * u)
                drop = 19 * u
                row = RectF(g.right - 9 * u - 42 * u * keys.size, cover.top - 3 * u, g.right - 9 * u, cover.bottom + 3 * u)
                name = RectF(cover.right + 10 * u, cover.top + 2 * u, row.left - 2 * u, cover.bottom - 2 * u)
                line = RectF(g.left + 18 * u, g.top + 13 * u, g.right - 16 * u, cover.top - 9 * u)
                bar = null
            }
            "low" -> {
                val c = min(g.height() - 22 * u, g.width() * 0.3f)
                cover = RectF(g.left + 11 * u, g.centerY() - c / 2, g.left + 11 * u + c, g.centerY() + c / 2)
                val left = cover.right + 13 * u
                drop = 18.5f * u
                row = RectF(left - 9 * u, g.bottom - 43 * u, g.right - 7 * u, g.bottom - 4 * u)
                name = RectF(left, g.top + 9 * u, g.right - 14 * u, g.top + (if (sung) 25 else 31) * u)
                line = RectF(left, name.bottom + 1 * u, name.right, row.top)
                bar = null
            }
            else -> {
                val page = kind == "page"
                val pad = 16 * u
                val c = (if (page) 62 else min(58f, max(40f, high * 0.31f)).toInt()) * u
                cover = RectF(g.left + pad, g.top + pad - 3 * u, g.left + pad + c, g.top + pad - 3 * u + c)
                name = RectF(cover.right + 13 * u, cover.top + 2 * u, g.right - pad, cover.bottom - 2 * u)
                val k = if (page) 52 * u else 44 * u
                drop = if (page) 25 * u else 21 * u
                row = RectF(g.left + 10 * u, g.bottom - k - (if (page) 9 else 5) * u, g.right - 10 * u, g.bottom - (if (page) 9 else 5) * u)
                bar = if (page) RectF(g.left + pad + 2 * u, row.top - 27 * u, g.right - pad - 2 * u, row.top - 23 * u) else null
                line = RectF(g.left + pad + 2 * u, cover.bottom + (if (page) 12 else 5) * u, g.right - pad - 2 * u, (bar?.top ?: row.top) - (if (page) 12 else 1) * u)
            }
        }
    }
    fun key(i: Int): RectF { val k = row.width() / keys.size; return RectF(row.left + k * i, row.top, row.left + k * (i + 1), row.bottom) }
}

internal object Plate {
    val bold: Typeface? by lazy { runCatching { ResourcesCompat.getFont(app, R.font.bricolage_700) }.getOrNull() }
    val half: Typeface? by lazy { runCatching { ResourcesCompat.getFont(app, R.font.figtree_600) }.getOrNull() }
    val faces: Typeface? by lazy { runCatching { ResourcesCompat.getFont(app, R.font.faces) }.getOrNull() }

    /* ---------------- colors ---------------- */

    private fun hsl(c: Int, f: (FloatArray) -> Unit): Int { val x = FloatArray(3); ColorUtils.colorToHSL(c, x); f(x); return ColorUtils.HSLToColor(x) }
    /** As a color of glass: deep enough for white letters. */
    private fun deep(c: Int, l: Float) = hsl(c) { it[2] = it[2].coerceIn(l - 0.06f, l + 0.06f); it[1] = it[1].coerceAtMost(0.78f) }
    private fun bright(c: Int) = hsl(c) { it[2] = 0.78f; it[1] = it[1].coerceAtLeast(0.5f).coerceAtMost(1f) }
    private fun Int.a(a: Float) = ColorUtils.setAlphaComponent(this, (a * 255).toInt().coerceIn(0, 255))

    /** [tint]: null is clear. [light]: dark letters, for bright glass or a bright wallpaper. [hot]: the accent. */
    fun inks(light: Boolean, hot: Int) = if (light) Inks(0xFF17141C.toInt(), 0xB0221E2A.toInt(), deep(hot, 0.46f), 0x59FFFFFF) else Inks(Color.WHITE, 0xC4FFFFFF.toInt(), bright(hot), 0x66000000)

    /* ---------------- glass ---------------- */

    /** Light that falls on an edge from the upper left, and leaves at the lower right. */
    private fun rim(r: RectF, top: Float, low: Float, rest: Float): Shader {
        val n = 48
        val one = atan2(-r.height(), -r.width() * 0.72f)
        val two = atan2(r.height(), r.width() * 0.72f)
        val at = FloatArray(n + 1) { it / n.toFloat() }
        val c = IntArray(n + 1) { i ->
            val t = (at[i] * 2 * Math.PI).toFloat()
            fun near(x: Float, wide: Float): Float { var d = abs(t - x) % (2 * Math.PI).toFloat(); if (d > Math.PI) d = (2 * Math.PI).toFloat() - d; return exp(-(d / wide) * (d / wide)) }
            Color.WHITE.a((rest + top * near(one, 0.85f) + low * near(two, 0.7f)).coerceAtMost(1f))
        }
        return SweepGradient(r.centerX(), r.centerY(), c, at)
    }

    /**
     * A piece of glass. [tint]: its color, null for none. [thick]: 0 lets nearly everything through, 1 nearly
     * nothing. [light]: white glass.
     */
    fun glass(c: Canvas, r: RectF, round: Float, u: Float, tint: Int?, thick: Float, light: Boolean, shadow: Boolean = true, /** The cover, melted: its colors are in the glass. */ art: Bitmap? = null) {
        val shape = Path().apply { addRoundRect(r, round, round, Path.Direction.CW) }
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        if (shadow) {
            // (Only around it: under glass there's no shadow.)
            p.color = 0x46000000
            p.maskFilter = BlurMaskFilter(4.5f * u, BlurMaskFilter.Blur.NORMAL)
            val out = Path().apply { addRect(0f, 0f, c.width.toFloat(), c.height.toFloat(), Path.Direction.CW); op(shape, Path.Op.DIFFERENCE) }
            c.save(); c.clipPath(out); c.translate(0f, 1.6f * u); c.drawPath(shape, p); c.restore()
            p.maskFilter = null
            p.color = Color.BLACK
        }
        c.save()
        c.clipPath(shape)
        // The glass itself, darker where it's further from the light.
        val base = tint?.let { if (light) it else deep(it, 0.31f) } ?: if (light) Color.WHITE else 0xFF17151E.toInt()
        val a = 0.16f + 0.8f * thick
        p.shader = LinearGradient(0f, r.top, 0f, r.bottom, intArrayOf(ColorUtils.blendARGB(base, Color.WHITE, 0.2f).a(a * 0.86f), base.a(a), ColorUtils.blendARGB(base, Color.BLACK, if (light) 0.05f else 0.3f).a(min(1f, a * 1.06f))), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
        if (art != null) {
            val z = max(r.width() / art.width, r.height() / art.height) * 1.12f
            val q = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG).apply { alpha = ((0.5f + 0.5f * thick) * 255).toInt() }
            q.shader = android.graphics.BitmapShader(art, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { setLocalMatrix(Matrix().apply { setScale(z, z); postTranslate(r.centerX() - art.width * z / 2, r.centerY() - art.height * z / 2) }) }
            c.drawRect(r, q)
            // (So white letters can be read on all of it.)
            p.shader = LinearGradient(0f, r.top, 0f, r.bottom, Color.BLACK.a(0.1f), Color.BLACK.a(0.34f), Shader.TileMode.CLAMP)
        }
        c.drawRect(r, p)
        // A lamp up on the left, and the light that gathers below on the right.
        val far = max(r.width(), r.height())
        p.shader = RadialGradient(r.left + r.width() * 0.16f, r.top - r.height() * 0.18f, far * 0.62f, intArrayOf(Color.WHITE.a(if (light) 0.5f else 0.24f), Color.WHITE.a(if (light) 0.16f else 0.07f), Color.WHITE.a(0f)), floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(r, p)
        p.shader = RadialGradient(r.right - r.width() * 0.14f, r.bottom + r.height() * 0.2f, far * 0.5f, intArrayOf((tint?.let(::bright) ?: Color.WHITE).a(if (light) 0.3f else 0.3f), Color.WHITE.a(0f)), null, Shader.TileMode.CLAMP)
        c.drawRect(r, p)
        // Its edge is round: wide and soft inside, then a thin dark line, then the bright one.
        p.style = Paint.Style.STROKE
        p.shader = rim(r, 0.36f, 0.26f, 0.05f)
        p.strokeWidth = 9 * u
        p.maskFilter = BlurMaskFilter(5 * u, BlurMaskFilter.Blur.NORMAL)
        c.drawPath(shape, p)
        p.maskFilter = null
        p.shader = null
        p.color = Color.BLACK.a(if (light) 0.05f else 0.13f)
        p.strokeWidth = 4.4f * u
        c.drawPath(shape, p)
        p.color = Color.BLACK
        p.shader = rim(r, 0.78f, 0.58f, if (light) 0.4f else 0.16f)
        p.strokeWidth = 2.4f * u
        c.drawPath(shape, p)
        c.restore()
    }

    /** A drop of glass on the glass: what the play button sits on. */
    fun drop(c: Canvas, x: Float, y: Float, rad: Float, u: Float, light: Boolean, tint: Int? = null) {
        val r = RectF(x - rad, y - rad, x + rad, y + rad)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = Color.BLACK.a(0.16f)
        p.maskFilter = BlurMaskFilter(3.5f * u, BlurMaskFilter.Blur.NORMAL)
        c.drawCircle(x, y + 1.6f * u, rad * 0.97f, p)
        p.maskFilter = null
        p.color = Color.BLACK
        val w = if (light) 0.62f else 0.27f
        p.shader = LinearGradient(0f, r.top, 0f, r.bottom, (tint ?: Color.WHITE).a(if (tint != null) 0.92f else w), (tint ?: Color.WHITE).a(if (tint != null) 0.72f else w * 0.42f), Shader.TileMode.CLAMP)
        c.drawCircle(x, y, rad, p)
        p.shader = RadialGradient(x - rad * 0.35f, y - rad * 0.75f, rad * 1.15f, Color.WHITE.a(0.42f), Color.WHITE.a(0f), Shader.TileMode.CLAMP)
        c.drawCircle(x, y, rad, p)
        p.style = Paint.Style.STROKE
        p.strokeWidth = 1.3f * u
        p.shader = rim(r, 0.9f, 0.6f, 0.22f)
        c.drawCircle(x, y, rad - 0.65f * u, p)
    }

    /* ---------------- what's on it ---------------- */

    fun cover(c: Canvas, b: Bitmap?, r: RectF, round: Float, u: Float, hue: Int) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val shape = Path().apply { addRoundRect(r, round, round, Path.Direction.CW) }
        if (b != null) {
            // (Filled: a cover that isn't square loses its sides.)
            val z = max(r.width() / b.width, r.height() / b.height)
            p.shader = android.graphics.BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { setLocalMatrix(Matrix().apply { setScale(z, z); postTranslate(r.centerX() - b.width * z / 2, r.centerY() - b.height * z / 2) }) }
            c.drawPath(shape, p)
        } else {
            p.shader = LinearGradient(r.left, r.top, r.right, r.bottom, bright(hue).a(0.85f), deep(hue, 0.34f), Shader.TileMode.CLAMP)
            c.drawPath(shape, p)
            app.getDrawable(R.drawable.ic_note)?.mutate()?.run { val s = (min(r.width(), r.height()) * 0.24f).toInt(); setTint(Color.WHITE.a(0.9f)); setBounds(r.centerX().toInt() - s, r.centerY().toInt() - s, r.centerX().toInt() + s, r.centerY().toInt() + s); draw(c) }
        }
        p.style = Paint.Style.STROKE
        p.strokeWidth = 1 * u
        p.shader = rim(r, 0.5f, 0.28f, 0.1f)
        c.drawPath(shape, p)
    }

    fun pen(f: Typeface?, size: Float, color: Int, k: Inks) = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply { typeface = f ?: Typeface.DEFAULT_BOLD; textSize = size; this.color = color; setShadowLayer(size * 0.16f, 0f, size * 0.04f, k.shade) }
    fun cut(t: String, p: TextPaint, w: Float): String {
        if (p.measureText(t) <= w) return t
        val n = p.breakText(t, true, (w - p.measureText("\u2026")).coerceAtLeast(0f), null)
        return t.take(if (n > 0 && t[n - 1].isHighSurrogate()) n - 1 else n).trimEnd() + "\u2026"
    }

    /** Everything that stays while a song plays. */
    fun draw(x: Plan, s: Face): Bitmap {
        val out = Bitmap.createBitmap(x.w, x.h, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val u = x.u
        val k = s.inks
        if (x.kind == "tile") {
            glass(c, x.glass, x.round, u, s.tint, 0.5f, s.light)
            val r = RectF(x.glass).apply { inset(1.2f * u, 1.2f * u) }
            cover(c, s.cover, r, x.round - 1.2f * u, u, s.hue)
            // The name is on a smaller piece of glass, over the picture.
            val b = RectF(x.glass.left + 7 * u, x.row.top - 2 * u, x.glass.right - 7 * u, x.row.bottom + 2 * u)
            glass(c, b, 23 * u, u, s.tint ?: 0xFF17151E.toInt(), max(0.5f, s.thick), s.light, false)
        } else {
            glass(c, x.glass, x.round, u, s.tint, s.thick, s.light, art = s.art)
            val inner = if (x.kind == "bar") min(x.cover.height() / 2, x.round - 7 * u) else if (x.kind == "low") 20 * u else if (x.kind == "words") 15 * u else 17 * u
            cover(c, s.cover, x.cover, inner, u, s.hue)
        }
        // The name, and the singer where the line below isn't theirs.
        val n = x.name
        when (x.kind) {
            "bar", "low" -> {
                val p = if (x.sung) pen(half, 11.5f * u, k.soft, k) else pen(bold, 15.5f * u, k.main, k)
                c.drawText(cut(if (x.sung && s.artist.isNotEmpty()) "${s.title} \u00b7 ${s.artist}" else s.title, p, n.width()), n.left, n.bottom - (if (x.sung) 3.5f else 4.5f) * u, p)
            }
            "tile", "words" -> {
                val p = pen(bold, 13.5f * u, k.main, k); val q = pen(half, 11.5f * u, k.soft, k)
                c.drawText(cut(s.title, p, n.width()), n.left, n.centerY() - 1.5f * u, p); c.drawText(cut(s.artist, q, n.width()), n.left, n.centerY() + 13.5f * u, q)
            }
            else -> {
                val f = pen(faces, 15 * u, k.hot, k)
                val side = if (x.kind == "page") 0f else f.measureText(s.face) + 10 * u
                val p = pen(bold, (if (x.kind == "page") 20f else 18f) * u, k.main, k); val q = pen(half, 13.5f * u, k.soft, k)
                // (A long name takes two lines on a large one.)
                val two = x.kind == "page" && p.measureText(s.title) > n.width()
                if (two) {
                    val l = StaticLayout.Builder.obtain(s.title, 0, s.title.length, p, n.width().toInt()).setMaxLines(2).setEllipsize(TextUtils.TruncateAt.END).setIncludePad(false).setLineSpacing(0f, 0.92f).build()
                    c.save(); c.translate(n.left, n.centerY() - (l.height + 17 * u) / 2); l.draw(c); c.restore()
                    c.drawText(cut(s.artist, q, n.width()), n.left, n.centerY() + (l.height + 17 * u) / 2 - 2.5f * u, q)
                } else {
                    val y = n.centerY()
                    c.drawText(cut(s.title, p, n.width() - (if (p.measureText(s.title) > n.width() - side) 0f else side)), n.left, y - 1 * u, p)
                    c.drawText(cut(s.artist, q, n.width() - side), n.left, y + 17 * u, q)
                    if (side > 0 && p.measureText(s.title) <= n.width() - side) c.drawText(s.face, n.right - f.measureText(s.face), y + 6 * u, f)
                }
            }
        }
        x.keys.forEachIndexed { i, key ->
            val r = x.key(i)
            if (key == "play") drop(c, r.centerX(), r.centerY(), x.drop, u, s.light)
            if (key == "love") drop(c, r.centerX(), r.centerY(), x.drop * 0.84f, u, s.light, 0xFFFF6F9C.toInt())
        }
        x.bar?.let { b ->
            val q = pen(half, 11.5f * u, k.soft, k)
            val t = clock(s.ms)
            c.drawText(t, b.right - q.measureText(t), b.bottom + 16.5f * u, q)
        }
        return out
    }
    fun clock(ms: Long) = if (ms <= 0) "" else "%02d:%02d".format(java.util.Locale.ROOT, ms / 60_000, ms / 1000 % 60)

    /** A line as large as it fits, with what's smaller under it. [face]: a text face after it. */
    fun line(x: Plan, k: Inks, text: String, under: String = "", face: String = "", sung: Boolean = true): Bitmap {
        val u = x.u
        val w = x.line.width().toInt().coerceAtLeast(1)
        val h = x.line.height().toInt().coerceAtLeast(1)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        // (Room for the soft edge of the letters.)
        val room = (w - (4 * u).toInt()).coerceAtLeast(1)
        if (x.slim && !x.sung) {
            val p = pen(half, 13.5f * u, if (sung) k.main else k.soft, k)
            val f = pen(faces, 12.5f * u, k.hot, k)
            val side = if (face.isEmpty()) 0f else f.measureText(face) + 7 * u
            val t = cut(text, p, room - side)
            val y = h * 0.5f + 4.6f * u
            c.drawText(t, 0f, y, p)
            if (side > 0 && side < room * 0.8f) c.drawText(face, p.measureText(t) + 7 * u, y, f)
            return out
        }
        if (x.kind == "tile") return out
        val page = x.kind == "page" || x.kind == "words"
        // (Where the lyrics have nearly everything, as large as the room is.)
        val large = if (x.kind == "words") (h / u * 0.27f).coerceIn(24f, 40f) else if (page) 27f else if (x.slim) 16f else 20f
        val least = if (page) 15f else if (x.slim) 10.5f else 12.5f
        // (What comes next is only there while the line itself stays large.)
        var more = under.isNotEmpty() && !x.slim
        var size = large
        while (true) {
            val p = pen(bold, size * u, k.main, k)
            val q = pen(if (page) bold else half, max(size * 0.62f, 12f) * u, k.soft, k)
            fun lay(t: String, pen: TextPaint, most: Int) = StaticLayout.Builder.obtain(t, 0, t.length, pen, room).setMaxLines(most).setEllipsize(TextUtils.TruncateAt.END).setIncludePad(false)
                .setLineSpacing(0f, if (page) 1.02f else 0.96f).setBreakStrategy(Layout.BREAK_STRATEGY_BALANCED).build()
            val most = if (page) 4 else 2
            val a = lay(text, p, 9)
            val b = if (!more) null else lay(under, q, if (page) 2 else 1)
            val f = if (face.isEmpty()) null else pen(faces, size * 0.8f * u, k.hot, k)
            val gap = (if (page) 7 else 2) * u
            val last = (f?.let { it.fontMetrics.run { bottom - top } + gap * 0.3f } ?: 0f)
            val tall = a.height + last + (b?.let { it.height + gap } ?: 0f)
            val fits = tall <= h && a.lineCount <= most
            if (!fits && more && size <= large * 0.84f) { more = false; size = large; continue }
            if (fits || size <= least) {
                val l = if (a.lineCount > most) lay(text, p, max(1, min(most, (h / (p.fontMetrics.run { bottom - top })).toInt()))) else a
                var y = ((h - l.height - last - (if (b != null) b.height + gap else 0f)) / 2).coerceAtLeast(0f)
                c.save(); c.translate(0f, y); l.draw(c); c.restore()
                y += l.height
                if (f != null) { c.drawText(face, 0f, y + gap * 0.3f - f.fontMetrics.top, f); y += last }
                if (b != null) { c.save(); c.translate(0f, y + gap); b.draw(c); c.restore() }
                return out
            }
            size -= 0.5f
        }
    }
}

/** What's on the widget while a song is the same. */
internal class Face(
    val title: String, val artist: String, val ms: Long, val cover: Bitmap?, /** The accent: text faces and hearts. */ val hue: Int, val tint: Int?, val thick: Float, val light: Boolean,
    /** A text face, like (^-^). */ val face: String, /** A heart that's on. */ val heart: Int, /** The cover's colors, for glass made of them. */ val art: Bitmap? = null,
) { val inks = Plate.inks(light, hue) }
