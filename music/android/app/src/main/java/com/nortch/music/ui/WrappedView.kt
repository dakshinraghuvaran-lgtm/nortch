package com.nortch.music.ui

import androidx.compose.foundation.layout.fillMaxHeight
import com.nortch.music.cloud.Gift
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.core.content.res.ResourcesCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nortch.music.R
import com.nortch.music.app
import com.nortch.music.cloud.Cloud
import com.nortch.music.cloud.Files
import com.nortch.music.cloud.Member
import com.nortch.music.cloud.Song
import com.nortch.music.play.Deck
import com.nortch.music.words.About
import com.nortch.music.words.Play
import com.nortch.music.words.Share
import com.nortch.music.words.Top
import com.nortch.music.words.Year
import com.nortch.music.words.compare
import com.nortch.music.words.many
import com.nortch.music.words.minutes
import com.nortch.music.words.mood
import com.nortch.music.words.yearOf
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun day(ms: Long, utc: Boolean) = SimpleDateFormat("d MMMM", Locale.ENGLISH).apply { if (utc) timeZone = TimeZone.getTimeZone("UTC") }.format(Date(ms))
private fun hour(h: Int) = "${if (h % 12 == 0) 12 else h % 12} ${if (h < 12) "am" else "pm"}"

private class PageOf(val color: Color, val body: @Composable () -> Unit)

@Composable fun Wrapped(year: Int) {
    val c = Here
    val plays by produceState<List<Play>?>(null, year) { value = runCatching { Cloud.playsOf(year) }.getOrDefault(emptyList()) }
    val friends by produceState<List<Pair<Member, Share>>>(emptyList(), year) { value = runCatching { Cloud.friendYears(year) }.getOrDefault(emptyList()) }
    val y by produceState<Year?>(null, plays, c.song) { val p = plays; if (p != null) value = withContext(Dispatchers.Default) { yearOf(p, year) { id -> c.song[id]?.let { About(it.artist, it.album, it.ms, it.genre, it.year) } } } }
    LaunchedEffect(y?.ms) { y?.let { if (it.ms > 0) Cloud.shareYear(year, it.share) } }
    val now = y
    if (now == null) return Box(Modifier.fillMaxSize(), Alignment.Center) { Title("Adding up your year…", size = 21.sp) }
    // (The year before, when there was music in it.)
    val before = plays.orEmpty().any { it.at < java.util.GregorianCalendar(year, 0, 1).timeInMillis }
    if (now.plays == 0) return Box(Modifier.fillMaxSize(), Alignment.Center) { Empty("Your $year starts now", "Play some music and this fills up: your top songs, your singers, the hours you listen.") { Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Pill("Open the library", main = true) { Nav.go(View.Library) }; if (before) Pill("${year - 1}") { Nav.go(View.Wrapped(year - 1)) } } } }
    val name = c.me?.name.orEmpty()
    val pages = remember(now, friends, c.song, c.gift, c.gifts) { pages(now, c.song, name, friends, year, c.gift, c.gifts) }
    val at = rememberPagerState { pages.size }
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(bottom = 146.dp)) {
        Row(Modifier.fillMaxWidth().padding(24.dp, 14.dp, 24.dp, 10.dp), Arrangement.spacedBy(4.dp)) { repeat(pages.size) { i -> Box(Modifier.weight(1f).height(4.dp).clip(CircleShape).background(if (i <= at.currentPage) Paper else Color(0x26FFFFFF))) } }
        HorizontalPager(at, Modifier.weight(1f), PaddingValues(horizontal = 16.dp), pageSpacing = 10.dp) { i ->
            val p = pages[i]
            Box(Modifier.fillMaxSize().clip(RoundedCornerShape(30.dp)).background(Brush.linearGradient(listOf(p.color, p.color.copy(alpha = 0.45f).compositeOver(Ink), Ink))).padding(26.dp), Alignment.Center) { if (at.settledPage == i || at.currentPage == i) Rise { p.body() } }
        }
        Row(Modifier.fillMaxWidth().padding(20.dp, 10.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) { Small(if (year == Clock.year) "$year so far" else "$year"); if (before && year == Clock.year) Pill("${year - 1}") { Nav.go(View.Wrapped(year - 1)) } }
            if (at.currentPage < pages.lastIndex) Pill("Next", main = true) { scope.launch { at.animateScrollToPage(at.currentPage + 1) } }
            else Pill("Share", main = true, icon = Icons.Rounded.Share) { scope.launch { share(ctx, now, c.song, name, year) } }
        }
    }
}

@Composable private fun Rise(content: @Composable () -> Unit) {
    val a = remember { Animatable(0f) }
    LaunchedEffect(Unit) { a.animateTo(1f, tween(620, easing = FastOutSlowInEasing)) }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).graphicsLayer { alpha = a.value; translationY = (1 - a.value) * 60 }, Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) { content() }
}
@Composable private fun Say(text: String, size: Int = 18) = Text(text, color = Paper, fontFamily = Body, fontSize = size.sp, lineHeight = (size * 1.35).sp, textAlign = TextAlign.Center)
@Composable private fun Huge(text: String) = Text(text, color = Paper, fontFamily = Head, fontWeight = FontWeight.Bold, fontSize = (if (text.length > 6) 66 else 88).sp, letterSpacing = (-3).sp, maxLines = 1)
@Composable private fun Big(text: String) = Text(text, color = Paper, fontFamily = Head, fontWeight = FontWeight.Bold, fontSize = 34.sp, lineHeight = 38.sp, textAlign = TextAlign.Center, maxLines = 3)
private val MONTHS = listOf("January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December")
private val Pale = Color(0xBFFFFFFF)

private fun pages(y: Year, song: Map<String, Song>, name: String, friends: List<Pair<Member, Share>>, year: Int, gift: Gift?, gifts: Map<String, Gift>): List<PageOf> = buildList {
    val best = y.topSongs.firstOrNull()?.let { t -> song[t.key]?.let { it to t } }
    add(PageOf(OWN) { Face("cool", size = 38.sp, color = Color.White); Say("$name, in $year you listened for"); Huge(minutes(y.ms)); Say("minutes. " + if (y.ms > 86_400_000) "That's ${"%.1f".format(Locale.US, y.ms / 86_400_000.0)} whole days of music." else "On ${many(y.days, "day")}, to ${many(y.songs, "different song")}.") })
    y.first?.let { f -> song[f.song]?.let { s -> add(PageOf(Color(0xFF7DB4FF)) { Say("It started on ${day(f.at, false)} with"); Cover(s.cover, Modifier.size(190.dp), true, RoundedCornerShape(24.dp)); Big(s.title); Say(s.artist) }) } }
    y.topArtists.firstOrNull()?.let { a ->
        add(PageOf(Color(0xFFFFC15E)) {
            Say("The voice of your year"); Cover(song[a.song]?.cover, Modifier.size(150.dp), true, CircleShape); Big(a.key); Say("${minutes(a.ms)} minutes, ${many(a.songs, "song")}", 16)
            Column(Modifier.fillMaxWidth()) { y.topArtists.drop(1).take(4).forEachIndexed { i, x -> Rank(i + 2, x.key, "${minutes(x.ms)} min") } }
        })
    }
    if (best != null) add(PageOf(Color(best.first.color)) { Say("The song you couldn't stop playing"); Cover(best.first.cover, Modifier.size(200.dp), true, RoundedCornerShape(24.dp)); Big(best.first.title); Say("${best.first.artist}, played ${many(best.second.plays, "time")}", 16) })
    if (y.topSongs.size > 2) add(PageOf(Mint) {
        Big("Your top songs")
        Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) { y.topSongs.take(5).forEachIndexed { i, x -> val s = song[x.key]; Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) { Title("${i + 1}", Modifier.width(22.dp), 20.sp); Cover(s?.cover, Modifier.size(48.dp)); Column(Modifier.weight(1f)) { Name(s?.title.orEmpty()); Small(s?.artist.orEmpty(), color = Pale) }; Small("${x.plays}×", color = Pale) } } }
        Pill("Play them") { Deck.play(y.topSongs.mapNotNull { song[it.key] }, null, "Top songs of $year") }
    })
    if (y.genres.size > 1) add(PageOf(Color(0xFF4FB3D9)) {
        Say("You went everywhere"); Big("Your top " + (if (y.genres.size == 5) "five " else "") + "genres")
        Column(Modifier.fillMaxWidth().padding(top = 8.dp), Arrangement.spacedBy(10.dp)) { y.genres.forEach { (g, ms) -> Box(Modifier.fillMaxWidth().height(46.dp)) { Box(Modifier.fillMaxWidth((ms / y.genres[0].second.toFloat()).coerceIn(0.12f, 1f)).fillMaxHeight().clip(RoundedCornerShape(14.dp)).background(Color(0x40FFFFFF))); Row(Modifier.fillMaxSize().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) { Name(g, Modifier.weight(1f), size = 17.sp); Small("${minutes(ms)} min", color = Pale) } } } }
    })
    if (y.age > 0) add(PageOf(Color(0xFFE8B04A)) { Say("Your listening age is"); Huge("${y.age}"); Say((if (y.age < 25) "You live in the newest songs." else if (y.age < 40) "Your songs are from when people your listening age were 20." else "An old soul with good taste.") + " Half of what you played is from ${year - y.age + 20} or before.") })
    if (y.chapters.count { it != null } > 1) add(PageOf(Color(0xFFC98B6B)) {
        Say("Your year, as a book"); Big("The chapters")
        // (Two columns, so the whole year fits on a small phone too.)
        val told = y.chapters.withIndex().filter { it.value != null }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp)) {
            told.chunked(if (told.size > 6) (told.size + 1) / 2 else 6).forEach { part ->
                Column(Modifier.weight(1f), Arrangement.spacedBy(9.dp)) { part.forEach { (m, id) -> Row(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
                    Cover(song[id]?.cover, Modifier.size(38.dp), shape = RoundedCornerShape(8.dp))
                    Column(Modifier.weight(1f)) { Small(MONTHS[m], color = Pale, size = 11.5.sp); Name(song[id]?.title ?: "A removed song", size = 14.sp) }
                } } }
            }
        }
    })
    add(PageOf(Color(0xFFA78BFA)) {
        val peak = y.hours.indices.maxByOrNull { y.hours[it] } ?: 0
        Say("You're a"); Big(mood(y.hours))
        Canvas(Modifier.fillMaxWidth().height(150.dp)) { val w = size.width / 24; y.hours.forEachIndexed { h, v -> val high = (v / y.hours[peak].coerceAtLeast(1).toFloat()).coerceAtLeast(0.03f) * size.height; drawRoundRect(if (h == peak) Color.White else Color(0x59FFFFFF), Offset(h * w + w * 0.15f, size.height - high), Size(w * 0.7f, high), CornerRadius(w * 0.2f)) } }
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) { listOf("12 am", "6 am", "12 pm", "6 pm", "11 pm").forEach { Small(it, color = Pale, size = 12.sp) } }
        Say("Mostly around ${hour(peak)}." + if (y.streak.first > 2) " And ${y.streak.first} days in a row without missing one." else "", 16)
    })
    if (y.bigDay != null && y.days > 2) add(PageOf(Color(0xFFFF9D6C)) { Say("Your biggest day was"); Big(day(y.bigDay.first, true)); Say("${minutes(y.bigDay.second)} minutes of music" + (y.topAlbum?.let { ", and the album of your year is ${it.key}" } ?: "") + ".") })
    friends.forEach { (m, s) ->
        val (match, both) = compare(y.share, s)
        if (gift?.from == m.id || m.id in gifts) {
            add(PageOf(Color(0xFFFF7FA8)) { Face("love", size = 32.sp, color = Color.White); Say("Our $year"); Big("You and ${gifts[m.id]?.nick?.ifEmpty { null } ?: m.name}"); song[both]?.let { b -> Cover(b.cover, Modifier.size(132.dp), true, RoundedCornerShape(24.dp)); Say("The song you both kept playing: ${b.title}", 16) }; Say("${minutes(y.ms + s.ms)} minutes of music between the two of you, $match% the same taste.", 16) })
            return@forEach
        }
        add(PageOf(Color(0xFF5FD0D6)) { Say("You and ${m.name}"); Huge("$match%"); Say("the same taste."); song[both]?.let { b -> Cover(b.cover, Modifier.size(120.dp), true, RoundedCornerShape(20.dp)); Say("You both played ${b.title}.", 16) }; Small("${m.name}: ${minutes(s.ms)} minutes. You: ${minutes(y.ms)}.", color = Pale) })
    }
    add(PageOf(OWN) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) { Mark(46.dp); Title("$year", size = 26.sp) }
        best?.let { Cover(it.first.cover, Modifier.size(120.dp), true, RoundedCornerShape(20.dp)) }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp)) {
            Column(Modifier.weight(1f)) { Small("Top singers", color = Pale); y.topArtists.take(5).forEachIndexed { i, x -> Short(i + 1, x.key) } }
            Column(Modifier.weight(1f)) { Small("Top songs", color = Pale); y.topSongs.take(5).forEachIndexed { i, x: Top -> Short(i + 1, song[x.key]?.title.orEmpty()) } }
        }
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) { Column { Small("Minutes", color = Pale); Title(minutes(y.ms), size = 28.sp) }; Column(horizontalAlignment = Alignment.End) { Small("You are a", color = Pale); Title(mood(y.hours), size = 22.sp) } }
    })
}
@Composable private fun Rank(n: Int, text: String, end: String) = Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Title("$n", Modifier.width(22.dp), 17.sp, color = Pale); Name(text, Modifier.weight(1f)); Small(end, color = Pale) }

@Composable private fun Short(n: Int, text: String) = Row(Modifier.padding(vertical = 4.dp), Arrangement.spacedBy(7.dp), Alignment.CenterVertically) { Title("$n", Modifier.width(13.dp), 15.sp, color = Pale); Name(text, size = 14.sp) }

/** The last card as a picture to share. */
private suspend fun share(ctx: android.content.Context, y: Year, song: Map<String, Song>, name: String, year: Int) {
    val f = withContext(Dispatchers.IO) {
        val pic = Bitmap.createBitmap(1080, 1920, Bitmap.Config.ARGB_8888)
        val g = android.graphics.Canvas(pic)
        g.drawColor(0xFF0E0D12.toInt())
        g.drawPaint(Paint().apply { shader = LinearGradient(0f, 0f, 700f, 1300f, 0xAAFF7A59.toInt(), 0x00FF7A59, Shader.TileMode.CLAMP) })
        val head = ResourcesCompat.getFont(app, R.font.bricolage_700)
        val body = ResourcesCompat.getFont(app, R.font.figtree_600)
        fun say(t: String, x: Float, at: Float, size: Float, face: Typeface?, color: Int = 0xFFF3F0EA.toInt()) { val p = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = face; textSize = size; this.color = color }; g.drawText(TextUtils.ellipsize(t, p, 1000 - x, TextUtils.TruncateAt.END).toString(), x, at, p) }
        val pale = 0xFFB9B3C0.toInt()
        val hot = 0xFFFF7A59.toInt()
        say("$name's $year", 80f, 170f, 72f, head)
        y.topSongs.firstOrNull()?.let { song[it.key]?.cover }?.let { runCatching { Files.coverBitmap(it) }.getOrNull() }?.let { b ->
            g.save(); g.clipPath(android.graphics.Path().apply { addRoundRect(RectF(80f, 240f, 640f, 800f), 40f, 40f, android.graphics.Path.Direction.CW) }); g.drawBitmap(b, null, RectF(80f, 240f, 640f, 800f), Paint(Paint.FILTER_BITMAP_FLAG)); g.restore()
        }
        say("Minutes", 690f, 330f, 36f, body, pale); say(minutes(y.ms), 690f, 420f, 80f, head)
        say("You are a", 690f, 560f, 36f, body, pale); say(mood(y.hours), 690f, 620f, 40f, head)
        say("Top singers", 80f, 920f, 36f, body, pale)
        y.topArtists.take(5).forEachIndexed { i, a -> say("${i + 1}", 80f, 1000f + i * 74, 44f, head, hot); say(a.key, 140f, 1000f + i * 74, 44f, body) }
        say("Top songs", 80f, 1420f, 36f, body, pale)
        y.topSongs.take(5).forEachIndexed { i, a -> say("${i + 1}", 80f, 1500f + i * 74, 44f, head, hot); say(song[a.key]?.title.orEmpty(), 140f, 1500f + i * 74, 44f, body) }
        File(app.cacheDir, "share").apply { mkdirs() }.let { File(it, "Toggle $year.png") }.also { o -> o.outputStream().use { pic.compress(Bitmap.CompressFormat.PNG, 100, it) } }
    }
    val u = FileProvider.getUriForFile(app, "com.nortch.music.share", f)
    ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).apply { clipData = android.content.ClipData.newRawUri(null, u) }, null))
}
