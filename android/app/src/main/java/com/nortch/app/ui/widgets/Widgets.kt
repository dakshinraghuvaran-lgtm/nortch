package com.nortch.app.ui.widgets

import android.app.Activity
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.nortch.app.data.Apps
import com.nortch.app.data.Prefs
import com.nortch.app.data.WidgetItem
import com.nortch.app.ui.common.AppIconImage
import com.nortch.app.ui.common.Glass
import com.nortch.app.ui.home.HomeState
import com.nortch.app.ui.theme.LocalAccent
import com.nortch.app.ui.theme.Ui
import androidx.compose.material.icons.rounded.AccessTime as IcClock
import androidx.compose.material.icons.rounded.Apps as IcApps
import androidx.compose.material.icons.rounded.BatteryFull as IcBattery
import androidx.compose.material.icons.rounded.CalendarMonth as IcCalendar
import androidx.compose.material.icons.rounded.Checklist as IcTodo
import androidx.compose.material.icons.rounded.Cloud as IcCloud
import androidx.compose.material.icons.rounded.DarkMode as IcMoon
import androidx.compose.material.icons.rounded.FormatQuote as IcQuote
import androidx.compose.material.icons.rounded.Language as IcWorld
import androidx.compose.material.icons.rounded.Lyrics as IcLyrics
import androidx.compose.material.icons.rounded.Memory as IcMemory
import androidx.compose.material.icons.rounded.MusicNote as IcMusic
import androidx.compose.material.icons.rounded.Photo as IcPhoto
import androidx.compose.material.icons.rounded.Search as IcSearch
import androidx.compose.material.icons.rounded.Speed as IcSpeed
import androidx.compose.material.icons.rounded.Event as IcEvent
import androidx.compose.material.icons.rounded.StickyNote2 as IcNote
import androidx.compose.material.icons.rounded.Storage as IcStorage
import androidx.compose.material.icons.rounded.Timer as IcTimer
import androidx.compose.material.icons.rounded.Today as IcToday
import androidx.compose.material.icons.rounded.VolumeUp as IcVolume
import androidx.compose.material.icons.rounded.HourglassBottom as IcHourglass
import androidx.compose.material.icons.rounded.AutoAwesome as IcSparkle
import androidx.compose.material.icons.rounded.FilterNone as IcFlip
import androidx.compose.material.icons.rounded.WbSunny as IcSun

/** A kind of widget: its name, picture, allowed sizes, and whether it sits on glass. */
data class Kind(val id: String, val name: String, val icon: ImageVector, val sizes: List<String>, val def: String, val glass: Boolean = true)

val KINDS = listOf(
    Kind("digital", "Digital Clock", Icons.Rounded.IcClock, listOf("small", "medium"), "medium", glass = false),
    Kind("clock", "Analog Clock", Icons.Rounded.IcClock, listOf("small"), "small"),
    Kind("flip", "Flip Clock", Icons.Rounded.IcFlip, listOf("medium"), "medium", glass = false),
    Kind("liveclock", "Animated Clock", Icons.Rounded.IcSparkle, listOf("small", "medium", "large"), "medium", glass = false),
    Kind("world", "World Clock", Icons.Rounded.IcWorld, listOf("medium"), "medium"),
    Kind("date", "Date", Icons.Rounded.IcToday, listOf("small"), "small"),
    Kind("calendar", "Calendar", Icons.Rounded.IcCalendar, listOf("small", "medium"), "small"),
    Kind("weather", "Weather", Icons.Rounded.IcSun, listOf("small", "medium"), "small", glass = false),
    Kind("forecast", "Forecast", Icons.Rounded.IcCloud, listOf("medium"), "medium", glass = false),
    Kind("music", "Music", Icons.Rounded.IcMusic, listOf("small", "medium", "large"), "medium", glass = false),
    Kind("lyrics", "Lyrics", Icons.Rounded.IcLyrics, listOf("medium", "large"), "medium", glass = false),
    Kind("battery", "Battery", Icons.Rounded.IcBattery, listOf("small", "medium"), "small"),
    Kind("system", "Phone Status", Icons.Rounded.IcMemory, listOf("medium"), "medium"),
    Kind("storage", "Storage", Icons.Rounded.IcStorage, listOf("small", "medium"), "medium"),
    Kind("network", "Network Speed", Icons.Rounded.IcSpeed, listOf("small"), "small"),
    Kind("volume", "Volume", Icons.Rounded.IcVolume, listOf("small", "medium"), "small"),
    Kind("notes", "Notes", Icons.Rounded.IcNote, listOf("small", "medium", "large"), "medium"),
    Kind("todo", "To-Do", Icons.Rounded.IcTodo, listOf("medium", "large"), "medium"),
    Kind("quote", "Daily Quote", Icons.Rounded.IcQuote, listOf("medium"), "medium", glass = false),
    Kind("progress", "Day & Year", Icons.Rounded.IcHourglass, listOf("small", "medium"), "small"),
    Kind("countdown", "Countdown", Icons.Rounded.IcEvent, listOf("small", "medium"), "small", glass = false),
    Kind("photo", "Photos", Icons.Rounded.IcPhoto, listOf("small", "medium", "large"), "medium", glass = false),
    Kind("moon", "Moon Phase", Icons.Rounded.IcMoon, listOf("small"), "small"),
    Kind("focus", "Focus Timer", Icons.Rounded.IcTimer, listOf("small", "medium"), "small"),
    Kind("launcher", "App Launcher", Icons.Rounded.IcApps, listOf("small", "medium"), "medium"),
    Kind("search", "Search Bar", Icons.Rounded.IcSearch, listOf("medium"), "medium", glass = false),
)

fun kindOf(id: String) = KINDS.firstOrNull { it.id == id }

val LocalHome = compositionLocalOf<HomeState?> { null }

fun heightOf(size: String): Dp = when (size) {
    "large" -> 340.dp
    else -> 164.dp
}

fun moveWidget(id: String, by: Int) = Prefs.update { s ->
    val i = s.widgets.indexOfFirst { it.id == id }
    val j = i + by
    if (i < 0 || j !in s.widgets.indices) s else s.copy(widgets = s.widgets.toMutableList().apply { add(j, removeAt(i)) })
}

private fun updateWidget(id: String, f: (WidgetItem) -> WidgetItem) = Prefs.update { s -> s.copy(widgets = s.widgets.map { if (it.id == id) f(it) else it }) }

/** The first home page: your widgets, two small ones side by side. */
@Composable
fun WidgetsPage(state: HomeState) {
    val settings by Prefs.settings.collectAsState()
    val items = settings.widgets
    // Rows: a big widget alone, or up to two small ones.
    val rows = remember(items) {
        val out = ArrayList<List<WidgetItem>>()
        var pend: WidgetItem? = null
        for (w in items) {
            if (w.size == "small" && w.kind != "android") {
                if (pend == null) pend = w else {
                    out += listOf(pend, w)
                    pend = null
                }
            } else {
                pend?.let { out += listOf(it) }
                pend = null
                out += listOf(w)
            }
        }
        pend?.let { out += listOf(it) }
        out
    }
    CompositionLocalProvider(LocalHome provides state) {
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(rows.size, key = { rows[it].joinToString { w -> w.id } }) { r ->
                Row(Modifier.fillMaxWidth().animateContentSize(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    rows[r].forEach { w ->
                        Box(Modifier.weight(1f)) { WidgetFrame(w, state, items) }
                    }
                    if (rows[r].size == 1 && rows[r][0].size == "small" && rows[r][0].kind != "android") Spacer(Modifier.weight(1f))
                }
            }
            item {
                if (state.edit || items.isEmpty()) {
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Color(0x40000000)).clickable { state.gallery = true }.padding(16.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.Add, null, tint = Color.White)
                        Spacer(Modifier.width(8.dp))
                        Text("Add widget", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
    }
    state.widgetMenu?.let { id -> items.firstOrNull { it.id == id }?.let { WidgetOptions(it, onClose = { state.widgetMenu = null }) } }
}

@Composable
private fun WidgetFrame(w: WidgetItem, state: HomeState, all: List<WidgetItem>) {
    val kind = kindOf(w.kind)
    val h = heightOf(w.size)
    Box(Modifier.fillMaxWidth().height(if (w.kind == "android") h else h)) {
        val body: @Composable () -> Unit = { WidgetBody(w) }
        if (kind?.glass != false && w.kind != "android") Glass(Modifier.fillMaxSize(), radius = 24.dp, alpha = 0.42f) { body() }
        else Box(Modifier.fillMaxSize().clip(RoundedCornerShape(24.dp))) { body() }
        if (state.edit) {
            Row(Modifier.align(Alignment.TopEnd).padding(6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val i = all.indexOf(w)
                if (w.size != "small") {
                    EditDot(Icons.Rounded.ArrowUpward) { moveWidget(w.id, -1) }
                    EditDot(Icons.Rounded.ArrowDownward) { moveWidget(w.id, 1) }
                }
                @Suppress("UNUSED_EXPRESSION") i
                EditDot(Icons.Rounded.MoreHoriz) { state.widgetMenu = w.id }
                EditDot(Icons.Rounded.Close, Ui.Red) {
                    if (w.kind == "android") WidgetHost.remove(w)
                    Prefs.update { s -> s.copy(widgets = s.widgets.filter { it.id != w.id }) }
                }
            }
        }
    }
}

@Composable
private fun EditDot(icon: ImageVector, bg: Color = Color(0xCC2C2C2E), onClick: () -> Unit) {
    Box(Modifier.size(30.dp).clip(CircleShape).background(bg).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(17.dp))
    }
}

@Composable
fun WidgetBody(w: WidgetItem) {
    when (w.kind) {
        "digital", "clock_digital" -> DigitalClock(w)
        "clock" -> AnalogClock(w)
        "flip" -> FlipClock(w)
        "liveclock" -> LiveClock(w)
        "world" -> WorldClock(w)
        "date" -> DateWidget(w)
        "calendar" -> CalendarWidget(w)
        "weather" -> WeatherWidget(w)
        "forecast" -> ForecastWidget(w)
        "music" -> MusicWidget(w)
        "lyrics" -> LyricsWidget(w)
        "battery" -> BatteryWidget(w)
        "system" -> SystemWidget(w)
        "storage" -> StorageWidget(w)
        "network" -> NetworkWidget(w)
        "volume" -> VolumeWidget(w)
        "notes" -> NotesWidget(w)
        "todo" -> TodoWidget(w)
        "quote" -> QuoteWidget(w)
        "progress" -> ProgressWidget(w)
        "countdown" -> CountdownWidget(w)
        "photo" -> PhotoWidget(w)
        "moon" -> MoonWidget(w)
        "focus" -> FocusWidget(w)
        "launcher" -> LauncherWidget(w)
        "search" -> SearchBarWidget(w)
        "android" -> AndroidWidget(w)
        else -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text(w.kind, color = Ui.InkDim) }
    }
}

@Composable
private fun AndroidWidget(w: WidgetItem) {
    val id = w.opts["id"]?.toIntOrNull() ?: return
    val info = remember(id) { WidgetHost.info(id) }
    if (info == null) {
        Box(Modifier.fillMaxSize().clip(RoundedCornerShape(24.dp)).background(Color(0x44000000)), contentAlignment = Alignment.Center) {
            Text("This widget's app was removed", color = Ui.InkDim, fontSize = 13.sp)
        }
        return
    }
    val h = heightOf(w.size).value.toInt()
    AndroidView(
        factory = { c ->
            WidgetHost.host.createView(c.applicationContext, id, info).apply {
                setPadding(0, 0, 0, 0)
                try {
                    updateAppWidgetOptions(WidgetHost.options((c.resources.displayMetrics.widthPixels / c.resources.displayMetrics.density).toInt() - 28, h))
                } catch (_: Exception) {
                }
            }
        },
        modifier = Modifier.fillMaxSize(),
    )
}

/* ---------------- gallery ---------------- */

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WidgetGallery(onClose: () -> Unit) {
    val ctx = LocalContext.current
    var tab by remember { mutableStateOf(0) }
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onClose, sheetState = sheet, containerColor = Color(0xFF161618)) {
        Column(Modifier.fillMaxWidth().height(620.dp)) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Nortch", "Android").forEachIndexed { i, t ->
                    Box(
                        Modifier.clip(RoundedCornerShape(50)).background(if (tab == i) LocalAccent.current else Color(0x22FFFFFF)).clickable { tab = i }.padding(horizontal = 16.dp, vertical = 8.dp)
                    ) { Text(t, color = Color.White, fontWeight = FontWeight.Medium) }
                }
            }
            if (tab == 0) {
                LazyVerticalGrid(GridCells.Fixed(3), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(KINDS.size) { i ->
                        val k = KINDS[i]
                        Column(
                            Modifier.clip(RoundedCornerShape(18.dp)).background(Color(0xFF242426)).clickable {
                                Prefs.update { it.copy(widgets = it.widgets + WidgetItem(k.id + System.currentTimeMillis().toString(36), k.id, k.def)) }
                                onClose()
                            }.padding(vertical = 16.dp, horizontal = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Box(Modifier.size(44.dp).clip(RoundedCornerShape(13.dp)).background(LocalAccent.current.copy(alpha = 0.2f)), contentAlignment = Alignment.Center) {
                                Icon(k.icon, null, tint = LocalAccent.current)
                            }
                            Spacer(Modifier.height(8.dp))
                            Text(k.name, color = Ui.Ink, fontSize = 12.5.sp, maxLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        }
                    }
                }
            } else {
                val providers = remember { WidgetHost.providers(ctx) }
                LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(providers.size) { i ->
                        val p = providers[i]
                        val icon = remember(p) {
                            try {
                                p.loadIcon(ctx, ctx.resources.displayMetrics.densityDpi)?.let { d ->
                                    val b = android.graphics.Bitmap.createBitmap(96, 96, android.graphics.Bitmap.Config.ARGB_8888)
                                    d.setBounds(0, 0, 96, 96)
                                    d.draw(android.graphics.Canvas(b))
                                    b.asImageBitmap()
                                }
                            } catch (_: Exception) {
                                null
                            }
                        }
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color(0xFF242426)).clickable {
                                (ctx as? Activity)?.let { WidgetHost.add(it, p) }
                                onClose()
                            }.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (icon != null) Image(icon, null, Modifier.size(36.dp)) else Box(Modifier.size(36.dp))
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text(p.loadLabel(ctx.packageManager), color = Ui.Ink, fontSize = 15.sp)
                                Text(ctx.packageManager.getApplicationLabel(ctx.packageManager.getApplicationInfo(p.provider.packageName, 0)).toString(), color = Ui.InkDim, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

/* ---------------- options ---------------- */

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WidgetOptions(w: WidgetItem, onClose: () -> Unit) {
    val kind = kindOf(w.kind)
    val home = LocalHome.current
    ModalBottomSheet(onDismissRequest = onClose, containerColor = Color(0xFF161618)) {
        Column(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
            Text(kind?.name ?: "Android widget", color = Ui.Ink, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp))
            val sizes = kind?.sizes ?: listOf("medium", "large")
            if (sizes.size > 1) com.nortch.app.ui.common.Choice("Size", sizes.map { it to it.replaceFirstChar { c -> c.uppercase() } }, w.size) { v -> updateWidget(w.id) { it.copy(size = v) } }
            WidgetSpecificOptions(w, { k, v -> updateWidget(w.id) { it.copy(opts = it.opts + (k to v)) } }, onPickApps = {
                home?.pickFor = w.id
                onClose()
            })
            Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf("Move up" to -1, "Move down" to 1).forEach { (label, by) ->
                    Box(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(Color(0x22FFFFFF)).clickable { moveWidget(w.id, by) }.padding(12.dp), contentAlignment = Alignment.Center) {
                        Text(label, color = Ui.Ink)
                    }
                }
            }
            Row(
                Modifier.padding(16.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Ui.Red.copy(alpha = 0.18f)).clickable {
                    if (w.kind == "android") WidgetHost.remove(w)
                    Prefs.update { s -> s.copy(widgets = s.widgets.filter { it.id != w.id }) }
                    onClose()
                }.padding(14.dp),
                horizontalArrangement = Arrangement.Center,
            ) { Text("Remove widget", color = Ui.Red, fontWeight = FontWeight.SemiBold) }
        }
    }
}

/** Choose the apps of an App Launcher widget. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PickAppsSheet(widgetId: String, onClose: () -> Unit) {
    val settings by Prefs.settings.collectAsState()
    val all by Apps.list.collectAsState()
    val w = settings.widgets.firstOrNull { it.id == widgetId } ?: return
    val chosen = w.opts["apps"]?.split(",")?.filter { it.isNotEmpty() } ?: emptyList()
    ModalBottomSheet(onDismissRequest = onClose, containerColor = Color(0xFF161618)) {
        Text("Choose up to 8 apps", color = Ui.Ink, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp))
        LazyColumn(Modifier.height(520.dp), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)) {
            items(all.size) { i ->
                val a = all[i]
                val on = a.key in chosen
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable {
                        val next = if (on) chosen - a.key else (chosen + a.key).take(8)
                        updateWidget(widgetId) { it.copy(opts = it.opts + ("apps" to next.joinToString(","))) }
                    }.padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AppIconImage(a, 36.dp, settings.iconShape)
                    Spacer(Modifier.width(12.dp))
                    Text(a.label, color = Ui.Ink, fontSize = 15.sp, modifier = Modifier.weight(1f))
                    Box(Modifier.size(22.dp).clip(CircleShape).background(if (on) LocalAccent.current else Color(0x33FFFFFF)), contentAlignment = Alignment.Center) {
                        if (on) Icon(Icons.Rounded.Check, null, tint = Color.White, modifier = Modifier.size(15.dp))
                    }
                }
            }
        }
    }
}
