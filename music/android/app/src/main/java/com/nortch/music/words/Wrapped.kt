package com.nortch.music.words

import java.util.TimeZone
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

// The year in music, from what was played. (The Windows app has the same sums: wrapped.js;
// both are checked with music/cloud/wrapped-check.json.)

data class Play(val song: String, val at: Long, val ms: Long, val device: String)
class About(val artist: String, val album: String, val ms: Long, val genre: String = "", val year: Int = 0)
data class Top(val key: String, val plays: Int, val ms: Long, val song: String, val songs: Int)
class Share(val ms: Long, val artists: Map<String, Long>, val songs: Map<String, Long>)
class Year(
    val ms: Long, val plays: Int, val songs: Int, val artists: Int, val days: Int,
    val topSongs: List<Top>, val topArtists: List<Top>, val topAlbum: Top?,
    val first: Play?, val bigDay: Pair<Long, Long>?, val streak: Pair<Int, Long>, val hours: LongArray, val share: Share,
    val genres: List<Pair<String, Long>>, /** 0: not known */ val age: Int, /** The song of each month. */ val chapters: List<String?>,
)

private val AND = Regex("\\s*[,;]\\s*|\\s+(?:feat|ft)\\.?\\s+", RegexOption.IGNORE_CASE)
/** "Anirudh, Dhanush feat. X" → each of them. */
fun singers(artist: String) = artist.split(AND).map { it.trim() }.filter { it.isNotEmpty() }

/** A play is kept as "song|second|ms|device". */
fun packPlay(p: Play) = "${p.song}|${(p.at + 500) / 1000}|${p.ms}|${p.device.replace('|', ' ')}"
fun openPlay(s: String): Play? {
    val f = s.split("|")
    val at = f.getOrNull(1)?.toLongOrNull() ?: return null
    val ms = f.getOrNull(2)?.toLongOrNull() ?: return null
    return if (f[0].isNotEmpty() && at > 0 && ms >= 0) Play(f[0], at * 1000, ms, f.getOrElse(3) { "" }) else null
}

/** Long enough to count as "played it": half a minute, or half of a short song. */
fun counts(ms: Long, length: Long) = ms >= min(30000.0, length.coerceAtLeast(1) / 2.0)

private const val DAY = 86_400_000L

private class Sum(val key: String, val song: String) { var plays = 0; var ms = 0L; val songs = HashSet<String>() }

fun yearOf(plays: List<Play>, year: Int, zone: TimeZone = TimeZone.getDefault(), song: (String) -> About?): Year {
    val bySong = LinkedHashMap<String, Sum>()
    val byArtist = LinkedHashMap<String, Sum>()
    val byAlbum = LinkedHashMap<String, Sum>()
    val byDay = java.util.TreeMap<Long, Long>()
    val byGenre = LinkedHashMap<String, Sum>()
    val byYear = java.util.TreeMap<Int, Long>()
    val inMonth = List(12) { HashMap<String, Long>() }
    val utc = java.util.GregorianCalendar(TimeZone.getTimeZone("UTC"))
    val hours = LongArray(24)
    val from = java.util.GregorianCalendar(TimeZone.getTimeZone("UTC")).apply { clear(); set(year, 0, 1) }.timeInMillis
    val to = java.util.GregorianCalendar(TimeZone.getTimeZone("UTC")).apply { clear(); set(year + 1, 0, 1) }.timeInMillis
    var ms = 0L
    var count = 0
    var first: Play? = null
    fun add(map: MutableMap<String, Sum>, key: String, p: Play, n: Int) = map.getOrPut(key) { Sum(key, p.song) }.run { this.plays += n; this.ms += p.ms; songs += p.song }
    for (p in plays.sortedBy { it.at }) {
        val local = p.at + zone.getOffset(p.at)
        if (local !in from until to) continue
        val s = song(p.song)
        val n = if (counts(p.ms, s?.ms ?: 0)) 1 else 0
        ms += p.ms
        count += n
        if (first == null && n == 1) first = p
        hours[(local % DAY / 3_600_000).toInt()] += p.ms
        byDay.merge(local / DAY, p.ms) { a, b -> a + b }
        if (s == null) continue // removed since: its time still counts
        add(bySong, p.song, p, n)
        singers(s.artist).toSet().forEach { add(byArtist, it, p, n) }
        if (s.album.isNotEmpty()) add(byAlbum, s.album, p, n)
        if (s.genre.isNotEmpty()) add(byGenre, s.genre, p, n)
        if (s.year in 1901..year) byYear.merge(s.year, p.ms) { a, b -> a + b }
        utc.timeInMillis = local
        inMonth[utc.get(java.util.Calendar.MONTH)].merge(p.song, p.ms) { a, b -> a + b }
    }
    fun top(x: Sum) = Top(x.key, x.plays, x.ms, x.song, x.songs.size)
    val byTime = compareByDescending<Sum> { it.ms }.thenBy { it.key }
    var streak = 0 to 0L
    var run = 0
    var before = Long.MIN_VALUE
    for (d in byDay.keys) {
        run = if (before == d - 1) run + 1 else 1
        if (run >= streak.first) streak = run to d * DAY
        before = d
    }
    val artists = byArtist.values.sortedWith(byTime)
    // The listening age: most people love the songs of when they were 20.
    val dated = byYear.values.sum()
    var half = 0L
    val middle = byYear.entries.firstOrNull { half += it.value; half * 2 >= dated }?.key
    return Year(
        ms, count, bySong.values.count { it.plays > 0 }, byArtist.values.count { it.plays > 0 }, byDay.size,
        bySong.values.sortedWith(compareByDescending<Sum> { it.plays }.then(byTime)).take(10).map(::top), artists.take(10).map(::top),
        byAlbum.values.minWithOrNull(byTime)?.let(::top), first,
        byDay.entries.maxWithOrNull(compareBy<Map.Entry<Long, Long>> { it.value }.thenBy { it.key })?.let { it.key * DAY to it.value }, streak, hours,
        // What friends may see of it.
        Share(ms, artists.take(60).associate { it.key to it.ms }, bySong.values.sortedByDescending { it.ms }.take(100).associate { it.key to it.ms }),
        byGenre.values.sortedWith(byTime).take(5).map { it.key to it.ms }, if (middle != null && dated * 2 > ms) year - middle + 20 else 0,
        inMonth.map { m -> m.entries.minWithOrNull(compareByDescending<Map.Entry<String, Long>> { it.value }.thenBy { it.key })?.key },
    )
}

/** How alike two years are (0–100: the time spent on each singer), and the song both played most. */
fun compare(a: Share, b: Share): Pair<Int, String?> {
    fun len(m: Map<String, Long>) = sqrt(m.values.sumOf { it.toDouble() * it })
    val all = len(a.artists) * len(b.artists)
    val dot = a.artists.entries.sumOf { (k, v) -> v.toDouble() * (b.artists[k] ?: 0) }
    val song = a.songs.mapValues { (k, v) -> min(v, b.songs[k] ?: 0) }.filterValues { it > 0 }.maxByOrNull { it.value }?.key
    return (if (all > 0) (100 * dot / all).roundToInt() else 0) to song
}

/** When you listen, in words. */
fun mood(h: LongArray): String {
    fun part(a: Int, b: Int): Long { var s = 0L; var i = a; while (i != b) { s += h[i]; i = (i + 1) % 24 }; return s }
    return listOf("Early bird" to part(5, 9), "Daytime listener" to part(9, 17), "Evening person" to part(17, 22), "Night owl" to part(22, 5)).maxByOrNull { it.second }!!.first
}
