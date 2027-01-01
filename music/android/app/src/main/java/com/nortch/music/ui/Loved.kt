package com.nortch.music.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.nortch.music.cloud.Cloud
import com.nortch.music.cloud.Song
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// The player as a heart, for whoever somebody made something special for (and whoever made it): the
// cover is cut like one and beats, and the song runs along its edge. And two quick taps on any cover.

/* ---------------- the shape ---------------- */

private const val N = 132
// The edge of a heart, clockwise from the dent at the top; from its middle, half its width is 1.
private val HX = FloatArray(N) { val s = sin(it * 2 * PI / N).toFloat(); val a = abs(s); s * a * sqrt(a) }
private val HY = FloatArray(N) { val t = it * 2 * PI / N; (-(13 * cos(t) - 5 * cos(2 * t) - 2 * cos(3 * t) - cos(4 * t) + 2.54) / 16).toFloat() }

/** Puts a heart in [p], in the middle of [s]; [k] 0: still a picture with [round] corners (1: a circle). */
internal fun heart(p: Path, s: Size, k: Float, round: Float = 0.2f, z: Float = 1f) {
    val h = s.minDimension / 2 * z
    val mx = s.width / 2; val my = s.height / 2
    val c = round.coerceIn(0f, 1f)
    fun at(i: Int, y: Boolean): Float {
        val x1 = HX[i]; val y1 = HY[i]
        if (k >= 1f) return if (y) my + y1 * h else mx + x1 * h
        // Where the same way out of the middle leaves the picture.
        val d = hypot(x1, y1); val ax = abs(x1) / d; val ay = abs(y1) / d
        var t = 1 / max(ax, ay)
        val q = 1 - c
        if (ax * t > q && ay * t > q) t = q * (ax + ay) + sqrt((q * q * (ax + ay) * (ax + ay) - 2 * q * q + c * c).coerceAtLeast(0f))
        return if (y) my + mix(y1 / d * t, y1, k) * h else mx + mix(x1 / d * t, x1, k) * h
    }
    p.rewind()
    var x = at(0, false); var y = at(0, true)
    val lx = at(N - 1, false); val ly = at(N - 1, true)
    p.moveTo((lx + x) / 2, (ly + y) / 2)
    for (i in 0 until N) { val j = (i + 1) % N; val nx = at(j, false); val ny = at(j, true); p.quadraticTo(x, y, (x + nx) / 2, (y + ny) / 2); x = nx; y = ny }
    p.close()
}
/** Between a picture with round corners (0) and a heart (1). Asked while it's drawn: nothing else has to change with it. */
internal class Heartly(private val k: () -> Float, private val round: () -> Float = { 0.2f }) : Shape {
    private val path = Path()
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline { heart(path, size, k(), round()); return Outline.Generic(path) }
}
internal val HEARTLY: Shape = Heartly({ 1f })

/* ---------------- it beats ---------------- */

/** Seconds, for as long as something plays. */
@Composable internal fun beats(on: Boolean): FloatState {
    val t = remember { mutableFloatStateOf(0f) }
    val life = LocalLifecycleOwner.current
    LaunchedEffect(on, life) {
        if (!on || still) return@LaunchedEffect
        life.whileSeen { var last = withFrameNanos { it }; while (true) { val n = withFrameNanos { it }; if (!Lift.moves) t.floatValue += ((n - last) / 1e9f).coerceAtMost(0.1f); last = n } }
    }
    return t
}
private fun bump(p: Float, from: Float, long: Float) = if (p < from || p > from + long) 0f else sin((p - from) / long * PI.toFloat())
/** As a heart does it: one big, one small, and a rest. */
internal fun pulse(t: Float): Float { val p = t / 1.05f % 1f; return bump(p, 0f, 0.2f) + 0.55f * bump(p, 0.23f, 0.22f) }

/** What's around the cover: a glow, waves that leave with every beat, small hearts, and the song along the edge. */
@Composable internal fun Around(t: FloatState, part: () -> Float, m: Modifier = Modifier) {
    val edge = remember { Path() }
    val run = remember { Path() }
    val small = remember { Path().apply { moveTo(0f, 9f); cubicTo(-15f, -1.5f, -9f, -13f, 0f, -5.5f); cubicTo(9f, -13f, 15f, -1.5f, 0f, 9f); close() } }
    val measure = remember { PathMeasure() }
    val done = remember { floatArrayOf(-1f, 0f) }
    val glow = if (theme.top != null) Color.White else Hot
    val spark = if (theme.top != null) Color.White else Hot
    Canvas(m) {
        val s = t.floatValue
        drawCircle(Brush.radialGradient(listOf(glow.copy(alpha = 0.26f + 0.1f * pulse(s)), Color.Transparent), center, size.minDimension * 0.66f), size.minDimension * 0.66f)
        if (done[1] != size.minDimension) { heart(edge, size, 1f, z = 0.955f); measure.setPath(edge, true); done[0] = -1f; done[1] = size.minDimension }
        // (Two waves at a time.)
        if (s > 0f) for (k in 0..1) { val age = (s / 1.05f % 1f + k) / 2f; scale(1f + 0.2f * age, 1f + 0.2f * age, center) { drawPath(edge, glow.copy(alpha = 0.3f * (1 - age) * (1 - age)), style = Stroke(2.dp.toPx())) } }
        drawPath(edge, Color.White.copy(alpha = 0.26f), style = Stroke(3.dp.toPx()))
        val p = part()
        if (abs(p - done[0]) > 0.0004f) { run.rewind(); measure.getSegment(0f, measure.length * p, run, true); done[0] = p }
        if (p > 0.001f) {
            drawPath(run, Color.White, style = Stroke(4.4f.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            val head = measure.getPosition(measure.length * p)
            val z = 0.95f * density * (1 + 0.16f * pulse(s))
            translate(head.x, head.y) { scale(z * 1.25f, z * 1.25f, Offset.Zero) { drawPath(small, Color(0xFFFF4F8B)) }; scale(z * 1.25f, z * 1.25f, Offset.Zero) { drawPath(small, Color.White, style = Stroke(2.6f)) } }
        }
        // Small ones leave at the sides, one after the other.
        if (s > 0f) for (i in 0..5) {
            val a = (s / 4.2f + i / 6f) % 1f
            val side = if (i % 2 == 0) -1 else 1
            val x = center.x + side * size.width * (0.43f + 0.05f * (i % 3)) + sin(a * 7f + i) * 7.dp.toPx()
            val y = center.y + size.height * (0.26f - 0.62f * a)
            val z = density * (0.45f + 0.13f * (i * 5 % 3)) * minOf(1f, a * 6)
            translate(x, y) { rotate(side * (10f - 24f * a), Offset.Zero) { scale(z, z, Offset.Zero) { drawPath(small, spark.copy(alpha = (0.75f * minOf(1f, (1 - a) * 2.2f)).coerceIn(0f, 1f))) } } }
        }
    }
}

/* ---------------- two quick taps ---------------- */

/** The heart that comes when a cover is tapped twice. */
internal class Burst {
    var at by mutableStateOf(Offset.Unspecified)
    val z = Animatable(0f)
    val gone = Animatable(0f)
    var turn = 0f
    private var job: Job? = null
    fun go(scope: CoroutineScope, p: Offset) {
        job?.cancel()
        job = scope.launch {
            at = p; turn = (Random.nextFloat() - 0.5f) * 36f
            gone.snapTo(0f); z.snapTo(0.3f)
            z.animateTo(1f, spring(0.42f, Spring.StiffnessMediumLow))
            delay(160)
            gone.animateTo(1f, tween(380))
            at = Offset.Unspecified
        }
    }
}
@Composable internal fun BurstHeart(b: Burst) {
    if (b.at == Offset.Unspecified) return
    val p = remember { Path() }
    Canvas(Modifier.fillMaxSize()) {
        val g = b.gone.value
        val w = 108.dp.toPx()
        if (p.isEmpty) heart(p, Size(w, w), 1f)
        translate(b.at.x - w / 2, b.at.y - w / 2 - 46.dp.toPx() * g) { rotate(b.turn * (1 - 0.4f * g), Offset(w / 2, w / 2)) { scale(b.z.value * (1 + 0.25f * g), b.z.value * (1 + 0.25f * g), Offset(w / 2, w / 2)) {
            drawPath(p, Brush.linearGradient(listOf(Color(0xFFFF9CC0), Color(0xFFFF4F8B)), Offset(0f, 0f), Offset(w, w)), alpha = 1 - g)
            drawPath(p, Color.White, alpha = 1 - g, style = Stroke(5.dp.toPx(), join = StrokeJoin.Round))
        } } }
    }
}
/** Tapped twice, the song is liked. (It never takes a like away: that's the small heart's.) */
internal fun Modifier.lovedByTaps(s: Song, b: Burst) = composed {
    val scope = rememberCoroutineScope()
    val buzz = LocalHapticFeedback.current
    pointerInput(s.id) {
        detectTapGestures(onDoubleTap = { p ->
            buzz.performHapticFeedback(HapticFeedbackType.LongPress)
            if (s.id !in Cloud.now.liked) Cloud.like(s.id, true)
            Mood.feel("liked")
            b.go(scope, p)
        })
    }
}
