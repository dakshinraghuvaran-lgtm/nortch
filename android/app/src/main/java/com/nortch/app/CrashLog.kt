package com.nortch.app

import android.content.Context
import java.io.File

/**
 * A small log (files/nortch.log) of crashes and notable events, so a problem on
 * someone's phone can be found: Settings → About → Share log.
 */
object CrashLog {
    private var file: File? = null

    fun install(context: Context) {
        file = File(context.filesDir, "nortch.log")
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            line("CRASH in ${t.name}: ${e.stackTraceToString().take(4000)}")
            previous?.uncaughtException(t, e)
        }
    }

    @Synchronized
    fun line(msg: String) {
        val f = file ?: return
        try {
            if (f.length() > 200_000) f.writeText("")
            f.appendText("${System.currentTimeMillis()} $msg\n")
        } catch (_: Exception) {
        }
    }

    fun text(): String = try {
        file?.readText().orEmpty()
    } catch (_: Exception) {
        ""
    }
}
