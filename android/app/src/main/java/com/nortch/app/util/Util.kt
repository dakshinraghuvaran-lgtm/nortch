package com.nortch.app.util

import android.Manifest
import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.text.TextUtils
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.ui.graphics.Color
import com.nortch.app.island.IslandService
import com.nortch.app.media.NotifListener
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

fun parseColor(hex: String, fallback: Color = Color(0xFF1C1C1E)): Color = try {
    Color(android.graphics.Color.parseColor(if (hex.startsWith("#")) hex else "#$hex"))
} catch (_: Exception) {
    fallback
}

fun Color.toHex(): String {
    val argb = (red * 255).toInt() shl 16 or ((green * 255).toInt() shl 8) or (blue * 255).toInt()
    return String.format("#%06X", argb and 0xFFFFFF)
}

/** 3:07 */
fun formatTime(ms: Long): String {
    val s = (ms.coerceAtLeast(0) / 1000).toInt()
    return if (s >= 3600) String.format("%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60) else String.format("%d:%02d", s / 60, s % 60)
}

fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")

/** GET a URL as text (null on any error or after ~10 s). Call off the main thread. */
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
        if (c.responseCode in 200..299) c.inputStream.bufferedReader().use { it.readText() }
        else null.also { android.util.Log.i("Nortch", "web: ${URL(url).host} answered ${c.responseCode}") }
    } finally {
        c.disconnect()
    }
} catch (e: Exception) {
    // (Only the site and what went wrong: not what was asked.)
    try {
        android.util.Log.i("Nortch", "web: ${URL(url).host}: ${e.javaClass.simpleName}")
    } catch (_: Exception) {
    }
    null
}

object Haptics {
    fun tick(view: View?) {
        view?.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    }

    fun press(view: View?) {
        view?.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
    }

    fun buzz(context: Context, ms: Long = 18) {
        try {
            val v = if (Build.VERSION.SDK_INT >= 31) (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
            else @Suppress("DEPRECATION") (context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator)
            if (Build.VERSION.SDK_INT >= 26) v.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE))
            else @Suppress("DEPRECATION") v.vibrate(ms)
        } catch (_: Exception) {
        }
    }
}

/** What Nortch has been allowed to do, and the screens to allow the rest. */
object Perms {
    fun notificationAccess(c: Context): Boolean {
        val flat = Settings.Secure.getString(c.contentResolver, "enabled_notification_listeners") ?: return false
        val me = ComponentName(c, NotifListener::class.java).flattenToString()
        return flat.split(":").any { it == me || ComponentName.unflattenFromString(it)?.packageName == c.packageName }
    }

    fun accessibility(c: Context): Boolean {
        val on = Settings.Secure.getInt(c.contentResolver, Settings.Secure.ACCESSIBILITY_ENABLED, 0) == 1
        if (!on) return false
        val list = Settings.Secure.getString(c.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        val me = ComponentName(c, IslandService::class.java)
        val splitter = TextUtils.SimpleStringSplitter(':')
        splitter.setString(list)
        while (splitter.hasNext()) {
            val cn = ComponentName.unflattenFromString(splitter.next())
            if (cn == me) return true
        }
        return false
    }

    fun has(c: Context, perm: String) = c.checkSelfPermission(perm) == PackageManager.PERMISSION_GRANTED

    fun audioFiles(c: Context) = has(c, if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE)
    fun images(c: Context) = has(c, if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES else Manifest.permission.READ_EXTERNAL_STORAGE)
    fun mic(c: Context) = has(c, Manifest.permission.RECORD_AUDIO)

    fun isDefaultHome(c: Context): Boolean {
        val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val r = c.packageManager.resolveActivity(i, PackageManager.MATCH_DEFAULT_ONLY)
        return r?.activityInfo?.packageName == c.packageName
    }

    fun overlay(c: Context): Boolean = try {
        Settings.canDrawOverlays(c)
    } catch (_: Throwable) {
        false
    }
    fun openOverlay(c: Context) = start(c, Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${c.packageName}")))

    fun batteryFree(c: Context): Boolean = try {
        (c.getSystemService(Context.POWER_SERVICE) as android.os.PowerManager).isIgnoringBatteryOptimizations(c.packageName)
    } catch (_: Throwable) {
        false
    }
    @android.annotation.SuppressLint("BatteryLife")
    fun openBattery(c: Context) = start(c, Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${c.packageName}")))

    fun usage(c: Context): Boolean = try {
        val ops = c.getSystemService(Context.APP_OPS_SERVICE) as android.app.AppOpsManager
        @Suppress("DEPRECATION")
        val mode = if (Build.VERSION.SDK_INT >= 29) ops.unsafeCheckOpNoThrow(android.app.AppOpsManager.OPSTR_GET_USAGE_STATS, android.os.Process.myUid(), c.packageName)
        else ops.checkOpNoThrow(android.app.AppOpsManager.OPSTR_GET_USAGE_STATS, android.os.Process.myUid(), c.packageName)
        mode == android.app.AppOpsManager.MODE_ALLOWED
    } catch (_: Throwable) {
        false
    }
    fun openUsage(c: Context) = start(c, Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))

    fun openNotificationAccess(c: Context) = start(c, Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
    fun openAccessibility(c: Context) = start(c, Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
    fun openAppSettings(c: Context) = start(c, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${c.packageName}")))

    fun homeIntent(c: Context): Intent =
        if (Build.VERSION.SDK_INT >= 29) {
            val rm = c.getSystemService(RoleManager::class.java)
            if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_HOME)) rm.createRequestRoleIntent(RoleManager.ROLE_HOME)
            else Intent(Settings.ACTION_HOME_SETTINGS)
        } else Intent(Settings.ACTION_HOME_SETTINGS)

    fun start(c: Context, i: Intent) {
        try {
            c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
            try {
                c.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (_: Exception) {
            }
        }
    }
}

/** Opens Android screens and pages. */
object Open {
    fun url(c: Context, url: String) = Perms.start(c, Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    fun webSearch(c: Context, q: String) {
        try {
            c.startActivity(Intent(Intent.ACTION_WEB_SEARCH).putExtra("query", q).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
            url(c, "https://www.google.com/search?q=${enc(q)}")
        }
    }

    fun setting(c: Context, action: String) = Perms.start(c, Intent(action))
    fun wallpaper(c: Context) = Perms.start(c, Intent.createChooser(Intent(Intent.ACTION_SET_WALLPAPER), "Wallpaper"))
}
