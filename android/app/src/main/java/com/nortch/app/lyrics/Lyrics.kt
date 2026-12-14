package com.nortch.app.lyrics

import android.content.Context
import com.nortch.app.CrashLog
import com.nortch.app.data.Prefs
import com.nortch.app.util.enc
import com.nortch.app.util.httpGet
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import kotlin.math.abs

/** One lyric line: when it starts (ms), its words, the times of each word (enhanced LRC) and an optional second line. */
data class LLine(val t: Long, val text: String, val ws: List<Long> = emptyList(), val sub: String = "")

/** One version of a song's lyrics: "latin" (English letters) or "native" (the song's own script), synced or not. */
data class Variant(val script: String, val synced: Boolean, val lines: List<LLine>, val plain: String)

/** The lyrics for a song. [status]: "loading" | "found" | "none" | "instrumental" | "off". */
data class LyricsDoc(val key: String, val status: String, val variants: List<Variant> = emptyList())

/** What to show right now (see [Lyrics.view] and [Lyrics.at]). */
data class Shown(val script: String, val synced: Boolean, val lines: List<LLine>, val plain: String, val canSwitch: Boolean, val modes: List<String>)

data class LineState(
    val index: Int,
    val line: String,
    val sub: String,
    val next: String,
    /** 0–1, for the karaoke fill. */
    val progress: Float,
    /** How long the current line lasts (ms). */
    val span: Long,
    /** Waiting through an intro or an instrumental gap: 0–1, else null. */
    val gap: Float?,
)

/**
 * Lyrics from LRCLIB (lrclib.net, a free open lyrics library — only the song's
 * name, artist and length are sent), preferring time-synced lyrics so the island
 * and the player can show the line being sung. Kept on the phone after the first
 * look-up, so songs you've heard work offline.
 */
object Lyrics {
    private lateinit var dir: File
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val state = MutableStateFlow<LyricsDoc?>(null)
    val current: StateFlow<LyricsDoc?> = state
    private val memory = LinkedHashMap<String, LyricsDoc>(64, 0.75f, true)
    private var job: Job? = null
    @Volatile private var wanted = ""

    /** Timing adjustments per song (ms; + = earlier), live. */
    val offsets = MutableStateFlow<Map<String, Long>>(emptyMap())

    fun init(context: Context) {
        dir = File(context.filesDir, "lyrics").apply { mkdirs() }
        offsets.value = try {
            val o = JSONObject(Prefs.str("lyricsOffsets", "{}"))
            o.keys().asSequence().associateWith { o.getLong(it) }
        } catch (_: Exception) {
            emptyMap()
        }
    }

    fun offset(key: String) = offsets.value[key] ?: 0L

    /** Screenshots/tests only. */
    internal fun preview(doc: LyricsDoc?) {
        state.value = doc
    }

    fun setOffset(key: String, ms: Long) {
        val m = LinkedHashMap(offsets.value)
        if (abs(ms) < 1) m.remove(key) else m[key] = ms.coerceIn(-15000, 15000)
        while (m.size > 300) m.remove(m.keys.first())
        offsets.value = m
        Prefs.putStr("lyricsOffsets", JSONObject(m as Map<*, *>).toString())
    }

    fun nudge(key: String, d: Long) = setOffset(key, offset(key) + d)

    fun trackChanged(title: String, artist: String, album: String, durationMs: Long) {
        val key = "$title\u0001$artist"
        wanted = key
        job?.cancel()
        if (title.isBlank()) {
            state.value = null
            return
        }
        if (!Prefs.now.music.lyrics) {
            state.value = LyricsDoc(key, "off")
            return
        }
        synchronized(memory) { memory[key] }?.let {
            state.value = it
            return
        }
        state.value = LyricsDoc(key, "loading")
        job = io.launch {
            val doc = try {
                fromDisk(key) ?: find(key, title, artist, durationMs)
            } catch (e: Exception) {
                CrashLog.line("lyrics: $e")
                null
            }
            if (wanted != key) return@launch
            val shown = doc ?: LyricsDoc(key, "none")
            if (doc != null) synchronized(memory) {
                memory[key] = doc
                if (memory.size > 100) memory.remove(memory.keys.first())
            }
            state.value = shown
        }
    }

    /* ---------------- look-up ---------------- */

    private fun file(key: String): File {
        val md = MessageDigest.getInstance("MD5").digest(key.toByteArray()).joinToString("") { "%02x".format(it) }
        return File(dir, "$md.json")
    }

    private fun fromDisk(key: String): LyricsDoc? {
        if (!::dir.isInitialized) return null
        val f = file(key)
        if (!f.exists()) return null
        return try {
            val o = JSONObject(f.readText())
            best(o.getJSONArray("pool"), o.getString("clean"), o.getDouble("dur"))?.copy(key = key)
        } catch (_: Exception) {
            null
        }
    }

    /** null = couldn't reach the site (try again next time); a "none" doc = looked, nothing there. */
    private fun find(key: String, title: String, artist: String, durationMs: Long): LyricsDoc? {
        val dur = durationMs / 1000.0
        val clean = cleanTitle(title)
        val first = firstArtist(artist)
        val queries = LinkedHashSet<String>()
        if (artist.isNotEmpty()) {
            queries += "track_name=${enc(title)}&artist_name=${enc(artist)}"
            queries += "track_name=${enc(clean)}&artist_name=${enc(first)}"
        }
        queries += "q=${enc("$clean $first".trim())}"
        var answered = false
        val pool = JSONArray()
        val ids = HashSet<Long>()
        var found: LyricsDoc? = null
        for (q in queries) {
            val body = httpGet("https://lrclib.net/api/search?$q") ?: continue
            answered = true
            val arr = try {
                JSONArray(body)
            } catch (_: Exception) {
                continue
            }
            for (i in 0 until arr.length()) {
                val r = arr.optJSONObject(i) ?: continue
                if (ids.add(r.optLong("id", -1))) pool.put(r)
            }
            found = best(pool, clean, dur)
            val f = found
            fun has(s: String) = f?.variants?.any { it.synced && it.script == s } == true
            if (has("latin") && (has("native") || f?.variants?.none { it.script == "native" } == true)) break
        }
        if (!answered) return null
        if (::dir.isInitialized && pool.length() > 0) {
            try {
                file(key).writeText(JSONObject().put("pool", pool).put("clean", clean).put("dur", dur).toString())
            } catch (_: Exception) {
            }
        }
        return found?.copy(key = key) ?: LyricsDoc(key, "none")
    }

    private fun best(results: JSONArray, clean: String, dur: Double): LyricsDoc? {
        val wanted = norm(clean)
        val scored = ArrayList<Pair<Double, JSONObject>>()
        for (i in 0 until results.length()) {
            val r = results.optJSONObject(i) ?: continue
            val d = r.optDouble("duration", 0.0)
            val diff = if (dur > 1 && d > 1) abs(d - dur) else 0.0
            if (dur > 1 && d > 1 && diff > 6) continue
            val name = norm(r.optString("trackName"))
            val titleOk = name == wanted || name.contains(wanted) || wanted.contains(name)
            if (dur <= 1 && !titleOk) continue
            scored += (diff + if (titleOk) 0.0 else 3.0) to r
        }
        scored.sortBy { it.first }
        val variants = ArrayList<Variant>()
        var instrumental = false
        for ((_, r) in scored) {
            val synced = r.optString("syncedLyrics").let { if (it == "null") "" else it }.trim()
            val plain = r.optString("plainLyrics").let { if (it == "null") "" else it }.trim()
            val lines = parseLrc(synced)
            val v = if (lines.isNotEmpty()) Variant(scriptOf(lines.joinToString(" ") { it.text }), true, lines, "")
            else if (plain.isNotEmpty()) Variant(scriptOf(plain), false, emptyList(), plain)
            else {
                instrumental = instrumental || r.optBoolean("instrumental", false)
                continue
            }
            if (variants.none { it.script == v.script && it.synced == v.synced }) variants += v
        }
        return when {
            variants.isNotEmpty() -> LyricsDoc("", "found", variants)
            instrumental -> LyricsDoc("", "instrumental")
            else -> null
        }
    }

    fun scriptOf(text: String): String {
        var latin = 0
        var other = 0
        for (c in text) {
            if (!c.isLetter()) continue
            if (c in 'a'..'z' || c in 'A'..'Z' || c in 'À'..'ɏ') latin++ else other++
        }
        return if (other * 10 > (latin + other) * 3) "native" else "latin"
    }

    private val STAMP_LINE = Regex("^\\[([^\\]]*)\\]")
    private val WORD_STAMP = Regex("<(\\d+:\\d+(?:[.,]\\d+)?)>")

    private fun stamp(tag: String): Long? {
        val i = tag.indexOf(':')
        if (i < 0) return null
        val m = tag.substring(0, i).trim().toDoubleOrNull() ?: return null
        val s = tag.substring(i + 1).trim().replace(',', '.').toDoubleOrNull() ?: return null
        return ((m * 60 + s) * 1000).toLong()
    }

    /** "[01:02.34] words" (several stamps allowed; "<00:12.34>" word times kept for karaoke). */
    fun parseLrc(src: String): List<LLine> {
        val out = ArrayList<LLine>()
        for (raw in src.lines()) {
            var rest = raw.trim()
            val stamps = ArrayList<Long>()
            while (true) {
                val m = STAMP_LINE.find(rest) ?: break
                stamp(m.groupValues[1])?.let { stamps += it }
                rest = rest.substring(m.range.last + 1).trimStart()
            }
            if (stamps.isEmpty()) continue
            val ws = WORD_STAMP.findAll(rest).mapNotNull { stamp(it.groupValues[1]) }.toList()
            val text = WORD_STAMP.replace(rest, "").replace(Regex("\\s+"), " ").trim()
            val words = if (text.isEmpty()) 0 else text.split(' ').size
            val times = if (ws.size < words || words == 0) emptyList() else ws.take(words)
            stamps.forEach { out += LLine(it, text, times) }
        }
        out.sortBy { it.t }
        return out
    }

    fun cleanTitle(title: String): String {
        var t = title
        for ((open, close) in listOf('(' to ')', '[' to ']')) {
            while (true) {
                val a = t.indexOf(open)
                if (a < 0) break
                val b = t.indexOf(close, a)
                if (b < 0) break
                t = t.substring(0, a) + " " + t.substring(b + 1)
            }
        }
        t.indexOf(" - ").let { if (it >= 0) t = t.substring(0, it) }
        for (marker in listOf(" feat.", " ft.", " feat ", " featuring ")) {
            val i = t.indexOf(marker, ignoreCase = true)
            if (i >= 0) {
                t = t.substring(0, i)
                break
            }
        }
        val out = t.trim().split(Regex("\\s+")).joinToString(" ")
        return out.ifEmpty { title.trim() }
    }

    fun firstArtist(artist: String): String {
        var cut = artist.length
        for (sep in listOf(",", " & ", " x ", " feat", " ft.", ";", " and ")) {
            val i = artist.indexOf(sep, ignoreCase = true)
            if (i >= 0) cut = minOf(cut, i)
        }
        return artist.substring(0, cut).trim()
    }

    private fun norm(s: String) = s.filter { it.isLetterOrDigit() }.lowercase()

    /* ---------------- what to show ---------------- */

    private var viewCache: Triple<LyricsDoc, String, Shown?>? = null

    /** The version to show in the chosen letters ([script]: latin | mixed | native | both), converted if needed. */
    fun view(doc: LyricsDoc?, script: String): Shown? {
        if (doc == null || doc.status != "found") return null
        viewCache?.let { (d, s, v) -> if (d === doc && s == script) return v }
        val order = if (script != "latin") listOf("native" to true, "latin" to true, "native" to false, "latin" to false)
        else listOf("latin" to true, "native" to true, "latin" to false, "native" to false)
        var chosen: Variant? = null
        for ((s, synced) in order) {
            chosen = doc.variants.firstOrNull { it.script == s && it.synced == synced }
            if (chosen != null) break
        }
        val nativeText = doc.variants.filter { it.script == "native" }.joinToString(" ") { v -> if (v.synced) v.lines.joinToString(" ") { it.text } else v.plain }
        val canSwitch = Translit.hasIndic(nativeText)
        val modes = if (!canSwitch) emptyList() else if (Translit.hasTamil(nativeText)) listOf("latin", "mixed", "native", "both") else listOf("latin", "native", "both")
        val c = chosen ?: return null.also { viewCache = Triple(doc, script, null) }
        val shown = if (c.script != "native" || script == "native") Shown(c.script, c.synced, c.lines, c.plain, canSwitch, modes)
        else if (script == "both") Shown(
            "both", c.synced,
            c.lines.map { l -> l.copy(sub = if (Translit.hasIndic(l.text)) Translit.toLatin(l.text) else "") },
            c.plain.lines().joinToString("\n") { l -> if (Translit.hasIndic(l)) "$l\n${Translit.toLatin(l)}" else l },
            canSwitch, modes,
        )
        else {
            val f: (String) -> String = if (script == "mixed") Translit::toMixed else Translit::toLatin
            Shown(script, c.synced, c.lines.map { it.copy(text = f(it.text)) }, c.plain.lines().joinToString("\n") { f(it) }, canSwitch, modes)
        }
        viewCache = Triple(doc, script, shown)
        return shown
    }

    @Volatile private var paceOf: Pair<List<LLine>, Double>? = null

    /**
     * How fast this song is sung (ms per letter): from lines sung back to back (the quicker
     * ones — slower ones include a pause), so fast and slow songs each get their own speed.
     */
    fun pace(lines: List<LLine>): Double {
        paceOf?.let { (l, v) -> if (l === lines) return v }
        val rates = ArrayList<Double>()
        for (i in 0 until lines.size - 1) {
            val letters = lines[i].text.count { !it.isWhitespace() }
            val span = lines[i + 1].t - lines[i].t
            if (letters >= 6 && span in 700..8000) rates += span.toDouble() / letters
        }
        rates.sort()
        val v = if (rates.size < 3) 85.0 else rates[(rates.size * 0.3).toInt()].coerceIn(40.0, 150.0)
        paceOf = lines to v
        return v
    }

    /** The line being sung at [positionMs] (with the song's timing adjustment [offset]). */
    fun at(shown: Shown, positionMs: Long, offset: Long): LineState {
        val lines = if (shown.synced) shown.lines else emptyList()
        val pos = positionMs + 250 + offset
        var index = -1
        var lo = 0
        var hi = lines.size - 1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (lines[mid].t <= pos) {
                index = mid
                lo = mid + 1
            } else hi = mid - 1
        }
        var progress = 0f
        val cur = lines.getOrNull(index)
        val nxt = lines.getOrNull(index + 1)
        if (cur != null) {
            val span = if (nxt != null) nxt.t - cur.t else 5000L
            // How long the line takes to sing, at this song's own pace — so the fill keeps up
            // with fast songs, doesn't rush slow ones, and is full before a long pause.
            val letters = cur.text.count { !it.isWhitespace() }
            val sung = letters * pace(lines) * 1.08 + 300
            val fill = sung.coerceAtMost(span * 0.94).coerceAtLeast(minOf(600.0, span * 0.9)).coerceAtLeast(1.0)
            progress = ((pos - cur.t) / fill).toFloat().coerceIn(0f, 1f)
            val words = if (cur.ws.isNotEmpty()) cur.text.split(Regex("\\s+")).filter { it.isNotEmpty() } else null
            if (words != null && words.size == cur.ws.size) {
                val total = cur.text.length.coerceAtLeast(1)
                var acc = 0.0
                for (i in words.indices) {
                    val start = cur.ws[i]
                    val end = if (i + 1 < words.size) cur.ws[i + 1] else minOf(nxt?.t ?: (start + 1500), start + 1500)
                    val f = when {
                        pos <= start -> 0.0
                        pos >= end -> 1.0
                        else -> (pos - start).toDouble() / (end - start).coerceAtLeast(1)
                    }
                    acc += (words[i].length + if (i < words.size - 1) 1 else 0) * f
                    if (f < 1) break
                }
                progress = (acc / total).toFloat().coerceIn(0f, 1f)
            }
        }
        val intro = shown.synced && index == -1 && lines.isNotEmpty()
        val gap = when {
            intro && lines[0].t > 2500 -> (pos.toFloat() / lines[0].t).coerceIn(0f, 1f)
            cur != null && cur.text.isEmpty() && nxt != null -> ((pos - cur.t).toFloat() / (nxt.t - cur.t)).coerceIn(0f, 1f)
            else -> null
        }
        return LineState(index, cur?.text.orEmpty(), cur?.sub.orEmpty(), nxt?.text.orEmpty(), progress, if (cur != null && nxt != null) nxt.t - cur.t else 5000L, gap)
    }

    val SCRIPT_NAMES = mapOf(
        "latin" to "English letters (Tanglish)",
        "mixed" to "Tamil + English words",
        "native" to "Song's own letters",
        "both" to "Both lines",
    )
}
