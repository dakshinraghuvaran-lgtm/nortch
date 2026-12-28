package com.nortch.music.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nortch.music.Prefs
import com.nortch.music.app
import com.nortch.music.cloud.*
import com.nortch.music.play.*
import com.nortch.music.say
import com.nortch.music.words.*
import com.nortch.music.work
import kotlinx.coroutines.*

// For the two of them: how many days, what's next, and letters for later.

/** The letters that were opened on this phone. */
private val read = mutableStateListOf<String>().apply { addAll(Prefs.get("letters read").orEmpty().split(" ").filter { it.isNotEmpty() }) }
private fun locked(x: Later) = x.day.isNotEmpty() && x.day > dayName(System.currentTimeMillis())
fun dayOf(d: String): String { val now = dayName(System.currentTimeMillis()).take(4); return java.text.SimpleDateFormat(if (d.take(4) == now) "d MMMM" else "d MMMM yyyy", java.util.Locale.ENGLISH).format(java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).parse(d)!!) }
private fun openOne(x: Later, at: Offset) {
    if (locked(x)) return say("This one opens on ${dayOf(x.day)}.")
    if (x.id !in read) { read += x.id; Prefs.put("letters read", read.joinToString(" ")); hearts(at, 14) }
    Nav.open {
        val c by Cloud.state.collectAsStateWithLifecycle()
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 24.dp), Arrangement.spacedBy(10.dp)) {
            Face("love", size = 28.sp); Title("Open when ${x.on}", size = 25.sp)
            Column(Modifier.padding(vertical = 8.dp)) { Words(x.text) }
            c.song[x.song]?.let { s -> Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Card2).clickable { Deck.play(listOf(s), s.id, "Open when ${x.on}") }.padding(10.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Cover(s.cover, Modifier.size(48.dp)); Column(Modifier.weight(1f)) { Name(s.title); Small(s.artist) }; Icon(Icons.Rounded.PlayArrow, "Play", Modifier.padding(end = 6.dp).size(28.dp), Hot) } }
            Pill("Close", Modifier.fillMaxWidth(), true) { Nav.shut() }
        }
    }
}
/** The closed and opened letters, in the hidden playlist. */
@Composable fun Opens(all: List<Later>) = Column(Modifier.padding(16.dp, 0.dp, 16.dp, 12.dp), Arrangement.spacedBy(10.dp)) {
    all.chunked(2).forEach { two ->
        Row(Modifier.height(IntrinsicSize.Min), Arrangement.spacedBy(10.dp)) {
            two.forEach { x ->
                var spot by remember { mutableStateOf(Offset.Zero) }
                val shut = locked(x)
                val seen = x.id in read
                Column(Modifier.weight(1f).fillMaxHeight().positioned { spot = it }.clip(RoundedCornerShape(20.dp)).background(if (shut || seen) Card else Hot.copy(alpha = 0.22f)).clickable { openOne(x, spot) }.padding(14.dp), Arrangement.spacedBy(3.dp)) {
                    Icon(if (shut) Icons.Rounded.Lock else if (seen) Icons.Rounded.Drafts else Icons.Rounded.Mail, null, Modifier.padding(bottom = 5.dp).size(24.dp), if (shut || seen) Soft else Hot)
                    Small(if (shut) "Opens ${dayOf(x.day)}" else "Open when", size = 12.5.sp, lines = 2); Name(x.on, lines = 3)
                }
            }
            if (two.size == 1) Spacer(Modifier.weight(1f))
        }
    }
}

/** On the first page. */
@OptIn(ExperimentalLayoutApi::class)
@Composable fun ForTwo() {
    val c by Cloud.state.collectAsStateWithLifecycle()
    val mine = c.gift?.takeIf { it.since.isNotEmpty() || it.days.isNotEmpty() || it.opens.isNotEmpty() }
    val (other, g) = mine?.let { it.from to it } ?: c.gifts.entries.firstOrNull { it.value.since.isNotEmpty() || it.value.days.isNotEmpty() }?.toPair() ?: return
    val name = c.members.firstOrNull { it.id == other }?.name?.substringBefore(' ') ?: return
    val who = if (mine == null) g.nick.ifEmpty { name } else name
    val n = daysSince(g.since)
    val next = nextDay(g)?.takeIf { it.left <= 60 }
    val due = mine?.opens?.firstOrNull { it.day.isNotEmpty() && !locked(it) && it.id !in read }
    if (n <= 0 && next == null && due == null) return
    val hot = if (g.color.isNotEmpty()) colorOf(g.color) else Hot
    FlowRow(Modifier.padding(20.dp, 0.dp, 20.dp, 14.dp), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) {
        @Composable fun Chip(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String, m: Modifier = Modifier) = Row(m.clip(CircleShape).background(hot.copy(alpha = 0.2f)).padding(13.dp, 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { Icon(icon, null, Modifier.size(16.dp), hot); Name(text, size = 13.5.sp) }
        if (n > 0) Chip(Icons.Rounded.Favorite, "${num(n.toLong())} days with $who")
        if (next != null) {
            val years = dayName(System.currentTimeMillis() + next.left * 86_400_000L).take(4).toInt() - (g.since.take(4).toIntOrNull() ?: 0)
            val words = if (next.began) many(years, "year") else next.text.replace("{name}", g.nick.ifEmpty { if (mine != null) c.me?.name?.substringBefore(' ').orEmpty() else name })
            Chip(Icons.Rounded.Event, if (next.left == 0) "Today: $words" else "${many(next.left, "day")} to ${if (next.began || mine == null) words else "a surprise"}")
        }
        if (due != null) { var spot by remember { mutableStateOf(Offset.Zero) }; Chip(Icons.Rounded.Mail, "A letter from $who opened today", Modifier.positioned { spot = it }.clip(CircleShape).clickable { openOne(due, spot) }) }
    }
}

/** For whoever makes it: since when, and the letters. */
@Composable fun ColumnScope.MakeTwo(g: Gift, put: (Gift) -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    fun ask(now: String, max: Boolean, set: (String) -> Unit) {
        val n = java.util.Calendar.getInstance()
        android.app.DatePickerDialog(ctx, android.R.style.Theme_DeviceDefault_Dialog_Alert, { _, y, m, d -> set("%04d-%02d-%02d".format(java.util.Locale.US, y, m + 1, d)) }, now.take(4).toIntOrNull() ?: n.get(java.util.Calendar.YEAR), now.drop(5).take(2).toIntOrNull()?.minus(1) ?: n.get(java.util.Calendar.MONTH), now.drop(8).toIntOrNull() ?: n.get(java.util.Calendar.DAY_OF_MONTH)).apply { if (max) datePicker.maxDate = System.currentTimeMillis() }.show()
    }
    val c by Cloud.state.collectAsStateWithLifecycle()
    Labeled("Since when") {
        Small("The day it all began. Both of you see how many days it is, and what's next.", lines = 3)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) { Pill(if (g.since.isEmpty()) "Pick the day" else dayOf(g.since)) { ask(g.since, true) { put(g.copy(since = it)) } }; if (g.since.isNotEmpty()) { Small("${num(daysSince(g.since).toLong())} days", Modifier.weight(1f)); Tap(Icons.Rounded.Close, "Remove", size = 20.dp) { put(g.copy(since = "")) } } }
    }
    Labeled("Open when…") {
        Small("Letters for later, in the hidden playlist. With a date, one stays closed until that day, and shows on the first page then.", lines = 4)
        g.opens.forEachIndexed { i, x ->
            fun at(y: Later) = put(g.copy(opens = g.opens.mapIndexed { n, z -> if (n == i) y else z }))
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Card).padding(12.dp), Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) { Name("Open when", Modifier.weight(1f)); Tap(Icons.Rounded.Close, "Remove", size = 20.dp) { put(g.copy(opens = g.opens.filterIndexed { n, _ -> n != i })) } }
                Field(x.on, { at(x.copy(on = it.take(80))) }, hint = "you miss me")
                Field(x.text, { at(x.copy(text = it.take(5000))) }, hint = "The words inside", lines = 3)
                Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                    Pill(if (x.day.isEmpty()) "Any day" else "Not before ${dayOf(x.day)}", icon = Icons.Rounded.Event) { if (x.day.isEmpty()) ask("", false) { at(x.copy(day = it)) } else at(x.copy(day = "")) }
                    Pill(c.song[x.song]?.title?.take(24) ?: "With a song", icon = Icons.Rounded.MusicNote) { if (x.song.isNotEmpty()) at(x.copy(song = "")) else Nav.open { PickSong { at(x.copy(song = it.id)) } } }
                }
            }
        }
        Pill("Add a letter", icon = Icons.Rounded.Add) { put(g.copy(opens = g.opens + Later(java.util.UUID.randomUUID().toString().take(8)))) }
    }
}

/** One song, from all of them. */
@Composable fun PickSong(done: (Song) -> Unit) = Column {
    val c by Cloud.state.collectAsStateWithLifecycle()
    var q by remember { mutableStateOf("") }
    val some = remember(q, c.songs) { plain(q).let { t -> c.songs.filter { t.isEmpty() || t in it.find.first || t in it.find.second }.take(60) } }
    Field(q, { q = it }, Modifier.padding(20.dp, 4.dp, 20.dp, 8.dp), "Which song?", before = { Icon(Icons.Rounded.Search, null, Modifier.size(22.dp), Soft) }, shape = CircleShape)
    LazyColumn(Modifier.height(380.dp)) { items(some, { it.id }) { s -> Line(onClick = { Nav.shut(); done(s) }) { Cover(s.cover, Modifier.size(44.dp)); Column { Name(s.title); Small(s.artist) } } } }
}
