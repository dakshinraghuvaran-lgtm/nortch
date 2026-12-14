package com.nortch.app.island

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.CurrencyExchange
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Straighten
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nortch.app.data.AppInfo
import com.nortch.app.data.Apps
import com.nortch.app.data.Prefs
import com.nortch.app.media.NotifEntry
import com.nortch.app.media.NotifHistory
import com.nortch.app.media.Notifs
import com.nortch.app.ui.common.AppIconImage
import com.nortch.app.ui.search.matchApps
import com.nortch.app.ui.search.matchSettings
import com.nortch.app.ui.search.norm
import com.nortch.app.util.Open
import com.nortch.app.util.SearchMath
import com.nortch.app.util.httpGet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject

private val Dim = Color.White.copy(alpha = 0.55f)
private val Chip = Color(0x1FFFFFFF)
private val Card = Color(0xFF1C1C1E)

/* ---------------- search ---------------- */

/** Screenshots/tests only: what's typed when the Search tab opens. */
internal var searchPreview = ""

/** Search from the island: apps, sums and units, settings, your notifications and clips, the web. */
@Composable
internal fun SearchTab() {
    val ctx = LocalContext.current
    val s by Prefs.settings.collectAsState()
    val all by Apps.list.collectAsState()
    val history by NotifHistory.items.collectAsState()
    val clips by Clips.items.collectAsState()
    var q by remember { mutableStateOf(searchPreview) }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    // The keyboard can only come up once the island's window has the focus.
    val focused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(focused) {
        if (!focused) return@LaunchedEffect
        delay(60)
        try {
            focus.requestFocus()
            keyboard?.show()
        } catch (_: Exception) {
        }
    }
    DisposableEffect(Unit) { onDispose { keyboard?.hide() } }

    val nq = norm(q).trim()
    val apps = remember(nq, all) { matchApps(all, s.hidden, nq, 10) }
    val calc = remember(q) { SearchMath.calculate(q) }
    val conv = remember(q) { SearchMath.convert(q) }
    var rate by remember { mutableStateOf<Pair<String, Double>?>(null) }
    LaunchedEffect(conv?.from, conv?.to) {
        rate = null
        val c = conv ?: return@LaunchedEffect
        if (c.kind != "currency") return@LaunchedEffect
        delay(300)
        val r = withContext(Dispatchers.IO) {
            httpGet("https://api.frankfurter.app/latest?from=${c.from}&to=${c.to}")?.let {
                try {
                    JSONObject(it).getJSONObject("rates").getDouble(c.to)
                } catch (_: Exception) {
                    null
                }
            }
        }
        if (r != null) rate = "${c.from}${c.to}" to r
    }
    val sets = remember(nq) { matchSettings(nq, 3) }
    val notes = remember(nq, history) {
        if (nq.length < 2) emptyList() else history.filter { norm(it.title).contains(nq) || norm(it.text).contains(nq) }.take(4)
    }
    val clipHits = remember(nq, clips) {
        if (nq.length < 2) emptyList() else clips.filter { norm(it.text).contains(nq) }.take(3)
    }

    fun done() = IslandEvents.close()

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().height(42.dp).clip(RoundedCornerShape(14.dp)).background(Chip).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.Search, null, tint = Dim, modifier = Modifier.size(19.dp))
            Spacer(Modifier.width(9.dp))
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (q.isEmpty()) Text("Apps, 12×8, 5 km in miles, settings…", color = Color.White.copy(alpha = 0.35f), fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                BasicTextField(
                    q, { q = it }, singleLine = true,
                    textStyle = TextStyle(color = Color.White, fontSize = 15.sp),
                    cursorBrush = SolidColor(Color.White),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = {
                        val first = apps.firstOrNull()
                        if (first != null) {
                            done()
                            Apps.launch(ctx, first)
                        } else if (q.isNotBlank()) {
                            done()
                            Open.webSearch(ctx, q.trim())
                        }
                    }),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                )
            }
            if (q.isNotEmpty()) Icon(Icons.Rounded.Close, "Clear", tint = Dim, modifier = Modifier.size(28.dp).clip(CircleShape).clickable { q = "" }.padding(5.dp))
        }
        Spacer(Modifier.height(8.dp))
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (q.isBlank()) item {
                Text(
                    "Type to find apps, do sums (12×8), convert (10 km in miles, 50 usd in inr), open a setting, or find a notification or something you copied.",
                    color = Dim, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
                )
            }
            if (calc != null) item { AnswerRow(Icons.Rounded.Calculate, "= ${calc.text}") { copy(ctx, calc.text) } }
            if (conv != null && conv.kind == "unit") item { AnswerRow(Icons.Rounded.Straighten, conv.text) { copy(ctx, conv.text) } }
            if (conv != null && conv.kind == "currency") item {
                val r = rate?.takeIf { it.first == "${conv.from}${conv.to}" }?.second
                val text = if (r != null) SearchMath.money(conv.amount * r, conv.to) else "Getting today's rate…"
                AnswerRow(Icons.Rounded.CurrencyExchange, text) { if (r != null) copy(ctx, text) }
            }
            if (apps.isNotEmpty()) item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(horizontal = 2.dp)) {
                    items(apps.size, key = { apps[it].key }) { k ->
                        val a = apps[k]
                        Column(Modifier.width(56.dp).clickable { done(); Apps.launch(ctx, a) }, horizontalAlignment = Alignment.CenterHorizontally) {
                            AppIconImage(a, 44.dp, s.iconShape)
                            Text(a.label, color = Color.White, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 3.dp))
                        }
                    }
                }
            }
            items(sets.size) { k ->
                val (name, action, _) = sets[k]
                ResultRow(Icons.Rounded.Settings, name, "Settings") { done(); Open.setting(ctx, action) }
            }
            items(notes.size, key = { "n" + notes[it].id }) { k ->
                val e = notes[k]
                ResultRow(Icons.Rounded.Notifications, e.title.ifBlank { appName(all, e.pkg) }, e.text) { done(); NotifHistory.open(ctx, e) }
            }
            items(clipHits.size, key = { "c" + clipHits[it].at }) { k ->
                val c = clipHits[k]
                ResultRow(Icons.Rounded.ContentPaste, c.text.replace('\n', ' '), "Clipboard · tap to paste") { IslandHost.current?.paste(c.text) ?: copy(ctx, c.text) }
            }
            if (q.isNotBlank()) item {
                ResultRow(Icons.Rounded.Public, "Search the web for \"${q.trim()}\"", "") { done(); Open.webSearch(ctx, q.trim()) }
            }
        }
    }
}

private fun copy(ctx: Context, text: String) {
    try {
        (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Nortch", text))
        IslandEvents.close()
        IslandEvents.show(Moment.Copied(false))
    } catch (_: Exception) {
    }
}

private fun appName(all: List<AppInfo>, pkg: String) = all.firstOrNull { it.pkg == pkg }?.label ?: pkg.substringAfterLast('.')

@Composable
private fun AnswerRow(icon: ImageVector, text: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Card).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = Color(0xFFFFD60A), modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(text, color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("Tap to copy", color = Dim, fontSize = 10.5.sp)
        }
    }
}

@Composable
private fun ResultRow(icon: ImageVector, title: String, sub: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(horizontal = 6.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(30.dp).clip(CircleShape).background(Chip), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = Color.White, modifier = Modifier.size(16.dp))
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, fontSize = 13.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (sub.isNotEmpty()) Text(sub, color = Dim, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/* ---------------- notifications ---------------- */

/** Your last 100 notifications, newest first: tap to open, × to remove. */
@Composable
internal fun AlertsTab() {
    val ctx = LocalContext.current
    val s by Prefs.settings.collectAsState()
    val list by NotifHistory.items.collectAsState()
    val all by Apps.list.collectAsState()
    val byPkg = remember(all) { all.associateBy { it.pkg } }
    when {
        !s.island.history -> Empty("Notification history is off.\nTurn it on in Nortch → Dynamic Island.")
        list.isEmpty() -> Empty(if (Notifs.service == null) "Give Nortch notification access (in the app)\nto keep your notifications here." else "Your notifications will be kept here —\nthe last ${NotifHistory.MAX}, from every app.")
        else -> Column(Modifier.fillMaxSize()) {
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(list.size, key = { list[it].id }) { k -> NotifRow(list[k], byPkg[list[k].pkg], s.iconShape) { e -> IslandEvents.close(); NotifHistory.open(ctx, e) } }
            }
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${list.size} of the last ${NotifHistory.MAX} · tap to open", color = Dim, fontSize = 11.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                // Two taps to clear, so a stray touch can't wipe them all.
                var sure by remember { mutableStateOf(false) }
                LaunchedEffect(sure) {
                    if (sure) {
                        delay(3000)
                        sure = false
                    }
                }
                Text(
                    if (sure) "Tap again to clear all" else "Clear", color = Color(0xFFFF453A), fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { if (sure) NotifHistory.clear() else sure = true }.padding(4.dp),
                )
            }
        }
    }
}

@Composable
private fun NotifRow(e: NotifEntry, app: AppInfo?, shape: String, onOpen: (NotifEntry) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Card).clickable { onOpen(e) }.padding(start = 10.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(36.dp)) {
            val icon = e.icon
            when {
                icon != null -> Image(icon, null, Modifier.size(36.dp).clip(CircleShape), contentScale = ContentScale.Crop)
                app != null -> AppIconImage(app, 36.dp, shape)
                else -> Box(Modifier.size(36.dp).clip(CircleShape).background(Chip), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Notifications, null, tint = Color.White, modifier = Modifier.size(18.dp))
                }
            }
            // The app's own icon in the corner when the picture is someone's photo.
            if (icon != null && app != null) Box(Modifier.align(Alignment.BottomEnd).size(15.dp).clip(CircleShape).background(Color.Black).padding(1.dp)) {
                AppIconImage(app, 13.dp, "circle")
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(e.title.ifBlank { app?.label ?: "" }, color = Color.White, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                Spacer(Modifier.width(6.dp))
                Text(listOfNotNull(app?.label?.takeIf { it != e.title }, since(e.at)).joinToString(" · "), color = Dim, fontSize = 10.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (e.text.isNotBlank()) Text(e.text, color = Color.White.copy(alpha = 0.75f), fontSize = 12.5.sp, lineHeight = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Icon(Icons.Rounded.Close, "Remove", tint = Dim, modifier = Modifier.size(30.dp).clip(CircleShape).clickable { NotifHistory.remove(e.id) }.padding(7.dp))
    }
}

@Composable
private fun Empty(text: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(text, color = Dim, fontSize = 13.sp, textAlign = TextAlign.Center, lineHeight = 18.sp)
    }
}

/** "now", "5m", "2h", "yesterday", "3d". */
internal fun since(t: Long, now: Long = System.currentTimeMillis()): String {
    val m = (now - t) / 60_000
    return when {
        m < 1 -> "now"
        m < 60 -> "${m}m"
        m < 24 * 60 -> "${m / 60}h"
        m < 48 * 60 -> "yesterday"
        else -> "${m / 1440}d"
    }
}
