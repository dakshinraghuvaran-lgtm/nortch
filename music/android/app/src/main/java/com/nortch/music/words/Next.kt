package com.nortch.music.words

import com.nortch.music.cloud.Gift
import com.nortch.music.cloud.Song
import java.util.GregorianCalendar
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.floor

// What 3.0 adds up: songs like these, playlists that fill themselves, listening stats, badges,
// doubles, and the guessing game. (Windows: next.js; both are checked with
// music/cloud/next-check.json.)

private const val DAY = 86_400_000L

/** Songs like [seeds] (the last ones played), for when a list is over. [skip]: ones that were just on. */
fun radio(seeds: List<Song>, songs: List<Song>, song: Map<String, Song>, plays: List<Play>, key: String, n: Int = 25, skip: Set<String> = emptySet()): List<Song> {
    val who = seeds.flatMapTo(HashSet()) { singers(it.artist) }
    val album = seeds.mapTo(HashSet()) { it.album }.apply { remove("") }
    val genre = seeds.mapTo(HashSet()) { plain(it.genre) }.apply { remove("") }
    val year = seeds.map { it.year }.filter { it > 0 }.let { if (it.isEmpty()) 0.0 else it.average() }
    val own = seeds.mapTo(HashSet()) { it.id }
    val r = dice(key)
    val fit = suits(tasteOf(plays, song))
    return best(songs.mapNotNull { s ->
        val x = r()
        if (s.id in own || s.id in skip) null
        else Scored((if (singers(s.artist).any { it in who }) 1.0 else 0.0) + (if (s.album in album) 0.5 else 0.0) + (if (plain(s.genre) in genre) 0.5 else 0.0) + (if (year > 0 && s.year > 0 && abs(s.year - year) <= 3) 0.25 else 0.0) + fit(s) * 0.3 + x * 0.7, s)
    }, n, 6).map { it.song }
}

/** What a playlist that fills itself asks for. [days]: added in the last so many; [played]: any | never | often; [order]: new | name | plays | mix. */
data class Rule(val who: String = "", val genre: String = "", val from: Int = 0, val to: Int = 0, val liked: Boolean = false, val days: Int = 0, val played: String = "any", val order: String = "new", val max: Int = 100) {
    fun map() = mapOf("who" to who, "genre" to genre, "from" to from, "to" to to, "liked" to liked, "days" to days, "played" to played, "order" to order, "max" to max)
    companion object {
        fun of(m: Map<*, *>): Rule {
            fun s(k: String, or: String) = m[k] as? String ?: or
            fun n(k: String, or: Int) = (m[k] as? Number)?.toInt() ?: or
            return Rule(s("who", ""), s("genre", ""), n("from", 0), n("to", 0), m["liked"] == true, n("days", 0), s("played", "any"), s("order", "new"), n("max", 100))
        }
    }
}
fun smart(r: Rule, songs: List<Song>, song: Map<String, Song>, plays: List<Play>, liked: Map<String, Long>, now: Long = System.currentTimeMillis()): List<Song> {
    val who = plain(r.who)
    val genre = plain(r.genre)
    val n = HashMap<String, Int>()
    for (p in plays) if (counts(p.ms, song[p.song]?.ms ?: 0)) n.merge(p.song, 1) { a, b -> a + b }
    var list = songs.filter { s ->
        (who.isEmpty() || who in s.find.second) && (genre.isEmpty() || genre in plain(s.genre)) && (r.from == 0 || s.year >= r.from) && (r.to == 0 || s.year in 1..r.to) &&
            (!r.liked || s.id in liked) && (r.days == 0 || s.at > now - r.days * DAY) && (r.played == "any" || if (r.played == "never") s.id !in n else (n[s.id] ?: 0) > 1)
    }
    when (r.order) {
        "name" -> list = list.sortedBy { it.title.lowercase() }
        "plays" -> list = list.sortedByDescending { n[it.id] ?: 0 }
        "mix" -> { val d = dice("mix" + dayName(now)); list = list.map { d() to it }.sortedBy { it.first }.map { it.second } }
    }
    return if (r.max > 0) list.take(r.max) else list
}

/* ---------------- listening stats ---------------- */

class Heard(val id: String, /** (A singer's: one of theirs.) */ val song: String) { var ms = 0L; var plays = 0 }
class Span(val ms: Long, val plays: Int, val songs: List<Heard>, val artists: List<Heard>, val hours: LongArray)
/** What was played between two moments. */
fun spanOf(plays: List<Play>, song: Map<String, Song>, from: Long = 0, to: Long = Long.MAX_VALUE): Span {
    val songs = HashMap<String, Heard>()
    val artists = HashMap<String, Heard>()
    val hours = LongArray(24)
    val zone = TimeZone.getDefault()
    var ms = 0L
    var n = 0
    for (p in plays) {
        if (p.at < from || p.at >= to) continue
        val s = song[p.song]
        val c = if (counts(p.ms, s?.ms ?: 0)) 1 else 0
        ms += p.ms
        n += c
        hours[((p.at + zone.getOffset(p.at)) % DAY / 3_600_000).toInt()] += p.ms
        if (s == null) continue
        songs.getOrPut(p.song) { Heard(p.song, p.song) }.run { this.ms += p.ms; this.plays += c }
        for (a in singers(s.artist).toSet()) artists.getOrPut(a) { Heard(a, p.song) }.run { this.ms += p.ms; this.plays += c }
    }
    fun top(m: Map<String, Heard>) = m.values.sortedWith(compareByDescending<Heard> { it.ms }.thenBy { it.id })
    return Span(ms, n, top(songs), top(artists), hours)
}

/** "2026-12-27" as a number of days. */
private fun dayNumber(d: String) = GregorianCalendar(TimeZone.getTimeZone("UTC")).run { clear(); set(d.substring(0, 4).toInt(), d.substring(5, 7).toInt() - 1, d.substring(8, 10).toInt()); (timeInMillis / DAY).toInt() }
/** Days in a row with music: until now (today may still come), and the most ever. */
fun streak(days: Map<String, Long>, now: Long = System.currentTimeMillis()): Pair<Int, Int> {
    val all = days.filter { it.value >= 60_000 }.keys.map(::dayNumber).sorted()
    var most = 0
    var run = 0
    all.forEachIndexed { i, d -> run = if (i > 0 && all[i - 1] == d - 1) run + 1 else 1; most = maxOf(most, run) }
    return (if (all.isNotEmpty() && all.last() >= dayNumber(dayName(now)) - 1) run else 0) to most
}
/** A small goal; it's yours when [have] reaches [goal]. */
class Badge(val id: String, val name: String, val about: String, val have: Double, val goal: Int) { val won get() = have >= goal }
fun badges(plays: List<Play>, song: Map<String, Song>): List<Badge> {
    val t = spanOf(plays, song)
    val row = streak(daysOf(plays)).second.toDouble()
    fun at(a: Int, b: Int) = (a until b).sumOf { t.hours[it] } / 3_600_000.0
    val hours = t.ms / 3_600_000.0
    val most = (t.songs.maxOfOrNull { it.plays } ?: 0).toDouble()
    val full = t.songs.count { it.plays > 0 }.toDouble()
    val who = t.artists.count { it.plays > 0 }.toDouble()
    fun b(id: String, name: String, about: String, have: Double, goal: Int) = Badge(id, name, about, minOf(goal.toDouble(), floor(have * 100) / 100), goal)
    return listOf(
        b("hour", "First hour", "An hour of music", hours, 1), b("ten", "Warmed up", "10 hours of music", hours, 10), b("hundred", "Can't stop", "100 hours of music", hours, 100),
        b("three", "Three in a row", "Music 3 days in a row", row, 3), b("week", "Whole week", "Music 7 days in a row", row, 7), b("month", "Every single day", "Music 30 days in a row", row, 30),
        b("again", "One more time", "The same song 25 times", most, 25), b("wide", "Explorer", "50 different songs", full, 50), b("voices", "All the voices", "25 different singers", who, 25),
        b("owl", "Night owl", "2 hours after midnight", at(0, 5), 2), b("bird", "Early bird", "2 hours before 8 in the morning", at(5, 8), 2),
    )
}

/* ---------------- tidying up ---------------- */

// What makes a song with the same name another recording: "(Karaoke)", "- Lofi Remix", "(Hindi)", "Part 2".
private val OTHER = Regex("remix|mash-?up|lo-?fi|slow(?:ed)?|reverb|sped|speed|nightcore|\\blive\\b|acoustic|unplugged|instrumental|karaoke|reprise|\\bcover\\b|\\bbgm\\b|theme|\\b(?:8|16)d\\b|\\b(?:fe)?male\\b|duet|\\bsad\\b|\\bhappy\\b|\\bmix\\b|piano|violin|flute|tamil|telugu|hindi|malayalam|kannada|\\b(?:part|pt|vol|chapter)\\W*\\d+", RegexOption.IGNORE_CASE)
private val WHOSE = Regex("\\b(?:from|feat|ft|featuring|with|prod|by)\\b[^)\\]]*", RegexOption.IGNORE_CASE)
private val REST = Regex("[(\\[]|\\s[-\u2013]\\s")
fun kind(title: String): Set<String> {
    val cut = REST.find(title)?.range?.first ?: return emptySet()
    return OTHER.findAll(WHOSE.replace(title.substring(cut), " ").lowercase()).mapTo(HashSet()) { m -> m.value.filter { it.isLetterOrDigit() } }
}
/** Two files of one song: their names sound the same, the same people sing (or nobody says who), and they're as long. */
fun same(a: Song, b: Song): Boolean {
    if (a.tone != b.tone || a.tone.isEmpty()) return false
    val off = abs(a.ms - b.ms)
    if (off > 6000) return false
    val x = singers(a.artist).mapTo(HashSet(), ::plain)
    val y = singers(b.artist).map(::plain)
    val known = x.isNotEmpty() && y.isNotEmpty()
    return off <= (if (known && y.any { it in x }) 6000 else if (known) 1200 else 2500) && kind(a.title) == kind(b.title)
}
/** The one of [songs] that [s] is already, perhaps under a longer name ("Hukum Thalaivar Alappara"), or null. */
fun already(s: Song, songs: List<Song>): Song? = songs.filter { same(it, s) }.minByOrNull { abs(it.ms - s.ms) } ?: run {
    val who = singers(s.artist).mapTo(HashSet(), ::plain)
    if (who.isEmpty()) null else songs.firstOrNull { x ->
        abs(x.ms - s.ms) <= 2500 && minOf(x.tone.length, s.tone.length) >= 5 && (x.tone.startsWith(s.tone) || s.tone.startsWith(x.tone)) && singers(x.artist).any { plain(it) in who } && kind(x.title) == kind(s.title)
    }
}

/** The same song more than once: the best copy, then the others. Other versions (much longer, shorter) aren't doubles. */
fun doubles(songs: List<Song>): List<List<Song>> {
    val out = ArrayList<List<Song>>()
    for ((k, all) in songs.groupBy { it.tone }) {
        if (k.isEmpty() || all.size < 2) continue
        val left = all.sortedWith(compareByDescending<Song> { it.bytes }.thenBy { it.id }).toMutableList()
        while (left.isNotEmpty()) {
            val s = left.removeAt(0)
            val who = singers(s.artist).mapTo(HashSet(), ::plain)
            val same = left.filter { x -> abs(x.ms - s.ms) <= 4000 && kind(x.title) == kind(s.title) && (x.artist.isEmpty() || s.artist.isEmpty() || singers(x.artist).any { plain(it) in who }) }
            if (same.isNotEmpty()) out += listOf(s) + same
            left.removeAll(same.toSet())
        }
    }
    return out
}

/* ---------------- a line you remember ---------------- */

private fun heard(t: String) = ears(plain(t))
/** What [findLine] needs of a song's lines: how each sounds, also in English letters. */
fun keysOf(lines: List<Pair<String, String>>) = lines.map { (t, en) -> heard(t) to if (en.isEmpty()) "" else heard(en) }
/** Which line has these words (also when they run on into the next one), or -1. Spelling doesn't matter much: "vaathi", "vathi". */
fun findLine(keys: List<Pair<String, String>>, q: String): Int {
    val k = heard(q)
    if (k.codePointCount(0, k.length) < 4) return -1
    for (e in 0..1) { val i = keys.indexOfFirst { k in if (e == 0) it.first else it.second }; if (i >= 0) return i }
    for (e in 0..1) { val i = keys.indices.firstOrNull { n -> val x = keys[n]; val y = keys.getOrNull(n + 1); k in if (e == 0) x.first + y?.first.orEmpty() else x.second + y?.second.orEmpty() }; if (i != null) return i }
    return -1
}

/* ---------------- days for two ---------------- */

/** How many days since "2024-02-14". */
fun daysSince(since: String, now: Long = System.currentTimeMillis()) = if (since.isEmpty()) 0 else dayNumber(dayName(now)) - dayNumber(since)
/** A special day: in [left] days (0: today). [began]: it's the day it all began. */
class Coming(val day: String, val text: String, val left: Int, val began: Boolean)
fun nextDay(g: Gift, now: Long = System.currentTimeMillis()): Coming? {
    val today = dayName(now)
    val year = today.take(4).toInt()
    // (February 29 is on March 1 in other years.)
    fun left(d: String): Int {
        for (y in year..year + 1) { val n = GregorianCalendar(TimeZone.getTimeZone("UTC")).run { clear(); set(y, d.take(2).toInt() - 1, d.drop(3).toInt()); (timeInMillis / DAY).toInt() } - dayNumber(today); if (n >= 0) return n }
        return 0
    }
    val all = g.days.filter { it.first.isNotEmpty() }.map { (d, t) -> Coming(d, t, left(d), false) } + if (g.since.isEmpty()) emptyList() else listOf(g.since.drop(5).let { Coming(it, "", left(it), true) })
    return all.minByOrNull { it.left }
}

/* ---------------- guess the song ---------------- */

class Round(val song: Song, /** Where the clip starts (ms). */ val start: Long, val choices: List<Song>)
/** The wrong ones are close: the same singer, when there are some. */
fun quiz(pool: List<Song>, songs: List<Song>, key: String, n: Int = 10): List<Round> {
    val r = dice(key)
    fun pick(l: MutableList<Song>) = l.removeAt((r() * l.size).toInt())
    val from = pool.filterTo(ArrayList()) { it.ms > 40_000 }
    val out = ArrayList<Round>()
    while (out.size < n && from.isNotEmpty()) {
        val s = pick(from)
        val who = singers(s.artist).toSet()
        val names = hashSetOf(plain(s.title))
        val wrong = ArrayList<Song>()
        val near = songs.filterTo(ArrayList()) { x -> singers(x.artist).any { it in who } }
        val rest = ArrayList(songs)
        while (wrong.size < 3 && near.size + rest.size > 0) { val x = pick(if (near.isNotEmpty() && wrong.size < 2) near else if (rest.isNotEmpty()) rest else near); if (names.add(plain(x.title))) wrong += x }
        if (wrong.size < 3) break
        wrong.add((r() * 4).toInt(), s)
        out += Round(s, Math.round(s.ms * (0.2 + r() * 0.4)), wrong)
    }
    return out
}
/** Points for the right answer: the sooner, the more. */
fun points(ms: Long, all: Long = 10_000) = Math.round(500 + 500 * maxOf(0.0, 1 - ms / all.toDouble())).toInt()
