package com.nortch.music.ui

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
import androidx.compose.material3.Icon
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
import com.nortch.music.cloud.Files
import com.nortch.music.cloud.Song
import com.nortch.music.play.Deck
import com.nortch.music.words.many
import com.nortch.music.words.who

/** One thing in the library. [kind]: liked, downloaded, list, album or artist. */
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
    "artist" -> Cover(e.cover, m, big, CircleShape)
    else -> if (e.cover != null) Cover(e.cover, m, big, RoundedCornerShape(4.dp)) else Mosaic(e.songs, m, RoundedCornerShape(4.dp), big)
}

@Composable private fun NewThing() = Column {
    Title("Add to your library", Modifier.padding(horizontal = 20.dp, vertical = 6.dp), 23.sp)
    @Composable fun way(icon: androidx.compose.ui.graphics.vector.ImageVector, name: String, sub: String, go: () -> Unit) = Line(onClick = go) { Icon(icon, null, Modifier.size(26.dp), Soft); Column { Name(name); Small(sub) } }
    way(Icons.AutoMirrored.Rounded.PlaylistAdd, "Playlist", "Yours, or together") { Nav.open { EditList(null) } }
    way(Icons.Rounded.AutoAwesome, "Playlist that fills itself", "By singer, year, likes\u2026") { Nav.open { EditList(null, first = com.nortch.music.words.Rule()) } }
    way(Icons.Rounded.Download, "From Spotify", "Bring your playlists") { Nav.shut(); Nav.go(View.Bring) }
    way(Icons.Rounded.CloudUpload, "Songs", "From this phone to your cloud") { Nav.shut(); Nav.go(View.Add) }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable fun Library() {
    val c by Cloud.state.collectAsStateWithLifecycle()
    val d by Deck.state.collectAsStateWithLifecycle()
    val saved by Files.saved.collectAsStateWithLifecycle()
    val sort by Prefs.sort.collectAsStateWithLifecycle()
    val tab = Nav.libraryTab
    val az = az(tab)
    val top = pinned()
    val grid = squares ?: (Prefs.get("libgrid") == "1")
    val artists = artists(c)
    val albums = albums(c)
    val entries = remember(c, artists, albums, saved.keys, az, tab, top) {
        val played = HashMap<String, Long>()
        for (p in c.plays) if (p.song !in played) played[p.song] = p.at
        fun last(l: List<Song>, or: Long) = l.maxOfOrNull { played[it.id] ?: 0L }?.takeIf { it > 0 } ?: or
        val out = ArrayList<Entry>()
        if (tab == "all" || tab == "lists") {
            if (tab == "all") out += Entry("songs", "songs", "All songs", "Everything in your cloud \u00b7 " + many(c.songs.size, "song"), c.songs, null, 0, true) { Nav.libraryTab = "songs" }
            out += Entry("liked", "liked", "Liked songs", "Playlist \u00b7 " + many(c.songs.count { it.id in c.liked }, "song"), c.songs.filter { it.id in c.liked }, null, 0, true) { Nav.go(View.Liked) }
            val kept = c.songs.filter { it.id in saved }
            if (kept.isNotEmpty()) out += Entry("downloaded", "downloaded", "Downloaded", "On this phone \u00b7 " + many(kept.size, "song"), kept, null, 0, true) { Nav.go(View.Downloaded) }
            c.lists.forEach { l -> val s = l.all(c); out += Entry("l" + l.id, "list", l.name, (if (l.together) "Together \u00b7 " else "Playlist \u00b7 ") + many(s.size, "song"), s, l.cover, last(s, l.at)) { Nav.go(View.Tape(l.id)) } }
        }
        // (A song that came alone would fill the page with an album and an artist of one song. They're under Albums and Artists.)
        if (tab == "all" || tab == "albums") albums.filter { tab != "all" || it.songs.size > 1 }.forEach { a -> out += Entry("a" + a.name, "album", a.name, (if (a.songs.size > 1) "Album \u00b7 " else "Single \u00b7 ") + a.songs.first().artist, a.songs, a.songs.firstNotNullOfOrNull { it.cover }, last(a.songs, a.songs.maxOf { it.at })) { Nav.go(View.Album(a.name)) } }
        if (tab == "all" || tab == "artists") artists.filter { tab != "all" || it.songs.size > 1 || artists.size < 13 }.forEach { a -> out += Entry("r" + who(a.name), "artist", a.name, "Artist \u00b7 " + many(a.songs.size, "song"), a.songs, a.songs.face(a.name), last(a.songs, a.songs.maxOf { it.at })) { Nav.go(View.Artist(a.name)) } }
        // Mine at the top, in the order they were pinned; singles after the albums.
        out.sortedWith(compareByDescending<Entry> { it.pinned }.thenBy { top.indexOf(it.key).let { i -> if (i < 0) 999 else i } }.thenBy { tab == "albums" && it.songs.size == 1 }.thenBy { if (az) it.title.lowercase() else "" }.thenByDescending { it.at })
    }
    // Between the entries: letters, and where the singles begin.
    val heads = remember(entries) {
        val m = HashMap<String, String>()
        var was = ""
        val split = tab == "albums" && entries.any { it.songs.size == 1 } && entries.any { it.songs.size > 1 }
        for (e in entries) {
            if (e.pinned || e.key in top) continue
            val h = if (split) (if (e.songs.size > 1) "Albums" else "Singles") else if (az && entries.size > 12) letter(e.title) else ""
            if (h != was && h.isNotEmpty()) m[e.key] = h
            was = h
        }
        m
    }
    val buzz = LocalHapticFeedback.current
    fun hold(e: Entry) { buzz.performHapticFeedback(HapticFeedbackType.LongPress); Nav.open { EntryMenu(e) } }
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
        }
        if (tab == "songs") {
            val all = remember(c.songs, sort) { when (sort) { "name" -> c.songs.sortedBy { it.title.lowercase() }; "artist" -> c.songs.sortedWith(compareBy({ it.artist.lowercase() }, { it.title.lowercase() })); else -> c.songs } }
            val abc = remember(all, sort) { if (sort == "new" || all.size < 13) emptyMap() else HashMap<String, String>().also { m -> var was = ""; for (x in all) { val h = letter(if (sort == "name") x.title else x.artist); if (h != was) m[x.id] = h; was = h } } }
            LazyColumn(contentPadding = PaddingValues(top = 4.dp, bottom = Below)) {
                item { Buttons(all, "All songs") }
                item { val next = mapOf("new" to "name", "name" to "artist", "artist" to "new"); By(mapOf("new" to "Newest first", "name" to "By name", "artist" to "By artist")[sort].orEmpty()) { Prefs.sort(next[sort]!!) } }
                items(all, { it.id }) { s -> abc[s.id]?.let { Head(it, Modifier.padding(16.dp, 14.dp, 16.dp, 4.dp)) }; SongRow(s, d.song == s.id, d.on, saved[s.id]) { if (d.song == s.id) Nav.now = true else Deck.play(all, s.id, "All songs") } }
            }
            return@Column
        }
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            By(if (az) "A to Z" else "Recents", Modifier.weight(1f)) { orders[tab] = !az; Prefs.put("libaz.$tab", if (az) "0" else "1") }
            Tap(if (grid) Icons.Rounded.ViewList else Icons.Rounded.GridView, if (grid) "As a list" else "As squares", size = 21.dp) { squares = !grid; Prefs.put("libgrid", if (grid) "0" else "1") }
        }
        if (grid) LazyVerticalGrid(GridCells.Adaptive(104.dp), contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, Below), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            entries.forEach { e ->
                heads[e.key]?.let { h -> item("h$h", { GridItemSpan(maxLineSpan) }) { Head(h, Modifier.padding(top = 6.dp)) } }
                item(e.key) { Column(Modifier.combinedClickable(onLongClick = { hold(e) }, onClick = e.open), Arrangement.spacedBy(2.dp)) { Picture(e, Modifier.fillMaxWidth().aspectRatio(1f), true); Name(e.title, Modifier.padding(top = 6.dp), size = 13.sp); Small(e.sub, size = 11.5.sp) } }
            }
        } else LazyColumn(contentPadding = PaddingValues(bottom = Below)) {
            entries.forEach { e ->
                heads[e.key]?.let { h -> item("h$h", "head") { Head(h, Modifier.padding(16.dp, 14.dp, 16.dp, 4.dp)) } }
                item(e.key, "entry") {
                    Row(Modifier.fillMaxWidth().combinedClickable(onLongClick = { hold(e) }, onClick = e.open).padding(16.dp, 7.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                        Picture(e, Modifier.size(62.dp), false)
                        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
                            Name(e.title, color = if (d.from == e.title) Hot else Paper, size = 16.sp)
                            Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) { if (e.key in top) Icon(Icons.Rounded.PushPin, "Pinned", Modifier.size(13.dp), Hot); Small(e.sub) }
                        }
                        if (d.from == e.title && d.song != null) Bars(d.on)
                    }
                }
            }
            if (entries.size < 3) item { Small("Playlists you make show here. Tap + to add one.", Modifier.padding(16.dp, 14.dp), lines = 2) }
        }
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
        if (e.kind != "downloaded") Choice(Icons.Rounded.Download, "Download") { Files.download(e.songs) }
    }
    if (!e.pinned) (e.key in pinned()).let { on -> Choice(Icons.Rounded.PushPin, if (on) "Unpin" else "Pin to the top") { pin(e.key) } }
}
