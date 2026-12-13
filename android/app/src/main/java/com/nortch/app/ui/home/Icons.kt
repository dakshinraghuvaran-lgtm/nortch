package com.nortch.app.ui.home

import android.graphics.RectF
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nortch.app.data.Apps
import com.nortch.app.data.Badges
import com.nortch.app.data.Prefs
import com.nortch.app.ui.common.AppIconImage
import com.nortch.app.ui.theme.Ui
import kotlinx.coroutines.launch

/**
 * One app or folder on the home screen, in the dock, drawer or a folder.
 * Tap opens it; hold opens its menu; hold and move drags it.
 */
@Composable
fun LauncherItem(
    key: String,
    state: HomeState,
    from: From,
    size: Dp,
    shape: String,
    modifier: Modifier = Modifier,
    label: Boolean = true,
    badges: String = "count",
    bounce: Boolean = true,
    folderId: String? = null,
    labelColor: Color = Color.White,
    scale: Float = 1f,
    quality: Float = 1f,
    onTap: (() -> Unit)? = null,
) {
    val ctx = LocalContext.current
    val view = LocalView.current
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val settings by Prefs.settings.collectAsState()
    val iconVersion by Apps.version.collectAsState()
    val allApps by Apps.list.collectAsState()
    val isFolder = key.startsWith("folder:")
    val app = remember(key, allApps) { if (isFolder) null else Apps.get(key) }
    val folder = if (isFolder) settings.folder(key.removePrefix("folder:")) else null
    if (app == null && folder == null) {
        Spacer(modifier.size(size))
        return
    }
    val boundsRef = remember { arrayOf(Rect.Zero) }
    var pressed by remember { mutableStateOf(false) }
    val jump = remember { Animatable(0f) }
    val pressScale by animateFloatAsState(if (pressed) 0.88f else 1f, spring(dampingRatio = 0.55f, stiffness = 1200f), label = "p")
    val hidden = state.dragKey == key && from != From.DRAWER
    val folderHover = state.folderTarget == key
    val tap by rememberUpdatedState(onTap)

    fun open() {
        if (folder != null) {
            state.folder = folder.id
            return
        }
        val a = app ?: return
        if (bounce) scope.launch {
            jump.animateTo(-1f, tween(110))
            jump.animateTo(0f, spring(dampingRatio = 0.35f, stiffness = 500f))
        }
        val bounds = boundsRef[0]
        Apps.launch(ctx, a, view, RectF(bounds.left, bounds.top, bounds.right, bounds.bottom))
    }

    Column(
        modifier
            .onGloballyPositioned { boundsRef[0] = it.boundsInRoot() }
            .graphicsLayer {
                alpha = if (hidden) 0f else 1f
                val s = pressScale * scale * (if (folderHover) 1.12f else 1f)
                scaleX = s
                scaleY = s
                translationY = jump.value * with(density) { 14.dp.toPx() }
            }
            .pointerInput(key, from) {
                val slop = viewConfiguration.touchSlop
                val dragStart = with(density) { 10.dp.toPx() }
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = true)
                    pressed = true
                    // 0 = tap, 1 = moved away (the page scrolls), null = held down: long press.
                    val r = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                        var res = 1
                        while (true) {
                            val ev = awaitPointerEvent()
                            val c = ev.changes.firstOrNull { it.id == down.id }
                            if (c == null) break
                            if (c.changedToUp()) {
                                res = if (c.isConsumed) 1 else 0
                                // A tap on an icon is the icon's (not a double tap on the home screen).
                                c.consume()
                                break
                            }
                            if (c.isConsumed || (c.position - down.position).getDistance() > slop) break
                        }
                        res
                    }
                    pressed = false
                    when (r) {
                        0 -> if (tap != null) tap!!() else open()
                        1 -> {}
                        else -> {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            state.menu = MenuTarget(key, from, boundsRef[0], folderId)
                            var dragging = false
                            while (true) {
                                val ev = awaitPointerEvent()
                                val c = ev.changes.firstOrNull { it.id == down.id } ?: break
                                val pos = Offset(boundsRef[0].left, boundsRef[0].top) + c.position
                                if (c.changedToUp()) {
                                    c.consume()
                                    break
                                }
                                c.consume()
                                if (!dragging && (c.position - down.position).getDistance() > dragStart) {
                                    dragging = true
                                    state.startDrag(key, from, pos, folderId)
                                }
                                if (dragging) state.move(pos)
                            }
                            if (dragging) state.drop { k -> Apps.get(k)?.let { Apps.uninstall(ctx, it.pkg) } }
                        }
                    }
                }
            },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box {
            if (folder != null) FolderIcon(folder.apps, size, shape, settings.homeIconSize)
            else AppIconImage(app!!, size, shape, version = iconVersion, quality = quality)
            if (folderHover) Box(Modifier.size(size).clip(RoundedCornerShape(size * 0.3f)).border(2.dp, Color.White.copy(alpha = 0.8f), RoundedCornerShape(size * 0.3f)))
            if (app != null && badges != "off") Badge(app.pkg, badges, size)
            if (folder != null && badges != "off") FolderBadge(folder.apps, badges, size)
        }
        if (label) {
            Spacer(Modifier.height(5.dp))
            Text(
                folder?.name ?: app!!.label,
                style = Ui.OnWallpaper.copy(color = labelColor),
                fontSize = 11.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = size + 22.dp),
            )
        }
    }
}

/** A folder: a glass tile with up to nine small icons. */
@Composable
fun FolderIcon(apps: List<String>, size: Dp, shape: String, @Suppress("UNUSED_PARAMETER") homeSize: Int) {
    val version by Apps.version.collectAsState()
    val corner = when (shape) {
        "circle" -> size / 2
        "square" -> size * 0.1f
        else -> size * 0.26f
    }
    Box(
        Modifier
            .size(size)
            .clip(RoundedCornerShape(corner))
            .background(Color(0x55FFFFFF))
            .border(0.6.dp, Color(0x40FFFFFF), RoundedCornerShape(corner))
            .padding(size * 0.12f)
    ) {
        val small = (size * 0.76f - 4.dp) / 3
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            apps.take(9).chunked(3).forEach { row ->
                androidx.compose.foundation.layout.Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    row.forEach { k -> Apps.get(k)?.let { AppIconImage(it, small, shape, version = version) } ?: Spacer(Modifier.size(small)) }
                }
            }
        }
    }
}

@Composable
private fun Badge(pkg: String, style: String, size: Dp) {
    val counts by Badges.counts.collectAsState()
    val n = counts[pkg] ?: 0
    if (n <= 0) return
    BadgeView(n, style, size)
}

@Composable
private fun FolderBadge(apps: List<String>, style: String, size: Dp) {
    val counts by Badges.counts.collectAsState()
    val n = apps.sumOf { k -> Apps.get(k)?.let { counts[it.pkg] } ?: 0 }
    if (n <= 0) return
    BadgeView(n, style, size)
}

@Composable
private fun BadgeView(n: Int, style: String, size: Dp) {
    if (style == "dot") {
        Box(Modifier.offset(x = size - 11.dp, y = 1.dp).size(11.dp).clip(CircleShape).background(Ui.Red).border(1.5.dp, Color.White.copy(alpha = 0.9f), CircleShape))
    } else {
        Box(
            Modifier
                .offset { IntOffset((size - 14.dp).roundToPx(), (-4).dp.roundToPx()) }
                .height(19.dp)
                .widthIn(min = 19.dp)
                .clip(RoundedCornerShape(50))
                .background(Ui.Red)
                .padding(horizontal = 5.dp),
            contentAlignment = Alignment.Center,
        ) { Text(if (n > 99) "99+" else n.toString(), color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
    }
}

/** The icon following the finger while dragging. */
@Composable
fun DragGhost(state: HomeState, size: Dp, shape: String) {
    val key = state.dragKey ?: return
    val settings by Prefs.settings.collectAsState()
    val density = LocalDensity.current
    val half = with(density) { (size / 2).toPx() }
    Box(
        Modifier
            .offset { IntOffset((state.dragPos.x - half).toInt(), (state.dragPos.y - half * 1.4f).toInt()) }
            .graphicsLayer {
                scaleX = 1.15f
                scaleY = 1.15f
                shadowElevation = 24f
            }
    ) {
        if (key.startsWith("folder:")) settings.folder(key.removePrefix("folder:"))?.let { FolderIcon(it.apps, size, shape, settings.homeIconSize) }
        else Apps.get(key)?.let { AppIconImage(it, size, shape) }
    }
}
