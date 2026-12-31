package com.nortch.music.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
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
import com.nortch.music.words.hearty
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

/** A tall card: a picture that melts into the card's own color, with the words on it. */
@Composable private fun Tall(name: String, sub: String, color: Color, go: () -> Unit, picture: @Composable () -> Unit) = Box(Modifier.width(196.dp).height(268.dp).clip(RoundedCornerShape(16.dp)).background(color).clickable(onClick = go)) {
    Box(Modifier.fillMaxWidth().aspectRatio(1f), Alignment.Center) { picture(); Canvas(Modifier.matchParentSize()) { drawRect(ramp(color, 0.5f, 1f, 0f, 1f)) } }
    Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(14.dp, 0.dp, 12.dp, 14.dp), Arrangement.spacedBy(3.dp)) { Title(name, size = 20.sp, lines = 2, color = Color.White); Small(sub, color = Color(0xC7FFFFFF), size = 12.5.sp, lines = 2) }
}
@Composable private fun MixCard(m: Mix) {
    // The color of what's at the bottom of the picture.
    val own = remember(m) { m.songs.distinctBy { it.cover }.filter { it.cover != null }.let { l -> deep((if (l.size > 3) l[2] else l.firstOrNull() ?: m.songs[0]).color, 0.09f) } }
    val color = toned(own, 0.45f)
    Tall(m.name, m.sub, color, { Nav.go(View.Made(m.id)) }) { Mosaic(m.songs, Modifier.fillMaxSize(), RoundedCornerShape(0.dp), true); Box(Modifier.fillMaxSize().padding(12.dp), Alignment.TopEnd) { Mark(28.dp) } }
}
@Composable private fun FaceCard(name: String, sub: String, face: String, a: Color, b: Color, go: () -> Unit) = Tall(name, sub, b, go) { Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(a, b)))); Text(face, color = Color.White, fontSize = 30.sp, fontFamily = Symbols, maxLines = 1, softWrap = false) }

/** Songs to start with, four under each other, more to the side. */
@Composable private fun Picks(all: List<Song>) {
    val d by Deck.state.collectAsStateWithLifecycle()
    val saved by Files.saved.collectAsStateWithLifecycle()
    Column(Modifier.padding(top = 26.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Title("Quick picks", Modifier.weight(1f), 21.sp, 1)
            Row(Modifier.clip(CircleShape).background(Card2).clickable { Deck.play(all, null, "Quick picks") }.padding(start = 10.dp, end = 14.dp, top = 7.dp, bottom = 7.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) { Icon(Icons.Rounded.PlayArrow, null, Modifier.size(18.dp), Paper); Name("Play all", size = 13.sp) }
        }
        BoxWithConstraints(Modifier.padding(top = 8.dp)) {
            val wide = (maxWidth - 44.dp).coerceAtMost(340.dp)
            val at = rememberLazyListState()
            // (Each step is a whole column of songs.)
            LazyRow(Modifier.fillMaxWidth(), at, flingBehavior = rememberSnapFlingBehavior(at, SnapPosition.Start)) {
                items(all.chunked(4)) { four -> Column(Modifier.width(wide)) { four.forEach { s -> SongRow(s, d.song == s.id, d.on, saved[s.id]) { if (d.song == s.id) Nav.now = true else Deck.play(all, s.id, "Quick picks") } } } }
            }
        }
    }
}
@Composable private fun Live(onClick: () -> Unit, icon: @Composable () -> Unit, text: String) = Row(Modifier.clip(CircleShape).background(Color(0xB3000000)).clickable(onClick = onClick).padding(14.dp, 9.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { icon(); Small(text, color = Paper, size = 14.sp) }

/** The first time someone is here: the songs that are already waiting for them. */
@Composable private fun Welcome(c: CloudState, from: com.nortch.music.cloud.Member?, n: Int) {
    val some = remember(c.songs) { c.songs.distinctBy { it.cover }.filter { it.cover != null }.take(5) }
    val color = toned(deep(some.firstOrNull()?.color ?: 0xFFB5432F.toInt(), 0.16f), 0.9f)
    var spot by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    Column(Modifier.padding(16.dp, 4.dp, 16.dp, 18.dp).fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Brush.linearGradient(listOf(theme.top ?: Hot.copy(alpha = 0.85f), color))).padding(18.dp), Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy((-14).dp)) { some.forEach { Cover(it.cover, Modifier.size(58.dp), shape = RoundedCornerShape(12.dp)) } }
        Title(if (from != null && n > 0) "${from.name.substringBefore(' ')} put ${many(n, "song")} here for you" else "${many(c.songs.size, "song")} are waiting for you", size = 24.sp, color = Color.White)
        Small("Press play. Likes, playlists and your own mixes start from here.", color = Color(0xD9FFFFFF), size = 14.sp, lines = 2)
        Row(Modifier.padding(top = 4.dp).positioned { spot = it }.clip(CircleShape).background(Color.White).clickable { hearts(spot, 12); Deck.play(c.songs.shuffled(), null, "Everything") }.padding(16.dp, 11.dp, 20.dp, 11.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) { Icon(Icons.Rounded.PlayArrow, null, Modifier.size(22.dp), Color(0xFF1A1016)); Name("Play them", color = Color(0xFF1A1016)) }
    }
}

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
    // (Not after every song: a list that changes while you look at it is no help.)
    val picks = remember(c.songs, c.liked, now / (3 * 3_600_000L)) { com.nortch.music.words.picks(c.songs, c.song, c.plays, c.liked) }
    val sent = c.notes.filter { it.to == c.me?.id && !it.seen && it.song in c.song && !hearty(it.text) }.take(3)
    // What the others brought, and for someone new: everything.
    val theirs = remember(c.songs, c.me?.id) { c.songs.filter { it.by.isNotEmpty() && it.by != c.me?.id && now - it.at < 30 * 86_400_000L } }
    val from = remember(theirs, c.members) { theirs.groupingBy { it.by }.eachCount().maxByOrNull { it.value }?.key?.let { id -> c.members.firstOrNull { it.id == id } } }
    val others = c.members.filter { it.id != c.me?.id }
    val cal = remember { Calendar.getInstance() }
    val month = cal.get(Calendar.MONTH)
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(bottom = Below)) {
        item("top") {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp, top = 10.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) { Hello(Modifier.weight(1f)); Tap(Icons.Rounded.History, "Recents") { Nav.go(View.Recent) }; Tap(Icons.Rounded.Settings, "Settings") { Nav.go(View.Settings) } }
        }
        item("two") { ForTwo() }
        item("wishes") { WishCard() }
        if (c.songs.isEmpty()) {
            item { if (c.loaded) Empty("Your cloud is empty", "Add songs from this phone. They're then on every device where you're signed in.") { Pill("Add songs", main = true) { Nav.go(View.Add) } } else Small("Getting your music\u2026", Modifier.padding(20.dp)) }
            return@LazyColumn
        }
        items(sent, { "n" + it.id }) { NoteCard(it, c, true) }
        if (friends.isNotEmpty()) item("friends") {
            if (friends.size == 1) LiveCard(friends[0], c, Modifier.padding(16.dp, 0.dp, 16.dp, 12.dp).fillMaxWidth())
            else LazyRow(contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) { items(friends, { it.id }) { LiveCard(it, c, Modifier.width(300.dp)) } }
        }
        if (c.plays.isEmpty() && c.songs.size > 7) item("first") { Welcome(c, from, theirs.size) }
        if (other != null) item("live") {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(16.dp, 0.dp, 16.dp, 12.dp), Arrangement.spacedBy(10.dp)) {
                if (other != null) Live({ Deck.takeOver(other) }, { Icon(Icons.Rounded.PlayArrow, null, Modifier.size(18.dp), Hot) }, "Continue ${c.song[other.song]?.title}, from ${other.device}")
            }
        }
        item("quick") {
            Column(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp)) {
                quick.chunked(2).forEach { two -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { two.forEach { QuickTile(it, Modifier.weight(1f)) }; if (two.size == 1) Spacer(Modifier.weight(1f)) } }
            }
        }
        if (theirs.size > 2) shelf("New from ${from?.name?.substringBefore(' ') ?: "your friends"}", { Nav.recentTab = "added"; Nav.go(View.Recent) }) { items(theirs.take(16), { it.id }) { s -> Tile(s.title, s.artist, listOf(s), Wide) { Deck.play(theirs, s.id, "New songs") } } }
        if (made != null) shelf("Made for you") {
            // (No keys: the row should start at its first one, also when more come in.)
            items(made.size) { i -> MixCard(made[i]) }
            items(others.take(4)) { m -> val b = Color.hsl(m.hue.toFloat(), 0.45f, 0.2f); Tall("You + ${m.name.substringBefore(' ')}", "What you both like, in one list", b, { Nav.go(View.Blend(m.id)) }) { Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color.hsl((c.me?.hue ?: 0).toFloat(), 0.5f, 0.42f), b)))); Faces2(listOfNotNull(c.me, m), 78) } }
            item { FaceCard("Guess the song", "Ten songs, a few seconds each", "(\u2310\u25a0_\u25a0)", Color(0xFFB4552F), Color(0xFF3B1B2B)) { Nav.go(View.Guess) } }
            if (c.plays.isNotEmpty()) item { FaceCard("Your stats", "Goal, streak and badges", "\u250c(^-^)\u2518", Color(0xFF2F7F86), Color(0xFF14283C)) { Nav.go(View.Stats) } }
        }
        if (picks.size > 7) item("picks") { Picks(picks) }
        if ((month == 11 || month == 0) && c.plays.isNotEmpty()) item("wrap") {
            val y = cal.get(Calendar.YEAR) - if (month == 0) 1 else 0
            Column(Modifier.padding(16.dp, 24.dp, 16.dp, 0.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Brush.linearGradient(listOf(Hot, Color(0xFFFFC15E), Mint))).clickable { Nav.go(View.Wrapped(y)) }.padding(20.dp, 18.dp)) { Title("Your $y Wrapped", size = 24.sp, color = OnHot); Small("See what you played this year", color = OnHot) }
        }
        if (recent.size > 2) shelf("Recently played", { Nav.recentTab = "played"; Nav.go(View.Recent) }) { items(recent, { it.id }) { s -> Tile(s.title, s.artist, listOf(s), Modifier.width(112.dp)) { Deck.play(recent, s.id, "Recently played") } } }
        if (repeat.size > 3) shelf("On repeat", { Nav.go(View.Often) }) { items(repeat.take(12)) { s -> Tile(s.title, s.artist, listOf(s), Wide) { Deck.play(repeat, s.id, "On repeat") } } }
        if (c.lists.isNotEmpty()) shelf("Your playlists", { Nav.libraryTab = "lists"; Nav.go(View.Library) }) {
            if (c.liked.isNotEmpty()) item { Tile("Liked songs", many(c.songs.count { it.id in c.liked }, "song"), emptyList(), Wide, liked = true) { Nav.go(View.Liked) } }
            items(c.lists.take(12), { it.id }) { ListTile(it, c) }
        }
        if (theirs.size < c.songs.size) shelf("New in your cloud", { Nav.recentTab = "added"; Nav.go(View.Recent) }) { items(c.songs.take(14), { it.id }) { s -> Tile(s.title, s.artist, listOf(s), Wide) { Deck.play(c.songs, s.id, "All songs") } } }
        // (An album of one song is that song.)
        val whole = albums.filter { it.songs.size > 1 }
        if (whole.size > 1) shelf("Albums", { Nav.libraryTab = "albums"; Nav.go(View.Library) }) { items(whole.sortedByDescending { a -> a.songs.maxOf { it.at } }.take(12), { it.name }) { AlbumTile(it) } }
        if (artists.size > 1) shelf("Artists", { Nav.libraryTab = "artists"; Nav.go(View.Library) }) { items(artists.sortedByDescending { it.songs.size }.take(12), { it.name }) { ArtistTile(it) } }
    }
}
