package com.nortch.music.words

import androidx.compose.runtime.Immutable
import com.google.firebase.firestore.ListenerRegistration
import com.nortch.app.lyrics.Hit
import com.nortch.app.lyrics.LLine
import com.nortch.app.lyrics.Lrc
import com.nortch.app.lyrics.LyricFind
import com.nortch.app.lyrics.Romanize
import com.nortch.app.lyrics.Translit
import com.nortch.music.Prefs
import com.nortch.music.app
import com.nortch.music.cloud.Cloud
import com.nortch.music.cloud.Song
import com.nortch.music.work
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/** [state]: load | found | none | offline | instrumental. */
@Immutable data class Words(
    val song: String? = null, val state: String = "none", val lines: List<LLine> = emptyList(), val plain: String = "", val source: String = "",
    val mine: Boolean = false, val others: Int = 0, val modes: List<String> = emptyList(),
    /** Timed by a guess: nobody tapped along yet. */ val guess: Boolean = false,
) { val synced get() = lines.isNotEmpty() }

private const val DAY = 86_400_000L

/**
 * Lyrics for a song: pasted ones first (they sync), else the ones found online. When there are
 * none yet, it looks again on later days. The same as the Windows app (lyrics.js, lyricsPick.js).
 */
object Lyrics {
    val state = MutableStateFlow(Words())
    private class Found(val hits: List<Hit>, val skip: Int = 0, val at: Long = 0, val offline: Boolean = false)

    private val dir by lazy { File(app.filesDir, "lyrics").apply { mkdirs() } }
    private var stop: ListenerRegistration? = null
    private var job: Job? = null
    @Volatile private var song: Song? = null
    @Volatile private var found: Found? = null
    @Volatile private var mine: String? = null

    init { work.launch { Prefs.letters.drop(1).collect { put() } } }

    fun show(s: Song?) {
        if (song?.id == s?.id) return
        stop?.remove()
        job?.cancel()
        song = s
        found = null
        mine = null
        state.value = Words(s?.id, if (s == null) "none" else "load")
        if (s == null) return
        stop = Cloud.watchLyrics(s.id) { b -> if (song?.id == s.id) { mine = b?.takeIf { it.isNotBlank() }; work.launch { put() } } }
        job = work.launch(Dispatchers.IO) { look(s, false) }
    }
    fun again() {
        val s = song ?: return
        job?.cancel()
        found = null
        state.value = Words(s.id, "load")
        job = work.launch(Dispatchers.IO) { look(s, true) }
    }
    /** Not the right ones: the next that was found. */
    fun another() {
        val s = song ?: return
        val f = found ?: return
        val n = right(s, f.hits).size
        if (n < 2) return
        found = Found(f.hits, (f.skip + 1) % n, f.at)
        work.launch(Dispatchers.IO) { keep(s, found!!); put() }
    }

    /* ---------------- for later: downloaded songs get theirs too ---------------- */

    private val wanted = LinkedHashMap<String, Song>()
    private var fetching: Job? = null
    /** Finds the lyrics of songs that have none here yet, one by one. */
    fun fetch(songs: List<Song>) {
        synchronized(wanted) { songs.forEach { wanted[it.id] = it } }
        if (fetching?.isActive == true) return
        fetching = work.launch(Dispatchers.IO) {
            while (Cloud.online.value) {
                val s = synchronized(wanted) { wanted.values.firstOrNull()?.also { wanted.remove(it.id) } } ?: break
                if (file(s).exists()) continue
                val got = runCatching { find(s) }.getOrNull() ?: continue
                keep(s, Found(got.take(12), at = System.currentTimeMillis()))
                // (Gently: these are other people's servers.)
                kotlinx.coroutines.delay(2500)
            }
        }
    }

    /* ---------------- a line you remember ---------------- */

    /** A line of a song, and when it's sung. */
    class Quote(val id: String, val text: String, val t: Long)
    private class Page(val id: String, val lines: List<LLine>) { val keys = keysOf(lines.map { it.text to it.en.ifEmpty { if (Translit.hasIndic(it.text)) Translit.toLatin(it.text) else "" } }) }
    @Volatile private var book: List<Page>? = null
    /** Songs with these words, in the lyrics this phone has seen and the pasted ones. */
    suspend fun inLyrics(q: String): List<Quote> = kotlinx.coroutines.withContext(Dispatchers.IO) {
        val all = book ?: read().also { book = it }
        val seen = HashSet<String>()
        val out = ArrayList<Quote>()
        for (p in all) {
            if (out.size == 30) break
            if (p.id in seen) continue
            val i = findLine(p.keys, q)
            if (i >= 0) { seen += p.id; out += Quote(p.id, p.lines[i].text, p.lines[i].t) }
        }
        out
    }
    private suspend fun read(): List<Page> {
        val pasted = if (Cloud.online.value) kotlinx.coroutines.withTimeoutOrNull(4000) { runCatching { Cloud.pasted() }.getOrNull() }.orEmpty() else emptyMap()
        fun rows(t: String) = t.lines().filter { it.isNotBlank() }.map { LLine(0, it.trim()) }
        val out = pasted.mapTo(ArrayList()) { (id, body) -> Page(id, openLyrics(body).ifEmpty { rows(body) }) }
        for (f in dir.listFiles().orEmpty()) runCatching {
            val id = f.name.removeSuffix(".json")
            if (id in pasted || id !in Cloud.now.song) return@runCatching
            val hits = JSONObject(f.readText()).getJSONArray("hits").let { a -> List(a.length()) { Hit.of(a.getJSONObject(it)) } }
            // (In Tamil and in English letters, when there are both.)
            val by = hits.filter { it.synced || it.plain.isNotEmpty() }.groupBy { h -> Lrc.scriptOf(if (h.synced) h.lines.joinToString(" ") { it.text } else h.plain) }
            for (h in by.values.map { l -> l.firstOrNull { it.synced } ?: l[0] }) kind(h.lines, if (h.synced) "" else h.plain, h.source).let { k -> out += Page(id, k.lines.ifEmpty { rows(k.plain) }) }
        }
        return out
    }

    private fun file(s: Song) = File(dir, "${s.id}.json")
    private fun keep(s: Song, f: Found) { book = null; file(s).writeText(JSONObject().put("at", f.at).put("skip", f.skip).put("hits", JSONArray(f.hits.map { it.toJson() })).toString()) }
    private fun ask(s: Song) = LyricFind.songOf(s.title, s.artist, s.album, s.ms / 1000.0)
    private fun right(s: Song, hits: List<Hit>) = ask(s).let { q -> LyricFind.sorted(q, hits.filter { LyricFind.cost(q, it) != null }) }

    private suspend fun look(s: Song, fresh: Boolean) {
        val old = if (fresh) null else runCatching {
            val o = JSONObject(file(s).readText())
            Found(o.getJSONArray("hits").let { a -> List(a.length()) { Hit.of(a.getJSONObject(it)) } }, o.getInt("skip"), o.getLong("at"))
        }.getOrNull()
        if (song?.id != s.id) return
        if (old != null) { found = old; put() }
        // Found with timings: that's it. Else look again: nothing found after an hour, words only after 3 days.
        val wait = if (old?.hits.isNullOrEmpty()) DAY / 24 else 3 * DAY
        if (old != null && (old.hits.any { it.synced } || System.currentTimeMillis() - old.at < wait)) return
        val got = if (Cloud.online.value) runCatching { find(s) }.getOrNull() else null
        val new = when {
            got == null -> old ?: Found(emptyList(), offline = true)
            got.isEmpty() && old != null -> Found(old.hits, old.skip, System.currentTimeMillis())
            else -> Found(got.take(12), at = System.currentTimeMillis())
        }
        if (!new.offline && new !== old) keep(s, new)
        if (song?.id == s.id) { found = new; put() }
    }

    private class Kind(val script: String, val lines: List<LLine>, val plain: String, val plainEn: String, val source: String) {
        val all by lazy { if (lines.isNotEmpty()) lines.joinToString(" ") { it.text } else plain }
        val foreign get() = plainEn.isNotEmpty() || lines.any { it.en.isNotEmpty() }
    }
    private fun kind(lines: List<LLine>, plain: String, source: String): Kind {
        val all = if (lines.isNotEmpty()) lines.joinToString(" ") { it.text } else plain
        val script = Lrc.scriptOf(all)
        if (!Romanize.can(all)) return Kind(script, lines, plain, "", source)
        val ja = Romanize.isJapanese(all)
        return Kind(script, lines.map { it.copy(en = Romanize.line(it.text, ja).orEmpty()) }, plain, if (lines.isEmpty()) plain.lines().joinToString("\n") { Romanize.line(it, ja) ?: it } else "", source)
    }

    @Synchronized private fun put() {
        val s = song ?: return
        mine?.let { m ->
            val l = openLyrics(m)
            // Only words: they move by a guess, until someone taps along.
            val guess = if (l.isEmpty()) spread(m, s.ms) else emptyList()
            state.value = Words(s.id, "found", l.ifEmpty { guess }, if (l.isEmpty()) m.trim() else "", "you", mine = true, guess = guess.isNotEmpty())
            return
        }
        val f = found ?: return
        val q = ask(s)
        val hits = right(s, f.hits)
        val skip = f.skip.coerceIn(0, (hits.size - 1).coerceAtLeast(0))
        val kinds = (if (skip > 0) listOf(hits[skip]) else hits).mapNotNull { h ->
            when {
                h.synced && LyricFind.timingFits(q, h) -> kind(h.lines, "", h.source)
                // Another recording: the words are right, the timings aren't.
                h.synced -> kind(emptyList(), h.lines.joinToString("\n") { it.text }, h.source)
                h.plain.isNotEmpty() -> kind(emptyList(), h.plain, h.source)
                else -> null
            }
        }
        val shown = pick(kinds, Prefs.letters.value)
        if (song?.id != s.id) return
        state.value = shown?.copy(song = s.id, state = "found", others = hits.size - 1)
            ?: Words(s.id, if (hits.any { it.instrumental }) "instrumental" else if (f.offline) "offline" else "none")
    }

    /** Which to show, and in which letters. "auto": Tamil in Tamil, other scripts in English letters. */
    private fun pick(all: List<Kind>, script: String): Words? {
        val native = all.filter { it.script == "native" }
        val text = native.joinToString(" ") { it.all }
        val tamil = Translit.hasTamil(text)
        val modes = if (!Translit.hasIndic(text) && native.none { it.foreign }) emptyList() else if (tamil) listOf("auto", "latin", "mixed", "both") else listOf("auto", "native", "both")
        val to = if (script == "auto") (if (tamil) "native" else "latin") else if (script == "mixed" && !tamil) "latin" else script
        val order = if (to != "latin") listOf("native" to true, "latin" to true, "native" to false, "latin" to false) else listOf("latin" to true, "native" to true, "latin" to false, "native" to false)
        val c = order.firstNotNullOfOrNull { (s, synced) -> all.firstOrNull { it.script == s && it.lines.isNotEmpty() == synced } } ?: return null
        fun latin(t: String, en: String) = Translit.toLatin(en.ifEmpty { t })
        fun under(t: String, en: String) = latin(t, en).let { if (it == t) "" else it }
        val en = c.plainEn.lines()
        fun plain(f: (String, String) -> String) = if (c.plain.isEmpty()) "" else c.plain.lines().mapIndexed { i, l -> f(l, en.getOrElse(i) { "" }) }.joinToString("\n")
        val convert = c.script == "native" || Translit.hasIndic(c.all) || c.foreign
        val f = { t: String, e: String -> if (to == "mixed" && Translit.hasTamil(t)) Translit.toMixed(t) else latin(t, e) }
        val lines = when {
            !convert || to == "native" -> c.lines
            to == "both" -> c.lines.map { it.copy(sub = under(it.text, it.en)) }
            else -> c.lines.map { it.copy(text = f(it.text, it.en)) }
        }
        val words = when {
            !convert || to == "native" -> c.plain
            to == "both" -> plain { l, e -> under(l, e).let { if (it.isEmpty()) l else "$l\n$it" } }
            else -> plain(f)
        }
        return Words(lines = lines, plain = words, source = c.source, modes = modes)
    }

    private suspend fun find(s: Song): List<Hit>? = LyricFind.find(ask(s)) { }.let { a -> if (a.online || a.hits.isNotEmpty()) a.hits else null }
}
