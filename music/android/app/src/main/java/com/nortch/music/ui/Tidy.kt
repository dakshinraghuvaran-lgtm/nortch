package com.nortch.music.ui

import androidx.core.net.toUri
import com.nortch.music.cloud.Upload
import com.nortch.music.cloud.Phone
import com.nortch.music.cloud.mayAdd
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.CloudUpload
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
import com.nortch.music.cloud.*
import com.nortch.music.play.*
import com.nortch.music.say
import com.nortch.music.words.*
import com.nortch.music.work
import kotlinx.coroutines.*

// Many songs at once, and songs that are in the cloud twice or miss their cover or singer.

/** Songs that are picked: while [on], a tap picks. */
object Chosen {
    var on by mutableStateOf(false)
    val ids = mutableStateListOf<String>()
    var list by mutableStateOf<String?>(null)
    fun start(first: List<String>, from: String? = null) { ids.clear(); ids += first; list = from; on = true }
    fun flip(id: String) { if (!ids.remove(id)) ids += id }
    fun stop() { on = false; ids.clear(); list = null }
}
/** Over the bar at the bottom while songs are being picked. */
@Composable fun Several(m: Modifier) {
    val c = Here
    val songs = Chosen.ids.mapNotNull { c.song[it] }
    val l = c.lists.firstOrNull { it.id == Chosen.list && it.rule == null }
    val own = songs.filter { it.by == c.me?.id }
    // (The ones only this phone has can't be changed or downloaded, but brought to everyone.)
    val cloud = songs.filter { it.here.isEmpty() }
    val near = songs.filter { it.here.isNotEmpty() }
    fun then(f: () -> Unit) { f(); Chosen.stop() }
    Column(m.fillMaxWidth().clickable(null, null) {}.glass(26.dp).padding(8.dp, 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) { Name(if (songs.isEmpty()) "Tap songs to choose them" else "${many(songs.size, "song")} chosen", Modifier.weight(1f).padding(start = 12.dp)); Tap(Icons.Rounded.Close, "Stop choosing", tint = Paper) { Chosen.stop() } }
        if (songs.isNotEmpty()) Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            Tap(Icons.AutoMirrored.Rounded.QueueMusic, "Add to queue", tint = Paper) { then { Deck.playLast(songs) } }
            Tap(Icons.AutoMirrored.Rounded.PlaylistAdd, "Add to playlist", tint = Paper) { then { Nav.open { PickList(songs) } } }
            if (near.isNotEmpty() && mayAdd(c)) Tap(Icons.Rounded.CloudUpload, "Add for everyone", tint = Paper) { then { Upload.add(near.map { it.here.toUri() }); say("${many(near.size, "song")} on the way up.") } }
            if (near.isNotEmpty() && cloud.isEmpty()) Tap(Icons.Rounded.VisibilityOff, "Don't show them here", tint = Paper) { then { Phone.hide(near); say("Hidden. Settings brings them back.") } }
            if (cloud.isNotEmpty()) Tap(Icons.Rounded.Download, "Download", tint = Paper) { then { Files.download(cloud) } }
            if (cloud.isNotEmpty()) Tap(Icons.Rounded.Edit, "Edit details", tint = Paper) { Nav.open { EditMany(cloud) } }
            if (l != null) Tap(Icons.Rounded.PlaylistRemove, "Remove from ${l.name}", tint = Paper) { then { songs.forEach { Cloud.takeFromList(l.id, it.id) } } }
            if (own.isNotEmpty()) Tap(Icons.Rounded.Delete, "Delete from cloud", tint = Bad) { Nav.open { Sure("Delete ${many(own.size, "song")}?", "They go away for everyone in your cloud, and from all playlists." + if (own.size < songs.size) " Songs your friends added stay." else "", "Delete") { then { wipe(own) } } } }
        }
    }
}
private fun wipe(songs: List<Song>) { Files.forget(songs.map { it.id }); songs.forEach(Cloud::removeSong); say("Deleted ${many(songs.size, "song")}.") }

@Composable private fun EditMany(songs: List<Song>) = Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 22.dp)) {
    var artist by remember { mutableStateOf("") }
    var album by remember { mutableStateOf("") }
    var genre by remember { mutableStateOf("") }
    var year by remember { mutableStateOf("") }
    var pic by remember { mutableStateOf<android.net.Uri?>(null) }
    var busy by remember { mutableStateOf(false) }
    val pick = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.GetContent()) { if (it != null) pic = it }
    fun same(f: (Song) -> String) = songs.map(f).distinct().let { if (it.size == 1) it[0].ifEmpty { "Not set" } else "Different ones" }
    Title("Edit ${many(songs.size, "song")}", size = 23.sp)
    Small("What you leave empty stays as it is.")
    Labeled("Singers") { Field(artist, { artist = it }, hint = same { it.artist }) }
    Labeled("Album or film") { Field(album, { album = it }, hint = same { it.album }) }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.weight(1.4f)) { Labeled("Genre") { Field(genre, { genre = it }, hint = same { it.genre }) } }
        Box(Modifier.weight(1f)) { Labeled("Year") { Field(year, { year = digits(it) }, hint = same { if (it.year > 0) "${it.year}" else "" }, keys = Numbers) } }
    }
    Pill(if (pic == null) "Choose a cover" else "Cover chosen", Modifier.padding(vertical = 8.dp), icon = if (pic == null) Icons.Rounded.Image else Icons.Rounded.Check) { runCatching { pick.launch("image/*") }.onFailure { say("This phone has no picture picker.") } }
    Pill(if (busy) "Saving…" else "Save", Modifier.fillMaxWidth(), true, on = !busy) {
        busy = true
        work.launch(Dispatchers.Main) {
            val sent = pic?.let { Upload.sendCover(it) }
            if (pic != null && sent == null) say("The picture couldn't be sent. The rest is saved.")
            val part = listOfNotNull(artist.trim().ifEmpty { null }?.let { "a" to it }, album.trim().ifEmpty { null }?.let { "l" to it }, genre.trim().ifEmpty { null }?.let { "g" to it }, year.toIntOrNull()?.let { "y" to it }, sent?.let { "c" to it.first }, sent?.let { "o" to it.second })
            if (part.isNotEmpty()) { songs.forEach { s -> Cloud.editSong(Cloud.now.song[s.id] ?: s, *part.toTypedArray()) }; if (pic == null || sent != null) say("Changed ${many(songs.size, "song")}.") }
            Nav.shut(); Chosen.stop()
        }
    }
}
fun digits(t: String) = t.filter { it in '0'..'9' }.take(4)
val Numbers = KeyboardOptions(keyboardType = KeyboardType.Number)

/* ---------------- tidy up ---------------- */

internal var tidyTab by mutableStateOf("twice")
@Composable fun Tidy() {
    val c = Here
    val d = Tune
    val saved = Here.saved
    val twice by produceState<List<List<Song>>?>(null, c.shared) { value = withContext(Dispatchers.Default) { doubles(c.shared) } }
    val miss = remember(c.shared) { c.shared.let { l -> linkedMapOf("cover" to l.filter { it.cover == null }, "artist" to l.filter { it.artist.isEmpty() }, "album" to l.filter { it.album.isEmpty() }, "year" to l.filter { it.year == 0 }, "genre" to l.filter { it.genre.isEmpty() }) } }
    fun n(k: String, name: String, x: Int) = k to if (x > 0) "$name  $x" else name
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(bottom = Below)) {
        item { BackBar("Tidy up") }
        item { Tabs(listOf(n("twice", "Same song twice", twice?.size ?: 0), n("cover", "No cover", miss["cover"]!!.size), n("artist", "No singer", miss["artist"]!!.size), n("album", "No album", miss["album"]!!.size), n("year", "No year", miss["year"]!!.size), n("genre", "No genre", miss["genre"]!!.size)), tidyTab, Modifier.padding(horizontal = 20.dp).horizontalScroll(rememberScrollState())) { tidyTab = it } }
        if (tidyTab == "twice") {
            val all = twice ?: return@LazyColumn
            if (all.isEmpty()) { item { Empty("Nothing twice", "Every song is in your cloud once.") }; return@LazyColumn }
            val extra = all.flatMap { it.drop(1) }.filter { it.by == c.me?.id }
            // (Where a copy was in a playlist, the one that stays is there then.)
            fun only(l: List<Song>) { all.forEach { g -> g.drop(1).forEach { x -> if (x in l) Cloud.swap(x.id, g[0].id) } }; wipe(l) }
            item {
                Column(Modifier.padding(20.dp, 12.dp), Arrangement.spacedBy(10.dp)) {
                    Small("The biggest file of each song is kept. That's usually the best sound.", lines = 3)
                    if (extra.size > 1) Pill("Delete all extra copies", icon = Icons.Rounded.DoneAll) { Nav.open { Sure("Delete ${extra.size} extra copies?", "The best copy of each song stays. This frees ${size(extra.sumOf { it.bytes })}. Your playlists keep the song.", "Delete") { only(extra) } } }
                }
            }
            items(all, { it[0].id }) { g ->
                Column(Modifier.padding(16.dp, 5.dp).fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Card).padding(12.dp), Arrangement.spacedBy(8.dp)) {
                    g.forEachIndexed { i, s ->
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Cover(s.cover, Modifier.size(46.dp)); Column(Modifier.weight(1f)) { Name(s.title); Small(s.artist); Small("${clock(s.ms)}, ${size(s.bytes)}", size = 12.5.sp) }
                            if (i == 0) Small("Stays", color = Mint) else if (s.by == c.me?.id) Pill("Delete") { Nav.open { Sure("Delete this \"${s.title}\"?", "The other copy stays, also in your playlists.", "Delete") { only(listOf(s)) } } } else Small("Added by a friend", size = 12.5.sp)
                        }
                    }
                }
            }
            return@LazyColumn
        }
        val list = miss.getValue(tidyTab)
        if (list.isEmpty()) { item { Empty("All good", "Every song has one.") }; return@LazyColumn }
        item { Column(Modifier.padding(20.dp, 12.dp), Arrangement.spacedBy(10.dp)) { Small("Choose the ones that belong together, then change them all at once.", lines = 3); Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Pill("Choose some") { Chosen.start(emptyList()) }; Pill("Choose all ${list.size}") { Chosen.start(list.map { it.id }) } } } }
        items(list, { it.id }) { s -> SongRow(s) { if (d.song == s.id) Nav.now = true else Deck.play(list, s.id, "Tidy up") } }
    }
}

/* ---------------- the order of a playlist ---------------- */

@Composable fun Order(id: String) {
    val c = Here
    val l = c.lists.firstOrNull { it.id == id }
    if (l == null) { LaunchedEffect(Unit) { Nav.back() }; return }
    val rows = remember(id) { mutableStateListOf<String>().apply { addAll(l.songs.filter { it in c.song }) } }
    val list = rememberLazyListState()
    var held by remember { mutableStateOf<String?>(null) }
    var off by remember { mutableFloatStateOf(0f) }
    val tall = with(androidx.compose.ui.platform.LocalDensity.current) { 62.dp.toPx() }
    fun drag(y: Float) {
        off += y
        val from = rows.indexOf(held)
        if (from < 0) return
        val to = (from + Math.round(off / tall)).coerceIn(0, rows.lastIndex)
        if (to == from) return
        // (The list holds on to its first row; when that one moves, the page shouldn't.)
        if (minOf(from, to) + 1 <= list.firstVisibleItemIndex) list.requestScrollToItem(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset)
        rows.add(to, rows.removeAt(from))
        off -= (to - from) * tall
    }
    // Held near an edge, the page moves along.
    LaunchedEffect(held) {
        while (held != null) {
            withFrameMillis { }
            val info = list.layoutInfo
            val me = info.visibleItemsInfo.firstOrNull { it.key == held } ?: continue
            val top = me.offset + off
            val by = if (top < tall && list.canScrollBackward) -14f else if (top + tall > info.viewportEndOffset - 212 * tall / 62 && list.canScrollForward) 14f else 0f
            if (by != 0f) drag(list.scrollBy(by))
        }
    }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        BackBar(l.name)
        Small("Drag the lines to move a song.", Modifier.padding(20.dp, 0.dp, 20.dp, 8.dp))
        LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(bottom = Below)) {
            itemsIndexed(rows, { _, x -> x }) { _, x ->
                val s = c.song[x] ?: return@itemsIndexed
                val me = held == x
                Row((if (me) Modifier else Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null)).height(62.dp).fillMaxWidth().then(if (me) Modifier.graphicsLayer { translationY = off }.background(Sheet) else Modifier).padding(start = 20.dp, end = 8.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                    Cover(s.cover, Modifier.size(46.dp)); Column(Modifier.weight(1f)) { Name(s.title); Small(s.artist) }
                    Box(Modifier.size(52.dp).pointerInput(x) { detectDragGestures({ held = x; off = 0f }, { held = null; save(id, rows) }, { held = null; save(id, rows) }) { p, y -> p.consume(); drag(y.y) } }, Alignment.Center) { Icon(Icons.Rounded.DragHandle, "Move ${s.title}", Modifier.size(25.dp), Soft) }
                }
            }
        }
    }
}
/** (Songs that joined meanwhile stay, at the end.) */
private fun save(id: String, rows: List<String>) { val now = Cloud.now.lists.firstOrNull { it.id == id }?.songs ?: return; val have = now.toSet(); val next = rows.filter { it in have }.let { r -> r + (now - r.toSet()) }; if (next != now) Cloud.editList(id, "songs" to next) }
