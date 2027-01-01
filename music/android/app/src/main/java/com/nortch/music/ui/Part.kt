package com.nortch.music.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nortch.app.lyrics.LLine
import com.nortch.music.cloud.Chat
import com.nortch.music.cloud.Song
import com.nortch.music.play.Deck
import com.nortch.music.say
import com.nortch.music.words.Lyrics
import com.nortch.music.words.chorus
import com.nortch.music.words.clock
import com.nortch.music.work
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// A part of a song: picked by its words or its time, sent to a friend, and heard right in the chat.

/** Plays only a part. What was playing waits, and goes on after it. */
object Clip {
    /** Which one is on: a message, or "try". */
    var on by mutableStateOf("")
        private set
    var wait by mutableStateOf(false)
        private set
    /** Where it is in the song (ms). */
    var at by mutableLongStateOf(0L)
        private set
    private var job: Job? = null
    private var back = false
    fun play(key: String, s: Song, a: Long, b: Long) {
        val go = back || Tune.on
        off()
        back = go; on = key; wait = true; at = a
        Deck.clip(s, a, {
            wait = false
            job = work.launch(Dispatchers.Main) {
                while (on == key) {
                    at = Deck.clipAt()
                    if (at >= b) break
                    // (Softly out at its end.)
                    Deck.clipLoud(((b - at) / 450f).coerceIn(0f, 1f))
                    delay(40)
                }
                if (on == key) stop()
            }
        }, 1f) { if (on == key) { say("That part couldn't be loaded."); stop() } }
    }
    private fun off() { job?.cancel(); job = null; on = ""; wait = false; Deck.clipOff() }
    fun stop() {
        if (on.isEmpty()) return
        val go = back
        back = false
        off()
        if (go && !Deck.state.value.on) Deck.toggle()
    }
}

/** How long a part may be. */
private const val MOST = 60_000L
private const val LEAST = 3_000L

/** Picking a part of [s]. [to]: who gets it; null: they're picked here, too. */
@Composable fun PickPart(s: Song, to: String? = null, re: String = "") = Column(Modifier.padding(horizontal = 20.dp), Arrangement.spacedBy(12.dp)) {
    val c = Here
    val friends = c.people.filter { it.id != c.me?.id }
    var who by remember { mutableStateOf(to ?: dear(c)?.id ?: friends.singleOrNull()?.id) }
    var text by remember { mutableStateOf("") }
    val all = s.ms.coerceAtLeast(LEAST + 1000)
    var lines by remember(s.id) { mutableStateOf<List<LLine>?>(null) }
    // (Where it's playing now; else where the song is at its best.)
    val here = remember(s.id) { if (Tune.song == s.id) Deck.at() else -1L }
    var a by remember(s.id) { mutableLongStateOf(if (here >= 0) (here - 4000).coerceIn(0, all - LEAST) else (all * 0.3f).toLong()) }
    var b by remember(s.id) { mutableLongStateOf((a + 20_000).coerceAtMost(all)) }
    fun end(i: Int) = lines!!.drop(i + 1).firstOrNull()?.t ?: minOf(lines!![i].t + 6000, all)
    /** Whole lines, from [x] to [y]. */
    fun take(x: Int, y: Int) { a = lines!![x].t.coerceAtMost(all - LEAST); b = maxOf(end(y), a + LEAST).coerceAtMost(minOf(all, a + MOST)) }
    val list = rememberLazyListState()
    LaunchedEffect(s.id) {
        val l = Lyrics.linesOf(s).filter { it.text.isNotBlank() && it.t < all }
        lines = l
        if (l.isEmpty()) return@LaunchedEffect
        val best = if (here >= 0) rowAt(l, here + 300).coerceAtLeast(0) else chorus(l.map { it.text })
        take(best, (best + 3).coerceAtMost(l.lastIndex))
        list.scrollToItem((best - 1).coerceAtLeast(0))
    }
    DisposableEffect(Unit) { onDispose { if (Clip.on == "try") Clip.stop() } }
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Cover(s, Modifier.size(58.dp), shape = RoundedCornerShape(12.dp))
        Column(Modifier.weight(1f)) { Title("Send a part", size = 22.sp, lines = 1); Small(s.title + if (s.artist.isNotEmpty()) " · ${s.artist}" else "") }
    }
    val l = lines
    if (!l.isNullOrEmpty()) LazyColumn(Modifier.fillMaxWidth().heightIn(max = 232.dp).clip(RoundedCornerShape(20.dp)).background(Card).padding(horizontal = 6.dp), list, contentPadding = PaddingValues(vertical = 8.dp)) {
        itemsIndexed(l) { i, x ->
            val on = x.t >= a - 50 && x.t < b - 50
            val sung = Clip.on == "try" && !Clip.wait && on && rowAt(l, Clip.at + 120) == i
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (on) Hot.copy(alpha = if (sung) 0.5f else 0.24f) else Color.Transparent).clickable(onClickLabel = "Take this line") {
                Clip.stop()
                val from = l.indexOfFirst { it.t >= a - 50 }.coerceAtLeast(0)
                val till = l.indexOfLast { it.t < b - 50 }.coerceAtLeast(from)
                // (A line before or after it joins; one that's in it begins anew.)
                if (i < from) { if (end(till) - x.t > MOST) take(i, i) else take(i, till) } else if (i > till) { if (end(i) - l[from].t > MOST) take(i, i) else take(from, i) } else take(i, i)
            }.padding(12.dp, 8.dp)) { Name(x.text, color = if (on) Paper else Soft, size = 16.sp, lines = 2) }
        }
    }
    if (l != null && l.isNotEmpty()) Small("Tap the lines you mean: the first, then the last.", size = 13.sp)
    Column {
        @OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
        RangeSlider(
            a / 1000f..b / 1000f, { r ->
                Clip.stop()
                var x = (r.start * 1000).toLong(); var y = (r.endInclusive * 1000).toLong()
                val first = kotlin.math.abs(x - a) > kotlin.math.abs(y - b)
                if (y - x < LEAST) { if (first) x = (y - LEAST).coerceAtLeast(0) else y = (x + LEAST).coerceAtMost(all) }
                if (y - x > MOST) { if (first) y = x + MOST else x = y - MOST }
                a = x; b = y
            }, valueRange = 0f..all / 1000f, modifier = Modifier.semantics { contentDescription = "Which part" },
            startThumb = { Box(Modifier.size(24.dp).clip(CircleShape).background(Paper)) }, endThumb = { Box(Modifier.size(24.dp).clip(CircleShape).background(Paper)) },
            track = { SliderDefaults.Track(it, Modifier.height(8.dp), colors = SliderDefaults.colors(activeTrackColor = Hot, inactiveTrackColor = Card2), drawStopIndicator = null, drawTick = { _, _ -> }, thumbTrackGapSize = 0.dp) },
        )
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) { Small(clock(a)); Small("${(b - a + 500) / 1000} seconds", color = Paper); Small(clock(b)) }
    }
    if (to == null && friends.size > 1) Who(friends, who) { who = it }
    Field(text, { text = it.take(300) }, hint = "Say something with it")
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        val on = Clip.on == "try"
        Pill(if (on && Clip.wait) "One moment" else if (on) "Stop" else "Hear it", Modifier.weight(1f), icon = if (on) Icons.Rounded.Pause else Icons.Rounded.PlayArrow) { if (on) Clip.stop() else Clip.play("try", s, a, b) }
        Pill("Send", Modifier.weight(1f), true, Icons.AutoMirrored.Rounded.Send, who != null) { Clip.stop(); Chat.song(who!!, s.id, text, a, b, re); Nav.shut(); if (to == null) say("Sent to ${friends.firstOrNull { it.id == who }?.name ?: "your friend"}.") }
    }
}

/** Friends to pick one of. */
@Composable internal fun Who(friends: List<com.nortch.music.cloud.Member>, on: String?, pick: (String) -> Unit) = Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
    friends.forEach { m -> Row(Modifier.clip(CircleShape).background(if (on == m.id) Hot.copy(alpha = 0.34f) else Card2).clickable { pick(m.id) }.padding(6.dp, 6.dp, 16.dp, 6.dp), Arrangement.spacedBy(9.dp), Alignment.CenterVertically) { Person(m, 32.dp); Name(m.name, size = 15.sp) } }
}
