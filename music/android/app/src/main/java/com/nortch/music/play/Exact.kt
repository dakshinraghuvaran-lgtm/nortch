@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.nortch.music.play

import android.net.Uri
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorInput
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.mp3.Mp3Extractor
import com.nortch.music.cloud.Files

/**
 * Opens songs like Media3 does, but for MP3s that take more room where there's more to hear (VBR):
 * those only carry a rough map, so after a jump the clock could be half a second or more beside what's
 * heard, and the lyrics with it. When all of such a file is on the phone, it's read through for an exact one.
 */
internal object Exact : ExtractorsFactory {
    private val usual = DefaultExtractorsFactory()
    override fun createExtractors(): Array<Extractor> = usual.createExtractors()
    override fun createExtractors(uri: Uri, headers: Map<String, List<String>>): Array<Extractor> = usual.createExtractors(uri, headers).let { if (Files.whole(uri)) arrayOf<Extractor>(Varied()) + it else it }
}

internal class Varied(private val it: Mp3Extractor = Mp3Extractor(Mp3Extractor.FLAG_ENABLE_INDEX_SEEKING)) : Extractor by it {
    override fun getUnderlyingImplementation(): Extractor = it
    override fun sniff(input: ExtractorInput): Boolean { val yes = varies(input); input.resetPeekPosition(); return yes && it.sniff(input) }
}

/** Is this an MP3 with a "Xing" note in its first frame? (The ones that stay the same say "Info", or nothing.) */
internal fun varies(input: ExtractorInput): Boolean = try { noted(input) } catch (_: java.io.EOFException) { false }
private fun noted(input: ExtractorInput): Boolean {
    val head = ByteArray(10)
    if (!input.peekFully(head, 0, 10, true)) return false
    var left = 0
    // (Its name and cover come first.)
    if (head[0] == 'I'.code.toByte() && head[1] == 'D'.code.toByte() && head[2] == '3'.code.toByte()) {
        val size = (6..9).fold(0) { n, i -> n shl 7 or (head[i].toInt() and 127) } + if (head[5].toInt() and 16 != 0) 10 else 0
        if (size > 12 shl 20 || !input.advancePeekPosition(size, true)) return false
    } else left = 10
    val b = ByteArray(4096)
    if (left > 0) head.copyInto(b)
    while (left < b.size) { val n = input.peek(b, left, b.size - left); if (n < 0) break; left += n }
    for (i in 0..left - 4) if (b[i] == 'X'.code.toByte() && b[i + 1] == 'i'.code.toByte() && b[i + 2] == 'n'.code.toByte() && b[i + 3] == 'g'.code.toByte()) return true
    return false
}
