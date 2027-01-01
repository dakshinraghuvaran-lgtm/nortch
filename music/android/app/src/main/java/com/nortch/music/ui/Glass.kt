package com.nortch.music.ui

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toIntSize
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nortch.music.Prefs
import kotlin.math.ceil
import kotlin.math.max

/**
 * What's behind the glass: the page as drawing orders, and the strip of it with glass over it once more, small
 * and soft. All glass on the page looks through that one.
 */
class Behind(val layer: GraphicsLayer, private val small: List<GraphicsLayer>) {
    /** Where the page is; what's on it is measured from here (the page may be pushed back a little as a whole). */
    var place: LayoutCoordinates? = null
    val soft get() = small.last()
    /** The soft picture is this many times smaller. */
    var step = 8f
        private set
    /** The strip begins here (px from the top of the page). Above it there's no glass, so nothing has to be made soft. */
    var from by mutableFloatStateOf(Float.MAX_VALUE)
        private set
    private val pieces = HashMap<Any, Float>()
    fun piece(who: Any, top: Float?, grain: Float) {
        if (top == null) pieces.remove(who) else pieces[who] = top
        // (In steps, so a piece that moves doesn't ask for a new strip each time.)
        val t = pieces.values.minOrNull()
        from = if (t == null) Float.MAX_VALUE else (kotlin.math.floor(t / grain - 0.5f) * grain).coerceAtLeast(0f)
    }
    fun rect(c: LayoutCoordinates): Rect? = place?.takeIf { it.isAttached && c.isAttached }?.localBoundingBoxOf(c, false)

    fun soften(on: DrawScope) = with(on) {
        if (from >= size.height) return@with
        val one = 3.dp.toPx()
        fun IntSize.half() = IntSize((width + 1) / 2, (height + 1) / 2)
        val tiny = IntSize(ceil(size.width / one).toInt() + 1, ceil((size.height - from) / one).toInt() + 1)
        small.forEach { it.compositingStrategy = CompositingStrategy.Offscreen }
        small[0].record(size = tiny) { drawRect(Ink); scale(1 / one, Offset.Zero) { translate(0f, -from) { drawLayer(layer) } } }
        // Livelier colors, as light through glass has.
        small[0].colorFilter = VIVID
        if (Build.VERSION.SDK_INT >= 31) { small[0].renderEffect = RenderEffect.createBlurEffect(2.6f, 2.6f, Shader.TileMode.CLAMP).asComposeRenderEffect(); step = one }
        else {
            // Before Android 12 there's no blur. Made half as large twice and larger again, the picture gets as soft, and each time it's only drawn once.
            small[1].record(size = tiny.half()) { scale(0.5f, Offset.Zero) { drawLayer(small[0]) } }
            small[2].record(size = tiny.half().half()) { scale(0.5f, Offset.Zero) { drawLayer(small[1]) } }
            small[3].record(size = tiny.half()) { scale(2f, Offset.Zero) { drawLayer(small[2]) } }
            step = one * 2
        }
    }
}
private val VIVID = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(1.45f) })
val LocalBehind = staticCompositionLocalOf<Behind?> { null }
@Composable fun rememberBehind(): Behind {
    val layer = rememberGraphicsLayer()
    val small = List(if (Build.VERSION.SDK_INT >= 31) 1 else 4) { rememberGraphicsLayer() }
    return remember { Behind(layer, small) }
}

/** This page can be seen through the glass over it. */
@Composable fun Modifier.behindGlass(b: Behind): Modifier {
    val on by Prefs.glass.collectAsStateWithLifecycle()
    return onPlaced { b.place = it }.then(if (!on) Modifier else Modifier.drawWithContent { b.layer.record { this@drawWithContent.drawContent() }; b.soften(this); drawLayer(b.layer) })
}

/** The way a thick rim bends what's behind it (Android 13 and up; the same as in Nortch). */
private const val LENS = """
uniform shader content;
uniform float2 size;
uniform float radius;
uniform float band;
uniform float depth;
uniform float chroma;

float sdRound(float2 p) {
    float2 c = size * 0.5;
    float2 q = abs(p - c) - (c - float2(radius, radius));
    return length(max(q, float2(0.0, 0.0))) + min(max(q.x, q.y), 0.0) - radius;
}

half4 main(float2 p) {
    float inside = -sdRound(p);
    float k = 1.0 - smoothstep(0.0, band, inside);
    k = k * k;
    float2 n = float2(sdRound(p + float2(1.0, 0.0)) - sdRound(p - float2(1.0, 0.0)),
                      sdRound(p + float2(0.0, 1.0)) - sdRound(p - float2(0.0, 1.0)));
    float len = length(n);
    float2 dir = len > 0.0001 ? n / len : float2(0.0, 0.0);
    float2 off = dir * depth * k;
    half4 base = content.eval(p - off);
    half r = content.eval(p - off * (1.0 + chroma)).r;
    half b = content.eval(p - off * (1.0 - chroma)).b;
    return half4(r, base.g, b, base.a);
}
"""
private var noLens = Build.VERSION.SDK_INT < 33
/** (Made once: a piece of glass that changes its size only sets new numbers.) */
private var shader: Any? = null
private fun lens(w: Float, h: Float, r: Float, band: Float, depth: Float) = if (noLens) null else try {
    val s = (shader ?: RuntimeShader(LENS).also { shader = it }) as RuntimeShader
    RenderEffect.createRuntimeShaderEffect(s.apply { setFloatUniform("size", w, h); setFloatUniform("radius", r); setFloatUniform("band", band); setFloatUniform("depth", depth); setFloatUniform("chroma", 0.3f) }, "content").asComposeRenderEffect()
} catch (_: Throwable) { noLens = true; null }

private fun plate(w: Float, h: Float, r: Float, by: Float = 0f) = Path().apply { addRoundRect(RoundRect(by, by, w - by, h - by, CornerRadius((r - by).coerceAtLeast(0f)))) }

/**
 * Liquid glass: what's behind shows through, soft in the middle and bent at the rim, with light on
 * the edges. It works on every Android: the page is drawn again very small and blown up. With the
 * glass turned off it's a plain dark plate.
 */
@Composable fun Modifier.glass(radius: Dp = 28.dp, tint: () -> Color = CLEAR): Modifier {
    val on by Prefs.glass.collectAsStateWithLifecycle()
    val b = LocalBehind.current
    if (!on) return drawWithCache {
        val r = CornerRadius(radius.toPx().coerceAtMost(size.minDimension / 2))
        onDrawBehind { val t = tint(); drawRoundRect(if (theme.top == null) Color(0xFF17151C) else theme.sheet, cornerRadius = r); drawRoundRect(t.copy(alpha = t.alpha * 0.6f), cornerRadius = r); drawRoundRect(Color(0x1FFFFFFF), cornerRadius = r, style = Stroke(1.dp.toPx())) }
    }
    if (b == null) return rim(radius, tint, true)
    val whole = rememberGraphicsLayer()
    var at by remember { mutableStateOf(Offset.Zero) }
    val grain = with(LocalDensity.current) { 48.dp.toPx() }
    DisposableEffect(b, whole) { onDispose { b.piece(whole, null, grain) } }
    return onGloballyPositioned { c -> b.rect(c)?.let { at = it.topLeft; b.piece(whole, it.top, grain) } }.drawWithCache {
        val r = radius.toPx().coerceAtMost(size.minDimension / 2)
        val shape = plate(size.width, size.height, r)
        val bend = lens(size.width, size.height, r, 15.dp.toPx().coerceAtMost(size.minDimension / 2), 19.dp.toPx())
        whole.renderEffect = bend
        if (bend != null) whole.compositingStrategy = CompositingStrategy.Offscreen
        // The rim is clear and the middle is frosted; in between it gets softer in steps.
        val clear = listOf(3.dp to 0.4f, 6.dp to 0.55f, 9.dp to 1f).map { (d, a) -> plate(size.width, size.height, r, d.toPx()) to a }
        val middle = plate(size.width, size.height, r, 6.dp.toPx())
        val frost = Paint()
        onDrawBehind {
            if (b.layer.size.width < 2) return@onDrawBehind
            fun DrawScope.soft() = translate(-at.x, b.from - at.y) { scale(b.step, Offset.Zero) { drawLayer(b.soft) } }
            whole.record(size = size.toIntSize()) {
                if (bend == null) soft()
                else {
                    translate(-at.x, -at.y) { drawLayer(b.layer) }
                    val all = Rect(0f, 0f, size.width, size.height)
                    for ((p, a) in clear) clipPath(p) { if (a < 1f) drawIntoCanvas { it.saveLayer(all, frost.apply { alpha = a }) }; soft(); if (a < 1f) drawIntoCanvas { it.restore() } }
                }
            }
            clipPath(shape) {
                if (bend != null) drawLayer(whole)
                else {
                    // Without the lens: the rim shows a larger piece than the middle does.
                    scale(1.1f, 1.55f) { drawLayer(whole) }
                    clipPath(middle) { drawLayer(whole) }
                }
            }
        }
    }.rim(radius, tint, false)
}

/** Over the melted cover there's nothing sharp to bend: light on a clear plate is enough. */
fun Modifier.glassPlain(radius: Dp) = rim(radius, CLEAR, true)
private val CLEAR = { Color.Transparent }

/** The body, the sheen and the light on the edges. */
private fun Modifier.rim(radius: Dp, tint: () -> Color, plain: Boolean) = drawWithCache {
    val r = radius.toPx().coerceAtMost(size.minDimension / 2)
    val shape = plate(size.width, size.height, r)
    val dim = if (plain) Brush.verticalGradient(listOf(Color(0x2EFFFFFF), Color(0x17FFFFFF))) else if (theme.top == null) Brush.verticalGradient(listOf(Color(0x66100E14), Color(0x8C0D0B11))) else Brush.verticalGradient(listOf(theme.sheet.copy(alpha = 0.42f), theme.sheet.copy(alpha = 0.62f)))
    val sheen = Brush.radialGradient(listOf(Color(0x26FFFFFF), Color(0x0AFFFFFF), Color.Transparent), Offset(size.width * 0.2f, -size.height * 0.3f), max(size.width * 0.6f, size.height))
    // Light runs along the edge: strong at the upper left, a little at the lower right.
    val w = 0.9.dp.toPx()
    val edge = Brush.linearGradient(0f to Color(0x99FFFFFF), 0.3f to Color(0x33FFFFFF), 0.65f to Color(0x12FFFFFF), 1f to Color(0x59FFFFFF), start = Offset.Zero, end = Offset(size.width, size.height))
    val line = plate(size.width, size.height, r, w / 2)
    val inner = Brush.verticalGradient(listOf(Color(0x24FFFFFF), Color(0x05FFFFFF), Color(0x14FFFFFF)))
    onDrawBehind {
        val t = tint()
        clipPath(shape) { drawRect(dim); if (t != Color.Transparent) drawRect(t); drawRect(sheen); drawPath(shape, inner, style = Stroke(5.dp.toPx())) }
        drawPath(line, edge, style = Stroke(w))
    }
}
