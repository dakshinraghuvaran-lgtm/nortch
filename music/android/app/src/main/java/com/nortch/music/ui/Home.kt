package com.nortch.music.ui

import com.nortch.music.cloud.known
import com.nortch.music.cloud.keeper
import com.nortch.music.cloud.mayAdd
import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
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
import com.nortch.music.cloud.Known
import com.nortch.music.cloud.Cloud
import com.nortch.music.cloud.CloudState
import com.nortch.music.cloud.Song
import com.nortch.music.play.Deck
import com.nortch.music.words.Mix
import com.nortch.music.words.hearty
import com.nortch.music.words.many

/** A tile at the top of Home: somewhere to jump back into. [song] is set when it's a single song. */
internal class Quick(val key: String, val title: String, val cover: String?, val songs: List<Song>, val song: String? = null, val liked: Boolean = false, val open: () -> Unit)

/** Liked songs first, then what was played lately (as its album, if there is one), then playlists and new songs. */
internal fun quicks(c: Known, albums: List<Group>): List<Quick> {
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
    val d = Tune
    val on = if (q.song != null) d.song == q.song else d.from == q.title
    Row(m.height(56.dp).clip(RoundedCornerShape(6.dp)).background(Card2).clickable(onClick = q.open), verticalAlignment = Alignment.CenterVertically) {
        if (q.liked) Box(Modifier.size(56.dp).background(Liked), Alignment.Center) { Icon(Icons.Rounded.Favorite, null, Modifier.size(24.dp), Color.White) }
        else Cover(q.cover, Modifier.size(56.dp), shape = RoundedCornerShape(0.dp), name = q.title)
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
    Tall(m.name, m.sub, color, { Nav.go(View.Made(m.id)) }) { Mosaic(m.songs, Modifier.fillMaxSize(), RoundedCornerShape(0.dp), true, m.name); Box(Modifier.fillMaxSize().padding(12.dp), Alignment.TopEnd) { Mark(30.dp) } }
}
@Composable private fun FaceCard(name: String, sub: String, face: String, a: Color, b: Color, go: () -> Unit) = Tall(name, sub, b, go) { Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(a, b)))); Text(face, color = Color.White, fontSize = 30.sp, fontFamily = Symbols, maxLines = 1, softWrap = false) }

/** Songs to start with, four under each other, more to the side. */
@Composable private fun Picks(all: List<Song>) {
    Column(Modifier.padding(top = 26.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Title("Quick picks", Modifier.weight(1f), 21.sp, 1)
            Row(Modifier.clip(CircleShape).background(Card2).clickable { Deck.play(all, null, "Quick picks") }.padding(start = 10.dp, end = 14.dp, top = 7.dp, bottom = 7.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) { Icon(Icons.Rounded.PlayArrow, null, Modifier.size(18.dp), Paper); Name("Play all", size = 13.sp) }
        }
        BoxWithConstraints(Modifier.padding(top = 8.dp)) {
            val wide = (maxWidth - 44.dp).coerceAtMost(340.dp)
            val at = rememberLazyListState()
            // (Each step is a whole column of songs.)
            val four = remember(all) { all.chunked(4) }
            LazyRow(Modifier.fillMaxWidth(), at, flingBehavior = rememberSnapFlingBehavior(at, SnapPosition.Start)) {
                items(four) { l -> Column(Modifier.width(wide)) { l.forEach { s -> SongRow(s) { if (Tune.song == s.id) Nav.now = true else Deck.play(all, s.id, "Quick picks") } } } }
            }
        }
    }
}
@Composable private fun Live(onClick: () -> Unit, icon: @Composable () -> Unit, text: String) = Row(Modifier.clip(CircleShape).background(Color(0xB3000000)).clickable(onClick = onClick).padding(14.dp, 9.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { icon(); Small(text, color = Paper, size = 14.sp) }

/** Friends who are listening right now. (On its own: they change every few seconds, the page doesn't.) */
@Composable private fun LiveNow() {
    val c = Here
    val online by Cloud.online.collectAsStateWithLifecycle()
    val now = maxOf(Clock.now, System.currentTimeMillis())
    val friends = if (!online) emptyList() else c.members.filter { it.id != c.me?.id && it.now?.on == true && now - it.now.at < 100_000 && it.now.song in c.song }
    if (friends.size == 1) LiveCard(friends[0].copy(now = null, said = null, asks = null), friends[0].now!!.song, Modifier.padding(16.dp, 0.dp, 16.dp, 12.dp).fillMaxWidth())
    else if (friends.isNotEmpty()) LazyRow(contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) { items(friends, { it.id }) { LiveCard(it.copy(now = null, said = null, asks = null), it.now!!.song, Modifier.width(300.dp)) } }
}
/** What was playing on another device of mine. */
@Composable private fun Elsewhere() {
    val c = Here
    val now = maxOf(Clock.now, System.currentTimeMillis())
    val other = c.left?.takeIf { it.device != Prefs.device.value && now - it.at < 12 * 3_600_000 && it.song in c.song && Tune.song != it.song } ?: return
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(16.dp, 0.dp, 16.dp, 12.dp), Arrangement.spacedBy(10.dp)) {
        Live({ Deck.takeOver(other) }, { Icon(Icons.Rounded.PlayArrow, null, Modifier.size(18.dp), Hot) }, "Continue ${c.song[other.song]?.title}, from ${other.device}")
    }
}

/** The first time someone is here: the songs that are already waiting for them. */
@Composable private fun Welcome(c: Known, from: String?, n: Int) {
    val some = remember(c.shared) { c.shared.distinctBy { it.cover }.filter { it.cover != null }.take(5) }
    val color = toned(deep(some.firstOrNull()?.color ?: 0xFFB5432F.toInt(), 0.16f), 0.9f)
    val spot = remember { Spot() }
    Column(Modifier.padding(16.dp, 4.dp, 16.dp, 18.dp).fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Brush.linearGradient(listOf(theme.top ?: Hot.copy(alpha = 0.85f), color))).padding(18.dp), Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy((-14).dp)) { some.forEach { Cover(it, Modifier.size(58.dp), shape = RoundedCornerShape(12.dp)) } }
        Title(if (from != null && n > 0) "$from put ${many(n, "song")} here for you" else "${many(c.shared.size, "song")} are waiting for you", size = 24.sp, color = Color.White)
        Small("Press play. Likes, playlists and your own mixes start from here.", color = Color(0xD9FFFFFF), size = 14.sp, lines = 2)
        Row(Modifier.padding(top = 4.dp).spot(spot).clip(CircleShape).background(Color.White).clickable { hearts(spot.middle, 12); Deck.play(c.shared.shuffled(), null, "Everything") }.padding(16.dp, 11.dp, 20.dp, 11.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) { Icon(Icons.Rounded.PlayArrow, null, Modifier.size(22.dp), Color(0xFF1A1016)); Name("Play them", color = Color(0xFF1A1016)) }
    }
}

/** The year in music. A new one starts from nothing, and counts what's played. */
@Composable private fun YearCard(m: Modifier) {
    val c = Here
    val y = Clock.year
    val fresh = Clock.month == 0
    val ms = remember(c.plays, y) { val from = java.util.GregorianCalendar(y, 0, 1).timeInMillis; c.plays.sumOf { if (it.at >= from) it.ms else 0L } }
    Row(m.padding(horizontal = 16.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Brush.linearGradient(if (theme.top == null) listOf(Hot, Color(0xFFFFC15E), Mint) else listOf(Color.White, Hot))).clickable { Nav.go(View.Wrapped(y)) }.padding(18.dp, 14.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        Title("$y", size = 42.sp, color = OnHot)
        Column(Modifier.weight(1f)) {
            Name(if (fresh) "A fresh year" else "Your year in music", color = OnHot, size = 17.sp)
            Small(if (!fresh) "See what you played" else if (ms < 60_000) "Starts at zero. Play the first song." else "${com.nortch.music.words.minutes(ms)} ${if (ms < 120_000) "minute" else "minutes"} so far", color = OnHot, size = 14.sp, lines = 2)
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(24.dp), OnHot)
    }
}

/** What the first page shows, worked out beside the screen. [part]: which part of the day it is. */
internal class First(c: CloudState, old: First?, private val part: Int, now: Long = System.currentTimeMillis()) {
    val songs = c.songs
    private val groups = Groups.of(c.songs)
    val recent = c.plays.asSequence().map { it.song }.distinct().mapNotNull { c.song[it] }.take(14).toList()
    val repeat = often(c)
    val quick = quicks(c, groups.albums).chunked(2)
    // (Not after every song: a list that changes while you look at it is no help.)
    val picks: List<Song> = old?.takeIf { it.songs === songs && it.part == part }?.picks ?: com.nortch.music.words.picks(c.known(), c.song, c.plays, c.liked)
    /** What the others brought, and for someone new: everything. */
    val theirs = c.shared.filter { it.by.isNotEmpty() && it.by != c.me?.id && now - it.at < 30 * 86_400_000L }
    val from = theirs.groupingBy { it.by }.eachCount().maxByOrNull { it.value }?.key?.let { id -> c.members.firstOrNull { it.id == id }?.name?.substringBefore(' ') }
    /** What only this phone has. */
    val near = c.songs.filter { it.here.isNotEmpty() }
    // (An album of one song is that song.)
    val albums = groups.albums.filter { it.songs.size > 1 }.let { all -> if (all.size > 1) all.sortedByDescending { a -> a.songs.maxOf { it.at } }.take(12) else emptyList() }
    val artists = groups.artists.let { all -> if (all.size > 1) all.sortedByDescending { it.songs.size }.take(12) else emptyList() }
    companion object {
        /** The very first one, made while the app opened. */
        @Volatile var ready: First? = null
        fun of(c: CloudState, old: First?, part: Int) = ready?.takeIf { old == null && it.songs === c.songs && it.part == part } ?: First(c, old, part)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable fun Home() {
    val c = Here
    val part = Clock.day * 8 + Clock.hour / 3
    val f = aside<First>(c.songs, c.plays, c.lists, c.people, c.liked.isEmpty(), part) { First.of(Cloud.now, it, part) }
    val made = made(c)
    val theirs = f.theirs
    val sent = remember(c.notes, c.song, c.me?.id) { c.notes.filter { it.to == c.me?.id && !it.seen && it.song in c.song && !hearty(it.text) }.take(3) }
    val others = remember(c.people, c.me?.id) { c.people.filter { it.id != c.me?.id } }
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), ahead(1f, 1f), contentPadding = PaddingValues(bottom = Below)) {
        item("top") {
            val g = c.gift
            if (g != null) Hers(g) else Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp, top = 10.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) { Hello(Modifier.weight(1f)); Tap(Icons.Rounded.History, "Recents") { Nav.go(View.Recent) }; Tap(Icons.Rounded.Settings, "Settings") { Nav.go(View.Settings) } }
        }
        if (c.gift == null) item("dances") { Dances() }
        item("jar") { c.gift?.let { JarCard(it) } }
        item("chats") { Chats() }
        item("two") { ForTwo() }
        item("wishes") { WishCard() }
        item("came") { Came() }
        if (c.songs.isEmpty()) {
            item {
                if (!c.loaded) Small("Getting your music\u2026", Modifier.padding(20.dp))
                else if (mayAdd(c)) Empty("Your cloud is empty", "Add songs from this phone. Everyone in the app hears them then.") { Pill("Add songs", main = true) { Nav.go(View.Add) } }
                else Empty("No songs yet", "${keeper(c)?.name?.substringBefore(' ')} brings them. They show up here by themselves.") { Pill("Ask for a song", main = true) { Nav.go(View.Add) } }
            }
            return@LazyColumn
        }
        items(sent, { "n" + it.id }) { NoteCard(it, c, true) }
        item("friends") { LiveNow() }
        if (c.plays.isEmpty() && c.shared.size > 7) item("first") { Welcome(c, f.from, theirs.size) }
        item("live") { Elsewhere() }
        item("quick") {
            Column(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp)) {
                f.quick.forEach { two -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { two.forEach { QuickTile(it, Modifier.weight(1f)) }; if (two.size == 1) Spacer(Modifier.weight(1f)) } }
            }
        }
        // (The whole of January it's up here: a year that begins.)
        if (Clock.month == 0) item("year") { YearCard(Modifier.padding(top = 18.dp)) }
        if (theirs.size > 2) shelf("New from ${f.from ?: "your friends"}", { Nav.recentTab = "added"; Nav.go(View.Recent) }) { items(theirs.take(16), { it.id }) { s -> Tile(s.title, s.artist, listOf(s), Wide) { Deck.play(theirs, s.id, "New songs") } } }
        if (made != null) shelf("Made for you") {
            // (No keys: the row should start at its first one, also when more come in.)
            items(made.size) { i -> MixCard(made[i]) }
            items(others.take(4)) { m -> val b = Color.hsl(m.hue.toFloat(), 0.45f, 0.2f); Tall("You + ${m.name.substringBefore(' ')}", "What you both like, in one list", b, { Nav.go(View.Blend(m.id)) }) { Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color.hsl((c.me?.hue ?: 0).toFloat(), 0.5f, 0.42f), b)))); Faces2(listOfNotNull(c.me, m), 78) } }
            item { FaceCard("Guess the song", "Ten songs, a few seconds each", "(\u2310\u25a0_\u25a0)", Color(0xFFB4552F), Color(0xFF3B1B2B)) { Nav.go(View.Guess) } }
            if (c.plays.isNotEmpty()) item { FaceCard("Your stats", "Goal, streak and badges", "\u250c(^-^)\u2518", Color(0xFF2F7F86), Color(0xFF14283C)) { Nav.go(View.Stats) } }
        }
        if (f.picks.size > 7) item("picks") { Picks(f.picks) }
        if (Clock.month == 11 && c.plays.isNotEmpty()) item("wrap") { YearCard(Modifier.padding(top = 24.dp)) }
        val recent = f.recent
        val repeat = f.repeat
        if (recent.size > 2) shelf("Recently played", { Nav.recentTab = "played"; Nav.go(View.Recent) }) { items(recent, { it.id }) { s -> Tile(s.title, s.artist, listOf(s), Modifier.width(112.dp)) { Deck.play(recent, s.id, "Recently played") } } }
        if (repeat.size > 3) shelf("On repeat", { Nav.go(View.Often) }) { items(repeat.take(12)) { s -> Tile(s.title, s.artist, listOf(s), Wide) { Deck.play(repeat, s.id, "On repeat") } } }
        if (c.lists.isNotEmpty()) shelf("Your playlists", { Nav.libraryTab = "lists"; Nav.go(View.Library) }) {
            if (c.liked.isNotEmpty()) item { LikedTile() }
            items(c.lists.take(12), { it.id }) { ListTile(it, c) }
        }
        if (theirs.size < c.shared.size) shelf("New in your cloud", { Nav.recentTab = "added"; Nav.go(View.Recent) }) { items(c.shared.take(14), { it.id }) { s -> Tile(s.title, s.artist, listOf(s), Wide) { Deck.play(c.shared, s.id, "New in your cloud") } } }
        if (f.near.size > 2) shelf("On this phone", { Nav.go(View.Phone) }) { items(f.near.take(14), { it.id }) { s -> Tile(s.title, s.artist, listOf(s), Wide) { Deck.play(f.near, s.id, "On this phone") } } }
        if (f.albums.isNotEmpty()) shelf("Albums", { Nav.libraryTab = "albums"; Nav.go(View.Library) }) { items(f.albums, { it.name }) { AlbumTile(it) } }
        if (f.artists.isNotEmpty()) shelf("Artists", { Nav.libraryTab = "artists"; Nav.go(View.Library) }) { items(f.artists, { it.name }) { ArtistTile(it) } }
    }
}
@Composable private fun LikedTile() { val n = remember(Here.liked, Here.songs) { Here.songs.count { it.id in Here.liked } }; Tile("Liked songs", many(n, "song"), emptyList(), Wide, liked = true) { Nav.go(View.Liked) } }
