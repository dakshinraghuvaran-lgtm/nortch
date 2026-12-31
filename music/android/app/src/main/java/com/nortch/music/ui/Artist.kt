package com.nortch.music.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nortch.music.cloud.Cloud
import com.nortch.music.cloud.Files
import com.nortch.music.cloud.Song
import com.nortch.music.play.Deck
import com.nortch.music.words.counts
import com.nortch.music.words.dayTitle
import com.nortch.music.words.long
import com.nortch.music.words.many
import com.nortch.music.words.plain
import com.nortch.music.words.singers
import com.nortch.music.words.sings
import com.nortch.music.words.who

/** Everything of one singer, sorted out. (Windows: src/ui/Artist.jsx.) */
private class Sorted(
    val all: List<Song>, /** What I play most, before the newest. */ val top: List<Song>, val latest: Song?, val albums: List<Group>, /** Songs that came alone. */ val singles: List<Song>,
    /** Where they only join. */ val joins: List<Song>, val near: List<Group>, val heard: Long,
)

@Composable fun ArtistPage(name: String) {
    val c by Cloud.state.collectAsStateWithLifecycle()
    val d by Deck.state.collectAsStateWithLifecycle()
    val saved by Files.saved.collectAsStateWithLifecycle()
    val artists = artists(c)
    val key = who(name)
    val title = remember(artists, key) { artists.firstOrNull { who(it.name) == key }?.name ?: name }
    val x = remember(c.songs, c.plays, c.liked, key) {
        val all = c.songs.filter { sings(it.artist, name) }
        val ids = all.mapTo(HashSet()) { it.id }
        val mine = c.plays.filter { it.song in ids }
        val n = mine.filter { counts(it.ms, c.song[it.song]?.ms ?: 0) }.groupingBy { it.song }.eachCount()
        val (own, joins) = all.partition { who(singers(it.artist).first()) == key }
        val albums = own.filter { it.album.isNotEmpty() }.groupBy { it.album }.filter { it.value.size > 1 }.map { Group(it.key, it.value) }.sortedByDescending { a -> a.songs.maxOf { it.year } }
        val inAlbum = albums.flatMapTo(HashSet()) { a -> a.songs.map { it.id } }
        val with = all.flatMapTo(HashSet()) { s -> singers(s.artist).map(::who) } - key
        val genres = all.mapTo(HashSet()) { plain(it.genre) } - ""
        val near = artists.filter { who(it.name) != key }.map { a -> a to (if (who(a.name) in with) 100 else 0) + a.songs.count { plain(it.genre) in genres } }.filter { it.second > 0 }.sortedByDescending { it.second }.take(12).map { it.first }
        Sorted(all, all.sortedWith(compareByDescending<Song> { (n[it.id] ?: 0) * 2 + if (it.id in c.liked) 1 else 0 }.thenByDescending { it.at }), all.maxByOrNull { it.at }, albums, own.filter { it.id !in inAlbum }.sortedByDescending { it.at }, joins, near, mine.sumOf { it.ms })
    }
    var more by rememberSaveable(key) { mutableStateOf(false) }
    val tint = toned(deep(x.all.firstOrNull()?.color ?: 0xFF5A4A78.toInt(), 0.14f), 0.5f)
    val rows = rememberLazyListState()
    val past = with(LocalDensity.current) { 250.dp.toPx() }
    val stuck by remember { derivedStateOf { rows.firstVisibleItemIndex > 0 || rows.firstVisibleItemScrollOffset > past } }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), rows, contentPadding = PaddingValues(bottom = Below)) {
            item {
                Box(Modifier.fillMaxWidth().height(350.dp)) {
                    // The picture stays behind a little while the page goes up.
                    Cover(x.all.face(title), Modifier.fillMaxSize().graphicsLayer { if (rows.firstVisibleItemIndex == 0) translationY = rows.firstVisibleItemScrollOffset * 0.4f }, true, RoundedCornerShape(0.dp))
                    Canvas(Modifier.fillMaxSize()) { drawRect(Brush.verticalGradient(0f to Color(0x66000000), 0.35f to Color.Transparent, 0.6f to Color(0x40000000), 1f to Ink)) }
                    Tap(Icons.AutoMirrored.Rounded.ArrowBack, "Back", Modifier.statusBarsPadding().padding(6.dp), Color.White) { Nav.back() }
                    Column(Modifier.align(Alignment.BottomStart).padding(16.dp, 8.dp), Arrangement.spacedBy(4.dp)) {
                        Title(title, size = 40.sp, lines = 2, color = Color.White)
                        Small(listOfNotNull(many(x.all.size, "song"), if (x.albums.isNotEmpty()) many(x.albums.size, "album") else null, if (x.heard > 60_000) "you listened ${long(x.heard)}" else null).joinToString(" \u00b7 "), color = Color(0xCCFFFFFF))
                    }
                }
            }
            if (x.all.isEmpty()) { item { if (c.loaded) Empty("No songs by $title", "They were removed, or got another name.") }; return@LazyColumn }
            item { Buttons(x.top, title) }
            if (x.latest != null && x.all.size > 2) item {
                Row(Modifier.fillMaxWidth().clickable { Deck.play(x.top, x.latest.id, title) }.padding(16.dp, 8.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                    Cover(x.latest.cover, Modifier.size(92.dp), true, RoundedCornerShape(8.dp))
                    Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) { Small("Newest here \u00b7 ${dayTitle(x.latest.at, System.currentTimeMillis()).lowercase().replaceFirstChar { it.uppercase() }}", size = 12.5.sp); Name(x.latest.title, size = 17.sp, lines = 2); Small(x.latest.album.ifEmpty { "Single" }) }
                }
            }
            item { Title("Top songs", Modifier.padding(16.dp, 16.dp, 16.dp, 6.dp), 21.sp, 1) }
            itemsIndexed(if (more) x.top else x.top.take(5), { _, s -> s.id }) { i, s ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.padding(start = 12.dp).width(24.dp), Alignment.Center) { Small("${i + 1}", color = Paper, size = 14.sp) }
                    Box(Modifier.weight(1f)) { SongRow(s, d.song == s.id, d.on, saved[s.id]) { if (d.song == s.id) Nav.now = true else Deck.play(x.top, s.id, title) } }
                }
            }
            if (x.top.size > 5) item { Small(if (more) "Show less" else "Show all ${x.top.size}", Modifier.padding(6.dp, 2.dp).clip(CircleShape).clickable { more = !more }.padding(14.dp, 10.dp), Paper, 14.sp) }
            if (x.albums.isNotEmpty()) shelf("Albums") { items(x.albums, { it.name }) { a -> Tile(a.name, listOfNotNull(a.songs.maxOf { it.year }.takeIf { it > 0 }?.toString(), many(a.songs.size, "song")).joinToString(" \u00b7 "), a.songs, Wide) { Nav.go(View.Album(a.name)) } } }
            if (x.singles.isNotEmpty() && (x.albums.isNotEmpty() || x.singles.size > 5)) shelf("Singles") { items(x.singles, { it.id }) { s -> Tile(s.title, s.album.takeIf { it.isNotEmpty() && it != s.title } ?: if (s.year > 0) "${s.year}" else "Single", listOf(s), Wide) { Deck.play(x.singles, s.id, title) } } }
            if (x.joins.isNotEmpty()) shelf("With others") { items(x.joins, { it.id }) { s -> Tile(s.title, s.artist, listOf(s), Wide) { Deck.play(x.joins, s.id, title) } } }
            if (x.near.isNotEmpty()) shelf("You might also like") { items(x.near, { it.name }) { ArtistTile(it, Modifier.width(124.dp)) } }
        }
        AnimatedVisibility(stuck, enter = fadeIn(), exit = fadeOut()) {
            Row(Modifier.fillMaxWidth().background(tint).statusBarsPadding().padding(start = 4.dp, end = 14.dp, top = 4.dp, bottom = 4.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
                Tap(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = Paper) { Nav.back() }
                Name(title, Modifier.weight(1f), size = 17.sp)
                val here = d.from == title && x.all.any { it.id == d.song }
                if (x.all.isNotEmpty()) Play(here && d.on, 40.dp) { if (here) Deck.toggle() else Deck.play(x.top, null, title) }
            }
        }
    }
}
