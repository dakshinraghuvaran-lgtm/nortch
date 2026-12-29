package com.nortch.music.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nortch.music.Prefs
import com.nortch.music.cloud.Cloud
import com.nortch.music.cloud.CloudState
import com.nortch.music.cloud.Files
import com.nortch.music.cloud.Song
import com.nortch.music.play.Deck
import com.nortch.music.words.Mix
import com.nortch.music.words.many
import java.util.Calendar

/** A tile at the top of Home: somewhere to jump back into. [song] is set when it's a single song. */
internal class Quick(val key: String, val title: String, val cover: String?, val songs: List<Song>, val song: String? = null, val liked: Boolean = false, val open: () -> Unit)

/** Liked songs first, then what was played lately (as its album, if there is one), then playlists and new songs. */
internal fun quicks(c: CloudState, albums: List<Group>): List<Quick> {
    val out = LinkedHashMap<String, Quick>()
    fun song(s: Song) = Quick("s${s.id}", s.title, s.cover, listOf(s), s.id) { if (Deck.state.value.song == s.id) Nav.now = true else Deck.play(c.songs, s.id, "Home") }
    fun album(a: Group) = Quick("a${a.name}", a.name, a.songs.firstNotNullOfOrNull { it.cover }, a.songs) { Nav.go(View.Album(a.name)) }
    val byName = albums.associateBy { it.name }
    if (c.liked.isNotEmpty()) out["liked"] = Quick("liked", "Liked songs", null, emptyList(), liked = true) { Nav.go(View.Liked) }
    for (p in c.plays) {
        if (out.size >= 6) break
        val s = c.song[p.song] ?: continue
        val q = byName[s.album]?.takeIf { it.songs.size > 2 }?.let { album(it) } ?: song(s)
        out.getOrPut(q.key) { q }
    }
    for (l in c.lists.take(2)) { val s = l.all(c); out["l${l.id}"] = Quick("l${l.id}", l.name, l.cover ?: s.firstNotNullOfOrNull { it.cover }, s) { Nav.go(View.Tape(l.id)) } }
    for (s in c.songs) { if (out.size >= 8) break; out.getOrPut("s${s.id}") { song(s) } }
    return out.values.take(out.size.coerceAtMost(8) / 2 * 2)
}

@Composable private fun QuickTile(q: Quick, m: Modifier) {
    val d by Deck.state.collectAsStateWithLifecycle()
    val on = if (q.song != null) d.song == q.song else d.from == q.title
    Row(m.height(56.dp).clip(RoundedCornerShape(6.dp)).background(Card2).clickable(onClick = q.open), verticalAlignment = Alignment.CenterVertically) {
        if (q.liked) Box(Modifier.size(56.dp).background(Liked), Alignment.Center) { Icon(Icons.Rounded.Favorite, null, Modifier.size(24.dp), Color.White) }
        else Cover(q.cover, Modifier.size(56.dp), shape = RoundedCornerShape(0.dp))
        Name(q.title, Modifier.weight(1f).padding(horizontal = 8.dp), if (on) Hot else Paper, 13.sp, 2)
        if (on) Box(Modifier.padding(end = 8.dp)) { Bars(d.on) }
    }
}

/** Each mix gets its own color band. */
private val BANDS = listOf(Color(0xFFFF7A59), Color(0xFF7DB4FF), Color(0xFF7FD6A4), Color(0xFFFFC15E), Color(0xFFC79BFF), Color(0xFFFF8FB1))
@Composable private fun MixTile(m: Mix, i: Int) = Column(Wide.clip(RoundedCornerShape(6.dp)).clickable { Nav.go(View.Made(m.id)) }.padding(bottom = 6.dp), Arrangement.spacedBy(2.dp)) {
    val band = BANDS[i % BANDS.size]
    Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(6.dp))) {
        Mosaic(m.songs, Modifier.fillMaxSize(), big = true)
        Canvas(Modifier.fillMaxSize()) { drawRect(Brush.verticalGradient(0.45f to Color.Transparent, 1f to Color(0xD9000000))); drawRect(band, androidx.compose.ui.geometry.Offset(0f, size.height - 5.dp.toPx())) }
        Box(Modifier.align(Alignment.TopStart).padding(8.dp)) { Mark(26.dp) }
        Title(m.name, Modifier.align(Alignment.BottomStart).padding(start = 10.dp, end = 8.dp, bottom = 11.dp), 17.sp, 2, Color.White)
    }
    Small(m.sub, Modifier.padding(top = 7.dp), size = 12.5.sp, lines = 2)
}

@Composable private fun Special2(name: String, sub: String, face: String, go: () -> Unit) = Column(Wide.clip(RoundedCornerShape(6.dp)).clickable(onClick = go).padding(bottom = 6.dp), Arrangement.spacedBy(2.dp)) {
    Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(6.dp)).background(Brush.linearGradient(listOf(Hot.copy(alpha = 0.55f), Color(0xFF3B2A52)))), Alignment.Center) { Text(face, color = Color.White, fontSize = 23.sp, fontFamily = Symbols, maxLines = 1, softWrap = false) }
    Name(name, Modifier.padding(top = 7.dp), size = 14.sp); Small(sub, size = 12.5.sp)
}
@Composable private fun Live(onClick: () -> Unit, icon: @Composable () -> Unit, text: String) = Row(Modifier.clip(CircleShape).background(Color(0xB3000000)).clickable(onClick = onClick).padding(14.dp, 9.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { icon(); Small(text, color = Paper, size = 14.sp) }

@Composable fun Home() {
    val c by Cloud.state.collectAsStateWithLifecycle()
    val d by Deck.state.collectAsStateWithLifecycle()
    val artists = artists(c)
    val albums = albums(c)
    val recent = remember(c.plays, c.song) { c.plays.asSequence().map { it.song }.distinct().mapNotNull { c.song[it] }.take(14).toList() }
    val repeat = remember(c.plays, c.song) { often(c) }
    val quick = remember(c.songs, c.plays, c.liked, c.lists, albums) { quicks(c, albums) }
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
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp, top = 10.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) { Hello(Modifier.weight(1f)); Tap(Icons.Rounded.Settings, "Settings") { Nav.go(View.Settings) } }
        }
        item("two") { ForTwo() }
        if (c.songs.isEmpty()) {
            item { if (c.loaded) Empty("Your cloud is empty", "Add songs from this phone. They're then on every device where you're signed in.") { Pill("Add songs", main = true) { Nav.go(View.Add) } } else Small("Getting your music\u2026", Modifier.padding(20.dp)) }
            return@LazyColumn
        }
        items(sent, { "n" + it.id }) { NoteCard(it, c, true) }
        if (other != null || friends.isNotEmpty()) item("live") {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(16.dp, 0.dp, 16.dp, 12.dp), Arrangement.spacedBy(10.dp)) {
                if (other != null) Live({ Deck.takeOver(other) }, { Icon(Icons.Rounded.PlayArrow, null, Modifier.size(18.dp), Hot) }, "Continue ${c.song[other.song]?.title}, from ${other.device}")
                friends.forEach { f -> Live({ together(f) }, { Person(f, 24.dp) }, "${f.name} is listening to ${c.song[f.now!!.song]?.title}") }
            }
        }
        item("quick") {
            Column(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp)) {
                quick.chunked(2).forEach { two -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { two.forEach { QuickTile(it, Modifier.weight(1f)) }; if (two.size == 1) Spacer(Modifier.weight(1f)) } }
            }
        }
        if (made != null) shelf("Made for you") {
            // (No keys: the row should start at its first one, also when more come in.)
            items(made.size) { i -> MixTile(made[i], i) }
            items(others.take(4)) { m -> Column(Wide.clip(RoundedCornerShape(6.dp)).clickable { Nav.go(View.Blend(m.id)) }.padding(bottom = 6.dp), Arrangement.spacedBy(2.dp)) { Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(6.dp)).background(Brush.linearGradient(listOf(Color.hsl((c.me?.hue ?: 0).toFloat(), 0.45f, 0.36f), Color.hsl(m.hue.toFloat(), 0.45f, 0.24f)))), Alignment.Center) { Faces2(listOfNotNull(c.me, m), 66) }; Name("You + ${m.name.substringBefore(' ')}", Modifier.padding(top = 7.dp), size = 14.sp); Small("Blend", size = 12.5.sp) } }
            item { Special2("Guess the song", "Ten songs, a few seconds", "(\u2310\u25a0_\u25a0)") { Nav.go(View.Guess) } }
            if (c.plays.isNotEmpty()) item { Special2("Your stats", "Goal, streak, badges", "\u250c(^-^)\u2518") { Nav.go(View.Stats) } }
        }
        if ((month == 11 || month == 0) && c.plays.isNotEmpty()) item("wrap") {
            val y = cal.get(Calendar.YEAR) - if (month == 0) 1 else 0
            Column(Modifier.padding(16.dp, 24.dp, 16.dp, 0.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Brush.linearGradient(listOf(Hot, Color(0xFFFFC15E), Mint))).clickable { Nav.go(View.Wrapped(y)) }.padding(20.dp, 18.dp)) { Title("Your $y Wrapped", size = 24.sp, color = OnHot); Small("See what you played this year", color = OnHot) }
        }
        if (recent.size > 2) shelf("Recently played") { items(recent, { it.id }) { s -> Tile(s.title, s.artist, listOf(s), Modifier.width(112.dp)) { Deck.play(recent, s.id, "Recently played") } } }
        if (repeat.size > 3) shelf("On repeat", { Nav.go(View.Often) }) { items(repeat.take(12)) { s -> Tile(s.title, s.artist, listOf(s), Wide) { Deck.play(repeat, s.id, "On repeat") } } }
        if (c.lists.isNotEmpty()) shelf("Your playlists", { Nav.libraryTab = "lists"; Nav.go(View.Library) }) {
            if (c.liked.isNotEmpty()) item { Tile("Liked songs", many(c.songs.count { it.id in c.liked }, "song"), emptyList(), Wide, liked = true) { Nav.go(View.Liked) } }
            items(c.lists.take(12), { it.id }) { ListTile(it, c) }
        }
        shelf("New in your cloud", { Nav.libraryTab = "songs"; Nav.go(View.Library) }) { items(c.songs.take(14), { it.id }) { s -> Tile(s.title, s.artist, listOf(s), Wide) { Deck.play(c.songs, s.id, "All songs") } } }
        if (albums.size > 1) shelf("Albums", { Nav.libraryTab = "albums"; Nav.go(View.Library) }) { items(albums.sortedByDescending { a -> a.songs.maxOf { it.at } }.take(12), { it.name }) { AlbumTile(it) } }
        if (artists.size > 1) shelf("Artists", { Nav.libraryTab = "artists"; Nav.go(View.Library) }) { items(artists.sortedByDescending { it.songs.size }.take(12), { it.name }) { ArtistTile(it) } }
    }
}
