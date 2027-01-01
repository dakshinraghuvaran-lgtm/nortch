package com.nortch.music

import android.os.SystemClock
import com.nortch.music.ui.Studio
import com.nortch.music.cloud.Phone
import kotlinx.coroutines.launch
import com.nortch.music.ui.colorOf
import com.nortch.music.ui.Hot
import com.nortch.music.ui.Ours
import com.nortch.music.ui.Special
import com.nortch.music.ui.Bring
import com.nortch.music.ui.Blend
import com.nortch.music.ui.Friends
import com.nortch.music.ui.TapAlong
import com.nortch.music.ui.Letter
import com.nortch.music.ui.Hearts
import com.nortch.music.ui.LocalBehind
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.Canvas
import android.Manifest
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nortch.music.cloud.Cloud
import com.nortch.music.cloud.Files
import com.nortch.music.cloud.Phase
import com.nortch.music.cloud.both
import com.nortch.music.play.Deck
import com.nortch.music.ui.*
import com.nortch.music.ui.View
import java.util.Calendar
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

class AppActivity : ComponentActivity() {
    private val ask = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { got ->
        if (got[Phone.NEEDS] == true) Phone.look(0, true)
        // (An answer this fast: nobody was asked, because it was refused before. Then only the phone's settings help.)
        else if (Phone.NEEDS in got && wished && SystemClock.elapsedRealtime() - asked < 350) { say("Tap Permissions, then allow music."); runCatching { startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.fromParts("package", packageName, null))) } }
        wished = false
    }
    private var asked = 0L
    private var wished = false
    /** What the app needs from the phone. For the songs on it, it asks by itself twice at most. */
    private fun permissions() {
        val n = Prefs.get("asked music")?.toIntOrNull() ?: 0
        val want = listOfNotNull(
            Manifest.permission.POST_NOTIFICATIONS.takeIf { Build.VERSION.SDK_INT >= 33 && checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED },
            Phone.NEEDS.takeIf { n < 2 && Prefs.phone.value && !Phone.allowed() },
        )
        if (Phone.NEEDS in want) Prefs.put("asked music", "${n + 1}")
        if (want.isNotEmpty()) ask.launch(want.toTypedArray())
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
        // The screen's fastest speed (90, 120 or 144 a second): some phones give an app 60 unless it asks.
        runCatching {
            @Suppress("DEPRECATION") val d = if (Build.VERSION.SDK_INT >= 30) display!! else windowManager.defaultDisplay
            val now = d.mode
            d.supportedModes.filter { it.physicalWidth == now.physicalWidth && it.physicalHeight == now.physicalHeight }.maxByOrNull { it.refreshRate }?.let { best -> window.attributes = window.attributes.apply { preferredDisplayModeId = best.modeId } }
        }
        if (b == null) { Seen.open(); opened(intent) }
        Phone.ask = { asked = SystemClock.elapsedRealtime(); wished = true; ask.launch(arrayOf(Phone.NEEDS)) }
        setContent { Look { Root { permissions() } } }
    }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); opened(i) }
    private fun opened(i: Intent?) {
        i?.data?.takeIf { it.scheme == "nortchmusic" }?.getQueryParameter("t")?.let { t -> work.launch { Cloud.googleBack(t) } }
        if (i?.getBooleanExtra("now", false) == true) { Nav.now = true; if (i.getStringExtra("side") == "lyrics") Nav.side = "lyrics" }
        if (i?.action == Intent.ACTION_SEND || i?.action == Intent.ACTION_SEND_MULTIPLE) com.nortch.music.ui.shared(i)
        i?.getStringExtra("chat")?.let { Nav.now = false; Nav.shut(); Nav.go(View.Chat(it)) }
        // The app icon, held down; or the alarm in the status bar.
        when (i?.getStringExtra("do")) {
            "search" -> Nav.go(View.Search)
            "guess" -> Nav.go(View.Guess)
            "wake" -> Nav.go(View.Wake)
            "liked" -> work.launch(kotlinx.coroutines.Dispatchers.Main) {
                kotlinx.coroutines.withTimeoutOrNull(9000) { Cloud.state.first { it.songs.isNotEmpty() && it.loaded } }
                val c = Cloud.now
                c.songs.filter { it.id in c.liked }.ifEmpty { c.songs }.let { if (it.isNotEmpty()) { Deck.shuffle(true); Deck.play(it, null, "Liked songs") } }
            }
        }
    }
    override fun dispatchTouchEvent(e: android.view.MotionEvent?): Boolean { Touch.moved(); return super.dispatchTouchEvent(e) }
    override fun onStart() { super.onStart(); com.nortch.music.cloud.Bell.seen = true; Quick.here(); Deck.connect(this); Files.goOn(); Phone.look(3500) }
    override fun onDestroy() { super.onDestroy(); if (isFinishing) Phone.ask = null }
    override fun onStop() { super.onStop(); com.nortch.music.cloud.Bell.seen = false; Deck.disconnect(); Seen.left(); Widget.update(); Quick.left(); HomeIcon.put(this) }
    override fun onTrimMemory(level: Int) { super.onTrimMemory(level); if (level >= TRIM_MEMORY_UI_HIDDEN) Files.trim(level >= TRIM_MEMORY_MODERATE) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun Root(signedIn: () -> Unit) {
    val c = Here
    // The color somebody chose for you.
    val accent by Prefs.accent.collectAsStateWithLifecycle()
    val cover = if (accent == "song") nowSong()?.color else null
    val look by Prefs.theme.collectAsStateWithLifecycle()
    val two = both(c)
    LaunchedEffect(look, c.gift?.look, c.phase, c.loaded, two, c.told) {
        // (Until it's known who's here and whose it is, it stays as it was the last time.)
        if (c.phase == Phase.Loading || c.phase == Phase.In && !(c.loaded && c.told)) return@LaunchedEffect
        themeFor(c, look).let { if (it != theme) { theme = it; Prefs.put("theme now", it.id) } }
    }
    LaunchedEffect(c.gift?.color, accent, cover, Hot, theme, two) { Hot = hotOf(c, accent, cover) }
    val life = LocalLifecycleOwner.current
    LaunchedEffect(life) { life.whileSeen { Clock.run() } }
    Box(Modifier.fillMaxSize().background(Ink)) {
        when (c.phase) {
            Phase.Loading -> Box(Modifier.fillMaxSize(), Alignment.Center) { Mark(104.dp, true) }
            Phase.In -> {
                LaunchedEffect(c.told, c.loaded, two) { if (c.told && c.loaded) com.nortch.music.cloud.Bell.ready() }
                LaunchedEffect(Unit) { signedIn(); Cloud.state.first { it.songs.isNotEmpty() }; Deck.restore() }
                LaunchedEffect(c.songs.size) { delay(2500); Files.warm(c.songs) }
                Inside()
            }
            else -> Door(c.phase)
        }
        Nav.sheet?.let { s -> ModalBottomSheet({ Nav.shut() }, sheetState = rememberModalBottomSheetState(true), containerColor = Sheet, contentColor = Paper) { DarkBar(); Box(Modifier.navigationBarsPadding().imePadding().padding(bottom = 14.dp)) { s() } } }
        if (Nav.sing && c.phase == Phase.In) Sing()
        if (c.phase == Phase.In && c.loaded) { Letter(); NewYear() }
        Saying(Modifier.align(Alignment.Center).padding(bottom = 90.dp))
        if (c.phase == Phase.In) { MessageComes(Modifier.align(Alignment.TopCenter)); BigPhoto() }
        Nav.timing?.let { (s, text) -> BackHandler { Nav.timing = null }; TapAlong(s, text) }
        LoveComes()
        HugComes()
        Hearts()
        val t by toasts.collectAsStateWithLifecycle()
        var shown by remember { mutableStateOf(false) }
        LaunchedEffect(t) { if (t != null) { shown = true; delay(2800); shown = false } }
        AnimatedVisibility(shown, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(24.dp, 0.dp, 24.dp, 156.dp), enter = fadeIn() + slideInVertically { it / 2 }, exit = fadeOut()) {
            Box(Modifier.clip(CircleShape).background(Paper).padding(20.dp, 11.dp)) { Small(t?.first.orEmpty(), color = Color(0xFF17151B), size = 14.sp, lines = 2) }
        }
    }
}

/** The app's picture on the home screen: the one that's picked in Settings. It changes when the app isn't seen: some phones close it for that. */
private object HomeIcon {
    fun put(c: android.content.Context) = runCatching {
        val p = c.packageManager
        val blue = Prefs.icon.value == "blue"
        fun set(name: String, on: Boolean) = ComponentName(c.packageName, "com.nortch.music.$name").let { x ->
            val was = p.getComponentEnabledSetting(x).let { if (it == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT) name == "MainActivity" else it == PackageManager.COMPONENT_ENABLED_STATE_ENABLED }
            if (was != on) p.setComponentEnabledSetting(x, if (on) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
        }
        // (The new one first: there's always one.)
        if (blue) { set("Blue", true); set("MainActivity", false) } else { set("MainActivity", true); set("Blue", false) }
    }
}

/** The sheet has its own window, with a white bar under it on older phones. */
@Composable private fun DarkBar() {
    val v = LocalView.current
    SideEffect {
        val w = (v.parent as? DialogWindowProvider)?.window ?: return@SideEffect
        @Suppress("DEPRECATION") run { w.navigationBarColor = Sheet.toArgb() }
        WindowCompat.getInsetsController(w, v).isAppearanceLightNavigationBars = false
    }
}

@Composable internal fun Inside() {
    val s = nowSong()
    val v = Nav.stack.last()
    BackHandler(Nav.stack.size > 1 && !Nav.now) { Nav.back() }
    BackHandler(Chosen.on && !Nav.now) { Chosen.stop() }
    // The big player comes up over everything; once it's there, nothing under it needs drawing.
    var had by remember { mutableStateOf(false) }
    var ready by remember { mutableStateOf(false) }
    LaunchedEffect(Nav.now, s != null) {
        // (Opened from the notification, the songs may still be on their way. But when the music is over, so is its player.)
        if (s != null) had = true else if (had) { had = false; Nav.now = false }
        Lift.go(this, Nav.now && s != null)
    }
    val up by remember { derivedStateOf { Lift.at > 0f } }
    val covered by remember { derivedStateOf { Lift.at >= 1f } }
    LaunchedEffect(v) { Slim.on = false }
    val glass by Prefs.glass.collectAsStateWithLifecycle()
    val behind = rememberBehind()
    // (While it comes and goes, what's under it is one picture that only gets darker.)
    Box(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = if (up && !covered) CompositingStrategy.Offscreen else CompositingStrategy.Auto }.drawWithContent { if (!covered) drawContent() }) {
        Glow(Color(s?.color ?: 0xFF5A4A78.toInt()), Modifier.behindGlass(behind).nestedScroll(Slim.follow)) {
            Pages({ ready = true }) { x ->
                when (x) {
                    View.Home -> Home()
                    View.Search -> Search()
                    View.Library -> Library()
                    View.Add -> Studio()
                    View.Settings -> Settings()
                    is View.Wrapped -> Wrapped(x.year)
                    View.Friends -> Friends()
                    is View.Blend -> Blend(x.id)
                    View.Bring -> Bring()
                    is View.Special -> Special(x.id)
                    View.Ours -> Ours()
                    View.Wishes -> Wishes()
                    View.Stats -> Stats()
                    View.Guess -> Guess()
                    View.Tidy -> Tidy()
                    View.Recent -> Recent()
                    is View.Artist -> ArtistPage(x.name)
                    View.Wake -> WakePage()
                    View.Widgets -> WidgetPage()
                    is View.Order -> Order(x.id)
                    is View.Chat -> ChatPage(x.id)
                    is View.Photos -> Photos(x.id)
                    else -> Collection(x)
                }
            }
            // What scrolls under the bar gets darker; under glass only a little, so there's something to see through it.
            if (v !is View.Chat) Canvas(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(if (glass) 150.dp else 184.dp)) { drawRect(if (glass) Brush.verticalGradient(listOf(Color.Transparent, Ink.copy(alpha = 0.62f))) else Brush.verticalGradient(0f to Color.Transparent, 0.42f to Ink.copy(alpha = 0.82f), 0.7f to Ink.copy(alpha = 0.98f), 1f to Ink)) }
        }
        // (Where you write, the bottom is for writing.)
        if (v !is View.Chat) CompositionLocalProvider(LocalBehind provides behind) { BottomBar(Modifier.align(Alignment.BottomCenter)) }
    }
    if (up && !covered) Box(Modifier.fillMaxSize().graphicsLayer { alpha = 0.6f * Lift.at; compositingStrategy = CompositingStrategy.ModulateAlpha }.background(Color.Black))
    // The big player stays, too, once it was there (or got ready while nothing else was going on).
    val open = up || Nav.now
    SideEffect { Big.open(open); if (open && s != null) ready = true }
    if (s != null && (open || ready)) Stay(open) { NowPlaying() }
}
