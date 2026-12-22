package com.nortch.app.island

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nortch.app.util.Device
import com.nortch.app.util.frames
import androidx.compose.ui.graphics.drawscope.clipRect
import kotlin.math.sin

/**
 * A lyric line that lights up as it's sung: a soft-edged fill glides through the words
 * every frame with a glow on the sung part — drawn, never recomposed, so it's light on
 * the phone. One line ([maxLines] = 1) shrinks to fit, and if it still doesn't fit it
 * slides along with the singer (never cut off with "…"). Two lines wrap, centred.
 *
 * [progress] (0–1) is read while drawing, so it can come straight from the song's clock.
 */
@Composable
fun KaraokeLine(
    text: String,
    progress: () -> Float,
    textSize: TextUnit,
    modifier: Modifier = Modifier,
    playing: Boolean = true,
    maxLines: Int = 1,
    center: Boolean = true,
    color: Color = Color.White,
    glow: Color? = null,
    weight: FontWeight = FontWeight.SemiBold,
    minScale: Float = 0.78f,
) {
    val frame = remember { mutableLongStateOf(0L) }
    // The fill only needs 60 redraws a second even on a 90/120 Hz screen, and 30 on a phone
    // with little memory — the eye can't tell on a slow glide, the battery can.
    val step = if (Device.low) 30L else 15L
    LaunchedEffect(playing, text) {
        if (playing) frames(step) { frame.longValue = it }
    }
    val measurer = rememberTextMeasurer(cacheSize = 6)
    val density = LocalDensity.current
    // The soft blur around the sung words is the costly part: lighter phones get a crisp fill.
    val soft = !Device.low
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val maxW = if (constraints.hasBoundedWidth) constraints.maxWidth else with(density) { 360.dp.roundToPx() }
        val layout = remember(text, maxW, textSize, maxLines, center, weight, minScale) {
            fitLyric(measurer, text, textSize, weight, maxW, maxLines, center, minScale)
        }
        val pad = with(density) { 6.dp.roundToPx() }
        val hDp = with(density) { (layout.size.height + pad * 2).toDp() }
        // The extra off-screen layer is only for a line that slides (its ends fade out).
        val slides = maxLines == 1 && layout.size.width > maxW
        Canvas(Modifier.fillMaxWidth().requiredHeight(hDp).graphicsLayer { compositingStrategy = if (slides) CompositingStrategy.Offscreen else CompositingStrategy.Auto }) {
            @Suppress("UNUSED_EXPRESSION") frame.longValue
            val w = layout.size.width.toFloat()
            val h = layout.size.height.toFloat()
            val n = text.length
            val p = if (n == 0) 1f else progress().coerceIn(0f, 1f)
            // Where the fill has got to: which line, and how far along it.
            var line = 0
            var x = w
            if (p < 1f) {
                val cut = p * n
                val off = cut.toInt().coerceIn(0, n - 1)
                val b = layout.getBoundingBox(off)
                line = layout.getLineForOffset(off)
                x = b.left + (b.right - b.left) * (cut - off)
            }
            val one = maxLines == 1
            val over = one && w > size.width
            val dx = when {
                !one -> (size.width - w) / 2f
                !over -> if (center) (size.width - w) / 2f else 0f
                // Too long even when smaller: keep the sung part in view.
                else -> -(x - size.width * 0.55f).coerceIn(0f, w - size.width)
            }
            val m = pad.toFloat()
            translate(dx, m) {
                drawText(layout, color.copy(alpha = 0.36f))
                if (p > 0f && !soft) {
                    // Lighter phones: the bright words are drawn again, cut off where the singer
                    // is, with a few fading slices for the soft edge. No off-screen layer.
                    if (p >= 1f) drawText(layout, color)
                    else {
                        val edge = layout.layoutInput.style.fontSize.toPx() * 1.2f
                        val top = if (line == 0) -m else layout.getLineTop(line)
                        val bottom = if (line >= layout.lineCount - 1) h + m else layout.getLineBottom(line)
                        if (line > 0) clipRect(-m, -m, w + m, top) { drawText(layout, color) }
                        val from = x - edge * 0.5f
                        clipRect(-m, top, from.coerceAtLeast(-m), bottom) { drawText(layout, color) }
                        for (k in 0 until EdgeSlices) {
                            val x0 = from + edge * k / EdgeSlices
                            clipRect(x0, top, x0 + edge / EdgeSlices, bottom) { drawText(layout, color.copy(alpha = color.alpha * (1f - (k + 0.5f) / EdgeSlices))) }
                        }
                    }
                } else if (p > 0f) {
                    val c = drawContext.canvas
                    c.saveLayer(Rect(-m, -m, w + m, h + m), Paint())
                    drawText(layout, color, shadow = if (soft) glow?.let { Shadow(it, Offset.Zero, 13f) } else null)
                    if (p < 1f) {
                        val edge = layout.layoutInput.style.fontSize.toPx() * 1.2f
                        val top = if (line == 0) -m else layout.getLineTop(line)
                        val last = line >= layout.lineCount - 1
                        val bottom = if (last) h + m else layout.getLineBottom(line)
                        val from = x - edge * 0.5f
                        // The unsung part fades out of the bright layer, with a soft edge.
                        drawRect(
                            Brush.horizontalGradient(listOf(Color.Transparent, Color.Black), startX = from, endX = from + edge),
                            topLeft = Offset(from, top),
                            size = Size((w + m - from).coerceAtLeast(0f), bottom - top),
                            blendMode = BlendMode.DstOut,
                        )
                        if (!last) drawRect(Color.Black, topLeft = Offset(-m, bottom), size = Size(w + 2 * m, h + m - bottom), blendMode = BlendMode.DstOut)
                    }
                    c.restore()
                }
            }
            // A line that slides: its cut-off ends fade softly instead of chopping letters.
            if (over) {
                val fade = 16.dp.toPx()
                if (dx < -0.5f) drawRect(Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), 0f, fade), size = Size(fade, size.height), blendMode = BlendMode.DstOut)
                if (dx > size.width - w + 0.5f) drawRect(
                    Brush.horizontalGradient(listOf(Color.Transparent, Color.Black), size.width - fade, size.width),
                    topLeft = Offset(size.width - fade, 0f), size = Size(fade, size.height), blendMode = BlendMode.DstOut,
                )
            }
        }
    }
}

/** How many slices make the fill's soft edge on lighter phones. */
private const val EdgeSlices = 4

/** Lays the line out at [size], smaller (down to [minScale]) if it doesn't fit. */
private fun fitLyric(m: TextMeasurer, text: String, size: TextUnit, weight: FontWeight, maxW: Int, maxLines: Int, center: Boolean, minScale: Float): TextLayoutResult {
    val one = maxLines == 1
    var s = size.value
    val min = size.value * minScale
    while (true) {
        val style = TextStyle(fontSize = s.sp, fontWeight = weight, lineHeight = (s * 1.22f).sp, textAlign = if (center && !one) TextAlign.Center else TextAlign.Start)
        val r = if (one) m.measure(text, style, softWrap = false, maxLines = 1, constraints = Constraints())
        else m.measure(text, style, overflow = TextOverflow.Ellipsis, maxLines = maxLines, constraints = Constraints(maxWidth = maxW))
        val fits = if (one) r.size.width <= maxW else !r.hasVisualOverflow
        if (fits || s <= min) return r
        s = (s - 0.5f).coerceAtLeast(min)
    }
}

/**
 * "● ● ●" while the music plays between lines (or before the first one): the dots light up
 * one by one as the next line gets close, breathing gently.
 */
@Composable
fun GapDots(gap: () -> Float, playing: Boolean, color: Color, modifier: Modifier = Modifier, dot: Dp = 6.dp) {
    val frame = remember { mutableLongStateOf(0L) }
    LaunchedEffect(playing) {
        // A slow breath: 30 redraws a second is plenty.
        if (playing) frames(if (Device.low) 50L else 33L) { frame.longValue = it }
    }
    Canvas(modifier.size(width = dot * 5, height = dot * 2)) {
        val t = frame.longValue
        val g = gap().coerceIn(0f, 1f)
        val r = dot.toPx() / 2f
        val breathe = 1f + 0.08f * sin(t / 380.0).toFloat()
        for (k in 0..2) {
            val f = (g * 3f - k).coerceIn(0f, 1f)
            drawCircle(
                color.copy(alpha = 0.28f + 0.72f * f),
                radius = r * (0.82f + 0.3f * f) * breathe,
                center = Offset(size.width / 2f + (k - 1) * r * 3.2f, size.height / 2f),
            )
        }
    }
}

/** How far through line [index] the singer is (1 once it's passed, 0 before it starts). */
internal fun lineProgress(track: LyricTrack?, index: Int): Float {
    val st = track?.at() ?: return 1f
    return when {
        st.index == index -> st.progress
        st.index > index -> 1f
        else -> 0f
    }
}

/** The intro / instrumental-break progress for the dots (0–1). */
internal fun gapProgress(track: LyricTrack?): Float = track?.at()?.gap ?: 0f
