package com.nortch.music.words

import java.text.Normalizer
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.roundToLong

fun clock(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    val h = s / 3600
    val m = s % 3600 / 60
    return if (h > 0) "%d:%02d:%02d".format(Locale.US, h, m, s % 60) else "%d:%02d".format(Locale.US, m, s % 60)
}
fun long(ms: Long): String {
    val m = (ms / 60000.0).roundToInt()
    return if (m < 60) "$m min" else "${m / 60} hr ${m % 60} min"
}
fun size(b: Long) = if (b >= 1_000_000_000) "%.1f GB".format(Locale.US, b / 1e9) else "${(b / 1e6).roundToInt().coerceAtLeast(if (b > 0) 1 else 0)} MB"
private val INDIA = java.text.NumberFormat.getIntegerInstance(Locale("en", "IN"))
fun num(n: Long): String = synchronized(INDIA) { INDIA.format(n) }
fun minutes(ms: Long) = num((ms / 60000.0).roundToLong())
fun many(n: Int, word: String) = "${num(n.toLong())} $word${if (n == 1) "" else "s"}"

private val MARKS = Regex("[\\u0300-\\u036f]")
private val SIGNS = Regex("[^\\p{L}\\p{M}\\p{N}]+")
/** For searching: small letters, no accents, no signs. */
fun plain(s: String) = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFKD).replace(MARKS, "").replace(SIGNS, " ").trim()

/** Pasted lyrics: timed ones (LRC) give lines, plain words give none. */
fun openLyrics(text: String): List<com.nortch.app.lyrics.LLine> =
    com.nortch.app.lyrics.Lrc.parse(text).takeIf { l -> l.count { it.text.isNotEmpty() } > 1 }.orEmpty()

/**
 * Pasted words without times, spread over the song: longer lines last longer, empty ones are a
 * breath. A guess (nobody timed them), until someone taps along. (Windows: lrc.js.)
 */
fun spread(text: String, length: Long): List<com.nortch.app.lyrics.LLine> {
    val rows = text.replace("\r", "").split("\n").map { it.trim() }.dropWhile { it.isEmpty() }.dropLastWhile { it.isEmpty() }
    if (rows.size < 2 || length <= 20000) return emptyList()
    val from = minOf(18000.0, length * 0.07)
    val to = length * 0.95
    val weight = rows.map { l -> if (l.isEmpty()) 7 else 8 + l.codePoints().filter { Character.isLetterOrDigit(it) || Character.getType(it) in NUMBERS }.count().toInt() }
    val all = weight.sum()
    var sum = 0
    val lines = rows.mapIndexed { i, l -> com.nortch.app.lyrics.LLine(Math.round(from + (to - from) * sum / all), l).also { sum += weight[i] } }
    return lines.filterIndexed { i, l -> l.text.isNotEmpty() || lines.getOrNull(i - 1)?.text?.isNotEmpty() == true }
}
private val NUMBERS = setOf(Character.LETTER_NUMBER.toInt(), Character.OTHER_NUMBER.toInt())

/** Where a song's chorus begins: the lines that come again most, as long as possible. (Windows: chat.js.) */
fun chorus(lines: List<String>): Int {
    val keys = lines.map(::plain)
    var best = 0
    var most = 0
    for (i in keys.indices) {
        if (keys[i].isEmpty()) continue
        var sum = 0
        for (j in i + 1 until keys.size) {
            if (keys[j] != keys[i]) continue
            var n = 0
            while (n < 4 && i + n < j && j + n < keys.size && keys[i + n] == keys[j + n]) n++
            sum += n
        }
        if (sum > most) { most = sum; best = i }
    }
    return if (most > 1) best else (lines.size * 0.3f).toInt().coerceAtMost((lines.size - 1).coerceAtLeast(0))
}
private val LOOKS = Regex("[\\uFE0E\\uFE0F\\u200D\\u20E3]")
/** Only a few pictures (emoji), nothing else: they're shown large. */
fun onlyFaces(text: String): Boolean {
    val t = LOOKS.replace(text.filterNot { it.isWhitespace() }, "")
    val all = t.codePoints().toArray().filterNot { it in 0x1F3FB..0x1F3FF }
    return all.isNotEmpty() && all.size <= 6 && all.all { it in 0x1F000..0x1FAFF || it in 0x2600..0x27BF || it in 0x2B00..0x2BFF || it in 0x2300..0x23FF }
}
private val SWEET_WORDS = Regex("(?<![\\p{L}\\p{N}])(love|luv|miss|missed|adore)\\s*(y+o+u+|y+a+|u+)(?![\\p{L}\\p{N}])|\\b(ily|ilysm)\\b|[\\u2665\\u2661\\u2764\\uFE0F]*[\\u2665\\u2661\\u2764]|\\x{1F495}|\\x{1F496}|\\x{1F497}|\\x{1F498}|\\x{1F49D}|\\x{1F49E}|\\x{1F60D}|\\x{1F618}|\\x{1F970}", RegexOption.IGNORE_CASE)
/** Sweet words, or hearts: then hearts fly. */
fun loving(text: String) = SWEET_WORDS.containsMatchIn(text)
