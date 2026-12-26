package com.nortch.music

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import com.nortch.music.cloud.Cloud
import com.nortch.music.cloud.Files
import com.nortch.music.play.Deck
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        app = this
        Cloud.start(this)
        Files.start(this)
        Deck.start(this)
    }
}

lateinit var app: App
    private set

/** Work that goes on whatever screen is open. */
val work = CoroutineScope(SupervisorJob() + Dispatchers.Default + CoroutineExceptionHandler { _, e -> android.util.Log.w("NortchMusic", e) })
val main = Handler(Looper.getMainLooper())

/** Settings of this phone. */
object Prefs {
    private val box: SharedPreferences by lazy { app.getSharedPreferences("music", Context.MODE_PRIVATE) }
    /** Lyrics letters: auto | latin | native | both. */
    val letters by lazy { MutableStateFlow(box.getString("letters", "auto")!!) }
    /** Make big files smaller before they're sent. */
    val shrink by lazy { MutableStateFlow(box.getBoolean("shrink", true)) }
    /** Downloads wait for Wi-Fi. */
    val wifi by lazy { MutableStateFlow(box.getBoolean("wifi", false)) }
    val device by lazy { MutableStateFlow(box.getString("device", null) ?: android.os.Build.MODEL.orEmpty().ifEmpty { "Phone" }) }
    val sort by lazy { MutableStateFlow(box.getString("sort", "new")!!) }

    fun letters(v: String) { letters.value = v; put("letters", v) }
    fun shrink(v: Boolean) { shrink.value = v; box.edit().putBoolean("shrink", v).apply() }
    fun wifi(v: Boolean) { wifi.value = v; box.edit().putBoolean("wifi", v).apply() }
    fun device(v: String) { device.value = v; put("device", v) }
    fun sort(v: String) { sort.value = v; put("sort", v) }
    fun put(k: String, v: String?) = box.edit().putString(k, v).apply()
    fun get(k: String): String? = box.getString(k, null)
}

/** The short messages at the bottom. */
val toasts = MutableStateFlow<Pair<String, Long>?>(null)
fun say(text: String) { toasts.value = text to System.nanoTime() }
