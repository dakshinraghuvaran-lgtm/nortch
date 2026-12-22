package com.nortch.app.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * The settings, live: every screen, the island and the player watch [settings]
 * and change it with [update]. Saved in the background (never on the UI thread).
 * Small extra values (a note's text, a song's lyrics timing) live next to it.
 */
object Prefs {
    private lateinit var sp: SharedPreferences
    /** One at a time, so two quick changes can't be saved in the wrong order. */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
    private val state = MutableStateFlow(Settings())
    val settings: StateFlow<Settings> = state
    val now: Settings get() = state.value

    fun init(context: Context) {
        if (::sp.isInitialized) return
        sp = context.getSharedPreferences("nortch", Context.MODE_PRIVATE)
        state.value = Settings.fromJson(sp.getString("settings", null))
    }

    @Synchronized
    fun update(change: (Settings) -> Settings) {
        val next = change(state.value)
        if (next == state.value) return
        state.value = next
        val text = next.toJson().toString()
        io.launch { sp.edit().putString("settings", text).apply() }
    }

    fun replaceAll(text: String): Boolean {
        val parsed = Settings.fromJson(text)
        update { parsed }
        return true
    }

    fun str(key: String, def: String = ""): String = sp.getString("x:$key", def) ?: def
    fun putStr(key: String, value: String) {
        io.launch { sp.edit().putString("x:$key", value).apply() }
    }

    fun long(key: String, def: Long = 0): Long = sp.getLong("x:$key", def)
    fun putLong(key: String, value: Long) {
        io.launch { sp.edit().putLong("x:$key", value).apply() }
    }

    /** All the extra values whose key starts with [prefix] (for backups). */
    fun extras(): Map<String, String> = sp.all.filterKeys { it.startsWith("x:") }.mapNotNull { (k, v) -> (v as? String)?.let { k.removePrefix("x:") to it } }.toMap()
}
