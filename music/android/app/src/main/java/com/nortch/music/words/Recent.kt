package com.nortch.music.words

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

// What was played or added lately, day by day. (Windows: src/lib/recent.js.)

private fun midnight(at: Long) = Calendar.getInstance().run { timeInMillis = at; set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0); this }
/** What a day is called: Today, Yesterday, Monday, 12 December. */
fun dayTitle(at: Long, now: Long): String {
    val a = midnight(at)
    val b = midnight(now)
    // (Rounded: where the clock changes, a day isn't always 24 hours.)
    val days = Math.round((b.timeInMillis - a.timeInMillis) / 86_400_000.0)
    return when {
        days <= 0 -> "Today"
        days == 1L -> "Yesterday"
        days < 7 -> SimpleDateFormat("EEEE", Locale.ENGLISH).format(Date(at))
        else -> SimpleDateFormat(if (a.get(Calendar.YEAR) == b.get(Calendar.YEAR)) "d MMMM" else "d MMMM yyyy", Locale.ENGLISH).format(Date(at))
    }
}
/** One song on one day: when it was played last, and how often. */
class Heardat(val song: String, val at: Long, val times: Int)
/** Plays (newest first) as days. A song played again on the same day is there once. */
fun playedDays(plays: List<Play>, known: (String) -> Boolean, now: Long, most: Int = 400): List<Pair<String, List<Heardat>>> {
    val out = LinkedHashMap<String, LinkedHashMap<String, Heardat>>()
    for (p in plays.asSequence().filter { known(it.song) }.take(most)) {
        val day = out.getOrPut(dayTitle(p.at, now)) { LinkedHashMap() }
        val was = day[p.song]
        day[p.song] = if (was == null) Heardat(p.song, p.at, 1) else Heardat(p.song, was.at, was.times + 1)
    }
    return out.map { it.key to it.value.values.toList() }
}

private val keys = java.util.concurrent.ConcurrentHashMap<String, String>()
/** "A.R. Rahman", "A. R. Rahman" and "AR Rahman" are one singer. */
fun who(name: String): String = keys.getOrPut(name) { plain(name).replace(" ", "").ifEmpty { name } }
fun sings(artist: String, name: String): Boolean { val k = who(name); return singers(artist).any { who(it) == k } }
/** The way most songs write each singer (by [who]). */
fun spellings(artists: Iterable<String>): Map<String, String> {
    val seen = HashMap<String, HashMap<String, Int>>()
    for (a in artists) for (s in singers(a)) seen.getOrPut(who(s)) { HashMap() }.merge(s, 1) { x, y -> x + y }
    return seen.mapValues { (_, m) -> m.entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenByDescending { it.key.length }.thenBy { it.key }).first().key }
}

/** A note that's only hearts. It floats up on the other one's screen. */
const val HEART = '\u2665'
fun hearty(text: String) = text.isNotEmpty() && text.all { it == HEART }
