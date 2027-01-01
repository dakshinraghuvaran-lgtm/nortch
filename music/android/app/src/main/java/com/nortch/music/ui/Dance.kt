package com.nortch.music.ui

import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.layout.layout
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nortch.app.lyrics.LLine
import com.nortch.music.Prefs
import com.nortch.music.cloud.Member
import com.nortch.music.cloud.Song
import com.nortch.music.play.Beat
import com.nortch.music.play.Deck
import com.nortch.music.words.Lyrics
import com.nortch.music.words.vibeOf
import kotlin.math.PI
import kotlin.math.sin
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay

// The face with a body, dancing to what plays; the words of the song come out of its mouth.
// For the two of them there are two.

/* ---------------- what kind of song ---------------- */

/** love | fire | party | calm | sad: what somebody picked for this song, what it says itself, or what it sounds like. */
@Composable internal fun vibe(s: Song?): String {
    if (s == null) return "calm"
    val own by Prefs.vibes.collectAsStateWithLifecycle()
    val w by Lyrics.state.collectAsStateWithLifecycle()
    val words = if (w.song == s.id) w.plain.ifEmpty { if (w.synced) w.lines.joinToString(" ") { it.text } else "" } else ""
    val told = remember(s, words) { vibeOf(s.title, s.artist, s.album, s.genre, words) }
    val life = LocalLifecycleOwner.current
    // (Nothing says so: it listens for a while. One that pushes is danced, the others are swayed to.)
    var push by remember(s.id) { mutableFloatStateOf(-1f) }
    LaunchedEffect(s.id, told) { if (told.isEmpty()) life.whileSeen { while (true) { delay(3000); if (Tune.on) { val d = Beat.drive; push = if (push < 0f) d else if (d > 0.95f) 1f else if (d < 0.6f) 0f else push } } } }
    return own[s.id] ?: told.ifEmpty { if (push in 0f..0.75f) "calm" else "party" }
}
/** What it can be told to dance to this song. */
internal val WAYS = listOf("" to "By itself", "love" to "Love", "fire" to "Fire", "party" to "Party", "calm" to "Calm", "sad" to "Sad")

/* ---------------- the words ---------------- */

/** When each word of a line is sung: known, or spread over the time it has. */
internal fun startsOf(l: LLine, end: Long): List<Long> {
    val w = spans(l.text)
    if (l.ws.size > 1 && l.ws.size == w.size) return l.ws
    val run = minOf((end - l.t) * 0.72f, 500f + l.text.length * 105f)
    return w.map { l.t + (run * it.first / l.text.length.coerceAtLeast(1)).toLong() }
}

private val SUNG = TextStyle(fontFamily = Head, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp)

/** The line that's sung: each word flies from the mouth to its place. The one before floats off. */
internal class Voice(private val pen: TextMeasurer) {
    private class Word(val t: TextLayoutResult, val at: Offset, val from: Long)
    private class Row(val i: Int, val all: List<Word>, val end: Long)
    var lines = emptyList<LLine>()
        set(v) { if (v !== field) { field = v; now = null; old = null; wide = 0f } }
    private var now: Row? = null
    private var old: Row? = null
    private var wide = 0f
    /** Two that sing take turns, line by line. */
    var two = false
    private fun p() = Deck.player.currentPosition
    /** How long ago this one of them began a word (ms); less than 0: it's not its turn, or nobody sings. */
    fun age(right: Boolean): Long {
        if (lines.isEmpty()) return -1
        val t = p() + LEAD
        val i = rowAt(lines, t)
        val l = lines.getOrNull(i) ?: return -1
        if (l.text.isBlank() || two && right != (i % 2 == 1)) return -1
        val s = startsOf(l, endOf(i))
        val k = s.indexOfLast { it <= t }
        return if (k < 0) -1 else t - s[k]
    }
    private fun endOf(i: Int) = lines.getOrNull(i + 1)?.t ?: (lines[i].t + 6000)
    private fun DrawScope.row(i: Int, room: Rect, middle: Boolean, sizes: FloatArray): Row {
        val l = lines[i]
        val end = endOf(i)
        val starts = startsOf(l, end)
        val w = Constraints(maxWidth = room.width.toInt().coerceAtLeast(40))
        var style = SUNG
        var t: TextLayoutResult? = null
        // (As large as it can be in three rows.)
        for (z in sizes) { style = SUNG.copy(fontSize = z.sp, lineHeight = (z * 1.16f).sp, textAlign = if (middle) TextAlign.Center else TextAlign.Start); t = pen.measure(l.text, style, constraints = w); if (t.lineCount <= 3 && t.size.height <= room.height) break }
        t!!
        // (Written on the whole width, also when it's shorter.)
        val dx = if (middle) room.left + (room.width - t.size.width) / 2 else room.left
        val dy = if (middle) room.bottom - t.size.height else room.top + (room.height - t.size.height) / 2
        val one = style.copy(textAlign = TextAlign.Start)
        return Row(i, spans(l.text).mapIndexedNotNull { n, r ->
            if (r.isEmpty()) return@mapIndexedNotNull null
            val a = t.getHorizontalPosition(r.first, true)
            val k = t.getLineForOffset(r.first)
            val b = if (t.getLineForOffset(r.last + 1) == k) t.getHorizontalPosition(r.last + 1, true) else t.getLineRight(k)
            Word(pen.measure(l.text.substring(r.first, r.last + 1), one, softWrap = false, maxLines = 1), Offset(dx + minOf(a, b), dy + t.getLineTop(k)), starts[n])
        }, minOf(end, starts.last() + 4500))
    }
    /** [room]: where the words go; [mouths]: where they come from. */
    fun DrawScope.draw(room: Rect, mouths: (Boolean) -> Offset, middle: Boolean, sizes: FloatArray, hot: Color) {
        if (lines.isEmpty()) return
        val t = p() + LEAD
        val i = rowAt(lines, t)
        if (wide != room.width) { wide = room.width; now = null; old = null }
        if (now?.i != i) { old = now?.takeIf { it.i == i - 1 }; now = if (i < 0 || lines[i].text.isBlank()) null else row(i, room, middle, sizes) }
        old?.let { r -> val k = (t - r.end) / OUT; if (k < 1f) for (w in r.all) word(w, w.at - Offset(0f, 30.dp.toPx() * k * k), 1f, (1 - k).coerceIn(0f, 1f) * 0.8f, 0f, hot) else old = null }
        now?.let { r ->
            val from = mouths(two && r.i % 2 == 1)
            val gone = ((t - r.end) / OUT).coerceIn(0f, 1f)
            for (w in r.all) {
                val k = (t - w.from) / FLY
                if (k <= 0f) continue
                val home = w.at - Offset(0f, 30.dp.toPx() * gone * gone)
                if (k >= 1f) { word(w, home, 1f, 1f - gone, (1f - (t - w.from - FLY) / 700f).coerceIn(0f, 1f), hot); continue }
                // (A little further than its place, and back.)
                val u = k - 1
                val e = 1 + 2.2f * u * u * u + 1.2f * u * u
                val mid = Offset(w.t.size.width / 2f, w.t.size.height / 2f)
                val a = from - mid
                val bow = sin(k * PI.toFloat()) * 20.dp.toPx()
                word(w, Offset(a.x + (home.x - a.x) * e, a.y + (home.y - a.y) * e - bow), 0.16f + 0.84f * e, (k * 4).coerceIn(0f, 1f), 1f, hot)
            }
        }
    }
    private fun DrawScope.word(w: Word, at: Offset, z: Float, a: Float, lit: Float, hot: Color) {
        if (a <= 0.01f) return
        withTransform({ translate(at.x, at.y); scale(z, z, Offset(w.t.size.width / 2f, w.t.size.height / 2f)) }) { drawText(w.t, lerp(Color.White, hot, lit * 0.75f), alpha = a, shadow = SHADE) }
    }
    private companion object { const val LEAD = 140L; const val FLY = 400f; const val OUT = 420f; val SHADE = Shadow(Color(0x59000000), Offset(0f, 2f), 7f) }
}

/* ---------------- who dances ---------------- */

/** Whom there are two figures for, if there's anyone: what the other one is called, and whether they hear this song right now. */
internal class Pair2(val name: String, val own: String, val together: Boolean, val mine: String)
@Composable internal fun pair(s: Song?): Pair2? {
    val c = Here
    if (!com.nortch.music.cloud.duo(c, Prefs.duo.collectAsStateWithLifecycle().value)) return null
    val o: Member = dear(c) ?: return null
    val now = o.now
    return Pair2(c.gifts[o.id]?.nick?.ifEmpty { null } ?: o.name.substringBefore(' '), c.gift?.nick?.ifEmpty { null } ?: c.me?.name?.substringBefore(' ').orEmpty(), now?.on == true && System.currentTimeMillis() - now.at < 100_000 && (s == null || now.song == s.id), if (c.gift != null) "her" else "him")
}

/**
 * The show: one that dances, or two. [kind]: "strip" (beside the words, on the first page) | "stage" (the
 * words above it) | "one" (only the figure, small). [seen]: it's on the screen now. [body]: false: it's
 * only a face, at [face] (its middle, and how large, in dp); then it grows out of that. [touch]: for fingers
 * on the figures.
 */
@Composable internal fun Show(s: Song?, kind: String, m: Modifier = Modifier, a: Being = rememberBeing { "calm" }, color: Color = Color.White, seen: () -> Boolean = { true }, body: Boolean = true, face: Triple<Float, Float, Float>? = null, touch: Modifier = Modifier) {
    val on = Tune.on && s != null
    val how = vibe(s)
    val two = if (kind == "one") null else pair(s)
    val dears = com.nortch.music.cloud.both(Here); val hers = Here.gift != null
    val b = rememberBeing { "calm" }
    val wears by Prefs.wears.collectAsStateWithLifecycle()
    val w by Lyrics.state.collectAsStateWithLifecycle()
    val pen = rememberTextMeasurer(24)
    val voice = remember(pen) { Voice(pen) }
    val look by rememberUpdatedState(seen)
    val there by remember { derivedStateOf { look() } }
    val dance = on && there && body
    SideEffect {
        voice.lines = if (w.synced && w.song == s?.id) w.lines else emptyList()
        voice.two = two != null
        a.sings = { voice.age(false) }
        b.sings = { voice.age(true) }
        // (Hers wears what she picked. His is the one with the headphones.)
        if (two != null) { val her = wears.ifEmpty { "bow" }; if (two.mine == "her") { a.wears = her; b.wears = "phones" } else { a.wears = "phones"; b.wears = "bow" } } else if (dears) a.wears = if (hers) wears else "phones"
        for (x in listOf(a, b)) { x.body = body; x.limbs.vibe = how; x.limbs.apart = if (two != null) APART else 0f; if (still) x.stand() }
        b.leads = false
        b.limbs.mirror = true
        a.partner = if (two != null) b else null
        a.dance(dance && !still)
        b.dance(dance && two != null && !still)
        a.stir(); b.stir()
    }
    // (Elsewhere the same face lives without a body.)
    DisposableEffect(a) { onDispose { a.body = false; a.grown = 0f; a.dance(false); a.partner = null; a.sings = { -1L } } }
    val life = LocalLifecycleOwner.current
    LaunchedEffect(a, life) { if (!still) life.whileSeen { a.live() } }
    LaunchedEffect(b, two != null, life) { if (!still && two != null) life.whileSeen { b.live() } }
    LaunchedEffect(dance, life) { if (dance) life.whileSeen { Beat.eyes++; try { awaitCancellation() } finally { Beat.eyes-- } } }
    val flames = remember { Flames() }
    val air = remember { Air() }
    val hot = if (how == "love" || two != null) PINK else Hot
    val label = if (s == null) "" else if (two != null) "Two figures that dance to ${s.title}" else "A figure that dances to ${s.title}"
    Box(m) {
        Canvas(Modifier.fillMaxSize().clearAndSetSemantics { contentDescription = label }) {
            a.frame
            val f = Place(size, kind, two != null, density)
            val g = a.grown.coerceIn(0f, 1f)
            if (g > 0.02f) translate(f.x, f.y) { scale(f.u, f.u, Offset.Zero) { with(air) { draw(how, a, two != null, kind, g) }; if (a.fire > 0.01f) with(flames) { draw(a.clock, a.level, a.fire * g, if (two != null) 200f else 112f, FLOOR + 4f, -62f, FLAME) } } }
        }
        // (A layer of its own: an arm leaves a gap around it where it crosses the body. It's larger than its
        // place: a hand that's raised far isn't cut off.)
        Canvas(Modifier.fillMaxSize().layout { m, c -> val e = EDGE.roundToPx(); val p = m.measure(Constraints.fixed(c.maxWidth + 2 * e, c.maxHeight + 2 * e)); layout(c.maxWidth, c.maxHeight) { p.place(-e, -e) } }.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) { inset(EDGE.toPx()) {
            val f = Place(size, kind, two != null, density)
            if (two != null) { b.frame; val g = b.grown.coerceIn(0f, 1f); if (g > 0.02f) translate(f.x + f.off, f.y) { scale(f.u, f.u, Offset.Zero) { scale(g, g, Offset(0f, FLOOR)) { with(b) { whole(if (two.mine == "her") color else HERS, CHEEK, DARK) } } } } }
            // (Out of the face that was there.)
            val g = if (face == null) 1f else a.grown.coerceIn(0f, 1f)
            fun to(from: Float, x: Float) = from + (x - from) * g
            val u = to((face?.third ?: 0f) * density, f.u)
            translate(to((face?.first ?: 0f) * density, f.x - f.off), to((face?.second ?: 0f) * density, f.y)) { scale(u, u, Offset.Zero) { with(a) { whole(if (two?.mine == "her") HERS else color, CHEEK, DARK) } } }
        } }
        if (kind != "one" && body) Canvas(Modifier.fillMaxSize()) {
            a.frame
            val f = Place(size, kind, two != null, density)
            if (two != null && kind == "stage") for (r in listOf(false, true)) {
                val t = pen.measure((if (r) two.name else two.own) + if (r && two.together) "  \u2665 hears it too" else "", NAMES, softWrap = false, maxLines = 1)
                drawText(t, Color.White, Offset(f.x + (if (r) f.off else -f.off) - t.size.width / 2f, f.y + (FLOOR + 14f) * f.u), alpha = 0.85f * (if (r) b else a).grown.coerceIn(0f, 1f))
            }
            if (!on) return@Canvas
            with(voice) { draw(f.room, { r -> val x = if (r) b else a; Offset(f.x + if (r) f.off else -f.off, f.y) + x.mouth() * f.u }, kind == "stage", if (kind == "stage") BIG else SMALL, hot) }
        }
        if (touch != Modifier) Box((if (kind == "strip") Modifier.fillMaxHeight().fillMaxWidth(0.52f) else Modifier.fillMaxSize()).then(touch))
    }
}
/** One or two of them: only the two are asked. */
@Composable internal fun Duo() {
    val c = Here
    if (!com.nortch.music.cloud.both(c)) return
    val on = com.nortch.music.cloud.duo(c, Prefs.duo.collectAsStateWithLifecycle().value)
    val who = dear(c)?.let { c.gifts[it.id]?.nick?.ifEmpty { null } ?: it.name.substringBefore(' ') } ?: "the other one"
    Switched("Two figures", "You and $who dance together, in the app and on the widget. Off: only one dances.", on) { Prefs.duo(it) }
}
/** How far hands may reach past it. */
private val EDGE = 28.dp
/** The same figures on a picture, for the home screen. [her]: for two, whether the first one is her. */
internal class Painted(val two: Boolean, her: Boolean, /** One of the two it's made for. */ dear: Boolean) {
    private val a = Being { "calm" }
    private val b = Being { "calm" }
    private val flames = Flames()
    private val air = Air()
    private val mine = if (two && her) HERS else Color.White
    private val other = if (her) Color.White else HERS
    private val off = if (two) APART / 2 else 0f
    init {
        b.limbs.mirror = true
        if (two) { val x = Prefs.wears.value.ifEmpty { "bow" }; a.wears = if (her) x else "phones"; b.wears = if (her) "phones" else "bow" } else a.wears = if (her) Prefs.wears.value else if (dear) "phones" else ""
    }
    /** In place [k] of a move (see [movesOf]), or on its way to the next one; "" when nothing plays. */
    fun pose(move: String, k: Int, part: Float, vibe: String, sung: Boolean, t: Float) {
        for (x in listOf(a, b)) {
            x.limbs.apart = if (two) APART else 0f
            x.pose(move.ifEmpty { "sway" }, k, vibe, sung, part)
            if (move.isEmpty()) { x.limbs.rest(); x.limbs.settle(); x.be(if (two) "happy" else "calm"); x.shades = 0f; x.rosy = 0f; x.fire = 0f }
            x.limbs.thump = if (part > 0f || move.isEmpty()) 0.1f else 0.85f
            x.clock = t
        }
    }
    /** Where the mouth of the one that's nearer to the words is. */
    val mouth get() = if (two) b.mouth() + Offset(off, 0f) else a.mouth()
    /** What's around them: only the light, and what floats in it. */
    fun DrawScope.behind(vibe: String) = with(air) { draw(vibe, a, two, "strip", 1f) }
    /** The middle between their faces is at (0, 0). */
    fun DrawScope.draw(color: Color = mine) {
        if (a.fire > 0.01f) with(flames) { draw(a.clock, a.level, a.fire, if (two) 200f else 112f, FLOOR + 4f, -62f, FLAME) }
        drawContext.canvas.saveLayer(Rect(-400f, -300f, 400f, 300f), androidx.compose.ui.graphics.Paint())
        if (two) translate(off, 0f) { with(b) { whole(other, CHEEK, DARK) } }
        translate(-off, 0f) { with(a) { whole(color, CHEEK, DARK) } }
        drawContext.canvas.restore()
    }
}
/** What's danced to it right now, as far as it's known without listening for long. */
internal fun vibeNow(s: Song?): String {
    if (s == null) return "calm"
    val w = Lyrics.state.value
    return Prefs.vibes.value[s.id] ?: vibeOf(s.title, s.artist, s.album, s.genre, if (w.song == s.id) w.plain.ifEmpty { if (w.synced) w.lines.joinToString(" ") { it.text } else "" } else "").ifEmpty { if (Beat.drive in 0.01f..0.75f) "calm" else "party" }
}
/** A tap that leaves the others theirs (two taps are a heart). */
internal fun Modifier.poked(f: () -> Unit) = pointerInput(Unit) { awaitEachGesture { val d = awaitFirstDown(false); while (true) { val c = awaitPointerEvent().changes.firstOrNull { it.id == d.id } ?: break; if ((c.position - d.position).getDistance() > viewConfiguration.touchSlop) break; if (!c.pressed) { if (c.uptimeMillis - d.uptimeMillis < 400) f(); break } } } }
private val DARK = Color(0xFF17131C)
private val NAMES = TextStyle(fontFamily = Body, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
/** How far from each other two stand. */
internal const val APART = 192f
private val BIG = floatArrayOf(30f, 26f, 22f, 19f)
private val SMALL = floatArrayOf(22f, 19f, 16.5f, 14.5f)
private val PINK = Color(0xFFFF7EB0)
private val CHEEK = Color(0xFFFF5C95)
private val HERS = Color(0xFFFFE3EE)
/** From the outside in. */
internal val FLAME = listOf(Color(0xFFE8322E), Color(0xFFFF7A22), Color(0xFFFFD25E), Color(0xFF190A10))

/** Where the figures stand, and where the words have room. */
private class Place(size: Size, kind: String, two: Boolean, d: Float) {
    val u = when (kind) { "strip" -> minOf(size.height / 262f, size.width * (if (two) 0.52f else 0.4f) / (if (two) APART + 176f else 200f)); "one" -> minOf(size.height / 262f, size.width / 230f); else -> minOf(size.height * 0.62f / 232f, size.width / (if (two) 470f else 300f)) }
    val off = if (two) APART / 2 * u else 0f
    // (Their names have room under them.)
    val y = size.height - (FLOOR + 10f) * u - if (two && kind == "stage") 20 * d else 0f
    val x = if (kind == "strip") off + (if (two) 112f else 126f) * u else size.width / 2
    val room = if (kind == "strip") Rect(x + off + 126f * u, (if (size.height > 160 * d) 48 else 6) * d, size.width - 8 * d, size.height - 10 * d) else Rect(size.width * 0.03f, 4 * d, size.width * 0.97f, (y - 80f * u).coerceAtLeast(size.height * 0.28f))
}

/* ---------------- the air around them ---------------- */

/** A warm glow with small hearts, sparks over the flames, lamps that turn, or rain. */
internal class Air {
    private val heart = Path().apply { moveTo(0f, 9f); cubicTo(-15f, -1.5f, -9f, -13f, 0f, -5.5f); cubicTo(9f, -13f, 15f, -1.5f, 0f, 9f); close() }
    private val beam = Path()
    private val seed = FloatArray(64) { kotlin.random.Random(it * 13 + 5).nextFloat() }
    fun DrawScope.draw(how: String, a: Being, two: Boolean, kind: String, g: Float) {
        val t = a.clock
        val w = if (two) 190f else 112f
        val love = a.rosy * g
        val thump = a.limbs.thump
        // The floor.
        drawOval(Color.Black.copy(alpha = 0.22f * g), Offset(-w * 0.62f * g, FLOOR - 3f), Size(w * 1.24f * g, 17f))
        if (kind == "one") return
        if (love > 0.01f) {
            val r = w * (1.5f + 0.16f * thump)
            drawCircle(Brush.radialGradient(0f to Color(0xFFFF6FA5).copy(alpha = 0.42f * love), 0.55f to Color(0xFFFF6FA5).copy(alpha = 0.16f * love), 1f to Color.Transparent, center = Offset(0f, 30f), radius = r), r, Offset(0f, 30f))
            for (i in 0..8) { val k = (t * (0.13f + 0.1f * seed[i]) + seed[i + 20]) % 1f; val x = (seed[i + 9] * 2 - 1) * w * 1.05f + sin(t * 1.3f + i) * 9f; val z = 0.45f + 0.65f * seed[i + 30]; translate(x, FLOOR - 15f - k * 250f) { scale(z, z, Offset.Zero) { drawPath(heart, Color(0xFFFF8DB8), alpha = sin(k * PI.toFloat()) * 0.75f * love) } } }
        }
        val fire = a.fire
        if (fire > 0.01f) {
            drawCircle(Brush.radialGradient(0f to Color(0xFFFF6A2B).copy(alpha = 0.4f * fire), 1f to Color.Transparent, center = Offset(0f, 60f), radius = w * 1.5f), w * 1.5f, Offset(0f, 60f))
            for (i in 0..15) { val k = (t * (0.3f + 0.35f * seed[i]) + seed[i + 20]) % 1f; val x = (seed[i + 9] * 2 - 1) * w * 1.1f + sin(t * 2.3f + i * 2) * 11f * k; drawCircle(lerp(Color(0xFFFFE08A), Color(0xFFFF5A36), k), (1f - k) * (2f + 3f * seed[i + 30]), Offset(x, FLOOR - 20f - k * 265f), alpha = (1f - k) * fire) }
        }
        if (how == "party" && a.dancing) for (i in 0..1) {
            val lean = sin(t * 1.15f + i * 2.6f) * 84f
            val s = if (i == 0) -1f else 1f
            beam.rewind(); beam.moveTo(s * w * 0.95f, -150f); beam.lineTo(s * w * 0.1f + lean - 56f, FLOOR + 6f); beam.lineTo(s * w * 0.1f + lean + 56f, FLOOR + 6f); beam.close()
            drawPath(beam, Brush.verticalGradient(0f to (if (i == 0) Hot else Color(0xFF8FB8FF)).copy(alpha = 0.3f + 0.16f * thump), 1f to Color.Transparent, startY = -150f, endY = FLOOR))
        }
        if (how == "sad" && a.dancing) for (i in 0..15) { val k = (t * (0.7f + 0.4f * seed[i]) + seed[i + 20]) % 1f; val x = (seed[i + 9] * 2 - 1) * w * 1.15f; val y = -130f + k * 282f; drawLine(Color(0xFF9FC6FF), Offset(x, y), Offset(x - 2.5f, y + 13f), 2.4f, StrokeCap.Round, alpha = 0.34f * sin(k * PI.toFloat())) }
        if (how == "calm") drawCircle(Brush.radialGradient(0f to Color.White.copy(alpha = 0.12f + 0.05f * thump), 1f to Color.Transparent, center = Offset(0f, 30f), radius = w * 1.4f), w * 1.4f, Offset(0f, 30f))
    }
}
