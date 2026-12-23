package com.nortch.app.madrid

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessTimeFilled
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Help
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SimCard
import androidx.compose.material.icons.rounded.StickyNote2
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Textsms
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorPath
import com.nortch.app.data.IconShapes
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/*
 * App icons in the kit: a white tile with a black drawing on it, for every app you have.
 *
 * The phone's own apps (Phone, Messages, Camera…) get clean drawings. Any other app's drawing
 * is worked out from the icon it brings: what stands out from its background becomes black,
 * the rest turns white, and it's centred at the same size as all the others.
 */
object KitIcons {
    /** The tile's look by icon theme: paper, its lower edge, drawing. */
    class Tile(val paper: Int, val paper2: Int, val ink: Int)

    val TILES = mapOf(
        "kit" to Tile(0xFFFFFFFF.toInt(), 0xFFEFEFED.toInt(), 0xFF080808.toInt()),
        "kitblack" to Tile(0xFF1B1B1C.toInt(), 0xFF060606.toInt(), 0xFFFFFFFF.toInt()),
        "kitgold" to Tile(0xFFFDF6E7.toInt(), 0xFFEEDDBD.toInt(), 0xFF9A6E22.toInt()),
        // (For a cream card: the same the other way round.)
        "kitbronze" to Tile(0xFFB88A35.toInt(), 0xFF8A611C.toInt(), 0xFFFDF6E7.toInt()),
    )

    fun paper(theme: String) = (TILES[theme] ?: TILES.getValue("kit")).paper

    /** How big a drawing is on its tile. */
    private const val GLYPH = 0.6f

    /* ---------------- the phone's own apps ---------------- */

    private class Rule(val words: Regex, val icon: () -> ImageVector)

    private val RULES = listOf(
        Rule(Regex("""dialer|incallui|\.phone$|android\.phone|\.contacts\.activities\.dial""")) { Icons.Rounded.Call },
        Rule(Regex("""\.mms|messaging|\.sms|\.messages$""")) { Icons.Rounded.Textsms },
        Rule(Regex("""contacts|\.people$""")) { Icons.Rounded.Person },
        Rule(Regex("""googlecamera|\.camera|camera\d?$|\.cam$""")) { Icons.Rounded.CameraAlt },
        Rule(Regex("""gallery|\.album|\.photoeditor|miui\.photos""")) { Icons.Rounded.Image },
        Rule(Regex("""android\.settings$|\.settings$""")) { Icons.Rounded.Settings },
        Rule(Regex("""deskclock|clockpackage|bbkclock|\.clock$|\.alarm""")) { Icons.Rounded.AccessTimeFilled },
        Rule(Regex("""calendar""")) { Icons.Rounded.CalendarMonth },
        Rule(Regex("""calculator|\.calc$""")) { Icons.Rounded.Calculate },
        Rule(Regex("""filemanager|fileexplorer|\.myfiles|documentsui|nbu\.files|\.files$""")) { Icons.Rounded.Folder },
        Rule(Regex("""weather""")) { Icons.Rounded.Cloud },
        Rule(Regex("""\.notes?$|\.memo|keep$|notepad|\.note\b""")) { Icons.Rounded.StickyNote2 },
        Rule(Regex("""soundrecorder|voicerecorder|\.recorder$|voicenote""")) { Icons.Rounded.GraphicEq },
        Rule(Regex("""android\.apps\.maps$""")) { Icons.Rounded.Place },
        Rule(Regex("""compass""")) { Icons.Rounded.Explore },
        Rule(Regex("""\.fmradio|\.fm$|\.radio$""")) { Icons.Rounded.Radio },
        Rule(Regex("""miui\.player|android\.music$|\.music$|bbkmusic|musicplayer""")) { Icons.Rounded.MusicNote },
        Rule(Regex("""miui\.videoplayer|\.video$|videoplayer|\.videos$""")) { Icons.Rounded.PlayCircle },
        Rule(Regex("""android\.browser|\.sbrowser|\.browser$|mi\.globalbrowser""")) { Icons.Rounded.Language },
        Rule(Regex("""android\.email|\.mail$|samsung\.android\.email""")) { Icons.Rounded.Email },
        Rule(Regex("""downloads""")) { Icons.Rounded.Download },
        Rule(Regex("""thememanager|\.themes?$|themestore|wallpaper""")) { Icons.Rounded.Palette },
        Rule(Regex("""securitycenter|iqoo\.secure|\.security$|\.safe$|phonemanager|\.guard|android\.lool""")) { Icons.Rounded.Security },
        Rule(Regex("""\.cleaner|cleanmaster""")) { Icons.Rounded.CleaningServices },
        Rule(Regex("""flashlight|torch""")) { Icons.Rounded.FlashlightOn },
        Rule(Regex("""\.scanner|barcode|qrcode""")) { Icons.Rounded.DocumentScanner },
        Rule(Regex("""android\.stk|simtoolkit""")) { Icons.Rounded.SimCard },
        Rule(Regex("""\.updater|systemupdate|\.ota""")) { Icons.Rounded.SystemUpdate },
        Rule(Regex("""\.mipicks|appstore|\.market$|galaxyapps|samsungapps""")) { Icons.Rounded.Storefront },
        Rule(Regex("""\.backup|\.cloud$|cloudservice""")) { Icons.Rounded.Backup },
        Rule(Regex("""peel|irremote|\.duokan|\.tv$""")) { Icons.Rounded.Tv },
        Rule(Regex("""userguide|\.tips$|\.help$|\.support$""")) { Icons.Rounded.Help },
        Rule(Regex("""phoneclone|\.mover|easymover|easyshare|shareme|midrop""")) { Icons.Rounded.PhoneAndroid },
        Rule(Regex("""screenrecorder""")) { Icons.Rounded.Videocam },
    )

    /** Shop brands that happen to match a rule draw from their own icon. */
    private val OWN = Regex("""whatsapp|telegram|facebook|instagram|snapchat|truecaller|spotify|jio|airtel|gaana|wynk|youtube|resso|netflix|amazon|flipkart|google\.android\.apps\.photos|android\.vending""")

    internal fun drawingFor(pkg: String, cls: String): ImageVector? {
        val p = pkg.lowercase()
        if (OWN.containsMatchIn(p)) return null
        // (Some phones have Phone and Contacts in one app, told apart by the activity.)
        if (cls.lowercase().let { it.contains("dialtacts") || it.contains("dialer") || it.contains("twelvekey") }) return Icons.Rounded.Call
        return RULES.firstOrNull { it.words.containsMatchIn(p) }?.icon?.invoke()
    }

    /* ---------------- drawing ---------------- */

    fun render(pkg: String, cls: String, d: Drawable, size: Int, shape: String, theme: String): Bitmap {
        val tile = TILES[theme] ?: TILES.getValue("kit")
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val path = IconShapes.path(if (shape == "system") "rounded" else shape, size.toFloat())
        if (path != null) c.clipPath(path)
        onTile(c, size.toFloat(), pkg, cls, d, tile, GLYPH)
        // (A clipped edge isn't smooth on older phones: draw a fine line over it.)
        if (path != null) c.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            // (A black tile lies on black cloth: its edge is what you see of it.)
            strokeWidth = max(1f, size * if (theme == "kitblack") 0.018f else 0.008f)
            color = if (theme == "kitblack") 0x66FFFFFF else 0x14000000
        })
        return out
    }

    private fun onTile(c: Canvas, s: Float, pkg: String, cls: String, d: Drawable, tile: Tile, part: Float) {
        c.drawPaint(Paint().apply { shader = LinearGradient(0f, 0f, 0f, s, tile.paper, tile.paper2, Shader.TileMode.CLAMP) })
        val own = drawingFor(pkg, cls)
        if (own != null) {
            vector(c, own, s, part, tile.ink)
            return
        }
        // Android 13's own one-colour version, when the app has one: made for exactly this.
        val mono = if (Build.VERSION.SDK_INT >= 33 && d is AdaptiveIconDrawable) d.monochrome else null
        val g = if (mono != null) fromMask(layer(mono)) else fromIcon(d)
        if (g == null) {
            // A photograph of an icon (some games): itself, in black and white.
            photo(c, d, s)
            return
        }
        g.draw(c, s, part, tile)
    }

    /** A drawing cut out of an icon: how much ink each dot has ([ink]) and how pale it is ([pale]). */
    internal class Glyph(val n: Int, val ink: FloatArray, val pale: FloatArray, val l: Int, val t: Int, val r: Int, val b: Int) {
        fun draw(c: Canvas, s: Float, part: Float, tile: Tile) {
            val px = IntArray(n * n)
            fun ch(sh: Int, k: Float) = (((tile.ink shr sh) and 255) * (1 - k) + ((tile.paper shr sh) and 255) * k).toInt()
            for (i in px.indices) {
                val a = (ink[i] * 255).toInt()
                if (a == 0) continue
                val k = pale[i]
                px[i] = (a shl 24) or (ch(16, k) shl 16) or (ch(8, k) shl 8) or ch(0, k)
            }
            val bmp = Bitmap.createBitmap(px, n, n, Bitmap.Config.ARGB_8888)
            val w = (r - l + 1).toFloat()
            val h = (b - t + 1).toFloat()
            // Wide or tall ones may be a little longer, so all look the same weight.
            val lean = max(w, h) / min(w, h)
            val k = s * part * min(1.16f, 1f + (lean - 1f) * 0.12f) / max(w, h)
            val m = Matrix().apply {
                postTranslate(-(l + w / 2), -(t + h / 2))
                postScale(k, k)
                postTranslate(s / 2, s / 2)
            }
            c.drawBitmap(bmp, m, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG))
        }
    }

    private const val N = 208

    /** The middle of an adaptive icon's layer (what shows of it), or a whole plain icon. */
    private fun layer(d: Drawable, whole: Boolean = false): IntArray {
        val b = Bitmap.createBitmap(N, N, Bitmap.Config.ARGB_8888)
        val inset = if (whole) 0 else -(N * 0.25f).toInt()
        d.mutate()
        d.setBounds(inset, inset, N - inset, N - inset)
        d.draw(Canvas(b))
        val px = IntArray(N * N)
        b.getPixels(px, 0, N, 0, 0, N, N)
        b.recycle()
        return px
    }

    private fun fromMask(px: IntArray) = bounded(FloatArray(px.size) { (px[it] ushr 24) / 255f }, FloatArray(px.size))

    internal fun fromIcon(d: Drawable): Glyph? {
        if (Build.VERSION.SDK_INT >= 26 && d is AdaptiveIconDrawable) {
            val back = d.background?.let { layer(it) } ?: IntArray(N * N)
            val front = d.foreground?.let { layer(it) } ?: IntArray(N * N)
            return cut(over(front, back), back, front)
        }
        return cutPlain(layer(d, whole = true))
    }

    private fun over(a: IntArray, b: IntArray) = IntArray(a.size) { i ->
        val f = a[i]
        val g = b[i]
        val fa = (f ushr 24) / 255f
        fun ch(sh: Int) = (((f shr sh) and 255) * fa + ((g shr sh) and 255) * (1 - fa)).toInt()
        (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }

    /** How white a dot is: its weakest colour. */
    private fun white(p: Int) = min((p shr 16) and 255, min((p shr 8) and 255, p and 255)) / 255f

    private fun lum(p: Int) = (0.2126f * ((p shr 16) and 255) + 0.7152f * ((p shr 8) and 255) + 0.0722f * (p and 255)) / 255f

    private fun far(a: Int, b: Int) = max(abs(((a shr 16) and 255) - ((b shr 16) and 255)), max(abs(((a shr 8) and 255) - ((b shr 8) and 255)), abs((a and 255) - (b and 255)))) / 255f

    private fun step(a: Float, b: Float, x: Float): Float {
        val t = ((x - a) / (b - a)).coerceIn(0f, 1f)
        return t * t * (3 - 2 * t)
    }

    /** An adaptive icon: what its front layer changes on the back layer. */
    private fun cut(all: IntArray, back: IntArray, front: IntArray): Glyph? {
        val covered = front.count { (it ushr 24) > 200 } / front.size.toFloat()
        // Everything is in the front layer (many apps do that): it has its own background.
        if (covered > 0.86f) return cutPlate(all, 0, 0, N - 1, N - 1, null)
        val ink = FloatArray(all.size) { i -> if ((front[i] ushr 24) < 10) 0f else step(0.15f, 0.4f, far(all[i], back[i])) }
        // Front and back nearly the same colour: go by the front layer's shape alone.
        val much = ink.sum() / ink.size
        if (much < 0.015f) return fromMask(front)
        return bounded(ink, shades(all, ink) { back[it] })
    }

    /** A plain picture: either a shape on nothing, or a full plate with a drawing on it. */
    private fun cutPlain(px: IntArray): Glyph? {
        var l = N; var t = N; var r = -1; var b = -1
        var full = 0
        for (y in 0 until N) for (x in 0 until N) if ((px[y * N + x] ushr 24) > 140) {
            full++
            if (x < l) l = x
            if (x > r) r = x
            if (y < t) t = y
            if (y > b) b = y
        }
        if (r < l) return null
        val area = (r - l + 1) * (b - t + 1)
        val plate = full / area.toFloat() > 0.86f && min(r - l, b - t) > N * 0.55f && (r - l + 1).toFloat() / (b - t + 1) in 0.8f..1.25f
        if (plate) return cutPlate(px, l, t, r, b, px)
        // Its own outline, with what differs inside it left white.
        val ink = FloatArray(px.size) { (px[it] ushr 24) / 255f }
        // (White parts inside a coloured shape stay white: a face's eyes, a letter.)
        val main = usual(px, ink)
        for (i in ink.indices) if (ink[i] > 0f && lum(px[i]) > 0.86f && lum(main) < 0.72f) ink[i] *= 1f - step(0.2f, 0.5f, far(px[i], main))
        return bounded(ink, shades(px, ink) { 0xFFFFFFFF.toInt() })
    }

    /** A plate: its colour is what lies along its edge; the drawing is what differs from it. Null if the edge is a picture itself. */
    private fun cutPlate(px: IntArray, l: Int, t: Int, r: Int, b: Int, alpha: IntArray?): Glyph? {
        val w = r - l
        val h = b - t
        // A ring a little inside the edge (its corners are round, and may have a rim).
        val ring = ArrayList<Int>(400)
        fun at(fx: Float, fy: Float) {
            val p = px[(t + (h * fy).toInt()).coerceIn(0, N - 1) * N + (l + (w * fx).toInt()).coerceIn(0, N - 1)]
            if ((p ushr 24) > 200) ring += p
        }
        for (k in 0..60) {
            val f = 0.18f + 0.64f * k / 60f
            at(f, 0.055f); at(f, 0.945f); at(0.055f, f); at(0.945f, f)
        }
        if (ring.size < 40) return null
        fun mid(sh: Int) = ring.map { (it shr sh) and 255 }.sorted()[ring.size / 2]
        // The background may run from one colour to another: guess it at every dot from the four sides.
        fun side(sel: (Int) -> Boolean): IntArray? {
            val s = ring.filterIndexed { i, _ -> sel(i % 4) }
            if (s.isEmpty()) return null
            return IntArray(3) { c -> s.map { (it shr (16 - 8 * c)) and 255 }.sorted()[s.size / 2] }
        }
        val whole = (0xFF shl 24) or (mid(16) shl 16) or (mid(8) shl 8) or mid(0)
        val same = ring.size >= 244
        val top = if (same) side { it == 0 } else null
        val low = if (same) side { it == 1 } else null
        fun back(i: Int): Int {
            if (top == null || low == null) return whole
            val f = ((i / N - t) / h.toFloat()).coerceIn(0f, 1f)
            fun ch(c: Int) = (top[c] * (1 - f) + low[c] * f).toInt()
            return (0xFF shl 24) or (ch(0) shl 16) or (ch(1) shl 8) or ch(2)
        }
        // How many of the edge's dots are really that colour?
        val off = ring.count { p -> min(far(p, whole), min(top?.let { far(p, rgb(it)) } ?: 1f, low?.let { far(p, rgb(it)) } ?: 1f)) > 0.17f } / ring.size.toFloat()
        val glare = ring.map { white(it) }.sorted()[ring.size / 2]
        if (off > 0.34f || (off > 0.1f && glare < 0.5f)) {
            // The background runs through several colours: if the drawing is white, it still stands out.
            if (glare > 0.62f) return null
            val mark = FloatArray(px.size) { i ->
                val x = i % N
                val y = i / N
                if (x < l + w * 0.07f || x > r - w * 0.07f || y < t + h * 0.07f || y > b - h * 0.07f || (px[i] ushr 24) < 200) 0f else step(0.72f, 0.92f, white(px[i]))
            }
            val much = mark.sum() / mark.size
            if (much in 0.025f..0.55f) return bounded(mark, FloatArray(px.size))
            if (off > 0.34f) return null
        }
        val m = max(1, (w * 0.045f).toInt())
        val ink = FloatArray(px.size) { i ->
            val x = i % N
            val y = i / N
            if (x < l + m || x > r - m || y < t + m || y > b - m) 0f
            else if (alpha != null && (alpha[i] ushr 24) < 200) 0f
            else step(0.17f, 0.42f, far(px[i], back(i)))
        }
        val much = ink.sum() / ink.size
        if (much < 0.012f || much > 0.8f) return null
        // Much of it right at the edge: that's the icon's own rim (a folder, a page), not a drawing on a tile.
        if (alpha != null) {
            var rim = 0f
            for (i in ink.indices) if (ink[i] > 0f) {
                val x = i % N
                val y = i / N
                if (x < l + m * 2 || x > r - m * 2 || y < t + m * 2 || y > b - m * 2) rim += ink[i]
            }
            if (rim > ink.sum() * 0.14f) return null
        }
        return bounded(ink, shades(px, ink) { back(it) })
    }

    private fun rgb(c: IntArray) = (0xFF shl 24) or (c[0] shl 16) or (c[1] shl 8) or c[2]

    /** The colour most of the drawing has. */
    private fun usual(px: IntArray, ink: FloatArray): Int {
        val seen = HashMap<Int, Int>()
        for (i in px.indices step 3) if (ink[i] > 0.9f) {
            val k = ((px[i] shr 20) and 15 shl 8) or ((px[i] shr 12) and 15 shl 4) or ((px[i] shr 4) and 15)
            seen[k] = (seen[k] ?: 0) + 1
        }
        val k = seen.maxByOrNull { it.value }?.key ?: return 0xFF000000.toInt()
        return (0xFF shl 24) or (((k shr 8) and 15) * 17 shl 16) or (((k shr 4) and 15) * 17 shl 8) or ((k and 15) * 17)
    }

    /**
     * Drawings in several colours keep their parts apart: the strongest against the background
     * is black, the weakest a middle grey. One-colour drawings are plain black.
     */
    private fun shades(px: IntArray, ink: FloatArray, back: (Int) -> Int): FloatArray {
        val pale = FloatArray(px.size)
        val seen = IntArray(64)
        var all = 0
        fun strong(i: Int) = abs(lum(px[i]) - lum(back(i)))
        for (i in px.indices step 2) if (ink[i] > 0.95f) {
            seen[(strong(i) * 63).toInt().coerceIn(0, 63)]++
            all++
        }
        if (all < 40) return pale
        fun part(f: Float): Float {
            var n = 0
            for (k in 0..63) {
                n += seen[k]
                if (n >= all * f) return k / 63f
            }
            return 1f
        }
        val lo = part(0.08f)
        val hi = part(0.9f)
        if (hi - lo < 0.2f) return pale
        // On a light background, white is the weakest, though it may be the drawing itself (a
        // ghost on yellow): then it's all black, or just its middle stays white if there's little of it.
        if (lum(back(px.size / 2)) > 0.55f && white(back(px.size / 2)) < 0.7f) {
            val whites = px.indices.count { ink[it] > 0.95f && white(px[it]) > 0.9f }
            if (whites > ink.count { it > 0.95f } * 0.5f) return pale
        }
        for (i in px.indices) if (ink[i] > 0f) pale[i] = (1f - ((strong(i) - lo) / (hi - lo)).coerceIn(0f, 1f)) * 0.5f
        return pale
    }

    /** Finds the drawing's edges (stray dots don't count). Null if there's hardly anything. */
    private fun bounded(ink: FloatArray, pale: FloatArray): Glyph? {
        val rows = IntArray(N)
        val cols = IntArray(N)
        for (y in 0 until N) for (x in 0 until N) if (ink[y * N + x] > 0.5f) {
            rows[y]++
            cols[x]++
        }
        val t = rows.indexOfFirst { it >= 2 }
        val b = rows.indexOfLast { it >= 2 }
        val l = cols.indexOfFirst { it >= 2 }
        val r = cols.indexOfLast { it >= 2 }
        if (t < 0 || l < 0 || b - t < N * 0.04f || r - l < N * 0.04f) return null
        return Glyph(N, ink, pale, l, t, r, b)
    }

    /** A Material drawing, by its shape's real edges. */
    private fun vector(c: Canvas, v: ImageVector, s: Float, part: Float, ink: Int) {
        val path = Path()
        fun walk(g: VectorGroup) {
            for (n in g) when (n) {
                is VectorPath -> path.addPath(PathParser().addPathNodes(n.pathData).toPath().asAndroidPath().apply {
                    fillType = if (n.pathFillType == androidx.compose.ui.graphics.PathFillType.EvenOdd) Path.FillType.EVEN_ODD else Path.FillType.WINDING
                })
                is VectorGroup -> walk(n)
            }
        }
        walk(v.root)
        val r = android.graphics.RectF()
        path.computeBounds(r, true)
        val k = s * part / max(r.width(), r.height())
        path.transform(Matrix().apply {
            postTranslate(-r.centerX(), -r.centerY())
            postScale(k, k)
            postTranslate(s / 2, s / 2)
        })
        c.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ink })
    }

    private fun photo(c: Canvas, d: Drawable, s: Float) {
        val n = s.toInt()
        val b = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888)
        val bc = Canvas(b)
        if (Build.VERSION.SDK_INT >= 26 && d is AdaptiveIconDrawable) {
            val inset = -(n * 0.25f).toInt()
            for (x in listOf(d.background, d.foreground)) x?.apply {
                setBounds(inset, inset, n - inset, n - inset)
                draw(bc)
            }
        } else {
            d.setBounds(0, 0, n, n)
            d.draw(bc)
        }
        c.drawBitmap(b, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG).apply {
            // Grey, with a little more contrast.
            val m = android.graphics.ColorMatrix().apply { setSaturation(0f) }
            m.postConcat(android.graphics.ColorMatrix(floatArrayOf(1.25f, 0f, 0f, 0f, -24f, 0f, 1.25f, 0f, 0f, -24f, 0f, 0f, 1.25f, 0f, -24f, 0f, 0f, 0f, 1f, 0f)))
            colorFilter = android.graphics.ColorMatrixColorFilter(m)
        })
    }
}
