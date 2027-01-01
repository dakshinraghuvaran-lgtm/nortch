package com.nortch.music.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import com.nortch.music.app
import com.nortch.music.cloud.Cloud
import com.nortch.music.cloud.Upload
import com.nortch.music.cloud.studio
import com.nortch.music.cloud.Song
import com.nortch.music.cloud.keeper
import com.nortch.music.cloud.mayAdd
import com.nortch.music.play.Deck
import com.nortch.music.say
import com.nortch.music.words.Brought
import com.nortch.music.words.Got
import com.nortch.music.words.Want
import com.nortch.music.words.fetchLinks
import com.nortch.music.words.finder
import com.nortch.music.words.isLink
import com.nortch.music.words.many
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// A link from Spotify or YouTube Music, pasted or shared: its playlist is made here. Shared, all by
// itself; and the songs of it that are only on this phone go up for everyone.

/** What of a list is here, in its order, and what isn't yet. */
internal class Matched(val name: String, val all: Int, val here: List<Song>, val want: List<Want>, val from: Brought)
internal fun match(l: Brought, songs: List<Song>, find: (Want) -> Song? = finder(songs)): Matched { val here = LinkedHashMap<String, Song>(); val want = ArrayList<Want>(); l.tracks.forEach { t -> find(t)?.let { here[it.id] = it } ?: want.add(t) }; return Matched(l.name, l.tracks.size, here.values.toList(), want, l) }

/** What was copied last. (Asked only when somebody taps for it: newer phones show that it's read.) */
internal fun copied(): String = runCatching { app.getSystemService(android.content.ClipboardManager::class.java).primaryClip?.getItemAt(0)?.coerceToText(app)?.toString() }.getOrNull().orEmpty()
internal fun copy(t: String, said: String = "Copied.") { app.getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(android.content.ClipData.newPlainText("song", t)); if (android.os.Build.VERSION.SDK_INT < 33 || said != "Copied.") say(said) }

/** [first]: the link, when it's known already. [known]: what it led to. [go]: it was shared: nothing to press any more. */
@Composable fun FromLink(first: String = "", known: Got? = null, go: Boolean = false) = Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 22.dp), Arrangement.spacedBy(12.dp)) {
    var text by remember { mutableStateOf(first) }
    var got by remember { mutableStateOf(known) }
    var part by remember { mutableFloatStateOf(0f) }
    var again by remember { mutableIntStateOf(0) }
    val link = isLink(text)
    LaunchedEffect(text, again) { if (known != null && again == 0) return@LaunchedEffect; got = null; part = 0f; if (link) { val g = fetchLinks(text) { part = it }; if (g.lists.size > 1) { Nav.shut(); brought(g.lists); Nav.go(View.Bring) } else got = g } }
    val g = got
    if (g?.lists?.size == 1) return@Column Ready(g.lists[0], go)
    val tube = "youtu" in text
    val there = if (tube) "YouTube Music" else "Spotify"
    Title(if (link) "From $there" else "From a link", size = 23.sp)
    if (g != null) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) { Face(if (g.why == "offline") "offline" else "sad", size = 24.sp); Name(if (g.why == "private") "That playlist is private" else if (g.why == "offline") "$there can't be reached" else "Nothing found behind that link", lines = 2) }
        if (g.why == "private") listOf("Open the playlist in $there.", if (tube) "Tap Edit, then make it Public or Unlisted." else "Tap the three dots, then Make public.", "Come back and try again.").forEachIndexed { i, t -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { Name("${i + 1}", Modifier.width(14.dp), Hot); Small(t, color = Paper, size = 15.sp, lines = 2) } }
        else Small(if (g.why == "offline") "Check the internet, then try again." else "Copy the link of a playlist, an album or a song: Share, then Copy link.", size = 15.sp, lines = 3)
        Pill("Try again", Modifier.fillMaxWidth(), true, Icons.Rounded.Refresh) { again++ }
        Pill("Another link", Modifier.fillMaxWidth()) { text = "" }
        return@Column
    }
    if (link) {
        Row(Modifier.padding(vertical = 18.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) { CircularProgressIndicator(Modifier.size(28.dp), Hot, 3.dp); Column { Name("Getting your songs\u2026"); Small(if (part > 0) "${(part * 100).toInt()}%" else "Their names come from $there.") } }
        return@Column
    }
    val focus = LocalFocusManager.current
    Small("In Spotify, YouTube Music or Echo: open the playlist, tap Share, then Copy link. Paste it here.", size = 15.sp, lines = 3)
    Field(text, { text = it }, hint = "open.spotify.com/playlist/\u2026", keys = KeyboardOptions(imeAction = ImeAction.Done), done = KeyboardActions { focus.clearFocus(); if (!isLink(text)) say("That's not a link from Spotify or YouTube Music.") }, before = { Icon(Icons.Rounded.Link, null, Modifier.size(22.dp), Soft) })
    Pill("Paste the link", Modifier.fillMaxWidth(), true, Icons.Rounded.ContentPaste) { copied().let { if (isLink(it)) text = it else say("No link was copied yet.") } }
    Small("Or there: Share, More, three4. Then the playlist makes itself.", size = 14.sp, lines = 2)
    Small("You have a file instead?", Modifier.clip(CircleShape).clickable { Nav.shut(); Nav.go(View.Bring) }.padding(vertical = 8.dp), Hot, 15.sp)
}

/** Makes the playlist. What's only on this phone goes up, if this is who brings the songs. */
private fun make(x: Matched, name: String, old: String?): String {
    val b = x.from
    val id = Cloud.bring(name, b, x.here.map { it.id }, x.want, old)
    val own = if (studio(Cloud.now)) x.here.filter { it.here.isNotEmpty() } else emptyList()
    if (own.isNotEmpty()) Upload.add(own.map { it.here.toUri() })
    say("${name.trim().ifEmpty { b.name }} is in your playlists." + if (own.isEmpty()) "" else " ${many(own.size, "song")} on the way up.")
    return id
}
@Composable private fun ColumnScope.Ready(b: Brought, go: Boolean) {
    val c = Here
    val m by produceState<Matched?>(null, b, c.songs) { value = withContext(Dispatchers.Default) { match(b, c.songs) } }
    val x = m ?: return
    val kind = b.from.substringBefore(':')
    val tube = kind.startsWith("yt")
    val brings = studio(c)
    if (kind == "track" || kind == "ytsong") {
        val s = x.here.firstOrNull()
        val w = b.tracks[0]
        Row(Modifier.padding(vertical = 6.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) { if (s != null) Cover(s, Modifier.size(64.dp)) else TextCover(Word(w.title, w.artist), Modifier.size(64.dp)); Column(Modifier.weight(1f)) { Title(s?.title ?: w.title, size = 20.sp, lines = 2); Small(s?.artist ?: w.artist) } }
        // (Shared, and only on this phone until now: up it goes.)
        val own = s != null && s.here.isNotEmpty() && brings
        LaunchedEffect(own) { if (own) Upload.add(listOf(s!!.here.toUri())) }
        if (s != null) { if (own) Small("It was only on this phone. It's going up for everyone now.", size = 15.sp, lines = 2); Pill("Play it", Modifier.fillMaxWidth(), true, Icons.Rounded.PlayArrow) { Nav.shut(); Deck.play(listOf(s), s.id, "Search") }; Pill("Add to playlist", Modifier.fillMaxWidth()) { Nav.open { PickList(listOf(s)) } } }
        else { Small(if (brings) "It isn't in your cloud yet. Once its file is on this phone, it goes up by itself, or share the file to three4." else "It isn't in your cloud yet.", size = 15.sp, lines = 3); Missing(w, true) }
        return
    }
    val old = c.lists.firstOrNull { it.owner == c.me?.id && b.from.isNotEmpty() && it.from == b.from }
    var name by remember(old?.id) { mutableStateOf(old?.name ?: b.name) }
    var see by remember { mutableStateOf(false) }
    val ready = c.loaded && c.told
    if (go) {
        LaunchedEffect(x, ready) { if (ready) { val id = make(x, old?.name ?: b.name, old?.id); Nav.shut(); Nav.go(View.Tape(id)) } }
        Row(Modifier.padding(vertical = 18.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) { CircularProgressIndicator(Modifier.size(28.dp), Hot, 3.dp); Column { Name(b.name); Small("Putting it together\u2026") } }
        return
    }
    Row(Modifier.padding(vertical = 4.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
        if (x.here.isEmpty()) TextCover(Word(b.name), Modifier.size(92.dp)) else Mosaic(x.here, Modifier.size(92.dp), big = true, name = b.name)
        Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) { Title(b.name, size = 22.sp, lines = 2); Small((if (kind == "album") "Album" else "Playlist") + (if (b.from.isEmpty()) " \u00b7 " else if (tube) " from YouTube Music \u00b7 " else " from Spotify \u00b7 ") + many(x.all, "song")) }
    }
    Labeled("Its name here") { Field(name, { name = it }, hint = b.name) }
    Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(Card2)) { Box(Modifier.fillMaxWidth(if (x.all == 0) 0f else (x.all - x.want.size) / x.all.toFloat()).fillMaxHeight().background(Mint)) }
    Small(if (x.want.isEmpty()) "All of them are here. They play right away." else if (x.here.isEmpty()) "None of these songs are in your cloud yet. Their names wait in the playlist, and each one joins by itself once it's added." else "${x.all - x.want.size} are here and play right away. The other ${x.want.size} wait in the playlist, and join by themselves once they're added.", color = Paper, size = 15.sp, lines = 5)
    val own = if (brings) x.here.count { it.here.isNotEmpty() } else 0
    if (own > 0) Small(if (own == 1) "One of them is only on this phone: it goes up for everyone." else "$own of them are only on this phone: they go up for everyone.", color = Hot, lines = 2)
    if (b.total > b.tracks.size) Small("Spotify only shows the first ${b.tracks.size} of its ${b.total} songs from outside. For the rest, make a second playlist there.", lines = 4)
    Pill(if (old != null) "Update ${old.name}" else "Make the playlist", Modifier.fillMaxWidth(), true, Icons.Rounded.Check) {
        val id = make(x, name, old?.id)
        Nav.shut(); Nav.go(View.Tape(id))
    }
    if (x.want.isNotEmpty()) {
        Small(if (see) "Hide them" else "See what's missing", Modifier.clip(CircleShape).clickable { see = !see }.padding(vertical = 6.dp), Hot, 15.sp)
        if (see) Column { x.want.take(150).forEach { Small("${it.title}  \u00b7  ${it.artist}", Modifier.padding(vertical = 4.dp), Paper, 14.sp) } }
    }
}

/** The ones that were asked for already, while the app is open. */
private val asked = mutableStateListOf<String>()
/** A song that isn't here yet. Who brings the songs takes its name along; everyone else asks for it. */
@Composable internal fun Missing(w: Want, plain: Boolean = false) {
    val c = Here
    val may = mayAdd(c)
    val line = listOf(w.artist, w.title).filter { it.isNotEmpty() }.joinToString(" - ")
    val done = line in asked || c.notes.any { it.kind == "ask" && it.from == c.me?.id && it.text == line.take(200) && !it.seen }
    fun act() { if (may) copy(line, "Copied its name. Find the song, then add it in your studio.") else if (!done) { asked += line; Cloud.askSong(line) } }
    val label = if (may) "Copy its name" else if (done) "Asked" else "Ask ${keeper(c)?.name?.substringBefore(' ') ?: "for it"}"
    if (plain) return Pill(label, Modifier.fillMaxWidth(), true, if (may) Icons.Rounded.ContentCopy else if (done) Icons.Rounded.Check else Icons.Rounded.Add) { act() }
    Row(Modifier.fillMaxWidth().clickable(onClickLabel = label) { act() }.padding(start = 16.dp, end = 16.dp, top = 7.dp, bottom = 7.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Box(Modifier.size(48.dp).clip(RoundedCornerShape(4.dp)).background(Card2), Alignment.Center) { Name("\u266a", color = Soft, size = 18.sp) }
        Column(Modifier.weight(1f)) { Name(w.title, color = Color(0x99F3F0EA), size = 16.sp); if (w.artist.isNotEmpty()) Small(w.artist, color = Color(0x73F3F0EA)) }
        if (may) Icon(Icons.Rounded.ContentCopy, label, Modifier.size(18.dp), Soft) else Small(if (done) "Asked" else "Ask", color = if (done) Soft else Hot)
    }
}
