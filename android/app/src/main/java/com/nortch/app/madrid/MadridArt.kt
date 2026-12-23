package com.nortch.app.madrid

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.core.content.res.ResourcesCompat
import com.nortch.app.R
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/*
 * The Real Madrid design: black and white like an old home shirt, stencil letters, and a gold
 * version. Everything here is drawn by Nortch itself — its own emblem, its own trophies — so it
 * is sharp at any size; the club's real badge is yours to add from your phone, and then it
 * takes the emblem's place everywhere.
 *
 * Plain android.graphics, drawn off the main thread into pictures the island just shows.
 */

/** The three lettering styles. */
object MadridType {
    @Volatile private var stencilFace: Typeface? = null
    @Volatile private var clockFace: Typeface? = null
    @Volatile private var fineFace: Typeface? = null

    private fun load(ctx: Context, id: Int): Typeface = try {
        ResourcesCompat.getFont(ctx, id)
    } catch (_: Throwable) {
        null
    } ?: Typeface.create(Typeface.SERIF, Typeface.BOLD)

    /** Shirt names and numbers. */
    fun stencil(ctx: Context) = stencilFace ?: load(ctx, R.font.stardos_stencil).also { stencilFace = it }

    /** The big clock. */
    fun clock(ctx: Context) = clockFace ?: load(ctx, R.font.abril_fatface).also { clockFace = it }

    /** Thin capitals, for the gold look. */
    fun fine(ctx: Context) = fineFace ?: load(ctx, R.font.cinzel).also { fineFace = it }
}

/** A card's colours: [paper] behind, [ink] on it. */
enum class Kit(val id: String, val label: String, val paper: Int, val paper2: Int, val ink: Int) {
    HOME("home", "White", 0xFFFFFFFF.toInt(), 0xFFF3F3F1.toInt(), 0xFF0A0A0A.toInt()),
    AWAY("away", "Black", 0xFF141414.toInt(), 0xFF050505.toInt(), 0xFFFFFFFF.toInt()),
    GOLD("gold", "Gold", 0xFFFBF3E2.toInt(), 0xFFEFDFC2.toInt(), 0xFFA87B2A.toInt());

    companion object {
        fun of(id: String?) = entries.firstOrNull { it.id == id } ?: HOME
    }
}

/** What Real Madrid has won (men's first team, to the end of 2025-26). */
data class Honour(/** Short: it goes beside its number on half a card. */ val name: String, val count: Int, val cup: Int)

val HONOURS = listOf(
    Honour("Champions", 15, 0),
    Honour("La Liga", 36, 1),
    Honour("Copa del Rey", 20, 2),
    Honour("Supercopa", 13, 3),
    Honour("Super Cup", 6, 4),
    Honour("World", 9, 5),
    Honour("UEFA Cup", 2, 6),
)

class MadridArt(private val ctx: Context, /** The club's real badge, if you've added it. */ private val badge: Bitmap? = null) {
    /** (A new one each time: several drawings may be made at once, on different threads.) */
    private fun fill(color: Int, alpha: Float = 1f): Paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        style = Paint.Style.FILL
        this.color = color
        this.alpha = ((color ushr 24) * alpha).toInt().coerceIn(0, 255)
    }

    private fun line(color: Int, w: Float, alpha: Float = 1f): Paint = fill(color, alpha).apply {
        style = Paint.Style.STROKE
        strokeWidth = w
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    /** The gold's own sheen, across [r]. */
    private fun ink(k: Kit, r: RectF): Paint {
        val q = fill(k.ink)
        if (k == Kit.GOLD) q.shader = goldSheen(r)
        return q
    }

    private fun goldSheen(r: RectF) = LinearGradient(
        r.left, r.top, r.right, r.bottom,
        intArrayOf(0xFF8A5F18.toInt(), 0xFFD9AE5B.toInt(), 0xFFA87B2A.toInt(), 0xFFE3BF74.toInt(), 0xFF8F651F.toInt()), floatArrayOf(0f, 0.28f, 0.5f, 0.72f, 1f), Shader.TileMode.CLAMP,
    )

    /* ---------------- the emblem ---------------- */

    /**
     * Nortch's own Madrid emblem: a crowned shield split down the middle, black and white with
     * the M changing colour as it crosses. [h] is its whole height, crown included. With your
     * own badge added, that is drawn instead.
     */
    fun emblem(c: Canvas, cx: Float, cy: Float, h: Float, ink: Int, paper: Int, alpha: Float = 1f, grey: Boolean = false, sheen: Shader? = null) {
        val b = badge
        if (b != null) {
            val k = h / max(b.width, b.height)
            val w2 = b.width * k / 2
            val h2 = b.height * k / 2
            val q = fill(0xFFFFFFFF.toInt(), alpha)
            if (grey) q.colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) })
            c.drawBitmap(b, null, RectF(cx - w2, cy - h2, cx + w2, cy + h2), q)
            return
        }
        val top = cy - h / 2
        val crownH = h * 0.24f
        val sh = h * 0.735f
        val sw = sh * 0.86f
        val r = RectF(cx - sw / 2, top + h - sh, cx + sw / 2, top + h)
        val save = if (alpha < 1f) c.saveLayerAlpha(RectF(cx - h, top - 2, cx + h, top + h + 2), (alpha * 255).toInt()) else c.save()
        val shape = shield(r)
        fun q(color: Int) = fill(color).apply { if (color == ink && sheen != null) shader = sheen }
        // The two halves.
        c.save()
        c.clipPath(shape)
        c.drawRect(r.left, r.top, cx, r.bottom, q(ink))
        c.drawRect(cx, r.top, r.right, r.bottom, q(paper))
        c.restore()
        val m = letterM(cx, r.top + sh * 0.43f, sw * 0.74f, sh * 0.44f)
        c.save()
        c.clipRect(r.left, r.top, cx, r.bottom)
        c.drawPath(m, q(paper))
        c.restore()
        c.save()
        c.clipRect(cx, r.top, r.right, r.bottom)
        c.drawPath(m, q(ink))
        c.restore()
        // A small star below the letter, changing colour the same way.
        val star = star(cx, r.top + sh * 0.79f, sw * 0.085f)
        c.save()
        c.clipRect(r.left, r.top, cx, r.bottom)
        c.drawPath(star, q(paper))
        c.restore()
        c.save()
        c.clipRect(cx, r.top, r.right, r.bottom)
        c.drawPath(star, q(ink))
        c.restore()
        c.drawPath(shape, line(ink, h * 0.026f).apply { if (sheen != null) shader = sheen })
        crown(c, cx, top, sw * 0.8f, crownH, q(ink))
        c.restoreToCount(save)
    }

    private fun shield(r: RectF): Path = Path().apply {
        val w = r.width()
        val h = r.height()
        fun x(t: Float) = r.left + w * t
        fun y(t: Float) = r.top + h * t
        moveTo(x(0f), y(0.02f))
        cubicTo(x(0.17f), y(0.06f), x(0.34f), y(0.05f), x(0.5f), y(0f))
        cubicTo(x(0.66f), y(0.05f), x(0.83f), y(0.06f), x(1f), y(0.02f))
        lineTo(x(1f), y(0.5f))
        cubicTo(x(1f), y(0.76f), x(0.76f), y(0.92f), x(0.5f), y(1f))
        cubicTo(x(0.24f), y(0.92f), x(0f), y(0.76f), x(0f), y(0.5f))
        close()
    }

    /** The M in the shirt's stencil letters, [w] wide, centred. */
    private fun letterM(cx: Float, cy: Float, w: Float, h: Float): Path {
        val path = Path()
        val q = Paint().apply {
            typeface = MadridType.stencil(ctx)
            textSize = 200f
        }
        q.getTextPath("M", 0, 1, 0f, 0f, path)
        val b = RectF()
        path.computeBounds(b, true)
        if (b.isEmpty) return path
        path.transform(Matrix().apply {
            postTranslate(-b.centerX(), -b.centerY())
            postScale(w / b.width(), h / b.height())
            postTranslate(cx, cy)
        })
        return path
    }

    fun star(cx: Float, cy: Float, r: Float): Path = Path().apply {
        for (k in 0 until 10) {
            val a = -PI / 2 + k * PI / 5
            val rr = if (k % 2 == 0) r else r * 0.42f
            val x = cx + (rr * cos(a)).toFloat()
            val y = cy + (rr * sin(a)).toFloat()
            if (k == 0) moveTo(x, y) else lineTo(x, y)
        }
        close()
    }

    /** A plain five-pointed crown. */
    private fun crown(c: Canvas, cx: Float, top: Float, w: Float, h: Float, q: Paint) {
        val l = cx - w / 2
        val base = top + h * 0.93f
        val band = h * 0.2f
        val ball = h * 0.095f
        // (The outer points lean out, the middle one stands tallest.)
        val xs = floatArrayOf(-0.56f, -0.29f, 0f, 0.29f, 0.56f)
        val ys = floatArrayOf(0.3f, 0.16f, 0.1f, 0.16f, 0.3f)
        val path = Path().apply {
            moveTo(l + w * 0.06f, base - band * 1.25f)
            for (k in 0 until 5) {
                lineTo(cx + w * xs[k], top + h * (ys[k] + 0.06f))
                if (k < 4) lineTo(cx + w * (xs[k] + xs[k + 1]) / 2f * 0.94f, base - band * 2.15f)
            }
            lineTo(l + w * 0.94f, base - band * 1.25f)
            close()
        }
        c.drawPath(path, q)
        c.drawRoundRect(RectF(l + w * 0.05f, base - band, l + w * 0.95f, base), band * 0.3f, band * 0.3f, q)
        for (k in 0 until 5) c.drawCircle(cx + w * xs[k], top + h * ys[k], ball, q)
    }

    /* ---------------- trophies ---------------- */

    /**
     * One of seven cups, drawn from its outline: pairs of (height, half its width), top to
     * bottom, turned as on a lathe, with its handles added.
     */
    fun trophy(c: Canvas, kind: Int, cx: Float, top: Float, h: Float, q: Paint) {
        fun turn(vararg v: Float) {
            val path = Path()
            val n = v.size / 2
            fun x(k: Int) = v[k * 2 + 1] * h
            fun y(k: Int) = top + v[k * 2] * h
            path.moveTo(cx - x(0), y(0))
            path.lineTo(cx + x(0), y(0))
            for (k in 1 until n) {
                val my = (y(k - 1) + y(k)) / 2
                path.cubicTo(cx + x(k - 1), my, cx + x(k), my, cx + x(k), y(k))
            }
            path.lineTo(cx - x(n - 1), y(n - 1))
            for (k in n - 2 downTo 0) {
                val my = (y(k + 1) + y(k)) / 2
                path.cubicTo(cx - x(k + 1), my, cx - x(k), my, cx - x(k), y(k))
            }
            path.close()
            c.drawPath(path, q)
        }
        fun bar(y0: Float, y1: Float, half: Float) = c.drawRect(cx - half * h, top + y0 * h, cx + half * h, top + y1 * h, q)
        fun handles(y0: Float, y1: Float, x0: Float, x1: Float, out: Float, w: Float) {
            val s = Paint(q).apply {
                style = Paint.Style.STROKE
                strokeWidth = w * h
                strokeCap = Paint.Cap.BUTT
            }
            for (side in intArrayOf(-1, 1)) c.drawPath(Path().apply {
                moveTo(cx + side * x0 * h, top + y0 * h)
                cubicTo(cx + side * (x0 + out) * h, top + (y0 - 0.04f) * h, cx + side * (x1 + out) * h, top + (y1 - 0.12f) * h, cx + side * x1 * h, top + y1 * h)
            }, s)
        }
        when (kind) {
            // The European one: a tall jug with two big handles.
            0 -> {
                handles(0.13f, 0.56f, 0.13f, 0.17f, 0.24f, 0.05f)
                turn(0.0f, 0.17f, 0.05f, 0.13f, 0.17f, 0.12f, 0.42f, 0.235f, 0.7f, 0.12f, 0.84f, 0.05f)
                bar(0.86f, 0.91f, 0.11f)
                bar(0.93f, 1f, 0.16f)
            }
            // The league: slim, with a lid and small ears.
            1 -> {
                handles(0.2f, 0.42f, 0.15f, 0.12f, 0.14f, 0.045f)
                turn(0.02f, 0.03f, 0.08f, 0.1f, 0.13f, 0.17f)
                turn(0.155f, 0.17f, 0.36f, 0.15f, 0.55f, 0.05f, 0.66f, 0.045f, 0.74f, 0.13f)
                bar(0.76f, 1f, 0.15f)
            }
            // The Spanish cup: a wide bowl.
            2 -> {
                handles(0.14f, 0.36f, 0.24f, 0.14f, 0.16f, 0.045f)
                turn(0.08f, 0.27f, 0.13f, 0.245f, 0.34f, 0.2f, 0.52f, 0.05f, 0.64f, 0.045f, 0.76f, 0.13f)
                bar(0.78f, 0.86f, 0.15f)
                bar(0.88f, 1f, 0.18f)
            }
            // The Spanish super cup: a goblet.
            3 -> {
                turn(0.06f, 0.2f, 0.26f, 0.2f, 0.46f, 0.1f, 0.58f, 0.04f, 0.76f, 0.045f, 0.88f, 0.15f)
                bar(0.9f, 1f, 0.17f)
                c.drawCircle(cx, top + 0.62f * h, 0.075f * h, q)
            }
            // The European super cup: a flared vase, one shoulder higher than the other.
            4 -> {
                c.drawPath(Path().apply {
                    moveTo(cx - 0.19f * h, top + 0.12f * h)
                    lineTo(cx + 0.21f * h, top)
                    cubicTo(cx + 0.2f * h, top + 0.3f * h, cx + 0.1f * h, top + 0.5f * h, cx + 0.07f * h, top + 0.86f * h)
                    lineTo(cx - 0.07f * h, top + 0.86f * h)
                    cubicTo(cx - 0.1f * h, top + 0.5f * h, cx - 0.17f * h, top + 0.34f * h, cx - 0.19f * h, top + 0.12f * h)
                    close()
                }, q)
                bar(0.88f, 1f, 0.15f)
            }
            // The world: a ball on a rising stem.
            5 -> {
                c.drawCircle(cx, top + 0.18f * h, 0.17f * h, q)
                turn(0.37f, 0.15f, 0.5f, 0.055f, 0.7f, 0.05f, 0.86f, 0.12f)
                bar(0.88f, 1f, 0.16f)
            }
            // The UEFA Cup: no handles, on a heavy foot.
            else -> {
                turn(0f, 0.18f, 0.06f, 0.155f, 0.3f, 0.165f, 0.55f, 0.1f, 0.74f, 0.085f)
                bar(0.76f, 1f, 0.17f)
            }
        }
    }

    /* ---------------- words ---------------- */

    /** [text] as big as it fits in [r] (one line), its capitals centred there. Returns the size used. */
    fun fit(c: Canvas, text: String, r: RectF, face: Typeface, q: Paint, spacing: Float = 0f, align: Paint.Align = Paint.Align.CENTER, most: Float = Float.MAX_VALUE): Float {
        if (text.isEmpty()) return 0f
        q.typeface = face
        q.letterSpacing = spacing
        q.textSize = 100f
        val b = android.graphics.Rect()
        // Capitals and figures only: the height of "H" sets the line, so words sit level.
        q.getTextBounds("H", 0, 1, b)
        val cap = b.height().coerceAtLeast(1)
        val w = q.measureText(text).coerceAtLeast(1f)
        val size = min(min(r.width() / w, r.height() / cap) * 100f, most)
        q.textSize = size
        q.textAlign = align
        val x = when (align) {
            Paint.Align.LEFT -> r.left
            Paint.Align.RIGHT -> r.right
            else -> r.centerX() + spacing * size / 2
        }
        c.drawText(text, x, r.centerY() + cap * size / 200f, q)
        return size
    }

    /** The size at which every one of [lines] fits in a box [w] × [lineH]. */
    private fun commonSize(lines: List<String>, w: Float, lineH: Float, face: Typeface): Float {
        val q = fill(0xFF000000.toInt())
        q.typeface = face
        q.textSize = 100f
        val b = android.graphics.Rect()
        q.getTextBounds("H", 0, 1, b)
        return lines.minOf { min(w / q.measureText(it).coerceAtLeast(1f), lineH / b.height().coerceAtLeast(1)) * 100f }
    }

    /* ---------------- cards ---------------- */

    /** The card itself. Everything on it is inside [r]. */
    fun card(c: Canvas, r: RectF, radius: Float, k: Kit) {
        val q = fill(k.paper)
        q.shader = LinearGradient(0f, r.top, 0f, r.bottom, k.paper, k.paper2, Shader.TileMode.CLAMP)
        c.drawRoundRect(r, radius, radius, q)
        if (k != Kit.HOME) {
            val w = max(1f, r.height() * 0.006f)
            val e = RectF(r).apply { inset(w / 2, w / 2) }
            c.drawRoundRect(e, radius, radius, line(if (k == Kit.GOLD) 0xFFC79A48.toInt() else 0xFFFFFFFF.toInt(), w, if (k == Kit.GOLD) 0.8f else 0.45f))
        }
    }

    /** A player's shirt from behind: the name over the number. */
    fun jersey(c: Canvas, r: RectF, name: String, number: String, k: Kit) {
        val u = r.height()
        val pad = min(r.width(), u) * 0.1f
        val face = MadridType.stencil(ctx)
        val n = name.trim().uppercase().ifEmpty { "MADRID" }
        val top = RectF(r.left + pad, r.top + u * 0.13f, r.right - pad, r.top + u * 0.265f)
        fit(c, n, top, face, ink(k, r))
        val big = RectF(r.left + pad, r.top + u * 0.36f, r.right - pad, r.top + u * 0.87f)
        fit(c, number.trim().ifEmpty { "10" }.take(3), big, face, ink(k, r))
    }

    /** What's been won, each cup over its number. */
    fun trophies(c: Canvas, r: RectF, k: Kit) {
        val list = HONOURS
        val u = r.height()
        val pad = r.width() * 0.055f
        val step = (r.width() - pad * 2) / list.size
        val face = MadridType.stencil(ctx)
        val cupH = min(u * 0.36f, step * 1.25f)
        val mid = r.top + u * 0.56f
        val size = commonSize(list.map { it.count.toString() }, step * 0.82f, u * 0.17f, face)
        list.forEachIndexed { i, h ->
            val cx = r.left + pad + step * (i + 0.5f)
            trophy(c, h.cup, cx, mid - u * 0.045f - cupH, cupH, ink(k, r))
            c.drawRect(cx - step * 0.38f, mid, cx + step * 0.38f, mid + max(1.5f, u * 0.011f), ink(k, r))
            fit(c, h.count.toString(), RectF(cx - step * 0.45f, mid + u * 0.09f, cx + step * 0.45f, mid + u * 0.26f), face, ink(k, r), most = size)
        }
    }

    /** Two words, as big as they go: "HALA / MADRID". */
    fun words(c: Canvas, r: RectF, lines: List<String>, k: Kit, withBadge: Boolean = false) {
        val face = MadridType.stencil(ctx)
        val u = r.height()
        val pad = r.width() * 0.08f
        val box = u * 0.76f / lines.size
        val size = commonSize(lines, r.width() - pad * 2, box * 0.8f, face)
        // Lines share one size and sit close together, in the middle.
        val q = ink(k, r)
        q.typeface = face
        q.textSize = size
        val b = android.graphics.Rect()
        q.getTextBounds("H", 0, 1, b)
        val cap = b.height().toFloat()
        val gap = cap * 0.28f
        val all = cap * lines.size + gap * (lines.size - 1)
        var y = r.centerY() - all / 2
        lines.forEachIndexed { i, t ->
            fit(c, t, RectF(r.left + pad, y, r.right - pad, y + cap), face, ink(k, r), align = if (withBadge) Paint.Align.LEFT else Paint.Align.CENTER, most = size)
            // The badge sits at the end of the short first line, if there's room.
            if (withBadge && i == 0) {
                q.typeface = face
                q.textSize = size
                val end = r.left + pad + q.measureText(t)
                val bh = min(cap * 1.12f, (r.right - pad - end) * 0.95f)
                if (bh > u * 0.12f) emblem(c, r.right - pad - bh * 0.42f, y + cap / 2, bh, k.ink, k.paper, sheen = if (k == Kit.GOLD) goldSheen(r) else null)
            }
            y += cap + gap
        }
    }

    /** The ground: its name, the badge, and the bowl from outside. */
    fun stadium(c: Canvas, r: RectF, k: Kit) {
        val face = MadridType.stencil(ctx)
        val u = r.height()
        val pad = r.width() * 0.065f
        val size = commonSize(listOf("SANTIAGO", "BERNABÉU"), r.width() * 0.6f, u * 0.17f, face)
        fit(c, "SANTIAGO", RectF(r.left + pad, r.top + u * 0.14f, r.left + pad + r.width() * 0.62f, r.top + u * 0.31f), face, ink(k, r), align = Paint.Align.LEFT, most = size)
        fit(c, "BERNABÉU", RectF(r.left + pad, r.top + u * 0.4f, r.left + pad + r.width() * 0.62f, r.top + u * 0.57f), face, ink(k, r), align = Paint.Align.LEFT, most = size)
        val eh = min(u * 0.46f, r.width() * 0.2f)
        emblem(c, r.right - pad - eh * 0.4f, r.top + u * 0.355f, eh, k.ink, k.paper, sheen = if (k == Kit.GOLD) goldSheen(r) else null)
        c.drawRect(r.left + pad, r.top + u * 0.665f, r.right - pad, r.top + u * 0.665f + max(1.5f, u * 0.012f), ink(k, r))
        fit(c, "REAL MADRID CF", RectF(r.left + pad, r.top + u * 0.75f, r.left + r.width() * 0.62f, r.top + u * 0.85f), face, ink(k, r), align = Paint.Align.LEFT)
        val bw = min(r.width() * 0.19f, u * 0.5f)
        bowl(c, RectF(r.right - pad - bw, r.top + u * 0.735f, r.right - pad, r.top + u * 0.735f + bw * 0.34f), k, r)
    }

    /** The stadium seen from above and to the side. */
    private fun bowl(c: Canvas, b: RectF, k: Kit, all: RectF) {
        val q = ink(k, all)
        val body = Path().apply {
            addOval(RectF(b.left, b.top + b.height() * 0.18f, b.right, b.bottom), Path.Direction.CW)
        }
        val roof = Path().apply { addOval(RectF(b.left, b.top, b.right, b.bottom - b.height() * 0.24f), Path.Direction.CW) }
        c.drawPath(body, q)
        c.drawPath(roof, fill(k.paper))
        val rim = RectF(b.left, b.top, b.right, b.bottom - b.height() * 0.24f)
        val w = b.height() * 0.09f
        rim.inset(w / 2, w / 2)
        c.drawOval(rim, ink(k, all).apply {
            style = Paint.Style.STROKE
            strokeWidth = w
        })
        val hole = RectF(rim).apply { inset(rim.width() * 0.2f, rim.height() * 0.28f) }
        c.drawOval(hole, ink(k, all))
    }

    /** The badge alone. */
    fun badge(c: Canvas, r: RectF, k: Kit) {
        val h = min(r.width(), r.height()) * 0.7f
        emblem(c, r.centerX(), r.centerY(), h, k.ink, k.paper, sheen = if (k == Kit.GOLD) goldSheen(r) else null)
    }

    /** A navy medal for the European Cups: the cup, and how many. */
    fun medal(c: Canvas, r: RectF, k: Kit) {
        val h = min(r.height(), r.width() * 1.18f) * 0.82f
        val w = h * 0.78f
        val o = RectF(r.centerX() - w / 2, r.centerY() - h / 2, r.centerX() + w / 2, r.centerY() + h / 2)
        val deep = if (k == Kit.GOLD) 0xFF7A561A.toInt() else 0xFF101A66.toInt()
        val lit = if (k == Kit.GOLD) 0xFFB88A35.toInt() else 0xFF2435A8.toInt()
        c.drawOval(o, fill(deep).apply { shader = RadialGradient(o.centerX(), o.top + h * 0.35f, h * 0.7f, lit, deep, Shader.TileMode.CLAMP) })
        c.drawOval(RectF(o).apply { inset(h * 0.03f, h * 0.03f) }, line(0xFFFFFFFF.toInt(), h * 0.012f, 0.9f))
        val white = fill(0xFFFFFFFF.toInt())
        fit(c, HONOURS[0].count.toString(), RectF(o.left, o.top + h * 0.12f, o.right, o.top + h * 0.25f), MadridType.stencil(ctx), white)
        trophy(c, 0, o.centerX(), o.top + h * 0.33f, h * 0.5f, fill(0xFFFFFFFF.toInt()))
    }

    /** Four squares, black and white in turn, like the shirt and its shorts. */
    fun checks(c: Canvas, r: RectF, radius: Float, k: Kit) {
        c.save()
        c.clipPath(Path().apply { addRoundRect(r, radius, radius, Path.Direction.CW) })
        val inverse = if (k == Kit.AWAY) Kit.HOME else Kit.AWAY
        fun cell(x: Int, y: Int): RectF {
            val w = r.width() / 2
            val h = r.height() / 2
            return RectF(r.left + x * w, r.top + y * h, r.left + (x + 1) * w, r.top + (y + 1) * h)
        }
        val a = cell(0, 0)
        val b = cell(1, 0)
        val d = cell(0, 1)
        val e = cell(1, 1)
        c.drawRect(r, fill(k.paper))
        c.drawRect(b, fill(if (k == Kit.GOLD) 0xFF9C7126.toInt() else inverse.paper))
        c.drawRect(d, fill(if (k == Kit.GOLD) 0xFF9C7126.toInt() else inverse.paper))
        val u = min(a.width(), a.height())
        val light = if (k == Kit.GOLD) 0xFFFBF3E2.toInt() else inverse.ink
        emblem(c, a.centerX(), a.centerY(), u * 0.66f, k.ink, k.paper)
        fit(c, "1902", RectF(b).apply { inset(b.width() * 0.17f, b.height() * 0.3f) }, MadridType.stencil(ctx), fill(light))
        trophy(c, 0, d.centerX(), d.centerY() - u * 0.3f, u * 0.6f, fill(light))
        fit(c, HONOURS[0].count.toString(), RectF(e).apply { inset(e.width() * 0.2f, e.height() * 0.24f) }, MadridType.stencil(ctx), fill(k.ink))
        c.restore()
    }

    /** The clock: the day over the time, in fat figures. */
    fun clock(c: Canvas, r: RectF, time: String, day: String, k: Kit, row: Boolean) {
        val u = r.height()
        val pad = r.width() * 0.07f
        val q = ink(k, r)
        val face = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        fit(c, day, RectF(r.left + pad, r.top + u * (if (row) 0.105f else 0.14f), r.right - pad, r.top + u * (if (row) 0.18f else 0.235f)), face, q)
        val t = RectF(r.left + pad, r.top + u * (if (row) 0.26f else 0.34f), r.right - pad, r.top + u * (if (row) 0.69f else 0.84f))
        fit(c, time, t, MadridType.clock(ctx), ink(k, r))
        if (row) {
            // Cup, badge, cup: a little row underneath.
            val y = r.top + u * 0.77f
            val h = u * 0.155f
            trophy(c, 0, r.centerX() - h * 2.3f, y, h, ink(k, r))
            emblem(c, r.centerX(), y + h / 2, h * 1.16f, k.ink, k.paper, sheen = if (k == Kit.GOLD) goldSheen(r) else null)
            trophy(c, 2, r.centerX() + h * 2.3f, y, h, ink(k, r))
        }
    }

    /** One of the cards by its name, on its paper. [opts]: "kit", "name", "number". */
    fun widget(c: Canvas, r: RectF, radius: Float, kind: String, opts: Map<String, String>, time: String = "", day: String = "") {
        val k = Kit.of(opts["kit"])
        if (kind == "m_checks") {
            checks(c, r, radius, k)
            return
        }
        card(c, r, radius, k)
        when (kind) {
            "m_jersey" -> jersey(c, r, opts["name"].orEmpty(), opts["number"].orEmpty(), k)
            "m_trophies" -> trophies(c, r, k)
            "m_hala" -> words(c, r, listOf("HALA", "MADRID"), k)
            "m_name" -> words(c, r, listOf("REAL", "MADRID"), k, withBadge = true)
            "m_stadium" -> stadium(c, r, k)
            "m_badge" -> badge(c, r, k)
            "m_medal" -> medal(c, r, k)
            "m_clock" -> clock(c, r, time, day, k, row = r.width() > r.height() * 1.4f)
        }
    }
}
