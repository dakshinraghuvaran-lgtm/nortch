package com.nortch.app.island

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.max

/**
 * Liquid glass, the way light behaves in it — drawn, not blurred, so it costs next to
 * nothing even on a 3 GB phone:
 *  - a clear body, a little brighter at the top where light enters;
 *  - a curved sheen across the upper part, like light bending through a lens;
 *  - a rim that catches the light on the top-left edge and again on the bottom-right;
 *  - a soft depth at the bottom edge.
 * [lit] (0–1) brightens it all, for a press.
 */
fun Modifier.liquidGlass(radius: Dp, tint: Color = Color.White, lit: Float = 0f): Modifier = drawWithCache {
    val r = radius.toPx().coerceAtMost(size.minDimension / 2)
    val rr = RoundRect(0f, 0f, size.width, size.height, CornerRadius(r))
    val shape = Path().apply { addRoundRect(rr) }
    val k = 1f + 0.6f * lit
    val body = Brush.verticalGradient(
        0f to tint.copy(alpha = 0.17f * k),
        0.45f to tint.copy(alpha = 0.075f * k),
        1f to tint.copy(alpha = 0.11f * k),
    )
    // The lens sheen: a wide soft highlight from above the top-left corner.
    val sheen = Brush.radialGradient(
        listOf(Color.White.copy(alpha = 0.16f * k), Color.White.copy(alpha = 0.04f * k), Color.Transparent),
        center = Offset(size.width * 0.22f, -size.height * 0.35f),
        radius = max(size.width, size.height) * 0.95f,
    )
    val depth = Brush.verticalGradient(0.6f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.22f))
    val stroke = 1.dp.toPx()
    val rim = Brush.linearGradient(
        0f to Color.White.copy(alpha = (0.62f * k).coerceAtMost(1f)),
        0.28f to Color.White.copy(alpha = 0.12f),
        0.62f to Color.White.copy(alpha = 0.05f),
        1f to Color.White.copy(alpha = (0.34f * k).coerceAtMost(1f)),
        start = Offset.Zero,
        end = Offset(size.width, size.height),
    )
    val rimRect = RoundRect(stroke / 2, stroke / 2, size.width - stroke / 2, size.height - stroke / 2, CornerRadius((r - stroke / 2).coerceAtLeast(0f)))
    val rimPath = Path().apply { addRoundRect(rimRect) }
    onDrawWithContent {
        clipPath(shape) {
            drawRect(body)
            drawRect(sheen)
            drawRect(depth)
        }
        drawContent()
        drawPath(rimPath, rim, style = Stroke(stroke))
    }
}

/**
 * A liquid-glass card: presses in a little (and lights up) under the finger, springs back.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LiquidGlass(
    modifier: Modifier = Modifier,
    radius: Dp = 18.dp,
    tint: Color = Color.White,
    onLongClick: (() -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val p by animateFloatAsState(if (pressed) 1f else 0f, spring(dampingRatio = 0.6f, stiffness = 520f), label = "glass")
    Box(
        modifier
            .graphicsLayer {
                val s = 1f - 0.03f * p
                scaleX = s
                scaleY = s
            }
            .liquidGlass(radius, tint, p)
            .then(
                if (onClick != null || onLongClick != null) Modifier.combinedClickable(
                    interactionSource = source, indication = null,
                    onLongClick = onLongClick, onClick = onClick ?: {},
                ) else Modifier
            ),
        contentAlignment = Alignment.CenterStart,
        content = content,
    )
}

/**
 * The open island's backdrop: a faint glow of colour (the song's colour leading, when
 * music plays) that the glass shows through — static, so it costs nothing per frame.
 */
fun Modifier.aurora(lead: Color?): Modifier = drawWithCache {
    val w = size.width
    val h = size.height
    val a = Brush.radialGradient(listOf((lead ?: Color(0xFF3A7BFF)).copy(alpha = 0.24f), Color.Transparent), Offset(w * 0.12f, h * 0.78f), w * 0.62f)
    val b = Brush.radialGradient(listOf(Color(0xFFB45CFF).copy(alpha = 0.17f), Color.Transparent), Offset(w * 0.9f, h * 0.3f), w * 0.55f)
    val c = Brush.radialGradient(listOf(Color(0xFF20D5C4).copy(alpha = 0.12f), Color.Transparent), Offset(w * 0.55f, h * 1.1f), w * 0.7f)
    onDrawBehind {
        drawRect(a)
        drawRect(b)
        drawRect(c)
    }
}
