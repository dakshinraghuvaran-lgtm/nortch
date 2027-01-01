package com.nortch.music.ui

import android.graphics.BitmapShader
import android.graphics.Matrix as AMatrix
import android.graphics.Paint as APaint
import android.graphics.Shader
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageBitmapConfig
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.PaintingStyle
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.graphics.vector.toPath
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.LayoutAwareModifierNode
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.SemanticsModifierNode
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.node.invalidateSemantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import com.nortch.music.Lettered
import com.nortch.music.cloud.Files
import com.nortch.music.cloud.Song
import com.nortch.music.cloud.Fine
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

// Pictures and icons, as light as they can be: lists are full of them, and an old phone has to keep up.
// Each is one piece that looks after itself. A picture that arrives doesn't build anything again.

/* ---------------- covers ---------------- */

private val dark = Brush.linearGradient(listOf(Color(0xFF2B2833), Color(0xFF1A181F)))
private val light = Brush.linearGradient(listOf(Color(0x40FFFFFF), Color(0x1FFFFFFF)))

/** What stands there instead of a picture: a name, and who it's by. */
@Immutable data class Word(val name: String, val who: String = "", val color: Int = Lettered.shade(name))
private fun word(s: Song?) = s?.takeIf { it.cover == null }?.let { Word(it.title, it.artist, it.color) }

/** A song's cover; its name, when it has none. [big]: as sharp as this place needs it, not as small as in lists. */
@Composable fun Cover(s: Song?, m: Modifier = Modifier, big: Boolean = false, shape: Shape = RoundedCornerShape(6.dp)) = Spacer(m.then(PicElement(listOf(s?.cover), big, shape, theme.top == null, word(s))))
@Composable fun Cover(path: String?, m: Modifier = Modifier, big: Boolean = false, shape: Shape = RoundedCornerShape(6.dp), name: String = "") = Spacer(m.then(PicElement(listOf(path), big, shape, theme.top == null, if (path == null && name.isNotEmpty()) Word(name) else null)))
@Composable fun TextCover(w: Word, m: Modifier = Modifier, shape: Shape = RoundedCornerShape(6.dp)) = Spacer(m.then(PicElement(listOf(null), false, shape, theme.top == null, w)))

/** Four covers in one (playlists), or one; without any, its [name]. */
@Composable fun Mosaic(songs: List<Song>, m: Modifier = Modifier, shape: Shape = RoundedCornerShape(6.dp), big: Boolean = false, name: String = "") {
    val c = remember(songs) { songs.asSequence().mapNotNull { it.cover }.distinct().take(4).toList().let { if (it.size < 4) listOf(it.firstOrNull()) else it } }
    Spacer(m.then(PicElement(c, big, shape, theme.top == null, if (c[0] != null) null else if (name.isNotEmpty()) Word(name) else word(songs.firstOrNull()))).then(if (c.size == 4) Modifier.aspectRatio(1f) else Modifier))
}

private data class PicElement(val paths: List<String?>, val big: Boolean, val shape: Shape, val dark: Boolean, val word: Word?) : ModifierNodeElement<PicNode>() {
    override fun create() = PicNode(paths, big, shape, dark, word)
    override fun update(node: PicNode) = node.put(paths, big, shape, dark, word)
}
private class PicNode(private var paths: List<String?>, private var big: Boolean, private var shape: Shape, private var night: Boolean, private var word: Word?) : Modifier.Node(), DrawModifierNode, LayoutAwareModifierNode {
    override val shouldAutoInvalidate get() = false
    private class One(val pic: ImageBitmap) { val paint = APaint(APaint.ANTI_ALIAS_FLAG or APaint.FILTER_BITMAP_FLAG or APaint.DITHER_FLAG).apply { shader = BitmapShader(pic.asAndroidBitmap(), Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }; var at: Any? = null }
    private var pics = arrayOfNulls<One>(paths.size)
    private var jobs: Job? = null
    private var size = IntSize.Zero
    private var fine: Fine? = null
    /** Comes in softly when it wasn't there at first. */
    private val shown = Animatable(1f)

    private var ground: Brush? = null
    private fun ground(w: Word) = ground ?: Lettered.colors(w.color).let { Brush.linearGradient(listOf(Color(it[0]), Color(it[1]))) }.also { ground = it }

    fun put(p: List<String?>, b: Boolean, s: Shape, n: Boolean, w: Word?) {
        if (w != word) { word = w; ground = null }
        if (p != paths || b != big) { val same = p == paths; paths = p; big = b; if (!same) pics = arrayOfNulls(p.size); fine = null; load() }
        shape = s; night = n
        invalidateDraw()
    }
    override fun onRemeasured(size: IntSize) { if (this.size != size) { this.size = size; load() } }
    override fun onAttach() = load()
    override fun onDetach() { jobs = null; pics = arrayOfNulls(paths.size); fine = null }

    private fun load() {
        if (!isAttached || size == IntSize.Zero) return
        val px = max(size.width, size.height) / (if (paths.size > 1) 2 else 1)
        val want = if (!big) Fine.Small else Files.fine(px)
        if (fine == want) return
        fine = want
        jobs?.cancel()
        // What's in memory is there at once; else what's there in another size, until the right one is.
        var missing = false
        paths.forEachIndexed { i, p ->
            val now = Files.coverNow(p, want)
            if (now != null) pics[i] = One(now) else if (p != null) { missing = true; if (pics[i] == null) Fine.entries.firstNotNullOfOrNull { Files.coverNow(p, it) }?.let { pics[i] = One(it) } }
        }
        invalidateDraw()
        if (!missing) return
        jobs = coroutineScope.launch {
            paths.forEachIndexed { i, p ->
                if (p != null && Files.coverNow(p, want).let { it == null || it !== pics[i]?.pic }) launch {
                    val b = Files.cover(p, want) ?: return@launch
                    val first = pics.all { it == null }
                    pics[i] = One(b)
                    if (first && !still) { shown.snapTo(0f); launch { shown.animateTo(1f, tween(160)) } }
                    invalidateDraw()
                }
            }
        }
    }

    override fun ContentDrawScope.draw() {
        val o = shape.createOutline(size, layoutDirection, this)
        val a = shown.value
        if (a < 1f || pics.any { it == null }) {
            val w = word
            drawOutline(o, if (w != null) ground(w) else if (night) dark else light)
            if (w != null) Lettered.letters(drawContext.canvas.nativeCanvas, w.name, w.who, size.width, size.height, o !is Outline.Rectangle && (shape === CircleShape || shape === HEARTLY), density)
            else if (paths.size == 1 && paths[0] == null) { val e = size.minDimension * 0.38f; stamp(Icons.Rounded.MusicNote, Color(0x3DFFFFFF), Offset((size.width - e) / 2, (size.height - e) / 2), e) }
        }
        if (a <= 0f) return
        if (paths.size == 1) pics[0]?.let { fill(it, o, Offset.Zero, size, a) }
        else {
            // (Four: cut once around all of them.)
            val c = drawContext.canvas
            c.save()
            clip(c, o)
            val h = Size(size.width / 2, size.height / 2)
            pics.forEachIndexed { i, x -> if (x != null) { val at = Offset(if (i % 2 == 0) 0f else h.width, if (i < 2) 0f else h.height); fill(x, Outline.Rectangle(androidx.compose.ui.geometry.Rect(at, h)), at, h, a) } }
            c.restore()
        }
        drawContent()
    }
    private fun clip(c: Canvas, o: Outline) = when (o) {
        is Outline.Rectangle -> c.clipRect(o.rect)
        is Outline.Rounded -> c.clipPath(androidx.compose.ui.graphics.Path().apply { addRoundRect(o.roundRect) })
        is Outline.Generic -> c.clipPath(o.path)
    }
    /** The picture itself has the shape: nothing has to be cut out, and no layer is needed. */
    private fun DrawScope.fill(x: One, o: Outline, at: Offset, s: Size, a: Float) {
        val key = Triple(at, s, x.pic)
        if (x.at != key) {
            val k = max(s.width / x.pic.width, s.height / x.pic.height)
            x.paint.shader.setLocalMatrix(AMatrix().apply { setScale(k, k); postTranslate(at.x + (s.width - x.pic.width * k) / 2, at.y + (s.height - x.pic.height * k) / 2) })
            // (Set again, or older Androids go on with the old place.)
            x.paint.shader = x.paint.shader
            x.at = key
        }
        x.paint.alpha = (a * 255).roundToInt().coerceIn(0, 255)
        val c = drawContext.canvas.nativeCanvas
        when (o) {
            is Outline.Rectangle -> c.drawRect(o.rect.left, o.rect.top, o.rect.right, o.rect.bottom, x.paint)
            is Outline.Rounded -> o.roundRect.let { r -> c.drawRoundRect(r.left, r.top, r.right, r.bottom, r.topLeftCornerRadius.x, r.topLeftCornerRadius.y, x.paint) }
            is Outline.Generic -> c.drawPath(o.path.asAndroidPath(), x.paint)
        }
    }
}

/* ---------------- icons ---------------- */

/** An icon. Each one is drawn once in the size it's needed, and from then on only stamped, in any color. */
@Composable fun Icon(v: ImageVector, label: String?, m: Modifier = Modifier, tint: Color = LocalContentColor.current) = Spacer(m.then(IconElement(v, label, tint)))

private data class IconElement(val v: ImageVector, val label: String?, val tint: Color) : ModifierNodeElement<IconNode>() {
    override fun create() = IconNode(v, label, tint)
    override fun update(node: IconNode) { val l = node.label != label; node.v = v; node.label = label; node.tint = tint; node.invalidateDraw(); if (l) node.invalidateSemantics() }
}
private class IconNode(var v: ImageVector, var label: String?, var tint: Color) : Modifier.Node(), DrawModifierNode, LayoutModifierNode, SemanticsModifierNode {
    override val shouldAutoInvalidate get() = false
    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints) = constraints.run { val p = measurable.measure(Constraints.fixed(constrainWidth(v.defaultWidth.roundToPx()), constrainHeight(v.defaultHeight.roundToPx()))); layout(p.width, p.height) { p.place(0, 0) } }
    override fun ContentDrawScope.draw() { val e = size.minDimension; stamp(v, tint, Offset((size.width - e) / 2, (size.height - e) / 2), e) }
    override fun SemanticsPropertyReceiver.applySemantics() { label?.let { contentDescription = it; role = Role.Image } }
}

private val stamps = HashMap<Pair<ImageVector, Int>, android.graphics.Bitmap>()
private val ink = APaint(APaint.FILTER_BITMAP_FLAG)
/** [v] at [at], [edge] px wide and high. */
fun DrawScope.stamp(v: ImageVector, tint: Color, at: Offset, edge: Float) {
    val n = edge.roundToInt()
    if (n < 1) return
    val b = stamps.getOrPut(v to n) { cut(v, n) }
    ink.color = tint.toArgb()
    // (On whole pixels it stays sharp.)
    drawContext.canvas.nativeCanvas.drawBitmap(b, at.x.roundToInt().toFloat(), at.y.roundToInt().toFloat(), ink)
}
private fun cut(v: ImageVector, n: Int): android.graphics.Bitmap {
    val im = ImageBitmap(n, n, ImageBitmapConfig.Alpha8)
    val c = Canvas(im)
    c.scale(n / v.viewportWidth, n / v.viewportHeight)
    val p = Paint()
    fun go(g: VectorGroup) {
        c.save()
        if (g.rotation != 0f || g.scaleX != 1f || g.scaleY != 1f || g.translationX != 0f || g.translationY != 0f) c.concat(Matrix().apply { translate(g.translationX + g.pivotX, g.translationY + g.pivotY); rotateZ(g.rotation); scale(g.scaleX, g.scaleY); translate(-g.pivotX, -g.pivotY) })
        if (g.clipPathData.isNotEmpty()) c.clipPath(g.clipPathData.toPath())
        for (x in g) when (x) {
            is VectorGroup -> go(x)
            is VectorPath -> {
                val path = x.pathData.toPath().apply { fillType = x.pathFillType }
                p.isAntiAlias = true
                if (x.fill != null) { p.style = PaintingStyle.Fill; p.color = Color.Black.copy(alpha = x.fillAlpha * ((x.fill as? SolidColor)?.value?.alpha ?: 1f)); c.drawPath(path, p) }
                if (x.stroke != null && x.strokeLineWidth > 0f) { p.style = PaintingStyle.Stroke; p.strokeWidth = x.strokeLineWidth; p.strokeCap = x.strokeLineCap; p.strokeJoin = x.strokeLineJoin; p.strokeMiterLimit = x.strokeLineMiter; p.color = Color.Black.copy(alpha = x.strokeAlpha); c.drawPath(path, p) }
            }
        }
        c.restore()
    }
    go(v.root)
    return im.asAndroidBitmap().also { it.prepareToDraw() }
}
