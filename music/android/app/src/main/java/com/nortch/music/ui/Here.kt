package com.nortch.music.ui

import com.nortch.music.cloud.studio
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.nortch.music.cloud.Cloud
import com.nortch.music.cloud.CloudState
import com.nortch.music.cloud.Files
import com.nortch.music.cloud.Gift
import com.nortch.music.cloud.Known
import com.nortch.music.cloud.Member
import com.nortch.music.cloud.Note
import com.nortch.music.cloud.Now
import com.nortch.music.cloud.Phase
import com.nortch.music.cloud.Playlist
import com.nortch.music.cloud.Song
import com.nortch.music.play.Deck
import com.nortch.music.play.Heard
import com.nortch.music.words.Play
import java.util.Calendar
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// What keeps the app quick: every piece of the screen listens only to what it shows, and pages that
// were there once stay ready behind the others.

/**
 * What's known, as the screen sees it: each part by itself. What reads one part is built again only when
 * that part changes, not each time a friend's song goes on a little.
 */
object Here : Known {
    override var phase by mutableStateOf(Phase.Loading)
        private set
    override var me by mutableStateOf<Member?>(null)
        private set
    override var email by mutableStateOf("")
        private set
    override var members by mutableStateOf(emptyList<Member>())
        private set
    override var people by mutableStateOf(emptyList<Member>())
        private set
    // (The same list means nothing changed; comparing thousands of songs would take longer than it saves.)
    override var songs by mutableStateOf(emptyList<Song>(), referentialEqualityPolicy())
        private set
    override var song by mutableStateOf(emptyMap<String, Song>(), referentialEqualityPolicy())
        private set
    override var shared by mutableStateOf(emptyList<Song>(), referentialEqualityPolicy())
        private set
    /** Songs of the cloud that are on this phone, too. */
    var copies by mutableStateOf(emptyMap<String, Song>(), referentialEqualityPolicy())
        private set
    override var lists by mutableStateOf(emptyList<Playlist>())
        private set
    override var liked by mutableStateOf(emptyMap<String, Long>())
        private set
    override var plays by mutableStateOf(emptyList<Play>(), referentialEqualityPolicy())
        private set
    override var loaded by mutableStateOf(false)
        private set
    override var notes by mutableStateOf(emptyList<Note>())
        private set
    override var gift by mutableStateOf<Gift?>(null)
        private set
    override var gifts by mutableStateOf(emptyMap<String, Gift>())
        private set
    override var told by mutableStateOf(true)
        private set
    override var left by mutableStateOf<Now?>(null)
        private set
    /** Downloaded songs (1), and the ones on their way. */
    var saved by mutableStateOf(emptyMap<String, Float>())
        private set

    private fun Member.calm() = if (now == null && said == null && asks == null) this else copy(now = null, said = null, asks = null)
    private var was: CloudState? = null
    fun take(s: CloudState) {
        val w = was
        was = s
        phase = s.phase; email = s.email; loaded = s.loaded; left = s.left
        if (w?.me !== s.me) me = s.me?.calm()
        if (w?.members !== s.members) { members = s.members; people = s.members.map { it.calm() } }
        if (w?.songs !== s.songs) songs = s.songs
        if (w?.song !== s.song) song = s.song
        if (w?.shared !== s.shared) shared = s.shared
        if (w?.copies !== s.copies) copies = s.copies
        if (w?.lists !== s.lists) lists = s.lists
        if (w?.liked !== s.liked) liked = s.liked
        if (w?.plays !== s.plays) plays = s.plays
        if (w?.notes !== s.notes) notes = s.notes
        if (w?.gift !== s.gift) gift = s.gift
        if (w?.gifts !== s.gifts) gifts = s.gifts
        told = s.told
    }
    fun has(m: Map<String, Float>) { saved = m }
    /** Everything as it is this moment. */
    fun look() { take(Cloud.now); Tune.take(Deck.state.value); Big.take(Deck.state.value); has(Files.saved.value); Clock.look() }
    private fun ready(s: CloudState) { Groups.of(s.songs).run { albums; artists }; if (First.ready == null) First.ready = First(s, null, Clock.day * 8 + Clock.hour / 3) }
    /** From the start of the app on. */
    fun follow(scope: CoroutineScope) {
        // (What pages need from the songs is worked out before the screen hears of them.)
        scope.launch(Dispatchers.Main.immediate) { Cloud.state.map { s -> if (s.songs.isNotEmpty() && s.phase == Phase.In) ready(s); s }.flowOn(Dispatchers.Default).collect(::take) }
        scope.launch(Dispatchers.Main.immediate) { Deck.state.collect { Tune.take(it); Big.follow(scope, it) } }
        scope.launch(Dispatchers.Main.immediate) { Files.saved.collect(::has) }
    }
}

/** What the player says, each part by itself. */
open class Tunes : Heard {
    override var song by mutableStateOf<String?>(null)
        private set
    override var on by mutableStateOf(false)
        private set
    override var wait by mutableStateOf(false)
        private set
    override var ids by mutableStateOf(emptyList<String>())
        private set
    override var index by mutableIntStateOf(0)
        private set
    override var from by mutableStateOf("")
        private set
    override var shuffle by mutableStateOf(false)
        private set
    override var repeat by mutableIntStateOf(0)
        private set
    override var sleep by mutableLongStateOf(0L)
        private set
    override var along by mutableStateOf<String?>(null)
        private set
    override var like by mutableStateOf<String?>(null)
        private set
    open fun take(d: Heard) { song = d.song; on = d.on; wait = d.wait; ids = d.ids; index = d.index; from = d.from; shuffle = d.shuffle; repeat = d.repeat; sleep = d.sleep; along = d.along; like = d.like }
}
object Tune : Tunes()
/** The same for the big player. It's always there; while it's closed it follows a little later, when nothing moves. */
object Big : Tunes() {
    private var open = false
    private var job: Job? = null
    fun follow(scope: CoroutineScope, d: Heard) {
        job?.cancel()
        if (open || song == null || d.song == null) take(d) else job = scope.launch(Dispatchers.Main) { Touch.quiet(700); take(Deck.state.value) }
    }
    fun open(on: Boolean) { if (on == open) return; open = on; if (on) { job?.cancel(); take(Deck.state.value) } }
}

/** What time it is, for what's shown for hours. */
object Clock {
    /** Changes every half a minute. */
    var now by mutableLongStateOf(System.currentTimeMillis())
        private set
    /** The hour, and the day with it. */
    var hour by mutableIntStateOf(0)
        private set
    var day by mutableIntStateOf(0)
        private set
    var year by mutableIntStateOf(0)
        private set
    /** January is 0. */
    var month by mutableIntStateOf(0)
        private set
    /** The year that just began, or the one that's next. */
    val newYear get() = if (month == 0) year else year + 1
    init { look() }
    fun look() { now = System.currentTimeMillis(); Calendar.getInstance().let { hour = it.get(Calendar.HOUR_OF_DAY); day = it.get(Calendar.DAY_OF_YEAR); month = it.get(Calendar.MONTH); year = it.get(Calendar.YEAR) } }
    suspend fun run() { while (true) { look(); delay(30_000 - System.currentTimeMillis() % 30_000 + 20) } }
}

/* ---------------- work beside the screen ---------------- */

/** Where lists are sorted and counted. (The picture tests wait for it.) */
internal var beside: CoroutineDispatcher = Dispatchers.Default

/**
 * Something that takes a while to work out: the first time at once, so nothing jumps; after that beside
 * the screen's thread, and the old one stays until the new one is there. [work] gets the old one.
 */
@Composable internal fun <T : Any> aside(vararg keys: Any?, work: (T?) -> T): T {
    val s = remember { mutableStateOf(work(null), referentialEqualityPolicy()) }
    val old = remember { mutableStateOf<List<Any?>?>(null, referentialEqualityPolicy()) }
    val now = keys.asList()
    LaunchedEffect(*keys) {
        val first = old.value == null
        old.value = now
        if (!first) { val o = s.value; s.value = withContext(beside) { work(o) } }
    }
    return s.value
}

/* ---------------- pages that stay ---------------- */

/** Goes on only while it's really seen: not with the app in the background, nor on a page that waits behind another. */
suspend fun LifecycleOwner.whileSeen(f: suspend CoroutineScope.() -> Unit) = repeatOnLifecycle(Lifecycle.State.STARTED, f)

/** The life of a page that may wait behind another one: asleep then. */
private class Rest : LifecycleOwner {
    private val life = LifecycleRegistry(this)
    override val lifecycle: Lifecycle get() = life
    private var out = Lifecycle.State.INITIALIZED
    private var awake = false
    fun wake(on: Boolean) { awake = on; go() }
    fun follow(s: Lifecycle.State) { out = s; go() }
    private fun go() {
        val to = if (awake || out < Lifecycle.State.CREATED) out else Lifecycle.State.CREATED
        if (life.currentState != to && life.currentState != Lifecycle.State.DESTROYED && !(to == Lifecycle.State.DESTROYED && life.currentState == Lifecycle.State.INITIALIZED)) life.currentState = to
    }
}

/**
 * [content] stays built, seen or not. Unseen it takes part in nothing: it isn't drawn, can't be touched,
 * and what moves in it sleeps. [part]: how much of its height it gets for now (see [Pages]).
 */
@Composable internal fun Stay(on: Boolean, part: () -> Float = { 1f }, move: (GraphicsLayerScope.() -> Unit)? = null, content: @Composable () -> Unit) {
    val out = LocalLifecycleOwner.current
    val life = remember(out) { Rest().apply { follow(out.lifecycle.currentState) } }
    DisposableEffect(out, life) {
        val o = LifecycleEventObserver { _, _ -> life.follow(out.lifecycle.currentState) }
        out.lifecycle.addObserver(o)
        onDispose { out.lifecycle.removeObserver(o) }
    }
    SideEffect { life.wake(on) }
    val shown by rememberUpdatedState(on)
    CompositionLocalProvider(LocalLifecycleOwner provides life) {
        Layout(content, Modifier) { l, c ->
            val high = c.maxHeight
            val k = part()
            val p = l.map { it.measure(if (k >= 1f) c else c.copy(minHeight = 0, maxHeight = (high * k).toInt().coerceAtLeast(1))) }
            layout(c.maxWidth, high) { if (shown) p.forEach { if (move == null) it.place(0, 0) else it.placeWithLayer(0, 0, layerBlock = move) } }
        }
    }
}

/** When a finger moved something last. What can wait is done in the quiet after that. */
object Touch {
    private var n = 0
    fun moved() { n++ }
    suspend fun quiet(ms: Long = 900) { do { val x = n; delay(ms) } while (n != x || Lift.at > 0f && Lift.at < 1f) }
    /** Between two steps of such work: goes on at once, unless something moved meanwhile. */
    suspend fun step(ms: Long) { val x = n; delay(ms); if (n != x) quiet() }
}

/** A new page builds from the top: the first rows are there in the next picture, the ones below a picture or two later, while it still fades in. */
@Composable private fun rising(all: Boolean = false): State<Float> {
    val k = remember { mutableFloatStateOf(if (still || all) 1f else 0.4f) }
    LaunchedEffect(Unit) { if (k.floatValue < 1f) { withFrameNanos { }; k.floatValue = 0.7f; withFrameNanos { }; k.floatValue = 1f } }
    return k
}
/** The same for a part of a page that changes as a whole. */
@Composable internal fun Modifier.rises(): Modifier {
    val k = rising()
    return layout { m, c -> val p = m.measure(if (k.value >= 1f) c else c.copy(minHeight = 0, maxHeight = (c.maxHeight * k.value).toInt().coerceAtLeast(1))); layout(c.maxWidth, c.maxHeight) { p.place(0, 0) } }
}

private val PLACES = listOf(View.Home, View.Library, View.Search, View.Friends)
/** (For the tests.) */
internal var ahead = true

/**
 * The page that's open. The places in the bar are built once and stay, and so does the page under the
 * open one: going to them only shows them. Places nobody opened yet are built little by little, from the
 * top down, while the screen rests. [then]: what else can be got ready after that.
 */
@Composable internal fun Pages(then: suspend () -> Unit = {}, page: @Composable (View) -> Unit) {
    val places = remember(studio(Here)) { if (studio(Here)) PLACES + View.Add else PLACES }
    val v = Nav.stack.last()
    val keep = rememberSaveableStateHolder()
    val built = remember { mutableStateListOf<View>() }
    // The place that's being built, and how much of it is there.
    var next by remember { mutableStateOf<View?>(null) }
    var part by remember { mutableFloatStateOf(1f) }
    // The page before this one. It's only taken apart when this one has come in.
    var was by remember { mutableStateOf(v) }
    val depth = remember { intArrayOf(Nav.stack.size) }
    val back = Nav.stack.size < depth[0]
    val focus = LocalFocusManager.current
    val life = LocalLifecycleOwner.current
    // The ones that were there and are still of use: the page under this one, and the one just left.
    val held = remember { ArrayList<View>() }
    val under = Nav.stack.getOrNull(Nav.stack.lastIndex - 1)
    val all = (built + held.filter { it == under || it == was } + v).distinct()
    SideEffect { held.clear(); held += all; if (v in places && v !in built) built += v }
    LaunchedEffect(v) { depth[0] = Nav.stack.size; if (was != v) focus.clearFocus(); delay(450); was = v }
    LaunchedEffect(life, places) {
        life.whileSeen {
            if (!ahead || com.nortch.music.Prefs.small) return@whileSeen
            // (Was the app left in the middle of it? That one first.)
            for (p in listOfNotNull(next) + places) {
                if (p in built && p != next) continue
                Touch.quiet()
                if (p in built && p != next) continue
                if (p != next) { part = 0.05f; next = p; built += p }
                while (part < 1f) { Touch.step(34); part = (part + 0.07f).coerceAtMost(1f) }
                next = null
            }
            Touch.quiet()
            then()
        }
    }
    // It comes in: quickly when it was there already, and from a little below when it's new.
    val come = remember(v) { Animatable(if (still || was == v) 1f else if (v in built || v in held) 0.35f else 0f) }
    val low = remember(v) { if (back) 0.dp else 12.dp }
    LaunchedEffect(come) { come.animateTo(1f, tween(170, easing = LinearOutSlowInEasing)) }
    for (x in all) key(x) {
        val tall = rising(was == v)
        Stay(x == v, { if (x == next && x != v) part else tall.value }, { val k = come.value; if (k < 1f) { alpha = k; translationY = (1 - k) * low.toPx(); compositingStrategy = CompositingStrategy.ModulateAlpha } }) {
            keep.SaveableStateProvider(x.toString()) { page(x) }
        }
    }
}
