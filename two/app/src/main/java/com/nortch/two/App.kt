package com.nortch.two

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        app = this
        if (android.os.Build.FINGERPRINT == "robolectric") return
        Us.start(this)
        News.start(this)
    }
}

lateinit var app: App
    internal set

/** Work that goes on whatever screen is open. */
val work = CoroutineScope(SupervisorJob() + Dispatchers.Default + CoroutineExceptionHandler { _, e -> android.util.Log.w("OnlyUs", e) })
val main = Handler(Looper.getMainLooper())

/** A few words at the bottom of the screen. */
class Said(val text: String, val n: Long = System.nanoTime())
val saying = MutableStateFlow<Said?>(null)
fun say(text: String) { saying.value = Said(text) }

/** Settings of this phone. */
object Prefs {
    val box: SharedPreferences by lazy { app.getSharedPreferences("us", Context.MODE_PRIVATE) }
    fun get(k: String): String? = box.getString(k, null)
    fun put(k: String, v: String?) = box.edit().run { if (v == null) remove(k) else putString(k, v) }.apply()
    /** The phone's own lock before the app opens. */
    val lock by lazy { MutableStateFlow(box.getBoolean("lock", false)) }
    fun lock(on: Boolean) { lock.value = on; box.edit().putBoolean("lock", on).apply() }
    /** "" (like the phone), "light" or "dark". */
    val look by lazy { MutableStateFlow(box.getString("look", "")!!) }
    fun look(v: String) { look.value = v; box.edit().putString("look", v).apply() }
}
