@file:JvmName("SharedUtil")

package com.nortch.app.util

import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

// What Nortch's lyrics finder (copied in by the build, see build.gradle.kts) needs around it.

fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")
fun httpGet(url: String, timeoutMs: Int = 10_000): String? = httpAsk(url, timeoutMs = timeoutMs)

/** One web request: with [json] it's a POST. The answer as text, null on any error. */
fun httpAsk(url: String, json: String? = null, headers: Map<String, String> = emptyMap(), timeoutMs: Int = 10_000): String? = try {
    val c = URL(url).openConnection() as HttpURLConnection
    c.connectTimeout = timeoutMs
    c.readTimeout = timeoutMs
    c.setRequestProperty("User-Agent", "Nortch-Android (https://github.com/dakshinraghuvaran-lgtm/nortch)")
    c.setRequestProperty("Accept", "application/json")
    headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
    try {
        if (json != null) {
            c.requestMethod = "POST"
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { it.write(json.toByteArray()) }
        }
        if (c.responseCode in 200..299) c.inputStream.bufferedReader().use { it.readText() } else null
    } finally {
        c.disconnect()
    }
} catch (_: Exception) {
    null
}
