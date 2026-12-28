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

/* ---------------- someday, and days to wait for ---------------- */

@Composable fun PlansView(s: State) {
    val day = remember(s) { today() }
    val soon = soonest(s, day)
    var text by remember { mutableStateOf("") }
    val todo = s.wishes.filter { it.done.isEmpty() }
    val did = s.wishes.filter { it.done.isNotEmpty() }.sortedByDescending { it.done }
    val c = LocalContext.current
    fun add() { if (text.isNotBlank()) { Us.addWish(text); text = "" } }
    LazyColumn(Modifier.fillMaxSize().imePadding(), contentPadding = PaddingValues(bottom = 28.dp)) {
        item { Row(Modifier.fillMaxWidth().padding(20.dp, 14.dp, 16.dp, 8.dp), verticalAlignment = Alignment.CenterVertically) { Title("Plans", Modifier.weight(1f), 34.sp, lines = 1); Button("Add a day", main = false, icon = Icons.Rounded.CalendarMonth) { Nav.sheet = { EditDay(null) } } } }
        soon.firstOrNull()?.let { (n, d) ->
            val left = between(day, d) ?: 0
            item { Column(Modifier.fillMaxWidth().padding(16.dp, 4.dp).press { s.days.firstOrNull { it.name == n }?.let { x -> Nav.sheet = { EditDay(x) } } }.clip(RoundedCornerShape(30.dp)).background(skin.mix).padding(22.dp, 18.dp)) { Title(if (left == 0L) "Today" else count(left), size = if (left == 0L) 56.sp else 76.sp, color = OnColor, lines = 1); Say(if (left == 0L) n else "${if (left == 1L) "day" else "days"} to $n", size = 22.sp, color = OnColor); Small(weekday(d) + " " + d.take(4), Modifier.padding(top = 6.dp), OnColor.copy(alpha = 0.75f)) } }
        }
        items(soon.drop(1).size, { "d" + soon[it + 1] }) { i ->
            val (n, d) = soon[i + 1]
            Row(Modifier.fillMaxWidth().press { s.days.firstOrNull { it.name == n }?.let { x -> Nav.sheet = { EditDay(x) } } }.padding(24.dp, 12.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) { Title(count(between(day, d) ?: 0), Modifier.widthIn(min = 54.dp), 26.sp); Column(Modifier.weight(1f)) { Words(n, bold = true, lines = 2); Small(weekday(d)) } }
        }
        item { Title("Someday", Modifier.padding(22.dp, 26.dp, 22.dp, 10.dp), 26.sp) }
        item {
            Box(Modifier.padding(horizontal = 16.dp)) { Field(text, { text = it.take(200) }, hint = "See the sea at night, learn to dance…", keys = KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = ImeAction.Done), done = KeyboardActions { add() }); if (text.isNotBlank()) Tap(Icons.Rounded.ArrowUpward, "Add it", Modifier.align(Alignment.CenterEnd).padding(end = 4.dp)) { add() } }
        }
        if (s.wishes.isEmpty()) item { Small("Things to do together, big or small. Tick them off as you go.", Modifier.padding(24.dp, 14.dp)) }
        items(todo.size, { todo[it].id }) { i -> WishRow(todo[i], s, Modifier.animateItem()) { Us.done(todo[i], true); buzz(c, true) } }
        if (did.isNotEmpty()) item { Small("Done together", Modifier.padding(24.dp, 20.dp, 24.dp, 4.dp), bold = true) }
        items(did.size, { did[it].id }) { i -> WishRow(did[i], s, Modifier.animateItem()) { Us.done(did[i], false) } }
    }
}
@OptIn(ExperimentalFoundationApi::class)
@Composable private fun WishRow(w: Wish, s: State, m: Modifier, f: () -> Unit) {
    val on = w.done.isNotEmpty()
    Row(m.fillMaxWidth().combinedClickable(onLongClick = { Nav.sheet = { Sure("Take this off the list?", w.text, "Take it off") { Nav.sheet = null; Us.drop(w) } } }, onClickLabel = if (on) "Not done yet" else "Done", onClick = f).padding(20.dp, 11.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        // An open circle in the color of whose idea it was; done, it's of both.
        Box(Modifier.size(30.dp).clip(CircleShape).background(if (on) skin.mix else Color.Transparent).border(3.dp, if (on) skin.mix else skin.of(w.by == s.uid), CircleShape), Alignment.Center) { if (on) Icon(Icons.Rounded.Check, null, Modifier.size(19.dp), OnColor) }
        Column(Modifier.weight(1f)) { Words(w.text, size = 17.sp, color = if (on) skin.soft else skin.ink, lines = 4); if (on) Small(long(w.done)) }
    }
}
@Composable private fun EditDay(d: Day?) {
    var name by remember { mutableStateOf(d?.name.orEmpty()) }
    var day by remember { mutableStateOf(d?.day ?: "") }
    var yearly by remember { mutableStateOf(d?.yearly ?: false) }
    var pick by remember { mutableStateOf(false) }
    Column(Modifier.padding(20.dp, 4.dp, 20.dp, 28.dp), Arrangement.spacedBy(16.dp)) {
        Title(if (d == null) "A day to wait for" else "Change this day", size = 25.sp)
        Field(name, { name = it.take(60) }, hint = "Our trip, a birthday, the exam's over…")
        Button(if (day.isEmpty()) "Choose the day" else long(day), Modifier.fillMaxWidth(), false, Icons.Rounded.CalendarMonth) { pick = true }
        Row(Modifier.fillMaxWidth().toggle(yearly, "Every year") { yearly = it }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) { Words("Every year", Modifier.weight(1f)); Toggle(yearly) }
        Button("Save", Modifier.fillMaxWidth(), on = name.isNotBlank() && day.isNotEmpty()) { Us.putDay(d?.id, name, day, yearly); Nav.sheet = null }
        if (d != null) Button("Delete it", Modifier.fillMaxWidth(), false) { Us.drop(d); Nav.sheet = null }
    }
    if (pick) PickDay(day.ifEmpty { plus(today(), 1) }, { true }, { pick = false }) { day = it }
}
