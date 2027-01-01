package com.nortch.music.ui

import com.nortch.music.cloud.keeper
import com.nortch.music.cloud.mayAdd
import androidx.compose.runtime.derivedStateOf
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as cells
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nortch.music.Prefs
import com.nortch.music.cloud.Known
import com.nortch.music.cloud.Cloud
import com.nortch.music.cloud.Files
import com.nortch.music.cloud.Playlist
import com.nortch.music.cloud.Song
import com.nortch.music.play.Deck
import com.nortch.music.words.Lyrics
import com.nortch.music.words.many
import com.nortch.music.words.plain
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal var lastSearch by mutableStateOf("")
private var recent by mutableStateOf<List<String>?>(null)
private fun searched(): List<String> = recent ?: Prefs.get("recent")?.split('\n')?.filter { it.isNotEmpty() }.orEmpty().also { recent = it }
private fun keep(l: List<String>) { recent = l; Prefs.put("recent", l.joinToString("\n")) }
/** Something found was opened: the words that found it stay for next time. */
private fun used() { val q = lastSearch.trim(); if (q.isNotEmpty()) keep((listOf(q) + searched().filter { !it.equals(q, true) }).take(6)) }

private class Found(val songs: List<Song>, val artists: List<Group>, val albums: List<Group>, val lists: List<Playlist>)

/** A colored square to look around in. */
private class Door2(val name: String, val cover: String?, val go: () -> Unit)
private val SHADES = listOf(0xFFB5432F, 0xFF2F6B52, 0xFF5B3E99, 0xFF1F5C8B, 0xFF9A3466, 0xFF8A6417, 0xFF2E5F66, 0xFF6B4334, 0xFF44509E, 0xFF7A2F45).map { Color(it) }

/** The places there are to look around in: your own lists, then what the songs are tagged with. */
private fun doors(c: Known, saved: Set<String>): List<Door2> {
    fun first(l: List<Song>) = l.firstNotNullOfOrNull { it.cover }
    val out = ArrayList<Door2>()
    out += Door2("Liked songs", first(c.songs.filter { it.id in c.liked })) { Nav.go(View.Liked) }
    out += Door2("Downloaded", first(c.songs.filter { it.id in saved })) { Nav.go(View.Downloaded) }
    c.songs.filter { it.here.isNotEmpty() }.let { l -> if (l.isNotEmpty()) out += Door2("On this phone", first(l)) { Nav.go(View.Phone) } }
    out += Door2("On repeat", first(often(c))) { Nav.go(View.Often) }
    out += Door2("Artists", first(c.songs.drop(1))) { Nav.libraryTab = "artists"; Nav.go(View.Library) }
    c.songs.filter { it.genre.isNotBlank() }.groupBy { plain(it.genre) }.values.sortedByDescending { it.size }.take(12).forEach { l -> out += Door2(l[0].genre, first(l)) { Nav.go(View.Genre(l[0].genre)) } }
    c.songs.filter { it.year > 1900 }.groupBy { it.year / 10 * 10 }.entries.sortedByDescending { it.key }.take(6).forEach { (y, l) -> out += Door2("${y}s", first(l)) { Nav.go(View.Decade(y)) } }
    out += Door2("Guess the song", first(c.songs.drop(2))) { Nav.go(View.Guess) }
    out += Door2("Albums", first(c.songs.drop(3))) { Nav.libraryTab = "albums"; Nav.go(View.Library) }
    return out
}

@Composable private fun DoorTile(x: Door2, shade: Color) = Box(Modifier.fillMaxWidth().height(96.dp).clip(RoundedCornerShape(8.dp)).background(shade).clickable(onClick = x.go)) {
    Cover(x.cover, Modifier.align(Alignment.BottomEnd).size(68.dp).graphicsLayer { rotationZ = 24f; translationX = 14.dp.toPx(); translationY = 8.dp.toPx() }, shape = RoundedCornerShape(5.dp))
    Title(x.name, Modifier.padding(start = 12.dp, top = 11.dp, end = 34.dp), 16.sp, 2, Color.White)
}

/** The best match, large. */
@Composable private fun Top2(cover: String?, round: Boolean, title: String, sub: String, onClick: () -> Unit) = Column(Modifier.padding(16.dp, 6.dp)) {
    Title("Top result", size = 21.sp)
    Row(Modifier.padding(top = 10.dp).fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Card).clickable(onClick = onClick).padding(12.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        Cover(cover, Modifier.size(80.dp), true, if (round) CircleShape else RoundedCornerShape(6.dp), title)
        Column(Modifier.weight(1f)) { Title(title, size = 21.sp, lines = 2); Small(sub) }
        Box(Modifier.size(44.dp).clip(CircleShape).background(Hot), Alignment.Center) { Icon(Icons.Rounded.PlayArrow, null, Modifier.size(28.dp), OnHot) }
    }
}

@Composable fun Search() {
    val c = Here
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
                artists.filter { name(it.name) }.sortedByDescending { plain(it.name).startsWith(all) }.take(8), albums.filter { name(it.name) }.take(8), c.lists.filter { name(it.name) }.take(8),
            )
        }
    }
    val lines by produceState(emptyList<Lyrics.Quote>(), lastSearch, c.songs) { value = emptyList(); if (lastSearch.trim().length > 4) { kotlinx.coroutines.delay(350); value = Lyrics.inLyrics(lastSearch).filter { it.id in c.song } } }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        if (lastSearch.isEmpty()) Title("Search", Modifier.padding(16.dp, 14.dp, 16.dp, 2.dp), 28.sp)
        Field(
            lastSearch, { if (com.nortch.music.words.isLink(it)) { lastSearch = ""; focus.clearFocus(); Nav.open { FromLink(it) } } else lastSearch = it }, Modifier.padding(16.dp, 10.dp, 16.dp, 6.dp), "What do you want to hear?", keys = KeyboardOptions(imeAction = ImeAction.Search), done = KeyboardActions { used(); focus.clearFocus() },
            before = { Icon(Icons.Rounded.Search, null, Modifier.size(24.dp), Ink) }, shape = RoundedCornerShape(8.dp), light = true,
            after = if (lastSearch.isEmpty()) null else { { Icon(Icons.Rounded.Close, "Clear", Modifier.size(22.dp).clickable { lastSearch = "" }, Ink) } },
        )
        val f = found
        if (f == null) {
            val kept by remember { derivedStateOf { Here.saved.keys } }
            val doors = aside<List<Door2>>(c.songs, c.liked.isEmpty(), c.plays.size / 5, kept) { doors(Cloud.now, kept) }
            val old = searched()
            LazyVerticalGrid(GridCells.Fixed(2), contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, Below), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (old.isNotEmpty()) item(span = { GridItemSpan(2) }) {
                    Column {
                        Title("Recent searches", Modifier.padding(bottom = 4.dp), 18.sp)
                        old.take(4).forEach { q ->
                            Row(Modifier.fillMaxWidth().clickable { lastSearch = q }, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                                Icon(Icons.Rounded.History, null, Modifier.size(20.dp), Soft); Name(q, Modifier.weight(1f)); Tap(Icons.Rounded.Close, "Remove", size = 18.dp, box = 38.dp) { keep(old - q) }
                            }
                        }
                    }
                }
                item(span = { GridItemSpan(2) }) { Title("Browse all", Modifier.padding(top = 6.dp), 18.sp) }
                items(doors.size, { doors[it].name }, contentType = { 1 }) { i -> DoorTile(doors[i], SHADES[i % SHADES.size]) }
            }
        } else LazyColumn(contentPadding = PaddingValues(top = 6.dp, bottom = Below)) {
            if (f.songs.isEmpty() && f.artists.isEmpty() && f.albums.isEmpty() && f.lists.isEmpty() && lines.isEmpty()) item { Empty("Nothing called \"${lastSearch.trim()}\"", if (mayAdd(c)) "Check the spelling, or add the song to your cloud." else "Check the spelling, or ask for it.") { if (mayAdd(c)) Pill("Add songs") { Nav.go(View.Add) } else Pill("Ask ${keeper(c)?.name?.substringBefore(' ')} for it", main = true) { focus.clearFocus(); Cloud.askSong(lastSearch); Mood.feel("happy") } } }
            val q = plain(lastSearch)
            val singer = f.artists.firstOrNull { plain(it.name).startsWith(q) }
            val first = f.songs.firstOrNull()
            if (singer != null) item("top") { Top2(singer.songs.face(singer.name), true, singer.name, "Artist \u00b7 " + many(singer.songs.size, "song")) { used(); focus.clearFocus(); Nav.go(View.Artist(singer.name)) } }
            else if (first != null) item("top") { Top2(first.cover, false, first.title, "Song \u00b7 " + first.artist) { used(); focus.clearFocus(); Deck.play(f.songs, first.id, "Search") } }
            if (f.songs.isNotEmpty()) item("songs") { Title("Songs", Modifier.padding(16.dp, 18.dp, 16.dp, 4.dp), 21.sp) }
            items(f.songs, { it.id }, { 1 }) { s -> SongRow(s) { used(); focus.clearFocus(); if (Tune.song == s.id) Nav.now = true else Deck.play(f.songs, s.id, "Search") } }
            if (lines.isNotEmpty()) item("lyrics") {
                Column(Modifier.padding(top = 20.dp)) {
                    Title("In the lyrics", Modifier.padding(16.dp, 0.dp, 16.dp, 6.dp), 21.sp)
                    lines.take(12).forEach { q2 -> val s = c.song.getValue(q2.id)
                        Row(Modifier.fillMaxWidth().clickable { used(); focus.clearFocus(); Deck.play(listOf(s), s.id, "Search", (q2.t - 1500).coerceAtLeast(0)) }.padding(16.dp, 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Cover(s, Modifier.size(48.dp)); Column(Modifier.weight(1f)) { Name("\u201C${q2.text}\u201D", lines = 2); Small("${s.title}, ${s.artist}") }; Icon(Icons.Rounded.PlayArrow, null, Modifier.size(24.dp), Soft) }
                    }
                }
            }
            if (f.artists.isNotEmpty()) shelf("Artists") { items(f.artists, { it.name }) { ArtistTile(it) } }
            if (f.albums.isNotEmpty()) shelf("Albums") { items(f.albums, { it.name }) { AlbumTile(it) } }
            if (f.lists.isNotEmpty()) shelf("Playlists") { items(f.lists, { it.id }) { ListTile(it, c) } }
        }
    }
}
