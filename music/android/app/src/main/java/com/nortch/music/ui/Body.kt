package com.nortch.music.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

// What the face dances with: (  ) for a body, two arms, two legs, hands that can do things. All of it
// hangs on springs, and every beat of the song gives it the next place to be.

/* ---------------- where everything is ---------------- */

// An arm is a line from the shoulder, bent by two points, to the hand. Then the feet, the hip, the
// head, and how far it's off the ground.
private const val LA = 0; private const val RA = 6; private const val LF = 12; private const val RF = 14; private const val HIP = 16; private const val LEAN = 18; private const val NOD = 19; private const val HX = 20; private const val HY = 21; private const val HOP = 22
private const val MANY = 23
/** Where the ground is. */
internal const val FLOOR = 152f

internal class Stance(val p: FloatArray, /** What the left and the right hand do. */ val l: Char, val r: Char, /** What the face does meanwhile. */ val face: String? = null)
/** An arm on the right; the other one is its mirror. */
private fun arm(ax: Float, ay: Float, bx: Float, by: Float, hx: Float, hy: Float) = floatArrayOf(ax, ay, bx, by, hx, hy)
private val DOWN = arm(42f, 70f, 50f, 92f, 43f, 110f)
private val HIPS = arm(62f, 62f, 66f, 92f, 31f, 95f)
private val UP = arm(72f, 62f, 112f, 34f, 106f, -30f)
private val HIGH = arm(78f, 58f, 124f, 10f, 92f, -66f)
private val OUT = arm(54f, 70f, 92f, 72f, 122f, 48f)
private val FIST = arm(60f, 78f, 72f, 96f, 48f, 66f)
private val FLEX = arm(70f, 74f, 118f, 76f, 98f, 24f)
private val CROWN = arm(122f, 46f, 104f, -118f, 5f, -60f)
private val CHEEK = arm(60f, 80f, 88f, 64f, 63f, 27f)
private val SELF = arm(60f, 74f, 46f, 100f, -17f, 76f)
/** Folded: one arm lies on the other, its hand on the other's sleeve. */
private val OVER = arm(64f, 78f, 46f, 108f, -31f, 74f)
private val INTO = arm(64f, 78f, 50f, 100f, -14f, 91f)
private val CLAP = arm(56f, 80f, 42f, 92f, 5f, 72f)
private val MIC = arm(58f, 84f, 60f, 62f, 25f, 40f)
private val ACROSS = arm(50f, 80f, 20f, 92f, -46f, 64f)
private val LIPS = arm(62f, 82f, 62f, 50f, 15f, 28f)
private val GIVE = arm(58f, 70f, 92f, 58f, 124f, 22f)
private val DAB = arm(70f, 48f, 104f, 4f, 132f, -40f)
private val FACE = arm(58f, 62f, 74f, 26f, 30f, 2f)

private fun stance(
    right: FloatArray = DOWN, left: FloatArray = right, r: Char = 'm', l: Char = r, feet: Float = 23f, lf: Float = 0f, rf: Float = 0f, lx: Float = 0f, rx: Float = 0f,
    hip: Float = 0f, dip: Float = 0f, lean: Float = 0f, nod: Float = 0f, x: Float = 0f, y: Float = 0f, hop: Float = 0f, face: String? = null,
) = Stance(FloatArray(MANY).also { p ->
    for (i in 0..5) { p[LA + i] = if (i % 2 == 0) -left[i] else left[i]; p[RA + i] = right[i] }
    p[LF] = -feet + lx; p[LF + 1] = FLOOR - lf; p[RF] = feet + rx; p[RF + 1] = FLOOR - rf
    p[HIP] = hip; p[HIP + 1] = dip; p[LEAN] = lean; p[NOD] = nod; p[HX] = x; p[HY] = y; p[HOP] = -hop
}, l, r, face)
private fun Stance.flip() = Stance(p.copyOf().also { q ->
    for (i in 0..5) { q[LA + i] = if (i % 2 == 0) -p[RA + i] else p[RA + i]; q[RA + i] = if (i % 2 == 0) -p[LA + i] else p[LA + i] }
    q[LF] = -p[RF]; q[LF + 1] = p[RF + 1]; q[RF] = -p[LF]; q[RF + 1] = p[LF + 1]
    for (i in intArrayOf(HIP, LEAN, NOD, HX)) q[i] = -p[i]
}, r, l, face)

private val REST = stance()
/** One thing to dance: what it does on each beat. */
private class Move(val name: String, vararg val at: Stance)
private fun both(name: String, a: Stance) = Move(name, a, a.flip())

private val GROOVE = both("groove", stance(FIST, DOWN, 'f', 'm', rf = 9f, hip = 7f, dip = 2f, lean = 4f, nod = 6f, x = 5f))
private val WAVE = Move("wave", stance(UP, OUT, 'o', hip = 8f, lean = 5f, nod = 7f, x = 5f, lf = 8f), stance(OUT, UP, 'o', hip = -8f, lean = -5f, nod = -7f, x = -5f, rf = 8f))
private val RAISE = Move("raise", stance(HIGH, r = 'o', hop = 17f, feet = 26f, face = "laugh"), stance(FIST, r = 'f', dip = 9f, feet = 30f, y = 5f))
private val DISCO = Move("disco", stance(DAB, HIPS, 'p', 'f', hip = 10f, lean = 6f, nod = 8f, x = 3f, lf = 5f), stance(ACROSS, HIPS, 'p', 'f', hip = -9f, lean = -4f, nod = -6f, x = -3f, dip = 4f))
private val CLAPS = Move("clap", stance(CLAP, r = 'o', hip = 6f, lean = 3f, nod = 5f, rf = 8f), stance(OUT, r = 'o', hip = 0f, dip = 3f), stance(CLAP, r = 'o', hip = -6f, lean = -3f, nod = -5f, lf = 8f), stance(OUT, r = 'o', dip = 3f))
private val DABS = Move("dab", stance(DAB, FACE, 'f', 'f', feet = 30f, lean = 9f, nod = 17f, x = -9f, y = 7f, dip = 5f, face = "smirk"), stance(DAB, FACE, 'f', 'f', feet = 30f, lean = 11f, nod = 20f, x = -11f, y = 9f, dip = 7f, face = "smirk"), stance(FACE, DAB, 'f', 'f', feet = 30f, lean = -9f, nod = -17f, x = 9f, y = 7f, dip = 5f, face = "smirk"), stance(FACE, DAB, 'f', 'f', feet = 30f, lean = -11f, nod = -20f, x = 11f, y = 9f, dip = 7f, face = "smirk"))
private val KICK = both("kick", stance(UP, FIST, 'f', 'f', rx = 30f, rf = 36f, hip = -6f, lean = -7f, nod = -5f, hop = 5f))
/** Arms folded, and a look that says it all. */
private val FOLD = Move("fold", stance(OVER, INTO, 't', 'n', feet = 32f, nod = 4f, y = 5f, lean = 2f, face = "smirk"), stance(OVER, INTO, 't', 'n', feet = 32f, nod = 0f, y = -1f, face = "smirk"), stance(OVER, INTO, 't', 'n', feet = 32f, nod = -4f, y = 5f, lean = -2f, face = "smirk"), stance(OVER, INTO, 't', 'n', feet = 32f, nod = 0f, y = -1f, face = "smirk"))
private val ROCK = Move("rock", stance(HIGH, UP, 'r', hop = 9f, feet = 30f, nod = 9f, y = 6f, face = "fierce"), stance(UP, HIGH, 'r', feet = 34f, dip = 8f, nod = -7f, y = -2f, face = "fierce"))
private val FLEXES = Move("flex", stance(FLEX, r = 'f', feet = 34f, dip = 5f, y = 3f, face = "fierce"), stance(FLEX, r = 'f', feet = 34f, dip = 0f, y = -3f, hop = 4f, face = "fierce"))
private val YOU = both("you", stance(GIVE, HIPS, 'p', 'f', feet = 30f, hip = 6f, lean = 5f, nod = 9f, x = 6f, face = "smirk"))
/** Arms over the head: a heart. */
private val HEARTS = Move("heart", stance(CROWN, r = 'n', hip = 9f, lean = 5f, nod = 7f, x = 6f, face = "love"), stance(CROWN, r = 'n', hip = -9f, lean = -5f, nod = -7f, x = -6f, face = "love"))
private val CHEEKS = Move("cheeks", stance(CHEEK, r = 'm', hip = 7f, lean = 5f, nod = 9f, x = 4f, feet = 14f, face = "shy"), stance(CHEEK, r = 'm', hip = -7f, lean = -5f, nod = -9f, x = -4f, feet = 14f, face = "shy"))
private val FINGER = both("finger", stance(GIVE, HIPS, 'h', 'f', hip = 7f, lean = 6f, nod = 8f, x = 4f, face = "wink"))
private val KISS = Move("kiss", stance(LIPS, HIPS, 'm', 'f', nod = 4f, y = 2f, hip = -4f, face = "kiss"), stance(GIVE, HIPS, 'o', 'f', nod = 8f, x = 6f, hip = 7f, lean = 5f, face = "love"))
private val HUGS = Move("hugs", stance(OUT, r = 'o', hip = 5f, lean = 3f, nod = 4f, face = "happy"), stance(SELF, r = 't', hip = -4f, lean = -4f, nod = -8f, y = 4f, face = "shy"))
private val SWAY = both("sway", stance(DOWN, r = 'm', hip = 8f, lean = 4f, nod = 8f, x = 6f))
private val SNAP = both("snap", stance(FLEX, DOWN, 'p', 'm', hip = 6f, lean = 3f, nod = 7f, x = 4f))
private val SING = Move("sing", stance(MIC, OUT, 'k', 'o', hip = 6f, lean = -4f, nod = -6f), stance(MIC, UP, 'k', 'o', hip = -5f, lean = 3f, nod = 5f, lf = 6f))
private val HELD = Move("held", stance(SELF, r = 't', hip = 4f, lean = 3f, nod = 9f, y = 5f, feet = 15f, face = "sad"), stance(SELF, r = 't', hip = -4f, lean = -2f, nod = 4f, y = 5f, feet = 15f, face = "sad"))

// For two: the right one is the left one's mirror.
/** Hand in hand. [apart]: how far the other one stands. */
private fun hands(apart: Float): Move {
    fun at(y: Float) = arm(40f, 76f, apart / 2 - 16f, y + 8f, apart / 2 - 2f, y)
    return Move("hands", stance(at(74f), HIPS, 'm', 'f', hip = 6f, lean = 3f, nod = 8f, x = 2f, face = "happy"), stance(at(104f), HIPS, 'm', 'f', hip = -5f, lean = -3f, nod = -5f, x = -3f, face = "love"))
}
/** Hand in hand, and the outer arms make one big heart around both. */
private fun oneHeart(apart: Float): Move {
    val a = arm(48f, 82f, apart / 2 - 16f, 104f, apart / 2 - 2f, 96f)
    fun o(y: Float) = arm(172f, -12f, 78f, -216f, -apart / 2, y)
    return Move("one heart", stance(a, o(-74f), 'm', 'n', hip = 5f, lean = 3f, nod = 7f, x = 2f, face = "love"), stance(a, o(-82f), 'm', 'n', hip = -3f, lean = -1f, nod = -3f, x = -2f, y = 2f, face = "happy"))
}
/** Cheek to cheek, an arm around each other. */
private fun cuddle(apart: Float): Move { val a = arm(52f, 76f, apart / 2, 92f, apart / 2 + 22f, 84f); return Move("cuddle", stance(a, CHEEK, 't', 'm', hip = 9f, lean = 5f, nod = 12f, x = 2f, y = 3f, face = "shy"), stance(a, CHEEK, 't', 'm', hip = 4f, lean = 4f, nod = 8f, x = 1f, face = "love")) }
private fun five(apart: Float): Move { val a = arm(56f, 60f, apart / 2 - 26f, 20f, apart / 2 - 3f, -30f); return Move("five", stance(a, FIST, 'o', 'f', hop = 14f, lean = 5f, nod = 6f, face = "laugh"), stance(FIST, FIST, 'f', 'f', dip = 7f, y = 4f)) }

private val SHOWS = mapOf(
    "love" to listOf(HEARTS, CHEEKS, FINGER, KISS, HUGS, SWAY, SING),
    "fire" to listOf(FOLD, ROCK, FLEXES, DABS, YOU, KICK, FOLD),
    "party" to listOf(RAISE, WAVE, DISCO, CLAPS, KICK, DABS, GROOVE, SING),
    "calm" to listOf(SWAY, SNAP, GROOVE, SING, WAVE, FOLD),
    "sad" to listOf(HELD, SWAY, SING),
)
/** What one dances to such a song, or two. */
internal fun movesOf(vibe: String, two: Boolean): List<String> = (SHOWS.getValue(vibe) + if (!two || vibe == "fire") emptyList() else if (vibe == "love" || vibe == "sad") listOf(hands(APART), oneHeart(APART), cuddle(APART), hands(APART), cuddle(APART)) else listOf(hands(APART), five(APART))).map { it.name }
internal val MOVES: List<String> get() = (SHOWS.values.flatten() + hands(APART) + oneHeart(APART) + cuddle(APART) + five(APART)).map { it.name }.distinct()

/* ---------------- what makes it dance ---------------- */

internal class Limbs {
    internal val now = REST.p.copyOf()
    private val speed = FloatArray(MANY)
    private var want = REST
    private var move: Move = GROOVE
    private var left = 0
    private var beat = 0
    private var wait = 0f
    /** Left and right hand now, and how far the new one has come out. */
    private var hl = 'm'; private var hr = 'm'
    /** love | fire | party | calm | sad. */
    var vibe = "party"
    /** How far the other one stands, for two; 0: it's alone. And whether it's the one on the right. */
    var apart = 0f
    var mirror = false
    /** What the face does to it. */
    val face get() = want.face
    /** The heart on its chest, 0 to 1: the low notes. */
    var thump = 0f
    /** Which move comes next: two that dance together draw the same ones. */
    var luck = Random(Random.nextInt())

    /** Stands, hands at its sides (or on its hips). */
    fun rest() { want = REST; left = 0; beat = 0 }
    /** (For pictures: there at once.) */
    fun be(name: String, k: Int, /** How far it is on its way to the next place. */ part: Float = 0f) { val m = (SHOWS.values.flatten() + hands(apart) + oneHeart(apart) + cuddle(apart) + five(apart)).first { it.name == name }; want = m.at[k % m.at.size].let { if (mirror) it.flip() else it }; want.p.copyInto(now); hl = want.l; hr = want.r; speed.fill(0f); if (part > 0f) { val n = m.at[(k + 1) % m.at.size].let { if (mirror) it.flip() else it }; for (i in 0 until MANY) now[i] += (n.p[i] - now[i]) * part } }

    /** A beat falls, this strong. */
    fun beat(s: Float) {
        if (left <= 0) {
            val all = SHOWS[vibe] ?: SHOWS.getValue("party")
            val two = if (apart <= 0f) emptyList() else if (vibe == "love" || vibe == "sad") listOf(hands(apart), oneHeart(apart), cuddle(apart)) else if (vibe == "fire") emptyList() else listOf(hands(apart), five(apart), oneHeart(apart))
            val from = all + two + if (two.size > 2) two else emptyList()
            move = from.filter { it.name != move.name }.let { it[luck.nextInt(it.size)] }
            beat = 0
            left = if (move.at.size > 2 || vibe == "love" || vibe == "calm" || vibe == "sad") 8 else 6
        }
        // (A slow song: each place is held for two beats, if they come fast.)
        want = move.at[beat % move.at.size].let { if (mirror) it.flip() else it }
        beat++
        left--
        speed[HY] += 60f * s
        speed[HOP] -= if (vibe == "party") 46f * s else 0f
    }
    /** The same as the other one, as in a mirror. */
    fun same(o: Limbs, s: Float) { move = o.move; want = o.want.flip(); speed[HY] += 60f * s; if (vibe == "party") speed[HOP] -= 46f * s }
    /** How long it waits between two places, at least (seconds). */
    val slow get() = when (vibe) { "love", "sad" -> 0.62f; "calm" -> 0.5f; else -> 0.3f }

    fun step(dt: Float) {
        val gentle = vibe == "love" || vibe == "sad" || vibe == "calm"
        for (i in 0 until MANY) {
            val k = if (i < LF) (if (gentle) 95f else 210f) else if (i < HIP) (if (gentle) 130f else 300f) else if (gentle) 80f else 190f
            val d = if (i < LF) (if (gentle) 14f else 18f) else if (i < HIP) (if (gentle) 18f else 25f) else if (gentle) 13f else 16f
            speed[i] += (k * (want.p[i] - now[i]) - d * speed[i]) * dt
            now[i] += speed[i] * dt
        }
        if (now[HOP] > 3f) { now[HOP] = 3f; speed[HOP] = 0f }
        // (A hand changes what it does when it's nearly there.)
        if (hl != want.l && abs(want.p[LA + 4] - now[LA + 4]) + abs(want.p[LA + 5] - now[LA + 5]) < 46f) hl = want.l
        if (hr != want.r && abs(want.p[RA + 4] - now[RA + 4]) + abs(want.p[RA + 5] - now[RA + 5]) < 46f) hr = want.r
    }
    fun settle() { want.p.copyInto(now); hl = want.l; hr = want.r; speed.fill(0f) }
    fun moving(): Boolean { for (i in 0 until MANY) if (abs(want.p[i] - now[i]) > 0.15f || abs(speed[i]) > 1.2f) return true; return false }

    /* ---------------- drawn ---------------- */

    val hop get() = now[HOP]
    /** What the head does because of the body. */
    val headX get() = now[HX] + now[LEAN] * 0.7f + now[HIP] * 0.3f
    val headY get() = now[HY] + now[HIP + 1] * 0.8f
    val headTurn get() = now[NOD] * 0.8f + now[LEAN] * 0.4f

    private val path = Path()
    private val heart = Path().apply { moveTo(0f, 9f); cubicTo(-15f, -1.5f, -9f, -13f, 0f, -5.5f); cubicTo(9f, -13f, 15f, -1.5f, 0f, 9f); close() }

    private fun shoulder(s: Int) = Offset(s * 23f + now[LEAN] * 0.55f + now[HIP] * 0.25f, 62f + now[HIP + 1] * 0.8f + s * now[LEAN] * 0.35f)
    /** Legs and the body: under everything else. [k]: how far it has grown out of the face. */
    fun DrawScope.under(c: Color, cheek: Color, k: Float) {
        val hx = now[HIP]; val hy = now[HIP + 1]
        for (s in intArrayOf(-1, 1)) {
            val i = if (s < 0) LF else RF
            val a = Offset(hx + s * 11f, 99f + hy)
            val b = Offset(now[i], 99f + hy + (now[i + 1] - 99f - hy) * k)
            // (The shorter the way down, the more the knee is bent.)
            val bend = ((56f - (b - a).getDistance()) * 0.9f).coerceIn(0f, 26f) + 2.5f
            path.rewind(); path.moveTo(a.x, a.y); path.quadraticTo((a.x + b.x) / 2 + s * bend, (a.y + b.y) / 2 - bend * 0.15f, b.x, b.y - 3f)
            drawPath(path, c, style = Stroke(7f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            // The shoe.
            path.rewind(); path.moveTo(b.x - s * 1f, b.y - 2.5f); path.lineTo(b.x + s * 11f, b.y - 1.5f)
            drawPath(path, c, style = Stroke(10f, cap = StrokeCap.Round))
        }
        // ( and ), smaller.
        for (s in intArrayOf(-1, 1)) {
            val a = shoulder(s)
            val b = Offset(hx + s * 18f, 102f + hy)
            path.rewind(); path.moveTo(a.x, a.y); path.cubicTo(a.x + s * 8f, a.y + 13f, b.x + s * 9f, b.y - 13f, b.x, b.y)
            drawPath(path, c, style = Stroke(7f, cap = StrokeCap.Round))
        }
        // Its heart beats with the low notes.
        val z = (0.5f + 0.42f * thump) * k
        withTransform({ translate((shoulder(1).x + shoulder(-1).x) / 2 * 0.6f + hx * 0.4f + 1f, 80f + hy); scale(z, z, Offset.Zero) }) { drawPath(heart, cheek) }
    }
    /** Arms and hands: over everything else. */
    fun DrawScope.over(c: Color, cheek: Color, k: Float) {
        // (Folded, one arm lies over the other.)
        for (s in intArrayOf(-1, 1)) {
            val i = if (s < 0) LA else RA
            val a = shoulder(s)
            fun x(n: Int) = a.x + (now[i + n] - a.x) * k
            fun y(n: Int) = a.y + (now[i + n + 1] - a.y) * k
            // (The gap begins a little after the shoulder: there it's one line with the body.)
            if (k > 0.5f) {
                fun mix(u: Float, v: Float) = u + (v - u) * 0.24f
                fun cut(p0: Float, p1: Float, p2: Float, p3: Float): FloatArray {
                    val q = mix(p1, p2)
                    val w = mix(p2, p3)
                    val e = mix(q, w)
                    return floatArrayOf(mix(mix(mix(p0, p1), q), e), e, w, p3)
                }
                val cx = cut(a.x, x(0), x(2), x(4)); val cy = cut(a.y, y(0), y(2), y(4))
                path.rewind(); path.moveTo(cx[0], cy[0]); path.cubicTo(cx[1], cy[1], cx[2], cy[2], cx[3], cy[3])
                drawPath(path, Color.Black, style = Stroke(14.5f, cap = StrokeCap.Butt, join = StrokeJoin.Round), blendMode = BlendMode.Clear)
            }
            path.rewind(); path.moveTo(a.x, a.y); path.cubicTo(x(0), y(0), x(2), y(2), x(4), y(4))
            val hand = if (s < 0) hl else hr
            drawPath(path, c, style = Stroke(7f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            val turn = atan2(y(4) - y(2), x(4) - x(2)) * 180 / PI.toFloat() + 90f
            withTransform({ translate(x(4), y(4)); rotate(turn, Offset.Zero); scale(k, k, Offset.Zero) }) { hand(hand, s, c, cheek) }
        }
    }
    /** A hand that points up. [s]: -1 is the left one. */
    private fun DrawScope.hand(what: Char, s: Int, c: Color, cheek: Color) {
        fun finger(deg: Float, long: Float, w: Float = 5f, from: Float = 5f) { val a = deg * PI.toFloat() / 180; val x = sin(a); val y = -cos(a); drawLine(c, Offset(x * from, y * from), Offset(x * (from + long), y * (from + long)), w, StrokeCap.Round) }
        when (what) {
            'o' -> { drawCircle(c, 8f, Offset.Zero); for (f in 0..3) finger(-30f + 20f * f, if (f == 0 || f == 3) 11f else 13.5f); finger(-s * 78f, 9f, 5.4f) }
            'f' -> { drawRoundRect(c, Offset(-9.5f, -11f), Size(19f, 18f), androidx.compose.ui.geometry.CornerRadius(7.5f)); for (f in -1..1) drawLine(Color.Black, Offset(f * 4.7f, -12f), Offset(f * 4.7f, -6.5f), 1.7f, blendMode = BlendMode.Clear) }
            'p' -> { drawCircle(c, 8.5f, Offset.Zero); finger(s * 6f, 17f, 5.6f); finger(-s * 74f, 7f, 5.2f) }
            'v' -> { drawCircle(c, 8.5f, Offset.Zero); finger(-15f, 16f, 5.4f); finger(15f, 16f, 5.4f) }
            'r' -> { drawCircle(c, 8.8f, Offset.Zero); finger(-27f, 15f, 5.4f); finger(27f, 14f, 5.4f); finger(-s * 84f, 7f, 5.2f) }
            'h' -> { drawCircle(c, 8.5f, Offset.Zero); finger(-10f, 9f, 5.2f); finger(16f, 9f, 5.2f); withTransform({ translate(0f, -27f); scale(0.95f + 0.2f * thump, 0.95f + 0.2f * thump, Offset.Zero) }) { drawPath(heart, cheek) } }
            'k' -> { drawLine(c, Offset(-s * 3f, 12f), Offset(s * 3f, -9f), 6.5f, StrokeCap.Round); drawCircle(c, 8f, Offset.Zero); drawCircle(Color.Black, 11f, Offset(s * 5f, -17f), blendMode = BlendMode.Clear); drawCircle(cheek, 8f, Offset(s * 5f, -17f)) }
            'n' -> drawCircle(c, 5f, Offset.Zero)
            't' -> drawCircle(c, 7f, Offset.Zero)
            else -> { drawCircle(c, 7.5f, Offset.Zero); finger(-s * 62f, 6f, 5f) }
        }
    }
}

/* ---------------- what's around it ---------------- */

/** Flames that stand around it, higher the louder it gets. [t] in seconds; drawn around the middle, [w] half as wide and from [low] up to [high]. */
internal class Flames {
    private val path = Path()
    private val seed = FloatArray(40) { Random(it * 7 + 3).nextFloat() }
    fun DrawScope.draw(t: Float, power: Float, k: Float, w: Float, low: Float, high: Float, hot: List<Color>) {
        if (k < 0.01f) return
        // Four skins, one in the other: each is smaller and quicker, and the last one is dark, so what
        // stands in it is seen, and it all burns around it.
        for (l in 0..3) {
            val z = floatArrayOf(1f, 0.9f, 0.81f, 0.73f)[l]
            val n = 13
            path.rewind()
            val base = low - l * 3f
            fun edge(i: Float): Offset { val a = i / n; val s = a * 2 - 1; return Offset(s * w * z, base - sin(a * PI.toFloat()) * (base - high) * (0.66f * z)) }
            val a0 = edge(0f)
            path.moveTo(a0.x, a0.y)
            for (i in 0 until n) {
                val a = edge(i + 0f); val b = edge(i + 1f); val m = edge(i + 0.5f)
                val r = seed[(i * 3 + l * 5) % 40]
                val lick = 0.5f + 0.5f * sin(t * (5.5f + 2.6f * r + l * 1.4f) + r * 20f) * sin(t * (2.3f + r) + i)
                val tall = (w * (0.26f + 0.34f * lick + 0.36f * power) * z * (0.55f + 0.9f * sin((i + 0.5f) / n * PI.toFloat()))) * k
                val side = (m.x / w) * w * 0.12f + sin(t * 3.1f + i * 1.7f) * w * 0.05f
                val tip = Offset(m.x + side, m.y - tall)
                // (Each tongue leans and ends in a point.)
                path.cubicTo(a.x - (b.x - a.x) * 0.25f + side * 0.3f, a.y - tall * 0.42f, tip.x - side * 0.4f - (b.x - a.x) * 0.1f, tip.y + tall * 0.34f, tip.x, tip.y)
                path.cubicTo(tip.x + (b.x - a.x) * 0.14f, tip.y + tall * 0.42f, b.x + (b.x - a.x) * 0.16f, b.y - tall * 0.3f, b.x, b.y)
            }
            path.cubicTo(w * z * 0.7f, base + 9f, -w * z * 0.7f, base + 9f, a0.x, a0.y)
            path.close()
            drawPath(path, Brush.verticalGradient(listOf(hot[l].copy(alpha = (if (l == 3) 0.35f else 0.1f) * k), hot[l].copy(alpha = (if (l == 3) 0.8f else 0.75f) * k), hot[l].copy(alpha = (if (l == 3) 0.86f else 0.97f) * k)), high - w * 0.62f, base))
        }
    }
}
