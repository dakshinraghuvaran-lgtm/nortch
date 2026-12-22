package com.nortch.app.ui.widgets

import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.BitmapFactory
import android.media.AudioManager
import android.net.TrafficStats
import android.net.Uri
import android.os.BatteryManager
import android.os.Environment
import android.os.StatFs
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nortch.app.data.Apps
import com.nortch.app.data.Prefs
import com.nortch.app.island.Notes
import com.nortch.app.data.Weather
import com.nortch.app.data.WeatherNow
import com.nortch.app.data.WidgetItem
import com.nortch.app.ui.common.AppIconImage
import com.nortch.app.ui.theme.LocalAccent
import com.nortch.app.ui.theme.Ui
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import androidx.compose.material.icons.rounded.Cloud as IcCloud
import androidx.compose.material.icons.rounded.DarkMode as IcNight
import androidx.compose.material.icons.rounded.Thunderstorm as IcStorm
import androidx.compose.material.icons.rounded.WaterDrop as IcRain
import androidx.compose.material.icons.rounded.AcUnit as IcSnow
import androidx.compose.material.icons.rounded.WbSunny as IcSun
import androidx.compose.material.icons.rounded.Dehaze as IcFog
import androidx.compose.material.icons.rounded.WbCloudy as IcPartly

fun weatherIcon(code: Int, day: Boolean): ImageVector = when (code) {
    0 -> if (day) Icons.Rounded.IcSun else Icons.Rounded.IcNight
    1, 2 -> if (day) Icons.Rounded.IcPartly else Icons.Rounded.IcNight
    45, 48 -> Icons.Rounded.IcFog
    51, 53, 55, 56, 57, 61, 63, 65, 66, 67, 80, 81, 82 -> Icons.Rounded.IcRain
    71, 73, 75, 77, 85, 86 -> Icons.Rounded.IcSnow
    95, 96, 99 -> Icons.Rounded.IcStorm
    else -> Icons.Rounded.IcCloud
}

private fun skyOf(w: WeatherNow?): List<Color> = when {
    w == null -> listOf(Color(0xFF3A7BD5), Color(0xFF00D2FF))
    !w.day -> listOf(Color(0xFF0F2027), Color(0xFF2C5364))
    w.code >= 51 -> listOf(Color(0xFF4B6CB7), Color(0xFF182848))
    w.code >= 3 -> listOf(Color(0xFF757F9A), Color(0xFFD7DDE8))
    else -> listOf(Color(0xFF2F80ED), Color(0xFF56CCF2))
}

@Composable
private fun useWeather(): WeatherNow? {
    val s by Prefs.settings.collectAsState()
    val w by Weather.now.collectAsState()
    LaunchedEffect(s.city, s.fahrenheit) {
        while (true) {
            Weather.refresh(s.city, s.fahrenheit)
            delay(20 * 60_000L)
        }
    }
    return w
}

@Composable
fun WeatherWidget(w: WidgetItem) {
    val s by Prefs.settings.collectAsState()
    val wx = useWeather()
    val home = LocalHome.current
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(skyOf(wx))).clickable { if (s.city.isBlank()) home?.widgetMenu = w.id }.padding(16.dp)) {
        when {
            s.city.isBlank() -> Text("Tap to choose your city", color = Color.White, fontSize = 15.sp, modifier = Modifier.align(Alignment.Center))
            wx == null -> Text("…", color = Color.White, modifier = Modifier.align(Alignment.Center))
            wx.error != null -> Text(wx.error, color = Color.White, modifier = Modifier.align(Alignment.Center))
            else -> Column(Modifier.fillMaxSize()) {
                Text(wx.place, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Text("${wx.temp}°", color = Color.White, fontSize = 46.sp, fontWeight = FontWeight.Light)
                Spacer(Modifier.weight(1f))
                Icon(weatherIcon(wx.code, wx.day), null, tint = Color.White, modifier = Modifier.size(20.dp))
                Text(wx.label, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                Text("H:${wx.high}°  L:${wx.low}°", color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp)
            }
        }
        if (w.size == "medium" && wx != null && wx.error == null) {
            Row(Modifier.align(Alignment.CenterEnd).fillMaxWidth(0.55f), horizontalArrangement = Arrangement.SpaceEvenly) {
                wx.hours.take(4).forEach { h -> HourCell(h.label, h.temp, h.code, h.day) }
            }
        }
    }
}

@Composable
private fun HourCell(label: String, temp: Int, code: Int, day: Boolean) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, color = Color.White.copy(alpha = 0.85f), fontSize = 11.sp)
        Spacer(Modifier.height(6.dp))
        Icon(weatherIcon(code, day), null, tint = Color.White, modifier = Modifier.size(20.dp))
        Spacer(Modifier.height(6.dp))
        Text("$temp°", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
fun ForecastWidget(w: WidgetItem) {
    val wx = useWeather()
    Column(Modifier.fillMaxSize().background(Brush.verticalGradient(skyOf(wx))).padding(16.dp)) {
        if (wx == null || wx.error != null) {
            Text(wx?.error ?: "Set your city in the widget's options", color = Color.White)
            return@Column
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(wx.place, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Text("${wx.temp}° ${wx.label}", color = Color.White, fontSize = 14.sp)
        }
        Spacer(Modifier.weight(1f))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { wx.hours.forEach { HourCell(it.label, it.temp, it.code, it.day) } }
        @Suppress("UNUSED_EXPRESSION") w
    }
}

/* ---------------- phone status ---------------- */

data class BatteryInfo(val level: Int, val charging: Boolean, val tempC: Float)

@Composable
fun rememberBattery(): BatteryInfo {
    val ctx = LocalContext.current
    var info by remember { mutableStateOf(BatteryInfo(100, false, 0f)) }
    DisposableEffect(Unit) {
        val r = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                val lvl = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
                val status = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                info = BatteryInfo(
                    if (lvl >= 0) lvl * 100 / scale.coerceAtLeast(1) else 100,
                    status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL,
                    i.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10f,
                )
            }
        }
        ctx.registerReceiver(r, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.let { r.onReceive(ctx, it) }
        onDispose {
            try {
                ctx.unregisterReceiver(r)
            } catch (_: Exception) {
            }
        }
    }
    return info
}

@Composable
fun BatteryWidget(w: WidgetItem) {
    val b = rememberBattery()
    val color = when {
        b.charging -> Ui.Green
        b.level <= 20 -> Ui.Red
        else -> Color.White
    }
    Row(Modifier.fillMaxSize().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.fillMaxHeight().aspectRatio(1f), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize().padding(4.dp)) {
                drawArc(Color(0x22FFFFFF), -90f, 360f, false, style = Stroke(12f))
                drawArc(color, -90f, 360f * b.level / 100f, false, style = Stroke(12f, cap = StrokeCap.Round))
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (b.charging) Icon(Icons.Rounded.Bolt, null, tint = Ui.Green, modifier = Modifier.size(18.dp))
                Text("${b.level}%", color = Ui.Ink, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        if (w.size == "medium") {
            Spacer(Modifier.width(18.dp))
            Column {
                Text(if (b.charging) "Charging" else "On battery", color = Ui.Ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Text("${"%.1f".format(b.tempC)} °C", color = Ui.InkDim, fontSize = 13.sp)
            }
        }
    }
}

private fun gb(bytes: Long) = "%.1f GB".format(bytes / 1e9)

@Composable
fun StorageWidget(w: WidgetItem) {
    val stat = remember { StatFs(Environment.getDataDirectory().path) }
    val total = stat.totalBytes
    val free = stat.availableBytes
    val used = total - free
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.Center) {
        Text("Storage", color = Ui.Ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(10.dp))
        Box(Modifier.fillMaxWidth().height(12.dp).clip(RoundedCornerShape(6.dp)).background(Color(0x22FFFFFF))) {
            Box(Modifier.fillMaxWidth(used / total.toFloat()).fillMaxHeight().background(Brush.horizontalGradient(listOf(LocalAccent.current, Ui.Orange))))
        }
        Spacer(Modifier.height(8.dp))
        Text("${gb(used)} of ${gb(total)} used", color = Ui.InkDim, fontSize = 13.sp)
        if (w.size == "medium") Text("${gb(free)} free", color = Ui.InkDim, fontSize = 13.sp)
    }
}

@Composable
fun SystemWidget(@Suppress("UNUSED_PARAMETER") w: WidgetItem) {
    val ctx = LocalContext.current
    val b = rememberBattery()
    var ram by remember { mutableFloatStateOf(0f) }
    var ramText by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        while (true) {
            val mi = ActivityManager.MemoryInfo()
            am.getMemoryInfo(mi)
            ram = 1f - mi.availMem / mi.totalMem.toFloat()
            ramText = "${gb(mi.totalMem - mi.availMem)} / ${gb(mi.totalMem)}"
            delay(4000)
        }
    }
    val stat = remember { StatFs(Environment.getDataDirectory().path) }
    val disk = 1f - stat.availableBytes / stat.totalBytes.toFloat()
    Row(Modifier.fillMaxSize().padding(14.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
        Ring("Memory", ram, ramText, LocalAccent.current)
        Ring("Storage", disk, "${(disk * 100).toInt()}%", Ui.Orange)
        Ring("Battery", b.level / 100f, "${b.level}%", if (b.charging) Ui.Green else Color.White)
    }
}

@Composable
private fun Ring(label: String, p: Float, value: String, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(70.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                drawArc(Color(0x22FFFFFF), 135f, 270f, false, style = Stroke(10f, cap = StrokeCap.Round))
                drawArc(color, 135f, 270f * p.coerceIn(0f, 1f), false, style = Stroke(10f, cap = StrokeCap.Round))
            }
            Text("${(p * 100).toInt()}%", color = Ui.Ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        }
        Text(label, color = Ui.Ink, fontSize = 12.sp)
        Text(value, color = Ui.InkDim, fontSize = 10.sp)
    }
}

@Composable
fun NetworkWidget(@Suppress("UNUSED_PARAMETER") w: WidgetItem) {
    var down by remember { mutableLongStateOf(0L) }
    var up by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) {
        var rx = TrafficStats.getTotalRxBytes()
        var tx = TrafficStats.getTotalTxBytes()
        while (true) {
            delay(1000)
            val r2 = TrafficStats.getTotalRxBytes()
            val t2 = TrafficStats.getTotalTxBytes()
            down = (r2 - rx).coerceAtLeast(0)
            up = (t2 - tx).coerceAtLeast(0)
            rx = r2
            tx = t2
        }
    }
    fun speed(b: Long) = when {
        b > 1_000_000 -> "%.1f MB/s".format(b / 1e6)
        b > 1000 -> "${b / 1000} KB/s"
        else -> "$b B/s"
    }
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.Center) {
        Text("↓ Download", color = Ui.InkDim, fontSize = 12.sp)
        Text(speed(down), color = Ui.Ink, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        Text("↑ Upload", color = Ui.InkDim, fontSize = 12.sp)
        Text(speed(up), color = Ui.Ink, fontSize = 16.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
fun VolumeWidget(w: WidgetItem) {
    val ctx = LocalContext.current
    val am = remember { ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val max = remember { am.getStreamMaxVolume(AudioManager.STREAM_MUSIC) }
    var vol by remember { mutableIntStateOf(am.getStreamVolume(AudioManager.STREAM_MUSIC)) }
    var ringer by remember { mutableIntStateOf(am.ringerMode) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1500)
            vol = am.getStreamVolume(AudioManager.STREAM_MUSIC)
            ringer = am.ringerMode
        }
    }
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.Center) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.VolumeUp, null, tint = Ui.Ink, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text("${vol * 100 / max.coerceAtLeast(1)}%", color = Ui.Ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            if (w.size == "medium") {
                val (icon, next) = when (ringer) {
                    AudioManager.RINGER_MODE_NORMAL -> Icons.Rounded.VolumeUp to AudioManager.RINGER_MODE_VIBRATE
                    AudioManager.RINGER_MODE_VIBRATE -> Icons.Rounded.Vibration to AudioManager.RINGER_MODE_NORMAL
                    else -> Icons.Rounded.NotificationsOff to AudioManager.RINGER_MODE_NORMAL
                }
                Box(Modifier.size(34.dp).clip(CircleShape).background(Color(0x33FFFFFF)).clickable {
                    try {
                        am.ringerMode = next
                        ringer = next
                    } catch (_: Exception) {
                    }
                }, contentAlignment = Alignment.Center) { Icon(icon, null, tint = Color.White, modifier = Modifier.size(18.dp)) }
            }
        }
        Slider(
            vol.toFloat(), { v ->
                vol = v.toInt()
                am.setStreamVolume(AudioManager.STREAM_MUSIC, vol, 0)
            }, valueRange = 0f..max.toFloat(),
            colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = LocalAccent.current, inactiveTrackColor = Color(0x33FFFFFF)),
        )
    }
}

/* ---------------- writing ---------------- */

@OptIn(FlowPreview::class)
@Composable
fun NotesWidget(w: WidgetItem) {
    // One of your notes: the same ones as in the island's Notes tab.
    val id = Notes.widgetId(w.id)
    val notes by Notes.items.collectAsState()
    val stored = remember(notes, id) { notes.firstOrNull { it.id == id }?.text.orEmpty() }
    var text by remember { mutableStateOf(stored) }
    // What was last read or saved here, to tell a change made elsewhere from our own.
    var known by remember { mutableStateOf(stored) }
    fun keep() {
        if (text == known) return
        known = text
        Notes.put(id, text)
    }
    LaunchedEffect(stored) {
        if (stored != known) {
            known = stored
            text = stored
        }
    }
    LaunchedEffect(Unit) {
        androidx.compose.runtime.snapshotFlow { text }.drop(1).debounce(400).collect { keep() }
    }
    // Leaving right after typing: the last letters are saved too.
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { keep() } }
    Column(Modifier.fillMaxSize().background(Color(0x22FFD60A)).padding(14.dp)) {
        Text("Notes", color = Ui.Yellow, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Box(Modifier.fillMaxSize()) {
            if (text.isEmpty()) Text("Write something…", color = Ui.InkFaint, fontSize = 15.sp)
            BasicTextField(text, { text = it }, textStyle = TextStyle(color = Ui.Ink, fontSize = 15.sp, lineHeight = 21.sp), cursorBrush = SolidColor(Ui.Yellow), modifier = Modifier.fillMaxSize())
        }
    }
}

private data class Todo(val text: String, val done: Boolean)

@Composable
fun TodoWidget(w: WidgetItem) {
    val key = "todo:${w.id}"
    var items by remember {
        mutableStateOf<List<Todo>>(
            try {
                val a = JSONArray(Prefs.str(key, "[]"))
                (0 until a.length()).map { a.getJSONObject(it).let { o -> Todo(o.getString("t"), o.getBoolean("d")) } }
            } catch (_: Exception) {
                emptyList()
            }
        )
    }
    fun save(list: List<Todo>) {
        items = list
        Prefs.putStr(key, JSONArray(list.map { JSONObject().put("t", it.text).put("d", it.done) }).toString())
    }
    var draft by remember { mutableStateOf("") }
    val accent = LocalAccent.current
    Column(Modifier.fillMaxSize().padding(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("To-Do", color = accent, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text("${items.count { !it.done }} left", color = Ui.InkDim, fontSize = 12.sp)
        }
        LazyColumn(Modifier.weight(1f).padding(vertical = 4.dp)) {
            items(items.size) { i ->
                val t = items[i]
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (t.done) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked, null, tint = if (t.done) accent else Ui.InkDim,
                        modifier = Modifier.size(22.dp).clickable { save(items.toMutableList().also { it[i] = t.copy(done = !t.done) }) })
                    Spacer(Modifier.width(8.dp))
                    Text(t.text, color = if (t.done) Ui.InkFaint else Ui.Ink, fontSize = 14.sp, textDecoration = if (t.done) TextDecoration.LineThrough else null, modifier = Modifier.weight(1f))
                    Icon(Icons.Rounded.Close, null, tint = Ui.InkFaint, modifier = Modifier.size(16.dp).clickable { save(items.toMutableList().also { it.removeAt(i) }) })
                }
            }
        }
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Color(0x1AFFFFFF)).padding(horizontal = 10.dp, vertical = 8.dp)) {
            if (draft.isEmpty()) Text("Add a task", color = Ui.InkFaint, fontSize = 14.sp)
            BasicTextField(
                draft, { draft = it }, singleLine = true, textStyle = TextStyle(color = Ui.Ink, fontSize = 14.sp), cursorBrush = SolidColor(accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = {
                    if (draft.isNotBlank()) save(items + Todo(draft.trim(), false))
                    draft = ""
                }),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

private val QUOTES = listOf(
    "The best way to predict the future is to create it." to "Peter Drucker",
    "Dream is not that which you see while sleeping, it is something that does not let you sleep." to "A. P. J. Abdul Kalam",
    "Be the change that you wish to see in the world." to "Mahatma Gandhi",
    "Arise, awake, and stop not till the goal is reached." to "Swami Vivekananda",
    "It always seems impossible until it's done." to "Nelson Mandela",
    "Simplicity is the ultimate sophistication." to "Leonardo da Vinci",
    "Stay hungry, stay foolish." to "Stewart Brand",
    "Do what you can, with what you have, where you are." to "Theodore Roosevelt",
    "The secret of getting ahead is getting started." to "Mark Twain",
    "Small steps every day." to "Unknown",
    "Learning never exhausts the mind." to "Leonardo da Vinci",
    "You miss 100% of the shots you don't take." to "Wayne Gretzky",
    "Make it work, make it right, make it fast." to "Kent Beck",
    "Excellence is a continuous process and not an accident." to "A. P. J. Abdul Kalam",
)

@Composable
fun QuoteWidget(w: WidgetItem) {
    val day = Calendar.getInstance().get(Calendar.DAY_OF_YEAR)
    val (q, who) = QUOTES[day % QUOTES.size]
    Column(Modifier.fillMaxSize().background(Brush.linearGradient(gradientOf(w.opts["style"] ?: "night"))).padding(18.dp), verticalArrangement = Arrangement.Center) {
        Text("“$q”", color = Color.White, fontSize = 17.sp, fontStyle = FontStyle.Italic, lineHeight = 23.sp)
        Spacer(Modifier.height(8.dp))
        Text("— $who", color = Color.White.copy(alpha = 0.8f), fontSize = 13.sp)
    }
}

/* ---------------- photos ---------------- */

@Composable
fun PhotoWidget(w: WidgetItem) {
    val ctx = LocalContext.current
    val uris = w.opts["uris"]?.split("\n")?.filter { it.isNotBlank() } ?: emptyList()
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { list ->
        if (list.isEmpty()) return@rememberLauncherForActivityResult
        list.forEach {
            try {
                ctx.contentResolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: Exception) {
            }
        }
        Prefs.update { s -> s.copy(widgets = s.widgets.map { x -> if (x.id == w.id) x.copy(opts = x.opts + ("uris" to (uris + list.map { it.toString() }).takeLast(30).joinToString("\n"))) else x }) }
    }
    if (uris.isEmpty()) {
        Column(
            Modifier.fillMaxSize().background(Color(0x33000000)).clickable { pick.launch(arrayOf("image/*")) },
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
        ) {
            Icon(Icons.Rounded.AddPhotoAlternate, null, tint = Color.White, modifier = Modifier.size(34.dp))
            Spacer(Modifier.height(6.dp))
            Text("Choose photos", color = Color.White, fontSize = 14.sp)
        }
        return
    }
    var index by remember { mutableIntStateOf(0) }
    var image by remember { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(uris) {
        while (true) {
            val u = uris[index % uris.size]
            image = withContext(Dispatchers.IO) { decodeScaled(ctx, Uri.parse(u), 900) } ?: image
            delay(7000)
            index++
        }
    }
    Crossfade(image, animationSpec = tween(900), label = "photo") { img ->
        if (img != null) Image(img, null, Modifier.fillMaxSize().clickable { pick.launch(arrayOf("image/*")) }, contentScale = ContentScale.Crop)
        else Box(Modifier.fillMaxSize().background(Color(0x33000000)))
    }
}

/** Decodes an image at about [maxSide] px (never the full camera size). */
fun decodeScaled(ctx: Context, uri: Uri, maxSide: Int): ImageBitmap? = try {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
    ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }?.asImageBitmap()
} catch (_: Throwable) {
    null
}

/* ---------------- apps & search ---------------- */

@Composable
fun LauncherWidget(w: WidgetItem) {
    val ctx = LocalContext.current
    val s by Prefs.settings.collectAsState()
    val home = LocalHome.current
    val keys = w.opts["apps"]?.split(",")?.filter { it.isNotEmpty() }?.mapNotNull { Apps.get(it) } ?: emptyList()
    if (keys.isEmpty()) {
        Box(Modifier.fillMaxSize().clickable { home?.pickFor = w.id }, contentAlignment = Alignment.Center) { Text("Tap to choose apps", color = Ui.InkDim) }
        return
    }
    val n = if (w.size == "small") 4 else 8
    val rows = keys.take(n).chunked(if (w.size == "small") 2 else 4)
    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.SpaceEvenly) {
        rows.forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                row.forEach { a ->
                    Box(Modifier.clickable { Apps.launch(ctx, a) }) { AppIconImage(a, 52.dp, s.iconShape) }
                }
            }
        }
    }
}

@Composable
fun SearchBarWidget(@Suppress("UNUSED_PARAMETER") w: WidgetItem) {
    val home = LocalHome.current
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Row(
            Modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(28.dp)).background(Color(0xCC1C1C1E)).clickable { home?.search = true }.padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.Search, null, tint = Ui.InkDim)
            Spacer(Modifier.width(10.dp))
            Text("Search apps, maths, web…", color = Ui.InkDim, fontSize = 16.sp)
        }
    }
}
