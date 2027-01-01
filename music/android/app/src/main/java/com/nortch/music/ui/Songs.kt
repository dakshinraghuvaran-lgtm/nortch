package com.nortch.music.ui

import androidx.core.net.toUri
import com.nortch.music.cloud.Upload
import com.nortch.music.cloud.Phone
import com.nortch.music.cloud.mayAdd
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.foundation.background
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import com.nortch.music.play.Wake
import kotlinx.coroutines.launch
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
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
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nortch.music.cloud.Cloud
import kotlin.math.sin
import kotlinx.coroutines.delay
import com.nortch.music.cloud.Files
import com.nortch.music.cloud.Playlist
import com.nortch.music.cloud.Song
import com.nortch.music.play.Deck
import com.nortch.music.say
import com.nortch.music.words.many
import com.nortch.music.words.singers

/** A song in a list. (When another song starts, only the rows of these two are built again.) */
@Composable fun SongRow(s: Song, list: Playlist? = null, number: Int = 0, tag: (@Composable () -> Unit)? = null, onClick: () -> Unit) {
    val playing = Tune.song == s.id
    SongLine(s, playing, playing && Tune.on, Here.saved[s.id] ?: if (s.id in Here.copies) 1f else null, list, number, tag, onClick)
}
/** [playing]: it's the song that's on. [part]: downloaded (1) or on its way. */
@OptIn(ExperimentalFoundationApi::class)
@Composable private fun SongLine(s: Song, playing: Boolean, on: Boolean, part: Float?, list: Playlist?, number: Int, tag: (@Composable () -> Unit)?, onClick: () -> Unit) {
    val buzz = LocalHapticFeedback.current
    val menu = { Nav.open { SongMenu(s, list) } }
    val pick = Chosen.on
    val picked = pick && s.id in Chosen.ids
    Row(
        Modifier.fillMaxWidth().background(if (picked) Hot.copy(alpha = 0.16f) else Color.Transparent).combinedClickable(onLongClick = { buzz.performHapticFeedback(HapticFeedbackType.LongPress); if (pick) Chosen.flip(s.id) else menu() }, onClick = { if (pick) Chosen.flip(s.id) else onClick() }).padding(start = 16.dp, end = 4.dp, top = 7.dp, bottom = 7.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        if (number > 0) Box(Modifier.size(26.dp, 48.dp), Alignment.Center) { if (playing) Bars(on) else Small("$number") }
        else Cover(s, Modifier.size(48.dp), shape = RoundedCornerShape(4.dp))
        Column(Modifier.weight(1f)) {
            Name(s.title, color = if (playing) Hot else Paper, size = 16.sp)
            if (part == null && s.here.isEmpty()) { if (s.artist.isNotEmpty()) Small(s.artist) }
            else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (part == null) Icon(Icons.Rounded.Smartphone, "Only on this phone", Modifier.size(13.dp), Soft) else if (part >= 1f) Icon(Icons.Rounded.CheckCircle, "Downloaded", Modifier.size(14.dp), Mint) else Ring(part)
                Small(s.artist.ifEmpty { "Unknown" })
            }
        }
        tag?.invoke()
        if (playing && number == 0) Bars(on)
        if (pick) Tap(if (picked) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked, if (picked) "Chosen" else "Choose", tint = if (picked) Hot else Soft, size = 23.dp) { Chosen.flip(s.id) }
        else Tap(Icons.Rounded.MoreVert, "More", onClick = menu, size = 21.dp)
    }
}

@Composable private fun Ring(part: Float) = Canvas(Modifier.size(13.dp)) {
    val w = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round)
    drawCircle(Color(0x33FFFFFF), style = w)
    drawArc(Mint, -90f, 360 * part.coerceAtLeast(0.03f), false, style = w)
}

@Composable fun Bars(on: Boolean) {
    if (!on) return Canvas(Modifier.size(17.dp, 15.dp)) { for (i in 0..2) drawRoundRect(Hot, Offset(i * 6.dp.toPx(), size.height * 0.7f), Size(4.dp.toPx(), size.height * 0.3f), CornerRadius(2.dp.toPx())) }
    // (Twenty steps a second. With every frame of the screen, the page and the glass over it would be drawn again each time.)
    val t = remember { mutableFloatStateOf(0f) }
    val life = LocalLifecycleOwner.current
    LaunchedEffect(life) { if (!still) life.whileSeen { while (true) { delay(50); t.floatValue += 0.05f } } }
    Canvas(Modifier.size(17.dp, 15.dp)) {
        for (i in 0..2) { val h = size.height * (0.62f + 0.36f * sin(t.floatValue * (6.4f + i * 1.7f) + i * 2.2f)); drawRoundRect(Hot, Offset(i * 6.dp.toPx(), size.height - h), Size(4.dp.toPx(), h), CornerRadius(2.dp.toPx())) }
    }
}

@Composable fun Heart(id: String, size: androidx.compose.ui.unit.Dp = 24.dp) {
    val c = Here
    val on = id in c.liked
    val buzz = LocalHapticFeedback.current
    val spot = remember { Spot() }
    Tap(if (on) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, if (on) "Unlike" else "Like", m = Modifier.spot(spot), tint = if (on) Hot else Soft, size = size) { buzz.performHapticFeedback(HapticFeedbackType.TextHandleMove); Cloud.like(id, !on); if (!on) { Mood.feel("liked"); hearts(spot.middle, 6) } }
}

/* ---------------- sheets ---------------- */

@Composable fun Choice(icon: ImageVector, text: String, bad: Boolean = false, onClick: () -> Unit) = Line(onClick = { Nav.shut(); onClick() }) { Icon(icon, null, Modifier.size(23.dp), if (bad) Bad else Soft); Name(text, color = if (bad) Bad else Paper) }

/** [player]: opened from the big player. */
@Composable fun SongMenu(s: Song, list: Playlist? = null, player: Boolean = false) = Column(Modifier.verticalScroll(rememberScrollState())) {
    val c = Here
    val saved = Here.saved
    Line { Cover(s, Modifier.size(56.dp)); Column(Modifier.weight(1f)) { Name(s.title, lines = 2); Small(s.artist) }; Heart(s.id) }
    val along = Tune
    val own = s.here.isNotEmpty()
    if (!own) c.people.firstOrNull { it.id == along.along }?.let { f -> Choice(Icons.Rounded.Headphones, "Put in ${f.name.substringBefore(' ')}'s queue") { Cloud.askFor(f.id, s.id); say("Sent to ${f.name.substringBefore(' ')}'s queue.") } }
    if (player) Line(onClick = { Nav.open { Looks() } }) { Icon(Icons.Rounded.Palette, null, Modifier.size(23.dp), Soft); Name("Player look") }
    if (own && mayAdd(c)) Choice(Icons.Rounded.CloudUpload, "Add for everyone") { Upload.add(listOf(s.here.toUri())); say("${s.title} is on its way up.") }
    Choice(Icons.Rounded.Radio, "Start radio") { Deck.radioOf(s) }
    Choice(Icons.Rounded.PlaylistPlay, "Play next") { Deck.playNext(listOf(s)) }
    Choice(Icons.AutoMirrored.Rounded.QueueMusic, "Add to queue") { Deck.playLast(listOf(s)) }
    Line(onClick = { Nav.open { PickList(listOf(s)) } }) { Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, null, Modifier.size(23.dp), Soft); Name("Add to playlist") }
    Choice(Icons.Rounded.Checklist, "Choose several") { Nav.now = false; Chosen.start(listOf(s.id), list?.id) }
    if (list != null) Choice(Icons.Rounded.RemoveCircleOutline, "Remove from this playlist") { Cloud.takeFromList(list.id, s.id) }
    if (c.people.size > 1 && !own) Line(onClick = { Nav.open { SendSong(s) } }) { Icon(Icons.AutoMirrored.Rounded.Send, null, Modifier.size(23.dp), Soft); Name("Send to a friend") }
    if (c.people.size > 1 && !own) Line(onClick = { Nav.open { PickPart(s) } }) { Icon(Icons.Rounded.ContentCut, null, Modifier.size(23.dp), Soft); Name("Send a part of it") }
    if (!own) c.gifts.forEach { (to, g) -> Choice(Icons.Rounded.Favorite, "Hide for ${g.nick.ifEmpty { c.people.firstOrNull { it.id == to }?.name.orEmpty() }}") { addOurs(to, s.id) } }
    if (own) Choice(Icons.Rounded.VisibilityOff, "Don't show it here") { Phone.hide(listOf(s)); say("Hidden. Settings brings it back.") }
    else if (s.id in saved) Choice(Icons.Rounded.CheckCircle, "Remove the download") { Files.forget(listOf(s.id)) } else Choice(Icons.Rounded.Download, "Download") { Files.download(listOf(s)) }
    Choice(Icons.Rounded.Alarm, "Wake me with this song") { Wake.set(Wake.alarm.value.copy(from = "song:${s.id}")); Nav.go(View.Wake) }
    singers(s.artist).take(4).forEach { a -> Choice(Icons.Rounded.Person, "Go to $a") { Nav.go(View.Artist(a)) } }
    if (s.album.isNotEmpty()) Choice(Icons.Rounded.Album, "Go to album") { Nav.go(View.Album(s.album)) }
    if (!own) Line(onClick = { Nav.open { EditSong(s) } }) { Icon(Icons.Rounded.Edit, null, Modifier.size(23.dp), Soft); Name("Edit details") }
    if (!own && s.by == c.me?.id) Line(onClick = { Nav.open { Sure("Delete \"${s.title}\"?", "It goes away for everyone in your cloud, on every device.", "Delete") { Files.forget(listOf(s.id)); Cloud.removeSong(s) } } }) { Icon(Icons.Rounded.Delete, null, Modifier.size(23.dp), Bad); Name("Delete from cloud", color = Bad) }
}

@Composable fun Sure(title: String, text: String, yes: String, act: () -> Unit) = Column(Modifier.padding(horizontal = 22.dp), Arrangement.spacedBy(10.dp)) {
    Title(title, size = 23.sp)
    Small(text, size = 15.sp, lines = 5)
    Row(Modifier.padding(top = 10.dp), Arrangement.spacedBy(10.dp)) { Pill("Cancel", Modifier.weight(1f)) { Nav.shut() }; Pill(yes, Modifier.weight(1f), true) { Nav.shut(); act() } }
}

@Composable fun Check(on: Boolean, set: (Boolean) -> Unit) = Switch(on, set, colors = SwitchDefaults.colors(checkedTrackColor = Hot, checkedThumbColor = OnHot, uncheckedTrackColor = Card2, uncheckedBorderColor = Color.Transparent, uncheckedThumbColor = Soft))
