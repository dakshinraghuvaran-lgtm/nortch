package com.nortch.music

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
import com.nortch.music.ui.glass
import com.nortch.music.ui.behindGlass
import com.nortch.music.ui.Behind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.draw.drawBehind
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material.icons.rounded.Group
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.Canvas
import androidx.compose.animation.core.spring
import android.Manifest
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
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nortch.music.cloud.Cloud
import com.nortch.music.cloud.Files
import com.nortch.music.cloud.Phase
import com.nortch.music.play.Deck
import com.nortch.music.ui.*
import com.nortch.music.ui.View
import java.util.Calendar
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

class MainActivity : ComponentActivity() {
    private val ask = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
        if (b == null) { Seen.open(); opened(intent) }
        setContent { Look { Root { if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) ask.launch(Manifest.permission.POST_NOTIFICATIONS) } } }
    }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); opened(i) }
    private fun opened(i: Intent?) {
        i?.data?.takeIf { it.scheme == "nortchmusic" }?.getQueryParameter("t")?.let { t -> work.launch { Cloud.googleBack(t) } }
        if (i?.getBooleanExtra("now", false) == true) Nav.now = true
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
    override fun onStart() { super.onStart(); Deck.connect(this); Files.goOn() }
    override fun onStop() { super.onStop(); Deck.disconnect(); Seen.left(); Widget.update() }
    override fun onTrimMemory(level: Int) { super.onTrimMemory(level); if (level >= TRIM_MEMORY_UI_HIDDEN) Files.trim() }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun Root(signedIn: () -> Unit) {
    val c by Cloud.state.collectAsStateWithLifecycle()
    // The color somebody chose for you.
    val accent by Prefs.accent.collectAsStateWithLifecycle()
    val cover = if (accent == "song") nowSong()?.color else null
    LaunchedEffect(c.gift?.color, accent, cover) { Hot = if (cover != null) androidx.compose.ui.graphics.lerp(Color(cover), Color.White, 0.38f) else colorOf(accent.takeIf { it.isNotEmpty() && it != "song" } ?: c.gift?.color) }
    Box(Modifier.fillMaxSize().background(Ink)) {
        when (c.phase) {
            Phase.Loading -> Box(Modifier.fillMaxSize(), Alignment.Center) { Mark(76.dp) }
            Phase.In -> {
                LaunchedEffect(Unit) { signedIn(); Cloud.state.first { it.songs.isNotEmpty() }; Deck.restore() }
                Inside()
            }
            else -> Door(c.phase)
        }
        Nav.sheet?.let { s -> ModalBottomSheet({ Nav.shut() }, sheetState = rememberModalBottomSheetState(true), containerColor = Sheet, contentColor = Paper) { DarkBar(); Box(Modifier.navigationBarsPadding().imePadding().padding(bottom = 14.dp)) { s() } } }
        if (Nav.sing && c.phase == Phase.In) Sing()
        if (c.phase == Phase.In && c.loaded) Letter()
        Saying(Modifier.align(Alignment.Center).padding(bottom = 90.dp))
        Nav.timing?.let { (s, text) -> BackHandler { Nav.timing = null }; TapAlong(s, text) }
        Hearts()
        val t by toasts.collectAsStateWithLifecycle()
        var shown by remember { mutableStateOf(false) }
        LaunchedEffect(t) { if (t != null) { shown = true; delay(2800); shown = false } }
        AnimatedVisibility(shown, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(24.dp, 0.dp, 24.dp, 156.dp), enter = fadeIn() + slideInVertically { it / 2 }, exit = fadeOut()) {
            Box(Modifier.clip(CircleShape).background(Paper).padding(20.dp, 11.dp)) { Small(t?.first.orEmpty(), color = Color(0xFF17151B), size = 14.sp, lines = 2) }
        }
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

@Composable private fun Inside() {
    val s = nowSong()
    val v = Nav.stack.last()
    BackHandler(Nav.stack.size > 1 && !Nav.now) { Nav.back() }
    BackHandler(Chosen.on && !Nav.now) { Chosen.stop() }
    val keep = rememberSaveableStateHolder()
    // Under the full player nothing needs drawing.
    val full = remember { MutableTransitionState(false) }
    full.targetState = Nav.now && s != null
    val layer = androidx.compose.ui.graphics.rememberGraphicsLayer()
    val behind = remember(layer) { Behind(layer) }
    Box(Modifier.fillMaxSize().drawWithContent { if (!(full.currentState && full.targetState)) drawContent() }) {
    Glow(Color(s?.color ?: 0xFF5A4A78.toInt()), Modifier.behindGlass(behind)) {
        Crossfade(v, animationSpec = tween(180), label = "view") { x ->
            keep.SaveableStateProvider(x.toString()) {
                when (x) {
                    View.Home -> Home()
                    View.Search -> Search()
                    View.Library -> Library()
                    View.Add -> AddSongs()
                    View.Settings -> Settings()
                    is View.Wrapped -> Wrapped(x.year)
                    View.Friends -> Friends()
                    is View.Blend -> Blend(x.id)
                    View.Bring -> Bring()
                    is View.Special -> Special(x.id)
                    View.Ours -> Ours()
                    View.Stats -> Stats()
                    View.Guess -> Guess()
                    View.Tidy -> Tidy()
                    View.Wake -> WakePage()
                    is View.Order -> Order(x.id)
                    else -> Collection(x)
                }
            }
        }
        Canvas(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(170.dp)) { drawRect(Brush.verticalGradient(0f to Color.Transparent, 0.55f to Ink.copy(alpha = 0.6f), 1f to Ink.copy(alpha = 0.97f))) }
    }
    // Glass, over the page.
    CompositionLocalProvider(LocalBehind provides behind) {
        Column(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(12.dp, 0.dp, 12.dp, 8.dp), Arrangement.spacedBy(8.dp)) {
            if (Chosen.on) Several(Modifier) else Island()
            Row(Modifier.fillMaxWidth().glass(30.dp).padding(6.dp, 5.dp)) {
                val root = Nav.stack.getOrNull(1) ?: View.Home
                val news = Cloud.state.collectAsStateWithLifecycle().value.let { c -> c.notes.any { it.to == c.me?.id && !it.seen } }
                listOf(Triple(View.Home, Icons.Rounded.Home, "Home"), Triple(View.Search, Icons.Rounded.Search, "Search"), Triple(View.Library, Icons.Rounded.LibraryMusic, "Library"), Triple(View.Friends, Icons.Rounded.Group, "Friends")).forEach { (to, icon, name) ->
                    val on = if (to == View.Home) root != View.Search && root != View.Library && root != View.Friends else root == to
                    val lit by androidx.compose.animation.core.animateFloatAsState(if (on) 1f else 0f, spring(0.6f, 500f), label = "tab")
                    Column(Modifier.weight(1f).clip(CircleShape).drawBehind { drawRoundRect(Color.White.copy(alpha = 0.13f * lit.coerceIn(0f, 1f)), Offset(size.width * (1 - lit) / 2, 0f), size.copy(width = size.width * lit), CornerRadius(size.height / 2)) }.clickable { Nav.go(to) }.padding(vertical = 6.dp), Arrangement.spacedBy(1.dp), Alignment.CenterHorizontally) {
                        Box { Icon(icon, null, Modifier.size(25.dp).graphicsLayer { scaleX = 1 + 0.1f * lit; scaleY = scaleX }, if (on) Hot else Color(0xCCFFFFFF)); if (name == "Friends" && news) Box(Modifier.align(Alignment.TopEnd).size(8.dp).clip(CircleShape).background(Hot)) }
                        Small(name, color = if (on) Paper else Color(0xB3FFFFFF), size = 11.5.sp)
                    }
                }
            }
        }
    }
    }
    AnimatedVisibility(full, enter = slideInVertically(tween(320)) { it }, exit = slideOutVertically(tween(260)) { it }) { BackHandler { Nav.now = false }; NowPlaying() }
}
