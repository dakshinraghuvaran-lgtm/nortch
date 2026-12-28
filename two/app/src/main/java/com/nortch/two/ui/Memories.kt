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

/* ---------------- all pictures ---------------- */

private sealed interface Row1 { val key: String
    class Head(val month: String) : Row1 { override val key get() = month }
    class Line(val pics: List<Pic>, val full: Boolean) : Row1 { override val key get() = pics[0].id }
}
/** Rows of pictures, each as wide as its shape asks, together as wide as the screen. */
private fun rows(all: List<Pic>): List<Row1> {
    val out = ArrayList<Row1>()
    all.groupBy { it.day.take(7) }.forEach { (m, l) ->
        out += Row1.Head(m)
        var line = ArrayList<Pic>()
        var sum = 0f
        l.forEachIndexed { i, p ->
            line += p; sum += p.ratio.coerceIn(0.6f, 2f)
            // The first of a month may be big, if there are enough to follow.
            if (sum >= 1.75f || (i == 0 && l.size > 3 && p.ratio >= 1f)) { out += Row1.Line(line, true); line = ArrayList(); sum = 0f }
        }
        if (line.isNotEmpty()) out += Row1.Line(line, sum >= 1.2f)
    }
    return out
}
@Composable fun MemoriesView(s: State) {
    val rows = remember(s.pics) { rows(s.pics) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 28.dp)) {
        item { Row(Modifier.fillMaxWidth().padding(20.dp, 14.dp, 10.dp, 6.dp), verticalAlignment = Alignment.CenterVertically) { Title("Memories", Modifier.weight(1f), 34.sp); Tap(Icons.Rounded.Gesture, "Draw something") { Nav.go(View.Draw) }; Tap(Icons.Rounded.AddPhotoAlternate, "Add photos") { Nav.photos() } } }
        if (s.pics.isEmpty()) item { Nothing("^o^", "Your first picture", "Photos and drawings the two of you add are kept here, and only you two can see them.") { Button("Add photos", icon = Icons.Rounded.AddPhotoAlternate) { Nav.photos() } } }
        items(rows.size, { rows[it].key }) { i ->
            if (i == rows.lastIndex) LaunchedEffect(s.pics.size) { if (!shooting) Us.morePics() }
            when (val r = rows[i]) {
                is Row1.Head -> Row(Modifier.padding(20.dp, 20.dp, 20.dp, 10.dp), Arrangement.spacedBy(8.dp), Alignment.Bottom) { Title(month(r.month + "-01"), size = 24.sp); Words(r.month.take(4), Modifier.padding(bottom = 1.dp), 16.sp, skin.soft) }
                is Row1.Line -> BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 3.dp)) {
                    val sum = r.pics.map { it.ratio.coerceIn(0.6f, 2f) }.sum()
                    val space = maxWidth - 6.dp * (r.pics.size - 1)
                    val h = if (r.full) space / sum else minOf(space / sum, 210.dp)
                    Row(Modifier.height(minOf(h, 360.dp)), Arrangement.spacedBy(6.dp)) {
                        r.pics.forEach { p ->
                            val w = h * p.ratio.coerceIn(0.6f, 2f)
                            Box(Modifier.width(w).fillMaxHeight().press("Open") { Nav.go(View.Look(p.id)) }.clip(RoundedCornerShape(16.dp))) {
                                Picture(p, Modifier.fillMaxSize(), r.pics.size == 1)
                                // Whose it is, and whether it's loved.
                                Row(Modifier.align(Alignment.BottomStart).padding(8.dp), Arrangement.spacedBy(5.dp), Alignment.CenterVertically) { Box(Modifier.size(15.dp).clip(CircleShape).background(Color.White).border(1.dp, Color.Black.copy(alpha = 0.14f), CircleShape).padding(3.dp).clip(CircleShape).background(skin.of(p.by == s.uid))); if (p.love.isNotEmpty()) Icon(Icons.Rounded.Favorite, "Loved", Modifier.size(15.dp), Color.White) }
                            }
                        }
                    }
                }
            }
        }
    }
}

/* ---------------- one of them ---------------- */

@Composable fun LookView(s: State, id: String) {
    val list = s.pics
    val start = remember { list.indexOfFirst { it.id == id } }
    if (start < 0 || list.isEmpty()) { LaunchedEffect(Unit) { Nav.back() }; return }
    val pager = rememberPagerState(start) { list.size }
    val p = list.getOrNull(pager.currentPage) ?: return
    var zoomed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val c = LocalContext.current
    Column(Modifier.fillMaxSize().background(Color(0xFF0C0A0F)).systemBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Tap(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = Color.White) { Nav.back() }
            Words(long(p.day), Modifier.weight(1f).padding(start = 4.dp), color = Color.White, bold = true, lines = 1)
            Tap(Icons.Rounded.MoreHoriz, "More", tint = Color.White) { Nav.sheet = {
                Column(Modifier.padding(bottom = 24.dp)) {
                    Choice(Icons.Rounded.Download, "Save to my phone") { Nav.sheet = null; scope.launch { say(if (Pics.save(p.id)) "Saved to your gallery." else "It couldn't be saved.") } }
                    Choice(Icons.Rounded.Edit, "Change the words or the day") { Nav.sheet = { EditPic(p) } }
                    if (p.by == s.uid) Choice(Icons.Rounded.Delete, "Delete") { Nav.sheet = { Sure("Delete this ${if (p.drawn) "drawing" else "photo"}?", "It goes away for both of you, for good.", "Delete") { Nav.back(); Us.dropPic(p); Nav.back() } } }
                }
            } }
        }
        HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth(), key = { list.getOrNull(it)?.id ?: it }, userScrollEnabled = !zoomed) { i -> list.getOrNull(i)?.let { Zoom(it, i == pager.currentPage) { z -> zoomed = z } } }
        Row(Modifier.fillMaxWidth().padding(20.dp, 14.dp, 8.dp, 14.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Dot(s.who(p.by), 38.dp)
            Column(Modifier.weight(1f)) { if (p.text.isNotEmpty()) Words(p.text, color = Color.White, lines = 5, size = 16.5.sp); Small(if (p.by == s.uid) (if (p.drawn) "Drawn by you" else "Added by you") else (if (p.drawn) "Drawn by ${s.other}" else "Added by ${s.other}"), color = Color(0xFFB7B0BE)) }
            val mine = s.uid in p.love
            // A heart in the color of whoever loves it.
            Row(verticalAlignment = Alignment.CenterVertically) { if (p.love.any { it != s.uid }) Icon(Icons.Rounded.Favorite, "${s.other} loves it", Modifier.size(24.dp), skin.them); Tap(if (mine) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, if (mine) "You love it" else "Love it", tint = if (mine) skin.me else Color.White, size = 28.dp) { Us.lovePic(p); if (!mine) buzz(c) } }
        }
    }
}
@Composable private fun Zoom(p: Pic, here: Boolean, told: (Boolean) -> Unit) {
    var k by remember { mutableFloatStateOf(1f) }
    var off by remember { mutableStateOf(Offset.Zero) }
    val shown by animateFloatAsState(k, spring(0.8f, 500f), label = "zoom")
    LaunchedEffect(here) { if (!here) { k = 1f; off = Offset.Zero } }
    LaunchedEffect(k > 1f, here) { if (here) told(k > 1f) }
    Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures(onDoubleTap = { if (k > 1f) { k = 1f; off = Offset.Zero } else { k = 2.4f; off = Offset(size.width / 2f - it.x, size.height / 2f - it.y) * 1.4f } }) }
        .pointerInput(Unit) {
            // Two fingers pinch; one finger moves it only while it's big, so swiping goes on working.
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                do {
                    val e = awaitPointerEvent()
                    if (e.changes.size > 1 || k > 1f) {
                        k = (k * e.calculateZoom()).coerceIn(1f, 5f)
                        val most = Offset(size.width.toFloat(), size.height.toFloat()) * ((k - 1) / 2)
                        off = (off + e.calculatePan()).let { Offset(it.x.coerceIn(-most.x, most.x), it.y.coerceIn(-most.y, most.y)) }
                        e.changes.forEach { it.consume() }
                    }
                } while (e.changes.any { it.pressed })
            }
        }, Alignment.Center) {
        Box(Modifier.fillMaxWidth().aspectRatio(p.ratio, false).graphicsLayer { scaleX = shown; scaleY = shown; translationX = off.x; translationY = off.y }) { Picture(p, Modifier.fillMaxSize(), true, ContentScale.Fit) }
    }
}

@Composable private fun EditPic(p: Pic) {
    var text by remember { mutableStateOf(p.text) }
    var day by remember { mutableStateOf(p.day) }
    var pick by remember { mutableStateOf(false) }
    Column(Modifier.padding(20.dp, 4.dp, 20.dp, 28.dp), Arrangement.spacedBy(14.dp)) {
        Labeled("A few words") { Field(text, { text = it.take(500) }, lines = 2) }
        Labeled("The day") { Button(long(day), Modifier.fillMaxWidth(), false, Icons.Rounded.CalendarMonth) { pick = true } }
        Button("Save", Modifier.fillMaxWidth()) { Us.editPic(p, text, day); Nav.sheet = null }
    }
    if (pick) PickDay(day, { it <= today() }, { pick = false }) { day = it }
}

/* ---------------- adding ---------------- */

@Composable fun AddView(v: View.Add) {
    var got by remember { mutableStateOf<List<Pics.Ready>?>(null) }
    var bad by remember { mutableIntStateOf(0) }
    LaunchedEffect(v) { val l = ArrayList<Pics.Ready>(); v.uris.forEach { u -> val r = Pics.open(u); if (r != null) l += r else bad++ }; got = l }
    var text by remember { mutableStateOf("") }
    var day by remember { mutableStateOf<String?>(null) }
    var pick by remember { mutableStateOf(false) }
    val l = got
    Column(Modifier.fillMaxSize().imePadding()) {
        Top(if (v.uris.size > 1) "${v.uris.size} photos" else "New photo")
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp, 4.dp), Arrangement.spacedBy(16.dp)) {
            if (l == null) Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(26.dp)).background(skin.card), Alignment.Center) { Words("Getting them ready…", color = skin.soft) }
            else if (l.isEmpty()) Nothing("T_T", "That didn't open", "Try another photo.")
            else LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { items(l.size) { i -> val b = remember(l[i]) { android.graphics.BitmapFactory.decodeByteArray(l[i].big, 0, l[i].big.size, android.graphics.BitmapFactory.Options().apply { inSampleSize = 2 }) }; val h = if (l.size == 1) 330.dp else 220.dp; if (b != null) Image(b.asImageBitmap(), null, Modifier.height(h).aspectRatio(l[i].ratio.coerceIn(0.5f, 1.6f)).clip(RoundedCornerShape(24.dp)), contentScale = ContentScale.Crop) } }
            if (bad > 0 && !l.isNullOrEmpty()) Small("$bad of them couldn't be opened.")
            Labeled("A few words") { Field(text, { text = it.take(500) }, hint = "Where was this? What happened?", lines = 2) }
            Labeled("The day") { Button(day?.let(::long) ?: if ((l?.size ?: 0) > 1) "The day each was taken" else long(l?.firstOrNull()?.day ?: today()), Modifier.fillMaxWidth(), false, Icons.Rounded.CalendarMonth) { pick = true } }
        }
        Button("Add to our memories", Modifier.fillMaxWidth().padding(16.dp), on = !l.isNullOrEmpty()) { l!!.forEach { Us.addPic(it, text, day ?: it.day ?: today(), false) }; Us.toldPics(l.size, false, text); Nav.back(); Nav.go(View.Memories) }
    }
    if (pick) PickDay(day ?: l?.firstOrNull()?.day ?: today(), { it <= today() }, { pick = false }) { day = it }
}

/* ---------------- drawing ---------------- */

private class Line(val color: Color, val width: Float, val points: MutableList<Offset> = mutableStateListOf())
/** (Points go from 0 to 1, so it looks the same at any size.) */
private fun DrawScopeLine(d: androidx.compose.ui.graphics.drawscope.DrawScope, l: Line) = with(d) {
    val k = size.width
    if (l.points.size == 1) { drawCircle(l.color, l.width * k / 2, l.points[0] * k); return@with }
    val p = Path()
    l.points.forEachIndexed { i, o -> if (i == 0) p.moveTo(o.x * k, o.y * k) else { val a = l.points[i - 1]; p.quadraticTo(a.x * k, a.y * k, (a.x + o.x) / 2 * k, (a.y + o.y) / 2 * k) } }
    l.points.lastOrNull()?.let { p.lineTo(it.x * k, it.y * k) }
    drawPath(p, l.color, style = Stroke(l.width * k, cap = StrokeCap.Round, join = StrokeJoin.Round))
}
@Composable fun DrawView(s: State) {
    val lines = remember { mutableStateListOf<Line>() }
    val k = skin
    val papers = listOf(Color.White, Color(0xFF17131C), k.them)
    var paper by remember { mutableStateOf(papers[0]) }
    val pens = listOf(k.me, k.them, k.mix, Color(0xFF1D1420), Color.White)
    var pen by remember { mutableStateOf(pens[0]) }
    var width by remember { mutableFloatStateOf(0.022f) }
    var text by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val density = androidx.compose.ui.platform.LocalDensity.current
    var busy by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().imePadding()) {
        Top("Draw for ${s.other}") { Tap(Icons.AutoMirrored.Rounded.Undo, "Undo", tint = if (lines.isEmpty()) k.soft.copy(alpha = 0.4f) else k.ink) { lines.removeLastOrNull1() }; Tap(Icons.Rounded.DeleteOutline, "Start again", tint = if (lines.isEmpty()) k.soft.copy(alpha = 0.4f) else k.ink) { lines.clear() } }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp, 4.dp), Arrangement.spacedBy(16.dp)) {
            Canvas(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(28.dp)).background(paper).border(1.dp, k.line, RoundedCornerShape(28.dp)).semantics { contentDescription = "Drawing paper" }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val f = awaitFirstDown(); f.consume()
                        val l = Line(pen, width).also { it.points += f.position / size.width.toFloat(); lines += it }
                        do { val e = awaitPointerEvent(); e.changes.firstOrNull { it.id == f.id }?.let { x -> if (x.pressed) l.points += x.position / size.width.toFloat(); x.consume() } } while (e.changes.any { it.pressed })
                    }
                }) { lines.forEach { DrawScopeLine(this, it) } }
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                pens.forEachIndexed { i, x -> Blob1(x, pen == x, listOf("Your color", "Their color", "Both colors", "Black", "White")[i], CircleShape) { pen = x } }
            }
            // Square is paper, round is a pen.
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                papers.forEachIndexed { i, x -> Blob1(x, paper == x, listOf("White paper", "Night paper", "Paper in their color")[i], RoundedCornerShape(13.dp)) { paper = x } }
                Box(Modifier.size(1.dp, 30.dp).background(k.line))
                listOf(0.01f, 0.022f, 0.05f).forEachIndexed { i, w -> Box(Modifier.size(44.dp).clip(CircleShape).background(if (width == w) k.ink.copy(alpha = 0.12f) else Color.Transparent).clickable(role = Role.RadioButton) { width = w }.semantics { contentDescription = listOf("Thin", "Middle", "Thick")[i]; selected = width == w }, Alignment.Center) { Box(Modifier.size(listOf(6, 12, 21)[i].dp).clip(CircleShape).background(k.ink)) } }
            }
            Field(text, { text = it.take(200) }, hint = "A few words with it (if you like)")
        }
        Button(if (busy) "Sending…" else "Send to ${s.other}", Modifier.fillMaxWidth().padding(16.dp), icon = Icons.AutoMirrored.Rounded.Send, on = lines.isNotEmpty() && !busy) {
            busy = true
            scope.launch {
                val side = 1080
                val b = ImageBitmap(side, side)
                androidx.compose.ui.graphics.drawscope.CanvasDrawScope().draw(density, androidx.compose.ui.unit.LayoutDirection.Ltr, androidx.compose.ui.graphics.Canvas(b), Size(side.toFloat(), side.toFloat())) { drawRect(paper); lines.forEach { DrawScopeLine(this, it) } }
                val r = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { Pics.ready(b.asAndroidBitmap()) }
                Us.addPic(r, text, today(), true); Us.toldPics(1, true, text); say("Sent. It's on its way to ${s.other}."); Nav.back()
            }
        }
    }
}
private fun <T> MutableList<T>.removeLastOrNull1() { if (isNotEmpty()) removeAt(lastIndex) }
@Composable private fun Blob1(c: Color, on: Boolean, name: String, shape: Shape, f: () -> Unit) = Box(Modifier.size(44.dp).clip(shape).border(2.5.dp, if (on) skin.ink else Color.Transparent, shape).clickable(role = Role.RadioButton, onClick = f).semantics { contentDescription = name; selected = on }.padding(6.dp).clip(if (shape == CircleShape) shape else RoundedCornerShape(8.dp)).background(c).border(1.dp, skin.line, if (shape == CircleShape) shape else RoundedCornerShape(8.dp)))
