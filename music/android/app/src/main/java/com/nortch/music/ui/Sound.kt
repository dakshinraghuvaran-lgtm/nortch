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

// How it sounds: moods, speed, the equalizer; and what friends say while they listen along.

@Composable fun Sound() = Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp), Arrangement.spacedBy(10.dp)) {
    val mood by Prefs.mood.collectAsStateWithLifecycle()
    val speed by Prefs.speed.collectAsStateWithLifecycle()
    val eq by Prefs.eq.collectAsStateWithLifecycle()
    val level by Prefs.level.collectAsStateWithLifecycle()
    val fade by Prefs.fade.collectAsStateWithLifecycle()
    val d by Deck.state.collectAsStateWithLifecycle()
    val own = (MOODS[mood]?.rate ?: 1f) == 1f
    Title("Sound", size = 23.sp)
    if (d.along != null) Small("You hear what your friend hears. Pick something here and you're on your own again.", lines = 3)
    MOODS.entries.chunked(2).forEach { two ->
        Row(Modifier.height(IntrinsicSize.Min), Arrangement.spacedBy(10.dp)) {
            two.forEach { (k, f) ->
                Column(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(18.dp)).background(if (mood == k) Hot else Card2).clickable { Deck.alone(); Prefs.mood(k) }.padding(14.dp, 11.dp)) {
                    Name(f.name, color = if (mood == k) OnHot else Paper); Small(f.about, color = if (mood == k) OnHot else Soft, size = 12.5.sp, lines = 3)
                }
            }
            if (two.size == 1) Spacer(Modifier.weight(1f))
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        fun to(x: Float) { Deck.alone(); Prefs.speed((Math.round(x * 20) / 20f).coerceIn(0.5f, 2f)) }
        Column(Modifier.weight(1f)) { Name("Speed"); Small(if (own) "The voices keep their pitch." else "${MOODS.getValue(mood).name} has its own speed.", lines = 2) }
        Tap(Icons.Rounded.Remove, "Slower", tint = Paper, on = own && speed > 0.5f) { to(speed - 0.05f) }
        Box(Modifier.width(64.dp).clip(CircleShape).clickable(enabled = own) { to(1f) }.padding(vertical = 8.dp), Alignment.Center) { Name((if (own) "%.2f".format(java.util.Locale.US, speed).removeSuffix("0") else "${MOODS.getValue(mood).rate}") + "×", size = 17.sp) }
        Tap(Icons.Rounded.Add, "Faster", tint = Paper, on = own && speed < 2f) { to(speed + 0.05f) }
    }
    Name("Equalizer")
    Tabs(Deck.EQ.map { it.key to it.value.first }, eq, Modifier.horizontalScroll(rememberScrollState())) { Prefs.eq(it) }
    Name("Songs run into each other")
    Tabs(listOf("0" to "Off", "3" to "3 seconds", "6" to "6", "10" to "10"), "$fade") { Prefs.fade(it.toInt()) }
    Row(Modifier.clickable(null, null) { Prefs.level(!level) }, verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Name("Same loudness for every song"); Small("Loud songs are turned down a little.") }; Check(level) { Prefs.level(it) } }
}

/* ---------------- listening together ---------------- */

private val SAY = listOf("♥", "(♡‿♡)", "(≧◡≦)", "┌(^-^)┘", "(╥﹏╥)", "(⌐■_■)")
private class Pop(val id: Int, val name: String, val text: String)
private val pops = mutableStateListOf<Pop>()
private var popped = 0
/** Shows what someone says for a few seconds. */
private fun pop(name: String, text: String) {
    val p = Pop(popped++, name, text)
    pops += p
    if (pops.size > 4) pops.removeAt(0)
    if (text == "♥") app.resources.displayMetrics.run { hearts(Offset(widthPixels / 2f, heightPixels * 0.72f), 10) }
    com.nortch.music.main.postDelayed({ pops.remove(p) }, 5000)
}
private fun send(x: String) { if (x.isBlank()) return; Cloud.sayNow(x.trim()); pop("You", x.trim()) }

/** Always there: what friends who listen with me say right now. */
@Composable fun Saying(m: Modifier) {
    val c by Cloud.state.collectAsStateWithLifecycle()
    val seen = remember { HashMap<String, Long>() }
    val open = remember { System.currentTimeMillis() }
    LaunchedEffect(c.members) {
        val near = Deck.company(c, Deck.state.value.along).map { it.id }
        for (x in c.members) {
            val s = x.said ?: continue
            if (seen.put(x.id, s.at) == s.at || s.at < open - 5000 || x.id !in near) continue
            pop(x.name.substringBefore(' '), s.text)
        }
    }
    Column(m, Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
        pops.forEach { p -> key(p.id) {
            val a = remember { androidx.compose.animation.core.Animatable(0f) }
            LaunchedEffect(Unit) { a.animateTo(1f, androidx.compose.animation.core.spring(0.55f, 500f)) }
            Row(Modifier.graphicsLayer { scaleX = 0.6f + 0.4f * a.value; scaleY = scaleX; alpha = a.value.coerceIn(0f, 1f) }.clip(CircleShape).background(Color(0xE617151B)).padding(18.dp, 10.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { Small(p.name, size = 13.sp); if (p.text in SAY) Text(p.text, color = if (p.text == "♥") Hot else Paper, fontSize = 19.sp, fontFamily = Symbols) else Name(p.text, lines = 3) }
        } }
    }
}
/** The buttons in the player, while someone is listening with me. */
@Composable fun Reactions() {
    val c by Cloud.state.collectAsStateWithLifecycle()
    val d by Deck.state.collectAsStateWithLifecycle()
    val who = Deck.company(c, d.along)
    if (who.isEmpty()) return
    Column(Modifier.fillMaxWidth().padding(bottom = 4.dp), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
        if (d.along == null) Small("Listening with ${who.joinToString(", ") { it.name.substringBefore(' ') }}", color = Color(0xCCFFFFFF), size = 13.sp)
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            SAY.forEach { x -> Box(Modifier.clip(CircleShape).background(Color(0x40000000)).clickable { send(x) }.semantics { contentDescription = "Send $x" }.padding(13.dp, 9.dp)) { Text(x, color = if (x == "♥") Hot else Color.White, fontSize = 15.sp, fontFamily = Symbols, maxLines = 1, softWrap = false) } }
            Box(Modifier.clip(CircleShape).background(Color(0x40000000))) { Tap(Icons.Rounded.ChatBubbleOutline, "Write something", tint = Paper, size = 19.dp, box = 40.dp) { Nav.open { Write() } } }
        }
    }
}
@Composable private fun Write() = Column(Modifier.padding(horizontal = 22.dp), Arrangement.spacedBy(12.dp)) {
    var text by remember { mutableStateOf("") }
    fun go() { Nav.shut(); send(text) }
    Title("Say something", size = 23.sp)
    Field(text, { text = it.take(80) }, hint = "This part!", keys = KeyboardOptions(imeAction = ImeAction.Send), done = KeyboardActions { go() })
    Pill("Send", Modifier.fillMaxWidth(), true, Icons.AutoMirrored.Rounded.Send, text.isNotBlank()) { go() }
}
