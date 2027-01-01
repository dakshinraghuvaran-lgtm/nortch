package com.nortch.music.ui

import android.graphics.Bitmap
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import com.nortch.music.Prefs
import com.nortch.music.cloud.Files
import com.nortch.music.cloud.Song
import com.nortch.music.play.Deck
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// The cover in the big player: its colors behind everything, its three looks, the covers beside
// it, and the way it flies up from the small player.

/* ---------------- the colors behind ---------------- */

private const val N = 28
private const val M = 112

/** The cover, so small and soft that it's only colors, not so bright that white words get lost on it. Also as a [spot] without edges. */
internal fun melt(b: Bitmap, spot: Boolean = false): ImageBitmap {
    val soft = Bitmap.createScaledBitmap(if (b.config == Bitmap.Config.ARGB_8888) b else b.copy(Bitmap.Config.ARGB_8888, false), N, N, true)
    var p = IntArray(N * N).also { soft.getPixels(it, 0, N, 0, 0, N, N) }
    repeat(3) { p = blur(p, N, 2) }
    // A little livelier, and at most half bright.
    val light = p.sumOf { (0.3 * (it shr 16 and 255) + 0.59 * (it shr 8 and 255) + 0.11 * (it and 255)) } / p.size
    val k = if (light > 118) 118 / light else 1.0
    for (i in p.indices) {
        val r = p[i] shr 16 and 255; val g = p[i] shr 8 and 255; val l = p[i] and 255
        val y = 0.3 * r + 0.59 * g + 0.11 * l
        fun c(v: Int) = ((y + (v - y) * 1.35) * k).roundToInt().coerceIn(0, 255)
        p[i] = (255 shl 24) or (c(r) shl 16) or (c(g) shl 8) or c(l)
    }
    // Blown up once here, and smoothed again: the phone's own enlarging of a very small picture shows its dots.
    val large = Bitmap.createScaledBitmap(Bitmap.createBitmap(p, N, N, Bitmap.Config.ARGB_8888), M, M, true)
    var q = IntArray(M * M).also { large.getPixels(it, 0, M, 0, 0, M, M) }
    repeat(2) { q = blur(q, M, 3) }
    if (spot) for (y in 0 until M) for (x in 0 until M) {
        val d = (1 - hypot(x + 0.5 - M / 2, y + 0.5 - M / 2) / (M / 2)).coerceIn(0.0, 1.0)
        q[y * M + x] = q[y * M + x] and 0xFFFFFF or ((d * d * (3 - 2 * d) * 255).roundToInt() shl 24)
    }
    return Bitmap.createBitmap(q, M, M, Bitmap.Config.ARGB_8888).asImageBitmap()
}
private fun blur(p: IntArray, n: Int, by: Int): IntArray {
    // Sideways, then down.
    fun pass(a: IntArray, dx: Int, dy: Int) = IntArray(n * n) { i ->
        var r = 0; var g = 0; var l = 0
        for (d in -by..by) { val c = a[(i / n + d * dy).coerceIn(0, n - 1) * n + (i % n + d * dx).coerceIn(0, n - 1)]; r += c shr 16 and 255; g += c shr 8 and 255; l += c and 255 }
        val k = 2 * by + 1
        (255 shl 24) or (r / k shl 16) or (g / k shl 8) or (l / k)
    }
    return pass(pass(p, 1, 0), 0, 1)
}

private val melts = android.util.LruCache<String, Pair<ImageBitmap, ImageBitmap>>(8)
/** A cover as only its colors: the whole of it, and as a spot. Kept, so it's there at once the next time. */
internal suspend fun colorsOf(cover: String): Pair<ImageBitmap, ImageBitmap>? = melts[cover] ?: Files.cover(cover, com.nortch.music.cloud.Fine.Small)?.let { withContext(Dispatchers.Default) { runCatching { it.asAndroidBitmap().let { b -> melt(b) to melt(b, true) } }.getOrNull() } }?.also { melts.put(cover, it) }

/** What the cover melts into. While [moving], the colors drift around slowly (a dozen steps a second are enough for that). */
@Composable internal fun Melted(s: Song, moving: Boolean = false) {
    val pics by produceState(s.cover?.let { melts[it] }, s.cover) { value = s.cover?.let { colorsOf(it) } }
    val back by animateColorAsState(Color(s.color), tween(900), label = "back")
    val t = remember { mutableFloatStateOf(0f) }
    val life = LocalLifecycleOwner.current
    LaunchedEffect(moving, life) { if (moving) life.whileSeen { while (true) { delay(80); t.floatValue += 0.08f } } }
    Canvas(Modifier.fillMaxSize()) { drawRect(back.copy(alpha = 0.5f).compositeOver(Color(0xFF0A090D))) }
    Crossfade(pics, animationSpec = tween(800), label = "melt") { p -> if (p != null) Canvas(Modifier.fillMaxSize()) { drift(p.first, p.second, t.floatValue) } }
    // (In a bright look the cover's colors get some of it.)
    theme.top?.let { x -> val low = theme.ink; Canvas(Modifier.fillMaxSize()) { drawRect(Brush.verticalGradient(listOf(x.copy(alpha = 0.42f), low.copy(alpha = 0.72f)))) } }
    val dark = if (theme.top == null) 1f else 0.45f
    Canvas(Modifier.fillMaxSize()) { drawRect(Brush.verticalGradient(listOf(Color(0x1F000000), Color(0x4D000000), Color(0x80000000))), alpha = dark) }
}
/** The whole picture turns, and two soft spots of it go around on their own ways. [t]: seconds. */
private fun DrawScope.drift(all: ImageBitmap, spot: ImageBitmap, t: Float) {
    val side = hypot(size.width, size.height) * 1.04f
    fun put(b: ImageBitmap, z: Float, a: Float = 1f) = drawImage(b, dstOffset = IntOffset((-z / 2).roundToInt(), (-z / 2).roundToInt()), dstSize = IntSize(z.roundToInt(), z.roundToInt()), alpha = a, filterQuality = FilterQuality.Low)
    translate(center.x, center.y) {
        rotate(t * 3.1f, Offset.Zero) { put(all, side) }
        for (i in 0..1) {
            val a = 0.9f + i * 2.6f + t * (if (i == 0) 0.17f else -0.12f)
            translate(cos(a) * size.width * 0.36f, sin(a) * size.height * 0.3f) { rotate(150f * (i + 1) - t * 5f, Offset.Zero) { put(spot, size.width * (1.5f + 0.35f * i), 0.85f) } }
        }
    }
}

/* ---------------- places ---------------- */

/** Where the cover is in the big player, measured: it flies between these. */
internal class Spots {
    var page: LayoutCoordinates? = null
    var big by mutableStateOf(Rect.Zero)
    /** Beside the title, over the words and the list. */
    var thumb by mutableStateOf(Rect.Zero)
    /** The buttons, on the page of the song and under the words. */
    var keys by mutableFloatStateOf(0f)
    var keysLow by mutableFloatStateOf(0f)
    // (Whole pixels: while the page moves the sums end in a different last digit each time, and nothing really changed.)
    fun at(set: (Rect) -> Unit) = Modifier.onGloballyPositioned { c -> page?.takeIf { it.isAttached && c.isAttached }?.let { p -> set(p.localBoundingBoxOf(c, false).let { r -> Rect(r.left.roundToInt().toFloat(), r.top.roundToInt().toFloat(), r.right.roundToInt().toFloat(), r.bottom.roundToInt().toFloat()) }) } }
}

/** A piece of what's drawn, with round corners ([low]: the ones at the bottom). */
internal data class Cut(val l: Float, val t: Float, val r: Float, val b: Float, val round: Float, val low: Float = round) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline = Outline.Rounded(RoundRect(l, t, r, b, CornerRadius(round), CornerRadius(round), CornerRadius(low), CornerRadius(low)))
}

/* ---------------- the looks ---------------- */

internal val LOOKS = listOf("full" to "Full cover", "frame" to "Framed", "record" to "Record")
/** The player's look: the one that's picked, or a heart for whoever somebody made something special for. */
@Composable internal fun lookNow(): String { val p by Prefs.look.collectAsStateWithLifecycle(); return p.ifEmpty { if (Here.gift != null) "heart" else "full" } }

/** From one strength of a color to another between two heights (0 to 1), eased: a straight ramp shows where it begins. */
internal fun ramp(c: Color, from: Float, to: Float, a: Float, b: Float): Brush = Brush.verticalGradient(*Array(11) { i -> val x = i / 10f; mix(from, to, x) to c.copy(alpha = mix(a, b, x * x * (3 - 2 * x)).coerceIn(0f, 1f)) })

/** The cover fades out downwards. [k]: how much (0 to 1). */
internal fun Modifier.fadeDown(k: () -> Float) = drawWithContent {
    drawContent()
    val a = k()
    if (a > 0f) drawRect(ramp(Color.Black, 0.46f, 1f, 1f, 1f - a), blendMode = BlendMode.DstIn)
}

/** A record: black, with grooves and light on them; the cover is its label. */
@Composable internal fun Disc(m: Modifier = Modifier) = Box(m.drawWithCache {
    val r = size.minDimension / 2
    val light = Brush.sweepGradient(0f to Color.Transparent, 0.09f to Color(0x30FFFFFF), 0.18f to Color.Transparent, 0.5f to Color.Transparent, 0.59f to Color(0x26FFFFFF), 0.68f to Color.Transparent, 1f to Color.Transparent)
    onDrawBehind {
        drawCircle(Color(0xFF0B0A0D), r)
        for (i in 0..22) drawCircle(Color.White.copy(alpha = if (i % 6 == 0) 0.085f else 0.035f), r * (0.47f + i * 0.0225f), style = Stroke(1f))
        drawCircle(light, r * 0.985f)
        drawCircle(Color(0x33FFFFFF), r - 1f, style = Stroke(1.5f))
    }
})
/** The arm: beside the record, or on it; it goes inwards with the song. */
@Composable internal fun Arm(on: Boolean, part: () -> Float, m: Modifier = Modifier) {
    val down by animateFloatAsState(if (on) 1f else 0f, spring(0.75f, 90f), label = "arm")
    Canvas(m) {
        val u = size.minDimension / 100f
        val pin = Offset(size.width - 7 * u, 5 * u)
        rotate(mix(-17f, 21f * part() - 6.5f, down), pin) {
            val steel = Color(0xFFD9D4DF)
            val a = Path().apply { moveTo(pin.x, pin.y); lineTo(pin.x, pin.y + 40 * u); cubicTo(pin.x, pin.y + 46 * u, pin.x - 1 * u, pin.y + 48 * u, pin.x - 4 * u, pin.y + 53 * u) }
            translate(1.2f * u, 1.6f * u) { drawPath(a, Color(0x59000000), style = Stroke(2.6f * u, cap = StrokeCap.Round)) }
            drawPath(a, steel, style = Stroke(1.7f * u, cap = StrokeCap.Round))
            rotate(35f, Offset(pin.x - 4 * u, pin.y + 53 * u)) { drawRoundRect(Color(0xFF2A2730), Offset(pin.x - 6.2f * u, pin.y + 51.5f * u), Size(4.4f * u, 8 * u), CornerRadius(1.2f * u)); drawRoundRect(steel, Offset(pin.x - 6.2f * u, pin.y + 51.5f * u), Size(4.4f * u, 8 * u), CornerRadius(1.2f * u), style = Stroke(0.5f * u)) }
        }
        drawCircle(Color(0xFF2A2730), 6 * u, pin); drawCircle(Color(0x66FFFFFF), 6 * u, pin, style = Stroke(0.6f * u)); drawCircle(Color(0xFFD9D4DF), 2.2f * u, pin)
    }
}
/** How far a record has turned. It takes a moment to get going, and to stop. */
@Composable internal fun turning(on: Boolean, want: Boolean): State<Float> {
    val angle = remember { mutableFloatStateOf(0f) }
    val speed = remember { floatArrayOf(0f) }
    val life = LocalLifecycleOwner.current
    LaunchedEffect(on, want, life) {
        if (!want || still) return@LaunchedEffect
        life.whileSeen {
            var last = withFrameNanos { it }
            while (on || speed[0] > 0.4f) {
                val now = withFrameNanos { it }
                val dt = ((now - last) / 1e9f).coerceAtMost(0.1f)
                last = now
                speed[0] += ((if (on) 42f else 0f) - speed[0]) * minOf(1f, dt * 2.4f)
                angle.floatValue = (angle.floatValue + speed[0] * dt) % 360f
            }
        }
    }
    return angle
}

/* ---------------- the songs beside this one ---------------- */

/** The song before this one and the one after it. */
internal fun beside(d: com.nortch.music.play.Heard, song: Map<String, Song>): Pair<Song?, Song?> {
    val n = d.ids.size
    fun at(i: Int) = (if (n < 2) null else if (i in 0 until n) d.ids[i] else if (d.repeat == Player.REPEAT_MODE_ALL) d.ids[(i + n) % n] else null)?.let { song[it] }
    return at(d.index - 1) to at(d.index + 1)
}

/** Turning to the song beside this one: how far the covers are pulled to the side. */
internal class Turn {
    var wide = 1f
    private var last: String? = null
    /** The finger did it already: the new cover is where it should be. */
    private var done = false
    fun begin(s: Song, sides: Pair<Song?, Song?>): Animatable<Float, AnimationVector1D> {
        val from = if (done || last == null || still) 0f else if (sides.first?.id == last) wide else if (sides.second?.id == last) -wide else 0f
        done = false
        last = s.id
        return Animatable(from)
    }
    suspend fun drop(x: Animatable<Float, AnimationVector1D>, speed: Float, sides: Pair<Song?, Song?>) {
        val go = if (x.value < -wide * 0.28f && speed < 600 || speed < -900 && x.value < 0) 1 else if (x.value > wide * 0.28f && speed > -600 || speed > 900 && x.value > 0) -1 else 0
        if (go == 0 || (if (go > 0) sides.second else sides.first) == null) { x.animateTo(0f, spring(0.75f, 420f), speed); return }
        x.animateTo(-go * wide, spring(1f, 520f), speed)
        done = true
        if (go > 0) Deck.next() else Deck.before()
        // (The new song starts from the middle. If none came, this one is back.)
        delay(700)
        done = false
        x.animateTo(0f)
    }
}

/** This song's cover, and the ones beside it while they're pulled in. */
@Composable internal fun Stage(s: Song, sides: Pair<Song?, Song?>, x: Animatable<Float, AnimationVector1D>, turn: Turn, m: Modifier = Modifier, each: @Composable (Song, Boolean) -> Unit) {
    val pulled by remember(x) { derivedStateOf { x.value != 0f } }
    LaunchedEffect(x) { if (x.value != 0f) x.animateTo(0f, spring(0.95f, 240f)) }
    Box(m.onSizeChanged { turn.wide = it.width.toFloat().coerceAtLeast(1f) }) {
        @Composable fun At(i: Int, a: Song) = Box(Modifier.fillMaxSize().graphicsLayer { translationX = x.value + i * turn.wide }, Alignment.Center) { each(a, i == 0) }
        if (pulled) { sides.first?.let { At(-1, it) }; sides.second?.let { At(1, it) } }
        At(0, s)
    }
}

/* ---------------- on its way ---------------- */

/**
 * The cover while it's between two places: the small player, the big cover ([Spots.big]) and beside
 * the title over the words ([Spots.thumb]). [side]: 0 the song, 1 the words or the list.
 */
@Composable internal fun Flying(s: Song, look: String, side: () -> Float, spots: Spots, angle: () -> Float) {
    val end = if (spots.big.isEmpty) spots.thumb else spots.big
    if (end.isEmpty) return
    val w = end.width
    val h = end.height
    val size = with(LocalDensity.current) { Modifier.size(w.toDp(), h.toDp()) }
    val full = look == "full"
    val love = look == "heart"
    // (A heart grows out of the small picture, and back into it.)
    val cut = remember(love) { if (!love) RectangleShape else Heartly({ val k = (Lift.at * (1 - side())).coerceIn(0f, 1f); k * k * (3 - 2 * k) }, { (if (spots.thumb.isEmpty) 0f else side()).let { q -> mix(Lift.artRound / (Lift.art.width / 2).coerceAtLeast(1f), 0.36f, q) } }) }
    Cover(s.cover, size.graphicsLayer {
        val p = Lift.at
        val q = side()
        val big = if (spots.big.isEmpty) spots.thumb else spots.big
        val to = lerp(big, if (spots.thumb.isEmpty) big else spots.thumb, q)
        val from = Lift.art
        val r = if (from.isEmpty) to else lerp(from.translate(Lift.from.left, 0f), to, p)
        val z = r.width / w
        val high = (r.height / z).coerceAtMost(h)
        val top = (h - high) / 2
        val bigRound = if (full) 0f else if (look == "record") big.width / 2 else 16.dp.toPx()
        val round = mix(Lift.artRound, mix(bigRound, 10.dp.toPx(), q), p)
        transformOrigin = TransformOrigin(0f, 0f)
        scaleX = z; scaleY = z
        translationX = r.left; translationY = r.top - top * z
        if (!love) { shape = Cut(0f, top, w, top + high, round / z); clip = true }
        if (look == "frame") shadowElevation = 18.dp.toPx() * p * (1 - q)
        if (full) compositingStrategy = CompositingStrategy.Offscreen
    }.then(if (full) Modifier.fadeDown { Lift.at * (1 - side()) } else if (look == "record") Modifier.graphicsLayer { val k = Lift.at * (1 - side()); rotationZ = (if (angle() > 180) angle() - 360 else angle()) * k * k * k } else Modifier), true, cut)
}
