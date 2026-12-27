package com.nortch.music.cloud

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import java.io.File
import kotlin.math.log10

/**
 * How loud a song is, in dB: the average of its louder parts, heard in twelve places. The player
 * turns the loud ones down a little, so songs from different years sound as loud as each other.
 * (The Windows app hears the whole song: upload.js.)
 */
fun loudness(f: File): Float {
    val x = MediaExtractor()
    var codec: MediaCodec? = null
    try {
        x.setDataSource(f.path)
        val track = (0 until x.trackCount).first { x.getTrackFormat(it).getString(MediaFormat.KEY_MIME).orEmpty().startsWith("audio/") }
        x.selectTrack(track)
        val form = x.getTrackFormat(track)
        val length = form.getLong(MediaFormat.KEY_DURATION)
        val c = MediaCodec.createDecoderByType(form.getString(MediaFormat.KEY_MIME)!!).also { codec = it }
        c.configure(form, null, null, 0)
        c.start()
        val parts = ArrayList<Double>()
        val info = MediaCodec.BufferInfo()
        for (place in 0 until 12) {
            x.seekTo((length * (0.06 + place * 0.075)).toLong(), MediaExtractor.SEEK_TO_CLOSEST_SYNC)
            c.flush()
            var sum = 0.0
            var n = 0
            var heard = 0.0
            var tries = 0
            while (heard < 2.4 && tries++ < 900) {
                val i = c.dequeueInputBuffer(4000)
                if (i >= 0) {
                    val size = x.readSampleData(c.getInputBuffer(i)!!, 0)
                    if (size < 0) { c.queueInputBuffer(i, 0, 0, 0, 0); break }
                    c.queueInputBuffer(i, 0, size, x.sampleTime, 0)
                    x.advance()
                }
                val o = c.dequeueOutputBuffer(info, 4000)
                if (o < 0) continue
                val out = c.outputFormat
                val ways = out.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
                val rate = out.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                val float = out.containsKey(MediaFormat.KEY_PCM_ENCODING) && out.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
                val b = c.getOutputBuffer(o)!!
                b.position(info.offset).limit(info.offset + info.size)
                val floats = if (float) b.asFloatBuffer() else null
                val shorts = if (float) null else b.asShortBuffer()
                val all = floats?.remaining() ?: shorts!!.remaining()
                var k = 0
                // (Every fourth moment is plenty.)
                while (k + ways <= all) {
                    var s = 0.0
                    for (w in 0 until ways) s += floats?.get(k + w)?.toDouble() ?: (shorts!!.get(k + w) / 32768.0)
                    s /= ways
                    sum += s * s
                    n++
                    if (n >= rate / 10) { parts += sum / n; sum = 0.0; n = 0 }
                    k += ways * 4
                }
                heard += all / ways / rate.toDouble()
                c.releaseOutputBuffer(o, false)
            }
        }
        val sound = parts.filter { it > 1e-5 }
        if (sound.isEmpty()) return 0f
        val gate = sound.average() / 10
        return Math.round(10 * log10(sound.filter { it > gate }.average()) * 10) / 10f
    } finally {
        runCatching { codec?.stop() }
        codec?.release()
        x.release()
    }
}
