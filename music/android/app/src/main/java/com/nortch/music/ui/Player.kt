package com.nortch.music.ui

import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import com.nortch.music.cloud.Files
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Spacer
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Velocity
import com.nortch.music.words.singers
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
/** Where the song is, looked at [every] ms while it plays. Read it where it's drawn. */
@Composable fun position(every: Long): State<Long> {
    val d by Deck.state.collectAsStateWithLifecycle()
    return produceState(Deck.player.currentPosition, d.on, d.song, every) {
        while (true) {
            value = Deck.player.currentPosition
            delay(if (d.on) every else 400)
        }
    }
}

/* ---------------- the small player, over the bar at the bottom ---------------- */

@Composable fun Island(m: Modifier = Modifier) {
    val s = nowSong() ?: return
    val d by Deck.state.collectAsStateWithLifecycle()
    val glass by Prefs.glass.collectAsStateWithLifecycle()
    val at = position(500)
    val scope = rememberCoroutineScope()
    val x = remember { Animatable(0f) }
    val tint by androidx.compose.animation.animateColorAsState(deep(s.color, 0.07f), androidx.compose.animation.core.tween(700), label = "tint")
    val shape = RoundedCornerShape(if (glass) 22.dp else 10.dp)
    Box(
        m.fillMaxWidth().offset { IntOffset(x.value.roundToInt(), 0) }.then(if (glass) Modifier.glass(22.dp, tint.copy(alpha = 0.3f)).clip(shape) else Modifier.clip(shape).drawBehind { drawRect(tint) }).clickable { Nav.now = true }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(onDragEnd = { val go = x.value; scope.launch { x.animateTo(0f, spring(0.7f, 500f)) }; if (go < -110) Deck.next() else if (go > 110) Deck.previous() }) { c, by -> c.consume(); scope.launch { x.snapTo((x.value + by * 0.6f).coerceIn(-260f, 260f)) } }
            }
            .pointerInput(Unit) { var up = 0f; detectVerticalDragGestures(onDragStart = { up = 0f }) { c, by -> c.consume(); up += by; if (up < -40) Nav.now = true } },
    ) {
        Canvas(Modifier.matchParentSize()) {
            val side = 9.dp.toPx()
            val w = size.width - side * 2
            val y = size.height - 2.dp.toPx()
            drawRoundRect(Color(0x33FFFFFF), Offset(side, y), Size(w, 2.dp.toPx()))
            drawRoundRect(Paper, Offset(side, y), Size(w * (at.value / s.ms.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f), 2.dp.toPx()), CornerRadius(4f))
        }
        Row(Modifier.padding(start = 8.dp, end = 4.dp, top = 8.dp, bottom = 9.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            Cover(s.cover, Modifier.size(42.dp), shape = RoundedCornerShape(if (glass) 12.dp else 5.dp))
            Column(Modifier.weight(1f)) { Name(s.title, size = 14.sp); Small(if (d.along != null) "With ${along(d.along)}" else s.artist, color = Color(0xB3FFFFFF), size = 12.5.sp) }
            Heart(s.id, 24.dp)
            Tap(if (d.on) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (d.on) "Pause" else "Play", tint = Paper, size = 32.dp) { Deck.toggle() }
        }
    }
}
@Composable private fun along(id: String?): String { val c by Cloud.state.collectAsStateWithLifecycle(); return c.members.firstOrNull { it.id == id }?.name?.substringBefore(' ') ?: "a friend" }

/* ---------------- the whole screen: the cover melts into its own colors ---------------- */

/** The cover, so small and soft that it's only colors. Made once a song; costs nothing after that. */
@Composable internal fun Melted(s: Song) {
    val pic by produceState<ImageBitmap?>(null, s.cover) { value = s.cover?.let { p -> Files.cover(p, false)?.let { withContext(Dispatchers.Default) { runCatching { melt(it.asAndroidBitmap()) }.getOrNull() } } } }
    val back by androidx.compose.animation.animateColorAsState(Color(s.color), androidx.compose.animation.core.tween(900), label = "back")
    Canvas(Modifier.fillMaxSize()) { drawRect(back.copy(alpha = 0.55f).compositeOver(Color(0xFF0A090D))) }
    androidx.compose.animation.Crossfade(pic, animationSpec = androidx.compose.animation.core.tween(800), label = "melt") { p ->
        if (p != null) androidx.compose.foundation.Image(p, null, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop, filterQuality = androidx.compose.ui.graphics.FilterQuality.High)
    }
    Canvas(Modifier.fillMaxSize()) { drawRect(Brush.verticalGradient(listOf(Color(0x33000000), Color(0x59000000), Color(0x8C000000)))) }
}
internal fun melt(b: android.graphics.Bitmap): ImageBitmap {
    val n = 28
    val soft = android.graphics.Bitmap.createScaledBitmap(if (b.config == android.graphics.Bitmap.Config.ARGB_8888) b else b.copy(android.graphics.Bitmap.Config.ARGB_8888, false), n, n, true)
    val p = IntArray(n * n).also { soft.getPixels(it, 0, n, 0, 0, n, n) }
    repeat(3) {
        val o = p.copyOf()
        for (y in 0 until n) for (x in 0 until n) {
            var r = 0; var g = 0; var l = 0; var k = 0
            for (dy in -2..2) for (dx in -2..2) { val c = o[(y + dy).coerceIn(0, n - 1) * n + (x + dx).coerceIn(0, n - 1)]; r += c shr 16 and 255; g += c shr 8 and 255; l += c and 255; k++ }
            p[y * n + x] = (255 shl 24) or (r / k shl 16) or (g / k shl 8) or (l / k)
        }
    }
    // (Blown up once here: the phone's own enlarging of a very small picture shows its dots.)
    return android.graphics.Bitmap.createScaledBitmap(android.graphics.Bitmap.createBitmap(p, n, n, android.graphics.Bitmap.Config.ARGB_8888), n * 8, n * 8, true).asImageBitmap()
}

@Composable fun NowPlaying() {
    val s = nowSong()
    if (s == null) { LaunchedEffect(Unit) { Nav.now = false }; return }
    val d by Deck.state.collectAsStateWithLifecycle()
    val pull = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    DisposableEffect(Nav.side, d.on) { view.keepScreenOn = Nav.side == "lyrics" && d.on; onDispose { view.keepScreenOn = false } }
    LaunchedEffect(s.id) { Lyrics.show(s) }
    fun let() { if (pull.value > 260) Nav.now = false else scope.launch { pull.animateTo(0f) } }
    val drag = Modifier.pointerInput(Unit) {
        detectVerticalDragGestures(onDragEnd = { let() }, onDragCancel = { scope.launch { pull.animateTo(0f) } }) { c, by -> c.consume(); scope.launch { pull.snapTo((pull.value + by).coerceAtLeast(0f)) } }
    }
    val side = Modifier.pointerInput(Unit) { var x = 0f; detectHorizontalDragGestures(onDragStart = { x = 0f }, onDragEnd = { if (x < -120) Deck.next() else if (x > 120) Deck.previous() }) { c, by -> c.consume(); x += by } }
    // The page scrolls down to the words and the singer; pulled down at its top, it closes.
    val down = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (pull.value <= 0f || available.y >= 0f) return Offset.Zero
                val used = maxOf(available.y, -pull.value)
                scope.launch { pull.snapTo(pull.value + used) }
                return Offset(0f, used)
            }
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (available.y <= 0f || source != NestedScrollSource.UserInput) return Offset.Zero
                scope.launch { pull.snapTo(pull.value + available.y) }
                return Offset(0f, available.y)
            }
            override suspend fun onPreFling(available: Velocity): Velocity { if (pull.value <= 0f) return Velocity.Zero; let(); return available }
        }
    }
    val back by androidx.compose.animation.animateColorAsState(deep(s.color, 0.13f), androidx.compose.animation.core.tween(700), label = "back")
    Box(Modifier.fillMaxSize().offset { IntOffset(0, pull.value.roundToInt()) }.drawBehind { drawRect(Ink); drawRect(Brush.verticalGradient(0f to back, 0.62f to lerp(back, Ink, 0.6f), 1f to Ink)) }.clickable(null, null) {}) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(drag.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Tap(Icons.Rounded.KeyboardArrowDown, "Close", tint = Paper, size = 30.dp) { Nav.now = false }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    if (d.along != null) Small("Listening with ${along(d.along)}", Modifier.clip(CircleShape).background(Color(0x59000000)).clickable { Deck.alone() }.padding(12.dp, 5.dp), Paper, 13.sp)
                    else { Small(if (d.like != null && d.ids.indexOf(d.like) in 0..d.index) "MORE LIKE" else "PLAYING FROM", size = 10.5.sp, color = Color(0xB3FFFFFF)); Name(d.from.ifEmpty { "Your music" }, size = 13.sp) }
                }
                Tap(Icons.Rounded.MoreVert, "More", tint = Paper) { Nav.open { SongMenu(s) } }
            }
            // With the words or the list open, the cover steps aside.
            if (Nav.side != "song") Row(drag.fillMaxWidth().padding(horizontal = 24.dp, vertical = 6.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                Cover(s.cover, Modifier.size(54.dp).clickable { Nav.side = "song" }, shape = RoundedCornerShape(6.dp))
                Column(Modifier.weight(1f)) { Name(s.title, size = 17.sp); Small(s.artist, color = Color(0xB3FFFFFF), size = 14.5.sp) }
                Heart(s.id, 26.dp)
            }
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val high = maxHeight
                val wide = maxWidth
                if (Nav.side == "song") {
                    val c by Cloud.state.collectAsStateWithLifecycle()
                    val artist = remember(s.artist) { singers(s.artist).firstOrNull().orEmpty() }
                    val more = remember(c.songs, s.id, artist) { c.songs.filter { it.id != s.id && artist.isNotEmpty() && artist in singers(it.artist) }.take(4) }
                    Column(Modifier.fillMaxSize().nestedScroll(down).verticalScroll(rememberScrollState())) {
                        // The first screenful: the cover takes what the buttons leave.
                        Column(Modifier.fillMaxWidth().height((high - 62.dp).coerceAtLeast(520.dp))) {
                            Box(Modifier.weight(1f).fillMaxWidth().then(side).padding(horizontal = 24.dp, vertical = 10.dp), Alignment.Center) {
                                BoxWithConstraints(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                                    val edge = minOf(maxWidth, maxHeight)
                                    androidx.compose.animation.Crossfade(s.cover, animationSpec = androidx.compose.animation.core.tween(400), label = "art") { path -> Cover(path, Modifier.size(edge).shadow(24.dp, RoundedCornerShape(10.dp)), true, RoundedCornerShape(10.dp)) }
                                }
                            }
                            Reactions()
                            Column(Modifier.padding(horizontal = 24.dp)) {
                                Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) { Title(s.title, Modifier.basicMarquee(), 23.sp, 1); Small(s.artist, color = Color(0xB3FFFFFF), size = 16.sp) }
                                    Heart(s.id, 29.dp)
                                }
                                Seek(s)
                                Controls()
                                Ways(s)
                            }
                        }
                        LyricsPeek(s)
                        if (more.isNotEmpty()) MoreFrom(artist, more)
                        Spacer(Modifier.height(24.dp))
                    }
                } else if (Nav.side == "queue") Fading { Queue() } else LyricsView(s)
            }
            if (Nav.side != "song") Column(Modifier.padding(horizontal = 24.dp)) { Seek(s); Controls(); Ways(s) }
        }
    }
}

@Composable private fun Controls() {
    val d by Deck.state.collectAsStateWithLifecycle()
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Tap(Icons.Rounded.Shuffle, "Shuffle", tint = if (d.shuffle) Hot else Color(0xB3FFFFFF), size = 27.dp) { Deck.shuffle(!d.shuffle) }
        Tap(Icons.Rounded.SkipPrevious, "Previous", tint = Paper, size = 42.dp, box = 56.dp) { Deck.previous() }
        Play(d.on, 68.dp, back = Paper, ink = Ink, wait = d.wait) { Deck.toggle() }
        Tap(Icons.Rounded.SkipNext, "Next", tint = Paper, size = 42.dp, box = 56.dp) { Deck.next() }
        Tap(if (d.repeat == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat, "Repeat", tint = if (d.repeat != Player.REPEAT_MODE_OFF) Hot else Color(0xB3FFFFFF), size = 27.dp) { Deck.repeat() }
    }
}
/** The other things under the buttons: words, sleep, sound, what's next. */
@Composable private fun Ways(s: Song) {
    val d by Deck.state.collectAsStateWithLifecycle()
    val eq by Prefs.eq.collectAsStateWithLifecycle()
    val mood by Prefs.mood.collectAsStateWithLifecycle()
    val speed by Prefs.speed.collectAsStateWithLifecycle()
    @Composable fun Way(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, on: Boolean, f: () -> Unit) = Tap(icon, label, tint = if (on) Hot else Color(0xB3FFFFFF), size = 23.dp, box = 46.dp, onClick = f)
    Row(Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 10.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Way(Icons.Rounded.Lyrics, "Lyrics", Nav.side == "lyrics") { Nav.side = if (Nav.side == "lyrics") "song" else "lyrics" }
        Way(Icons.Rounded.Nightlight, "Sleep timer", d.sleep != 0L) { Nav.open { Sleep() } }
        Way(Icons.Rounded.GraphicEq, "Sound", eq != "flat" || mood != "none" || speed != 1f) { Nav.open { Sound() } }
        Way(Icons.AutoMirrored.Rounded.QueueMusic, "Queue", Nav.side == "queue") { Nav.side = if (Nav.side == "queue") "song" else "queue" }
    }
}

/** A few lines of the words, under the player: tap for all of them. */
@Composable private fun LyricsPeek(s: Song) {
    val w by Lyrics.state.collectAsStateWithLifecycle()
    val at = position(400)
    val card = lerp(deep(s.color, 0.2f), Color(s.color).copy(alpha = 1f), 0.15f)
    Column(Modifier.padding(16.dp, 6.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(card).clickable { Nav.side = "lyrics" }.padding(18.dp, 16.dp), Arrangement.spacedBy(9.dp)) {
        Name("Lyrics", size = 14.sp)
        val mine = w.song == s.id
        if (mine && w.state == "found" && w.synced) {
            val now by remember(w.lines) { derivedStateOf { w.lines.indexOfLast { it.t <= at.value + 120 } } }
            val from = (now - 1).coerceIn(0, (w.lines.size - 5).coerceAtLeast(0))
            for (i in from until minOf(from + 5, w.lines.size)) Title(w.lines[i].text.ifEmpty { "\u266A" }, size = 21.sp, lines = 2, color = if (i == now) Color.White else Color(0x8CFFFFFF))
        } else if (mine && w.state == "found") w.plain.lines().filter { it.isNotBlank() }.take(5).forEach { Title(it, size = 20.sp, lines = 2, color = Color(0xD9FFFFFF)) }
        else {
            Title(if (!mine || w.state == "load") "Looking for the lyrics\u2026" else if (w.state == "instrumental") "No words in this one." else if (w.state == "offline") "Can't reach the lyrics right now." else "Lyrics aren't available right now.", size = 20.sp, lines = 3)
            if (mine && w.state == "none") Pill("Paste lyrics", icon = Icons.Rounded.ContentPaste) { Nav.open { Paste(s) } }
        }
    }
}

@Composable private fun MoreFrom(artist: String, more: List<Song>) = Column(Modifier.padding(16.dp, 6.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Card).padding(vertical = 10.dp)) {
    Name("More from $artist", Modifier.padding(16.dp, 6.dp), size = 14.sp)
    more.forEach { x ->
        Row(Modifier.fillMaxWidth().clickable { Deck.play(more, x.id, artist) }.padding(16.dp, 6.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Cover(x.cover, Modifier.size(44.dp)); Column(Modifier.weight(1f)) { Name(x.title); Small(x.artist) } }
    }
    Small("Go to $artist", Modifier.padding(16.dp, 4.dp).clip(CircleShape).background(Card2).clickable { Nav.go(View.Artist(artist)) }.padding(14.dp, 7.dp), Paper)
}
/** What's in it fades out at the top and the bottom. */
@Composable private fun Fading(content: @Composable () -> Unit) = Box(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }.drawWithContent { drawContent(); drawRect(Brush.verticalGradient(0f to Color.Transparent, 0.07f to Color.Black, 0.86f to Color.Black, 1f to Color.Transparent), blendMode = androidx.compose.ui.graphics.BlendMode.DstIn) }) { content() }

@Composable private fun Seek(s: Song) {
    val at = position(500)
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
        item { Title(if (next.isEmpty()) "This is the last song" else if (d.like != null && d.index + 1 >= d.ids.indexOf(d.like)) "More like ${d.from}" else "Next", Modifier.padding(horizontal = 24.dp, vertical = 8.dp), 20.sp) }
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
            w.state == "found" && w.synced -> Fading { Timed(w.lines) }
            w.state == "found" -> Fading { Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp, 12.dp, 60.dp, 30.dp)) { Text(w.plain, color = Paper, fontFamily = Body, fontWeight = FontWeight.Medium, fontSize = 19.sp, lineHeight = 32.sp); if (!w.mine) Small("From ${w.source}", Modifier.padding(top = 18.dp), Color(0x80FFFFFF)) } }
            w.state == "instrumental" -> Note("No words in this one. Just listen.")
            else -> Note(face = if (w.state == "offline") "offline" else "nolyrics", text = if (w.state == "offline") "Can't reach the lyrics right now. They stay on this phone once they've been found." else "Lyrics aren't available right now. We'll update them once they're available.") { Pill("Paste lyrics", icon = Icons.Rounded.ContentPaste) { Nav.open { Paste(s) } } }
        }
        Column(Modifier.align(Alignment.TopEnd).padding(6.dp)) {
            Tap(Icons.Rounded.MoreVert, "Lyrics options", tint = Color(0x99FFFFFF)) { Nav.open { LyricsMenu(s) } }
            if (w.song == s.id && w.synced) Tap(Icons.Rounded.Mic, "Sing along", tint = Color(0x99FFFFFF)) { Nav.sing = true }
        }
    }
}
@Composable private fun Note(text: String, face: String = "", more: @Composable () -> Unit = {}) = Column(Modifier.fillMaxSize().padding(horizontal = 28.dp), Arrangement.spacedBy(18.dp, Alignment.CenterVertically)) { if (face.isNotEmpty()) Face(face, size = 34.sp, color = Color.White); Title(text, size = 23.sp, lines = 6, color = Color(0xD9FFFFFF)); more() }

@Composable private fun Timed(lines: List<LLine>) {
    val at = position(60)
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
            itemsIndexed(lines) { i, l -> LyricLine(l, i, now, at, hands == 0L) }
        }
    }
}
@Composable private fun LyricLine(l: LLine, i: Int, now: Int, at: State<Long>, soft: Boolean) {
    val c by androidx.compose.animation.animateColorAsState(if (i == now) Color.White else if (i < now) Color(0x66FFFFFF) else Color(0x70FFFFFF), label = "line")
    // The line being sung is a little larger; the others are out of focus, where the phone can do that easily.
    val z by androidx.compose.animation.core.animateFloatAsState(if (i == now) 1f else 0.94f, spring(0.7f, 260f), label = "size")
    val far by androidx.compose.animation.core.animateFloatAsState(if (android.os.Build.VERSION.SDK_INT < 31 || Prefs.small || !soft || now < 0) 0f else abs(i - now).coerceAtMost(5) * 1.1f, label = "far")
    val m = Modifier.fillMaxWidth().clickable(null, null) { Deck.seek(l.t) }.padding(vertical = 10.dp).graphicsLayer { scaleX = z; scaleY = z; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f); renderEffect = if (far > 0.3f) androidx.compose.ui.graphics.BlurEffect(far.dp.toPx(), far.dp.toPx(), androidx.compose.ui.graphics.TileMode.Decal) else null }
    val style = androidx.compose.ui.text.TextStyle(fontFamily = Head, fontWeight = FontWeight.Bold, fontSize = 29.sp, lineHeight = 36.sp, letterSpacing = (-0.2).sp)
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
    if (w.synced || w.plain.isNotEmpty()) {
        val words = if (w.synced) w.lines.map { it.text } else w.plain.lines()
        Line(onClick = { val at = if (w.synced) w.lines.indexOfLast { it.t <= Deck.player.currentPosition }.coerceAtLeast(0) else 0; Nav.open { LyricsCard(s, words, at) } }) { Icon(Icons.Rounded.FormatQuote, null, Modifier.size(23.dp), Hot); Column { Name("Make a picture"); Small("The lines you love, to send or post.") } }
    }
    if (w.guess || w.plain.isNotEmpty()) Line(onClick = { Nav.shut(); Nav.timing = s to w.plain }) { Icon(Icons.Rounded.TouchApp, null, Modifier.size(23.dp), Hot); Column { Name("Tap along to time them"); Small(if (w.guess) "They move by a guess now." else "Then they move with the song.") } }
    else if (w.mine && w.synced) Choice(Icons.Rounded.TouchApp, "Time them again") { Nav.shut(); Nav.timing = s to w.lines.joinToString("\n") { it.text } }
    Choice(Icons.Rounded.ContentPaste, if (w.mine) "Edit the pasted lyrics" else "Paste lyrics") { Nav.open { Paste(s) } }
    if (w.others > 0) Choice(Icons.Rounded.SwapHoriz, "Not the right ones? Try others") { Lyrics.another() }
    if (w.mine) Choice(Icons.Rounded.Delete, "Remove the pasted lyrics", true) { Nav.open { Sure("Remove these lyrics?", "They go away for everyone in your cloud. The app then looks online for others.", "Remove") { Cloud.dropLyrics(s.id) } } } else Choice(Icons.Rounded.Refresh, "Look again") { Lyrics.again() }
}

private fun toLrc(l: List<Pair<Long, String>>) = l.joinToString("\n") { (t, x) -> "[%02d:%05.2f] %s".format(java.util.Locale.US, t / 60000, t % 60000 / 1000.0, x) }
@Composable private fun Paste(s: Song) = Column(Modifier.padding(horizontal = 22.dp), Arrangement.spacedBy(10.dp)) {
    val w = remember { Lyrics.state.value }
    var text by remember { mutableStateOf(if (!w.mine) "" else if (w.synced && !w.guess) toLrc(w.lines.map { it.t to it.text }) else w.plain) }
    val timed = remember(text) { com.nortch.music.words.openLyrics(text).size }
    Title("Lyrics for ${s.title}", size = 21.sp, lines = 2)
    Field(text, { text = it }, hint = "Paste the words here. Timed lyrics work too: [01:02.34] words", lines = 8)
    Small(if (text.isBlank()) "Everyone in your cloud gets them." else if (timed > 0) "Timed lyrics, $timed lines." else "They'll move with the song by a guess. Tap along to make it exact.", lines = 3)
    fun save() { Nav.shut(); Cloud.saveLyrics(s.id, text.trim()); say("Lyrics saved for everyone.") }
    if (text.isNotBlank() && timed == 0) Pill("Save and tap along", Modifier.fillMaxWidth(), icon = Icons.Rounded.TouchApp) { save(); Nav.timing = s to text }
    Pill("Save", Modifier.fillMaxWidth(), true, on = text.isNotBlank()) { save() }
}

/** Tap at the start of each line while the song plays: that's its timing. */
@Composable fun TapAlong(s: Song, text: String) {
    val lines = remember(text) { text.lines().map { it.trim() }.filter { it.isNotEmpty() } }
    val at = remember { androidx.compose.runtime.mutableStateListOf<Long>() }
    val list = rememberLazyListState()
    fun begin() { at.clear(); Deck.seek(0); if (!Deck.state.value.on) Deck.toggle() }
    LaunchedEffect(Unit) { if (Deck.state.value.song != s.id) Deck.play(listOf(s), s.id, "Timing the lyrics"); begin() }
    BoxWithConstraints(Modifier.fillMaxSize().background(Color(0xFF0A090D)).clickable(null, null) { if (at.size < lines.size) at += (Deck.player.currentPosition - 150).coerceAtLeast(0) }) {
        val up = with(androidx.compose.ui.platform.LocalDensity.current) { (maxHeight * 0.28f).roundToPx() }
        LaunchedEffect(at.size) { list.animateScrollToItem(at.size.coerceAtMost(lines.lastIndex.coerceAtLeast(0)), -up) }
        Melted(s)
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) { Tap(Icons.Rounded.Close, "Stop", tint = Paper) { Nav.timing = null }; Column(Modifier.weight(1f)) { Name("Tap when each line starts"); Small("Anywhere on the screen. ${at.size} of ${lines.size}", color = Color(0xCCFFFFFF)) } }
            Box(Modifier.weight(1f)) { Fading { LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(24.dp, 30.dp, 24.dp, 500.dp), userScrollEnabled = false) { itemsIndexed(lines) { i, l -> Text(l, Modifier.padding(vertical = 9.dp), if (i == at.size) Color.White else if (i < at.size) Hot else Color(0x66FFFFFF), 26.sp, fontFamily = Head, fontWeight = FontWeight.Bold, lineHeight = 33.sp) } } } }
            Row(Modifier.padding(20.dp, 12.dp), Arrangement.spacedBy(10.dp)) {
                Pill("Start over", Modifier.weight(1f)) { begin() }
                if (at.size < lines.size) Pill("One back", Modifier.weight(1f), on = at.isNotEmpty()) { at.removeAt(at.lastIndex); Deck.seek((at.lastOrNull() ?: 0) - 1000) }
                else Pill("Save", Modifier.weight(1f), true) { Cloud.saveLyrics(s.id, toLrc(at.zip(lines))); say("Timed lyrics saved for everyone."); Nav.timing = null }
            }
        }
    }
}
