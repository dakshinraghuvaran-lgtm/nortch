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
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LocalLifecycleOwner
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
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.delay

// The words of a song: a few lines under the player, all of them, and what you can do with them.

/** A few lines of the words, under the player: tap for all of them. */
@Composable internal fun LyricsPeek(s: Song) {
    val w by Lyrics.state.collectAsStateWithLifecycle()
    Column(Modifier.padding(16.dp, 6.dp).fillMaxWidth().glassPlain(20.dp).clip(RoundedCornerShape(20.dp)).clickable { Nav.side = "lyrics" }.padding(18.dp, 16.dp), Arrangement.spacedBy(9.dp)) {
        Name("Lyrics", size = 14.sp)
        val mine = w.song == s.id
        if (mine && w.state == "found" && w.synced) {
            val now = follow(w.lines, false).now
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
            w.song != s.id || w.state == "load" -> Bare(s, under, "Looking for the lyrics\u2026", "")
            w.state == "found" && w.synced -> Timed(w.lines, part)
            w.state == "found" -> Fading(part) { Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp, 26.dp, 40.dp, under + 40.dp)) { Text(w.plain, color = Paper, fontFamily = Body, fontWeight = FontWeight.Medium, fontSize = 19.sp, lineHeight = 32.sp); if (!w.mine) Small("From ${w.source}", Modifier.padding(top = 18.dp), Color(0x80FFFFFF)) } }
            w.state == "instrumental" -> Bare(s, under, "No words in this one", "Just listen.")
            else -> Bare(s, under, if (w.state == "offline") "Can't reach the lyrics" else "Lyrics aren't available right now", if (w.state == "offline") "No internet right now. They stay on this phone once they've been found." else "We'll update them once they're available.") { if (w.state != "offline") Pill("Paste lyrics", icon = Icons.Rounded.ContentPaste) { Nav.open { Paste(s) } } }
        }
    }
}
@Composable internal fun LyricsWays(s: Song) {
    val w by Lyrics.state.collectAsStateWithLifecycle()
    if (w.song == s.id && w.synced) Tap(Icons.Rounded.Mic, "Sing along", tint = Color(0xBFFFFFFF), size = 23.dp) { Nav.sing = true }
    Tap(Icons.Rounded.MoreVert, "Lyrics options", tint = Color(0xBFFFFFFF), size = 23.dp) { Nav.open { LyricsMenu(s) } }
}
/** Nothing to read: the cover, as large as there's room for, and why. A tap on it goes back. */
@Composable private fun Bare(s: Song, under: androidx.compose.ui.unit.Dp, title: String, text: String, more: @Composable () -> Unit = {}) = BoxWithConstraints(Modifier.fillMaxSize().padding(start = 28.dp, end = 28.dp, bottom = under)) {
    val edge = minOf(maxWidth, maxHeight - 190.dp, 420.dp)
    Column(Modifier.fillMaxSize(), Arrangement.spacedBy(8.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
        if (edge > 90.dp) Cover(s, Modifier.padding(bottom = 14.dp).size(edge).shadow(20.dp, RoundedCornerShape(14.dp)).clickable(onClickLabel = "Back to the song") { Nav.side = "song" }, true, RoundedCornerShape(14.dp))
        Title(title, size = 21.sp, lines = 2, color = Color.White)
        if (text.isNotEmpty()) Text(text, Modifier.padding(bottom = 8.dp), Color(0xBFFFFFFF), fontSize = 15.sp, fontFamily = Body, textAlign = androidx.compose.ui.text.style.TextAlign.Center, lineHeight = 21.sp)
        more()
    }
}
@Composable private fun Note(text: String, under: androidx.compose.ui.unit.Dp, face: String = "", more: @Composable () -> Unit = {}) = Column(Modifier.fillMaxSize().padding(start = 28.dp, end = 28.dp, bottom = under), Arrangement.spacedBy(18.dp, Alignment.CenterVertically)) { if (face.isNotEmpty()) Face(face, size = 34.sp, color = Color.White); Title(text, size = 23.sp, lines = 6, color = Color(0xD9FFFFFF)); more() }

/* ---------------- lines that move with the song ---------------- */

/** The lines move a little before they're sung, as one breathes in. */
private const val EARLY = 220
/** Which line is on at [t] (ms); -1 before the first. */
internal fun rowAt(lines: List<LLine>, t: Long): Int { var a = 0; var b = lines.size; while (a < b) { val m = (a + b) / 2; if (lines[m].t <= t) a = m + 1 else b = m }; return a - 1 }

/** Follows the song: which line is on, and where the song is (ms). */
@Stable internal class Follow(private val lines: List<LLine>) {
    var now by mutableIntStateOf(-1)
        private set
    var at by mutableLongStateOf(0L)
        private set
    fun look(): Long { val p = Deck.player.currentPosition; at = p; now = rowAt(lines, p + EARLY); return p }
}
/** It looks again right when the next line begins; and in every picture only while words light up one by one ([each]). */
@Composable internal fun follow(lines: List<LLine>, each: Boolean): Follow {
    val f = remember(lines) { Follow(lines).apply { look() } }
    val d = Tune
    val life = LocalLifecycleOwner.current
    LaunchedEffect(f, d.on, d.song, life) {
        life.whileSeen {
            while (true) {
                val p = f.look()
                val l = lines.getOrNull(f.now)
                val next = lines.getOrNull(f.now + 1)?.t
                if (!d.on) delay(300)
                else if (each && !still && l != null && (l.text.isEmpty() || l.ws.size > 1 && p < l.ws.last() + 1200)) { withFrameNanos { }; if (Prefs.small) withFrameNanos { } }
                else delay(if (next == null) 200 else (next - EARLY - p).coerceIn(6, 120))
            }
        }
    }
    return f
}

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

/** [low]: which part of the height the buttons at the bottom take. */
@Composable private fun Timed(all: List<LLine>, low: () -> Float) {
    // A long start without words gets its dots too.
    val lines = remember(all) { if (all.isNotEmpty() && all[0].t > 5000 && all[0].text.isNotEmpty()) listOf(LLine(0, "")) + all else all }
    val f = follow(lines, true)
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
        val high = constraints.maxHeight.toFloat()
        val up = with(density) { (maxHeight * 0.22f).roundToPx() }
        // The list is taller than what's seen of it, so lines on their way out are still there.
        val over = 150.dp
        val head = with(density) { 26.dp.toPx() }
        val edge = with(density) { 14.dp.toPx() }
        var first by remember(lines) { mutableStateOf(true) }
        LaunchedEffect(f.now, hands == 0L, lines) {
            if (hands != 0L) return@LaunchedEffect
            val i = f.now.coerceAtLeast(0)
            val seen = list.layoutInfo.visibleItemsInfo.firstOrNull { it.index == i }
            when {
                first || seen == null && abs(list.firstVisibleItemIndex - i) > 20 -> list.scrollToItem(i, -up)
                seen == null -> list.animateScrollToItem(i, -up)
                still || Prefs.small -> list.animateScrollBy((seen.offset - up).toFloat(), tween(420))
                else -> withFrameNanos { t -> val gone = list.dispatchRawDelta((seen.offset - up).toFloat()); if (gone != 0f) { waves.now = t; waves.all += Waves.One(gone, i, t) } }
            }
            first = false
        }
        // How visible a line is that's [y] px under the top: it fades out there, and where the buttons begin.
        // (Each line by itself: one picture of the whole page, made again all the time, is a lot for an old phone.)
        val seen = remember(list, high) { { i: Int, by: Float ->
            val it = list.layoutInfo.visibleItemsInfo.firstOrNull { it.index == i }
            val y = (it?.offset ?: 0) + head + by
            val floor = (1f - low()).coerceIn(0.3f, 1f) * high
            ((y + edge) / (high * 0.07f)).coerceIn(0f, 1f) * ((floor - y - (it?.size ?: 0) * 0.62f) / (high * 0.1f)).coerceIn(0f, 1f)
        } }
        LazyColumn(
            Modifier.fillMaxWidth().clipToBounds().layout { m, c -> val o = over.roundToPx(); val h = c.maxHeight + 2 * o; val p = m.measure(c.copy(minHeight = h, maxHeight = h)); layout(p.width, c.maxHeight) { p.place(0, -o) } }, list,
            contentPadding = PaddingValues(start = 24.dp, end = 32.dp, top = 26.dp + over, bottom = maxHeight * 0.75f + over),
        ) {
            itemsIndexed(lines) { i, l -> LyricLine(l, i, lines.getOrNull(i + 1)?.t ?: (l.t + 6000), f, hands == 0L, { waves.of(i) }, seen) { hands = 0; Deck.seek((l.t - 150).coerceAtLeast(0)) } }
        }
    }
}
private val LINE = TextStyle(fontFamily = Head, fontWeight = FontWeight.Bold, fontSize = 33.sp, lineHeight = 40.sp, letterSpacing = (-0.4).sp)
private val DIM = Color(0x57FFFFFF)
private val PAST = Color(0x33FFFFFF)
/** Lines that aren't sung are out of focus, where the phone does that easily. */
private val blurs by lazy { android.os.Build.VERSION.SDK_INT >= 31 && !Prefs.small && android.app.ActivityManager.MemoryInfo().also { com.nortch.music.app.getSystemService(android.app.ActivityManager::class.java).getMemoryInfo(it) }.totalMem.let { it == 0L || it > 5_200_000_000L } }

@Composable private fun LyricLine(l: LLine, i: Int, end: Long, f: Follow, soft: Boolean, late: () -> Float, seen: (Int, Float) -> Float, pick: () -> Unit) {
    val on by remember(f, i) { derivedStateOf { f.now == i } }
    val gone by remember(f, i) { derivedStateOf { i < f.now } }
    val base = animateColorAsState(if (gone && soft) PAST else DIM, tween(650), label = "line")
    val lit = animateFloatAsState(if (on) 1f else 0f, tween(if (on) 200 else 560), label = "lit")
    // The line being sung is a little larger.
    val z = animateFloatAsState(if (on) 1f else 0.95f, spring(0.85f, 120f), label = "size")
    val far = if (blurs) { val n by remember(f, i) { derivedStateOf { if (f.now < 0) 0 else abs(i - f.now).coerceAtMost(5) } }; animateFloatAsState(if (soft) n * 1.5f else 0f, tween(500), label = "far") } else null
    Column(Modifier.fillMaxWidth().graphicsLayer {
        val y = late()
        translationY = y
        scaleX = z.value
        scaleY = z.value
        transformOrigin = TransformOrigin(0f, 0.5f)
        alpha = seen(i, y)
        // (Kept as a picture while it moves: nothing is written again, and it glides between two dots of the screen.)
        compositingStrategy = CompositingStrategy.Offscreen
        // (In steps: each new one is work.)
        val r = ((far?.value ?: 0f) / 0.75f).roundToInt() * 0.75f
        renderEffect = if (r > 0f) BlurEffect(r.dp.toPx(), r.dp.toPx(), TileMode.Decal) else null
    }.clickable(null, null, onClick = pick).padding(vertical = 14.dp)) {
        if (l.text.isEmpty()) { if (end - l.t > 2500) Dots(l.t, end, on, base, f) }
        else Sung(l, end, on, base, lit, f)
        if (l.sub.isNotEmpty()) Small(l.sub, Modifier.padding(top = 3.dp).graphicsLayer { alpha = base.value.alpha + (0.86f - base.value.alpha) * lit.value }, Color.White, 16.sp, 3)
    }
}

/** Nobody sings for a while: three dots that fill up, and breathe. Right before the next line they swell and are gone. */
@Composable private fun Dots(from: Long, to: Long, on: Boolean, base: State<Color>, f: Follow) = Canvas(Modifier.padding(vertical = 8.dp).size(70.dp, 24.dp)) {
    val at = if (on) f.at else from
    val p = if (on) ((at - from) / (to - from - 700f).coerceAtLeast(1f)).coerceIn(0f, 1f) else 0f
    val last = if (on && !still) (1f - (to - EARLY - at) / 480f).coerceIn(0f, 1f) else 0f
    val size = (if (on && !still) 1f + 0.11f * sin(at / 1000f * PI.toFloat() * 0.9f) else 1f) * if (last < 0.45f) 1f + 0.3f * last / 0.45f else 1.3f * (1f - (last - 0.45f) / 0.55f)
    for (k in 0..2) drawCircle(if (on) Color.White.copy(alpha = 0.3f + 0.7f * (p * 3 - k).coerceIn(0f, 1f)) else base.value, 6.dp.toPx() * size, Offset((9 + k * 24).dp.toPx(), center.y))
}

/** Where each word is in its line. */
internal fun spans(t: String): List<IntRange> { val out = ArrayList<IntRange>(); var i = 0; for (w in t.split(' ')) { out += i until i + w.length; i += w.length + 1 }; return out }
/**
 * A line's words. While they're sung, light runs through them, each rises a little as its turn comes, and
 * one that's held glows. When only the line's start is known, light runs through it once and it stays lit.
 */
@Composable private fun Sung(l: LLine, end: Long, on: Boolean, base: State<Color>, lit: State<Float>, f: Follow) {
    val words = remember(l) { spans(l.text) }
    val real = l.ws.size > 1 && l.ws.size == words.size
    val run = remember(l, end) { ((end - l.t) * 0.4f).toLong().coerceIn(260, 900) }
    val starts = remember(l, end) { if (real) l.ws else words.map { l.t + run * it.first / l.text.length.coerceAtLeast(1) } }
    val own = remember(l) { mutableLongStateOf(Long.MAX_VALUE / 2) }
    if (!real) LaunchedEffect(l, on) {
        if (!on || still || Prefs.small) return@LaunchedEffect
        val t0 = withFrameNanos { it }
        own.longValue = l.t - 90
        while (own.longValue < l.t + run + RISE) own.longValue = l.t - 90 + withFrameNanos { it - t0 } / 1_000_000
    }
    var lay by remember(l) { mutableStateOf<TextLayoutResult?>(null) }
    val pen = rememberTextMeasurer(2)
    BasicText(l.text, Modifier.drawWithContent { lay?.let { t ->
        val k = lit.value
        if (k <= 0f) { drawText(t, base.value); return@drawWithContent }
        val ms = if (real) f.at + 90 else own.longValue
        light(t, l.text, words, starts, if (real) end else l.t + run + 1, ms, base.value, k, if (real) pen else null)
    } }, LINE, { lay = it })
}
/** How long a word takes to rise (ms). */
private const val RISE = 380
/** [ms]: where the song is; [k]: how lit the line is as a whole (it fades when the next one is on). [pen]: for the glow. */
private fun DrawScope.light(t: TextLayoutResult, text: String, words: List<IntRange>, starts: List<Long>, end: Long, ms: Long, base: Color, k: Float, pen: TextMeasurer?) {
    val white = lerp(base, Color.White, k)
    val up = 2.6f.dp.toPx() * k
    // All of it was sung.
    if (ms >= maxOf(starts.last() + RISE, minOf(end, starts.last() + 900))) { translate(top = -up) { drawText(t, white) }; return }
    val rtl = t.getParagraphDirection(0) == ResolvedTextDirection.Rtl
    val pad = 3.dp.toPx()
    val soft = 9.dp.toPx()
    for (n in words.indices) {
        // (A word without letters: whatever is before it.)
        val a = words[n].first.coerceAtMost(text.length)
        val b = (words[n].last + 1).coerceAtMost(text.length)
        if (a >= b) continue
        val row = t.getLineForOffset(a)
        // (A word longer than the screen goes on in the next row.)
        val last = t.getLineForOffset(b - 1)
        val x0 = t.getHorizontalPosition(a, true)
        val x1 = if (t.getLineForOffset(b) == row) t.getHorizontalPosition(b, true) else if (rtl) t.getLineLeft(row) else t.getLineRight(row)
        val until = if (n < starts.lastIndex) starts[n + 1] else minOf(end, starts[n] + 900)
        val q = ((ms - starts[n]) / (until - starts[n]).coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
        val r = ((ms - starts[n]) / RISE.toFloat()).coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }
        if (pen != null && q > 0f && until - starts[n] >= 1000 && last == row) {
            val glow = sin(q * PI.toFloat()) * k
            drawText(pen.measure(text.substring(a, b), LINE, softWrap = false, maxLines = 1), Color.White.copy(alpha = 0.5f * glow), Offset(minOf(x0, x1), t.getLineTop(row) - up * r), shadow = Shadow(Color.White.copy(alpha = 0.8f), Offset.Zero, 13.dp.toPx()))
        }
        clipRect(if (last > row) 0f else minOf(x0, x1) - pad, t.getLineTop(row) - up, if (last > row) size.width else maxOf(x0, x1) + pad, t.getLineBottom(last)) {
            translate(top = -up * r) {
                if (q >= 1f) drawText(t, white)
                else {
                    drawText(t, base)
                    val x = x0 + (x1 - x0) * q
                    if (q > 0f) drawText(t, Brush.horizontalGradient(if (rtl) listOf(Color.Transparent, Color.White) else listOf(Color.White, Color.Transparent), x - soft, x + soft), alpha = k)
                }
            }
        }
    }
}

/* ---------------- what you can do with them ---------------- */

@Composable internal fun LyricsMenu(s: Song) = Column {
    val w by Lyrics.state.collectAsStateWithLifecycle()
    val letters by Prefs.letters.collectAsStateWithLifecycle()
    Title("Lyrics", Modifier.padding(horizontal = 20.dp, vertical = 6.dp), 23.sp)
    if (w.modes.isNotEmpty()) Tabs(w.modes.map { it to mapOf("auto" to "Auto", "latin" to "English", "mixed" to "Mixed", "native" to "As written", "both" to "Both").getValue(it) }, letters, Modifier.padding(20.dp, 6.dp)) { Prefs.letters(it) }
    if (w.synced || w.plain.isNotEmpty()) {
        val words = if (w.synced) w.lines.map { it.text } else w.plain.lines()
        Line(onClick = { val at = if (w.synced) w.lines.indexOfLast { it.t <= Deck.player.currentPosition }.coerceAtLeast(0) else 0; Nav.open { LyricsCard(s, words, at) } }) { Icon(Icons.Rounded.FormatQuote, null, Modifier.size(23.dp), Hot); Column { Name("Make a picture"); Small("The lines you love, to send or post.") } }
    }
    if (w.synced && !w.guess && w.song == s.id) InTime(s, w)
    if (w.heard || Lyrics.asFound(s)) Choice(Icons.Rounded.Hearing, if (w.heard) "Use the times as they were found" else "Put them on the voice again") { Lyrics.asFound(s, w.heard) }
    if (w.guess || w.plain.isNotEmpty()) Line(onClick = { Nav.shut(); Nav.timing = s to w.plain }) { Icon(Icons.Rounded.TouchApp, null, Modifier.size(23.dp), Hot); Column { Name("Tap along to time them"); Small(if (w.guess) "They move by a guess now." else "Then they move with the song.") } }
    else if (w.mine && w.synced) Choice(Icons.Rounded.TouchApp, "Time them again") { Nav.shut(); Nav.timing = s to w.lines.joinToString("\n") { it.text } }
    Choice(Icons.Rounded.ContentPaste, if (w.mine) "Edit the pasted lyrics" else "Paste lyrics") { Nav.open { Paste(s) } }
    if (w.others > 0) Choice(Icons.Rounded.SwapHoriz, "Not the right ones? Try others") { Lyrics.another() }
    if (w.mine) Choice(Icons.Rounded.Delete, "Remove the pasted lyrics", true) { Nav.open { Sure("Remove these lyrics?", "They go away for everyone in your cloud. The app then looks online for others.", "Remove") { Cloud.dropLyrics(s.id) } } } else Choice(Icons.Rounded.Refresh, "Look again") { Lyrics.again() }
}

/** The words come too early or too late: two buttons, or one tap when a line begins. */
@Composable private fun InTime(s: Song, w: com.nortch.music.words.Words) = Column(Modifier.padding(20.dp, 10.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color(0x12FFFFFF)).padding(16.dp, 14.dp), Arrangement.spacedBy(10.dp)) {
    val c = Here
    val f = follow(w.lines, false)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Name("Not in time with the song?")
            Small(if (w.heard && Lyrics.lateOf(s) == 0) "They're put on the voice in this song's file." else if (w.late == 0) (if (s.here.isEmpty() && com.nortch.music.cloud.mayAdd(c)) "Put it right once, for everyone." else "Put it right once, on this phone.") else "They come ${"%.1f".format(java.util.Locale.US, abs(w.late) / 1000f)} s ${if (w.late > 0) "later" else "earlier"} now.", lines = 2)
        }
        if (Lyrics.lateOf(s) != 0) Tap(Icons.Rounded.Refresh, "As they were", tint = Soft, size = 21.dp) { Lyrics.move(s, 0) }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Pill("Too early", Modifier.weight(1f)) { Lyrics.move(s, w.late + 200) }
        Pill("Too late", Modifier.weight(1f)) { Lyrics.move(s, w.late - 200) }
    }
    // The line that comes next, or the one that just began.
    val next = w.lines.drop((f.now).coerceAtLeast(0)).firstOrNull { it.text.isNotEmpty() && it.t > f.at - 1200 }
    if (next != null && Tune.on) Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color(0x14FFFFFF)).clickable { Lyrics.move(s, w.late + (Deck.player.currentPosition - 140 - next.t).toInt()) }.padding(14.dp, 12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Icon(Icons.Rounded.TouchApp, null, Modifier.size(23.dp), Hot)
        Column { Small("Or tap here right when you hear"); Name(next.text, lines = 2) }
    }
}

private fun toLrc(l: List<Pair<Long, String>>) = l.joinToString("\n") { (t, x) -> "[%02d:%05.2f] %s".format(java.util.Locale.US, t / 60000, t % 60000 / 1000.0, x) }
@Composable private fun Paste(s: Song) = Column(Modifier.padding(horizontal = 22.dp), Arrangement.spacedBy(10.dp)) {
    val w = remember { Lyrics.state.value }
    var text by remember { mutableStateOf(if (!w.mine) "" else if (w.synced && !w.guess) toLrc(w.lines.map { (it.t - w.late).coerceAtLeast(0) to it.text }) else w.plain) }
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
                else Pill("Save", Modifier.weight(1f), true) { Cloud.saveLyrics(s.id, toLrc(at.zip(lines))); if (Lyrics.lateOf(s) != 0) Lyrics.move(s, 0); say("Timed lyrics saved for everyone."); Nav.timing = null }
            }
        }
    }
}
