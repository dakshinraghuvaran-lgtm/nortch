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

private val SITE_NOTE = Regex("\\s*[(\\[][^)\\]]*(?:kbps|official|lyric|audio|video|www\\.|\\.com|\\.net|\\.in|masstamilan|isaimini|starmusiq|download)[^)\\]]*[)\\]]", RegexOption.IGNORE_CASE)
private val SITE = Regex("\\s*-?\\s*(?:masstamilan|isaimini|starmusiq|pagalworld)\\S*", RegexOption.IGNORE_CASE)

/** "03 - Anirudh - Hukum (Official Audio) [320kbps].mp3" → title and artist, for files without tags. */
fun fromFileName(name: String): Pair<String, String> {
    var s = name.replace(Regex("\\.[a-zA-Z0-9]{2,5}$"), "").replace('_', ' ').replace(Regex("\\s+"), " ").trim()
    s = s.replace(SITE_NOTE, "").replace(SITE, "").replace(Regex("^\\d{1,3}[\\s.)-]+(?=\\D)"), "").trim()
    val parts = s.split(Regex("\\s+-\\s+"))
    return if (parts.size > 1) parts.drop(1).joinToString(" - ").trim() to parts[0].trim() else s.ifEmpty { name } to ""
}

private val ADDRESS = Regex("\\s*[-|\\[(]?\\s*(?:www\\.)?[a-z0-9-]+\\.(?:com|net|in|dev|io|org|fm|cc|info|biz)\\b[)\\]]?", RegexOption.IGNORE_CASE)
/** Sites put their address in tags: that's not the album. */
fun cleanTag(s: String?) = (s ?: "").replace(ADDRESS, "").replace(Regex("\\s+"), " ").trim()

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
