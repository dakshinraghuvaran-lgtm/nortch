package com.nortch.app.island

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.content.res.Resources
import android.database.ContentObserver
import android.graphics.PixelFormat
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.provider.Settings
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.nortch.app.CrashLog
import com.nortch.app.data.Prefs
import com.nortch.app.ui.theme.NortchTheme
import com.nortch.app.ui.widgets.decodeScaled
import com.nortch.app.util.Perms
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The Dynamic Island, over every app. Runs as an accessibility service because
 * that's the one way Android lets an app draw over everything (including the
 * status bar), take over the volume buttons' popup and lock the screen —
 * Nortch reads no screen content and no typing.
 */
class IslandService : AccessibilityService(), LifecycleOwner, SavedStateRegistryOwner {
    private val registry = LifecycleRegistry(this)
    private val saved = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = saved.savedStateRegistry

    private lateinit var wm: WindowManager
    private lateinit var am: AudioManager
    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var island: ComposeView? = null
    private var islandParams: WindowManager.LayoutParams? = null
    private var lyrics: ComposeView? = null
    private var lyricsParams: WindowManager.LayoutParams? = null
    var landscape by mutableStateOf(false)
        private set
    private var lyricsVisible = false

    override fun onCreate() {
        super.onCreate()
        saved.performRestore(null)
        registry.currentState = Lifecycle.State.CREATED
    }

    override fun onServiceConnected() {
        instance = this
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        am = getSystemService(AUDIO_SERVICE) as AudioManager
        registry.currentState = Lifecycle.State.RESUMED
        landscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        try {
            addIsland()
        } catch (e: Exception) {
            CrashLog.line("island window: $e")
        }
        listen()
        scope.launch {
            Prefs.settings.collect { s ->
                val want = s.music.floating
                if (want && lyrics == null) addLyrics() else if (!want && lyrics != null) removeLyrics()
                lyrics?.let { v -> lyricsParams?.let { p -> setTouchable(v, p, lyricsVisible && !s.music.floatingLocked) } }
            }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        landscape = newConfig.orientation == Configuration.ORIENTATION_LANDSCAPE
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    override fun onDestroy() {
        instance = null
        registry.currentState = Lifecycle.State.DESTROYED
        scope.cancel()
        unlisten()
        try {
            island?.let { wm.removeView(it) }
            lyrics?.let { wm.removeView(it) }
        } catch (_: Exception) {
        }
        island = null
        lyrics = null
        super.onDestroy()
    }

    /* ---------------- windows ---------------- */

    private fun overlayParams(w: Int, h: Int, touchable: Boolean): WindowManager.LayoutParams {
        var flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
        if (!touchable) flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        return WindowManager.LayoutParams(w, h, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, flags, PixelFormat.TRANSLUCENT).apply {
            if (Build.VERSION.SDK_INT >= 28) layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            if (Build.VERSION.SDK_INT >= 30) layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        }
    }

    private fun compose(content: @androidx.compose.runtime.Composable () -> Unit): ComposeView = ComposeView(this).apply {
        setViewTreeLifecycleOwner(this@IslandService)
        setViewTreeSavedStateRegistryOwner(this@IslandService)
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
        setContent { NortchTheme { content() } }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun addIsland() {
        val p = overlayParams(1, 1, false).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = 0
        }
        val v = compose {
            IslandUi(landscape, onWindow = { w, h, touchable, x, y -> resizeIsland(w, h, touchable, x, y) })
        }
        v.setOnTouchListener { _, e ->
            if (e.action == MotionEvent.ACTION_OUTSIDE) IslandEvents.expanded.value = false
            false
        }
        wm.addView(v, p)
        island = v
        islandParams = p
    }

    private fun resizeIsland(w: Int, h: Int, touchable: Boolean, x: Int, y: Int) {
        val v = island ?: return
        val p = islandParams ?: return
        val nw = w.coerceAtLeast(1)
        val nh = h.coerceAtLeast(1)
        val flags = if (touchable) p.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv() else p.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        if (p.width == nw && p.height == nh && p.flags == flags && p.x == x && p.y == y) return
        p.width = nw
        p.height = nh
        p.flags = flags
        p.x = x
        p.y = y
        try {
            wm.updateViewLayout(v, p)
        } catch (_: Exception) {
        }
    }

    private fun addLyrics() {
        val d = resources.displayMetrics
        val w = Prefs.long("flw", (d.widthPixels * 0.9f).toLong()).toInt()
        val h = Prefs.long("flh", (110 * d.density).toLong()).toInt()
        val p = overlayParams(w, h, false).apply {
            gravity = Gravity.TOP or Gravity.START
            x = Prefs.long("flx", ((d.widthPixels - w) / 2).toLong()).toInt()
            y = Prefs.long("fly", (d.heightPixels * 0.62f).toLong()).toInt()
            flags = flags and WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH.inv()
        }
        val v = compose {
            FloatingLyrics(onMove = { dx, dy -> moveLyrics(dx, dy) }, onResize = { dw, dh -> resizeLyrics(dw, dh) }, onDone = { saveLyricsRect() }, onVisible = { vis ->
                lyricsVisible = vis
                lyrics?.let { lv -> lyricsParams?.let { lp -> setTouchable(lv, lp, vis && !Prefs.now.music.floatingLocked) } }
            })
        }
        try {
            wm.addView(v, p)
            lyrics = v
            lyricsParams = p
        } catch (e: Exception) {
            CrashLog.line("lyrics window: $e")
        }
    }

    private fun removeLyrics() {
        try {
            lyrics?.let { wm.removeView(it) }
        } catch (_: Exception) {
        }
        lyrics = null
        lyricsParams = null
    }

    private fun moveLyrics(dx: Float, dy: Float) {
        val v = lyrics ?: return
        val p = lyricsParams ?: return
        val d = resources.displayMetrics
        p.x = (p.x + dx).toInt().coerceIn(-p.width / 2, d.widthPixels - p.width / 2)
        p.y = (p.y + dy).toInt().coerceIn(0, d.heightPixels - 40)
        try {
            wm.updateViewLayout(v, p)
        } catch (_: Exception) {
        }
    }

    private fun resizeLyrics(dw: Float, dh: Float) {
        val v = lyrics ?: return
        val p = lyricsParams ?: return
        val d = resources.displayMetrics
        p.width = (p.width + dw).toInt().coerceIn((160 * d.density).toInt(), d.widthPixels)
        p.height = (p.height + dh).toInt().coerceIn((60 * d.density).toInt(), (d.heightPixels * 0.6f).toInt())
        try {
            wm.updateViewLayout(v, p)
        } catch (_: Exception) {
        }
    }

    private fun saveLyricsRect() {
        val p = lyricsParams ?: return
        Prefs.putLong("flx", p.x.toLong())
        Prefs.putLong("fly", p.y.toLong())
        Prefs.putLong("flw", p.width.toLong())
        Prefs.putLong("flh", p.height.toLong())
    }

    private fun setTouchable(v: View, p: WindowManager.LayoutParams, on: Boolean) {
        val flags = if (on) p.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv() else p.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        if (flags == p.flags) return
        p.flags = flags
        try {
            wm.updateViewLayout(v, p)
        } catch (_: Exception) {
        }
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
            showVolume()
        }
        return true
    }

    private var lastVolume = -1

    private fun showVolume() {
        val v = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        lastVolume = v
        if (Prefs.now.island.hud) IslandEvents.show(Moment.Hud("volume", v / max.toFloat()))
    }

    /* ---------------- what the island listens to ---------------- */

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            when (i.action) {
                "android.media.VOLUME_CHANGED_ACTION" -> {
                    if (i.getIntExtra("android.media.EXTRA_VOLUME_STREAM_TYPE", -1) != AudioManager.STREAM_MUSIC) return
                    if (am.getStreamVolume(AudioManager.STREAM_MUSIC) != lastVolume) showVolume()
                }
                AudioManager.RINGER_MODE_CHANGED_ACTION -> if (Prefs.now.island.hud) {
                    val label = when (am.ringerMode) {
                        AudioManager.RINGER_MODE_SILENT -> "Silent"
                        AudioManager.RINGER_MODE_VIBRATE -> "Vibrate"
                        else -> "Ring"
                    }
                    IslandEvents.show(Moment.Hud("ringer", if (am.ringerMode == AudioManager.RINGER_MODE_NORMAL) 1f else 0f, label))
                }
                Intent.ACTION_POWER_CONNECTED -> if (Prefs.now.island.charging) {
                    val bm = getSystemService(BATTERY_SERVICE) as BatteryManager
                    IslandEvents.show(Moment.Charging(bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)))
                }
            }
        }
    }

    private val maxBrightness: Int by lazy {
        val id = Resources.getSystem().getIdentifier("config_screenBrightnessSettingMaximum", "integer", "android")
        (if (id != 0) Resources.getSystem().getInteger(id) else 255).coerceAtLeast(1)
    }

    private val brightness = object : ContentObserver(main) {
        override fun onChange(selfChange: Boolean) {
            if (!Prefs.now.island.hud) return
            val b = Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, 0)
            // Newer Android moves the slider on a curve: show it the way the slider looks.
            val f = (b / maxBrightness.toFloat()).coerceIn(0f, 1f)
            IslandEvents.show(Moment.Hud("brightness", kotlin.math.sqrt(f)))
        }
    }

    private var lastShot = 0L

    private val shots = object : ContentObserver(main) {
        override fun onChange(selfChange: Boolean, uri: Uri?) {
            if (!Prefs.now.island.screenshots || !Perms.images(this@IslandService)) return
            scope.launch { checkScreenshot() }
        }
    }

    private suspend fun checkScreenshot() {
        val found = withContext(Dispatchers.IO) {
            try {
                val proj = arrayOf(MediaStore.Images.Media._ID, MediaStore.Images.Media.DISPLAY_NAME, MediaStore.Images.Media.DATE_ADDED)
                contentResolver.query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, proj, null, null, "${MediaStore.Images.Media.DATE_ADDED} DESC")?.use { c ->
                    if (!c.moveToFirst()) return@use null
                    val id = c.getLong(0)
                    val name = c.getString(1).orEmpty().lowercase()
                    val added = c.getLong(2)
                    if (!name.contains("screenshot") || System.currentTimeMillis() / 1000 - added > 12 || id == lastShot) null else id
                }
            } catch (_: Exception) {
                null
            }
        } ?: return
        lastShot = found
        val uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, found)
        // The file may still be being written: try a few times.
        var img: androidx.compose.ui.graphics.ImageBitmap? = null
        repeat(4) {
            if (img == null) {
                img = withContext(Dispatchers.IO) { decodeScaled(this@IslandService, uri, 480) }
                if (img == null) kotlinx.coroutines.delay(400)
            }
        }
        IslandEvents.show(Moment.Shot(uri, img))
    }

    private fun listen() {
        val f = IntentFilter().apply {
            addAction("android.media.VOLUME_CHANGED_ACTION")
            addAction(AudioManager.RINGER_MODE_CHANGED_ACTION)
            addAction(Intent.ACTION_POWER_CONNECTED)
        }
        try {
            if (Build.VERSION.SDK_INT >= 33) registerReceiver(receiver, f, RECEIVER_EXPORTED) else registerReceiver(receiver, f)
            contentResolver.registerContentObserver(Settings.System.getUriFor(Settings.System.SCREEN_BRIGHTNESS), false, brightness)
            contentResolver.registerContentObserver(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true, shots)
        } catch (e: Exception) {
            CrashLog.line("island listen: $e")
        }
        lastVolume = am.getStreamVolume(AudioManager.STREAM_MUSIC)
    }

    private fun unlisten() {
        try {
            unregisterReceiver(receiver)
        } catch (_: Exception) {
        }
        try {
            contentResolver.unregisterContentObserver(brightness)
            contentResolver.unregisterContentObserver(shots)
        } catch (_: Exception) {
        }
    }

    /* ---------------- screenshot actions ---------------- */

    fun share(uri: Uri) {
        val send = Intent(Intent.ACTION_SEND).setType("image/*").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        try {
            startActivity(Intent.createChooser(send, "Share screenshot").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
        }
    }

    fun edit(uri: Uri) {
        val i = Intent(Intent.ACTION_EDIT).setDataAndType(uri, "image/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            startActivity(i)
        } catch (_: Exception) {
            try {
                startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "image/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (_: Exception) {
            }
        }
    }

    fun delete(uri: Uri) {
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                MediaStore.createDeleteRequest(contentResolver, listOf(uri)).send()
            } catch (_: Exception) {
            }
        }
    }

    companion object {
        @Volatile
        var instance: IslandService? = null
    }
}
