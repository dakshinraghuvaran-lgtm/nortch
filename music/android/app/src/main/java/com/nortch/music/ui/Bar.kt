package com.nortch.music.ui

import androidx.compose.runtime.key
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.AddCircle
import com.nortch.music.cloud.studio
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Group as GroupLine
import androidx.compose.material.icons.outlined.Home as HomeLine
import androidx.compose.material.icons.outlined.LibraryMusic as LibraryLine
import androidx.compose.material.icons.outlined.Search as SearchLine
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nortch.music.Prefs
import com.nortch.music.cloud.Cloud
import kotlin.math.abs
import kotlin.math.roundToInt

private class Tab(val to: View, val name: String, val on: ImageVector, val off: ImageVector)
private val HOME by lazy { Tab(View.Home, "Home", Icons.Rounded.Home, Icons.Outlined.HomeLine) }
private val FIND by lazy { Tab(View.Search, "Search", Icons.Rounded.Search, Icons.Outlined.SearchLine) }
private val LIBRARY by lazy { Tab(View.Library, "Library", Icons.Rounded.LibraryMusic, Icons.Outlined.LibraryLine) }
private val FRIENDS by lazy { Tab(View.Friends, "Friends", Icons.Rounded.Group, Icons.Outlined.GroupLine) }
/** Only for whoever brings the songs. */
private val STUDIO by lazy { Tab(View.Add, "Studio", Icons.Rounded.AddCircle, Icons.Rounded.AddCircleOutline) }

/** The glass bar gets small while you scroll down, and is back when you scroll up. */
object Slim {
    var on by mutableStateOf(false)
    private var sum = 0f
    val follow = object : NestedScrollConnection {
        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            if (consumed.y * sum < 0) sum = 0f
            sum = (sum + consumed.y).coerceIn(-200f, 200f)
            if (sum < -90f) on = true else if (sum > 60f || available.y > 0f) on = false
            return Offset.Zero
        }
    }
}

fun mix(a: Float, b: Float, t: Float) = a + (b - a) * t
fun mix(a: Int, b: Int, t: Float) = (a + (b - a) * t).roundToInt()

/** The small player and the four places, at the bottom. With liquid glass on, they float. */
@Composable fun BottomBar(m: Modifier = Modifier) {
    val glass by Prefs.glass.collectAsStateWithLifecycle()
    val c = Here
    val news = c.notes.any { it.to == c.me?.id && !it.seen && it.kind.isEmpty() }
    val root = (Nav.stack.getOrNull(1) ?: View.Home).let { if (it == View.Search || it == View.Library || it == View.Friends || it == View.Add && studio(c)) it else View.Home }
    val tabs = remember(studio(c)) { if (studio(c)) listOf(HOME, FIND, LIBRARY, STUDIO, FRIENDS) else listOf(HOME, FIND, LIBRARY, FRIENDS) }
    if (glass) return key(tabs.size) { Floating(m, root, news, tabs - FIND) }
    Column(m.navigationBarsPadding().padding(horizontal = 8.dp), Arrangement.spacedBy(2.dp)) {
        if (Chosen.on) Several(Modifier) else Island()
        Row(Modifier.fillMaxWidth().padding(vertical = 3.dp).graphicsLayer { translationY = Lift.at * size.height * 1.4f }) { tabs.forEach { t -> Place(t, root == t.to, t == FRIENDS && news, Modifier.weight(1f).height(52.dp)) { Nav.go(t.to) } } }
    }
}

/** One of the places. [slim]: how small the bar is; the name goes first. */
@Composable private fun Place(t: Tab, on: Boolean, news: Boolean, m: Modifier = Modifier, slim: () -> Float = { 0f }, go: () -> Unit) =
    Column(m.clip(CircleShape).selectable(on, role = Role.Tab, onClick = go).semantics { contentDescription = t.name }, Arrangement.Center, Alignment.CenterHorizontally) {
        Box(Modifier.graphicsLayer { translationY = slim() * 8.dp.toPx() }) {
            Icon(if (on) t.on else t.off, null, Modifier.size(25.dp), if (on) Paper else Soft)
            if (news) Box(Modifier.align(Alignment.TopEnd).size(8.dp).clip(CircleShape).background(Hot))
        }
        Small(t.name, Modifier.padding(top = 1.dp).graphicsLayer { alpha = (1f - 2.5f * slim()).coerceIn(0f, 1f) }, if (on) Paper else Soft, 10.5.sp)
    }

/**
 * The places in one piece of glass, search beside it, the small player above. Scrolled down, the
 * places close into a drop and the small player comes down between it and search.
 */
@Composable private fun Floating(m: Modifier, root: View, news: Boolean, tabs: List<Tab>) {
    val several = Chosen.on
    val song = nowSong() != null
    val slim = animateFloatAsState(if (Slim.on && !several) 1f else 0f, if (still) snap() else spring(0.84f, 300f), label = "slim")
    // (While searching, the drop shows where you were before.)
    var last by remember { mutableStateOf<View>(View.Home) }
    val here = tabs.indexOfFirst { it.to == if (root == View.Search) last else root }
    val was = remember { intArrayOf(here) }
    // The light under the chosen one runs over like a drop: its front is faster than its back.
    val right = here >= was[0]
    val from = animateFloatAsState(here.toFloat(), spring(0.85f, if (right) 280f else 700f), label = "from")
    val to = animateFloatAsState(here.toFloat(), spring(0.85f, if (right) 700f else 280f), label = "to")
    val finding = animateFloatAsState(if (root == View.Search) 1f else 0f, label = "finding")
    SideEffect { was[0] = here; if (root != View.Search) last = root }
    Layout(
        {
            Box(Modifier.glass(29.dp))
            Box(Modifier.clip(CircleShape).background(Color(0x24FFFFFF)))
            tabs.forEach { t -> Place(t, root == t.to, t == FRIENDS && news, slim = { slim.value }) { if (Slim.on) Slim.on = false else Nav.go(t.to) } }
            Box(Modifier.glass(29.dp).clip(CircleShape).selectable(root == View.Search, role = Role.Tab) { Nav.go(View.Search) }.semantics { contentDescription = "Search" }, Alignment.Center) { Box(Modifier.matchParentSize().graphicsLayer { alpha = finding.value }.background(Color(0x24FFFFFF))); Icon(if (root == View.Search) FIND.on else FIND.off, null, Modifier.size(25.dp), if (root == View.Search) Paper else Soft) }
            if (several) Several(Modifier) else if (song) Island(slim = { slim.value })
        },
        m.navigationBarsPadding().padding(start = 12.dp, end = 12.dp, bottom = 10.dp).widthIn(max = 520.dp),
    ) { parts, c ->
        val k = slim.value.coerceIn(0f, 1f)
        val first = (k * 1.7f).coerceAtMost(1f)
        val then = ((k - 0.22f) / 0.78f).coerceAtLeast(0f)
        val w = c.maxWidth
        val tall = 58.dp.roundToPx()
        val gap = 8.dp.roundToPx()
        val edge = 4.dp.roundToPx()
        val h = mix(tall, 50.dp.roundToPx(), k)
        val open = w - tall - gap
        val n = tabs.size
        val each = open / n
        val back = parts[0].measure(Constraints.fixed(mix(open, h, first), h))
        val a = minOf(from.value, to.value)
        val drop = parts[1].measure(Constraints.fixed(((abs(to.value - from.value) + 1) * each).roundToInt() - 2 * edge, tall - 2 * edge))
        val places = parts.subList(2, 2 + n).map { it.measure(Constraints.fixed(each, tall)) }
        val find = parts[2 + n].measure(Constraints.fixed(h, h))
        val play = parts.getOrNull(3 + n)?.measure(if (several) Constraints(minWidth = w, maxWidth = w) else Constraints.fixed(mix(w, w - 2 * (h + gap), then), h))
        val all = h + if (play == null) 0 else ((play.height + gap) * (1 - then)).roundToInt()
        layout(w, all) {
            // The big player comes up over the small one; the rest leaves downwards.
            val y = all - h
            fun away(more: Float = 1f): androidx.compose.ui.graphics.GraphicsLayerScope.() -> Unit = { translationY = Lift.at * (tall + 60.dp.toPx()); alpha = more }
            back.placeWithLayer(0, y, layerBlock = away())
            if (first < 1f) drop.placeWithLayer((a * each).roundToInt() + edge, y + (h - tall) / 2 + edge, layerBlock = away((1 - first) * (1 - finding.value)))
            places.forEachIndexed { i, p ->
                if (i == here) p.placeWithLayer(mix(i * each, (h - each) / 2, first), y + (h - tall) / 2, layerBlock = away())
                else if (first < 0.5f) p.placeWithLayer(i * each, y + (h - tall) / 2, layerBlock = away(1 - 2 * first))
            }
            find.placeWithLayer(w - h, y, layerBlock = away())
            play?.place(mix(0, h + gap, then), 0)
        }
    }
}
