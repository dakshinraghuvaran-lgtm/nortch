package com.nortch.music.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Checkroom
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nortch.music.Prefs
import com.nortch.music.Seen
import com.nortch.music.cloud.Cloud
import com.nortch.music.cloud.Gift
import com.nortch.music.words.JAR
import com.nortch.music.words.Taken
import com.nortch.music.words.dayTitle
import com.nortch.music.words.dearly
import com.nortch.music.words.greeting
import com.nortch.music.words.many
import com.nortch.music.words.nextNote
import com.nortch.music.words.notesLeft
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.random.Random
import kotlinx.coroutines.delay
import org.json.JSONArray

// The first page of whoever somebody made something special for: a face that lives there, and a jar
// of little notes, one for every day.

// (A greeting is typed once: not again when the page comes back.)
private val typed = HashSet<String>()
private var greeted: com.nortch.music.words.Greeting? = null

/** Words that come letter by letter. (The ones to come already have their place, so nothing moves.) */
@Composable private fun Typed(text: String, size: TextUnit, m: Modifier = Modifier, once: Boolean = false) {
    var n by remember(text) { mutableIntStateOf(if (still || once && text in typed) text.length else 0) }
    LaunchedEffect(text) { while (n < text.length) { delay(34); n++; if (text[n - 1].isHighSurrogate()) n++ }; if (once) typed += text }
    Text(buildAnnotatedString { append(text.take(n)); pushStyle(SpanStyle(Color.Transparent)); append(text.drop(n)); pop() }, m, Paper, fontSize = size, fontFamily = Head, fontWeight = FontWeight.Bold, lineHeight = size * 1.22)
}
/** The color her face is drawn in: white on a bright look. */
internal val Line1 get() = if (theme.top != null) Color.White else Hot

private val TAPPED = listOf("laugh", "love", "wink", "shy", "kiss", "oh", "cat", "peek")
// (Where each kind of words goes on: not the same one every time the app opens.)
private val turn = HashMap<String, Int>()
private fun words(what: String, name: String, from: String): String { val n = (turn[what] ?: Random.nextInt(50)) + 1; turn[what] = n; return dearly(what, n, name, from) }

@Composable fun Hers(g: Gift) {
    val c = Here
    val online by Cloud.online.collectAsStateWithLifecycle()
    val wears by Prefs.wears.collectAsStateWithLifecycle()
    val hour = Clock.hour
    val on = Tune.on
    val from = c.people.firstOrNull { it.id == g.from }
    val name = g.nick.ifEmpty { c.me?.name?.substringBefore(' ').orEmpty() }
    val giver = from?.name?.substringBefore(' ').orEmpty()
    val hi = remember(name, hour, online, g) { greeting(name, hour, online, Seen.away, g.nick, g.hellos, g.days, today(), Seen.n) }
    val b = rememberBeing { if (!online) "sad" else if (hour < 5 || hour >= 23 && !on) "sleepy" else if (on) "happy" else "calm" }
    SideEffect { b.hat = hi.special; b.wears = wears; b.beat = on }
    val spot = remember { Spot() }
    val life = LocalLifecycleOwner.current

    // What it says for a moment, instead of the greeting.
    var said by remember { mutableStateOf<String?>(null) }
    var until by remember { mutableLongStateOf(0L) }
    fun say1(what: String, ms: Long = 3400) { said = words(what, name, giver).ifEmpty { null }; until = android.os.SystemClock.uptimeMillis() + ms }
    LaunchedEffect(said, until) { if (said != null) { delay((until - android.os.SystemClock.uptimeMillis()).coerceAtLeast(0)); said = null } }

    LaunchedEffect(hi) { if (greeted == hi) return@LaunchedEffect; greeted = hi; delay(500); when { hi.special -> { b.feel("love", 6000); hearts(spot.middle, 16); rain(14) }; hi.face == "missed" -> b.feel("sad", 2600); online -> b.feel("happy", 2400) }; b.push(up = 120f) }
    // What happens elsewhere in the app shows on its face, too.
    val felt = Mood.face
    LaunchedEffect(felt) { when (felt) { null -> {}; "liked" -> { b.feel("love", 3200); b.float('h', 4); say1("liked") }; "love" -> { b.feel("love", 4000); b.float('h', 4) }; "wear" -> { b.feel("happy", 2200); b.push(up = 160f); say1("wear") }; "jar" -> { b.feel("shy", 4200); b.float('h', 3); say1("jar") }; else -> b.feel("happy", 3000) } }
    val song = Tune.song
    val sung = remember { mutableStateOf(song) }
    LaunchedEffect(song, on) { if (on && song != null && sung.value != song) { sung.value = song; delay(900); b.feel("sing", 3800); b.float('n', 4); say1("song") } }
    val with = from?.now?.on == true && System.currentTimeMillis() - from.now.at < 100_000
    LaunchedEffect(with) { if (with) { delay(2500); b.feel("love", 3000); say1("with", 4200) } }
    // Now and then something small, by itself.
    LaunchedEffect(life) {
        if (!still) life.whileSeen {
            while (true) {
                delay(22_000 + Random.nextLong(20_000))
                if (said != null || b.held || Lift.at > 0f) continue
                when { Tune.on -> { b.feel("sing", 3000); b.float('n', 3) }; !Cloud.online.value -> say1("sad"); Clock.hour < 5 || Clock.hour >= 23 -> { b.float('z', 3); say1("sleepy") }; else -> { b.feel(listOf("happy", "wink", "cat", "love").random(), 1800); say1("idle") } }
            }
        }
    }

    var taps by remember { mutableIntStateOf(Random.nextInt(8)) }
    var quick by remember { mutableIntStateOf(0) }
    var last by remember { mutableLongStateOf(0L) }
    Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 14.dp)) {
        // While a song plays, it grows a body and dances, and the other one comes along.
        val dancer by Prefs.dancer.collectAsStateWithLifecycle()
        val dances = on && dancer && song != null
        var out by remember { mutableStateOf(dances) }
        LaunchedEffect(dances) { if (dances) out = true else { delay(if (still) 0 else 620); out = false } }
        val high by animateDpAsState(if (dances) 172.dp else 98.dp, spring(0.85f, 260f), label = "room")
        Box(Modifier.fillMaxWidth().height(high)) {
            val did = { what: String ->
                when (what) {
                    "tap" -> {
                        val t = android.os.SystemClock.uptimeMillis()
                        quick = if (t - last < 900) quick + 1 else 1
                        last = t
                        // Five quick taps open the hidden playlist, for whoever has one.
                        if (quick >= 5 && (g.ours.isNotEmpty() || g.opens.isNotEmpty())) { quick = 0; hearts(spot.middle, 14); Nav.go(View.Ours) }
                        else { val p = TAPPED[taps++ % TAPPED.size]; b.feel(p, 2600); if (p == "love" || p == "kiss") b.float('h', if (p == "kiss") 1 else 3); say1(p) }
                    }
                    "stroke" -> { b.float('h', 2); say1("stroke") }
                    "hold" -> say1("hold", 60_000)
                    "hug" -> { hearts(spot.middle, 12); say1("hug", 2600); if (from != null) Love.hug(from) { said = words("sent", name, giver); until = android.os.SystemClock.uptimeMillis() + 3600 } }
                }
            }
            // (Its brackets begin a little inside its picture.)
            if (!out && !dances) Alive(b, Modifier.offset((-17).dp).padding(top = 16.dp).spot(spot), 158.dp, Line1, "${hi.text} ${hi.name}".trim(), says = did)
            else Show(song?.let { c.song[it] }, "strip", Modifier.fillMaxSize(), b, Line1, { Lift.at < 1f }, dances, Triple(62f, 57f, 158f / 240f), Modifier.spot(spot).touched(b, did))
            Row(Modifier.align(Alignment.TopEnd).padding(top = 4.dp)) { Tap(Icons.Rounded.Checkroom, "Dress it up") { Nav.open { Dress() } }; Tap(Icons.Rounded.History, "Recents") { Nav.go(View.Recent) }; Tap(Icons.Rounded.Settings, "Settings") { Nav.go(View.Settings) } }
        }
        val text = "${hi.text} ${hi.name}".trim()
        // (Always as high as its biggest line, and the greeting keeps its place while something else is said: nothing under it moves.)
        Box(Modifier.padding(top = 8.dp, end = 10.dp).heightIn(min = with(LocalDensity.current) { (29 * 1.22f).sp.toDp() })) {
            Typed(text, if (text.length > 32) 21.sp else if (text.length > 20) 24.sp else 29.sp, Modifier.graphicsLayer { alpha = if (said == null) 1f else 0f }, true)
            said?.let { Typed(it, if (it.length > 27) 19.sp else if (it.length > 19) 23.sp else 28.sp) }
        }
    }
}

/** For whoever makes it: what lives on their first page. */
@Composable fun Preview(who: String, look: String) {
    val t = themeOf(look)
    val b = rememberBeing { "happy" }
    var said by remember { mutableStateOf("") }
    var n by remember { mutableIntStateOf(0) }
    val spot = remember { Spot() }
    val giver = Here.me?.name?.substringBefore(' ').orEmpty()
    fun say1(what: String) { said = words(what, who, giver) }
    Row(Modifier.padding(vertical = 8.dp).fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(t.top ?: Color(0xFF2A2533), t.ink))).padding(12.dp, 14.dp, 16.dp, 14.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Alive(b, Modifier.spot(spot), 132.dp, if (t.top != null) Color.White else t.hot, "The face on their first page") { what ->
            when (what) { "tap" -> { val p = TAPPED[n++ % TAPPED.size]; b.feel(p, 2400); if (p == "love" || p == "kiss") b.float('h', 3); say1(p) }; "hug" -> { hearts(spot.middle, 10); said = "For real, $who's hug comes to your phone ♡" }; else -> say1(what) }
        }
        Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
            Name(said.ifEmpty { "This one lives in $who's app" }, color = Color.White, size = 15.5.sp, lines = 3)
            if (said.isEmpty()) Small("Tap it, stroke it, hold it.", color = Color(0xD9FFFFFF), lines = 2)
        }
    }
}

/* ---------------- what it wears ---------------- */

@OptIn(ExperimentalLayoutApi::class)
@Composable fun Dress() = Column(Modifier.padding(horizontal = 20.dp), Arrangement.spacedBy(12.dp)) {
    val wears by Prefs.wears.collectAsStateWithLifecycle()
    Title("Dress me uppp", size = 23.sp)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp), maxItemsInEachRow = 3) {
        WEAR.forEach { (id, title) ->
            val b = rememberBeing { if (wears == id) "happy" else "calm" }
            SideEffect { b.wears = id; b.stir() }
            Column(Modifier.weight(1f).clip(RoundedCornerShape(18.dp)).background(Card).border(if (wears == id) 2.dp else 1.dp, if (wears == id) Hot else Color(0x1FFFFFFF), RoundedCornerShape(18.dp)).clickable { Prefs.wears(id); b.push(up = 170f); Mood.feel("wear") }.padding(4.dp, 14.dp, 4.dp, 10.dp), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
                Alive(b, wide = 92.dp, color = Line1, touch = false)
                Small(title, color = if (wears == id) Hot else Soft, size = 12.5.sp)
            }
        }
        // (So the last ones aren't wider than the others.)
        repeat((3 - WEAR.size % 3) % 3) { Spacer(Modifier.weight(1f)) }
    }
}

/* ---------------- the jar ---------------- */

object Jar {
    private fun day() = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
    var taken by mutableStateOf(load())
        private set
    private fun load() = runCatching { JSONArray(Prefs.get("jar") ?: "[]").let { a -> List(a.length()) { a.getJSONArray(it).run { Taken(getString(0), getString(1)) } } } }.getOrDefault(emptyList())
    val today get() = taken.lastOrNull()?.takeIf { it.day == day() }
    fun next(jar: List<String>) = nextNote(jar, taken, day())
    fun take(jar: List<String>) { val n = next(jar) ?: return; taken = (taken + Taken(day(), n)).takeLast(800); Prefs.put("jar", JSONArray(taken.map { JSONArray(listOf(it.day, it.text)) }).toString()) }
    /** (For the pictures.) */
    internal fun set(l: List<Taken>) { taken = l }
}
val Gift.notes get() = jar ?: JAR

/** One note a day: it comes out of the jar when it's tapped. */
@Composable fun JarCard(g: Gift) {
    val jar = g.notes
    if (jar.isEmpty()) return
    val name = g.nick.ifEmpty { Here.me?.name?.substringBefore(' ').orEmpty() }
    // (Looked at again when the day turns.)
    val day = Clock.day
    val out = remember(Jar.taken, day) { Jar.today }
    var fresh by remember { mutableStateOf(false) }
    val spot = remember { Spot() }
    val lid = remember { Animatable(if (out != null) 1f else 0f) }
    val shake = remember { Animatable(0f) }
    val life = LocalLifecycleOwner.current
    LaunchedEffect(out != null) { lid.animateTo(if (out != null) 1f else 0f, spring(0.45f, Spring.StiffnessLow)) }
    // It wiggles now and then, until it's opened.
    LaunchedEffect(out == null, life) { if (out == null && !still) life.whileSeen { while (true) { delay(5200); repeat(2) { shake.animateTo(1f, tween(70)); shake.animateTo(-1f, tween(110)) }; shake.animateTo(0f, tween(80)) } } }
    Row(
        Modifier.padding(16.dp, 0.dp, 16.dp, 12.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(if (out == null) Hot.copy(alpha = 0.26f) else Card)
            .clickable { if (out == null) { fresh = true; Jar.take(jar); hearts(spot.middle, 14); Mood.feel("jar") } else Nav.open { Notes(g) } }.padding(14.dp, 13.dp, 16.dp, 13.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        Glass1(notesLeft(jar, Jar.taken), { lid.value }, Modifier.size(56.dp, 66.dp).spot(spot).graphicsLayer { rotationZ = shake.value * 5f })
        Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
            if (out == null) { Name("A little note for todayyy", size = 16.5.sp, lines = 2); Small("Tap the jar. One opens every day.", lines = 2) }
            else {
                Small("Today's little note", color = Hot, size = 12.5.sp)
                val t = out.text.replace("{name}", name)
                if (fresh) Typed(t, 18.sp) else Text(t, color = Paper, fontSize = 18.sp, fontFamily = Head, fontWeight = FontWeight.Bold, lineHeight = 22.sp)
            }
        }
    }
}
/** All the notes that are out of the jar. */
@Composable fun Notes(g: Gift) {
    val name = g.nick.ifEmpty { Here.me?.name?.substringBefore(' ').orEmpty() }
    LazyColumn(Modifier.heightIn(max = 560.dp), contentPadding = PaddingValues(20.dp, 0.dp, 20.dp, 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { Title("Your little notes", size = 23.sp) }
        items(Jar.taken.asReversed()) { n ->
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Hot.copy(alpha = 0.16f)).padding(16.dp, 12.dp), Arrangement.spacedBy(3.dp)) {
                Small(runCatching { dayTitle(SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(n.day)!!.time, System.currentTimeMillis()) }.getOrDefault(n.day), color = Hot, size = 12.5.sp)
                Text(n.text.replace("{name}", name), color = Paper, fontSize = 17.sp, fontFamily = Body, lineHeight = 23.sp)
            }
        }
        item { Small("${many(notesLeft(g.notes, Jar.taken), "more")} in the jar. One opens every day.".replace("mores", "more"), Modifier.padding(4.dp, 2.dp), size = 14.sp) }
    }
}

/** The jar: glass with folded hearts in it; fewer of them every day. [lid]: how far it's open. */
@Composable private fun Glass1(left: Int, lid: () -> Float, m: Modifier) {
    val line = Line1
    val heart = remember { Path().apply { moveTo(0f, 9f); cubicTo(-15f, -1.5f, -9f, -13f, 0f, -5.5f); cubicTo(9f, -13f, 15f, -1.5f, 0f, 9f); close() } }
    Canvas(m.semantics { contentDescription = "${many(left, "note")} in the jar" }) {
        val u = size.width / 56f
        scale(u, u, Offset.Zero) {
            drawRoundRect(Color.White.copy(alpha = 0.13f), Offset(5f, 15f), Size(46f, 49f), CornerRadius(13f))
            // Folded hearts, in rows from the bottom.
            val n = left.coerceAtMost(14)
            val colors = listOf(Color(0xFFFF6F9F), Color(0xFFFFC1D8), Color(0xFFFFD36E), Color.White, Color(0xFFFF9B8A))
            for (i in 0 until n) { val row = i / 4; val x = 13.5f + (i % 4) * 9.8f + (row % 2) * 3f - 1f; val y = 56f - row * 9.6f; translate(x, y) { rotate((i * 47 % 50 - 25).toFloat(), Offset.Zero) { scale(0.52f, 0.52f, Offset.Zero) { drawPath(heart, colors[i * 7 % 5]) } } } }
            drawRoundRect(line, Offset(5f, 15f), Size(46f, 49f), CornerRadius(13f), style = Stroke(3f))
            drawLine(Color.White.copy(alpha = 0.55f), Offset(12f, 27f), Offset(12f, 44f), 2.6f, androidx.compose.ui.graphics.StrokeCap.Round)
            // The lid swings up at its left end.
            val k = lid()
            translate(-3f * k, -1f * k) { rotate(-20f * k, Offset(8f, 12f)) { drawRoundRect(line, Offset(7f, 6.5f), Size(42f, 8f), CornerRadius(3.4f)) } }
        }
    }
}
