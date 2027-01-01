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
import com.nortch.music.cloud.Known
import com.nortch.music.cloud.*
import com.nortch.music.play.*
import com.nortch.music.say
import com.nortch.music.words.*
import com.nortch.music.work
import kotlinx.coroutines.*

// Making and changing playlists, also ones that fill themselves.

/** Its songs right now: the ones put in, or the ones that fit. */
fun Playlist.all(c: Known): List<Song> = rule?.let { smart(it, c.songs, c.song, c.plays, c.liked) } ?: songs.mapNotNull { c.song[it] }

@Composable fun PickList(songs: List<Song>) = Column {
    val c = Here
    Title("Add to playlist", Modifier.padding(horizontal = 20.dp, vertical = 6.dp), 23.sp)
    Line(onClick = { Nav.open { EditList(null, songs) } }) { Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, null, Modifier.size(24.dp), Hot); Name("New playlist", color = Hot) }
    Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
        c.lists.filter { it.rule == null }.forEach { l ->
            Line(onClick = { Nav.shut(); Cloud.addToList(l.id, songs.map { it.id }); say("Added to ${l.name}.") }) {
                val m = Modifier.size(44.dp)
                if (l.cover != null) Cover(l.cover, m) else Mosaic(l.songs.mapNotNull { c.song[it] }, m, name = l.name)
                Column { Name(l.name); Small(many(l.songs.size, "song") + if (l.together) ", together" else "") }
            }
        }
    }
}

/** What a playlist without a name is called. */
private fun nextName(c: Known): String { val n = c.lists.map { it.name }.toSet(); return (1..999).asSequence().map { "My playlist $it" }.first { it !in n } }

/** Songs to tick: the ones that go well with [like] first, or what was played and added last. */
private fun ideas(c: Known, like: List<Song>): List<Song> {
    val who = like.flatMap { singers(it.artist) }.map(::who).groupingBy { it }.eachCount()
    val at = HashMap<String, Int>()
    c.plays.take(400).forEachIndexed { i, p -> at.getOrPut(p.song) { i } }
    return c.songs.withIndex().sortedByDescending { (i, s) -> singers(s.artist).sumOf { who[who(it)] ?: 0 } * 40.0 + (if (s.id in c.liked) 8 else 0) + (at[s.id]?.let { 20.0 - it / 20.0 } ?: 0.0) - i / 1000.0 }.map { it.value }
}
@Composable private fun Ticks(has: Set<String>, like: List<Song>, high: androidx.compose.ui.unit.Dp, tap: (Song) -> Unit) = Column {
    val c = Here
    var q by remember { mutableStateOf("") }
    val all = remember(c.songs) { ideas(c, like) }
    val some = remember(q, all) { plain(q).let { t -> if (t.isEmpty()) all else all.filter { s -> t in s.find.first || t in s.find.second || t in s.find.third } } }
    Field(q, { q = it }, Modifier.padding(20.dp, 4.dp, 20.dp, 6.dp), "Search your songs", before = { Icon(Icons.Rounded.Search, null, Modifier.size(22.dp), Soft) }, shape = CircleShape, after = if (q.isEmpty()) null else { { Icon(Icons.Rounded.Close, "Clear", Modifier.size(20.dp).clickable { q = "" }, Soft) } })
    LazyColumn(Modifier.height(high)) {
        if (some.isEmpty()) item { Small(if (c.songs.isEmpty()) "No songs here yet." else "Nothing called that.", Modifier.padding(20.dp, 16.dp)) }
        items(some, { it.id }) { s ->
            val on = s.id in has
            Row(Modifier.fillMaxWidth().clickable(onClickLabel = if (on) "Take out" else "Put in") { tap(s) }.padding(20.dp, 6.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                Cover(s, Modifier.size(46.dp)); Column(Modifier.weight(1f)) { Name(s.title); if (s.artist.isNotEmpty()) Small(s.artist) }
                Box(Modifier.size(28.dp).clip(CircleShape).background(if (on) Hot else Card2), Alignment.Center) { Icon(if (on) Icons.Rounded.Check else Icons.Rounded.Add, null, Modifier.size(18.dp), if (on) OnHot else Paper) }
            }
        }
    }
}

/** A new playlist in one go: its name, its songs, done. */
@Composable fun MakeList() = Column {
    val c = Here
    val made = remember { nextName(c) }
    var name by remember { mutableStateOf("") }
    val picked = remember { mutableStateListOf<String>() }
    var together by remember { mutableStateOf(false) }
    Row(Modifier.padding(start = 20.dp, end = 12.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Title("New playlist", Modifier.weight(1f), 23.sp)
        Row(Modifier.clip(CircleShape).clickable { Nav.open { FromLink() } }.padding(12.dp, 9.dp), Arrangement.spacedBy(7.dp), Alignment.CenterVertically) { Icon(Icons.Rounded.Link, null, Modifier.size(19.dp), Hot); Name("From Spotify", color = Hot, size = 14.sp) }
    }
    Field(name, { name = it.take(120) }, Modifier.padding(20.dp, 8.dp, 20.dp, 8.dp), made)
    Ticks(picked.toSet(), remember { emptyList() }, 300.dp) { s -> if (!picked.remove(s.id)) picked += s.id }
    Row(Modifier.padding(start = 20.dp, end = 14.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Name("Together"); Small("Friends see it, and can add songs.") }; Check(together) { together = it } }
    Pill(if (picked.isEmpty()) "Create" else "Create with ${many(picked.size, "song")}", Modifier.padding(20.dp, 10.dp, 20.dp, 0.dp).fillMaxWidth(), true) { val id = Cloud.newList(name.trim().ifEmpty { made }, picked.toList(), together); Nav.shut(); Nav.go(View.Tape(id)) }
}

/** Puts songs in a playlist that's there already; each tap counts at once. */
@Composable fun AddSongs(id: String) = Column {
    val c = Here
    val l = c.lists.firstOrNull { it.id == id } ?: return@Column
    Title("Add to ${l.name}", Modifier.padding(horizontal = 20.dp, vertical = 2.dp), 23.sp, 1)
    Small(many(l.songs.size, "song") + " in it", Modifier.padding(start = 20.dp, bottom = 6.dp))
    Ticks(l.songs.toSet(), remember { l.songs.mapNotNull { c.song[it] } }, 400.dp) { s -> if (s.id in l.songs) Cloud.takeFromList(id, s.id) else Cloud.addToList(id, listOf(s.id)) }
    Pill("Done", Modifier.padding(20.dp, 10.dp, 20.dp, 0.dp).fillMaxWidth(), true) { Nav.shut() }
}

@Composable fun EditList(l: Playlist?, songs: List<Song> = emptyList(), first: Rule? = l?.rule) = Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 22.dp)) {
    val c = Here
    var name by remember { mutableStateOf(l?.name.orEmpty()) }
    var together by remember { mutableStateOf(l?.together ?: false) }
    var rule by remember { mutableStateOf(first) }
    var pic by remember { mutableStateOf<android.net.Uri?>(null) }
    var plain by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val pick = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.GetContent()) { if (it != null) { pic = it; plain = false } }
    val made = remember { nextName(c) }
    Title(if (l != null) "Edit playlist" else if (rule != null) "A playlist that fills itself" else "New playlist", size = 23.sp)
    Labeled("Name") { Field(name, { name = it }, hint = rule?.let { it.who.ifEmpty { it.genre } }?.ifEmpty { "Fills itself" } ?: made) }
    rule?.let { r -> Rules(r, c) { rule = it } }
    Row(Modifier.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Name("Together"); Small(if (rule != null) "Everyone in your cloud sees it, filled with their own likes and plays." else "Everyone in your cloud sees it and can add songs.", lines = 3) }; Check(together) { together = it } }
    if (l != null) Row(Modifier.padding(vertical = 6.dp), Arrangement.spacedBy(8.dp)) {
        Pill(if (pic == null) "Choose a cover" else "Cover chosen", icon = if (pic == null) Icons.Rounded.Image else Icons.Rounded.Check) { runCatching { pick.launch("image/*") }.onFailure { say("This phone has no picture picker.") } }
        if (l.cover != null && !plain) Pill("Use the songs' covers") { plain = true; pic = null }
    }
    Pill(if (busy) "Saving…" else if (l == null) "Create" else "Save", Modifier.fillMaxWidth().padding(top = 8.dp), true, on = !busy) {
        val more = rule?.let { mapOf("rule" to it.map()) }.orEmpty()
        val called = name.trim().ifEmpty { l?.name ?: rule?.let { it.who.ifEmpty { it.genre }.ifEmpty { "Fills itself" } } ?: made }
        if (l == null) { Nav.shut(); val id = Cloud.newList(called, songs.map { it.id }, together, more = more); if (songs.isEmpty()) Nav.go(View.Tape(id)) else say("Added to $called.") }
        else {
            busy = true
            work.launch(Dispatchers.Main) {
                val sent = pic?.let { Upload.sendCover(it) }
                if (pic != null && sent == null) say("The picture couldn't be sent. The rest is saved.")
                Cloud.editList(l.id, *(listOf("name" to called, "together" to together) + more.toList() + (if (sent != null) listOf("cover" to sent.first) else if (plain) listOf("cover" to "") else emptyList())).toTypedArray())
                Nav.shut()
            }
        }
    }
}

private val DAYS = listOf("0" to "Any time", "7" to "Last 7 days", "30" to "Last 30 days", "90" to "Last 3 months", "365" to "Last year")
private val PLAYED = listOf("any" to "Played or not", "often" to "Played more than once", "never" to "Not played lately")
private val ORDERS = listOf("new" to "Newest first", "plays" to "Most played first", "name" to "By name", "mix" to "Mixed, new every day")
private val MOST = listOf("25" to "25 songs", "50" to "50 songs", "100" to "100 songs", "250" to "250 songs", "0" to "All of them")
@Composable private fun Rules(r: Rule, c: Known, put: (Rule) -> Unit) {
    val n = remember(r, c.songs, c.plays, c.liked) { smart(r, c.songs, c.song, c.plays, c.liked).size }
    val who = remember(c.songs) { c.songs.flatMap { singers(it.artist) }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key } }
    val genres = remember(c.songs) { c.songs.map { it.genre }.filter { it.isNotEmpty() }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key } }
    /** What's there already, to tap instead of typing. */
    @Composable fun Ideas(all: List<String>, now: String, set: (String) -> Unit) {
        val t = plain(now)
        val some = all.filter { t in plain(it) && it != now }.take(8)
        if (some.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(6.dp)) { some.forEach { x -> Small(x, Modifier.clip(CircleShape).background(Card2).clickable { set(x) }.padding(12.dp, 7.dp), Paper) } }
    }
    Labeled("Singer") { Field(r.who, { put(r.copy(who = it)) }, hint = "Anyone"); Ideas(who, r.who) { put(r.copy(who = it)) } }
    Labeled("Genre") { Field(r.genre, { put(r.copy(genre = it)) }, hint = "Any"); Ideas(genres, r.genre) { put(r.copy(genre = it)) } }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.weight(1f)) { Labeled("From year") { Field(if (r.from > 0) "${r.from}" else "", { put(r.copy(from = digits(it).toIntOrNull() ?: 0)) }, hint = "Any", keys = Numbers) } }
        Box(Modifier.weight(1f)) { Labeled("To year") { Field(if (r.to > 0) "${r.to}" else "", { put(r.copy(to = digits(it).toIntOrNull() ?: 0)) }, hint = "Any", keys = Numbers) } }
    }
    @Composable fun Pick(name: String, all: List<Pair<String, String>>, now: String, set: (String) -> Unit) = Labeled(name) { Tabs(all, now, Modifier.horizontalScroll(rememberScrollState()), set) }
    Pick("Added", DAYS, "${r.days}") { put(r.copy(days = it.toInt())) }
    Pick("Played", PLAYED, r.played) { put(r.copy(played = it)) }
    Pick("Order", ORDERS, r.order) { put(r.copy(order = it)) }
    Pick("At most", MOST, "${r.max}") { put(r.copy(max = it.toInt())) }
    Row(Modifier.clickable(null, null) { put(r.copy(liked = !r.liked)) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) { Name("Only songs I like", Modifier.weight(1f)); Check(r.liked) { put(r.copy(liked = it)) } }
    Small("${many(n, "song")} right now. New songs that fit join by themselves.", color = Hot, lines = 2)
}

@Composable fun EditSong(s: Song) = Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 22.dp)) {
    var title by remember { mutableStateOf(s.title) }
    var artist by remember { mutableStateOf(s.artist) }
    var album by remember { mutableStateOf(s.album) }
    var genre by remember { mutableStateOf(s.genre) }
    var year by remember { mutableStateOf(if (s.year > 0) "${s.year}" else "") }
    var busy by remember { mutableStateOf(false) }
    val c = Here
    val shown = c.song[s.id] ?: s
    val pick = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.GetContent()) { u ->
        if (u != null) { busy = true; work.launch { val ok = Upload.newCover(shown, u); busy = false; say(if (ok) "New cover saved for everyone." else "That picture couldn't be saved. Try again.") } }
    }
    Title("Edit details", size = 23.sp)
    Row(Modifier.padding(vertical = 10.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) { Cover(shown, Modifier.size(84.dp), shape = RoundedCornerShape(16.dp)); Pill(if (busy) "Saving…" else "Change the cover", icon = Icons.Rounded.Image, on = !busy) { runCatching { pick.launch("image/*") }.onFailure { say("This phone has no picture picker.") } } }
    Labeled("Name") { Field(title, { title = it }) }
    Labeled("Singers") { Field(artist, { artist = it }, hint = "With commas between them") }
    Labeled("Album or film") { Field(album, { album = it }) }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Box(Modifier.weight(1.4f)) { Labeled("Genre") { Field(genre, { genre = it }) } }; Box(Modifier.weight(1f)) { Labeled("Year") { Field(year, { year = digits(it) }, keys = Numbers) } } }
    Spacer(Modifier.height(8.dp))
    Pill("Save", Modifier.fillMaxWidth(), true, on = title.isNotBlank()) { Nav.shut(); Cloud.editSong(Cloud.now.song[s.id] ?: s, "t" to title.trim(), "a" to artist.trim(), "l" to album.trim(), "g" to genre.trim(), "y" to (year.toIntOrNull() ?: 0)) }
}
