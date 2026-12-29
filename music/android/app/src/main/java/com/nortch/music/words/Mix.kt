package com.nortch.music.words

import com.nortch.music.cloud.Song
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// Lists the app makes by itself: mixes, Blend, listening time. (The Windows app: mix.js.)

private const val DAY = 86_400_000L
/** "2026-12-27" */
fun dayName(at: Long): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(at))

/** What someone likes, from what they played, the most first. */
fun tasteOf(plays: List<Play>, song: Map<String, Song>, since: Long = 0): Share {
    val artists = HashMap<String, Long>()
    val songs = HashMap<String, Long>()
    var ms = 0L
    for (p in plays) {
        val s = song[p.song]
        if (p.at < since || s == null) continue
        ms += p.ms
        songs.merge(p.song, p.ms) { a, b -> a + b }
        singers(s.artist).toSet().forEach { artists.merge(it, p.ms) { a, b -> a + b } }
    }
    fun most(m: Map<String, Long>, n: Int) = m.entries.sortedByDescending { it.value }.take(n).associate { it.key to it.value }
    return Share(ms, most(artists, 60), most(songs, 100))
}

/** Listening time a day. */
fun daysOf(plays: List<Play>): Map<String, Long> { val f = SimpleDateFormat("yyyy-MM-dd", Locale.US); return plays.groupingBy { f.format(Date(it.at)) }.fold(0L) { a, p -> a + p.ms } }
class OneDay(val day: String, val at: Long, val ms: Long)
/** The last [n] days, oldest first. */
fun lastDays(days: Map<String, Long>, n: Int, now: Long = System.currentTimeMillis()) = List(n) { i -> val at = now - (n - 1 - i) * DAY; dayName(at).let { OneDay(it, at, days[it] ?: 0) } }

/** Numbers that look random but are the same all day (and the same as on Windows). */
fun dice(seed: String): () -> Double {
    var h = 2166136261L.toInt()
    var i = 0
    while (i < seed.length) { val c = seed.codePointAt(i); h = (h xor seed[i].code) * 16777619; i += Character.charCount(c) }
    return {
        h = (h xor (h ushr 15)) * (h or 1)
        h = h xor (h + (h xor (h ushr 7)) * (h or 61))
        ((h xor (h ushr 14)).toLong() and 0xFFFFFFFFL) / 4294967296.0
    }
}

/** How much a song suits a taste: 0 (not at all) to 1.6. */
internal fun suits(t: Share): (Song) -> Double {
    val topSong = maxOf(1L, t.songs.values.maxOrNull() ?: 0).toDouble()
    val topArtist = maxOf(1L, t.artists.values.maxOrNull() ?: 0).toDouble()
    return { s -> (t.songs[s.id] ?: 0) / topSong + 0.6 * (singers(s.artist).maxOfOrNull { (t.artists[it] ?: 0) / topArtist } ?: 0.0) }
}
internal class Scored(val score: Double, val song: Song, val who: Int = 0)
/** The best, at most [each] of one singer. */
internal fun best(all: List<Scored>, n: Int, each: Int): List<Scored> {
    val used = HashMap<String, Int>()
    return all.sortedByDescending { it.score }.asSequence().filter { x -> used.merge(singers(x.song.artist).firstOrNull().orEmpty(), 1) { a, b -> a + b }!! <= each }.take(n).toList()
}

/** One playlist from several people's tastes: each song, and whose taste it's from (-1: everyone's). */
fun blend(tastes: List<Share>, songs: List<Song>, seed: String, n: Int = 50): List<Pair<Song, Int>> {
    val r = dice(seed)
    val fit = tastes.map(::suits)
    return best(songs.mapNotNull { s ->
        val each = fit.map { it(s) }
        val x = r()
        val top = each.max()
        val low = each.min()
        if (top <= 0) null else Scored(low * 1.5 + each.sum() / each.size + x * 0.2, s, if (low > top * 0.35) -1 else each.indexOf(top))
    }, n, 6).map { it.song to it.who }
}

/** Songs to start with right now: ones you like and ones near them, not what was just on. Others every few hours. */
fun picks(songs: List<Song>, song: Map<String, Song>, plays: List<Play>, liked: Map<String, Long>, now: Long = System.currentTimeMillis(), n: Int = 20): List<Song> {
    if (songs.size < 8) return emptyList()
    val fit = suits(tasteOf(plays, song, now - 45 * DAY))
    val just = plays.filter { it.at > now - 3 * 3_600_000L }.mapTo(HashSet()) { it.song }
    val r = dice("picks" + now / (6 * 3_600_000L))
    return best(songs.map { val x = r(); Scored(fit(it) * 0.8 + (if (it.id in liked) 0.3 else 0.0) + x * 0.8 - (if (it.id in just) 0.7 else 0.0), it) }, n, 3).map { it.song }
}

class Mix(val id: String, val name: String, val sub: String, val songs: List<Song>)
/** Playlists made for you, new every day. */
fun mixes(songs: List<Song>, song: Map<String, Song>, plays: List<Play>, liked: Map<String, Long>, now: Long = System.currentTimeMillis()): List<Mix> {
    if (songs.size < 12) return emptyList()
    val day = dayName(now)
    val t = tasteOf(plays, song, now - 60 * DAY)
    val fit = suits(t)
    val out = ArrayList<Mix>()
    fun add(id: String, name: String, sub: String, l: List<Song>) { if (l.size > 5) out += Mix(id, name, sub, l) }
    if (t.ms > 0) { val r = dice("daily$day"); add("daily", "Daily mix", "Your favourites and what's near them", best(songs.map { Scored(fit(it) + (if (it.id in liked) 0.3 else 0.0) + r() * 0.8, it) }, 40, 6).map { it.song }) }
    val lately = plays.filter { it.at > now - 21 * DAY }.mapTo(HashSet()) { it.song }
    val ever = plays.mapTo(HashSet()) { it.song }
    val a = dice("again$day")
    val f = dice("fresh$day")
    add("again", "Hello again", "Ones you like and haven't played for a while", songs.filter { it.id !in lately && (it.id in liked || it.id in ever) }.map { Scored(a(), it) }.sortedBy { it.score }.take(40).map { it.song })
    add("fresh", "Not played yet", "In your cloud, new to you", best(songs.filter { it.id !in ever }.map { Scored(fit(it) + f(), it) }, 40, 5).map { it.song })
    for (x in t.artists.keys.take(4)) {
        val own = songs.filter { x in singers(it.artist) }
        if (own.size < 4) continue
        val r = dice(x + day)
        val near = own.flatMapTo(HashSet()) { singers(it.artist) + it.album }.apply { remove("") }
        val mine = own.toSet()
        add("by:$x", "$x mix", "And others like it", (own.map { Scored(1 + r(), it) } + songs.filter { it !in mine && (it.album in near || singers(it.artist).any(near::contains)) }.map { Scored(r() * 1.5, it) }).sortedByDescending { it.score }.take(40).map { it.song })
    }
    return out
}
