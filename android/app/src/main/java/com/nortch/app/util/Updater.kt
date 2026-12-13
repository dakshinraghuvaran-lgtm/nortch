package com.nortch.app.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.nortch.app.BuildConfig
import com.nortch.app.CrashLog
import com.nortch.app.data.Prefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * One-tap updates: looks for a newer Android release of Nortch on GitHub, downloads
 * the APK and opens Android's installer. Only files from Nortch's own GitHub
 * releases are accepted.
 */
object Updater {
    private const val REPO = "dakshinraghuvaran-lgtm/nortch"
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    data class Release(val version: String, val url: String, val notes: String, val size: Long)

    val available = MutableStateFlow<Release?>(null)
    /** "" idle | "checking" | "latest" | "offline" | "downloading" | "ready" | "failed" */
    val status = MutableStateFlow("")
    val progress = MutableStateFlow(0f)

    fun newer(a: String, b: String): Boolean {
        val x = a.trimStart('v').split('.').map { it.toIntOrNull() ?: 0 }
        val y = b.trimStart('v').split('.').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(x.size, y.size)) {
            val p = x.getOrElse(i) { 0 }
            val q = y.getOrElse(i) { 0 }
            if (p != q) return p > q
        }
        return false
    }

    /** Checks at most once a day unless [force]. */
    fun check(force: Boolean = false) {
        if (!force) {
            if (!Prefs.now.checkUpdates) return
            if (System.currentTimeMillis() - Prefs.long("updateChecked") < 20 * 3_600_000L) return
        }
        status.value = "checking"
        io.launch {
            Prefs.putLong("updateChecked", System.currentTimeMillis())
            val body = httpGet("https://api.github.com/repos/$REPO/releases?per_page=15")
            if (body == null) {
                status.value = "offline"
                return@launch
            }
            try {
                val arr = JSONArray(body)
                for (i in 0 until arr.length()) {
                    val r = arr.getJSONObject(i)
                    val tag = r.optString("tag_name")
                    if (!tag.startsWith("android-v") || r.optBoolean("draft") || r.optBoolean("prerelease")) continue
                    val version = tag.removePrefix("android-v")
                    val assets = r.optJSONArray("assets") ?: continue
                    for (k in 0 until assets.length()) {
                        val a = assets.getJSONObject(k)
                        val url = a.optString("browser_download_url")
                        if (!url.endsWith(".apk") || !url.startsWith("https://github.com/$REPO/releases/download/")) continue
                        if (newer(version, BuildConfig.VERSION_NAME)) {
                            available.value = Release(version, url, r.optString("body").take(600), a.optLong("size"))
                            status.value = ""
                        } else status.value = "latest"
                        return@launch
                    }
                }
                status.value = "latest"
            } catch (e: Exception) {
                status.value = "offline"
            }
        }
    }

    fun install(context: Context) {
        val r = available.value ?: return
        val c = context.applicationContext
        if (Build.VERSION.SDK_INT >= 26 && !c.packageManager.canRequestPackageInstalls()) {
            Perms.start(c, Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${c.packageName}")))
            return
        }
        status.value = "downloading"
        progress.value = 0f
        io.launch {
            val dir = File(c.cacheDir, "updates").apply { mkdirs() }
            val file = File(dir, "nortch.apk")
            try {
                var url = r.url
                var conn: HttpURLConnection
                var hops = 0
                while (true) {
                    conn = URL(url).openConnection() as HttpURLConnection
                    conn.instanceFollowRedirects = false
                    conn.connectTimeout = 15000
                    conn.readTimeout = 30000
                    val code = conn.responseCode
                    if (code in 300..399 && hops < 5) {
                        url = conn.getHeaderField("Location") ?: break
                        conn.disconnect()
                        hops++
                        continue
                    }
                    break
                }
                val total = conn.contentLengthLong.takeIf { it > 0 } ?: r.size
                conn.inputStream.use { input ->
                    file.outputStream().use { out ->
                        val buf = ByteArray(64 * 1024)
                        var done = 0L
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            done += n
                            if (total > 0) progress.value = done / total.toFloat()
                        }
                    }
                }
                conn.disconnect()
                status.value = "ready"
                val uri = FileProvider.getUriForFile(c, "${c.packageName}.files", file)
                c.startActivity(
                    Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            } catch (e: Exception) {
                CrashLog.line("update: $e")
                status.value = "failed"
            }
        }
    }
}
