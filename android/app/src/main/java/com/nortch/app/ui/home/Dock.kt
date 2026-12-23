package com.nortch.app.ui.home

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nortch.app.data.Apps
import com.nortch.app.data.DockSettings
import com.nortch.app.data.Prefs
import com.nortch.app.media.MediaHub
import com.nortch.app.ui.theme.LocalGlass
import com.nortch.app.util.Haptics
import com.nortch.app.util.parseColor
import kotlin.math.ceil
import kotlin.math.exp

/** The dock's background in the chosen style. */
@Composable
fun Modifier.dockLook(d: DockSettings, tint: Color?, radius: Dp): Modifier {
    val g = LocalGlass.current
    val shape = RoundedCornerShape(radius)
    val base = parseColor(d.color)
    val c1 by animateColorAsState(if (tint != null) lerp(base, tint, 0.55f) else base, tween(700), label = "tint")
    val c2 = parseColor(d.color2)
    val a = (d.opacity * if (d.style == "glass") g else 1f).coerceIn(0f, 1f)
    var m = this
    if (d.shadow && d.style != "none") m = m.shadow(10.dp, shape, clip = false, ambientColor = Color(0x55000000), spotColor = Color(0x66000000))
    m = m.clip(shape)
    m = when (d.style) {
        "solid" -> m.background(c1.copy(alpha = a.coerceAtLeast(0.15f)))
        "gradient" -> m.background(Brush.horizontalGradient(listOf(c1.copy(alpha = a), c2.copy(alpha = a))))
        "outline" -> m.background(c1.copy(alpha = a * 0.25f)).border(1.6.dp, lerp(c1, Color.White, 0.55f).copy(alpha = 0.75f), shape)
        "none" -> m
        else -> m.background(Brush.verticalGradient(listOf(c1.copy(alpha = a * 0.85f), c1.copy(alpha = a))))
    }
    if (d.border && d.style != "outline" && d.style != "none") m = m.border(0.7.dp, Brush.verticalGradient(listOf(Color(0x50FFFFFF), Color(0x12FFFFFF))), shape)
    return m
}

@Composable
fun Dock(state: HomeState, modifier: Modifier = Modifier) {
    val settings by Prefs.settings.collectAsState()
    val now by MediaHub.now.collectAsState()
    @Suppress("UNUSED_VARIABLE") val all by Apps.list.collectAsState()
    val d = settings.dock
    val ctx = LocalContext.current
    val view = LocalView.current
    val density = LocalDensity.current
    val apps = if (state.dragging) state.dockWork.toList() else d.apps.filter { it.startsWith("folder:") || Apps.get(it) != null }
    val shape = if (d.iconShape == "same") settings.iconShape else d.iconShape
    val gap = d.gap.dp
    // All of one size, small enough to fit a narrow screen.
    val cells = minOf(apps.size, d.perPage) + (if (d.searchButton) 1 else 0) + (if (d.drawerButton) 1 else 0)
    val room = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp.dp - (d.sideMargin.dp + d.padding.dp + 2.dp) * 2 - gap * (cells - 1).coerceAtLeast(0)
    val size = d.iconSize.dp.coerceAtMost((room / cells.coerceAtLeast(1)).coerceAtLeast(24.dp))
    val pages = maxOf(1, ceil(apps.size / d.perPage.toFloat()).toInt())
    val magnify = d.magnify && pages == 1 && !state.dragging
    val tint = if (d.albumTint && now?.playing == true) Color(now!!.color) else com.nortch.app.data.Clubs.of(settings)?.takeIf { !it.retro }?.let { Color(it.accent) }

    // Finger position along the dock (for magnification), root px; NaN = not touching.
    var fingerX by remember { mutableFloatStateOf(Float.NaN) }
    var lastHover by remember { mutableStateOf(-1) }

    Column(
        modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(start = d.sideMargin.dp, end = d.sideMargin.dp, bottom = d.bottomMargin.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .then(if (d.fullWidth) Modifier.fillMaxWidth() else Modifier)
                .onGloballyPositioned { state.dockBounds = it.boundsInRoot() }
                .pointerInput(magnify, apps) {
                    if (!magnify) return@pointerInput
                    val slop = viewConfiguration.touchSlop
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        fingerX = state.dockBounds.left + down.position.x
                        var slid = false
                        while (true) {
                            val ev = awaitPointerEvent(PointerEventPass.Initial)
                            val c = ev.changes.firstOrNull { it.id == down.id } ?: break
                            fingerX = state.dockBounds.left + c.position.x
                            if ((c.position - down.position).getDistance() > slop) slid = true
                            if (slid) {
                                val over = state.dockCells.entries.firstOrNull { fingerX in it.value.left..it.value.right }?.key ?: -1
                                if (over != lastHover && over >= 0 && d.haptics) Haptics.tick(view)
                                lastHover = over
                            }
                            if (c.changedToUp()) {
                                // Slide along the dock and let go on an icon: opens it.
                                if (slid && !c.isConsumed && state.menu == null && !state.dragging && c.position.y > -40) {
                                    val k = apps.getOrNull(lastHover)
                                    val app = k?.let { Apps.get(it) }
                                    if (app != null) Apps.launch(ctx, app)
                                    else if (k != null && k.startsWith("folder:")) state.folder = k.removePrefix("folder:")
                                }
                                break
                            }
                        }
                        fingerX = Float.NaN
                        lastHover = -1
                    }
                }
                .dockLook(d, tint, d.radius.dp)
                .padding(horizontal = d.padding.dp + 2.dp, vertical = d.padding.dp),
            contentAlignment = Alignment.Center,
        ) {
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.Center) {
                if (d.searchButton) {
                    DockButton(Icons.Rounded.Search, "Search", size) { state.search = true }
                    Spacer(Modifier.width(gap))
                }
                if (pages == 1) {
                    Row(horizontalArrangement = Arrangement.spacedBy(gap), verticalAlignment = Alignment.Bottom) {
                        apps.forEachIndexed { i, k ->
                            DockCell(state, i, k, size, shape, d, fingerX, magnify, density.density)
                        }
                        if (apps.isEmpty()) Spacer(Modifier.size(size))
                    }
                } else {
                    val pager = rememberPagerState { pages }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        HorizontalPager(pager, Modifier.width(size * d.perPage + gap * (d.perPage - 1)), beyondViewportPageCount = 0) { p ->
                            Row(horizontalArrangement = Arrangement.spacedBy(gap), verticalAlignment = Alignment.Bottom) {
                                for (i in p * d.perPage until minOf(apps.size, (p + 1) * d.perPage)) {
                                    DockCell(state, i, apps[i], size, shape, d, Float.NaN, false, density.density)
                                }
                            }
                        }
                        if (d.pageDots) {
                            Spacer(Modifier.height(5.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                repeat(pages) { p ->
                                    Box(Modifier.size(5.dp).clip(CircleShape).background(if (p == pager.currentPage) Color.White else Color(0x66FFFFFF)))
                                }
                            }
                        }
                    }
                }
                if (d.drawerButton) {
                    Spacer(Modifier.width(gap))
                    DockButton(Icons.Rounded.Apps, "All apps", size) { state.drawer = true }
                }
            }
        }
    }
}

@Composable
private fun DockCell(state: HomeState, index: Int, key: String, size: Dp, shape: String, d: DockSettings, fingerX: Float, magnify: Boolean, density: Float) {
    var center by remember { mutableFloatStateOf(0f) }
    val sizePx = size.value * density
    val target = if (magnify && !fingerX.isNaN()) {
        val dist = (fingerX - center) / (sizePx * 1.25f)
        1f + (d.magnifyAmount - 1f) * exp(-dist * dist)
    } else 1f
    val s by animateFloatAsState(target, if (fingerX.isNaN()) spring(dampingRatio = 0.6f, stiffness = 500f) else spring(stiffness = 3000f), label = "mag")
    DisposableEffect(index) { onDispose { state.dockCells.remove(index) } }
    Box(
        Modifier
            .width(size * s)
            .onGloballyPositioned {
                val b = it.boundsInRoot()
                state.dockCells[index] = b
                center = it.positionInRoot().x + b.width / 2
            },
        contentAlignment = Alignment.BottomCenter,
    ) {
        Box(Modifier.graphicsLayer {
            scaleX = s
            scaleY = s
            transformOrigin = TransformOrigin(0.5f, 1f)
        }) {
            LauncherItem(
                key, state, From.DOCK, size, shape,
                label = d.labels, badges = d.badges, bounce = d.bounce,
                quality = if (d.magnify) d.magnifyAmount else 1f,
            )
        }
    }
}

@Composable
private fun DockButton(icon: androidx.compose.ui.graphics.vector.ImageVector, desc: String, size: Dp, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    Box(
        Modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.28f))
            .background(Color(0x33FFFFFF))
            .clickable(interactionSource = src, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, desc, tint = Color.White, modifier = Modifier.size(size * 0.5f)) }
}
