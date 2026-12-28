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

// Singing along with big letters, and lyrics as a picture to share.

@Composable fun Sing() {
    val s = nowSong()
    val w by Lyrics.state.collectAsStateWithLifecycle()
    val d by Deck.state.collectAsStateWithLifecycle()
    val mood by Prefs.mood.collectAsStateWithLifecycle()
    if (s == null) { LaunchedEffect(Unit) { Nav.sing = false }; return }
    LaunchedEffect(s.id) { Lyrics.show(s) }
    val view = androidx.compose.ui.platform.LocalView.current
    DisposableEffect(Unit) { view.keepScreenOn = true; onDispose { view.keepScreenOn = false } }
    androidx.activity.compose.BackHandler { Nav.sing = false }
    val lines = if (w.song == s.id) w.lines else emptyList()
    val at = position(60)
    val i by remember(lines) { derivedStateOf { lines.indexOfLast { it.t <= at.value + 250 } } }
    Box(Modifier.fillMaxSize().background(Color(0xFF07060A)).background(Brush.radialGradient(listOf(Color(s.color).copy(alpha = 0.75f), Color.Transparent), Offset(app.resources.displayMetrics.widthPixels / 2f, app.resources.displayMetrics.heightPixels * 1.02f), app.resources.displayMetrics.heightPixels * 0.62f)).clickable(null, null) {}) {
        Column(Modifier.fillMaxSize().systemBarsPadding()) {
            Row(Modifier.padding(20.dp, 8.dp, 8.dp, 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Name(s.title); Small(s.artist) }
                Tap(if (d.on) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (d.on) "Pause" else "Play", tint = Paper, size = 28.dp) { Deck.toggle() }
                Tap(Icons.Rounded.Close, "Close", tint = Paper) { Nav.sing = false }
            }
            Column(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 24.dp), Arrangement.spacedBy(26.dp, Alignment.CenterVertically)) {
                if (lines.isEmpty()) Title("This song has no moving lyrics. Paste them in the player first.", size = 24.sp, lines = 5, color = Soft)
                else {
                    val now = lines.getOrNull(i)
                    val next = lines.getOrNull(i + 1)
                    Title(lines.getOrNull(i - 1)?.text.orEmpty().ifEmpty { " " }, size = 21.sp, lines = 2, color = Color(0x4DFFFFFF))
                    // Until the first line, or through a long break.
                    if (next != null && now?.text.isNullOrEmpty()) { val left by remember(next) { derivedStateOf { ((next.t - at.value + 999) / 1000).coerceAtLeast(0) } }; Title(if (left > 3) "♪  $left" else "•  ".repeat(left.toInt().coerceAtLeast(1)), size = 46.sp, color = Hot) }
                    else if (now != null) Filling(now, next?.t ?: (now.t + 5000), at)
                    Title(next?.text.orEmpty().ifEmpty { " " }, Modifier.clickable(null, null) { next?.let { Deck.seek(it.t) } }, 23.sp, 3, Color(0x8CFFFFFF))
                }
            }
            Box(Modifier.fillMaxWidth().padding(20.dp), Alignment.Center) { Pill(if (mood == "sing") "The singer is quiet" else "Make the singer quiet", main = mood == "sing", icon = Icons.Rounded.MicExternalOn) { Deck.alone(); Prefs.mood(if (mood == "sing") "none" else "sing") } }
        }
    }
}
/** The line fills with color as it's sung: word by word when the words have times, else evenly. */
@OptIn(ExperimentalLayoutApi::class)
@Composable private fun Filling(l: com.nortch.app.lyrics.LLine, end: Long, at: State<Long>) = key(l) {
    val words = remember { l.text.trim().split(Regex("\\s+")) }
    val size = (if (l.text.length > 60) 32 else if (l.text.length > 34) 38 else 46).sp
    val style = androidx.compose.ui.text.TextStyle(fontFamily = Head, fontWeight = FontWeight.Bold, fontSize = size, lineHeight = size * 1.16)
    // When each word starts, and when the last one ends.
    val starts = remember {
        val len = minOf(end - l.t, 900L + l.text.length * 95)
        val total = l.text.length.coerceAtLeast(1)
        var from = 0
        if (l.ws.size == words.size) l.ws + minOf(end, l.ws.last() + 700) else words.map { x -> l.t + len * from / total.also { from += x.length + 1 } } + (l.t + len)
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy((size.value * 0.24f).dp)) {
            words.forEachIndexed { n, x ->
                Box {
                    Text(x, color = Color.White, style = style)
                    Text(x, Modifier.drawWithContent { val p = ((at.value + 120 - starts[n]) / (starts[n + 1] - starts[n]).coerceAtLeast(1).toFloat()).coerceIn(0f, 1f); if (p > 0) clipRect(right = this.size.width * p) { this@drawWithContent.drawContent() } }, Hot, style = style)
                }
            }
        }
        if (l.sub.isNotEmpty()) Small(l.sub, color = Color(0xB3FFFFFF), size = 18.sp, lines = 3)
    }
}

/* ---------------- a picture of the words ---------------- */

@Composable fun LyricsCard(s: Song, lines: List<String>, start: Int) {
    val all = remember { lines.map { it.trim() }.filter { it.isNotEmpty() } }
    if (all.isEmpty()) return
    val first = remember { lines.take(start + 1).count { it.isNotBlank() }.minus(1).coerceIn(0, all.lastIndex) }
    var pick by remember { mutableStateOf(first..first) }
    var look by remember { mutableStateOf("cover") }
    var pic by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(pick, look) { pic = withContext(Dispatchers.Default) { draw(s, all.slice(pick), look) } }
    Column(Modifier.padding(horizontal = 20.dp), Arrangement.spacedBy(10.dp)) {
        Box(Modifier.fillMaxWidth(), Alignment.Center) { pic?.let { Image(it.asImageBitmap(), all.slice(pick).joinToString(". "), Modifier.height(290.dp).aspectRatio(0.8f).clip(RoundedCornerShape(18.dp))) } ?: Box(Modifier.height(290.dp)) }
        Small("Pick a line. Tap the one after it to add it.")
        val list = rememberLazyListState((first - 1).coerceAtLeast(0))
        LazyColumn(Modifier.fillMaxWidth().height(170.dp), list) {
            itemsIndexed(all) { i, x -> val on = i in pick
                Name(x, Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(if (on) Hot.copy(alpha = 0.28f) else Color.Transparent).clickable {
                    // Up to six lines in a row.
                    pick = if (i == pick.first - 1 && pick.count() < 6) i..pick.last else if (i == pick.last + 1 && pick.count() < 6) pick.first..i else i..i
                }.padding(12.dp, 9.dp), if (on) Paper else Soft, lines = 2) }
        }
        Tabs(listOf("cover" to "The cover", "dark" to "Dark", "light" to "Light"), look) { look = it }
        Pill("Share", Modifier.fillMaxWidth(), true, Icons.Rounded.Share, pic != null) { pic?.let { p -> scope.launch { sendPicture(ctx, p, "${s.title} lyrics") } } }
    }
}
suspend fun sendPicture(ctx: android.content.Context, pic: android.graphics.Bitmap, name: String) {
    val f = withContext(Dispatchers.IO) { java.io.File(java.io.File(app.cacheDir, "share").apply { mkdirs() }, name.replace(Regex("[\\\\/:*?\"<>|]"), "").trim().take(60).ifEmpty { "Picture" } + ".png").also { o -> o.outputStream().use { pic.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) } } }
    val u = androidx.core.content.FileProvider.getUriForFile(app, "com.nortch.music.share", f)
    ctx.startActivity(android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_SEND).setType("image/png").putExtra(android.content.Intent.EXTRA_STREAM, u).addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION).apply { clipData = android.content.ClipData.newRawUri(null, u) }, null))
}
private suspend fun draw(s: Song, lines: List<String>, look: String): android.graphics.Bitmap {
    val w = 1080f
    val out = android.graphics.Bitmap.createBitmap(1080, 1350, android.graphics.Bitmap.Config.ARGB_8888)
    val g = android.graphics.Canvas(out)
    val soft = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)
    val ink = if (look == "light") 0xFF17151B.toInt() else -1
    val im = s.cover?.let { runCatching { Files.coverBitmap(it) }.getOrNull() }
    g.drawColor(if (look == "light") 0xFFF3F0EA.toInt() else if (look == "dark") 0xFF121017.toInt() else s.color or (255 shl 24))
    if (look == "cover") { if (im != null) g.drawBitmap(melt(im).asAndroidBitmap(), null, RectF2(-80f, -80f, 1240f, 1500f), soft); g.drawColor(0x66000000) }
    val head = androidx.core.content.res.ResourcesCompat.getFont(app, com.nortch.music.R.font.bricolage_700)
    val body = androidx.core.content.res.ResourcesCompat.getFont(app, com.nortch.music.R.font.figtree_500)
    fun pen(face: android.graphics.Typeface?, size: Float, a: Int = 255) = android.text.TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { typeface = face; textSize = size; color = ink; alpha = a }
    fun cut(t: String, x: Float, y: Float, p: android.text.TextPaint) = g.drawText(android.text.TextUtils.ellipsize(t, p, w - x - 80, android.text.TextUtils.TruncateAt.END).toString(), x, y, p)
    if (im != null) { g.save(); g.clipPath(android.graphics.Path().apply { addRoundRect(RectF2(80f, 80f, 230f, 230f), 24f, 24f, android.graphics.Path.Direction.CW) }); g.drawBitmap(im, null, RectF2(80f, 80f, 230f, 230f), soft); g.restore() }
    val x0 = if (im != null) 262f else 80f
    cut(s.title, x0, 146f, pen(head, 44f)); cut(s.artist, x0, 198f, pen(body, 34f, 184))
    // The words as big as they fit.
    var size = 92f
    var rows: List<android.text.StaticLayout>
    while (true) {
        val p = pen(head, size)
        @Suppress("DEPRECATION")
        rows = lines.map { android.text.StaticLayout(it, p, 920, android.text.Layout.Alignment.ALIGN_NORMAL, 1f, 0f, false) }
        if (size <= 34 || rows.sumOf { it.height } + (rows.size - 1) * size * 0.22 < 860) break
        size -= 4
    }
    val gap = size * 0.22f
    var y = 270 + (900 - rows.sumOf { it.height } - (rows.size - 1) * gap) / 2
    for (r in rows) { g.save(); g.translate(80f, y); r.draw(g); g.restore(); y += r.height + gap }
    cut("Nortch Music", 80f, 1274f, pen(body, 30f, 150))
    return out
}
private fun RectF2(l: Float, t: Float, r: Float, b: Float) = android.graphics.RectF(l, t, r, b)
