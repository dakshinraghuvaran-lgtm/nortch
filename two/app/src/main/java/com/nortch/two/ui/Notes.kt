package com.nortch.two.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.pager.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nortch.two.*
import com.nortch.two.State
import kotlinx.coroutines.launch

import androidx.compose.foundation.lazy.staggeredgrid.*

/* ---------------- the wall ---------------- */

@Composable fun NotesView(s: State) {
    var text by remember { mutableStateOf("") }
    val k = skin
    LazyVerticalStaggeredGrid(StaggeredGridCells.Fixed(2), Modifier.fillMaxSize().imePadding(), contentPadding = PaddingValues(12.dp, 0.dp, 12.dp, 28.dp), verticalItemSpacing = 8.dp, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        item(span = StaggeredGridItemSpan.FullLine) { Row(Modifier.padding(8.dp, 14.dp, 0.dp, 2.dp), verticalAlignment = Alignment.CenterVertically) { Title("Notes", Modifier.weight(1f), 34.sp, lines = 1); Button("Letter", main = false, icon = Icons.Rounded.Mail) { Nav.go(View.WriteLetter) } } }
        item(span = StaggeredGridItemSpan.FullLine) {
            Row(Modifier.padding(vertical = 4.dp).clip(RoundedCornerShape(26.dp)).background(k.me).padding(20.dp, 12.dp, 8.dp, 12.dp).animateContentSize(), Arrangement.spacedBy(6.dp), Alignment.Bottom) {
                Field(text, { text = it.take(2000) }, Modifier.weight(1f).padding(vertical = 11.dp), "Leave ${s.other} a note", if (text.length > 28 || '\n' in text) 2 else 1, 19.sp, bare = true)
                Box(Modifier.size(48.dp).clip(CircleShape).background(OnColor.copy(alpha = if (text.isBlank()) 0.12f else 1f)).clickable(text.isNotBlank(), role = Role.Button) { Us.addNote(text); text = "" }, Alignment.Center) { Icon(Icons.Rounded.ArrowUpward, "Leave it", Modifier.size(24.dp), if (text.isBlank()) OnColor.copy(alpha = 0.6f) else k.me) }
            }
        }
        if (s.notes.isEmpty()) item(span = StaggeredGridItemSpan.FullLine) { Nothing("♡_♡", "Nothing on the wall yet", "A line about your day, a thank you, a silly thought. It stays here.") }
        items(s.notes.size, { s.notes[it].id }) { i -> val n = s.notes[i]; if (n.letter) Envelope(n, s, Modifier.fillMaxWidth()) { open(n, s) } else Paper(n, s) }
    }
}
/** Few words are big, many are small. */
@Composable private fun Paper(n: Note, s: State) {
    val mine = n.by == s.uid
    Column(Modifier.fillMaxWidth().press("Open") { Nav.sheet = { OneNote(n, s) } }.clip(RoundedCornerShape(22.dp)).background(skin.of(mine)).padding(16.dp, 15.dp, 16.dp, 12.dp), Arrangement.spacedBy(12.dp)) {
        Say(n.text, size = if (n.text.length < 18) 27.sp else if (n.text.length < 60) 20.sp else 16.sp, color = OnColor, lines = 12)
        Row(verticalAlignment = Alignment.CenterVertically) { Words("${if (mine) "You" else s.other}, ${ago(n.at)}", Modifier.weight(1f), 13.sp, OnColor.copy(alpha = 0.72f), 2); if (n.love) Icon(Icons.Rounded.Favorite, "Loved", Modifier.size(17.dp), OnColor) }
    }
}
@Composable private fun OneNote(n0: Note, s0: State) {
    val s by Us.state.collectAsState()
    val n = s.notes.firstOrNull { it.id == n0.id } ?: n0
    val mine = n.by == s0.uid
    val c = LocalContext.current
    Column(Modifier.padding(20.dp, 4.dp, 20.dp, 28.dp), Arrangement.spacedBy(16.dp)) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(skin.of(mine)).heightIn(max = 420.dp).verticalScroll(rememberScrollState()).padding(22.dp), Arrangement.spacedBy(12.dp)) { Say(n.text, size = if (n.text.length < 60) 28.sp else 19.sp, color = OnColor); Small("${if (mine) "You" else s0.other}, ${ago(n.at)}", color = OnColor.copy(alpha = 0.72f)) }
        if (mine) Button("Take it down", Modifier.fillMaxWidth(), false, Icons.Rounded.Delete) { Us.drop(n); Nav.sheet = null }
        else Button(if (n.love) "You love this" else "Love it", Modifier.fillMaxWidth(), !n.love, if (n.love) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder) { Us.love(n); if (!n.love) buzz(c) }
    }
}

/* ---------------- letters ---------------- */

fun closed(n: Note, day: String = today()) = n.open.isNotEmpty() && n.open > day
private fun open(n: Note, s: State) {
    if (n.by != s.uid && closed(n)) say("Not yet. It opens on ${long(n.open)}.")
    else if (n.by != s.uid && n.read == 0L && n.whenever.isNotEmpty()) Nav.sheet = { Sure("Is it time?", "This one is for when ${n.whenever}. You can always keep it closed for later.", "Open it") { Nav.sheet = null; Nav.go(View.Letter(n.id)) } }
    else Nav.go(View.Letter(n.id))
}
@Composable fun Envelope(n: Note, s: State, m: Modifier = Modifier, f: () -> Unit) {
    val mine = n.by == s.uid
    val c = skin.of(mine)
    val shut = n.read == 0L
    Column(m.press("Letter", f = f).clip(RoundedCornerShape(22.dp)).background(c).drawBehind {
        // The flap: down while it's closed.
        val h = minOf(size.width * 0.3f, 54.dp.toPx())
        val p = Path().apply { moveTo(0f, 0f); lineTo(size.width, 0f); lineTo(size.width / 2 + 10.dp.toPx(), h - 3.dp.toPx()); quadraticTo(size.width / 2, h + 3.dp.toPx(), size.width / 2 - 10.dp.toPx(), h - 3.dp.toPx()); close() }
        if (shut) drawPath(p, OnColor.copy(alpha = 0.13f)) else drawLine(OnColor.copy(alpha = 0.18f), Offset(0f, 5.dp.toPx()), Offset(size.width, 5.dp.toPx()), 2.dp.toPx())
    }.padding(16.dp, if (shut) 62.dp else 20.dp, 16.dp, 13.dp), Arrangement.spacedBy(8.dp)) {
        Say(if (n.whenever.isNotEmpty()) "Open when ${n.whenever}" else if (n.open.isNotEmpty() && shut) (if (closed(n)) "Opens ${short(n.open)}" else "You can open this one now") else "A letter", size = 19.sp, color = OnColor, lines = 4)
        Words((if (mine) "From you" else "From ${s.other}") + if (!shut) ", opened ${short(today(n.read))}" else "", size = 13.sp, color = OnColor.copy(alpha = 0.72f), lines = 2)
    }
}
@Composable fun LetterView(s: State, id: String) {
    val n = s.notes.firstOrNull { it.id == id }
    if (n == null || n.by != s.uid && closed(n)) { LaunchedEffect(Unit) { Nav.back() }; return }
    LaunchedEffect(id) { if (!shooting) Us.read(n) }
    val mine = n.by == s.uid
    // It unfolds.
    val a = remember { Animatable(if (shooting) 1f else 0f) }
    LaunchedEffect(Unit) { a.animateTo(1f, spring(0.75f, 90f)) }
    Column(Modifier.fillMaxSize().background(skin.of(mine)).systemBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(6.dp)) { Tap(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = OnColor) { Nav.back() }; Spacer(Modifier.weight(1f)); if (mine) Tap(Icons.Rounded.DeleteOutline, "Delete", tint = OnColor) { Nav.sheet = { Sure("Delete this letter?", "It goes away for both of you.", "Delete") { Nav.sheet = null; Us.drop(n) } } } else { val c = LocalContext.current; Tap(if (n.love) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, "Love it", tint = OnColor) { Us.love(n); if (!n.love) buzz(c) } } }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(26.dp, 6.dp, 26.dp, 40.dp).graphicsLayer { alpha = a.value.coerceIn(0f, 1f); translationY = (1 - a.value) * 60; scaleY = 0.92f + 0.08f * a.value; transformOrigin = TransformOrigin(0.5f, 0f) }, Arrangement.spacedBy(20.dp)) {
            if (n.whenever.isNotEmpty()) Title("Open when ${n.whenever}", size = 32.sp, color = OnColor)
            Words(n.text, size = 19.sp, color = OnColor)
            Say(if (mine) s.me?.name.orEmpty() else s.other, color = OnColor, size = 23.sp)
            Small(long(today(n.at)), color = OnColor.copy(alpha = 0.72f))
        }
    }
}
private val WHEN = listOf("you miss me", "you had a bad day", "you can't sleep", "we had a fight", "you feel lonely", "you need a laugh", "it's your birthday", "you're proud of yourself")
@Composable fun WriteLetterView(s: State) {
    var how by remember { mutableStateOf("now") }
    var text by remember { mutableStateOf("") }
    var whenever by remember { mutableStateOf("") }
    var day by remember { mutableStateOf(plus(today(), 7)) }
    var pick by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().imePadding()) {
        Top("A letter to ${s.other}")
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp, 4.dp), Arrangement.spacedBy(16.dp)) {
            Pick(listOf("now" to "Any time", "when" to "Open when…", "day" to "On a day"), how, Modifier.fillMaxWidth()) { how = it }
            if (how == "when") {
                Field(whenever, { whenever = it.take(60) }, hint = "Open when… you miss me", keys = KeyboardOptions(KeyboardCapitalization.None))
                Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) { WHEN.forEach { w -> Box(Modifier.clip(RoundedCornerShape(14.dp)).background(if (w == whenever) skin.me else skin.ink.copy(alpha = 0.07f)).clickable { whenever = w }.padding(14.dp, 12.dp)) { Words(w, size = 14.5.sp, color = if (w == whenever) OnColor else skin.ink, lines = 1) } } }
            }
            if (how == "day") Button("Opens on ${long(day)}", Modifier.fillMaxWidth(), false, Icons.Rounded.CalendarMonth) { pick = true }
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(skin.me).padding(22.dp)) { Field(text, { text = it.take(8000) }, hint = "Dear ${s.other},", lines = 12, size = 19.sp, bare = true) }
        }
        Button("Close the envelope", Modifier.fillMaxWidth().padding(16.dp), icon = Icons.Rounded.Mail, on = text.isNotBlank() && (how != "when" || whenever.isNotBlank())) { Us.addLetter(text, if (how == "day") day else "", if (how == "when") whenever.removePrefix("Open when ").removePrefix("open when ") else ""); say("Your letter is with ${s.other}."); Nav.back(); Nav.go(View.Notes) }
    }
    if (pick) PickDay(day, { it > today() }, { pick = false }) { day = it }
}
