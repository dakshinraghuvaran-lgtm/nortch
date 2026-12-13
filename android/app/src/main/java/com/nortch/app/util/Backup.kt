package com.nortch.app.util

import android.content.Context
import android.net.Uri
import com.nortch.app.BuildConfig
import com.nortch.app.data.Apps
import com.nortch.app.data.Prefs
import org.json.JSONObject

/**
 * Backup & restore: your whole Nortch set-up (dock, home screen, widgets, notes,
 * to-dos, favourites, lyrics timing…) as one small file you keep.
 */
object Backup {
    fun write(context: Context, uri: Uri): Boolean = try {
        val o = JSONObject()
            .put("app", "nortch-android")
            .put("version", BuildConfig.VERSION_NAME)
            .put("savedAt", System.currentTimeMillis())
            .put("settings", Prefs.now.toJson())
            .put("extras", JSONObject(Prefs.extras() as Map<*, *>))
        context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(o.toString(2).toByteArray()) }
        true
    } catch (_: Exception) {
        false
    }

    fun read(context: Context, uri: Uri): Boolean {
        return try {
            val text = context.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() } ?: return false
            val o = JSONObject(text)
            if (o.optString("app") != "nortch-android") return false
            Prefs.replaceAll(o.getJSONObject("settings").toString())
            o.optJSONObject("extras")?.let { e -> e.keys().forEach { k -> Prefs.putStr(k, e.optString(k)) } }
            Apps.clearAllIcons()
            true
        } catch (_: Exception) {
            false
        }
    }
}
