package com.nortch.music.ui

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nortch.music.Prefs
import kotlin.math.max
import kotlin.math.roundToInt

/** What's behind the glass: the page, kept as drawing orders (not as a picture). */
class Behind(val layer: GraphicsLayer)
val LocalBehind = staticCompositionLocalOf<Behind?> { null }

/** This page can be seen through the glass over it. */
@Composable fun Modifier.behindGlass(b: Behind): Modifier {
    val on by Prefs.glass.collectAsStateWithLifecycle()
    return if (!on) this else drawWithContent { b.layer.record { this@drawWithContent.drawContent() }; drawLayer(b.layer) }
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
private fun lens(w: Float, h: Float, r: Float, band: Float, depth: Float) = if (noLens) null else try {
    RenderEffect.createRuntimeShaderEffect(RuntimeShader(LENS).apply { setFloatUniform("size", w, h); setFloatUniform("radius", r); setFloatUniform("band", band); setFloatUniform("depth", depth); setFloatUniform("chroma", 0.35f) }, "content").asComposeRenderEffect()
} catch (_: Throwable) { noLens = true; null }

private const val STEP = 8 // the page is drawn this much smaller, which blurs it for free

/**
 * Liquid glass: what's behind shows through, soft in the middle and bent at the rim, with light on
 * the edges. It works on every Android: the page is drawn again very small and blown up. With the
 * glass turned off it's a plain dark plate.
 */
@Composable fun Modifier.glass(radius: Dp = 28.dp, tint: Color = Color.Transparent): Modifier {
    val on by Prefs.glass.collectAsStateWithLifecycle()
    val b = LocalBehind.current
    if (!on) return drawWithCache {
        val r = CornerRadius(radius.toPx().coerceAtMost(size.minDimension / 2))
        onDrawBehind { drawRoundRect(Color(0xFF17151C), cornerRadius = r); drawRoundRect(tint.copy(alpha = tint.alpha * 0.6f), cornerRadius = r); drawRoundRect(Color(0x1FFFFFFF), cornerRadius = r, style = Stroke(1.dp.toPx())) }
    }
    if (b == null) return rim(radius, tint, true)
    val small = rememberGraphicsLayer()
    val whole = rememberGraphicsLayer()
    var at by remember { mutableStateOf(Offset.Zero) }
    return onGloballyPositioned { at = it.positionInRoot() }.drawWithCache {
        val r = radius.toPx().coerceAtMost(size.minDimension / 2)
        val shape = Path().apply { addRoundRect(RoundRect(0f, 0f, size.width, size.height, CornerRadius(r))) }
        val inner = 7.dp.toPx()
        val middle = Path().apply { addRoundRect(RoundRect(inner, inner, size.width - inner, size.height - inner, CornerRadius((r - inner).coerceAtLeast(0f)))) }
        val tiny = IntSize((size.width / STEP).roundToInt() + 4, (size.height / STEP).roundToInt() + 4)
        small.compositingStrategy = CompositingStrategy.Offscreen
        if (Build.VERSION.SDK_INT >= 31) small.renderEffect = RenderEffect.createBlurEffect(1.3f, 1.3f, Shader.TileMode.CLAMP).asComposeRenderEffect()
        val bend = lens(size.width, size.height, r, 20.dp.toPx().coerceAtMost(size.minDimension / 2), 16.dp.toPx())
        whole.renderEffect = bend
        if (bend != null) whole.compositingStrategy = CompositingStrategy.Offscreen
        onDrawBehind {
            if (b.layer.size.width < 2) return@onDrawBehind
            small.record(size = tiny) {
                drawRect(Ink)
                scale(1f / STEP, Offset.Zero) { translate(2f * STEP - at.x, 2f * STEP - at.y) { drawLayer(b.layer) } }
            }
            whole.record(size = IntSize(size.width.roundToInt(), size.height.roundToInt())) {
                // A few times, half a dot apart: that takes the squares out of it.
                for ((i, o) in SOFT.withIndex()) {
                    small.alpha = 1f / (i + 1)
                    translate((o.x - 2f) * STEP, (o.y - 2f) * STEP) { scale(STEP.toFloat(), Offset.Zero) { drawLayer(small) } }
                }
            }
            clipPath(shape) {
                if (bend != null) drawLayer(whole)
                else {
                    // Without the lens: the rim shows a larger piece than the middle does.
                    scale(1.1f, 1.5f) { drawLayer(whole) }
                    clipPath(middle) { drawLayer(whole) }
                }
            }
        }
    }.rim(radius, tint, false)
}
private val SOFT = listOf(Offset(0f, 0f), Offset(0.6f, 0.35f), Offset(-0.6f, -0.35f), Offset(-0.35f, 0.6f), Offset(0.35f, -0.6f))

/** Over the melted cover there's nothing sharp to bend: light on a clear plate is enough. */
fun Modifier.glassPlain(radius: Dp) = rim(radius, Color.Transparent, true)

/** The body, the sheen and the light on the edges. */
private fun Modifier.rim(radius: Dp, tint: Color, plain: Boolean) = drawWithCache {
    val r = radius.toPx().coerceAtMost(size.minDimension / 2)
    val shape = Path().apply { addRoundRect(RoundRect(0f, 0f, size.width, size.height, CornerRadius(r))) }
    val dim = if (plain) Brush.verticalGradient(listOf(Color(0x2EFFFFFF), Color(0x17FFFFFF))) else Brush.verticalGradient(listOf(Color(0x80141118), Color(0xA60E0C12)))
    val sheen = Brush.radialGradient(listOf(Color(0x30FFFFFF), Color(0x0AFFFFFF), Color.Transparent), Offset(size.width * 0.22f, -size.height * 0.35f), max(size.width, size.height) * 0.95f)
    val w = 1.1.dp.toPx()
    val edge = Brush.linearGradient(0f to Color(0xA6FFFFFF), 0.28f to Color(0x2BFFFFFF), 0.62f to Color(0x14FFFFFF), 1f to Color(0x66FFFFFF), start = Offset.Zero, end = Offset(size.width, size.height))
    val line = Path().apply { addRoundRect(RoundRect(w / 2, w / 2, size.width - w / 2, size.height - w / 2, CornerRadius((r - w / 2).coerceAtLeast(0f)))) }
    onDrawBehind {
        clipPath(shape) { drawRect(dim); if (tint != Color.Transparent) drawRect(tint); drawRect(sheen) }
        drawPath(line, edge, style = Stroke(w))
    }
}
