package com.nortch.music.ui

import android.widget.FrameLayout
import android.widget.RemoteViews
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.nortch.music.DanceWidget
import com.nortch.music.Dancing
import com.nortch.music.More
import com.nortch.music.PicksWidget
import com.nortch.music.TwoWidget
import com.nortch.music.Widget
import com.nortch.music.WordsWidget
import com.nortch.music.app
import com.nortch.music.cloud.Known
import com.nortch.music.cloud.both
import kotlinx.coroutines.withContext

// The home screen's things: how they look, and putting one there.

private class Kind(val id: String, val name: String, val text: String, val w: Int, val h: Int, val it: Class<*>)
private val KINDS = listOf(
    Kind("dance", "The one that sings", "It dances, and the lyrics come out of its mouth.", 320, 176, DanceWidget::class.java),
    Kind("player", "Player", "The song, and its lyrics line by line.", 320, 172, Widget::class.java),
    Kind("words", "Lyrics", "As large as they go.", 320, 236, WordsWidget::class.java),
    Kind("picks", "Your music", "One tap on a cover plays it.", 320, 152, PicksWidget::class.java),
    Kind("two", "You two", "Your days together, and a hug.", 320, 158, TwoWidget::class.java),
)
/** One of them as it will be, with the song of now. */
internal suspend fun sample(c: Known, k: String, w: Int, h: Int, color: String = Widget.color(c), thick: Float = Widget.thick(), lyrics: Boolean = Widget.sings()): RemoteViews? = withContext(Widget.lane) {
    val s = Tune.song?.let { c.song[it] } ?: Widget.last() ?: c.songs.firstOrNull()
    val f = Widget.face(c, s, Widget.picture(s), color, thick, true)
    when (k) {
        "picks" -> More.picks(c).let { l -> More.makePicks(c, f, l, More.covers(l, 10), w, h, Widget.hello(c), l.getOrNull(1)?.key) }
        "dance" -> Dancing.make(c, Dancing.floor(c, w, h), f, com.nortch.music.ui.vibeNow(s), true, if (lyrics) "This is the line you hear" to "" else null)
        "two" -> More.together(c)?.let { t -> More.makeTwo(c, f, w, h, t.first.first, t.first.second, t.second.first, t.second.second) }
        else -> Widget.make(c, Widget.plan(c, w, h, lyrics, k == "words"), f, s?.id, true, if (lyrics) "This is the line you hear" to "and the next one comes here" else null)
    }
}
private val NAMES = listOf("art" to "Cover", "song" to "Song's color", "clear" to "Clear glass", "wall" to "Wallpaper", "night" to "Night", "milk" to "Milk")

/** [out]: when it's opened from the home screen, there's nothing to go back to. */
@Composable fun WidgetPage(out: (() -> Unit)? = null) {
    val c = Here
    var color by remember { mutableStateOf(Widget.color(c)) }
    var thick by remember { mutableFloatStateOf(Widget.thick()) }
    var set by remember { mutableFloatStateOf(thick) }
    var lyrics by remember { mutableStateOf(Widget.sings()) }
    LaunchedEffect(both(c)) { More.update() }
    val all = Widget.colors(c)
    Column(Modifier.fillMaxSize().background(Ink).statusBarsPadding().verticalScroll(rememberScrollState()).padding(bottom = Below)) {
        if (out == null) BackBar("Your widgets") else Row(Modifier.padding(8.dp, 8.dp, 20.dp, 8.dp), verticalAlignment = Alignment.CenterVertically) { Tap(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = Paper, onClick = out); Title("Your widgets", Modifier.padding(start = 6.dp), 26.sp) }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), Arrangement.spacedBy(12.dp)) {
            KINDS.filter { it.id != "two" || both(c) && Widget.other(c) != null }.forEach { k ->
                Column(Modifier.width(300.dp), Arrangement.spacedBy(4.dp)) {
                    val v by produceState<RemoteViews?>(null, color, set, lyrics, c.songs, Tune.song) { value = runCatching { sample(c, k.id, k.w, k.h, color, set, lyrics) }.getOrNull() ?: value }
                    // (A made-up home screen behind it.)
                    Box(Modifier.fillMaxWidth().height(232.dp).clip(RoundedCornerShape(22.dp)).background(Brush.linearGradient(listOf(Color(0xFF2B2A63), Color(0xFF9A4B8C), Color(0xFFF28A5B), Color(0xFFFFD08A)))), Alignment.Center) {
                        v?.let { r ->
                            val z = if (k.h > 200) 0.84f else 0.9f
                            AndroidView({ x -> FrameLayout(x) }, Modifier.requiredSize(k.w.dp, k.h.dp).graphicsLayer(z, z), update = { p -> if (p.tag !== r) { p.tag = r; p.removeAllViews(); runCatching { p.addView(r.apply(app, p)) } } })
                        }
                        // Only to look at: a tap does nothing here.
                        Box(Modifier.matchParentSize().clickable(null, null) { })
                    }
                    Row(Modifier.padding(top = 6.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) { Name(k.name); Small(k.text, lines = 2) }
                        if (Widget.canAsk()) Pill("Add", main = true, icon = Icons.Rounded.Add) { Widget.ask(k.it) }
                    }
                }
            }
        }
        Column(Modifier.padding(16.dp, 18.dp), Arrangement.spacedBy(10.dp)) {
            Title("Color", size = 19.sp)
            Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) { NAMES.filter { it.first in all }.forEach { (id, name) -> Chip(name, color == id) { color = id; Widget.set("color", id) } } }
            Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(10.dp)) {
                all.filter { it.startsWith("#") }.forEach { x ->
                    val on = color == x
                    Box(Modifier.size(44.dp).clip(CircleShape).background(colorOf(x)).then(if (on) Modifier.border(3.dp, Color.White, CircleShape) else Modifier).clickable(onClickLabel = "This color") { color = x; Widget.set("color", x) }, Alignment.Center) { if (on) Icon(Icons.Rounded.Check, null, Modifier.size(22.dp), Color(0xFF17141C)) }
                }
            }
            Title("Glass", Modifier.padding(top = 10.dp), 19.sp)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Small("See-through")
                Slider(thick, { thick = it }, Modifier.weight(1f), onValueChangeFinished = { set = thick; Widget.set("thick", "$thick") }, colors = SliderDefaults.colors(thumbColor = Hot, activeTrackColor = Hot, inactiveTrackColor = Card2))
                Small("Solid")
            }
            Switched("Lyrics on it", "The line that's sung slides in, in time with the song.", lyrics) { lyrics = it; Widget.set("words", if (it) "yes" else "no") }
            Small(if (Widget.canAsk()) "Once it's there, hold it to make it larger or smaller." else "Hold an empty place on your home screen, tap Widgets, then three4.", lines = 3)
        }
    }
}
