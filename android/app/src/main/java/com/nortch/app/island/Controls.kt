package com.nortch.app.island

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Resources
import android.database.ContentObserver
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.material.icons.rounded.BrightnessHigh
import androidx.compose.material.icons.rounded.BrightnessLow
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.MusicOff
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.PhoneInTalk
import androidx.compose.material.icons.rounded.FlashlightOff
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nortch.app.util.Haptics
import kotlinx.coroutines.delay
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * The phone's volumes, ringer and screen brightness — read and set for the island.
 * Everything is guarded: a phone that refuses a change just keeps its old level.
 */
object SystemControls {
    /** Screenshots/tests only: levels by stream (-1 = brightness) and the ringer mode. */
    internal var preview: Map<Int, Float>? = null
    internal var previewRinger: Int? = null

    /** A volume 0–1 for [stream] (media, ring, notification, alarm, call). */
    fun volume(ctx: Context, stream: Int): Float = preview?.get(stream) ?: try {
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        am.getStreamVolume(stream) / limits(am, stream).first.toFloat()
    } catch (_: Throwable) {
        0f
    }

    /** Each stream's (max, min) steps: asked once, they never change. */
    private val limitCache = java.util.concurrent.ConcurrentHashMap<Int, Pair<Int, Int>>()

    private fun limits(am: AudioManager, stream: Int): Pair<Int, Int> = limitCache.getOrPut(stream) {
        am.getStreamMaxVolume(stream).coerceAtLeast(1) to (if (Build.VERSION.SDK_INT >= 28) am.getStreamMinVolume(stream) else 0)
    }

    /** Volume steps waiting to be set (stream → step); only the latest one for each is ever set. */
    private val pendingVolume = java.util.concurrent.ConcurrentHashMap<Int, Int>()
    private val pendingBrightness = java.util.concurrent.atomic.AtomicInteger(-1)
    private val lastStep = java.util.concurrent.ConcurrentHashMap<Int, Int>()
    private val writing = java.util.concurrent.atomic.AtomicBoolean(false)
    private val writer = java.util.concurrent.Executors.newSingleThreadExecutor()

    /** Set to true when Android refuses a change (usually Do Not Disturb). */
    val refused = kotlinx.coroutines.flow.MutableStateFlow(false)

    /** Reads where [stream] really is now (once, when a finger lands), so the next step is right. */
    fun sync(ctx: Context, stream: Int) {
        try {
            val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            lastStep[stream] = am.getStreamVolume(stream)
        } catch (_: Throwable) {
        }
    }

    /**
     * Sets [stream] to [level] (0–1) and returns the step it lands on (volumes go in steps),
     * straight away — Android is told in the background, only the newest step, so a finger
     * sliding fast never waits on it (that's what made the sliders stick on slower phones).
     */
    fun setVolume(ctx: Context, stream: Int, level: Float): Float {
        val app = ctx.applicationContext
        val am = try {
            app.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        } catch (_: Throwable) {
            return level
        }
        val (max, min) = try {
            limits(am, stream)
        } catch (_: Throwable) {
            return level
        }
        val step = (level * max).roundToInt().coerceIn(min, max)
        if (lastStep[stream] != step) {
            lastStep[stream] = step
            pendingVolume[stream] = step
            flush(app)
        }
        return step / max.toFloat()
    }

    private fun flush(app: Context) {
        if (!writing.compareAndSet(false, true)) return
        writer.execute {
            writing.set(false)
            val am = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            for ((stream, step) in pendingVolume.entries.toList()) {
                pendingVolume.remove(stream, step)
                try {
                    if (am.getStreamVolume(stream) != step) am.setStreamVolume(stream, step, 0)
                    if (am.getStreamVolume(stream) != step) {
                        // Some phones ignore a jump: walk there a step at a time.
                        var guard = 40
                        while (am.getStreamVolume(stream) != step && guard-- > 0) {
                            am.adjustStreamVolume(stream, if (am.getStreamVolume(stream) < step) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER, 0)
                        }
                    }
                } catch (_: SecurityException) {
                    refused.value = true
                } catch (_: Throwable) {
                }
            }
            val b = pendingBrightness.getAndSet(-1)
            if (b >= 0) try {
                val cr = app.contentResolver
                if (Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, 0) != Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL) {
                    Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
                }
                Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, b)
            } catch (_: Throwable) {
            }
        }
    }

    /** AudioManager.RINGER_MODE_NORMAL / VIBRATE / SILENT. */
    fun ringer(ctx: Context): Int = previewRinger ?: try {
        (ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager).ringerMode
    } catch (_: Throwable) {
        AudioManager.RINGER_MODE_NORMAL
    }

    fun setRinger(ctx: Context, mode: Int): Boolean = try {
        (ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager).ringerMode = mode
        true
    } catch (_: Throwable) {
        false
    }

    /** Android's own brightness steps (0–255 on most phones, up to 4095 on some). */
    private val maxBrightness: Int by lazy {
        val id = Resources.getSystem().getIdentifier("config_screenBrightnessSettingMaximum", "integer", "android")
        (if (id != 0) try {
            Resources.getSystem().getInteger(id)
        } catch (_: Throwable) {
            255
        } else 255).coerceAtLeast(1)
    }

    /** Brightness as you see it (0–1): the setting's steps are much finer at the dark end. */
    fun brightness(ctx: Context): Float = preview?.get(-1) ?: try {
        val b = Settings.System.getInt(ctx.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 0)
        sqrt((b / maxBrightness.toFloat()).coerceIn(0f, 1f))
    } catch (_: Throwable) {
        0.5f
    }

    /** Changing brightness needs "Modify system settings" (one switch, asked once). */
    fun canSetBrightness(ctx: Context): Boolean = if (preview != null) true else try {
        Settings.System.canWrite(ctx)
    } catch (_: Throwable) {
        false
    }

    /** Sets brightness (0–1, as you see it); written in the background like the volumes. */
    fun setBrightness(ctx: Context, level: Float) {
        val l = level.coerceIn(0f, 1f)
        pendingBrightness.set((l * l * maxBrightness).roundToInt().coerceIn(1, maxBrightness))
        flush(ctx.applicationContext)
    }

    fun autoBrightness(ctx: Context): Boolean = try {
        Settings.System.getInt(ctx.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, 0) == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
    } catch (_: Throwable) {
        false
    }

    fun setAutoBrightness(ctx: Context, on: Boolean) {
        try {
            Settings.System.putInt(
                ctx.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE,
                if (on) Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC else Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL,
            )
        } catch (_: Throwable) {
        }
    }

    /** Android's switch for "Modify system settings". */
    fun openBrightnessPermission(ctx: Context) {
        try {
            ctx.startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + ctx.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
        }
    }

    /** Do Not Disturb access, for Silent (Notification access usually covers it already). */
    fun openRingerPermission(ctx: Context) {
        try {
            ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
        }
    }
}

/** One row of the Controls tab. */
private class Ctl(val key: String, val label: String, val stream: Int, val tint: Color)

private val Volumes = listOf(
    Ctl("media", "Media", AudioManager.STREAM_MUSIC, Color(0xFF0A84FF)),
    Ctl("ring", "Ringtone", AudioManager.STREAM_RING, Color(0xFF30D158)),
    Ctl("notif", "Notifications", AudioManager.STREAM_NOTIFICATION, Color(0xFFBF5AF2)),
    Ctl("alarm", "Alarm", AudioManager.STREAM_ALARM, Color(0xFFFF453A)),
)

/** Everything the Controls tab shows, read together in the background. */
private class Levels(val bright: Float, val auto: Boolean, val canBright: Boolean, val ringer: Int, val vols: List<Float>)

private fun readLevels(ctx: Context) = Levels(
    SystemControls.brightness(ctx), SystemControls.autoBrightness(ctx), SystemControls.canSetBrightness(ctx), SystemControls.ringer(ctx),
    Volumes.map { SystemControls.volume(ctx, it.stream) },
)

/**
 * Brightness and every volume — media, ringtone, notifications, alarm — as big sliders you
 * slide along, plus Ring / Vibrate / Silent. They follow the volume buttons live. Levels
 * are read off the main thread, once per burst of changes, so sliding stays smooth on a
 * 3 GB phone.
 */
@Composable
internal fun ControlsTab() {
    val ctx = LocalContext.current
    val inspect = androidx.compose.ui.platform.LocalInspectionMode.current
    var tick by remember { mutableIntStateOf(0) }
    var levels by remember { mutableStateOf(if (inspect || SystemControls.preview != null) readLevels(ctx) else null) }
    // Anything changing elsewhere (volume buttons, auto-brightness) shows here: one read
    // after a burst of changes settles, in the background.
    LaunchedEffect(tick) {
        if (tick > 0) delay(90)
        levels = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { readLevels(ctx) }
    }
    DisposableEffect(Unit) {
        val main = Handler(Looper.getMainLooper())
        val obs = object : ContentObserver(main) {
            override fun onChange(selfChange: Boolean) {
                tick++
            }
        }
        val rec = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                tick++
            }
        }
        try {
            ctx.contentResolver.registerContentObserver(Settings.System.CONTENT_URI, true, obs)
            val f = IntentFilter(AudioManager.RINGER_MODE_CHANGED_ACTION).apply { addAction("android.media.VOLUME_CHANGED_ACTION") }
            if (Build.VERSION.SDK_INT >= 33) ctx.registerReceiver(rec, f, Context.RECEIVER_EXPORTED) else ctx.registerReceiver(rec, f)
        } catch (_: Exception) {
        }
        onDispose {
            try {
                ctx.contentResolver.unregisterContentObserver(obs)
                ctx.unregisterReceiver(rec)
            } catch (_: Exception) {
            }
        }
    }
    val l = levels
    val canBright = l?.canBright ?: true
    val auto = l?.auto ?: false
    val ringer = l?.ringer ?: AudioManager.RINGER_MODE_NORMAL
    val refused by SystemControls.refused.collectAsState()

    // (Scrolls only where the screen is too short for all of it.)
    val scroll = rememberScrollState()
    Column(Modifier.fillMaxSize().verticalScroll(scroll, enabled = scroll.maxValue in 1 until Int.MAX_VALUE), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Appear(0) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LevelSlider(
                    label = if (canBright) "Brightness" else "Brightness · tap to allow",
                    value = l?.bright ?: 0f,
                    tint = Color(0xFFFF9F0A),
                    icon = { v -> if (!canBright) Icons.Rounded.Lock else if (v < 0.5f) Icons.Rounded.BrightnessLow else Icons.Rounded.BrightnessHigh },
                    enabled = canBright,
                    onLocked = {
                        IslandEvents.close()
                        SystemControls.openBrightnessPermission(ctx)
                    },
                    modifier = Modifier.weight(1f),
                ) { v ->
                    SystemControls.setBrightness(ctx, v)
                    // Brightness is smooth (not in steps): a tick every 5%.
                    (v * 20).roundToInt() / 20f
                }
                Spacer(Modifier.width(7.dp))
                // Auto-brightness on/off.
                val on by animateColorAsState(chipBack(auto && canBright), tween(220), label = "auto")
                Box(
                    Modifier.size(42.dp).clip(RoundedCornerShape(21.dp)).chipGlass(21.dp, auto && canBright).background(on).clickable {
                        if (canBright) {
                            SystemControls.setAutoBrightness(ctx, !auto)
                            tick++
                        } else {
                            IslandEvents.close()
                            SystemControls.openBrightnessPermission(ctx)
                        }
                    },
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Rounded.BrightnessAuto, "Auto brightness", tint = chipInk(auto && canBright), modifier = Modifier.size(20.dp)) }
            }
        }
        Volumes.forEachIndexed { k, c ->
            Appear(k + 1) {
                LevelSlider(
                    label = c.label,
                    value = l?.vols?.getOrNull(k) ?: 0f,
                    tint = c.tint,
                    icon = { v -> volumeIcon(c, v, ringer) },
                    onStart = {
                        SystemControls.sync(ctx, c.stream)
                        SystemControls.volume(ctx, c.stream)
                    },
                ) { v -> SystemControls.setVolume(ctx, c.stream, v) }
            }
        }
        Appear(5) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
                RingerChip("Ring", Icons.Rounded.NotificationsActive, ringer == AudioManager.RINGER_MODE_NORMAL, Modifier.weight(1f)) {
                    if (!SystemControls.setRinger(ctx, AudioManager.RINGER_MODE_NORMAL)) SystemControls.refused.value = true
                    tick++
                }
                RingerChip("Vibrate", Icons.Rounded.Vibration, ringer == AudioManager.RINGER_MODE_VIBRATE, Modifier.weight(1f)) {
                    if (!SystemControls.setRinger(ctx, AudioManager.RINGER_MODE_VIBRATE)) SystemControls.refused.value = true
                    tick++
                }
                RingerChip("Silent", Icons.Rounded.NotificationsOff, ringer == AudioManager.RINGER_MODE_SILENT, Modifier.weight(1f)) {
                    if (!SystemControls.setRinger(ctx, AudioManager.RINGER_MODE_SILENT)) SystemControls.refused.value = true
                    tick++
                }
            }
        }
        Appear(6) { ToolsRow() }
        if (refused) Text(
            "Android needs Do Not Disturb access for that — tap here",
            color = Color(0xFFFFD60A), fontSize = 11.sp,
            modifier = Modifier.clickable {
                SystemControls.refused.value = false
                IslandEvents.close()
                SystemControls.openRingerPermission(ctx)
            },
        )
    }
}

/** The torch, and a timer: tap a time to start it, then add a minute, pause or stop it here. */
@Composable
private fun ToolsRow() {
    val ctx = LocalContext.current
    val view = LocalView.current
    val timer by IslandTimer.now.collectAsState()
    val torch by Torch.on.collectAsState()
    var noTorch by remember { mutableStateOf(false) }
    LaunchedEffect(noTorch) {
        if (noTorch) {
            delay(2500)
            noTorch = false
        }
    }
    DisposableEffect(Unit) {
        Torch.watch(ctx)
        onDispose { Torch.unwatch(ctx) }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        val lit by animateColorAsState(chipBack(torch), tween(200), label = "torch")
        Box(
            Modifier.width(48.dp).height(36.dp).clip(RoundedCornerShape(18.dp)).chipGlass(18.dp, torch).background(lit).clickable {
                Haptics.tick(view)
                if (!Torch.toggle(ctx)) noTorch = true
            },
            contentAlignment = Alignment.Center,
        ) { Icon(if (torch) Icons.Rounded.FlashlightOn else Icons.Rounded.FlashlightOff, "Flashlight", tint = chipInk(torch), modifier = Modifier.size(18.dp)) }
        val t = timer
        when {
            noTorch -> Text("The light isn't available right now", color = Color(0xFFFFD60A), fontSize = 11.5.sp, modifier = Modifier.weight(1f))
            t == null -> {
                Icon(Icons.Rounded.Timer, "Timer", tint = if (LocalKit.current != null) Color.White else TimerOrange, modifier = Modifier.padding(start = 4.dp).size(18.dp))
                listOf(1, 5, 10, 25).forEach { m ->
                    ToolChip("${m}m", Modifier.weight(1f)) {
                        Haptics.tick(view)
                        IslandTimer.start(ctx, m * 60_000L)
                    }
                }
            }
            else -> {
                Row(Modifier.weight(1.1f).padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Timer, null, tint = TimerOrange, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(5.dp))
                    TimerText(t)
                }
                val paused = t.fixed != null
                ToolChip("+1m", Modifier.weight(0.8f)) { IslandTimer.add(ctx, 60_000L) }
                ToolChip(if (paused) "Resume" else "Pause", Modifier.weight(1.1f)) { if (paused) IslandTimer.resume(ctx) else IslandTimer.pause(ctx) }
                ToolChip("Stop", Modifier.weight(0.9f), cardInk().bad) { IslandTimer.stop(ctx) }
            }
        }
    }
}

@Composable
private fun ToolChip(label: String, modifier: Modifier, color: Color = cardInk().main, onClick: () -> Unit) {
    Box(modifier.height(36.dp).clip(RoundedCornerShape(18.dp)).liquidGlass(18.dp).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Text(label, color = color, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

private fun volumeIcon(c: Ctl, v: Float, ringer: Int): ImageVector = when (c.key) {
    "media" -> if (v <= 0f) Icons.Rounded.MusicOff else Icons.Rounded.MusicNote
    "ring" -> when {
        ringer == AudioManager.RINGER_MODE_VIBRATE -> Icons.Rounded.Vibration
        v <= 0f || ringer == AudioManager.RINGER_MODE_SILENT -> Icons.Rounded.NotificationsOff
        else -> Icons.Rounded.PhoneInTalk
    }
    "notif" -> if (v <= 0f) Icons.Rounded.NotificationsOff else Icons.Rounded.Notifications
    "alarm" -> Icons.Rounded.Alarm
    else -> if (v <= 0f) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp
}

/** Each row slides up and fades in a moment after the one above it. */
@Composable
private fun Appear(index: Int, content: @Composable () -> Unit) {
    val inspect = androidx.compose.ui.platform.LocalInspectionMode.current
    val a = remember { Animatable(if (inspect) 1f else 0f) }
    LaunchedEffect(Unit) {
        delay(index * 35L)
        a.animateTo(1f, spring(dampingRatio = 0.8f, stiffness = 420f))
    }
    Box(Modifier.graphicsLayer {
        alpha = a.value.coerceIn(0f, 1f)
        translationY = (1f - a.value) * 14.dp.toPx()
    }) { content() }
}

/**
 * A big slider: slide anywhere along it to change the level. It moves with the finger (it
 * doesn't jump to where you touched, so a stray tap never blasts the volume), the fill
 * follows the finger smoothly even between volume steps, each real step ticks under the
 * finger, and it glides to changes made with the buttons.
 */
@Composable
private fun LevelSlider(
    label: String,
    value: Float,
    tint: Color,
    icon: (Float) -> ImageVector,
    modifier: Modifier = Modifier.fillMaxWidth(),
    enabled: Boolean = true,
    onLocked: () -> Unit = {},
    onStart: () -> Float? = { null },
    onChange: (Float) -> Float,
) {
    val view = LocalView.current
    val now by androidx.compose.runtime.rememberUpdatedState(value)
    val change by androidx.compose.runtime.rememberUpdatedState(onChange)
    val locked by androidx.compose.runtime.rememberUpdatedState(onLocked)
    val start0 by androidx.compose.runtime.rememberUpdatedState(onStart)
    var dragging by remember { mutableStateOf(false) }
    var live by remember { mutableFloatStateOf(value) }
    var landed by remember { mutableFloatStateOf(value) }
    val shown = if (dragging) live else value
    // While sliding the fill is the finger (no spring lag); after, it glides to the real level.
    val fill by animateFloatAsState(shown, if (dragging) androidx.compose.animation.core.snap() else spring(dampingRatio = 0.85f, stiffness = 300f), label = "fill")
    val pressed by animateFloatAsState(if (dragging) 1f else 0f, tween(140), label = "press")
    val kit = LocalKit.current
    Box(
        modifier
            .height(42.dp)
            .graphicsLayer {
                val s = 1f + 0.015f * pressed
                scaleX = s
                scaleY = s
            }
            .clip(RoundedCornerShape(21.dp))
            .liquidGlass(21.dp)
            .drawBehind {
                val w = (size.width * fill.coerceIn(0f, 1f)).coerceAtLeast(if (fill > 0f) size.height else 0f)
                if (w > 0f) drawRoundRect(
                    if (kit != null) Brush.verticalGradient(listOf(lerp(kit.fill, Color.White, 0.12f), kit.fill))
                    else Brush.horizontalGradient(listOf(lerp(tint, Color.Black, 0.15f), lerp(tint, Color.White, 0.18f)), endX = w),
                    size = Size(w, size.height), cornerRadius = CornerRadius(size.height / 2),
                )
            }
            .pointerInput(enabled) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    if (!enabled) {
                        // Wait for the lift, then ask for the permission.
                        while (true) {
                            val e = awaitPointerEvent()
                            e.changes.forEach { it.consume() }
                            if (e.changes.all { !it.pressed }) break
                        }
                        locked()
                        return@awaitEachGesture
                    }
                    val start = start0() ?: now
                    live = start
                    landed = start
                    dragging = true
                    try {
                        while (true) {
                            val e = awaitPointerEvent()
                            val c = e.changes.firstOrNull { it.id == down.id } ?: break
                            c.consume()
                            val v = (start + (c.position.x - down.position.x) / size.width).coerceIn(0f, 1f)
                            live = v
                            val got = change(v)
                            if (got != landed) {
                                landed = got
                                Haptics.tick(view)
                            }
                            if (!c.pressed) break
                        }
                    } finally {
                        dragging = false
                    }
                }
            },
    ) {
        val at = if (dragging) landed else shown
        if (kit == null) SliderWords(icon(at), label, at, Color.White)
        else {
            // The same words twice, meeting where the level is: light on the filled part, dark past it.
            val edge = remember { androidx.compose.ui.graphics.Path() }
            fun level(s: Size): androidx.compose.ui.graphics.Path {
                val w = (s.width * fill.coerceIn(0f, 1f)).coerceAtLeast(if (fill > 0f) s.height else 0f)
                edge.reset()
                edge.addRoundRect(androidx.compose.ui.geometry.RoundRect(0f, 0f, w, s.height, CornerRadius(s.height / 2)))
                return edge
            }
            SliderWords(icon(at), label, at, kit.ink.main, Modifier.drawWithContent { clipPath(level(size), androidx.compose.ui.graphics.ClipOp.Difference) { this@drawWithContent.drawContent() } })
            SliderWords(icon(at), label, at, kit.onFill, Modifier.drawWithContent { clipPath(level(size)) { this@drawWithContent.drawContent() } })
        }
    }
}

@Composable
private fun SliderWords(icon: ImageVector, label: String, at: Float, color: Color, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxSize().padding(horizontal = 13.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = color, modifier = Modifier.size(19.dp))
        Spacer(Modifier.width(9.dp))
        Text(label, color = color, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, modifier = Modifier.weight(1f))
        Text("${(at * 100).roundToInt()}%", color = color.copy(alpha = 0.8f), fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun RingerChip(label: String, icon: ImageVector, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val bg by animateColorAsState(chipBack(on), tween(220), label = "rb")
    val fg by animateColorAsState(chipInk(on), tween(220), label = "rf")
    Row(
        modifier.height(36.dp).clip(RoundedCornerShape(18.dp)).chipGlass(18.dp, on).background(bg).clickable(onClick = onClick),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = fg, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(5.dp))
        Text(label, color = fg, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
    }
}
