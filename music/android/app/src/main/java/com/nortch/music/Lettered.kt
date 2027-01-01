package com.nortch.music

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.util.LruCache
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.ColorUtils
import com.nortch.music.cloud.Song
import kotlin.math.min

// A song without a picture: its name is the picture. In lists its first letters, large the whole name and who sings it.

object Lettered {
    private val bold: Typeface? by lazy { runCatching { ResourcesCompat.getFont(app, R.font.bricolage_700) }.getOrNull() }
    private val half: Typeface? by lazy { runCatching { ResourcesCompat.getFont(app, R.font.figtree_600) }.getOrNull() }
    private val shades = longArrayOf(0xFFB0452E, 0xFF2C7355, 0xFF5B46B0, 0xFF22689E, 0xFFA8376B, 0xFF94671A, 0xFF1F7078, 0xFF7C4391, 0xFF4B6B2A, 0xFF9C4A4A).map { it.toInt() }.toIntArray()
    /** Always the same color for the same name. */
    fun shade(name: String): Int = shades[Math.floorMod(name.trim().lowercase().hashCode(), shades.size)]

    private class Laid(val parts: List<Triple<StaticLayout, Float, Float>>)
    private val laid = LruCache<String, Laid>(80)

    /** From the lighter to the darker corner; white letters can be read on both. */
    fun colors(tint: Int): IntArray {
        var c = tint or 0xFF000000.toInt()
        while (ColorUtils.calculateLuminance(c) > 0.17) c = ColorUtils.blendARGB(c, Color.BLACK, 0.07f)
        return intArrayOf(ColorUtils.blendARGB(c, Color.WHITE, 0.07f), ColorUtils.blendARGB(c, Color.BLACK, 0.42f))
    }
    private fun lay(t: String, p: TextPaint, w: Int, lines: Int, mid: Boolean) =
        StaticLayout.Builder.obtain(t, 0, t.length, p, w.coerceAtLeast(1)).setAlignment(if (mid) Layout.Alignment.ALIGN_CENTER else Layout.Alignment.ALIGN_NORMAL).setIncludePad(false).setLineSpacing(0f, 0.98f).setMaxLines(lines).setEllipsize(TextUtils.TruncateAt.END).build()
    private fun pen(f: Typeface?, size: Float, alpha: Int = 255) = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply { typeface = f ?: Typeface.DEFAULT_BOLD; textSize = size; color = Color.argb(alpha, 255, 255, 255) }
    private val MARKS = setOf(Character.NON_SPACING_MARK, Character.COMBINING_SPACING_MARK, Character.ENCLOSING_MARK)
    /** The first letters of its first two words. (Letters that are written as several signs stay whole.) */
    internal fun first(name: String): String = name.split(' ', '-', '_', '.').filter { w -> w.any(Char::isLetterOrDigit) }.map { it.dropWhile { x -> !x.isLetterOrDigit() } }.take(2).joinToString("") { w ->
        // (Vowel signs belong to their letter. Counted here: Java and phones don't agree on it.)
        var n = Character.charCount(w.codePointAt(0))
        while (n < w.length) { val c = w.codePointAt(n); if (Character.getType(c).toByte() in MARKS || c == 0x200D || w.codePointBefore(n) == 0x200D) n += Character.charCount(c) else break }
        w.substring(0, n).uppercase()
    }.ifEmpty { "\u266A" }

    /** [round]: a circle or a heart, where the corners are missing. [u]: how many pixels a dp is. */
    private fun lay(title: String, who: String, w: Float, h: Float, round: Boolean, u: Float): Laid {
        val e = min(w, h)
        if (e < 64 * u) {
            val t = first(title)
            var z = e * 0.42f
            val p = pen(bold, z)
            while (p.measureText(t) > e * (if (round) 0.62f else 0.74f) && z > 4) { z *= 0.93f; p.textSize = z }
            val l = lay(t, p, w.toInt(), 1, true)
            return Laid(listOf(Triple(l, 0f, (h - l.height) / 2)))
        }
        val pad = e * if (round) 0.2f else 0.1f
        val wide = (w - 2 * pad).toInt()
        var z = e * (if (round) 0.15f else 0.185f)
        val p = pen(bold, z)
        // (As large as it can be without a word being cut in two.)
        fun fits(): Boolean = title.split(' ').all { p.measureText(it) <= wide } && lay(title, p, wide, 9, round).lineCount <= if (round) 3 else 4
        while (z > e * 0.075f && !fits()) { z *= 0.94f; p.textSize = z }
        val a = lay(title, p, wide, if (round) 3 else 4, round)
        // (On a record there's a hole in the middle: the name is above it, the singer below.)
        if (round && who.isNotEmpty()) {
            while (z > e * 0.075f && lay(title, p, wide, 9, true).height > e * 0.27f) { z *= 0.94f; p.textSize = z }
            val n = lay(title, p, wide, 2, true)
            return Laid(listOf(Triple(n, pad, h * 0.44f - n.height), Triple(lay(who, pen(half, (e * 0.07f).coerceAtLeast(7 * u), 190), wide, 1, true), pad, h * 0.58f)))
        }
        val b = if (who.isEmpty()) null else lay(who, pen(half, (e * 0.062f).coerceAtLeast(9 * u), 190), wide, 1, round)
        val gap = e * 0.035f
        val top = (h - a.height - (b?.let { it.height + gap } ?: 0f)) / 2
        return Laid(listOfNotNull(Triple(a, pad, top), b?.let { Triple(it, pad, top + a.height + gap) }))
    }
    /** Only the letters; whoever calls has the ground already. */
    fun letters(c: Canvas, title: String, who: String, w: Float, h: Float, round: Boolean, u: Float) {
        if (w < 2 || h < 2 || title.isBlank()) return
        val key = "$title|$who|${w.toInt()}|${h.toInt()}|$round"
        val l = laid.get(key) ?: lay(title.trim(), who, w, h, round, u).also { laid.put(key, it) }
        for ((t, x, y) in l.parts) { c.save(); c.translate(x, y); t.draw(c); c.restore() }
    }
    /** For where only pictures go: the notification, the lock screen and the widget. */
    fun picture(s: Song, edge: Int = 480): Bitmap {
        val b = Bitmap.createBitmap(edge, edge, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val (from, to) = colors(s.color).let { it[0] to it[1] }
        c.drawPaint(Paint().apply { shader = LinearGradient(0f, 0f, edge.toFloat(), edge.toFloat(), from, to, Shader.TileMode.CLAMP) })
        letters(c, s.title, s.artist, edge.toFloat(), edge.toFloat(), false, edge / 300f)
        return b
    }
}
