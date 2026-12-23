package com.nortch.app.island

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.Image
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.rounded.EditNote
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
import com.nortch.app.media.hourTime
import com.nortch.app.ui.common.AppIconImage
import com.nortch.app.ui.search.appIndex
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
    val mine by Notes.items.collectAsState()
    val ink = cardInk()
    var q by remember { mutableStateOf(searchPreview) }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    // The keyboard comes up only when you tap the box: then the island takes the keyboard
    // focus (it can't type without it) and the box gets the cursor.
    val typing by IslandEvents.typing.collectAsState()
    val focused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(typing, focused) {
        if (!typing || !focused) return@LaunchedEffect
        delay(40)
        try {
            focus.requestFocus()
            keyboard?.show()
        } catch (_: Exception) {
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            keyboard?.hide()
            IslandEvents.typing.value = false
        }
    }

    // Typing stays smooth on a 3 GB phone: the results are worked out off the main thread,
    // a moment after the typing pauses, with the app names simplified only once.
    val index = remember(all, s.hidden) { appIndex(all, s.hidden) }
    val inspect = androidx.compose.ui.platform.LocalInspectionMode.current
    var found by remember { mutableStateOf(if (inspect) findAll(q, index, history, clips, mine) else Found.NONE) }
    LaunchedEffect(q, index, history, clips, mine) {
        if (q.isNotBlank() && found.q.isNotBlank()) delay(70)
        found = withContext(Dispatchers.Default) { findAll(q, index, history, clips, mine) }
    }
    val nq = found.nq
    val apps = found.apps
    val calc = found.calc
    val conv = found.conv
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
    val sets = found.sets
    val notes = found.notes
    val clipHits = found.clips
    @Suppress("UNUSED_EXPRESSION") nq

    fun done() = IslandEvents.close()

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().height(42.dp).clip(RoundedCornerShape(14.dp)).liquidGlass(14.dp).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.Search, null, tint = ink.dim, modifier = Modifier.size(19.dp))
            Spacer(Modifier.width(9.dp))
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (q.isEmpty()) Text("Apps, 12×8, 5 km in miles, settings…", color = ink.faint, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                BasicTextField(
                    q, { q = it }, singleLine = true,
                    textStyle = TextStyle(color = ink.main, fontSize = 15.sp),
                    cursorBrush = SolidColor(ink.main),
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
                // Not typing yet: a tap on the box starts typing (and brings up the keyboard).
                if (!typing) Box(Modifier.matchParentSize().clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null) { IslandEvents.typing.value = true })
            }
            if (q.isNotEmpty()) Icon(Icons.Rounded.Close, "Clear", tint = ink.dim, modifier = Modifier.size(28.dp).clip(CircleShape).clickable { q = "" }.padding(5.dp))
        }
        Spacer(Modifier.height(8.dp))
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (q.isBlank()) item {
                Text(
                    "Type to find apps, do sums (12×8), convert (10 km in miles, 50 usd in inr), open a setting, or find a note, a notification or something you copied.",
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
                            GlassIcon(a, 48.dp, s.iconShape)
                            Text(a.label, color = Color.White, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 3.dp))
                        }
                    }
                }
            }
            items(sets.size) { k ->
                val (name, action, _) = sets[k]
                ResultRow(Icons.Rounded.Settings, name, "Settings") { done(); Open.setting(ctx, action) }
            }
            items(found.mine.size, key = { "m" + found.mine[it].id }) { k ->
                val n = found.mine[k]
                ResultRow(Icons.Rounded.EditNote, n.short.replace('\n', ' '), if (n.task) "To-do" else "Note") { IslandEvents.openNote(n.id) }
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

/** Everything the search found for [q]. */
private class Found(
    val q: String,
    val nq: String,
    val apps: List<AppInfo>,
    val calc: SearchMath.Answer?,
    val conv: SearchMath.Conversion?,
    val sets: List<Triple<String, String, String>>,
    val notes: List<NotifEntry>,
    val clips: List<Clip>,
    val mine: List<Note>,
) {
    companion object {
        val NONE = Found("", "", emptyList(), null, null, emptyList(), emptyList(), emptyList(), emptyList())
    }
}

private fun findAll(q: String, index: com.nortch.app.ui.search.AppIndex, history: List<NotifEntry>, clips: List<Clip>, mine: List<Note>): Found {
    val nq = norm(q).trim()
    if (q.isBlank()) return Found.NONE
    return Found(
        q, nq,
        matchApps(index, nq, 10),
        SearchMath.calculate(q),
        SearchMath.convert(q),
        matchSettings(nq, 3),
        if (nq.length < 2) emptyList() else history.asSequence().filter { it.find.contains(nq) }.take(5).toList(),
        if (nq.length < 2) emptyList() else clips.filter { norm(it.text).contains(nq) }.take(3),
        if (nq.length < 2) emptyList() else mine.asSequence().filter { norm(it.text).contains(nq) }.take(4).toList(),
    )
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
    LiquidGlass(Modifier.fillMaxWidth(), radius = 16.dp, tint = Color(0xFFFFE9A8), onClick = onClick) {
    val ink = LocalInk.current
    Row(
        Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = ink.accent, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(text, color = ink.main, fontSize = 19.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("Tap to copy", color = ink.dim, fontSize = 10.5.sp)
        }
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

/**
 * Your last 700 notifications, newest first, under Today / Yesterday / dates: tap to
 * open, × to remove, and the app icons on top show just one app's.
 */
@Composable
internal fun AlertsTab() {
    val ctx = LocalContext.current
    val s by Prefs.settings.collectAsState()
    val list by NotifHistory.items.collectAsState()
    val pics by NotifHistory.pictures.collectAsState()
    val all by Apps.list.collectAsState()
    val byPkg = remember(all) { all.associateBy { it.pkg } }
    var only by remember { mutableStateOf<String?>(null) }
    // The apps with the most notifications, for the filter row.
    // Up to 10,000 notifications: the app counts, the filter and the day headings are worked
    // out in the background, so a new message never makes the list stutter.
    val inspect = androidx.compose.ui.platform.LocalInspectionMode.current
    val view by androidx.compose.runtime.produceState(if (inspect) alertsView(list, only) else AlertsView.EMPTY, list, only) {
        value = withContext(Dispatchers.Default) { alertsView(list, only) }
    }
    val top = view.top
    if (only != null && view.ready && only !in top) only = null
    val shown = view.shown
    val rows = view.rows
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    // Long-press a message to answer it (or a message bubble's long-press brings you here).
    var replying by remember { mutableStateOf(IslandEvents.replyTo.value) }
    val replyTo by IslandEvents.replyTo.collectAsState()
    LaunchedEffect(replyTo, rows) {
        if (replyTo == 0L) return@LaunchedEffect
        val k = rows.indexOfFirst { entryOf(it)?.id == replyTo }
        if (k < 0) return@LaunchedEffect
        replying = replyTo
        IslandEvents.replyTo.value = 0L
        listState.animateScrollToItem((k - 1).coerceAtLeast(0))
    }
    when {
        !s.island.history -> Empty("Notification history is off.\nTurn it on in Nortch → Dynamic Island.")
        list.isEmpty() -> Empty(if (Notifs.service == null) "Give Nortch notification access (in the app)\nto keep your notifications here." else "Your notifications will be kept here —\nthe last ${NotifHistory.MAX}, from every app.")
        else -> Column(Modifier.fillMaxSize()) {
            if (top.size > 1) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 6.dp)) {
                    item {
                        Box(
                            Modifier.height(30.dp).clip(RoundedCornerShape(15.dp)).background(if (only == null) Color.White else Chip).clickable { only = null }.padding(horizontal = 11.dp),
                            contentAlignment = Alignment.Center,
                        ) { Text("All", color = if (only == null) Color.Black else Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold) }
                    }
                    items(top.size, key = { top[it] }) { k ->
                        val pkg = top[k]
                        val app = byPkg[pkg]
                        val on = only == pkg
                        Box(
                            Modifier.size(30.dp).clip(CircleShape).then(if (on) Modifier.background(Color.White) else if (LocalKit.current != null) Modifier.background(Chip) else Modifier.liquidGlass(15.dp)).clickable { only = if (on) null else pkg },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (app != null) AppIconImage(app, 22.dp, "circle") else Text(pkg.substringAfterLast('.').take(1).uppercase(), color = if (on) Color.Black else Color.White, fontSize = 12.sp)
                        }
                    }
                }
            }
            Box(Modifier.weight(1f)) {
                LazyColumn(Modifier.fillMaxSize(), state = listState, verticalArrangement = Arrangement.spacedBy(6.dp), contentPadding = PaddingValues(end = 10.dp)) {
                    items(rows.size, key = { k -> rows[k].let { entryOf(it)?.id ?: ("d" + (it as DayHead).first) } }, contentType = { k -> if (rows[k] is DayHead) 0 else 1 }) { k ->
                        when (val r = rows[k]) {
                            is NotifEntry -> NotifRow(
                                r, byPkg[r.pkg], pics[r.sender], s.iconShape, replying == r.id,
                                onLongPress = { replying = if (replying == r.id) 0L else r.id },
                                onReplyDone = { replying = 0L },
                            ) { e -> IslandEvents.close(); NotifHistory.open(ctx, e) }
                            is ChatRow -> NotifRow(
                                r.e, byPkg[r.e.pkg], pics[r.e.sender], s.iconShape, replying == r.e.id, before = r.before,
                                onLongPress = { replying = if (replying == r.e.id) 0L else r.e.id },
                                onReplyDone = { replying = 0L },
                            ) { e -> IslandEvents.close(); NotifHistory.open(ctx, e) }
                            is DayHead -> Text(r.label, color = Dim, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 4.dp, top = if (k == 0) 0.dp else 6.dp))
                        }
                    }
                }
                ScrollBar(listState, rows.size, { k -> view.days.getOrNull(k) ?: "" }, Modifier.align(Alignment.CenterEnd))
            }
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                val who = only?.let { byPkg[it]?.label ?: it.substringAfterLast('.') }
                Text(
                    if (who != null) "${shown.size} from $who" else "${list.size} of the last ${NotifHistory.MAX} · hold one to reply",
                    color = Dim, fontSize = 11.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                // Two taps to clear, so a stray touch can't wipe them all.
                var sure by remember { mutableStateOf(false) }
                LaunchedEffect(sure) {
                    if (sure) {
                        delay(3000)
                        sure = false
                    }
                }
                LaunchedEffect(only) { sure = false }
                Text(
                    when {
                        !sure -> if (who != null) "Clear $who" else "Clear"
                        who != null -> "Tap again to clear $who"
                        else -> "Tap again to clear all"
                    },
                    color = Color(0xFFFF453A), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable {
                        if (!sure) sure = true
                        else {
                            val pkg = only
                            if (pkg != null) {
                                NotifHistory.removeApp(pkg)
                                only = null
                            } else NotifHistory.clear()
                            sure = false
                        }
                    }.padding(4.dp),
                )
            }
        }
    }
}

/** The Alerts tab's list, worked out off the main thread. */
internal class AlertsView(val top: List<String>, val shown: List<NotifEntry>, val rows: List<Any>, val ready: Boolean, val days: List<String> = emptyList()) {
    companion object {
        val EMPTY = AlertsView(emptyList(), emptyList(), emptyList(), false)
    }
}

internal fun alertsView(list: List<NotifEntry>, only: String?): AlertsView {
    val counts = HashMap<String, Int>()
    for (e in list) counts[e.pkg] = (counts[e.pkg] ?: 0) + 1
    val top = counts.entries.sortedByDescending { it.value }.take(12).map { it.key }
    val shown = if (only == null || only !in counts) list else list.filter { it.pkg == only }
    val rows = withDays(shown, together = true)
    // The day each row falls on, for the scroll bar's label.
    val days = ArrayList<String>(rows.size)
    var day = ""
    for (r in rows) {
        if (r is DayHead) day = r.label
        days += day
    }
    return AlertsView(top, shown, rows, true, days)
}

/** A day's heading in the list ([first]: the id of its first notification, so it's unique). */
internal class DayHead(val label: String, val first: Long)

/** A chat that sent several in one day: its newest message, and the ones [before] it. */
internal class ChatRow(val e: NotifEntry, val before: MutableList<NotifEntry> = ArrayList(4))

/** The notification a row of the list shows (null for a day's heading). */
internal fun entryOf(row: Any): NotifEntry? = when (row) {
    is NotifEntry -> row
    is ChatRow -> row.e
    else -> null
}

/**
 * The list with "Today", "Yesterday" or a date before each day's first notification. With
 * [together], a chat shows once a day (its newest message, the others behind it) instead of
 * filling the list.
 */
internal fun withDays(list: List<NotifEntry>, now: Long = System.currentTimeMillis(), together: Boolean = false): List<Any> {
    val out = ArrayList<Any>(list.size + 16)
    val cal = java.util.Calendar.getInstance()
    fun dayOf(t: Long): Int {
        cal.timeInMillis = t
        return cal.get(java.util.Calendar.YEAR) * 1000 + cal.get(java.util.Calendar.DAY_OF_YEAR)
    }
    val today = dayOf(now)
    val yesterday = dayOf(now - 86_400_000L)
    val fmt = java.text.SimpleDateFormat("EEE, d MMM", java.util.Locale.getDefault())
    var last = Int.MAX_VALUE
    // Where each chat of this day is in the list.
    val chats = HashMap<String, Int>()
    for (e in list) {
        val d = dayOf(e.at)
        // (A message that arrived late, after newer ones, doesn't start its day twice.)
        if (d < last) {
            val label = when (d) {
                today -> "Today"
                yesterday -> "Yesterday"
                else -> fmt.format(java.util.Date(e.at))
            }
            out += DayHead(label, e.id)
            last = d
            chats.clear()
        }
        if (together && e.key.isNotEmpty()) {
            val k = chats[e.key]
            if (k != null) {
                val row = out[k]
                if (row is ChatRow) row.before += e
                else out[k] = ChatRow(row as NotifEntry).also { it.before += e }
                continue
            }
            chats[e.key] = out.size
        }
        out += e
    }
    return out
}

@Composable
private fun NotifRow(
    e: NotifEntry,
    app: AppInfo?,
    picture: androidx.compose.ui.graphics.ImageBitmap?,
    shape: String,
    replying: Boolean = false,
    before: List<NotifEntry> = emptyList(),
    onLongPress: () -> Unit = {},
    onReplyDone: () -> Unit = {},
    onOpen: (NotifEntry) -> Unit,
) {
    val view = androidx.compose.ui.platform.LocalView.current
    val ctx = LocalContext.current
    val h24 = remember { android.text.format.DateFormat.is24HourFormat(ctx) }
    // The chat's earlier messages, unfolded.
    var more by remember(e.key) { mutableStateOf(false) }
    LiquidGlass(Modifier.fillMaxWidth().animateContentSize(androidx.compose.animation.core.spring(dampingRatio = 0.85f, stiffness = 420f)), radius = 18.dp, onLongClick = {
        com.nortch.app.util.Haptics.press(view)
        onLongPress()
    }, onClick = { onOpen(e) }) {
    val ink = LocalInk.current
    Column {
    Row(
        Modifier.padding(start = 10.dp, top = 9.dp, bottom = 9.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(36.dp)) {
            when {
                picture != null -> Image(picture, null, Modifier.size(36.dp).clip(CircleShape), contentScale = ContentScale.Crop)
                app != null -> AppIconImage(app, 36.dp, shape)
                else -> Box(Modifier.size(36.dp).clip(CircleShape).background(ink.chip), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Notifications, null, tint = ink.main, modifier = Modifier.size(18.dp))
                }
            }
            // The app's own icon in the corner when the picture is someone's photo.
            if (picture != null && app != null) Box(Modifier.align(Alignment.BottomEnd).size(15.dp).clip(CircleShape).background(Color.Black).padding(1.dp)) {
                AppIconImage(app, 13.dp, "circle")
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(e.title.ifBlank { app?.label ?: "" }, color = ink.main, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                Spacer(Modifier.width(6.dp))
                Text(listOfNotNull(app?.label?.takeIf { it != e.title }, hourTime(e.at, h24)).joinToString(" · "), color = ink.dim, fontSize = 10.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (e.text.isNotBlank()) Text(e.text, color = ink.main.copy(alpha = 0.75f), fontSize = 12.5.sp, lineHeight = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        // One row per chat: how many it stands for, and a tap shows them.
        if (before.isNotEmpty()) Box(
            Modifier.padding(start = 6.dp).height(24.dp).clip(RoundedCornerShape(12.dp)).background(ink.main.copy(alpha = if (more) 0.3f else 0.16f)).clickable { more = !more }.padding(horizontal = 9.dp),
            contentAlignment = Alignment.Center,
        ) { Text("${before.size + 1}", color = ink.main, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
        Icon(
            Icons.Rounded.Close, "Remove", tint = ink.dim,
            modifier = Modifier.size(30.dp).clip(CircleShape).clickable {
                if (before.isEmpty()) NotifHistory.remove(e.id) else NotifHistory.removeAll(before.mapTo(HashSet()) { it.id }.also { it += e.id })
            }.padding(7.dp),
        )
    }
    if (more) Column(Modifier.fillMaxWidth().padding(start = 56.dp, end = 14.dp, bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        for (b in before.take(12)) Row {
            Text(b.text.ifBlank { b.title }, color = ink.main.copy(alpha = 0.7f), fontSize = 12.sp, lineHeight = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            Text(hourTime(b.at, h24), color = ink.dim, fontSize = 10.5.sp, maxLines = 1)
        }
        if (before.size > 12) Text("and ${before.size - 12} more", color = ink.dim, fontSize = 11.sp)
    }
    if (replying) ReplyBox(e, onReplyDone)
    }
    }
}

/**
 * Answer a message right here: type, or tap the mic and say it (your phone's own speech
 * recognition), then send — it goes through the app's own reply, like replying from the
 * notification shade. The speaker reads the message out loud.
 */
@Composable
private fun ReplyBox(e: NotifEntry, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val ink = LocalInk.current
    val canReply = remember(e.id) { NotifHistory.canReply(e.id) }
    var text by remember(e.id) { mutableStateOf("") }
    var note by remember(e.id) { mutableStateOf("") }
    val listening by Voice.listening.collectAsState()
    val typing by IslandEvents.typing.collectAsState()
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val focused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(typing, focused) {
        if (!typing || !focused) return@LaunchedEffect
        delay(40)
        try {
            focus.requestFocus()
            keyboard?.show()
        } catch (_: Exception) {
        }
    }
    DisposableEffect(e.id) {
        onDispose {
            Voice.stop()
            IslandEvents.typing.value = false
        }
    }
    fun send() {
        val t = text.trim()
        if (t.isEmpty()) return
        if (NotifHistory.reply(e.id, t)) {
            note = "Sent ✓"
            text = ""
            keyboard?.hide()
            IslandEvents.typing.value = false
        } else note = "Couldn't send from here — tap the message to open the app"
    }
    LaunchedEffect(note) {
        if (note.startsWith("Sent")) {
            delay(1100)
            onDone()
        }
    }
    Column(Modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        if (canReply) Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(20.dp)).liquidGlass(20.dp).padding(horizontal = 14.dp), contentAlignment = Alignment.CenterStart) {
                if (text.isEmpty()) Text(if (listening) "Listening…" else "Reply to ${e.title.ifBlank { "them" }}", color = ink.faint, fontSize = 13.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                BasicTextField(
                    text, { text = it }, singleLine = true,
                    textStyle = TextStyle(color = ink.main, fontSize = 13.5.sp),
                    cursorBrush = SolidColor(ink.main),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { send() }),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                )
                if (!typing) Box(Modifier.matchParentSize().clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null) { IslandEvents.typing.value = true })
            }
            Spacer(Modifier.width(6.dp))
            // Say it instead of typing it.
            RoundButton(if (listening) Icons.Rounded.Stop else Icons.Rounded.Mic, if (listening) Color(0xFFFF453A) else Color.White.copy(alpha = 0f)) {
                if (listening) Voice.stop()
                else Voice.listen(ctx, { t, _ -> text = t }) { why ->
                    note = when (why) {
                        "mic" -> "Allow the microphone for Nortch (in the app) to speak replies"
                        "heard nothing" -> "Didn't catch that — tap the mic and try again"
                        else -> "Speech isn't available on this phone"
                    }
                }
            }
            Spacer(Modifier.width(6.dp))
            RoundButton(Icons.Rounded.Send, if (text.isNotBlank()) goColor() else Color.White.copy(alpha = 0f)) { send() }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            val speaking by Voice.speaking.collectAsState()
            Row(
                Modifier.height(30.dp).clip(RoundedCornerShape(15.dp)).liquidGlass(15.dp).clickable {
                    if (speaking) Voice.hush() else Voice.speak(ctx, listOf(e.title, e.text).filter { it.isNotBlank() }.joinToString(". "))
                }.padding(horizontal = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(if (speaking) Icons.Rounded.Stop else Icons.Rounded.VolumeUp, null, tint = ink.main, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(5.dp))
                Text(if (speaking) "Stop" else "Read aloud", color = ink.main, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.width(8.dp))
            Text(
                when {
                    note.isNotEmpty() -> note
                    !canReply -> "This app doesn't allow replies from outside — tap to open it"
                    else -> ""
                },
                color = if (note.startsWith("Sent")) ink.good else ink.dim, fontSize = 11.sp, maxLines = 2, lineHeight = 14.sp, modifier = Modifier.weight(1f),
            )
        }
    }
}

/** A button that does it: add, send. */
@Composable
internal fun goColor() = LocalKit.current?.fill ?: Color(0xFF0A84FF)

@Composable
internal fun RoundButton(icon: ImageVector, fill: Color, onClick: () -> Unit) {
    val bg by androidx.compose.animation.animateColorAsState(fill, tween(180), label = "round")
    val kit = LocalKit.current
    val tint = if (fill.alpha < 0.1f) cardInk().main else if (kit != null && fill == kit.fill) kit.onFill else Color.White
    Box(
        Modifier.size(40.dp).clip(CircleShape).liquidGlass(20.dp).background(bg)
            .then(if (kit != null && fill == kit.fill) Modifier.border(1.2.dp, kit.fillEdge, CircleShape) else Modifier).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(19.dp))
    }
}

/**
 * A clean scroll bar for long lists: a thin bar on the side that shows while the list moves.
 * Grab it and drag to fly through thousands of notifications — the day you're at shows beside
 * your finger.
 */
@Composable
private fun ScrollBar(state: androidx.compose.foundation.lazy.LazyListState, count: Int, dayAt: (Int) -> String, modifier: Modifier) {
    if (count < 14) return
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var dragging by remember { mutableStateOf(false) }
    var dragFrac by remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    val moving = state.isScrollInProgress || dragging
    val show by androidx.compose.animation.core.animateFloatAsState(
        if (moving) 1f else 0f,
        tween(if (moving) 150 else 500, delayMillis = if (moving) 0 else 900),
        label = "bar",
    )
    val frac by remember(count) {
        androidx.compose.runtime.derivedStateOf {
            val visible = state.layoutInfo.visibleItemsInfo.size.coerceAtLeast(1)
            val maxFirst = (count - visible).coerceAtLeast(1)
            (state.firstVisibleItemIndex.toFloat() / maxFirst).coerceIn(0f, 1f)
        }
    }
    if (show <= 0.01f) return
    androidx.compose.foundation.layout.BoxWithConstraints(modifier.fillMaxHeight().width(if (dragging) 150.dp else 22.dp)) {
        val density = androidx.compose.ui.platform.LocalDensity.current
        val h = constraints.maxHeight.toFloat()
        val thumb = with(density) { 44.dp.toPx() }
        val f = if (dragging) dragFrac else frac
        androidx.compose.foundation.Canvas(Modifier.matchParentSize().graphicsLayer { alpha = show }) {
            val w = (if (dragging) 7.dp else 4.dp).toPx()
            val x = size.width - w - 1.dp.toPx()
            drawRoundRect(Color.White.copy(alpha = 0.1f), topLeft = androidx.compose.ui.geometry.Offset(x, 0f), size = androidx.compose.ui.geometry.Size(w, size.height), cornerRadius = androidx.compose.ui.geometry.CornerRadius(w / 2))
            drawRoundRect(Color.White.copy(alpha = if (dragging) 0.95f else 0.7f), topLeft = androidx.compose.ui.geometry.Offset(x, f * (size.height - thumb)), size = androidx.compose.ui.geometry.Size(w, thumb), cornerRadius = androidx.compose.ui.geometry.CornerRadius(w / 2))
        }
        // The grab strip along the edge.
        Box(Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(22.dp).pointerInput(count) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                down.consume()
                dragging = true
                fun jump(y: Float) {
                    dragFrac = ((y - thumb / 2) / (h - thumb).coerceAtLeast(1f)).coerceIn(0f, 1f)
                    val idx = (dragFrac * (count - 1)).roundToInt()
                    scope.launch { state.scrollToItem(idx) }
                }
                jump(down.position.y)
                while (true) {
                    val ev = awaitPointerEvent()
                    val c = ev.changes.firstOrNull { it.id == down.id } ?: break
                    c.consume()
                    jump(c.position.y)
                    if (!c.pressed) break
                }
                dragging = false
            }
        })
        // Which day you're at.
        if (dragging) {
            val day = dayAt((dragFrac * (count - 1)).roundToInt())
            if (day.isNotEmpty()) Box(
                Modifier.align(Alignment.TopEnd).offset { androidx.compose.ui.unit.IntOffset(-28.dp.roundToPx(), (dragFrac * (h - thumb) + thumb / 2 - 16.dp.toPx()).roundToInt()) }
                    .height(32.dp).clip(RoundedCornerShape(16.dp)).background(Color(0xE6000000)).liquidGlass(16.dp).padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) { Text(day, color = cardInk().main, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) }
        }
    }
}

@Composable
internal fun Empty(text: String) {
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
