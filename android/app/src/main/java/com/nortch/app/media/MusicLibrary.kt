package com.nortch.app.media

import android.content.ContentUris
import android.content.Context
import android.database.ContentObserver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.nortch.app.util.Perms
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class Song(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String,
    val albumId: Long,
    val durationMs: Long,
    val uri: Uri,
    val added: Long,
)

/** The music files on the phone (from Android's media library), with their album covers. */
object MusicLibrary {
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val state = MutableStateFlow<List<Song>>(emptyList())
    val songs: StateFlow<List<Song>> = state
    val loaded = MutableStateFlow(false)
    private var byId: Map<Long, Song> = emptyMap()
    private val thumbs = LruCache<String, ImageBitmap>(4 * 1024 * 1024)

    /** Android is short of memory: the covers are read again when they're needed. */
    fun trim() = thumbs.evictAll()
    private var watching = false

    fun get(id: Long): Song? = byId[id]

    fun load(context: Context) {
        val c = context.applicationContext
        if (!Perms.audioFiles(c)) return
        if (!watching) {
            watching = true
            c.contentResolver.registerContentObserver(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, true, object : ContentObserver(Handler(Looper.getMainLooper())) {
                // A media scan reports every file it touches: wait for it to settle, then load once.
                override fun onChange(selfChange: Boolean) = loadSoon(c)
            })
        }
        loadJob?.cancel()
        loadJob = io.launch {
            val list = ArrayList<Song>()
            val proj = arrayOf(
                MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST, MediaStore.Audio.Media.ALBUM,
                MediaStore.Audio.Media.ALBUM_ID, MediaStore.Audio.Media.DURATION, MediaStore.Audio.Media.DATE_ADDED,
            )
            try {
                c.contentResolver.query(
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, proj,
                    "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND ${MediaStore.Audio.Media.DURATION} >= 30000", null,
                    "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC",
                )?.use { cur ->
                    val iId = cur.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                    val iT = cur.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                    val iAr = cur.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                    val iAl = cur.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                    val iAlId = cur.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
                    val iD = cur.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                    val iAdd = cur.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
                    while (cur.moveToNext()) {
                        val id = cur.getLong(iId)
                        val artist = cur.getString(iAr).orEmpty().let { if (it == "<unknown>") "" else it }
                        list += Song(
                            id, cur.getString(iT).orEmpty().ifEmpty { "Unknown" }, artist, cur.getString(iAl).orEmpty(), cur.getLong(iAlId),
                            cur.getLong(iD), ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id), cur.getLong(iAdd),
                        )
                    }
                }
            } catch (_: Exception) {
            }
            // Nothing new (a scan that changed nothing we show): don't wake everything that watches the list.
            if (list != state.value) {
                byId = list.associateBy { it.id }
                state.value = list
            }
            loaded.value = true
        }
    }

    private var loadJob: kotlinx.coroutines.Job? = null
    private val later = Handler(Looper.getMainLooper())
    private var laterRun: Runnable? = null

    private fun loadSoon(c: Context) {
        laterRun?.let { later.removeCallbacks(it) }
        val r = Runnable {
            laterRun = null
            load(c)
        }
        laterRun = r
        later.postDelayed(r, 2000)
    }

    /** The album cover (full size up to [size] px), or null. Call off the main thread. */
    fun artBitmap(context: Context, song: Song, size: Int): Bitmap? = try {
        if (Build.VERSION.SDK_INT >= 29) context.contentResolver.loadThumbnail(song.uri, Size(size, size), null)
        else {
            val art = ContentUris.withAppendedId(Uri.parse("content://media/external/audio/albumart"), song.albumId)
            context.contentResolver.openInputStream(art)?.use { BitmapFactory.decodeStream(it) }?.let { MediaHub.scaled(it, size) }
        }
    } catch (_: Throwable) {
        null
    }

    /** A small cover for lists (cached). */
    suspend fun thumb(context: Context, song: Song, size: Int): ImageBitmap? {
        val key = "${song.albumId}:$size"
        thumbs.get(key)?.let { return it }
        return withContext(Dispatchers.IO) {
            artBitmap(context, song, size)?.let { MediaHub.scaled(it, size) }?.asImageBitmap()?.also { thumbs.put(key, it) }
        }
    }

    fun cachedThumb(song: Song, size: Int): ImageBitmap? = thumbs.get("${song.albumId}:$size")
}
