package com.nortch.app.util

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.widget.Toast
import com.nortch.app.island.IslandService

/** Things only the system can do: lock the screen, pull down notifications. */
object SystemActions {
    fun lock(context: Context) {
        val s = IslandService.instance
        if (s != null && Build.VERSION.SDK_INT >= 28) {
            s.performGlobalAction(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN)
        } else {
            Toast.makeText(context, "Turn on Nortch in Accessibility settings to lock with a double tap", Toast.LENGTH_LONG).show()
        }
    }

    @SuppressLint("WrongConstant")
    fun notifications(context: Context) {
        val s = IslandService.instance
        if (s != null) {
            s.performGlobalAction(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS)
            return
        }
        try {
            val sbm = context.getSystemService("statusbar")
            Class.forName("android.app.StatusBarManager").getMethod("expandNotificationsPanel").invoke(sbm)
        } catch (_: Throwable) {
        }
    }

    fun recents() {
        IslandService.instance?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_RECENTS)
    }

    fun screenshot(context: Context) {
        val s = IslandService.instance
        if (s != null && Build.VERSION.SDK_INT >= 28) s.performGlobalAction(AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT)
        else Toast.makeText(context, "Turn on Nortch in Accessibility settings first", Toast.LENGTH_SHORT).show()
    }
}
