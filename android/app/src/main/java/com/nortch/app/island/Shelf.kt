package com.nortch.app.island

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import com.nortch.app.data.Apps
import com.nortch.app.data.Prefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Something kept on the island's shelf: a file, a photo, a link or some text. */
data class ShelfItem(val id: String, val kind: String, val name: String, val mime: String, val file: String, val text: String, val at: Long) {
    val isImage get() = mime.startsWith("image/")
    val isVideo get() = mime.startsWith("video/")
}

/**
 * The island's shelf, like on Windows: files, photos and text you share to Nortch
 * (from any app's Share button) stay here until you remove them. Kept inside
 * Nortch's own storage, so they still open if the original is deleted.
 */
object Shelf {
    const val MAX = 30
    val items = MutableStateFlow<List<ShelfItem>>(emptyList())
    private lateinit var dir: File

    fun init(context: Context) {
        dir = File(context.filesDir, "shelf").apply { mkdirs() }
        items.value = try {
            val a = JSONArray(Prefs.str("shelf", "[]"))
            (0 until a.length()).map { a.getJSONObject(it) }.map {
                ShelfItem(it.getString("id"), it.getString("kind"), it.optString("name"), it.optString("mime"), it.optString("file"), it.optString("text"), it.optLong("at"))
            }.filter { it.kind == "text" || File(dir, it.file).exists() }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun save() {
        Prefs.putStr("shelf", JSONArray(items.value.map {
            JSONObject().put("id", it.id).put("kind", it.kind).put("name", it.name).put("mime", it.mime).put("file", it.file).put("text", it.text).put("at", it.at)
        }).toString())
    }

    private fun add(item: ShelfItem) {
        val list = listOf(item) + items.value
        list.drop(MAX).forEach { old -> if (old.file.isNotEmpty()) File(dir, old.file).delete() }
        items.value = list.take(MAX)
        save()
    }

    fun addText(text: String) {
        val t = text.trim()
        if (t.isEmpty()) return
        val link = t.startsWith("http://") || t.startsWith("https://")
        add(ShelfItem(System.nanoTime().toString(36), if (link) "link" else "text", t.take(60), "text/plain", "", t.take(20_000), System.currentTimeMillis()))
    }

    /** Copies a shared file into the shelf (call off the main thread). */
    suspend fun addUri(context: Context, uri: Uri): Boolean = withContext(Dispatchers.IO) {
        try {
            val cr = context.contentResolver
            var name = "file"
            var size = -1L
            cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    c.getString(0)?.let { name = it }
                    if (!c.isNull(1)) size = c.getLong(1)
                }
            }
            if (size > 300L * 1024 * 1024) return@withContext false
            val mime = cr.getType(uri) ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase()) ?: "application/octet-stream"
            val id = System.nanoTime().toString(36)
            val safe = name.replace(Regex("[^A-Za-z0-9._ -]"), "_").takeLast(80).ifEmpty { "file" }
            val file = "$id-$safe"
            cr.openInputStream(uri)?.use { input -> File(dir, file).outputStream().use { input.copyTo(it) } } ?: return@withContext false
            withContext(Dispatchers.Main) { add(ShelfItem(id, if (mime.startsWith("image/")) "image" else "file", name, mime, file, "", System.currentTimeMillis())) }
            true
        } catch (_: Exception) {
            false
        }
    }

    fun remove(id: String) {
        items.value.firstOrNull { it.id == id }?.let { if (it.file.isNotEmpty()) File(dir, it.file).delete() }
        items.value = items.value.filter { it.id != id }
        save()
    }

    fun clear() {
        items.value.forEach { if (it.file.isNotEmpty()) File(dir, it.file).delete() }
        items.value = emptyList()
        save()
    }

    fun fileOf(item: ShelfItem): File = File(dir, item.file)

    fun uriOf(context: Context, item: ShelfItem): Uri = FileProvider.getUriForFile(context, "${context.packageName}.files", fileOf(item))

    fun open(context: Context, item: ShelfItem) {
        try {
            val i = when (item.kind) {
                "link" -> Intent(Intent.ACTION_VIEW, Uri.parse(item.text))
                "text" -> Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, item.text).let { Intent.createChooser(it, null) }
                else -> Intent(Intent.ACTION_VIEW).setDataAndType(uriOf(context, item), item.mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
            share(context, item)
        }
    }

    fun share(context: Context, item: ShelfItem) {
        try {
            val send = if (item.kind == "text" || item.kind == "link") Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, item.text)
            else Intent(Intent.ACTION_SEND).setType(item.mime).putExtra(Intent.EXTRA_STREAM, uriOf(context, item)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            context.startActivity(Intent.createChooser(send, "Share").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
        }
    }

    /** For dragging an item out of the island into another app. */
    fun clipOf(context: Context, item: ShelfItem): ClipData =
        if (item.kind == "text" || item.kind == "link") ClipData.newPlainText(item.name, item.text)
        else ClipData.newUri(context.contentResolver, item.name, uriOf(context, item))
}

data class Clip(val text: String, val at: Long)

/**
 * Clipboard history (20, newest first), like on Windows. Android only lets an app
 * read the clipboard while it's in front, so Nortch picks up what you copied each
 * time you open the island's clipboard (and from text shared to Nortch).
 */
object Clips {
    const val MAX = 20
    val items = MutableStateFlow<List<Clip>>(emptyList())

    fun init() {
        items.value = try {
            val a = JSONArray(Prefs.str("clips", "[]"))
            (0 until a.length()).map { a.getJSONObject(it) }.map { Clip(it.getString("t"), it.optLong("at")) }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun save() = Prefs.putStr("clips", JSONArray(items.value.map { JSONObject().put("t", it.text).put("at", it.at) }).toString())

    fun add(text: String) {
        val t = text.trim()
        if (t.isEmpty() || !Prefs.now.island.clipboard) return
        if (items.value.firstOrNull()?.text == t) return
        items.value = (listOf(Clip(t.take(10_000), System.currentTimeMillis())) + items.value.filter { it.text != t }).take(MAX)
        save()
    }

    /** Reads what's on the clipboard now (works while the island has focus). */
    fun capture(context: Context) {
        try {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val clip = cm.primaryClip ?: return
            if (clip.itemCount == 0) return
            val text = clip.getItemAt(0).coerceToText(context)?.toString() ?: return
            add(text)
        } catch (_: Exception) {
        }
    }

    fun remove(c: Clip) {
        items.value = items.value - c
        save()
    }

    fun clear() {
        items.value = emptyList()
        save()
    }
}

/**
 * Apps you used recently (from which app is in front — the island's accessibility
 * service sees only the app's name, nothing on its screen).
 */
object Recents {
    val pkgs = MutableStateFlow<List<String>>(emptyList())
    private val skip = HashSet<String>()

    fun init(context: Context) {
        pkgs.value = Prefs.str("recents").split(",").filter { it.isNotEmpty() }
        synchronized(skip) { skip += listOf(context.packageName, "android", "com.android.systemui") }
        // Home screens and keyboards aren't "apps you used" (looked up in the background).
        Thread {
            try {
                val more = context.packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0).map { it.activityInfo.packageName } +
                    (context.getSystemService(Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager).enabledInputMethodList.map { it.packageName }
                synchronized(skip) { skip += more }
            } catch (_: Exception) {
            }
        }.start()
    }

    fun opened(pkg: String) {
        if (synchronized(skip) { pkg in skip } || pkgs.value.firstOrNull() == pkg) return
        if (Apps.list.value.none { it.pkg == pkg }) return
        pkgs.value = (listOf(pkg) + pkgs.value.filter { it != pkg }).take(12)
        Prefs.putStr("recents", pkgs.value.joinToString(","))
    }
}
