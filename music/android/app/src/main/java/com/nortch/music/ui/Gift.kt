package com.nortch.music.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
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
import com.nortch.music.cloud.Known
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
/** The colors somebody can pick: the pink ones are only for the two of them. */
fun colorsFor(c: Known) = if (both(c)) COLORS else COLORS.filter { it != "#ff8fb1" && it != "#ff6f8f" }
fun colorOf(hex: String?): Color = hex?.takeIf { it.isNotEmpty() }?.let { runCatching { Color(android.graphics.Color.parseColor(it)) }.getOrNull() } ?: OWN

/** Your own pick, or the color somebody chose for you. */
fun hotOf(c: Known, accent: String, cover: Int?) = if (cover != null) androidx.compose.ui.graphics.lerp(Color(cover), Color.White, 0.38f) else (accent.takeIf { it.isNotEmpty() && it != "song" && it in colorsFor(c) } ?: c.gift?.color?.ifEmpty { null })?.let { colorOf(it) } ?: theme.hot

@Composable fun BackBar(title: String) = Row(Modifier.padding(8.dp, 8.dp, 20.dp, 8.dp), verticalAlignment = Alignment.CenterVertically) { Tap(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = Paper) { Nav.back() }; if (title.isNotEmpty()) Title(title, Modifier.padding(start = 6.dp), 26.sp, 2) }

/** Adds a song to someone's hidden playlist (song menu). */
fun addOurs(to: String, song: String) {
    val g = Cloud.now.gifts[to] ?: return
    if (g.ours.any { it.first == song }) return say("It's already in there.")
    Cloud.saveGift(to, g.copy(ours = g.ours + (song to "")))
    say("Hidden in ${g.nick.ifEmpty { "their" }} playlist. Add a few words in Settings.")
}

/** One of the looks, in its own colors. */
@Composable fun ThemeChip(x: Theme, on: Boolean, pick: () -> Unit) = Row(
    Modifier.clip(CircleShape).background(Brush.verticalGradient(listOf(x.top ?: Color(0xFF3A3446), x.ink))).border(if (on) 2.5.dp else 1.dp, if (on) Color.White else Color(0x40FFFFFF), CircleShape).clickable(onClick = pick).semantics { contentDescription = x.title + if (on) ", chosen" else "" }.padding(16.dp, 11.dp),
    Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
) { if (on) Icon(Icons.Rounded.Check, null, Modifier.size(17.dp), Color.White) else Box(Modifier.size(13.dp).clip(CircleShape).background(x.hot)); Name(x.title, color = Color.White, size = 14.5.sp) }

@Composable fun Special(id: String?) {
    val c = Here
    // "@name": somebody who isn't here yet.
    val to = c.people.firstOrNull { it.id == id || id != null && id == "@" + it.user } ?: id?.takeIf { it.startsWith("@") }?.let { Member(it, it.drop(1).replaceFirstChar { x -> x.uppercase() }, 330, null, it.drop(1)) }
    // (Only who brings the songs makes something special.)
    if (!mayAdd(c)) return Column(Modifier.statusBarsPadding()) { BackBar("") }
    if (to == null) return LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(bottom = Below)) {
        item { BackBar("Something special") }
        item { Small("Their own greetings, letters, special days and a hidden playlist. Only the two of you can see it.", Modifier.padding(20.dp, 4.dp, 20.dp, 12.dp), size = 15.sp, lines = 4) }
        items(c.people.filter { it.id != c.me?.id }, { it.id }) { m -> val g = c.gifts[m.id]; Line(onClick = { Nav.go(View.Special(m.id)) }) { Person(m, 46.dp); Column { Name(g?.nick?.ifEmpty { null } ?: m.name, size = 16.5.sp); Small(if (g == null) (if (m.user.isEmpty()) "" else "@${m.user}") else if (g.opened > 0) "Opened" else "Made, not opened yet") } } }
        items(c.gifts.keys.filter { it.startsWith("@") }, { it }) { k -> Line(onClick = { Nav.go(View.Special(k)) }) { Person(Member(k, k.drop(1), 330, null), 46.dp); Column { Name(c.gifts[k]?.nick?.ifEmpty { null } ?: k, size = 16.5.sp); Small("Ready. Waits for $k to join.") } } }
        item {
            var user by remember { mutableStateOf("") }
            val clean = user.lowercase().filter { it in 'a'..'z' || it in '0'..'9' || it == '_' || it == '.' }.take(20)
            Column(Modifier.padding(20.dp, 14.dp), Arrangement.spacedBy(10.dp)) {
                Name("Not here yet?", size = 17.sp)
                Small("Make it now. The moment someone joins with this username, it's theirs, and nobody else's.", lines = 3)
                Field(user, { user = it.take(24) }, hint = "Their username")
                Pill("Make it", Modifier.fillMaxWidth(), true, Icons.Rounded.Favorite, clean.length > 2) { Nav.go(View.Special("@$clean")) }
            }
        }
    }
    val saved = c.gifts[to.id]
    // (A new one starts with something sweet, to change.)
    var g by remember(to.id) { mutableStateOf(saved ?: Gift(nick = if (to.id.startsWith("@")) to.name else "", hellos = SWEET, look = "pink", letter = letter(Clock.newYear), days = sweetDays(Clock.newYear))) }
    var lines by remember(to.id) { mutableStateOf(g.hellos.joinToString("\n")) }
    var notes by remember(to.id) { mutableStateOf(g.notes.joinToString("\n")) }
    var jar by remember(to.id) { mutableStateOf(false) }
    var dirty by remember(to.id) { mutableStateOf(false) }
    // Songs added from a song's menu meanwhile.
    LaunchedEffect(saved) { if (saved != null && !dirty) { g = saved; lines = saved.hellos.joinToString("\n"); notes = saved.notes.joinToString("\n") } }
    fun put(x: Gift) { g = x; dirty = true }
    val who = g.nick.ifEmpty { to.name.substringBefore(' ') }
    val ctx = LocalContext.current
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding().imePadding(), contentPadding = PaddingValues(bottom = Below)) {
        item { BackBar("Special for $who") }
        item {
            Column(Modifier.padding(horizontal = 20.dp), Arrangement.spacedBy(6.dp)) {
                Small("Only you and ${to.name} can see this.", size = 15.sp)
                Preview(who, g.look)
                Labeled("What you call them") { Field(g.nick, { put(g.copy(nick = it.take(40))) }, hint = to.name.substringBefore(' ')) }
                Labeled("What they call you") { Small("That's your name in their app. Everyone else sees ${c.me?.name?.substringBefore(' ')?.ifEmpty { null } ?: "your own"}.", lines = 2); Field(g.call ?: PET, { put(g.copy(call = it.take(40))) }, hint = PET) }
                Labeled("How their app looks") { Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) { THEMES.forEach { x -> ThemeChip(x, g.look.ifEmpty { "night" } == x.id) { put(g.copy(look = x.id, color = "")) } } } }
                Labeled("Their greetings") { Small("One a line. The app picks a different one each time. {name} becomes $who.", lines = 3); Field(lines, { lines = it; dirty = true }, hint = "Hi {name} ♡\nDid you eat, {name}?", lines = 4) }
                Labeled("A jar of little notes") {
                    val n = notes.lines().count { it.isNotBlank() }
                    Small(if (n == 0) "Empty, so there's no jar. Write a few and $who opens one every day." else "$who opens one every day, on their first page. ${many(n, "note")} in it.", lines = 3)
                    if (jar) Field(notes, { notes = it; dirty = true }, hint = "One a line", lines = 7) else Pill(if (n == 0) "Write notes" else "Read and change them") { jar = true }
                }
                Labeled("A letter") { Small("It opens over the whole app, once. Later it's in the hidden playlist. Make it your own words.", lines = 3); Field(g.letter, { put(g.copy(letter = it)) }, lines = 6) }
                Labeled("Their color") { Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp)) { COLORS.forEach { x -> Box(Modifier.size(44.dp).clip(CircleShape).background(colorOf(x)).clickable { put(g.copy(color = x)) }.semantics { contentDescription = "Color ${x.ifEmpty { "of the app" }}" }, Alignment.Center) { if (g.color == x) Icon(Icons.Rounded.Check, "Chosen", Modifier.size(24.dp), OnHot) } } } }
                Labeled("Special days") {
                    Small("On that day the app greets them with these words, every year.", lines = 2)
                    g.days.forEachIndexed { i, (day, words) ->
                        fun set(d: String = day, t: String = words) = put(g.copy(days = g.days.mapIndexed { n, x -> if (n == i) d to t else x }))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Pill(if (day.isEmpty()) "Pick a day" else SimpleDateFormat("d MMM", Locale.ENGLISH).format(SimpleDateFormat("yyyy-MM-dd", Locale.US).parse("2024-$day")!!)) {
                                val n = Calendar.getInstance()
                                DatePickerDialog(ctx, android.R.style.Theme_DeviceDefault_Dialog_Alert, { _, _, m, d -> set(d = "%02d-%02d".format(Locale.US, m + 1, d)) }, n.get(Calendar.YEAR), if (day.isEmpty()) n.get(Calendar.MONTH) else day.take(2).toInt() - 1, if (day.isEmpty()) n.get(Calendar.DAY_OF_MONTH) else day.takeLast(2).toInt()).show()
                            }
                            Field(words, { set(t = it.take(120)) }, Modifier.weight(1f), "Happy birthday, {name} \u2661")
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
                    val x = g.copy(hellos = lines.lines().map { it.trim() }.filter { it.isNotEmpty() }.take(60), days = g.days.filter { it.first.isNotEmpty() && it.second.isNotBlank() }, opens = g.opens.filter { it.on.isNotBlank() && it.text.isNotBlank() }, jar = notes.lines().map { it.trim().take(300) }.filter { it.isNotEmpty() }.take(400).takeIf { it != JAR }, opened = if (g.letter == saved?.letter) g.opened else 0)
                    Cloud.saveGift(to.id, x); g = x; dirty = false
                    say(if (to.id.startsWith("@")) "Saved. It waits for ${to.id}." else "Saved. It's on $who's phone now.")
                }
            }
        }
    }
}

/** The letter, the first time they open the app. */
@Composable fun Letter() {
    val c = Here
    val g = c.gift ?: return
    if (g.letter.isBlank() || g.opened > 0) return
    var open by remember { mutableStateOf(false) }
    val spot = remember { Spot() }
    val beat = remember { Animatable(1f) }
    LaunchedEffect(open) { while (!open && !still) { delay(900); beat.animateTo(1.07f, tween(160)); beat.animateTo(1f, tween(420)) } }
    Box(Modifier.fillMaxSize().background(Ink).background(Brush.radialGradient(listOf(Hot.copy(alpha = 0.55f), Color.Transparent), radius = 1500f)).clickable(null, null) {}, Alignment.Center) {
        if (!open) Column(Modifier.clip(RoundedCornerShape(36.dp)).spot(spot).clickable { open = true; hearts(spot.middle, 18); rain(12) }.padding(40.dp), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
            val b = rememberBeing { "hug" }
            SideEffect { b.hat = Clock.month == 0 && Clock.day < 8; b.beat = true }
            LaunchedEffect(Unit) { while (!still) { delay(2600); b.feel("hug", 1500); b.float('h', 2) } }
            Alive(b, Modifier.graphicsLayer { scaleX = beat.value; scaleY = beat.value }, 210.dp, touch = false)
            Title("For ${g.nick.ifEmpty { "you" }}", size = 32.sp); Small("From ${c.people.firstOrNull { it.id == g.from }?.name ?: "a friend"}. Tap to open.", size = 16.sp)
        }
        else Column(Modifier.fillMaxSize().systemBarsPadding()) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(28.dp, 40.dp), Arrangement.spacedBy(2.dp)) { Face("love", Modifier.padding(bottom = 18.dp), 30.sp); Words(g.letter.replace("{name}", g.nick.ifEmpty { c.me?.name?.substringBefore(' ').orEmpty() })) }
            Pill("Open my music", Modifier.fillMaxWidth().padding(24.dp), true) { Cloud.openedGift() }
        }
    }
}
@Composable fun Words(text: String) = text.lines().forEachIndexed { i, l ->
    val a = remember(l) { Animatable(if (still) 1f else 0f) }
    LaunchedEffect(l) { delay(300L + i * 260); a.animateTo(1f, tween(700)) }
    Text(l.ifEmpty { " " }, Modifier.graphicsLayer { alpha = a.value; translationY = (1 - a.value) * 30 }, Paper, fontSize = 19.sp, fontFamily = Body, lineHeight = 30.sp)
}

/** The hidden playlist. */
@Composable fun Ours() {
    val c = Here
    val d = Tune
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
                val b = rememberBeing { if (Tune.on) "sing" else "love" }
                val wears by com.nortch.music.Prefs.wears.collectAsStateWithLifecycle()
                SideEffect { b.wears = wears; b.beat = Tune.on }
                Alive(b, wide = 190.dp) { b.feel(listOf("kiss", "shy", "laugh", "love").random(), 2400); b.float('h', 3) }
                Title(name, size = 32.sp); Small("${many(list.size, "song")}, from ${c.people.firstOrNull { it.id == g.from }?.name ?: "a friend"}", size = 15.sp)
                Row(Modifier.padding(top = 8.dp), Arrangement.spacedBy(10.dp)) { Pill("Play", main = true, icon = Icons.Rounded.PlayArrow) { Deck.play(songs, null, name) }; if (g.letter.isNotBlank()) Pill(if (read) "Close the letter" else "Read the letter") { read = !read } }
                if (Jar.taken.isNotEmpty()) Pill("${many(Jar.taken.size, "little note")} from the jar") { Nav.open { Notes(g) } }
            }
        }
        if (g.opens.isNotEmpty()) item { Opens(g.opens) }
        if (read) item { Column(Modifier.padding(16.dp, 0.dp, 16.dp, 14.dp).fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Hot.copy(alpha = 0.16f)).padding(22.dp)) { Words(g.letter.replace("{name}", g.nick.ifEmpty { c.me?.name?.substringBefore(' ').orEmpty() })) } }
        items(list, { it.first.id }) { (s, n) ->
            Row(Modifier.padding(16.dp, 5.dp).fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(if (d.song == s.id) Hot.copy(alpha = 0.2f) else Card).clickable { if (d.song == s.id) Nav.now = true else Deck.play(songs, s.id, name) }.padding(12.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                Cover(s.cover, Modifier.size(82.dp), shape = RoundedCornerShape(16.dp))
                Column(Modifier.weight(1f)) { Name(s.title, size = 17.sp, lines = 2); Small(s.artist); if (n.isNotEmpty()) Small(n, Modifier.padding(top = 4.dp), Paper, 15.sp, 6) }
            }
        }
    }
}
