package com.nortch.music.ui

import kotlinx.coroutines.launch
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nortch.music.cloud.Cloud
import com.nortch.music.cloud.Files
import com.nortch.music.cloud.Playlist
import com.nortch.music.cloud.Song
import com.nortch.music.play.Deck
import com.nortch.music.say
import com.nortch.music.words.many
import com.nortch.music.words.singers

/** [playing]: it's the song that's on. [part]: downloaded (1) or on its way. */
@OptIn(ExperimentalFoundationApi::class)
@Composable fun SongRow(s: Song, playing: Boolean, on: Boolean, part: Float?, list: Playlist? = null, number: Int = 0, tag: (@Composable () -> Unit)? = null, onClick: () -> Unit) {
    val buzz = LocalHapticFeedback.current
    val menu = { Nav.open { SongMenu(s, list) } }
    Row(
        Modifier.fillMaxWidth().combinedClickable(onLongClick = { buzz.performHapticFeedback(HapticFeedbackType.LongPress); menu() }, onClick = onClick).padding(start = 20.dp, end = 6.dp, top = 7.dp, bottom = 7.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        if (number > 0) Box(Modifier.size(26.dp, 48.dp), Alignment.Center) { if (playing) Bars(on) else Small("$number") }
        else Cover(s.cover, Modifier.size(50.dp))
        Column(Modifier.weight(1f)) {
            Name(s.title, color = if (playing) Hot else Paper)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (part != null) if (part >= 1f) Icon(Icons.Rounded.CheckCircle, "Downloaded", Modifier.size(14.dp), Mint) else Ring(part)
                Small(s.artist.ifEmpty { "Unknown" })
            }
        }
        tag?.invoke()
        if (playing && number == 0) Bars(on)
        Tap(Icons.Rounded.MoreVert, "More", onClick = menu, size = 21.dp)
    }
}

@Composable private fun Ring(part: Float) = Canvas(Modifier.size(13.dp)) {
    val w = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round)
    drawCircle(Color(0x33FFFFFF), style = w)
    drawArc(Mint, -90f, 360 * part.coerceAtLeast(0.03f), false, style = w)
}

@Composable fun Bars(on: Boolean) {
    if (!on) return Canvas(Modifier.size(17.dp, 15.dp)) { for (i in 0..2) drawRoundRect(Hot, Offset(i * 6.dp.toPx(), size.height * 0.7f), Size(4.dp.toPx(), size.height * 0.3f), CornerRadius(2.dp.toPx())) }
    val t = rememberInfiniteTransition(label = "bars")
    val a = t.animateFloat(0f, 1f, infiniteRepeatable(tween(520, easing = LinearEasing), RepeatMode.Reverse), "a")
    val b = t.animateFloat(1f, 0f, infiniteRepeatable(tween(410, easing = LinearEasing), RepeatMode.Reverse), "b")
    Canvas(Modifier.size(17.dp, 15.dp)) {
        listOf(a.value, b.value, (a.value + b.value) / 2).forEachIndexed { i, v -> val h = size.height * (0.3f + 0.7f * v); drawRoundRect(Hot, Offset(i * 6.dp.toPx(), size.height - h), Size(4.dp.toPx(), h), CornerRadius(2.dp.toPx())) }
    }
}

@Composable fun Heart(id: String, size: androidx.compose.ui.unit.Dp = 24.dp) {
    val c by Cloud.state.collectAsStateWithLifecycle()
    val on = id in c.liked
    val buzz = LocalHapticFeedback.current
    var spot by remember { mutableStateOf(Offset.Zero) }
    Tap(if (on) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, if (on) "Unlike" else "Like", m = Modifier.onGloballyPositioned { spot = it.boundsInRoot().center }, tint = if (on) Hot else Soft, size = size) { buzz.performHapticFeedback(HapticFeedbackType.TextHandleMove); Cloud.like(id, !on); if (!on) { Mood.feel("liked"); hearts(spot, 6) } }
}

/* ---------------- sheets ---------------- */

@Composable fun Choice(icon: ImageVector, text: String, bad: Boolean = false, onClick: () -> Unit) = Line(onClick = { Nav.shut(); onClick() }) { Icon(icon, null, Modifier.size(23.dp), if (bad) Bad else Soft); Name(text, color = if (bad) Bad else Paper) }

@Composable fun SongMenu(s: Song, list: Playlist? = null) = Column(Modifier.verticalScroll(rememberScrollState())) {
    val c by Cloud.state.collectAsStateWithLifecycle()
    val saved by Files.saved.collectAsStateWithLifecycle()
    Line { Cover(s.cover, Modifier.size(56.dp)); Column(Modifier.weight(1f)) { Name(s.title, lines = 2); Small(s.artist) }; Heart(s.id) }
    Choice(Icons.Rounded.PlaylistPlay, "Play next") { Deck.playNext(listOf(s)) }
    Choice(Icons.AutoMirrored.Rounded.QueueMusic, "Add to queue") { Deck.playLast(listOf(s)) }
    Line(onClick = { Nav.open { PickList(listOf(s)) } }) { Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, null, Modifier.size(23.dp), Soft); Name("Add to playlist") }
    if (list != null) Choice(Icons.Rounded.RemoveCircleOutline, "Remove from this playlist") { Cloud.takeFromList(list.id, s.id) }
    if (c.members.size > 1) Line(onClick = { Nav.open { SendSong(s) } }) { Icon(Icons.AutoMirrored.Rounded.Send, null, Modifier.size(23.dp), Soft); Name("Send to a friend") }
    c.gifts.forEach { (to, g) -> Choice(Icons.Rounded.Favorite, "Hide for ${g.nick.ifEmpty { c.members.firstOrNull { it.id == to }?.name.orEmpty() }}") { addOurs(to, s.id) } }
    if (s.id in saved) Choice(Icons.Rounded.CheckCircle, "Remove the download") { Files.forget(listOf(s.id)) } else Choice(Icons.Rounded.Download, "Download") { Files.download(listOf(s)) }
    singers(s.artist).take(4).forEach { a -> Choice(Icons.Rounded.Person, "Go to $a") { Nav.go(View.Artist(a)) } }
    if (s.album.isNotEmpty()) Choice(Icons.Rounded.Album, "Go to album") { Nav.go(View.Album(s.album)) }
    Line(onClick = { Nav.open { EditSong(s) } }) { Icon(Icons.Rounded.Edit, null, Modifier.size(23.dp), Soft); Name("Edit details") }
    if (s.by == c.me?.id) Line(onClick = { Nav.open { Sure("Delete \"${s.title}\"?", "It goes away for everyone in your cloud, on every device.", "Delete") { Files.forget(listOf(s.id)); Cloud.removeSong(s) } } }) { Icon(Icons.Rounded.Delete, null, Modifier.size(23.dp), Bad); Name("Delete from cloud", color = Bad) }
}

@Composable fun Sure(title: String, text: String, yes: String, act: () -> Unit) = Column(Modifier.padding(horizontal = 22.dp), Arrangement.spacedBy(10.dp)) {
    Title(title, size = 23.sp)
    Small(text, size = 15.sp, lines = 5)
    Row(Modifier.padding(top = 10.dp), Arrangement.spacedBy(10.dp)) { Pill("Cancel", Modifier.weight(1f)) { Nav.shut() }; Pill(yes, Modifier.weight(1f), true) { Nav.shut(); act() } }
}

@Composable fun PickList(songs: List<Song>) = Column {
    val c by Cloud.state.collectAsStateWithLifecycle()
    Title("Add to playlist", Modifier.padding(horizontal = 20.dp, vertical = 6.dp), 23.sp)
    Line(onClick = { Nav.open { EditList(null, songs) } }) { Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, null, Modifier.size(24.dp), Hot); Name("New playlist", color = Hot) }
    Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
        c.lists.forEach { l ->
            Line(onClick = { Nav.shut(); Cloud.addToList(l.id, songs.map { it.id }); say("Added to ${l.name}.") }) {
                Mosaic(l.songs.mapNotNull { c.song[it] }, Modifier.size(44.dp)); Column { Name(l.name); Small(many(l.songs.size, "song") + if (l.together) ", together" else "") }
            }
        }
    }
}

@Composable fun Check(on: Boolean, set: (Boolean) -> Unit) = Switch(on, set, colors = SwitchDefaults.colors(checkedTrackColor = Hot, checkedThumbColor = OnHot, uncheckedTrackColor = Card2, uncheckedBorderColor = Color.Transparent, uncheckedThumbColor = Soft))

@Composable fun EditList(l: Playlist?, songs: List<Song> = emptyList()) = Column(Modifier.padding(horizontal = 22.dp)) {
    var name by remember { mutableStateOf(l?.name.orEmpty()) }
    var together by remember { mutableStateOf(l?.together ?: false) }
    Title(if (l == null) "New playlist" else "Edit playlist", size = 23.sp)
    Labeled("Name") { Field(name, { name = it }, hint = "New playlist") }
    Row(Modifier.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Name("Together"); Small("Everyone in your cloud sees it and can add songs.", lines = 2) }; Check(together) { together = it } }
    Pill(if (l == null) "Create" else "Save", Modifier.fillMaxWidth().padding(top = 8.dp), true) {
        Nav.shut()
        if (l == null) { val id = Cloud.newList(name, songs.map { it.id }, together); if (songs.isEmpty()) Nav.go(View.Tape(id)) else say("Added to ${name.ifBlank { "New playlist" }}.") }
        else Cloud.editList(l.id, name.trim().ifEmpty { l.name }, together)
    }
}

@Composable fun EditSong(s: Song) = Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 22.dp)) {
    var title by remember { mutableStateOf(s.title) }
    var artist by remember { mutableStateOf(s.artist) }
    var album by remember { mutableStateOf(s.album) }
    var busy by remember { mutableStateOf(false) }
    val c by Cloud.state.collectAsStateWithLifecycle()
    val shown = c.song[s.id] ?: s
    val pick = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.GetContent()) { u ->
        if (u != null) { busy = true; com.nortch.music.work.launch { val ok = com.nortch.music.cloud.Upload.newCover(shown, u); busy = false; say(if (ok) "New cover saved for everyone." else "That picture couldn't be saved. Try again.") } }
    }
    Title("Edit details", size = 23.sp)
    Row(Modifier.padding(vertical = 10.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) { Cover(shown.cover, Modifier.size(84.dp), shape = RoundedCornerShape(16.dp)); Pill(if (busy) "Saving…" else "Change the cover", icon = Icons.Rounded.Image, on = !busy) { runCatching { pick.launch("image/*") }.onFailure { say("This phone has no picture picker.") } } }
    Labeled("Name") { Field(title, { title = it }) }
    Labeled("Singers") { Field(artist, { artist = it }, hint = "With commas between them") }
    Labeled("Album or film") { Field(album, { album = it }) }
    Spacer(Modifier.height(8.dp))
    Pill("Save", Modifier.fillMaxWidth(), true, on = title.isNotBlank()) { Nav.shut(); Cloud.editSong(Cloud.now.song[s.id] ?: s, title.trim(), artist.trim(), album.trim()) }
}
