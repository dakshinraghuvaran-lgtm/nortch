package com.nortch.app.island

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import kotlinx.coroutines.flow.first
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryAlert
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.BrightnessHigh
import androidx.compose.material.icons.rounded.BrightnessLow
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.VolumeDown
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nortch.app.data.Apps
import com.nortch.app.data.Prefs
import com.nortch.app.lyrics.LineState
import com.nortch.app.lyrics.Lyrics
import com.nortch.app.media.Alert
import com.nortch.app.media.Beat
import com.nortch.app.media.MediaHub
import com.nortch.app.media.NowPlaying
import com.nortch.app.media.Notifs
import com.nortch.app.media.clockTime
import com.nortch.app.media.Progress
import com.nortch.app.ui.common.Art
import com.nortch.app.ui.widgets.KaraokeText
import androidx.compose.ui.graphics.drawscope.scale
import com.nortch.app.util.Awake
import com.nortch.app.util.Haptics
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

private enum class View { NONE, IDLE, MEDIA, DOWNLOAD, OPEN, ALERT, DONE, CHARGING, SHOT, HUD, SAVED, COPIED, HELLO, CALL_IN, CALL, TIMER, UNLOCK, DEVICE, RING }

/** Where the camera is (px, window coordinates), so the island can sit around it. */
data class Camera(val centerX: Int, val centerY: Int, val width: Int, val height: Int, val screenWidth: Int)

/** What the service needs to place the island's window. */
data class WindowSpec(val w: Int, val h: Int, val x: Int, val y: Int, val touchable: Boolean, val focusable: Boolean, val fast: Boolean = false, val wide: Int = 0)

/** The space the camera takes in the middle of the island's top row. */
val LocalCamGap = androidx.compose.runtime.compositionLocalOf { 0.dp }

/** A top-row layout that keeps the camera clear: [left] before it, [right] after it. */
@Composable
fun Split(left: @Composable () -> Unit, right: @Composable () -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxSize().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) { left() }
        Spacer(Modifier.width(LocalCamGap.current))
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) { right() }
    }
}

/** iPhone-like spring: quick, a touch of bounce, settles cleanly. */
private val Morph = spring<Float>(dampingRatio = 0.78f, stiffness = 340f, visibilityThreshold = 0.5f)

/** Going away: no bounce at all, so nothing is left hanging at the camera. */
private val Shrink = spring<Float>(dampingRatio = 1f, stiffness = 500f, visibilityThreshold = 0.5f)

/** On screen this long, a message has been read (ms); and the longest a chat keeps the island (ms). */
private const val AlertRead = 1500L
private const val AlertMost = 11_000L

/** How long a song stays in the island after it stops playing (ms). */
private const val MusicLinger = 3000L

/** Where the finger is on the screen (raw, so a window that resizes mid-touch can't confuse it). */
internal object RawTouch {
    @JvmField var x = 0f
    @JvmField var y = 0f
    @JvmField var valid = false
}

/** A song's synced lyrics, ready to say where the singer is at any moment. */
class LyricTrack(val np: NowPlaying, val shown: com.nortch.app.lyrics.Shown, val offset: Long) {
    fun at(now: Long = android.os.SystemClock.elapsedRealtime()): LineState = Lyrics.at(shown, np.position(now), offset)

    /** How long until the next line starts (ms). */
    fun untilNext(st: LineState): Long {
        val pos = np.position() + 250 + offset
        val next = shown.lines.getOrNull(st.index + 1)?.t ?: return 1000
        return (next - pos).coerceIn(16, 1000)
    }
}

@Composable
fun rememberLyricTrack(np: NowPlaying?, on: Boolean): LyricTrack? {
    val doc by Lyrics.current.collectAsState()
    val s by Prefs.settings.collectAsState()
    val offsets by Lyrics.offsets.collectAsState()
    return remember(np, on, doc, s.music.script, offsets) {
        val d = doc
        if (!on || np == null || d == null || d.key != np.key) return@remember null
        val shown = Lyrics.view(d, s.music.script)
        if (shown == null || !shown.synced) null else LyricTrack(np, shown, offsets[np.key] ?: 0L)
    }
}

/**
 * The line being sung. Changes only when a new line starts (timed to the line, not
 * polled), so the island re-lays itself out once per line; the karaoke fill moves
 * every frame in [KaraokeLine] without recomposing anything.
 */
@Composable
fun rememberLyricLine(track: LyricTrack?): State<LineState?> = produceState(track?.at(), track) {
    if (track == null) {
        value = null
        return@produceState
    }
    var last = Int.MIN_VALUE
    while (true) {
        val st = track.at()
        if (st.index != last) {
            value = st
            last = st.index
        }
        if (!track.np.playing) break
        delay(track.untilNext(st))
        Awake.hold()
    }
}

@Deprecated("Use rememberLyricTrack + rememberLyricLine")
@Composable
fun rememberLyricState(np: NowPlaying?, on: Boolean): State<LineState?> = rememberLyricLine(rememberLyricTrack(np, on))

/** The song's position, for seek bars (ticks only while playing). */
@Composable
fun rememberSongPosition(np: NowPlaying?): State<Long> = produceState(np?.position() ?: 0L, np) {
    if (np == null) return@produceState
    value = np.position()
    while (np.playing) {
        delay(250)
        Awake.hold()
        value = np.position()
    }
}

/**
 * The island: a black pill around the camera that morphs into whatever is happening
 * — music (with lyrics), the open island (Music · Shelf · Clipboard · Apps), volume,
 * charging, screenshots, messages, downloads.
 *
 * Smoothness: the size and corners animate in the layout/draw phase (no recomposition
 * per frame), and the window only resizes at the start (to grow) and end (to shrink).
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun IslandUi(hidden: Boolean, camera: Camera?, statusBar: Int = 0, onWindow: (WindowSpec) -> Unit) {
    val ctx = LocalContext.current
    val s by Prefs.settings.collectAsState()
    val np by MediaHub.now.collectAsState()
    val moment by IslandEvents.moment.collectAsState()
    val open by IslandEvents.expanded.collectAsState()
    val tab by IslandEvents.tab.collectAsState()
    val alert by Notifs.alert.collectAsState()
    val progress by Notifs.progress.collectAsState()
    val call by Notifs.call.collectAsState()
    // The island's own timer first, else the Clock app's.
    val clockTimer by Notifs.timer.collectAsState()
    val ownTimer by IslandTimer.now.collectAsState()
    val timer = ownTimer ?: clockTimer
    val ringing by IslandTimer.ringing.collectAsState()
    val waitingNow by Notifs.waiting.collectAsState()
    val club = remember(s.club, s.clubName, s.clubMain, s.clubSecond, s.clubKit) { com.nortch.app.data.Clubs.of(s) }
    LaunchedEffect(club?.id) {
        club?.let { com.nortch.app.ui.common.ClubBadges.load(ctx, it.id) }
        if (club?.retro == true) com.nortch.app.madrid.MadridLook.prepare(ctx)
    }
    val density = LocalDensity.current
    val screenW = LocalConfiguration.current.screenWidthDp.dp
    // (Older Androids leave the bars out of the first number.)
    val screenH = LocalConfiguration.current.let { c -> LocalContext.current.resources.displayMetrics.let { maxOf(c.screenHeightDp.toFloat(), it.heightPixels / it.density).dp } }
    val i = s.island

    // Moments come and go by themselves.
    LaunchedEffect(moment) {
        val m = moment ?: return@LaunchedEffect
        delay(
            when (m) {
                is Moment.Hud -> 1500
                is Moment.Charging -> if (m.low) 5000 else 3000
                is Moment.Device -> 3200
                is Moment.Shot -> 6500
                is Moment.Saved, is Moment.Copied -> 1800
                is Moment.Hello -> 2600
                is Moment.Unlock -> 1650
            }
        )
        IslandEvents.clear(m)
    }
    LaunchedEffect(progress?.done) {
        val p = progress ?: return@LaunchedEffect
        if (!p.done) return@LaunchedEffect
        delay(3500)
        if (Notifs.progress.value === p) Notifs.progress.value = null
    }
    // Music shows the whole time it plays; once it stops it stays a moment, then goes.
    val stoppedAt by MediaHub.stoppedAt.collectAsState()
    var lingerCheck by remember { mutableStateOf(0) }
    val lingering = remember(np?.playing, stoppedAt, lingerCheck) {
        np?.playing == false && stoppedAt > 0L && android.os.SystemClock.elapsedRealtime() - stoppedAt < MusicLinger
    }
    LaunchedEffect(np?.playing, stoppedAt) {
        if (np?.playing == false && stoppedAt > 0L) {
            val left = MusicLinger - (android.os.SystemClock.elapsedRealtime() - stoppedAt)
            if (left > 0) {
                delay(left + 16)
                lingerCheck++
            }
        }
    }
    val mediaOn = np != null && np!!.title.isNotBlank() && (np!!.playing || lingering)
    // Where it opens with no music on and nowhere to go back to: your club's own section, if it has one.
    val homeTab = if (club?.retro == true) "club" else "apps"
    val tabNow = if (tab == "music" && np == null) homeTab else if (tab == "club" && club?.retro != true) "apps" else tab
    val view = when {
        !i.enabled || hidden -> View.NONE
        call?.incoming == true && i.calls -> View.CALL_IN
        ringing -> View.RING
        open -> View.OPEN
        moment is Moment.Hello -> View.HELLO
        moment is Moment.Unlock -> View.UNLOCK
        moment is Moment.Hud && i.hud -> View.HUD
        moment is Moment.Shot -> View.SHOT
        moment is Moment.Saved -> View.SAVED
        moment is Moment.Copied -> View.COPIED
        moment is Moment.Charging -> View.CHARGING
        moment is Moment.Device -> View.DEVICE
        progress?.done == true && i.downloads -> View.DONE
        alert != null && i.notifications -> View.ALERT
        call != null && i.calls -> View.CALL
        mediaOn -> View.MEDIA
        timer != null && i.timers -> View.TIMER
        progress != null && i.downloads -> View.DOWNLOAD
        i.idlePill -> View.IDLE
        else -> View.NONE
    }

    // A message has its full time on screen, counted only while it can be seen: covered by the
    // volume, the unlock or the open island before you could read it, it waits a moment. Read
    // already, it doesn't come back a second time. (Its picture arriving doesn't start the time
    // again; more words from the same chat give it a little longer, within reason.)
    val alertSeen = view == View.ALERT
    val alertTime = remember(alert?.id, alert?.hold) { longArrayOf(0L, alert?.count?.toLong() ?: 1L) }
    LaunchedEffect(alert?.id, alert?.hold, alert?.count, alertSeen) {
        val a = alert ?: return@LaunchedEffect
        if (alertSeen) {
            var left = a.hold - alertTime[0]
            if (a.count > alertTime[1]) left = maxOf(left, 3500L).coerceAtMost(AlertMost - alertTime[0])
            alertTime[1] = a.count.toLong()
            val from = android.os.SystemClock.uptimeMillis()
            try {
                delay(left.coerceAtLeast(600L))
            } finally {
                alertTime[0] += android.os.SystemClock.uptimeMillis() - from
            }
        } else delay(if (alertTime[0] > AlertRead) 0L else 6000L)
        if (Notifs.alert.value?.id == a.id) Notifs.alert.value = null
    }

    // Lyrics: the island only re-lays itself out when a line starts or ends.
    val track = rememberLyricTrack(np, i.liveLyrics && (mediaOn || open))
    val lyric = rememberLyricLine(track)
    // The lyric row stays through intros and instrumental breaks ("● ● ●"), so the island
    // doesn't shrink and grow between lines.
    val lyricOn by remember { derivedStateOf { lyric.value?.let { it.line.isNotEmpty() || it.gap != null } == true } }

    // Geometry: a notch hanging from the top edge (around a waterdrop camera), or a
    // floating pill (around a hole-punch camera).
    val notch = i.style == "notch"
    val sbDp = with(density) { statusBar.toDp() }
    val camW = camera?.let { with(density) { it.width.toDp() } } ?: if (notch) 26.dp else 0.dp
    val camH = camera?.let { with(density) { it.height.toDp() } } ?: if (notch) sbDp * 0.8f else 0.dp
    val w0 = if (notch) maxOf(camW + 34.dp, 72.dp) else maxOf(i.width.dp, camW + 56.dp)
    val h0 = if (notch) maxOf(sbDp, camH + 6.dp, 24.dp) else maxOf(i.height.dp, camH + 10.dp)
    val panelW = (screenW - 16.dp).coerceAtMost(440.dp)
    // Tall views keep their content below the camera row.
    val top = if (notch) camH + 6.dp else h0 - 2.dp
    val statusRoom = (screenW - 150.dp).coerceAtLeast(w0)
    // Music with lyrics: the cover and bars sit right beside the camera, and the lyric line
    // comes straight under it (not a whole status bar lower).
    val mediaRow = (if (notch) maxOf(camH + 4.dp, 22.dp) else maxOf(camH + 8.dp, 28.dp)).coerceAtMost(h0)
    val lyricRow = 25.dp
    val camGap = if (camera != null || notch) camW + 10.dp else 0.dp
    val timerOn = timer != null && i.timers
    // A call slims down a little while after it's answered ([CallSlim]), and makes room for
    // the hour when it gets that long.
    val talking = call?.takeIf { !it.incoming }?.since
    var callMini by remember(talking) { mutableStateOf(talking != null && System.currentTimeMillis() - talking >= CallSlim) }
    var callLong by remember(talking) { mutableStateOf(talking != null && System.currentTimeMillis() - talking >= 3_600_000L) }
    LaunchedEffect(talking) {
        val t = talking ?: return@LaunchedEffect
        delay((CallSlim - (System.currentTimeMillis() - t)).coerceAtLeast(0L))
        callMini = true
        delay((3_600_000L - (System.currentTimeMillis() - t)).coerceAtLeast(0L))
        callLong = true
    }
    // The tab a pull-down (or a tap) opens: the music, else where you were — but never
    // straight into Search, so the keyboard doesn't jump up by surprise.
    val pullTab = if (np != null) "music" else if (tabNow == "search") homeTab else tabNow

    /** The notch's side curves into the top edge: gentle on small views, fuller on big ones. */
    fun earOf(h: Dp) = if (!notch) 0.dp else if (h <= 60.dp) 9.dp else 15.dp

    /** Each view's content size (the notch's curves are added around it). */
    fun contentSize(v: View, t: String = tabNow): Pair<Dp, Dp> = when (v) {
        View.NONE -> 0.dp to 0.dp
        View.IDLE -> w0 to h0
        View.MEDIA -> {
            val extra = 0.dp // (a timer has its own bubble now)
            // Bubbles beside it (a message, a timer): the pill leaves them room on the screen.
            val side = maxOf(if (waitingNow != null && alert == null) 32.dp else 0.dp, if (timer != null && i.timers) 84.dp else 0.dp)
            val room = screenW - 16.dp - side * 2
            if (lyricOn) (w0 + 170.dp + extra).coerceAtMost(statusRoom + 70.dp).coerceAtMost(room) to (mediaRow + lyricRow) else (w0 + 86.dp + extra).coerceAtMost(room) to h0
        }
        View.DOWNLOAD -> (w0 + 76.dp) to h0
        View.HUD -> (w0 + 140.dp).coerceAtMost(screenW - 24.dp) to (h0 + 8.dp)
        // ("Low battery" is a longer word than "Charging".)
        View.CHARGING -> (w0 + if ((moment as? Moment.Charging)?.low == true) 196.dp else 150.dp).coerceAtMost(screenW - 24.dp) to (h0 + 8.dp)
        // (A club's cheer needs a little more room.)
        View.SAVED, View.COPIED, View.HELLO -> (w0 + if (v == View.HELLO && club != null) 200.dp else 150.dp).coerceAtMost(screenW - 24.dp) to (h0 + 8.dp)
        // A long call needn't stay big: it slims to a little phone and the time, close around
        // the camera (whatever width the island is set to).
        View.CALL -> (if (callMini) camGap + (if (callLong) 104.dp else 80.dp) else w0 + 96.dp).coerceAtMost(screenW - 24.dp) to h0
        View.TIMER -> (w0 + 96.dp).coerceAtMost(screenW - 24.dp) to h0
        // Unlocked: the face glyph turns into a tick, under the camera.
        View.UNLOCK -> (w0 + 40.dp).coerceAtMost(screenW - 24.dp) to (top + 48.dp)
        View.CALL_IN -> panelW to (top + 84.dp)
        View.DONE -> (w0 + 170.dp).coerceAtMost(screenW - 24.dp) to (top + 40.dp)
        View.DEVICE -> (w0 + 160.dp).coerceAtMost(screenW - 24.dp) to (top + 44.dp)
        View.RING -> (w0 + 180.dp).coerceAtMost(screenW - 24.dp) to (top + 50.dp)
        View.ALERT -> panelW to (top + 62.dp)
        View.SHOT -> 290.dp.coerceAtMost(screenW - 24.dp) to (top + 150.dp)
        // (+ the section's name on top and the tab bar along the bottom)
        // Never taller than the screen (a small phone, or one held sideways).
        View.OPEN -> panelW to minOf(screenH - 10.dp, (top - 12.dp + 50.dp) + when (t) {
            "alerts" -> 372.dp
            "controls" -> 393.dp
            "notes" -> 350.dp
            "clips", "search" -> 330.dp
            "apps" -> 336.dp
            "club" -> 334.dp
            "shelf" -> 214.dp
            else -> 252.dp
        })
    }

    fun fullSize(v: View, t: String = tabNow): Pair<Dp, Dp> {
        val (w, h) = contentSize(v, t)
        return if (w > 0.dp && notch) (w + earOf(h) * 2).coerceAtMost(screenW) to h else w to h
    }

    fun radiusOf(h: Dp) = when {
        notch -> if (h <= 60.dp) minOf(h * 0.45f, 16.dp) else 28.dp
        // Floating island: a pill for one row; two rows (music + lyrics) get softer
        // corners so the cover and the bars in the top row aren't cut off.
        h <= 52.dp -> h / 2
        h <= 84.dp -> 24.dp
        else -> 42.dp
    }

    val (tw, th) = fullSize(view)
    val radius = radiusOf(th)
    val earT = earOf(th)
    // Where it appears from and shrinks back into: a dot at the camera.
    val dotW = if (notch) camW.coerceAtLeast(18.dp) + 12.dp else camW.coerceAtLeast(14.dp) * 0.9f
    val dotH = if (notch) camH.coerceAtLeast(14.dp) else dotW
    val dotEar = if (notch) 6.dp else 0.dp

    // The morph: animated in px, read only in layout and draw. (Previews/screenshots
    // start at the final size.)
    val inspect = androidx.compose.ui.platform.LocalInspectionMode.current
    val aw = remember { Animatable(if (inspect) with(density) { tw.toPx() } else 0f, 0.5f) }
    val ah = remember { Animatable(if (inspect) with(density) { th.toPx() } else 0f, 0.5f) }
    val ar = remember { Animatable(if (inspect) with(density) { radius.toPx() } else 0f, 0.5f) }
    val ae = remember { Animatable(if (inspect) with(density) { earT.toPx() } else 0f, 0.5f) }
    val vis = remember { Animatable(if (inspect) 1f else 0f) }
    val glow = with(density) { 14.dp.toPx() }
    val stretchRoom = with(density) { 48.dp.toPx() }
    val win = remember { floatArrayOf(0f, 0f) }
    // Touch feel: a little squish when pressed, a nudge sideways.
    val press = remember { Animatable(0f) }
    val pull = remember { Animatable(0f) }
    val side = remember { Animatable(0f) }
    val feelScope = androidx.compose.runtime.rememberCoroutineScope()
    // Pulling the island open with a finger: the finger drives the size.
    // A finger is down on the hidden island: the window is made ready before it moves.
    var armed by remember { mutableStateOf(false) }
    val camX = camera?.let { it.centerX - it.screenWidth / 2 }
    val x = if (i.autoPosition && camX != null) camX else with(density) { i.offsetX.dp.roundToPx() }
    val y = when {
        i.lower -> statusBar + with(density) { 4.dp.roundToPx() }
        notch -> 0
        i.autoPosition && camera != null -> (camera.centerY - with(density) { h0.roundToPx() } / 2).coerceAtLeast(0)
        else -> with(density) { i.offsetY.dp.roundToPx() }
    }
    val grab by IslandEvents.grab.collectAsState()
    // Hidden: an invisible spot at the camera still opens the island (tap / pull down).
    val zone = view == View.NONE && i.enabled && !hidden && i.tapZone
    val touchable = view != View.NONE || zone
    // Clipboard (to read it) and Search (to type) need the keyboard focus.
    val typing by IslandEvents.typing.collectAsState()
    val focusable = (view == View.OPEN && (tabNow == "clips" || typing)) || grab
    val openPx = with(density) { fullSize(View.OPEN, pullTab).let { (w, h) -> floatArrayOf(w.toPx(), h.toPx(), radiusOf(h).toPx(), earOf(h).toPx()) } }
    val dotPx = with(density) { floatArrayOf(dotW.toPx(), dotH.toPx(), if (notch) dotH.toPx() * 0.5f else dotH.toPx() / 2, dotEar.toPx()) }

    // A message came while music (or a timer, or a call) is up: it shows in full, then a
    // little bubble splits off beside the pill with the app's icon, until you look at it.
    val waiting by Notifs.waiting.collectAsState()
    val waitingCount by Notifs.waitingCount.collectAsState()
    val busy = view == View.MEDIA || view == View.TIMER || view == View.CALL || view == View.DOWNLOAD
    val bubbleOn = waiting != null && alert == null && busy
    val bubD = if (notch) (h0 - 6.dp).coerceAtLeast(22.dp) else (h0 - 4.dp).coerceAtLeast(24.dp)
    val bubGap = 7.dp
    // A timer running with the music: it splits off to the left as its own little capsule.
    val timerBubbleOn = view == View.MEDIA && timer != null && i.timers
    val timerW = 76.dp
    val bubExtra = with(density) {
        2f * maxOf(if (bubbleOn) (bubD + bubGap).toPx() else 0f, if (timerBubbleOn) (timerW + bubGap).toPx() else 0f)
    }
    val bub = remember { Animatable(if (inspect && bubbleOn) 1f else 0f) }
    LaunchedEffect(bubbleOn) { bub.animateTo(if (bubbleOn) 1f else 0f, spring(dampingRatio = 0.62f, stiffness = 260f)) }
    val tbub = remember { Animatable(if (inspect && timerBubbleOn) 1f else 0f) }
    LaunchedEffect(timerBubbleOn) { tbub.animateTo(if (timerBubbleOn) 1f else 0f, spring(dampingRatio = 0.62f, stiffness = 260f)) }
    // Seen: the island was opened, or it came when nothing else was up (so it was seen in full).
    LaunchedEffect(open) {
        if (open) {
            Notifs.seen()
            Notifs.alert.value = null
        }
    }
    LaunchedEffect(alert, busy, waiting) { if (alert == null && !busy && waiting != null) Notifs.seen() }
    LaunchedEffect(waiting) {
        if (waiting != null) {
            delay(15 * 60_000L)
            Notifs.seen()
        }
    }

    val glowNeed = !notch && i.beatGlow && np?.playing == true && (view == View.MEDIA || view == View.OPEN)
    // A new message while one is showing: the island gives a little bounce as it slides in.
    val bump = remember { Animatable(0f) }
    var lastAlert by remember { mutableStateOf("") }
    LaunchedEffect(alert?.id) {
        val id = alert?.id ?: return@LaunchedEffect
        val was = lastAlert
        lastAlert = id
        if (was.isEmpty() || view != View.ALERT) return@LaunchedEffect
        bump.animateTo(1f, tween(110))
        bump.animateTo(0f, spring(dampingRatio = 0.45f, stiffness = 420f))
    }
    LaunchedEffect(alert == null) { if (alert == null) lastAlert = "" }

    LaunchedEffect(tw, th, radius, earT, x, y, touchable, focusable, armed, bubbleOn, timerBubbleOn, glowNeed) {
        val (twp, thp) = with(density) { tw.toPx() to th.toPx() }
        val (rp, ep) = with(density) { radius.toPx() to earT.toPx() }
        // The width that fits every shape (see TouchArea).
        val wide = (openPx[0] + glow * 2).toInt()
        // A finger is on it: keep the window big enough for the whole pull, nothing else.
        if (armed && twp == 0f) {
            win[0] = maxOf(win[0], openPx[0] + glow * 2, aw.value + glow * 2)
            win[1] = maxOf(win[1], openPx[1] + glow + stretchRoom, ah.value + glow)
            onWindow(WindowSpec(win[0].toInt(), win[1].toInt(), x, y, true, false, fast = true, wide = wide))
            // Safety: a touch that never finished must not leave an invisible window behind.
            if (armed) {
                delay(2500)
                armed = false
            }
            return@LaunchedEffect
        }
        val hiding = twp == 0f
        // Appearing from nothing: start as a dot at the camera.
        if (!hiding && aw.value == 0f && !inspect) {
            aw.snapTo(dotPx[0]); ah.snapTo(dotPx[1]); ar.snapTo(dotPx[2]); ae.snapTo(dotPx[3]); vis.snapTo(0f)
        }
        // Grow the window first (so nothing is cut off), then animate, then fit it.
        val gw = maxOf(twp, aw.value) + glow * 2 + bubExtra
        val gh = maxOf(thp, ah.value) + glow
        var grew = false
        if (gw > win[0] || gh > win[1]) {
            grew = true
            win[0] = maxOf(gw, win[0]); win[1] = maxOf(gh, win[1])
        }
        if (aw.value > 0f || twp > 0f) onWindow(WindowSpec(win[0].toInt(), win[1].toInt(), x, y, touchable, focusable, fast = true, wide = wide))
        // Let the bigger window reach the screen before moving (no clipped edges).
        if (grew && !inspect) {
            androidx.compose.runtime.withFrameNanos { }
            androidx.compose.runtime.withFrameNanos { }
        }
        if (hiding) {
            // Back into the camera: it shrinks toward the camera and fades out on the way,
            // gone before it gets small — no dot or ring is ever left on screen.
            if (aw.value > 0f && vis.value > 0f) coroutineScope {
                val shrink = launch {
                    launch { aw.animateTo(dotPx[0], Shrink) }
                    launch { ah.animateTo(dotPx[1], Shrink) }
                    launch { ar.animateTo(dotPx[2], Shrink) }
                    launch { ae.animateTo(dotPx[3], Shrink) }
                    launch { side.animateTo(0f, Shrink) }
                }
                vis.animateTo(0f, tween(180, easing = LinearEasing))
                shrink.cancel()
            }
            aw.snapTo(0f); ah.snapTo(0f); ar.snapTo(0f); ae.snapTo(0f); vis.snapTo(0f); side.snapTo(0f)
        } else coroutineScope {
            launch { vis.animateTo(1f, tween(110)) }
            launch { aw.animateTo(twp, Morph) }
            launch { ah.animateTo(thp, Morph) }
            launch { ar.animateTo(rp, Morph) }
            launch { ae.animateTo(ep, Morph) }
        }
        if (hiding) {
            // Fully hidden: a small invisible window at the camera (touch to open), or none.
            val zw = if (zone) (dotPx[0] + with(density) { 40.dp.toPx() }) else 1f
            val zh = if (zone) maxOf(dotPx[1], with(density) { 28.dp.toPx() }) else 1f
            win[0] = zw; win[1] = zh
            onWindow(WindowSpec(zw.toInt(), zh.toInt(), x, y, zone, false, fast = false))
        } else {
            // The bubble going away: let it slip back into the pill before the window narrows.
            if (!bubbleOn && bub.value > 0.02f) androidx.compose.runtime.snapshotFlow { bub.value }.first { it <= 0.02f }
            if (!timerBubbleOn && tbub.value > 0.02f) androidx.compose.runtime.snapshotFlow { tbub.value }.first { it <= 0.02f }
            // Settled: the window is just the island (and its bubbles), so a touch beside it goes
            // to the app underneath. Room for the glow only when it's glowing.
            val mx = if (glowNeed) glow else with(density) { 4.dp.toPx() }
            val my = if (glowNeed) glow else with(density) { 3.dp.toPx() }
            win[0] = twp + mx * 2 + bubExtra
            win[1] = thp + my
            onWindow(WindowSpec(win[0].toInt(), win[1].toInt(), x, y, touchable, focusable, fast = false, wide = wide))
        }
    }

    // Beat glow (drawn, no recomposition).
    val glowOn = i.beatGlow && np?.playing == true && (view == View.MEDIA || view == View.OPEN)
    DisposableEffect(glowOn) {
        if (glowOn) Beat.acquire(ctx)
        onDispose { if (glowOn) Beat.release() }
    }
    val level = Beat.level.collectAsState()
    val lowEnd = com.nortch.app.util.Device.low
    val tint = (club?.glow ?: np?.color)?.let { Color(it) } ?: Color.White
    // Its thin edge: plain light, or the club's colours.
    val edge = remember(club) { club?.let { c -> androidx.compose.ui.graphics.Brush.horizontalGradient(c.edge.map { Color(it).copy(alpha = 0.95f) }) } }
    val view0 = androidx.compose.ui.platform.LocalView.current

    // What a finger does, wired to the island's state (one handler, never restarted mid-touch).
    val ctl = remember { PullCtl() }
    ctl.view = view
    ctl.open = open
    ctl.swipeTracks = i.swipeTracks
    ctl.homeTab = pullTab
    ctl.shape = { floatArrayOf(aw.value, ah.value) }
    ctl.onArm = { on -> armed = on }
    // One simple swipe down opens the whole island: it springs straight from the camera (or
    // the pill) to full size — nothing half-open trailing under the finger.
    ctl.onSwipeOpen = {
        Haptics.tick(view0)
        armed = false
        IslandEvents.open(pullTab)
    }
    // Volume or brightness showing: slide a finger along the island to change it right there.
    ctl.onHudStart = {
        val h = IslandEvents.moment.value as? Moment.Hud
        ctl.hudKind = h?.kind ?: ""
        ctl.hudStart = h?.level ?: 0f
        ctl.hudWidth = with(density) { contentSize(View.HUD).first.toPx() * 0.85f }
        if (ctl.hudKind == "volume") SystemControls.sync(ctx, android.media.AudioManager.STREAM_MUSIC)
    }
    ctl.onHudDrag = { dx ->
        val lv = (ctl.hudStart + dx / ctl.hudWidth.coerceAtLeast(1f)).coerceIn(0f, 1f)
        when (ctl.hudKind) {
            "volume" -> {
                IslandEvents.show(Moment.Hud("volume", SystemControls.setVolume(ctx, android.media.AudioManager.STREAM_MUSIC, lv)))
            }
            "brightness" -> if (SystemControls.canSetBrightness(ctx)) {
                SystemControls.setBrightness(ctx, lv)
                IslandEvents.show(Moment.Hud("brightness", lv))
            }
        }
    }

    // The Real Madrid design: its cards and app icons, for everything inside the island.
    val kitLook = if (club?.retro == true) KitLook.of(s.kit) else null
    androidx.compose.runtime.CompositionLocalProvider(LocalKit provides kitLook, com.nortch.app.ui.common.LocalIconKit provides kitLook?.icons?.takeIf { s.kitIcons }) {
    Box(
        Modifier.fillMaxSize().islandGestures(ctl, press, side, feelScope, with(density) { 4.dp.toPx() }),
        contentAlignment = Alignment.TopCenter,
    ) {
        Box(
            Modifier
                .layout { m, _ ->
                    val wpx = aw.value.toInt().coerceAtLeast(0)
                    val hpx = (ah.value + pull.value).toInt().coerceAtLeast(0)
                    val p = m.measure(androidx.compose.ui.unit.Constraints.fixed(wpx, hpx))
                    layout(wpx, hpx) { p.place(0, 0) }
                }
                .graphicsLayer {
                    alpha = vis.value
                    if (!notch) {
                        shape = RoundedCornerShape(ar.value)
                        clip = true
                    }
                    val sq = 1f - 0.035f * press.value + 0.03f * bump.value
                    scaleX = sq
                    scaleY = sq
                    transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 0f)
                    translationX = side.value
                    // The coloured shadow glow (floating style); lighter phones get a drawn edge instead.
                    val l = if (glowOn && !notch && !lowEnd) level.value else 0f
                    shadowElevation = if (l > 0.05f) (6f + 26f * l) * density.density else 0f
                    ambientShadowColor = tint
                    spotShadowColor = tint
                }
                .then(
                    if (notch) Modifier.drawWithContent {
                        val path = notchPath(size.width, size.height, ar.value, ae.value)
                        drawPath(path, Color.Black)
                        val l = if (glowOn) level.value else 0f
                        if (l > 0.05f) drawPath(path, tint.copy(alpha = 0.25f + 0.6f * l), style = Stroke((1.5f + 2.5f * l).dp.toPx()))
                        drawContent()
                        // Over what's inside, so the edge runs unbroken round the corners (but not along the screen's own edge).
                        if (l <= 0.05f && (edge != null || i.outline)) {
                            val wide = (if (edge != null) 1.5.dp else 1.1.dp).toPx()
                            clipRect(left = -wide, top = wide, right = size.width + wide, bottom = size.height + wide) {
                                if (edge != null) drawPath(path, edge, style = Stroke(wide)) else drawPath(path, Color.White.copy(alpha = 0.2f), style = Stroke(wide))
                            }
                        }
                    } else Modifier.background(Color.Black).drawWithContent {
                        drawContent()
                        val r = androidx.compose.ui.geometry.CornerRadius(ar.value)
                        val l = if (glowOn && lowEnd) level.value else 0f
                        if (l > 0.05f) drawRoundRect(tint.copy(alpha = 0.25f + 0.6f * l), cornerRadius = r, style = Stroke((1.5f + 2.5f * l).dp.toPx()))
                        else if (edge != null) drawRoundRect(edge, cornerRadius = r, style = Stroke(1.6.dp.toPx()))
                        else if (i.outline) drawRoundRect(Color.White.copy(alpha = 0.22f), cornerRadius = r, style = Stroke(1.2.dp.toPx()))
                    }
                ),
            contentAlignment = Alignment.TopCenter,
        ) {
          androidx.compose.runtime.CompositionLocalProvider(LocalCamGap provides camGap) {
          Box(
              if (notch) Modifier.fillMaxSize().graphicsLayer {
                  // Content stays inside the notch's walls (the curves are only drawn).
                  shape = InnerNotch(ae.value, ar.value)
                  clip = true
              } else Modifier.fillMaxSize(),
              contentAlignment = Alignment.TopCenter,
          ) {
            AnimatedContent(
                view,
                modifier = Modifier.fillMaxSize(),
                transitionSpec = {
                    (fadeIn(tween(220, delayMillis = 60)) + scaleIn(initialScale = 0.94f, animationSpec = tween(300, delayMillis = 30), transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 0f))) togetherWith fadeOut(tween(80)) using null
                },
                contentAlignment = Alignment.TopCenter,
                label = "island",
            ) { v ->
                // Every view is laid out once at its own final size and revealed by the
                // morph — nothing reflows while the island grows or shrinks.
                val (cw, ch) = contentSize(v)
                Box(Modifier.wrapContentSize(Alignment.TopCenter, unbounded = true).size(cw, ch)) {
                    when (v) {
                        View.MEDIA -> np?.let { MediaCompact(it, lyric, track, if (lyricOn) mediaRow else h0, if (notch) 7.dp else 13.dp, club) }
                        View.OPEN -> IslandPanel(np, tabNow, top, track, lyric, club)
                        View.HUD -> (moment as? Moment.Hud)?.let { HudView(it) }
                        View.CHARGING -> (moment as? Moment.Charging)?.let { ChargingView(it.level, it.low) }
                        View.DEVICE -> (moment as? Moment.Device)?.let { Box(Modifier.padding(top = (top - 6.dp).coerceAtLeast(0.dp))) { DeviceView(it) } }
                        View.RING -> Box(Modifier.padding(top = (top - 6.dp).coerceAtLeast(0.dp))) { RingView() }
                        View.SHOT -> (moment as? Moment.Shot)?.let { Box(Modifier.padding(top = top - 8.dp)) { ShotView(it) } }
                        View.SAVED -> (moment as? Moment.Saved)?.let { SmallMoment(Icons.Rounded.Inventory2, if (it.count > 0) "Saved" else "Not saved", if (it.count > 0) "Shelf" else "") }
                        View.COPIED -> (moment as? Moment.Copied)?.let { m -> CopiedView(m) }
                        View.ALERT -> AnimatedContent(
                            alert,
                            contentKey = { it?.id },
                            transitionSpec = {
                                (androidx.compose.animation.slideInVertically(spring(dampingRatio = 0.82f, stiffness = 420f)) { it / 3 } + fadeIn(tween(200, 40))) togetherWith
                                    (androidx.compose.animation.slideOutVertically(tween(200)) { -it / 4 } + fadeOut(tween(140))) using null
                            },
                            label = "alert",
                        ) { a -> if (a != null) AlertView(a, top) }
                        View.HELLO -> if (club != null) ClubHello(club) else SmallMoment(Icons.Rounded.CheckCircle, "Nortch", "is on", Color(0xFF30D158))
                        View.CALL_IN -> call?.let { Box(Modifier.padding(top = top - 6.dp)) { IncomingCall(it) } }
                        View.CALL -> call?.let { OngoingCall(it, callMini) }
                        View.UNLOCK -> Box(Modifier.fillMaxSize().padding(top = (top - 2.dp).coerceAtLeast(0.dp)), contentAlignment = Alignment.TopCenter) { FaceUnlock(club?.let { Color(it.glow) } ?: Color(0xFF30D158)) }
                        View.TIMER -> timer?.let { TimerCompact(it) }
                        View.DOWNLOAD -> progress?.let { DownloadCompact(it) }
                        View.DONE -> progress?.let { Box(Modifier.padding(top = top - 6.dp)) { DoneView(it) } }
                        View.IDLE -> Box(Modifier.fillMaxSize().padding(horizontal = if (notch) 7.dp else 12.dp), contentAlignment = Alignment.CenterStart) {
                            if (club != null) com.nortch.app.ui.common.ClubBadge(club, h0 * 0.5f)
                            // (On the camera's other side: how many European Cups.)
                            if (club?.retro == true) Text(
                                "${com.nortch.app.madrid.HONOURS[0].count}", color = Color.White, fontSize = with(density) { (h0 * 0.42f).toSp() }, fontWeight = FontWeight.Bold,
                                fontFamily = com.nortch.app.madrid.MadridFont, maxLines = 1, modifier = Modifier.align(Alignment.CenterEnd),
                            )
                        }
                        else -> Box(Modifier.fillMaxSize())
                    }
                }
            }
          }
          }
        }
        // The timer, split off to the left of the music.
        val shownTimer = remember { mutableStateOf<com.nortch.app.media.TimerInfo?>(null) }
        if (timerBubbleOn) shownTimer.value = timer
        val tm = shownTimer.value
        if (tm != null && (timerBubbleOn || tbub.value > 0.01f)) {
            Box(
                Modifier
                    .graphicsLayer {
                        val w = timerW.toPx()
                        translationX = -(aw.value / 2f - w / 2f + (bubGap.toPx() + w) * tbub.value) + side.value
                        translationY = if (notch) 3.dp.toPx() else (h0.toPx() - bubD.toPx()) / 2f
                        val sc = 0.5f + 0.5f * tbub.value
                        scaleX = sc
                        scaleY = sc
                        alpha = tbub.value.coerceIn(0f, 1f)
                    }
                    .size(width = timerW, height = bubD)
                    .clip(RoundedCornerShape(bubD / 2))
                    .background(Color.Black)
                    .then(if (i.outline) Modifier.border(1.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(bubD / 2)) else Modifier)
                    .combinedClickable(onClick = {
                        Haptics.tick(view0)
                        openTimer(tm)
                    }),
                contentAlignment = Alignment.Center,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Timer, null, tint = TimerOrange, modifier = Modifier.size(13.dp))
                    Spacer(Modifier.width(4.dp))
                    TimerText(tm)
                }
            }
        }
        // The message bubble, split off to the right of the pill.
        val shownWaiting = remember { mutableStateOf<com.nortch.app.media.Alert?>(null) }
        if (waiting != null) shownWaiting.value = waiting
        val wa = shownWaiting.value
        if (wa != null && (bubbleOn || bub.value > 0.01f)) {
            val app = remember(wa.pkg) { Apps.list.value.firstOrNull { it.pkg == wa.pkg } }
            Box(
                Modifier
                    .graphicsLayer {
                        val d = bubD.toPx()
                        translationX = aw.value / 2f - d / 2f + (bubGap.toPx() + d) * bub.value + side.value
                        translationY = if (notch) 3.dp.toPx() else (h0.toPx() - d) / 2f
                        val sc = 0.5f + 0.5f * bub.value
                        scaleX = sc
                        scaleY = sc
                        alpha = bub.value.coerceIn(0f, 1f)
                    }
                    .size(bubD),
            ) {
                Box(
                    Modifier.fillMaxSize().clip(CircleShape).background(Color.Black)
                        .then(if (i.outline) Modifier.border(1.dp, Color.White.copy(alpha = 0.2f), CircleShape) else Modifier)
                        .combinedClickable(
                            onClick = {
                                // The bubble melts back in and the island grows into the message;
                                // a tap on that opens it.
                                Haptics.tick(view0)
                                Notifs.alert.value = wa.copy(id = wa.id + "+", hold = 7000, count = waitingCount.coerceAtLeast(1), came = System.currentTimeMillis())
                            },
                            onLongClick = {
                                Haptics.press(view0)
                                Notifs.seen()
                                com.nortch.app.media.NotifHistory.newestFor(wa.key)?.let { IslandEvents.replyTo.value = it.id }
                                IslandEvents.open("alerts")
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    val pic = wa.icon
                    when {
                        app != null -> com.nortch.app.ui.common.AppIconImage(app, bubD * 0.64f, "circle")
                        pic != null -> Image(pic, null, Modifier.size(bubD * 0.7f).clip(CircleShape), contentScale = ContentScale.Crop)
                        else -> Icon(Icons.Rounded.NotificationsActive, null, tint = Color.White, modifier = Modifier.size(bubD * 0.5f))
                    }
                }
                // More than one: how many.
                if (waitingCount > 1) Box(
                    Modifier.align(Alignment.TopEnd).offset(x = 4.dp, y = (-2).dp).size(15.dp).clip(CircleShape).background(Color(0xFFFF3B30)),
                    contentAlignment = Alignment.Center,
                ) { Text(if (waitingCount > 9) "9+" else "$waitingCount", color = Color.White, fontSize = 8.5.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
            }
        }
    }
    @Suppress("UNUSED_EXPRESSION") abs(0)
    }
}

private fun mix(a: Float, b: Float, t: Float) = a + (b - a) * t

/** The notch's inside: between its walls, with the same rounded bottom corners. */
private class InnerNotch(private val ear: Float, private val r: Float) : Shape {
    override fun createOutline(size: androidx.compose.ui.geometry.Size, layoutDirection: androidx.compose.ui.unit.LayoutDirection, density: androidx.compose.ui.unit.Density): androidx.compose.ui.graphics.Outline {
        val e = ear.coerceAtMost(size.width / 4)
        val rr = r.coerceAtMost(minOf((size.width - 2 * e) / 2, size.height)).coerceAtLeast(0f)
        val zero = androidx.compose.ui.geometry.CornerRadius.Zero
        val c = androidx.compose.ui.geometry.CornerRadius(rr)
        return androidx.compose.ui.graphics.Outline.Rounded(androidx.compose.ui.geometry.RoundRect(e, 0f, size.width - e, size.height, zero, zero, c, c))
    }
}

/**
 * A notch hanging from the top edge, iPhone-smooth: the sides flow into the top edge
 * with S-curves, and the bottom corners are continuous (squircle-like) curves.
 */
private fun notchPath(w: Float, h: Float, r: Float, ear: Float): androidx.compose.ui.graphics.Path {
    val e = ear.coerceAtMost(w / 4).coerceAtMost(h * 0.7f)
    // A continuous corner starts its curve earlier than a circle would and eases in.
    val rr = (r * 1.25f).coerceAtMost(minOf((w - 2 * e) / 2, h - e * 0.5f)).coerceAtLeast(0f)
    val k = 0.64f
    return androidx.compose.ui.graphics.Path().apply {
        moveTo(0f, 0f)
        cubicTo(e * 0.62f, 0f, e, e * 0.38f, e, e)
        lineTo(e, h - rr)
        cubicTo(e, h - rr * (1 - k), e + rr * (1 - k), h, e + rr, h)
        lineTo(w - e - rr, h)
        cubicTo(w - e - rr * (1 - k), h, w - e, h - rr * (1 - k), w - e, h - rr)
        lineTo(w - e, e)
        cubicTo(w - e, e * 0.38f, w - e * 0.62f, 0f, w, 0f)
        close()
    }
}

/** What the island's gesture handler needs (updated every composition, read at touch time). */
private class PullCtl {
    var view: View = View.NONE
    var open = false
    var swipeTracks = true
    var onArm: (Boolean) -> Unit = {}
    var onSwipeOpen: () -> Unit = {}
    var homeTab = "apps"
    var onHudStart: () -> Unit = {}
    var shape: () -> FloatArray = { floatArrayOf(0f, 0f) }
    var onHudDrag: (Float) -> Unit = {}
    var hudKind = ""
    var hudStart = 0f
    var hudWidth = 1f
}

/** Tap, hold, pull and swipes on the island. */
private fun Modifier.islandGestures(
    ctl: PullCtl,
    press: Animatable<Float, *>,
    side: Animatable<Float, *>,
    scope: kotlinx.coroutines.CoroutineScope,
    maxNudge: Float,
): Modifier = composed {
    val ctx = LocalContext.current
    val view0 = androidx.compose.ui.platform.LocalView.current
    pointerInput(Unit) {
        val slop = viewConfiguration.touchSlop
        val soft = spring<Float>(dampingRatio = 0.55f, stiffness = 500f)
        val compact = setOf(View.NONE, View.IDLE, View.MEDIA, View.TIMER, View.CALL, View.DOWNLOAD)
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val view = ctl.view
            val open = ctl.open
            // Only the island itself is the touch area: a touch in the space beside it (or in
            // the gap to a bubble, which has its own taps) does nothing.
            if (view != View.NONE && !open) {
                val sh = ctl.shape()
                val left = (size.width - sh[0]) / 2f
                val within = down.position.x >= left - slop / 2 && down.position.x <= left + sh[0] + slop / 2 && down.position.y <= sh[1] + slop / 2
                if (!within) return@awaitEachGesture
            }
            // Screen positions: the window grows when a touch starts on the hidden island,
            // which shifts positions inside it — the screen's own don't move.
            val raw = RawTouch.valid
            val x0 = if (raw) RawTouch.x else down.position.x
            val y0 = if (raw) RawTouch.y else down.position.y
            fun at(c: androidx.compose.ui.input.pointer.PointerInputChange) = if (raw) androidx.compose.ui.geometry.Offset(RawTouch.x, RawTouch.y) else c.position
            // See-through glass: take the screen now, before the island covers any of it.
            if (!open && GlassCapture.active.value) GlassCapture.snap()
            // Hidden: get the window ready now, before the finger moves (no lag).
            if (view == View.NONE) ctl.onArm(true)
            // A little squish under the finger (not on the open island: its buttons answer instead).
            else if (view != View.OPEN) scope.launch { press.animateTo(1f, tween(90)) }
            val vt = androidx.compose.ui.input.pointer.util.VelocityTracker()
            vt.addPosition(down.uptimeMillis, androidx.compose.ui.geometry.Offset(x0, y0))
            var dx = 0f
            var dy = 0f
            // 0 = lifted, 1 = moved past the slop, 2 = taken by something else, null = held (long press).
            val first = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                var res = 2
                while (true) {
                    val ev = awaitPointerEvent()
                    val c = ev.changes.firstOrNull { it.id == down.id } ?: break
                    val p = at(c)
                    vt.addPosition(c.uptimeMillis, p)
                    dx = p.x - x0
                    dy = p.y - y0
                    if (c.changedToUp()) {
                        // A button or the bubble took this tap: it isn't also a tap on the island.
                        res = if (c.isConsumed) 2 else 0
                        break
                    }
                    if (c.isConsumed) break
                    if (abs(dx) > slop || abs(dy) > slop) {
                        res = 1
                        break
                    }
                    if (view in compact && view != View.NONE) {
                        val nudge = (dx * 0.12f).coerceIn(-maxNudge, maxNudge)
                        scope.launch { side.snapTo(nudge) }
                    }
                }
                res
            }
            scope.launch { press.animateTo(0f, soft) }
            // A swipe down (just past the touch slop) opens the whole island at once.
            // (From the hidden camera spot a slanted swipe counts too: sideways does nothing there.)
            val downward = dy > 0 && (if (view == View.NONE) dy * 2f > abs(dx) else dy > abs(dx))
            if (first == 1 && downward && !open && view in compact) {
                ctl.onSwipeOpen()
                // The rest of this touch belongs to the opening: let it run out.
                while (true) {
                    val ev = awaitPointerEvent()
                    val c = ev.changes.firstOrNull { it.id == down.id } ?: break
                    c.consume()
                    if (c.changedToUp() || !c.pressed) break
                }
                return@awaitEachGesture
            }
            // Volume / brightness showing: slide along it to change the level.
            if (first == 1 && view == View.HUD && abs(dx) >= abs(dy)) {
                ctl.onHudStart()
                var tick = 0
                while (true) {
                    val ev = awaitPointerEvent()
                    val c = ev.changes.firstOrNull { it.id == down.id } ?: break
                    c.consume()
                    val ddx = at(c).x - x0
                    ctl.onHudDrag(ddx)
                    // A soft tick every few steps, so the finger feels the level move.
                    val step = (ddx / (slop * 2.5f)).toInt()
                    if (step != tick) {
                        tick = step
                        Haptics.tick(view0)
                    }
                    if (c.changedToUp()) break
                }
                return@awaitEachGesture
            }
            // Other moves: follow the finger until it lifts.
            if (first == 1) {
                while (true) {
                    val ev = awaitPointerEvent()
                    val c = ev.changes.firstOrNull { it.id == down.id } ?: break
                    val p = at(c)
                    vt.addPosition(c.uptimeMillis, p)
                    dx = p.x - x0
                    dy = p.y - y0
                    if (view in compact && view != View.NONE) {
                        val nudge = (dx * 0.12f).coerceIn(-maxNudge, maxNudge)
                        scope.launch { side.snapTo(nudge) }
                    }
                    if (c.changedToUp() || c.isConsumed) break
                }
            }
            scope.launch { side.animateTo(0f, soft) }
            if (view == View.NONE && first != 0) ctl.onArm(false)
            // Held still: long press.
            if (first == null) {
                Haptics.press(view0)
                when (view) {
                    View.MEDIA -> MediaHub.openApp(ctx)
                    View.IDLE -> IslandEvents.open("apps")
                    View.ALERT -> {
                        // Hold a message to answer it.
                        val a = Notifs.alert.value
                        Notifs.alert.value = null
                        Notifs.seen()
                        a?.let { com.nortch.app.media.NotifHistory.newestFor(it.key) }?.let { IslandEvents.replyTo.value = it.id }
                        IslandEvents.open("alerts")
                    }
                    else -> {}
                }
                while (true) {
                    val ev = awaitPointerEvent()
                    if (ev.changes.all { it.changedToUp() }) break
                }
                ctl.onArm(false)
                return@awaitEachGesture
            }
            if (first == 2) return@awaitEachGesture
            if (first == 1) {
                // Sideways swipe on the music: next / previous song.
                if (abs(dx) > abs(dy) && abs(dx) > slop * 3) {
                    if (view == View.MEDIA && ctl.swipeTracks) {
                        Haptics.tick(view0)
                        if (dx < 0) MediaHub.next() else MediaHub.previous()
                    }
                    return@awaitEachGesture
                }
                // Swipe up: close it, or put a message/moment away (music stays while it plays).
                if (dy < -slop * 2) when (view) {
                    View.OPEN -> IslandEvents.close()
                    View.MEDIA, View.TIMER, View.CALL, View.DOWNLOAD -> {}
                    View.ALERT -> Notifs.alert.value = null
                    View.DONE -> Notifs.progress.value = null
                    View.RING -> IslandTimer.hush(ctx)
                    else -> IslandEvents.moment.value = null
                }
                return@awaitEachGesture
            }
            // A tap.
            when (view) {
                // Hidden: a touch alone never opens it (only a pull does), so stray taps near
                // the camera don't pop it open.
                View.NONE -> ctl.onArm(false)
                View.IDLE -> {
                    Haptics.tick(view0)
                    IslandEvents.open(ctl.homeTab)
                }
                View.HUD -> {
                    Haptics.tick(view0)
                    IslandEvents.moment.value = null
                    IslandEvents.open("controls")
                }
                View.MEDIA -> {
                    Haptics.tick(view0)
                    IslandEvents.open("music")
                }
                View.ALERT -> Notifs.alert.value?.let {
                    Notifs.open(it)
                    Notifs.alert.value = null
                    Notifs.seen()
                }
                View.DOWNLOAD, View.DONE -> Notifs.progress.value?.let { p ->
                    ctx.packageManager.getLaunchIntentForPackage(p.pkg)?.let { ctx.startActivity(it.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    if (p.done) Notifs.progress.value = null
                }
                View.SAVED -> IslandEvents.open("shelf")
                View.CALL, View.CALL_IN -> Notifs.call.value?.let { Notifs.send(it.open) }
                View.TIMER -> (IslandTimer.now.value ?: Notifs.timer.value)?.let { openTimer(it) }
                View.RING -> {
                    Haptics.tick(view0)
                    IslandTimer.hush(ctx)
                }
                else -> {}
            }
        }
    }
}

/** The island coming on (or a club just chosen): its badge and its cheer. */
@Composable
private fun ClubHello(c: com.nortch.app.data.Club) {
    Split(
        { com.nortch.app.ui.common.ClubBadge(c, 22.dp) },
        { Text(if (c.retro) c.cheer.uppercase() else c.cheer, color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, fontFamily = if (c.retro) com.nortch.app.madrid.MadridFont else null, maxLines = 1, overflow = TextOverflow.Ellipsis) },
    )
}

/** A timer tapped: its Clock app, or for the island's own, the Controls tab where it's set. */
private fun openTimer(t: com.nortch.app.media.TimerInfo) {
    if (t.open != null) Notifs.send(t.open) else if (t.pkg.isEmpty()) IslandEvents.open("controls")
}

/** Time's up: a swinging bell and a Stop button. */
@Composable
private fun RingView() {
    val ctx = LocalContext.current
    val swing = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        // A few swings, a rest, again (not a frame-by-frame loop for the whole ring).
        while (true) {
            Awake.hold()
            repeat(3) {
                swing.animateTo(16f, tween(90))
                swing.animateTo(-16f, tween(150))
            }
            swing.animateTo(0f, tween(110))
            delay(700)
        }
    }
    Row(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.NotificationsActive, null, tint = TimerOrange, modifier = Modifier.size(24.dp).graphicsLayer {
            rotationZ = swing.value
            transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 0.1f)
        })
        Spacer(Modifier.width(11.dp))
        Text("Time's up", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, modifier = Modifier.weight(1f))
        Box(Modifier.height(32.dp).clip(RoundedCornerShape(16.dp)).background(TimerOrange).clickable { IslandTimer.hush(ctx) }.padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
            Text("Stop", color = Color.Black, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
        }
    }
}

/** Earbuds, headphones or a speaker came or went. */
@Composable
private fun DeviceView(d: Moment.Device) {
    val green = Color(0xFF30D158)
    Row(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.Headphones, null, tint = if (d.on) Color.White else Color.White.copy(alpha = 0.5f), modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(11.dp))
        Column(Modifier.weight(1f)) {
            Text(d.name, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(if (d.on) "Connected" else "Disconnected", color = if (d.on) green else Color.White.copy(alpha = 0.55f), fontSize = 12.sp, maxLines = 1)
        }
        if (d.on && d.battery >= 0) Text("${d.battery}%", color = if (d.battery <= 20) Color(0xFFFF453A) else green, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }
}

/* ---------------- calls & timers ---------------- */

private val CallGreen = Color(0xFF30D158)

/** How long an answered call stays full size before it slims down. */
private const val CallSlim = 8_000L
private val CallRed = Color(0xFFFF3B30)

@Composable
private fun IncomingCall(c: com.nortch.app.media.CallInfo) {
    val s by Prefs.settings.collectAsState()
    val app = remember(c.pkg) { Apps.list.value.firstOrNull { it.pkg == c.pkg } }
    Row(Modifier.fillMaxSize().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        if (c.icon != null) Image(c.icon, null, Modifier.size(46.dp).clip(CircleShape), contentScale = ContentScale.Crop)
        else if (app != null) com.nortch.app.ui.common.AppIconImage(app, 46.dp, s.iconShape)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(app?.label ?: "Incoming call", color = Color.White.copy(alpha = 0.55f), fontSize = 12.sp, maxLines = 1)
            Text(c.name, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        CallButton(Icons.Rounded.CallEnd, CallRed) { Notifs.send(c.decline) }
        Spacer(Modifier.width(12.dp))
        if (c.answer != null) CallButton(Icons.Rounded.Call, CallGreen) { Notifs.send(c.answer) }
    }
}

@Composable
private fun CallButton(icon: ImageVector, bg: Color, onClick: () -> Unit) {
    Box(Modifier.size(46.dp).clip(CircleShape).background(bg).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(24.dp))
    }
}

/**
 * A ticking clock (call length, timer, stopwatch) that redraws once a second — on the
 * same beat as the clock it shows ([phase]), so it changes exactly when the app's does.
 */
@Composable
private fun Ticking(text: (Long) -> String, phase: Long, color: Color, size: androidx.compose.ui.unit.TextUnit = 13.sp) {
    val now by produceState(System.currentTimeMillis(), phase) {
        while (true) {
            val t = System.currentTimeMillis()
            value = t
            delay(1000L - (t - phase).mod(1000L) + 3)
            Awake.hold()
        }
    }
    Text(text(now), color = color, fontSize = size, fontWeight = FontWeight.SemiBold, maxLines = 1)
}

/** h:mm:ss / m:ss, whole seconds (cut, the way Android's own clocks count). */
private fun clock(ms: Long): String {
    val t = (ms.coerceAtLeast(0) / 1000).toInt()
    return if (t >= 3600) "%d:%02d:%02d".format(t / 3600, t / 60 % 60, t % 60) else "%d:%02d".format(t / 60, t % 60)
}

@Composable
private fun OngoingCall(c: com.nortch.app.media.CallInfo, mini: Boolean = false) {
    if (!mini) {
        Split({ Icon(Icons.Rounded.Call, null, tint = CallGreen, modifier = Modifier.size(18.dp)) }, { Ticking({ now -> clock(now - c.since) }, c.since, CallGreen) })
        return
    }
    // Slim: a little phone and the time, tucked closer to the camera.
    Row(Modifier.fillMaxSize().padding(horizontal = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) { Icon(Icons.Rounded.Call, null, tint = CallGreen, modifier = Modifier.padding(start = 3.dp).size(14.dp)) }
        Spacer(Modifier.width(LocalCamGap.current))
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) { Ticking({ now -> clock(now - c.since) }, c.since, CallGreen, 11.5.sp) }
    }
}

/**
 * Unlocked: a Face ID-style glyph — the corner brackets settle in, the face shows, then it
 * turns green and becomes a tick, with a light tap under the finger.
 */
/** Where a screenshot test catches the unlock glyph (0 = start, 1 = done). */
internal var UnlockPreview = 0.9f

@Composable
private fun FaceUnlock(green: Color = Color(0xFF30D158)) {
    val view = androidx.compose.ui.platform.LocalView.current
    val inspect = androidx.compose.ui.platform.LocalInspectionMode.current
    val t = remember { Animatable(if (inspect) UnlockPreview else 0f) }
    LaunchedEffect(Unit) {
        if (inspect) return@LaunchedEffect
        t.animateTo(0.6f, tween(700, easing = androidx.compose.animation.core.FastOutSlowInEasing))
        Haptics.tick(view)
        t.animateTo(1f, tween(520, easing = androidx.compose.animation.core.LinearOutSlowInEasing))
    }
    Canvas(Modifier.size(38.dp)) {
        val p = t.value
        val w = size.width
        val col = androidx.compose.ui.graphics.lerp(Color.White, green, ((p - 0.5f) / 0.12f).coerceIn(0f, 1f))
        val stroke = Stroke(2.6.dp.toPx(), cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round)
        // The corner brackets: settle in from a little bigger.
        val appear = (p / 0.28f).coerceIn(0f, 1f)
        val settle = 1f - (1f - appear) * (1f - appear)
        val sc = 1.22f - 0.22f * settle
        val arm = w * 0.24f
        val r = w * 0.14f
        scale(sc, pivot = center) {
            val path = androidx.compose.ui.graphics.Path()
            fun corner(x: Float, y: Float, dx: Float, dy: Float) {
                path.moveTo(x, y + dy * arm)
                path.lineTo(x, y + dy * r)
                path.quadraticBezierTo(x, y, x + dx * r, y)
                path.lineTo(x + dx * arm, y)
            }
            corner(0f, 0f, 1f, 1f)
            corner(w, 0f, -1f, 1f)
            corner(0f, w, 1f, -1f)
            corner(w, w, -1f, -1f)
            drawPath(path, col.copy(alpha = appear), style = stroke)
        }
        // The face: eyes, nose and smile, then it gives way to the tick.
        val face = ((p - 0.1f) / 0.16f).coerceIn(0f, 1f) * (1f - ((p - 0.5f) / 0.12f).coerceIn(0f, 1f))
        if (face > 0f) {
            val c = Color.White.copy(alpha = face)
            drawLine(c, androidx.compose.ui.geometry.Offset(w * 0.34f, w * 0.34f), androidx.compose.ui.geometry.Offset(w * 0.34f, w * 0.43f), stroke.width, StrokeCap.Round)
            drawLine(c, androidx.compose.ui.geometry.Offset(w * 0.66f, w * 0.34f), androidx.compose.ui.geometry.Offset(w * 0.66f, w * 0.43f), stroke.width, StrokeCap.Round)
            val nose = androidx.compose.ui.graphics.Path().apply {
                moveTo(w * 0.5f, w * 0.36f)
                lineTo(w * 0.5f, w * 0.55f)
                lineTo(w * 0.45f, w * 0.55f)
            }
            drawPath(nose, c, style = stroke)
            drawArc(c, 30f, 120f, false, topLeft = androidx.compose.ui.geometry.Offset(w * 0.33f, w * 0.44f), size = androidx.compose.ui.geometry.Size(w * 0.34f, w * 0.24f), style = stroke)
        }
        // The tick, drawn in one stroke.
        val tick = ((p - 0.56f) / 0.32f).coerceIn(0f, 1f)
        if (tick > 0f) {
            val full = androidx.compose.ui.graphics.Path().apply {
                moveTo(w * 0.3f, w * 0.52f)
                lineTo(w * 0.45f, w * 0.66f)
                lineTo(w * 0.72f, w * 0.36f)
            }
            val pm = androidx.compose.ui.graphics.PathMeasure()
            pm.setPath(full, false)
            val part = androidx.compose.ui.graphics.Path()
            pm.getSegment(0f, pm.length * tick, part, true)
            drawPath(part, green, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
        }
    }
}

@Composable
private fun TimerCompact(t: com.nortch.app.media.TimerInfo) {
    Split({ Icon(Icons.Rounded.Timer, null, tint = TimerOrange, modifier = Modifier.size(18.dp)) }, { TimerText(t) })
}

internal val TimerOrange = Color(0xFFFF9F0A)

/** The timer's time: ticking while it runs, fixed while paused. */
@Composable
internal fun TimerText(t: com.nortch.app.media.TimerInfo) {
    val fixed = t.fixed
    if (fixed != null) {
        if (fixed.isNotEmpty()) Text(fixed, color = TimerOrange.copy(alpha = 0.8f), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        return
    }
    if (t.countDown) Ticking({ now -> clock(t.endsAt - now) }, t.endsAt, TimerOrange)
    else Ticking({ now -> clock(now - t.base) }, t.base, TimerOrange)
}

@Composable
private fun MediaCompact(n: NowPlaying, lyric: State<LineState?>, track: LyricTrack?, rowH: Dp, inset: Dp, club: com.nortch.app.data.Club? = null) {
    val line = lyric.value
    // Cover on the left of the camera, bars on the right; the lyric line below it.
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().height(rowH).padding(horizontal = inset), verticalAlignment = Alignment.CenterVertically) {
            Art(n.art, Modifier.size(rowH * 0.66f), RoundedCornerShape(8.dp))
            Spacer(Modifier.weight(1f))
            Bars(n.playing, Color(club?.edge?.get(0) ?: n.color), second = club?.let { Color(it.edge[1]) })
        }
        if (line != null && (line.line.isNotEmpty() || line.gap != null)) {
            val playing = n.playing
            val glow = androidx.compose.ui.graphics.lerp(Color(n.color), Color.White, 0.35f).copy(alpha = 0.72f)
            // A new line rises in from below as the old one floats up and away.
            AnimatedContent(
                line.index,
                transitionSpec = {
                    (androidx.compose.animation.slideInVertically(spring(dampingRatio = 0.86f, stiffness = 420f)) { it } + fadeIn(tween(200, delayMillis = 40))) togetherWith
                        (androidx.compose.animation.slideOutVertically(tween(220)) { -it } + fadeOut(tween(150))) using null
                },
                contentAlignment = Alignment.Center,
                label = "ly",
                modifier = Modifier.fillMaxWidth().weight(1f).padding(start = 12.dp, end = 12.dp, bottom = 3.dp),
            ) { idx ->
                val text = track?.shown?.lines?.getOrNull(idx)?.text.orEmpty()
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    if (text.isEmpty()) GapDots({ gapProgress(track) }, playing, Color.White, dot = 5.dp)
                    else KaraokeLine(text, { lineProgress(track, idx) }, 13.sp, playing = playing, glow = glow)
                }
            }
        }
    }
}

/**
 * Little music bars: the real levels when the visualizer is on, else a gentle dance. Drawn at
 * 30 frames a second (20 on phones with little memory) — plenty for a dance this small, and
 * it keeps the island from redrawing flat out for a whole song.
 */
@Composable
fun Bars(playing: Boolean, color: Color, modifier: Modifier = Modifier, second: Color? = null) {
    val bands = Beat.bands.collectAsState()
    val frame = remember { androidx.compose.runtime.mutableLongStateOf(0L) }
    val step = com.nortch.app.util.Device.step
    LaunchedEffect(playing) {
        if (playing) com.nortch.app.util.frames(step) { frame.longValue = it }
    }
    Canvas(modifier.size(width = 22.dp, height = 16.dp)) {
        val t = (frame.longValue % 1800L) / 900f
        val b = bands.value
        val real = b.any { it > 0.02f }
        val n = 4
        val bw = size.width / (n * 2 - 1)
        for (k in 0 until n) {
            val v = when {
                !playing -> 0.18f
                real -> b[(k * 5 + 1).coerceAtMost(b.size - 1)].coerceIn(0.12f, 1f)
                else -> 0.25f + 0.75f * abs(kotlin.math.sin((t + k * 0.27f) * Math.PI)).toFloat()
            }
            val h = size.height * v
            val cx = bw * (k * 2) + bw / 2
            // (A club's two colours take turns.)
            drawLine(if (second != null && k % 2 == 1) second else color, androidx.compose.ui.geometry.Offset(cx, size.height / 2 - h / 2), androidx.compose.ui.geometry.Offset(cx, size.height / 2 + h / 2), strokeWidth = bw, cap = StrokeCap.Round)
        }
    }
}

@Composable
private fun CopiedView(m: Moment.Copied) {
    val clips by Clips.items.collectAsState()
    val fresh = clips.firstOrNull()?.takeIf { it.at >= m.at - 1500 }
    Split({
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.ContentPaste, null, tint = Color(0xFFFFD60A), modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(7.dp))
            Text(if (m.pasted) "Pasted" else "Copied", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }, {
        if (fresh != null && !m.pasted) Text(fresh.text.replace('\n', ' '), color = Color.White.copy(alpha = 0.65f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    })
}

@Composable
private fun SmallMoment(icon: ImageVector, label: String, extra: String, tint: Color = Color(0xFFFFD60A)) {
    Split({
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(19.dp))
            Spacer(Modifier.width(8.dp))
            Text(label, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }, {
        if (extra.isNotEmpty()) Text(extra, color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp, maxLines = 1)
    })
}

@Composable
private fun HudView(h: Moment.Hud) {
    val icon: ImageVector = when (h.kind) {
        "brightness" -> if (h.level > 0.5f) Icons.Rounded.BrightnessHigh else Icons.Rounded.BrightnessLow
        "ringer" -> when (h.label) {
            "Silent" -> Icons.Rounded.NotificationsOff
            "Vibrate" -> Icons.Rounded.Vibration
            else -> Icons.Rounded.NotificationsActive
        }
        else -> when {
            h.level <= 0f -> Icons.Rounded.VolumeOff
            h.level < 0.5f -> Icons.Rounded.VolumeDown
            else -> Icons.Rounded.VolumeUp
        }
    }
    val lv = remember { Animatable(h.level) }
    LaunchedEffect(h.level) { lv.animateTo(h.level, tween(140)) }
    Split({ Icon(icon, null, tint = Color.White, modifier = Modifier.size(20.dp)) }, {
        if (h.kind == "ringer") Text(h.label, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        else Row(verticalAlignment = Alignment.CenterVertically) {
            Canvas(Modifier.weight(1f).height(6.dp)) {
                drawRoundRect(Color(0x33FFFFFF), cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2))
                drawRoundRect(Color.White, size = size.copy(width = size.width * lv.value.coerceIn(0f, 1f)), cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2))
            }
            Spacer(Modifier.width(8.dp))
            Text("${(h.level * 100).toInt()}", color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp, fontWeight = FontWeight.Medium)
        }
    })
}

@Composable
private fun ChargingView(level: Int, low: Boolean = false) {
    val color = if (low || level < 20) Color(0xFFFF453A) else Color(0xFF30D158)
    Split({
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(if (low) Icons.Rounded.BatteryAlert else Icons.Rounded.Bolt, null, tint = color, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(6.dp))
            Text(if (low) "Low battery" else "Charging", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }, {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("$level%", color = color, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.width(6.dp))
            Box(Modifier.size(width = 26.dp, height = 13.dp).clip(RoundedCornerShape(4.dp)).background(Color(0x33FFFFFF))) {
                Box(Modifier.fillMaxWidth(level / 100f).fillMaxHeight().background(color))
            }
        }
    })
}

@Composable
private fun ShotView(m: Moment.Shot) {
    val svc = IslandHost.current
    Row(Modifier.fillMaxSize().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.fillMaxHeight().width(86.dp).clip(RoundedCornerShape(14.dp)).background(Color(0xFF2C2C2E)).clickable {
            svc?.edit(m.uri)
            IslandEvents.clear(m)
        }) {
            m.image?.let { Image(it, "Screenshot", Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Text("Screenshot", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            ShotButton(Icons.Rounded.Share, "Share") {
                svc?.share(m.uri)
                IslandEvents.clear(m)
            }
            ShotButton(Icons.Rounded.Edit, "Edit") {
                svc?.edit(m.uri)
                IslandEvents.clear(m)
            }
            if (android.os.Build.VERSION.SDK_INT >= 30) ShotButton(Icons.Rounded.Delete, "Delete") {
                svc?.delete(m.uri)
                IslandEvents.clear(m)
            }
        }
    }
}

@Composable
private fun ShotButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Color(0x26FFFFFF)).clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, color = Color.White, fontSize = 13.sp)
    }
}

/**
 * A message: the app sits beside the camera (name on the left, the time it was sent on the right), and the
 * person's picture, name and words are centred in the space below — balanced, nothing
 * pushed into a corner.
 */
@Composable
private fun AlertView(a: Alert, top: Dp) {
    val s by Prefs.settings.collectAsState()
    val app = remember(a.pkg) { Apps.list.value.firstOrNull { it.pkg == a.pkg } }
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxWidth().height(top - 2.dp)) {
            Split({
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (app != null) com.nortch.app.ui.common.AppIconImage(app, 15.dp, "circle")
                    Spacer(Modifier.width(6.dp))
                    Text(app?.label ?: "Message", color = Color.White.copy(alpha = 0.6f), fontSize = 11.5.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }, {
                Text(clockTime(a.at, android.text.format.DateFormat.is24HourFormat(LocalContext.current)), color = Color.White.copy(alpha = 0.72f), fontSize = 11.5.sp, fontWeight = FontWeight.Medium, maxLines = 1, softWrap = false)
            }, Modifier.padding(horizontal = 6.dp))
        }
        Row(
            Modifier.fillMaxWidth().weight(1f).padding(start = 16.dp, end = 18.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            when {
                a.icon != null -> Image(a.icon, null, Modifier.size(40.dp).clip(CircleShape), contentScale = ContentScale.Crop)
                app != null -> com.nortch.app.ui.common.AppIconImage(app, 40.dp, s.iconShape)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
                if (a.title.isNotBlank()) Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(a.title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    // Several from this chat: one popup, with how many.
                    if (a.count > 1) {
                        Spacer(Modifier.width(7.dp))
                        Text(
                            "${a.count} new", color = Color.White, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                            modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(Color.White.copy(alpha = 0.18f)).padding(horizontal = 7.dp, vertical = 1.dp),
                        )
                    }
                }
                if (a.text.isNotBlank()) Text(a.text, color = Color.White.copy(alpha = 0.78f), fontSize = 13.sp, lineHeight = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun DownloadCompact(p: Progress) {
    val f = if (p.max > 0) p.progress / p.max.toFloat() else 0f
    Row(Modifier.fillMaxSize().padding(horizontal = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.Download, null, tint = Color(0xFF0A84FF), modifier = Modifier.size(18.dp))
        Spacer(Modifier.weight(1f))
        if (!p.indeterminate) Text("${(f * 100).toInt()}%", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.width(6.dp))
        Canvas(Modifier.size(18.dp)) {
            drawArc(Color(0x33FFFFFF), 0f, 360f, false, style = Stroke(5f))
            drawArc(Color(0xFF0A84FF), -90f, if (p.indeterminate) 90f else 360f * f, false, style = Stroke(5f, cap = StrokeCap.Round))
        }
    }
}

@Composable
private fun DoneView(p: Progress) {
    Row(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.CheckCircle, null, tint = Color(0xFF30D158), modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text("Done", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(p.title, color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(Icons.Rounded.Close, "Close", tint = Color.White.copy(alpha = 0.5f), modifier = Modifier.size(18.dp).clickable { Notifs.progress.value = null })
    }
}

@Suppress("unused")
private val unusedRect = RectangleShape

@Suppress("unused")
private fun Dp.half() = this / 2
