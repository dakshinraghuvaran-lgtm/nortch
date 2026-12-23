package com.nortch.app.island

import android.content.Intent
import android.view.View
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.draganddrop.dragAndDropSource
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPicture
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.TextSnippet
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropTransferData
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nortch.app.data.AppInfo
import com.nortch.app.data.Apps
import com.nortch.app.data.Prefs
import com.nortch.app.media.LocalPlayer
import com.nortch.app.media.MediaHub
import com.nortch.app.media.NowPlaying
import com.nortch.app.ui.common.Art
import com.nortch.app.ui.common.clubStage
import androidx.compose.ui.graphics.toArgb
import com.nortch.app.ui.player.PlayerActivity
import com.nortch.app.ui.settings.NortchActivity
import com.nortch.app.ui.share.PickActivity
import com.nortch.app.ui.widgets.decodeScaled
import com.nortch.app.util.formatTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private val Dim = Color.White.copy(alpha = 0.55f)
private val Chip = Color(0x1FFFFFFF)

private class TabDef(val key: String, val icon: ImageVector, val label: String)

/**
 * The open island: (your club ·) Music · Controls · Search · Alerts · Notes · Shelf · Clips · Apps. Swipe left or
 * right anywhere in it to move between them (the next one slides in with the finger), or
 * tap a chip. A faint glow behind it all shows through the glass.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun IslandPanel(np: NowPlaying?, tab: String, top: androidx.compose.ui.unit.Dp = 12.dp, track: LyricTrack? = null, lyric: androidx.compose.runtime.State<com.nortch.app.lyrics.LineState?>? = null, club: com.nortch.app.data.Club? = null) {
    // The panel's body arrives a frame after the island starts opening, so the
    // opening animation starts instantly.
    var ready by remember { mutableStateOf(false) }
    if (androidx.compose.ui.platform.LocalInspectionMode.current) ready = true
    LaunchedEffect(Unit) {
        androidx.compose.runtime.withFrameNanos { }
        ready = true
    }
    val hasMusic = np != null
    val madrid = club?.retro == true
    val tabs = remember(hasMusic, madrid) {
        buildList {
            if (madrid) add(TabDef("club", Icons.Rounded.EmojiEvents, "Real Madrid"))
            if (hasMusic) add(TabDef("music", Icons.Rounded.MusicNote, "Music"))
            add(TabDef("controls", Icons.Rounded.Tune, "Controls"))
            add(TabDef("search", Icons.Rounded.Search, "Search"))
            add(TabDef("alerts", Icons.Rounded.Notifications, "Alerts"))
            add(TabDef("notes", Icons.Rounded.EditNote, "Notes"))
            add(TabDef("shelf", Icons.Rounded.Inventory2, "Shelf"))
            add(TabDef("clips", Icons.Rounded.ContentPaste, "Clips"))
            add(TabDef("apps", Icons.Rounded.Apps, "Apps"))
        }
    }
    val index = tabs.indexOfFirst { it.key == tab }.coerceAtLeast(0)
    val pager = androidx.compose.foundation.pager.rememberPagerState(initialPage = index) { tabs.size }
    // A chip tapped (or a tab chosen elsewhere): glide to it.
    LaunchedEffect(index, tabs) {
        if (pager.isScrollInProgress) return@LaunchedEffect
        if (pager.pageCount != tabs.size || kotlin.math.abs(pager.currentPage - index) > 2) pager.scrollToPage(index)
        else if (pager.currentPage != index) pager.animateScrollToPage(index)
    }
    // A swipe: the section it's heading to becomes the island's section (and its size).
    LaunchedEffect(pager, tabs) {
        androidx.compose.runtime.snapshotFlow { pager.targetPage to pager.isScrollInProgress }.collect { (p, moving) ->
            if (moving) tabs.getOrNull(p)?.let { if (IslandEvents.tab.value != it.key) IslandEvents.tab.value = it.key }
        }
    }
    // Real liquid glass (beta, in Settings): moving light behind, and every glass card blurs
    // and bends it. Otherwise the light, drawn glass over a still glow.
    val s by Prefs.settings.collectAsState()
    val lead = (club?.light ?: np?.color)?.let { Color(it) }
    val mirroring by GlassCapture.active.collectAsState()
    // (The Real Madrid cards are cloth, not glass: only the see-through screen behind them stays.)
    val scene = rememberGlassScene(s.island.realGlass && !madrid, lead ?: Color(0xFF3A7BFF), s.island.seeThrough && mirroring)
    androidx.compose.runtime.CompositionLocalProvider(LocalGlassScene provides scene) {
    Column(Modifier.fillMaxSize().then(if (scene != null) Modifier.glassStage(scene) else if (club != null) Modifier.clubStage(club) else Modifier.aurora(lead)).padding(start = 14.dp, end = 14.dp, top = top, bottom = 12.dp)) {
        // The section's name, and close.
        Row(Modifier.height(30.dp), verticalAlignment = Alignment.CenterVertically) {
            if (club != null) {
                com.nortch.app.ui.common.ClubBadge(club, 26.dp)
                Spacer(Modifier.width(9.dp))
            }
            AnimatedContent(
                tabs.getOrNull(pager.currentPage)?.label ?: "",
                transitionSpec = { (fadeIn(tween(200)) + androidx.compose.animation.slideInVertically(tween(240)) { it / 2 }) togetherWith (fadeOut(tween(120)) + androidx.compose.animation.slideOutVertically(tween(160)) { -it / 2 }) },
                label = "title",
                modifier = Modifier.weight(1f),
            ) { t ->
                if (club?.retro == true) Text(t.uppercase(), color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold, fontFamily = com.nortch.app.madrid.MadridFont, letterSpacing = 0.6.sp, maxLines = 1)
                else Text(t, color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            }
            if (madrid) {
                // The time, in the design's figures (the club's own section has the big clock).
                val away by androidx.compose.animation.core.animateFloatAsState(if (tabs.getOrNull(pager.currentPage)?.key == "club") 0f else 1f, tween(200), label = "time")
                Text(rememberClock().first, color = Color.White, fontSize = 18.sp, fontFamily = ClockFont, maxLines = 1, modifier = Modifier.graphicsLayer { alpha = away }.padding(end = 12.dp))
            }
            Box(Modifier.size(30.dp).clip(CircleShape).liquidGlass(15.dp).clickable { IslandEvents.close() }, contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.KeyboardArrowUp, "Close", tint = cardInk().main, modifier = Modifier.size(20.dp))
            }
        }
        Spacer(Modifier.height(8.dp))
        if (!ready) {
            Spacer(Modifier.weight(1f))
            Spacer(Modifier.height(54.dp))
            return@Column
        }
        androidx.compose.foundation.pager.HorizontalPager(
            pager,
            Modifier.weight(1f).fillMaxWidth(),
            beyondViewportPageCount = 0,
            pageSpacing = 18.dp,
            verticalAlignment = Alignment.Top,
            key = { tabs[it].key },
        ) { page ->
            // Pages turn like cards on a wheel: the one leaving swings away, dims and steps
            // back; the one arriving swings in and comes forward.
            Box(Modifier.fillMaxSize().graphicsLayer {
                val off = ((pager.currentPage - page) + pager.currentPageOffsetFraction).coerceIn(-1f, 1f)
                val a = kotlin.math.abs(off)
                alpha = 1f - 0.55f * a
                val sc = 1f - 0.08f * a
                scaleX = sc
                scaleY = sc
                rotationY = off * 24f
                cameraDistance = 14f * this.density
                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(if (off > 0f) 1f else 0f, 0.5f)
            }) {
                when (tabs[page].key) {
                    "music" -> np?.let { MusicTab(it, track, lyric) } ?: AppsTab()
                    "controls" -> ControlsTab()
                    "search" -> SearchTab()
                    "alerts" -> AlertsTab()
                    "notes" -> NotesTab()
                    "shelf" -> ShelfTab()
                    "clips" -> ClipsTab()
                    "club" -> MadridTab()
                    else -> AppsTab()
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        TabBar(tabs, pager, club?.let { Color(it.glow) } ?: Color.White)
    }
    }
}

private val KitBarSide = 5.dp

/**
 * The tab bar along the bottom: a strip of glass with every section's icon. The lit one sits
 * in a bubble of light that slides along as you swipe, stretching toward the next icon and
 * settling into it, like a drop of liquid. Tap an icon to go there.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TabBar(tabs: List<TabDef>, pager: androidx.compose.foundation.pager.PagerState, bubble: Color = Color.White) {
    val kit = LocalKit.current
    val onBubble = if (kit != null) kit.onFill else if (com.nortch.app.data.Clubs.light(bubble.toArgb()) > 0.25) Color.Black else Color.White
    val rest = if (kit != null) kit.ink.main else Color.White.copy(alpha = 0.85f)
    Box(
        Modifier.fillMaxWidth().height(46.dp).clip(RoundedCornerShape(23.dp)).liquidGlass(23.dp).drawBehind {
            val n = tabs.size
            if (n == 0) return@drawBehind
            // (The kit's tile keeps clear of the bar's round ends.)
            val side = if (kit != null) KitBarSide.toPx() else 0f
            val item = (size.width - side * 2) / n
            val pos = (pager.currentPage + pager.currentPageOffsetFraction).coerceIn(0f, (n - 1).toFloat())
            val i0 = pos.toInt().coerceIn(0, n - 1)
            val f = pos - i0
            val inset = 4.dp.toPx()
            val lead = 1f - (1f - f) * (1f - f)
            val trail = f * f
            val left = side + item * (i0 + trail) + inset
            val right = side + item * (i0 + 1 + lead) - inset
            // (The kit's bubble is a tile, like its app icons.)
            if (kit != null) {
                val gap = 2.5.dp.toPx()
                val up = 5.5.dp.toPx()
                drawRoundRect(
                    kit.fill,
                    topLeft = androidx.compose.ui.geometry.Offset(left - inset + gap, up),
                    size = androidx.compose.ui.geometry.Size(right - left + (inset - gap) * 2, size.height - up * 2),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(11.dp.toPx()),
                )
                return@drawBehind
            }
            drawRoundRect(
                bubble,
                topLeft = androidx.compose.ui.geometry.Offset(left, inset),
                size = androidx.compose.ui.geometry.Size(right - left, size.height - inset * 2),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius((size.height - inset * 2) / 2f),
            )
        },
    ) {
        Row(Modifier.fillMaxSize().padding(horizontal = if (kit != null) KitBarSide else 0.dp), verticalAlignment = Alignment.CenterVertically) {
            // Changes only when the bubble reaches the next icon, not on every step of a swipe.
            val at by remember(pager) { androidx.compose.runtime.derivedStateOf { kotlin.math.round(pager.currentPage + pager.currentPageOffsetFraction).toInt() } }
            tabs.forEachIndexed { k, t ->
                val lit = at == k
                val fg by androidx.compose.animation.animateColorAsState(if (lit) onBubble else rest, tween(150), label = "tab")
                val sc by androidx.compose.animation.core.animateFloatAsState(if (lit) 1.12f else 1f, androidx.compose.animation.core.spring(dampingRatio = 0.55f, stiffness = 500f), label = "tabScale")
                Box(
                    Modifier.weight(1f).fillMaxHeight().clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null) { IslandEvents.tab.value = t.key },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(t.icon, t.label, tint = fg, modifier = Modifier.size(20.dp).graphicsLayer {
                        scaleX = sc
                        scaleY = sc
                    })
                }
            }
        }
    }
}

/* ---------------- music ---------------- */

@Composable
private fun MusicTab(n: NowPlaying, track0: LyricTrack?, lyric0: androidx.compose.runtime.State<com.nortch.app.lyrics.LineState?>?) {
    val ctx = LocalContext.current
    val s by Prefs.settings.collectAsState()
    val favs by LocalPlayer.favs.collectAsState()
    val track = track0 ?: rememberLyricTrack(n, true)
    val lyric = lyric0 ?: rememberLyricLine(track)
    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Art(n.art, Modifier.size(54.dp).clickable { MediaHub.openApp(ctx); IslandEvents.close() }, RoundedCornerShape(12.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(n.title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(n.artist, color = Dim, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (n.local) {
                val on = n.songId in favs
                Icon(if (on) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, "Favourite", tint = if (on) Color(0xFFFF453A) else Color.White, modifier = Modifier.size(24.dp).clickable { LocalPlayer.toggleFav(n.songId) })
                Spacer(Modifier.width(10.dp))
            }
            Bars(n.playing, Color(n.color))
        }
        // The line being sung (glowing as it fills) with the next one under it. Tap the
        // lyrics to fix their timing for this song, if they're early or late.
        var adjust by remember { mutableStateOf(false) }
        val offsets by com.nortch.app.lyrics.Lyrics.offsets.collectAsState()
        val offset = offsets[n.key] ?: 0L
        LaunchedEffect(adjust, offset) {
            if (adjust) {
                delay(5000)
                adjust = false
            }
        }
        Box(
            Modifier.fillMaxWidth().height(60.dp).padding(top = 4.dp)
                .clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null) { if (track != null) adjust = !adjust },
            contentAlignment = Alignment.CenterStart,
        ) {
            val l = lyric.value
            if (adjust) TimingRow(n.key, offset)
            else if (l != null && (l.line.isNotEmpty() || l.gap != null)) AnimatedContent(
                l.index,
                transitionSpec = {
                    (androidx.compose.animation.slideInVertically(androidx.compose.animation.core.spring(dampingRatio = 0.86f, stiffness = 400f)) { it / 2 } + fadeIn(tween(220, 40))) togetherWith
                        (androidx.compose.animation.slideOutVertically(tween(200)) { -it / 2 } + fadeOut(tween(140)))
                },
                label = "pl",
            ) { idx ->
                val lines = track?.shown?.lines
                val text = lines?.getOrNull(idx)?.text.orEmpty()
                val next = lines?.getOrNull(idx + 1)?.text.orEmpty()
                Column(Modifier.fillMaxWidth()) {
                    if (text.isEmpty()) GapDots({ gapProgress(track) }, n.playing, Color.White, Modifier.padding(vertical = 5.dp))
                    else KaraokeLine(
                        text, { lineProgress(track, idx) }, 15.5.sp, Modifier.fillMaxWidth(), playing = n.playing, center = false,
                        glow = androidx.compose.ui.graphics.lerp(Color(n.color), Color.White, 0.4f).copy(alpha = 0.6f), weight = FontWeight.Bold,
                    )
                    if (next.isNotEmpty()) Text(next, color = Color.White.copy(alpha = 0.4f), fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 1.dp))
                }
            }
        }
        Spacer(Modifier.weight(1f))
        if (n.durationMs > 0) SeekRow(n)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            SmallIcon(Icons.Rounded.PictureInPicture, s.music.floating) {
                Prefs.update { it.copy(music = it.music.copy(floating = !it.music.floating, floatingLocked = false)) }
            }
            Icon(Icons.Rounded.SkipPrevious, "Previous", tint = Color.White, modifier = Modifier.size(34.dp).clickable { MediaHub.previous() })
            Box(Modifier.size(46.dp).clip(CircleShape).background(Color.White).clickable { MediaHub.toggle() }, contentAlignment = Alignment.Center) {
                Icon(if (n.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Play/pause", tint = Color.Black, modifier = Modifier.size(28.dp))
            }
            Icon(Icons.Rounded.SkipNext, "Next", tint = Color.White, modifier = Modifier.size(34.dp).clickable { MediaHub.next() })
            SmallIcon(Icons.Rounded.OpenInFull) {
                IslandEvents.close()
                ctx.startActivity(Intent(ctx, PlayerActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
    }
}

/** The song's bar and times. On its own, so its clock redraws two numbers and not the whole tab. */
@Composable
private fun SeekRow(n: NowPlaying) {
    val pos = rememberSongPosition(n)
    val now by remember(n) { androidx.compose.runtime.derivedStateOf { formatTime(pos.value) } }
    val left by remember(n) { androidx.compose.runtime.derivedStateOf { "-" + formatTime(n.durationMs - pos.value) } }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(now, color = Dim, fontSize = 10.sp)
        Box(
            Modifier.weight(1f).padding(horizontal = 8.dp).height(18.dp).pointerInput(n.durationMs) {
                detectTapGestures { o -> MediaHub.seek((o.x / size.width * n.durationMs).toLong()) }
            },
            contentAlignment = Alignment.CenterStart,
        ) {
            SmoothBar(n, Modifier.fillMaxWidth().height(4.dp))
        }
        Text(left, color = Dim, fontSize = 10.sp)
    }
}

/** Lyrics early or late? Nudge them for this song (remembered). */
@Composable
private fun TimingRow(key: String, offset: Long) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Lyrics timing", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            val secs = "%.1f".format(kotlin.math.abs(offset) / 1000f)
            Text(
                when {
                    offset > 0 -> "Showing $secs s earlier"
                    offset < 0 -> "Showing $secs s later"
                    else -> "On the song's own timing"
                },
                color = Dim, fontSize = 11.sp,
            )
        }
        TimingChip("Later") { com.nortch.app.lyrics.Lyrics.nudge(key, -300) }
        Spacer(Modifier.width(6.dp))
        TimingChip("Earlier") { com.nortch.app.lyrics.Lyrics.nudge(key, 300) }
        if (offset != 0L) {
            Spacer(Modifier.width(6.dp))
            TimingChip("Reset") { com.nortch.app.lyrics.Lyrics.setOffset(key, 0) }
        }
    }
}

@Composable
private fun TimingChip(label: String, onClick: () -> Unit) {
    Box(Modifier.height(30.dp).clip(RoundedCornerShape(15.dp)).liquidGlass(15.dp).clickable(onClick = onClick).padding(horizontal = 11.dp), contentAlignment = Alignment.Center) {
        Text(label, color = cardInk().main, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** The song's progress, gliding every frame (drawn, not recomposed). */
@Composable
private fun SmoothBar(n: NowPlaying, modifier: Modifier) {
    val frame = remember { androidx.compose.runtime.mutableLongStateOf(0L) }
    // The bar moves under a pixel a second: ten redraws a second look just as smooth as sixty.
    LaunchedEffect(n) {
        if (n.playing) while (true) {
            com.nortch.app.util.Awake.hold()
            frame.longValue = android.os.SystemClock.uptimeMillis()
            // (Slower still on a light phone: a bar this long moves less than a pixel in between.)
            delay(if (com.nortch.app.util.Device.low) 250 else 100)
        }
    }
    androidx.compose.foundation.Canvas(modifier.clip(RoundedCornerShape(2.dp))) {
        @Suppress("UNUSED_EXPRESSION") frame.longValue
        val f = (n.position() / n.durationMs.toFloat()).coerceIn(0f, 1f)
        drawRect(Color(0x33FFFFFF))
        drawRect(Color.White, size = size.copy(width = size.width * f))
    }
}

@Composable
private fun SmallIcon(icon: ImageVector, on: Boolean = false, onClick: () -> Unit) {
    val kit = LocalKit.current
    val tint = if (kit != null) chipInk(on) else if (on) Color(0xFF30D158) else Color.White
    Box(Modifier.size(34.dp).clip(CircleShape).chipGlass(17.dp, on && kit != null).background(if (kit != null) chipBack(on) else Color.Transparent).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(18.dp))
    }
}

/* ---------------- shelf ---------------- */

@Composable
private fun ShelfTab() {
    val ctx = LocalContext.current
    val items by Shelf.items.collectAsState()
    Column(Modifier.fillMaxSize()) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(end = 4.dp), modifier = Modifier.weight(1f)) {
            item {
                Column(
                    Modifier.width(84.dp).fillMaxHeight().clip(RoundedCornerShape(16.dp)).liquidGlass(16.dp).clickable {
                        IslandEvents.close()
                        ctx.startActivity(Intent(ctx, PickActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    },
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                ) {
                    Icon(Icons.Rounded.Add, null, tint = cardInk().main, modifier = Modifier.size(26.dp))
                    Spacer(Modifier.height(4.dp))
                    Text("Add", color = cardInk().main, fontSize = 12.sp)
                }
            }
            items(items.size, key = { items[it].id }) { k -> ShelfTile(items[k]) }
        }
        Text(
            if (items.isEmpty()) "Share anything to \"Nortch Shelf\" from any app, or tap Add." else "Tap to open · hold and drag into another app",
            color = Dim, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp),
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ShelfTile(item: ShelfItem) {
    val ctx = LocalContext.current
    val ink = cardInk()
    var thumb by remember(item.id) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(item.id) {
        if (item.isImage) thumb = withContext(Dispatchers.IO) { decodeScaled(ctx, android.net.Uri.fromFile(Shelf.fileOf(item)), 240) }
    }
    Box(Modifier.width(96.dp).fillMaxHeight()) {
        Column(
            Modifier.fillMaxSize().clip(RoundedCornerShape(16.dp)).liquidGlass(16.dp)
                .dragAndDropSource {
                    detectTapGestures(
                        onTap = {
                            IslandEvents.close()
                            Shelf.open(ctx, item)
                        },
                        onLongPress = {
                            try {
                                startTransfer(DragAndDropTransferData(Shelf.clipOf(ctx, item), flags = View.DRAG_FLAG_GLOBAL or View.DRAG_FLAG_GLOBAL_URI_READ))
                            } catch (_: Exception) {
                                Shelf.share(ctx, item)
                            }
                        },
                    )
                },
        ) {
            Box(Modifier.fillMaxWidth().weight(1f).background(ink.main.copy(alpha = 0.08f)), contentAlignment = Alignment.Center) {
                val t = thumb
                when {
                    t != null -> Image(t, item.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    item.kind == "text" -> Text(item.text, color = ink.main.copy(alpha = 0.85f), fontSize = 10.sp, lineHeight = 13.sp, maxLines = 5, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(8.dp))
                    else -> {
                        val icon = when {
                            item.kind == "link" -> Icons.Rounded.Link
                            item.isVideo || item.mime.startsWith("audio/") -> Icons.Rounded.PlayCircle
                            item.kind == "text" -> Icons.Rounded.TextSnippet
                            else -> Icons.Rounded.Description
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(icon, null, tint = ink.main, modifier = Modifier.size(28.dp))
                            val ext = item.name.substringAfterLast('.', "").uppercase().take(4)
                            if (ext.isNotEmpty() && item.kind == "file") Text(ext, color = ink.dim, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            Text(item.name, color = ink.main, fontSize = 10.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 5.dp))
        }
        Box(Modifier.align(Alignment.TopEnd).padding(4.dp).size(22.dp).clip(CircleShape).background(Color(0xCC000000)).clickable { Shelf.remove(item.id) }, contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Close, "Remove", tint = Color.White, modifier = Modifier.size(14.dp))
        }
    }
}

/* ---------------- clipboard ---------------- */

@Composable
private fun ClipsTab() {
    val ctx = LocalContext.current
    val s by Prefs.settings.collectAsState()
    val clips by Clips.items.collectAsState()
    // The island has focus now: pick up what was copied.
    LaunchedEffect(Unit) {
        delay(250)
        Clips.capture(ctx)
    }
    if (!s.island.clipboard) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Clipboard history is off (Nortch → Island)", color = Dim, fontSize = 13.sp) }
        return
    }
    if (clips.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Copy something in any app, then open this:\nit'll be kept here (last 20).", color = Dim, fontSize = 13.sp, textAlign = TextAlign.Center)
        }
        return
    }
    Column(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(clips.size, key = { clips[it].at.toString() + it }) { k ->
                val c = clips[k]
                LiquidGlass(Modifier.fillMaxWidth(), radius = 16.dp, onClick = { IslandHost.current?.paste(c.text) }) {
                    val ink = LocalInk.current
                    Row(Modifier.padding(start = 13.dp, top = 10.dp, bottom = 10.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(c.text, color = ink.main, fontSize = 13.5.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(ago(c.at), color = ink.dim, fontSize = 10.5.sp)
                        }
                        Icon(Icons.Rounded.Close, "Remove", tint = ink.dim, modifier = Modifier.size(28.dp).clip(CircleShape).clickable { Clips.remove(c) }.padding(6.dp))
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(if (IslandService.instance != null) "Tap to paste into the box you were typing in" else "Tap to copy", color = Dim, fontSize = 11.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("Clear", color = Color(0xFFFF453A), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.clickable { Clips.clear() }.padding(4.dp))
        }
    }
}

internal fun ago(t: Long): String {
    val m = (System.currentTimeMillis() - t) / 60_000
    return when {
        m < 1 -> "Just now"
        m < 60 -> "$m min ago"
        m < 1440 -> "${m / 60} h ago"
        else -> "${m / 1440} d ago"
    }
}

/* ---------------- apps ---------------- */

@Composable
private fun AppsTab() {
    val ctx = LocalContext.current
    val s by Prefs.settings.collectAsState()
    val all by Apps.list.collectAsState()
    val recents by Recents.pkgs.collectAsState()
    val recentApps = remember(recents, all) { recents.mapNotNull { p -> all.firstOrNull { it.pkg == p } }.take(8) }
    val pinned = remember(s.island.apps, s.dock.apps, all) {
        (s.island.apps.ifEmpty { s.dock.apps }).mapNotNull { Apps.get(it) }.ifEmpty { all.take(8) }.take(8)
    }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(9.dp)) {
      AppShelf {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Recent", color = Dim, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        }
        Spacer(Modifier.height(6.dp))
        if (recentApps.isEmpty()) Text("Apps you open show up here.", color = Dim, fontSize = 12.sp, modifier = Modifier.height(64.dp))
        else LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            items(recentApps.size, key = { recentApps[it].key }) { k -> AppCell(recentApps[k], s.iconShape) }
        }
      }
      AppShelf {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Pinned", color = Dim, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Row(
                Modifier.clip(RoundedCornerShape(10.dp)).clickable {
                    IslandEvents.close()
                    ctx.startActivity(Intent(ctx, NortchActivity::class.java).putExtra("page", "islandApps").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }.padding(horizontal = 6.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Edit, null, tint = Dim, modifier = Modifier.size(13.dp))
                Spacer(Modifier.width(3.dp))
                Text("Edit", color = Dim, fontSize = 11.5.sp)
            }
        }
        Spacer(Modifier.height(6.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            items(pinned.size, key = { "p" + pinned[it].key }) { k -> AppCell(pinned[k], s.iconShape) }
        }
      }
    }
}

/** A row of apps on a card of glass. (In the kit they're cards themselves: they lie straight on the cloth.) */
@Composable
private fun AppShelf(content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    if (LocalKit.current != null) Column(Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 9.dp), content = content)
    else LiquidGlass(Modifier.fillMaxWidth(), radius = 22.dp) { Column(Modifier.padding(horizontal = 12.dp, vertical = 9.dp), content = content) }
}

@Composable
private fun AppCell(a: AppInfo, shape: String) {
    val ctx = LocalContext.current
    val source = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val sc by androidx.compose.animation.core.animateFloatAsState(if (pressed) 0.88f else 1f, androidx.compose.animation.core.spring(dampingRatio = 0.55f, stiffness = 600f), label = "app")
    Column(
        Modifier.width(56.dp).graphicsLayer {
            scaleX = sc
            scaleY = sc
        }.clickable(interactionSource = source, indication = null) {
            IslandEvents.close()
            Apps.launch(ctx, a)
        },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        GlassIcon(a, 50.dp, shape)
        Text(a.label, color = Color.White, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp))
    }
}
