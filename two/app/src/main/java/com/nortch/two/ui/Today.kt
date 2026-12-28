package com.nortch.two.ui

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nortch.two.*
import com.nortch.two.State
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

fun buzz(c: Context, beat: Boolean = false) = runCatching {
    @Suppress("DEPRECATION") val v = c.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
    @Suppress("DEPRECATION")
    if (beat) { if (Build.VERSION.SDK_INT >= 26) v.vibrate(VibrationEffect.createWaveform(BEAT.copyOf(4), -1)) else v.vibrate(BEAT.copyOf(4), -1) }
    else if (Build.VERSION.SDK_INT >= 26) v.vibrate(VibrationEffect.createOneShot(18, 90)) else v.vibrate(16)
}

@Composable fun TodayView(s: State) {
    val day = remember(s) { today() }
    var old by remember { mutableStateOf<List<Pic>>(emptyList()) }
    LaunchedEffect(s.pair, day) { if (s.phase == Phase.In && !shooting) old = Us.thisDay() }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 28.dp)) {
        item {
            Row(Modifier.fillMaxWidth().padding(start = 22.dp, end = 10.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Small(weekday(day), Modifier.weight(1f), bold = true)
                Tap(Icons.Rounded.Settings, "Settings", tint = skin.soft) { Nav.go(View.Settings) }
            }
        }
        item { Circles(s, Modifier.padding(horizontal = 14.dp)) }
        item { Count(s, day) }
        if (s.phase == Phase.Waiting) item { Invite(s, Modifier.padding(16.dp, 6.dp)) }
        item {
            Row(Modifier.fillMaxWidth().padding(16.dp, 14.dp), Arrangement.spacedBy(10.dp)) {
                Quick(Icons.Rounded.PhotoCamera, "Photo") { Nav.photos() }
                Quick(Icons.Rounded.Gesture, "Draw") { Nav.go(View.Draw) }
                Quick(Icons.Rounded.EditNote, "Note") { Nav.go(View.Notes) }
                Quick(Icons.Rounded.Mail, "Letter") { Nav.go(View.WriteLetter) }
            }
        }
        s.notes.firstOrNull { it.letter && it.by != s.uid && it.read == 0L && it.open.isNotEmpty() && it.open <= day }?.let { n -> item { Envelope(n, s, Modifier.padding(16.dp, 6.dp).fillMaxWidth()) { Nav.go(View.Letter(n.id)) } } }
        item { Question(s, day, Modifier.padding(16.dp, 6.dp)) }
        val then = old.firstOrNull()
        if (then != null) item { Shown(then, s, "${many(day.take(4).toLong() - then.day.take(4).toLong(), "year")} ago today") }
        s.pics.maxByOrNull { it.at }?.takeIf { it.id != then?.id }?.let { p -> item { Shown(p, s, if (p.drawn) (if (p.by == s.uid) "You drew this" else "${s.other} drew this") else (if (p.by == s.uid) "You added this" else "${s.other} added this")) } }
        s.notes.firstOrNull { !it.letter && it.by != s.uid }?.let { n ->
            item { Card(Modifier.padding(16.dp, 6.dp).press { Nav.go(View.Notes) }, skin.them) { Say(n.text, color = OnColor, size = if (n.text.length < 60) 24.sp else 18.sp, lines = 6); Small("${s.other}, ${ago(n.at)}", Modifier.padding(top = 10.dp), OnColor.copy(alpha = 0.72f)) } }
        }
        soonest(s, day).firstOrNull()?.let { (n, d) -> item { val left = between(day, d) ?: 0; Row(Modifier.padding(16.dp, 6.dp).fillMaxWidth().press { Nav.go(View.Plans) }.clip(RoundedCornerShape(26.dp)).background(skin.card).padding(20.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) { Title(if (left == 0L) "Today" else count(left), size = 34.sp); Words(if (left == 0L) n else "${if (left == 1L) "day" else "days"} to $n", Modifier.weight(1f), lines = 2) } } }
    }
}
/** The screens are drawn for a picture, without a cloud. */
var shooting = false

@Composable private fun RowScope.Quick(icon: ImageVector, name: String, f: () -> Unit) = Column(Modifier.weight(1f).press(f = f).clip(RoundedCornerShape(22.dp)).background(skin.card).padding(vertical = 14.dp), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
    Icon(icon, null, Modifier.size(25.dp), skin.ink); Words(name, size = snug(14f), bold = true, lines = 1)
}
@Composable private fun Shown(p: Pic, s: State, title: String) = Column(Modifier.padding(16.dp, 6.dp).fillMaxWidth().press { Nav.go(View.Look(p.id)) }.clip(RoundedCornerShape(26.dp)).background(skin.card)) {
    Picture(p, Modifier.fillMaxWidth().aspectRatio(p.ratio.coerceIn(0.85f, 1.8f)), true)
    Row(Modifier.padding(18.dp, 13.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { Dot(s.who(p.by), 30.dp); Column(Modifier.weight(1f)) { Words(p.text.ifEmpty { title }, bold = true, lines = 2); Small(if (p.text.isEmpty()) short(p.day) else "$title, ${short(p.day)}", lines = 1) } }
}

/* ---------------- the two ---------------- */

/**
 * You and them. Where the circles meet is the third color. A finger held on yours leans it over and
 * sends a hug; when both hold at once, wherever they are, the two become one and both phones beat.
 */
@Composable fun Circles(s: State, m: Modifier = Modifier) {
    val c = LocalContext.current
    val scope = rememberCoroutineScope()
    var mine by remember { mutableStateOf(false) }
    var theirs by remember { mutableStateOf(false) }
    val both = mine && theirs
    // (The hint goes once you know it.)
    var hugsSent by remember { mutableIntStateOf(Prefs.get("hugs")?.toIntOrNull() ?: 0) }
    LaunchedEffect(s.them?.hold) { val h = s.them?.hold ?: 0; theirs = h > 0 && Math.abs(System.currentTimeMillis() - h) < 150_000; if (theirs) { delay(7000); theirs = false } }
    LaunchedEffect(both) { while (both) { buzz(c, true); delay(900) } }
    // They come together when the app opens.
    val near = remember { Animatable(if (shooting) 1f else 0f) }
    LaunchedEffect(Unit) { near.animateTo(1f, spring(0.62f, 55f)) }
    val lean by animateFloatAsState(if (mine) 1f else 0f, spring(0.6f, 160f), label = "me")
    val lean2 by animateFloatAsState(if (theirs) 1f else 0f, spring(0.6f, 160f), label = "them")
    val hugged = remember { Animatable(0f) }
    val hug by Us.hugs.collectAsState()
    LaunchedEffect(hug) { if (hug > 0 && System.currentTimeMillis() - hug < 60_000) { buzz(c, true); say("${s.other} is thinking of you"); hugged.animateTo(1f, spring(0.5f, 140f)); hugged.animateTo(0f, spring(0.6f, 90f)) } }
    var wink by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { if (!shooting) while (true) { delay(4200); wink = true; delay(170); wink = false } }
    val k = skin
    val two = s.them != null
    BoxWithConstraints(m.fillMaxWidth().semantics { contentDescription = "You feel ${feels(s.me?.face ?: "")}. ${s.other} feels ${feels(s.them?.face ?: "")}." }) {
        val d = minOf(maxWidth * 0.62f, 230.dp)
        val px = with(LocalDensity.current) { d.toPx() }
        val w = with(LocalDensity.current) { maxWidth.toPx() }
        // How far apart the middles are.
        fun gap(): Float { val rest = 1.16f - 0.58f * near.value; return px * (rest - (lean + maxOf(lean2, hugged.value)) * 0.24f) }
        Canvas(Modifier.fillMaxWidth().height(d)) {
            val r = size.height / 2; val g = gap() / 2; val x = size.width / 2
            val a = Path().apply { addOval(Rect(Offset(x - g, r), r)) }
            val b = Path().apply { addOval(Rect(Offset(x + g, r), r)) }
            drawPath(a, k.me)
            if (two) { drawPath(b, k.them); drawPath(Path.combine(PathOperation.Intersect, a, b), k.mix) }
            else drawCircle(k.ink.copy(alpha = 0.35f), r - 2.dp.toPx(), Offset(x + g, r), style = Stroke(2.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(7.dp.toPx(), 9.dp.toPx()))))
        }
        // The faces sit in the part that's only theirs.
        val size = with(LocalDensity.current) { (d * 0.155f).toSp() }
        @Composable fun At(right: Boolean, content: @Composable BoxScope.() -> Unit) = Box(Modifier.offset { val side = if (right) 1 else -1; IntOffset((w / 2 + side * (gap() / 2 + px * 0.11f) - px * 0.33f).roundToInt(), 0) }.size(d * 0.66f, d), Alignment.Center, content = content)
        At(false) { s.me?.let { Column(horizontalAlignment = Alignment.CenterHorizontally) { Swap(it.face) { f -> Face(if (wink) blink(f) else f, size) }; Small(it.name, color = OnColor.copy(alpha = 0.75f), lines = 1, bold = true) } } }
        At(true) { s.them?.let { Column(horizontalAlignment = Alignment.CenterHorizontally) { Swap(it.face) { f -> Face(if (wink) blink(f) else f, size) }; Small(it.name, color = OnColor.copy(alpha = 0.75f), lines = 1, bold = true) } } ?: Face("?", size, color = k.soft) }
        Box(Modifier.align(Alignment.CenterStart).offset { IntOffset((w / 2 - gap() / 2 - px / 2).roundToInt(), 0) }.size(d).clip(CircleShape)
            .semantics { contentDescription = "Your circle"; onClick("Change how you feel") { Nav.sheet = { Feeling(Us.now) }; true }; if (two) onLongClick("Send a hug") { Us.hug(); true } }
            .pointerInput(two) {
                detectTapGestures(onPress = {
                    val t = System.currentTimeMillis()
                    val j = scope.launch { delay(230); if (two) { mine = true; buzz(c); while (true) { Us.hold(true); delay(3500) } } }
                    val ok = tryAwaitRelease()
                    j.cancel()
                    if (mine) { mine = false; Us.hold(false); if (System.currentTimeMillis() - t > 600) { Us.hug(); hugsSent++; Prefs.put("hugs", "$hugsSent"); buzz(c, true); say("Sent to ${s.other}") } }
                    else if (ok) Nav.sheet = { Feeling(Us.now) }
                })
            })
    }
    AnimatedContent(if (both) "You're both here" else if (theirs) "${s.other} is holding on right now. Hold yours too" else if (mine) "Let go to send it" else if (two && hugsSent < 3) "Tap for your mood, hold for a hug" else "", transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "hint") { Small(it, Modifier.fillMaxWidth().padding(24.dp, 12.dp, 24.dp, 0.dp), align = TextAlign.Center) }
}
@Composable private fun Swap(face: String, content: @Composable (String) -> Unit) { val a = remember(face) { Animatable(if (shooting) 1f else 0.5f) }; LaunchedEffect(face) { a.animateTo(1f, spring(0.42f, 400f)) }; Box(Modifier.graphicsLayer { scaleX = a.value; scaleY = a.value }) { content(face) } }

/** A dozen faces. */
@Composable fun Feeling(s: State) = Column(Modifier.fillMaxWidth().padding(20.dp, 4.dp, 20.dp, 28.dp), Arrangement.spacedBy(10.dp)) {
    Title("How do you feel?", Modifier.padding(bottom = 6.dp), 25.sp)
    FACES.chunked(3).forEach { row ->
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
            row.forEach { (f, name) ->
                val on = f == s.me?.face
                Column(Modifier.weight(1f).press(name) { Us.face(f); Nav.sheet = null }.clip(RoundedCornerShape(22.dp)).background(if (on) skin.me else skin.ink.copy(alpha = 0.06f)).padding(vertical = 15.dp), Arrangement.spacedBy(5.dp), Alignment.CenterHorizontally) {
                    Face(f, 25.sp, color = if (on) OnColor else skin.ink); Small(name, color = if (on) OnColor else skin.soft, lines = 1)
                }
            }
        }
    }
}

/** The number of days; a tap says it in years and months. */
@Composable private fun Count(s: State, day: String) {
    var words by remember { mutableStateOf(false) }
    val n = between(s.since, day)
    if (n == null || n < 0) {
        var pick by remember { mutableStateOf(false) }
        Column(Modifier.fillMaxWidth().padding(24.dp, 14.dp), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) { Title("When did you two begin?", size = 25.sp, align = TextAlign.Center); Button("Choose the day") { pick = true } }
        if (pick) PickDay(day, { it <= day }, { pick = false }) { Us.since(it) }
        return
    }
    val soon = remember(s.since, day) { milestone(s.since, day) }
    val party = remember(s.since, day) { big(s.since, day) }
    Column(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp).press("Say it another way") { words = !words }.animateContentSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        if (words) Title(span(s.since, day), Modifier.padding(24.dp, 18.dp), 31.sp, align = TextAlign.Center)
        else { Title(count(n), size = 84.sp, lines = 1); Say(if (n == 1L) "day of us" else "days of us", size = 20.sp) }
        Small(party ?: if (words) "since ${long(s.since)}" else soon?.let { "${many(it.left, "day")} to ${it.name}" }.orEmpty(), Modifier.padding(top = 6.dp), if (party != null) skin.ink else skin.soft, bold = party != null)
    }
}

/** Alone still: the code for the other one. */
@Composable fun Invite(s: State, m: Modifier = Modifier) {
    val c = LocalContext.current
    Card(m, skin.me) {
        Say("Your code for two", color = OnColor, size = 19.sp)
        Title(showCode(s.pair), Modifier.padding(vertical = 8.dp), 36.sp, OnColor, 1)
        Words("They install the app, choose \"I have a code\" and type this. After that nobody else can ever come in.", color = OnColor.copy(alpha = 0.8f), size = 15.sp)
        Spacer(Modifier.height(14.dp))
        Button("Send the code", Modifier.fillMaxWidth(), back = Color.White, icon = Icons.Rounded.Share) {
            runCatching { c.startActivity(android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, "Our code for the Only Us app: ${showCode(s.pair)}"), null)) }
        }
    }
}

/* ---------------- the question ---------------- */

@Composable fun Question(s: State, day: String, m: Modifier = Modifier) {
    val done = s.asks.firstOrNull { it.day == day }
    val q = done?.q ?: remember(day, s.pair) { questionFor(day, s.pair) }
    var writing by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf("") }
    val mine = done?.said?.get(s.uid) ?: s.mine
    Card(m.animateContentSize(), skin.mix) {
        Row(verticalAlignment = Alignment.CenterVertically) { Small("Today's question", Modifier.weight(1f), OnColor.copy(alpha = 0.75f), bold = true); if (s.asks.isNotEmpty()) Small("All answers", Modifier.press { Nav.go(View.Answers) }.padding(6.dp), OnColor, bold = true) }
        Title(q, Modifier.padding(top = 6.dp, bottom = 16.dp), 26.sp, OnColor, 8)
        if (done != null) Said2(done, s)
        else if (mine != null) { Answer("You", mine, skin.me); Small("Yours is in. It opens when ${s.other} answers too.", Modifier.padding(top = 12.dp), OnColor.copy(alpha = 0.75f)) }
        else {
            if (s.them?.asked == day) Small("${s.other} answered. Give yours to see it.", Modifier.padding(bottom = 12.dp), OnColor, bold = true)
            if (writing) {
                Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color.White.copy(alpha = 0.55f)).padding(16.dp)) { Field(text, { text = it.take(1000) }, hint = "Your answer", lines = 3, size = 17.sp, bare = true) }
                Spacer(Modifier.height(12.dp))
                Button("Send", Modifier.fillMaxWidth(), back = Color.White, on = text.isNotBlank()) { Us.answer(q, text) }
            } else Button("Answer", Modifier.fillMaxWidth(), back = Color.White) { writing = true }
        }
    }
}
@Composable private fun Answer(who: String, text: String, back: Color) = Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(back).padding(16.dp, 12.dp)) { Small(who, color = OnColor.copy(alpha = 0.72f), bold = true); Words(text, size = 16.5.sp, color = OnColor) }
@Composable fun Said2(a: Ask, s: State) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { a.said[s.uid]?.let { Answer("You", it, skin.me) }; a.said.entries.firstOrNull { it.key != s.uid }?.let { Answer(s.other, it.value, skin.them) } }

@Composable fun AnswersView(s: State) = Column(Modifier.fillMaxSize()) {
    Top("All answers")
    LazyColumn(contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 28.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        items(s.asks.size, { s.asks[it].day }) { i -> val a = s.asks[i]; Card { Small(short(a.day), bold = true); Say(a.q, Modifier.padding(top = 4.dp, bottom = 14.dp)); Said2(a, s) } }
    }
}

/** What's coming: the name and the next date of each day, soonest first. */
fun soonest(s: State, day: String): List<Pair<String, String>> {
    val own = s.days.mapNotNull { d -> val n = if (d.yearly) next(d.day, day) else d.day; if (n < day) null else d.name to n }
    val us = if (number(s.since) != null && s.since < day) milestone(s.since, day)?.let { listOf("${it.name} of us" to it.day) }.orEmpty() else emptyList()
    return (own + us).sortedBy { it.second }
}
