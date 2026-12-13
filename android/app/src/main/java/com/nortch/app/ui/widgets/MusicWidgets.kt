package com.nortch.app.ui.widgets

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nortch.app.data.Prefs
import com.nortch.app.data.WidgetItem
import com.nortch.app.lyrics.LineState
import com.nortch.app.lyrics.Lyrics
import com.nortch.app.media.EqPresets
import com.nortch.app.media.LocalPlayer
import com.nortch.app.media.MediaHub
import com.nortch.app.media.MusicLibrary
import com.nortch.app.media.NowPlaying
import com.nortch.app.media.Song
import com.nortch.app.ui.common.Art
import com.nortch.app.ui.theme.LocalAccent
import com.nortch.app.ui.theme.Ui
import com.nortch.app.util.Perms
import com.nortch.app.util.formatTime
import kotlinx.coroutines.delay

/** The song's position, updated every frame while it plays (for progress bars and karaoke). */
@Composable
fun rememberPosition(np: NowPlaying?): Long {
    var pos by remember { mutableLongStateOf(np?.position() ?: 0L) }
    LaunchedEffect(np) {
        if (np == null) return@LaunchedEffect
        pos = np.position()
        if (!np.playing) return@LaunchedEffect
        while (true) {
            withFrameMillis { }
            pos = np.position()
            delay(60)
        }
    }
    return pos
}

/** The lyric line being sung now (null when there are no synced lyrics). */
@Composable
fun rememberLine(np: NowPlaying?, pos: Long): Pair<LineState, com.nortch.app.lyrics.Shown>? {
    val doc by Lyrics.current.collectAsState()
    val s by Prefs.settings.collectAsState()
    val offsets by Lyrics.offsets.collectAsState()
    if (np == null || doc == null || doc!!.key != np.key) return null
    val shown = Lyrics.view(doc, s.music.script) ?: return null
    if (!shown.synced) return null
    return Lyrics.at(shown, pos, offsets[np.key] ?: 0L) to shown
}

/** A line with the sung part bright and the rest dim (karaoke). */
@Composable
fun KaraokeText(text: String, progress: Float, size: TextUnit, color: Color = Color.White, modifier: Modifier = Modifier, maxLines: Int = 2, weight: FontWeight = FontWeight.Bold) {
    val cut = (text.length * progress).toInt().coerceIn(0, text.length)
    Text(
        buildAnnotatedString {
            withStyle(SpanStyle(color = color)) { append(text.substring(0, cut)) }
            withStyle(SpanStyle(color = color.copy(alpha = 0.42f))) { append(text.substring(cut)) }
        },
        fontSize = size, fontWeight = weight, maxLines = maxLines, overflow = TextOverflow.Ellipsis, modifier = modifier, lineHeight = size * 1.2f,
    )
}

@Composable
fun MusicWidget(w: WidgetItem) {
    val np by MediaHub.now.collectAsState()
    val s by Prefs.settings.collectAsState()
    val home = LocalHome.current
    val ctx = LocalContext.current
    val n = np
    val tint = n?.color?.let { Color(it) } ?: Color(0xFF3A3A3C)
    val bg = Brush.linearGradient(listOf(lerp(tint, Color.Black, 0.55f), lerp(tint, Color.Black, 0.82f)))
    var menu by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize().background(bg).clickable { MediaHub.openApp(ctx) }) {
        if (n == null) {
            Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Rounded.LibraryMusic, null, tint = Color.White, modifier = Modifier.size(30.dp))
                Spacer(Modifier.height(8.dp))
                Text("Nothing playing", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(10.dp))
                Box(Modifier.clip(RoundedCornerShape(50)).background(Color(0x33FFFFFF)).clickable { home?.library = true }.padding(horizontal = 14.dp, vertical = 7.dp)) {
                    Text("Your music", color = Color.White, fontSize = 13.sp)
                }
            }
            return@Box
        }
        val pos = rememberPosition(n)
        val line = if (s.island.liveLyrics || w.size == "large") rememberLine(n, pos)?.first else null
        when (w.size) {
            "small" -> Column(Modifier.fillMaxSize().padding(14.dp)) {
                Row {
                    Disc(n.art, 62.dp, n.playing && s.music.vinyl, s.music.vinyl)
                    Spacer(Modifier.weight(1f))
                    PlayButton(n.playing, 38.dp)
                }
                Spacer(Modifier.weight(1f))
                Text(n.title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(n.artist, color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            "large" -> Column(Modifier.fillMaxSize().padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Disc(n.art, 120.dp, n.playing && s.music.vinyl, s.music.vinyl)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(n.title, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(n.artist, color = Color.White.copy(alpha = 0.75f), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (n.local) Heart(n.songId)
                    }
                    MenuButton(home, { menu = it }, menu)
                }
                Spacer(Modifier.weight(1f))
                AnimatedContent(line?.line ?: "", transitionSpec = { fadeIn(tween(250)) togetherWith fadeOut(tween(200)) }, label = "lyric") { t ->
                    if (t.isNotEmpty()) KaraokeText(t, line?.progress ?: 0f, 20.sp) else Spacer(Modifier.height(24.dp))
                }
                Spacer(Modifier.weight(1f))
                Progress(n, pos)
                Controls(n.playing)
            }
            else -> Row(Modifier.fillMaxSize().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Disc(n.art, 108.dp, n.playing && s.music.vinyl, s.music.vinyl)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.SpaceBetween) {
                    Row(verticalAlignment = Alignment.Top) {
                        Column(Modifier.weight(1f)) {
                            Text(n.title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (line != null && line.line.isNotEmpty()) KaraokeText(line.line, line.progress, 13.sp, maxLines = 1, weight = FontWeight.Medium)
                            else Text(n.artist, color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        MenuButton(home, { menu = it }, menu)
                    }
                    Progress(n, pos)
                    Controls(n.playing)
                }
            }
        }
    }
}

@Composable
private fun MenuButton(home: com.nortch.app.ui.home.HomeState?, set: (Boolean) -> Unit, open: Boolean) {
    val ctx = LocalContext.current
    Box {
        Icon(Icons.Rounded.MoreVert, "More", tint = Color.White.copy(alpha = 0.8f), modifier = Modifier.size(22.dp).clickable { set(true) })
        DropdownMenu(open, { set(false) }, containerColor = Color(0xFF2C2C2E)) {
            DropdownMenuItem({ Text("Your music", color = Ui.Ink) }, { set(false); home?.library = true }, leadingIcon = { Icon(Icons.Rounded.LibraryMusic, null, tint = Ui.Ink) })
            DropdownMenuItem({ Text("Full screen player", color = Ui.Ink) }, {
                set(false)
                ctx.startActivity(android.content.Intent(ctx, com.nortch.app.ui.player.PlayerActivity::class.java))
            }, leadingIcon = { Icon(Icons.Rounded.OpenInFull, null, tint = Ui.Ink) })
            DropdownMenuItem({ Text("Sound & sleep timer", color = Ui.Ink) }, { set(false); home?.library = true; LibraryTab.value = 4 }, leadingIcon = { Icon(Icons.Rounded.QueueMusic, null, tint = Ui.Ink) })
        }
    }
}

/** The album cover, or a spinning vinyl record with the cover in the middle. */
@Composable
fun Disc(art: ImageBitmap?, size: Dp, spinning: Boolean, vinyl: Boolean) {
    if (!vinyl) {
        Art(art, Modifier.size(size), RoundedCornerShape(size * 0.14f))
        return
    }
    val angle by rememberInfiniteTransition(label = "vinyl").animateFloat(0f, 360f, infiniteRepeatable(tween(6000, easing = LinearEasing)), label = "a")
    Box(
        Modifier.size(size).rotate(if (spinning) angle else 0f).clip(CircleShape)
            .background(Brush.radialGradient(listOf(Color(0xFF2A2A2A), Color(0xFF0A0A0A), Color(0xFF1E1E1E), Color(0xFF050505)))),
        contentAlignment = Alignment.Center,
    ) { Art(art, Modifier.size(size * 0.45f), CircleShape) }
}

@Composable
private fun Heart(id: Long) {
    val favs by LocalPlayer.favs.collectAsState()
    val on = id in favs
    Icon(if (on) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, "Favourite", tint = if (on) Ui.Red else Color.White,
        modifier = Modifier.padding(top = 6.dp).size(22.dp).clickable { LocalPlayer.toggleFav(id) })
}

@Composable
private fun Progress(n: NowPlaying, pos: Long) {
    if (n.durationMs <= 0) return
    Column {
        Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(Color(0x33FFFFFF))) {
            Box(Modifier.fillMaxWidth((pos / n.durationMs.toFloat()).coerceIn(0f, 1f)).fillMaxHeight().background(Color.White))
        }
        Row(Modifier.fillMaxWidth().padding(top = 3.dp)) {
            Text(formatTime(pos), color = Color.White.copy(alpha = 0.6f), fontSize = 10.sp, modifier = Modifier.weight(1f))
            Text("-" + formatTime(n.durationMs - pos), color = Color.White.copy(alpha = 0.6f), fontSize = 10.sp)
        }
    }
}

@Composable
private fun Controls(playing: Boolean) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.SkipPrevious, "Previous", tint = Color.White, modifier = Modifier.size(30.dp).clickable { MediaHub.previous() })
        PlayButton(playing, 42.dp)
        Icon(Icons.Rounded.SkipNext, "Next", tint = Color.White, modifier = Modifier.size(30.dp).clickable { MediaHub.next() })
    }
}

@Composable
fun PlayButton(playing: Boolean, size: Dp, bg: Color = Color.White, fg: Color = Color.Black) {
    Box(Modifier.size(size).clip(CircleShape).background(bg).clickable { MediaHub.toggle() }, contentAlignment = Alignment.Center) {
        Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (playing) "Pause" else "Play", tint = fg, modifier = Modifier.size(size * 0.58f))
    }
}

@Composable
fun LyricsWidget(w: WidgetItem) {
    val np by MediaHub.now.collectAsState()
    val doc by Lyrics.current.collectAsState()
    val n = np
    val tint = n?.color?.let { Color(it) } ?: Color(0xFF3A3A3C)
    val pos = rememberPosition(n)
    val line = rememberLine(n, pos)
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(lerp(tint, Color.Black, 0.4f), lerp(tint, Color.Black, 0.8f)))).padding(18.dp)) {
        when {
            n == null -> Text("Play a song to see its lyrics", color = Color.White.copy(alpha = 0.8f), modifier = Modifier.align(Alignment.Center))
            line == null -> Text(
                when (doc?.status) {
                    "loading" -> "Finding lyrics…"
                    "instrumental" -> "Instrumental"
                    "found" -> "These lyrics aren't timed"
                    else -> "No lyrics for this song"
                }, color = Color.White.copy(alpha = 0.8f), modifier = Modifier.align(Alignment.Center),
            )
            else -> {
                val (st, shown) = line
                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
                    if (st.gap != null) Text("● ● ●", color = Color.White.copy(alpha = 0.3f + 0.7f * st.gap), fontSize = 22.sp)
                    else AnimatedContent(st.index, transitionSpec = { fadeIn(tween(260)) togetherWith fadeOut(tween(180)) }, label = "l") { _ ->
                        Column {
                            KaraokeText(st.line, st.progress, if (w.size == "large") 28.sp else 22.sp, maxLines = 3)
                            if (st.sub.isNotEmpty()) Text(st.sub, color = Color.White.copy(alpha = 0.7f), fontSize = 14.sp)
                        }
                    }
                    if (w.size == "large") {
                        Spacer(Modifier.height(14.dp))
                        shown.lines.drop(st.index + 1).take(3).forEach { Text(it.text, color = Color.White.copy(alpha = 0.4f), fontSize = 18.sp, maxLines = 1) }
                    } else if (st.next.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Text(st.next, color = Color.White.copy(alpha = 0.45f), fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

/* ---------------- your music ---------------- */

object LibraryTab {
    var value by mutableStateOf(0)
}

/** Your songs: All, ♥ favourites, Recent, Up Next, and Sound (EQ, smooth changes, sleep timer). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibrarySheet(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val songs by MusicLibrary.songs.collectAsState()
    val loaded by MusicLibrary.loaded.collectAsState()
    val favs by LocalPlayer.favs.collectAsState()
    val recent by LocalPlayer.recent.collectAsState()
    val player by LocalPlayer.state.collectAsState()
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { MusicLibrary.load(ctx) }
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val tabs = listOf("All", "♥", "Recent", "Up next", "Sound")
    ModalBottomSheet(onDismissRequest = onClose, sheetState = sheet, containerColor = Color(0xFF141416)) {
        Column(Modifier.fillMaxWidth().height(640.dp)) {
            LazyRow(contentPadding = PaddingValues(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(tabs.size) { i ->
                    Box(
                        Modifier.clip(RoundedCornerShape(50)).background(if (LibraryTab.value == i) LocalAccent.current else Color(0x22FFFFFF)).clickable { LibraryTab.value = i }.padding(horizontal = 15.dp, vertical = 8.dp)
                    ) { Text(tabs[i], color = Color.White, fontWeight = FontWeight.Medium) }
                }
            }
            Spacer(Modifier.height(8.dp))
            if (!Perms.audioFiles(ctx) && LibraryTab.value != 4) {
                Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Nortch needs permission to see the music on your phone.", color = Ui.InkDim)
                    Spacer(Modifier.height(12.dp))
                    Box(Modifier.clip(RoundedCornerShape(50)).background(LocalAccent.current).clickable {
                        ask.launch(if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE)
                    }.padding(horizontal = 18.dp, vertical = 10.dp)) { Text("Allow", color = Color.White, fontWeight = FontWeight.SemiBold) }
                }
                return@Column
            }
            when (LibraryTab.value) {
                4 -> SoundPanel()
                else -> {
                    val list: List<Song> = when (LibraryTab.value) {
                        1 -> favs.mapNotNull { MusicLibrary.get(it) }
                        2 -> recent.mapNotNull { MusicLibrary.get(it) }
                        3 -> player.queue.mapNotNull { MusicLibrary.get(it) }
                        else -> songs
                    }
                    if (list.isEmpty()) {
                        Text(
                            when {
                                !loaded -> "Loading…"
                                LibraryTab.value == 1 -> "Tap ♥ on a song to add it here"
                                LibraryTab.value == 2 -> "Songs you play show up here"
                                LibraryTab.value == 3 -> "Nothing queued"
                                else -> "No music files found on this phone"
                            }, color = Ui.InkDim, modifier = Modifier.padding(24.dp),
                        )
                    } else {
                        if (LibraryTab.value != 3) Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                            Box(Modifier.clip(RoundedCornerShape(50)).background(Color.White).clickable { LocalPlayer.playList(list.map { it.id }, 0) }.padding(horizontal = 16.dp, vertical = 7.dp)) {
                                Text("▶  Play all", color = Color.Black, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            }
                            Spacer(Modifier.width(8.dp))
                            Box(Modifier.clip(RoundedCornerShape(50)).background(Color(0x22FFFFFF)).clickable {
                                Prefs.update { it.copy(music = it.music.copy(shuffle = true)) }
                                LocalPlayer.playList(list.map { it.id }.shuffled(), 0)
                            }.padding(horizontal = 16.dp, vertical = 7.dp)) { Text("Shuffle", color = Color.White, fontSize = 14.sp) }
                        }
                        LazyColumn(contentPadding = PaddingValues(vertical = 6.dp)) {
                            items(list.size, key = { "${list[it].id}:$it" }) { i ->
                                SongRow(list[i], favs, current = player.song?.id == list[i].id,
                                    onPlay = { if (LibraryTab.value == 3) LocalPlayer.jumpTo(i) else LocalPlayer.playList(list.map { it.id }, i) })
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SongRow(song: Song, favs: List<Long>, current: Boolean, onPlay: () -> Unit) {
    val ctx = LocalContext.current
    var art by remember(song.albumId) { mutableStateOf(MusicLibrary.cachedThumb(song, 96)) }
    LaunchedEffect(song.albumId) { if (art == null) art = MusicLibrary.thumb(ctx, song, 96) }
    var menu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().clickable(onClick = onPlay).padding(horizontal = 16.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        Art(art, Modifier.size(46.dp), RoundedCornerShape(8.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(song.title, color = if (current) LocalAccent.current else Ui.Ink, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = if (current) FontWeight.SemiBold else FontWeight.Normal)
            Text(listOf(song.artist, formatTime(song.durationMs)).filter { it.isNotEmpty() }.joinToString(" · "), color = Ui.InkDim, fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        val fav = song.id in favs
        Icon(if (fav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, null, tint = if (fav) Ui.Red else Ui.InkFaint, modifier = Modifier.size(22.dp).clickable { LocalPlayer.toggleFav(song.id) })
        Spacer(Modifier.width(10.dp))
        Box {
            Icon(Icons.Rounded.PlaylistAdd, "Queue", tint = Ui.InkDim, modifier = Modifier.size(24.dp).clickable { menu = true })
            DropdownMenu(menu, { menu = false }, containerColor = Color(0xFF2C2C2E)) {
                DropdownMenuItem({ Text("Play next", color = Ui.Ink) }, { menu = false; LocalPlayer.playNext(song.id) })
                DropdownMenuItem({ Text("Add to Up Next", color = Ui.Ink) }, { menu = false; LocalPlayer.addToQueue(song.id) })
            }
        }
    }
}

/** Equalizer, smooth song changes, sleep timer, lyrics letters. */
@Composable
fun SoundPanel() {
    val s by Prefs.settings.collectAsState()
    val sleep by MediaHub.sleepAt.collectAsState()
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        com.nortch.app.ui.common.Choice("Equalizer (Nortch's player)", EqPresets.list.map { (k, v) -> k to v.first }, s.music.eq) { v -> Prefs.update { it.copy(music = it.music.copy(eq = v)) } }
        com.nortch.app.ui.common.ToggleRow("Smooth song changes", s.music.smooth, "Fade out and in between songs") { v -> Prefs.update { it.copy(music = it.music.copy(smooth = v)) } }
        com.nortch.app.ui.common.Choice("Repeat", listOf("off" to "Off", "all" to "All", "one" to "One song"), s.music.repeat) { v -> Prefs.update { it.copy(music = it.music.copy(repeat = v)) } }
        com.nortch.app.ui.common.ToggleRow("Shuffle", s.music.shuffle) { v -> Prefs.update { it.copy(music = it.music.copy(shuffle = v)) } }
        val left = if (sleep > 0) ((sleep - System.currentTimeMillis()) / 60_000).coerceAtLeast(0) else 0
        com.nortch.app.ui.common.Choice(
            "Sleep timer" + when {
                sleep > 0 -> " · stops in $left min"
                sleep == -1L -> " · stops after this song"
                else -> ""
            },
            listOf(0 to "Off", 15 to "15 min", 30 to "30 min", 45 to "45 min", 60 to "1 hour", 90 to "1½ hours", -1 to "End of song"),
            if (sleep == -1L) -1 else if (sleep == 0L) 0 else -2,
        ) { v -> MediaHub.sleepIn(v) }
        com.nortch.app.ui.common.Choice("Lyrics letters", Lyrics.SCRIPT_NAMES.toList(), s.music.script) { v -> Prefs.update { it.copy(music = it.music.copy(script = v)) } }
        com.nortch.app.ui.common.ToggleRow("Vinyl record look", s.music.vinyl) { v -> Prefs.update { it.copy(music = it.music.copy(vinyl = v)) } }
    }
}

@Suppress("unused")
private fun Modifier.square() = this.aspectRatio(1f)
