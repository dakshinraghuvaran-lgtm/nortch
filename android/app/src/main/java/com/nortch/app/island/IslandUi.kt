package com.nortch.app.island

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.BrightnessHigh
import androidx.compose.material.icons.rounded.BrightnessLow
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.VolumeDown
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nortch.app.data.Apps
import com.nortch.app.data.Prefs
import com.nortch.app.media.Alert
import com.nortch.app.media.Beat
import com.nortch.app.media.MediaHub
import com.nortch.app.media.NowPlaying
import com.nortch.app.media.Notifs
import com.nortch.app.media.Progress
import com.nortch.app.ui.common.Art
import com.nortch.app.ui.widgets.KaraokeText
import com.nortch.app.ui.widgets.rememberLine
import com.nortch.app.ui.widgets.rememberPosition
import com.nortch.app.util.formatTime
import kotlinx.coroutines.delay
import kotlin.math.abs

private enum class View { NONE, IDLE, MEDIA, DOWNLOAD, EXPANDED, ALERT, DONE, CHARGING, SHOT, HUD }

/**
 * The island itself: a black pill around the camera that grows into whatever is
 * happening — music, a volume change, charging, a screenshot, a message, a download.
 */
@Composable
fun IslandUi(landscape: Boolean, onWindow: (w: Int, h: Int, touchable: Boolean, x: Int, y: Int) -> Unit) {
    val ctx = LocalContext.current
    val s by Prefs.settings.collectAsState()
    val np by MediaHub.now.collectAsState()
    val moment by IslandEvents.moment.collectAsState()
    val expanded by IslandEvents.expanded.collectAsState()
    val alert by Notifs.alert.collectAsState()
    val progress by Notifs.progress.collectAsState()
    val density = LocalDensity.current
    val screenW = LocalConfiguration.current.screenWidthDp.dp
    val i = s.island

    // Moments come and go by themselves.
    LaunchedEffect(moment) {
        val m = moment ?: return@LaunchedEffect
        delay(
            when (m) {
                is Moment.Hud -> 1500
                is Moment.Charging -> 3200
                is Moment.Shot -> 6500
            }
        )
        IslandEvents.clear(m)
    }
    LaunchedEffect(alert) {
        val a = alert ?: return@LaunchedEffect
        delay(4500)
        if (Notifs.alert.value === a) Notifs.alert.value = null
    }
    LaunchedEffect(progress?.done) {
        val p = progress ?: return@LaunchedEffect
        if (!p.done) return@LaunchedEffect
        delay(3500)
        if (Notifs.progress.value === p) Notifs.progress.value = null
    }
    LaunchedEffect(expanded) {
        if (expanded) {
            delay(9000)
            IslandEvents.expanded.value = false
        }
    }
    // Paused music stays in the island for a little while.
    var showPaused by remember { mutableStateOf(true) }
    LaunchedEffect(np?.playing, np?.key) {
        showPaused = true
        if (np?.playing == false) {
            delay(10_000)
            showPaused = false
        }
    }

    val hidden = !i.enabled || (landscape && i.hideLandscape)
    val mediaOn = np != null && np!!.title.isNotBlank() && (np!!.playing || showPaused)
    val view = when {
        hidden -> View.NONE
        moment is Moment.Hud && i.hud -> View.HUD
        moment is Moment.Shot -> View.SHOT
        moment is Moment.Charging -> View.CHARGING
        progress?.done == true && i.downloads -> View.DONE
        alert != null && i.notifications -> View.ALERT
        expanded && mediaOn -> View.EXPANDED
        mediaOn -> View.MEDIA
        progress != null && i.downloads -> View.DOWNLOAD
        i.idlePill -> View.IDLE
        else -> View.NONE
    }
    val pos = rememberPosition(if (view == View.MEDIA || view == View.EXPANDED) np else null)
    val line = if (i.liveLyrics && (view == View.MEDIA || view == View.EXPANDED)) rememberLine(np, pos)?.first else null
    val lyricOn = line != null && line.line.isNotEmpty()

    val w0 = i.width.dp
    val h0 = i.height.dp
    val wide = (screenW - 20.dp).coerceAtMost(420.dp)
    val (tw, th) = when (view) {
        View.NONE -> 0.dp to 0.dp
        View.IDLE -> w0 to h0
        View.MEDIA -> (if (lyricOn) (w0 + 210.dp).coerceAtMost(screenW - 24.dp) else w0 + 104.dp) to h0
        View.DOWNLOAD -> (w0 + 80.dp) to h0
        View.HUD -> 250.dp.coerceAtMost(screenW - 24.dp) to 46.dp
        View.CHARGING -> 260.dp.coerceAtMost(screenW - 24.dp) to 48.dp
        View.DONE -> 280.dp.coerceAtMost(screenW - 24.dp) to 52.dp
        View.ALERT -> wide to 76.dp
        View.SHOT -> 280.dp.coerceAtMost(screenW - 24.dp) to 176.dp
        View.EXPANDED -> wide to 196.dp
    }
    val spring = spring<Dp>(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow)
    val aw by animateDpAsState(tw, spring, label = "w")
    val ah by animateDpAsState(th, spring, label = "h")
    val radius = if (th <= 56.dp) th / 2 else 38.dp
    val ar by animateDpAsState(radius, spring, label = "r")

    // The window: grows at once, shrinks when the animation has finished (so taps
    // around the island reach the app below).
    val glow = 12.dp
    val win = remember { arrayOf(0.dp, 0.dp) }
    val settled = abs((aw - tw).value) < 0.5f && abs((ah - th).value) < 0.5f
    val needW = tw + glow * 2
    val needH = th + glow
    if (needW > win[0] || needH > win[1] || settled) {
        win[0] = maxOf(needW, if (settled) 0.dp else win[0])
        win[1] = maxOf(needH, if (settled) 0.dp else win[1])
    }
    val winW = win[0]
    val winH = win[1]
    val touchable = view != View.NONE && view != View.IDLE
    LaunchedEffect(winW, winH, touchable, i.offsetX, i.offsetY, view == View.NONE) {
        with(density) {
            if (view == View.NONE && settled) onWindow(1, 1, false, 0, 0)
            else onWindow(winW.roundToPx(), winH.roundToPx(), touchable, i.offsetX.dp.roundToPx(), i.offsetY.dp.roundToPx())
        }
    }

    // Beat glow while music plays.
    val glowOn = i.beatGlow && np?.playing == true && (view == View.MEDIA || view == View.EXPANDED)
    DisposableEffect(glowOn) {
        if (glowOn) Beat.acquire(ctx)
        onDispose { if (glowOn) Beat.release() }
    }
    val level by Beat.level.collectAsState()
    val tint = np?.color?.let { Color(it) } ?: Color.White

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        if (aw > 1.dp && ah > 1.dp) Box(
            Modifier
                .size(aw, ah)
                .then(if (glowOn && level > 0.05f) Modifier.shadow((4 + 18 * level).dp, RoundedCornerShape(ar), ambientColor = tint, spotColor = tint) else Modifier)
                .clip(RoundedCornerShape(ar))
                .background(Color.Black)
                .pointerInput(view) {
                    detectTapGestures(
                        onTap = {
                            when (view) {
                                View.MEDIA -> IslandEvents.expanded.value = true
                                View.EXPANDED -> IslandEvents.expanded.value = false
                                View.ALERT -> alert?.let {
                                    Notifs.open(it)
                                    Notifs.alert.value = null
                                }
                                View.DOWNLOAD, View.DONE -> progress?.let { p ->
                                    ctx.packageManager.getLaunchIntentForPackage(p.pkg)?.let { ctx.startActivity(it.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
                                    if (p.done) Notifs.progress.value = null
                                }
                                else -> {}
                            }
                        },
                        onLongPress = { if (view == View.MEDIA || view == View.EXPANDED) MediaHub.openApp(ctx) },
                    )
                }
                .pointerInput(view) {
                    var total = 0f
                    detectVerticalDragGestures(onDragEnd = {
                        if (total < -30) when (view) {
                            View.ALERT -> Notifs.alert.value = null
                            View.EXPANDED -> IslandEvents.expanded.value = false
                            View.SHOT, View.HUD, View.CHARGING -> moment?.let { IslandEvents.clear(it) }
                            View.DONE -> Notifs.progress.value = null
                            else -> {}
                        } else if (total > 30 && view == View.MEDIA) IslandEvents.expanded.value = true
                        total = 0f
                    }) { _, d -> total += d }
                },
            contentAlignment = Alignment.Center,
        ) {
            AnimatedContent(view, transitionSpec = { (fadeIn(tween(220, 90)) + scaleIn(initialScale = 0.92f, animationSpec = tween(260, 60))) togetherWith fadeOut(tween(90)) }, label = "island") { v ->
                when (v) {
                    View.MEDIA -> MediaCompact(np!!, line?.line.orEmpty(), line?.progress ?: 0f, lyricOn)
                    View.EXPANDED -> Expanded(np!!, pos, line?.line.orEmpty(), line?.progress ?: 0f)
                    View.HUD -> (moment as? Moment.Hud)?.let { HudView(it) }
                    View.CHARGING -> (moment as? Moment.Charging)?.let { ChargingView(it.level) }
                    View.SHOT -> (moment as? Moment.Shot)?.let { ShotView(it) }
                    View.ALERT -> alert?.let { AlertView(it) }
                    View.DOWNLOAD -> progress?.let { DownloadCompact(it) }
                    View.DONE -> progress?.let { DoneView(it) }
                    else -> Box(Modifier.fillMaxSize())
                }
            }
        }
    }
}

@Composable
private fun MediaCompact(n: NowPlaying, lyric: String, progress: Float, lyricOn: Boolean) {
    Row(Modifier.fillMaxSize().padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Art(n.art, Modifier.size(24.dp), RoundedCornerShape(7.dp))
        Spacer(Modifier.weight(1f))
        if (lyricOn) {
            Box(Modifier.weight(8f).padding(horizontal = 6.dp), contentAlignment = Alignment.CenterEnd) {
                AnimatedContent(lyric, transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(120)) }, label = "ly") { t ->
                    KaraokeText(t, progress, 12.5.sp, maxLines = 1, weight = FontWeight.SemiBold)
                }
            }
        } else Bars(n.playing, Color(n.color))
    }
}

/** Little music bars: the real levels when the visualizer is on, else a gentle dance. */
@Composable
private fun Bars(playing: Boolean, color: Color) {
    val bands by Beat.bands.collectAsState()
    val t by rememberInfiniteTransition(label = "bars").animateFloat(0f, 1f, infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Reverse), label = "t")
    val real = bands.any { it > 0.02f }
    Canvas(Modifier.size(width = 22.dp, height = 16.dp)) {
        val n = 4
        val bw = size.width / (n * 2 - 1)
        for (k in 0 until n) {
            val v = when {
                !playing -> 0.18f
                real -> bands[(k * 5 + 1).coerceAtMost(bands.size - 1)].coerceIn(0.12f, 1f)
                else -> 0.25f + 0.75f * abs(kotlin.math.sin((t + k * 0.27f) * Math.PI)).toFloat()
            }
            val h = size.height * v
            drawLine(color, androidx.compose.ui.geometry.Offset(bw * (k * 2) + bw / 2, size.height / 2 - h / 2), androidx.compose.ui.geometry.Offset(bw * (k * 2) + bw / 2, size.height / 2 + h / 2), strokeWidth = bw, cap = StrokeCap.Round)
        }
    }
}

@Composable
private fun Expanded(n: NowPlaying, pos: Long, lyric: String, progress: Float) {
    val ctx = LocalContext.current
    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Art(n.art, Modifier.size(56.dp).clickable { MediaHub.openApp(ctx) }, RoundedCornerShape(12.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(n.title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(n.artist, color = Color.White.copy(alpha = 0.6f), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Bars(n.playing, Color(n.color))
        }
        Spacer(Modifier.height(8.dp))
        Box(Modifier.fillMaxWidth().height(22.dp)) {
            if (lyric.isNotEmpty()) KaraokeText(lyric, progress, 14.sp, maxLines = 1, weight = FontWeight.SemiBold)
        }
        Spacer(Modifier.weight(1f))
        if (n.durationMs > 0) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(formatTime(pos), color = Color.White.copy(alpha = 0.5f), fontSize = 10.sp)
                Box(
                    Modifier.weight(1f).padding(horizontal = 8.dp).height(16.dp).pointerInput(n.durationMs) {
                        detectTapGestures { o -> MediaHub.seek((o.x / size.width * n.durationMs).toLong()) }
                    },
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(Color(0x33FFFFFF))) {
                        Box(Modifier.fillMaxWidth((pos / n.durationMs.toFloat()).coerceIn(0f, 1f)).fillMaxHeight().background(Color.White))
                    }
                }
                Text("-" + formatTime(n.durationMs - pos), color = Color.White.copy(alpha = 0.5f), fontSize = 10.sp)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.SkipPrevious, "Previous", tint = Color.White, modifier = Modifier.size(34.dp).clickable { MediaHub.previous() })
            Icon(if (n.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Play/pause", tint = Color.White, modifier = Modifier.size(42.dp).clickable { MediaHub.toggle() })
            Icon(Icons.Rounded.SkipNext, "Next", tint = Color.White, modifier = Modifier.size(34.dp).clickable { MediaHub.next() })
        }
    }
}

@Composable
private fun HudView(h: Moment.Hud) {
    val icon: ImageVector = when (h.kind) {
        "brightness" -> if (h.level > 0.5f) Icons.Rounded.BrightnessHigh else Icons.Rounded.BrightnessLow
        "ringer" -> when (h.label) {
            "Silent" -> Icons.Rounded.NotificationsOff
            "Vibrate" -> Icons.Rounded.Vibration
            else -> Icons.Rounded.NotificationsActive
        }
        else -> when {
            h.level <= 0f -> Icons.Rounded.VolumeOff
            h.level < 0.5f -> Icons.Rounded.VolumeDown
            else -> Icons.Rounded.VolumeUp
        }
    }
    val lv by androidx.compose.animation.core.animateFloatAsState(h.level, tween(140), label = "lv")
    Row(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        if (h.kind == "ringer") Text(h.label, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        else {
            Box(Modifier.weight(1f).height(6.dp).clip(RoundedCornerShape(3.dp)).background(Color(0x33FFFFFF))) {
                Box(Modifier.fillMaxWidth(lv.coerceIn(0f, 1f)).fillMaxHeight().background(Color.White))
            }
            Spacer(Modifier.width(10.dp))
            Text("${(h.level * 100).toInt()}", color = Color.White.copy(alpha = 0.8f), fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = Modifier.width(28.dp))
        }
    }
}

@Composable
private fun ChargingView(level: Int) {
    val color = if (level < 20) Color(0xFFFF453A) else Color(0xFF30D158)
    Row(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.Bolt, null, tint = color, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(8.dp))
        Text("Charging", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        Text("$level%", color = color, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.width(8.dp))
        Box(Modifier.size(width = 28.dp, height = 14.dp).clip(RoundedCornerShape(4.dp)).background(Color(0x33FFFFFF))) {
            Box(Modifier.fillMaxWidth(level / 100f).fillMaxHeight().background(color))
        }
    }
}

@Composable
private fun ShotView(m: Moment.Shot) {
    val svc = IslandService.instance
    Row(Modifier.fillMaxSize().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.fillMaxHeight().width(86.dp).clip(RoundedCornerShape(14.dp)).background(Color(0xFF2C2C2E)).clickable {
            svc?.edit(m.uri)
            IslandEvents.clear(m)
        }) {
            m.image?.let { Image(it, "Screenshot", Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Screenshot", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            ShotButton(Icons.Rounded.Share, "Share") {
                svc?.share(m.uri)
                IslandEvents.clear(m)
            }
            ShotButton(Icons.Rounded.Edit, "Edit") {
                svc?.edit(m.uri)
                IslandEvents.clear(m)
            }
            if (android.os.Build.VERSION.SDK_INT >= 30) ShotButton(Icons.Rounded.Delete, "Delete") {
                svc?.delete(m.uri)
                IslandEvents.clear(m)
            }
        }
    }
}

@Composable
private fun ShotButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Color(0x26FFFFFF)).clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, color = Color.White, fontSize = 13.sp)
    }
}

@Composable
private fun AlertView(a: Alert) {
    val s by Prefs.settings.collectAsState()
    val app = remember(a.pkg) { Apps.list.value.firstOrNull { it.pkg == a.pkg } }
    Row(Modifier.fillMaxSize().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        if (a.icon != null) Image(a.icon, null, Modifier.size(44.dp).clip(CircleShape), contentScale = ContentScale.Crop)
        else if (app != null) com.nortch.app.ui.common.AppIconImage(app, 44.dp, s.iconShape)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(a.title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                if (app != null) Text(app.label, color = Color.White.copy(alpha = 0.45f), fontSize = 11.sp, maxLines = 1)
            }
            Text(a.text, color = Color.White.copy(alpha = 0.75f), fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun DownloadCompact(p: Progress) {
    val f = if (p.max > 0) p.progress / p.max.toFloat() else 0f
    Row(Modifier.fillMaxSize().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.Download, null, tint = Color(0xFF0A84FF), modifier = Modifier.size(18.dp))
        Spacer(Modifier.weight(1f))
        if (!p.indeterminate) Text("${(f * 100).toInt()}%", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.width(6.dp))
        Canvas(Modifier.size(18.dp)) {
            drawArc(Color(0x33FFFFFF), 0f, 360f, false, style = Stroke(5f))
            drawArc(Color(0xFF0A84FF), -90f, if (p.indeterminate) 90f else 360f * f, false, style = Stroke(5f, cap = StrokeCap.Round))
        }
    }
}

@Composable
private fun DoneView(p: Progress) {
    Row(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.CheckCircle, null, tint = Color(0xFF30D158), modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text("Done", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(p.title, color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(Icons.Rounded.Close, "Close", tint = Color.White.copy(alpha = 0.5f), modifier = Modifier.size(18.dp).clickable { Notifs.progress.value = null })
    }
}
