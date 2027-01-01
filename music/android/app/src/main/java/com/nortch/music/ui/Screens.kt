package com.nortch.music.ui

import android.net.Uri
import androidx.compose.foundation.lazy.layout.LazyLayoutCacheWindow
import androidx.compose.foundation.lazy.LazyListPrefetchStrategy
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.material.icons.rounded.ChevronRight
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
import com.nortch.music.cloud.Known
import com.nortch.music.cloud.Cloud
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
import com.nortch.music.words.spellings
import com.nortch.music.words.who
import com.nortch.music.words.size
import com.nortch.music.work
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Room for the island and the bar at the bottom. */
val Below = 184.dp
internal val Liked get() = Brush.linearGradient(listOf(Hot, Color(0xFFB5315F)))

class Group(val name: String, val songs: List<Song>)
/** An artist's picture: from a song of their own, before one they only join. */
fun List<Song>.face(name: String) = (firstOrNull { s -> s.cover != null && singers(s.artist).firstOrNull()?.let(::who) == who(name) } ?: firstOrNull { it.cover != null })?.cover
internal fun group(songs: List<Song>, keys: (Song) -> List<String>): List<Group> {
    val m = LinkedHashMap<String, ArrayList<Song>>()
    for (s in songs) for (k in keys(s)) m.getOrPut(k) { ArrayList() } += s
    return m.map { Group(it.key, it.value) }.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
}
/** Albums and artists, worked out from the songs once and used on every page. (Got ready beside the screen's thread, see [Here].) */
class Groups(private val songs: List<Song>) {
    /** (One singer, however the songs spell the name.) */
    val artists by lazy { spellings(songs.map { it.artist }).let { names -> group(songs) { s -> singers(s.artist).map { names.getValue(who(it)) }.distinct() } } }
    val albums by lazy { group(songs) { if (it.album.isEmpty()) emptyList() else listOf(it.album) } }
    companion object {
        @Volatile private var last = Groups(emptyList())
        fun of(songs: List<Song>) = last.takeIf { it.songs === songs } ?: Groups(songs).also { last = it }
    }
}
fun artists(c: Known) = Groups.of(c.songs).artists
fun albums(c: Known) = Groups.of(c.songs).albums
private var madeFor: List<Any>? = null
private var madeNow = emptyList<Mix>()
/** The day's mixes (added up again only when songs change, after a few likes or plays, or on another day). */
@Composable fun made(c: Known): List<Mix>? {
    val key = listOf(System.identityHashCode(c.songs), c.liked.size / 5, Clock.day, c.plays.size / 5)
    val m by produceState(if (madeFor != null) madeNow else null, key) { if (madeFor != key) { madeNow = Cloud.now.let { withContext(Dispatchers.Default) { mixes(it.songs, it.song, it.plays, it.liked) } }; madeFor = key }; value = madeNow }
    return m
}
fun often(c: Known): List<Song> {
    val since = System.currentTimeMillis() - 30L * 86_400_000
    return c.plays.filter { p -> p.at > since && c.song[p.song]?.let { counts(p.ms, it.ms) } == true }.groupingBy { it.song }.eachCount().filter { it.value > 1 }.entries.sortedByDescending { it.value }.take(30).mapNotNull { c.song[it.key] }
}
internal fun byTrack(l: List<Song>) = l.sortedWith(compareBy<Song> { if (it.track > 0) it.track else 999 }.thenBy { it.title })

/* ---------------- pieces ---------------- */

@Composable internal fun Tile(title: String, sub: String, songs: List<Song>, m: Modifier = Modifier, shape: Shape = RoundedCornerShape(6.dp), liked: Boolean = false, own: String? = null, onClick: () -> Unit) =
    Column(m.clip(RoundedCornerShape(6.dp)).clickable(onClick = onClick).padding(bottom = 6.dp), Arrangement.spacedBy(2.dp)) {
        if (liked) Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(shape).background(Liked), Alignment.Center) { Icon(Icons.Rounded.Favorite, null, Modifier.fillMaxSize(0.36f), Color.White) }
        else if (own != null) Cover(own, Modifier.fillMaxWidth().aspectRatio(1f), true, shape)
        else if (shape == CircleShape) Cover(songs.face(title), Modifier.fillMaxWidth().aspectRatio(1f), true, shape) else Mosaic(songs, Modifier.fillMaxWidth().aspectRatio(1f), shape, true)
        Name(title, Modifier.padding(top = 7.dp), size = 14.sp)
        Small(sub, size = 12.5.sp, lines = 2)
    }
/** The first pages of a long list and the ones just left stay built, so a finger never waits for them. */
@OptIn(ExperimentalFoundationApi::class)
@Composable internal fun ahead(more: Float = 0.6f, less: Float = 0.4f) = rememberLazyListState(remember { LazyLayoutCacheWindow(more, less) })
internal val Wide = Modifier.width(146.dp)
@Composable internal fun AlbumTile(a: Group, m: Modifier = Wide) = Tile(a.name, remember(a) { a.songs.flatMap { singers(it.artist) }.distinct().take(2).joinToString(", ") }, a.songs, m) { Nav.go(View.Album(a.name)) }
@Composable internal fun ArtistTile(a: Group, m: Modifier = Wide) = Tile(a.name, many(a.songs.size, "song"), a.songs, m, CircleShape) { Nav.go(View.Artist(a.name)) }
@Composable internal fun ListTile(l: Playlist, c: Known, m: Modifier = Wide) = remember(l, c.song, if (l.rule != null) c.plays to c.liked else 0) { l.all(c) }.let { s -> Tile(l.name, many(s.size, "song") + (if (l.rule != null) ", fills itself" else "") + if (l.together) " · together" else "", s, m, own = l.cover) { Nav.go(View.Tape(l.id)) } }

@OptIn(ExperimentalFoundationApi::class)
internal fun LazyListScope.shelf(title: String, more: (() -> Unit)? = null, row: LazyListScope.() -> Unit) = item(title, "shelf") {
    Column(Modifier.padding(top = 26.dp)) {
        // (The whole title goes to all of them.)
        Row(Modifier.padding(start = 8.dp, end = 8.dp).clip(RoundedCornerShape(10.dp)).then(if (more != null) Modifier.clickable(onClickLabel = "Show all", onClick = more) else Modifier).padding(8.dp, 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Title(title, Modifier.weight(1f, false), 22.sp, 1)
            if (more != null) Icon(Icons.Rounded.ChevronRight, null, Modifier.size(26.dp), Soft)
        }
        // (Three of them are seen at once: that many are got ready before the row comes in.)
        LazyRow(state = rememberLazyListState(prefetchStrategy = remember { LazyListPrefetchStrategy(3) }), contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 0.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), content = row)
    }
}

/** Songs in a list, with what's playing and what's downloaded. */
internal fun LazyListScope.songs(all: List<Song>, from: String, list: Playlist? = null, numbers: Boolean = false) =
    itemsIndexed(all, key = { i, s -> if (list == null) s.id else "$i${s.id}" }, contentType = { _, _ -> 1 }) { i, s ->
        SongRow(s, list, if (numbers) i + 1 else 0) { if (Tune.song == s.id) Nav.now = true else Deck.play(all, s.id, from) }
    }

@Composable internal fun Buttons(all: List<Song>, from: String, more: @Composable () -> Unit = {}) {
    val d = Tune
    val saved = Here.saved
    val here = d.from == from && all.any { it.id == d.song }
    val asked = remember(all, saved) { all.isNotEmpty() && all.all { it.id in saved } }
    val kept = asked && all.all { saved.getValue(it.id) >= 1f }
    if (all.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(start = 6.dp, end = 16.dp, top = 2.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Tap(if (kept) Icons.Rounded.CheckCircle else if (asked) Icons.Rounded.Downloading else Icons.Rounded.Download, if (kept) "Downloaded" else if (asked) "Downloading" else "Download all", tint = if (asked) Mint else Soft, size = 26.dp) {
            if (!asked) Files.download(all) else Nav.open { Sure("Remove these downloads?", "The songs stay in your cloud.", "Remove") { Files.forget(all.map { it.id }) } }
        }
        more()
        Small(many(all.size, "song") + ", " + remember(all) { long(all.sumOf { it.ms }) }, Modifier.weight(1f).padding(horizontal = 8.dp))
        Tap(Icons.Rounded.Shuffle, "Shuffle", tint = if (d.shuffle) Hot else Soft, size = 28.dp, box = 50.dp) { if (here || d.song == null) { Deck.shuffle(!d.shuffle) } else { Deck.shuffle(true); Deck.play(all, null, from) } }
        Play(here && d.on, 54.dp, Modifier.padding(start = 6.dp)) { if (here) Deck.toggle() else Deck.play(all, null, from) }
    }
}

/* ---------------- add songs ---------------- */

private const val ROOM = 10_000_000_000L // Cloudflare R2, free

@Composable fun AddSongs() {
    val c = Here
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
    val c = Here
    val saved = Here.saved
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
                Small("Signed in as ${c.email}. In this cloud: " + c.people.joinToString(", ") { it.name + if (it.id == c.me?.id) " (you)" else "" } + ".", lines = 5)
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
                Go("Something special", "A pink app, greetings, a letter, special days and a hidden playlist for one person.") { Nav.go(View.Special(null)) }
                Go("Playlists from Spotify", "Bring their names, and find the songs in your cloud.") { Nav.go(View.Bring) }
                Go("Your ${Clock.year} Wrapped", "The year in music, so far.") { Nav.go(View.Wrapped(Clock.year)) }
                if (com.nortch.music.Widget.canAsk()) Go("Put it on your home screen", "A small player with a hello.") { com.nortch.music.Widget.ask() }
                Title("How it sounds and looks", Modifier.padding(top = 14.dp), 19.sp)
                Go("Sound", "Slowed, sped up, 8D, sing along, speed, equalizer.") { Nav.open { Sound() } }
                Switched("Music that never ends", "When a list is over, songs like it go on.", Prefs.endless.collectAsStateWithLifecycle().value) { Prefs.endless(it) }
                val look by Prefs.theme.collectAsStateWithLifecycle()
                Labeled("The app's look") { Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) { THEMES.forEach { x -> ThemeChip(x, theme == x) { Prefs.theme(x.id); if (Prefs.accent.value.isNotEmpty()) Prefs.accent("") } } } }
                val accent by Prefs.accent.collectAsStateWithLifecycle()
                Labeled("The app's color") {
                    Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                        (listOf("", "song") + COLORS.drop(1)).forEach { x -> Box(Modifier.size(44.dp).clip(CircleShape).background(if (x == "song") Brush.sweepGradient(listOf(Color(0xFFFF8FB1), Color(0xFFFFC857), Color(0xFF6FD3C1), Color(0xFF8FB4FF), Color(0xFFC79BFF), Color(0xFFFF8FB1))) else (if (x.isEmpty()) hotOf(c, "", null) else colorOf(x)).let { Brush.linearGradient(listOf(it, it)) }).clickable { Prefs.accent(x) }.semantics { contentDescription = if (x == "song") "From the cover" else if (x.isEmpty()) "The app's own" else "Color $x" }, Alignment.Center) { if (accent == x) Icon(Icons.Rounded.Check, "Chosen", Modifier.size(24.dp), OnHot) } }
                    }
                    if (accent == "song") Small("It follows the cover of the song.")
                }
                Switched("Pure black", "Saves battery on most screens.", Prefs.black.collectAsStateWithLifecycle().value) { Prefs.black(it) }
                Go("Player look", "Full cover, framed, or a record that spins.") { Nav.open { Looks() } }
                Switched("Liquid glass", "The small player and the bar float like glass. Turn it off if your phone gets slow.", glass) { Prefs.glass(it) }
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
                Small("Toggle ${BuildConfig.VERSION_NAME}. No ads, no tracking: only your cloud knows what you play.", lines = 3)
            }
        }
    }
}
@Composable private fun Switched(name: String, about: String, on: Boolean, set: (Boolean) -> Unit) = Row(Modifier.clickable(null, null) { set(!on) }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Name(name); Small(about, lines = 2) }; Check(on, set) }
@Composable private fun Go(name: String, about: String, open: () -> Unit) = Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Card).clickable(onClick = open).padding(16.dp, 13.dp), verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Name(name); Small(about, lines = 2) }; Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(24.dp), Soft) }
