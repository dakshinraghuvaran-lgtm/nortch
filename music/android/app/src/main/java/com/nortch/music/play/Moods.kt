@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.nortch.music.play

import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** What it's called, what it does, and how fast (the pitch goes with it, like a tape). (Windows: sound.js.) */
class Feel(val name: String, val about: String, val rate: Float = 1f)
val MOODS = linkedMapOf(
    "none" to Feel("Normal", "The song as it is"), "slow" to Feel("Slowed + reverb", "Late night, big room", 0.85f), "fast" to Feel("Sped up", "Faster and higher", 1.2f),
    "round" to Feel("8D", "Moves around your head. Best with earphones"), "sing" to Feel("Sing along", "The singer goes quiet, you take over"),
)

/** The sums on the sound itself, one moment (left and right, -1 to 1) at a time: put it in [l] and [r], and it comes back there. */
class Fx(rate: Int) {
    @JvmField var l = 0f
    @JvmField var r = 0f

    /** Lets low (or high) notes through. */
    private class Pass(rate: Int, hz: Double, high: Boolean) {
        private val b0: Double; private val b1: Double; private val a1: Double; private val a2: Double
        private var x1 = 0.0; private var x2 = 0.0; private var y1 = 0.0; private var y2 = 0.0
        init {
            val w = 2 * PI * hz / rate
            val a = sin(w) / sqrt(2.0)
            val c = cos(w)
            val n = 1 + a
            b0 = (if (high) 1 + c else 1 - c) / 2 / n
            b1 = (if (high) -(1 + c) else 1 - c) / n
            a1 = -2 * c / n
            a2 = (1 - a) / n
        }
        fun of(x: Float): Float { val y = b0 * x + b1 * x1 + b0 * x2 - a1 * y1 - a2 * y2; x2 = x1; x1 = x.toDouble(); y2 = y1; y1 = y; return y.toFloat() }
    }
    private class Echo(n: Int) {
        private val b = FloatArray(n)
        private var i = 0
        private var low = 0f
        fun wall(x: Float): Float { val o = b[i]; low += (o - low) * 0.62f; b[i] = x + low * 0.86f; if (++i == b.size) i = 0; return o }
        fun smear(x: Float): Float { val o = b[i]; b[i] = x + o * 0.5f; if (++i == b.size) i = 0; return o - x }
    }
    /** A big room: each wall echoes at its own time, a little different left and right. */
    private class Hall(rate: Int, wide: Int) {
        private val k = rate / 44100.0
        private val walls = intArrayOf(1188, 1277, 1356, 1491, 1557, 1617).map { Echo(((it + wide) * k * 1.35).toInt()) }.toTypedArray()
        private val smears = intArrayOf(556, 441, 225).map { Echo(((it + wide) * k).toInt()) }.toTypedArray()
        fun of(x: Float): Float { var s = 0f; for (w in walls) s += w.wall(x); for (w in smears) s = w.smear(s); return s }
    }

    private val left by lazy { Hall(rate, 0) }
    private val right by lazy { Hall(rate, 23) }
    private val air = Pass(rate, 180.0, true)
    fun slow() { val x = air.of((l + r) * 0.5f) * 0.075f; l = l * 0.72f + left.of(x); r = r * 0.72f + right.of(x) }

    private val turn = 2 * PI * 0.09 / rate
    private var at = 0.0
    private var n = 0
    private var ll = 1f; private var lr = 0f; private var rl = 0f; private var rr = 1f
    fun round() {
        at += turn
        // (Where it is changes slowly: worked out now and then.)
        if (n++ and 31 == 0) {
            if (at > 2 * PI) at -= 2 * PI
            val p = 0.85 * sin(at)
            val x = (if (p <= 0) p + 1 else p) * PI / 2
            if (p <= 0) { ll = 1f; rl = cos(x).toFloat(); lr = 0f; rr = sin(x).toFloat() } else { ll = cos(x).toFloat(); rl = 0f; lr = sin(x).toFloat(); rr = 1f }
        }
        val a = l * 0.75f
        val b = r * 0.75f
        l = a * ll + b * rl
        r = a * lr + b * rr
    }

    // A voice is the same left and right: left minus right takes it out. The low notes stay.
    private val low = Pass(rate, 170.0, false)
    private val rest = Pass(rate, 170.0, true)
    fun sing() { val x = low.of((l + r) * 0.5f) + rest.of(l - r); l = x; r = x }
}

/** Puts [Fx] in the player's sound, after the song is unpacked. */
class Moods(private val mood: () -> String, /** The figure that dances listens to this one. */ private val ear: Boolean = false) : BaseAudioProcessor() {
    private var fx: Fx? = null
    override fun onConfigure(f: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat = if (f.encoding == C.ENCODING_PCM_16BIT && f.channelCount <= 2) f else AudioProcessor.AudioFormat.NOT_SET
    override fun onFlush() { fx = null; if (ear) Beat.flushed() }
    override fun onReset() { fx = null }
    override fun queueInput(b: ByteBuffer) {
        val n = b.remaining()
        if (n == 0) return
        val out = replaceOutputBuffer(n).order(ByteOrder.nativeOrder())
        val m = mood()
        val two = inputAudioFormat.channelCount == 2
        if (ear) Beat.hear(b, two, inputAudioFormat.sampleRate)
        if (m == "none" || m == "fast" || (!two && m != "slow")) { fx = null; out.put(b); out.flip(); return }
        val f = fx ?: Fx(inputAudioFormat.sampleRate).also { fx = it }
        while (b.remaining() >= if (two) 4 else 2) {
            f.l = b.short / 32768f
            f.r = if (two) b.short / 32768f else f.l
            when (m) { "slow" -> f.slow(); "round" -> f.round(); else -> f.sing() }
            out.putShort(level(f.l))
            if (two) out.putShort(level(f.r))
        }
        b.position(b.limit())
        out.flip()
    }
    private fun level(x: Float) = (x * 32767f).coerceIn(-32768f, 32767f).toInt().toShort()

    class Factory(c: Context, private val mood: () -> String, private val ear: Boolean = false) : DefaultRenderersFactory(c) {
        override fun buildAudioSink(c: Context, float: Boolean, params: Boolean): AudioSink = DefaultAudioSink.Builder(c).setAudioProcessors(arrayOf(Moods(mood, ear))).build()
    }
}
