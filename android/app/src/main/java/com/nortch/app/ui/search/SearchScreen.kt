package com.nortch.app.ui.search

import android.content.Intent
import android.provider.Settings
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CurrencyExchange
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings as IcSettings
import androidx.compose.material.icons.rounded.Straighten
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nortch.app.data.AppInfo
import com.nortch.app.data.Apps
import com.nortch.app.data.Prefs
import com.nortch.app.media.LocalPlayer
import com.nortch.app.media.MusicLibrary
import com.nortch.app.media.Song
import com.nortch.app.ui.common.AppIconImage
import com.nortch.app.ui.common.Glass
import com.nortch.app.ui.theme.LocalAccent
import com.nortch.app.ui.theme.Ui
import com.nortch.app.util.Open
import com.nortch.app.util.SearchMath
import com.nortch.app.util.httpGet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Android screens you can jump to by name (with words people use for them). */
internal val SearchSettings = listOf(
    Triple("Wi-Fi", Settings.ACTION_WIFI_SETTINGS, "wifi internet network"),
    Triple("Bluetooth", Settings.ACTION_BLUETOOTH_SETTINGS, "bluetooth headphones earbuds"),
    Triple("Mobile data", Settings.ACTION_DATA_ROAMING_SETTINGS, "data sim network mobile"),
    Triple("Display & brightness", Settings.ACTION_DISPLAY_SETTINGS, "display brightness screen dark"),
    Triple("Sound & volume", Settings.ACTION_SOUND_SETTINGS, "sound volume ringtone"),
    Triple("Battery", Intent.ACTION_POWER_USAGE_SUMMARY, "battery power saver"),
    Triple("Storage", Settings.ACTION_INTERNAL_STORAGE_SETTINGS, "storage space memory"),
    Triple("Apps", Settings.ACTION_APPLICATION_SETTINGS, "apps applications"),
    Triple("Notifications", "android.settings.NOTIFICATION_SETTINGS", "notifications"),
    Triple("Location", Settings.ACTION_LOCATION_SOURCE_SETTINGS, "location gps"),
    Triple("Security", Settings.ACTION_SECURITY_SETTINGS, "security lock password fingerprint"),
    Triple("Date & time", Settings.ACTION_DATE_SETTINGS, "date time clock"),
    Triple("Language", Settings.ACTION_LOCALE_SETTINGS, "language keyboard"),
    Triple("Accessibility", Settings.ACTION_ACCESSIBILITY_SETTINGS, "accessibility island"),
    Triple("Hotspot", "android.settings.TETHER_SETTINGS", "hotspot tethering share internet"),
    Triple("Airplane mode", Settings.ACTION_AIRPLANE_MODE_SETTINGS, "airplane flight"),
    Triple("NFC", Settings.ACTION_NFC_SETTINGS, "nfc tap pay"),
    Triple("Developer options", Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS, "developer"),
    Triple("Wallpaper", Intent.ACTION_SET_WALLPAPER, "wallpaper background"),
)

internal fun norm(s: String) = s.lowercase().filter { it.isLetterOrDigit() || it == ' ' }

/** What Nortch Search found for [q]. */
private class Results(
    val q: String,
    val apps: List<AppInfo>,
    val calc: SearchMath.Answer?,
    val conv: SearchMath.Conversion?,
    val settings: List<Triple<String, String, String>>,
    val songs: List<Song>,
) {
    companion object {
        val NONE = Results("", emptyList(), null, null, emptyList(), emptyList())
    }
}

/** Your apps with their names already simplified — made once, so matching while typing is quick. */
internal class AppIndex(val apps: List<AppInfo>, val names: List<String>)

internal fun appIndex(all: List<AppInfo>, hidden: Collection<String>): AppIndex {
    val keep = all.filter { it.key !in hidden }
    return AppIndex(keep, keep.map { norm(it.label) })
}

/** Apps whose name matches [nq] (already [norm]ed), best first. */
internal fun matchApps(all: List<AppInfo>, hidden: Collection<String>, nq: String, max: Int = 8): List<AppInfo> = matchApps(appIndex(all, hidden), nq, max)

internal fun matchApps(index: AppIndex, nq: String, max: Int = 8): List<AppInfo> {
    if (nq.isEmpty()) return emptyList()
    val tight = nq.replace(" ", "")
    return index.apps.indices.mapNotNull { i ->
        val a = index.apps[i]
        val l = index.names[i]
        val score = when {
            l.startsWith(nq) -> 0
            l.split(' ').any { it.startsWith(nq) } -> 1
            l.contains(nq) -> 2
            l.replace(" ", "").contains(tight) -> 3
            else -> -1
        }
        if (score < 0) null else score to a
    }.sortedWith(compareBy({ it.first }, { it.second.label.length })).map { it.second }.take(max)
}

/** Android settings screens matching [nq]. */
internal fun matchSettings(nq: String, max: Int = 4) =
    if (nq.length < 2) emptyList() else SearchSettings.filter { (name, _, words) -> norm(name).contains(nq) || words.split(' ').any { it.startsWith(nq) } }.take(max)

/**
 * Nortch Search: apps, your songs, sums, units and currencies, Android settings,
 * and the web — as you type.
 */
@Composable
fun SearchScreen(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val clip = LocalClipboardManager.current
    val all by Apps.list.collectAsState()
    val songs by MusicLibrary.songs.collectAsState()
    val settings by Prefs.settings.collectAsState()
    var q by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(120)
        try {
            focus.requestFocus()
        } catch (_: Exception) {
        }
    }
    // Worked out off the main thread a moment after typing pauses, so the keyboard never
    // stutters (app names and song names are simplified only once).
    val index = remember(all, settings.hidden) { appIndex(all, settings.hidden) }
    val songNames = remember(songs) { songs.map { norm(it.title) + "\u0001" + norm(it.artist) } }
    var res by remember { mutableStateOf(Results.NONE) }
    LaunchedEffect(q, index, songNames) {
        if (q.isNotBlank() && res.q.isNotBlank()) delay(70)
        res = withContext(Dispatchers.Default) {
            val n = norm(q).trim()
            if (q.isBlank()) Results.NONE
            else Results(
                q, matchApps(index, n), SearchMath.calculate(q), SearchMath.convert(q), matchSettings(n),
                if (n.length < 2) emptyList() else songs.indices.asSequence().filter { songNames.getOrNull(it)?.contains(n) == true }.take(5).map { songs[it] }.toList(),
            )
        }
    }
    val apps: List<AppInfo> = res.apps
    val calc = res.calc
    val conv = res.conv
    var rate by remember { mutableStateOf<Pair<String, Double>?>(null) }
    LaunchedEffect(conv?.from, conv?.to) {
        rate = null
        val c = conv ?: return@LaunchedEffect
        if (c.kind != "currency") return@LaunchedEffect
        val key = "${c.from}${c.to}"
        val r = withContext(Dispatchers.IO) {
            httpGet("https://api.frankfurter.app/latest?from=${c.from}&to=${c.to}")?.let {
                try {
                    JSONObject(it).getJSONObject("rates").getDouble(c.to)
                } catch (_: Exception) {
                    null
                }
            }
        }
        if (r != null) rate = key to r
    }
    val matchedSettings = res.settings
    val matchedSongs: List<Song> = res.songs

    Glass(Modifier.fillMaxSize(), radius = 0.dp, alpha = 0.86f, tint = Color(0xFF0B0B0D), border = false) {
        Column(Modifier.fillMaxSize().statusBarsPadding().imePadding()) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(Color(0x26FFFFFF)).padding(horizontal = 14.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Search, null, tint = Ui.InkDim, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(10.dp))
                    Box(Modifier.weight(1f)) {
                        if (q.isEmpty()) Text("Search apps, songs, 12×8, 10 km in miles…", color = Ui.InkFaint, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        BasicTextField(
                            q, { q = it }, singleLine = true,
                            textStyle = TextStyle(color = Ui.Ink, fontSize = 17.sp),
                            cursorBrush = SolidColor(LocalAccent.current),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = {
                                val first = apps.firstOrNull()
                                if (first != null) {
                                    Apps.launch(ctx, first)
                                    onClose()
                                } else if (q.isNotBlank()) {
                                    Open.webSearch(ctx, q)
                                    onClose()
                                }
                            }),
                            modifier = Modifier.fillMaxWidth().focusRequester(focus),
                        )
                    }
                    if (q.isNotEmpty()) Icon(Icons.Rounded.Close, "Clear", tint = Ui.InkDim, modifier = Modifier.size(20.dp).clickable { q = "" })
                }
                Spacer(Modifier.width(10.dp))
                Text("Cancel", color = LocalAccent.current, fontSize = 16.sp, modifier = Modifier.clickable(onClick = onClose))
            }
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 30.dp)) {
                if (q.isEmpty()) {
                    item { Label("Suggestions") }
                    item {
                        val recentApps = all.filter { it.key in settings.dock.apps || it.key in settings.homeApps }.take(8)
                        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                            items(recentApps.size) { i ->
                                val a = recentApps[i]
                                Column(Modifier.clickable { Apps.launch(ctx, a); onClose() }, horizontalAlignment = Alignment.CenterHorizontally) {
                                    AppIconImage(a, 54.dp, settings.iconShape)
                                    Text(a.label, color = Ui.Ink, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(64.dp).padding(top = 4.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                                }
                            }
                        }
                    }
                }
                if (calc != null) item {
                    Answer(Icons.Rounded.Calculate, "= ${calc.text}", q.trim()) { clip.setText(AnnotatedString(calc.text)) }
                }
                if (conv != null && conv.kind == "unit") item {
                    Answer(Icons.Rounded.Straighten, conv.text, q.trim()) { clip.setText(AnnotatedString(conv.text)) }
                }
                if (conv != null && conv.kind == "currency") item {
                    val r = rate?.takeIf { it.first == "${conv.from}${conv.to}" }?.second
                    val text = if (r != null) SearchMath.money(conv.amount * r, conv.to) else "Getting today's rate…"
                    Answer(Icons.Rounded.CurrencyExchange, text, "${SearchMath.money(conv.amount, conv.from)} · rate from the European Central Bank") { clip.setText(AnnotatedString(text)) }
                }
                if (apps.isNotEmpty()) {
                    item { Label("Apps") }
                    items(apps.size) { i ->
                        val a = apps[i]
                        Row(Modifier.fillMaxWidth().clickable { Apps.launch(ctx, a); onClose() }.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            AppIconImage(a, 42.dp, settings.iconShape)
                            Spacer(Modifier.width(14.dp))
                            Text(a.label, color = Ui.Ink, fontSize = 16.sp)
                        }
                    }
                }
                if (matchedSongs.isNotEmpty()) {
                    item { Label("Your music") }
                    items(matchedSongs.size) { i ->
                        val s = matchedSongs[i]
                        Row(Modifier.fillMaxWidth().clickable { LocalPlayer.playList(matchedSongs.map { it.id }, i); onClose() }.padding(horizontal = 16.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.MusicNote, null, tint = LocalAccent.current, modifier = Modifier.size(24.dp))
                            Spacer(Modifier.width(14.dp))
                            Column {
                                Text(s.title, color = Ui.Ink, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(s.artist, color = Ui.InkDim, fontSize = 12.sp, maxLines = 1)
                            }
                        }
                    }
                }
                if (matchedSettings.isNotEmpty()) {
                    item { Label("Settings") }
                    items(matchedSettings.size) { i ->
                        val (name, action, _) = matchedSettings[i]
                        Row(Modifier.fillMaxWidth().clickable { Open.setting(ctx, action); onClose() }.padding(horizontal = 16.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.IcSettings, null, tint = Ui.InkDim, modifier = Modifier.size(22.dp))
                            Spacer(Modifier.width(14.dp))
                            Text(name, color = Ui.Ink, fontSize = 15.sp)
                        }
                    }
                }
                if (q.isNotBlank()) item {
                    Row(Modifier.fillMaxWidth().clickable { Open.webSearch(ctx, q); onClose() }.padding(horizontal = 16.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Public, null, tint = LocalAccent.current, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(14.dp))
                        Text("Search the web for \"${q.trim()}\"", color = Ui.Ink, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
private fun Label(t: String) = Text(t.uppercase(), color = Ui.InkDim, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 18.dp, top = 14.dp, bottom = 6.dp))

@Composable
private fun Answer(icon: ImageVector, big: String, small: String, onCopy: () -> Unit) {
    Row(
        Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color(0x1FFFFFFF)).clickable(onClick = onCopy).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = LocalAccent.current, modifier = Modifier.size(26.dp))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(big, color = Ui.Ink, fontSize = 26.sp, fontWeight = FontWeight.SemiBold, maxLines = 2)
            Text("$small · tap to copy", color = Ui.InkDim, fontSize = 12.sp)
        }
    }
}
