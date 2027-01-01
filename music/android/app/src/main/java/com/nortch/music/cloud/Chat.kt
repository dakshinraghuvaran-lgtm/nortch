package com.nortch.music.cloud

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.util.Base64
import androidx.compose.runtime.Immutable
import com.google.firebase.firestore.DocumentChange
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldPath
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.Source
import com.nortch.music.Prefs
import com.nortch.music.app
import com.nortch.music.say
import com.nortch.music.work
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject

// Talking to each other: words, songs, parts of songs and photos. Only the two who talk can read it
// (the cloud's rules see to that). (Windows: src/lib/chat.js.)

/** One thing somebody said. */
@Immutable data class Msg(
    val id: String, val from: String, val to: String, val at: Long, val text: String = "",
    val song: String = "", /** The part of the song it's about (ms); [b] 0: all of it. */ val a: Long = 0, val b: Long = 0,
    /** A photo: where it is, how large, and a tiny picture of it that comes along. */ val pic: String = "", val w: Int = 0, val h: Int = 0, val tiny: String = "",
    /** What it answers, or what this face is for. */ val re: String = "", val react: Boolean = false, val seen: Long = 0,
    /** Not in the cloud yet. */ val sending: Boolean = false, /** How much of a photo is there. */ val part: Float = 1f, val bad: Boolean = false,
)
/** Everything between me and [with]. [all]: the newest first. [faces]: message → who → face. [unread]: what I haven't seen. [read]: up to when the other one saw mine. */
@Immutable class Talk(val with: String, val all: List<Msg> = emptyList(), val faces: Map<String, Map<String, String>> = emptyMap(), val unread: Int = 0, val read: Long = 0) {
    val last get() = all.firstOrNull()
    val photos by lazy { all.filter { it.pic.isNotEmpty() && !it.bad } }
}
/** [opened]: friend → up to when I saw what they said, on this phone. */
internal fun talks(all: Collection<Msg>, me: String, opened: Map<String, Long>): Map<String, Talk> = all.groupBy { if (it.from == me) it.to else it.from }.mapValues { (who, l) ->
    val (r, said) = l.partition { it.react }
    val faces = HashMap<String, HashMap<String, String>>()
    // (The last one somebody gave counts; an empty one takes it away.)
    for (x in r.sortedBy { it.at }) faces.getOrPut(x.re) { HashMap() }.let { if (x.text.isEmpty()) it.remove(x.from) else it[x.from] = x.text }
    val sorted = said.sortedWith(compareByDescending<Msg> { it.at }.thenByDescending { it.id })
    val till = maxOf(opened[who] ?: 0, sorted.firstOrNull { it.from == who && it.seen > 0 }?.at ?: 0)
    Talk(who, sorted, faces.filterValues { it.isNotEmpty() }, sorted.count { it.from == who && it.at > till }, sorted.firstOrNull { it.from == me && it.seen > 0 }?.at ?: 0)
}

// A message's name begins with when it was said, and sorts behind everything else that's sent to
// somebody. So a phone asks only for what's new, and not for everything that was ever said.
private const val MARK = "~"
internal fun nameAt(t: Long) = MARK + t.coerceAtLeast(0).toString(36).padStart(9, '0')
internal fun newName(t: Long) = nameAt(t) + List(6) { "0123456789abcdefghijklmnopqrstuvwxyz".random() }.joinToString("")
private const val DAY = 86_400_000L
internal const val WORDS = 1000

object Chat {
    val state = MutableStateFlow(emptyMap<String, Talk>())
    /** What came in just now, for whoever is told about it (see [Bell]). */
    var told: (List<Msg>) -> Unit = {}
    /** The cloud answered since the app started. */
    val fresh = MutableStateFlow(false)
    private val all = HashMap<String, Msg>()
    /** Photos on their way. */
    private val out = LinkedHashMap<String, Msg>()
    private var me = ""
    /** Everything from here on is known. */
    @Volatile private var floor = 0L
    private val stops = ArrayList<ListenerRegistration>()

    private fun sides(me: String) = listOf("to", "from").map { Cloud.db.collection("notes").whereEqualTo(it, me).orderBy(FieldPath.documentId()) }
    private fun Query.from(t: Long) = startAt(nameAt(t))
    private fun put() {
        val opened = all.values.mapTo(HashSet()) { if (it.from == me) it.to else it.from }.associateWith { Prefs.get("chat read $me $it")?.toLongOrNull() ?: 0 }
        state.value = synchronized(out) { talks(all.values + out.values.filter { it.id !in all }, me, opened) }
    }

    /** (Called on [Cloud.side], like everything that changes [all].) */
    fun follow(who: String?) {
        stops.forEach { it.remove() }; stops.clear()
        all.clear(); me = who.orEmpty(); fresh.value = false; state.value = emptyMap()
        synchronized(out) { out.clear() }
        if (who == null) return
        val now = System.currentTimeMillis()
        val last = Prefs.get("chat till $who")?.toLongOrNull() ?: 0
        floor = Prefs.get("chat floor $who")?.toLongOrNull() ?: (now - 60 * DAY).also { Prefs.put("chat floor $who", "$it") }
        load(who)
        work.launch {
            // What was said before is on this phone. Only what came since is asked for (and the last day again: something may have been taken back).
            val kept = if (last == 0L) emptyList() else sides(who).flatMap { q -> runCatching { q.from(maxOf(floor, now - 200 * DAY)).get(Source.CACHE).await().documents }.getOrDefault(emptyList()) }.map(::msgOf)
            Cloud.side.execute {
                if (me != who) return@execute
                kept.forEach { all[it.id] = it }
                put()
                // (And my oldest that wasn't seen yet: it may be by now.)
                val open = kept.filter { it.from == who && !it.react }.sortedByDescending { it.at }.takeWhile { it.seen == 0L }.lastOrNull()?.at ?: now
                val from = if (last == 0L) floor else maxOf(floor, minOf(last - DAY, open), now - 60 * DAY)
                val first = booleanArrayOf(true, true)
                sides(who).forEachIndexed { i, q ->
                    stops += q.from(from).addSnapshotListener(Cloud.side, MetadataChanges.INCLUDE) { s, e ->
                        if (s == null) { if (e != null) android.util.Log.w("NortchMusic", e); return@addSnapshotListener }
                        val new = ArrayList<Msg>()
                        for (c in s.getDocumentChanges(MetadataChanges.INCLUDE)) {
                            if (c.type == DocumentChange.Type.REMOVED) { all -= c.document.id; continue }
                            val m = msgOf(c.document)
                            if (m.id !in all && i == 0 && m.seen == 0L) new += m
                            all[m.id] = m
                        }
                        put()
                        if (!s.metadata.isFromCache) {
                            val t = System.currentTimeMillis()
                            if (t - (Prefs.get("chat till $who")?.toLongOrNull() ?: 0) > 60_000) Prefs.put("chat till $who", "$t")
                            // (On a new phone everything is new: that's not news.)
                            if (first[i] && last == 0L) new.clear()
                            first[i] = false
                            if (!first[0] && !first[1]) fresh.value = true
                        }
                        if (new.isNotEmpty()) told(new.sortedBy { it.at })
                    }
                }
            }
        }
    }
    private fun msgOf(d: DocumentSnapshot): Msg {
        fun s(k: String) = d.get(k) as? String ?: ""
        fun n(k: String) = (d.get(k) as? Number)?.toLong() ?: 0
        return Msg(d.id, s("from"), s("to"), n("at"), s("text"), s("song"), n("a"), n("b"), s("pic").takeIf { PLACE.matches(it) }.orEmpty(), n("w").toInt(), n("h").toInt(), s("tiny").takeIf { it.length < 9000 }.orEmpty(), s("re"), s("kind") == "react", n("seen"), d.metadata.hasPendingWrites())
    }
    private val PLACE = Regex("[\\w-]+/[\\w-][\\w.-]*")
    private var looking = false
    /** What was said before the first thing that's shown. Null: nobody could be asked. False: that was all. */
    suspend fun earlier(): Boolean? {
        val who = me
        if (looking || who.isEmpty() || !Cloud.online.value) return null
        looking = true
        try {
            // (Further back each time nothing is found, until before there was a chat.)
            var to = floor
            while (to > START) {
                val from = (to - 120 * DAY).coerceAtLeast(START)
                val got = sides(who).flatMap { q -> q.from(from).endBefore(nameAt(to)).get(Source.SERVER).await().documents }.map(::msgOf)
                if (me != who) return null
                floor = from
                Prefs.put("chat floor $who", "$from")
                to = from
                if (got.isNotEmpty()) { Cloud.side.execute { if (me == who) { got.forEach { all[it.id] = it }; put() } }; return true }
            }
            return false
        } catch (e: Exception) { android.util.Log.w("NortchMusic", e); return null } finally { looking = false }
    }
    private val START = java.util.Calendar.getInstance().run { set(2026, 11, 1, 0, 0, 0); timeInMillis }

    /* ---------------- saying something ---------------- */

    private fun fields(m: Msg) = HashMap<String, Any>().apply {
        put("from", m.from); put("to", m.to); put("at", m.at); put("text", m.text); put("song", m.song); put("seen", 0); put("kind", if (m.react) "react" else "chat")
        if (m.b > 0) { put("a", m.a); put("b", m.b) }
        if (m.pic.isNotEmpty()) { put("pic", m.pic); put("w", m.w); put("h", m.h); put("tiny", m.tiny) }
        if (m.re.isNotEmpty()) put("re", m.re)
    }
    private fun new(to: String, text: String = "", song: String = "", a: Long = 0, b: Long = 0, re: String = "", react: Boolean = false): Msg? {
        val from = Cloud.uid ?: return null
        // (Two things said at the same moment stay in their order.)
        val t = maxOf(System.currentTimeMillis(), last + 1).also { last = it }
        return Msg(newName(t), from, to, t, text.trim().take(WORDS), song, a, b, re = re, react = react)
    }
    private var last = 0L
    private fun send(m: Msg) = Cloud.send(Cloud.db.collection("notes").document(m.id).set(fields(m)))
    /** A long text goes as several. */
    fun say(to: String, text: String, re: String = "") = pieces(text).forEachIndexed { i, t -> new(to, t, re = if (i == 0) re else "")?.let(::send) }
    internal fun pieces(text: String): List<String> {
        val out = ArrayList<String>()
        var t = text.trim()
        while (t.length > WORDS) { val cut = t.lastIndexOfAny(charArrayOf('\n', ' '), WORDS).let { if (it < WORDS / 2) WORDS - (if (t[WORDS - 1].isHighSurrogate()) 1 else 0) else it }; out += t.substring(0, cut).trim(); t = t.substring(cut).trim() }
        if (t.isNotEmpty()) out += t
        return out
    }
    fun song(to: String, song: String, text: String = "", a: Long = 0, b: Long = 0, re: String = "") { new(to, text, song, a, b, re)?.let(::send) }
    /** A face for something somebody said; the same again takes it away. */
    fun react(m: Msg, face: String) {
        val with = if (m.from == me) m.to else m.from
        val had = state.value[with]?.faces?.get(m.id)?.get(me)
        new(with, if (had == face) "" else face, re = m.id, react = true)?.let(::send)
    }
    /** Taken back: it's gone for both. */
    fun take(m: Msg) {
        synchronized(out) { if (out.remove(m.id) != null) keep() }
        Cloud.side.execute { put() }
        Cloud.send(Cloud.db.collection("notes").document(m.id).delete())
        if (m.pic.isNotEmpty()) work.launch(Dispatchers.IO) { runCatching { Files.ask("DELETE", m.pic) } }
    }
    /** I'm looking at what they said. */
    fun seen(with: String) {
        val m = state.value[with]?.all?.firstOrNull { it.from == with } ?: return
        if (m.seen == 0L) Cloud.send(Cloud.db.collection("notes").document(m.id).update("seen", System.currentTimeMillis()))
        if (m.at > (Prefs.get("chat read $me $with")?.toLongOrNull() ?: 0)) { Prefs.put("chat read $me $with", "${m.at}"); Cloud.side.execute { put() } }
    }

    /* ---------------- photos ---------------- */

    /** They go on their way at once, one after the other, also when there's no internet right now. */
    fun photos(to: String, which: List<Uri>, re: String = "") {
        which.take(30).forEachIndexed { i, u ->
            val m = new(to, re = if (i == 0) re else "") ?: return
            work.launch(Dispatchers.IO) {
                val made = runCatching { shrink(u) }.onFailure { android.util.Log.w("NortchMusic", it) }.getOrNull()
                if (made == null) { com.nortch.music.say("That photo couldn't be opened."); return@launch }
                val (pic, jpg, tiny) = made
                val path = "${m.from}/p_${m.id.drop(1)}.jpg"
                Files.put(path, jpg)
                synchronized(out) { out[m.id] = m.copy(pic = path, w = pic.width, h = pic.height, tiny = tiny, sending = true, part = 0f); keep() }
                Cloud.side.execute { put() }
                go()
            }
        }
    }
    private fun keep() = Prefs.put("chat out $me", JSONArray(out.values.map { JSONObject(fields(it) as Map<*, *>).put("id", it.id) }).toString())
    private fun load(who: String) {
        val a = runCatching { JSONArray(Prefs.get("chat out $who") ?: "[]") }.getOrDefault(JSONArray())
        synchronized(out) {
            for (i in 0 until a.length()) a.getJSONObject(i).let { o -> if (Files.has(o.optString("pic"))) out[o.getString("id")] = Msg(o.getString("id"), who, o.getString("to"), o.getLong("at"), o.optString("text"), pic = o.getString("pic"), w = o.getInt("w"), h = o.getInt("h"), tiny = o.optString("tiny"), re = o.optString("re"), sending = true, part = 0f) }
            if (out.isEmpty()) return
        }
        go()
    }
    private var job: Job? = null
    @Synchronized private fun go() {
        if (job?.isActive == true) return
        job = work.launch(Dispatchers.IO) {
            var fails = 0
            while (true) {
                val m = synchronized(out) { out.values.firstOrNull { !it.bad } } ?: break
                // (It may be a tunnel: it goes on when there's internet again.)
                if (!Cloud.online.value) { withTimeoutOrNull(60_000) { Cloud.online.first { it } }; if (!Cloud.online.value) continue }
                try {
                    val jpg = Files.bytes(m.pic)
                    var shown = 0f
                    Files.ask("PUT", m.pic, jpg.inputStream(), jpg.size.toLong(), "image/jpeg") { p -> if (p - shown > 0.08f || p >= 1f) { shown = p; change(m.id) { it.copy(part = p * 0.96f) } } }
                    val gone = synchronized(out) { out[m.id] == null }
                    if (!gone) { Cloud.side.execute { all[m.id] = m.copy(sending = true, part = 1f); put() }; send(m) }
                    synchronized(out) { out -= m.id; keep() }
                    fails = 0
                } catch (e: Exception) {
                    android.util.Log.w("NortchMusic", e)
                    if ((e as? Files.Refused)?.status == 401) Cloud.stale = true
                    Cloud.look()
                    if (++fails >= 6 && Cloud.online.value) { change(m.id) { it.copy(bad = true) }; fails = 0 } else delay(1500L * fails * fails)
                }
            }
        }
        // (One may have come in just as the last was done.)
        job?.invokeOnCompletion { if (synchronized(out) { out.values.any { !it.bad } }) go() }
    }
    private fun change(id: String, f: (Msg) -> Msg) { synchronized(out) { out[id]?.let { out[id] = f(it) } }; Cloud.side.execute { put() } }
    fun again(m: Msg) { change(m.id) { it.copy(bad = false, part = 0f) }; go() }

    /** The way it's sent: 1600 px at most, upright, and without where it was taken. And a tiny one. */
    internal fun shrink(u: Uri): Triple<Bitmap, ByteArray, String> {
        val most = 1600
        val b: Bitmap = if (Build.VERSION.SDK_INT >= 28) ImageDecoder.decodeBitmap(ImageDecoder.createSource(app.contentResolver, u)) { d, i, _ ->
            val k = most / max(i.size.width, i.size.height).toFloat()
            if (k < 1f) d.setTargetSize((i.size.width * k).roundToInt().coerceAtLeast(1), (i.size.height * k).roundToInt().coerceAtLeast(1))
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        } else {
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            app.contentResolver.openInputStream(u)!!.use { BitmapFactory.decodeStream(it, null, o) }
            o.inJustDecodeBounds = false
            o.inSampleSize = 1
            while (max(o.outWidth, o.outHeight) / (o.inSampleSize * 2) >= most) o.inSampleSize *= 2
            val raw = app.contentResolver.openInputStream(u)!!.use { BitmapFactory.decodeStream(it, null, o) }!!
            val turn = app.contentResolver.openInputStream(u)!!.use { runCatching { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) }.getOrDefault(1) }
            val k = minOf(1f, most / max(raw.width, raw.height).toFloat())
            Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, Matrix().apply {
                postScale(k, k)
                when (turn) { 2 -> postScale(-1f, 1f); 3 -> postRotate(180f); 4 -> postScale(1f, -1f); 5 -> { postRotate(90f); postScale(-1f, 1f) }; 6 -> postRotate(90f); 7 -> { postRotate(-90f); postScale(-1f, 1f) }; 8 -> postRotate(-90f) }
            }, true)
        }
        // (What's see-through is white, not black.)
        val flat = if (b.hasAlpha()) Bitmap.createBitmap(b.width, b.height, Bitmap.Config.ARGB_8888).also { android.graphics.Canvas(it).run { drawColor(-1); drawBitmap(b, 0f, 0f, null) } } else b
        fun jpg(x: Bitmap, q: Int) = ByteArrayOutputStream().also { x.compress(Bitmap.CompressFormat.JPEG, q, it) }.toByteArray()
        val k = 22f / max(flat.width, flat.height)
        val tiny = Bitmap.createScaledBitmap(flat, (flat.width * k).roundToInt().coerceAtLeast(1), (flat.height * k).roundToInt().coerceAtLeast(1), true)
        return Triple(flat, jpg(flat, 83), Base64.encodeToString(jpg(tiny, 50), Base64.NO_WRAP))
    }
}
