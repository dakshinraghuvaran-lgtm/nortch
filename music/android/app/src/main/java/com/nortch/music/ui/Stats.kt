package com.nortch.music.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nortch.music.Prefs
import com.nortch.music.app
import com.nortch.music.cloud.*
import com.nortch.music.play.*
import com.nortch.music.say
import com.nortch.music.words.*
import com.nortch.music.work
import kotlinx.coroutines.*

// What you listened to: any week, month or year, with a goal for the day and badges.

private fun least(ms: Long) = if (ms in 1..59_999) "1 min" else long(ms)
private fun hour(h: Int) = "${if (h % 12 == 0) 12 else h % 12} ${if (h < 12) "am" else "pm"}"
private fun date(at: Long, f: String) = java.text.SimpleDateFormat(f, java.util.Locale.ENGLISH).format(java.util.Date(at))
private class Bar(val from: Long, val to: Long, val name: String, val short: String) { var ms = 0L }
private fun midnight() = java.util.Calendar.getInstance().apply { set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0); set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0) }
private fun parts(span: String, first: Long): List<Bar> {
    fun day(back: Int) = midnight().apply { add(java.util.Calendar.DAY_OF_YEAR, -back) }.timeInMillis
    fun month(back: Int) = midnight().apply { set(java.util.Calendar.DAY_OF_MONTH, 1); add(java.util.Calendar.MONTH, -back) }.timeInMillis
    fun days(n: Int) = List(n) { i -> val a = day(n - 1 - i); Bar(a, day(n - 2 - i), date(a, "EEE, d MMM"), if (n > 7) (if (date(a, "d").toInt() % 5 == 0) date(a, "d") else "") else date(a, "EEE")) }
    fun months(n: Int) = List(n) { i -> val a = month(n - 1 - i); Bar(a, month(n - 2 - i), date(a, "MMMM yyyy"), if (n > 12) (if (date(a, "M") == "1") date(a, "yyyy") else "") else date(a, "MMM").take(if (n > 7) 1 else 3)) }
    return when (span) { "week" -> days(7); "month" -> days(30); "year" -> months(12); else -> { val now = java.util.Calendar.getInstance(); val f = java.util.Calendar.getInstance().apply { if (first > 0) timeInMillis = first }; months(((now.get(java.util.Calendar.YEAR) - f.get(java.util.Calendar.YEAR)) * 12 + now.get(java.util.Calendar.MONTH) - f.get(java.util.Calendar.MONTH) + 1).coerceIn(6, 36)) } }
}
private var spanNow by mutableStateOf("week")
private class Sums(val span: Span, val bars: List<Bar>, val before: Long, val days: Map<String, Long>, val row: Pair<Int, Int>, val badges: List<Badge>)

@Composable fun Stats() {
    val c by Cloud.state.collectAsStateWithLifecycle()
    val goal by Prefs.goal.collectAsStateWithLifecycle()
    val all by produceState<List<Play>?>(null, c.plays.size) { value = runCatching { Cloud.playsEver() }.getOrNull() ?: c.plays }
    val v by produceState<Sums?>(null, all, c.song, spanNow) {
        val a = all ?: return@produceState
        value = withContext(Dispatchers.Default) {
            val bars = parts(spanNow, a.lastOrNull()?.at ?: 0)
            val from = if (spanNow == "ever") 0 else bars[0].from
            for (p in a) bars.firstOrNull { p.at >= it.from && p.at < it.to }?.let { it.ms += p.ms }
            val days = daysOf(a)
            Sums(spanOf(a, c.song, from), bars, if (from == 0L) 0 else spanOf(a, c.song, from - (System.currentTimeMillis() - from), from).ms, days, streak(days), badges(a, c.song))
        }
    }
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, Below), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { Box(Modifier.offset((-16).dp)) { BackBar("Your stats") } }
        val s = v
        if (s == null) { item { Small("Adding it up…", size = 15.sp) }; return@LazyColumn }
        if (all?.isEmpty() == true) { item { Empty("Nothing here yet", "Play some music and come back.") { Face("nolyrics", size = 34.sp) } }; return@LazyColumn }
        item { Tabs(listOf("week" to "Week", "month" to "Month", "year" to "Year", "ever" to "All time"), spanNow) { spanNow = it } }
        item {
            Panel {
                Small(when (spanNow) { "week" -> "Last 7 days"; "month" -> "Last 30 days"; "year" -> "Last 12 months"; else -> "Since you started" })
                Title(least(s.span.ms), size = 38.sp)
                val change = if (s.before > 600_000) Math.round((s.span.ms / s.before.toDouble() - 1) * 100).toInt() else 0
                Small("${many(s.span.plays, "song")} played, ${many(s.span.artists.size, "singer")}" + if (change != 0) ". ${kotlin.math.abs(change)}% ${if (change > 0) "more" else "less"} than the time before" else "", lines = 2)
            }
        }
        item {
            Row(Modifier.height(IntrinsicSize.Min), Arrangement.spacedBy(10.dp)) {
                val today = s.days[dayName(System.currentTimeMillis())] ?: 0
                val done = (today / (goal * 60_000f)).coerceIn(0f, 1f)
                Row(Modifier.weight(1.15f).fillMaxHeight().clip(RoundedCornerShape(22.dp)).background(Card).clickable { Nav.open { Goal() } }.padding(14.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    val hot = Hot
                    Box(Modifier.size(62.dp), Alignment.Center) {
                        Canvas(Modifier.fillMaxSize().padding(4.dp)) { val w = Stroke(6.dp.toPx(), cap = StrokeCap.Round); drawCircle(Card2, style = w); if (done > 0) drawArc(hot, -90f, 360 * done, false, style = w) }
                        Icon(if (done >= 1) Icons.Rounded.Check else Icons.Rounded.TrackChanges, null, Modifier.size(22.dp), Hot)
                    }
                    Column { Small("Today", size = 12.5.sp); Title(least(today), size = 19.sp, lines = 1); Small("of $goal min", size = 12.5.sp) }
                }
                Column(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(22.dp)).background(Card).padding(14.dp)) { Small("In a row", size = 12.5.sp); Title(many(s.row.first, "day"), size = 19.sp, lines = 1); Small(if (s.row.first == 0) "Play something today to start one." else if (s.row.first == s.row.second && s.row.second > 2) "Your best ever. Keep going." else "Your best: ${many(s.row.second, "day")}", size = 12.5.sp, lines = 2) }
            }
        }
        item {
            var tip by remember(s) { mutableStateOf(-1) }
            Panel {
                val most = s.bars.maxOf { it.ms }
                Top2(if (spanNow == "week" || spanNow == "month") "Day by day" else "Month by month", s.bars.getOrNull(tip)?.let { "${least(it.ms)}, ${it.name}" } ?: "Most: ${least(most)}", tip >= 0)
                Bars2(s.bars.map { it.ms }, s.bars.lastIndex, tip, 130) { tip = if (it == tip) -1 else it }
                if (s.bars.size <= 12) Row { s.bars.forEachIndexed { i, b -> Text(b.short, Modifier.weight(1f), if (i == s.bars.lastIndex) Paper else Soft, fontSize = 12.sp, fontFamily = Body, textAlign = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 1) } }
                else Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) { listOf(0, s.bars.size / 2, s.bars.lastIndex).forEach { Small(date(s.bars[it].from, if (spanNow == "month") "d MMM" else "MMM yyyy"), size = 12.sp) } }
            }
        }
        val songs = s.span.songs.filter { it.id in c.song }
        item {
            Panel {
                val list = songs.take(50).map { c.song.getValue(it.id) }
                Row(verticalAlignment = Alignment.CenterVertically) { Title("Top songs", Modifier.weight(1f), 19.sp); if (list.size > 1) Pill("Play", icon = Icons.Rounded.PlayArrow) { Deck.play(list, null, "Your top songs") } }
                songs.take(8).forEachIndexed { i, x -> val y = c.song.getValue(x.id); Ranked(i + 1, y.cover, y.title, y.artist, many(x.plays, "play"), RoundedCornerShape(10.dp)) { Deck.play(list, x.id, "Your top songs") } }
            }
        }
        item { Panel { Title("Top singers", size = 19.sp); s.span.artists.take(8).forEachIndexed { i, x -> Ranked(i + 1, c.song[x.song]?.cover, x.id, "", least(x.ms), CircleShape) { Nav.go(View.Artist(x.id)) } } } }
        item {
            var tip by remember(s) { mutableStateOf(-1) }
            Panel {
                val top = s.span.hours.indices.maxBy { s.span.hours[it] }
                Top2("When you listen", if (tip >= 0) "${least(s.span.hours[tip])}, ${hour(tip)} to ${hour((tip + 1) % 24)}" else if (s.span.ms > 0) "Mostly around ${hour(top)}" else "", tip >= 0)
                Bars2(s.span.hours.toList(), top, tip, 84) { tip = if (it == tip) -1 else it }
                Row(Modifier.fillMaxWidth()) { for (h in 0 until 24 step 6) Small(hour(h), Modifier.weight(1f), size = 12.sp) }
            }
        }
        item { Heat(s.days) }
        item {
            Panel {
                Top2("Badges", "${s.badges.count { it.won }} of ${s.badges.size}")
                s.badges.chunked(2).forEach { two -> Row(Modifier.height(IntrinsicSize.Min), Arrangement.spacedBy(10.dp)) { two.forEach { Medal(it, Modifier.weight(1f)) }; if (two.size == 1) Spacer(Modifier.weight(1f)) } }
            }
        }
    }
}
@Composable internal fun Panel(content: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Card).padding(16.dp), Arrangement.spacedBy(10.dp), content = content)
@Composable private fun Top2(title: String, end: String, lit: Boolean = false) = Row(verticalAlignment = Alignment.CenterVertically) { Title(title, Modifier.weight(1f).padding(end = 10.dp), 19.sp, 1); Small(end, color = if (lit) Paper else Soft) }
@Composable private fun Ranked(n: Int, cover: String?, name: String, sub: String, end: String, shape: Shape, go: () -> Unit) = Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = go).padding(vertical = 3.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Small("$n", Modifier.width(16.dp)); Cover(cover, Modifier.size(44.dp), shape = shape); Column(Modifier.weight(1f)) { Name(name); if (sub.isNotEmpty()) Small(sub) }; Small(end) }
/** Bars; tapping one says how much it is. */
@Composable private fun Bars2(v: List<Long>, strong: Int, tip: Int, high: Int, tap: (Int) -> Unit) {
    val hot = Hot
    val most = v.max().coerceAtLeast(1)
    Canvas(Modifier.fillMaxWidth().height(high.dp).pointerInput(v.size, tip) { detectTapGestures { tap((it.x / size.width * v.size).toInt().coerceIn(0, v.lastIndex)) } }) {
        val w = size.width / v.size
        val b = minOf(w * (if (v.size > 12) 0.72f else 0.58f), 34.dp.toPx())
        v.forEachIndexed { i, ms ->
            val h = maxOf(size.height * ms / most, if (ms > 0) 5.dp.toPx() else 2.dp.toPx())
            val x = i * w + (w - b) / 2
            val r = CornerRadius(minOf(b / 2, 5.dp.toPx(), h))
            // (Round at the top, straight where it stands.)
            drawPath(Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(Rect(x, size.height - h, x + b, size.height), r, r)) }, if (i == tip || (tip < 0 && i == strong && ms > 0)) hot else if (ms > 0) hot.copy(alpha = 0.5f) else Color(0x1FFFFFFF))
        }
    }
}
private val ICONS = mapOf("hour" to Icons.Rounded.HourglassTop, "ten" to Icons.Rounded.GraphicEq, "hundred" to Icons.Rounded.AllInclusive, "three" to Icons.Rounded.LocalFireDepartment, "week" to Icons.Rounded.LocalFireDepartment, "month" to Icons.Rounded.EventAvailable, "again" to Icons.Rounded.RepeatOne, "wide" to Icons.Rounded.Explore, "voices" to Icons.Rounded.Groups, "owl" to Icons.Rounded.Nightlight, "bird" to Icons.Rounded.WbTwilight)
@Composable private fun Medal(b: Badge, m: Modifier) = Column(m.fillMaxHeight().clip(RoundedCornerShape(18.dp)).background(Card2).padding(13.dp), Arrangement.spacedBy(3.dp)) {
    Box(Modifier.padding(bottom = 5.dp).size(38.dp).clip(CircleShape).background(if (b.won) Hot else Color(0x1FFFFFFF)), Alignment.Center) { Icon(ICONS.getValue(b.id), null, Modifier.size(21.dp), if (b.won) OnHot else Soft) }
    Name(b.name, size = 14.5.sp)
    Small(if (b.won) b.about else "${b.about}: ${"%.1f".format(java.util.Locale.US, Math.floor(b.have * 10) / 10).removeSuffix(".0")} so far", size = 12.5.sp, lines = 3)
    if (!b.won) { Spacer(Modifier.weight(1f)); Box(Modifier.padding(top = 5.dp).fillMaxWidth().height(4.dp).clip(CircleShape).background(Color(0x1FFFFFFF))) { Box(Modifier.fillMaxWidth((b.have / b.goal).toFloat().coerceIn(0f, 1f)).fillMaxHeight().background(Hot)) } }
}
@Composable private fun Goal() = Column {
    val goal by Prefs.goal.collectAsStateWithLifecycle()
    Title("Music a day", Modifier.padding(horizontal = 20.dp, vertical = 6.dp), 23.sp)
    listOf(15, 30, 45, 60, 90, 120, 180).forEach { n -> Line(onClick = { Prefs.goal(n); Nav.shut() }) { Name("$n minutes", Modifier.weight(1f), if (n == goal) Hot else Paper); if (n == goal) Icon(Icons.Rounded.Check, "Chosen", Modifier.size(20.dp), Hot) } }
}
/** Every day of the last year as a small square: the more music, the stronger. */
@Composable private fun Heat(days: Map<String, Long>) = Panel {
    val list = remember(days) { val c = midnight(); val back = (c.get(java.util.Calendar.DAY_OF_WEEK) + 5) % 7 + 52 * 7; c.add(java.util.Calendar.DAY_OF_YEAR, -back); List(back + 1) { val at = c.timeInMillis; c.add(java.util.Calendar.DAY_OF_YEAR, 1); at to (days[dayName(at)] ?: 0L) } }
    var tip by remember(days) { mutableStateOf(-1) }
    val on = list.count { it.second > 0 }
    Top2("Your year in days", list.getOrNull(tip)?.let { (at, ms) -> "${if (ms > 0) least(ms) else "No music"}, ${date(at, "EEE, d MMM")}" } ?: "Music on ${many(on, "day")}", tip >= 0)
    val hot = Hot
    fun shade(ms: Long) = if (ms == 0L) Color(0x17FFFFFF) else hot.copy(alpha = if (ms < 900_000) 0.3f else if (ms < 2_700_000) 0.5f else if (ms < 5_400_000) 0.75f else 1f)
    val scroll = rememberScrollState(Int.MAX_VALUE)
    Column(Modifier.horizontalScroll(scroll)) {
        val weeks = (list.size + 6) / 7
        Row { for (w in 0 until weeks) { val at = list[w * 7].first; Box(Modifier.width(16.dp).height(18.dp)) { if (date(at, "d").toInt() <= 7) Text(date(at, "MMM"), Modifier.requiredWidth(40.dp).offset(12.dp), Soft, fontSize = 11.5.sp, fontFamily = Body, maxLines = 1) } } }
        Canvas(Modifier.size((weeks * 16).dp, 112.dp).pointerInput(list) { detectTapGestures { val i = (it.x / 16.dp.toPx()).toInt() * 7 + (it.y / 16.dp.toPx()).toInt().coerceIn(0, 6); tip = if (i > list.lastIndex || i == tip) -1 else i } }.semantics { contentDescription = "Music on ${many(on, "day")} in the last year" }) {
            val u = 16.dp.toPx()
            list.forEachIndexed { i, (_, ms) -> val o = Offset(i / 7 * u, i % 7 * u); drawRoundRect(shade(ms), o, Size(u * 0.82f, u * 0.82f), CornerRadius(u * 0.22f)); if (i == tip) drawRoundRect(Color.White, o, Size(u * 0.82f, u * 0.82f), CornerRadius(u * 0.22f), Stroke(1.5.dp.toPx())) }
        }
    }
    Row(Modifier.align(Alignment.End), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) { Small("Less", size = 12.sp); listOf(0L, 60_000L, 1_000_000L, 3_000_000L, 9_000_000L).forEach { Box(Modifier.size(12.dp).clip(RoundedCornerShape(3.dp)).background(shade(it))) }; Small("More", size = 12.sp) }
}
