package com.nortch.app.island

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.res.Configuration
import android.media.AudioManager
import android.view.KeyEvent
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.nortch.app.data.Prefs

/**
 * The island with extra powers (optional): as an accessibility service it can draw
 * over the status bar and lock screen, take over the volume buttons' popup, paste
 * into the text box you're typing in, notice which app is open (for Recent apps)
 * and lock the screen. Nortch doesn't read or save what's on your screen.
 *
 * Without it, the always-on island service shows the island instead.
 */
class IslandService : AccessibilityService() {
    private var host: IslandHost? = null
    private lateinit var am: AudioManager

    override fun onServiceConnected() {
        instance = this
        am = getSystemService(AUDIO_SERVICE) as AudioManager
        // One island at a time: this one takes over from the always-on service
        // (unless you chose "Display over other apps" in Nortch).
        if (Prefs.now.island.mode != "overlay") {
            IslandOverlayService.stop(this)
            host = IslandHost(this, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY).also { it.start() }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        host?.onConfigurationChanged(newConfig)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val e = event ?: return
        if (e.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) e.packageName?.toString()?.let { Recents.opened(it) }
    }

    override fun onInterrupt() {}

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        shutDown()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        shutDown()
        super.onDestroy()
    }

    private fun shutDown() {
        if (instance === this) instance = null
        host?.stop()
        host = null
        // Turned off in Accessibility: the always-on island carries on (if Nortch is enabled).
        IslandOverlayService.startIfEnabled(applicationContext)
    }

    /* ---------------- volume buttons ---------------- */

    override fun onKeyEvent(event: KeyEvent): Boolean {
        val code = event.keyCode
        if (code != KeyEvent.KEYCODE_VOLUME_UP && code != KeyEvent.KEYCODE_VOLUME_DOWN) return false
        val s = Prefs.now.island
        if (!s.enabled || !s.hud || !s.replaceVolume) return false
        // Calls, ringing and the lock screen keep Android's own behaviour.
        if (am.mode != AudioManager.MODE_NORMAL) return false
        if ((getSystemService(KEYGUARD_SERVICE) as KeyguardManager).isKeyguardLocked) return false
        if (event.action == KeyEvent.ACTION_DOWN) {
            try {
                am.adjustStreamVolume(AudioManager.STREAM_MUSIC, if (code == KeyEvent.KEYCODE_VOLUME_UP) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER, 0)
            } catch (_: SecurityException) {
                return false
            }
            IslandHost.current?.showVolume()
        }
        return true
    }

    /** Pastes the clipboard into the text box that has the cursor. */
    fun pasteIntoFocused(): Boolean = try {
        val node = rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        node != null && node.isEditable && node.performAction(AccessibilityNodeInfo.ACTION_PASTE)
    } catch (_: Exception) {
        false
    }

    /** Follows the "Show the island using" choice: shows or hands over the island. */
    fun applyMode() {
        if (Prefs.now.island.mode == "overlay") {
            host?.stop()
            host = null
            IslandOverlayService.startIfEnabled(applicationContext)
        } else if (host == null) {
            IslandOverlayService.stop(this)
            host = IslandHost(this, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY).also { it.start() }
        }
    }

    /** Whether this service is the one showing the island. */
    val showing get() = host != null

    companion object {
        @Volatile
        var instance: IslandService? = null
    }
}
