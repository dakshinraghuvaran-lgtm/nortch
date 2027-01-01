package com.nortch.music.play

import android.os.SystemClock
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * What the song does right now: how loud it is, how strong its low notes are, and when a beat falls.
 * The player's own sound is listened to on its way out ([Moods]), a little before it's heard; a clock
 * says which part of that one hears now. Nothing is recorded, and nothing leaves the player.
 */
object Beat {
    private const val N = 512
    private val at = DoubleArray(N); private val low = FloatArray(N); private val all = FloatArray(N); private val hit = FloatArray(N)
    /** Parts listened to, and how much music that was (ms). */
    private var n = 0L
    private var heard = 0.0
    /** How much of it was played (ms), since [from], at [pace]; 0: it stands still. */
    private var ran = 0.0
    private var from = 0L
    private var pace = 0f
    private var jumped = false
    internal var time: () -> Long = { SystemClock.uptimeMillis() }
    /** Somebody looks: only then it's worked out. */
    @Volatile var eyes = 0
    /** How much the song pushes: strong beats a second, over the last few seconds. */
    @Volatile var drive = 0f
        private set

    /* ---------------- listening (on the player's thread) ---------------- */

    private var bass = 0f; private var deep = 0f
    private var sumLow = 0f; private var sumAll = 0f; private var some = 0
    private var was = 0f; private var mean = 0f; private var top = 0.02f; private var topAll = 0.05f
    private var last = 0.0

    /** A new piece of sound follows; after a jump in the song, what was still waiting is gone. */
    @Synchronized fun flushed() { if (jumped) { jumped = false; n = 0; heard = 0.0; ran = 0.0; from = time(); last = -1000.0 } }
    fun hear(b: ByteBuffer, two: Boolean, rate: Int) {
        val each = if (two) 4 else 2
        val frames = b.remaining() / each
        if (eyes <= 0) { pass(frames * 1000.0 / rate); return }
        val s = b.duplicate().order(ByteOrder.nativeOrder())
        val p = s.position()
        // (Every second one is enough for the low notes.)
        val k = 2 * Math.PI.toFloat() * 130f / (rate / 2f)
        val size = rate / 2 / 43
        var i = 0
        while (i < frames) {
            val x = (if (two) s.getShort(p + i * 4) + s.getShort(p + i * 4 + 2) else s.getShort(p + i * 2) * 2) / 65536f
            bass += (x - bass) * k; deep += (bass - deep) * k
            sumLow += deep * deep; sumAll += x * x
            if (++some >= size) { part(sqrt(sumLow / some), sqrt(sumAll / some), some * 2000.0 / rate); sumLow = 0f; sumAll = 0f; some = 0 }
            i += 2
        }
    }
    @Synchronized private fun pass(ms: Double) { heard += ms }
    @Synchronized private fun part(l: Float, a: Float, ms: Double) {
        top = maxOf(top * 0.9992f, l, 0.012f); topAll = maxOf(topAll * 0.9992f, a, 0.03f)
        mean += (l - mean) * 0.045f
        val rise = l - was
        was = l
        val strong = if (rise > 0.13f * top && l > mean * 1.18f && heard - last > 265) { last = heard; (0.45f + 0.55f * (rise / (0.6f * top))).coerceIn(0.4f, 1f) } else 0f
        drive += ((strong * 1000 / ms).toFloat() - drive) * 0.006f
        val i = (n % N).toInt()
        at[i] = heard; low[i] = (l / top).coerceIn(0f, 1f); all[i] = (a / topAll).coerceIn(0f, 1f); hit[i] = strong
        n++
        heard += ms
    }

    /* ---------------- the clock (on the screen's thread) ---------------- */

    /** The song plays, this fast, or it doesn't. */
    @Synchronized fun run(on: Boolean, speed: Float) { tick(); pace = if (on) speed else 0f }
    /** Somewhere else in the song, or another one. */
    @Synchronized fun jump() { jumped = true }
    private fun tick(): Double {
        val t = time()
        if (pace > 0f) ran += (t - from) * pace
        from = t
        // (Never ahead of what there is, and never far behind it.)
        if (ran > heard) ran = heard else if (heard - ran > 4000) ran = heard - 600
        return ran
    }

    /** What one hears now. */
    class Now { var low = 0f; var all = 0f; /** A beat since the last look: how strong; 0 is none. */ var hit = 0f; /** There's something to hear at all. */ var there = false; internal var seen = -1L }
    @Synchronized fun look(x: Now) {
        val t = tick()
        x.hit = 0f
        x.there = pace > 0f && n > 4
        if (!x.there) { x.low *= 0.9f; x.all *= 0.9f; return }
        if (x.seen > n) x.seen = -1
        var i = maxOf(x.seen + 1, n - N + 1, 0)
        // (Just looking in: what's long over isn't danced any more.)
        if (x.seen < 0) while (i < n - 1 && at[(i % N).toInt()] < t - 60) i++
        while (i < n && at[(i % N).toInt()] <= t) { val k = (i % N).toInt(); x.hit = maxOf(x.hit, hit[k]); x.low += (low[k] - x.low) * 0.6f; x.all += (all[k] - x.all) * 0.5f; x.seen = i; i++ }
    }
}
