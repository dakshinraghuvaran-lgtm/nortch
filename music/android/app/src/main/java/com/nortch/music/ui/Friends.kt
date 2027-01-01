package com.nortch.music.ui

import androidx.compose.runtime.derivedStateOf
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.QuestionMark
import androidx.compose.foundation.clickable
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nortch.music.cloud.Known
import com.nortch.music.cloud.*
import com.nortch.music.play.Deck
import com.nortch.music.say
import com.nortch.music.words.*
import com.nortch.music.work

import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** What a friend plays right now, or null. */
fun live(m: Member, song: Map<String, Song>) = m.now?.takeIf { it.on && System.currentTimeMillis() - it.at < 100_000 }?.let { song[it.song] }
@Composable private fun tastes() = produceState<Map<String, Taste>?>(null) { value = runCatching { Cloud.tastes() }.getOrDefault(emptyMap()) }
private fun least(ms: Long) = if (ms in 1..59_999) "1 min" else long(ms)
fun together(m: Member) { Nav.now = false; Deck.follow(m.id); say("You're listening with ${m.name}. It ends when you press something in the player.") }

@Composable fun Friends() {
    val c = Here
    val all by tastes()
    // (Who's there and in what order; what they play is each card's own thing.)
    val order by remember { derivedStateOf { Clock.now; Here.members.filter { it.id != Here.me?.id }.sortedWith(compareBy({ live(it, Here.song) == null }, { it.name.lowercase() })).map { it.id } } }
    val notes = remember(c.notes, c.song) { c.notes.filter { it.song in c.song && !com.nortch.music.words.hearty(it.text) } }
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(bottom = Below)) {
        item { Title("Friends", Modifier.padding(20.dp, 14.dp, 20.dp, 8.dp)) }
        if (order.isEmpty()) item { Small("Nobody else is here yet. Send your friends the app and the invite code.", Modifier.padding(20.dp, 6.dp), size = 15.sp, lines = 3) }
        items(order, { it }, { 1 }) { id -> FriendCard(id) }
        if (order.size > 1) item { Pill("Blend with everyone", Modifier.padding(16.dp, 6.dp).fillMaxWidth(), icon = Icons.Rounded.Shuffle) { Nav.go(View.Blend(order.joinToString(","))) } }
        item { Row(Modifier.padding(16.dp, 6.dp), Arrangement.spacedBy(8.dp)) { Pill("Guess songs", Modifier.weight(1f), icon = Icons.Rounded.QuestionMark) { Nav.go(View.Guess) }; Pill("Your stats", Modifier.weight(1f), icon = Icons.Rounded.BarChart) { Nav.go(View.Stats) } } }
        item { Time(c, all) }
        if (notes.isNotEmpty()) { item { Title("Songs you sent each other", Modifier.padding(20.dp, 26.dp, 20.dp, 8.dp), 20.sp) }; items(notes, { it.id }) { NoteCard(it, c, false) } }
    }
}
/** One friend: what they play, and what you can do with them. */
@Composable private fun FriendCard(id: String) {
    val c = Here
    val m = c.people.firstOrNull { it.id == id } ?: return
    val s by remember(id) { derivedStateOf { Clock.now; Here.members.firstOrNull { it.id == id }?.let { live(it, Here.song) } } }
    val song = s
    Column(Modifier.padding(16.dp, 5.dp).fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(if (song != null) Card2 else Card).padding(14.dp), Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Person(m, 50.dp)
            Column(Modifier.weight(1f)) { Name(m.name + if (m.with.isNotEmpty() && song != null) c.people.firstOrNull { it.id == m.with }?.let { w -> "  with ${if (w.id == c.me?.id) "you" else w.name.substringBefore(' ')}" }.orEmpty() else "", size = 17.sp); Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) { if (song != null) Bars(true); Small(if (song != null) "${song.title}, ${song.artist}" else if (m.user.isNotEmpty()) "@${m.user}" else "") } }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (Tune.along == m.id) Pill("Stop following", Modifier.weight(1.5f), icon = Icons.Rounded.Close) { Deck.alone() }
            else if (song != null) Pill("Listen together", Modifier.weight(1.5f), true, Icons.Rounded.Headphones) { together(m) }
            Pill("Blend", Modifier.weight(1f), icon = Icons.Rounded.Shuffle) { Nav.go(View.Blend(m.id)) }
        }
    }
}

/* ---------------- listening time ---------------- */

@Composable private fun Time(c: Known, all: Map<String, Taste>?) {
    var span by remember { mutableStateOf("7") }
    val days = remember(c.plays) { daysOf(c.plays) }
    val list = remember(days, span) { lastDays(days, span.toInt()) }
    val now = remember(days) { dayName(System.currentTimeMillis()) }
    class Row2(val m: Member, val today: Long, val week: Long)
    val rows = remember(days, c.people, all) { (listOfNotNull(c.me?.let { it to days }) + c.people.filter { it.id != c.me?.id && it.time }.mapNotNull { m -> all?.get(m.id)?.let { m to it.days } }).map { (m, x) -> Row2(m, x[now] ?: 0, lastDays(x, 7).sumOf { it.ms }) }.sortedByDescending { it.week } }
    Column(Modifier.padding(16.dp, 26.dp, 16.dp, 0.dp), Arrangement.spacedBy(12.dp)) {
        Title("Listening time", Modifier.padding(start = 4.dp), 20.sp)
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Card).padding(16.dp), Arrangement.spacedBy(16.dp)) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                @Composable fun Stat(t: String, ms: Long) = Column { Small(t, size = 12.5.sp); Title(least(ms), size = 19.sp, lines = 1) }
                Stat("Today", days[now] ?: 0); Stat("Last 7 days", remember(days) { lastDays(days, 7).sumOf { it.ms } }); Stat("Last 30 days", remember(days) { lastDays(days, 30).sumOf { it.ms } })
            }
            val most = list.maxOf { it.ms }.coerceAtLeast(1)
            val pale = Hot.copy(alpha = 0.45f)
            val full = Hot
            Canvas(Modifier.fillMaxWidth().height(120.dp).semantics { contentDescription = "${least(list.sumOf { it.ms })} in $span days" }) {
                val w = size.width / list.size
                list.forEachIndexed { i, x -> val h = maxOf(size.height * x.ms / most, if (x.ms > 0) 6.dp.toPx() else 3.dp.toPx()); val b = w * (if (list.size > 7) 0.62f else 0.5f); drawRoundRect(if (x.day == now) full else if (x.ms > 0) pale else Color(0x1FFFFFFF), Offset(i * w + (w - b) / 2, size.height - h), Size(b, h), CornerRadius(minOf(b / 2, 7.dp.toPx(), h / 2))) }
            }
            Row(Modifier.fillMaxWidth()) {
                val f = remember(span) { SimpleDateFormat(if (span == "7") "EEE" else "d", Locale.ENGLISH) }
                if (span == "7") list.forEach { Text(f.format(Date(it.at)), Modifier.weight(1f), if (it.day == now) Paper else Soft, fontSize = 12.sp, fontFamily = Body, textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
                else listOf(0, 7, 14, 21, 29).forEachIndexed { i, x -> if (i > 0) Spacer(Modifier.weight(1f)); Small(SimpleDateFormat("d MMM", Locale.ENGLISH).format(Date(list[x].at)), size = 12.sp) }
            }
            Tabs(listOf("7" to "Week", "30" to "Month"), span) { span = it }
        }
        Row(Modifier.clickable(null, null) { Cloud.showTime(c.me?.time != true) }.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Name("Show my listening time to friends"); Small(if (c.me?.time == true) "They see your time a day, for the last 30 days." else "Off: only you see it.", lines = 2) }; Check(c.me?.time == true) { Cloud.showTime(it) } }
        if (rows.size > 1) Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Card).padding(vertical = 6.dp)) {
            val top = rows.maxOf { it.week }.coerceAtLeast(1)
            rows.forEach { r ->
                Row(Modifier.padding(14.dp, 9.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    Person(r.m, 38.dp)
                    Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp)) {
                        Row { Name(if (r.m.id == c.me?.id) "You" else r.m.name, Modifier.weight(1f)); Small("${least(r.week)} this week") }
                        Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(Card2)) { Box(Modifier.fillMaxWidth((r.week / top.toFloat()).coerceIn(0f, 1f)).fillMaxHeight().clip(CircleShape).background(Hot)) }
                        Small("${least(r.today)} today", size = 12.5.sp)
                    }
                }
            }
        }
    }
}

/* ---------------- Blend ---------------- */

@Composable fun Blend(id: String) {
    val c = Here
    val d = Tune
    val saved = Here.saved
    val all by tastes()
    val me = c.me ?: return
    val who = remember(id, c.people) { id.split(",").mapNotNull { x -> c.people.firstOrNull { it.id == x } } }
    val people = listOf(me) + who
    val mine = remember(c.plays, c.song) { tasteOf(c.plays, c.song) }
    val none = Share(0, emptyMap(), emptyMap())
    val list = remember(all, c.songs, mine) { all?.let { t -> blend(listOf(mine) + who.map { t[it.id]?.share ?: none }, c.songs, (id.split(",") + me.id).sorted().joinToString(",") + dayName(System.currentTimeMillis())) } }
    val name = "You + " + who.joinToString(" + ") { it.name.substringBefore(' ') }
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(bottom = Below)) {
        item { BackBar("") }
        if (list == null) { item { Small("Mixing…", Modifier.padding(20.dp), size = 16.sp) }; return@LazyColumn }
        val quiet = who.filter { (all?.get(it.id)?.share?.ms ?: 0) == 0L }
        val songs = list.map { it.first }
        item {
            Column(Modifier.fillMaxWidth().padding(20.dp, 0.dp, 20.dp, 14.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
                Faces2(people, if (who.size > 2) 62 else 92)
                Small("Blend, new every day", Modifier.padding(top = 8.dp)); Title(name, size = 28.sp)
                if (who.size == 1 && quiet.isEmpty() && minOf(mine.ms, all!!.getValue(who[0].id).share.ms) > 600_000) compare(mine, all!!.getValue(who[0].id).share).let { (match, both) -> Small("$match% the same taste." + (c.song[both]?.let { " The song you share: ${it.title}" } ?: ""), color = Paper, size = 15.sp, lines = 3, middle = true) }
                if (quiet.isNotEmpty()) Small("${quiet.joinToString(" and ") { it.name }} ${if (quiet.size > 1) "haven't" else "hasn't"} played much yet, so this is mostly you.", size = 14.sp, lines = 3, middle = true)
                if (songs.isNotEmpty()) Row(Modifier.padding(top = 8.dp), Arrangement.spacedBy(10.dp)) { Pill("Play", main = true, icon = Icons.Rounded.PlayArrow) { Deck.play(songs, null, name) }; Pill("Keep it", icon = Icons.AutoMirrored.Rounded.PlaylistAdd) { Nav.go(View.Tape(Cloud.newList(name, songs.map { it.id }, true))); say("Saved as a playlist you share.") } }
            }
        }
        if (songs.isEmpty()) item { Empty("Nothing to mix yet", "Play some songs first. Then this fills with what you both like.") { Face("nolyrics", size = 34.sp) } }
        itemsIndexed(list, { _, x -> x.first.id }) { _, (s, by) -> SongRow(s, tag = { if (by < 0) Icon(Icons.Rounded.Favorite, "Both", Modifier.size(18.dp), Hot) else Person(people[by], 20.dp) }) { if (d.song == s.id) Nav.now = true else Deck.play(songs, s.id, name) } }
    }
}
@Composable fun Faces2(people: List<Member>, size: Int) = Row(horizontalArrangement = Arrangement.spacedBy((-size / 4).dp)) { people.take(5).forEach { Person(it, size.dp) } }

/* ---------------- a song with a few words ---------------- */

@Composable fun SendSong(s: Song) = Column(Modifier.padding(horizontal = 22.dp), Arrangement.spacedBy(12.dp)) {
    val c = Here
    val friends = c.people.filter { it.id != c.me?.id }
    var to by remember { mutableStateOf(friends.singleOrNull()?.id) }
    var text by remember { mutableStateOf("") }
    Title("Send ${s.title}", size = 23.sp, lines = 2)
    if (friends.isEmpty()) return@Column Small("Nobody else is in your cloud yet.", size = 15.sp)
    Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) { friends.forEach { m -> Row(Modifier.clip(CircleShape).background(if (to == m.id) Hot.copy(alpha = 0.3f) else Card2).clickable { to = m.id }.padding(6.dp, 6.dp, 16.dp, 6.dp), Arrangement.spacedBy(9.dp), Alignment.CenterVertically) { Person(m, 34.dp); Name(m.name) } } }
    Field(text, { text = it.take(1000) }, hint = "This one made me think of you", lines = 3)
    Pill("Send", Modifier.fillMaxWidth(), true, Icons.AutoMirrored.Rounded.Send, to != null) { Nav.shut(); Cloud.sendNote(to!!, s.id, text); say("Sent to ${friends.first { it.id == to }.name}.") }
}

@Composable fun NoteCard(n: Note, c: Known, big: Boolean) {
    val mine = n.from == c.me?.id
    val other = c.people.firstOrNull { it.id == if (mine) n.to else n.from }
    val s = c.song[n.song] ?: return
    val dear = !mine && c.gift?.from == n.from
    Row(
        Modifier.padding(16.dp, 5.dp).fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(if (dear || big) Brush.linearGradient(listOf(Hot.copy(alpha = if (dear) 0.42f else 0.26f), Card2)) else SolidColor(Card)).clickable { if (!mine && !n.seen) Cloud.seeNote(n.id); Deck.play(listOf(s), s.id, if (mine) "From you" else "From ${other?.name}") }.padding(12.dp),
        Arrangement.spacedBy(13.dp), Alignment.CenterVertically,
    ) {
        Cover(s.cover, Modifier.size(if (big) 74.dp else 54.dp), shape = RoundedCornerShape(14.dp))
        Column(Modifier.weight(1f)) { Small(if (mine) "You sent ${other?.name ?: "a friend"}" else "${other?.name ?: "A friend"} sent you" + if (dear) " ♡" else "", color = if (dear) Paper else Soft); Name(s.title, size = 16.5.sp); if (n.text.isNotEmpty()) Small(n.text, color = Paper, size = 15.sp, lines = 6) }
        if (big) Tap(Icons.Rounded.Close, "Close", size = 21.dp) { Cloud.seeNote(n.id) } else Tap(Icons.Rounded.Delete, "Remove", size = 20.dp) { Nav.open { Sure("Remove this message?", "It goes away for both of you.", "Remove") { Cloud.dropNote(n.id) } } }
    }
}
