package com.nortch.two

import android.Manifest
import android.app.KeyguardManager
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.StickyNote2
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.*
import com.nortch.two.State
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.nortch.two.ui.*
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    private val pick = registerForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(10)) { if (it.isNotEmpty()) Nav.go(View.Add(it)) }
    private val ask = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }
    private val unlock = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { asking = false; if (it.resultCode == RESULT_OK) open = true }
    private var asking = false

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        enableEdgeToEdge()
        Nav.photos = { left = SystemClock.elapsedRealtime() + 600_000; pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
        setContent {
            val s by Us.state.collectAsState()
            val look by Prefs.look.collectAsState()
            val lock by Prefs.lock.collectAsState()
            // A locked app doesn't show itself in the list of recent apps either.
            LaunchedEffect(lock) { val f = android.view.WindowManager.LayoutParams.FLAG_SECURE; if (lock) window.addFlags(f) else window.clearFlags(f) }
            Look(s.me?.color ?: 0, s.them?.color ?: if (s.me?.color == 5) 0 else 5, look) {
                val dark = skin.dark
                val lit = Nav.now is View.Look || dark
                SideEffect { WindowCompat.getInsetsController(window, window.decorView).run { isAppearanceLightStatusBars = !lit; isAppearanceLightNavigationBars = !lit } }
                Root(s, open) { check() }
                LaunchedEffect(s.phase == Phase.In) { if (s.phase == Phase.In && Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) { delay(2500); ask.launch(Manifest.permission.POST_NOTIFICATIONS) } }
            }
        }
    }
    override fun onStart() {
        super.onStart()
        News.watching = true
        Us.fresh()
        Us.now.them?.let { t -> t.news.maxOfOrNull { it.at }?.let { News.seen(t.id, it) } }
        // (Not after a glance elsewhere, nor after choosing photos.)
        val t = SystemClock.elapsedRealtime()
        if (Prefs.lock.value) { if (left == 0L || t - left > 20_000) open = false; if (!open) check() } else open = true
        if (left > t) left = t
    }
    override fun onStop() { super.onStop(); News.watching = false; if (!isChangingConfigurations && left <= SystemClock.elapsedRealtime()) left = SystemClock.elapsedRealtime(); }
    @Suppress("DEPRECATION") private fun check() {
        if (open || asking) return
        val i = getSystemService(KeyguardManager::class.java).createConfirmDeviceCredentialIntent("Only Us", null)
        if (i == null) { open = true; return }
        asking = true
        unlock.launch(i)
    }
    companion object { /** When the app was last left (while choosing photos: later than now). */ private var left = 0L; private var open by mutableStateOf(false) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun Root(s: State, open: Boolean, unlock: () -> Unit) {
    BackHandler(Nav.stack.size > 1 || Nav.sheet != null) { Nav.back() }
    Box(Modifier.fillMaxSize().background(skin.back)) {
        if (!open) Box(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null, onClick = unlock), Alignment.Center) { Column(horizontalAlignment = Alignment.CenterHorizontally) { Face("-_-", 54.sp, color = skin.ink); Words("Tap to open", Modifier.padding(top = 16.dp), color = skin.soft) } }
        else when (s.phase) {
            Phase.Loading -> Box(Modifier.fillMaxSize())
            Phase.Out -> DoorView()
            Phase.Alone -> PairView()
            else -> if (s.me == null && s.loaded) PairView() else if (s.loaded) Column(Modifier.fillMaxSize()) {
                val v = Nav.now
                val keep = rememberSaveableStateHolder()
                val whole = v is View.Look || v is View.Letter
                Box(Modifier.weight(1f).then(if (whole) Modifier else Modifier.statusBarsPadding())) {
                    Crossfade(v, animationSpec = tween(170), label = "screen") { x ->
                        keep.SaveableStateProvider(x.toString()) {
                            when (x) {
                                View.Today -> TodayView(s); View.Memories -> MemoriesView(s); View.Notes -> NotesView(s); View.Plans -> PlansView(s)
                                is View.Look -> LookView(s, x.id); is View.Add -> AddView(x); View.Draw -> DrawView(s); is View.Letter -> LetterView(s, x.id)
                                View.WriteLetter -> WriteLetterView(s); View.Answers -> AnswersView(s); View.Settings -> SettingsView(s)
                            }
                        }
                    }
                }
                if (v in TABS) Bar(v) else if (!whole) Spacer(Modifier.navigationBarsPadding())
            }
        }
        val said by saying.collectAsState()
        var shown by remember { mutableStateOf(false) }
        LaunchedEffect(said) { if (said != null) { shown = true; delay(2800); shown = false } }
        AnimatedVisibility(shown, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().imePadding().padding(20.dp, 0.dp, 20.dp, 92.dp), enter = slideInVertically { it / 2 } + fadeIn(), exit = fadeOut()) { Box(Modifier.clip(RoundedCornerShape(18.dp)).background(skin.ink).padding(18.dp, 13.dp)) { Words(said?.text.orEmpty(), color = skin.back, size = 15.sp, bold = true) } }
    }
    Nav.sheet?.let { ModalBottomSheet({ Nav.sheet = null }, sheetState = rememberModalBottomSheetState(true), containerColor = skin.back, contentColor = skin.ink) { it() } }
}

/** Two small circles meet above where you are. */
@Composable private fun Bar(now: View) = Row(Modifier.fillMaxWidth().background(skin.back).navigationBarsPadding().height(66.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
    val k = skin
    listOf(Triple(View.Today, "Today", Icons.Rounded.Favorite), Triple(View.Memories, "Memories", Icons.Rounded.PhotoLibrary), Triple(View.Notes, "Notes", Icons.AutoMirrored.Rounded.StickyNote2), Triple(View.Plans, "Plans", Icons.Rounded.Flag)).forEach { (v, name, icon) ->
        val on = v == now
        val a by animateFloatAsState(if (on) 1f else 0f, spring(0.6f, 420f), label = "bar")
        Column(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(18.dp)).clickable(remember { MutableInteractionSource() }, null, role = Role.Tab) { Nav.go(v) }.semantics { selected = on }, Arrangement.Center, Alignment.CenterHorizontally) {
            Box(Modifier.size(56.dp, 32.dp), Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) { val r = 15.dp.toPx() * a; val g = (20 - 11 * a).dp.toPx(); if (a > 0.02f) { drawCircle(k.me, r, center - Offset(g, 0f)); drawCircle(k.them, r, center + Offset(g, 0f)); val p = androidx.compose.ui.graphics.Path().apply { addOval(androidx.compose.ui.geometry.Rect(center - Offset(g, 0f), r)) }; val q = androidx.compose.ui.graphics.Path().apply { addOval(androidx.compose.ui.geometry.Rect(center + Offset(g, 0f), r)) }; drawPath(androidx.compose.ui.graphics.Path.combine(androidx.compose.ui.graphics.PathOperation.Intersect, p, q), k.mix) } }
                Icon(icon, null, Modifier.size(22.dp), if (on) OnColor else k.soft)
            }
            Words(name, size = snug(12.5f), bold = on, color = if (on) k.ink else k.soft, lines = 1)
        }
    }
}
