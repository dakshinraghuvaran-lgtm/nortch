package com.nortch.music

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
        if (b == null) opened(intent)
        setContent { Look { Root { if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) ask.launch(Manifest.permission.POST_NOTIFICATIONS) } } }
    }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); opened(i) }
    private fun opened(i: Intent?) { if (i?.getBooleanExtra("now", false) == true) Nav.now = true }
    override fun onStart() { super.onStart(); Deck.connect(this) }
    override fun onStop() { super.onStop(); Deck.disconnect() }
    override fun onTrimMemory(level: Int) { super.onTrimMemory(level); if (level >= TRIM_MEMORY_UI_HIDDEN) Files.trim() }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun Root(signedIn: () -> Unit) {
    val c by Cloud.state.collectAsStateWithLifecycle()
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
    val keep = rememberSaveableStateHolder()
    // Under the full player nothing needs drawing.
    val full = remember { MutableTransitionState(false) }
    full.targetState = Nav.now && s != null
    Glow(Color(s?.color ?: 0xFF5A4A78.toInt()), Modifier.drawWithContent { if (!(full.currentState && full.targetState)) drawContent() }) {
        Crossfade(v, animationSpec = tween(180), label = "view") { x ->
            keep.SaveableStateProvider(x.toString()) {
                when (x) {
                    View.Home -> Home()
                    View.Search -> Search()
                    View.Library -> Library()
                    View.Add -> AddSongs()
                    View.Settings -> Settings()
                    is View.Wrapped -> Wrapped(x.year)
                    else -> Collection(x)
                }
            }
        }
        Column(Modifier.align(Alignment.BottomCenter).background(Brush.verticalGradient(listOf(Color.Transparent, Ink.copy(alpha = 0.94f), Ink))).padding(top = 18.dp).navigationBarsPadding()) {
            Island()
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), Arrangement.SpaceAround) {
                val year = remember { Calendar.getInstance().run { get(Calendar.YEAR) - if (get(Calendar.MONTH) == 0) 1 else 0 } }
                val root = Nav.stack.getOrNull(1) ?: View.Home
                listOf(Triple(View.Home, Icons.Rounded.Home, "Home"), Triple(View.Search, Icons.Rounded.Search, "Search"), Triple(View.Library, Icons.Rounded.LibraryMusic, "Library"), Triple(View.Wrapped(year), Icons.Rounded.AutoAwesome, "Wrapped")).forEach { (to, icon, name) ->
                    val on = if (to == View.Home) root != View.Search && root != View.Library && root !is View.Wrapped else root == to
                    Column(Modifier.clip(CircleShape).clickable { Nav.go(to) }.padding(18.dp, 7.dp), Arrangement.spacedBy(2.dp), Alignment.CenterHorizontally) { Icon(icon, null, Modifier.size(25.dp), if (on) Hot else Soft); Small(name, color = if (on) Paper else Soft, size = 11.5.sp) }
                }
            }
        }
    }
    AnimatedVisibility(full, enter = slideInVertically(tween(320)) { it }, exit = slideOutVertically(tween(260)) { it }) { BackHandler { Nav.now = false }; NowPlaying() }
}
