package com.nortch.app.ui.player

import android.Manifest
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.widget.VideoView
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPicture
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VideocamOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.nortch.app.data.Prefs
import com.nortch.app.lyrics.Lyrics
import com.nortch.app.media.Beat
import com.nortch.app.media.LocalPlayer
import com.nortch.app.media.MediaHub
import com.nortch.app.media.NowPlaying
import com.nortch.app.ui.theme.NortchTheme
import com.nortch.app.ui.widgets.Disc
import com.nortch.app.ui.widgets.KaraokeText
import com.nortch.app.ui.widgets.LibrarySheet
import com.nortch.app.ui.widgets.LibraryTab
import com.nortch.app.ui.widgets.rememberLine
import com.nortch.app.ui.widgets.rememberPosition
import com.nortch.app.util.Perms
import com.nortch.app.util.formatTime

/**
 * Now Playing, full screen (the phone's "Desktop mode"): the cover or the song's
 * video, cinematic or scrolling lyrics with karaoke, a visualizer, and every control.
 */
class PlayerActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        setContent { NortchTheme { PlayerScreen(onClose = { finish() }) } }
    }
}

@Composable
fun PlayerScreen(onClose: () -> Unit, startMode: String = "") {
    val ctx = LocalContext.current
    val np by MediaHub.now.collectAsState()
    val s by Prefs.settings.collectAsState()
    val n = np
    var library by remember { mutableStateOf(false) }
    if (n == null) {
        Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Nothing is playing", color = Color.White, fontSize = 18.sp)
                Spacer(Modifier.height(14.dp))
                Box(Modifier.clip(RoundedCornerShape(50)).background(Color.White).clickable { library = true }.padding(horizontal = 18.dp, vertical = 10.dp)) {
                    Text("Play your music", color = Color.Black, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        if (library) LibrarySheet(onClose = { library = false })
        return
    }
    val tint by animateColorAsState(Color(n.color), tween(900), label = "tint")
    val videoKey = "video:${n.key}"
    var video by remember(n.key) { mutableStateOf(Prefs.str(videoKey).takeIf { it.isNotEmpty() }) }
    val pickVideo = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            try {
                ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: Exception) {
            }
            Prefs.putStr(videoKey, uri.toString())
            video = uri.toString()
        }
    }
    val askMic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { Beat.restart(ctx) }
    val showViz = s.music.visualizer && Perms.mic(ctx)
    DisposableEffect(showViz, n.local) {
        if (showViz) Beat.acquire(ctx)
        onDispose { if (showViz) Beat.release() }
    }
    val pos = rememberPosition(n)
    // The lyrics: "" | "match" (tap the line being sung) | "tap" (time the words yourself)
    var mode by remember(n.key) { mutableStateOf(startMode) }
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        // Background: the song's video, or its cover blurred into colour.
        if (video != null) {
            AndroidView(factory = { c ->
                VideoView(c).apply {
                    setOnPreparedListener { mp ->
                        mp.isLooping = true
                        mp.setVolume(0f, 0f)
                        start()
                    }
                    setOnErrorListener { _, _, _ -> true }
                    setVideoURI(Uri.parse(video))
                }
            }, update = { v -> if (v.tag != video) { v.tag = video; v.setVideoURI(Uri.parse(video)) } }, modifier = Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0x55000000), Color(0x22000000), Color(0xCC000000)))))
        } else {
            Backdrop(n.art, tint)
        }
        val content: @Composable () -> Unit = {
            if (landscape) Row(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(24.dp)) {
                Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.Center) {
                    if (video == null) Disc(n.art, 220.dp, n.playing && s.music.vinyl, s.music.vinyl)
                    Spacer(Modifier.height(16.dp))
                    TitleBlock(n)
                    Spacer(Modifier.height(10.dp))
                    SeekBar(n, pos, tint)
                    Controls(n, s.music.shuffle, s.music.repeat)
                }
                Spacer(Modifier.width(28.dp))
                Box(Modifier.weight(1.3f).fillMaxHeight()) { LyricsArea(n, pos, s.music.lyricsStyle, mode) { mode = it } }
            } else Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 22.dp)) {
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.KeyboardArrowDown, "Close", tint = Color.White, modifier = Modifier.size(32.dp).clickable(onClick = onClose))
                    Spacer(Modifier.weight(1f))
                    Text(if (n.local) "Nortch Music" else appName(ctx, n.pkg), color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp)
                    Spacer(Modifier.weight(1f))
                    Icon(Icons.Rounded.OpenInNew, "Open app", tint = Color.White, modifier = Modifier.size(24.dp).clickable { MediaHub.openApp(ctx) })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (video == null) Disc(n.art, 96.dp, n.playing && s.music.vinyl, s.music.vinyl)
                    if (video == null) Spacer(Modifier.width(14.dp))
                    Box(Modifier.weight(1f)) { TitleBlock(n) }
                }
                Box(Modifier.weight(1f).fillMaxWidth().padding(vertical = 12.dp)) { LyricsArea(n, pos, s.music.lyricsStyle, mode) { mode = it } }
                if (showViz) Visualizer(tint)
                SeekBar(n, pos, tint)
                Controls(n, s.music.shuffle, s.music.repeat)
                Tools(n, video != null, onVideo = {
                    if (video != null) {
                        Prefs.putStr(videoKey, "")
                        video = null
                    } else pickVideo.launch(arrayOf("video/*"))
                }, onMic = { askMic.launch(Manifest.permission.RECORD_AUDIO) }, onLibrary = { library = true }, onMatch = { mode = if (mode == "match") "" else "match" })
                Spacer(Modifier.height(10.dp))
            }
        }
        content()
    }
    if (library) LibrarySheet(onClose = { library = false })
}

private fun appName(ctx: android.content.Context, pkg: String) = try {
    ctx.packageManager.getApplicationLabel(ctx.packageManager.getApplicationInfo(pkg, 0)).toString()
} catch (_: Exception) {
    ""
}

@Composable
private fun Backdrop(art: ImageBitmap?, tint: Color) {
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(lerp(tint, Color.Black, 0.35f), lerp(tint, Color.Black, 0.85f))))) {
        if (art != null) {
            Crossfade(art, animationSpec = tween(800), label = "bg") { a ->
                if (Build.VERSION.SDK_INT >= 31) Image(a, null, Modifier.fillMaxSize().blur(60.dp), contentScale = ContentScale.Crop, alpha = 0.55f)
                else Image(a, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alpha = 0.35f, filterQuality = FilterQuality.Low)
            }
        }
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0x33000000), Color(0x66000000), Color(0xDD000000)))))
    }
}

@Composable
private fun TitleBlock(n: NowPlaying) {
    val favs by LocalPlayer.favs.collectAsState()
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(n.title, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(n.artist, color = Color.White.copy(alpha = 0.7f), fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (n.local) {
            val on = n.songId in favs
            Icon(if (on) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, "Favourite", tint = if (on) Color(0xFFFF453A) else Color.White,
                modifier = Modifier.size(28.dp).clickable { LocalPlayer.toggleFav(n.songId) })
        }
    }
}

@Composable
private fun LyricsArea(n: NowPlaying, pos: Long, style: String, mode: String, onMode: (String) -> Unit) {
    val doc by Lyrics.current.collectAsState()
    val s by Prefs.settings.collectAsState()
    val offsets by Lyrics.offsets.collectAsState()
    val d = doc
    val shown = if (d != null && d.key == n.key) Lyrics.view(d, s.music.script) else null
    if (shown == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                when (d?.takeIf { it.key == n.key }?.status) {
                    "loading" -> "Finding lyrics…"
                    "instrumental" -> "♪ Instrumental ♪"
                    "off" -> "Lyrics are off in Settings"
                    else -> "No lyrics found for this song"
                }, color = Color.White.copy(alpha = 0.6f), fontSize = 16.sp,
            )
        }
        return
    }
    if (!shown.synced) {
        if (mode == "tap" && shown.rows.size > 1) {
            TapTimings(n, shown.rows) { onMode("") }
            return
        }
        Box(Modifier.fillMaxSize()) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 20.dp, bottom = 60.dp)) {
                item { Text(shown.plain, color = Color.White.copy(alpha = 0.85f), fontSize = 18.sp, lineHeight = 28.sp) }
            }
            // Nobody has timings for this song yet: make them once by tapping along.
            if (shown.rows.size > 1) Hint("Add timings", Modifier.align(Alignment.BottomEnd)) { onMode("tap") }
        }
        return
    }
    if (mode == "match") {
        MatchLine(n, shown, Lyrics.at(shown, pos, offsets[n.key] ?: 0L).index) { onMode("") }
        return
    }
    Box(Modifier.fillMaxSize()) {
        TimedLyrics(n, pos, style, shown, offsets[n.key] ?: 0L)
        // (Timings of another version of the song: they may need lining up.)
        if (shown.rough && n.key !in offsets) Hint("Early or late? Match", Modifier.align(Alignment.BottomEnd)) { onMode("match") }
    }
}

@Composable
private fun Hint(text: String, modifier: Modifier, onClick: () -> Unit) {
    Text(text, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
        modifier = modifier.clip(RoundedCornerShape(50)).background(Color(0xB3303034)).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 9.dp))
}

/** Lines the words up with the song: tap the line you hear. */
@Composable
private fun MatchLine(n: NowPlaying, shown: com.nortch.app.lyrics.Shown, index: Int, onDone: () -> Unit) {
    val list = rememberLazyListState((index - 2).coerceAtLeast(0))
    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Tap the line you hear now", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Hint("Cancel", Modifier, onDone)
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list, contentPadding = PaddingValues(vertical = 12.dp)) {
            items(shown.lines.size) { i ->
                val l = shown.lines[i]
                if (l.text.isNotEmpty()) Text(l.text, color = Color.White.copy(alpha = if (i == index) 1f else 0.7f), fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.fillMaxWidth().clickable {
                        Lyrics.match(n.key, l.t, n.position())
                        onDone()
                    }.padding(vertical = 9.dp))
            }
        }
    }
}

/** Time the words yourself: tap when each line starts. Kept for this song. */
@Composable
private fun TapTimings(n: NowPlaying, rows0: List<Pair<String, String>>, onDone: () -> Unit) {
    // (The words as they are now: they don't change while you're at it.)
    val rows = remember { rows0 }
    var times by remember { mutableStateOf(listOf<Long>()) }
    val i = times.size
    val now by androidx.compose.runtime.rememberUpdatedState(n)
    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                Text("Tap when each line starts", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Text(if (n.playing) "$i of ${rows.size} lines" else "Play the song first", color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp)
            }
            if (i == 0) Hint("From the start", Modifier) { MediaHub.seek(0) }
            else Hint("Undo", Modifier) {
                times = times.dropLast(1)
                MediaHub.seek(((times.lastOrNull() ?: 0L) - 1500).coerceAtLeast(0))
            }
            Hint("Cancel", Modifier, onDone)
        }
        Spacer(Modifier.height(12.dp))
        Column(
            Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Color(0x26FFFFFF))
                // (The moment the finger lands, not when it lifts.)
                .pointerInput(Unit) {
                    detectTapGestures(onPress = {
                        if (now.playing && times.size < rows.size) {
                            times = times + maxOf(now.position(), (times.lastOrNull() ?: -10L) + 10)
                            if (times.size == rows.size) {
                                Lyrics.useTimings(now.key, rows, times)
                                onDone()
                            }
                        }
                    })
                }.padding(20.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(rows.getOrNull(i - 1)?.second.orEmpty(), color = Color.White.copy(alpha = 0.45f), fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(rows.getOrNull(i)?.second.orEmpty(), color = Color.White, fontSize = 26.sp, lineHeight = 33.sp, fontWeight = FontWeight.Bold, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(vertical = 12.dp))
            Text(rows.getOrNull(i + 1)?.second.orEmpty(), color = Color.White.copy(alpha = 0.45f), fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun TimedLyrics(n: NowPlaying, pos: Long, style: String, shown: com.nortch.app.lyrics.Shown, offset: Long) {
    val st = Lyrics.at(shown, pos, offset)
    if (style == "scroll") {
        val list = rememberLazyListState()
        LaunchedEffect(st.index) { if (st.index >= 0) list.animateScrollToItem((st.index - 2).coerceAtLeast(0)) }
        LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(vertical = 40.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            items(shown.lines.size) { i ->
                val l = shown.lines[i]
                val active = i == st.index
                val a by animateFloatAsState(if (active) 1f else if (i < st.index) 0.35f else 0.5f, tween(300), label = "a")
                Column(Modifier.fillMaxWidth().clickable { MediaHub.seek((l.t - 250 - offset).coerceAtLeast(0)) }) {
                    if (active) KaraokeText(l.text.ifEmpty { "♪" }, st.progress, 26.sp, maxLines = 4)
                    else Text(l.text.ifEmpty { "♪" }, color = Color.White.copy(alpha = a), fontSize = 22.sp, fontWeight = FontWeight.Bold, lineHeight = 28.sp)
                    if (l.sub.isNotEmpty()) Text(l.sub, color = Color.White.copy(alpha = a * 0.7f), fontSize = 15.sp)
                }
            }
        }
        return
    }
    // Cinematic: the line being sung, big, with the one before and after.
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
        val prev = shown.lines.getOrNull(st.index - 1)?.text.orEmpty()
        Text(prev, color = Color.White.copy(alpha = 0.3f), fontSize = 18.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(bottom = 14.dp))
        if (st.gap != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                repeat(3) { k ->
                    val on = st.gap > (k + 1) / 3.5f
                    Box(Modifier.size(14.dp).clip(CircleShape).background(Color.White.copy(alpha = if (on) 0.95f else 0.3f)))
                }
            }
        } else AnimatedContent(st.index, transitionSpec = { (slideInVertically(tween(380)) { it / 3 } + fadeIn(tween(380))) togetherWith (slideOutVertically(tween(300)) { -it / 3 } + fadeOut(tween(220))) }, label = "cin") { idx ->
            val l = shown.lines.getOrNull(idx)
            Column {
                KaraokeText(l?.text?.ifEmpty { "♪" } ?: "", if (idx == st.index) st.progress else 1f, 32.sp, maxLines = 4)
                if (!l?.sub.isNullOrEmpty()) Text(l!!.sub, color = Color.White.copy(alpha = 0.7f), fontSize = 17.sp, modifier = Modifier.padding(top = 6.dp))
            }
        }
        Text(st.next, color = Color.White.copy(alpha = 0.45f), fontSize = 20.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 18.dp))
    }
}

@Composable
private fun Visualizer(tint: Color) {
    val bands by Beat.bands.collectAsState()
    Canvas(Modifier.fillMaxWidth().height(48.dp).padding(bottom = 6.dp)) {
        val n = bands.size
        val gap = 4f
        val bw = (size.width - gap * (n - 1)) / n
        bands.forEachIndexed { i, v ->
            val h = size.height * v.coerceIn(0.04f, 1f)
            drawRoundRect(
                Brush.verticalGradient(listOf(Color.White, tint), startY = size.height - h, endY = size.height),
                topLeft = androidx.compose.ui.geometry.Offset(i * (bw + gap), size.height - h),
                size = androidx.compose.ui.geometry.Size(bw, h),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(bw / 2),
            )
        }
    }
}

@Composable
private fun SeekBar(n: NowPlaying, pos: Long, tint: Color) {
    if (n.durationMs <= 0) return
    var drag by remember { mutableStateOf<Float?>(null) }
    val shownPos = drag?.let { (it * n.durationMs).toLong() } ?: pos
    Column(Modifier.fillMaxWidth().padding(top = 6.dp)) {
        BoxWithConstraints(
            Modifier.fillMaxWidth().height(24.dp)
                .pointerInput(n.durationMs) { detectTapGestures { o -> MediaHub.seek((o.x / size.width * n.durationMs).toLong()) } }
                .pointerInput(n.durationMs) {
                    detectHorizontalDragGestures(
                        onDragStart = { o -> drag = (o.x / size.width).coerceIn(0f, 1f) },
                        onDragEnd = {
                            drag?.let { MediaHub.seek((it * n.durationMs).toLong()) }
                            drag = null
                        },
                        onDragCancel = { drag = null },
                    ) { change, _ -> drag = (change.position.x / size.width).coerceIn(0f, 1f) }
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            val f = (shownPos / n.durationMs.toFloat()).coerceIn(0f, 1f)
            Box(Modifier.fillMaxWidth().height(if (drag != null) 8.dp else 5.dp).clip(RoundedCornerShape(4.dp)).background(Color(0x33FFFFFF))) {
                Box(Modifier.fillMaxWidth(f).fillMaxHeight().background(Brush.horizontalGradient(listOf(Color.White, lerp(tint, Color.White, 0.4f)))))
            }
        }
        Row {
            Text(formatTime(shownPos), color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp, modifier = Modifier.weight(1f))
            Text("-" + formatTime(n.durationMs - shownPos), color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp)
        }
    }
}

@Composable
private fun Controls(n: NowPlaying, shuffle: Boolean, repeat: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
        if (n.local) Icon(Icons.Rounded.Shuffle, "Shuffle", tint = if (shuffle) Color.White else Color.White.copy(alpha = 0.4f),
            modifier = Modifier.size(24.dp).clickable { Prefs.update { it.copy(music = it.music.copy(shuffle = !shuffle)) } })
        Icon(Icons.Rounded.SkipPrevious, "Previous", tint = Color.White, modifier = Modifier.size(44.dp).clickable { MediaHub.previous() })
        Box(Modifier.size(72.dp).clip(CircleShape).background(Color.White).clickable { MediaHub.toggle() }, contentAlignment = Alignment.Center) {
            Icon(if (n.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (n.playing) "Pause" else "Play", tint = Color.Black, modifier = Modifier.size(40.dp))
        }
        Icon(Icons.Rounded.SkipNext, "Next", tint = Color.White, modifier = Modifier.size(44.dp).clickable { MediaHub.next() })
        if (n.local) Icon(if (repeat == "one") Icons.Rounded.RepeatOne else Icons.Rounded.Repeat, "Repeat", tint = if (repeat != "off") Color.White else Color.White.copy(alpha = 0.4f),
            modifier = Modifier.size(24.dp).clickable {
                val next = when (repeat) {
                    "off" -> "all"
                    "all" -> "one"
                    else -> "off"
                }
                Prefs.update { it.copy(music = it.music.copy(repeat = next)) }
            })
    }
}

@Composable
private fun Tools(n: NowPlaying, hasVideo: Boolean, onVideo: () -> Unit, onMic: () -> Unit, onLibrary: () -> Unit, onMatch: () -> Unit) {
    val ctx = LocalContext.current
    val s by Prefs.settings.collectAsState()
    val offsets by Lyrics.offsets.collectAsState()
    val offset = offsets[n.key] ?: 0L
    var letters by remember { mutableStateOf(false) }
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 4.dp)) {
        item { Tool(Icons.Rounded.QueueMusic, "Up next") { LibraryTab.value = 3; onLibrary() } }
        item { Tool(Icons.Rounded.Equalizer, "Sound") { LibraryTab.value = 4; onLibrary() } }
        item {
            Box {
                Tool(Icons.Rounded.Lyrics, "Lyrics") { letters = true }
                DropdownMenu(letters, { letters = false }, containerColor = Color(0xFF2C2C2E)) {
                    Lyrics.SCRIPT_NAMES.forEach { (k, v) ->
                        DropdownMenuItem({ Text((if (s.music.script == k) "✓  " else "    ") + v, color = Color.White) }, {
                            letters = false
                            Prefs.update { it.copy(music = it.music.copy(script = k)) }
                        })
                    }
                    if (s.music.lyrics) {
                        val doc by Lyrics.current.collectAsState()
                        if ((doc?.others ?: 0) > 0) DropdownMenuItem({ Text("Not right, try another", color = Color.White) }, { letters = false; Lyrics.fix("next") })
                        DropdownMenuItem({ Text("Look again", color = Color.White) }, { letters = false; Lyrics.fix("reset") })
                        DropdownMenuItem({ Text("Use the lyrics I copied", color = Color.White) }, { letters = false; pasteLyrics(ctx) })
                    }
                    DropdownMenuItem({ Text(if (s.music.lyricsStyle == "scroll") "Show one line (cinematic)" else "Show all lines (scroll)", color = Color.White) }, {
                        letters = false
                        Prefs.update { it.copy(music = it.music.copy(lyricsStyle = if (it.music.lyricsStyle == "scroll") "cinematic" else "scroll")) }
                    })
                }
            }
        }
        item {
            // Lyrics timing: earlier / later, per song.
            Row(Modifier.clip(RoundedCornerShape(50)).background(Color(0x26FFFFFF)), verticalAlignment = Alignment.CenterVertically) {
                Text("−", color = Color.White, fontSize = 18.sp, modifier = Modifier.clickable { Lyrics.nudge(n.key, -250) }.padding(horizontal = 12.dp, vertical = 6.dp))
                Text(if (offset == 0L) "Timing" else "%+.2fs".format(offset / 1000.0), color = Color.White, fontSize = 13.sp, modifier = Modifier.clickable { Lyrics.setOffset(n.key, 0) })
                Text("+", color = Color.White, fontSize = 18.sp, modifier = Modifier.clickable { Lyrics.nudge(n.key, 250) }.padding(horizontal = 12.dp, vertical = 6.dp))
            }
        }
        item {
            val doc by Lyrics.current.collectAsState()
            if (doc?.takeIf { it.key == n.key }?.variants?.any { it.synced } == true) Tool(Icons.Rounded.Lyrics, "Match", onMatch)
        }
        item { Tool(if (hasVideo) Icons.Rounded.VideocamOff else Icons.Rounded.Videocam, if (hasVideo) "No video" else "Video", onVideo) }
        item {
            Tool(Icons.Rounded.PictureInPicture, if (s.music.floating) "Floating ✓" else "Floating") {
                Prefs.update { it.copy(music = it.music.copy(floating = !it.music.floating, floatingLocked = false)) }
                if (!Perms.accessibility(ctx)) android.widget.Toast.makeText(ctx, "Turn on Nortch in Accessibility settings for floating lyrics", android.widget.Toast.LENGTH_LONG).show()
            }
        }
        if (!Perms.mic(ctx)) item { Tool(Icons.Rounded.Equalizer, "Visualizer", onMic) }
    }
}

@Composable
private fun Tool(icon: ImageVector, label: String, onClick: () -> Unit) {
    Row(Modifier.clip(RoundedCornerShape(50)).background(Color(0x26FFFFFF)).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(17.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, color = Color.White, fontSize = 13.sp, textAlign = TextAlign.Center)
    }
}

@Suppress("unused")
private fun Modifier.square() = this.aspectRatio(1f)

@Suppress("unused")
private val unusedCap = StrokeCap.Round

/** Your own lyrics for this song, from the clipboard: plain words, or LRC with times. */
fun pasteLyrics(ctx: android.content.Context) {
    val clip = ctx.getSystemService(android.content.ClipboardManager::class.java)?.primaryClip
    val text = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(ctx)?.toString().orEmpty()
    val ok = text.trim().length >= 10
    if (ok) Lyrics.fix("paste", text)
    android.widget.Toast.makeText(ctx, if (ok) "Using your lyrics for this song" else "Copy the song's words first, then tap this", android.widget.Toast.LENGTH_LONG).show()
}
