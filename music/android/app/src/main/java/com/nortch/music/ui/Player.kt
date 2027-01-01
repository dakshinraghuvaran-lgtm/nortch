package com.nortch.music.ui

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Nightlight
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import com.nortch.music.Prefs
import com.nortch.music.cloud.Cloud
import com.nortch.music.cloud.Song
import com.nortch.music.play.Deck
import com.nortch.music.say
import com.nortch.music.words.Lyrics
import com.nortch.music.words.clock
import com.nortch.music.words.singers
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable fun nowSong(): Song? {
    val d = Tune
    val c = Here
    return d.song?.let { c.song[it] }
}
/** Where the song is, looked at [every] ms while it plays. Read it where it's drawn. */
@Composable fun position(every: Long, d: Tunes = Tune): State<Long> {
    val on = d.on
    val life = LocalLifecycleOwner.current
    return produceState(Deck.player.currentPosition, on, d.song, every, life) {
        life.whileSeen {
            while (true) {
                value = Deck.player.currentPosition
                delay(if (on) every else 400)
            }
        }
    }
}

/* ---------------- between the small player and the big one ---------------- */

/**
 * How far the big player is up: 0 it's below the screen, 1 it fills it. It moves as one page, over
 * everything else; the small player stays where it is, under it. A finger moves it, or a spring.
 */
object Lift {
    var at by mutableFloatStateOf(0f)
        private set
    /** On its way. Meanwhile what moves by itself on the page rests, so the page is drawn once and then only pushed. */
    val moves get() = at > 0f && at < 1f
    /** How high the page is, and where the small player is (px from the top). */
    var high = 0f
    var low = 0f
    /** How far the finger goes for all of it: from the small player up to the top, or from the top to the bottom. */
    var way = 1600f
        private set
    private var push = 0f
    private var job: Job? = null
    fun by(px: Float) { if (at <= 0f && low > 1f) way = low else if (at >= 1f && high > 1f) way = high; hold(at + px / way) }
    fun hold(to: Float) { job?.cancel(); at = to.coerceIn(0f, 1f) }
    fun go(scope: CoroutineScope, up: Boolean) {
        job?.cancel()
        val to = if (up) 1f else 0f
        val speed = push
        push = 0f
        if (still) { at = to; return }
        if (at != to) job = scope.launch { animate(at, to, speed, spring(1f, if (up) 380f else 420f, 0.0004f)) { v, _ -> at = v.coerceIn(0f, 1f) }; at = to }
    }
    /** The finger let go; [speed] in px a second, downwards. */
    fun drop(scope: CoroutineScope, speed: Float) {
        val up = if (abs(speed) > 700) speed < 0 else at > if (Nav.now) 0.82f else 0.18f
        push = -speed / way
        if (Nav.now != up) Nav.now = up else go(scope, up)
    }
}
/** Dragged up or down, the player follows. */
@Composable private fun Modifier.lifts(): Modifier { val scope = rememberCoroutineScope(); return draggable(rememberDraggableState { Lift.by(-it) }, Orientation.Vertical, onDragStopped = { Lift.drop(scope, it) }) }

/* ---------------- the small player, over the bar at the bottom ---------------- */

/** [slim]: how small the bar is (0 to 1); the heart makes room. */
@Composable fun Island(m: Modifier = Modifier, slim: () -> Float = { 0f }) {
    val s = nowSong() ?: return
    val d = Tune
    val c = Here
    val glass by Prefs.glass.collectAsStateWithLifecycle()
    val at = position(500)
    val scope = rememberCoroutineScope()
    val x = remember { Animatable(0f) }
    // The colors of the big player, before it opens.
    LaunchedEffect(s.cover) { s.cover?.let { colorsOf(it) } }
    val sides = beside(d, c.song)
    val density = LocalDensity.current
    val far = with(density) { 110.dp.toPx() }
    // (Read where it's drawn: a changing color doesn't build anything again.)
    val tint = animateColorAsState(toned(deep(s.color, if (glass) 0.16f else 0.07f)), tween(700), label = "tint")
    val shape = if (glass) CircleShape else RoundedCornerShape(10.dp)
    Box(
        m.fillMaxWidth().onGloballyPositioned { Lift.low = it.positionInRoot().y }
            .then(if (glass) Modifier.glass(29.dp) { tint.value.copy(alpha = 0.3f) } else Modifier.clip(shape).drawBehind { drawRect(tint.value) }).clip(shape).clickable(onClickLabel = "Open the player") { Nav.now = true }.lifts()
            .draggable(rememberDraggableState { by -> scope.launch { x.snapTo(x.value + by * if ((if (x.value + by > 0) sides.first else sides.second) == null) 0.25f else 0.8f) } }, Orientation.Horizontal, onDragStopped = { v ->
                val go = if (x.value < -far * 0.5f || v < -900 && x.value < 0) 1 else if (x.value > far * 0.5f || v > 900 && x.value > 0) -1 else 0
                if (go == 0 || (if (go > 0) sides.second else sides.first) == null) x.animateTo(0f, spring(0.65f, 500f))
                else { x.animateTo(-go * far, tween(90)); if (go > 0) Deck.next() else Deck.before(); x.snapTo(go * far); delay(60); x.animateTo(0f, spring(0.85f, 420f)) }
            }),
        Alignment.CenterStart,
    ) {
        if (!glass) Canvas(Modifier.matchParentSize()) {
            val side = 9.dp.toPx()
            val w = size.width - side * 2
            val y = size.height - 2.dp.toPx()
            drawRoundRect(Color(0x33FFFFFF), Offset(side, y), Size(w, 2.dp.toPx()))
            drawRoundRect(Paper, Offset(side, y), Size(w * (at.value / s.ms.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f), 2.dp.toPx()), CornerRadius(4f))
        }
        Row(Modifier.padding(start = if (glass) 9.dp else 8.dp, end = if (glass) 6.dp else 4.dp, top = if (glass) 0.dp else 8.dp, bottom = if (glass) 0.dp else 9.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).graphicsLayer { translationX = x.value; alpha = (1f - abs(x.value) / far).coerceIn(0f, 1f) }, Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                val round = if (glass) 11.dp else 5.dp
                Cover(s, Modifier.size(if (glass) 40.dp else 42.dp), shape = RoundedCornerShape(round))
                Column(Modifier.weight(1f)) { Name(s.title, size = 14.sp); Small(if (d.along != null) "With ${along(d.along)}" else s.artist, color = Color(0xB3FFFFFF), size = 12.5.sp) }
            }
            Box(Modifier.layout0 { 1f - slim() }) { Heart(s.id, 23.dp) }
            Box(contentAlignment = Alignment.Center) {
                // How far the song is runs around the button.
                if (glass) Canvas(Modifier.size(35.dp)) {
                    val w = 2.2.dp.toPx()
                    drawCircle(Color(0x2EFFFFFF), size.minDimension / 2 - w / 2, style = Stroke(w))
                    drawArc(Paper, -90f, 360f * (at.value / s.ms.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f), false, Offset(w / 2, w / 2), Size(size.width - w, size.height - w), style = Stroke(w, cap = StrokeCap.Round))
                }
                Tap(if (d.on) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (d.on) "Pause" else "Play", tint = Paper, size = if (glass) 22.dp else 32.dp) { Deck.toggle() }
            }
        }
    }
}
/** As wide as this part of itself, and as visible. */
private fun Modifier.layout0(k: () -> Float) = layout { p, c -> val a = p.measure(c); val f = k().coerceIn(0f, 1f); layout((a.width * f).toInt(), a.height) { if (f > 0.02f) a.placeWithLayer(((a.width * f - a.width) / 2).toInt(), 0) { alpha = (2 * f - 1).coerceIn(0f, 1f) } } }
@Composable private fun along(id: String?): String { val c = Here; return c.people.firstOrNull { it.id == id }?.name?.substringBefore(' ') ?: "a friend" }

/* ---------------- the big player ---------------- */

/**
 * The whole screen: the cover over its own drifting colors, the words and the list. It comes up from
 * below as one page, and goes down again as one ([Lift]).
 */
@Composable fun NowPlaying() {
    val s = Big.song?.let { Here.song[it] }
    if (s == null) { if (Nav.now) LaunchedEffect(Unit) { delay(600); Nav.now = false }; return }
    val d = Big
    val c = Here
    val drifts by Prefs.drift.collectAsStateWithLifecycle()
    val pick = lookNow()
    val burst = remember { Burst() }
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    LaunchedEffect(s.id, s.late) { Lyrics.show(s) }
    val dancer by Prefs.dancer.collectAsStateWithLifecycle()
    LaunchedEffect(Nav.now) { if (!Nav.now) { delay(700); Nav.stage = false } }
    DisposableEffect(Nav.side, d.on, Nav.now, pick) { view.keepScreenOn = (Nav.side == "lyrics" || pick == "dance" && Nav.side == "song") && d.on && Nav.now; onDispose { view.keepScreenOn = false } }
    // Back: it gives way a little while the finger still pulls (Android 14), then goes down.
    PredictiveBackHandler(Nav.now) { steps -> try { steps.collect { Lift.hold(1f - 0.14f * it.progress) }; Nav.now = false } catch (e: CancellationException) { Lift.go(scope, true); throw e } }

    // (Got ready ahead, it's built piece by piece. Opened before that, or pulled up by a finger, all at once.)
    val wanted by remember { derivedStateOf { Nav.now || Lift.at > 0f } }
    var there by remember { mutableIntStateOf(if (wanted) 3 else 0) }
    if (wanted) there = 3
    LaunchedEffect(Unit) { while (there < 3) { Touch.step(40); there++ } }
    val spots = remember { Spots() }
    // The song (0), or the words and the list (1).
    val side = remember { Animatable(if (Nav.side == "song") 0f else 1f) }
    LaunchedEffect(Nav.side) { val to = if (Nav.side == "song") 0f else 1f; if (still) side.snapTo(to) else side.animateTo(to, spring(0.95f, 300f, 0.002f)) }
    var kind by remember { mutableStateOf(if (Nav.side == "queue") "queue" else "lyrics") }
    if (Nav.side != "song" && kind != Nav.side) kind = Nav.side
    val song by remember { derivedStateOf { side.value < 1f } }
    val other by remember { derivedStateOf { side.value > 0f } }
    // (Between the two the cover flies over, from its big place to the small one beside the title.)
    val flying by remember { derivedStateOf { side.value > 0f && side.value < 1f } }

    val sides = beside(d, c.song)
    val turn = remember { Turn() }
    val x = remember(s.id) { turn.begin(s, sides) }
    val pull = Modifier.lifts()
    val swipe = Modifier.draggable(rememberDraggableState { by -> scope.launch { x.snapTo(x.value + by * if ((if (x.value + by > 0) sides.first else sides.second) == null) 0.3f else 1f) } }, Orientation.Horizontal, onDragStopped = { v -> turn.drop(x, v, sides) })

    BoxWithConstraints(
        Modifier.fillMaxSize().graphicsLayer {
            val p = Lift.at
            if (p < 1f) {
                translationY = (1 - p) * size.height
                // (Round at the top until it has arrived. The corners at its bottom are never on the screen.)
                shape = RoundedCornerShape(26.dp.toPx() * minOf(1f, (1 - p) * 14))
                clip = true
                // One picture that's pushed along: a phone with a slow graphics chip can do that, too.
                compositingStrategy = CompositingStrategy.Offscreen
            }
        }.onPlaced { spots.page = it; Lift.high = it.size.height.toFloat() }.clickable(null, null) {},
    ) {
        val wide = maxWidth
        val tall = maxHeight
        val look = if (pick == "full" && tall < wide * 1.6f) "frame" else pick
        val angle = turning(d.on, look == "record" && song)
        Melted(s, d.on && drifts && !still)
        val scroll = rememberScrollState()
        val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 54.dp
        var room by remember { mutableIntStateOf(0) }

        // The full cover lies behind the page, and goes up with it.
        if (look == "full" && song) {
            val high = with(LocalDensity.current) { (top + room.toDp() + 30.dp).coerceIn(wide, wide / 0.8f) }
            Stage(s, sides, x, turn, Modifier.fillMaxWidth().height(high).graphicsLayer { translationY = -scroll.value.toFloat() }) { a, now ->
                Cover(a, Modifier.fillMaxSize().then(if (now) spots.at { spots.big = it } else Modifier).graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen; alpha = if (now && flying) 0f else 1f }.fadeDown { 1f }, true, RectangleShape)
            }
            Canvas(Modifier.fillMaxWidth().height(170.dp)) { drawRect(ramp(Color.Black, 0f, 1f, 0.5f, 0f), alpha = 1f - side.value) }
        }

        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(pull.fillMaxWidth().height(54.dp).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                GlassTap(Icons.Rounded.KeyboardArrowDown, "Close") { Nav.now = false }
                Column(Modifier.weight(1f).padding(horizontal = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    if (d.along != null) Small("Listening with ${along(d.along)}", Modifier.clip(CircleShape).background(Color(0x59000000)).clickable { Deck.alone() }.padding(12.dp, 5.dp), Paper, 13.sp)
                    else { Small(if (d.like != null && d.ids.indexOf(d.like) in 0..d.index) "More like" else "Playing from", size = 11.5.sp, color = Color(0xCCFFFFFF)); Name(d.from.ifEmpty { "Your music" }, size = 13.5.sp) }
                }
                GlassTap(Icons.Rounded.MoreVert, "More") { Nav.open { SongMenu(s, player = true) } }
            }
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val high = maxHeight
                if (song) {
                    val artist = remember(s.artist) { singers(s.artist).firstOrNull().orEmpty() }
                    val more = remember(c.songs, s.id, artist) { c.songs.filter { it.id != s.id && artist.isNotEmpty() && com.nortch.music.words.sings(it.artist, artist) }.take(4) }
                    Column(Modifier.fillMaxSize().graphicsLayer { alpha = (1f - 2.2f * side.value).coerceIn(0f, 1f); compositingStrategy = CompositingStrategy.ModulateAlpha }.nestedScroll(remember { down(scope) }).verticalScroll(scroll)) {
                        // The first screenful: the cover takes what the buttons leave; the words peek in below.
                        Column(Modifier.fillMaxWidth().height((high - 62.dp).coerceAtLeast(500.dp))) {
                            Box(Modifier.weight(1f).fillMaxWidth().onSizeChanged { room = it.height }.then(swipe).lovedByTaps(s, burst)) {
                                if (look != "full") Stage(s, sides, x, turn, Modifier.fillMaxSize()) { a, now -> Picture(a, now, look, d.on, { flying }, { angle.value }, spots) }
                                // The small one that dances beside the cover: a tap, and the stage is its own.
                                if (dancer && look != "dance" && there > 1) Box(Modifier.align(Alignment.BottomEnd).padding(end = if (look == "full") 14.dp else 4.dp).size(86.dp, 98.dp).graphicsLayer { translationX = x.value * 0.25f }.clip(RoundedCornerShape(20.dp)).clickable(onClickLabel = "Put it on stage") { Nav.stage = true }) { Show(s, "one", Modifier.fillMaxSize(), seen = { Lift.at > 0.5f && side.value < 0.5f }) }
                                BurstHeart(burst)
                            }
                            if (there > 0) Reactions()
                            if (there > 0) Column(Modifier.padding(horizontal = 24.dp)) {
                                Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Title(s.title, if (Nav.now) Modifier.basicMarquee() else Modifier, 24.sp, 1)
                                        Small(s.artist, Modifier.clickable(null, null) { if (artist.isNotEmpty()) Nav.go(View.Artist(artist)) }, Color(0xC7FFFFFF), 16.5.sp)
                                    }
                                    Heart(s.id, 28.dp)
                                }
                                Keys(s, Modifier.then(spots.at { spots.keys = it.top }).graphicsLayer { alpha = if (other) 0f else 1f })
                            }
                        }
                        if (there > 1) LyricsPeek(s)
                        if (there > 2 && more.isNotEmpty()) MoreFrom(artist, more)
                        Spacer(Modifier.height(24.dp))
                    }
                }
                if (other) Beside(s, kind, { side.value }, { flying }, spots, pull)
            }
        }
        if (flying) Flying(s, look, { side.value }, spots) { angle.value }
    }
}

/** Pulled down at its top, the page takes the whole player along. */
private fun down(scope: CoroutineScope) = object : NestedScrollConnection {
    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (Lift.at >= 1f || available.y >= 0f) return Offset.Zero
        val used = minOf(-available.y, (1f - Lift.at) * Lift.way)
        Lift.by(used + 0.01f)
        return Offset(0f, -used)
    }
    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (available.y <= 0f || source != NestedScrollSource.UserInput) return Offset.Zero
        Lift.by(-available.y)
        return Offset(0f, available.y)
    }
    override suspend fun onPreFling(available: Velocity): Velocity { if (Lift.at >= 1f) return Velocity.Zero; Lift.drop(scope, available.y); return available }
}

/** The cover in a frame, or as a record. Paused, it steps back a little. */
@Composable private fun Picture(s: Song, now: Boolean, look: String, on: Boolean, flying: () -> Boolean, angle: () -> Float, spots: Spots) = BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = if (look == "heart") 10.dp else 26.dp, vertical = if (look == "heart") 4.dp else 12.dp), Alignment.Center) {
    val edge = minOf(maxWidth, maxHeight, 460.dp)
    val z by animateFloatAsState(if (on || look == "record") 1f else 0.85f, spring(0.6f, 240f), label = "step")
    val shown = Modifier.graphicsLayer { alpha = if (now && flying()) 0f else 1f }
    val spot = if (now) spots.at { spots.big = it } else Modifier
    if (look == "dance") {
        if (!now) { Cover(s, Modifier.size(edge * 0.8f).shadow(18.dp, RoundedCornerShape(16.dp)), true, RoundedCornerShape(16.dp)); return@BoxWithConstraints }
        val a = rememberBeing { "calm" }
        Show(s, "stage", Modifier.fillMaxSize(), a, seen = { Lift.at > 0.5f && !flying() }, touch = Modifier.poked { a.poke() })
        // Its cover leans there, on the floor: a tap, and it's large again.
        Cover(s, Modifier.align(Alignment.BottomEnd).padding(bottom = 6.dp).size(50.dp).then(spot).then(shown).graphicsLayer { rotationZ = 7f }.shadow(10.dp, RoundedCornerShape(9.dp)).clickable(onClickLabel = "Back to the cover") { if (Nav.stage) Nav.stage = false else Nav.open { Looks() } }, shape = RoundedCornerShape(9.dp))
        return@BoxWithConstraints
    }
    if (look == "heart") Box(Modifier.size(edge).graphicsLayer { val k = 0.6f + 0.4f * z; scaleX = k; scaleY = k }, Alignment.Center) {
        val t = beats(on && now)
        if (now) { val at = position(1000, Big); Around(t, { (at.value / s.ms.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f) }, Modifier.fillMaxSize().graphicsLayer { alpha = if (flying()) 0f else 1f }) }
        Cover(s, Modifier.fillMaxSize(0.85f).then(spot).then(shown).graphicsLayer { val k = 1f + 0.028f * pulse(t.floatValue); scaleX = k; scaleY = k }, true, HEARTLY)
    }
    else if (look == "frame") Box(Modifier.graphicsLayer { scaleX = z; scaleY = z }.then(spot).then(shown)) { Cover(s, Modifier.size(edge).shadow(18.dp, RoundedCornerShape(16.dp)), true, RoundedCornerShape(16.dp)) }
    else Box(Modifier.size(edge), Alignment.Center) {
        Disc(Modifier.fillMaxSize().shadow(20.dp, CircleShape))
        Cover(s, Modifier.fillMaxSize(0.44f).then(spot).then(shown).graphicsLayer { if (now) rotationZ = angle() }, true, CircleShape)
        Canvas(Modifier.size(9.dp)) { drawCircle(Color(0xFF0B0A0D)); drawCircle(Color(0x59FFFFFF), style = Stroke(1f)) }
        if (now) { val at = position(1000, Big); Arm(on, { (at.value / s.ms.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f) }, Modifier.fillMaxSize()) }
    }
}

/** The words or the list, with a small cover and the title above. Singing along, the buttons leave after a while; a touch brings them back. */
@Composable private fun Beside(s: Song, kind: String, side: () -> Float, flying: () -> Boolean, spots: Spots, pull: Modifier) {
    val d = Big
    val w by Lyrics.state.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    // (Not when the phone reads the screen aloud.)
    val reader = remember { ctx.getSystemService(android.view.accessibility.AccessibilityManager::class.java)?.isTouchExplorationEnabled == true }
    var touch by remember { mutableIntStateOf(0) }
    var calm by remember { mutableStateOf(false) }
    val timed = kind == "lyrics" && w.song == s.id && w.synced
    LaunchedEffect(touch, timed, d.on) { calm = false; if (timed && d.on && !reader) { delay(4500); calm = true } }
    val keys = animateFloatAsState(if (calm) 0f else 1f, tween(if (calm) 600 else 260), label = "keys")
    val visible by remember { derivedStateOf { keys.value > 0f } }
    var low by remember { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize().pointerInput(Unit) { awaitPointerEventScope { while (true) { val e = awaitPointerEvent(PointerEventPass.Initial); if (e.type == PointerEventType.Press || e.type == PointerEventType.Release) touch++ } } }) {
        val fade = Modifier.graphicsLayer { alpha = (2f * side() - 1f).coerceIn(0f, 1f) }
        Row(pull.fillMaxWidth().padding(start = 24.dp, end = 14.dp, top = 4.dp, bottom = 6.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            Cover(s, Modifier.size(56.dp).then(spots.at { spots.thumb = it }).graphicsLayer { alpha = if (flying()) 0f else 1f }.clickable(onClickLabel = "Back to the cover") { Nav.side = "song" }, true, RoundedCornerShape(10.dp))
            Row(fade.weight(1f), verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Name(s.title, size = 17.sp); Small(s.artist, color = Color(0xB3FFFFFF), size = 14.5.sp) }; if (kind == "lyrics") LyricsWays(s) else Heart(s.id, 25.dp) }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            Box(fade.fillMaxSize()) { androidx.compose.animation.Crossfade(kind, animationSpec = tween(260), label = "kind") { k -> if (k == "queue") Queue({ low }) else LyricsView(s, { low }, { keys.value }) } }
            if (visible) Keys(s, Modifier.align(Alignment.BottomCenter).padding(horizontal = 24.dp).onSizeChanged { low = it.height }.then(spots.at { if (side() >= 1f) spots.keysLow = it.top }).graphicsLayer { alpha = keys.value; translationY = (1 - keys.value) * 40.dp.toPx() + if (spots.keysLow > 0f && spots.keys > 0f) (spots.keys - spots.keysLow).coerceIn(-90.dp.toPx(), 90.dp.toPx()) * (1 - side()) else 0f; compositingStrategy = CompositingStrategy.ModulateAlpha })
        }
    }
}

@Composable private fun GlassTap(icon: ImageVector, label: String, onClick: () -> Unit) = Box(Modifier.glassPlain(21.dp)) { Tap(icon, label, tint = Paper, size = 25.dp, box = 42.dp, onClick = onClick) }

/** All the buttons under the title. */
@Composable private fun Keys(s: Song, m: Modifier = Modifier) = Column(m) { Seek(s); Controls(); Ways() }

@Composable private fun Controls() {
    val d = Big
    val glass by Prefs.glass.collectAsStateWithLifecycle()
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Tap(Icons.Rounded.Shuffle, "Shuffle", tint = if (d.shuffle) Hot else Color(0xB3FFFFFF), size = 26.dp) { Deck.shuffle(!d.shuffle) }
        Tap(Icons.Rounded.SkipPrevious, "Previous", tint = Paper, size = 44.dp, box = 58.dp) { Deck.previous() }
        if (glass) PlayGlass(d.on, d.wait) else Play(d.on, 70.dp, back = Paper, ink = Ink, wait = d.wait) { Deck.toggle() }
        Tap(Icons.Rounded.SkipNext, "Next", tint = Paper, size = 44.dp, box = 58.dp) { Deck.next() }
        Tap(if (d.repeat == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat, "Repeat", tint = if (d.repeat != Player.REPEAT_MODE_OFF) Hot else Color(0xB3FFFFFF), size = 26.dp) { Deck.repeat() }
    }
}
@Composable private fun PlayGlass(on: Boolean, wait: Boolean) {
    val touch = remember { MutableInteractionSource() }
    val down by touch.collectIsPressedAsState()
    val z by animateFloatAsState(if (down) 0.88f else 1f, spring(0.5f, 600f), label = "press")
    val a by animateFloatAsState(if (wait) 0.55f else 1f, tween(500), label = "wait")
    val label = if (on) "Pause" else "Play"
    Box(Modifier.size(74.dp).graphicsLayer { scaleX = z; scaleY = z; alpha = a }.glassPlain(37.dp).clip(CircleShape).clickable(touch, ripple(), role = Role.Button, onClickLabel = label) { Deck.toggle() }, Alignment.Center) { Icon(if (on) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, label, Modifier.size(46.dp), Color.White) }
}
/** The other things under the buttons: words, sleep, sound, what's next. */
@Composable private fun Ways() {
    val d = Big
    val eq by Prefs.eq.collectAsStateWithLifecycle()
    val mood by Prefs.mood.collectAsStateWithLifecycle()
    val speed by Prefs.speed.collectAsStateWithLifecycle()
    @Composable fun Way(icon: ImageVector, label: String, on: Boolean, f: () -> Unit) = Box(Modifier.clip(CircleShape).background(if (on) Color(0x33FFFFFF) else Color.Transparent)) { Tap(icon, label, tint = if (on) Color.White else Color(0xBFFFFFFF), size = 22.dp, box = 44.dp, onClick = f) }
    Box(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 12.dp), Alignment.Center) {
        Row(Modifier.glassPlain(25.dp).padding(horizontal = 6.dp, vertical = 3.dp), Arrangement.spacedBy(14.dp)) {
            Way(Icons.Rounded.Lyrics, "Lyrics", Nav.side == "lyrics") { Nav.side = if (Nav.side == "lyrics") "song" else "lyrics" }
            Way(Icons.Rounded.Nightlight, "Sleep timer", d.sleep != 0L) { Nav.open { Sleep() } }
            Way(Icons.Rounded.GraphicEq, "Sound", eq != "flat" || mood != "none" || speed != 1f) { Nav.open { Sound() } }
            Way(Icons.AutoMirrored.Rounded.QueueMusic, "Queue", Nav.side == "queue") { Nav.side = if (Nav.side == "queue") "song" else "queue" }
        }
    }
}

@Composable private fun MoreFrom(artist: String, more: List<Song>) = Column(Modifier.padding(16.dp, 6.dp).fillMaxWidth().glassPlain(20.dp).clip(RoundedCornerShape(20.dp)).padding(vertical = 10.dp)) {
    Name("More from $artist", Modifier.padding(16.dp, 6.dp), size = 14.sp)
    more.forEach { x ->
        Row(Modifier.fillMaxWidth().clickable { Deck.play(more, x.id, artist) }.padding(16.dp, 6.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Cover(x.cover, Modifier.size(44.dp)); Column(Modifier.weight(1f)) { Name(x.title); Small(x.artist, color = Color(0xB3FFFFFF)) } }
    }
    Small("Go to $artist", Modifier.padding(16.dp, 4.dp).clip(CircleShape).background(Card2).clickable { Nav.go(View.Artist(artist)) }.padding(14.dp, 7.dp), Paper)
}

/** A bar without a knob: it gets thick under the finger. */
@Composable private fun Seek(s: Song) {
    val at = position(500, Big)
    val dear = Here.gift != null
    var held by remember(s.id) { mutableFloatStateOf(-1f) }
    val length = remember(s.id, at.value / 2000) { Deck.player.duration.takeIf { it > 0 } ?: s.ms }.coerceAtLeast(1)
    val big = animateFloatAsState(if (held >= 0) 1f else 0f, spring(0.7f, 500f), label = "held")
    Canvas(
        Modifier.fillMaxWidth().height(34.dp).semantics { contentDescription = "Where the song is" }.pointerInput(s.id, length) {
            awaitEachGesture {
                val f = awaitFirstDown()
                f.consume()
                held = (f.position.x / size.width).coerceIn(0f, 1f)
                horizontalDrag(f.id) { it.consume(); held = (it.position.x / size.width).coerceIn(0f, 1f) }
                Deck.seek((held * length).toLong())
                held = -1f
            }
        },
    ) {
        val p = if (held >= 0) held else (at.value / length.toFloat()).coerceIn(0f, 1f)
        val h = mix(6.dp.toPx(), 13.dp.toPx(), big.value)
        val out = 3.dp.toPx() * big.value
        val y = center.y - h / 2
        val shape = androidx.compose.ui.graphics.Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(-out, y, size.width + out, y + h, CornerRadius(h / 2))) }
        drawContext.canvas.save()
        drawContext.canvas.clipPath(shape)
        drawRect(Color(0x40FFFFFF), Offset(-out, y), Size(size.width + 2 * out, h))
        drawRect(Color.White.copy(alpha = mix(0.88f, 1f, big.value)), Offset(-out, y), Size((size.width + 2 * out) * p, h))
        drawContext.canvas.restore()
        // (Hers ends in a heart.)
        if (dear) { val e = mix(19.dp.toPx(), 28.dp.toPx(), big.value); stamp(Icons.Rounded.Favorite, Color.White, Offset(((size.width + 2 * out) * p - out).coerceIn(0f, size.width) - e / 2, center.y - e / 2 + e * 0.03f), e) }
    }
    Row(Modifier.fillMaxWidth().graphicsLayer { translationY = big.value * 3.dp.toPx() }, Arrangement.SpaceBetween) { val soft = Color(0xB3FFFFFF); Small(clock(if (held >= 0) (held * length).toLong() else at.value), color = if (held >= 0) Color.White else soft, size = 12.sp); Small("-" + clock((length - if (held >= 0) (held * length).toLong() else at.value).coerceAtLeast(0)), color = if (held >= 0) Color.White else soft, size = 12.sp) }
}

@Composable private fun Sleep() = Column {
    val d = Big
    Title("Sleep timer", Modifier.padding(horizontal = 20.dp, vertical = 6.dp), 23.sp)
    if (d.sleep != 0L) Line(onClick = { Nav.shut(); Deck.sleepIn(0) }) { Name(if (d.sleep < 0) "Turn off (stops after this song)" else "Turn off (${((d.sleep - System.currentTimeMillis()) / 60000 + 1).coerceAtLeast(1)} min left)", color = Hot) }
    listOf(10, 20, 30, 45, 60, 90).forEach { n -> Line(onClick = { Nav.shut(); Deck.sleepIn(n); say("Stops in $n minutes.") }) { Name("$n minutes") } }
    Line(onClick = { Nav.shut(); Deck.sleepIn(-1); say("Stops after this song.") }) { Name("After this song") }
}

/* ---------------- choosing the look ---------------- */

/** The big player in small, one for each look. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable fun Looks() = Column(Modifier.padding(horizontal = 20.dp), Arrangement.spacedBy(14.dp)) {
    val look = lookNow()
    val c = Here
    val s = nowSong() ?: c.songs.firstOrNull { it.cover != null }
    Title("Player look", size = 23.sp)
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp)) {
        // (The heart is only there for the two of them.)
        (if (com.nortch.music.cloud.both(c)) listOf("heart" to "Heart") + LOOKS else LOOKS).forEach { (id, name) ->
            Column(Modifier.width(88.dp).clip(RoundedCornerShape(20.dp)).clickable(onClickLabel = name) { Nav.stage = false; Prefs.look(id) }.padding(3.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
                BoxWithConstraints(Modifier.fillMaxWidth().aspectRatio(0.56f).clip(RoundedCornerShape(17.dp)).background(Color(0xFF0A090D)).border(if (look == id) 2.5.dp else 1.dp, if (look == id) Hot else Color(0x26FFFFFF), RoundedCornerShape(17.dp))) {
                    val w = maxWidth
                    if (s != null) Melted(s)
                    if (id == "full") Cover(s, Modifier.fillMaxWidth().height(w * 1.12f).graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.fadeDown { 1f }, shape = RectangleShape)
                    else if (id == "heart") Cover(s, Modifier.align(Alignment.TopCenter).padding(top = w * 0.22f).size(w * 0.84f), shape = HEARTLY)
                    else if (id == "dance") Show(s, "one", Modifier.align(Alignment.TopCenter).padding(top = w * 0.24f).size(w * 0.94f))
                    else if (id == "frame") Cover(s, Modifier.align(Alignment.TopCenter).padding(top = w * 0.24f).size(w * 0.78f), shape = RoundedCornerShape(7.dp))
                    else Box(Modifier.align(Alignment.TopCenter).padding(top = w * 0.22f).size(w * 0.82f), Alignment.Center) { Disc(Modifier.fillMaxSize()); Cover(s, Modifier.fillMaxSize(0.44f), shape = CircleShape); Arm(true, { 0.3f }, Modifier.fillMaxSize()) }
                    Canvas(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(w * 0.56f)) {
                        val u = size.width / 100f
                        fun bar(y: Float, a: Float, b: Float, h: Float, k: Color) = drawRoundRect(k, Offset(a * u, y * u), Size((b - a) * u, h * u), CornerRadius(h * u))
                        bar(0f, 12f, 62f, 5f, Color.White); bar(8f, 12f, 44f, 3.4f, Color(0x99FFFFFF)); bar(18f, 12f, 88f, 2.4f, Color(0x4DFFFFFF)); bar(18f, 12f, 45f, 2.4f, Color.White)
                        drawCircle(Color(0x40FFFFFF), 8.5f * u, Offset(50 * u, 34 * u)); listOf(28f, 72f).forEach { drawCircle(Color.White, 2.6f * u, Offset(it * u, 34 * u)) }; drawCircle(Color.White, 3.6f * u, Offset(50 * u, 34 * u))
                    }
                }
                Name(name, color = if (look == id) Hot else Paper, size = 13.5.sp)
            }
        }
    }
    if (s != null) {
        val vibes by Prefs.vibes.collectAsStateWithLifecycle()
        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Name("How the figure takes this song"); Small("Blushing for love, flames for funk. Pick one if it's wrong.", lines = 2)
            val way = vibes[s.id].orEmpty()
            FlowRow(Modifier.padding(top = 3.dp), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) { WAYS.forEach { (id, name) -> Name(name, Modifier.clip(CircleShape).background(if (way == id) Hot else Color(0x1FFFFFFF)).clickable(role = Role.RadioButton) { Prefs.vibe(s.id, id) }.padding(15.dp, 9.dp), if (way == id) OnHot else Paper, 14.sp) } }
        }
    }
    val dancer by Prefs.dancer.collectAsStateWithLifecycle()
    Row(Modifier.clickable(null, null) { Prefs.dancer(!dancer) }, verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Name("The figure that dances"); Small("It moves to the beat beside your songs, and sings along.", lines = 2) }; Check(dancer) { Prefs.dancer(it) } }
    Duo()
    val drift by Prefs.drift.collectAsStateWithLifecycle()
    Row(Modifier.clickable(null, null) { Prefs.drift(!drift) }, verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Name("Moving colors"); Small("The cover's colors drift behind the song. Off saves battery.", lines = 2) }; Check(drift) { Prefs.drift(it) } }
}
