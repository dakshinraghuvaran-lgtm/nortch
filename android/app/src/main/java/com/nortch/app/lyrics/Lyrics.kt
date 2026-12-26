package com.nortch.app.lyrics

import android.content.Context
import com.nortch.app.CrashLog
import com.nortch.app.data.Prefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import kotlin.math.abs

/** One lyric line: when it starts (ms), its words, the times of each word (karaoke), an optional second line, and the words in English letters when [Romanize] did them. */
data class LLine(val t: Long, val text: String, val ws: List<Long> = emptyList(), val sub: String = "", val en: String = "")

/** One version of a song's lyrics: "latin" (English letters) or "native" (the song's own script), synced or not. [source]: where it's from. [rough]: timings of another version of the song, they can be a bit off. */
data class Variant(val script: String, val synced: Boolean, val lines: List<LLine>, val plain: String, val plainEn: String = "", val source: String = "", val rough: Boolean = false)

/** The lyrics for a song. [status]: "loading" | "found" | "none" | "instrumental" | "off". [others]: how many more there are to try. */
data class LyricsDoc(val key: String, val status: String, val variants: List<Variant> = emptyList(), val others: Int = 0)

/** What to show right now (see [Lyrics.view] and [Lyrics.at]). [rows]: words without timings, each line as it's saved and as it's shown, to time by tapping along. */
data class Shown(
    val script: String, val synced: Boolean, val lines: List<LLine>, val plain: String, val canSwitch: Boolean, val modes: List<String>,
    val rough: Boolean = false, val rows: List<Pair<String, String>> = emptyList(),
)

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
 * The lyrics of the song that's playing, from several free services ([LyricFind]),
 * preferring time-synced ones so the island and the player can show the line being sung.
 * They're kept on the phone, so songs you've heard work offline. A song without lyrics is
 * looked up again when it plays later (new songs get theirs after some days), and you can
 * use your own.
 */
object Lyrics {
    /** What's kept for a song. [skip]: "not the right lyrics"; [mine]: pasted by you; [at]: when they were looked up (ms, 0: by an older Nortch); [ms]: how long the player said the song was, then. */
    private data class Saved(val key: String, val hits: List<Hit> = emptyList(), val skip: Set<String> = emptySet(), val mine: String = "", val at: Long = 0, val ms: Long = 0) {
        /**
         * Looked up with about this length. Lyrics are picked by it, and players often give the
         * last song's (or an ad's) length first: what was found with that one doesn't count.
         */
        fun sameLength(now: Long) = abs(ms - now) < 1500
    }

    private data class Playing(val key: String, val title: String, val artist: String, val album: String, val ms: Long)

    private lateinit var dir: File
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val state = MutableStateFlow<LyricsDoc?>(null)
    val current: StateFlow<LyricsDoc?> = state
    private val memory = LinkedHashMap<String, Saved>(64, 0.75f, true)

    /** Songs nobody had lyrics for: when that was, and the length they were looked up with. */
    private val missing = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, Long>>()

    /** Web searches for the song playing: not endless when its length keeps changing (ads before it, a live stream). */
    private val lookups = java.util.concurrent.atomic.AtomicInteger()
    private const val MOST_LOOKUPS = 6

    /** Asks the lyric services (tests put their own here). */
    internal var finder: suspend (Song, (List<Hit>) -> Unit) -> LyricFind.Answer = { song, early -> LyricFind.find(song, early) }
    private var job: Job? = null
    @Volatile private var playing = Playing("", "", "", "", 0)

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
        if (abs(ms) < 1) m.remove(key) else m[key] = ms.coerceIn(-120_000, 120_000)
        while (m.size > 300) m.remove(m.keys.first())
        offsets.value = m
        Prefs.putStr("lyricsOffsets", JSONObject(m as Map<*, *>).toString())
    }

    fun nudge(key: String, d: Long) = setOffset(key, offset(key) + d)

    /** "The line that starts at [t] is being sung now": lines the words up with the song. */
    fun match(key: String, t: Long, positionMs: Long) = setOffset(key, t - positionMs)

    /** Your own timings for the words ([rows], see [Shown]): when each line starts, tapped along with the song. */
    fun useTimings(key: String, rows: List<Pair<String, String>>, times: List<Long>) {
        if (playing.key != key || rows.size != times.size) return
        setOffset(key, 0)
        fix("paste", rows.indices.joinToString("\n") { "[${stamp(times[it])}]${rows[it].first}" })
    }

    /** ms → "01:02.34", as in timed lyrics files. */
    internal fun stamp(ms: Long): String {
        val c = (ms.coerceAtLeast(0) + 5) / 10
        return "%02d:%02d.%02d".format(java.util.Locale.ROOT, c / 6000, c / 100 % 60, c % 100)
    }

    /** The song changed (or stopped: empty title). */
    fun trackChanged(title: String, artist: String, album: String, durationMs: Long) {
        val key = "$title\u0001$artist"
        playing = Playing(key, title, artist, album, durationMs)
        lookups.set(0)
        job?.cancel()
        if (title.isBlank()) {
            state.value = null
            return
        }
        if (!Prefs.now.music.lyrics) {
            state.value = LyricsDoc(key, "off")
            return
        }
        state.value = LyricsDoc(key, "loading")
        job = io.launch { lookUp(key, false) }
    }

    /**
     * Players often say how long a song is only a moment after it starts (browsers send the
     * last song's length first). The length decides which lyrics fit, so look again.
     */
    fun lengthChanged(key: String, durationMs: Long) {
        val p = playing
        if (p.key != key || abs(p.ms - durationMs) < 1500) return
        playing = p.copy(ms = durationMs)
        if (!Prefs.now.music.lyrics) return
        job?.cancel() // (what it finds is picked for the wrong length)
        job = io.launch { lookUp(key, false) }
    }

    private fun publish(doc: LyricsDoc) {
        if (playing.key == doc.key) state.value = doc // else the song changed while we were looking
    }

    private fun songNow(key: String): Pair<Song, Long>? = playing.takeIf { it.key == key }?.let { LyricFind.songOf(it.title, it.artist, it.album, it.ms / 1000.0) to it.ms }

    /** Finds and shows the lyrics of the song [key]: the saved ones, or from the web. */
    private suspend fun lookUp(key: String, again: Boolean) {
        val saved = load(key)
        val (song, length) = songNow(key) ?: return
        fun known() = saved?.let { docOf(it, song) }?.takeIf { it.status != "none" } ?: LyricsDoc(key, "none")
        if (saved != null && !again) {
            val doc = docOf(saved, song)
            // Words without timings are looked up again after some days: timed ones may be out by
            // then. So are the ones an older Nortch saved, or looked up with another length: there
            // may be better ones.
            val timed = doc.variants.any { it.synced && !it.rough } || doc.status == "instrumental"
            val fresh = System.currentTimeMillis() - saved.at < 3 * 86_400_000L && saved.sameLength(length)
            if (doc.status != "none") publish(doc)
            if (doc.status != "none" && (saved.mine.isNotEmpty() || saved.at > 0 && (timed || fresh))) return
        }
        if (!again && missing[key]?.let { (at, ms) -> System.currentTimeMillis() - at < 600_000 && abs(ms - length) < 1500 } == true) {
            publish(known())
            return
        }
        val old = saved ?: Saved(key)
        // Offline (or every service down): try again a little later while the song plays.
        for (wait in longArrayOf(700, 12_000, 40_000)) {
            // (First a moment, for the player to say how long the song is.)
            delay(wait)
            val (now, ms) = songNow(key) ?: return
            if (lookups.incrementAndGet() > MOST_LOOKUPS && !again) {
                publish(known())
                return
            }
            val got = try {
                finder(now) { hits -> if (old.hits.isEmpty()) docOf(old.copy(hits = hits), now).let { if (it.status == "found") publish(it) } }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                CrashLog.line("lyrics: $e")
                continue
            }
            if (!got.online) continue
            // The song's real length came in while looking: that search is starting now.
            if (songNow(key)?.let { abs(it.second - ms) >= 1500 } != false) return
            val s = old.copy(hits = got.hits, at = System.currentTimeMillis(), ms = ms)
            val doc = docOf(s, now)
            CrashLog.line("lyrics: ${doc.status} (${got.hits.size} found, from ${doc.variants.firstOrNull()?.source ?: "-"}${if (doc.variants.any { it.synced }) ", timed" else ""})")
            if (doc.status == "none" && old.hits.isNotEmpty()) {
                // Nothing new: what was saved stays.
                publish(docOf(old, now))
                return
            }
            if (got.hits.isNotEmpty()) save(s)
            else if (old.mine.isEmpty()) {
                if (missing.size > 500) missing.clear()
                missing[key] = System.currentTimeMillis() to ms
            }
            publish(doc)
            return
        }
        publish(known())
    }

    /** The best version of each kind: English letters or the song's own script, synced or not. */
    private fun docOf(s: Saved, song: Song): LyricsDoc {
        if (s.mine.isNotBlank()) {
            val lines = Lrc.parse(s.mine)
            val v = if (lines.count { it.text.isNotEmpty() } > 1) variant(lines, "", "You") else variant(emptyList(), s.mine.trim(), "You")
            return LyricsDoc(s.key, "found", listOf(v))
        }
        val hits = right(s, song)
        val variants = ArrayList<Variant>()
        for (h in hits) {
            val v = when {
                h.synced && LyricFind.timingFits(song, h) -> variant(h.lines, "", h.source)
                // Another recording: the words are right, the timings aren't.
                h.synced -> variant(emptyList(), h.lines.joinToString("\n") { it.text }, h.source)
                h.plain.isNotEmpty() -> variant(emptyList(), h.plain, h.source)
                else -> continue
            }
            if (variants.none { it.script == v.script && it.synced == v.synced }) variants += v
        }
        // Nobody has timings for this exact recording: those of a longer or shorter one still
        // follow the song ("Match" in the player lines them up).
        if (variants.none { it.synced }) hits.firstOrNull { LyricFind.timingNear(song, it) }?.let { variants += variant(it.lines, "", it.source).copy(rough = true) }
        val status = if (variants.isNotEmpty()) "found" else if (hits.any { it.instrumental }) "instrumental" else "none"
        return LyricsDoc(s.key, status, variants, (hits.size - 1).coerceAtLeast(0))
    }

    /** The saved lyrics that are this song's, best first. */
    private fun right(s: Saved, song: Song) = LyricFind.sorted(song, s.hits.filter { it.id !in s.skip && LyricFind.cost(song, it) != null })

    private fun variant(lines: List<LLine>, plain: String, source: String): Variant {
        val all = if (lines.isNotEmpty()) lines.joinToString(" ") { it.text } else plain
        val script = Lrc.scriptOf(all)
        if (!Romanize.can(all)) return Variant(script, lines.isNotEmpty(), lines, plain, "", source)
        val ja = Romanize.isJapanese(all)
        return Variant(
            script, lines.isNotEmpty(), lines.map { it.copy(en = Romanize.line(it.text, ja).orEmpty()) }, plain,
            plain.lines().joinToString("\n") { Romanize.line(it, ja) ?: it }, source,
        )
    }

    /** For the song that's playing: "next" (not the right lyrics, try others), "reset" (look again from scratch), "paste" (use [text]: plain words or LRC). */
    fun fix(action: String, text: String = "") {
        val key = playing.key.takeIf { playing.title.isNotBlank() } ?: return
        job?.cancel()
        job = io.launch {
            val song = (songNow(key) ?: return@launch).first
            val s = load(key) ?: Saved(key)
            when (action) {
                "next" -> {
                    // What's showing is left out from now on.
                    val left = right(s, song)
                    val showing = left.firstOrNull { it.synced && LyricFind.timingFits(song, it) } ?: left.firstOrNull { LyricFind.timingNear(song, it) } ?: left.firstOrNull()
                    val new = s.copy(mine = "", skip = if (showing != null && s.mine.isEmpty()) s.skip + showing.id else s.skip)
                    save(new)
                    publish(docOf(new, song))
                }
                "paste" -> {
                    val new = s.copy(mine = text.take(40_000), at = maxOf(s.at, 1))
                    save(new)
                    publish(docOf(new, song))
                }
                else -> {
                    synchronized(memory) { memory.remove(key) }
                    file(key).delete()
                    missing.remove(key)
                    publish(LyricsDoc(key, "loading"))
                    lookUp(key, true)
                }
            }
        }
    }

    /* ---------------- kept on this phone ---------------- */

    private fun file(key: String): File {
        val md = MessageDigest.getInstance("MD5").digest(key.toByteArray()).joinToString("") { "%02x".format(it) }
        return File(dir, "$md.json")
    }

    private fun load(key: String): Saved? {
        synchronized(memory) { memory[key] }?.let { return it }
        if (!::dir.isInitialized) return null
        return try {
            val o = JSONObject(file(key).readText())
            fun <T> list(k: String, f: (JSONArray, Int) -> T?) = o.optJSONArray(k)?.let { a -> (0 until a.length()).mapNotNull { f(a, it) } }.orEmpty()
            // ("pool": saved by Nortch 3.0 and older, straight from LRCLIB.)
            val s = if (o.has("pool")) Saved(key, list("pool") { a, i -> a.optJSONObject(i)?.let(LyricFind::lrclibHit) })
            else Saved(key, list("hits") { a, i -> Hit.of(a.getJSONObject(i)) }, list("skip") { a, i -> a.optString(i) }.toSet(), o.optString("mine"), o.optLong("at"), o.optLong("ms"))
            s.also(::remember)
        } catch (_: Exception) {
            null
        }
    }

    private fun remember(s: Saved) = synchronized(memory) {
        memory[s.key] = s
        if (memory.size > 60) memory.remove(memory.keys.first())
    }

    private fun save(s: Saved) {
        remember(s)
        if (!::dir.isInitialized) return
        try {
            val f = file(s.key)
            val tmp = File(dir, f.name + ".tmp")
            tmp.writeText(
                JSONObject().put("key", s.key).put("hits", JSONArray(s.hits.map { it.toJson() })).put("skip", JSONArray(s.skip.toList()))
                    .put("mine", s.mine).put("at", s.at).put("ms", s.ms).toString()
            )
            tmp.renameTo(f)
            // Keep the 2,000 most recent songs (looked at now and then).
            if (s.at % 50 == 0L) dir.listFiles()?.takeIf { it.size > 2000 }?.sortedBy { it.lastModified() }?.dropLast(2000)?.forEach { it.delete() }
        } catch (e: Exception) {
            CrashLog.line("lyrics: couldn't keep them ($e)")
        }
    }

    /* ---------------- what to show ---------------- */

    private var viewCache: Triple<LyricsDoc, String, Shown?>? = null

    /**
     * The version to show in the chosen letters ([script], see [SCRIPT_NAMES]), converted if
     * needed. "auto": Tamil songs in Tamil letters, other scripts in English letters.
     */
    fun view(doc: LyricsDoc?, script: String): Shown? {
        if (doc == null || doc.status != "found") return null
        viewCache?.let { (d, s, v) -> if (d === doc && s == script) return v }
        val native = doc.variants.filter { it.script == "native" }
        fun words(v: Variant) = if (v.synced) v.lines.joinToString(" ") { it.text } else v.plain
        fun foreign(v: Variant) = v.plainEn.isNotEmpty() || v.lines.any { it.en.isNotEmpty() }
        val nativeText = native.joinToString(" ", transform = ::words)
        val tamil = Translit.hasTamil(nativeText)
        // Can its letters be changed? (Then these are the choices that make a difference.)
        val canSwitch = Translit.hasIndic(nativeText) || native.any(::foreign)
        val modes = if (!canSwitch) emptyList() else if (tamil) listOf("auto", "latin", "mixed", "both") else listOf("auto", "native", "both")

        // What "auto" (and "mixed" for a song that isn't Tamil) comes down to.
        val to = if (script == "auto") (if (tamil) "native" else "latin") else if (script == "mixed" && !tamil) "latin" else script
        val order = if (to != "latin") listOf("native" to true, "latin" to true, "native" to false, "latin" to false)
        else listOf("latin" to true, "native" to true, "latin" to false, "native" to false)
        val c = order.firstNotNullOfOrNull { (s, synced) -> doc.variants.firstOrNull { it.script == s && it.synced == synced } }
            ?: return null.also { viewCache = Triple(doc, script, null) }

        fun latin(text: String, en: String) = Translit.toLatin(en.ifEmpty { text })
        val plain = c.plain.lines()
        val plainEn = c.plainEn.lines()
        // (Not for "both": there the line itself is shown.)
        fun rows(f: (String, String) -> String = { l, _ -> l }) =
            if (c.synced) emptyList() else plain.mapIndexed { i, l -> l.trim() to f(l, plainEn.getOrElse(i) { "" }).trim() }.filter { it.first.isNotEmpty() }
        fun eachPlain(f: (String, String) -> String) = plain.mapIndexed { i, l -> f(l, plainEn.getOrElse(i) { "" }) }.joinToString("\n")
        // A mostly-English song can still have a few words in other letters.
        val convert = c.script == "native" || Translit.hasIndic(words(c)) || foreign(c)
        val shown = when {
            !convert || to == "native" -> Shown(c.script, c.synced, c.lines, c.plain, canSwitch, modes, c.rough, rows())
            to == "both" -> {
                fun under(text: String, en: String) = latin(text, en).let { if (it == text) "" else it }
                Shown("both", c.synced, c.lines.map { it.copy(sub = under(it.text, it.en)) }, eachPlain { l, en -> under(l, en).let { if (it.isEmpty()) l else "$l\n$it" } }, canSwitch, modes, c.rough, rows())
            }
            else -> {
                fun f(text: String, en: String) = if (to == "mixed" && Translit.hasTamil(text)) Translit.toMixed(text) else latin(text, en)
                Shown(to, c.synced, c.lines.map { it.copy(text = f(it.text, it.en)) }, eachPlain(::f), canSwitch, modes, c.rough, rows(::f))
            }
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
        "auto" to "Automatic (தமிழ் stays தமிழ்)",
        "latin" to "All in English letters (Tanglish)",
        "mixed" to "Tamil + English words",
        "native" to "Song's own letters",
        "both" to "Both lines",
    )
}
