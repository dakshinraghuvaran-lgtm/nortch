package com.nortch.app.island

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import android.os.Build
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * Liquid glass, the way light behaves in it — drawn, not blurred, so it costs next to
 * nothing even on a 3 GB phone:
 *  - a clear body, a little brighter at the top where light enters;
 *  - a curved sheen across the upper part, like light bending through a lens;
 *  - a rim that catches the light on the top-left edge and again on the bottom-right;
 *  - a soft depth at the bottom edge.
 * [lit] (0–1) brightens it all, for a press.
 */
@Composable
fun Modifier.liquidGlass(radius: Dp, tint: Color = Color.White, lit: Float = 0f, body: Boolean = true): Modifier {
    // In the Real Madrid design it's a card of the shirt's cloth (or a shape set into one).
    val kit = LocalKit.current ?: return glassy(radius, tint, lit, body)
    return if (LocalInk.current === kit.ink) kitInset(kit.ink, radius) else kitCard(kit, radius, lit)
}

private fun Modifier.glassy(radius: Dp, tint: Color, lit: Float, body: Boolean): Modifier = drawWithCache {
    val r = radius.toPx().coerceAtMost(size.minDimension / 2)
    val rr = RoundRect(0f, 0f, size.width, size.height, CornerRadius(r))
    val shape = Path().apply { addRoundRect(rr) }
    val k = 1f + 0.6f * lit
    val fill = Brush.verticalGradient(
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
            if (body) drawRect(fill)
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
    val scene = LocalGlassScene.current
    val kit = LocalKit.current
    if (scene != null && kit == null) {
        RealGlass(scene, modifier, radius, tint, p, source, onLongClick, onClick, content)
        return
    }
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
    ) {
        if (kit == null) content()
        else androidx.compose.runtime.CompositionLocalProvider(
            LocalInk provides kit.ink,
            com.nortch.app.ui.common.LocalIconKit provides com.nortch.app.ui.common.LocalIconKit.current?.let { kit.cardIcons },
        ) { content() }
    }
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

/* ---------------- real liquid glass (beta) ---------------- */

/**
 * The light behind the real glass: where the open island is on screen, its size, the song's
 * colour, and a clock that moves the light. Every glass card draws the same light from its
 * own spot and bends it — so it looks like one sheet of light seen through many lenses.
 */
class GlassScene {
    var time by mutableFloatStateOf(0f)
    var origin by mutableStateOf(Offset.Zero)
    /** Where the open island is on the screen (to line the real screen up behind the glass). */
    var screen by mutableStateOf(Offset.Zero)
    var size by mutableStateOf(androidx.compose.ui.geometry.Size.Zero)
    var lead by mutableStateOf(Color(0xFF3A7BFF))
    /** See-through: the screen behind, and how far it has faded in (0–1). */
    var frame by mutableStateOf<GlassCapture.Frame?>(null)
    var frameIn by mutableFloatStateOf(0f)
}

/** Apple's glass makes what's behind a little richer in colour. */
private val Vivid = androidx.compose.ui.graphics.ColorFilter.colorMatrix(androidx.compose.ui.graphics.ColorMatrix().apply { setToSaturation(1.45f) })
private val VividNative = android.graphics.ColorMatrixColorFilter(android.graphics.ColorMatrix().apply { setSaturation(1.45f) })

/** Draws a see-through picture so it lines up with the real screen ([at]: this spot's place on screen). */
private fun DrawScope.drawScreen(img: ImageBitmap, scale: Float, at: Offset, alpha: Float) {
    drawImage(
        img,
        srcOffset = androidx.compose.ui.unit.IntOffset.Zero,
        srcSize = androidx.compose.ui.unit.IntSize(img.width, img.height),
        dstOffset = androidx.compose.ui.unit.IntOffset(-at.x.toInt(), -at.y.toInt()),
        dstSize = androidx.compose.ui.unit.IntSize((img.width * scale).toInt(), (img.height * scale).toInt()),
        alpha = alpha,
        colorFilter = Vivid,
        filterQuality = androidx.compose.ui.graphics.FilterQuality.Low,
    )
}

/** The bent picture for a card on phones without the bending shader: a warped grid (any Android). */
private class Mesh {
    var key = ""
    var part: android.graphics.Bitmap? = null
    val verts = FloatArray((MW + 1) * (MH + 1) * 2)
    val paint = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG or android.graphics.Paint.ANTI_ALIAS_FLAG).apply { colorFilter = VividNative }

    companion object {
        const val MW = 14
        const val MH = 8
    }
}

private fun sdRound(x: Float, y: Float, w: Float, h: Float, r: Float): Float {
    val qx = kotlin.math.abs(x - w / 2f) - (w / 2f - r)
    val qy = kotlin.math.abs(y - h / 2f) - (h / 2f - r)
    val ox = max(qx, 0f)
    val oy = max(qy, 0f)
    return kotlin.math.sqrt(ox * ox + oy * oy) + kotlin.math.min(max(qx, qy), 0f) - r
}

/**
 * Draws the part of [src] under this card, bent like the rim of a thick lens: near the edges
 * the picture is pulled outward (magnified), the middle stays true.
 */
private fun DrawScope.drawBentScreen(src: android.graphics.Bitmap, scale: Float, at: Offset, mesh: Mesh, r: Float, band: Float, depth: Float, alpha: Float) {
    val w = size.width
    val h = size.height
    if (w < 2f || h < 2f) return
    val sx = (at.x / scale).toInt().coerceIn(0, src.width - 2)
    val sy = (at.y / scale).toInt().coerceIn(0, src.height - 2)
    val sw = (w / scale).toInt().coerceIn(1, src.width - sx)
    val sh = (h / scale).toInt().coerceIn(1, src.height - sy)
    val key = "${System.identityHashCode(src)}:$sx:$sy:$sw:$sh:${w.toInt()}:${h.toInt()}"
    if (key != mesh.key) {
        mesh.part = try {
            android.graphics.Bitmap.createBitmap(src, sx, sy, sw, sh)
        } catch (_: Throwable) {
            null
        }
        var k = 0
        for (j in 0..Mesh.MH) for (i in 0..Mesh.MW) {
            val x = w * i / Mesh.MW
            val y = h * j / Mesh.MH
            val inside = -sdRound(x, y, w, h, r)
            val t = (inside / band).coerceIn(0f, 1f)
            val s = t * t * (3f - 2f * t)
            val pull = (1f - s) * (1f - s)
            val nx = sdRound(x + 1f, y, w, h, r) - sdRound(x - 1f, y, w, h, r)
            val ny = sdRound(x, y + 1f, w, h, r) - sdRound(x, y - 1f, w, h, r)
            val len = kotlin.math.sqrt(nx * nx + ny * ny).coerceAtLeast(0.0001f)
            mesh.verts[k++] = x + nx / len * depth * pull
            mesh.verts[k++] = y + ny / len * depth * pull
        }
        mesh.key = key
    }
    val part = mesh.part ?: return
    mesh.paint.alpha = (alpha * 255).toInt().coerceIn(0, 255)
    drawIntoCanvas { it.nativeCanvas.drawBitmapMesh(part, Mesh.MW, Mesh.MH, mesh.verts, 0, null, 0, mesh.paint) }
}

val LocalGlassScene = staticCompositionLocalOf<GlassScene?> { null }

/** What this phone can do: bend light (Android 13+), blur it (12+), or only magnify it. */
object GlassPower {
    val bends get() = Build.VERSION.SDK_INT >= 33 && !broken
    val blurs get() = Build.VERSION.SDK_INT >= 31
    /** Set if the light-bending shader ever fails on this phone: blur only from then on. */
    @Volatile var broken = false

    /** A line for Settings saying what this phone gets. */
    fun describe() = when {
        Build.VERSION.SDK_INT >= 33 -> "Blur, light bending at the edges and a rainbow rim, like Apple's. Uses more battery."
        Build.VERSION.SDK_INT >= 31 -> "Blur through the glass (the light bending needs Android 13). Uses more battery."
        else -> "Your Android can't blur behind: you get the moving light and a lens look."
    }
}

/**
 * Light bending through the glass: near the edges the picture behind is pulled inward, as
 * through the rim of a thick lens, with red and blue bending slightly differently (the
 * rainbow edge). The middle stays clear.
 */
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

/** One card's blur + bend, made again only when the card's size changes. */
private class LensCache {
    private var key = ""
    private var effect: androidx.compose.ui.graphics.RenderEffect? = null

    fun get(w: Float, h: Float, r: Float, blur: Float, band: Float, depth: Float): androidx.compose.ui.graphics.RenderEffect? {
        if (w < 2f || h < 2f || Build.VERSION.SDK_INT < 31) return null
        val k = "${w.toInt()}x${h.toInt()}:${r.toInt()}:${GlassPower.bends}"
        if (k == key) return effect
        key = k
        effect = try {
            val blurFx = android.graphics.RenderEffect.createBlurEffect(blur, blur, android.graphics.Shader.TileMode.CLAMP)
            val fx = if (Build.VERSION.SDK_INT >= 33 && !GlassPower.broken) {
                try {
                    val sh = android.graphics.RuntimeShader(LENS)
                    sh.setFloatUniform("size", w, h)
                    sh.setFloatUniform("radius", r)
                    sh.setFloatUniform("band", band)
                    sh.setFloatUniform("depth", depth)
                    sh.setFloatUniform("chroma", 0.35f)
                    android.graphics.RenderEffect.createChainEffect(android.graphics.RenderEffect.createRuntimeShaderEffect(sh, "content"), blurFx)
                } catch (_: Throwable) {
                    GlassPower.broken = true
                    blurFx
                }
            } else blurFx
            fx.asComposeRenderEffect()
        } catch (_: Throwable) {
            null
        }
        return effect
    }
}

/**
 * The moving light: a few big soft colours (the song's leading) drifting slowly — what the
 * glass blurs and bends. Drawn at [w]×[h] (the open island's size) for time [t].
 */
internal fun DrawScope.liquidLight(w: Float, h: Float, t: Float, lead: Color) {
    if (w <= 0f || h <= 0f) return
    fun blob(c: Color, a: Float, x: Float, y: Float, r: Float) {
        val center = Offset(x, y)
        drawCircle(Brush.radialGradient(listOf(c.copy(alpha = a), c.copy(alpha = a * 0.35f), Color.Transparent), center, r), r, center)
    }
    blob(lead, 0.55f, w * (0.22f + 0.14f * sin(t * 0.9f)), h * (0.72f + 0.12f * cos(t * 0.7f)), w * 0.5f)
    blob(Color(0xFFB45CFF), 0.42f, w * (0.82f + 0.1f * cos(t * 0.6f)), h * (0.32f + 0.16f * sin(t * 0.8f)), w * 0.45f)
    blob(Color(0xFF20D5C4), 0.34f, w * (0.5f + 0.24f * sin(t * 0.5f + 1f)), h * (0.98f + 0.1f * sin(t * 0.9f)), w * 0.55f)
    blob(Color(0xFFFF9F0A), 0.22f, w * (0.08f + 0.12f * cos(t * 0.45f)), h * (0.2f + 0.12f * sin(t * 0.65f)), w * 0.38f)
}

/** The open island's light in real-glass mode, moving while it's open; [seeThrough]: the real screen behind. */
@Composable
fun rememberGlassScene(on: Boolean, lead: Color, seeThrough: Boolean = false): GlassScene? {
    if (!on && !seeThrough) return null
    val scene = remember { GlassScene() }
    scene.lead = lead
    val inspect = androidx.compose.ui.platform.LocalInspectionMode.current
    // See-through: the screen as it was just before the island opened (taken when the finger
    // landed); it fades in if it arrives a moment after the island starts opening.
    val opened = remember { System.currentTimeMillis() }
    val captured by GlassCapture.frame.collectAsState()
    val usable = captured?.takeIf { seeThrough && (inspect || it.at >= opened - 5000) }
    scene.frame = usable
    LaunchedEffect(seeThrough) { if (seeThrough && !inspect) GlassCapture.snapIfStale() }
    LaunchedEffect(usable != null) {
        if (usable == null) scene.frameIn = 0f
        else if (inspect) scene.frameIn = 1f
        else androidx.compose.animation.core.animate(scene.frameIn, 1f, animationSpec = androidx.compose.animation.core.tween(260)) { v, _ -> scene.frameIn = v }
    }
    LaunchedEffect(Unit) {
        if (inspect) {
            scene.time = 2.2f
            return@LaunchedEffect
        }
        // 30 frames a second is plenty for light this slow (20 on a phone with little memory).
        val step = com.nortch.app.util.Device.step
        com.nortch.app.util.frames(step) { scene.time = it / 1000f }
    }
    return scene
}

/** The open island's backdrop in real-glass mode: the moving light, and where it is. */
fun Modifier.glassStage(scene: GlassScene): Modifier = this
    .onGloballyPositioned {
        scene.origin = it.positionInRoot()
        scene.screen = it.positionOnScreen()
        scene.size = androidx.compose.ui.geometry.Size(it.size.width.toFloat(), it.size.height.toFloat())
    }
    .drawBehind {
        val f = scene.frame
        val a = if (f != null) scene.frameIn else 0f
        if (a < 1f) liquidLight(size.width, size.height, scene.time, scene.lead)
        if (f != null && a > 0f) {
            // The screen behind the island, softly blurred and a little richer, darkened a
            // touch so the island's words stay easy to read over anything.
            drawScreen(f.stage, f.scale, scene.screen, a)
            // Darker over a bright app, lighter over a dark one: always easy to read.
            drawRect(Color.Black.copy(alpha = (0.26f + 0.46f * f.light) * a))
        }
    }

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RealGlass(
    scene: GlassScene,
    modifier: Modifier,
    radius: Dp,
    tint: Color,
    p: Float,
    source: MutableInteractionSource,
    onLongClick: (() -> Unit)?,
    onClick: (() -> Unit)?,
    content: @Composable BoxScope.() -> Unit,
) {
    val pos = remember { mutableStateOf(Offset.Zero) }
    val onScreen = remember { mutableStateOf(Offset.Zero) }
    val cache = remember { LensCache() }
    val mesh = remember { Mesh() }
    val inspect = androidx.compose.ui.platform.LocalInspectionMode.current
    val low = com.nortch.app.util.Device.low
    Box(
        modifier
            .graphicsLayer {
                val s = 1f - 0.03f * p
                scaleX = s
                scaleY = s
            }
            .onGloballyPositioned {
                pos.value = it.positionInRoot()
                onScreen.value = it.positionOnScreen()
            }
            .liquidGlass(radius, tint, p, body = false)
            .then(
                if (onClick != null || onLongClick != null) Modifier.combinedClickable(
                    interactionSource = source, indication = null,
                    onLongClick = onLongClick, onClick = onClick ?: {},
                ) else Modifier
            ),
        contentAlignment = Alignment.CenterStart,
    ) {
        // The glass body: the light behind this card, blurred and bent.
        androidx.compose.foundation.layout.Spacer(
            Modifier.matchParentSize()
                .graphicsLayer {
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(radius)
                    clip = true
                    if (!inspect) renderEffect = cache.get(
                        size.width, size.height, radius.toPx(),
                        blur = (if (low) 10.dp else 16.dp).toPx(),
                        band = 14.dp.toPx(),
                        depth = 9.dp.toPx(),
                    )
                }
                .drawBehind {
                    val f = scene.frame
                    val a = if (f != null) scene.frameIn else 0f
                    if (a < 1f) {
                        val o = pos.value - scene.origin
                        // Without the bending shader, magnify a touch instead: still reads as a lens.
                        val lens = if (GlassPower.bends && !inspect) 1f else 1.08f
                        scale(lens, pivot = center) {
                            translate(-o.x, -o.y) { liquidLight(scene.size.width, scene.size.height, scene.time, scene.lead) }
                        }
                    }
                    if (f != null && a > 0f) {
                        // The real screen behind this card: more blurred, and bent at the rim —
                        // by the shader on Android 13+, by a warped grid on older phones.
                        if (GlassPower.bends && !inspect) drawScreen(f.card, f.scale, onScreen.value, a)
                        else drawBentScreen(f.cardBitmap, f.scale, onScreen.value, mesh, radius.toPx(), 16.dp.toPx(), 7.dp.toPx(), a)
                        drawRect(Color.Black.copy(alpha = (0.14f + 0.4f * f.light) * a))
                    }
                    drawRect(tint.copy(alpha = 0.07f + 0.05f * p))
                },
        )
        content()
    }
}

/**
 * An app icon in its own little bubble of liquid glass (the clear tile catches the light
 * around the icon, like iOS). With real glass on, the tile blurs and bends the light too.
 */
@Composable
fun GlassIcon(app: com.nortch.app.data.AppInfo, size: Dp, shape: String, modifier: Modifier = Modifier) {
    // (The kit's icons are tiles already.)
    if (com.nortch.app.ui.common.LocalIconKit.current != null) {
        com.nortch.app.ui.common.AppIconImage(app, size, "rounded", modifier)
        return
    }
    LiquidGlass(modifier.size(size), radius = size * 0.3f) {
        Box(Modifier.matchParentSize(), contentAlignment = Alignment.Center) {
            com.nortch.app.ui.common.AppIconImage(app, size * 0.74f, shape)
        }
    }
}
