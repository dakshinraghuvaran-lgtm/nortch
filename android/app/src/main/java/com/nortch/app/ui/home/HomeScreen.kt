package com.nortch.app.ui.home

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Dock
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nortch.app.data.Apps
import com.nortch.app.data.Prefs
import com.nortch.app.ui.search.SearchScreen
import com.nortch.app.ui.settings.SettingsActivity
import com.nortch.app.ui.widgets.LibrarySheet
import com.nortch.app.ui.widgets.PickAppsSheet
import com.nortch.app.ui.widgets.WidgetGallery
import com.nortch.app.ui.widgets.WidgetsPage
import com.nortch.app.util.Open
import com.nortch.app.util.SystemActions
import com.nortch.app.util.Updater
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.ceil

@Composable
fun HomeScreen(state: HomeState, homePresses: Flow<Unit>, startPage: Int? = null) {
    val ctx = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val settings by Prefs.settings.collectAsState()
    val all by Apps.list.collectAsState()
    val scope = rememberCoroutineScope()

    val per = settings.homeColumns * settings.homeRows
    val homeList = if (state.dragging) state.homeWork.toList() else settings.homeApps.filter { it.startsWith("folder:") || Apps.get(it) != null }
    val widgetsPage = settings.widgetsPage
    val offset = if (widgetsPage) 1 else 0
    val appPages = maxOf(1, ceil(homeList.size / per.toFloat()).toInt()) + if (state.dragging) 1 else 0
    val pageCount = offset + appPages
    val pager = rememberPagerState(initialPage = startPage ?: offset) { pageCount }
    state.currentPage = pager.currentPage
    state.appPageOffset = offset
    state.perPage = per
    @Suppress("UNUSED_EXPRESSION") all

    BackHandler(enabled = true) {
        if (!state.closeAll() && pager.currentPage != offset) scope.launch { pager.animateScrollToPage(offset) }
    }
    LaunchedEffect(Unit) {
        homePresses.collect {
            if (!state.closeAll()) pager.animateScrollToPage(offset)
        }
    }
    // Hold an icon at the screen's edge while dragging: turn the page.
    LaunchedEffect(Unit) {
        snapshotFlow { state.dragging to state.dragPos }.collect { (dragging, pos) ->
            if (!dragging) return@collect
            val edge = with(density) { 28.dp.toPx() }
            val width = state.gridBounds.width
            val dir = when {
                pos.x < edge -> -1
                width > 0 && pos.x > width - edge -> 1
                else -> 0
            }
            if (dir != 0) {
                delay(550)
                val still = state.dragPos.x.let { if (dir < 0) it < edge else it > width - edge }
                if (state.dragging && still) {
                    val target = (pager.currentPage + dir).coerceIn(offset, pageCount - 1)
                    if (target != pager.currentPage) pager.animateScrollToPage(target)
                }
            }
        }
    }

    var lastTap by remember { mutableLongStateOf(0L) }
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = settings.wallpaperDim))
            .pointerInput(settings.swipeUp, settings.swipeDown) {
                var total = 0f
                detectVerticalDragGestures(
                    onDragStart = { total = 0f },
                    onDragEnd = {
                        val t = with(density) { 56.dp.toPx() }
                        if (total < -t) {
                            if (settings.swipeUp == "search") state.search = true else state.drawer = true
                        } else if (total > t) {
                            when (settings.swipeDown) {
                                "search" -> state.search = true
                                "notifications" -> SystemActions.notifications(ctx)
                            }
                        }
                        total = 0f
                    },
                ) { _, d -> total += d }
            }
            .pointerInput(settings.doubleTap) {
                // Empty space: double tap locks the phone, hold to customise.
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var cancelled = false
                    val up = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis + 80) {
                        waitForUpOrCancellation().also { if (it == null) cancelled = true }
                    }
                    if (up == null && !cancelled) {
                        if (state.menu == null && !state.dragging && !state.drawer && !state.search) {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            state.edit = true
                        }
                        waitForUpOrCancellation()
                    } else if (up != null) {
                        val now = System.currentTimeMillis()
                        if (now - lastTap < viewConfiguration.doubleTapTimeoutMillis && settings.doubleTap == "lock") {
                            SystemActions.lock(ctx)
                            lastTap = 0
                        } else lastTap = now
                    }
                    @Suppress("UNUSED_EXPRESSION") down
                }
            }
    ) {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.statusBarsPadding().fillMaxWidth().height(if (state.dragging || state.edit) 56.dp else 8.dp)) {
                if (state.dragging) DropTargets(state)
                else if (state.edit) EditTop(state)
            }
            HorizontalPager(
                pager,
                Modifier.weight(1f).fillMaxWidth().onGloballyPositioned { state.gridBounds = it.boundsInRoot() },
                beyondViewportPageCount = 0,
                key = { it },
            ) { page ->
                if (widgetsPage && page == 0) WidgetsPage(state)
                else AppGrid(state, homeList, page - offset, per, settings.homeColumns, settings.homeRows)
            }
            PageDots(pageCount, pager.currentPage, widgetsPage)
            if (state.edit && !state.dragging) EditBar(state)
            val hideDock = settings.dock.hideOnWidgets && widgetsPage && pager.currentPage == 0 && !state.dragging
            AnimatedVisibility(!hideDock, enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut()) {
                Dock(state)
            }
        }

        DragGhost(state, settings.homeIconSize.dp, settings.iconShape)

        AnimatedVisibility(state.drawer, enter = slideInVertically(tween(320)) { it / 3 } + fadeIn(tween(220)), exit = slideOutVertically(tween(260)) { it / 3 } + fadeOut(tween(200))) {
            Box(Modifier.graphicsLayer { alpha = if (state.dragging && state.dragFrom == From.DRAWER) 0f else 1f }) { Drawer(state) }
        }
        AnimatedVisibility(state.search, enter = fadeIn(tween(180)) + slideInVertically(tween(260)) { -it / 8 }, exit = fadeOut(tween(160))) {
            SearchScreen(onClose = { state.search = false })
        }
        AnimatedVisibility(state.folder != null, enter = fadeIn() + scaleIn(initialScale = 0.85f), exit = fadeOut() + scaleOut(targetScale = 0.9f)) {
            Box(Modifier.graphicsLayer { alpha = if (state.dragging && state.dragFrom == From.FOLDER) 0f else 1f }) { FolderPopup(state) }
        }
        AnimatedVisibility(state.dockSheet, enter = slideInVertically { -it } + fadeIn(), exit = slideOutVertically { -it } + fadeOut()) {
            DockStudio(onClose = { state.dockSheet = false })
        }
        AppMenu(state)
        if (state.gallery) WidgetGallery(onClose = { state.gallery = false })
        if (state.library) LibrarySheet(onClose = { state.library = false })
        state.pickFor?.let { id -> PickAppsSheet(id, onClose = { state.pickFor = null }) }
        UpdateBanner()
        if (!settings.onboarded) Welcome()
    }
}

/** "A new Nortch is ready" — at the top of the home screen, one tap to update. */
@Composable
private fun UpdateBanner() {
    val ctx = LocalContext.current
    val update by Updater.available.collectAsState()
    val status by Updater.status.collectAsState()
    val progress by Updater.progress.collectAsState()
    var dismissed by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { Updater.check() }
    val u = update ?: return
    if (dismissed) return
    Box(Modifier.fillMaxWidth().statusBarsPadding().padding(top = 6.dp), contentAlignment = Alignment.TopCenter) {
        Row(
            Modifier.clip(RoundedCornerShape(50)).background(Color(0xE61C1C1E)).clickable { Updater.install(ctx) }.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                if (status == "downloading") "Downloading Nortch ${u.version}… ${(progress * 100).toInt()}%" else "Nortch ${u.version} is ready · Update",
                color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium,
            )
            Spacer(Modifier.size(8.dp))
            Icon(Icons.Rounded.Close, "Later", tint = Color.White.copy(alpha = 0.6f), modifier = Modifier.size(22.dp).clickable { dismissed = true })
        }
    }
}

@Composable
private fun AppGrid(state: HomeState, list: List<String>, page: Int, per: Int, cols: Int, rows: Int) {
    val settings by Prefs.settings.collectAsState()
    val start = page * per
    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 6.dp)) {
        val cellH = maxHeight / rows
        Column(Modifier.fillMaxSize()) {
            for (r in 0 until rows) {
                Row(Modifier.fillMaxWidth().height(cellH)) {
                    for (c in 0 until cols) {
                        val i = start + r * cols + c
                        Box(
                            Modifier
                                .weight(1f)
                                .fillMaxSize()
                                .onGloballyPositioned { state.homeCells[i] = it.boundsInRoot() },
                            contentAlignment = Alignment.Center,
                        ) {
                            androidx.compose.runtime.DisposableEffect(i) { onDispose { state.homeCells.remove(i) } }
                            list.getOrNull(i)?.let { key ->
                                androidx.compose.runtime.key(key) {
                                    LauncherItem(key, state, From.HOME, settings.homeIconSize.dp, settings.iconShape, label = settings.homeLabels, badges = settings.dock.badges, bounce = settings.dock.bounce)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PageDots(count: Int, current: Int, widgetsPage: Boolean) {
    if (count <= 1) {
        Spacer(Modifier.height(10.dp))
        return
    }
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        repeat(count) { p ->
            val on = p == current
            Box(
                Modifier
                    .padding(horizontal = 3.5.dp)
                    .size(width = if (on) 16.dp else 6.dp, height = 6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(if (on) Color.White else Color(0x77FFFFFF))
                    .graphicsLayer { alpha = if (widgetsPage && p == 0 && !on) 0.8f else 1f }
            )
        }
    }
}

@Composable
private fun DropTargets(state: HomeState) {
    Row(Modifier.fillMaxSize().padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
        if (state.dragFrom == From.HOME || state.dragFrom == From.DOCK) {
            Target(Icons.Rounded.Close, "Remove", state.overRemove, Modifier.weight(1f).onGloballyPositioned { state.removeBounds = it.boundsInRoot() })
        } else state.removeBounds = androidx.compose.ui.geometry.Rect.Zero
        if (!(state.dragKey ?: "").startsWith("folder:")) {
            Target(Icons.Rounded.Delete, "Uninstall", state.overUninstall, Modifier.weight(1f).onGloballyPositioned { state.uninstallBounds = it.boundsInRoot() })
        }
    }
}

@Composable
private fun Target(icon: ImageVector, label: String, over: Boolean, modifier: Modifier) {
    Row(
        modifier
            .height(42.dp)
            .clip(RoundedCornerShape(21.dp))
            .background(if (over) Color(0xCCFF453A) else Color(0x44000000)),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(18.dp))
        Spacer(Modifier.size(6.dp))
        Text(label, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun EditTop(state: HomeState) {
    Row(Modifier.fillMaxSize().padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Customise", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        Box(
            Modifier.clip(RoundedCornerShape(50)).background(Color.White).clickable { state.edit = false }.padding(horizontal = 18.dp, vertical = 8.dp)
        ) { Text("Done", color = Color.Black, fontWeight = FontWeight.SemiBold, fontSize = 14.sp) }
    }
}

@Composable
private fun EditBar(state: HomeState) {
    val ctx = LocalContext.current
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        EditButton(Icons.Rounded.Wallpaper, "Wallpaper", Modifier.weight(1f)) { Open.wallpaper(ctx) }
        EditButton(Icons.Rounded.Widgets, "Widgets", Modifier.weight(1f)) { state.gallery = true }
        EditButton(Icons.Rounded.Dock, "Dock", Modifier.weight(1f)) { state.dockSheet = true }
        EditButton(Icons.Rounded.Settings, "Settings", Modifier.weight(1f)) {
            ctx.startActivity(Intent(ctx, SettingsActivity::class.java))
        }
    }
}

@Composable
private fun EditButton(icon: ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(18.dp)).background(Color(0x66000000)).clickable(onClick = onClick).padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(36.dp).clip(CircleShape).background(Color(0x33FFFFFF)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = Color.White, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.height(6.dp))
        Text(label, color = Color.White, fontSize = 12.sp)
    }
}

@Suppress("unused")
private fun Offset.near(o: Offset, d: Float) = abs(x - o.x) < d && abs(y - o.y) < d
