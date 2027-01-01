package com.nortch.music.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nortch.music.R
import com.nortch.music.Seen
import com.nortch.music.app
import com.nortch.music.cloud.Cloud
import com.nortch.music.play.Deck
import com.nortch.music.words.DEAR_TAPS
import com.nortch.music.words.FACES
import com.nortch.music.words.TAPS
import com.nortch.music.words.greeting
import java.util.Calendar
import kotlin.random.Random
import kotlinx.coroutines.delay

val Symbols = FontFamily(Font(R.font.faces, FontWeight.Normal))
/** Whoever turned animations off on their phone gets none here. */
val still by lazy { android.provider.Settings.Global.getFloat(app.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }

/** A feeling that takes over the face for a moment: feel("liked"). */
object Mood {
    var face by mutableStateOf<String?>(null)
        private set
    private val calm = Runnable { face = null }
    fun feel(name: String, ms: Long = 1800) { face = name; com.nortch.music.main.run { removeCallbacks(calm); postDelayed(calm, ms) } }
}

/* ---------------- hearts that float up from a spot ---------------- */

private class Up(val x: Float, val y: Float, val from: Long, val side: Float, val turn: Float, val big: Float)
private val flying = mutableStateListOf<Up>()
fun hearts(at: Offset, n: Int = 7) {
    if (still) return
    val t = android.os.SystemClock.uptimeMillis()
    repeat(n) { flying += Up(at.x, at.y, t + it * 60, Random.nextFloat() - 0.5f, (Random.nextFloat() - 0.5f) * 70, 0.6f + Random.nextFloat() * 0.9f) }
}
/** Hearts from all over the screen. */
fun rain(n: Int) {
    val d = app.resources.displayMetrics
    repeat(n) { i -> com.nortch.music.main.postDelayed({ hearts(Offset(d.widthPixels * (0.08f + 0.84f * Random.nextFloat()), d.heightPixels * (0.55f + 0.4f * Random.nextFloat())), 4) }, i * 170L) }
}
@Composable fun Hearts() {
    if (flying.isEmpty()) return
    var now by remember { mutableLongStateOf(android.os.SystemClock.uptimeMillis()) }
    LaunchedEffect(Unit) { while (flying.isNotEmpty()) { withFrameMillis { now = android.os.SystemClock.uptimeMillis() }; flying.removeAll { now - it.from > 1500 } } }
    val heart = remember { Path().apply { moveTo(0f, 8f); cubicTo(-14f, -2f, -8f, -12f, 0f, -5f); cubicTo(8f, -12f, 14f, -2f, 0f, 8f) } }
    val c = Hot
    Canvas(Modifier.fillMaxSize()) {
        flying.forEach { h ->
            val p = (now - h.from) / 1400f
            if (p in 0f..1f) translate(h.x + h.side * 120.dp.toPx() * p, h.y - 150.dp.toPx() * p * (2 - p)) { rotate(h.turn * p, Offset.Zero) { scale(h.big * density * minOf(1f, p * 6), Offset.Zero) { drawPath(heart, c.copy(alpha = (1.4f - 1.4f * p).coerceIn(0f, 1f))) } } }
        }
    }
}

/* ---------------- a face ---------------- */

/** One face that blinks (or dances). */
@Composable fun Face(name: String, m: Modifier = Modifier, size: TextUnit = 28.sp, color: Color = Hot) {
    val (a, b) = FACES[name] ?: FACES.getValue("hi")
    var shut by remember(name) { mutableStateOf(false) }
    val life = LocalLifecycleOwner.current
    LaunchedEffect(name, life) {
        if (still) return@LaunchedEffect
        val each = when (name) { "dance" -> 430L; "night" -> 900L; else -> 0L }
        life.whileSeen { while (true) { delay(if (each > 0) each else if (shut) 170 else 1900 + Random.nextLong(1800)); shut = !shut } }
    }
    Text(if (shut) b else a, m.clearAndSetSemantics { }, color, fontSize = size, fontFamily = Symbols, maxLines = 1, softWrap = false)
}

fun today(): String = Calendar.getInstance().run { "%02d-%02d".format(java.util.Locale.US, get(Calendar.MONTH) + 1, get(Calendar.DAY_OF_MONTH)) }

/** The greeting: letters type in, the name bounces, and the face likes being tapped. */
@OptIn(ExperimentalLayoutApi::class)
@Composable fun Hello(m: Modifier = Modifier) {
    val c = Here
    val online by Cloud.online.collectAsStateWithLifecycle()
    val d = Tune
    val dancer by com.nortch.music.Prefs.dancer.collectAsStateWithLifecycle()
    val hour = Clock.hour
    val gift = c.gift
    val name = c.me?.name?.substringBefore(' ').orEmpty()
    val g = remember(name, hour, online, gift) { greeting(name, hour, online, Seen.away, gift?.nick.orEmpty(), gift?.hellos.orEmpty(), gift?.days.orEmpty(), today(), Seen.n) }
    var seen by remember(g) { mutableIntStateOf(if (still) g.text.length else 0) }
    val pop = remember(g) { Animatable(if (still) 1f else 0f) }
    val peek = remember(g) { Animatable(if (still) 1f else 0f) }
    var settled by remember { mutableStateOf(false) }
    var taps by remember { mutableIntStateOf(0) }
    var quick by remember { mutableIntStateOf(0) }
    var last by remember { mutableLongStateOf(0L) }
    val spot = remember { Spot() }
    val jump = remember { Animatable(1f) }
    LaunchedEffect(g) {
        // (An emoji is two letters long: never half of one.)
        while (seen < g.text.length) { delay(42); seen++; if (g.text[seen - 1].isHighSurrogate()) seen++ }
        delay(60)
        pop.animateTo(1f, spring(0.42f, Spring.StiffnessMediumLow))
        peek.animateTo(1f, spring(0.5f, Spring.StiffnessMediumLow))
        if (g.special) { hearts(spot.middle, 16); rain(14) }
    }
    LaunchedEffect(Unit) { delay(6000); settled = true }
    LaunchedEffect(taps) { if (taps > 0) { jump.snapTo(1.35f); jump.animateTo(1f, spring(0.35f, Spring.StiffnessMedium)); delay(2200); taps = 0 } }
    FlowRow(
        m.clearAndSetSemantics { contentDescription = "${g.text} ${g.name}".trim(); heading(); onClick("Say hi back") { taps++; true } },
        horizontalArrangement = Arrangement.spacedBy(9.dp), verticalArrangement = Arrangement.Center,
    ) {
        val size = (g.text.length + g.name.length).let { if (it > 21) 20 else if (it > 13) 22 else 29 }.sp
        // (The letters to come already have their place, so nothing moves.)
        Text(buildAnnotatedString { append(g.text.take(seen)); pushStyle(SpanStyle(Color.Transparent)); append(g.text.drop(seen)); pop() }, color = Paper, fontSize = size, fontFamily = Head, fontWeight = FontWeight.Bold, lineHeight = size * 1.2)
        if (g.name.isNotEmpty()) Text(g.name, Modifier.graphicsLayer { scaleX = 0.4f + 0.6f * pop.value; scaleY = scaleX; alpha = pop.value.coerceIn(0f, 1f); translationY = (1 - pop.value) * 24 }, Hot, fontSize = size, fontFamily = Head, fontWeight = FontWeight.Bold, lineHeight = size * 1.2, maxLines = 1)
        Box(
            Modifier.align(Alignment.CenterVertically).spot(spot).graphicsLayer { alpha = peek.value.coerceIn(0f, 1f); scaleX = jump.value * (0.5f + 0.5f * peek.value); scaleY = scaleX; rotationZ = (jump.value - 1) * 30 }
                .clickable(null, null) {
                    val t = android.os.SystemClock.uptimeMillis()
                    quick = if (t - last < 900) quick + 1 else 1
                    last = t
                    taps++
                    if (quick % 3 == 0) hearts(spot.middle, 4)
                    // Five quick taps open the hidden playlist, for whoever has one.
                    if (quick >= 5 && (!gift?.ours.isNullOrEmpty() || !gift?.opens.isNullOrEmpty())) { quick = 0; hearts(spot.middle, 14); Nav.go(View.Ours) }
                }.padding(vertical = 4.dp),
        ) {
            val felt = Mood.face
            if (taps > 0 && felt == null) Text((if (gift != null) DEAR_TAPS else TAPS).let { it[(taps - 1) % it.size] }, color = Hot, fontSize = 26.sp, fontFamily = Symbols, maxLines = 1, softWrap = false)
            else Face(felt ?: if (settled && d.on && !g.special && !dancer) "dance" else g.face, size = if (g.text.length + g.name.length > 13) 20.sp else 26.sp)
        }
    }
}

private val PRESS = listOf("Press play\u2026 I'm ready", "Give me a beat", "One song? Pleaseee", "My feet are itching\u2026", "Wake me up with a song")
/** Under the greeting, as long as there's a song: who dances to it, and its words. Tapped, the song's page opens with the whole stage. */
@Composable fun Dances() {
    val c = Here
    val dancer by com.nortch.music.Prefs.dancer.collectAsStateWithLifecycle()
    val on = Tune.on
    val s = Tune.song?.let { c.song[it] }
    val w by com.nortch.music.words.Lyrics.state.collectAsStateWithLifecycle()
    androidx.compose.animation.AnimatedVisibility(dancer && s != null, enter = androidx.compose.animation.expandVertically(spring(0.85f, 260f)) + androidx.compose.animation.fadeIn(), exit = androidx.compose.animation.shrinkVertically() + androidx.compose.animation.fadeOut()) {
        Box(Modifier.padding(start = 10.dp, end = 10.dp, bottom = 12.dp).fillMaxWidth().height(146.dp).clickable(null, null, onClickLabel = if (on) "The whole stage" else "Play") { if (on) { Nav.stage = true; Nav.side = "song"; Nav.now = true } else Deck.toggle() }) {
            val two = pair(s) != null
            Show(s, "strip", Modifier.fillMaxSize(), seen = { Lift.at < 1f })
            // Beside it, when it has no words: what it dances to, or that it waits.
            val line = if (!on) PRESS[((s?.ms ?: 0) % PRESS.size).toInt()] else if (w.song == s?.id && !w.synced && w.state != "load") s?.title.orEmpty() else ""
            androidx.compose.animation.Crossfade(line, Modifier.align(Alignment.CenterEnd).fillMaxWidth(if (two) 0.42f else 0.6f).padding(end = 10.dp), label = "line") { t ->
                if (t.isNotEmpty()) androidx.compose.foundation.layout.Column(verticalArrangement = Arrangement.spacedBy(2.dp)) { Title(t, size = 20.sp, lines = 2, color = if (on) Color.White else Color(0xB3FFFFFF)); if (on) Small(s?.artist.orEmpty(), size = 14.sp, color = Color(0xB3FFFFFF)) }
            }
        }
    }
}

/** Where something is on the screen, asked for only when it's needed (for [hearts]). */
class Spot { internal var at: LayoutCoordinates? = null; val middle get() = at?.takeIf { it.isAttached }?.boundsInRoot()?.center ?: Offset.Zero }
fun Modifier.spot(s: Spot) = onPlaced { s.at = it }
