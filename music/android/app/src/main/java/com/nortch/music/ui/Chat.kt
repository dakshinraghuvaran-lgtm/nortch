package com.nortch.music.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nortch.app.lyrics.LLine
import com.nortch.music.app
import com.nortch.music.cloud.Bell
import com.nortch.music.cloud.Chat
import com.nortch.music.cloud.Cloud
import com.nortch.music.cloud.Fine
import com.nortch.music.cloud.Known
import com.nortch.music.cloud.Member
import com.nortch.music.cloud.Msg
import com.nortch.music.cloud.Note
import com.nortch.music.cloud.Song
import com.nortch.music.cloud.Talk
import com.nortch.music.cloud.both
import com.nortch.music.play.Deck
import com.nortch.music.say
import com.nortch.music.words.Lyrics
import com.nortch.music.words.clock
import com.nortch.music.words.dayTitle
import com.nortch.music.words.hearty
import com.nortch.music.words.loving
import com.nortch.music.words.onlyFaces
import com.nortch.music.words.plain
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// The chat: words, songs, parts of songs and photos, between two. (Windows: src/ui/Chat.jsx.)

/** What to call them: the name somebody gave them, else their first name. */
private fun nameOf(c: Known, m: Member?) = m?.let { c.gifts[it.id]?.nick?.ifEmpty { null } ?: it.name.substringBefore(' ') } ?: "your friend"
private val FACES_FOR = listOf("\u2764\uFE0F", "\uD83D\uDE02", "\uD83E\uDD7A", "\uD83D\uDE2E", "\uD83D\uDD25", "\uD83D\uDC4F")
/** What was begun and not sent yet, per friend. */
private val begun = HashMap<String, String>()

/** What's shown, from the newest down: a message, or the name of a day. */
private sealed interface ChatRow { val key: String }
private class ChatDay(val title: String) : ChatRow { override val key = "d$title" }
/** [end]: the last of several in a row by the same one. [top]: the first of them. */
private class Said(val m: Msg, val end: Boolean, val top: Boolean) : ChatRow { override val key get() = m.id }
private fun rows(all: List<Msg>, now: Long): List<ChatRow> = buildList {
    for (i in all.indices) {
        val m = all[i]
        val day = dayTitle(m.at, now)
        val older = all.getOrNull(i + 1)
        val newer = all.getOrNull(i - 1)
        val begins = older == null || dayTitle(older.at, now) != day
        add(Said(m, newer == null || newer.from != m.from || newer.at - m.at > 600_000 || dayTitle(newer.at, now) != day, begins || older!!.from != m.from || m.at - older.at > 600_000))
        if (begins) add(ChatDay(day))
    }
}
/** Songs that were sent before there was a chat belong to it, too. */
private fun old(n: Note) = Msg(n.id, n.from, n.to, n.at, n.text, n.song, seen = if (n.seen) n.at else 0)
private fun ours(c: Known, id: String) = c.notes.filter { it.kind.isEmpty() && it.song.isNotEmpty() && !hearty(it.text) && (it.from == id || it.to == id) }

@OptIn(ExperimentalFoundationApi::class)
@Composable internal fun ChatPage(id: String) {
    val c = Here
    val who = c.people.firstOrNull { it.id == id }
    val me = c.me?.id.orEmpty()
    val name = nameOf(c, who)
    val states by Chat.state.collectAsStateWithLifecycle()
    val talk = states[id] ?: Talk(id)
    val notes = remember(c.notes, id) { ours(c, id) }
    val all = remember(talk.all, notes) { if (notes.isEmpty()) talk.all else (talk.all + notes.map(::old)).sortedByDescending { it.at } }
    val list = remember(all, Clock.day) { rows(all, System.currentTimeMillis()) }
    val at = remember(all) { all.associateBy { it.id } }
    var text by remember { mutableStateOf(begun[id].orEmpty()) }
    var re by remember { mutableStateOf<Msg?>(null) }
    var photos by remember { mutableStateOf(false) }
    val scroll = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val life = LocalLifecycleOwner.current
    val here = Nav.stack.last() == View.Chat(id)
    DisposableEffect(here) { if (here) { Bell.open = id; Bell.quiet(id) }; onDispose { if (here) { Bell.open = ""; Clip.stop() } } }
    // (Seen is seen: only while it's really in front of somebody.)
    val newest = all.firstOrNull { it.from == id }
    LaunchedEffect(newest?.id, here, life) { if (here) life.whileSeen { Bell.quiet(id); Chat.seen(id); ours(Here, id).filter { it.from == id && !it.seen }.forEach { Cloud.seeNote(it.id) } } }
    // Something new: down to it, if one is there already or said it oneself. And sweet words make hearts fly.
    val first = all.firstOrNull()
    val had = remember { arrayOf(first?.id) }
    LaunchedEffect(first?.id) {
        if (first == null || had[0] == first.id) return@LaunchedEffect
        had[0] = first.id
        if (first.from == me || scroll.firstVisibleItemIndex < 4) scroll.animateScrollToItem(0)
        if (here && System.currentTimeMillis() - first.at < 120_000 && loving(first.text)) rain(if (both(Here)) 9 else 4)
    }
    BackHandler(photos) { photos = false }
    fun send() {
        if (text.isBlank()) { Chat.say(id, "\u2764\uFE0F", re?.id.orEmpty()); hearts(Offset(app.resources.displayMetrics.widthPixels * 0.9f, app.resources.displayMetrics.heightPixels * 0.84f), 6) } else Chat.say(id, text, re?.id.orEmpty())
        text = ""; begun -= id; re = null
    }
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
        Head(who, name, talk.photos.size)
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (all.isEmpty()) First(name, both(c)) { Chat.say(id, it) }
            LazyColumn(Modifier.fillMaxSize(), scroll, reverseLayout = true, contentPadding = PaddingValues(vertical = 10.dp), verticalArrangement = Arrangement.Bottom) {
                items(list, { it.key }, { if (it is Said) (if (it.m.pic.isNotEmpty()) 1 else if (it.m.b > 0) 2 else if (it.m.song.isNotEmpty()) 3 else 4) else 0 }) { r ->
                    when (r) {
                        is ChatDay -> Small(r.title, Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 8.dp), size = 12.5.sp, middle = true)
                        is Said -> Bubble(r, r.m.from == me, name, talk.faces[r.m.id].orEmpty(), at[r.m.re], r.m.re.isNotEmpty(), under(r, all, me, talk.read), Modifier.animateItem(fadeInSpec = tween(160), placementSpec = spring(0.85f, 420f), fadeOutSpec = tween(120)), { re = r.m }, { m -> scope.launch { list.indexOfFirst { it is Said && it.m.id == m }.takeIf { it >= 0 }?.let { scroll.animateScrollToItem(it) } } })
                    }
                }
                item("more") { Earlier(all.isNotEmpty()) }
            }
            val far by remember { derivedStateOf { scroll.firstVisibleItemIndex > 6 } }
            androidx.compose.animation.AnimatedVisibility(far, Modifier.align(Alignment.BottomEnd).padding(14.dp), enter = fadeIn(), exit = fadeOut()) { Tap(Icons.Rounded.KeyboardArrowDown, "To the newest", Modifier.clip(CircleShape).background(Sheet), Paper, 28.dp) { scope.launch { scroll.animateScrollToItem(0) } } }
        }
        AnimatedVisibility(re != null, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            val m = re ?: remember { Msg("", "", "", 0) }
            Row(Modifier.padding(16.dp, 4.dp, 6.dp, 0.dp).fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                Icon(Icons.AutoMirrored.Rounded.Reply, null, Modifier.size(20.dp), Hot)
                Column(Modifier.weight(1f)) { Small(if (m.from == me) "Answering yourself" else "Answering $name", color = Hot, size = 12.5.sp); Small(Bell.line(m, c, false), color = Paper, size = 14.sp) }
                Tap(Icons.Rounded.Close, "Don't answer", size = 20.dp) { re = null }
            }
        }
        Row(Modifier.padding(6.dp, 6.dp, 8.dp, 8.dp).fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
            Tap(Icons.Rounded.Image, "Send a photo", tint = if (photos) Hot else Paper, size = 26.dp, box = 48.dp) { focus.clearFocus(); photos = !photos }
            Tap(Icons.Rounded.MusicNote, "Send a song", tint = Paper, size = 26.dp, box = 48.dp) { focus.clearFocus(); photos = false; Nav.open { SongFor(id, re?.id.orEmpty()) { re = null } } }
            Field(text, { text = it.take(4000); begun[id] = text }, Modifier.weight(1f).padding(horizontal = 4.dp).onFocusChanged { if (it.isFocused) photos = false }, "Message $name", 0, KeyboardOptions(KeyboardCapitalization.Sentences), shape = RoundedCornerShape(25.dp))
            val some = text.isNotBlank()
            Box(Modifier.padding(start = 4.dp).size(48.dp).clip(CircleShape).background(if (some) Hot else Color.Transparent).clickable(onClickLabel = if (some) "Send" else "Send a heart") { send() }, Alignment.Center) {
                Icon(if (some) Icons.AutoMirrored.Rounded.Send else Icons.Rounded.Favorite, if (some) "Send" else "Send a heart", Modifier.size(if (some) 23.dp else 27.dp), if (some) OnHot else Hot)
            }
        }
        AnimatedVisibility(photos, enter = expandVertically(spring(0.9f, 380f)), exit = shrinkVertically()) { PhotoPanel(id, Modifier.height(340.dp).background(Color(0x40000000)), { re?.id.orEmpty() }) { re = null } }
    }
}

/** What's under the last of several: when it was, and whether mine was seen. */
private fun under(r: Said, all: List<Msg>, me: String, read: Long): String {
    if (r.m.bad) return "Not sent. Tap it to try again."
    if (r.m.sending) return if (r.m.pic.isNotEmpty() && r.m.part < 1f) "Sending\u2026" else if (Cloud.online.value) "Sending\u2026" else "Goes when there's internet"
    val mine = r.m.from == me
    val last = mine && all.firstOrNull { it.from == me }?.id == r.m.id
    if (!r.end && !last) return ""
    return hour(r.m.at) + if (last) (if (r.m.at <= read || r.m.seen > 0) " \u00b7 Seen" else " \u00b7 Sent") else ""
}

@Composable private fun Head(who: Member?, name: String, photos: Int) {
    val c = Here
    val song by remember(who?.id) { derivedStateOf { Clock.now; Here.members.firstOrNull { it.id == who?.id }?.let { live(it, Here.song) } } }
    Row(Modifier.fillMaxWidth().padding(6.dp, 6.dp, 8.dp, 8.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
        Tap(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = Paper) { Nav.back() }
        Person(who, 42.dp)
        Column(Modifier.weight(1f).padding(start = 8.dp)) { Name(name, size = 17.sp); Small(song?.let { "\u266B ${it.title}" } ?: who?.user?.takeIf { it.isNotEmpty() }?.let { "@$it" } ?: "", color = if (song != null) Hot else Soft) }
        if (song != null && who != null && Tune.along != who.id) Tap(Icons.Rounded.Headphones, "Listen together", tint = Paper) { together(who) }
        if (who != null && both(c)) LoveButton(who)
        if (photos > 0 && who != null) Tap(Icons.Rounded.PhotoLibrary, "Your photos", tint = Paper) { Nav.go(View.Photos(who.id)) }
    }
    if (nowSong() != null) Island(Modifier.padding(horizontal = 10.dp))
}

/** Before anything was said. */
@OptIn(ExperimentalLayoutApi::class)
@Composable private fun First(name: String, two: Boolean, say: (String) -> Unit) = Column(Modifier.fillMaxSize().padding(horizontal = 26.dp), Arrangement.spacedBy(12.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
    Face(if (two) "hearts" else "hi", size = 32.sp)
    Title("Only you and $name", size = 24.sp, lines = 2)
    Small("Words, songs, the best part of a song, and photos. Nobody else can read it.", size = 15.sp, lines = 3, middle = true)
    FlowRow(Modifier.padding(top = 6.dp), Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), Arrangement.spacedBy(8.dp)) {
        (if (two) listOf("Hiiii \u2661", "Miss youuu", "Good morninggg \u2600\uFE0F", "Our song? \uD83E\uDD7A") else listOf("Heyyy", "This songgg \uD83D\uDD25", "What are you listening to?")).forEach { t -> Box(Modifier.clip(CircleShape).background(Card2).clickable { say(t) }.padding(16.dp, 11.dp)) { Name(t, size = 15.sp) } }
    }
}

/** Scrolled all the way up: what was said before that. */
@Composable private fun Earlier(some: Boolean) {
    if (!some) return
    var over by remember { mutableStateOf(false) }
    var n by remember { mutableIntStateOf(0) }
    LaunchedEffect(n) { if (!over) { val r = Chat.earlier(); if (r == false) over = true else if (r == true) { delay(300); n++ } } }
    Spacer(Modifier.height(if (over) 4.dp else 30.dp))
}

/* ---------------- one message ---------------- */

@OptIn(ExperimentalFoundationApi::class)
@Composable private fun Bubble(r: Said, mine: Boolean, name: String, faces: Map<String, String>, to: Msg?, answers: Boolean, under: String, m: Modifier, answer: () -> Unit, show: (String) -> Unit) {
    val x = r.m
    val c = Here
    val buzz = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val pull = remember { Animatable(0f) }
    val spot = remember { Spot() }
    val far = 58.dp
    val menu = { buzz.performHapticFeedback(HapticFeedbackType.LongPress); Nav.open { MsgMenu(x, mine, name, answer) } }
    val heart = { buzz.performHapticFeedback(HapticFeedbackType.LongPress); if (faces[c.me?.id] != FACES_FOR[0]) hearts(spot.middle, 6); Chat.react(x, FACES_FOR[0]) }
    fun touch(tap: () -> Unit) = Modifier.combinedClickable(onClick = { if (x.bad) Chat.again(x) else tap() }, onLongClick = menu, onDoubleClick = heart)
    val big = 20.dp
    val small = 6.dp
    val shape = if (mine) RoundedCornerShape(big, if (r.top) big else small, if (r.end) big else small, big) else RoundedCornerShape(if (r.top) big else small, big, big, if (r.end) big else small)
    val back: Brush = if (mine) Brush.linearGradient(listOf(Hot, lerp(Hot, theme.top ?: Color(0xFFFF4F86), 0.34f))) else SolidColor(Card2)
    val ink = if (mine) OnHot else Paper
    Column(
        m.fillMaxWidth().padding(start = if (mine) 54.dp else 12.dp, end = if (mine) 12.dp else 54.dp, top = if (r.top) 7.dp else 2.dp)
            // To the right: answer this one.
            .draggable(rememberDraggableState { by -> scope.launch { val was = pull.value; pull.snapTo((was + by * 0.6f).coerceIn(0f, 190f)) } }, Orientation.Horizontal, onDragStopped = { if (pull.value > 90f) { buzz.performHapticFeedback(HapticFeedbackType.TextHandleMove); answer() }; pull.animateTo(0f, spring(0.8f, 500f)) })
            .graphicsLayer { translationX = pull.value },
        horizontalAlignment = if (mine) Alignment.End else Alignment.Start,
    ) {
        if (answers) Row(Modifier.padding(bottom = 3.dp).clip(RoundedCornerShape(14.dp)).background(Card).clickable(enabled = to != null) { to?.let { show(it.id) } }.padding(11.dp, 7.dp).height(IntrinsicSize.Min), Arrangement.spacedBy(9.dp)) {
            Box(Modifier.width(3.dp).fillMaxHeight().clip(CircleShape).background(Hot))
            if (to != null && to.pic.isNotEmpty()) Photo(to.pic, to.tiny, Fine.Small, Modifier.size(34.dp).clip(RoundedCornerShape(8.dp)))
            Column { if (to != null) Small(if (to.from == c.me?.id) "You" else name, color = Hot, size = 12.sp); Small(if (to == null) "Something that's gone" else Bell.line(to, c, false), color = Soft, size = 13.5.sp) }
        }
        Box(Modifier.spot(spot).padding(bottom = if (faces.isEmpty()) 0.dp else 15.dp)) {
            val s = if (x.song.isEmpty()) null else c.song[x.song]
            when {
                x.pic.isNotEmpty() -> Picture(x, shape, touch { Big1.on = (if (mine) x.to else x.from) to x.id })
                x.song.isNotEmpty() && s == null -> Column(Modifier.clip(shape).background(Card2).then(touch { }).padding(15.dp, 11.dp)) { Name(if (c.loaded) "This song isn't in the cloud anymore" else "A song\u2026", color = Soft, lines = 2); if (x.text.isNotEmpty()) Words(x.text, Paper) }
                s != null && x.b > 0 -> Part(x, s, shape, touch { playPart(x, s) })
                s != null -> Column(Modifier.widthIn(max = 290.dp).clip(shape).background(back).then(touch { Deck.play(listOf(s), s.id, "From $name") }).padding(9.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(11.dp), verticalAlignment = Alignment.CenterVertically) {
                        Cover(s, Modifier.size(58.dp), shape = RoundedCornerShape(13.dp))
                        Column(Modifier.weight(1f, false)) { Name(s.title, color = ink, size = 15.5.sp, lines = 2); Small(s.artist, color = ink.copy(alpha = 0.75f)) }
                        Icon(Icons.Rounded.PlayArrow, "Play", Modifier.padding(end = 4.dp).size(30.dp), ink)
                    }
                    if (x.text.isNotEmpty()) Words(x.text, ink, Modifier.padding(6.dp, 9.dp, 6.dp, 3.dp))
                }
                onlyFaces(x.text) -> Text(x.text, Modifier.clip(RoundedCornerShape(16.dp)).then(touch { }).padding(4.dp, 2.dp), fontSize = 44.sp, lineHeight = 52.sp)
                else -> Box(Modifier.clip(shape).background(back).then(touch { }).padding(15.dp, 10.dp)) { Words(x.text, ink) }
            }
            if (faces.isNotEmpty()) Row(Modifier.align(if (mine) Alignment.BottomStart else Alignment.BottomEnd).offset(if (mine) 8.dp else (-8).dp, 15.dp).clip(CircleShape).background(Sheet).clickable(onClickLabel = "Who") { menu() }.padding(8.dp, 3.dp), Arrangement.spacedBy(2.dp)) { faces.values.distinct().forEach { Text(it, fontSize = 15.sp, lineHeight = 20.sp) }; if (faces.size > 1 && faces.values.distinct().size == 1) Small("2", size = 13.sp, color = Paper) }
        }
        if (under.isNotEmpty()) Small(under, Modifier.padding(6.dp, 3.dp, 6.dp, 4.dp), if (x.bad) Bad else Soft, 11.5.sp)
    }
}

/** Words of a message. Links can be opened. */
@Composable private fun Words(t: String, color: Color, m: Modifier = Modifier) = Text(t, m, color, fontSize = 16.sp, lineHeight = 21.5.sp, fontFamily = Body)

@Composable private fun Picture(x: Msg, shape: RoundedCornerShape, touch: Modifier) {
    val k = if (x.w > 0 && x.h > 0) (x.w / x.h.toFloat()).coerceIn(0.58f, 1.9f) else 1f
    Box(Modifier.width(if (k < 0.9f) 216.dp else 262.dp).aspectRatio(k).clip(shape).background(Card2).then(touch).semantics { contentDescription = "Photo" }, Alignment.Center) {
        Photo(x.pic, x.tiny, Fine.Middle, Modifier.fillMaxSize())
        if (x.bad) Box(Modifier.fillMaxSize().background(Color(0x99000000)), Alignment.Center) { Icon(Icons.Rounded.Refresh, "Try again", Modifier.size(38.dp), Color.White) }
        // How much of it is there already.
        else if (x.sending && x.part < 1f) Canvas(Modifier.size(52.dp)) { drawCircle(Color(0x99000000)); val p = 9.dp.toPx(); drawArc(Color.White, -90f, 360f * x.part.coerceAtLeast(0.04f), false, Offset(p, p), Size(size.width - 2 * p, size.height - 2 * p), style = Stroke(3.5.dp.toPx(), cap = StrokeCap.Round)) }
    }
}

private val heard = HashMap<String, List<LLine>>()
private fun playPart(x: Msg, s: Song) { if (Clip.on == x.id) Clip.stop() else Clip.play(x.id, s, x.a, x.b) }
/** A part of a song: its words light up while it plays, and the face sings. */
@Composable private fun Part(x: Msg, s: Song, shape: RoundedCornerShape, touch: Modifier) {
    val on = Clip.on == x.id
    val lines by produceState(heard[s.id], s.id) { if (value == null) { delay(150); value = Lyrics.linesOf(s).also { heard[s.id] = it } } }
    // (The line that's being sung when it begins belongs to it.)
    val some = remember(lines) { lines.orEmpty().filter { it.text.isNotBlank() && it.t >= x.a - 50 && it.t < x.b - 50 }.take(8) }
    val now = if (on && !Clip.wait) rowAt(some, Clip.at + 150) else -1
    val dark = deep(s.color, 0.1f)
    Column(Modifier.widthIn(max = 300.dp).clip(shape).background(Brush.linearGradient(listOf(lerp(dark, Color(s.color).copy(alpha = 1f), 0.35f), dark))).then(touch).padding(12.dp), Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(11.dp), verticalAlignment = Alignment.CenterVertically) {
            Cover(s, Modifier.size(46.dp), shape = RoundedCornerShape(11.dp))
            Column(Modifier.weight(1f)) { Name(s.title, color = Color.White); Small("${clock(x.a)} to ${clock(x.b)}", color = Color(0xB3FFFFFF)) }
            Box(Modifier.size(44.dp), Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) { drawCircle(Color(0x33FFFFFF)); if (on) { val p = 2.dp.toPx(); drawArc(Color.White, -90f, 360f * ((Clip.at - x.a) / (x.b - x.a).coerceAtLeast(1).toFloat()).coerceIn(0f, 1f), false, Offset(p, p), Size(size.width - 2 * p, size.height - 2 * p), style = Stroke(3.dp.toPx(), cap = StrokeCap.Round)) } }
                Icon(if (on) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (on) "Stop" else "Hear this part", Modifier.size(25.dp), Color.White)
            }
        }
        if (some.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(4.dp)) { some.forEachIndexed { i, l -> Title(l.text, size = 17.sp, lines = 3, color = if (now < 0 || i == now) Color.White else Color(0x73FFFFFF)) } }
        if (on && !Clip.wait) Face("sings", size = 19.sp, color = Color.White)
        if (x.text.isNotEmpty()) Words(x.text, Color.White)
        Small("Play the whole song", Modifier.clip(CircleShape).clickable { Clip.stop(); Deck.play(listOf(s), s.id, "From the chat") }.padding(vertical = 4.dp), Color(0xCCFFFFFF), 13.sp)
    }
}

/** Held down. */
@Composable private fun MsgMenu(m: Msg, mine: Boolean, name: String, answer: () -> Unit) = Column {
    val c = Here
    val s = c.song[m.song]
    // (What was sent before there was a chat has no faces.)
    val new = m.id.startsWith("~")
    val states by Chat.state.collectAsStateWithLifecycle()
    val had = states[if (mine) m.to else m.from]?.faces?.get(m.id)?.get(c.me?.id)
    if (new && !m.sending) Row(Modifier.fillMaxWidth().padding(14.dp, 0.dp, 14.dp, 8.dp), Arrangement.SpaceBetween) { FACES_FOR.forEach { f -> Box(Modifier.size(50.dp).clip(CircleShape).background(if (had == f) Hot.copy(alpha = 0.4f) else Card2).clickable(onClickLabel = f) { Nav.shut(); Chat.react(m, f) }, Alignment.Center) { Text(f, fontSize = 25.sp, lineHeight = 30.sp) } } }
    if (m.bad) Choice(Icons.Rounded.Refresh, "Try again") { Chat.again(m) }
    if (!m.sending) Choice(Icons.AutoMirrored.Rounded.Reply, "Answer this", onClick = answer)
    if (m.text.isNotEmpty()) Choice(Icons.Rounded.ContentCopy, "Copy") { app.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Message", m.text)); say("Copied.") }
    if (s != null) { Choice(Icons.Rounded.PlayArrow, "Play the song") { Deck.play(listOf(s), s.id, "From the chat") }; Choice(Icons.Rounded.ContentCut, "Send a part of it") { Nav.open { PickPart(s, if (mine) m.to else m.from) } } }
    if (m.pic.isNotEmpty()) Choice(Icons.Rounded.Download, "Save it on this phone") { keepPhoto(m) }
    if (mine) Choice(Icons.Rounded.Delete, "Take it back", true) { if (new) Chat.take(m) else Cloud.dropNote(m.id) }
    Small(if (mine) "You, ${dayTitle(m.at, System.currentTimeMillis())} ${hour(m.at)}" else "$name, ${dayTitle(m.at, System.currentTimeMillis())} ${hour(m.at)}", Modifier.padding(20.dp, 8.dp))
}

/* ---------------- sending something from elsewhere ---------------- */

/** A song for the chat: a tap sends it; the scissors, a part of it. */
@Composable private fun SongFor(to: String, re: String, done: () -> Unit) = Column {
    val c = Here
    var q by remember { mutableStateOf("") }
    val now = nowSong()?.takeIf { it.here.isEmpty() }
    val some = remember(q, c.shared, now?.id) { plain(q).let { t -> if (t.isEmpty()) (listOfNotNull(now) + c.plays.asSequence().mapNotNull { c.song[it.song] }.filter { it.here.isEmpty() }.take(200) + c.shared).distinctBy { it.id }.take(60) else c.shared.filter { t in it.find.first || t in it.find.second }.take(60) } }
    Field(q, { q = it }, Modifier.padding(20.dp, 4.dp, 20.dp, 4.dp), "Which song?", before = { Icon(Icons.Rounded.Search, null, Modifier.size(22.dp), Soft) }, shape = CircleShape)
    LazyColumn(Modifier.height(430.dp)) {
        if (some.isEmpty()) item { Small(if (c.shared.isEmpty()) "No songs in the cloud yet." else "No song like that.", Modifier.padding(20.dp), size = 15.sp) }
        items(some, { it.id }) { s -> Row(Modifier.fillMaxWidth().clickable(onClickLabel = "Send it") { Nav.shut(); Chat.song(to, s.id, re = re); done() }.padding(20.dp, 9.dp, 8.dp, 9.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) { Cover(s, Modifier.size(48.dp)); Column(Modifier.weight(1f)) { Name(s.title); Small(if (s.id == now?.id) "Playing now" else s.artist, color = if (s.id == now?.id) Hot else Soft) }; Tap(Icons.Rounded.ContentCut, "Send a part of it", tint = Paper, size = 22.dp) { Nav.open { PickPart(s, to, re) }; done() } } }
    }
}

/** From any song's menu. */
@Composable fun SendSong(s: Song) = Column(Modifier.padding(horizontal = 22.dp), Arrangement.spacedBy(12.dp)) {
    val c = Here
    val friends = c.people.filter { it.id != c.me?.id }
    var to by remember { mutableStateOf(friends.singleOrNull()?.id ?: dear(c)?.id) }
    var text by remember { mutableStateOf("") }
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) { Cover(s, Modifier.size(58.dp), shape = RoundedCornerShape(12.dp)); Title("Send ${s.title}", Modifier.weight(1f), 22.sp, 2) }
    if (friends.isEmpty()) return@Column Small("Nobody else is in your cloud yet.", size = 15.sp)
    Who(friends, to) { to = it }
    Field(text, { text = it.take(1000) }, hint = "This one made me think of you", lines = 2)
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Pill("Only a part", Modifier.weight(1f), icon = Icons.Rounded.ContentCut) { Nav.open { PickPart(s) } }
        Pill("Send", Modifier.weight(1f), true, Icons.AutoMirrored.Rounded.Send, to != null) { Nav.shut(); Chat.song(to!!, s.id, text); say("Sent to ${friends.first { it.id == to }.name.substringBefore(' ')}.") }
    }
}

/** Photos (or words) that were shared with the app: into whose chat? */
@Composable internal fun SendTo(photos: List<Uri>, words: String = "") = Column(Modifier.padding(horizontal = 22.dp), Arrangement.spacedBy(12.dp)) {
    val c = Here
    val friends = c.people.filter { it.id != c.me?.id }
    Title(if (words.isNotEmpty()) "Send this to" else if (photos.size == 1) "Send this photo to" else "Send ${photos.size} photos to", size = 23.sp)
    if (words.isNotEmpty()) Small(words, size = 15.sp, lines = 3)
    if (friends.isEmpty()) return@Column Small("Nobody else is in your cloud yet.", size = 15.sp)
    friends.forEach { m -> Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Card2).clickable { Nav.shut(); if (words.isNotEmpty()) Chat.say(m.id, words) else Chat.photos(m.id, photos); Nav.go(View.Chat(m.id)) }.padding(12.dp, 10.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Person(m, 40.dp); Name(nameOf(c, m), Modifier.weight(1f)); Icon(Icons.AutoMirrored.Rounded.Send, null, Modifier.size(22.dp), Hot) } }
}

/* ---------------- on the other pages ---------------- */

/** One chat in short: who, what was said last, and what's new. */
@Composable internal fun ChatCard(m: Member, t: Talk?, m2: Modifier = Modifier) {
    val c = Here
    val name = nameOf(c, m)
    val last = t?.last
    val n = t?.unread ?: 0
    val dear = both(c) && dear(c)?.id == m.id
    Row(m2.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(if (n > 0) Brush.linearGradient(listOf(Hot.copy(alpha = 0.44f), Card2)) else SolidColor(Card)).clickable(onClickLabel = "Open the chat") { Nav.go(View.Chat(m.id)) }.padding(13.dp, 12.dp), Arrangement.spacedBy(13.dp), Alignment.CenterVertically) {
        Person(m, 46.dp)
        Column(Modifier.weight(1f)) {
            Name(if (n > 1) "$name \u00b7 $n new" else name, size = 16.sp)
            Small(if (last == null) (if (dear) "Say something sweeet \u2661" else "Say hi") else Bell.line(last, c).ifEmpty { "A message" }, color = if (n > 0) Paper else Soft, size = 14.sp, lines = if (n > 0) 2 else 1)
        }
        if (last != null && last.pic.isNotEmpty()) Photo(last.pic, last.tiny, Fine.Small, Modifier.size(50.dp).clip(RoundedCornerShape(12.dp)))
        else if (last != null && last.song.isNotEmpty() && c.song[last.song] != null) Cover(c.song[last.song], Modifier.size(50.dp), shape = RoundedCornerShape(12.dp))
        else Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(24.dp), Soft)
    }
}
/** On the first page: what's new; and for the two it was made for, always their chat. */
@Composable internal fun Chats() {
    val c = Here
    val all by Chat.state.collectAsStateWithLifecycle()
    val sweet = if (both(c)) dear(c) else null
    val show = remember(all, c.people, sweet?.id) { (listOfNotNull(sweet) + c.people.filter { (all[it.id]?.unread ?: 0) > 0 }.sortedByDescending { all[it.id]?.last?.at ?: 0 }).distinctBy { it.id }.take(4) }
    if (show.isNotEmpty()) Column(Modifier.padding(16.dp, 0.dp, 16.dp, 12.dp), Arrangement.spacedBy(8.dp)) { show.forEach { ChatCard(it, all[it.id]) } }
}
/** Something new that nobody looked at yet. */
@Composable internal fun newMessages(): Boolean { val all by Chat.state.collectAsStateWithLifecycle(); return all.values.any { it.unread > 0 } }

/** A message while the app is open somewhere else: it looks in from the top. */
@Composable fun MessageComes(m: Modifier = Modifier) {
    val come by Bell.here.collectAsStateWithLifecycle()
    var show by remember { mutableStateOf<Msg?>(null) }
    val buzz = LocalHapticFeedback.current
    LaunchedEffect(come?.id) {
        val x = come ?: return@LaunchedEffect
        if (Nav.stack.last() == View.Chat(x.from) && !Nav.now) { Bell.here.value = null; return@LaunchedEffect }
        show = x
        buzz.performHapticFeedback(HapticFeedbackType.LongPress)
        if (loving(x.text) && both(Here)) rain(6)
        delay(4600)
        if (Bell.here.value?.id == x.id) Bell.here.value = null
        show = null
    }
    AnimatedVisibility(show != null, m.statusBarsPadding().padding(12.dp, 8.dp), enter = slideInVertically(spring(0.8f, 420f)) { -it * 2 }, exit = slideOutVertically { -it * 2 }) {
        // (It still says it while it leaves.)
        val keep = remember { arrayOfNulls<Msg>(1) }
        show?.let { keep[0] = it }
        val x = keep[0] ?: return@AnimatedVisibility
        val c = Here
        val who = c.people.firstOrNull { it.id == x.from }
        val line = Bell.line(x, c, false)
        if (line.isNotEmpty()) Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Sheet).background(Hot.copy(alpha = 0.16f)).clickable { Bell.here.value = null; show = null; Nav.now = false; Nav.shut(); Nav.go(View.Chat(x.from)) }.padding(12.dp, 10.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Person(who, 42.dp)
            Column(Modifier.weight(1f)) { Name(nameOf(c, who)); Small(line, color = Paper, size = 14.5.sp, lines = 2) }
            if (x.pic.isNotEmpty()) Photo(x.pic, x.tiny, Fine.Small, Modifier.size(46.dp).clip(RoundedCornerShape(11.dp)))
        }
    }
}
