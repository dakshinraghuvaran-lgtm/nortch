package com.nortch.music.cloud

import android.Manifest
import android.content.ContentUris
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.MediaStore
import android.provider.MediaStore.Audio.Media as On
import androidx.core.net.toUri
import com.nortch.music.Prefs
import com.nortch.music.app
import com.nortch.music.ui.Touch
import com.nortch.music.words.cleanTag
import com.nortch.music.words.fromFileName
import com.nortch.music.words.nameless
import com.nortch.music.words.properly
import com.nortch.music.words.plain
import com.nortch.music.words.singers
import com.nortch.music.work
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlinx.coroutines.Job
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/**
 * The songs that are on this phone already: found by themselves once the phone lets the app see them,
 * shown next to the cloud's, and played like all others. They stay here; nobody else sees them.
 */
object Phone {
    val NEEDS: String = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE
    private val ALL: Uri get() = On.EXTERNAL_CONTENT_URI

    /** Whether the phone lets the app see them. */
    val may = MutableStateFlow(false)
    /** Asks for that (the open screen knows how). */
    @Volatile var ask: (() -> Unit)? = null
    fun allowed() = app.checkSelfPermission(NEEDS) == PackageManager.PERMISSION_GRANTED

    /** What was known the last time the app was open. (Read once, by whoever needs it first.) */
    private val had by lazy(::load)
    /** Whether the app shows them now. */
    @Volatile private var out = false

    /** What was here the last time, at once. Whether that's still right is looked at a little later ([look]). */
    fun start() = Cloud.near { may.value = allowed(); out = may.value && Prefs.phone.value; if (out) had.near else Near.NONE }
    /** Not any more, please. */
    fun off() { out = false; job?.cancel(); Cloud.near { Near.NONE } }

    /** Looks what's there: when the app opens, and when something changed. */
    fun look(wait: Long = 0, now: Boolean = false) {
        may.value = allowed()
        if (!may.value || !Prefs.phone.value || !now && looked > 0 && SystemClock.elapsedRealtime() - looked < 600_000) return
        looked = SystemClock.elapsedRealtime()
        if (!watching) {
            watching = true
            runCatching { app.contentResolver.registerContentObserver(ALL, true, object : ContentObserver(com.nortch.music.main) { override fun onChange(self: Boolean) = look(4000, true) }) }
        }
        job?.cancel()
        job = work.launch(quiet) { delay(wait); first(); find(); dress() }
    }
    private var job: Job? = null
    @Volatile private var looked = 0L
    private var watching = false

    /** One thread that lets everything else go first. (What's under here is only used there.) */
    private val quiet = Executors.newSingleThreadExecutor { r -> Thread({ android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND); r.run() }, "phone songs") }.asCoroutineDispatcher()
    private val file get() = File(app.filesDir, "phone songs")
    private var all: List<Song>? = null
    /** The ones whose cover was looked for, found or not. */
    private val seen = HashSet<String>()
    /** Covers that are here, and their main colors: an album's songs share one. */
    private val colors = HashMap<String, Int>()
    private var twins = emptyMap<String, String>()
    /** What [twins] was worked out from. */
    private var mark = ""

    private fun first() { if (all != null) return; all = had.near.songs; twins = had.near.twins; seen += had.seen; mark = had.mark; had.near.songs.forEach { s -> s.cover?.let { colors[it] = s.color } } }
    private fun show() { out = true; val n = Near(all.orEmpty(), twins); Cloud.near { n } }

    private fun find() {
        val out = ArrayList<Song>()
        val kinds = Build.VERSION.SDK_INT >= 30
        val want = listOfNotNull(On._ID, On.TITLE, On.ARTIST, On.ALBUM, On.DURATION, On.TRACK, On.YEAR, On.SIZE, On.DISPLAY_NAME, On.DATE_ADDED, @Suppress("DEPRECATION") On.DATA, if (kinds) On.GENRE else null)
        try {
            app.contentResolver.query(ALL, want.toTypedArray(), "${On.IS_MUSIC} != 0", null, null)?.use { c ->
                fun s(i: Int) = c.getString(i).orEmpty()
                while (c.moveToNext()) songOn(ContentUris.withAppendedId(ALL, c.getLong(0)).toString(), s(1), s(2), s(3), c.getLong(4), c.getInt(5), c.getInt(6), c.getLong(7), s(8), c.getLong(9) * 1000, s(10), if (kinds) s(11) else "")?.let { out += it }
            } ?: return
        } catch (e: Exception) { android.util.Log.w("NortchMusic", e); return }
        val was = all.orEmpty().associateBy { it.id }
        val not = hidden()
        // (A song that's here twice counts once: the better file.)
        val now = out.filter { it.id !in not }.sortedByDescending { it.bytes }.distinctBy { it.id }.map { n -> was[n.id]?.let { w -> n.copy(cover = w.cover, color = w.color).let { if (it == w) w else it } } ?: n }.sortedWith(NEWEST)
        val same = now == all
        all = now
        if (pair(Cloud.now.shared) || !same || !this.out) { show(); save() }
    }

    /** Brings in the covers, one after the other. The list hears of them a few at a time: every time it's a new one. */
    private suspend fun dress() {
        val todo = all.orEmpty().filter { it.id !in seen }
        if (todo.isEmpty()) return
        val done = HashMap<String, Song>()
        fun put() {
            if (done.isEmpty()) return
            seen += done.keys
            all = all.orEmpty().map { s -> done[s.id]?.let { s.copy(cover = it.cover, color = it.color) } ?: s }
            done.clear()
            show()
            save()
        }
        try {
            todo.forEachIndexed { i, s ->
                currentCoroutineContext().ensureActive()
                done[s.id] = picture(s)?.let { (path, color) -> s.copy(cover = path, color = color) } ?: s
                if (i == 15 || i % 150 == 149) put()
                // (While a finger moves the screen, it waits.)
                Touch.step(12)
            }
        } finally {
            put()
        }
        Files.sweep(all.orEmpty().mapNotNullTo(HashSet()) { it.cover })
    }
    /** The cover inside a song's file, made as small as the cloud's, and its main color. */
    private fun picture(s: Song): Pair<String, Int>? {
        val r = MediaMetadataRetriever()
        val raw = try { r.setDataSource(app, s.here.toUri()); r.embeddedPicture } catch (e: RuntimeException) { null } finally { runCatching { r.release() } } ?: return null
        return runCatching {
            val path = "$HERE/${hex(MessageDigest.getInstance("SHA-256").digest(raw)).take(20)}.jpg"
            path to (colors[path] ?: Upload.square(raw).let { (pic, color) -> Files.keep(path, pic); android.graphics.Color.parseColor(color) }.also { colors[path] = it })
        }.getOrNull()
    }

    /* ---------------- which ones everyone has already ---------------- */

    private var pairing: Job? = null
    /** The cloud's songs changed: are some of the phone's among them now? (A moment later, beside everything else.) */
    fun met(there: List<Song>) {
        if (!out) return
        pairing?.cancel()
        pairing = work.launch(quiet) { delay(1500); first(); if (pair(there)) { show(); save() } }
    }
    private fun pair(there: List<Song>): Boolean {
        val near = all.orEmpty()
        // (Listening to how thousands of names sound takes a moment: not again for the same ones.)
        val m = "${there.size} ${near.size} " + (there.asSequence() + near).fold(7L) { h, s -> h * 31 + s.id.hashCode() * 17L + s.title.hashCode() }
        if (there.isEmpty() || m == mark) return false
        mark = m
        val new = twins(there, near)
        if (new == twins) { save(); return false }
        // What was liked here stays liked.
        val c = Cloud.now
        val liked = new.filter { (n, t) -> n !in twins && n in c.liked && t !in c.liked }.values.toList()
        if (liked.isNotEmpty()) com.nortch.music.main.post { liked.forEach { Cloud.like(it, true) } }
        twins = new
        return true
    }

    /* ---------------- not these ---------------- */

    private fun hidden() = Prefs.get("phone hidden").orEmpty().split(' ').filterTo(HashSet()) { it.isNotEmpty() }
    val hides get() = hidden().size
    /** It stays on the phone, but the app doesn't show it. */
    fun hide(l: List<Song>) { val ids = l.mapTo(HashSet()) { it.id }; Prefs.put("phone hidden", (hidden() + ids).joinToString(" ")); work.launch(quiet) { first(); all = all.orEmpty().filter { it.id !in ids }; show(); save() } }
    fun showAll() { Prefs.put("phone hidden", null); look(0, true) }

    /* ---------------- for the next start ---------------- */

    private class Had(val near: Near, val seen: Set<String>, val mark: String)
    private fun save() {
        runCatching {
            val part = File(file.path + ".part")
            fun s(t: String) = t.replace('\t', ' ').replace('\n', ' ')
            part.bufferedWriter().use { w ->
                w.write(mark); w.write("\n")
                all.orEmpty().forEach { s -> w.write(listOf(s.id, s(s.title), s(s.artist), s(s.album), s.track, s.year, s(s.genre), s.ms, s.bytes, s.at, s.here, s.cover.orEmpty(), s.color, if (s.id in seen) 1 else 0, twins[s.id].orEmpty()).joinToString("\t")); w.write("\n") }
            }
            part.renameTo(file)
        }.onFailure { android.util.Log.w("NortchMusic", it) }
    }
    private fun load(): Had {
        val lines = runCatching { file.readLines() }.getOrNull() ?: return Had(Near.NONE, emptySet(), "")
        val have = Files.heres()
        val songs = ArrayList<Song>(lines.size)
        val seen = HashSet<String>()
        val twins = HashMap<String, String>()
        for (l in lines.drop(1)) runCatching {
            val p = l.split('\t')
            val cover = p[11].takeIf { it.isNotEmpty() && it.replace('/', '_') in have }
            songs += Song(p[0], p[1], p[2], p[3], p[4].toInt(), p[5].toInt(), p[6], p[7].toLong(), bytes = p[8].toLong(), at = p[9].toLong(), here = p[10], cover = cover, color = p[12].toInt())
            // (A cover that's gone is looked for again.)
            if (p[13] == "1" && (cover != null || p[11].isEmpty())) seen += p[0]
            if (p[14].isNotEmpty()) twins[p[0]] = p[14]
        }
        return Had(Near(songs, twins), seen, lines.firstOrNull().orEmpty())
    }
}

/* ---------------- what's a song, and which are the same ---------------- */

/** How the covers from this phone are called. */
internal const val HERE = "here"
internal val NEWEST = compareByDescending<Song> { it.at }.thenBy { it.track }
internal fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }

/** Messages, calls and sounds aren't music, though the phone says so. */
private val NOT = Regex("/(ringtones?|notifications?|alarms?|recordings?|call[ _]?rec\\w*|(voice|sound|call)[ _]?record\\w*|whatsapp voice notes|voice notes|podcasts?|audiobooks?|sound ?effects?)/", RegexOption.IGNORE_CASE)
/** Names a phone gave, not a person: AUD-20240101-WA0003. */
private val MADE = Regex("^(aud|ptt|rec|record(ing)?|voice|call|vid|msg|audio|sound|video)?[-_ ]*\\d[\\d\\-_ ().]*(wa\\d+)?$", RegexOption.IGNORE_CASE)
/** Without a cover, a song has one of these colors. */
private val SHADES = longArrayOf(0xFF8C4A3C, 0xFF3C6B58, 0xFF5B4A93, 0xFF2F5F8B, 0xFF8F3F66, 0xFF80642B, 0xFF356670, 0xFF6B4B6E).map { it.toInt() }

/** A song as the phone knows it, or null for what isn't one. */
internal fun songOn(uri: String, title: String, artist: String, album: String, ms: Long, track: Int, year: Int, bytes: Long, name: String, at: Long, path: String, genre: String): Song? {
    if (ms < 40_000 || NOT.containsMatchIn(path)) return null
    fun tag(s: String) = if (s.startsWith("<unknown")) "" else cleanTag(s)
    val bare = name.substringBeforeLast('.')
    // (For a file without tags, the phone takes its name.)
    val tagged = title.isNotBlank() && title != bare
    if (!tagged && MADE.matches(bare)) return null
    val (called, by) = fromFileName(name)
    val (says, who) = if (tagged) properly(title, tag(artist)) else "" to tag(artist)
    val t = if (nameless(says)) called else says
    val a = who.ifEmpty { if (t == called) by else "" }
    // (And for one without an album, its folder.)
    val l = tag(album).takeIf { it != path.substringBeforeLast('/').substringAfterLast('/') }.orEmpty()
    val key = "${plain(t)}|${plain(a)}|${ms / 1000}"
    return Song(
        HERE + hex(MessageDigest.getInstance("SHA-1").digest(key.toByteArray())).take(16), t, a, l, track % 1000, if (year in 1900..2100) year else 0, tag(genre), ms,
        bytes = bytes, color = SHADES[Math.floorMod(key.hashCode(), SHADES.size)], at = at, here = uri,
    )
}

/** The phone's songs, and which of them the cloud has, too (by both their ids). */
class Near(val songs: List<Song>, val twins: Map<String, String>) { companion object { val NONE = Near(emptyList(), emptyMap()) } }

/** Which of the phone's songs the cloud has, too: their names sound the same, and they're as long. */
internal fun twins(there: List<Song>, near: List<Song>): Map<String, String> {
    if (there.isEmpty() || near.isEmpty()) return emptyMap()
    val by = there.groupBy { it.tone }
    val out = HashMap<String, String>()
    for (n in near) by[n.tone]?.filter { same(it, n) }?.minByOrNull { abs(it.ms - n.ms) }?.let { out[n.id] = it.id }
    return out
}
private fun same(a: Song, b: Song): Boolean {
    val off = abs(a.ms - b.ms)
    val x = singers(a.artist).mapTo(HashSet(), ::plain)
    val y = singers(b.artist).map(::plain)
    val known = x.isNotEmpty() && y.isNotEmpty()
    return off <= (if (known && y.any { it in x }) 6000 else if (known) 1200 else 2500)
}

internal class Mingled(val all: List<Song>, val song: Map<String, Song>)
/** The cloud's songs and the phone's in one list, newest first. What's in both is there once, as the cloud's; by its id on the phone it's still found. */
internal fun mingle(there: List<Song>, near: Near): Mingled {
    val song = HashMap<String, Song>((there.size + near.songs.size) * 2)
    there.associateByTo(song) { it.id }
    val rest = near.songs.filter { n -> val twin = near.twins[n.id]?.let { song[it] }; song[n.id] = twin ?: n; twin == null }
    return Mingled(if (rest.isEmpty()) there else (there + rest).sortedWith(NEWEST), song)
}

/** What mixes are made of: the cloud's songs, and of the phone's own the ones that were played or liked. */
fun Known.known(): List<Song> {
    if (shared.size == songs.size || shared.isEmpty()) return songs
    val heard = plays.mapTo(HashSet()) { it.song }
    return songs.filter { it.here.isEmpty() || it.id in heard || it.id in liked }
}
