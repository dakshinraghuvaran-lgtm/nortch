package com.nortch.music.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.size
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

// A face of her own: still a text face, (• ᵕ •), but every part of it lives. It blinks, looks at the
// finger, laughs, blushes, sends kisses, falls asleep, and when it's held, it hugs back. Only whoever
// somebody made something special for has one.
//
// It's drawn as a few lines, and moves only for a moment at a time: in between nothing has to be drawn.

/* ---------------- how it can look ---------------- */

// A line of five points: an eye or the mouth. Any of them can turn into any other.
private fun line(vararg p: Float) = p
private val DOT = line(-1.2f, 0f, -0.6f, 0f, 0f, 0f, 0.6f, 0f, 1.2f, 0f)
private val UP = line(-11f, 5f, -7f, -3f, 0f, -6.5f, 7f, -3f, 11f, 5f)
private val LOW = line(-11f, -3f, -7f, 3.5f, 0f, 6.5f, 7f, 3.5f, 11f, -3f)
private val FLAT = line(-10f, 1f, -5f, 1.5f, 0f, 1.7f, 5f, 1.5f, 10f, 1f)
private val TIGHT = line(-9f, -9.5f, -0.5f, -5f, 8.5f, 0f, -0.5f, 5f, -9f, 9.5f)
private val SMILE = line(-10f, -2.5f, -5.6f, 2.8f, 0f, 4.8f, 5.6f, 2.8f, 10f, -2.5f)
private val GRIN = line(-17f, -4f, -10f, 5f, 0f, 8.5f, 10f, 5f, 17f, -4f)
private val CAT = line(-13f, -3f, -6.6f, 5f, 0f, -3f, 6.6f, 5f, 13f, -3f)
private val SAD = line(-10f, 5.5f, -5.6f, 0.4f, 0f, -1.6f, 5.6f, 0.4f, 10f, 5.5f)
private val SMALL = line(-3f, 1f, -1.5f, 1f, 0f, 1f, 1.5f, 1f, 3f, 1f)

private fun flip(a: FloatArray) = FloatArray(10) { i -> if (i % 2 == 0) -a[i] else a[i] }

// Where each number is.
private const val EL = 0; private const val ER = 10; private const val WIDE_L = 20; private const val WIDE_R = 21
private const val MOUTH = 22; private const val THICK = 32; private const val OPEN = 33
private const val LOVE = 34; private const val BLUSH = 35; private const val ARMS = 36; private const val HUG = 37; private const val PEEK = 38
private const val TILT = 39; private const val X = 40; private const val Y = 41; private const val BIG = 42; private const val TEAR = 43; private const val LOOK_X = 44; private const val LOOK_Y = 45
private const val ALL = 46

/** One way to look. [wide]: how thick the eyes are (dots are thick). */
private fun pose(
    left: FloatArray = DOT, right: FloatArray = flip(left), wide: Float = 15f, wideR: Float = wide, mouth: FloatArray = SMILE, thick: Float = 5.5f, open: Float = 0f,
    love: Float = 0f, blush: Float = 0.45f, arms: Float = 0f, hug: Float = 0f, peek: Float = 0f, tilt: Float = 0f, y: Float = 0f, big: Float = 1f, tear: Float = 0f,
) = FloatArray(ALL).also { p ->
    left.copyInto(p, EL); right.copyInto(p, ER); mouth.copyInto(p, MOUTH)
    p[WIDE_L] = wide; p[WIDE_R] = wideR; p[THICK] = thick; p[OPEN] = open; p[LOVE] = love; p[BLUSH] = blush; p[ARMS] = arms; p[HUG] = hug; p[PEEK] = peek
    p[TILT] = tilt; p[Y] = y; p[BIG] = big; p[TEAR] = tear
}
private val LENS = Color(0xFF0B080D)
private val LOOKS2 = mapOf(
    "calm" to pose(),
    "happy" to pose(UP, wide = 6f, mouth = GRIN, blush = 0.8f),
    "laugh" to pose(TIGHT, wide = 6f, mouth = GRIN, open = 1f, blush = 0.9f),
    "love" to pose(love = 1f, wide = 0f, mouth = GRIN, blush = 1f),
    "shy" to pose(LOW, wide = 6f, mouth = CAT, blush = 1f, tilt = -7f, y = 2f),
    "wink" to pose(DOT, UP, wide = 15f, wideR = 6f, mouth = GRIN, blush = 0.8f, tilt = 7f),
    "kiss" to pose(UP, wide = 6f, mouth = SMALL, thick = 9f, blush = 1f, tilt = 5f),
    "oh" to pose(wide = 21f, mouth = SMALL, thick = 12f, blush = 0.5f, y = -4f),
    "cat" to pose(mouth = CAT, blush = 0.7f),
    "peek" to pose(wide = 15f, mouth = CAT, blush = 0.9f, arms = 1f, peek = 1f),
    "open" to pose(UP, wide = 6f, mouth = GRIN, open = 0.5f, blush = 1f, arms = 1f, big = 1.06f),
    "hug" to pose(UP, wide = 6f, mouth = GRIN, blush = 1f, arms = 1f, hug = 1f, big = 1.02f),
    "sing" to pose(UP, wide = 6f, mouth = SMILE, open = 0.75f, blush = 0.7f),
    "sleepy" to pose(LOW, wide = 6f, mouth = SMALL, thick = 7f, blush = 0.6f, tilt = 9f, y = 3f),
    "smirk" to pose(line(-10f, 0.5f, -5f, -1.5f, 0f, -2f, 5f, -1.5f, 10f, 0.5f), wide = 8f, mouth = line(-9f, 2.5f, -4f, 3.4f, 1f, 2.6f, 6f, -0.6f, 10f, -5.5f), blush = 0.2f),
    "fierce" to pose(line(-11f, -6.5f, -5.5f, -3.6f, 0f, -1f, 5f, 1.6f, 10f, 4.4f), wide = 8.5f, mouth = GRIN, open = 0.45f, blush = 0.15f),
    "sad" to pose(wide = 17f, mouth = SAD, blush = 0.35f, tear = 1f, tilt = -4f, y = 3f),
)

/* ---------------- what makes it move ---------------- */

private class Float1(val what: Char, val x: Float, val y: Float, val from: Long, val side: Float, val z: Float)

class Being internal constructor(private val rest: () -> String) {
    private val now = (LOOKS2["calm"] ?: pose()).copyOf()
    private val speed = FloatArray(ALL)
    private var want = now
    private var until = 0L
    private val floats = ArrayList<Float1>()
    private val wake = Channel<Unit>(Channel.CONFLATED)
    internal var frame by mutableIntStateOf(0)
    private var shut = 0f
    private var party = 0f
    private var worn = ""
    private var on = 0f
    internal var held = false
    internal var hat = false
    /** What it wears: "" | bow | flower | cat | bunny | glasses | crown. */
    internal var wears by mutableStateOf("")
    internal var beat = false
    /** What it dances with (Body.kt), and how far that has come out of the face. */
    internal val limbs = Limbs()
    internal var dancing = false
    internal var body = false
    internal var grown = 0f
    /** The other one: dances on the same beats. */
    internal var partner: Being? = null
        set(v) { field = v; v?.other = limbs }
    private var other: Limbs? = null
    /** Seconds it has been drawn for: what flickers around it goes by that. */
    internal var clock = 0f
    internal var leads = true
    /** How long ago a word was sung (ms), or less than 0. */
    internal var sings: () -> Long = { -1L }
    internal var rosy = 0f
    internal var shades = 0f
    internal var fire = 0f
    internal var level = 0f
    private var voice = 0f
    private val ear = com.nortch.music.play.Beat.Now()
    private var since = 9f
    private var noted = 0
    internal var look = Offset.Zero

    init { want = LOOKS2[rest()] ?: now; want.copyInto(now) }
    /** (For pictures: at once.) */
    internal fun be(name: String) { want = LOOKS2.getValue(name); want.copyInto(now); party = if (hat) 1f else 0f; worn = wears; on = 1f; until = Long.MAX_VALUE; frame++ }

    /** A feeling for a while, then how it was. */
    fun feel(name: String, ms: Long = 2200) { LOOKS2[name]?.let { want = it; until = time() + ms; if (!held) speed[BIG] += 2.2f; wake.trySend(Unit) } }
    /** A jump, a shake. */
    fun push(up: Float = 0f, turn: Float = 0f) { speed[Y] -= up; speed[TILT] += turn; wake.trySend(Unit) }
    fun float(what: Char, n: Int = 1) { val t = time(); repeat(n) { floats += Float1(what, 36f + Random.nextFloat() * 34f, -16f, t + it * 190L, Random.nextFloat() - 0.3f, 0.8f + Random.nextFloat() * 0.5f) }; wake.trySend(Unit) }
    internal fun stir() { wake.trySend(Unit) }

    private fun time() = android.os.SystemClock.uptimeMillis()

    /** One picture of the dance: a beat of the song gives it its next place. */
    private fun dance(dt: Float) {
        com.nortch.music.play.Beat.look(ear)
        since += dt
        limbs.thump += (ear.low - limbs.thump) * minOf(1f, dt * 22)
        level += (ear.all - level) * minOf(1f, dt * 14)
        if (leads) {
            val falls = if (ear.there) ear.hit > 0f && since > limbs.slow || since > limbs.slow + 0.75f else since > maxOf(0.55f, limbs.slow)
            if (falls) { since = 0f; val s = if (ear.hit > 0f) ear.hit else 0.5f; step(s); partner?.step(s) }
            else if (ear.hit > 0f) { speed[Y] += 34f * ear.hit; partner?.let { it.speed[Y] += 34f * ear.hit } }
        }
        val age = sings()
        voice = if (age in 0..110) minOf(1f, voice + dt * 16) else maxOf(if (age in 0..260) 0.35f else 0f, voice - dt * 5.5f)
        if (!leads) return
        // Nobody sings: notes. In love: hearts.
        if (since == 0f && ++noted % 4 == 0) { if (limbs.vibe == "love") { float('h'); partner?.float('h') } else if (age < 0 || age > 2500) float('n') }
    }
    /** Music: it dances. Silence: it stands there, and waits. */
    /** (Where nothing moves: it just stands there.) */
    internal fun stand() { grown = if (body) 1f else 0f; if (body) { want = LOOKS2.getValue("happy"); want.copyInto(now); on = 1f; worn = wears }; frame++ }
    internal fun dance(now: Boolean) { if (now == dancing) return; dancing = now; if (!now) { limbs.rest(); voice = 0f }; stir() }
    private fun step(s: Float) { if (leads) limbs.beat(s) else limbs.same(other ?: return, s); speed[BIG] += 0.9f * s; speed[Y] += 50f * s }
    /** Body, blush, sunglasses and flames come and go. */
    private fun ease(dt: Float) {
        val love = dancing && (limbs.vibe == "love")
        rosy += ((if (love) 1f else 0f) - rosy) * minOf(1f, dt * 4)
        shades += ((if (dancing && limbs.vibe == "fire" && limbs.face == "smirk") 1f else 0f) - shades) * minOf(1f, dt * 11)
        fire += ((if (dancing && limbs.vibe == "fire") 1f else 0f) - fire) * minOf(1f, dt * 3.5f)
        grown += ((if (body) 1f else 0f) - grown) * minOf(1f, dt * 9)
        if (!dancing) { voice *= 0.8f; level *= 0.94f; limbs.thump *= 0.94f }
    }
    private fun eased() = dancing || abs(grown - if (body) 1f else 0f) < 0.004f && rosy < 0.01f && shades < 0.01f && fire < 0.01f
    /** What its face does by itself. */
    private fun calmly() = LOOKS2[if (!dancing) rest() else limbs.face ?: when (limbs.vibe) { "love" -> "love"; "fire" -> "smirk"; "sad" -> "sad"; "calm" -> "calm"; else -> "happy" }]
    /** (For pictures.) */
    internal fun pose(move: String, k: Int, vibe: String, sung: Boolean = false, part: Float = 0f) { body = true; grown = 1f; dancing = true; limbs.vibe = vibe; limbs.be(move, k, part); want = calmly() ?: want; want.copyInto(now); rosy = if (vibe == "love") 1f else 0f; shades = if (vibe == "fire" && limbs.face == "smirk") 1f else 0f; fire = if (vibe == "fire") 1f else 0f; level = 0.8f; limbs.thump = 0.7f; voice = if (sung) 1f else 0f; now[OPEN] = maxOf(now[OPEN], voice); on = 1f; worn = wears; until = Long.MAX_VALUE; frame++ }
    /** Tapped while it dances. */
    internal fun poke() { val p = listOf("laugh", "love", "wink", "oh", "kiss", "cat").random(); feel(p, 1100); push(up = -130f); if (p == "love" || p == "kiss") float('h', 4) else float('n', 2); stir() }
    /** Where its mouth is, from the middle of its face. */
    internal fun mouth(): Offset = if (grown > 0.5f) Offset(limbs.headX + now[X], 18f + limbs.headY + now[Y] + limbs.hop) else Offset(now[X], 18f + now[Y])

    internal suspend fun live() {
        var blink = time() + 1500
        var act = time() + 5000 + Random.nextLong(3000)
        while (true) {
            // Asleep until something happens, or it's time to blink or to do something small.
            val calm = time()
            if (calm >= until && !held) want = calmly() ?: want
            if (!moving(calm)) { withTimeoutOrNull((minOf(blink, act) - calm).coerceAtLeast(16)) { wake.receive() }; if (held || until > time()) want.let { } else want = calmly() ?: want }
            var last = withFrameNanos { it }
            var shutFrom = 0L
            if (time() >= blink && !dancing) { shutFrom = time(); blink = shutFrom + 2300 + Random.nextLong(2600) }
            if (time() >= act) { act = time() + 6500 + Random.nextLong(5000); if (!dancing) small() }
            do {
                if (dancing && com.nortch.music.Prefs.small) withFrameNanos { }
                // (A dance has no end: whoever waits for the screen to come to rest shouldn't wait for it.)
                val n = if (dancing) withInfiniteAnimationFrameNanos { it } else withFrameNanos { it }
                val dt = ((n - last) / 1e9f).coerceIn(0.001f, 0.034f)
                last = n
                val t = time()
                clock += dt
                if (dancing) dance(dt)
                ease(dt)
                if (t >= until && !held) want = calmly() ?: want
                if (dancing && t >= blink) { shutFrom = t; blink = t + 2300 + Random.nextLong(2600) }
                shut = if (shutFrom > 0 && t - shutFrom < 190) sin((t - shutFrom) / 190f * PI.toFloat()) else { shutFrom = 0; 0f }
                party += ((if (hat) 1f else 0f) - party) * minOf(1f, dt * 7)
                // (Something else to wear: the old goes, the new pops on.)
                if (worn != wears) { on = 0f; worn = wears }
                on += (1f - on) * minOf(1f, dt * 9)
                // (Small steps, or a slow phone makes the springs jump.)
                val steps = if (dt > 0.02f) 3 else if (dt > 0.012f) 2 else 1
                repeat(steps) { step1(dt / steps); if (body) limbs.step(dt / steps) }
                floats.removeAll { t - it.from > 1700 }
                frame++
            } while (moving(t) || shutFrom > 0 || beat && t < until || dancing)
            wake.tryReceive()
        }
    }
    private fun small() { when (Random.nextInt(5)) { 0 -> feel("wink", 900); 1 -> push(up = 150f); 2 -> push(turn = 130f); 3 -> feel("cat", 1400); else -> feel("happy", 1300) } }
    private fun target(i: Int) = want[i] + when (i) { LOOK_X -> look.x * 7f; LOOK_Y -> look.y * 5f; TILT -> look.x * 5f; OPEN -> maxOf(0f, voice - want[OPEN]); else -> 0f }
    private fun step1(dt: Float) {
        for (i in 0 until ALL) {
            // What the whole face does swings; eyes and mouth hurry.
            val k = when (i) { TILT, Y, BIG, X -> 210f; HUG, ARMS, PEEK -> 190f; else -> 420f }
            val d = when (i) { TILT, Y, BIG, X -> 11f; HUG, ARMS, PEEK -> 21f; else -> 34f }
            speed[i] += (k * (target(i) - now[i]) - d * speed[i]) * dt
            now[i] += speed[i] * dt
        }
    }
    private fun moving(t: Long): Boolean {
        if (!eased() || body && limbs.moving()) return true
        if (floats.isNotEmpty() || worn != wears || on < 0.99f || abs(party - if (hat) 1f else 0f) > 0.01f) return true
        for (i in 0 until ALL) { val e = if (i == LOVE || i == BLUSH || i in ARMS..PEEK || i == BIG || i == TEAR || i == OPEN) 0.004f else 0.06f; if (abs(target(i) - now[i]) > e || abs(speed[i]) > e * 8) return true }
        return false
    }

    /* ---------------- drawn ---------------- */

    private val path = Path()
    private val heart = Path().apply { moveTo(0f, 9f); cubicTo(-15f, -1.5f, -9f, -13f, 0f, -5.5f); cubicTo(9f, -13f, 15f, -1.5f, 0f, 9f); close() }

    /** A soft line through the five points. */
    private fun DrawScope.soft(i: Int, at: Offset, w: Float, c: Color, flat: Float = 1f) {
        if (w < 0.3f) return
        path.rewind()
        fun x(k: Int) = at.x + now[i + 2 * k]
        fun y(k: Int) = at.y + now[i + 2 * k + 1] * flat
        path.moveTo(x(0), y(0))
        for (k in 0..3) {
            val a = (k - 1).coerceAtLeast(0); val b = (k + 2).coerceAtMost(4)
            path.cubicTo(x(k) + (x(k + 1) - x(a)) / 6, y(k) + (y(k + 1) - y(a)) / 6, x(k + 1) - (x(b) - x(k)) / 6, y(k + 1) - (y(b) - y(k)) / 6, x(k + 1), y(k + 1))
        }
        drawPath(path, c, style = Stroke(w, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
    private fun DrawScope.eye(i: Int, at: Offset, w: Float, c: Color) {
        val l = now[LOVE].coerceIn(0f, 1.3f)
        // (Shut, a dot is a line.)
        if (w > 9f && shut > 0.02f) withTransform({ scale(1f + 0.35f * shut, 1f - 0.86f * shut, at) }) { soft(i, at, w, c) } else soft(i, at, w, c)
        // A light in round eyes.
        if (w > 11f && shut < 0.5f) drawCircle(Color.White.copy(alpha = 0.9f), w * 0.15f, at + Offset(-w * 0.16f, -w * 0.2f))
        if (l > 0.03f) translate(at.x, at.y) { scale(l * 1.12f * (1 + 0.08f * sin(frame * 0.28f)), l * 1.12f * (1 + 0.08f * sin(frame * 0.28f)), Offset.Zero) { drawPath(heart, c) } }
    }
    private fun DrawScope.arm(side: Int, c: Color, skin: Color) {
        val a = now[ARMS].coerceIn(0f, 1.2f)
        if (a < 0.02f) return
        val h = now[HUG].coerceIn(0f, 1.1f); val p = now[PEEK].coerceIn(0f, 1.05f)
        val sx = side * 72f; val sy = 20f
        // Open and up; closed around a heart; or over the eyes.
        fun mix3(o: Float, hug: Float, peek: Float) = o * (1 - h) * (1 - p) + hug * h + peek * p * (1 - h)
        val ex = sx + (mix3(side * 101f, side * 15f, side * 31f) - sx) * a
        val ey = sy + (mix3(-19f, 42f, -5f) - sy) * a
        val mx = sx + (mix3(side * 96f, side * 58f, side * 62f) - sx) * a
        val my = sy + (mix3(14f, 47f, 24f) - sy) * a
        path.rewind(); path.moveTo(sx, sy); path.quadraticTo(mx, my, ex, ey)
        drawPath(path, c, style = Stroke(6.5f, cap = StrokeCap.Round))
        val r = 5f + 10.5f * p
        if (p > 0.05f) { drawCircle(c, r + 1.5f, Offset(ex, ey)); for (k in -1..1) drawLine(skin, Offset(ex + k * 5f, ey - r * 0.75f), Offset(ex + k * 5f, ey - r * 0.1f), 1.8f, StrokeCap.Round) }
        else drawCircle(c, r, Offset(ex, ey))
    }

    private fun DrawScope.shape(fill: Color?, edge: Color?, w: Float = 4f, make: Path.() -> Unit) { path.rewind(); path.make(); if (fill != null) drawPath(path, fill); if (edge != null) drawPath(path, edge, style = Stroke(w, cap = StrokeCap.Round, join = StrokeJoin.Round)) }
    /** What it wears, in the same few lines as the rest of it. */
    private fun DrawScope.wear(what: String, k: Float, c: Color, cheek: Color, skin: Color, lx: Float) {
        when (what) {
            "bow" -> withTransform({ translate(40f, -42f); rotate(16f, Offset.Zero); scale(k, k, Offset.Zero) }) {
                for (s in intArrayOf(-1, 1)) shape(cheek, c, 3.6f) { moveTo(0f, 0f); cubicTo(s * 8f, -13f, s * 24f, -15f, s * 23f, -2f); cubicTo(s * 24f, 13f, s * 8f, 11f, 0f, 0f); close() }
                drawCircle(c, 5.2f, Offset.Zero)
            }
            "flower" -> withTransform({ translate(44f, -40f); rotate(10f, Offset.Zero); scale(k, k, Offset.Zero) }) {
                for (i in 0..4) { val a = i * 2 * PI.toFloat() / 5 - PI.toFloat() / 2; val o = Offset(kotlin.math.cos(a) * 9.5f, sin(a) * 9.5f); drawCircle(c, 8.6f, o); drawCircle(cheek, 6.2f, o) }
                drawCircle(Color(0xFFFFD36E), 5.6f, Offset.Zero)
            }
            "cat" -> for (s in intArrayOf(-1, 1)) withTransform({ translate(s * 36f, -37f); rotate(s * 14f, Offset.Zero); scale(k, k, Offset(0f, 8f)) }) {
                shape(skin, c, 5f) { moveTo(-15f, 7f); quadraticTo(-9f, -18f, s * 3f, -21f); quadraticTo(11f, -14f, 15f, 7f) }
                shape(cheek, null) { moveTo(-6f, 3f); quadraticTo(-3f, -9f, s * 2f, -11f); quadraticTo(5f, -7f, 7f, 3f); close() }
            }
            "bunny" -> for (s in intArrayOf(-1, 1)) withTransform({ translate(s * 21f, -41f); rotate(s * (13f + 3f * sin(frame * 0.05f)), Offset(0f, 8f)); scale(k, k, Offset(0f, 8f)) }) {
                shape(skin, c, 5f) { moveTo(-8f, 7f); cubicTo(-13f, -12f, -8f, -30f, 0f, -30f); cubicTo(8f, -30f, 13f, -12f, 8f, 7f) }
                shape(cheek, null) { moveTo(-3f, 2f); cubicTo(-6f, -9f, -4f, -21f, 0f, -21f); cubicTo(4f, -21f, 6f, -9f, 3f, 2f); close() }
            }
            "glasses" -> withTransform({ translate(lx, now[LOOK_Y] - 7f - 26f * (1 - k)) }) {
                for (s in intArrayOf(-1, 1)) { drawCircle(Color.White.copy(alpha = 0.16f * k), 20f, Offset(s * 31f, 0f)); drawCircle(cheek.copy(alpha = k.coerceIn(0f, 1f)), 20f, Offset(s * 31f, 0f), style = Stroke(4.4f)) }
                drawLine(cheek.copy(alpha = k.coerceIn(0f, 1f)), Offset(-11f, -2f), Offset(11f, -2f), 4.4f, StrokeCap.Round)
            }
            "crown" -> withTransform({ translate(0f, -45f); scale(k, k, Offset(0f, 6f)) }) {
                shape(Color(0xFFFFD36E), c, 4f) { moveTo(-22f, 5f); lineTo(-25f, -15f); lineTo(-12f, -5f); lineTo(0f, -21f); lineTo(12f, -5f); lineTo(25f, -15f); lineTo(22f, 5f); close() }
                drawCircle(cheek, 3.4f, Offset(0f, -4f))
            }
            "phones" -> withTransform({ scale(k, k, Offset(0f, -4f)) }) {
                drawPath(Path().apply { moveTo(-73f, -4f); cubicTo(-70f, -60f, 70f, -60f, 73f, -4f) }, c, style = Stroke(6f, cap = StrokeCap.Round))
                for (s in intArrayOf(-1, 1)) { drawRoundRect(cheek, Offset(s * 74f - 9f, -12f), Size(18f, 33f), CornerRadius(8f)); drawRoundRect(c, Offset(s * 74f - 9f, -12f), Size(18f, 33f), CornerRadius(8f), style = Stroke(4f)) }
            }
            "leaf" -> withTransform({ translate(0f, -42f); rotate(5f * sin(frame * 0.04f), Offset(0f, 9f)); scale(k, k, Offset(0f, 9f)) }) {
                drawLine(c, Offset(0f, 9f), Offset(0f, -3f), 4.4f, StrokeCap.Round)
                for (s in intArrayOf(-1, 1)) shape(Color(0xFF8FE0AE), c, 3.6f) { moveTo(0f, -3f); cubicTo(s * 3f, -15f, s * 15f, -19f, s * 24f, -16f); cubicTo(s * 24f, -6f, s * 13f, 1f, 0f, -3f); close() }
            }
        }
    }

    /** The face by itself. [arms]: with its own small ones. */
    private fun DrawScope.head(c: Color, cheek: Color, skin: Color, arms: Boolean) {
        val z = now[BIG]
        withTransform({ translate(now[X], now[Y] + 6f); rotate(now[TILT], Offset(0f, 30f)); scale(z, z, Offset(0f, 30f)) }) {
            // ( and )
            for (s in intArrayOf(-1, 1)) { path.rewind(); path.moveTo(s * 62f, -39f); path.cubicTo(s * 84f, -17f, s * 84f, 17f, s * 62f, 39f); drawPath(path, c, style = Stroke(7f, cap = StrokeCap.Round)) }
            val b = now[BLUSH].coerceIn(0f, 1f)
            if (rosy > 0.02f) for (s in intArrayOf(-1, 1)) { drawOval(cheek.copy(alpha = 0.3f * rosy), Offset(s * 45f - 15f, 7f), Size(30f, 19f)); drawOval(cheek.copy(alpha = 0.34f * rosy), Offset(s * 45f - 10f, 10.5f), Size(20f, 12f)) }
            for (s in intArrayOf(-1, 1)) for (k in 0..1) drawLine(cheek.copy(alpha = b), Offset(s * 49f + k * 7f - 3f, 13f), Offset(s * 49f + k * 7f - 7f, 20f), 4f, StrokeCap.Round)
            val lx = now[LOOK_X]; val ly = now[LOOK_Y]
            if ((now[PEEK] < 0.75f || now[HUG] > 0.5f) && shades < 0.6f) { eye(EL, Offset(-31f + lx, -7f + ly), now[WIDE_L], c); eye(ER, Offset(31f + lx, -7f + ly), now[WIDE_R], c) }
            val tear = now[TEAR].coerceIn(0f, 1f)
            if (tear > 0.05f) for (s in intArrayOf(-1, 1)) drawCircle(Color(0xFF9FD3FF).copy(alpha = tear), 4.2f * tear, Offset(s * 34f, 9f + 3f * sin(frame * 0.12f + s)))
            // The mouth, and how wide it's open.
            val m = Offset(lx * 0.7f, 16f + ly * 0.7f)
            val o = now[OPEN].coerceIn(0f, 1.2f) * (if (beat) 0.72f + 0.28f * sin(frame * 0.33f) else 1f)
            if (o > 0.04f) {
                // (A sad song comes out of a round, small mouth.)
                if (dancing && limbs.vibe == "sad") { drawOval(c, Offset(m.x - 8f - 2f * o, m.y - 3f), Size(16f + 4f * o, 7f + 15f * o)); drawOval(cheek, Offset(m.x - 4f, m.y - 1f + 8f * o), Size(8f, 6f * o)) } else {
                val w = 12.5f
                path.rewind(); path.moveTo(m.x - w, m.y - 3f); path.quadraticTo(m.x, m.y + 1f, m.x + w, m.y - 3f)
                path.cubicTo(m.x + w, m.y + 20f * o, m.x - w, m.y + 20f * o, m.x - w, m.y - 3f); path.close()
                drawPath(path, c, style = Fill); drawPath(path, c, style = Stroke(4f, join = StrokeJoin.Round))
                if (o > 0.4f) drawCircle(cheek, 5f * o, Offset(m.x, m.y + 9.5f * o))
                }
            } else soft(MOUTH, m, now[THICK], c)
            val h = if (arms) now[HUG].coerceIn(0f, 1.2f) else 0f
            if (h > 0.05f) translate(0f, 43f) { scale(1.75f * h * (1 + 0.07f * sin(frame * 0.22f)), 1.75f * h * (1 + 0.07f * sin(frame * 0.22f)), Offset.Zero) { drawPath(heart, cheek) } }
            if (worn.isNotEmpty() && party < 0.5f) wear(worn, on, c, cheek, skin, lx)
            if (shades > 0.02f) translate(lx, ly - 7f - 46f * (1 - shades)) {
                val k = shades.coerceIn(0f, 1f)
                for (s in intArrayOf(-1, 1)) { path.rewind(); path.moveTo(s * 7f, -11f); path.lineTo(s * 57f, -14f); path.cubicTo(s * 58f, 4f, s * 49f, 14f, s * 32f, 14f); path.cubicTo(s * 15f, 14f, s * 8f, 3f, s * 7f, -11f); path.close(); drawPath(path, LENS, k); drawPath(path, c, k, Stroke(4.6f, join = StrokeJoin.Round)) }
                drawLine(c, Offset(-10f, -10.5f), Offset(10f, -10.5f), 6.5f, StrokeCap.Round, alpha = k)
                for (s in intArrayOf(-1, 1)) { drawLine(Color.White, Offset(s * 31f - 9f, 5f), Offset(s * 31f, -6f), 3.4f, StrokeCap.Round, alpha = k * 0.9f); drawLine(Color.White, Offset(s * 31f + 1f, 5f), Offset(s * 31f + 7f, -2.5f), 2.2f, StrokeCap.Round, alpha = k * 0.7f) }
            }
            if (arms) { arm(-1, c, skin); arm(1, c, skin) }
            if (party > 0.02f) translate(0f, -40f) { rotate(-9f, Offset.Zero) { scale(party, party, Offset.Zero) {
                path.rewind(); path.moveTo(-17f, 2f); path.lineTo(0f, -27f); path.lineTo(17f, 2f); path.close()
                drawPath(path, cheek); drawPath(path, c, style = Stroke(4f, join = StrokeJoin.Round))
                drawLine(c, Offset(-10f, -7f), Offset(5f, -3f), 3.4f, StrokeCap.Round); drawLine(c, Offset(-5f, -16f), Offset(7f, -12.5f), 3.4f, StrokeCap.Round)
                drawCircle(Color.White, 6f, Offset(0f, -28f))
            } } }
        }
    }
    internal fun DrawScope.draw(c: Color, cheek: Color, skin: Color) {
        frame
        // 240 wide and 124 high, the middle a little under the middle (there's room for a hat).
        val u = minOf(size.width / 240f, size.height / 124f)
        withTransform({ translate(size.width / 2, size.height / 2); scale(u, u, Offset.Zero) }) { head(c, cheek, skin, true); rise(c) }
    }
    /** With a body, the middle of its face where one is now. (On a layer of its own: arms leave a gap around them.) */
    internal fun DrawScope.whole(c: Color, cheek: Color, skin: Color) {
        frame
        val g = grown.coerceIn(0f, 1.05f)
        translate(0f, limbs.hop * g) {
            if (g > 0.03f) with(limbs) { under(c, cheek, g) }
            withTransform({ translate(limbs.headX * g, limbs.headY * g); rotate(limbs.headTurn * g, Offset(0f, 46f)) }) { head(c, cheek, skin, g < 0.3f) }
            if (g > 0.03f) with(limbs) { over(c, cheek, g) }
        }
        rise(c)
    }
    private fun DrawScope.rise(c: Color) {
        // What goes up from it: hearts, notes, and zZ.
        val t = time()
        floats.forEach { f ->
            val p = (t - f.from) / 1600f
            if (p in 0f..1f) withTransform({ translate(f.x + f.side * 34f * p + 4f * sin(p * 9f), f.y - 46f * p); scale(f.z * minOf(1f, p * 5), f.z * minOf(1f, p * 5), Offset.Zero) }) {
                val k = c.copy(alpha = (1.5f - 1.5f * p).coerceIn(0f, 1f))
                when (f.what) {
                    'z' -> { path.rewind(); path.moveTo(-6f, -6f); path.lineTo(6f, -6f); path.lineTo(-6f, 6f); path.lineTo(6f, 6f); drawPath(path, k, style = Stroke(3.6f, cap = StrokeCap.Round, join = StrokeJoin.Round)) }
                    'n' -> { drawCircle(k, 4.6f, Offset(-3f, 7f)); path.rewind(); path.moveTo(1f, 7f); path.lineTo(1f, -10f); path.quadraticTo(8f, -8f, 9f, -1f); drawPath(path, k, style = Stroke(3.2f, cap = StrokeCap.Round, join = StrokeJoin.Round)) }
                    else -> drawPath(heart, k)
                }
            }
        }
    }
}

/** What it can wear. */
val WEAR = listOf("" to "Nothing", "bow" to "Bow", "flower" to "Flower", "cat" to "Cat ears", "bunny" to "Bunny ears", "glasses" to "Glasses", "crown" to "Crown", "phones" to "Headphones", "leaf" to "Little leaf")
/** All the ways it can look. (For the pictures.) */
internal val POSES get() = LOOKS2.keys.toList()

/* ---------------- on the screen ---------------- */

@Composable fun rememberBeing(rest: () -> String): Being { val r by rememberUpdatedState(rest); return remember { Being { r() } } }

/** What fingers do to it: tapped, stroked, held. */
@Composable internal fun Modifier.touched(b: Being, say: (String) -> Unit): Modifier {
    val said by rememberUpdatedState(say)
    val buzz = LocalHapticFeedback.current
    return pointerInput(b) {
        awaitEachGesture {
            val d = awaitFirstDown()
            val mid = Offset(size.width / 2f, size.height / 2f)
            fun at(p: Offset) = Offset(((p.x - mid.x) / mid.x).coerceIn(-1.3f, 1.3f), ((p.y - mid.y) / mid.y).coerceIn(-1.3f, 1.3f))
            b.look = at(d.position); b.stir()
            var way = 0f
            var stroked = false
            var hold = false
            var gone = false
            val from = d.uptimeMillis
            var last = d.position
            while (true) {
                val e = withTimeoutOrNull(if (hold || stroked || way > viewConfiguration.touchSlop) 100_000L else (430 - (android.os.SystemClock.uptimeMillis() - from)).coerceAtLeast(1)) { awaitPointerEvent() }
                if (e == null) { hold = true; b.held = true; b.feel("open", 100_000); buzz.performHapticFeedback(HapticFeedbackType.LongPress); said("hold"); continue }
                val c = e.changes.firstOrNull { it.id == d.id } ?: break
                // (The page scrolls with it: then it's not for the face.)
                if (c.isConsumed) { gone = true; break }
                b.look = at(c.position); b.stir()
                // Sideways it's stroking; up and down is the page's.
                way += abs(c.position.x - last.x)
                if ((hold || stroked || abs(c.position.x - d.position.x) > viewConfiguration.touchSlop)) c.consume()
                last = c.position
                if (!hold && !stroked && way > size.width * 0.8f) { stroked = true; b.feel("shy", 2600); said("stroke") }
                if (!c.pressed) { c.consume(); break }
            }
            b.look = Offset.Zero
            val held = b.held
            b.held = false
            when { held && !gone -> { b.feel("hug", 2600); b.push(up = -60f); said("hug") }; held -> b.feel("calm", 1); gone || stroked -> b.stir(); way < viewConfiguration.touchSlop * 2 -> { b.push(up = 190f, turn = (Random.nextFloat() - 0.5f) * 220f); said("tap") }; else -> b.stir() }
        }
    }
}

/**
 * The face, [wide] dp wide. Tapped it does something else each time, stroked it likes it, held it opens
 * its arms, and let go it hugs. [says] hears what just happened: tap | stroke | hold | hug.
 */
@Composable fun Alive(b: Being, m: Modifier = Modifier, wide: Dp = 150.dp, color: Color = Line1, label: String = "", touch: Boolean = true, says: (String) -> Unit = {}) {
    val life = LocalLifecycleOwner.current
    val said by rememberUpdatedState(says)
    LaunchedEffect(b, life) { if (!still) life.whileSeen { b.live() } }
    val bright = theme.top != null
    val cheek = if (bright) Color(0xFFFF4F8B) else androidx.compose.ui.graphics.lerp(color, Color(0xFFFF5C8D), 0.55f)
    val skin = theme.top ?: Ink
    Canvas(
        m.size(wide, wide * 0.517f).graphicsLayer { clip = false }
            .clearAndSetSemantics { contentDescription = label; if (touch) onClick("Say hi back") { said("tap"); true } }
            .then(if (!touch) Modifier else Modifier.touched(b) { said(it) }),
    ) { with(b) { draw(color, cheek, skin) } }
}
