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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
        am.getStreamVolume(stream) / am.getStreamMaxVolume(stream).coerceAtLeast(1).toFloat()
    } catch (_: Throwable) {
        0f
    }

    /** Sets [stream] to [level] (0–1); returns the level it really landed on (volumes go in steps), or null if refused. */
    fun setVolume(ctx: Context, stream: Int, level: Float): Float? = try {
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val max = am.getStreamMaxVolume(stream).coerceAtLeast(1)
        val min = if (Build.VERSION.SDK_INT >= 28) am.getStreamMinVolume(stream) else 0
        val v = (level * max).roundToInt().coerceIn(min, max)
        if (am.getStreamVolume(stream) != v) am.setStreamVolume(stream, v, 0)
        am.getStreamVolume(stream) / max.toFloat()
    } catch (_: Throwable) {
        // Usually Do Not Disturb: turning the ringer all the way down needs that permission.
        null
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

    fun setBrightness(ctx: Context, level: Float) {
        try {
            val cr = ctx.contentResolver
            if (Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, 0) != Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL) {
                Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
            }
            val l = level.coerceIn(0f, 1f)
            Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, (l * l * maxBrightness).roundToInt().coerceIn(1, maxBrightness))
        } catch (_: Throwable) {
        }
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

/**
 * Brightness and every volume — media, ringtone, notifications, alarm — as big sliders you
 * slide along, plus Ring / Vibrate / Silent. They follow the volume buttons live.
 */
@Composable
internal fun ControlsTab() {
    val ctx = LocalContext.current
    // Anything changing elsewhere (volume buttons, auto-brightness, another app) shows here at once.
    var tick by remember { mutableIntStateOf(0) }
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
    @Suppress("UNUSED_EXPRESSION") tick
    val canBright = SystemControls.canSetBrightness(ctx)
    val auto = SystemControls.autoBrightness(ctx)
    val ringer = SystemControls.ringer(ctx)
    var refused by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Appear(0) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LevelSlider(
                    label = if (canBright) "Brightness" else "Brightness · tap to allow",
                    value = SystemControls.brightness(ctx),
                    tint = Color(0xFFFF9F0A),
                    icon = { v -> if (!canBright) Icons.Rounded.Lock else if (v < 0.5f) Icons.Rounded.BrightnessLow else Icons.Rounded.BrightnessHigh },
                    enabled = canBright,
                    onLocked = {
                        IslandEvents.close()
                        SystemControls.openBrightnessPermission(ctx)
                    },
                    modifier = Modifier.weight(1f),
                ) { v -> SystemControls.setBrightness(ctx, v); v }
                Spacer(Modifier.width(7.dp))
                // Auto-brightness on/off.
                val on by animateColorAsState(if (auto && canBright) Color.White else Color(0x26FFFFFF), tween(220), label = "auto")
                Box(
                    Modifier.size(42.dp).clip(RoundedCornerShape(21.dp)).background(on).clickable {
                        if (canBright) {
                            SystemControls.setAutoBrightness(ctx, !auto)
                            tick++
                        } else {
                            IslandEvents.close()
                            SystemControls.openBrightnessPermission(ctx)
                        }
                    },
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Rounded.BrightnessAuto, "Auto brightness", tint = if (auto && canBright) Color.Black else Color.White, modifier = Modifier.size(20.dp)) }
            }
        }
        Volumes.forEachIndexed { k, c ->
            Appear(k + 1) {
                LevelSlider(
                    label = c.label,
                    value = SystemControls.volume(ctx, c.stream),
                    tint = c.tint,
                    icon = { v -> volumeIcon(c, v, ringer) },
                ) { v ->
                    val got = SystemControls.setVolume(ctx, c.stream, v)
                    if (got == null) refused = true
                    got
                }
            }
        }
        Appear(5) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
                RingerChip("Ring", Icons.Rounded.NotificationsActive, ringer == AudioManager.RINGER_MODE_NORMAL, Modifier.weight(1f)) {
                    if (!SystemControls.setRinger(ctx, AudioManager.RINGER_MODE_NORMAL)) refused = true
                    tick++
                }
                RingerChip("Vibrate", Icons.Rounded.Vibration, ringer == AudioManager.RINGER_MODE_VIBRATE, Modifier.weight(1f)) {
                    if (!SystemControls.setRinger(ctx, AudioManager.RINGER_MODE_VIBRATE)) refused = true
                    tick++
                }
                RingerChip("Silent", Icons.Rounded.NotificationsOff, ringer == AudioManager.RINGER_MODE_SILENT, Modifier.weight(1f)) {
                    if (!SystemControls.setRinger(ctx, AudioManager.RINGER_MODE_SILENT)) refused = true
                    tick++
                }
            }
        }
        if (refused) Text(
            "Android needs Do Not Disturb access for that — tap here",
            color = Color(0xFFFFD60A), fontSize = 11.sp,
            modifier = Modifier.clickable {
                IslandEvents.close()
                SystemControls.openRingerPermission(ctx)
            },
        )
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
 * A big slider: slide anywhere along it to change the level (it moves with the finger, it
 * doesn't jump to where you touched, so a stray tap never blasts the volume). The fill
 * glides to changes made elsewhere; each step of the level ticks under the finger.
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
    onChange: (Float) -> Float?,
) {
    val view = LocalView.current
    val now by androidx.compose.runtime.rememberUpdatedState(value)
    val change by androidx.compose.runtime.rememberUpdatedState(onChange)
    val locked by androidx.compose.runtime.rememberUpdatedState(onLocked)
    var dragging by remember { mutableStateOf(false) }
    var live by remember { mutableFloatStateOf(value) }
    val shown = if (dragging) live else value
    val fill by animateFloatAsState(shown, if (dragging) spring(stiffness = 2000f) else spring(dampingRatio = 0.85f, stiffness = 300f), label = "fill")
    val pressed by animateFloatAsState(if (dragging) 1f else 0f, tween(140), label = "press")
    Box(
        modifier
            .height(42.dp)
            .graphicsLayer {
                val s = 1f + 0.015f * pressed
                scaleX = s
                scaleY = s
            }
            .clip(RoundedCornerShape(21.dp))
            .drawBehind {
                drawRoundRect(Color(0x24FFFFFF), cornerRadius = CornerRadius(size.height / 2))
                val w = (size.width * fill.coerceIn(0f, 1f)).coerceAtLeast(if (fill > 0f) size.height else 0f)
                if (w > 0f) drawRoundRect(
                    Brush.horizontalGradient(listOf(lerp(tint, Color.Black, 0.15f), lerp(tint, Color.White, 0.18f)), endX = w),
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
                    val start = now
                    var lastStep = Int.MIN_VALUE
                    live = start
                    dragging = true
                    try {
                        while (true) {
                            val e = awaitPointerEvent()
                            val c = e.changes.firstOrNull { it.id == down.id } ?: break
                            c.consume()
                            val v = (start + (c.position.x - down.position.x) / size.width).coerceIn(0f, 1f)
                            val got = change(v)
                            live = got ?: v
                            val step = ((got ?: v) * 20).toInt()
                            if (step != lastStep) {
                                if (lastStep != Int.MIN_VALUE) Haptics.tick(view)
                                lastStep = step
                            }
                            if (!c.pressed) break
                        }
                    } finally {
                        dragging = false
                    }
                }
            },
    ) {
        Row(Modifier.fillMaxHeight().padding(horizontal = 13.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon(shown), null, tint = Color.White, modifier = Modifier.size(19.dp))
            Spacer(Modifier.width(9.dp))
            Text(label, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, modifier = Modifier.weight(1f))
            Text("${(shown * 100).roundToInt()}%", color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun RingerChip(label: String, icon: ImageVector, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val bg by animateColorAsState(if (on) Color.White else Color(0x24FFFFFF), tween(220), label = "rb")
    val fg by animateColorAsState(if (on) Color.Black else Color.White, tween(220), label = "rf")
    Row(
        modifier.height(36.dp).clip(RoundedCornerShape(18.dp)).background(bg).clickable(onClick = onClick),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = fg, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(5.dp))
        Text(label, color = fg, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
    }
}
