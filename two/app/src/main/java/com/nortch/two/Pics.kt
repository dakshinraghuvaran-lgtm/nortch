package com.nortch.two

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.util.LruCache
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Photos and drawings. They live in Firestore itself (a document holds up to 1 MB), so the app
 * needs no other storage: a big one of at most 900 KB, and a little one that comes with the list.
 */
object Pics {
    /** [day]: when it was taken, if the photo knows. */
    class Ready(val big: ByteArray, val small: ByteArray, val ratio: Float, val day: String?)

    private const val MOST = 900_000
    private val dir by lazy { File(app.filesDir, "big").apply { mkdirs() } }
    private val memory = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 8 / 1024).toInt()) { override fun sizeOf(k: String, b: Bitmap) = b.byteCount / 1024 }

    @Suppress("DEPRECATION") private val webp = if (Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.WEBP
    private fun Bitmap.bytes(q: Int) = ByteArrayOutputStream().also { compress(webp, q, it) }.toByteArray()
    private fun fit(b: Bitmap, side: Int): Bitmap { val k = side.toFloat() / maxOf(b.width, b.height); return if (k >= 1) b else Bitmap.createScaledBitmap(b, (b.width * k).toInt().coerceAtLeast(1), (b.height * k).toInt().coerceAtLeast(1), true) }

    fun ready(b: Bitmap, day: String? = null): Ready {
        var side = 1800
        var q = 84
        var out = fit(b, side).bytes(q)
        while (out.size > MOST) { if (q > 66) q -= 9 else { side = side * 4 / 5; q = 78 }; out = fit(b, side).bytes(q) }
        var small = fit(b, 420).bytes(72)
        if (small.size > 60_000) small = fit(b, 320).bytes(55)
        return Ready(out, small, b.width.toFloat() / b.height, day)
    }
    /** A photo from the phone, the right way up. */
    suspend fun open(uri: Uri): Ready? = withContext(Dispatchers.IO) {
        runCatching {
            val cr = app.contentResolver
            val exif = runCatching { cr.openInputStream(uri)!!.use { ExifInterface(it) } }.getOrNull()
            val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            cr.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, size) }
            var k = 1
            while (maxOf(size.outWidth, size.outHeight) / (k * 2) >= 1800) k *= 2
            var b = cr.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = k }) } ?: return@runCatching null
            b = fit(b, 1800)
            val m = Matrix()
            when (exif?.getAttributeInt(ExifInterface.TAG_ORIENTATION, 1)) { 2 -> m.postScale(-1f, 1f); 3 -> m.postRotate(180f); 4 -> m.postScale(1f, -1f); 5 -> { m.postRotate(90f); m.postScale(-1f, 1f) }; 6 -> m.postRotate(90f); 7 -> { m.postRotate(270f); m.postScale(-1f, 1f) }; 8 -> m.postRotate(270f) }
            if (!m.isIdentity) b = Bitmap.createBitmap(b, 0, 0, b.width, b.height, m, true)
            // "2026:12:28 18:03:11"
            val day = (exif?.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL) ?: exif?.getAttribute(ExifInterface.TAG_DATETIME))?.take(10)?.replace(':', '-')?.takeIf { number(it) != null && it > "1980" && it <= today() }
            ready(b, day)
        }.onFailure { android.util.Log.w("OnlyUs", it) }.getOrNull()
    }

    fun keep(id: String, b: ByteArray) { runCatching { File(dir, id).writeBytes(b) } }
    fun drop(id: String) { File(dir, id).delete(); memory.remove(id); memory.remove("$id+") }
    fun forget() { work.launch(Dispatchers.IO) { dir.listFiles()?.forEach { it.delete() } }; memory.evictAll() }

    fun smallNow(id: String): Bitmap? = memory.get(id)
    suspend fun small(p: Pic): Bitmap? = memory.get(p.id) ?: withContext(Dispatchers.Default) { p.small?.let { BitmapFactory.decodeByteArray(it, 0, it.size) } }?.also { memory.put(p.id, it) }
    fun bigNow(id: String): Bitmap? = memory.get("$id+")
    suspend fun bytes(id: String): ByteArray? = withContext(Dispatchers.IO) { File(dir, id).takeIf { it.length() > 0 }?.readBytes() } ?: Us.big(id)?.also { b -> withContext(Dispatchers.IO) { keep(id, b); trim() } }
    suspend fun big(id: String): Bitmap? = memory.get("$id+") ?: bytes(id)?.let { b -> withContext(Dispatchers.Default) { BitmapFactory.decodeByteArray(b, 0, b.size) } }?.also { memory.put("$id+", it) }
    /** The phone keeps 300 MB of big ones; the oldest make room (they stay in the cloud). */
    private fun trim() { val f = dir.listFiles() ?: return; var n = f.sumOf { it.length() }; if (n > 300_000_000) f.sortedBy { it.lastModified() }.forEach { if (n > 240_000_000) { n -= it.length(); it.delete() } } }

    /** Into the phone's own gallery. */
    suspend fun save(id: String): Boolean = withContext(Dispatchers.IO) {
        val b = big(id) ?: return@withContext false
        runCatching {
            val v = android.content.ContentValues().apply {
                put(android.provider.MediaStore.Images.Media.DISPLAY_NAME, "Only Us $id.jpg"); put(android.provider.MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                if (Build.VERSION.SDK_INT >= 29) put(android.provider.MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Only Us")
            }
            val u = app.contentResolver.insert(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v)!!
            app.contentResolver.openOutputStream(u)!!.use { b.compress(Bitmap.CompressFormat.JPEG, 94, it) }
            true
        }.getOrDefault(false)
    }
}
