package com.nortch.music.ui

import androidx.compose.material.icons.rounded.Smartphone
import com.nortch.music.cloud.keeper
import com.nortch.music.cloud.mayAdd
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.key
import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.ViewList
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nortch.music.Prefs
import com.nortch.music.cloud.Cloud
import com.nortch.music.cloud.CloudState
import com.nortch.music.cloud.Files
import com.nortch.music.cloud.Song
import com.nortch.music.play.Deck
import com.nortch.music.words.many
import com.nortch.music.words.who

/** One thing in the library. [kind]: liked, downloaded, phone, list, album or artist. */
private class Entry(val key: String, val kind: String, val title: String, val sub: String, val songs: List<Song>, val cover: String?, /** When it was last played, or else added. */ val at: Long, val pinned: Boolean = false, val open: () -> Unit)

private val orders = mutableStateMapOf<String, Boolean>()
/** A to Z, or what was played last first. Albums and artists begin with A to Z. */
private fun az(tab: String) = orders[tab] ?: (Prefs.get("libaz.$tab") ?: if (tab == "albums" || tab == "artists") "1" else "0") == "1"
private var squares by mutableStateOf<Boolean?>(null)
private var pins by mutableStateOf<List<String>?>(null)
private fun pinned() = pins ?: Prefs.get("pins").orEmpty().split('\n').filter { it.isNotEmpty() }
private fun pin(key: String) { val l = pinned().let { if (key in it) it - key else it + key }; pins = l; Prefs.put("pins", l.joinToString("\n")) }
private fun letter(t: String) = t.trim().firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()?.let { if (it.isLetter()) it.toString() else "#" } ?: "#"

@Composable private fun Picture(e: Entry, m: Modifier, big: Boolean) = when (e.kind) {
    "liked" -> Box(m.clip(RoundedCornerShape(4.dp)).background(Liked), Alignment.Center) { Icon(Icons.Rounded.Favorite, null, Modifier.fillMaxSize(0.4f), Color.White) }
    "songs" -> Box(m.clip(RoundedCornerShape(4.dp)).background(Brush.linearGradient(listOf(Color(0xFF4A6FD0), Color(0xFF27346B)))), Alignment.Center) { Icon(Icons.Rounded.LibraryMusic, null, Modifier.fillMaxSize(0.42f), Color.White) }
    "downloaded" -> Box(m.clip(RoundedCornerShape(4.dp)).background(Brush.linearGradient(listOf(Color(0xFF2F6B52), Color(0xFF173A2E)))), Alignment.Center) { Icon(Icons.Rounded.DownloadDone, null, Modifier.fillMaxSize(0.42f), Mint) }
    "phone" -> Box(m.clip(RoundedCornerShape(4.dp)).background(Brush.linearGradient(listOf(Color(0xFF8A5A2E), Color(0xFF3E2716)))), Alignment.Center) { Icon(Icons.Rounded.Smartphone, null, Modifier.fillMaxSize(0.42f), Color(0xFFFFD9A8)) }
    "artist" -> Cover(e.cover, m, big, CircleShape, e.title)
    else -> if (e.cover != null) Cover(e.cover, m, big, RoundedCornerShape(4.dp)) else Mosaic(e.songs, m, RoundedCornerShape(4.dp), big, if (e.kind == "album" || e.kind == "list") e.title else "")
}

@Composable private fun NewThing() = Column {
    Title("Add to your library", Modifier.padding(horizontal = 20.dp, vertical = 6.dp), 23.sp)
    @Composable fun way(icon: androidx.compose.ui.graphics.vector.ImageVector, name: String, sub: String, go: () -> Unit) = Line(onClick = go) { Icon(icon, null, Modifier.size(26.dp), Soft); Column { Name(name); Small(sub) } }
    way(Icons.AutoMirrored.Rounded.PlaylistAdd, "Playlist", "A name, some songs, done") { Nav.open { MakeList() } }
    way(Icons.Rounded.AutoAwesome, "Playlist that fills itself", "By singer, year, likes\u2026") { Nav.open { EditList(null, first = com.nortch.music.words.Rule()) } }
    way(Icons.Rounded.Download, "From Spotify", "Paste a playlist's link") { Nav.open { FromLink() } }
    val c = Here
    if (mayAdd(c)) way(Icons.Rounded.CloudUpload, "Songs", "From this phone, for everyone") { Nav.shut(); Nav.go(View.Add) }
    else way(Icons.Rounded.Favorite, "Ask for a song", "${keeper(c)?.name?.substringBefore(' ')} brings it") { Nav.shut(); Nav.go(View.Add) }
}

/** The library as it's shown: the entries, with the letters between them. [head]: a letter, or where the singles begin. */
private class Row1(val head: String?, val e: Entry?) { val key get() = head?.let { "h$it" } ?: e!!.key }
private class Rows(val all: List<Row1>, val top: List<String>, val few: Boolean)
private fun rows(c: CloudState, kept: Set<String>, az: Boolean, tab: String, top: List<String>): Rows {
    val artists = artists(c)
    val albums = albums(c)
    val played = HashMap<String, Long>()
    for (p in c.plays) if (p.song !in played) played[p.song] = p.at
    fun last(l: List<Song>, or: Long) = l.maxOfOrNull { played[it.id] ?: 0L }?.takeIf { it > 0 } ?: or
    val out = ArrayList<Entry>()
    if (tab == "all" || tab == "lists") {
        if (tab == "all") out += Entry("songs", "songs", "All songs", (if (c.shared.size == c.songs.size) "Everything in your cloud" else "Your cloud and this phone") + " \u00b7 " + many(c.songs.size, "song"), c.songs, null, 0, true) { Nav.libraryTab = "songs" }
        val liked = c.songs.filter { it.id in c.liked }
        out += Entry("liked", "liked", "Liked songs", "Playlist \u00b7 " + many(liked.size, "song"), liked, null, 0, true) { Nav.go(View.Liked) }
        val here = c.songs.filter { it.id in kept }
        if (here.isNotEmpty()) out += Entry("downloaded", "downloaded", "Downloaded", "On this phone \u00b7 " + many(here.size, "song"), here, null, 0, true) { Nav.go(View.Downloaded) }
        val own = c.songs.filter { it.here.isNotEmpty() }
        if (own.isNotEmpty()) out += Entry("phone", "phone", "On this phone", "Only you see them \u00b7 " + many(own.size, "song"), own, null, 0, true) { Nav.go(View.Phone) }
        c.lists.forEach { l -> val s = l.all(c); out += Entry("l" + l.id, "list", l.name, (if (l.together) "Together \u00b7 " else "Playlist \u00b7 ") + many(s.size, "song"), s, l.cover, last(s, l.at)) { Nav.go(View.Tape(l.id)) } }
    }
    // (A song that came alone would fill the page with an album and an artist of one song. They're under Albums and Artists.)
    if (tab == "all" || tab == "albums") albums.filter { tab != "all" || it.songs.size > 1 }.forEach { a -> out += Entry("a" + a.name, "album", a.name, (if (a.songs.size > 1) "Album \u00b7 " else "Single \u00b7 ") + a.songs.first().artist, a.songs, a.songs.firstNotNullOfOrNull { it.cover }, last(a.songs, a.songs.maxOf { it.at })) { Nav.go(View.Album(a.name)) } }
    if (tab == "all" || tab == "artists") artists.filter { tab != "all" || it.songs.size > 1 || artists.size < 13 }.forEach { a -> out += Entry("r" + who(a.name), "artist", a.name, "Artist \u00b7 " + many(a.songs.size, "song"), a.songs, a.songs.face(a.name), last(a.songs, a.songs.maxOf { it.at })) { Nav.go(View.Artist(a.name)) } }
    // Mine at the top, in the order they were pinned; singles after the albums.
    val entries = out.map { it to it.title.lowercase() }.sortedWith(compareByDescending<Pair<Entry, String>> { it.first.pinned }.thenBy { top.indexOf(it.first.key).let { i -> if (i < 0) 999 else i } }.thenBy { tab == "albums" && it.first.songs.size == 1 }.thenBy { if (az) it.second else "" }.thenByDescending { it.first.at }).map { it.first }
    // Between the entries: letters, and where the singles begin.
    val all = ArrayList<Row1>()
    val split = tab == "albums" && entries.any { it.songs.size == 1 } && entries.any { it.songs.size > 1 }
    var was = ""
    for (e in entries) {
        if (!e.pinned && e.key !in top) {
            val h = if (split) (if (e.songs.size > 1) "Albums" else "Singles") else if (az && entries.size > 12) letter(e.title) else ""
            if (h != was && h.isNotEmpty()) all += Row1(h, null)
            was = h
        }
        all += Row1(null, e)
    }
    return Rows(all, top, entries.size < 3)
}

@Composable fun Library() {
    val c = Here
    val tab = Nav.libraryTab
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp, top = 10.dp, bottom = 6.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            Box(Modifier.clip(CircleShape).clickable { Nav.go(View.Settings) }) { Person(c.me, 34.dp) }
            Title("Your Library", Modifier.weight(1f), 23.sp, 1)
            Tap(Icons.Rounded.Search, "Search", tint = Paper, size = 27.dp) { Nav.go(View.Search) }
            Tap(Icons.Rounded.Add, "New", tint = Paper, size = 30.dp) { Nav.open { NewThing() } }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            if (tab != "all") Box(Modifier.size(34.dp).clip(CircleShape).background(Card2).clickable { Nav.libraryTab = "all" }, Alignment.Center) { Icon(Icons.Rounded.Close, "Show everything", Modifier.size(18.dp), Paper) }
            // (The chosen one comes first, so it's always seen.)
            listOf("lists" to "Playlists", "songs" to "Songs", "albums" to "Albums", "artists" to "Artists").sortedBy { it.first != tab }.forEach { (id, name) -> Chip(name, tab == id) { Nav.libraryTab = if (tab == id) "all" else id } }
            Chip("Downloaded", false) { Nav.go(View.Downloaded) }
            Chip("On this phone", false) { Nav.go(View.Phone) }
        }
        key(tab) { if (tab == "songs") AllSongs() else Entries(tab) }
    }
}

/** Every song there is. */
@Composable private fun AllSongs() {
    val c = Here
    val sort by Prefs.sort.collectAsStateWithLifecycle()
    // The songs in their order, and the letters that stand before some of them.
    val (all, abc) = aside<Pair<List<Song>, Map<String, String>>>(c.songs, sort) {
        val songs = Cloud.now.songs
        val l = when (sort) { "name" -> songs.map { it to it.title.lowercase() }.sortedBy { it.second }.map { it.first }; "artist" -> songs.map { Triple(it, it.artist.lowercase(), it.title.lowercase()) }.sortedWith(compareBy({ it.second }, { it.third })).map { it.first }; else -> songs }
        l to if (sort == "new" || l.size < 13) emptyMap() else HashMap<String, String>().also { m -> var was = ""; for (x in l) { val h = letter(if (sort == "name") x.title else x.artist); if (h != was) m[x.id] = h; was = h } }
    }
    LazyColumn(Modifier.rises().fillMaxSize(), ahead(), contentPadding = PaddingValues(top = 4.dp, bottom = Below)) {
        item { Buttons(all, "All songs") }
        item { val next = mapOf("new" to "name", "name" to "artist", "artist" to "new"); By(mapOf("new" to "Newest first", "name" to "By name", "artist" to "By artist")[sort].orEmpty()) { Prefs.sort(next[sort]!!) } }
        items(all, { it.id }, { if (it.id in abc) 2 else 1 }) { s -> abc[s.id]?.let { Head(it, Modifier.padding(16.dp, 14.dp, 16.dp, 4.dp)) }; SongRow(s) { if (Tune.song == s.id) Nav.now = true else Deck.play(all, s.id, "All songs") } }
    }
}

@Composable private fun Entries(tab: String) {
    val c = Here
    val az = az(tab)
    val top = pinned()
    val grid = squares ?: (Prefs.get("libgrid") == "1")
    val kept by remember { derivedStateOf { Here.saved.keys } }
    val r = aside<Rows>(c.songs, c.lists, c.liked, c.plays, kept, az, tab, top) { rows(Cloud.now, kept, az, tab, top) }
    val buzz = LocalHapticFeedback.current
    val hold = remember { { e: Entry -> buzz.performHapticFeedback(HapticFeedbackType.LongPress); Nav.open { EntryMenu(e) } } }
    Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        By(if (az) "A to Z" else "Recents", Modifier.weight(1f)) { orders[tab] = !az; Prefs.put("libaz.$tab", if (az) "0" else "1") }
        Tap(if (grid) Icons.Rounded.ViewList else Icons.Rounded.GridView, if (grid) "As a list" else "As squares", size = 21.dp) { squares = !grid; Prefs.put("libgrid", if (grid) "0" else "1") }
    }
    if (grid) LazyVerticalGrid(GridCells.Adaptive(104.dp), Modifier.rises().fillMaxSize(), contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, Below), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        items(r.all.size, { r.all[it].key }, { i -> GridItemSpan(if (r.all[i].head != null) maxLineSpan else 1) }, { if (r.all[it].head != null) 1 else 2 }) { i -> val x = r.all[i]; if (x.e == null) Head(x.head.orEmpty(), Modifier.padding(top = 6.dp)) else Square(x.e, hold) }
    } else LazyColumn(Modifier.rises().fillMaxSize(), ahead(), contentPadding = PaddingValues(bottom = Below)) {
        if (tab == "lists") item("new", 3) { NewRow() }
        items(r.all, { it.key }, { if (it.head != null) 1 else 2 }) { x -> if (x.e == null) Head(x.head.orEmpty(), Modifier.padding(16.dp, 14.dp, 16.dp, 4.dp)) else EntryRow(x.e, x.e.key in r.top, hold) }
        if (r.few) item { Small("Playlists you make show here. Tap + to add one.", Modifier.padding(16.dp, 14.dp), lines = 2) }
    }
}
/** Above the playlists: one more. */
@Composable private fun NewRow() = Row(Modifier.fillMaxWidth().clickable { Nav.open { MakeList() } }.padding(16.dp, 7.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
    Box(Modifier.size(62.dp).clip(RoundedCornerShape(4.dp)).background(Card2), Alignment.Center) { Icon(Icons.Rounded.Add, null, Modifier.size(30.dp), Hot) }
    Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) { Name("New playlist", size = 16.sp); Small("Pick songs, or paste a Spotify link") }
}
@OptIn(ExperimentalFoundationApi::class)
@Composable private fun Square(e: Entry, hold: (Entry) -> Unit) = Column(Modifier.combinedClickable(onLongClick = { hold(e) }, onClick = e.open), Arrangement.spacedBy(2.dp)) { Picture(e, Modifier.fillMaxWidth().aspectRatio(1f), true); Name(e.title, Modifier.padding(top = 6.dp), size = 13.sp); Small(e.sub, size = 11.5.sp) }
@OptIn(ExperimentalFoundationApi::class)
@Composable private fun EntryRow(e: Entry, pin: Boolean, hold: (Entry) -> Unit) {
    val on = Tune.from == e.title
    Row(Modifier.fillMaxWidth().combinedClickable(onLongClick = { hold(e) }, onClick = e.open).padding(16.dp, 7.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Picture(e, Modifier.size(62.dp), false)
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            Name(e.title, color = if (on) Hot else Paper, size = 16.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) { if (pin) Icon(Icons.Rounded.PushPin, "Pinned", Modifier.size(13.dp), Hot); Small(e.sub) }
        }
        if (on && Tune.song != null) Bars(Tune.on)
    }
}
@Composable private fun By(text: String, m: Modifier = Modifier, onClick: () -> Unit) = Box(m) {
    Row(Modifier.clip(CircleShape).clickable(onClick = onClick).padding(12.dp, 9.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) { Icon(Icons.Rounded.SwapVert, null, Modifier.size(17.dp), Paper); Small(text, color = Paper, size = 13.sp) }
}
@Composable private fun Head(text: String, m: Modifier) = Title(text, m, if (text.length > 1) 20.sp else 17.sp, 1, if (text.length > 1) Color.Unspecified else Soft)
/** What a long press on something in the library offers. */
@Composable private fun EntryMenu(e: Entry) = Column {
    Line { Picture(e, Modifier.size(56.dp), false); Column(Modifier.weight(1f)) { Name(e.title, lines = 2); Small(e.sub) } }
    if (e.songs.isNotEmpty()) {
        Choice(Icons.Rounded.PlayArrow, "Play") { Deck.play(e.songs, null, e.title) }
        Choice(Icons.Rounded.Shuffle, "Shuffle") { Deck.shuffle(true); Deck.play(e.songs, null, e.title) }
        Choice(Icons.AutoMirrored.Rounded.QueueMusic, "Add to queue") { Deck.playLast(e.songs) }
        if (e.kind != "downloaded" && e.songs.any { it.here.isEmpty() }) Choice(Icons.Rounded.Download, "Download") { Files.download(e.songs) }
    }
    if (!e.pinned) (e.key in pinned()).let { on -> Choice(Icons.Rounded.PushPin, if (on) "Unpin" else "Pin to the top") { pin(e.key) } }
}
