package com.nortch.music.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.nortch.music.words.Lyrics
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Downloading
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nortch.music.BuildConfig
import com.nortch.music.Prefs
import com.nortch.music.cloud.Cloud
import com.nortch.music.cloud.CloudState
import com.nortch.music.cloud.Files
import com.nortch.music.cloud.Playlist
import com.nortch.music.cloud.Song
import com.nortch.music.cloud.Step
import com.nortch.music.cloud.Upload
import com.nortch.music.play.Deck
import com.nortch.music.say
import com.nortch.music.words.Mix
import com.nortch.music.words.Want
import com.nortch.music.words.dayName
import com.nortch.music.words.mixes
import com.nortch.music.words.clock
import com.nortch.music.words.counts
import com.nortch.music.words.long
import com.nortch.music.words.many
import com.nortch.music.words.plain
import com.nortch.music.words.singers
import com.nortch.music.words.size
import com.nortch.music.work
import java.util.Calendar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Room for the island and the bar at the bottom. */
val Below = 212.dp
private val Liked get() = Brush.linearGradient(listOf(Hot, Color(0xFFB5315F)))

class Group(val name: String, val songs: List<Song>)
private fun group(songs: List<Song>, keys: (Song) -> List<String>): List<Group> {
    val m = LinkedHashMap<String, ArrayList<Song>>()
    for (s in songs) for (k in keys(s)) m.getOrPut(k) { ArrayList() } += s
    return m.map { Group(it.key, it.value) }.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
}
@Composable fun artists(c: CloudState) = remember(c.songs) { group(c.songs) { singers(it.artist).distinct() } }
@Composable fun albums(c: CloudState) = remember(c.songs) { group(c.songs) { if (it.album.isEmpty()) emptyList() else listOf(it.album) } }
private var madeFor: Triple<Any, Any, String>? = null
private var madeNow = emptyList<Mix>()
/** The day's mixes (added up again only when songs or likes change, or on another day). */
@Composable fun made(c: CloudState): List<Mix>? {
    val key = Triple(c.songs, c.liked, dayName(System.currentTimeMillis()) + (c.plays.size / 5))
    val m by produceState(if (madeFor != null) madeNow else null, key) { if (madeFor != key) { madeNow = withContext(Dispatchers.Default) { mixes(c.songs, c.song, c.plays, c.liked) }; madeFor = key }; value = madeNow }
    return m
}
fun often(c: CloudState): List<Song> {
    val since = System.currentTimeMillis() - 30L * 86_400_000
    return c.plays.filter { p -> p.at > since && c.song[p.song]?.let { counts(p.ms, it.ms) } == true }.groupingBy { it.song }.eachCount().filter { it.value > 1 }.entries.sortedByDescending { it.value }.take(30).mapNotNull { c.song[it.key] }
}
private fun byTrack(l: List<Song>) = l.sortedWith(compareBy<Song> { if (it.track > 0) it.track else 999 }.thenBy { it.title })

/* ---------------- pieces ---------------- */

@Composable private fun Tile(title: String, sub: String, songs: List<Song>, m: Modifier = Modifier, shape: Shape = RoundedCornerShape(14.dp), liked: Boolean = false, own: String? = null, onClick: () -> Unit) =
    Column(m.clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick).padding(bottom = 6.dp), Arrangement.spacedBy(3.dp)) {
        if (liked) Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(shape).background(Liked), Alignment.Center) { Icon(Icons.Rounded.Favorite, null, Modifier.fillMaxSize(0.36f), Color.White) }
        else if (own != null) Cover(own, Modifier.fillMaxWidth().aspectRatio(1f), true, shape)
        else if (shape == CircleShape) Cover(songs.firstNotNullOfOrNull { it.cover }, Modifier.fillMaxWidth().aspectRatio(1f), true, shape) else Mosaic(songs, Modifier.fillMaxWidth().aspectRatio(1f), shape, songs.size == 1)
        Name(title, Modifier.padding(top = 6.dp, start = 2.dp), size = 14.5.sp)
        Small(sub, Modifier.padding(start = 2.dp), size = 13.sp)
    }
private val Wide = Modifier.width(142.dp)
@Composable private fun AlbumTile(a: Group, m: Modifier = Wide) = Tile(a.name, remember(a) { a.songs.flatMap { singers(it.artist) }.distinct().take(2).joinToString(", ") }, a.songs, m) { Nav.go(View.Album(a.name)) }
@Composable private fun ArtistTile(a: Group, m: Modifier = Wide) = Tile(a.name, many(a.songs.size, "song"), a.songs, m, CircleShape) { Nav.go(View.Artist(a.name)) }
@Composable private fun ListTile(l: Playlist, c: CloudState, m: Modifier = Wide) = remember(l, c.song, if (l.rule != null) c.plays to c.liked else 0) { l.all(c) }.let { s -> Tile(l.name, many(s.size, "song") + (if (l.rule != null) ", fills itself" else "") + if (l.together) " · together" else "", s, m, own = l.cover) { Nav.go(View.Tape(l.id)) } }

private fun LazyListScope.shelf(title: String, more: (() -> Unit)? = null, row: LazyListScope.() -> Unit) = item(title) {
    Column(Modifier.padding(top = 26.dp)) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Title(title, Modifier.weight(1f), 20.sp, 1)
            if (more != null) Small("Show all", Modifier.clip(CircleShape).clickable(onClick = more).padding(12.dp, 8.dp))
        }
        LazyRow(contentPadding = PaddingValues(20.dp, 10.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), content = row)
    }
}

@Composable private fun Top(title: String, size: Int = 30, end: @Composable () -> Unit = {}) = Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 10.dp, top = 14.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) { Title(title, Modifier.weight(1f), size.sp, 2); end() }

/** Songs in a list, with what's playing and what's downloaded. */
private fun LazyListScope.songs(all: List<Song>, from: String, d: com.nortch.music.play.DeckState, saved: Map<String, Float>, list: Playlist? = null, numbers: Boolean = false) =
    itemsIndexed(all, key = { i, s -> if (list == null) s.id else "$i${s.id}" }, contentType = { _, _ -> 1 }) { i, s ->
        SongRow(s, d.song == s.id, d.on, saved[s.id], list, if (numbers) i + 1 else 0) { if (d.song == s.id) Nav.now = true else Deck.play(all, s.id, from) }
    }

@Composable private fun Buttons(all: List<Song>, from: String, more: @Composable () -> Unit = {}) {
    val d by Deck.state.collectAsStateWithLifecycle()
    val saved by Files.saved.collectAsStateWithLifecycle()
    val here = d.from == from && all.any { it.id == d.song }
    val asked = remember(all, saved) { all.isNotEmpty() && all.all { it.id in saved } }
    val kept = asked && all.all { saved.getValue(it.id) >= 1f }
    if (all.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 20.dp, top = 6.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Tap(Icons.Rounded.Shuffle, "Shuffle", tint = if (d.shuffle) Hot else Soft) { if (here || d.song == null) { Deck.shuffle(!d.shuffle) } else { Deck.shuffle(true); Deck.play(all, null, from) } }
        Tap(if (kept) Icons.Rounded.CheckCircle else if (asked) Icons.Rounded.Downloading else Icons.Rounded.Download, if (kept) "Downloaded" else if (asked) "Downloading" else "Download all", tint = if (asked) Mint else Soft) {
            if (!asked) Files.download(all) else Nav.open { Sure("Remove these downloads?", "The songs stay in your cloud.", "Remove") { Files.forget(all.map { it.id }) } }
        }
        more()
        Small(many(all.size, "song") + ", " + remember(all) { long(all.sumOf { it.ms }) }, Modifier.weight(1f).padding(horizontal = 8.dp))
        Round(if (here && d.on) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Play", 54.dp) { if (here) Deck.toggle() else Deck.play(all, null, from) }
    }
}

/* ---------------- home ---------------- */

@Composable fun Home() {
    val c by Cloud.state.collectAsStateWithLifecycle()
    val d by Deck.state.collectAsStateWithLifecycle()
    val artists = artists(c)
    val albums = albums(c)
    val recent = remember(c.plays, c.song) { c.plays.asSequence().map { it.song }.distinct().mapNotNull { c.song[it] }.take(8).toList() }
    val repeat = remember(c.plays, c.song) { often(c) }
    val now = remember(c) { System.currentTimeMillis() }
    val other = c.left?.takeIf { it.device != Prefs.device.value && now - it.at < 12 * 3_600_000 && it.song in c.song && d.song != it.song }
    val online by Cloud.online.collectAsStateWithLifecycle()
    val friends = c.members.filter { online && it.id != c.me?.id && it.now?.on == true && now - it.now.at < 100_000 && it.now.song in c.song }
    val made = made(c)
    val sent = c.notes.filter { it.to == c.me?.id && !it.seen && it.song in c.song }.take(3)
    val others = c.members.filter { it.id != c.me?.id }
    val cal = remember { Calendar.getInstance() }
    val month = cal.get(Calendar.MONTH)
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(bottom = Below)) {
        item("top") {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 10.dp, top = 12.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) { Hello(Modifier.weight(1f)); Tap(Icons.Rounded.CloudUpload, "Add songs") { Nav.go(View.Add) }; Tap(Icons.Rounded.Settings, "Settings") { Nav.go(View.Settings) } }
        }
        item("two") { ForTwo() }
        if (c.songs.isEmpty()) {
            item { if (c.loaded) Empty("Your cloud is empty", "Add songs from this phone. They're then on every device where you're signed in.") { Pill("Add songs", main = true) { Nav.go(View.Add) } } else Small("Getting your music…", Modifier.padding(20.dp)) }
            return@LazyColumn
        }
        items(sent, { "n" + it.id }) { NoteCard(it, c, true) }
        if (other != null || friends.isNotEmpty()) item("live") {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(20.dp, 4.dp, 20.dp, 12.dp), Arrangement.spacedBy(10.dp)) {
                if (other != null) Live({ Deck.takeOver(other) }, { Icon(Icons.Rounded.PlayArrow, null, Modifier.size(18.dp), Hot) }, "Continue ${c.song[other.song]?.title}, from ${other.device}")
                friends.forEach { f -> Live({ together(f) }, { Person(f, 24.dp) }, "${f.name} is listening to ${c.song[f.now!!.song]?.title}") }
            }
        }
        item("quick") {
            val quick = if (recent.size >= 4) recent else c.songs.take(8)
            Column(Modifier.padding(horizontal = 20.dp), Arrangement.spacedBy(8.dp)) {
                quick.take(quick.size / 2 * 2).chunked(2).forEach { two ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        two.forEach { s ->
                            Row(Modifier.weight(1f).height(54.dp).clip(RoundedCornerShape(12.dp)).background(Card2).clickable { if (d.song == s.id) Nav.now = true else Deck.play(quick, s.id, "Home") }, verticalAlignment = Alignment.CenterVertically) {
                                Cover(s.cover, Modifier.size(54.dp), shape = RoundedCornerShape(0.dp)); Name(s.title, Modifier.padding(horizontal = 10.dp), if (d.song == s.id) Hot else Paper, 13.5.sp, 2)
                            }
                        }
                    }
                }
            }
        }
        if (made != null) shelf("Made for you") {
            // (No keys: the row should start at its first one, also when more come in.)
            items(made) { m -> Tile(m.name, m.sub, m.songs, Wide) { Nav.go(View.Made(m.id)) } }
            items(others.take(4)) { m -> Column(Wide.clip(RoundedCornerShape(14.dp)).clickable { Nav.go(View.Blend(m.id)) }, Arrangement.spacedBy(3.dp)) { Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(14.dp)).background(Brush.linearGradient(listOf(Color.hsl((c.me?.hue ?: 0).toFloat(), 0.35f, 0.3f), Color.hsl(m.hue.toFloat(), 0.4f, 0.22f)))), Alignment.Center) { Faces2(listOfNotNull(c.me, m), 66) }; Name("You + ${m.name.substringBefore(' ')}", Modifier.padding(top = 6.dp, start = 2.dp), size = 14.5.sp); Small("Blend", Modifier.padding(start = 2.dp), size = 13.sp) } }
            item { Special2("Guess the song", "Ten songs, a few seconds", "(⌐■_■)") { Nav.go(View.Guess) } }
            if (c.plays.isNotEmpty()) item { Special2("Your stats", "Goal, streak, badges", "┌(^-^)┘") { Nav.go(View.Stats) } }
        }
        if ((month == 11 || month == 0) && c.plays.isNotEmpty()) item("wrap") {
            val y = cal.get(Calendar.YEAR) - if (month == 0) 1 else 0
            Column(Modifier.padding(20.dp, 24.dp, 20.dp, 0.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Brush.linearGradient(listOf(Hot, Color(0xFFFFC15E), Mint))).clickable { Nav.go(View.Wrapped(y)) }.padding(20.dp, 18.dp)) { Title("Your $y Wrapped", size = 24.sp, color = OnHot); Small("See what you played this year", color = OnHot) }
        }
        if (repeat.size > 3) shelf("On repeat", { Nav.go(View.Often) }) { items(repeat.take(12)) { s -> Tile(s.title, s.artist, listOf(s), Wide) { Deck.play(repeat, s.id, "On repeat") } } }
        shelf("New in your cloud", { Nav.libraryTab = "songs"; Nav.go(View.Library) }) { items(c.songs.take(14), { it.id }) { s -> Tile(s.title, s.artist, listOf(s), Wide) { Deck.play(c.songs, s.id, "All songs") } } }
        if (c.lists.isNotEmpty() || c.liked.isNotEmpty()) shelf("Your playlists", { Nav.libraryTab = "lists"; Nav.go(View.Library) }) {
            if (c.liked.isNotEmpty()) item { Tile("Liked songs", many(c.songs.count { it.id in c.liked }, "song"), emptyList(), Wide, liked = true) { Nav.go(View.Liked) } }
            items(c.lists.take(12), { it.id }) { ListTile(it, c) }
        }
        if (albums.size > 1) shelf("Albums", { Nav.libraryTab = "albums"; Nav.go(View.Library) }) { items(albums.sortedByDescending { a -> a.songs.maxOf { it.at } }.take(12), { it.name }) { AlbumTile(it) } }
        if (artists.size > 1) shelf("Artists", { Nav.libraryTab = "artists"; Nav.go(View.Library) }) { items(artists.sortedByDescending { it.songs.size }.take(12), { it.name }) { ArtistTile(it) } }
    }
}
@Composable private fun Special2(name: String, sub: String, face: String, go: () -> Unit) = Column(Wide.clip(RoundedCornerShape(14.dp)).clickable(onClick = go), Arrangement.spacedBy(3.dp)) { Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(14.dp)).background(Brush.linearGradient(listOf(Hot.copy(alpha = 0.55f), Color(0xFF3B2A52)))), Alignment.Center) { androidx.compose.material3.Text(face, color = Color.White, fontSize = 23.sp, fontFamily = Symbols, maxLines = 1, softWrap = false) }; Name(name, Modifier.padding(top = 6.dp, start = 2.dp), size = 14.5.sp); Small(sub, Modifier.padding(start = 2.dp), size = 13.sp) }
@Composable private fun Live(onClick: () -> Unit, icon: @Composable () -> Unit, text: String) = Row(Modifier.clip(CircleShape).background(Color(0xB3000000)).clickable(onClick = onClick).padding(14.dp, 9.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { icon(); Small(text, color = Paper, size = 14.sp) }

/* ---------------- search ---------------- */

private var lastSearch by mutableStateOf("")
private class Found(val songs: List<Song>, val artists: List<Group>, val albums: List<Group>, val lists: List<Playlist>)

@Composable fun Search() {
    val c by Cloud.state.collectAsStateWithLifecycle()
    val d by Deck.state.collectAsStateWithLifecycle()
    val saved by Files.saved.collectAsStateWithLifecycle()
    val artists = artists(c)
    val albums = albums(c)
    val focus = LocalFocusManager.current
    val found by produceState<Found?>(null, lastSearch, c.songs, c.lists) {
        val words = plain(lastSearch).split(" ").filter { it.isNotEmpty() }
        if (words.isEmpty()) { value = null; return@produceState }
        val all = words.joinToString(" ")
        value = withContext(Dispatchers.Default) {
            fun name(n: String) = plain(n).let { p -> words.all { it in p } }
            Found(
                c.songs.mapNotNull { s ->
                    val (t, a, r) = s.find
                    if (words.all { it in t || it in a || it in r }) (if (t.startsWith(all)) 0 else if (all in t) 1 else if (a.startsWith(all)) 2 else 3) to s else null
                }.sortedWith(compareBy({ it.first }, { it.second.title })).take(80).map { it.second },
                artists.filter { name(it.name) }.take(8), albums.filter { name(it.name) }.take(8), c.lists.filter { name(it.name) }.take(8),
            )
        }
    }
    val lines by produceState(emptyList<Lyrics.Quote>(), lastSearch, c.songs) { value = emptyList(); if (lastSearch.trim().length > 4) { kotlinx.coroutines.delay(350); value = Lyrics.inLyrics(lastSearch).filter { it.id in c.song } } }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Field(lastSearch, { lastSearch = it }, Modifier.padding(20.dp, 14.dp, 20.dp, 6.dp), "Songs, artists, films, or a line you know", keys = KeyboardOptions(imeAction = ImeAction.Search), done = KeyboardActions { focus.clearFocus() }, before = { Icon(Icons.Rounded.Search, null, Modifier.size(22.dp), Soft) }, shape = CircleShape)
        val f = found
        if (f == null) LazyVerticalGrid(GridCells.Adaptive(104.dp), contentPadding = PaddingValues(20.dp, 14.dp, 20.dp, Below), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) { items(artists, { it.name }) { ArtistTile(it, Modifier) } }
        else LazyColumn(contentPadding = PaddingValues(top = 6.dp, bottom = Below)) {
            if (f.songs.isEmpty() && f.artists.isEmpty() && f.albums.isEmpty() && f.lists.isEmpty() && lines.isEmpty()) item { Empty("Nothing called \"${lastSearch.trim()}\"", "Check the spelling, or add the song to your cloud.") { Pill("Add songs") { Nav.go(View.Add) } } }
            songs(f.songs, "Search", d, saved)
            if (lines.isNotEmpty()) item("lyrics") {
                Column(Modifier.padding(top = 20.dp)) {
                    Title("In the lyrics", Modifier.padding(20.dp, 0.dp, 20.dp, 6.dp), 20.sp)
                    lines.take(12).forEach { q -> val s = c.song.getValue(q.id)
                        Row(Modifier.fillMaxWidth().clickable { focus.clearFocus(); Deck.play(listOf(s), s.id, "Search", (q.t - 1500).coerceAtLeast(0)) }.padding(20.dp, 8.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) { Cover(s.cover, Modifier.size(50.dp)); Column(Modifier.weight(1f)) { Name("\u201C${q.text}\u201D", lines = 2); Small("${s.title}, ${s.artist}") }; Icon(Icons.Rounded.PlayArrow, null, Modifier.size(24.dp), Soft) }
                    }
                }
            }
            if (f.artists.isNotEmpty()) shelf("Artists") { items(f.artists, { it.name }) { ArtistTile(it) } }
            if (f.albums.isNotEmpty()) shelf("Albums") { items(f.albums, { it.name }) { AlbumTile(it) } }
            if (f.lists.isNotEmpty()) shelf("Playlists") { items(f.lists, { it.id }) { ListTile(it, c) } }
        }
    }
}

/* ---------------- library ---------------- */

@Composable fun Library() {
    val c by Cloud.state.collectAsStateWithLifecycle()
    val d by Deck.state.collectAsStateWithLifecycle()
    val saved by Files.saved.collectAsStateWithLifecycle()
    val sort by Prefs.sort.collectAsStateWithLifecycle()
    val tab = Nav.libraryTab
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Top("Library") { Tap(Icons.Rounded.CloudUpload, "Add songs") { Nav.go(View.Add) } }
        Tabs(listOf("songs" to "Songs", "lists" to "Playlists", "albums" to "Albums", "artists" to "Artists"), tab, Modifier.padding(horizontal = 20.dp).horizontalScroll(rememberScrollState())) { Nav.libraryTab = it }
        val grid = PaddingValues(20.dp, 16.dp, 20.dp, Below)
        when (tab) {
            "songs" -> {
                val all = remember(c.songs, sort) { when (sort) { "name" -> c.songs.sortedBy { it.title.lowercase() }; "artist" -> c.songs.sortedWith(compareBy({ it.artist.lowercase() }, { it.title.lowercase() })); else -> c.songs } }
                LazyColumn(contentPadding = PaddingValues(top = 6.dp, bottom = Below)) {
                    item { Buttons(all, "All songs") }
                    item { val next = mapOf("new" to "name", "name" to "artist", "artist" to "new"); Small(mapOf("new" to "Newest first", "name" to "By name", "artist" to "By artist")[sort].orEmpty() + "  ⇅", Modifier.padding(start = 12.dp).clip(CircleShape).clickable { Prefs.sort(next[sort]!!) }.padding(10.dp, 6.dp)) }
                    songs(all, "All songs", d, saved)
                }
            }
            "lists" -> LazyVerticalGrid(GridCells.Adaptive(140.dp), contentPadding = grid, horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                item { Column(Modifier.clip(RoundedCornerShape(14.dp)).clickable { Nav.open { EditList(null) } }, Arrangement.spacedBy(3.dp)) { Box(Modifier.fillMaxWidth().aspectRatio(1f).border(1.5.dp, Color(0x33FFFFFF), RoundedCornerShape(14.dp)), Alignment.Center) { Icon(Icons.Rounded.Add, null, Modifier.size(40.dp), Soft) }; Name("New playlist", Modifier.padding(top = 6.dp), size = 14.5.sp); Small("Yours, or together", size = 13.sp) } }
                item { Column(Modifier.clip(RoundedCornerShape(14.dp)).clickable { Nav.open { EditList(null, first = com.nortch.music.words.Rule()) } }, Arrangement.spacedBy(3.dp)) { Box(Modifier.fillMaxWidth().aspectRatio(1f).border(1.5.dp, Color(0x33FFFFFF), RoundedCornerShape(14.dp)), Alignment.Center) { Icon(Icons.Rounded.AutoAwesome, null, Modifier.size(36.dp), Soft) }; Name("Fills itself", Modifier.padding(top = 6.dp), size = 14.5.sp); Small("By singer, year, likes…", size = 13.sp) } }
                item { Column(Modifier.clip(RoundedCornerShape(14.dp)).clickable { Nav.go(View.Bring) }, Arrangement.spacedBy(3.dp)) { Box(Modifier.fillMaxWidth().aspectRatio(1f).border(1.5.dp, Color(0x33FFFFFF), RoundedCornerShape(14.dp)), Alignment.Center) { Icon(Icons.Rounded.Download, null, Modifier.size(38.dp), Soft) }; Name("From Spotify", Modifier.padding(top = 6.dp), size = 14.5.sp); Small("Bring your playlists", size = 13.sp) } }
                item { Tile("Liked songs", many(c.songs.count { it.id in c.liked }, "song"), emptyList(), liked = true) { Nav.go(View.Liked) } }
                item { Tile("Downloaded", many(saved.count { it.value >= 1f }, "song"), remember(saved.keys, c.songs) { c.songs.filter { it.id in saved } }) { Nav.go(View.Downloaded) } }
                items(c.lists, { it.id }) { ListTile(it, c, Modifier) }
            }
            "albums" -> albums(c).let { all -> LazyVerticalGrid(GridCells.Adaptive(140.dp), contentPadding = grid, horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) { items(all, { it.name }) { AlbumTile(it, Modifier) } } }
            else -> artists(c).let { all -> LazyVerticalGrid(GridCells.Adaptive(104.dp), contentPadding = grid, horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) { items(all, { it.name }) { ArtistTile(it, Modifier) } } }
        }
    }
}

/* ---------------- an album, artist, playlist… ---------------- */

private class Page(val kind: String, val title: String, val sub: String, val songs: List<Song>, val round: Boolean = false, val none: String = "", val list: Playlist? = null)

@Composable fun Collection(v: View) {
    val c by Cloud.state.collectAsStateWithLifecycle()
    val d by Deck.state.collectAsStateWithLifecycle()
    val saved by Files.saved.collectAsStateWithLifecycle()
    val albums = albums(c)
    val made = made(c)
    val key = if (v is View.Made) (made ?: 0) else if (v == View.Downloaded) saved.keys else 0
    val p = remember(v, c.songs, c.lists, c.liked, c.plays, key) {
        when (v) {
            is View.Album -> byTrack(c.songs.filter { it.album == v.name }).let { l -> Page("Album", v.name, l.flatMap { singers(it.artist) }.distinct().take(4).joinToString(", ") + (l.firstOrNull { it.year > 0 }?.let { " · ${it.year}" } ?: ""), l) }
            is View.Artist -> Page("Artist", v.name, "", c.songs.filter { v.name in singers(it.artist) }, true)
            is View.Tape -> c.lists.firstOrNull { it.id == v.id }?.let { l -> Page((if (l.rule != null) "Fills itself" else "Playlist") + if (l.together) ", together" else "", l.name, if (l.owner == c.me?.id) "" else "By " + (c.members.firstOrNull { it.id == l.owner }?.name ?: "a friend"), l.all(c), none = if (l.rule != null) "Nothing fits right now. Songs join by themselves once they do." else "Hold a song, then Add to playlist.", list = l) }
            View.Liked -> Page("Playlist", "Liked songs", "", c.songs.filter { it.id in c.liked }.sortedByDescending { c.liked[it.id] }, none = "Tap the heart on a song to keep it here.")
            is View.Made -> made?.firstOrNull { it.id == v.id }?.let { Page("Made for you", it.name, "${it.sub}. New every day.", it.songs) } ?: Page("Made for you", "Your mix", "", emptyList(), none = "Play some music first.")
            View.Often -> Page("Made for you", "On repeat", "What you play most this month", often(c), none = "Play some music first.")
            else -> Page("On this phone", "Downloaded", "These play without internet", c.songs.filter { it.id in saved }, none = "Tap the arrow on an album or playlist, or hold a song.")
        }
    }
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(bottom = Below)) {
        item { Tap(Icons.AutoMirrored.Rounded.ArrowBack, "Back", Modifier.padding(8.dp), Paper) { Nav.back() } }
        if (p == null) { item { if (c.loaded) Empty("This playlist is gone", "It was deleted, or isn't shared any more.") }; return@LazyColumn }
        item {
            Row(Modifier.padding(20.dp, 2.dp, 20.dp, 12.dp), Arrangement.spacedBy(18.dp), Alignment.CenterVertically) {
                if (v == View.Liked) Box(Modifier.size(132.dp).clip(RoundedCornerShape(18.dp)).background(Liked), Alignment.Center) { Icon(Icons.Rounded.Favorite, null, Modifier.size(52.dp), Color.White) }
                else if (p.list?.cover != null) Cover(p.list.cover, Modifier.size(132.dp), true, RoundedCornerShape(18.dp))
                else if (p.round) Cover(p.songs.firstNotNullOfOrNull { it.cover }, Modifier.size(132.dp), true, CircleShape) else Mosaic(p.songs, Modifier.size(132.dp), RoundedCornerShape(18.dp), true)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) { Small(p.kind); Title(p.title, size = 26.sp); if (p.sub.isNotEmpty()) Small(p.sub, lines = 2) }
            }
        }
        item {
            Buttons(p.songs, p.title) { if (p.list?.owner == c.me?.id && p.list != null) Tap(Icons.Rounded.MoreVert, "More") { Nav.open { ListMenu(p.list) } } }
            if (p.songs.isEmpty()) Empty("Nothing here yet", p.none) { if (p.list != null && p.list.owner == c.me?.id) Pill("Playlist options") { Nav.open { ListMenu(p.list) } } }
        }
        songs(p.songs, p.title, d, saved, p.list?.takeIf { it.rule == null }, v is View.Album)
        if (p.list != null && p.list.want.isNotEmpty()) {
            item { Column(Modifier.padding(20.dp, 20.dp, 20.dp, 6.dp)) { Name("${many(p.list.want.size, "song")} not in your cloud yet"); Small("They join by themselves when someone adds them.", lines = 2) } }
            items(p.list.want.take(200)) { w -> val x = Want.open(w); Small("${x.title}  ·  ${x.artist}", Modifier.padding(20.dp, 5.dp), Color(0x80F3F0EA), 14.sp) }
        }
        if (v is View.Artist) albums.filter { a -> a.songs.any { v.name in singers(it.artist) } }.let { theirs -> if (theirs.isNotEmpty()) shelf("Albums") { items(theirs, { it.name }) { AlbumTile(it) } } }
    }
}
@Composable private fun ListMenu(l: Playlist) = Column {
    Line(onClick = { Nav.open { EditList(l) } }) { Icon(Icons.Rounded.Edit, null, Modifier.size(23.dp), Soft); Name("Edit playlist") }
    if (l.rule == null && l.songs.size > 1) Choice(Icons.Rounded.SwapVert, "Change the order") { Nav.go(View.Order(l.id)) }
    Line(onClick = { Nav.open { Sure("Delete \"${l.name}\"?", "The songs stay in your cloud.", "Delete") { Nav.back(); Cloud.removeList(l.id) } } }) { Icon(Icons.Rounded.Delete, null, Modifier.size(23.dp), Bad); Name("Delete playlist", color = Bad) }
}

/* ---------------- add songs ---------------- */

private const val ROOM = 10_000_000_000L // Cloudflare R2, free

@Composable fun AddSongs() {
    val c by Cloud.state.collectAsStateWithLifecycle()
    val items by Upload.items.collectAsStateWithLifecycle()
    val busy by Upload.busy.collectAsStateWithLifecycle()
    val shrink by Prefs.shrink.collectAsStateWithLifecycle()
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { Upload.add(it) }
    val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { u: Uri? -> if (u != null) Upload.addFolder(u) }
    fun open(f: () -> Unit) = runCatching(f).onFailure { say("This phone has no file picker.") }
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(bottom = Below)) {
        item { Row(Modifier.padding(8.dp, 8.dp, 20.dp, 8.dp), verticalAlignment = Alignment.CenterVertically) { Tap(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = Paper) { Nav.back() }; Title("Add songs", Modifier.padding(start = 6.dp), 26.sp) } }
        item {
            Column(Modifier.padding(horizontal = 20.dp), Arrangement.spacedBy(12.dp)) {
                Pill("Choose songs", Modifier.fillMaxWidth(), true, Icons.Rounded.MusicNote) { open { pick.launch(arrayOf("audio/*", "application/ogg")) } }
                Pill("Choose a folder", Modifier.fillMaxWidth(), icon = Icons.Rounded.FolderOpen) { open { folder.launch(null) } }
                Small("MP3, M4A, FLAC, OGG and WAV. Names and covers are read from the files. Hold one song in the list to choose many.", lines = 4)
                val used = remember(c.songs) { c.songs.sumOf { it.bytes } }
                Box(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(Card2)) { Box(Modifier.fillMaxWidth((used / ROOM.toFloat()).coerceIn(0.005f, 1f)).fillMaxHeight().background(Hot)) }
                Small("${size(used)} of ${size(ROOM)} used")
                Row(Modifier.clickable(null, null) { Prefs.shrink(!shrink) }, verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Name("Make big files smaller"); Small(if (shrink) "You'll hardly hear it, and they take a third of the room and data." else "Off: your files are kept exactly as they are.", lines = 2) }; Check(shrink) { Prefs.shrink(it) } }
            }
        }
        if (items.isNotEmpty()) item {
            val done = items.count { it.step == Step.Done || it.step == Step.Have }
            Row(Modifier.padding(20.dp, 18.dp, 20.dp, 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                Title(if (busy) "$done of ${items.size} done" else many(done, "song") + " done", Modifier.weight(1f), 19.sp)
                if (!busy && items.any { it.step == Step.Bad }) Tap(Icons.Rounded.Refresh, "Try again") { Upload.again() }
                if (!busy) Pill("Clear") { Upload.clear() }
            }
        }
        items(items, { it.id }) { x ->
            Row(Modifier.fillMaxWidth().padding(20.dp, 8.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Name(x.name); Small(x.why.ifEmpty { x.by }, color = if (x.step == Step.Bad) Bad else Soft, lines = 2) }
                val p = (x.part * 100).toInt()
                Small(when (x.step) { Step.Wait -> "Waiting"; Step.Read -> "Reading"; Step.Shrink -> "Smaller $p%"; Step.Send -> "Sending $p%"; Step.Done -> "In your cloud"; Step.Have -> "Already there"; Step.Bad -> "" }, color = if (x.step == Step.Done) Mint else Soft)
            }
        }
    }
}

/* ---------------- settings ---------------- */

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable fun Settings() {
    val c by Cloud.state.collectAsStateWithLifecycle()
    val saved by Files.saved.collectAsStateWithLifecycle()
    val wifi by Prefs.wifi.collectAsStateWithLifecycle()
    val letters by Prefs.letters.collectAsStateWithLifecycle()
    var device by remember { mutableStateOf(Prefs.device.value) }
    var name by remember { mutableStateOf(c.me?.name.orEmpty()) }
    var user by remember(c.me?.user) { mutableStateOf(c.me?.user.orEmpty()) }
    val glass by Prefs.glass.collectAsStateWithLifecycle()
    var fresh by remember { mutableStateOf(0) }
    val used by produceState(0L to 0L, saved.size, fresh) { value = withContext(Dispatchers.IO) { Files.keptBytes() to Files.latelyBytes() } }
    val focus = LocalFocusManager.current
    val keys = KeyboardOptions(imeAction = ImeAction.Done)
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(bottom = Below)) {
        item { Row(Modifier.padding(8.dp, 8.dp, 20.dp, 8.dp), verticalAlignment = Alignment.CenterVertically) { Tap(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = Paper) { Nav.back() }; Title("Settings", Modifier.padding(start = 6.dp), 26.sp) } }
        item {
            Column(Modifier.padding(horizontal = 20.dp), Arrangement.spacedBy(8.dp)) {
                Title("You", size = 19.sp)
                Labeled("Name (your friends see it)") { Field(name, { name = it.take(40) }, keys = keys, done = KeyboardActions { focus.clearFocus(); if (name.isNotBlank() && name != c.me?.name) { Cloud.rename(name); say("Name saved.") } }) }
                Labeled("Your @name") {
                    fun take() { val u = Cloud.cleanUser(user); val was = c.me?.user.orEmpty(); focus.clearFocus(); if (u == was) user = u else if (u.length < 3) { user = was; say("Use at least 3 letters or numbers.") } else work.launch { try { say(if (Cloud.setUser(u)) "You are @$u now." else "@$u is taken.") } catch (e: Exception) { say("That needs internet. Try again later.") }; user = Cloud.now.me?.user.orEmpty() } }
                    Field(user, { user = Cloud.cleanUser(it) }, before = { Name("@", color = Soft, size = 16.sp) }, keys = keys, done = KeyboardActions { take() })
                    if (user != c.me?.user.orEmpty()) Pill("Take @$user", main = true) { take() }
                }
                Labeled("This phone's name") { Field(device, { device = it.take(40); Prefs.device(device) }, keys = keys, done = KeyboardActions { focus.clearFocus() }) }
                Small("Signed in as ${c.email}. In this cloud: " + c.members.joinToString(", ") { it.name + if (it.id == c.me?.id) " (you)" else "" } + ".", lines = 5)
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 6.dp), Arrangement.spacedBy(10.dp)) {
                    Pill("Change password") { work.launch { runCatching { Cloud.forgot(c.email) }.onSuccess { say("Check your email for the link.") }.onFailure { say(Cloud.why(it)) } } }
                    Pill("Sign out") { Nav.open { Sure("Sign out?", "Downloaded songs stay on this phone.", "Sign out") { Deck.clear(); Nav.go(View.Home); Cloud.leave() } } }
                }
                Title("What friends see", Modifier.padding(top = 14.dp), 19.sp)
                Switched("Show what I'm playing", "Friends can listen together with you.", c.me?.quiet != true) { Cloud.quiet(!it) }
                Switched("Show my listening time", "Your time a day, for the last 30 days.", c.me?.time == true) { Cloud.showTime(it) }
                Title("More", Modifier.padding(top = 14.dp), 19.sp)
                Go("Your stats", "Weeks, months and years, a goal for the day, and badges.") { Nav.go(View.Stats) }
                Go("Wake up with a song", "An alarm that starts softly.") { Nav.go(View.Wake) }
                Go("Tidy up", "Songs that are there twice, or miss their cover or singer.") { Nav.go(View.Tidy) }
                Go("Something special", "Greetings, letters, special days and a hidden playlist for one person.") { Nav.go(View.Special(null)) }
                Go("Playlists from Spotify", "Bring their names, and find the songs in your cloud.") { Nav.go(View.Bring) }
                Go("Your Wrapped", "The year in music, so far.") { Nav.go(View.Wrapped(Calendar.getInstance().run { get(Calendar.YEAR) - if (get(Calendar.MONTH) == 0) 1 else 0 })) }
                if (com.nortch.music.Widget.canAsk()) Go("Put it on your home screen", "A small player with a hello.") { com.nortch.music.Widget.ask() }
                Title("How it sounds and looks", Modifier.padding(top = 14.dp), 19.sp)
                Go("Sound", "Slowed, sped up, 8D, sing along, speed, equalizer.") { Nav.open { Sound() } }
                Switched("Music that never ends", "When a list is over, songs like it go on.", Prefs.endless.collectAsStateWithLifecycle().value) { Prefs.endless(it) }
                val accent by Prefs.accent.collectAsStateWithLifecycle()
                Labeled("The app's color") {
                    Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                        (listOf("", "song") + COLORS.drop(1)).forEach { x -> Box(Modifier.size(44.dp).clip(CircleShape).background(if (x == "song") Brush.sweepGradient(listOf(Color(0xFFFF8FB1), Color(0xFFFFC857), Color(0xFF6FD3C1), Color(0xFF8FB4FF), Color(0xFFC79BFF), Color(0xFFFF8FB1))) else colorOf(x.ifEmpty { c.gift?.color }).let { Brush.linearGradient(listOf(it, it)) }).clickable { Prefs.accent(x) }.semantics { contentDescription = if (x == "song") "From the cover" else if (x.isEmpty()) "The app's own" else "Color $x" }, Alignment.Center) { if (accent == x) Icon(Icons.Rounded.Check, "Chosen", Modifier.size(24.dp), OnHot) } }
                    }
                    if (accent == "song") Small("It follows the cover of the song.")
                }
                Switched("Pure black", "Saves battery on most screens.", Prefs.black.collectAsStateWithLifecycle().value) { Prefs.black(it) }
                Switched("Liquid glass", "Turn it off if this phone feels slow.", glass) { Prefs.glass(it) }
                Title("Lyrics letters", Modifier.padding(top = 14.dp), 19.sp)
                Tabs(listOf("auto" to "Auto", "latin" to "English", "native" to "As written", "both" to "Both"), letters, Modifier.horizontalScroll(rememberScrollState())) { Prefs.letters(it) }
                Small("Auto: Tamil in Tamil, other languages in English letters.", lines = 2)
                Title("On this phone", Modifier.padding(top = 14.dp), 19.sp)
                Row(Modifier.clickable(null, null) { Files.onlyWifi(!wifi) }, verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Name("Download on Wi-Fi only"); Small("Playing still uses mobile data.") }; Check(wifi) { Files.onlyWifi(it) } }
                Small("${many(saved.count { it.value >= 1f }, "song")} downloaded, ${size(used.first)}. ${size(used.second)} kept because you played them; the oldest make room by themselves.", lines = 4)
                androidx.compose.foundation.layout.FlowRow(Modifier.padding(vertical = 6.dp), Arrangement.spacedBy(10.dp), Arrangement.spacedBy(8.dp)) {
                    Pill("Download everything") { Files.download(c.songs) }
                    if (saved.isNotEmpty()) Pill("Remove downloads") { Nav.open { Sure("Remove all downloads?", "The songs stay in your cloud.", "Remove") { Files.forget(saved.keys.toList()) } } }
                    if (used.second > 0) Pill("Clear the rest") { work.launch(Dispatchers.IO) { Files.clearLately(); fresh++ } }
                }
                Spacer(Modifier.height(12.dp))
                Small("Nortch Music ${BuildConfig.VERSION_NAME}. No ads, no tracking: only your cloud knows what you play.", lines = 3)
            }
        }
    }
}
@Composable private fun Switched(name: String, about: String, on: Boolean, set: (Boolean) -> Unit) = Row(Modifier.clickable(null, null) { set(!on) }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Name(name); Small(about, lines = 2) }; Check(on, set) }
@Composable private fun Go(name: String, about: String, open: () -> Unit) = Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Card).clickable(onClick = open).padding(16.dp, 13.dp), verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Name(name); Small(about, lines = 2) }; Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(24.dp), Soft) }
