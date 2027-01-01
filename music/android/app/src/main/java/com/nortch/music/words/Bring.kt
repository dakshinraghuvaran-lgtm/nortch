package com.nortch.music.words

import com.nortch.music.cloud.Song
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream
import org.json.JSONArray
import org.json.JSONObject

// Playlists from Spotify: reads the files it gives you (the ZIP or JSON of "Download your data"),
// CSV lists, or lines of text, and finds their songs in our cloud. (Windows: bring.js; both are
// checked with music/cloud/bring-check.json.)

data class Want(val title: String, val artist: String, /** How long it is, when that's known. */ val ms: Long = 0) {
    val packed get() = "$title|$artist".take(200)
    companion object { fun open(s: String) = Want(s.substringBeforeLast('|'), s.substringAfterLast('|', "")) }
}
/** [from]: what it is on Spotify ("playlist:id"). [total]: how many songs it has there, when not all of them came along. */
class Brought(val name: String, val tracks: List<Want>, val from: String = "", val total: Int = 0)

private fun JSONObject?.any(vararg k: String): String = k.firstNotNullOfOrNull { x -> this?.optString(x)?.takeIf { it.isNotEmpty() && it != "null" } }.orEmpty()
private fun <T> JSONArray?.each(f: (JSONObject?) -> T): List<T> = if (this == null) emptyList() else List(length()) { f(optJSONObject(it)) }

fun readLists(file: String, text: String): List<Brought> {
    val t = text.removePrefix("\uFEFF").trim()
    fun tidy(l: List<Brought>) = l.map { Brought(it.name.trim().ifEmpty { "Playlist" }, it.tracks.filter { x -> x.title.isNotEmpty() }.take(3000)) }.filter { it.tracks.isNotEmpty() }
    if (t.startsWith("{") || t.startsWith("[")) {
        if (t.startsWith("[")) return emptyList()
        val j = JSONObject(t)
        fun track(x: JSONObject?) = Want(x.any("trackName", "track", "name"), x.any("artistName", "artist"))
        j.optJSONArray("playlists")?.let { p -> return tidy(p.each { l -> Brought(l.any("name"), l?.optJSONArray("items").each { track(it?.optJSONObject("track")) }) }) }
        j.optJSONArray("tracks")?.let { p -> return tidy(listOf(Brought("Liked on Spotify", p.each(::track)))) }
        return emptyList()
    }
    val name = file.replace(Regex("\\.[a-z][a-z0-9]{1,4}$", RegexOption.IGNORE_CASE), "").replace('_', ' ')
    // What most players write a playlist to: "#EXTINF:215,Singer - Song", then where its file is.
    if (t.startsWith("#EXTM3U") || file.endsWith(".m3u", true) || file.endsWith(".m3u8", true)) {
        val out = ArrayList<Want>()
        var said: Want? = null
        for (l in t.lines().map { it.trim() }.filter { it.isNotEmpty() }) {
            if (l.startsWith("#EXTINF:")) { val p = l.substringAfter(',', "").trim().split(Regex("\\s+[-–]\\s+"), 2); said = Want(p.last(), if (p.size > 1) p[0] else "", (l.substringAfter(':').substringBefore(',').substringBefore(' ').toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0).toLong() * 1000).takeIf { it.title.isNotEmpty() } }
            else if (!l.startsWith("#")) { out += said ?: fromFileName(l.replace('\\', '/').substringAfterLast('/')).let { Want(it.first, it.second) }; said = null }
        }
        return tidy(listOf(Brought(name, out)))
    }
    val rows = csv(t)
    if (rows.isEmpty()) return emptyList()
    val head = rows[0].map(::plain)
    fun at(vararg n: String) = head.indexOfFirst { it in n }
    val title = at("track name", "title", "song", "name", "track")
    val artist = at("artist name s", "artist names", "artist name", "artist", "artists", "singer")
    if (title >= 0 && rows.size > 1) return tidy(listOf(Brought(name, rows.drop(1).map { Want(it.getOrElse(title) { "" }, if (artist >= 0) it.getOrElse(artist) { "" } else "") })))
    // A song a line: "Singer - Song".
    return tidy(listOf(Brought(name, t.lines().map { l -> val p = l.trim().replace(Regex("^\\d+[.)]\\s*"), "").split(Regex("\\s+[-–]\\s+")); if (p.size > 1) Want(p.drop(1).joinToString(" - "), p[0]) else Want(p[0], "") })))
}

fun csv(t: String): List<List<String>> {
    val rows = ArrayList<ArrayList<StringBuilder>>().apply { add(arrayListOf(StringBuilder())) }
    var quoted = false
    var i = 0
    while (i < t.length) {
        val c = t[i]
        val row = rows.last()
        if (quoted) { if (c != '"') row.last().append(c) else if (t.getOrNull(i + 1) == '"') { row.last().append(c); i++ } else quoted = false }
        else when (c) { '"' -> quoted = true; ',' -> row.add(StringBuilder()); '\n' -> rows.add(arrayListOf(StringBuilder())); '\r' -> {}; else -> row.last().append(c) }
        i++
    }
    return rows.map { r -> r.map { it.toString() } }.filter { it.size > 1 || it[0].isNotEmpty() }
}

private val TAIL = Regex("[(\\[].*$", RegexOption.DOT_MATCHES_ALL)
private val DASH = Regex("\\s[-–]\\s.*$", RegexOption.DOT_MATCHES_ALL)
private fun bare(s: String) = plain(s.replace(TAIL, "").replace(DASH, "")).ifEmpty { plain(s) }
private val TWICE = Regex("([a-z])\\1+")
private val BREATH = Regex("(?<=[bcdgjklprstvz])h")
/** Without spaces and the many ways to spell the same sound: Tamil and Hindi in English letters (Vaathi, Vathi). */
fun ears(s: String) = s.replace(" ", "").replace(TWICE, "$1").replace(BREATH, "").replace("ee", "i").replace("oo", "u").replace('w', 'v').replace('z', 'l')
fun sound(s: String) = ears(bare(s))
private fun words(vararg s: String) = s.flatMapTo(HashSet()) { x -> plain(x).split(" ").filter { it.length > 2 } }

/** A function that finds a song someone wants in [songs]. */
fun finder(songs: List<Song>): (Want) -> Song? {
    class One(val song: Song, val who: Set<String>, val bare: String, val nobody: Boolean)
    val by = songs.groupBy({ it.tone }) { s -> One(s, words(s.artist, s.album, s.title.indexOfFirst { it == '(' || it == '[' }.let { if (it < 0) "" else s.title.substring(it) }), bare(s.title), plain(s.artist).isEmpty()) }
    val rest = Regex("[(\\[]|\\s[-–]\\s")
    return { t ->
        val all = by[sound(t.title)].orEmpty()
        val who = words(t.artist, rest.find(t.title)?.let { t.title.substring(it.range.first) }.orEmpty())
        val exact = bare(t.title)
        val sure = all.filter { x -> x.who.any { it in who } }
        // The same name by someone else is another song, unless nobody says who sings it.
        val maybe = all.filter { it.bare == exact && (it.nobody || plain(t.artist).isEmpty()) }
        // (Films' songs are often under the composer there, and under the singer here: then it's the length that says so.)
        fun off(x: One) = kotlin.math.abs(x.song.ms - t.ms)
        val long = if (t.ms <= 0) null else all.filter { it.song.ms > 0 && off(it) <= 4000 }.minByOrNull(::off)
        (sure.filter { it.bare == exact }.let { l -> if (t.ms > 0) l.minByOrNull(::off) else l.firstOrNull() } ?: sure.firstOrNull() ?: maybe.singleOrNull() ?: long)?.song
    }
}

private val LISTS = Regex("(Playlist\\d*|YourLibrary)\\.json|.*\\.(csv|m3u8?)", RegexOption.IGNORE_CASE)
/** The lists in a ZIP (what Spotify sends), or in one file. */
fun readFile(name: String, data: ByteArray): List<Brought> {
    if (data.size < 4 || data[0] != 0x50.toByte() || data[1] != 0x4b.toByte()) return readLists(name, data.decodeToString())
    val out = ArrayList<Brought>()
    ZipInputStream(ByteArrayInputStream(data)).use { z ->
        while (true) {
            val e = z.nextEntry ?: break
            val n = e.name.substringAfterLast('/')
            if (LISTS.matches(n)) runCatching { out += readLists(n, z.readBytes().decodeToString()) }
        }
    }
    return out
}
