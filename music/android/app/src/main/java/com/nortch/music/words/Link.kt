package com.nortch.music.words

import com.nortch.app.util.httpAsk
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

// A link to a playlist, an album or a song on Spotify or YouTube Music (that's what Echo Music and
// others like it share, too): its page says what's in it, and by whom.
// (Only names are on it. The music comes from our cloud.)

/** [kind]: playlist, album or track; yt or ytsong on YouTube. The rest of a link only says who shared it: that isn't passed on. */
data class Link(val kind: String, val id: String)

private val LINK = Regex("(?:open\\.spotify\\.com/(?:intl-[\\w-]+/)?(?:embed/)?(?:user/[^/\\s]+/)?|spotify:(?:user:[^:\\s]+:)?)(playlist|album|track)[/:]([A-Za-z0-9]{22})")
private val TUBE_LIST = Regex("youtube\\.com/playlist\\?(?:[^\\s#]*&)?list=((?:PL|OLAK5uy_|RDCLAK5uy_|VL)[\\w-]{8,80})")
private val TUBE_SONG = Regex("(?:youtube\\.com/(?:watch\\?(?:[^\\s#]*&)?v=|shorts/)|youtu\\.be/)([\\w-]{11})(?![\\w-])")
/** The short ones the app makes now and then. */
private val SHORT = Regex("https?://(?:spotify\\.link|spotify\\.app\\.link|spoti\\.fi)/[\\w\\-?=&%.$]+")
fun links(text: String): List<Link> = (LINK.findAll(text).map { Link(it.groupValues[1], it.groupValues[2]) } + TUBE_LIST.findAll(text).map { Link("yt", it.groupValues[1].removePrefix("VL")) } + TUBE_SONG.findAll(text).map { Link("ytsong", it.groupValues[1]) }).distinct().toList()
/** The link of what a playlist came from ([Brought.from]), to look at it again; null when it has none. */
fun linkOf(from: String): String? = from.substringAfter(':', "").let { id -> when (from.substringBefore(':')) { "playlist", "album" -> "https://open.spotify.com/" + from.replace(':', '/'); "yt" -> "https://music.youtube.com/playlist?list=$id"; else -> null } }
/** There's a link from Spotify or YouTube in this. */
fun isLink(text: String) = LINK.containsMatchIn(text) || SHORT.containsMatchIn(text) || TUBE_LIST.containsMatchIn(text) || TUBE_SONG.containsMatchIn(text)

/** What a link led to. [why]: "" | private | offline | changed (the page isn't as it was). */
class Got(val lists: List<Brought>, val why: String = "")

private val PAGE = Regex("<script id=\"__NEXT_DATA__\"[^>]*>(.*?)</script>", RegexOption.DOT_MATCHES_ALL)
/** What's on the page of a link; null: nothing that's known. Its tracks are empty when the page isn't there for everyone. */
internal fun readPage(l: Link, html: String): Brought? = runCatching {
    val p = JSONObject(PAGE.find(html)!!.groupValues[1]).getJSONObject("props").getJSONObject("pageProps")
    if (p.optInt("status") in listOf(401, 403, 404)) return Brought("", emptyList())
    val e = p.getJSONObject("state").getJSONObject("data").getJSONObject("entity")
    fun s(o: JSONObject, k: String) = if (o.isNull(k)) "" else o.optString(k).replace('\u00a0', ' ').trim()
    val name = s(e, "name").ifEmpty { s(e, "title") }
    val all = e.optJSONArray("trackList")
    val tracks = if (l.kind == "track") listOf(Want(name, e.optJSONArray("artists")?.let { a -> List(a.length()) { s(a.getJSONObject(it), "name") }.joinToString(", ") }.orEmpty(), e.optLong("duration")))
    else List(all?.length() ?: 0) { i -> all!!.getJSONObject(i).let { Want(s(it, "title"), s(it, "subtitle"), it.optLong("duration")) } }
    Brought(name.take(120).ifEmpty { "From Spotify" }, tracks.filter { it.title.isNotEmpty() }, "${l.kind}:${l.id}", tracks.size)
}.getOrNull()

private val LOOKS = mapOf("User-Agent" to "Mozilla/5.0", "Accept" to "text/html")
/** The page shows a hundred songs at most; how many there are is on the large one. */
private const val PART = 100
private fun count(l: Link): Int = httpAsk("https://open.spotify.com/${l.kind}/${l.id}", headers = LOOKS, timeoutMs = 15_000)?.let { Regex("music:song_count\" content=\"(\\d+)").find(it)?.groupValues?.get(1)?.toIntOrNull() } ?: 0
private fun one(l: Link): Brought? {
    if (l.kind == "yt") return tubeList(l)
    if (l.kind == "ytsong") return httpAsk("https://www.youtube.com/oembed?format=json&url=https%3A%2F%2Fwww.youtube.com%2Fwatch%3Fv%3D${l.id}", timeoutMs = 15_000)?.let { readTubeSong(l, it) }
    val page = httpAsk("https://open.spotify.com/embed/${l.kind}/${l.id}", headers = LOOKS, timeoutMs = 15_000) ?: throw java.io.IOException("no answer")
    val b = readPage(l, page) ?: return null
    return if (b.tracks.size >= PART) Brought(b.name, b.tracks, b.from, maxOf(count(l), b.tracks.size)) else b
}
/* ---------------- YouTube Music: the names in a playlist ---------------- */

private fun JSONObject.deep(key: String, out: ArrayList<JSONObject> = ArrayList()): List<JSONObject> {
    for (k in keys()) { val v = opt(k); if (k == key && v is JSONObject) out += v; if (v is JSONObject) v.deep(key, out) else if (v is JSONArray) v.deep(key, out) }
    return out
}
private fun JSONArray.deep(key: String, out: ArrayList<JSONObject>) { for (i in 0 until length()) { val v = opt(i); if (v is JSONObject) v.deep(key, out) else if (v is JSONArray) v.deep(key, out) } }
private fun JSONObject?.said(): String = this?.optJSONArray("runs")?.let { a -> List(a.length()) { a.getJSONObject(it).optString("text") }.joinToString("") }.orEmpty().replace('\u00a0', ' ').trim()
/** Its songs, and where the rest of them is. */
internal fun readTube(page: JSONObject): Pair<List<Want>, String?> {
    // (Under a playlist there are songs that would fit it: those aren't in it.)
    val in1 = page.deep("musicPlaylistShelfRenderer").firstOrNull() ?: page.deep("musicPlaylistShelfContinuation").firstOrNull() ?: page.optJSONArray("onResponseReceivedActions")?.let { JSONObject().put("a", it) } ?: page.deep("musicShelfRenderer").firstOrNull() ?: return emptyList<Want>() to null
    val songs = in1.deep("musicResponsiveListItemRenderer").mapNotNull { x ->
        fun part(list: String, kind: String, i: Int) = x.optJSONArray(list)?.optJSONObject(i)?.optJSONObject(kind)?.optJSONObject("text").said()
        val t = part("flexColumns", "musicResponsiveListItemFlexColumnRenderer", 0)
        val long = part("fixedColumns", "musicResponsiveListItemFixedColumnRenderer", 0).split(':').map { it.toLongOrNull() ?: 0 }.fold(0L) { a, b -> a * 60 + b }
        // ("Singer & Singer"; on an album without one, it's the same for all.)
        if (t.isEmpty()) null else tubeName(t, part("flexColumns", "musicResponsiveListItemFlexColumnRenderer", 1).replace(" & ", ", "), long * 1000)
    }
    return songs to in1.deep("continuationItemRenderer").firstOrNull()?.deep("continuationCommand")?.firstOrNull()?.optString("token")?.ifEmpty { null }
}
/** A video is often called more than its song is. */
private fun tubeName(title: String, by: String, ms: Long): Want { val (t, a) = properly(title, by); return Want(t.ifEmpty { title }, a, ms) }
internal fun readTubeSong(l: Link, said: String): Brought? = runCatching {
    val j = JSONObject(said)
    val w = tubeName(j.getString("title"), j.optString("author_name").let { a -> if (a.endsWith(" - Topic")) a.removeSuffix(" - Topic") else "" }, 0)
    Brought(w.title, listOf(w), "ytsong:${l.id}", 1)
}.getOrNull()
/** (To a phone it says less: not how long a song is.) */
private fun tube(what: JSONObject): JSONObject? = httpAsk("https://music.youtube.com/youtubei/v1/browse?prettyPrint=false", what.put("context", JSONObject().put("client", JSONObject().put("clientName", "WEB_REMIX").put("clientVersion", "1.20261201.01.00").put("hl", "en"))).toString(), mapOf("Origin" to "https://music.youtube.com", "User-Agent" to "Toggle"), 15_000)?.let { runCatching { JSONObject(it) }.getOrNull() }
private fun tubeList(l: Link): Brought? {
    val first = tube(JSONObject().put("browseId", "VL" + l.id)) ?: throw java.io.IOException("no answer")
    val name = (first.deep("musicResponsiveHeaderRenderer") + first.deep("musicDetailHeaderRenderer")).firstNotNullOfOrNull { it.optJSONObject("title").said().ifEmpty { null } }.orEmpty()
    val (songs, more) = readTube(first)
    val all = songs.toMutableList()
    var next = more
    var pages = 0
    while (next != null && pages++ < 20) { val (x, y) = tube(JSONObject().put("continuation", next))?.let(::readTube) ?: break; if (x.isEmpty()) break; all += x; next = y }
    return Brought(name.take(120).ifEmpty { "From YouTube" }, all.distinct(), "yt:${l.id}", all.size)
}

/** Where a short link leads to. */
private fun unfold(url: String): List<Link> {
    var at = url
    repeat(6) {
        val c = URL(at).openConnection() as HttpURLConnection
        try {
            c.instanceFollowRedirects = false
            c.connectTimeout = 10_000; c.readTimeout = 10_000
            LOOKS.forEach { (k, v) -> c.setRequestProperty(k, v) }
            val to = if (c.responseCode in 300..399) c.getHeaderField("Location") else null
            val found = links(URLDecoder.decode(to ?: c.inputStream.bufferedReader().use { it.readText() }.take(200_000).replace("%(?![0-9a-fA-F]{2})".toRegex(), "%25"), "UTF-8"))
            if (found.isNotEmpty()) return found
            at = URL(URL(at), to ?: return emptyList()).toString()
        } finally { c.disconnect() }
    }
    return emptyList()
}

/** Everything behind the links in [text]. Songs by themselves (copied from a playlist on a computer) come as one list. [part]: how far it is. */
suspend fun fetchLinks(text: String, part: (Float) -> Unit = {}): Got = withContext(Dispatchers.IO) {
    try {
        val all = links(text).ifEmpty { SHORT.find(text)?.let { unfold(it.value) }.orEmpty() }
        if (all.isEmpty()) return@withContext Got(emptyList(), "changed")
        val (songs, lists) = all.partition { it.kind == "track" || it.kind == "ytsong" }
        val got = lists.take(20).map { one(it) }
        val few = Semaphore(5)
        var done = 0
        val single = if (songs.isEmpty()) emptyList() else coroutineScope { songs.take(400).map { l -> async { few.withPermit { runCatching { one(l) }.getOrNull().also { synchronized(few) { done++ }; part(done / songs.size.toFloat()) } } } }.awaitAll() }
        if (songs.isNotEmpty() && single.all { it == null }) throw java.io.IOException("no answer")
        val out = got.filterNotNull().filter { it.tracks.isNotEmpty() } + listOfNotNull(single.filterNotNull().flatMap { it.tracks }.takeIf { it.isNotEmpty() }?.let { Brought(if (it.size == 1) it[0].title else "From Spotify", it, if (it.size == 1) "${songs[0].kind}:${songs[0].id}" else "", it.size) })
        Got(out, if (out.isNotEmpty()) "" else if (got.any { it != null }) "private" else "changed")
    } catch (e: java.io.IOException) {
        Got(emptyList(), "offline")
    }
}
