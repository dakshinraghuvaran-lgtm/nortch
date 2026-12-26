package com.nortch.app.island

import android.annotation.SuppressLint
import android.app.Service
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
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
import androidx.compose.runtime.collectAsState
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
import com.nortch.app.media.Notifs
import com.nortch.app.ui.theme.NortchTheme
import com.nortch.app.ui.widgets.decodeScaled
import com.nortch.app.util.Perms
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Shows the island (and floating lyrics) over every app, and listens for what it
 * reacts to: volume, brightness, ringer, charging, screenshots.
 *
 * Runs inside whichever service hosts it: the always-on island service ("Display
 * over other apps") or the accessibility service (which can also draw over the
 * status bar, take over the volume buttons and paste).
 */
class IslandHost(private val service: Service, private val windowType: Int) : LifecycleOwner, SavedStateRegistryOwner {
    private val registry = LifecycleRegistry(this)
    private val saved = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = saved.savedStateRegistry

    /** Overlays get a window context (Android 11+), the way Android expects windows from a service. */
    private val ctx: Context = if (windowType == WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY && Build.VERSION.SDK_INT >= 30) {
        try {
            val d = (service.getSystemService(Context.DISPLAY_SERVICE) as android.hardware.display.DisplayManager).getDisplay(android.view.Display.DEFAULT_DISPLAY)
            // (Giving the display along is Android 12+; on 11 it comes from the context.)
            if (Build.VERSION.SDK_INT >= 31) service.createWindowContext(d, windowType, null)
            else service.createDisplayContext(d).createWindowContext(windowType, null)
        } catch (_: Throwable) {
            service
        }
    } else service
    private val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val am = service.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var island: View? = null
    private var islandParams: WindowManager.LayoutParams? = null
    private var touchArea: TouchArea? = null
    private var lyrics: ComposeView? = null
    private var lyricsParams: WindowManager.LayoutParams? = null
    private var landscape by mutableStateOf(false)
    private var fullscreen by mutableStateOf(false)
    private var insetsWork = false
    private var camera by mutableStateOf<Camera?>(null)
    private var lyricsVisible = false
    private var started = false
    private val statusBar: Int by lazy {
        val id = ctx.resources.getIdentifier("status_bar_height", "dimen", "android")
        if (id > 0) ctx.resources.getDimensionPixelSize(id) else (24 * ctx.resources.displayMetrics.density).toInt()
    }

    fun start() {
        if (started) return
        started = true
        saved.performRestore(null)
        registry.currentState = Lifecycle.State.RESUMED
        current = this
        landscape = ctx.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        camera = findCamera()
        // The swipe-down strips go first, so the island sits above them.
        buildStrips()
        try {
            addIsland()
        } catch (e: Exception) {
            status.value = "error: ${e.javaClass.simpleName}"
            CrashLog.line("island window: $e")
        }
        listen()
        try {
            displays.registerDisplayListener(screen, main)
        } catch (_: Exception) {
        }
        setAwake(interactive())
        // A message can light the screen up before Android says it's on: look right away.
        scope.launch { Notifs.alert.collect { if (it != null && !awake) setAwake(interactive()) } }
        watchdog()
        prewarm()
        // Say hello, so you can see where the island is.
        main.postDelayed({ IslandEvents.show(Moment.Hello()) }, 600)
        scope.launch {
            Prefs.settings.collect { s ->
                val want = s.music.floating && s.island.enabled
                if (want && lyrics == null) addLyrics() else if (!want && lyrics != null) removeLyrics()
                buildStrips()
                lyrics?.let { v -> lyricsParams?.let { p -> setTouchable(v, p, lyricsVisible && !s.music.floatingLocked) } }
            }
        }
    }

    fun stop() {
        if (!started) return
        started = false
        if (current === this) {
            current = null
            status.value = "stopped"
        }
        main.removeCallbacks(check)
        main.removeCallbacks(sleep)
        main.removeCallbacks(calm)
        try {
            displays.unregisterDisplayListener(screen)
        } catch (_: Exception) {
        }
        com.nortch.app.util.Awake.set(true)
        registry.currentState = Lifecycle.State.DESTROYED
        scope.cancel()
        unlisten()
        try {
            island?.let { wm.removeView(it) }
            lyrics?.let { wm.removeView(it) }
        } catch (_: Exception) {
        }
        strips.forEach {
            try {
                wm.removeView(it)
            } catch (_: Exception) {
            }
        }
        strips.clear()
        stripKey = ""
        island = null
        lyrics = null
    }

    /* ---------------- screen on / off ---------------- */

    private var awake = true
    private val displays by lazy { ctx.getSystemService(Context.DISPLAY_SERVICE) as android.hardware.display.DisplayManager }

    /**
     * The screen itself turning on or off. Android's "screen on" message waits in line behind
     * every other app's and comes a second or more late on a busy phone, and until then the
     * island stood still; the display says so at once.
     */
    private val screen = object : android.hardware.display.DisplayManager.DisplayListener {
        override fun onDisplayAdded(id: Int) = Unit
        override fun onDisplayRemoved(id: Int) = Unit
        override fun onDisplayChanged(id: Int) {
            if (id == android.view.Display.DEFAULT_DISPLAY) setAwake(interactive())
        }
    }

    private fun interactive() = try {
        (ctx.getSystemService(Context.POWER_SERVICE) as android.os.PowerManager).isInteractive
    } catch (_: Exception) {
        true
    }

    /** Puts the island's whole drawing to sleep (a moment after the screen goes off, so it closes first). */
    private val sleep = Runnable {
        if (started && !awake) registry.currentState = Lifecycle.State.CREATED
    }

    private fun setAwake(on: Boolean) {
        if (awake == on) return
        awake = on
        main.removeCallbacks(sleep)
        if (on) {
            Notifs.forgetStale()
            IslandEvents.forgetStale()
            registry.currentState = Lifecycle.State.RESUMED
        } else {
            IslandEvents.close()
            main.postDelayed(sleep, 500)
        }
        com.nortch.app.util.Awake.set(on)
        com.nortch.app.media.Beat.sleep(ctx, !on)
    }

    /** The island can be seen right now (screen on, unlocked, not hidden by a full-screen app). */
    val showing: Boolean
        get() {
            val i = Prefs.now.island
            if (!started || !awake || island == null || !i.enabled) return false
            if ((landscape && i.hideLandscape) || (fullscreen && i.hideFullscreen)) return false
            return try {
                !(ctx.getSystemService(Context.KEYGUARD_SERVICE) as android.app.KeyguardManager).isKeyguardLocked
            } catch (_: Exception) {
                true
            }
        }

    fun onConfigurationChanged(c: Configuration) {
        landscape = c.orientation == Configuration.ORIENTATION_LANDSCAPE
        updateStrips()
        main.postDelayed({ camera = findCamera() }, 300)
    }

    /** The front camera's hole at the top of the screen (Android 10+), to sit the island around it. */
    private fun findCamera(): Camera? {
        if (Build.VERSION.SDK_INT < 29) return null
        return try {
            val d = (ctx.getSystemService(Context.DISPLAY_SERVICE) as android.hardware.display.DisplayManager).getDisplay(android.view.Display.DEFAULT_DISPLAY)
            val r = d.cutout?.boundingRects?.filter { it.top <= 4 && it.height() > 0 }?.minByOrNull { it.top } ?: return null
            val w = ctx.resources.displayMetrics.widthPixels
            Camera(r.centerX(), r.centerY(), r.width().coerceAtMost(w / 3), r.height(), w)
        } catch (_: Exception) {
            null
        }
    }

    /** The camera's cutout from a window's insets (Android 9), in screen pixels — if it looks like a top camera. */
    private fun cameraFromInsets(view: View, insets: android.view.WindowInsets): Camera? {
        if (Build.VERSION.SDK_INT < 28) return null
        return try {
            val r = insets.displayCutout?.boundingRects?.firstOrNull() ?: return null
            val loc = IntArray(2)
            view.getLocationOnScreen(loc)
            val sr = android.graphics.Rect(r)
            sr.offset(loc[0], loc[1])
            val dm = ctx.resources.displayMetrics
            val w = dm.widthPixels
            val min = (8 * dm.density).toInt()
            val okSize = sr.width() in min..(w / 2) && sr.height() in min..(90 * dm.density).toInt()
            if (sr.top > 4 || !okSize || sr.centerX() !in 0..w) null
            else Camera(sr.centerX(), sr.centerY(), sr.width().coerceAtMost(w / 3), sr.height(), w)
        } catch (_: Throwable) {
            null
        }
    }

    /* ---------------- swipe-down strips ---------------- */

    private val strips = ArrayList<View>()
    private var stripKey = ""

    /**
     * Invisible strips you swipe down on to open the island from any app: across the top (the
     * middle, or the whole top) and, if chosen, a thin one down each side. They sit under the
     * island (so its own taps still work) and step aside in full-screen apps and landscape.
     */
    private fun buildStrips() {
        val s = Prefs.now.island
        val key = "${s.enabled}:${s.pullArea}:${s.pullEdges}"
        if (key == stripKey) return
        stripKey = key
        strips.forEach {
            try {
                wm.removeView(it)
            } catch (_: Exception) {
            }
        }
        strips.clear()
        if (!s.enabled) return
        val dm = ctx.resources.displayMetrics
        val specs = ArrayList<WindowManager.LayoutParams>()
        if (s.pullArea != "camera") {
            val w = if (s.pullArea == "top") WindowManager.LayoutParams.MATCH_PARENT else (dm.widthPixels * 0.6f).toInt()
            specs += stripParams(w, statusBar).apply { gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL }
        }
        if (s.pullEdges) {
            val ew = (16 * dm.density).toInt()
            val eh = (dm.heightPixels * 0.55f).toInt()
            val ey = (dm.heightPixels * 0.22f).toInt()
            specs += stripParams(ew, eh).apply { gravity = Gravity.TOP or Gravity.START; y = ey }
            specs += stripParams(ew, eh).apply { gravity = Gravity.TOP or Gravity.END; y = ey }
        }
        if (specs.isEmpty()) return
        // Windows stack in the order they're added: put the island back on top.
        val had = island
        if (had != null) {
            try {
                wm.removeView(had)
            } catch (_: Exception) {
            }
            island = null
        }
        for (p in specs) {
            val v = PullStrip()
            try {
                wm.addView(v, p)
                strips += v
            } catch (e: Exception) {
                CrashLog.line("pull strip: $e")
            }
        }
        if (had != null) try {
            addIsland()
        } catch (e: Exception) {
            CrashLog.line("island re-add: $e")
        }
        updateStrips()
    }

    private fun stripParams(w: Int, h: Int) = WindowManager.LayoutParams(
        w, h, windowType,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT,
    ).apply {
        if (Build.VERSION.SDK_INT >= 28) layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        if (Build.VERSION.SDK_INT >= 30) layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
    }

    /** Full-screen apps and landscape: the strips let every touch through. */
    private fun updateStrips() {
        val on = !landscape && !fullscreen
        for (v in strips) {
            val p = v.layoutParams as? WindowManager.LayoutParams ?: continue
            setTouchable(v, p, on)
        }
    }

    /** One strip: a swipe down on it opens the island (a tap does nothing). */
    private inner class PullStrip : View(ctx) {
        private var x0 = 0f
        private var y0 = 0f
        private var fired = false
        private val slop = android.view.ViewConfiguration.get(ctx).scaledTouchSlop

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    x0 = e.rawX
                    y0 = e.rawY
                    fired = false
                    // See-through glass: take the screen before the island covers any of it.
                    if (GlassCapture.active.value) GlassCapture.snap()
                }
                MotionEvent.ACTION_MOVE -> {
                    val dy = e.rawY - y0
                    val dx = e.rawX - x0
                    if (!fired && dy > slop * 1.5f && dy > kotlin.math.abs(dx) * 1.2f) {
                        fired = true
                        performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
                        IslandEvents.pullOpen()
                    }
                }
            }
            return true
        }
    }

    /* ---------------- windows ---------------- */

    private fun overlayParams(w: Int, h: Int, touchable: Boolean): WindowManager.LayoutParams {
        var flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
        if (!touchable) flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        return WindowManager.LayoutParams(w, h, windowType, flags, PixelFormat.TRANSLUCENT).apply {
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING or WindowManager.LayoutParams.SOFT_INPUT_STATE_UNCHANGED
            if (Build.VERSION.SDK_INT >= 28) layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            if (Build.VERSION.SDK_INT >= 30) layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        }
    }

    private fun compose(content: @androidx.compose.runtime.Composable () -> Unit): ComposeView = ComposeView(ctx).apply {
        setViewTreeLifecycleOwner(this@IslandHost)
        setViewTreeSavedStateRegistryOwner(this@IslandHost)
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
        setContent { NortchTheme { content() } }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun addIsland() {
        val p = overlayParams(1, 1, false).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = 0
        }
        val content = compose {
            val s by Prefs.settings.collectAsState()
            val hide = (landscape && s.island.hideLandscape) || (fullscreen && s.island.hideFullscreen)
            // Phones set to very big (or tiny) text: keep the island's words in a size that
            // fits its shape, so nothing spills out or gets cut off.
            val d = androidx.compose.ui.platform.LocalDensity.current
            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(d.density, d.fontScale.coerceIn(0.85f, 1.15f))) {
                IslandUi(hide, camera, statusBar) { spec -> resizeIsland(spec) }
            }
        }
        // The island's window: notes where the finger is on the screen (for the pull), closes
        // the open island when you touch anywhere else, and Back closes it too.
        val v = object : android.widget.FrameLayout(ctx) {
            override fun dispatchTouchEvent(e: MotionEvent): Boolean {
                if (e.actionMasked == MotionEvent.ACTION_OUTSIDE) {
                    // Only the open island closes; music, timers and the rest stay.
                    if (IslandEvents.expanded.value) IslandEvents.close()
                    return false
                }
                RawTouch.x = e.rawX
                RawTouch.y = e.rawY
                RawTouch.valid = true
                return super.dispatchTouchEvent(e)
            }

            override fun dispatchKeyEvent(e: KeyEvent): Boolean {
                if (e.keyCode == KeyEvent.KEYCODE_BACK && IslandEvents.expanded.value) {
                    if (e.action == KeyEvent.ACTION_UP) IslandEvents.close()
                    return true
                }
                return super.dispatchKeyEvent(e)
            }
        }
        v.setViewTreeLifecycleOwner(this)
        v.setViewTreeSavedStateRegistryOwner(this)
        v.addView(content, android.widget.FrameLayout.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT))
        content.isFocusableInTouchMode = true
        // The island has focus: Android lets it read the clipboard now.
        v.viewTreeObserver.addOnWindowFocusChangeListener { has ->
            if (has) {
                Clips.capture(ctx)
                // Took focus only to read what was copied: give it straight back.
                if (IslandEvents.grab.value) main.postDelayed({ IslandEvents.grab.value = false }, 120)
            }
        }
        // Full-screen apps hide the status bar: hide the island with it.
        v.setOnApplyWindowInsetsListener { view, insets ->
            // Android 9 can't be asked for the camera directly: read it off the window.
            if (Build.VERSION.SDK_INT == 28 && camera == null) cameraFromInsets(view, insets)?.let { camera = it }
            if (Build.VERSION.SDK_INT >= 30) {
                val visible = insets.isVisible(android.view.WindowInsets.Type.statusBars())
                if (visible) insetsWork = true
                val was = fullscreen
                fullscreen = insetsWork && !visible
                if (was != fullscreen) updateStrips()
            }
            view.onApplyWindowInsets(insets)
        }
        touchArea = TouchArea.of(v, trusted = windowType == WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY)
        wm.addView(v, p)
        island = v
        islandParams = p
        status.value = if (windowType == WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY) "accessibility" else "overlay"
        CrashLog.line("island shown (${status.value})")
    }

    /** Draws the Apps tab's icons ahead of time, so the panel opens without pop-in. */
    private fun prewarm() {
        scope.launch {
            delay(1500)
            val s = Prefs.now
            val px = (46 * ctx.resources.displayMetrics.density).toInt()
            val keys = (s.island.apps.ifEmpty { s.dock.apps }).mapNotNull { com.nortch.app.data.Apps.get(it) } +
                Recents.pkgs.value.mapNotNull { p -> com.nortch.app.data.Apps.list.value.firstOrNull { it.pkg == p } }
            keys.distinct().take(if (com.nortch.app.util.Device.low) 8 else 16).forEach { com.nortch.app.data.Apps.icon(it, px, s.iconShape) }
        }
    }

    /** Some phones remove other apps' windows (cleaners, game modes): put the island back. */
    private val check = object : Runnable {
        override fun run() {
            if (!started) return
            // (In case a phone skips the screen on/off message.)
            setAwake(interactive())
            val v = island
            if (v == null || !v.isAttachedToWindow) {
                try {
                    v?.let { wm.removeView(it) }
                } catch (_: Exception) {
                }
                island = null
                try {
                    addIsland()
                } catch (e: Exception) {
                    status.value = "error: ${e.javaClass.simpleName}"
                    CrashLog.line("island re-add: $e")
                }
            }
            main.postDelayed(this, 5000)
        }
    }

    private fun watchdog() {
        main.removeCallbacks(check)
        main.postDelayed(check, 5000)
    }

    /** The screen's fastest refresh rate (90/120 Hz phones), asked for only while the island moves. */
    private val maxRate: Float by lazy {
        try {
            val d = (ctx.getSystemService(Context.DISPLAY_SERVICE) as android.hardware.display.DisplayManager).getDisplay(android.view.Display.DEFAULT_DISPLAY)
            if (Build.VERSION.SDK_INT >= 23) {
                val m = d.mode
                d.supportedModes.filter { it.physicalWidth == m.physicalWidth && it.physicalHeight == m.physicalHeight }.maxOfOrNull { it.refreshRate } ?: 0f
            } else 0f
        } catch (_: Exception) {
            0f
        }
    }

    /** Nothing has moved for a while: the phone picks the screen's rate again. */
    private val calm = Runnable {
        val v = island ?: return@Runnable
        val p = islandParams ?: return@Runnable
        if (p.preferredRefreshRate == 0f) return@Runnable
        p.preferredRefreshRate = 0f
        try {
            wm.updateViewLayout(v, p)
        } catch (_: Exception) {
        }
    }

    private fun resizeIsland(spec: WindowSpec) {
        val v = island ?: return
        val p = islandParams ?: return
        // The fast rate stays a few seconds after the island settles: some phones blink or
        // stutter each time the screen changes its rate, and a message did it twice.
        main.removeCallbacks(calm)
        if (!spec.fast && p.preferredRefreshRate > 0f) main.postDelayed(calm, 3000)
        val rate = if (spec.fast && maxRate > 61f) maxRate else p.preferredRefreshRate
        // While the island shows, its window keeps one width where the phone allows it: getting
        // narrower made it flash shifted and cut off (see TouchArea).
        val nw = (if (touchArea?.works == true && spec.wide > 0) maxOf(spec.w, spec.wide) else spec.w).coerceAtLeast(1)
        val nh = spec.h.coerceAtLeast(1)
        val side = (nw - spec.w.coerceAtLeast(1)) / 2
        touchArea?.set(android.graphics.Rect(side, 0, nw - side, nh))
        var flags = if (spec.touchable) p.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv() else p.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        flags = if (spec.focusable) flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv() else flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        val y = spec.y.coerceAtLeast(0)
        if (p.width == nw && p.height == nh && p.flags == flags && p.x == spec.x && p.y == y && p.preferredRefreshRate == rate) return
        p.preferredRefreshRate = rate
        p.width = nw
        p.height = nh
        p.flags = flags
        p.x = spec.x
        p.y = y
        try {
            wm.updateViewLayout(v, p)
            if (spec.focusable) v.requestFocus()
        } catch (_: Exception) {
        }
    }

    private fun addLyrics() {
        val d = ctx.resources.displayMetrics
        val w = Prefs.long("flw", (d.widthPixels * 0.9f).toLong()).toInt()
        val h = Prefs.long("flh", (110 * d.density).toLong()).toInt()
        val p = overlayParams(w, h, false).apply {
            gravity = Gravity.TOP or Gravity.START
            x = Prefs.long("flx", ((d.widthPixels - w) / 2).toLong()).toInt()
            // Starts in the upper part of the screen, under the island (drag it anywhere).
            y = Prefs.long("fly", (d.heightPixels * 0.2f).toLong()).toInt()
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
        val d = ctx.resources.displayMetrics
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
        val d = ctx.resources.displayMetrics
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

    /* ---------------- what the island listens to ---------------- */

    private var lastVolume = -1

    fun showVolume() {
        val v = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        lastVolume = v
        // Open island: the Controls sliders already show it; no pop-up over them.
        if (Prefs.now.island.hud && !IslandEvents.expanded.value) IslandEvents.show(Moment.Hud("volume", v / max.toFloat()))
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            when (i.action) {
                "android.media.VOLUME_CHANGED_ACTION" -> {
                    // A volume button hushes the timer, like it does a call.
                    if (IslandTimer.ringing.value) IslandTimer.hush(ctx)
                    if (i.getIntExtra("android.media.EXTRA_VOLUME_STREAM_TYPE", -1) != AudioManager.STREAM_MUSIC) return
                    if (am.getStreamVolume(AudioManager.STREAM_MUSIC) != lastVolume) showVolume()
                }
                AudioManager.RINGER_MODE_CHANGED_ACTION -> if (Prefs.now.island.hud && !IslandEvents.expanded.value) {
                    val label = when (am.ringerMode) {
                        AudioManager.RINGER_MODE_SILENT -> "Silent"
                        AudioManager.RINGER_MODE_VIBRATE -> "Vibrate"
                        else -> "Ring"
                    }
                    IslandEvents.show(Moment.Hud("ringer", if (am.ringerMode == AudioManager.RINGER_MODE_NORMAL) 1f else 0f, label))
                }
                // Unlocked (face, finger or PIN): the little face-to-tick glyph.
                Intent.ACTION_USER_PRESENT -> {
                    setAwake(true)
                    if (Prefs.now.island.unlockAnim && !IslandEvents.expanded.value) IslandEvents.show(Moment.Unlock())
                }
                Intent.ACTION_SCREEN_ON -> setAwake(true)
                Intent.ACTION_SCREEN_OFF -> setAwake(false)
                Intent.ACTION_POWER_CONNECTED -> if (Prefs.now.island.charging) IslandEvents.show(Moment.Charging(batteryLevel()))
                Intent.ACTION_BATTERY_LOW -> if (Prefs.now.island.charging) IslandEvents.show(Moment.Charging(batteryLevel(), low = true))
            }
        }
    }

    private fun batteryLevel() = (ctx.getSystemService(Context.BATTERY_SERVICE) as BatteryManager).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)

    /* ---------------- earbuds & headphones ---------------- */

    /** Android lists what's already connected first: only what comes after that is news. */
    private var devicesKnown = false
    private var deviceJob: kotlinx.coroutines.Job? = null

    private val devices = object : android.media.AudioDeviceCallback() {
        override fun onAudioDevicesAdded(added: Array<out android.media.AudioDeviceInfo>) {
            if (!devicesKnown) {
                devicesKnown = true
                return
            }
            added.firstOrNull { it.isSink && listenedTo(it.type) }?.let { device(it, true) }
        }

        override fun onAudioDevicesRemoved(removed: Array<out android.media.AudioDeviceInfo>) {
            removed.firstOrNull { it.isSink && listenedTo(it.type) }?.let { device(it, false) }
        }
    }

    private fun device(d: android.media.AudioDeviceInfo, on: Boolean) {
        if (!Prefs.now.island.devices || IslandEvents.expanded.value) return
        // A plain cable has no name of its own: Android gives the phone's.
        val name = d.productName?.toString()?.trim().orEmpty().takeIf { it.isNotEmpty() && it != Build.MODEL } ?: "Headphones"
        deviceJob?.cancel()
        IslandEvents.show(Moment.Device(name, on))
        val wireless = d.type == android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
        if (!on || !wireless || Build.VERSION.SDK_INT > 30) return
        // Earbuds tell their battery a second or two after they connect.
        deviceJob = scope.launch {
            repeat(3) {
                delay(1000)
                if ((IslandEvents.moment.value as? Moment.Device)?.name != name) return@launch
                val b = withContext(Dispatchers.IO) { earbudBattery(name) }
                if (b >= 0) {
                    IslandEvents.show(Moment.Device(name, true, b))
                    return@launch
                }
            }
        }
    }

    /** The battery of the connected Bluetooth device called [name] (Android 8–11), or -1. */
    @SuppressLint("MissingPermission", "PrivateApi", "DiscouragedPrivateApi")
    private fun earbudBattery(name: String): Int = try {
        val bt = (ctx.getSystemService(Context.BLUETOOTH_SERVICE) as android.bluetooth.BluetoothManager).adapter
        val d = bt?.bondedDevices?.firstOrNull { it.name == name }
        val b = d?.let { android.bluetooth.BluetoothDevice::class.java.getMethod("getBatteryLevel").invoke(it) as? Int }
        b?.takeIf { it in 0..100 } ?: -1
    } catch (_: Throwable) {
        -1
    }

    private val maxBrightness: Int by lazy {
        val id = Resources.getSystem().getIdentifier("config_screenBrightnessSettingMaximum", "integer", "android")
        (if (id != 0) Resources.getSystem().getInteger(id) else 255).coerceAtLeast(1)
    }

    private val brightness = object : ContentObserver(main) {
        override fun onChange(selfChange: Boolean) {
            if (!Prefs.now.island.hud || IslandEvents.expanded.value) return
            val b = Settings.System.getInt(ctx.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 0)
            val f = (b / maxBrightness.toFloat()).coerceIn(0f, 1f)
            IslandEvents.show(Moment.Hud("brightness", kotlin.math.sqrt(f)))
        }
    }

    /** Volume changes, a second way (some phones don't send the volume broadcast). */
    private val volume = object : ContentObserver(main) {
        override fun onChange(selfChange: Boolean) {
            if (am.getStreamVolume(AudioManager.STREAM_MUSIC) != lastVolume) showVolume()
        }
    }

    private var lastShot = 0L

    private val shots = object : ContentObserver(main) {
        override fun onChange(selfChange: Boolean, uri: Uri?) {
            if (!Prefs.now.island.screenshots || !Perms.images(ctx)) return
            // Any photo or download changes the gallery: look once, shortly after the last change.
            shotJob?.cancel()
            shotJob = scope.launch {
                delay(350)
                checkScreenshot()
            }
        }
    }

    private var shotJob: kotlinx.coroutines.Job? = null

    private suspend fun checkScreenshot() {
        val found = withContext(Dispatchers.IO) {
            try {
                val proj = arrayOf(MediaStore.Images.Media._ID, MediaStore.Images.Media.DISPLAY_NAME, MediaStore.Images.Media.DATE_ADDED)
                ctx.contentResolver.query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, proj, null, null, "${MediaStore.Images.Media.DATE_ADDED} DESC")?.use { c ->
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
        var img: androidx.compose.ui.graphics.ImageBitmap? = null
        repeat(4) {
            if (img == null) {
                img = withContext(Dispatchers.IO) { decodeScaled(ctx, uri, 480) }
                if (img == null) delay(400)
            }
        }
        IslandEvents.show(Moment.Shot(uri, img))
    }

    private fun listen() {
        val f = IntentFilter().apply {
            addAction("android.media.VOLUME_CHANGED_ACTION")
            addAction(AudioManager.RINGER_MODE_CHANGED_ACTION)
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_BATTERY_LOW)
        }
        try {
            if (Build.VERSION.SDK_INT >= 33) ctx.registerReceiver(receiver, f, Context.RECEIVER_EXPORTED) else ctx.registerReceiver(receiver, f)
            ctx.contentResolver.registerContentObserver(Settings.System.getUriFor(Settings.System.SCREEN_BRIGHTNESS), false, brightness)
            ctx.contentResolver.registerContentObserver(Settings.System.CONTENT_URI, true, volume)
            ctx.contentResolver.registerContentObserver(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true, shots)
        } catch (e: Exception) {
            CrashLog.line("island listen: $e")
        }
        devicesKnown = false
        try {
            am.registerAudioDeviceCallback(devices, main)
        } catch (_: Exception) {
        }
        lastVolume = am.getStreamVolume(AudioManager.STREAM_MUSIC)
    }

    private fun unlisten() {
        try {
            am.unregisterAudioDeviceCallback(devices)
        } catch (_: Exception) {
        }
        try {
            ctx.unregisterReceiver(receiver)
        } catch (_: Exception) {
        }
        try {
            ctx.contentResolver.unregisterContentObserver(brightness)
            ctx.contentResolver.unregisterContentObserver(volume)
            ctx.contentResolver.unregisterContentObserver(shots)
        } catch (_: Exception) {
        }
    }

    /* ---------------- actions ---------------- */

    fun share(uri: Uri) {
        val send = Intent(Intent.ACTION_SEND).setType("image/*").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        try {
            ctx.startActivity(Intent.createChooser(send, "Share screenshot").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
        }
    }

    fun edit(uri: Uri) {
        val i = Intent(Intent.ACTION_EDIT).setDataAndType(uri, "image/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            ctx.startActivity(i)
        } catch (_: Exception) {
            try {
                ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "image/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (_: Exception) {
            }
        }
    }

    fun delete(uri: Uri) {
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                MediaStore.createDeleteRequest(ctx.contentResolver, listOf(uri)).send()
            } catch (_: Exception) {
            }
        }
    }

    /** Pastes [text] into the text box the user was typing in (with the accessibility service), else copies it. */
    fun paste(text: String) {
        try {
            (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Nortch", text))
        } catch (_: Exception) {
        }
        IslandEvents.close()
        val a11y = IslandService.instance
        if (a11y == null) {
            IslandEvents.show(Moment.Copied(false))
            return
        }
        main.postDelayed({ IslandEvents.show(Moment.Copied(a11y.pasteIntoFocused())) }, 350)
    }

    companion object {
        /** Things you listen through: headphones, earbuds, speakers (not the phone's own, or the call half of a headset). */
        internal fun listenedTo(type: Int) = when (type) {
            android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET,
            android.media.AudioDeviceInfo.TYPE_WIRED_HEADPHONES, android.media.AudioDeviceInfo.TYPE_USB_HEADSET,
            android.media.AudioDeviceInfo.TYPE_BLE_HEADSET, android.media.AudioDeviceInfo.TYPE_BLE_SPEAKER -> true
            else -> false
        }

        /** The island that's showing now (whichever service hosts it). */
        @Volatile
        var current: IslandHost? = null

        /** "" (not started) | "overlay" | "accessibility" | "stopped" | "error: …" — shown in the app. */
        val status = kotlinx.coroutines.flow.MutableStateFlow("")
    }
}
