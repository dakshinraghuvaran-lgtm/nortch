package com.nortch.music.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.*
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
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nortch.app.lyrics.LLine
import com.nortch.music.Prefs
import com.nortch.music.cloud.Cloud
import com.nortch.music.cloud.Song
import com.nortch.music.play.Deck
import com.nortch.music.say
import com.nortch.music.words.Lyrics
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.delay

// The words of a song: a few lines under the player, all of them, and what you can do with them.

/** A few lines of the words, under the player: tap for all of them. */
@Composable internal fun LyricsPeek(s: Song) {
    val w by Lyrics.state.collectAsStateWithLifecycle()
    val at = position(400)
    Column(Modifier.padding(16.dp, 6.dp).fillMaxWidth().glassPlain(20.dp).clip(RoundedCornerShape(20.dp)).clickable { Nav.side = "lyrics" }.padding(18.dp, 16.dp), Arrangement.spacedBy(9.dp)) {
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

/** What's in it fades out at the top, and at the bottom where the buttons begin. [low]: that part of the height. */
@Composable internal fun Fading(low: () -> Float = { 0f }, content: @Composable () -> Unit) = Box(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
    drawContent()
    val b = (1f - low()).coerceIn(0.3f, 1f)
    drawRect(Brush.verticalGradient(0f to Color.Transparent, 0.06f to Color.Black, b - 0.13f to Color.Black, b - 0.01f to Color.Transparent, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
}) { content() }

/** [low]: how high the buttons are (px); [keys]: how much of them is there now. */
@Composable internal fun LyricsView(s: Song, low: () -> Int, keys: () -> Float) {
    val w by Lyrics.state.collectAsStateWithLifecycle()
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val high = constraints.maxHeight.coerceAtLeast(1)
        val under = with(LocalDensity.current) { low().toDp() }
        val part = { low() * keys() / high }
        when {
            w.song != s.id || w.state == "load" -> Note("Looking for the lyrics\u2026", under)
            w.state == "found" && w.synced -> Fading(part) { Timed(w.lines) }
            w.state == "found" -> Fading(part) { Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp, 26.dp, 40.dp, under + 40.dp)) { Text(w.plain, color = Paper, fontFamily = Body, fontWeight = FontWeight.Medium, fontSize = 19.sp, lineHeight = 32.sp); if (!w.mine) Small("From ${w.source}", Modifier.padding(top = 18.dp), Color(0x80FFFFFF)) } }
            w.state == "instrumental" -> Note("No words in this one. Just listen.", under)
            else -> Note(face = if (w.state == "offline") "offline" else "nolyrics", under = under, text = if (w.state == "offline") "Can't reach the lyrics right now. They stay on this phone once they've been found." else "Lyrics aren't available right now. We'll update them once they're available.") { Pill("Paste lyrics", icon = Icons.Rounded.ContentPaste) { Nav.open { Paste(s) } } }
        }
    }
}
@Composable internal fun LyricsWays(s: Song) {
    val w by Lyrics.state.collectAsStateWithLifecycle()
    if (w.song == s.id && w.synced) Tap(Icons.Rounded.Mic, "Sing along", tint = Color(0xBFFFFFFF), size = 23.dp) { Nav.sing = true }
    Tap(Icons.Rounded.MoreVert, "Lyrics options", tint = Color(0xBFFFFFFF), size = 23.dp) { Nav.open { LyricsMenu(s) } }
}
@Composable private fun Note(text: String, under: androidx.compose.ui.unit.Dp, face: String = "", more: @Composable () -> Unit = {}) = Column(Modifier.fillMaxSize().padding(start = 28.dp, end = 28.dp, bottom = under), Arrangement.spacedBy(18.dp, Alignment.CenterVertically)) { if (face.isNotEmpty()) Face(face, size = 34.sp, color = Color.White); Title(text, size = 23.sp, lines = 6, color = Color(0xD9FFFFFF)); more() }

/* ---------------- lines that move with the song ---------------- */

/**
 * When the song moves on, the lines don't jump together: each one follows the one above it a moment
 * later, as if they hung on springs. The list itself is already at its new place; this is how far
 * each line still is from it.
 */
private class Waves {
    class One(val by: Float, val from: Int, val at: Long)
    val all = mutableStateListOf<One>()
    var now by mutableLongStateOf(0L)
    fun of(i: Int): Float { var y = 0f; for (w in all) y += w.by * left((now - w.at) / 1e9f - 0.052f * (i - w.from).coerceIn(0, 8)); return y }
    fun tidy() { all.removeAll { now - it.at > 2_000_000_000L } }
    /** A spring on its way: 1 at the start, 0 where it rests. */
    private fun left(t: Float): Float = if (t <= 0f) 1f else exp(-Z * W * t) * (cos(D * t) + Z * W / D * sin(D * t))
    private companion object { const val W = 7.6f; const val Z = 0.9f; val D = W * sqrt(1 - Z * Z) }
}

@Composable private fun Timed(all: List<LLine>) {
    // A long start without words gets its dots too.
    val lines = remember(all) { if (all.isNotEmpty() && all[0].t > 5000 && all[0].text.isNotEmpty()) listOf(LLine(0, "")) + all else all }
    val byWord = remember(lines) { lines.any { it.ws.size > 1 } }
    val at = position(if (byWord) (if (Prefs.small) 60 else 32) else 80)
    val now by remember(lines) { derivedStateOf { var a = 0; var b = lines.size; while (a < b) { val m = (a + b) / 2; if (lines[m].t <= at.value + EARLY) a = m + 1 else b = m }; a - 1 } }
    val list = rememberLazyListState()
    val held by list.interactionSource.collectIsDraggedAsState()
    // Scrolled by hand: it stays there for a while.
    var hands by remember { mutableLongStateOf(0L) }
    LaunchedEffect(held) { if (held) hands = Long.MAX_VALUE else if (hands != 0L) { hands = System.currentTimeMillis() + 3500; delay(3600); hands = 0 } }
    val waves = remember(lines) { Waves() }
    val going by remember(waves) { derivedStateOf { waves.all.isNotEmpty() } }
    LaunchedEffect(waves, going) { while (going) withFrameNanos { waves.now = maxOf(waves.now, it); waves.tidy() } }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val up = with(density) { (maxHeight * 0.22f).roundToPx() }
        // The list is taller than what's seen of it, so lines on their way out are still there.
        val over = 150.dp
        var first by remember(lines) { mutableStateOf(true) }
        LaunchedEffect(now, hands == 0L, lines) {
            if (hands != 0L) return@LaunchedEffect
            val i = now.coerceAtLeast(0)
            val seen = list.layoutInfo.visibleItemsInfo.firstOrNull { it.index == i }
            when {
                first || seen == null && abs(list.firstVisibleItemIndex - i) > 12 -> list.scrollToItem(i, -up)
                seen == null -> list.animateScrollToItem(i, -up)
                still || Prefs.small -> list.animateScrollBy((seen.offset - up).toFloat(), tween(420))
                else -> withFrameNanos { t -> val gone = list.dispatchRawDelta((seen.offset - up).toFloat()); if (gone != 0f) { waves.now = t; waves.all += Waves.One(gone, i, t) } }
            }
            first = false
        }
        LazyColumn(
            Modifier.fillMaxWidth().layout { m, c -> val o = over.roundToPx(); val h = c.maxHeight + 2 * o; val p = m.measure(c.copy(minHeight = h, maxHeight = h)); layout(p.width, c.maxHeight) { p.place(0, -o) } }, list,
            contentPadding = PaddingValues(start = 24.dp, end = 32.dp, top = 26.dp + over, bottom = maxHeight * 0.75f + over),
        ) {
            itemsIndexed(lines) { i, l -> LyricLine(l, i, now, lines.getOrNull(i + 1)?.t ?: (l.t + 6000), at, hands == 0L) { waves.of(i) } }
        }
    }
}
/** The lines move a little before they're sung, as one breathes in. */
private const val EARLY = 220
private val LINE = TextStyle(fontFamily = Head, fontWeight = FontWeight.Bold, fontSize = 33.sp, lineHeight = 40.sp, letterSpacing = (-0.4).sp)
private val DIM = Color(0x57FFFFFF)
@Composable private fun LyricLine(l: LLine, i: Int, now: Int, end: Long, at: State<Long>, soft: Boolean, late: () -> Float) {
    val c by animateColorAsState(if (i == now) Color.White else if (i < now && soft) Color(0x33FFFFFF) else DIM, tween(if (i == now) 260 else 650), label = "line")
    // The line being sung is a little larger; the others are out of focus, where the phone can do that easily.
    val z by animateFloatAsState(if (i == now) 1f else 0.95f, spring(0.85f, 120f), label = "size")
    val far by animateFloatAsState(if (android.os.Build.VERSION.SDK_INT < 31 || Prefs.small || !soft || now < 0) 0f else abs(i - now).coerceAtMost(5) * 1.5f, tween(500), label = "far")
    Column(Modifier.fillMaxWidth().graphicsLayer { translationY = late(); scaleX = z; scaleY = z; transformOrigin = TransformOrigin(0f, 0.5f); renderEffect = if (far > 0.3f) BlurEffect(far.dp.toPx(), far.dp.toPx(), TileMode.Decal) else null }.clickable(null, null) { Deck.seek(l.t) }.padding(vertical = 14.dp)) {
        if (l.text.isEmpty()) { if (end - l.t > 2500) Dots(l.t, end, i == now, at) }
        else if (i == now && l.ws.size > 1 && l.ws.size == remember(l) { spans(l.text) }.size) Sung(l, end, at)
        else if (i == now && !still && !Prefs.small) Lit(l, end)
        else Text(l.text, color = c, style = LINE)
        if (l.sub.isNotEmpty()) Small(l.sub, Modifier.padding(top = 3.dp), c, 16.sp, 3)
    }
}

/** Nobody sings for a while: three dots that fill up, and breathe. */
@Composable private fun Dots(from: Long, to: Long, on: Boolean, at: State<Long>) = Canvas(Modifier.padding(vertical = 8.dp).size(66.dp, 22.dp)) {
    val p = if (on) ((at.value - from) / (to - from - 300f).coerceAtLeast(1f)).coerceIn(0f, 1f) else 0f
    val breath = if (on && !still) 1f + 0.11f * sin(at.value / 1000f * PI.toFloat() * 0.9f) else 1f
    for (k in 0..2) drawCircle(Color.White.copy(alpha = if (on) 0.3f + 0.7f * (p * 3 - k).coerceIn(0f, 1f) else 0.3f), 6.dp.toPx() * breath, androidx.compose.ui.geometry.Offset((9 + k * 24).dp.toPx(), center.y))
}

/** Only the line's start is known: light runs through it once, in reading order, and it stays lit. */
@Composable private fun Lit(l: LLine, end: Long) {
    val ms = remember(l) { ((end - l.t) * 0.4f).toLong().coerceIn(260, 900) }
    val words = remember(l) { spans(l.text) }
    val line = remember(l) { l.copy(ws = words.map { l.t + ms * it.first / l.text.length.coerceAtLeast(1) }) }
    val at = remember(l) { mutableLongStateOf(l.t - 90) }
    LaunchedEffect(l) { val from = withFrameNanos { it }; while (at.longValue < l.t + ms) at.longValue = l.t - 90 + withFrameNanos { it - from } / 1_000_000 }
    Sung(line, l.t + ms + 1, at)
}

/** Where each word is in its line. */
internal fun spans(t: String): List<IntRange> { val out = ArrayList<IntRange>(); var i = 0; for (w in t.split(' ')) { out += i until i + w.length; i += w.length + 1 }; return out }
/** The line being sung, word by word: light runs through each word as long as it's held. */
@Composable private fun Sung(l: LLine, end: Long, at: State<Long>) {
    val words = remember(l) { spans(l.text) }
    var lay by remember(l) { mutableStateOf<TextLayoutResult?>(null) }
    Text(l.text, Modifier.drawWithContent {
        drawContent()
        val t = lay ?: return@drawWithContent
        val ms = at.value + 90
        val k = l.ws.indexOfLast { it <= ms }
        if (k < 0) return@drawWithContent
        val until = if (k < l.ws.lastIndex) l.ws[k + 1] else minOf(end, l.ws[k] + 900)
        val q = ((ms - l.ws[k]) / (until - l.ws[k]).coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
        val w = words[k]
        // (A word without letters: whatever is before it.)
        val a = w.first.coerceAtMost(l.text.length)
        val b = (w.last + 1).coerceAtMost(l.text.length)
        val row = t.getLineForOffset(a)
        val rtl = t.getParagraphDirection(0) == ResolvedTextDirection.Rtl
        val x0 = t.getHorizontalPosition(a, true)
        val x1 = if (t.getLineForOffset(b) == row) t.getHorizontalPosition(b, true) else if (rtl) t.getLineLeft(row) else t.getLineRight(row)
        val x = x0 + (x1 - x0) * q
        val edge = 9.dp.toPx() * if (k == l.ws.lastIndex && q >= 1f) 0.01f else 1f
        if (row > 0) clipRect(bottom = t.getLineTop(row)) { drawText(t, Color.White) }
        clipRect(top = t.getLineTop(row), bottom = t.getLineBottom(row)) { drawText(t, Brush.horizontalGradient(if (rtl) listOf(Color.Transparent, Color.White) else listOf(Color.White, Color.Transparent), x - edge, x + edge), alpha = 1f) }
    }, DIM, style = LINE, onTextLayout = { lay = it })
}

/* ---------------- what you can do with them ---------------- */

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
            Box(Modifier.weight(1f)) { Fading { LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(24.dp, 30.dp, 24.dp, 500.dp), userScrollEnabled = false) { itemsIndexed(lines) { i, l -> Text(l, Modifier.padding(vertical = 9.dp), if (i == at.size) Color.White else if (i < at.size) Hot else Color(0x66FFFFFF), fontSize = 26.sp, fontFamily = Head, fontWeight = FontWeight.Bold, lineHeight = 33.sp) } } } }
            Row(Modifier.padding(20.dp, 12.dp), Arrangement.spacedBy(10.dp)) {
                Pill("Start over", Modifier.weight(1f)) { begin() }
                if (at.size < lines.size) Pill("One back", Modifier.weight(1f), on = at.isNotEmpty()) { at.removeAt(at.lastIndex); Deck.seek((at.lastOrNull() ?: 0) - 1000) }
                else Pill("Save", Modifier.weight(1f), true) { Cloud.saveLyrics(s.id, toLrc(at.zip(lines))); say("Timed lyrics saved for everyone."); Nav.timing = null }
            }
        }
    }
}
