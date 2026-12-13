package com.nortch.app.ui.widgets

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nortch.app.data.Prefs
import com.nortch.app.data.WidgetItem
import com.nortch.app.ui.theme.LocalAccent
import com.nortch.app.ui.theme.Ui
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

val GRADIENTS = linkedMapOf(
    "aurora" to listOf(Color(0xFF7F5AF0), Color(0xFF2CB67D)),
    "sunset" to listOf(Color(0xFFFF6A3D), Color(0xFFFF2E63), Color(0xFF7B2FF7)),
    "ocean" to listOf(Color(0xFF0093E9), Color(0xFF80D0C7)),
    "candy" to listOf(Color(0xFFF093FB), Color(0xFFF5576C)),
    "forest" to listOf(Color(0xFF134E5E), Color(0xFF71B280)),
    "night" to listOf(Color(0xFF141E30), Color(0xFF243B55)),
    "fire" to listOf(Color(0xFFF12711), Color(0xFFF5AF19)),
    "mono" to listOf(Color(0xFF3A3A3C), Color(0xFF1C1C1E)),
)

fun gradientOf(name: String?) = GRADIENTS[name] ?: GRADIENTS["aurora"]!!

/** The time, ticking every [everyMs] (aligned to the second). */
@Composable
fun rememberNow(everyMs: Long = 1000): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(everyMs) {
        while (true) {
            now = System.currentTimeMillis()
            delay(everyMs - now % everyMs)
        }
    }
    return now
}

private fun fmt(pattern: String, t: Long, tz: TimeZone? = null) = SimpleDateFormat(pattern, Locale.getDefault()).apply { if (tz != null) timeZone = tz }.format(Date(t))

@Composable
fun timePattern() = if (Prefs.settings.collectAsState().value.clock24) "HH:mm" else "h:mm"

@Composable
fun DigitalClock(w: WidgetItem) {
    val now = rememberNow()
    val colors = gradientOf(w.opts["style"] ?: "aurora")
    val sec = Calendar.getInstance().apply { timeInMillis = now }.get(Calendar.SECOND)
    val pattern = timePattern()
    Box(Modifier.fillMaxSize().background(Brush.linearGradient(colors)).padding(16.dp)) {
        Column(Modifier.align(Alignment.CenterStart)) {
            Text(fmt("EEEE, d MMMM", now), color = Color.White.copy(alpha = 0.85f), fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text(fmt(pattern, now), color = Color.White, fontSize = if (w.size == "small") 48.sp else 64.sp, fontWeight = FontWeight.Bold, letterSpacing = (-1).sp)
        }
        if (w.opts["seconds"] != "false") {
            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(Color(0x33FFFFFF))) {
                Box(Modifier.fillMaxWidth(sec / 59f).fillMaxHeight().background(Color.White.copy(alpha = 0.9f)))
            }
        }
    }
}

@Composable
fun AnalogClock(w: WidgetItem) {
    val now = rememberNow()
    val accent = LocalAccent.current
    val face = w.opts["face"] ?: "glass"
    val bg = when (face) {
        "light" -> Color(0xFFF2F2F7)
        "dark" -> Color(0xFF111113)
        else -> Color.Transparent
    }
    val ink = if (face == "light") Color(0xFF1C1C1E) else Color.White
    val c = Calendar.getInstance().apply { timeInMillis = now }
    val h = c.get(Calendar.HOUR) + c.get(Calendar.MINUTE) / 60f
    val m = c.get(Calendar.MINUTE) + c.get(Calendar.SECOND) / 60f
    val s = c.get(Calendar.SECOND).toFloat()
    Box(Modifier.fillMaxSize().padding(12.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxHeight().aspectRatio(1f).clip(CircleShape).background(bg)) {
            val r = size.minDimension / 2
            val ctr = center
            for (i in 0 until 60) {
                val a = i / 60f * 2 * PI.toFloat()
                val long = i % 5 == 0
                val r0 = r * if (long) 0.82f else 0.9f
                drawLine(ink.copy(alpha = if (long) 0.9f else 0.35f), Offset(ctr.x + r0 * sin(a), ctr.y - r0 * cos(a)), Offset(ctr.x + r * 0.95f * sin(a), ctr.y - r * 0.95f * cos(a)), strokeWidth = if (long) 3f else 1.5f, cap = StrokeCap.Round)
            }
            rotate(h * 30f) { drawLine(ink, ctr, Offset(ctr.x, ctr.y - r * 0.5f), strokeWidth = r * 0.07f, cap = StrokeCap.Round) }
            rotate(m * 6f) { drawLine(ink, ctr, Offset(ctr.x, ctr.y - r * 0.75f), strokeWidth = r * 0.05f, cap = StrokeCap.Round) }
            rotate(s * 6f) { drawLine(accent, Offset(ctr.x, ctr.y + r * 0.12f), Offset(ctr.x, ctr.y - r * 0.82f), strokeWidth = r * 0.022f, cap = StrokeCap.Round) }
            drawCircle(accent, r * 0.05f, ctr)
        }
    }
}

@Composable
fun FlipClock(w: WidgetItem) {
    val now = rememberNow()
    val pattern = if (Prefs.settings.collectAsState().value.clock24) "HHmm" else "hhmm"
    val digits = fmt(pattern, now)
    val colors = gradientOf(w.opts["style"] ?: "mono")
    Row(Modifier.fillMaxSize().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        digits.forEachIndexed { i, ch ->
            if (i == 2) Text(":", color = Color.White, fontSize = 44.sp, fontWeight = FontWeight.Bold)
            Box(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(16.dp)).background(Brush.verticalGradient(colors)), contentAlignment = Alignment.Center) {
                AnimatedContent(ch, transitionSpec = { (slideInVertically { -it } + fadeIn()) togetherWith (slideOutVertically { it } + fadeOut()) }, label = "flip") { d ->
                    Text(d.toString(), color = Color.White, fontSize = 64.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0x55000000)))
            }
        }
    }
}

/** A clock on a living, moving background (drawn, so it costs almost nothing). */
@Composable
fun LiveClock(w: WidgetItem) {
    val now = rememberNow()
    val scene = w.opts["scene"] ?: "aurora"
    val t by rememberInfiniteTransition(label = "live").animateFloat(0f, 1f, infiniteRepeatable(tween(14000, easing = LinearEasing), RepeatMode.Restart), label = "t")
    val colors = gradientOf(when (scene) {
        "stars" -> "night"
        "waves" -> "ocean"
        "sunset" -> "sunset"
        else -> "aurora"
    })
    Box(Modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize()) {
            drawRect(Brush.linearGradient(colors))
            val a = t * 2 * PI.toFloat()
            when (scene) {
                "stars" -> for (i in 0 until 40) {
                    val x = ((i * 73) % 100) / 100f * size.width
                    val y = ((i * 37) % 100) / 100f * size.height
                    val tw = (sin(a * 3 + i) + 1) / 2
                    drawCircle(Color.White.copy(alpha = 0.3f + 0.7f * tw), 1.5f + 1.5f * tw, Offset(x, y))
                }
                "waves" -> for (k in 0 until 3) {
                    val path = androidx.compose.ui.graphics.Path()
                    val base = size.height * (0.55f + k * 0.13f)
                    path.moveTo(0f, size.height)
                    var x = 0f
                    while (x <= size.width) {
                        path.lineTo(x, base + sin(x / size.width * 2 * PI.toFloat() * 1.5f + a + k) * 12f)
                        x += 8f
                    }
                    path.lineTo(size.width, size.height)
                    path.close()
                    drawPath(path, Color.White.copy(alpha = 0.12f + k * 0.05f))
                }
                else -> {
                    drawCircle(Color.White.copy(alpha = 0.18f), size.minDimension * 0.6f, Offset(size.width * (0.3f + 0.2f * cos(a)), size.height * (0.4f + 0.25f * sin(a))))
                    drawCircle(Color(0x66FF2E63), size.minDimension * 0.45f, Offset(size.width * (0.75f + 0.15f * sin(a)), size.height * (0.7f + 0.2f * cos(a * 2))))
                }
            }
        }
        Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(fmt(timePattern(), now), style = Ui.OnWallpaper, fontSize = if (w.size == "small") 40.sp else 58.sp, fontWeight = FontWeight.Bold)
            Text(fmt("EEE d MMM", now), style = Ui.OnWallpaper, fontSize = 14.sp)
        }
    }
}

@Composable
fun WorldClock(w: WidgetItem) {
    val now = rememberNow(30_000)
    val zones = (w.opts["zones"] ?: "Asia/Kolkata,Europe/London,America/New_York").split(",").filter { it.isNotBlank() }.take(4)
    Row(Modifier.fillMaxSize().padding(14.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
        zones.forEach { z ->
            val tz = TimeZone.getTimeZone(z)
            val hour = Calendar.getInstance(tz).apply { timeInMillis = now }.get(Calendar.HOUR_OF_DAY)
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(54.dp).clip(CircleShape).background(if (hour in 6..18) Color(0xFFF2F2F7) else Color(0xFF1C1C1E)), contentAlignment = Alignment.Center) {
                    Text(fmt("HH:mm", now, tz), color = if (hour in 6..18) Color.Black else Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.height(6.dp))
                Text(z.substringAfterLast('/').replace('_', ' '), color = Ui.Ink, fontSize = 12.sp)
            }
        }
    }
}

@Composable
fun DateWidget(@Suppress("UNUSED_PARAMETER") w: WidgetItem) {
    val now = rememberNow(60_000)
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text(fmt("EEEE", now).uppercase(), color = Ui.Red, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        Text(fmt("d", now), color = Ui.Ink, fontSize = 64.sp, fontWeight = FontWeight.Light)
        Text(fmt("MMMM yyyy", now), color = Ui.InkDim, fontSize = 13.sp)
    }
}

@Composable
fun CalendarWidget(w: WidgetItem) {
    val now = rememberNow(60_000)
    val c = Calendar.getInstance().apply { timeInMillis = now }
    val today = c.get(Calendar.DAY_OF_MONTH)
    val first = (c.clone() as Calendar).apply { set(Calendar.DAY_OF_MONTH, 1) }
    val lead = (first.get(Calendar.DAY_OF_WEEK) - first.firstDayOfWeek + 7) % 7
    val days = c.getActualMaximum(Calendar.DAY_OF_MONTH)
    val accent = LocalAccent.current
    Row(Modifier.fillMaxSize().padding(12.dp)) {
        if (w.size == "medium") {
            Column(Modifier.width(110.dp).padding(end = 10.dp)) {
                Text(fmt("EEEE", now).uppercase(), color = Ui.Red, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Text(today.toString(), color = Ui.Ink, fontSize = 52.sp, fontWeight = FontWeight.Light)
            }
        }
        Column(Modifier.weight(1f)) {
            Text(fmt("MMMM", now), color = Ui.Red, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            val cells = lead + days
            val rows = (cells + 6) / 7
            for (r in 0 until rows) {
                Row(Modifier.fillMaxWidth().weight(1f)) {
                    for (col in 0 until 7) {
                        val d = r * 7 + col - lead + 1
                        Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                            if (d in 1..days) {
                                val on = d == today
                                Box(Modifier.size(20.dp).clip(CircleShape).background(if (on) accent else Color.Transparent), contentAlignment = Alignment.Center) {
                                    Text(d.toString(), color = if (on) Color.White else Ui.Ink, fontSize = 10.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ProgressWidget(w: WidgetItem) {
    val now = rememberNow(60_000)
    val c = Calendar.getInstance().apply { timeInMillis = now }
    val dayP = (c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE)) / 1440f
    val yearP = (c.get(Calendar.DAY_OF_YEAR) - 1 + dayP) / c.getActualMaximum(Calendar.DAY_OF_YEAR)
    val monthP = (c.get(Calendar.DAY_OF_MONTH) - 1 + dayP) / c.getActualMaximum(Calendar.DAY_OF_MONTH)
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.SpaceEvenly) {
        Bar("Today", dayP)
        if (w.size == "medium") Bar(fmt("MMMM", now), monthP)
        Bar(fmt("yyyy", now), yearP)
    }
}

@Composable
private fun Bar(label: String, p: Float) {
    Column {
        Row {
            Text(label, color = Ui.Ink, fontSize = 13.sp, modifier = Modifier.weight(1f))
            Text("${(p * 100).toInt()}%", color = Ui.InkDim, fontSize = 13.sp)
        }
        Spacer(Modifier.height(5.dp))
        Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(Color(0x22FFFFFF))) {
            Box(Modifier.fillMaxWidth(p.coerceIn(0f, 1f)).fillMaxHeight().background(LocalAccent.current))
        }
    }
}

@Composable
fun CountdownWidget(w: WidgetItem) {
    val now = rememberNow(60_000)
    val title = w.opts["title"] ?: "New Year"
    val target = try {
        SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(w.opts["date"] ?: "")!!.time
    } catch (_: Exception) {
        Calendar.getInstance().apply { set(Calendar.YEAR, get(Calendar.YEAR) + 1); set(Calendar.DAY_OF_YEAR, 1); set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0) }.timeInMillis
    }
    val days = floor((target - now) / 86_400_000.0).toLong()
    Box(Modifier.fillMaxSize().background(Brush.linearGradient(gradientOf(w.opts["style"] ?: "sunset"))).padding(16.dp)) {
        Column(Modifier.align(Alignment.BottomStart)) {
            Text(if (days >= 0) days.toString() else "🎉", color = Color.White, fontSize = 52.sp, fontWeight = FontWeight.Bold)
            Text(if (days >= 0) "days until $title" else title, color = Color.White.copy(alpha = 0.9f), fontSize = 14.sp)
        }
    }
}

@Composable
fun MoonWidget(@Suppress("UNUSED_PARAMETER") w: WidgetItem) {
    val now = rememberNow(3_600_000)
    // Days since a known new moon (6 Jan 2000 18:14 UTC), in synodic months.
    val age = ((now / 86_400_000.0 - 10962.76) % 29.530589 + 29.530589) % 29.530589
    val phase = age / 29.530589
    val name = when {
        age < 1.84 -> "New Moon"
        age < 5.53 -> "Waxing Crescent"
        age < 9.22 -> "First Quarter"
        age < 12.91 -> "Waxing Gibbous"
        age < 16.61 -> "Full Moon"
        age < 20.30 -> "Waning Gibbous"
        age < 23.99 -> "Last Quarter"
        age < 27.68 -> "Waning Crescent"
        else -> "New Moon"
    }
    Column(Modifier.fillMaxSize().padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Canvas(Modifier.size(72.dp)) {
            val r = size.minDimension / 2
            val moon = androidx.compose.ui.graphics.Path().apply { addOval(androidx.compose.ui.geometry.Rect(center, r)) }
            clipPath(moon) {
                drawCircle(Color(0xFFF2F2E6), r)
                // The shadow slides across: off to the left while waxing, back in from the right while waning.
                val dx = if (phase < 0.5) -2 * r * (phase / 0.5).toFloat() else 2 * r * (1 - (phase - 0.5) / 0.5).toFloat()
                drawCircle(Color(0xFF2C2C2E), r * 1.02f, Offset(center.x + dx, center.y))
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(name, color = Ui.Ink, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        Text("${age.toInt()} days", color = Ui.InkDim, fontSize = 12.sp)
    }
}

@Composable
fun FocusWidget(w: WidgetItem) {
    val key = "focus:${w.id}"
    val minutes = w.opts["minutes"]?.toIntOrNull() ?: 25
    var end by remember { mutableLongStateOf(Prefs.long("$key:end")) }
    var left by remember { mutableLongStateOf(Prefs.long("$key:left", minutes * 60_000L)) }
    val now = rememberNow(1000)
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val running = end > 0
    val remain = if (running) (end - now).coerceAtLeast(0) else left
    if (running && remain == 0L) {
        LaunchedEffect(end) {
            com.nortch.app.util.Haptics.buzz(ctx, 400)
            end = 0
            left = minutes * 60_000L
            Prefs.putLong("$key:end", 0)
            Prefs.putLong("$key:left", left)
        }
    }
    val p = 1f - remain / (minutes * 60_000f)
    val accent = LocalAccent.current
    Row(Modifier.fillMaxSize().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
        BoxWithConstraints(Modifier.fillMaxHeight().aspectRatio(1f), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                drawArc(Color(0x22FFFFFF), -90f, 360f, false, style = Stroke(10f, cap = StrokeCap.Round))
                drawArc(accent, -90f, 360f * p, false, style = Stroke(10f, cap = StrokeCap.Round))
            }
            Text(com.nortch.app.util.formatTime(remain), color = Ui.Ink, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        }
        if (w.size == "medium") Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (w.size == "medium") Text("Focus", color = Ui.Ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.size(36.dp).clip(CircleShape).background(accent).clickable {
                    if (running) {
                        left = remain
                        end = 0
                    } else end = System.currentTimeMillis() + left
                    Prefs.putLong("$key:end", end)
                    Prefs.putLong("$key:left", left)
                }, contentAlignment = Alignment.Center) { Icon(if (running) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null, tint = Color.White) }
                Box(Modifier.size(36.dp).clip(CircleShape).background(Color(0x33FFFFFF)).clickable {
                    end = 0
                    left = minutes * 60_000L
                    Prefs.putLong("$key:end", 0)
                    Prefs.putLong("$key:left", left)
                }, contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Refresh, null, tint = Color.White) }
            }
        }
    }
}
