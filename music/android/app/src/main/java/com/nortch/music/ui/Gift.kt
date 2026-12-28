package com.nortch.music.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nortch.music.cloud.*
import com.nortch.music.play.Deck
import com.nortch.music.say
import com.nortch.music.words.*
import com.nortch.music.work

import android.app.DatePickerDialog
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlinx.coroutines.delay

// Something special for one person: made by a friend, seen only by the two of them.

val COLORS = listOf("", "#ff8fb1", "#ff6f8f", "#c79bff", "#8fb4ff", "#6fd3c1", "#ffc857", "#ff9b6a")
fun colorOf(hex: String?): Color = hex?.takeIf { it.isNotEmpty() }?.let { runCatching { Color(android.graphics.Color.parseColor(it)) }.getOrNull() } ?: OWN

/** Your own pick, or the color somebody chose for you. */
fun hotOf(c: com.nortch.music.cloud.CloudState, accent: String, cover: Int?) = if (cover != null) androidx.compose.ui.graphics.lerp(Color(cover), Color.White, 0.38f) else colorOf(accent.takeIf { it.isNotEmpty() && it != "song" } ?: c.gift?.color)

@Composable fun BackBar(title: String) = Row(Modifier.padding(8.dp, 8.dp, 20.dp, 8.dp), verticalAlignment = Alignment.CenterVertically) { Tap(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = Paper) { Nav.back() }; if (title.isNotEmpty()) Title(title, Modifier.padding(start = 6.dp), 26.sp, 2) }

/** Adds a song to someone's hidden playlist (song menu). */
fun addOurs(to: String, song: String) {
    val g = Cloud.now.gifts[to] ?: return
    if (g.ours.any { it.first == song }) return say("It's already in there.")
    Cloud.saveGift(to, g.copy(ours = g.ours + (song to "")))
    say("Hidden in ${g.nick.ifEmpty { "their" }} playlist. Add a few words in Settings.")
}

@Composable fun Special(id: String?) {
    val c by Cloud.state.collectAsStateWithLifecycle()
    val to = c.members.firstOrNull { it.id == id }
    if (to == null) return LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(bottom = Below)) {
        item { BackBar("Something special") }
        item { Small("Their own greetings, letters, special days and a hidden playlist. Only the two of you can see it.", Modifier.padding(20.dp, 4.dp, 20.dp, 12.dp), size = 15.sp, lines = 4) }
        items(c.members.filter { it.id != c.me?.id }, { it.id }) { m -> val g = c.gifts[m.id]; Line(onClick = { Nav.go(View.Special(m.id)) }) { Person(m, 46.dp); Column { Name(g?.nick?.ifEmpty { null } ?: m.name, size = 16.5.sp); Small(if (g == null) (if (m.user.isEmpty()) "" else "@${m.user}") else if (g.opened > 0) "Opened" else "Made, not opened yet") } } }
        if (c.members.size < 2) item { Small("They need to join first: send them the app and the invite code.", Modifier.padding(20.dp, 8.dp), lines = 3) }
    }
    val saved = c.gifts[to.id]
    var g by remember { mutableStateOf(saved ?: Gift()) }
    var lines by remember { mutableStateOf(saved?.hellos.orEmpty().joinToString("\n")) }
    var dirty by remember { mutableStateOf(false) }
    // Songs added from a song's menu meanwhile.
    LaunchedEffect(saved) { if (saved != null && !dirty) { g = saved; lines = saved.hellos.joinToString("\n") } }
    fun put(x: Gift) { g = x; dirty = true }
    val who = g.nick.ifEmpty { to.name.substringBefore(' ') }
    val ctx = LocalContext.current
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding().imePadding(), contentPadding = PaddingValues(bottom = Below)) {
        item { BackBar("Special for $who") }
        item {
            Column(Modifier.padding(horizontal = 20.dp), Arrangement.spacedBy(6.dp)) {
                Small("Only you and ${to.name} can see this.", size = 15.sp)
                Labeled("What you call them") { Field(g.nick, { put(g.copy(nick = it.take(40))) }, hint = to.name.substringBefore(' ')) }
                Labeled("Their greetings") { Small("One a line. The app picks a different one each time. {name} becomes $who.", lines = 3); Field(lines, { lines = it; dirty = true }, hint = "Hi {name} ♡\nDid you eat, {name}?", lines = 4) }
                Labeled("A letter") { Small("It opens over the whole app, once. Later it's in the hidden playlist.", lines = 2); Field(g.letter, { put(g.copy(letter = it)) }, lines = 6) }
                Labeled("Their color") { Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp)) { COLORS.forEach { x -> Box(Modifier.size(44.dp).clip(CircleShape).background(colorOf(x)).clickable { put(g.copy(color = x)) }.semantics { contentDescription = "Color ${x.ifEmpty { "of the app" }}" }, Alignment.Center) { if (g.color == x) Icon(Icons.Rounded.Check, "Chosen", Modifier.size(24.dp), OnHot) } } } }
                Labeled("Special days") {
                    Small("On that day the app greets them with these words, every year.", lines = 2)
                    g.days.forEachIndexed { i, (day, words) ->
                        fun set(d: String = day, t: String = words) = put(g.copy(days = g.days.mapIndexed { n, x -> if (n == i) d to t else x }))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Pill(if (day.isEmpty()) "Day" else SimpleDateFormat("d MMM", Locale.ENGLISH).format(SimpleDateFormat("yyyy-MM-dd", Locale.US).parse("2024-$day")!!)) {
                                val n = Calendar.getInstance()
                                DatePickerDialog(ctx, android.R.style.Theme_DeviceDefault_Dialog_Alert, { _, _, m, d -> set(d = "%02d-%02d".format(Locale.US, m + 1, d)) }, n.get(Calendar.YEAR), if (day.isEmpty()) n.get(Calendar.MONTH) else day.take(2).toInt() - 1, if (day.isEmpty()) n.get(Calendar.DAY_OF_MONTH) else day.takeLast(2).toInt()).show()
                            }
                            Field(words, { set(t = it.take(120)) }, Modifier.weight(1f), "Happy birthday, {name}")
                            Tap(Icons.Rounded.Close, "Remove", size = 20.dp) { put(g.copy(days = g.days.filterIndexed { n, _ -> n != i })) }
                        }
                    }
                    Pill("Add a day", icon = Icons.Rounded.Add) { put(g.copy(days = g.days + ("" to ""))) }
                }
                MakeTwo(g) { put(it) }
                Labeled("The hidden playlist") { Small("They find it by tapping the face in the greeting five times. Add songs from a song's menu: \"Hide for $who\".", lines = 4); Field(g.name, { put(g.copy(name = it.take(60))) }, hint = "Our songs") }
            }
        }
        itemsIndexed(g.ours, { _, x -> x.first }) { i, (id, words) ->
            val s = c.song[id] ?: return@itemsIndexed
            Row(Modifier.padding(20.dp, 7.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Cover(s.cover, Modifier.size(52.dp))
                Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp)) { Name(s.title); Field(words, { t -> put(g.copy(ours = g.ours.mapIndexed { n, x -> if (n == i) id to t.take(300) else x })) }, hint = "A few words about this one") }
                Column { Tap(Icons.Rounded.KeyboardArrowUp, "Up", on = i > 0, box = 38.dp) { put(g.copy(ours = g.ours.toMutableList().apply { add(i - 1, removeAt(i)) })) }; Tap(Icons.Rounded.Close, "Remove", size = 20.dp, box = 38.dp) { put(g.copy(ours = g.ours.filterIndexed { n, _ -> n != i })) } }
            }
        }
        item {
            Row(Modifier.padding(20.dp, 18.dp), Arrangement.spacedBy(10.dp)) {
                if (saved != null) Pill("Delete", Modifier.weight(1f)) { Nav.open { Sure("Take it all away?", "$who's greetings, letter and hidden playlist are deleted.", "Delete") { Cloud.dropGift(to.id); Nav.back() } } }
                Pill("Save", Modifier.weight(1.4f), true, Icons.Rounded.Favorite) {
                    val x = g.copy(hellos = lines.lines().map { it.trim() }.filter { it.isNotEmpty() }.take(60), days = g.days.filter { it.first.isNotEmpty() && it.second.isNotBlank() }, opens = g.opens.filter { it.on.isNotBlank() && it.text.isNotBlank() }, opened = if (g.letter == saved?.letter) g.opened else 0)
                    Cloud.saveGift(to.id, x); g = x; dirty = false
                    say("Saved. $who sees it the next time the app opens.")
                }
            }
        }
    }
}

/** The letter, the first time they open the app. */
@Composable fun Letter() {
    val c by Cloud.state.collectAsStateWithLifecycle()
    val g = c.gift ?: return
    if (g.letter.isBlank() || g.opened > 0) return
    var open by remember { mutableStateOf(false) }
    var spot by remember { mutableStateOf(Offset.Zero) }
    val beat = remember { Animatable(1f) }
    LaunchedEffect(open) { while (!open && !still) { delay(900); beat.animateTo(1.12f, tween(160)); beat.animateTo(1f, tween(420)) } }
    Box(Modifier.fillMaxSize().background(Ink).background(Brush.radialGradient(listOf(Hot.copy(alpha = 0.55f), Color.Transparent), radius = 1500f)).clickable(null, null) {}, Alignment.Center) {
        if (!open) Column(Modifier.clip(RoundedCornerShape(36.dp)).onGloballyPositioned { spot = it.boundsInRoot().center }.clickable { open = true; hearts(spot, 18) }.padding(40.dp), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
            Icon(Icons.Rounded.Favorite, null, Modifier.size(84.dp).graphicsLayer { scaleX = beat.value; scaleY = beat.value }, Hot)
            Title("For ${g.nick.ifEmpty { "you" }}", size = 32.sp); Small("From ${c.members.firstOrNull { it.id == g.from }?.name ?: "a friend"}. Tap to open.", size = 16.sp)
        }
        else Column(Modifier.fillMaxSize().systemBarsPadding()) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(28.dp, 40.dp), Arrangement.spacedBy(2.dp)) { Face("love", Modifier.padding(bottom = 18.dp), 30.sp); Words(g.letter) }
            Pill("Open my music", Modifier.fillMaxWidth().padding(24.dp), true) { Cloud.openedGift() }
        }
    }
}
@Composable fun Words(text: String) = text.lines().forEachIndexed { i, l ->
    val a = remember(l) { Animatable(if (still) 1f else 0f) }
    LaunchedEffect(l) { delay(300L + i * 260); a.animateTo(1f, tween(700)) }
    Text(l.ifEmpty { " " }, Modifier.graphicsLayer { alpha = a.value; translationY = (1 - a.value) * 30 }, Paper, 19.sp, fontFamily = Body, lineHeight = 30.sp)
}

/** The hidden playlist. */
@Composable fun Ours() {
    val c by Cloud.state.collectAsStateWithLifecycle()
    val d by Deck.state.collectAsStateWithLifecycle()
    val g = c.gift
    if (g == null) { LaunchedEffect(Unit) { Nav.back() }; return }
    var read by remember { mutableStateOf(false) }
    val list = g.ours.mapNotNull { (id, n) -> c.song[id]?.let { it to n } }
    val name = g.name.ifEmpty { "Our songs" }
    val songs = list.map { it.first }
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(bottom = Below)) {
        item { BackBar("") }
        item {
            Column(Modifier.fillMaxWidth().padding(20.dp, 0.dp, 20.dp, 18.dp), Arrangement.spacedBy(9.dp), Alignment.CenterHorizontally) {
                Face("love", size = 32.sp); Title(name, size = 32.sp); Small("${many(list.size, "song")}, from ${c.members.firstOrNull { it.id == g.from }?.name ?: "a friend"}", size = 15.sp)
                Row(Modifier.padding(top = 8.dp), Arrangement.spacedBy(10.dp)) { Pill("Play", main = true, icon = Icons.Rounded.PlayArrow) { Deck.play(songs, null, name) }; if (g.letter.isNotBlank()) Pill(if (read) "Close the letter" else "Read the letter") { read = !read } }
            }
        }
        if (g.opens.isNotEmpty()) item { Opens(g.opens) }
        if (read) item { Column(Modifier.padding(16.dp, 0.dp, 16.dp, 14.dp).fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Hot.copy(alpha = 0.16f)).padding(22.dp)) { Words(g.letter) } }
        items(list, { it.first.id }) { (s, n) ->
            Row(Modifier.padding(16.dp, 5.dp).fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(if (d.song == s.id) Hot.copy(alpha = 0.2f) else Card).clickable { if (d.song == s.id) Nav.now = true else Deck.play(songs, s.id, name) }.padding(12.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                Cover(s.cover, Modifier.size(82.dp), shape = RoundedCornerShape(16.dp))
                Column(Modifier.weight(1f)) { Name(s.title, size = 17.sp, lines = 2); Small(s.artist); if (n.isNotEmpty()) Small(n, Modifier.padding(top = 4.dp), Paper, 15.sp, 6) }
            }
        }
    }
}
