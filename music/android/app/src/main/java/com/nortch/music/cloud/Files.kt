@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.nortch.music.cloud

import android.app.Notification
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.net.toUri
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.exoplayer.offline.DownloadService
import androidx.media3.exoplayer.scheduler.Requirements
import com.nortch.music.Prefs
import com.nortch.music.R
import com.nortch.music.app
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import com.nortch.music.main
import com.nortch.music.say
import com.nortch.music.work
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/** Songs and covers: from the cloud, or from this phone when they're here already. */
object Files {
    /** The songs downloaded for offline. */
    private lateinit var kept: SimpleCache
    /** What was played lately: the oldest make room by themselves. */
    private lateinit var lately: SimpleCache
    lateinit var downloads: DownloadManager
        private set

    /** id → 1f when downloaded, less while it's on its way. */
    val saved = MutableStateFlow<Map<String, Float>>(emptyMap())
    private lateinit var covers: File

    fun start(c: Context) {
        covers = File(c.filesDir, "covers").apply { mkdirs() }
        val db = StandaloneDatabaseProvider(c)
        kept = SimpleCache(File(c.filesDir, "songs"), NoOpCacheEvictor(), db)
        lately = SimpleCache(File(c.cacheDir, "lately"), LeastRecentlyUsedCacheEvictor((c.cacheDir.usableSpace / 4).coerceIn(500L shl 20, 4L shl 30)), db)
        downloads = DownloadManager(c, db, kept, web(), Executors.newFixedThreadPool(3)).apply {
            maxParallelDownloads = 3
            // (Not Media3's own network check: it waits for Android to call the internet "tested", which some networks never get.)
            requirements = Requirements(0)
            addListener(object : DownloadManager.Listener {
                override fun onDownloadChanged(m: DownloadManager, d: Download, e: Exception?) { list(); watch() }
                override fun onDownloadRemoved(m: DownloadManager, d: Download) = list()
                override fun onInitialized(m: DownloadManager) = list()
            })
        }
        // Downloads stop without internet (or Wi-Fi, if asked) and go on by themselves after.
        work.launch(Dispatchers.Main) { combine(Cloud.online, Cloud.free, Prefs.wifi) { _, _, _ -> may() }.distinctUntilChanged().collect { if (it) goOn() else downloads.pauseDownloads() } }
        work.launch { combine(Cloud.state.map { it.shared }.distinctUntilChanged { a, b -> a === b }, Prefs.all, Cloud.free) { l, on, free -> l.takeIf { on && free }.orEmpty() }.collectLatest { if (it.isNotEmpty()) { kotlinx.coroutines.delay(20_000); keepAll(it) } } }
        NotificationManagerCompat.from(c).createNotificationChannel(NotificationChannelCompat.Builder("files", NotificationManagerCompat.IMPORTANCE_LOW).setName("Uploads and downloads").build())
    }

    fun songUri(id: String): Uri = "nm://song/$id".toUri()
    /** Where a song plays from: the cloud, or its own file when the very same one is on this phone. */
    fun uriOf(s: Song): Uri = if (s.here.isNotEmpty()) s.here.toUri() else Cloud.now.copies[s.id]?.takeIf { s.bytes > 0 && it.bytes == s.bytes }?.here?.toUri() ?: songUri(s.id)
    /** It plays without internet: downloaded, played lately, or a file of this phone. */
    fun plays(id: String): Boolean = Cloud.now.song[id]?.here?.isNotEmpty() == true || id in Cloud.now.copies || whole(songUri(id))

    /** The file server: "nm://song/<id>" becomes its address, with who's asking. */
    private fun web(): DataSource.Factory = ResolvingDataSource.Factory(DefaultHttpDataSource.Factory().setConnectTimeoutMs(15_000).setReadTimeoutMs(20_000)) { spec: DataSpec ->
        val song = Cloud.now.song[spec.uri.lastPathSegment] ?: throw IOException("this song isn't in the cloud any more")
        val key = try { Cloud.token() } catch (e: Exception) { throw IOException("sign-in", e) }
        spec.buildUpon().setUri("${Cloud.files}/${song.file}").setHttpRequestHeaders(mapOf("Authorization" to "Bearer $key")).build()
    }

    /** For the player: downloaded, else played lately, else the cloud (and kept for a while). */
    fun source(): DataSource.Factory {
        val near = CacheDataSource.Factory().setCache(lately).setUpstreamDataSourceFactory(web()).setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        val cloud = CacheDataSource.Factory().setCache(kept).setCacheWriteDataSinkFactory(null).setUpstreamDataSourceFactory(near).setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        // (A song that's only on this phone has an address of the phone's.)
        return DefaultDataSource.Factory(app, cloud)
    }

    /** Is all of this song on the phone? */
    fun whole(uri: Uri): Boolean {
        if (uri.scheme != "nm") return true
        val id = uri.lastPathSegment ?: return false
        return (saved.value[id] ?: 0f) >= 1f || runCatching { androidx.media3.datasource.cache.ContentMetadata.getContentLength(lately.getContentMetadata(id)).let { it > 0 && lately.isCached(id, 0, it) } }.getOrDefault(false)
    }

    private var ahead: kotlinx.coroutines.Job? = null
    @Volatile private var writing: androidx.media3.datasource.cache.CacheWriter? = null
    /** The songs that come next are brought here before anyone asks, so "next" plays at once. */
    fun ahead(ids: List<String>) {
        ahead?.cancel()
        writing?.cancel()
        if (ids.isEmpty() || !may()) return
        ahead = work.launch(Dispatchers.IO) {
            kotlinx.coroutines.delay(6000)
            ids.forEach { id ->
                val s = Cloud.now.song[id] ?: return@forEach
                if ((saved.value[id] ?: 0f) >= 1f || uriOf(s).scheme != "nm") return@forEach
                // (What's here already isn't fetched again.)
                val w = androidx.media3.datasource.cache.CacheWriter(CacheDataSource.Factory().setCache(lately).setUpstreamDataSourceFactory(web()).createDataSource(), DataSpec.Builder().setUri(songUri(id)).setKey(id).build(), null, null)
                writing = w
                if (isActive) runCatching { w.cache() }
                s.cover?.let { runCatching { coverFile(it) } }
            }
        }
    }

    private var warming: kotlinx.coroutines.Job? = null
    /** All covers come to the phone once, so no list ever waits for one. */
    fun warm(songs: List<Song>) {
        if (warming?.isActive == true || !may()) return
        warming = work.launch(Dispatchers.IO) { songs.mapNotNull { s -> s.cover.takeIf { s.here.isEmpty() } }.distinct().forEach { p -> if (!File(covers, p.replace('/', '_')).exists()) runCatching { coverFile(p) }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it; kotlinx.coroutines.delay(1500) } } }
    }

    /* ---------------- downloads ---------------- */

    private val listing = Executors.newSingleThreadExecutor()
    private fun list() = listing.execute {
        val all = HashMap<String, Float>()
        runCatching {
            downloads.downloadIndex.getDownloads().use { while (it.moveToNext()) it.download.run { all[request.id] = if (state == Download.STATE_COMPLETED) 1f else (percentDownloaded.coerceIn(0f, 99f) / 100f) } }
            downloads.currentDownloads.forEach { if (it.state != Download.STATE_COMPLETED && it.state != Download.STATE_REMOVING) all[it.request.id] = it.percentDownloaded.coerceIn(0f, 99f) / 100f }
        }
        if (all != saved.value) saved.value = all
    }
    private val again = Runnable { list(); watch() }
    private fun watch() {
        main.removeCallbacks(again)
        if (downloads.currentDownloads.isNotEmpty()) main.postDelayed(again, 1000)
    }

    fun download(songs: List<Song>) {
        val new = songs.filter { (saved.value[it.id] ?: 0f) < 1f && it.here.isEmpty() }
        if (new.isEmpty()) return say("Already on this phone.")
        // Added straight to the list; the service keeps it going with the app closed.
        new.forEach { downloads.addDownload(DownloadRequest.Builder(it.id, songUri(it.id)).setCustomCacheKey(it.id).build()) }
        if (may()) { downloads.resumeDownloads(); runCatching { DownloadService.startForeground(app, SaveService::class.java) } }
        say(if (!Cloud.online.value) "They download when there's internet." else if (!may()) "They download once you're on Wi-Fi. (Settings: mobile data too.)" else if (new.size == 1) "Downloading ${new[0].title}." else "Downloading ${new.size} songs.")
        work.launch { new.forEach { s -> s.cover?.let { runCatching { coverFile(it) } } } }
        // The words too, to have them without internet.
        com.nortch.music.words.Lyrics.fetch(new)
    }
    private fun may() = Cloud.online.value && (Cloud.free.value || !Prefs.wifi.value)
    /** Every song of the cloud stays on this phone (Settings): the ones that are missing, while there's room. On Wi-Fi. */
    fun keepAll(all: List<Song>) {
        if (!Prefs.all.value || !Cloud.free.value || !Cloud.online.value) return
        listing.execute {
            val have = HashSet<String>()
            if (runCatching { downloads.downloadIndex.getDownloads().use { while (it.moveToNext()) have += it.download.request.id } }.isFailure) return@execute
            var room = app.filesDir.usableSpace - (700L shl 20)
            val new = all.filter { s -> s.id !in have && s.here.isEmpty() && uriOf(s).scheme == "nm" && (room - s.bytes > 0).also { if (it) room -= s.bytes } }
            if (new.isEmpty()) return@execute
            main.post {
                new.forEach { downloads.addDownload(DownloadRequest.Builder(it.id, songUri(it.id)).setCustomCacheKey(it.id).build()) }
                downloads.resumeDownloads()
                runCatching { DownloadService.startForeground(app, SaveService::class.java) }
                com.nortch.music.words.Lyrics.fetch(new)
            }
        }
    }
    private var going: kotlinx.coroutines.Job? = null
    /** Called when the app opens: what wasn't finished goes on (Media3 waits for this after a restart), and what failed gets another try. */
    fun goOn() {
        if (going?.isActive == true) return
        going = work.launch(Dispatchers.Main) {
            // (A download needs its song's address, so the list has to be here first.)
            Cloud.state.first { it.songs.isNotEmpty() }
            saved.value.let { h -> com.nortch.music.words.Lyrics.fetch(Cloud.now.songs.filter { (h[it.id] ?: 0f) >= 1f }) }
            val left = withContext(Dispatchers.IO) { runCatching { downloads.downloadIndex.getDownloads().use { c -> buildList { while (c.moveToNext()) c.download.let { if (it.state != Download.STATE_COMPLETED && it.state != Download.STATE_REMOVING && it.request.id in Cloud.now.song) add(it) } } } }.getOrDefault(emptyList()) }
            if (left.isEmpty() || !may()) return@launch
            left.filter { it.state == Download.STATE_FAILED }.forEach { downloads.addDownload(it.request) }
            downloads.resumeDownloads()
            runCatching { DownloadService.startForeground(app, SaveService::class.java) }
            watch()
        }
    }
    fun forget(ids: List<String>) = ids.forEach { downloads.removeDownload(it) }
    fun onlyWifi(on: Boolean) = Prefs.wifi(on)
    fun keptBytes() = kept.cacheSpace
    fun latelyBytes() = lately.cacheSpace
    fun clearLately() = lately.keys.toList().forEach { runCatching { lately.removeResource(it) } }

    /* ---------------- the file server ---------------- */

    class Refused(val status: Int) : IOException("file server: $status")

    /** Waits: not for the screen's thread. */
    fun ask(method: String, path: String, body: InputStream? = null, length: Long = 0, type: String = "", onPart: (Float) -> Unit = {}): ByteArray {
        val c = URL("${Cloud.files}/$path").openConnection() as HttpURLConnection
        try {
            c.requestMethod = method
            c.connectTimeout = 15_000
            c.readTimeout = 60_000
            c.setRequestProperty("Authorization", "Bearer ${Cloud.token()}")
            if (body != null) {
                c.doOutput = true
                c.setRequestProperty("Content-Type", type)
                c.setFixedLengthStreamingMode(length)
                c.outputStream.use { out ->
                    val b = ByteArray(64 * 1024)
                    var sent = 0L
                    while (true) {
                        val n = body.read(b)
                        if (n < 0) break
                        out.write(b, 0, n)
                        sent += n
                        onPart(sent / length.toFloat())
                    }
                }
            }
            if (c.responseCode != 200) throw Refused(c.responseCode)
            return c.inputStream.use { it.readBytes() }
        } finally {
            c.disconnect()
        }
    }

    /* ---------------- covers ---------------- */

    private val busy = Semaphore(4)
    private val locks = ConcurrentHashMap<String, Mutex>()

    /** A cover's name comes from what's in it, so one that's here never changes. */
    private suspend fun coverFile(path: String): File = withContext(Dispatchers.IO) {
        val f = File(covers, path.replace('/', '_'))
        if (!f.exists() && path.startsWith("$HERE/")) throw java.io.FileNotFoundException(path)
        if (!f.exists()) locks.getOrPut(path) { Mutex() }.withLock {
            if (!f.exists()) busy.withPermit {
                val part = File(covers, f.name + ".part")
                part.writeBytes(ask("GET", path))
                part.renameTo(f)
            }
        }
        f
    }

    // The covers of the songs on this phone: they come from the songs themselves ([Phone]).
    fun heres(): Set<String> = covers.list()?.filterTo(HashSet()) { it.startsWith("${HERE}_") }.orEmpty()
    fun keep(path: String, b: Bitmap) { val f = File(covers, path.replace('/', '_')); val part = File(covers, f.name + ".part"); part.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 86, it) }; part.renameTo(f) }
    /** A photo that's about to be sent: it's here already. */
    fun put(path: String, b: ByteArray) { val f = File(covers, path.replace('/', '_')); val part = File(covers, f.name + ".part"); part.writeBytes(b); part.renameTo(f) }
    fun has(path: String) = path.isNotEmpty() && File(covers, path.replace('/', '_')).exists()
    fun bytes(path: String): ByteArray = File(covers, path.replace('/', '_')).readBytes()
    /** Fetched if it isn't here. */
    suspend fun fileOf(path: String): File = coverFile(path)
    /** The ones no song has any more. */
    fun sweep(used: Set<String>) { val names = used.mapTo(HashSet()) { it.replace('/', '_') }; covers.listFiles { f -> f.name.startsWith("${HERE}_") && f.name !in names }?.forEach { it.delete() } }

    private val memory = object : LruCache<String, ImageBitmap>((Runtime.getRuntime().maxMemory() / 5).toInt()) {
        override fun sizeOf(key: String, v: ImageBitmap) = v.width * v.height * if (key[0] == 'S') 2 else 4
    }
    private fun key(path: String, f: Fine) = f.name.substring(0, 1) + path
    fun coverNow(path: String?, f: Fine): ImageBitmap? = path?.let { memory[key(it, f)] }
    /** How fine a cover has to be, to be [px] wide. */
    fun fine(px: Int) = if (px <= 180) Fine.Small else if (px <= 340) Fine.Middle else Fine.Big

    /** (Never more than a few at once: while a list flies by, the phone needs the rest of itself for drawing.) */
    private val reading = Dispatchers.IO.limitedParallelism((Runtime.getRuntime().availableProcessors() / 2).coerceIn(2, 4))
    suspend fun cover(path: String, f: Fine): ImageBitmap? = coverNow(path, f) ?: runCatching { coverFile(path) }.getOrNull()?.let { file ->
        withContext(reading) { coverNow(path, f) ?: bitmap(file, f, f != Fine.Small)?.asImageBitmap()?.also { memory.put(key(path, f), it) } }
    }
    // The bigger ones go straight to where the screen is drawn from (Android 9 on), so showing one costs nothing.
    private val straight = Build.VERSION.SDK_INT >= 28 && Build.FINGERPRINT != "robolectric"
    private fun bitmap(f: File, k: Fine, show: Boolean): Bitmap? {
        fun read(c: Bitmap.Config) = runCatching { BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = when (k) { Fine.Small -> 3; Fine.Middle -> 2; Fine.Big -> 1 }; inPreferredConfig = c }) }.getOrNull()
        if (show && straight) read(Bitmap.Config.HARDWARE)?.let { return it }
        return read(if (k == Fine.Small) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888)?.also { it.prepareToDraw() } ?: null.also { f.delete() }
    }
    /** One whose dots can be read, for pictures made from it. */
    suspend fun coverBitmap(path: String): Bitmap? = coverFile(path).let { withContext(Dispatchers.IO) { bitmap(it, Fine.Big, false) } }
    /** The app isn't seen anymore: half of them can go. (All, if the phone is short of memory.) */
    fun trim(all: Boolean) = if (all) memory.evictAll() else memory.trimToSize(memory.maxSize() / 2)
}

/** How fine a cover is: 200 px for lists, 300 px for tiles, 600 px for the player. */
enum class Fine { Small, Middle, Big }

/** Keeps downloads going with the app closed. */
class SaveService : DownloadService(71, 1000L, "files", R.string.files, 0) {
    override fun getDownloadManager() = Files.downloads
    override fun getScheduler() = null
    override fun getForegroundNotification(d: MutableList<Download>, notMet: Int): Notification {
        val left = d.count { it.state != Download.STATE_REMOVING }
        val part = d.map { it.percentDownloaded.coerceAtLeast(0f) }.average().let { if (it.isNaN()) 0 else it.toInt() }
        return NotificationCompat.Builder(this, "files").setSmallIcon(R.drawable.ic_note).setOngoing(true).setSilent(true)
            .setContentTitle(if (notMet != 0) "Waiting for internet" else if (left == 1) "Downloading a song" else "Downloading $left songs")
            .setProgress(100, part, notMet != 0 || left == 0).build()
    }
}
