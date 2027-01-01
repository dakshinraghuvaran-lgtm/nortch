package com.nortch.app.lyrics

import com.anyascii.AnyAscii
import com.nortch.app.util.enc
import com.nortch.app.util.httpAsk
import com.nortch.app.util.httpGet
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs

/** What's playing, worked out from its (often messy) name. */
class Song(
    /** Possible names of the song, most likely first. */
    val titles: List<String>,
    /** Who sings it. Empty when only a channel or label is known. */
    val artists: List<String>,
    /** Other names in the title: the film, the composer, the actor… */
    val tags: List<String>,
    val album: String,
    /** Seconds; 0 when the player doesn't say. */
    val dur: Double,
    /** A video (YouTube…): often a bit longer than the song. */
    val video: Boolean,
    internal val raw: String,
    /** The language its name says it's in ("Hukum (Telugu)"), "" when it doesn't. */
    internal val lang: String,
)

/** Lyrics some service has for a song. [id]: where it's from and its number there ("LRCLIB:123"). */
data class Hit(
    val id: String,
    val title: String,
    val artist: String = "",
    val album: String = "",
    val dur: Double = 0.0,
    val lines: List<LLine> = emptyList(),
    val plain: String = "",
    val instrumental: Boolean = false,
    /** "ta", "te", "hi"… when the service says so (else its letters tell). */
    val lang: String = "",
    /** Which part of all the answers agree with this one, 0 to 1 ([Crowd]). */
    val sure: Double = 0.0,
) {
    val source get() = id.substringBefore(':')
    val synced get() = lines.size > 3
    internal val language: String by lazy {
        if (lang.isNotEmpty()) lang
        else Lrc.languageOf(if (lines.isEmpty()) plain else lines.joinToString(" ") { it.text }).ifEmpty { Lrc.languageOf("$title $album") }
    }
    internal val byWord get() = lines.count { it.ws.isNotEmpty() } * 2 > lines.size

    fun toJson(): JSONObject = JSONObject().put("id", id).put("title", title).put("artist", artist).put("album", album).put("dur", dur).put("plain", plain)
        .put("inst", instrumental).put("lang", lang).put("sure", sure)
        .put("lines", JSONArray().also { a -> lines.forEach { l -> a.put(JSONArray().put(l.t).put(l.text).also { if (l.ws.isNotEmpty()) it.put(JSONArray(l.ws)) }) } })

    companion object {
        fun of(o: JSONObject) = Hit(
            o.getString("id"), o.optString("title"), o.optString("artist"), o.optString("album"), o.optDouble("dur", 0.0),
            o.optJSONArray("lines")?.let { a ->
                (0 until a.length()).map { i -> a.getJSONArray(i).let { l -> LLine(l.getLong(0), l.getString(1), l.optJSONArray(2)?.let { w -> (0 until w.length()).map(w::getLong) }.orEmpty()) } }
            }.orEmpty(),
            o.optString("plain"), o.optBoolean("inst"), o.optString("lang"), o.optDouble("sure", 0.0),
        )
    }
}

/**
 * Finding a song's lyrics on the web, the same way as the Windows app (lyric_find.rs).
 * Several free lyric services are asked (no account; only the song's name, singer, album and
 * length are sent), because none of them has every song: LRCLIB first, then YouTube Music,
 * KuGou, NetEase and JioSaavn.
 *
 * What's playing often has a messy name ("Naa Ready - Lyric Video | LEO | Anirudh", from the
 * channel "Sony Music South"), so the song, singers and film are worked out first ([songOf]),
 * and every answer is checked against them and the length ([cost]): no lyrics is better than
 * another song's.
 */
object LyricFind {
    /* ---------------- what song is it? ---------------- */

    /** Words around a song's name in video titles. */
    private val NOISE = listOf(
        "official music video", "official lyric video", "official lyrical video", "official lyrics video", "official video song",
        "official full video", "official video", "official audio", "official visualizer", "official visualiser", "official song", "official mv",
        "official m/v", "full video song", "full song video", "full song", "full video", "full audio", "video song", "audio song", "lyric video",
        "lyrics video", "lyrical video", "lyrical song", "lyric song", "video lyrics", "lyrical", "with lyrics", "lyrics", "music video",
        "visualizer", "visualiser", "performance video", "dance practice", "first single", "second single", "third single", "title song",
        "1st single", "2nd single", "3rd single", "first look", "title track", "jukebox", "m/v", "4k video", "4k", "8k", "uhd", "hdr", "1080p",
        "remastered", "remaster", "radio edit",
    )

    /** Only noise when the title is clearly a video's. */
    private val WEAK = listOf(
        "video", "audio", "song", "songs", "hd", "mv", "official", "tamil", "telugu", "hindi", "malayalam", "kannada", "punjabi", "new", "latest",
        "trending", "exclusive",
    )

    /** A channel or a company, not a singer. */
    private val LABEL = listOf(
        "records", "recordz", "music", "musik", "muzik", "entertainment", "entertainments", "films", "film", "series", "tseries", "studio",
        "studios", "productions", "production", "pictures", "channel", "media", "tv", "network", "company", "sony", "saregama", "tips", "zee",
        "aditya", "lahari", "divo", "audio", "audios", "digital", "movies", "cinema", "cinemas", "lyrics", "songs", "official", "label", "labels",
        "hybe", "smtown", "1thek", "youtube",
    ).toSet()

    /** Another take of a song: its words may differ, its timing does. */
    private val TAKES = listOf(
        "remix", "live", "cover", "acoustic", "unplugged", "reprise", "lofi", "lo-fi", "slowed", "sped up", "speed up", "nightcore", "mashup", "8d",
        "reverb", "demo", "duet", "english ver", "english version", "japanese ver", "japanese version", "korean ver", "korean version",
    )
    private val NO_VOICE = listOf(
        "karaoke", "instrumental", "bgm", "theme music", "piano version", "ringtone", "teaser", "trailer",
    )

    /** Films come in several languages, with the same singers, name and length. */
    private val LANGS = listOf("tamil" to "ta", "telugu" to "te", "hindi" to "hi", "kannada" to "kn", "malayalam" to "ml", "bengali" to "bn", "punjabi" to "pa")

    private fun namedLanguage(s: String) = LANGS.firstOrNull { wordAt(s, it.first) >= 0 }?.second ?: ""

    fun songOf(title: String, artist: String, album: String, dur: Double): Song {
        val raw = buildString {
            for (c in title) append(
                when (c) {
                    '｜', '¦', '│' -> '|'
                    '–', '—', '−', '‐' -> '-'
                    '“', '”', '„', '「', '」', '『', '』' -> '"'
                    '‘', '’', '`' -> '\''
                    '【', '〔', '［', '（', '[', '{' -> '('
                    '】', '〕', '］', '）', ']', '}' -> ')'
                    else -> c
                }
            )
        }
        val titles = ArrayList<String>()
        val artists = ArrayList<String>()
        val tags = ArrayList<String>()
        fun ArrayList<String>.push(x: String) {
            if (x.isNotBlank()) add(x.trim())
        }
        var video = false
        // (Japanese, Korean… names are often half in other letters: they tell nothing.)
        val lang = namedLanguage("$title $album").ifEmpty { Lrc.languageOf("$title $album").takeIf { l -> LANGS.any { it.second == l } }.orEmpty() }

        // Who: "A. R. Rahman, Shreya Ghoshal", "Anirudh - Topic", "TaylorSwiftVEVO", "Sony Music South".
        val topic = stripEnd(artist.trim(), " - topic")
        val vevo = stripEnd(topic, "vevo")
        val who = if (vevo.length < topic.length) apart(vevo) else stripEnd(topic, " official").trim()
        if (topic.length == artist.trim().length && isLabel(who)) video = true else artists += people(who)

        // (…) parts: the film, a guest, or the name in other letters.
        val also = ArrayList<String>()
        var t = raw
        while (true) {
            val a = t.indexOf('(')
            if (a < 0) break
            val b = t.indexOf(')', a)
            if (b < 0) {
                t = t.substring(0, a)
                break
            }
            val inner = t.substring(a + 1, b).trim()
            t = t.substring(0, a) + " " + t.substring(b + 1)
            val film = after(inner, "from ")
            val guest = guests(inner)
            if (film != null) tags.push(unquote(film))
            else if (guest != null) artists += people(guest)
            else {
                val (rest, had) = stripNoise(inner, false)
                video = video || had || norm(inner) == "mv"
                val weak = words(rest).all { it in WEAK || it == "version" || it == "ver" }
                if (!weak && !had && !hasAny(rest, TAKES) && !hasAny(rest, NO_VOICE)) also += rest
            }
        }

        // "Song | Film | Actor | Composer"
        val segs = t.replace(" _ ", " - ").split('|', '•').flatMap { it.split(" // ") }.map { it.trim() }.filter { it.isNotEmpty() }
        val head = segs.firstOrNull().orEmpty()
        val rest = segs.drop(1)
        video = video || rest.isNotEmpty() || stripNoise(head, false).second || wordAt(head, "mv") >= 0

        // "Artist - Song", "Film - Song Lyric Video", "Song - Lyric Video", "Song - Remastered 2011"
        val pieces = ArrayList<String>()
        head.split(" - ").forEachIndexed { i, p0 ->
            var p = p0.trim()
            val film = if (i > 0) after(p, "from ") else null
            if (film != null) {
                tags.push(unquote(film))
                return@forEachIndexed
            }
            splitGuests(p)?.let { (a, g) ->
                artists += people(g)
                p = a
            }
            val (clean, had) = stripNoise(p, video)
            // "Remastered 2011", "2009 Mix": nothing of a name left.
            if (clean.isNotEmpty() && !(i > 0 && had && clean.none { it.isLetter() })) pieces += clean
        }
        fun known(p: String) = artists.any { samePerson(it, p) }
        if (pieces.size == 1) titles.push(pieces[0])
        else if (pieces.size > 1) {
            val (a, b) = pieces
            if (known(a) || people(a).any(::known)) {
                titles.push(b)
                artists += people(a)
            } else if (known(b) || people(b).any(::known)) {
                titles.push(a)
                artists += people(b)
            } else if (video) {
                // The channel isn't the singer: "Film - Song" or "Singer - Song" is the usual order.
                titles.push(b)
                titles.push(a)
                tags.push(a)
                tags.push(b)
            } else {
                titles.push(a)
                tags.push(b)
            }
            pieces.drop(2).forEach { tags.push(it) }
        }
        // Singer 'Song' MV: the quoted part is the song.
        if (video) quoted(head)?.let { (q, before) ->
            titles.add(0, q)
            tags += people(stripNoise(before, true).first)
        }
        rest.forEach { x -> people(stripNoise(x, true).first).forEach { tags.push(it) } }
        also.forEach { titles.push(it) }
        if (titles.isEmpty()) titles += title.trim()
        fun List<String>.once() = filter { norm(it).isNotEmpty() }.distinctBy { norm(it) }
        return Song(titles.once().ifEmpty { listOf(title.trim()) }, artists.once(), tags.filter { !isLabel(it) }.once(), album.trim(), dur, video, raw.lowercase(), lang)
    }

    /** "BillieEilish" → "Billie Eilish". */
    private fun apart(s: String) = s.replace(Regex("(?<=\\p{Ll})(?=\\p{Lu})"), " ").trim()

    private fun unquote(s: String) = s.trim().trim('"', '\'').trim()

    /** "IVE 아이브 'I AM' MV" → ("I AM", "IVE 아이브 "). */
    private fun quoted(s: String): Pair<String, String>? {
        for (q in listOf('"', '\'')) {
            val a = s.indexOf(q)
            if (a < 0) continue
            // (Not the apostrophe in "Don't".)
            if (q == '\'' && a > 0 && s[a - 1] != ' ') continue
            var b = s.indexOf(q, a + 1)
            while (b >= 0 && b + 1 < s.length && s[b + 1].isLetterOrDigit()) b = s.indexOf(q, b + 1)
            if (b > a + 1) return s.substring(a + 1, b).trim() to s.substring(0, a)
        }
        return null
    }

    private fun guests(s: String) = listOf("feat. ", "feat ", "ft. ", "ft ", "featuring ", "with ").firstNotNullOfOrNull { after(s, it) }

    /** "Song ft. Someone" → ("Song", "Someone"). */
    private fun splitGuests(s: String): Pair<String, String>? = listOf(" feat. ", " feat ", " ft. ", " ft ", " featuring ").firstNotNullOfOrNull { m ->
        s.indexOf(m, ignoreCase = true).takeIf { it >= 0 }?.let { s.substring(0, it).trim() to s.substring(it + m.length) }
    }

    private val AND = Regex(",| & | x | feat\\. | feat | ft\\. | ft |;| and |/|、| with | vs ", RegexOption.IGNORE_CASE)

    /** The people in "A, B & C feat. D". */
    internal fun people(s: String) = s.split(AND).map { it.trim().trim('"', '-', ':').trim() }.filter { it.isNotEmpty() }

    private fun isLabel(who: String) = who.isEmpty() || words(who).any { it in LABEL } || norm(who) == "tseries"

    /** Takes the video words out of a name. (what's left, was there any) */
    private fun stripNoise(s: String, video: Boolean): Pair<String, Boolean> {
        var t = " ${s.replace("\"", " \" ")} "
        var had = false
        fun cut(list: List<String>) {
            for (n in list) while (true) {
                val i = wordAt(t, n)
                if (i < 0) break
                t = t.substring(0, i) + " " + t.substring(i + n.length)
                had = true
            }
        }
        cut(NOISE)
        if (video) {
            val before = t
            cut(WEAK)
            // "Love Song", "Video": the word is the name.
            if (words(t).isEmpty() || words(before).size - words(t).size == 1 && wordAt(before, "song") >= 0 && !hasAny(s, NOISE)) t = before
        }
        t = t.trim().split(Regex("\\s+")).joinToString(" ").replace("\" ", "\"").replace(" \"", "\"")
        return t.trim { it.isWhitespace() || it in "-:|,.~\"'#*/" } to had
    }

    /** Where [needle] stands as words of its own (-1: nowhere). */
    private fun wordAt(hay: String, needle: String): Int {
        var from = 0
        while (true) {
            val i = hay.indexOf(needle, from, ignoreCase = true)
            if (i < 0) return -1
            val end = i + needle.length
            if ((i == 0 || !hay[i - 1].isLetterOrDigit()) && (end >= hay.length || !hay[end].isLetterOrDigit())) return i
            from = end
        }
    }

    private fun hasAny(s: String, list: List<String>) = list.any { wordAt(s, it) >= 0 }
    private fun after(s: String, lead: String) = if (s.startsWith(lead, ignoreCase = true)) s.substring(lead.length).trim() else null
    private fun stripEnd(s: String, end: String) = if (s.length > end.length && s.endsWith(end, ignoreCase = true)) s.dropLast(end.length) else s

    /* ---------------- is this the same song? ---------------- */

    /** Vowel signs of the Indian scripts (letters to us, "marks" to Unicode). */
    private fun isMark(c: Char) = c in '\u0900'..'\u0D7F'

    /** Letters and digits only, lower case, accents dropped ("Beyoncé" = "Beyonce"). */
    private fun norm(s: String): String = buildString {
        for (c in s) if (c.isLetterOrDigit() || isMark(c)) append(if (c in 'À'..'ɏ') (AnyAscii.transliterate(c.code) ?: "").lowercase() else c.lowercase())
    }

    internal fun letters(s: String) = norm(s)

    private fun words(s: String) = s.split(Regex("[^\\p{L}\\p{N}\\u0900-\\u0D7F']+")).map(::norm).filter { it.isNotEmpty() }

    /**
     * How a name sounds, roughly: consonants only, close ones the same. Matches spellings
     * ("Kadhal" = "Kaadhal") and scripts ("மோனிகா" = "Monica").
     */
    internal fun sound(s: String): String {
        val a = AnyAscii.transliterate(s).lowercase().filter { it in 'a'..'z' || it in '0'..'9' }
            .replace("zh", "l").replace("ck", "k").replace("ph", "p").replace("sh", "s").replace("ch", "s").replace("x", "ks")
        val out = StringBuilder()
        for (c0 in a) {
            val c = when (c0) {
                'a', 'e', 'i', 'o', 'u', 'y', 'h' -> continue
                'g', 'c', 'q' -> 'k'
                'd' -> 't'
                'b', 'f' -> 'p'
                'j', 'z' -> 's'
                'w' -> 'v'
                else -> c0
            }
            if (out.isEmpty() || out.last() != c) out.append(c)
        }
        return out.toString()
    }

    internal fun distance(a: String, b: String): Int {
        val row = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            var prev = row[0]
            row[0] = i
            for (j in 1..b.length) {
                val cur = row[j]
                row[j] = minOf(prev + if (a[i - 1] != b[j - 1]) 1 else 0, cur + 1, row[j - 1] + 1)
                prev = cur
            }
        }
        return row[b.length]
    }

    /** How alike two names are, 0 to 1. */
    private fun alike(a: String, b: String): Double {
        val na = norm(a)
        val nb = norm(b)
        if (na.isEmpty() || nb.isEmpty()) return 0.0
        if (na == nb) return 1.0
        var best = 1.0 - distance(na, nb).toDouble() / maxOf(na.length, nb.length)
        // One is the start or a whole part of the other: "Hukum" in "Hukum - Thalaivar Alappara".
        val wa = words(a)
        val wb = words(b)
        val (short, long) = if (wa.size <= wb.size) wa to wb else wb to wa
        if (short.isNotEmpty() && long.windowed(short.size).any { it == short }) best = maxOf(best, if (long.take(short.size) == short) 0.86 else 0.76)
        val sa = sound(a)
        if (sa.length >= 3 && sa == sound(b)) best = maxOf(best, 0.9)
        return best
    }

    private fun samePerson(a: String, b: String): Boolean {
        val na = norm(a)
        val nb = norm(b)
        if (na.isEmpty() || nb.isEmpty()) return false
        val (short, long) = if (na.length <= nb.length) na to nb else nb to na
        if (na == nb || short.length >= 4 && short in long || short.length >= 6 && distance(na, nb) <= 2) return true
        val sa = sound(a)
        return sa.length >= 4 && sa == sound(b)
    }

    /** How far off the lengths are, when both are known. */
    private fun off(song: Song, hit: Hit) = if (song.dur > 1 && hit.dur > 1) abs(song.dur - hit.dur) else null

    /** The timings fit this recording. (Videos often have a few seconds before or after the song.) */
    fun timingFits(song: Song, hit: Hit): Boolean {
        val d = off(song, hit)
        if (d != null && d > if (song.video) 10.0 else 6.0) return false
        // Lines after the song has ended: another recording.
        val last = hit.lines.lastOrNull() ?: return true
        return song.dur <= 1 || last.t / 1000.0 <= song.dur + 8
    }

    /** Timings of a longer or shorter version of this song: not exact, but better than none. */
    fun timingNear(song: Song, hit: Hit): Boolean {
        val raw = hit.title.lowercase()
        // (A slowed or live version is sung at another pace.)
        if (!hit.synced || TAKES.any { (wordAt(raw, it) >= 0) != (wordAt(song.raw, it) >= 0) }) return false
        if ((off(song, hit) ?: 0.0) > 60) return false
        return song.dur <= 1 || hit.lines.last().t / 1000.0 <= song.dur + 8
    }

    /** What an unasked-for other Indian language costs: it may be a dubbed version. */
    private const val DUB = 5.0

    /** How good a match [hit] is (0 is perfect), or null: probably another song. */
    fun cost(song: Song, hit: Hit): Double? {
        val theirs = songOf(hit.title, hit.artist, "", 0.0)
        // (The second name of a video is often the film or the singer: a little less sure.)
        var name = -1.0
        var which = song.titles[0]
        song.titles.forEachIndexed { i, a ->
            for (b in theirs.titles + hit.title) {
                val x = alike(a, b) - if (i > 0) 0.06 else 0.0
                if (x > name) {
                    name = x
                    which = a
                }
            }
        }
        val them = people(hit.artist) + theirs.artists
        val singer = song.artists.any { a -> them.any { samePerson(a, it) } }
        // The film, composer or singer named in the video's title.
        fun film(x: String) = samePerson(x, hit.album) || theirs.tags.any { samePerson(x, it) }
        // (In "Maari 2 - Rowdy Baby" the film is where the singer should be.)
        val hint = song.tags.any { a -> norm(a) != norm(which) && (film(a) || them.any { samePerson(a, it) }) } || !singer && song.artists.any { norm(it) != norm(which) && film(it) }
        val d = off(song, hit)

        val raw = hit.title.lowercase()
        if (hasAny(raw, NO_VOICE) && !hasAny(song.raw, NO_VOICE)) return null
        val take = TAKES.any { (wordAt(raw, it) >= 0) != (wordAt(song.raw, it) >= 0) }

        val ok = if (singer || hint) when {
            d != null && d <= 3 -> name >= 0.68
            // (Close names of one singer's songs: only with about the right length.)
            d != null && name < 0.93 -> name >= 0.75 && d <= if (song.video) 20.0 else 10.0
            // Another length: the same film, or the same main singer (a longer or shorter cut).
            d != null && d > (if (song.video) 20.0 else 6.0) -> {
                val first = song.artists.firstOrNull()?.let { a -> them.firstOrNull()?.let { samePerson(a, it) } } == true
                d <= 90 && (first || (song.tags + song.album).any { it.isNotEmpty() && film(it) })
            }
            else -> name >= 0.75
        }
        // The singer isn't known: the name and the length must agree.
        else if (song.artists.isEmpty() || hit.artist.isBlank()) name >= 0.86 && d != null && d <= if (song.video) 5.0 else 3.0
        // Another singer's name: only when all the rest is the same (names are written in many ways).
        else name >= 0.95 && d != null && d <= 2 && norm(hit.title).length >= 4
        if (!ok) return null
        // The right language: the one the song says, else Tamil before the film's other versions.
        val l = namedLanguage("${hit.title} ${hit.album}").ifEmpty { hit.language }
        val lang = when {
            l.isEmpty() -> 0.0
            song.lang.isNotEmpty() -> if (song.lang == l) 0.0 else 9.0
            l == "te" || l == "kn" || l == "ml" || l == "hi" -> DUB
            else -> 0.0
        }
        // (Lengths are rounded: a second is nothing.)
        return lang + (if (hit.byWord) -1.0 else 0.0) + (if (d == null) 4.0 else (d - 1).coerceIn(0.0, 20.0)) + (1 - name) * 10 +
            (if (singer) 0.0 else if (hint) 1.0 else 5.0) + if (take) 6.0 else 0.0
    }

    fun sorted(song: Song, hits: List<Hit>) = hits.map { it to (cost(song, it) ?: 99.0) - Crowd.WORTH * it.sure }.sortedBy { it.second }.map { it.first }

    /* ---------------- asking around ---------------- */

    /** [hits]: the ones that are this song, best first. [online]: false when finding nothing means nothing (LRCLIB wasn't reached). */
    class Answer(val hits: List<Hit>, val online: Boolean, /** Who it turned out to be, when only the name was known. */ val who: Song? = null)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Looks [song] up everywhere. [early] gets what LRCLIB has when the others still have to be asked. */
    suspend fun find(song: Song, early: (List<Hit>) -> Unit = {}): Answer {
        val got = Channel<Pair<Boolean, List<Hit>?>>(Channel.UNLIMITED)
        val all = SupervisorJob(scope.coroutineContext[Job])
        fun run(first: Boolean, jobs: List<() -> List<Hit>?>): Int {
            for (j in jobs) CoroutineScope(all + Dispatchers.IO).launch {
                val r = try {
                    j()
                } catch (e: Exception) {
                    android.util.Log.i("Nortch", "lyrics: couldn't read an answer (${e.javaClass.simpleName} at ${e.stackTrace.firstOrNull()})")
                    null
                }
                got.trySend(first to r)
            }
            return jobs.size
        }
        try {
            val start = System.nanoTime()
            fun ms() = (System.nanoTime() - start) / 1_000_000
            var waitingFirst = run(true, lrclib(song))
            var waiting = 0
            var others = false
            val hits = ArrayList<Hit>()
            var online = false
            var goodAt = -1L
            while (true) {
                // LRCLIB has it, timed and surely this song: done. Else ask the others (also when it's slow).
                val sure = goodAt >= 0 || hits.any { h -> (h.synced && timingFits(song, h) || h.instrumental) && (cost(song, h) ?: 99.0) < 6 }
                if (sure && goodAt < 0) goodAt = ms()
                if (!others && !sure && (waitingFirst == 0 || ms() > 3000)) {
                    others = true
                    if (hits.isNotEmpty()) early(sorted(song, hits))
                    waiting += run(false, listOf({ youtube(song) }, { kugou(song) }, { netease(song) }, { saavn(song) }))
                }
                // Good timed lyrics: a moment more for a better one, then show them.
                if (waitingFirst + waiting == 0 || goodAt >= 0 && ms() - goodAt > 1200 || ms() > 25_000) break
                val (first, list) = withTimeoutOrNull(200) { got.receive() } ?: continue
                if (first) waitingFirst-- else waiting--
                if (list != null) {
                    // (A "no" only counts when LRCLIB, which has the most, was reached.)
                    if (first || list.isNotEmpty()) online = true
                    for (h in list) if (hits.none { it.id == h.id } && cost(song, h) != null) hits += h
                }
            }
            // The best few of each kind (language, timed or not): popular songs have dozens of the same.
            val n = HashMap<String, Int>()
            val few = sorted(song, hits).filter { h ->
                val k = "${h.language}|${h.synced && timingFits(song, h)}"
                n[k] = (n[k] ?: 0) + 1
                n[k]!! <= 3
            }
            return Answer(few, online)
        } finally {
            all.cancel()
        }
    }

    /**
     * Everyone is asked at the same time, and what they say is compared ([Crowd]). [early] gets the first good one
     * as soon as it's there.
     */
    suspend fun compare(song: Song, early: (List<Hit>) -> Unit = {}): Answer {
        fun good(a: Answer, s: Song) = a.hits.any { it.synced && timingFits(s, it) }
        suspend fun who() = withContext(Dispatchers.IO) { try { whose(song) } catch (_: Exception) { null } }
        // Only the name is known: many songs are called "Closer", so first whose it is.
        val named = if (song.artists.isEmpty()) who() else null
        if (named != null) ask(named, true, early).let { if (good(it, named)) return Answer(it.hits, it.online, named) }
        val first = ask(song, true, early)
        if (good(first, song) || named != null) return first
        // (Or what's said to be the singer is somebody else.)
        val other = who() ?: return first
        val second = ask(other, false, early)
        return if (good(second, other)) Answer(second.hits, true, other) else Answer((first.hits + second.hits).distinctBy { it.id }, first.online || second.online)
    }

    private suspend fun ask(song: Song, all: Boolean, early: (List<Hit>) -> Unit): Answer {
        val got = Channel<Pair<Boolean, List<Hit>?>>(Channel.UNLIMITED)
        val jobs = SupervisorJob(scope.coroutineContext[Job])
        val own = lrclib(song)
        val others = if (all) listOf({ youtube(song) }, { kugou(song) }, { netease(song) }, { saavn(song) }) else emptyList()
        try {
            (own.map { true to it } + others.map { false to it }).forEach { (first, j) -> CoroutineScope(jobs + Dispatchers.IO).launch { got.trySend(first to try { j() } catch (_: Exception) { null }) } }
            val start = System.nanoTime()
            val hits = ArrayList<Hit>()
            var online = false
            var told = false
            var left = own.size + others.size
            while (left > 0 && (System.nanoTime() - start) / 1_000_000 < if (told) 9000 else 20_000) {
                val (first, list) = withTimeoutOrNull(250) { got.receive() } ?: continue
                left--
                if (list == null) continue
                if (first || list.isNotEmpty()) online = true
                for (h in list) if (hits.none { it.id == h.id } && cost(song, h) != null) hits += h
                if (!told && hits.any { h -> h.synced && timingFits(song, h) && cost(song, h)!! < 4 }) { told = true; early(sorted(song, hits)) }
            }
            return Answer(Crowd.weigh(song, hits), online)
        } finally {
            jobs.cancel()
        }
    }

    /** The song with this name that's as long, in YouTube Music's list: the best known one. */
    private fun whose(song: Song): Song? {
        val q = searches(song, 1).firstOrNull() ?: return null
        val hit = ytSearch(q)?.firstOrNull { h -> (off(song, h) ?: 99.0) <= 2.5 && song.titles.any { a -> alike(a, h.title) >= 0.8 || songOf(h.title, h.artist, "", 0.0).titles.any { alike(a, it) >= 0.85 } } } ?: return null
        return songOf(hit.title, hit.artist, hit.album, song.dur)
    }

    /** "song singer" searches, best first. */
    internal fun searches(song: Song, max: Int): List<String> {
        val out = ArrayList<String>()
        fun add(q: String) {
            if (q.isNotBlank() && out.none { norm(it) == norm(q) }) out += q.trim()
        }
        val title = song.titles[0]
        val second = song.titles.getOrNull(1)
        val tags = song.tags.filter { norm(it) != norm(title) }
        val a = song.artists.firstOrNull()
        if (a != null) {
            add("$title $a")
            second?.let { add("$it $a") }
            tags.firstOrNull()?.let { add("$title $it") }
        } else {
            // "Song | Film | Actor | … | Composer": the film and the composer help, the actors don't.
            tags.firstOrNull()?.let { add("$title $it") }
            tags.lastOrNull()?.let { add("$title $it") }
            add(title)
            second?.let { t -> add("$t ${tags.firstOrNull { norm(it) != norm(t) }.orEmpty()}") }
        }
        return out.take(max)
    }

    private fun get(url: String): JSONObject? = httpGet(url)?.let(::obj)
    private fun obj(s: String): JSONObject? = try {
        JSONObject(s)
    } catch (_: Exception) {
        null
    }

    private fun JSONObject.text(k: String): String {
        val v = opt(k)
        if (v == null || v == JSONObject.NULL || v is JSONObject || v is JSONArray) return ""
        return v.toString().trim().replace("&quot;", "\"").replace("&#039;", "'").replace("&#39;", "'").replace("&apos;", "'").replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&")
    }

    private fun JSONArray?.objects(): List<JSONObject> = if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }

    /** Only hits that have words (or say there are none). */
    private fun done(h: Hit) = h.takeIf { it.synced || it.plain.isNotBlank() || it.instrumental }

    /* LRCLIB */

    private fun lrclib(song: Song): List<() -> List<Hit>?> {
        val api = "https://lrclib.net/api"
        val urls = LinkedHashSet<String>()
        song.artists.firstOrNull()?.let { a ->
            // The exact one (this also makes LRCLIB look further for a song it doesn't have yet).
            urls += "$api/get?track_name=${enc(song.titles[0])}&artist_name=${enc(a)}" +
                (if (song.album.isNotEmpty()) "&album_name=${enc(song.album)}" else "") + if (song.dur > 1) "&duration=${Math.round(song.dur)}" else ""
            song.titles.take(2).forEach { urls += "$api/search?track_name=${enc(it)}&artist_name=${enc(a)}" }
        }
        searches(song, 4).forEach { urls += "$api/search?q=${enc(it)}" }
        return urls.map { u ->
            {
                httpGet(u)?.let { s -> (if (s.trimStart().startsWith("[")) JSONArray(s).objects() else listOfNotNull(obj(s))).mapNotNull(::lrclibHit) }
            }
        }
    }

    internal fun lrclibHit(r: JSONObject): Hit? {
        val id = r.optLong("id", -1)
        if (id < 0) return null
        // Word by word when it has that ("lyricsfile"), else line by line.
        var lines = if (r.optBoolean("hasWordSync")) Lrc.parseWords(r.opt("lyricsfile") as? String ?: "") else emptyList()
        if (lines.size <= 3) lines = Lrc.parse(r.text("syncedLyrics"))
        return done(Hit("LRCLIB:$id", r.text("trackName"), r.text("artistName"), r.text("albumName"), r.optDouble("duration", 0.0).let { if (it.isNaN()) 0.0 else it }, lines, r.text("plainLyrics"), r.optBoolean("instrumental")))
    }

    /* YouTube Music */

    private const val YT_WEB = "1.20261201.01.00"

    private fun ytAsk(path: String, client: String, version: String, body: JSONObject): JSONObject? {
        body.put("context", JSONObject().put("client", JSONObject().put("clientName", client).put("clientVersion", version).put("hl", "en")))
        return httpAsk("https://music.youtube.com/youtubei/v1/$path?prettyPrint=false", body.toString(), mapOf("Origin" to "https://music.youtube.com"))?.let(::obj)
    }

    /** Songs called [q]. (It often answers with an empty page: ask again, a little later, up to 6 times. When it refuses, that's a no.) */
    private fun ytSearch(q: String): List<Hit>? {
        var answered = false
        for (i in 0 until 6) {
            Thread.sleep(150L * i)
            // (The params: songs only, no videos or albums.)
            val v = ytAsk("search", "WEB_REMIX", YT_WEB, JSONObject().put("query", q).put("params", "EgWKAQIIAWoKEAkQBRAKEAMQBA==")) ?: break
            answered = true
            ytSongs(v).let { if (it.isNotEmpty()) return it }
        }
        return if (answered) emptyList() else null
    }

    private fun youtube(song: Song): List<Hit>? {
        var answered = false
        val out = ArrayList<Hit>()
        for (q in searches(song, 2)) {
            val songs = ytSearch(q) ?: break
            answered = true
            for (h in sorted(song, songs.filter { h -> cost(song, h) != null && out.none { it.id == h.id } }).take(3)) {
                out += ytLyrics(h) ?: continue
                if (out.last().synced) return out
            }
            if (out.isNotEmpty()) break
        }
        return if (answered) out else null
    }

    /** The songs in a search answer. */
    internal fun ytSongs(v: JSONObject): List<Hit> = collect(v, "musicResponsiveListItemRenderer").filterIsInstance<JSONObject>().mapNotNull { r ->
        val id = r.optJSONObject("playlistItemData")?.optString("videoId").orEmpty()
        if (id.isEmpty()) return@mapNotNull null
        fun runs(i: Int) = r.optJSONArray("flexColumns")?.optJSONObject(i)?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")?.optJSONObject("text")?.optJSONArray("runs").objects().map { it.optString("text") }
        // "Singer & Singer • Album • 3:45"
        val parts = runs(1).joinToString("").split('•').map { it.trim() }.filter { it.isNotEmpty() }
        val named = parts.filter { clock(it) == null && it != "Song" }
        Hit("YouTube Music:$id", runs(0).joinToString("").trim(), named.getOrElse(0) { "" }, named.getOrElse(1) { "" }, parts.reversed().firstNotNullOfOrNull(::clock) ?: 0.0)
    }

    private fun clock(s: String): Double? {
        val p = s.trim().split(':')
        if (p.size !in 2..3) return null
        return p.fold(0.0) { t, x -> t * 60 + (x.toIntOrNull() ?: return null) }
    }

    /** A song with its words: timed when there are timings. */
    private fun ytLyrics(h: Hit): Hit? {
        val next = ytAsk("next", "WEB_REMIX", YT_WEB, JSONObject().put("videoId", h.id.substringAfter(':')).put("isAudioOnly", true)) ?: return null
        val page = collect(next, "browseId").filterIsInstance<String>().firstOrNull { it.startsWith("MPLYt") } ?: return null
        ytAsk("browse", "ANDROID_MUSIC", "7.21.50", JSONObject().put("browseId", page))?.let { v ->
            val lines = ytTimed(v)
            if (lines.size > 3) return h.copy(lines = lines)
            // Words without timings.
            val plain = collect(v, "lyricLine").filterIsInstance<String>().joinToString("\n").trim()
            if (plain.isNotEmpty()) return h.copy(plain = plain)
        }
        val v = ytAsk("browse", "WEB_REMIX", YT_WEB, JSONObject().put("browseId", page)) ?: return null
        val shelf = collect(v, "musicDescriptionShelfRenderer").firstOrNull() as? JSONObject ?: return null
        val plain = shelf.optJSONObject("description")?.optJSONArray("runs").objects().joinToString("") { it.optString("text") }.trim()
        return if (plain.isEmpty()) null else h.copy(plain = plain)
    }

    internal fun ytTimed(v: JSONObject): List<LLine> {
        val rows = (collect(v, "timedLyricsData").firstOrNull() as? JSONArray).objects()
        val out = ArrayList<LLine>()
        var lastEnd: Long? = null
        for (r in rows) {
            val cue = r.optJSONObject("cueRange")
            val t = cue?.optString("startTimeMilliseconds")?.toLongOrNull() ?: return emptyList()
            lastEnd?.let { if (t - it > 5000) out += LLine(it, "") }
            val w = r.optString("lyricLine").trim()
            out += LLine(t, if (w == "♪") "" else w)
            lastEnd = cue.optString("endTimeMilliseconds").toLongOrNull()
        }
        return out
    }

    /** Every value stored under [key], anywhere in [v]. */
    private fun collect(v: Any?, key: String, out: ArrayList<Any> = ArrayList()): List<Any> {
        when (v) {
            is JSONObject -> v.keys().forEach { k -> if (k == key) out += v.get(k) else collect(v.opt(k), key, out) }
            is JSONArray -> for (i in 0 until v.length()) collect(v.opt(i), key, out)
        }
        return out
    }

    /* KuGou */

    private fun kugou(song: Song): List<Hit>? {
        var answered = false
        // (It wants "Singer - Song".)
        val who = song.artists.firstOrNull() ?: song.tags.lastOrNull().orEmpty()
        for (t in song.titles.take(2)) {
            val q = if (who.isEmpty()) t else "$who - $t"
            val ms = if (song.dur > 1) "${Math.round(song.dur * 1000)}" else ""
            val v = get("https://lyrics.kugou.com/search?ver=1&man=yes&client=mobi&hash=&keyword=${enc(q)}&duration=$ms") ?: continue
            answered = true
            val found = v.optJSONArray("candidates").objects().map { c ->
                Hit("KuGou:${c.text("id")}", c.text("song"), c.text("singer"), dur = c.optDouble("duration", 0.0) / 1000) to c.text("accesskey")
            }.filter { cost(song, it.first) != null }.sortedBy { cost(song, it.first) }
            val out = found.take(2).mapNotNull { (h, key) ->
                val d = get("https://lyrics.kugou.com/download?ver=1&client=pc&id=${enc(h.id.substringAfter(':'))}&accesskey=${enc(key)}&fmt=lrc&charset=utf8") ?: return@mapNotNull null
                val lrc = try {
                    String(android.util.Base64.decode(d.text("content"), android.util.Base64.DEFAULT))
                } catch (_: Exception) {
                    return@mapNotNull null
                }
                done(h.copy(lines = tidyLrc(lrc, h.title)))
            }
            if (out.isNotEmpty()) return out
        }
        return if (answered) emptyList() else null
    }

    /* NetEase */

    private fun netease(song: Song): List<Hit>? {
        var answered = false
        for (q in searches(song, 2)) {
            val v = get("https://music.163.com/api/search/get?type=1&limit=10&offset=0&s=${enc(q)}") ?: continue
            answered = true
            val found = v.optJSONObject("result")?.optJSONArray("songs").objects().map { r ->
                Hit(
                    "NetEase:${r.text("id")}", r.text("name"), r.optJSONArray("artists").objects().joinToString(", ") { it.text("name") },
                    r.optJSONObject("album")?.text("name").orEmpty(), r.optDouble("duration", 0.0) / 1000,
                )
            }.filter { cost(song, it) != null }
            val out = sorted(song, found).take(3).mapNotNull { h ->
                val lrc = get("https://music.163.com/api/song/lyric?id=${h.id.substringAfter(':')}&lv=1")?.optJSONObject("lrc")?.optString("lyric") ?: return@mapNotNull null
                val lines = tidyLrc(lrc, h.title)
                val plain = if (lines.size > 3 || "纯音乐" in lrc) "" else lrc.lines().filter { !it.trimStart().startsWith("[") && !credit(it) }.joinToString("\n").trim()
                done(h.copy(lines = lines, plain = plain))
            }
            if (out.isNotEmpty()) return out
        }
        return if (answered) emptyList() else null
    }

    /** Timed lyrics without the credits these two put at the start ("作词 : …", "Song - Singer"). */
    internal fun tidyLrc(lrc: String, title: String): List<LLine> {
        if ("纯音乐" in lrc) return emptyList() // "just music, enjoy"
        val lines = Lrc.parse(lrc)
        val name = norm(songOf(title, "", "", 0.0).titles[0])
        return lines.filterIndexed { i, l ->
            val head = i < 30 && l.t < 60_000
            !(i < 4 && " - " in l.text && name in norm(l.text) || (head || i + 6 > lines.size) && credit(l.text))
        }
    }

    private val HAN = listOf("词", "曲", "詞", "编", "編", "制作", "製作", "混音", "母带", "母帶", "录音", "錄音", "监制", "監製", "和声", "和聲", "吉他", "贝斯", "鼓", "键盘", "弦乐", "出品", "发行", "企划", "统筹", "原唱", "演唱", "歌手", "专辑", "配唱", "钢琴", "人声")
    private val EN = setOf(
        "lyrics by", "lyrics", "lyricist", "written by", "composed by", "composer", "composers", "music by", "produced by", "producer", "producers", "arranged by", "mixed by", "mastered by", "mixing engineer", "mastering engineer", "recorded by", "singer", "singers", "vocals", "vocals by", "guitar",
        "guitars", "bass", "drums", "keyboards", "piano", "strings", "programming", "executive producer", "co-producer", "publisher", "label", "ofc", "op", "sp", "artist", "album", "title",
    )

    /** "作词 : Someone", "Produced by：Someone", rights notes. */
    private fun credit(s: String): Boolean {
        if (listOf("著作权", "未经许可", "未经授权", "翻唱", "享有").any { it in s }) return true
        val i = s.indexOfFirst { it == ':' || it == '：' }
        if (i < 0) return false
        val who = s.substring(0, i).trim().lowercase()
        return who.length <= 24 && (who in EN || HAN.any { it in who })
    }

    /* JioSaavn */

    private fun saavn(song: Song): List<Hit>? {
        val api = "https://www.jiosaavn.com/api.php?_format=json&_marker=0&api_version=4&ctx=web6dot0"
        var answered = false
        for (q in searches(song, 2)) {
            val v = get("$api&__call=search.getResults&p=1&n=10&q=${enc(q)}") ?: continue
            answered = true
            val found = v.optJSONArray("results").objects().mapNotNull { r ->
                val info = r.optJSONObject("more_info") ?: return@mapNotNull null
                if (info.text("has_lyrics") != "true") return@mapNotNull null
                val who = info.optJSONObject("artistMap")
                val names = listOf("primary_artists", "featured_artists", "artists").flatMap { k -> who?.optJSONArray(k).objects().map { it.text("name") } }
                Hit("JioSaavn:${r.text("id")}", r.text("title"), names.joinToString(", "), info.text("album"), info.text("duration").toDoubleOrNull() ?: 0.0, lang = namedLanguage(r.text("language")))
            }.filter { cost(song, it) != null }
            for (h in sorted(song, found).take(2)) {
                val d = get("$api&__call=lyrics.getLyrics&lyrics_id=${enc(h.id.substringAfter(':'))}") ?: continue
                done(h.copy(plain = d.text("lyrics").replace(Regex("<br\\s*/?>"), "\n").trim()))?.let { return listOf(it) }
            }
        }
        return if (answered) emptyList() else null
    }
}
