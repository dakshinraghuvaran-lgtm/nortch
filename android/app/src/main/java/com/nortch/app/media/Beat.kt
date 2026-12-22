package com.nortch.app.media

import android.content.Context
import android.media.audiofx.Visualizer
import com.nortch.app.util.Perms
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * The music's loudness, live: 24 bars for the visualizer and a beat level for the
 * island's glow. Uses Android's Visualizer on the sound that's playing (needs the
 * microphone permission — Android asks for it for this; nothing is recorded).
 * Only runs while something on screen is using it.
 */
object Beat {
    const val BANDS = 24
    val bands = MutableStateFlow(FloatArray(BANDS))
    val level = MutableStateFlow(0f)

    private var vis: Visualizer? = null
    private var users = 0
    private var sessionId = -1
    private val smooth = FloatArray(BANDS)
    private var bass = 0f
    private var bassAvg = 0.1f

    @Synchronized
    fun acquire(context: Context) {
        users++
        restart(context)
    }

    @Synchronized
    fun release() {
        users = max(0, users - 1)
        if (users == 0) stop()
    }

    private var asleep = false

    /** Screen off: nobody sees the beat, so stop listening to it until it's back on. */
    @Synchronized
    fun sleep(context: Context, on: Boolean) {
        if (asleep == on) return
        asleep = on
        if (on) stop() else restart(context)
    }

    /** Re-attaches when the player changes (Nortch's player has its own sound session). */
    @Synchronized
    fun restart(context: Context) {
        if (users == 0 || asleep || !Perms.mic(context)) return
        val want = if (MediaHub.now.value?.local == true) LocalPlayer.audioSession else 0
        if (vis != null && want == sessionId) return
        stop()
        try {
            val v = Visualizer(want)
            val range = Visualizer.getCaptureSizeRange()
            v.captureSize = min(512, range[1]).coerceAtLeast(range[0])
            v.setDataCaptureListener(object : Visualizer.OnDataCaptureListener {
                override fun onWaveFormDataCapture(visualizer: Visualizer?, waveform: ByteArray?, samplingRate: Int) {}
                override fun onFftDataCapture(visualizer: Visualizer?, fft: ByteArray?, samplingRate: Int) {
                    if (fft != null) onFft(fft, samplingRate)
                }
            }, min(Visualizer.getMaxCaptureRate(), 20000), false, true)
            v.enabled = true
            vis = v
            sessionId = want
        } catch (_: Throwable) {
            vis = null
            sessionId = -1
        }
    }

    private fun stop() {
        try {
            vis?.enabled = false
            vis?.release()
        } catch (_: Throwable) {
        }
        vis = null
        sessionId = -1
        bands.value = FloatArray(BANDS)
        level.value = 0f
    }

    /** Where each band starts and ends in the sound's spectrum: worked out once per format. */
    private val from = IntArray(BANDS)
    private val to = IntArray(BANDS)
    private var mapped = 0L

    private fun mapBands(n: Int, samplingRateMilli: Int) {
        val key = n.toLong() * 1_000_000_000L + samplingRateMilli
        if (key == mapped) return
        mapped = key
        val binHz = samplingRateMilli / 1000.0 / 2 / n
        // Log-spaced bands from 40 Hz to 14 kHz.
        for (b in 0 until BANDS) {
            val lo = 40.0 * (14000.0 / 40.0).pow(b.toDouble() / BANDS)
            val hi = 40.0 * (14000.0 / 40.0).pow((b + 1).toDouble() / BANDS)
            from[b] = max(1, (lo / binHz).toInt()).coerceAtMost(n - 1)
            to[b] = max(from[b] + 1, min(n, (hi / binHz).toInt()))
        }
    }

    private fun onFft(fft: ByteArray, samplingRateMilli: Int) {
        val n = fft.size / 2
        if (n < 8) return
        mapBands(n, samplingRateMilli)
        val out = FloatArray(BANDS)
        for (b in 0 until BANDS) {
            val i0 = from[b]
            val i1 = to[b]
            var sum = 0.0
            for (i in i0 until i1) {
                val re = fft[2 * i].toDouble()
                val im = fft[2 * i + 1].toDouble()
                sum = max(sum, hypot(re, im))
            }
            val db = (20 * ln(sum + 1.0) / ln(10.0)).toFloat()
            val v = ((db - 8f) / 34f).coerceIn(0f, 1f)
            smooth[b] = if (v > smooth[b]) v else smooth[b] * 0.82f + v * 0.18f
            out[b] = smooth[b]
        }
        bands.value = out
        // Beat: bass now vs its recent average.
        val b0 = (out[0] + out[1] + out[2] + out[3]) / 4f
        bass = b0
        bassAvg = bassAvg * 0.94f + b0 * 0.06f
        level.value = ((bass - bassAvg * 0.85f) * 3.2f).coerceIn(0f, 1f)
    }
}
