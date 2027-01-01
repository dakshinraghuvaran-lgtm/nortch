@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.nortch.music.cloud

import android.app.Service
import android.content.ClipData
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.compose.runtime.Immutable
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import com.nortch.music.Prefs
import com.nortch.music.R
import com.nortch.music.app
import com.nortch.music.say
import com.nortch.music.words.Want
import com.nortch.music.words.already
import com.nortch.music.words.cleanTag
import com.nortch.music.words.finder
import com.nortch.music.words.fromFileName
import com.nortch.music.words.nameless
import com.nortch.music.words.properly
import com.nortch.music.work
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileNotFoundException
import java.security.DigestInputStream
import java.security.MessageDigest
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

enum class Step { Wait, Read, Shrink, Send, Done, Have, Bad }
@Immutable data class Up(val id: String, val uri: Uri, val name: String, val by: String = "", val step: Step = Step.Wait, val part: Float = 0f, val why: String = "",
    /** It's there already, under this name. */ val twin: String = "", /** To be added all the same. */ val sure: Boolean = false, /** Which song of the cloud it is now. */ val there: String = "")

/**
 * Songs from this phone into the cloud: reads their name, singer and cover, and sends them as they
 * are (or smaller, as AAC, when that's chosen). The same rules as the Windows app (upload.js).
 */
object Upload {
    val items = MutableStateFlow<List<Up>>(emptyList())
    val busy = MutableStateFlow(false)
    private val KINDS = mapOf("mp3" to "audio/mpeg", "m4a" to "audio/mp4", "mp4" to "audio/mp4", "aac" to "audio/aac", "ogg" to "audio/ogg", "opus" to "audio/ogg", "oga" to "audio/ogg", "flac" to "audio/flac", "wav" to "audio/wav")
    private const val AIM = 128_000 // what Transformer makes

    fun add(uris: List<Uri>) {
        if (uris.isEmpty()) return
        // (One that couldn't go up before gets another try.)
        items.update { l -> l.filter { it.step != Step.Done && it.step != Step.Have }.let { l1 -> val now = uris.toSet(); val rest = l1.filter { it.step != Step.Bad || it.uri !in now }; val on = rest.mapTo(HashSet()) { it.uri }; rest + uris.distinct().filter { it !in on }.map { Up(Cloud.newId(), it, nameOf(it)) } } }
        go()
    }
    /** All songs in a folder, and in the folders in it. */
    fun addFolder(tree: Uri) = work.launch(Dispatchers.IO) {
        val found = ArrayList<Uri>()
        fun walk(id: String, deep: Int) {
            app.contentResolver.query(DocumentsContract.buildChildDocumentsUriUsingTree(tree, id), arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_MIME_TYPE, DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use {
                while (it.moveToNext()) {
                    val mime = it.getString(1).orEmpty()
                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) { if (deep < 6) walk(it.getString(0), deep + 1) }
                    else if (mime.startsWith("audio/") || it.getString(2).orEmpty().substringAfterLast('.').lowercase() in KINDS) found += DocumentsContract.buildDocumentUriUsingTree(tree, it.getString(0))
                }
            }
        }
        runCatching { walk(DocumentsContract.getTreeDocumentId(tree), 0) }
        if (found.isEmpty()) say("No songs in that folder.") else withContext(Dispatchers.Main) { add(found) }
    }
    fun clear() = items.update { l -> l.filter { it.step !in setOf(Step.Done, Step.Have, Step.Bad) } }
    fun again() {
        items.update { l -> l.map { if (it.step == Step.Bad) it.copy(step = Step.Wait, part = 0f, why = "") else it } }
        go()
    }

    /** It looked like one that's there already, but it isn't. */
    fun anyway(id: String) {
        set(id) { it.copy(step = Step.Wait, part = 0f, twin = "", sure = true) }
        go()
    }

    private fun go() {
        val wait = items.value.filter { it.step == Step.Wait }.map { it.uri }
        if (wait.isEmpty()) return
        val plain = Intent(app, UploadService::class.java)
        // What another app shared may be read only as long as this app's page stays open. Passed on like
        // this, it lasts until the last song is up, however soon somebody leaves.
        val kept = Intent(plain).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).apply { clipData = ClipData.newRawUri("songs", wait[0]).also { c -> wait.drop(1).take(900).forEach { c.addItem(ClipData.Item(it)) } } }
        busy.value = true
        runCatching { ContextCompat.startForegroundService(app, kept) }.recoverCatching { ContextCompat.startForegroundService(app, plain) }
            // (Not from behind another app: it goes on the next time this one is open.)
            .onFailure { android.util.Log.w("NortchMusic", it); busy.value = false }
    }

    /* ---------------- by themselves ---------------- */

    /** Looked at already, while the app is open. */
    private val tried = HashSet<String>()
    /**
     * New on this phone, and somebody waits for them: songs a playlist still misses, and the ones that
     * were asked for. Or every new song, if that's what's wanted ([Prefs.auto]). Only for who brings the songs.
     */
    fun bySelf() { work.launch { look() } }
    @Synchronized private fun look() {
        val c = Cloud.now
        val how = Prefs.auto.value
        if (how == "off" || !c.loaded || !studio(c) || !Cloud.online.value || Prefs.wifi.value && !Cloud.free.value) return
        val not = Prefs.get("auto not").orEmpty().split(' ')
        val near = c.songs.filter { it.here.isNotEmpty() && it.id !in tried && it.id !in not }
        if (near.isEmpty()) return
        val out = if (how == "all") near.filter { it.at >= (Prefs.get("auto since")?.toLongOrNull() ?: Long.MAX_VALUE) }.toMutableSet() else HashSet()
        val find = finder(near)
        c.lists.filter { it.owner == c.me?.id }.forEach { l -> l.want.forEach { w -> find(Want.open(w).copy(ms = (l.secs[w] ?: 0) * 1000))?.let { out += it } } }
        // (In a playlist already, from this phone: everyone should hear it there.)
        val inside = c.lists.filter { it.owner == c.me?.id }.flatMapTo(HashSet()) { it.songs }
        near.filterTo(out) { it.id in inside }
        out += wanted(c).near.values.filter { it.id !in tried && it.id !in not }
        if (out.isEmpty()) return
        tried += out.map { it.id }
        com.nortch.music.main.post { add(out.map { it.here.toUri() }) }
    }

    private fun set(id: String, f: (Up) -> Up) = items.update { l -> l.map { if (it.id == id) f(it) else it } }

    /** Two at a time: one is made smaller while the other is sent. */
    suspend fun run() {
        if (items.value.none { it.step == Step.Wait }) { busy.value = false; return }
        busy.value = true
        val got = java.util.Collections.synchronizedSet(HashSet<String>())
        synchronized(new) { new.clear() }
        List(2) {
            work.launch(Dispatchers.IO) {
                while (true) {
                    val x = synchronized(this@Upload) { items.value.firstOrNull { it.step == Step.Wait }?.also { x -> set(x.id) { it.copy(step = Step.Read) } } } ?: break
                    try {
                        one(x, got)
                    } catch (e: Exception) {
                        android.util.Log.w("NortchMusic", e)
                        val why = when {
                            (e as? Files.Refused)?.status == 413 -> "Too big for the cloud."
                            !Cloud.online.value || e is java.net.SocketException || e is java.net.UnknownHostException -> "No internet. Try again later."
                            e is SecurityException || e is FileNotFoundException -> "The phone doesn't let the app read this file any more. Choose it again."
                            else -> "Couldn't be uploaded."
                        }
                        set(x.id) { it.copy(step = Step.Bad, why = why) }
                    }
                }
            }
        }.joinAll()
        Cloud.putAway()
        busy.value = false
        val n = items.value.count { it.step == Step.Done }
        val h = items.value.count { it.step == Step.Have }
        if (n + h > 0) say(listOf(if (n == 0) "" else if (n == 1) "The song is in your cloud." else "$n songs are in your cloud.", if (h == 0) "" else if (h == 1) (if (n == 0) "That song is there already." else "One was there already.") else "$h were there already.").filter { it.isNotEmpty() }.joinToString(" "))
    }

    private fun nameOf(u: Uri): String = runCatching {
        app.contentResolver.query(u, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
    }.getOrNull() ?: u.lastPathSegment?.substringAfterLast('/') ?: "Song"

    /** The ones that go up in this round: what's chosen twice is added once. */
    private val new = ArrayList<Song>()
    private suspend fun one(x: Up, got: MutableSet<String>) {
        val copy = File(app.cacheDir, "up_${x.id}")
        val small = File(app.cacheDir, "up_${x.id}.m4a")
        try {
            // A copy: read once, whatever the file is behind.
            val sha = MessageDigest.getInstance("SHA-256")
            DigestInputStream(app.contentResolver.openInputStream(x.uri) ?: throw FileNotFoundException(), sha).use { i -> copy.outputStream().use { i.copyTo(it, 128 * 1024) } }
            val hash = hex(sha.digest())
            // (What's already there isn't known in the first second after signing in.)
            while (!Cloud.now.loaded && Cloud.online.value) delay(200)
            val same = Cloud.now.shared.firstOrNull { it.hash == hash }
            if (!got.add(hash) || same != null) return set(x.id) { it.copy(step = Step.Have, there = same?.id.orEmpty()) }.also { became(x.uri, same?.id) }
            try {
                // (Not sent, as the song is there from another file: "Add anyway" may still send it.)
                if (!send(x, copy, small, hash)) got -= hash
            } catch (e: Exception) {
                got -= hash
                synchronized(new) { new.removeAll { it.id == x.id } }
                throw e
            }
        } finally {
            copy.delete()
            small.delete()
        }
    }

    /** false: that song is there already. */
    private suspend fun send(x: Up, copy: File, small: File, hash: String): Boolean {
        val r = MediaMetadataRetriever()
        val tag: (Int) -> String
        val picture: ByteArray?
        try {
            r.setDataSource(copy.path)
            val all = listOf(MediaMetadataRetriever.METADATA_KEY_TITLE, MediaMetadataRetriever.METADATA_KEY_ARTIST, MediaMetadataRetriever.METADATA_KEY_ALBUM, MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER, MediaMetadataRetriever.METADATA_KEY_YEAR, MediaMetadataRetriever.METADATA_KEY_DATE, MediaMetadataRetriever.METADATA_KEY_GENRE, MediaMetadataRetriever.METADATA_KEY_DURATION, MediaMetadataRetriever.METADATA_KEY_MIMETYPE).associateWith { r.extractMetadata(it).orEmpty() }
            tag = { all[it].orEmpty() }
            picture = r.embeddedPicture
        } catch (e: RuntimeException) {
            throw java.io.IOException("not a song", e)
        } finally {
            r.release()
        }
        val (name, who) = fromFileName(x.name, ::singer)
        val (called, sung) = properly(tag(MediaMetadataRetriever.METADATA_KEY_TITLE), tag(MediaMetadataRetriever.METADATA_KEY_ARTIST).replace("\u0000", ", "), ::singer)
        val title = (if (nameless(called)) name else called).take(300)
        val artist = sung.ifEmpty { who }.take(300)
        val ms = tag(MediaMetadataRetriever.METADATA_KEY_DURATION).toLongOrNull() ?: 0
        set(x.id) { it.copy(name = title, by = artist) }
        // (Another file of a song that's there, from another site or with another name: once is enough.)
        val s = Song(x.id, title, artist, ms = ms, hash = hash)
        val twin = synchronized(new) { (if (x.sure) null else already(s, Cloud.now.shared + new)).also { if (it == null) new += s } }
        if (twin != null) { set(x.id) { it.copy(step = Step.Have, twin = twin.title, there = twin.id) }; became(x.uri, twin.id); return false }

        val loud = runCatching { loudness(copy) }.getOrDefault(0f)
        var mime = KINDS[x.name.substringAfterLast('.').lowercase()] ?: tag(MediaMetadataRetriever.METADATA_KEY_MIMETYPE).ifEmpty { app.contentResolver.getType(x.uri) ?: "audio/mpeg" }
        var file = copy
        val rate = if (ms > 0) copy.length() * 8000 / ms else 0
        if ((Prefs.shrink.value && rate > AIM * 1.4) || copy.length() > 48_000_000) {
            set(x.id) { it.copy(step = Step.Shrink, part = 0f) }
            if (shrink(copy, small) { p -> set(x.id) { it.copy(part = p) } } && small.length() in 1 until copy.length()) { file = small; mime = "audio/mp4" }
        }
        if (file.length() > 50_000_000) throw Files.Refused(413)
        set(x.id) { it.copy(step = Step.Send, part = 0f) }
        val art = picture?.let { runCatching { cover(it) }.getOrNull() }
        val ext = when (mime) { "audio/mpeg" -> "mp3"; "audio/mp4" -> "m4a"; "audio/ogg" -> "ogg"; "audio/flac" -> "flac"; "audio/wav" -> "wav"; "audio/aac" -> "aac"; else -> "bin" }
        val path = "${Cloud.uid}/${x.id}.$ext"
        var told = 0L
        file.inputStream().use { Files.ask("PUT", path, it, file.length(), mime) { p -> val t = System.nanoTime(); if (t - told > 200_000_000) { told = t; set(x.id) { u -> u.copy(part = p) } } } }
        Cloud.addSong(x.id, mapOf(
            "t" to title, "a" to artist, "l" to cleanTag(tag(MediaMetadataRetriever.METADATA_KEY_ALBUM)).take(300),
            "k" to tag(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER).substringBefore('/').trim().toLongOrNull(),
            "y" to Regex("\\d{4}").find(tag(MediaMetadataRetriever.METADATA_KEY_YEAR).ifEmpty { tag(MediaMetadataRetriever.METADATA_KEY_DATE) })?.value?.toLong(),
            "g" to tag(MediaMetadataRetriever.METADATA_KEY_GENRE).take(60), "m" to ms, "f" to "${x.id}.$ext", "u" to mime, "b" to file.length(),
            "c" to art?.first, "o" to art?.second, "h" to hash, "v" to loud.takeIf { it < 0 }?.toDouble(),
        ))
        set(x.id) { it.copy(step = Step.Done, part = 1f, there = x.id) }
        became(x.uri, x.id)
        return true
    }

    /** A song of this phone is one of the cloud's now: in playlists that one takes its place, so everyone hears it there. */
    private fun became(from: Uri, to: String?) {
        val s = Cloud.now.songs.firstOrNull { it.here == from.toString() } ?: return
        if (to != null) com.nortch.music.main.post { Cloud.swap(s.id, to) }
        // (There, but under another name: it isn't tried again every time.)
        com.nortch.music.main.post { Prefs.put("auto not", (Prefs.get("auto not").orEmpty().split(' ').filter { it.isNotEmpty() && it != s.id } + s.id).takeLast(600).joinToString(" ")) }
    }

    /** Another picture for a song that's already there. */
    suspend fun newCover(s: com.nortch.music.cloud.Song, pic: Uri): Boolean = sendCover(pic)?.let { (path, color) -> Cloud.editCover(s, path, color) } != null
    /** Its address and its main color. */
    suspend fun sendCover(pic: Uri): Pair<String, String>? = withContext(Dispatchers.IO) {
        runCatching { cover(app.contentResolver.openInputStream(pic)!!.use { it.readBytes() }) }.onFailure { android.util.Log.w("NortchMusic", it) }.getOrNull()
    }

    /** To AAC in an m4a. False when this phone can't. */
    private suspend fun shrink(from: File, to: File, onPart: (Float) -> Unit): Boolean = withContext(Dispatchers.Main) {
        var t: Transformer? = null
        val watch = launch {
            val p = ProgressHolder()
            while (isActive) { delay(300); if (t?.getProgress(p) == Transformer.PROGRESS_STATE_AVAILABLE) onPart(p.progress / 100f) }
        }
        try {
            suspendCancellableCoroutine { done ->
                t = Transformer.Builder(app).setAudioMimeType(MimeTypes.AUDIO_AAC).addListener(object : Transformer.Listener {
                    override fun onCompleted(c: Composition, r: ExportResult) { if (done.isActive) done.resume(true) }
                    override fun onError(c: Composition, r: ExportResult, e: ExportException) { android.util.Log.w("NortchMusic", e); if (done.isActive) done.resume(false) }
                }).build().also { it.start(EditedMediaItem.Builder(MediaItem.fromUri(Uri.fromFile(from))).setRemoveVideo(true).build(), to.path) }
                done.invokeOnCancellation { com.nortch.music.main.post { t?.cancel() } }
            }
        } finally {
            watch.cancel()
        }
    }

    /** A cover: 600 px at most, sent once however many songs share it; and its main color. */
    private val sent = HashMap<String, String>()
    private fun cover(raw: ByteArray): Pair<String, String> {
        val (pic, color) = square(raw)
        val name = "c_${hex(MessageDigest.getInstance("SHA-256").digest(raw)).take(20)}.jpg"
        val have = Cloud.now.shared.firstOrNull { it.cover?.endsWith("/$name") == true }?.cover ?: synchronized(sent) { sent[name] }
        if (have != null) return have to color
        val jpg = ByteArrayOutputStream().also { pic.compress(Bitmap.CompressFormat.JPEG, 86, it) }.toByteArray()
        val path = "${Cloud.uid}/$name"
        Files.ask("PUT", path, jpg.inputStream(), jpg.size.toLong(), "image/jpeg")
        synchronized(sent) { sent[name] = path }
        return path to color
    }
    /** A cover the way it's kept: square, 600 px at most. And its main color. */
    internal fun square(raw: ByteArray): Pair<Bitmap, String> {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(raw, 0, raw.size, o)
        o.inJustDecodeBounds = false
        while (minOf(o.outWidth, o.outHeight) / (o.inSampleSize.coerceAtLeast(1) * 2) >= 600) o.inSampleSize = o.inSampleSize.coerceAtLeast(1) * 2
        val b = BitmapFactory.decodeByteArray(raw, 0, raw.size, o)
        val from = minOf(b.width, b.height)
        val square = Bitmap.createBitmap(b, (b.width - from) / 2, (b.height - from) / 2, from, from)
        val pic = if (from > 600) Bitmap.createScaledBitmap(square, 600, 600, true) else square
        return pic to mainColor(IntArray(pic.width * pic.height).also { pic.getPixels(it, 0, pic.width, 0, 0, pic.width, pic.height) })
    }

    /** The color a cover is remembered by: the strongest one, not grey, black or white. */
    private fun mainColor(px: IntArray): String {
        val bins = HashMap<Int, DoubleArray>()
        for (i in px.indices step 37) {
            val r = px[i] shr 16 and 255
            val g = px[i] shr 8 and 255
            val b = px[i] and 255
            val hi = maxOf(r, g, b)
            val w = 0.02 + (hi - minOf(r, g, b)) / 255.0 * (hi / 255.0)
            bins.getOrPut((r shr 5 shl 6) or (g shr 5 shl 3) or (b shr 5)) { DoubleArray(4) }.run { this[0] += r * w; this[1] += g * w; this[2] += b * w; this[3] += w }
        }
        val x = bins.values.maxByOrNull { it[3] } ?: return "#5a4a78"
        return "#" + (0..2).joinToString("") { "%02x".format(Math.round(x[it] / x[3]).toInt()) }
    }
}

/** Keeps uploads going with the app closed. */
class UploadService : Service() {
    /** One round after the other: songs that come while it's at it are part of the first, or have the next. */
    private val one = Mutex()
    override fun onBind(i: Intent?) = null
    private fun note(done: Int, all: Int) = NotificationCompat.Builder(this, "files").setSmallIcon(R.drawable.ic_note).setOngoing(true).setSilent(true)
        .setContentTitle("Uploading your songs").setContentText("$done of $all").setProgress(all, done, all == 0).build()

    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
        ServiceCompat.startForeground(this, 72, note(0, 0), if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0)
        work.launch {
            one.withLock {
                val tell = launch {
                    var last = -1
                    Upload.items.collect { l ->
                        val done = l.count { it.step >= Step.Done }
                        if (done != last) { last = done; getSystemService(android.app.NotificationManager::class.java).notify(72, note(done, l.size)) }
                        delay(500)
                    }
                }
                try { Upload.run() } finally { tell.cancel() }
            }
            withContext(Dispatchers.Main) { if (stopSelfResult(id)) ServiceCompat.stopForeground(this@UploadService, ServiceCompat.STOP_FOREGROUND_REMOVE) }
        }
        return START_NOT_STICKY
    }
}
