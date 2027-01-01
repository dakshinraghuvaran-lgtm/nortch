@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.nortch.music.words

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaFormat
import android.net.Uri
import android.os.Process
import androidx.media3.exoplayer.MediaExtractorCompat
import androidx.media3.extractor.DefaultExtractorsFactory
import com.nortch.app.lyrics.LLine
import com.nortch.music.R
import com.nortch.music.app
import com.nortch.music.cloud.Files
import com.nortch.music.cloud.Song
import com.nortch.music.play.Hear
import java.io.File
import java.util.concurrent.Executors
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Lyrics on the voice of the very file that plays. Nobody else's times are made for it: it may begin a little
 * earlier, or come from a video with a long start. So each song is listened to once (a few seconds, beside
 * everything else), what was heard is kept on this phone, and its lines and words are put where they're sung:
 * [Hear]. (Windows: ears.js.)
 */
object Ears {
    private const val KEEP = 200
    /** One song at a time, and never in the way of the screen or the music. */
    private val quiet = Executors.newSingleThreadExecutor { r -> Thread({ Process.setThreadPriority(9); r.run() }, "ears") }.asCoroutineDispatcher()
    private val dir by lazy { File(app.filesDir, "heard").apply { mkdirs() } }
    private val listener by lazy { Hear.Listener.of(app.resources.openRawResource(R.raw.hear).use { it.readBytes() }) }
    // (A new number here when the listener learns something new.)
    private fun sound(s: Song) = File(dir, "${s.id}.1")
    private fun result(s: Song) = File(dir, "${s.id}.fit")

    /** Listens to it, if it hasn't yet. Throws when that can't be done (not here and no internet, or a file it can't read). */
    suspend fun hear(s: Song): ByteArray = withContext(quiet) {
        val f = sound(s)
        if (f.exists()) return@withContext f.readBytes()
        if (s.ms > 15 * 60_000) error("too long")
        val uri = Files.uriOf(s)
        if (!Files.whole(uri) && !Files.may()) error("not here")
        val y = listener.hear(read(uri))
        val new = File(dir, "${s.id}.new")
        new.writeBytes(y)
        new.renameTo(f)
        dir.listFiles().orEmpty().filter { it.name.endsWith(".1") }.let { l -> if (l.size > KEEP) l.sortedBy { it.lastModified() }.take(l.size - KEEP).forEach { it.delete(); File(dir, it.name.removeSuffix(".1") + ".fit").delete() } }
        y
    }

    /** The lines of this song where they're sung in it; null when there's nothing to go by. Kept, so the next time it's there at once. */
    suspend fun place(s: Song, lines: List<LLine>, how: Hear.How, longer: Double, late: Int = 0): Hear.Fit? = known(s, lines, how, longer, late) ?: run {
        val y = hear(s)
        withContext(quiet) {
            Hear.fit(Hear.Heard(y), lines, how, longer, late)?.also { f ->
                result(s).writeText(JSONObject().put("k", key(lines, how, longer, late)).put("by", f.by).put("sure", f.sure).put("how", f.how.name)
                    .put("t", JSONArray(f.lines.map { it.t })).put("w", JSONArray(f.lines.map { JSONArray(it.ws) })).toString())
            }
        }
    }
    /** What's known already. */
    fun known(s: Song, lines: List<LLine>, how: Hear.How, longer: Double, late: Int = 0): Hear.Fit? = runCatching {
        val f = result(s)
        if (!f.exists()) return null
        val o = JSONObject(f.readText())
        if (o.getString("k") != key(lines, how, longer, late)) return null
        val t = o.getJSONArray("t")
        val w = o.getJSONArray("w")
        Hear.Fit(lines.mapIndexed { i, l -> l.copy(t = t.getLong(i), ws = w.getJSONArray(i).let { a -> List(a.length()) { a.getLong(it) } }) }, o.getInt("by"), o.getDouble("sure"), Hear.How.valueOf(o.getString("how")))
    }.getOrNull()
    private fun key(lines: List<LLine>, how: Hear.How, longer: Double, late: Int): String {
        var a = 7L
        for (l in lines) { a = a * 31 + l.t; a = a * 31 + l.text.hashCode(); for (w in l.ws) a = a * 31 + w }
        return "1 $how $late ${Math.round(longer)} ${lines.size} $a"
    }

    /** The whole song, decoded piece by piece (never all of it in memory): what [Hear.Sound] makes of it. */
    private suspend fun read(uri: Uri): FloatArray {
        val x = MediaExtractorCompat(DefaultExtractorsFactory(), Files.source())
        var codec: MediaCodec? = null
        try {
            x.setDataSource(uri, 0)
            val track = (0 until x.trackCount).first { x.getTrackFormat(it).getString(MediaFormat.KEY_MIME).orEmpty().startsWith("audio/") }
            x.selectTrack(track)
            val form = x.getTrackFormat(track)
            // (What an MP3 or AAC file has before its song begins is left out here, the same as the player does.)
            var early = if (form.containsKey("encoder-delay")) form.getInteger("encoder-delay") else 0
            if (early > 0) { form.setInteger("encoder-delay", 0); form.setInteger("encoder-padding", 0) }
            // (Room for the largest piece a file can have.)
            if (!form.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE) || form.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE) < 65536) form.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 65536)
            val c = MediaCodec.createDecoderByType(form.getString(MediaFormat.KEY_MIME)!!).also { codec = it }
            c.configure(form, null, null, 0)
            c.start()
            val info = MediaCodec.BufferInfo()
            var all: Hear.Sound? = null
            var fed = false
            var idle = 0
            while (true) {
                currentCoroutineContext().ensureActive()
                if (!fed) {
                    val i = c.dequeueInputBuffer(if (idle > 0) 5000 else 0)
                    if (i >= 0) {
                        val size = x.readSampleData(c.getInputBuffer(i)!!, 0)
                        if (size < 0) { c.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); fed = true }
                        else { c.queueInputBuffer(i, 0, size, x.sampleTime, 0); x.advance() }
                    }
                }
                val o = c.dequeueOutputBuffer(info, 5000)
                if (o < 0) { if (++idle > 2000) error("the decoder stopped"); continue }
                idle = 0
                if (info.size > 0) {
                    val out = c.outputFormat
                    val ways = out.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
                    val rate = out.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    val kind = if (out.containsKey(MediaFormat.KEY_PCM_ENCODING)) out.getInteger(MediaFormat.KEY_PCM_ENCODING) else AudioFormat.ENCODING_PCM_16BIT
                    val to = all ?: Hear.Sound(rate).also { s -> all = s; repeat((info.presentationTimeUs.coerceIn(0, 10_000_000) * rate / 1_000_000).toInt()) { s.add(0f, 0f) } }
                    val b = c.getOutputBuffer(o)!!
                    b.position(info.offset).limit(info.offset + info.size)
                    val r = if (ways > 1) 1 else 0
                    fun put(a: Float, z: Float) { if (early > 0) early-- else to.add(a, z) }
                    when (kind) {
                        AudioFormat.ENCODING_PCM_16BIT -> { val p = b.asShortBuffer(); var k = 0; while (k + ways <= p.remaining()) { put(p.get(k) / 32768f, p.get(k + r) / 32768f); k += ways } }
                        AudioFormat.ENCODING_PCM_FLOAT -> { val p = b.asFloatBuffer(); var k = 0; while (k + ways <= p.remaining()) { put(p.get(k), p.get(k + r)); k += ways } }
                        else -> error("sound of kind $kind")
                    }
                }
                c.releaseOutputBuffer(o, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
            }
            return all?.done() ?: error("no sound")
        } finally {
            runCatching { codec?.stop() }
            codec?.release()
            x.release()
        }
    }
}
