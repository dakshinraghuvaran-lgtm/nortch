package com.nortch.music.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nortch.music.Prefs
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// The first time the app opens in a new year, the old one turns over. Once a year, and only while it's new.

private const val KEY = "new year"

@Composable fun NewYear() {
    val y = Clock.year
    var done by remember(y) { mutableStateOf(Clock.month > 0 || Clock.day > 20 || Prefs.get(KEY) == "$y") }
    if (!done) Turns(y) { Prefs.put(KEY, "$y"); done = true }
}

@Composable internal fun Turns(y: Int, end: () -> Unit) {
    val c = Here
    val g = c.gift
    val who = g?.nick?.ifEmpty { null } ?: c.me?.name?.substringBefore(' ').orEmpty()
    // (For whoever somebody made something special for, in that somebody's words.)
    val text = if (g != null) "Happy New Yearrr $who \uD83D\uDC95" else "Happy New Year, $who"
    val under = if (g != null) "You and only youuu \u2661" else "Fresh year, fresh songs."
    val turn = remember { Animatable(if (still) 1f else 0f) }
    val gone = remember { Animatable(0f) }
    var seen by remember { mutableIntStateOf(if (still) 99 else 0) }
    val scope = rememberCoroutineScope()
    fun go() { scope.launch { if (!still) gone.animateTo(1f, tween(320)); end() } }
    LaunchedEffect(Unit) {
        if (!still) {
            delay(650)
            launch { delay(330); rain(if (g != null) 20 else 12) }
            turn.animateTo(1f, spring(0.52f, 70f))
            while (seen < text.length + under.length) { delay(45); seen++; if (seen <= text.length && text[seen - 1].isHighSurrogate()) seen++ }
        }
    }
    BackHandler { go() }
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = 1f - gone.value; val z = 1f + 0.12f * gone.value; scaleX = z; scaleY = z }.background(theme.top ?: Ink).background(Brush.radialGradient(listOf(Hot.copy(alpha = 0.6f), Color.Transparent), radius = 1500f)).clickable(null, null) { if (turn.value > 0.9f) go() }, Alignment.Center) {
        Column(Modifier.padding(24.dp), Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) {
            Row(Modifier.height(132.dp).clipToBounds().clearAndSetSemantics { contentDescription = "$y" }, verticalAlignment = Alignment.CenterVertically) {
                "${y - 1}".padStart(4).zip("$y").forEach { (a, b) ->
                    if (a == b) Digit(b) else Box {
                        Digit(a, Modifier.graphicsLayer { translationY = -turn.value * 120.dp.toPx(); alpha = (1f - 1.5f * turn.value).coerceIn(0f, 1f) })
                        Digit(b, Modifier.graphicsLayer { translationY = (1f - turn.value) * 120.dp.toPx(); alpha = (1.6f * turn.value).coerceIn(0f, 1f) })
                    }
                }
            }
            Typed(text, seen, 27, Paper)
            Typed(under, seen - text.length, 18, if (theme.top == null) Hot else Paper)
            Pill("Let's go", Modifier.padding(top = 22.dp).graphicsLayer { alpha = ((seen - text.length) / 12f).coerceIn(0f, 1f) }, true) { go() }
        }
    }
}
@Composable private fun Digit(c: Char, m: Modifier = Modifier) = Text("$c", m, Paper, fontSize = 104.sp, fontFamily = Head, fontWeight = FontWeight.Bold, letterSpacing = (-4).sp, lineHeight = 120.sp)
/** The first [n] letters; the others already have their place. */
@Composable internal fun Typed(t: String, n: Int, size: Int, color: Color, m: Modifier = Modifier) = Text(buildAnnotatedString { append(t.take(n.coerceAtLeast(0))); pushStyle(SpanStyle(Color.Transparent)); append(t.drop(n.coerceAtLeast(0))); pop() }, m.clearAndSetSemantics { contentDescription = t }, color, fontSize = size.sp, fontFamily = Head, fontWeight = FontWeight.Bold, lineHeight = (size * 1.25f).sp, textAlign = TextAlign.Center)
