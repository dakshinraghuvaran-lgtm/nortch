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

// Guess the song: a few seconds, four names. The sooner you know it, the more points.

private const val TIME = 10_000L
@Composable fun Guess() {
    val c by Cloud.state.collectAsStateWithLifecycle()
    var from by remember { mutableStateOf("known") }
    var game by remember { mutableStateOf<List<Round>?>(null) }
    fun start() {
        val ids = c.plays.mapTo(HashSet()) { it.song } + c.liked.keys
        val r = quiz(if (from == "known") c.songs.filter { it.id in ids } else c.songs, c.songs, "q" + System.currentTimeMillis())
        if (r.isEmpty()) say("Play or like a few songs first, or pick all songs.") else game = r
    }
    game?.let { g -> androidx.activity.compose.BackHandler { game = null }; return key(g) { Game(g, c.me?.best ?: 0, ::start) { game = null } } }
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(bottom = Below)) {
        item { BackBar("") }
        if (c.songs.size < 4) { item { Empty("A few more songs first", "The game needs at least four songs in your cloud.") { Pill("Add songs", main = true) { Nav.go(View.Add) } } }; return@LazyColumn }
        item {
            Column(Modifier.fillMaxWidth().padding(24.dp, 6.dp), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
                Face("cool", size = 38.sp); Title("Guess the song", size = 32.sp)
                Small("Ten songs, a few seconds each. The sooner you know it, the more points.", size = 15.sp, lines = 3, middle = true)
                Tabs(listOf("known" to "Songs I know", "all" to "All songs"), from) { from = it }
                Pill("Start", Modifier.fillMaxWidth(), true, Icons.Rounded.PlayArrow) { start() }
            }
        }
        val board = c.members.filter { it.best > 0 }.sortedByDescending { it.best }
        if (board.isNotEmpty()) item {
            Column(Modifier.padding(16.dp, 14.dp)) { Panel {
                Title("Best scores", size = 19.sp)
                board.forEachIndexed { i, m -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) { Person(m, 38.dp); Name(if (m.id == c.me?.id) "You" else m.name, Modifier.weight(1f)); if (i == 0) Icon(Icons.Rounded.EmojiEvents, "First", Modifier.size(20.dp), Color(0xFFFFC15E)); Name(num(m.best)) } }
            } }
        }
    }
}
@Composable private fun Game(rounds: List<Round>, best: Long, again: () -> Unit, stop: () -> Unit) {
    var i by remember { mutableIntStateOf(0) }
    var said by remember { mutableStateOf<String?>(null) }
    var score by remember { mutableIntStateOf(0) }
    var right by remember { mutableIntStateOf(0) }
    var state by remember { mutableStateOf("load") }
    var from by remember { mutableLongStateOf(0L) }
    val was = remember { best }
    val scope = rememberCoroutineScope()
    val r = rounds.getOrNull(i)
    val clock = remember { mutableFloatStateOf(1f) }
    fun answer(id: String?, at: Offset = Offset.Zero) {
        if (state != "on" || r == null) return
        if (id == r.song.id) { score += points(android.os.SystemClock.elapsedRealtime() - from, TIME); right++; hearts(at, 6) }
        said = id
        state = "told"
        scope.launch { delay(1900); state = "load"; said = null; i++ }
    }
    DisposableEffect(Unit) { onDispose { Deck.clipOff() } }
    LaunchedEffect(i) {
        Deck.clipOff()
        if (r == null) { if (score > was) Cloud.best(score); return@LaunchedEffect }
        clock.floatValue = 1f
        Deck.clip(r.song, r.start, { state = "on"; from = android.os.SystemClock.elapsedRealtime() }) { if (state == "load") { say("That song couldn't be loaded. Next one."); i++ } }
    }
    LaunchedEffect(i, state) { 
        if (state != "on") return@LaunchedEffect
        // (A real clock, not an animation: those are over at once on phones that have them off.)
        while (clock.floatValue > 0) { withFrameMillis { }; clock.floatValue = (1 - (android.os.SystemClock.elapsedRealtime() - from) / TIME.toFloat()).coerceAtLeast(0f) }
        answer(null)
     }
    Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(20.dp, 18.dp, 20.dp, Below), Arrangement.spacedBy(11.dp), Alignment.CenterHorizontally) {
        if (r == null) {
            Spacer(Modifier.height(50.dp))
            Face(if (right > rounds.size * 0.6) "liked" else if (right > rounds.size * 0.3) "hi" else "missed", size = 40.sp)
            Small("$right of ${rounds.size} right", size = 15.sp); Title(num(score.toLong()), size = 72.sp)
            Small(if (score > was) (if (was > 0) "Your best ever. It was ${num(was)}." else "Your first score. Your friends can see it now.") else "Your best is ${num(was)}.", size = 15.sp, lines = 2, middle = true)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Pill("Again", main = true, icon = Icons.Rounded.Refresh) { again() }; Pill("Done") { stop() } }
            return@Column
        }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(5.dp)) { rounds.indices.forEach { n -> Box(Modifier.weight(1f).height(4.dp).clip(CircleShape).background(if (n < i) Hot else if (n == i) Paper else Card2)) } }
        Box(Modifier.size(128.dp).clip(RoundedCornerShape(28.dp)).background(Card2), Alignment.Center) { if (state == "told") Cover(r.song.cover, Modifier.fillMaxSize(), true, RoundedCornerShape(28.dp)) else if (state == "on") Box(Modifier.graphicsLayer { scaleX = 3f; scaleY = 3f }) { Bars(true) } else Icon(Icons.Rounded.MusicNote, null, Modifier.size(56.dp), Soft) }
        val hot = Hot
        Canvas(Modifier.width(128.dp).height(5.dp)) { drawRoundRect(Card2, cornerRadius = CornerRadius(9f)); if (state == "on") drawRoundRect(hot, size = Size(size.width * clock.floatValue, size.height), cornerRadius = CornerRadius(9f)) }
        Name(if (state == "load") "Getting the song…" else if (state == "on") "Which one is it?" else if (said == r.song.id) "Yes!" else if (said != null) "No, it's ${r.song.title}" else "Too late. It's ${r.song.title}", lines = 2)
        r.choices.forEach { s ->
            val good = state == "told" && s.id == r.song.id
            val bad = state == "told" && s.id == said && !good
            var spot by remember { mutableStateOf(Offset.Zero) }
            Row(Modifier.fillMaxWidth().positioned { spot = it }.graphicsLayer { alpha = if (state == "load" || state == "told" && !good && !bad) 0.45f else 1f }.clip(RoundedCornerShape(18.dp)).background(if (good) Mint.copy(alpha = 0.32f) else if (bad) Bad.copy(alpha = 0.28f) else Card2).clickable(state == "on") { answer(s.id, spot) }.padding(16.dp, 11.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Name(s.title, size = 16.5.sp); Small(s.artist) }
                if (good) Icon(Icons.Rounded.Check, "Right", Modifier.size(22.dp), Mint) else if (bad) Icon(Icons.Rounded.Close, "Wrong", Modifier.size(22.dp), Bad)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) { Name("${num(score.toLong())} points"); Pill("Stop") { stop() } }
    }
}
