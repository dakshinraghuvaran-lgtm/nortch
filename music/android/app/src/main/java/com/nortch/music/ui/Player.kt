package com.nortch.music.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Nightlight
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import com.nortch.app.lyrics.LLine
import com.nortch.music.Prefs
import com.nortch.music.cloud.Cloud
import com.nortch.music.cloud.Song
import com.nortch.music.play.Deck
import com.nortch.music.say
import com.nortch.music.words.Lyrics
import com.nortch.music.words.clock
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable fun nowSong(): Song? {
    val d by Deck.state.collectAsStateWithLifecycle()
    val c by Cloud.state.collectAsStateWithLifecycle()
    return d.song?.let { c.song[it] }
}
/** Where the song is. [every] ms while it plays; 0: every frame. Read it where it's drawn. */
@Composable fun position(every: Long): State<Long> {
    val d by Deck.state.collectAsStateWithLifecycle()
    return produceState(Deck.player.currentPosition, d.on, d.song, every) {
        while (true) {
            value = Deck.player.currentPosition
            if (every == 0L && d.on) withFrameMillis { } else delay(if (d.on) every.coerceAtLeast(30) else 400)
        }
    }
}

/* ---------------- the island ---------------- */

@Composable fun Island(m: Modifier = Modifier) {
    val s = nowSong() ?: return
    val d by Deck.state.collectAsStateWithLifecycle()
    val at = position(500)
    val scope = rememberCoroutineScope()
    val x = remember { Animatable(0f) }
    Box(
        m.fillMaxWidth().padding(horizontal = 10.dp).offset { IntOffset(x.value.roundToInt(), 0) }.clip(RoundedCornerShape(26.dp)).background(Color(0xFF050507)).clickable { Nav.now = true }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(onDragEnd = { val go = x.value; scope.launch { x.animateTo(0f, spring(0.7f, 500f)) }; if (go < -110) Deck.next() else if (go > 110) Deck.previous() }) { c, by -> c.consume(); scope.launch { x.snapTo((x.value + by * 0.6f).coerceIn(-260f, 260f)) } }
            }
            .pointerInput(Unit) { var up = 0f; detectVerticalDragGestures(onDragStart = { up = 0f }) { c, by -> c.consume(); up += by; if (up < -40) Nav.now = true } },
    ) {
        val tint = Color(s.color)
        Canvas(Modifier.matchParentSize()) {
            drawRect(Brush.horizontalGradient(listOf(tint.copy(alpha = 0.45f), Color.Transparent), 0f, size.width * 0.7f))
            val w = size.width - 40.dp.toPx()
            val y = size.height - 2.5.dp.toPx()
            drawRoundRect(Color(0x26FFFFFF), Offset(20.dp.toPx(), y), Size(w, 2.5.dp.toPx()))
            drawRoundRect(Paper, Offset(20.dp.toPx(), y), Size(w * (at.value / s.ms.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f), 2.5.dp.toPx()), CornerRadius(4f))
        }
        Row(Modifier.padding(start = 9.dp, end = 10.dp, top = 9.dp, bottom = 10.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Cover(s.cover, Modifier.size(46.dp), shape = RoundedCornerShape(16.dp))
            Column(Modifier.weight(1f)) { Name(s.title); Small(s.artist) }
            Heart(s.id, 22.dp)
            Round(if (d.on) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (d.on) "Pause" else "Play", 40.dp, d.wait) { Deck.toggle() }
        }
    }
}

/* ---------------- the whole screen ---------------- */

@Composable fun NowPlaying() {
    val s = nowSong()
    if (s == null) { LaunchedEffect(Unit) { Nav.now = false }; return }
    val d by Deck.state.collectAsStateWithLifecycle()
    val pull = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    DisposableEffect(Nav.side, d.on) { view.keepScreenOn = Nav.side == "lyrics" && d.on; onDispose { view.keepScreenOn = false } }
    LaunchedEffect(s.id) { Lyrics.show(s) }
    val drag = Modifier.pointerInput(Unit) {
        detectVerticalDragGestures(onDragEnd = { if (pull.value > 260) Nav.now = false else scope.launch { pull.animateTo(0f) } }, onDragCancel = { scope.launch { pull.animateTo(0f) } }) { c, by -> c.consume(); scope.launch { pull.snapTo((pull.value + by).coerceAtLeast(0f)) } }
    }
    val back by androidx.compose.animation.animateColorAsState(Color(s.color), androidx.compose.animation.core.tween(900), label = "back")
    Box(Modifier.fillMaxSize().offset { IntOffset(0, pull.value.roundToInt()) }.background(Color(0xFF0A090D)).clickable(null, null) {}) {
        Canvas(Modifier.fillMaxSize()) { drawRect(Brush.verticalGradient(listOf(back.copy(alpha = 0.78f), back.copy(alpha = 0.3f), Color.Transparent))) }
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(drag.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Tap(Icons.Rounded.KeyboardArrowDown, "Close", tint = Paper, size = 30.dp) { Nav.now = false }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) { Small("Playing from", size = 12.sp); Name(d.from.ifEmpty { "Your music" }, size = 13.5.sp) }
                Tap(Icons.Rounded.MoreVert, "More", tint = Paper) { Nav.open { SongMenu(s) } }
            }
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val high = maxHeight
                val wide = maxWidth
                when (Nav.side) {
                    "song" -> Box(drag.fillMaxSize().pointerInput(Unit) { var x = 0f; detectHorizontalDragGestures(onDragStart = { x = 0f }, onDragEnd = { if (x < -120) Deck.next() else if (x > 120) Deck.previous() }) { c, by -> c.consume(); x += by } }, Alignment.Center) {
                        Cover(s.cover, Modifier.padding(horizontal = 26.dp, vertical = 10.dp).then(if (high < wide) Modifier.height(high) else Modifier.fillMaxWidth()).aspectRatio(1f), true, RoundedCornerShape(26.dp))
                    }
                    "queue" -> Queue()
                    else -> LyricsView(s)
                }
            }
            Column(Modifier.padding(horizontal = 24.dp)) {
                Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Title(s.title, size = 23.sp, lines = 1); Small(s.artist, color = Color(0xB3FFFFFF), size = 15.sp) }; Heart(s.id, 27.dp) }
                Seek(s)
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    Tap(Icons.Rounded.Shuffle, "Shuffle", tint = if (d.shuffle) Hot else Color(0xB3FFFFFF)) { Deck.shuffle(!d.shuffle) }
                    Tap(Icons.Rounded.SkipPrevious, "Previous", tint = Paper, size = 38.dp, box = 56.dp) { Deck.previous() }
                    Round(if (d.on) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (d.on) "Pause" else "Play", 70.dp, d.wait) { Deck.toggle() }
                    Tap(Icons.Rounded.SkipNext, "Next", tint = Paper, size = 38.dp, box = 56.dp) { Deck.next() }
                    Tap(if (d.repeat == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat, "Repeat", tint = if (d.repeat != Player.REPEAT_MODE_OFF) Hot else Color(0xB3FFFFFF)) { Deck.repeat() }
                }
                Row(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 14.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    Tabs(listOf("song" to "Song", "lyrics" to "Lyrics", "queue" to "Queue"), Nav.side) { Nav.side = it }
                    Tap(Icons.Rounded.Nightlight, "Sleep timer", tint = if (d.sleep != 0L) Hot else Color(0xB3FFFFFF)) { Nav.open { Sleep() } }
                }
            }
        }
    }
}

@Composable private fun Seek(s: Song) {
    val at = position(250)
    var held by remember(s.id) { mutableFloatStateOf(-1f) }
    val length = remember(s.id, at.value / 2000) { Deck.player.duration.takeIf { it > 0 } ?: s.ms }.coerceAtLeast(1)
    Canvas(
        Modifier.fillMaxWidth().height(34.dp).semantics { contentDescription = "Where the song is" }.pointerInput(s.id, length) {
            awaitEachGesture {
                val f = awaitFirstDown()
                f.consume()
                held = (f.position.x / size.width).coerceIn(0f, 1f)
                horizontalDrag(f.id) { it.consume(); held = (it.position.x / size.width).coerceIn(0f, 1f) }
                Deck.seek((held * length).toLong())
                held = -1f
            }
        },
    ) {
        val p = if (held >= 0) held else (at.value / length.toFloat()).coerceIn(0f, 1f)
        val h = (if (held >= 0) 7.dp else 4.dp).toPx()
        val r = CornerRadius(h / 2)
        drawRoundRect(Color(0x33FFFFFF), Offset(0f, center.y - h / 2), Size(size.width, h), r)
        drawRoundRect(Paper, Offset(0f, center.y - h / 2), Size(size.width * p, h), r)
        drawCircle(Paper, (if (held >= 0) 9.dp else 6.dp).toPx(), Offset(size.width * p, center.y))
    }
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) { Small(clock(if (held >= 0) (held * length).toLong() else at.value), color = Color(0xB3FFFFFF), size = 12.sp); Small(clock(length), color = Color(0xB3FFFFFF), size = 12.sp) }
}

@Composable private fun Sleep() = Column {
    val d by Deck.state.collectAsStateWithLifecycle()
    Title("Sleep timer", Modifier.padding(horizontal = 20.dp, vertical = 6.dp), 23.sp)
    if (d.sleep != 0L) Line(onClick = { Nav.shut(); Deck.sleepIn(0) }) { Name(if (d.sleep < 0) "Turn off (stops after this song)" else "Turn off (${((d.sleep - System.currentTimeMillis()) / 60000 + 1).coerceAtLeast(1)} min left)", color = Hot) }
    listOf(10, 20, 30, 45, 60, 90).forEach { n -> Line(onClick = { Nav.shut(); Deck.sleepIn(n); say("Stops in $n minutes.") }) { Name("$n minutes") } }
    Line(onClick = { Nav.shut(); Deck.sleepIn(-1); say("Stops after this song.") }) { Name("After this song") }
}

/* ---------------- what's next ---------------- */

@Composable private fun Queue() {
    val d by Deck.state.collectAsStateWithLifecycle()
    val c by Cloud.state.collectAsStateWithLifecycle()
    val next = d.ids.subList((d.index + 1).coerceAtMost(d.ids.size), d.ids.size)
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 8.dp)) {
        item { Title(if (next.isEmpty()) "This is the last song" else "Next", Modifier.padding(horizontal = 24.dp, vertical = 8.dp), 20.sp) }
        itemsIndexed(next) { i, id ->
            val s = c.song[id] ?: return@itemsIndexed
            Row(Modifier.fillMaxWidth().clickable { Deck.goTo(d.index + 1 + i) }.padding(start = 24.dp, end = 12.dp, top = 6.dp, bottom = 6.dp), Arrangement.spacedBy(13.dp), Alignment.CenterVertically) {
                Cover(s.cover, Modifier.size(44.dp)); Column(Modifier.weight(1f)) { Name(s.title); Small(s.artist, color = Color(0xA6FFFFFF)) }
                Tap(Icons.Rounded.Close, "Remove", size = 19.dp) { Deck.drop(d.index + 1 + i) }
            }
        }
    }
}

/* ---------------- lyrics ---------------- */

@Composable private fun LyricsView(s: Song) {
    val w by Lyrics.state.collectAsStateWithLifecycle()
    Box(Modifier.fillMaxSize()) {
        when {
            w.song != s.id || w.state == "load" -> Note("Looking for the lyrics…")
            w.state == "found" && w.synced -> Timed(w.lines)
            w.state == "found" -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp, 12.dp, 60.dp, 30.dp)) { Text(w.plain, color = Paper, fontFamily = Body, fontWeight = FontWeight.Medium, fontSize = 19.sp, lineHeight = 32.sp); if (!w.mine) Small("From ${w.source}", Modifier.padding(top = 18.dp), Color(0x80FFFFFF)) }
            w.state == "instrumental" -> Note("No words in this one. Just listen.")
            else -> Note(if (w.state == "offline") "No internet, so no lyrics right now. They're kept once they've been found." else "Lyrics aren't available right now. We'll update them once they're available.") { Pill("Paste lyrics", icon = Icons.Rounded.ContentPaste) { Nav.open { Paste(s) } } }
        }
        Tap(Icons.Rounded.MoreVert, "Lyrics options", Modifier.align(Alignment.TopEnd).padding(6.dp), Color(0x99FFFFFF)) { Nav.open { LyricsMenu(s) } }
    }
}
@Composable private fun Note(text: String, more: @Composable () -> Unit = {}) = Column(Modifier.fillMaxSize().padding(horizontal = 28.dp), Arrangement.spacedBy(18.dp, Alignment.CenterVertically)) { Title(text, size = 23.sp, lines = 6, color = Color(0xD9FFFFFF)); more() }

@Composable private fun Timed(lines: List<LLine>) {
    val at = position(0)
    val now by remember(lines) { derivedStateOf { var a = 0; var b = lines.size; while (a < b) { val m = (a + b) / 2; if (lines[m].t <= at.value + 120) a = m + 1 else b = m }; a - 1 } }
    val list = rememberLazyListState()
    val held by list.interactionSource.collectIsDraggedAsState()
    // Scrolled by hand: it stays there for a while.
    var hands by remember { mutableLongStateOf(0L) }
    LaunchedEffect(held) { if (held) hands = Long.MAX_VALUE else if (hands != 0L) { hands = System.currentTimeMillis() + 3500; delay(3600); hands = 0 } }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val up = with(androidx.compose.ui.platform.LocalDensity.current) { (maxHeight * 0.3f).roundToPx() }
        var first by remember(lines) { mutableStateOf(true) }
        LaunchedEffect(now, hands == 0L) {
            if (hands != 0L) return@LaunchedEffect
            val i = now.coerceAtLeast(0)
            val seen = list.layoutInfo.visibleItemsInfo.firstOrNull { it.index == i }
            if (first || seen == null && abs(list.firstVisibleItemIndex - i) > 12) list.scrollToItem(i, -up)
            else if (seen != null) list.animateScrollBy((seen.offset - up).toFloat(), androidx.compose.animation.core.tween(420))
            else list.animateScrollToItem(i, -up)
            first = false
        }
        LazyColumn(
            Modifier.fillMaxSize(), list,
            contentPadding = PaddingValues(start = 24.dp, end = 50.dp, top = 30.dp, bottom = maxHeight * 0.6f),
        ) {
            itemsIndexed(lines) { i, l -> LyricLine(l, i, now, at) }
        }
    }
}
@Composable private fun LyricLine(l: LLine, i: Int, now: Int, at: State<Long>) {
    val c by androidx.compose.animation.animateColorAsState(if (i == now) Color.White else if (i < now) Color(0x80FFFFFF) else Color(0x4DFFFFFF), label = "line")
    val m = Modifier.fillMaxWidth().clickable(null, null) { Deck.seek(l.t) }.padding(vertical = 9.dp)
    val style = androidx.compose.ui.text.TextStyle(fontFamily = Head, fontWeight = FontWeight.Bold, fontSize = 25.sp, lineHeight = 32.sp, letterSpacing = (-0.2).sp)
    Column(m) {
        val words = remember(l) { l.text.split(' ') }
        // Word by word, when the times and the words fit each other.
        if (i == now && l.ws.size == words.size && words.size > 1) {
            val sung by remember(l) { derivedStateOf { l.ws.count { it <= at.value + 80 } } }
            Text(buildAnnotatedString { words.forEachIndexed { k, w -> pushStyle(SpanStyle(if (k < sung) Color.White else Color(0x73FFFFFF))); append(w); if (k < words.lastIndex) append(' '); pop() } }, style = style)
        } else Text(l.text.ifEmpty { "♪" }, color = c, style = style)
        if (l.sub.isNotEmpty()) Small(l.sub, color = c, size = 15.sp, lines = 3)
    }
}

@Composable private fun LyricsMenu(s: Song) = Column {
    val w by Lyrics.state.collectAsStateWithLifecycle()
    val letters by Prefs.letters.collectAsStateWithLifecycle()
    Title("Lyrics", Modifier.padding(horizontal = 20.dp, vertical = 6.dp), 23.sp)
    if (w.modes.isNotEmpty()) Tabs(w.modes.map { it to mapOf("auto" to "Auto", "latin" to "English", "mixed" to "Mixed", "native" to "As written", "both" to "Both").getValue(it) }, letters, Modifier.padding(20.dp, 6.dp)) { Prefs.letters(it) }
    Choice(Icons.Rounded.ContentPaste, if (w.mine) "Edit the pasted lyrics" else "Paste lyrics") { Nav.open { Paste(s) } }
    if (w.others > 0) Choice(Icons.Rounded.SwapHoriz, "Not the right ones? Try others") { Lyrics.another() }
    if (w.mine) Choice(Icons.Rounded.Delete, "Remove the pasted lyrics", true) { Cloud.dropLyrics(s.id) } else Choice(Icons.Rounded.Refresh, "Look again") { Lyrics.again() }
}

@Composable private fun Paste(s: Song) = Column(Modifier.padding(horizontal = 22.dp), Arrangement.spacedBy(10.dp)) {
    val w = remember { Lyrics.state.value }
    var text by remember { mutableStateOf(if (!w.mine) "" else if (w.synced) w.lines.joinToString("\n") { "[%02d:%05.2f] %s".format(java.util.Locale.US, it.t / 60000, it.t % 60000 / 1000.0, it.text) } else w.plain) }
    Title("Lyrics for ${s.title}", size = 21.sp, lines = 2)
    Small("Plain words, or timed ones ([01:02.34] words). Everyone in your cloud gets them.", lines = 3)
    Field(text, { text = it }, hint = "Paste them here", lines = 9)
    Pill("Save", Modifier.fillMaxWidth(), true, on = text.isNotBlank()) { Nav.shut(); Cloud.saveLyrics(s.id, text.trim()); say("Lyrics saved for everyone.") }
}
