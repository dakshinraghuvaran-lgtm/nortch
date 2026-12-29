package com.nortch.music.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nortch.music.cloud.Cloud
import com.nortch.music.play.Deck

/** A place in the queue. (The same song can be there twice, so it has its own [key].) */
private class Slot(val key: Int, val id: String)

/** What's next: tap to jump there, drag the lines to move a song. [low]: how high the buttons are that lie over its end (px). */
@Composable internal fun Queue(low: () -> Int) {
    val d by Deck.state.collectAsStateWithLifecycle()
    val c by Cloud.state.collectAsStateWithLifecycle()
    val buzz = LocalHapticFeedback.current
    val density = LocalDensity.current
    val next = remember(d.ids, d.index) { d.ids.drop(d.index + 1) }
    val list = rememberLazyListState()
    val rows = remember { mutableStateListOf<Slot>() }
    val last = remember { intArrayOf(0) }
    var held by remember { mutableStateOf<Int?>(null) }
    var off by remember { mutableFloatStateOf(0f) }
    var began by remember { mutableIntStateOf(0) }
    // What the player says, except while a finger moves one. The ones still there keep their keys.
    LaunchedEffect(next, held) {
        if (held != null || rows.map { it.id } == next) return@LaunchedEffect
        val old = rows.toMutableList()
        val now = next.map { id -> old.indexOfFirst { it.id == id }.let { if (it >= 0) old.removeAt(it) else Slot(last[0]++, id) } }
        rows.clear(); rows.addAll(now)
    }
    val tall = with(density) { 60.dp.toPx() }
    fun drag(y: Float) {
        off += y
        val from = rows.indexOfFirst { it.key == held }
        if (from < 0) return
        val to = (from + Math.round(off / tall)).coerceIn(0, rows.lastIndex)
        if (to == from) return
        if (minOf(from, to) + 1 <= list.firstVisibleItemIndex) list.requestScrollToItem(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset)
        rows.add(to, rows.removeAt(from))
        off -= (to - from) * tall
        buzz.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }
    fun drop() {
        val to = rows.indexOfFirst { it.key == held }
        if (to >= 0 && to != began) Deck.move(Deck.state.value.index + 1 + began, Deck.state.value.index + 1 + to)
        held = null
    }
    // Held near an edge, the list moves along.
    LaunchedEffect(held) {
        while (held != null) {
            withFrameMillis { }
            val info = list.layoutInfo
            val me = info.visibleItemsInfo.firstOrNull { it.key == held } ?: continue
            val top = me.offset + off
            val by = if (top < tall && list.canScrollBackward) -12f else if (top + tall > info.viewportEndOffset - low() - tall / 2 && list.canScrollForward) 12f else 0f
            if (by != 0f) drag(list.scrollBy(by))
        }
    }
    Fading({ low() / list.layoutInfo.viewportSize.height.coerceAtLeast(1).toFloat() }) {
        LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(top = 16.dp, bottom = with(density) { low().toDp() } + 40.dp)) {
            item("head") { Title(if (next.isEmpty()) "This is the last song" else if (d.like != null && d.index + 1 >= d.ids.indexOf(d.like)) "More like ${d.from}" else "Next", Modifier.padding(horizontal = 24.dp, vertical = 8.dp), 20.sp) }
            itemsIndexed(rows, { _, x -> x.key }) { i, x ->
                val s = c.song[x.id] ?: return@itemsIndexed
                val me = held == x.key
                Row(
                    (if (me) Modifier.graphicsLayer { translationY = off } else Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null)).fillMaxWidth().padding(horizontal = 12.dp).height(60.dp).clip(RoundedCornerShape(14.dp)).background(if (me) Color(0x33FFFFFF) else Color.Transparent)
                        .clickable { Deck.goTo(d.index + 1 + i) }.padding(start = 12.dp),
                    Arrangement.spacedBy(13.dp), Alignment.CenterVertically,
                ) {
                    Cover(s.cover, Modifier.size(44.dp)); Column(Modifier.weight(1f)) { Name(s.title); Small(s.artist, color = Color(0xA6FFFFFF)) }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Tap(Icons.Rounded.Close, "Remove", tint = Color(0x99FFFFFF), size = 18.dp, box = 38.dp) { Deck.drop(d.index + 1 + i) }
                        Box(Modifier.size(42.dp, 60.dp).pointerInput(x.key) { detectDragGestures({ held = x.key; off = 0f; began = rows.indexOfFirst { it.key == x.key }; buzz.performHapticFeedback(HapticFeedbackType.LongPress) }, { drop() }, { drop() }) { p, y -> p.consume(); drag(y.y) } }, Alignment.Center) { Icon(Icons.Rounded.DragHandle, "Move ${s.title}", Modifier.size(23.dp), Color(0x99FFFFFF)) }
                    }
                }
            }
        }
    }
}
