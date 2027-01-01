package com.nortch.music.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nortch.music.Prefs
import com.nortch.music.app
import com.nortch.music.cloud.Cloud
import com.nortch.music.cloud.Member
import com.nortch.music.cloud.Note
import com.nortch.music.cloud.Phone
import com.nortch.music.cloud.Song
import com.nortch.music.cloud.Step
import com.nortch.music.cloud.Up
import com.nortch.music.cloud.Upload
import com.nortch.music.cloud.Wanted
import com.nortch.music.cloud.keeper
import com.nortch.music.cloud.mayAdd
import com.nortch.music.cloud.studio
import com.nortch.music.cloud.wanted
import com.nortch.music.play.Deck
import com.nortch.music.say
import com.nortch.music.words.dayTitle
import com.nortch.music.words.doubles
import com.nortch.music.words.long
import com.nortch.music.words.many
import com.nortch.music.words.num
import com.nortch.music.words.size
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// The studio: an app in the app. Whoever brings the songs adds them here, and everyone hears them.
// The others find a place to ask for one.

@Composable fun Studio() = if (mayAdd(Here)) Bring1() else Ask1()

private val NOTHING = Wanted(emptyList(), emptyList())
/** What was asked for: by me, or of me. (Looking for the songs takes a moment: beside the screen.) */
@Composable internal fun wants(): Wanted {
    val c = Here
    val notes = remember(c.notes) { c.notes.filter { it.kind == "ask" && !it.seen } }
    val w by produceState(NOTHING, notes, c.shared) { value = if (notes.isEmpty()) NOTHING else withContext(Dispatchers.Default) { wanted(Cloud.now) } }
    return w
}

private const val ROOM = 10_000_000_000L // Cloudflare R2, free

@Composable private fun Bring1() {
    val c = Here
    val items by Upload.items.collectAsStateWithLifecycle()
    val busy by Upload.busy.collectAsStateWithLifecycle()
    val shrink by Prefs.shrink.collectAsStateWithLifecycle()
    val may by Phone.may.collectAsStateWithLifecycle()
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { Upload.add(it) }
    val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { u: Uri? -> if (u != null) Upload.addFolder(u) }
    fun open(f: () -> Unit) = runCatching(f).onFailure { say("This phone has no file picker.") }
    val mine = keeper(c) != null
    val near = remember(c.songs) { c.songs.filter { it.here.isNotEmpty() } }
    val by = remember(items) { items.associateBy { it.uri.toString() } }
    // (The ones in the list further down show there how far they are.)
    val rest = remember(items, near) { val own = near.mapTo(HashSet()) { it.here }; items.filter { it.uri.toString() !in own } }
    val last = remember(c.shared) { c.shared.take(10) }
    var all by remember { mutableStateOf(false) }
    val want = wants()
    val asked = want.open.filter { it.to == c.me?.id }
    val twice by produceState(0, c.shared) { value = withContext(Dispatchers.Default) { doubles(c.shared).sumOf { it.size - 1 } } }
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(bottom = Below)) {
        item("top") {
            if (studio(c)) Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp, top = 10.dp, bottom = 10.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { Person(c.me, 34.dp); Title("Your studio", Modifier.weight(1f), 23.sp, 1); Tap(Icons.Rounded.AutoFixHigh, "Tidy up", tint = Paper) { Nav.go(View.Tidy) } }
            else BackBar("Add songs")
        }
        item("board") { Board(c.shared, c.people.size, mine) }
        item("ways") {
            Column(Modifier.padding(16.dp, 14.dp, 16.dp, 4.dp), Arrangement.spacedBy(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Pill("Choose songs", Modifier.weight(1.3f), true, Icons.Rounded.MusicNote) { open { pick.launch(arrayOf("audio/*", "application/ogg")) } }
                    Pill("A folder", Modifier.weight(1f), icon = Icons.Rounded.FolderOpen) { open { folder.launch(null) } }
                }
                Row(Modifier.clickable(null, null) { Prefs.shrink(!shrink) }.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Name("Make big files smaller"); Small(if (shrink) "You'll hardly hear it, and they take a third of the room and data." else "Off: your files are kept exactly as they are.", lines = 2) }; Check(shrink) { Prefs.shrink(it) } }
            }
        }
        if (mine) item("self") {
            val auto by Prefs.auto.collectAsStateWithLifecycle()
            Column(Modifier.padding(20.dp, 12.dp, 16.dp, 4.dp), Arrangement.spacedBy(9.dp)) {
                Column { Name("New songs on this phone go up by themselves"); Small(when (auto) { "all" -> "Every song that's new on this phone, from now on."; "off" -> "Off. You add each one here, or share it to three4."; else -> "The ones a playlist is missing, or that someone asked for." }, lines = 2) }
                Tabs(listOf("wanted" to "The wanted ones", "all" to "All new ones", "off" to "Off"), auto) { Prefs.auto(it) }
            }
        }
        if (items.isNotEmpty()) item("way") {
            val done = items.count { it.step == Step.Done || it.step == Step.Have }
            Column(Modifier.padding(16.dp, 12.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Card).padding(16.dp, 12.dp), Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    val there = items.count { it.step == Step.Have }
                    Column(Modifier.weight(1f)) { Title(if (busy) "$done of ${items.size} done" else if (done == there) "Nothing new" else many(done - there, "song") + " added", size = 18.sp); if (there > 0) Small(if (there == 1) "One was there already" else "$there were there already") }
                    if (!busy && items.any { it.step == Step.Bad }) Tap(Icons.Rounded.Refresh, "Try again", tint = Paper) { Upload.again() }
                    val up = items.mapNotNull { x -> x.there.ifEmpty { null }?.let { c.song[it] } }
                    if (!busy && up.size > 1) Tap(Icons.AutoMirrored.Rounded.PlaylistAdd, "Put them in a playlist", tint = Paper) { Nav.open { PickList(up) } }
                    if (!busy) Pill("Clear") { Upload.clear() }
                }
                if (busy) Filled((items.sumOf { (if (it.step == Step.Done || it.step == Step.Have || it.step == Step.Bad) 1f else it.part * 0.9f).toDouble() } / items.size).toFloat())
            }
        }
        items(rest, { it.id }, { "up" }) { x -> Row(Modifier.fillMaxWidth().padding(20.dp, 8.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Name(x.name); Small(x.why.ifEmpty { if (x.twin.isEmpty()) x.by else if (x.twin == x.name) "It's there already, so it wasn't added again." else "It's there already: ${x.twin}" }, color = if (x.step == Step.Bad) Bad else Soft, lines = 2) }; HowFar(x) } }
        if (twice > 0) item("twice") {
            Row(Modifier.padding(16.dp, 10.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Card).clickable { tidyTab = "twice"; Nav.go(View.Tidy) }.padding(16.dp, 14.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                Icon(Icons.Rounded.AutoFixHigh, null, Modifier.size(26.dp), Hot)
                Column(Modifier.weight(1f)) { Name(if (twice == 1) "One song is here twice" else "${num(twice.toLong())} songs are here twice"); Small("Keep the best copy of each. Playlists stay as they are.", lines = 2) }
                Name("Look", color = Hot)
            }
        }
        if (asked.isNotEmpty()) {
            item("asked") { Title("They asked for", Modifier.padding(20.dp, 22.dp, 20.dp, 4.dp), 20.sp) }
            items(asked, { it.id }, { "ask" }) { n -> val s = want.near[n.id]; Ask2(n, c.people.firstOrNull { it.id == n.from }, s, by[s?.here]) }
        }
        if (!may && Prefs.phone.value) item("may") { Near1 { Phone.ask?.invoke() } }
        if (near.isNotEmpty()) {
            item("near") {
                Row(Modifier.padding(20.dp, 24.dp, 16.dp, 6.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Title("Only on this phone", size = 20.sp); Small("${many(near.size, "song")}, not for everyone yet") }
                    val new = near.filter { it.here !in by }
                    if (new.size > 1) Pill("Add all") { Nav.open { Sure("Add ${many(new.size, "song")} for everyone?", "${size(new.sumOf { it.bytes })} go up. On mobile data that can cost something; on Wi-Fi it doesn't matter.", "Add them") { Upload.add(new.map { it.here.toUri() }) } } }
                }
            }
            items(if (all) near else near.take(12), { it.id }, { "near" }) { s ->
                val x = by[s.here]
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    Cover(s, Modifier.size(48.dp), shape = RoundedCornerShape(4.dp))
                    Column(Modifier.weight(1f)) { Name(s.title); Small(x?.why?.ifEmpty { null } ?: ((if (s.artist.isEmpty()) "" else s.artist + "  \u00b7  ") + size(s.bytes)), color = if (x?.step == Step.Bad) Bad else Soft) }
                    if (x == null) Tap(Icons.Rounded.Add, "Add ${s.title} for everyone", tint = Hot, size = 26.dp) { Upload.add(listOf(s.here.toUri())) } else Box(Modifier.padding(end = 8.dp)) { HowFar(x) }
                }
            }
            if (!all && near.size > 12) item("more") { Pill("Show all ${num(near.size.toLong())}", Modifier.padding(16.dp, 8.dp).fillMaxWidth()) { all = true } }
        }
        if (last.isNotEmpty()) {
            item("last") { Row(Modifier.padding(20.dp, 24.dp, 16.dp, 4.dp), verticalAlignment = Alignment.CenterVertically) { Title("Added lately", Modifier.weight(1f), 20.sp); Pill("See all") { Nav.recentTab = "added"; Nav.go(View.Recent) } } }
            items(last, { "l" + it.id }, { 1 }) { s -> SongRow(s) { if (Tune.song == s.id) Nav.now = true else Deck.play(last, s.id, "Added lately") } }
        }
    }
}

/** How much there is, in big numbers. */
@Composable private fun Board(songs: List<Song>, people: Int, mine: Boolean) {
    val used = remember(songs) { songs.sumOf { it.bytes } }
    val time = remember(songs) { songs.sumOf { it.ms } }
    Column(Modifier.padding(16.dp, 4.dp).fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Brush.linearGradient(if (theme.top == null) listOf(Hot, Color(0xFFFFC15E)) else listOf(Color.White, Hot))).padding(20.dp, 18.dp), Arrangement.spacedBy(14.dp)) {
        Name((if (mine) "Only you add songs here. " else "What you add here, everyone hears. ") + if (people == 2) "You both hear them." else if (people > 2) "All $people of you hear them." else "", color = OnHot, size = 15.sp, lines = 2)
        Row(horizontalArrangement = Arrangement.spacedBy(22.dp), verticalAlignment = Alignment.Bottom) {
            @Composable fun Number(a: String, b: String) = Column { Title(a, size = 30.sp, lines = 1, color = OnHot); Small(b, color = OnHot, size = 13.sp) }
            Number(num(songs.size.toLong()), if (songs.size == 1) "song" else "songs"); Number(long(time), "of music"); Number(size(used), "of ${size(ROOM)}")
        }
        Box(Modifier.fillMaxWidth().height(7.dp).clip(CircleShape).background(OnHot.copy(alpha = 0.22f))) { Box(Modifier.fillMaxWidth((used / ROOM.toFloat()).coerceIn(0.012f, 1f)).fillMaxHeight().clip(CircleShape).background(OnHot)) }
    }
}
@Composable private fun Filled(part: Float) = Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(Card2)) { Box(Modifier.fillMaxWidth(part.coerceIn(0.01f, 1f)).fillMaxHeight().clip(CircleShape).background(Mint)) }
@Composable internal fun HowFar(x: Up) {
    val p = (x.part * 100).toInt()
    if (x.step == Step.Done) Icon(Icons.Rounded.CheckCircle, "For everyone now", Modifier.size(22.dp), Mint)
    else if (x.twin.isNotEmpty()) Small("Add anyway", Modifier.clip(CircleShape).background(Card2).clickable { Upload.anyway(x.id) }.padding(12.dp, 7.dp), Paper)
    else Small(when (x.step) { Step.Wait -> "Waiting"; Step.Read -> "Reading"; Step.Shrink -> "Smaller $p%"; Step.Send -> "$p%"; Step.Have -> "Already there"; else -> "" })
}

/** One thing somebody asked for. A tap takes its name along, to look for it somewhere else; if it's on this phone ([s]), one tap adds it. */
@Composable private fun Ask2(n: Note, who: Member?, s: Song?, x: Up?) = Row(Modifier.fillMaxWidth().clickable(onClickLabel = "Copy its name") { copy(n.text) }.padding(start = 16.dp, end = 6.dp, top = 7.dp, bottom = 7.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
    Person(who, 42.dp)
    Column(Modifier.weight(1f)) { Name(n.text, lines = 2); Small("${who?.name?.substringBefore(' ') ?: "A friend"} \u00b7 " + if (s != null) "on your phone" else dayTitle(n.at, System.currentTimeMillis()), color = if (s != null) Hot else Soft) }
    if (x != null) HowFar(x) else if (s != null) Tap(Icons.Rounded.Add, "Add ${s.title} for everyone", tint = Hot, size = 26.dp) { Upload.add(listOf(s.here.toUri())) }
    Tap(Icons.Rounded.Close, "Not this one", size = 20.dp) { Cloud.seeNote(n.id) }
}

/** When the app may not see what's on the phone. */
@Composable internal fun Near1(go: () -> Unit) = Row(Modifier.padding(16.dp, 10.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Card).clickable(onClick = go).padding(16.dp, 14.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
    Icon(Icons.Rounded.Smartphone, null, Modifier.size(26.dp), Hot)
    Column(Modifier.weight(1f)) { Name("The songs on this phone"); Small("Allow it once, and they all show up here by themselves.", lines = 2) }
    Name("Allow", color = Hot)
}

/* ---------------- for everyone else ---------------- */

@Composable private fun Ask1() {
    val c = Here
    val k = keeper(c)
    val who = k?.name?.substringBefore(' ') ?: "Your friend"
    var text by remember { mutableStateOf("") }
    val w = wants()
    val open = w.open.filter { it.from == c.me?.id }
    val came = w.here.filter { it.first.from == c.me?.id }
    val focus = LocalFocusManager.current
    fun ask() { if (text.isNotBlank()) { Cloud.askSong(text); Mood.feel("happy"); text = ""; focus.clearFocus() } }
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding().imePadding(), contentPadding = PaddingValues(bottom = Below)) {
        item { BackBar("Ask for a song") }
        item {
            Column(Modifier.fillMaxWidth().padding(20.dp, 10.dp, 20.dp, 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
                Person(k, 72.dp)
                Small("$who brings the songs, and everyone hears them. Which one is missing?", size = 15.sp, lines = 3, middle = true)
                Field(text, { text = it.take(160) }, hint = "Song and singer", keys = KeyboardOptions(imeAction = ImeAction.Send), done = KeyboardActions { ask() })
                Pill("Ask $who", Modifier.fillMaxWidth(), true, Icons.Rounded.Favorite, text.isNotBlank()) { ask() }
            }
        }
        items(came, { it.first.id }) { (n, s) -> CameRow(n, s) }
        if (open.isNotEmpty()) item { Title("On its way", Modifier.padding(20.dp, 18.dp, 20.dp, 4.dp), 20.sp) }
        items(open, { it.id }) { n -> Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 6.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Name(n.text, lines = 2); Small("Asked " + dayTitle(n.at, System.currentTimeMillis()).let { if (it == "Today" || it == "Yesterday") it.lowercase() else it }) }; Tap(Icons.Rounded.Close, "Never mind", size = 20.dp) { Cloud.dropNote(n.id) } } }
    }
}

/** Something I asked for is here. */
@Composable internal fun CameRow(n: Note, s: Song) = Row(Modifier.padding(16.dp, 5.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Hot.copy(alpha = 0.24f)).clickable { Cloud.dropNote(n.id); Deck.play(listOf(s), s.id, "You asked for it") }.padding(10.dp, 10.dp, 14.dp, 10.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
    Cover(s, Modifier.size(52.dp), shape = RoundedCornerShape(12.dp))
    Column(Modifier.weight(1f)) { Small("You asked for it. It's here!", color = Hot, size = 12.5.sp); Name(s.title, size = 16.sp); Small(s.artist) }
    Icon(Icons.Rounded.PlayArrow, "Play", Modifier.size(30.dp), Hot)
}
/** On the first page. */
@Composable internal fun Came() { val c = Here; val l = wants().here.filter { it.first.from == c.me?.id }.take(3); if (l.isNotEmpty()) Column(Modifier.padding(bottom = 10.dp)) { l.forEach { (n, s) -> CameRow(n, s) } } }
