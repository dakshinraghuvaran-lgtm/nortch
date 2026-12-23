package com.nortch.app.ui.common

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nortch.app.data.AppInfo
import com.nortch.app.data.Apps
import com.nortch.app.ui.theme.LocalAccent
import com.nortch.app.ui.theme.LocalGlass
import com.nortch.app.ui.theme.Ui

/** A dark see-through panel (the look of the island, widgets and menus). */
@Composable
fun Glass(
    modifier: Modifier = Modifier,
    radius: Dp = 24.dp,
    alpha: Float = 0.5f,
    tint: Color = Color(0xFF1C1C1E),
    border: Boolean = true,
    content: @Composable () -> Unit,
) {
    val g = LocalGlass.current
    val shape = RoundedCornerShape(radius)
    Box(
        modifier
            .clip(shape)
            .background(tint.copy(alpha = (alpha * g).coerceIn(0.08f, 0.97f)))
            .then(if (border) Modifier.border(0.7.dp, Brush.verticalGradient(listOf(Color(0x40FFFFFF), Color(0x10FFFFFF))), shape) else Modifier)
    ) { content() }
}

/** Shrinks a little while pressed. */
@Composable
fun Modifier.pressScale(interaction: MutableInteractionSource, to: Float = 0.92f): Modifier {
    val pressed by interaction.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed) to else 1f, spring(dampingRatio = 0.6f, stiffness = 900f), label = "press")
    return this.scale(s)
}

@Composable
fun RoundButton(icon: ImageVector, desc: String, modifier: Modifier = Modifier, size: Dp = 44.dp, tint: Color = Ui.Ink, bg: Color = Color(0x26FFFFFF), onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    Box(
        modifier
            .size(size)
            .pressScale(src)
            .clip(CircleShape)
            .background(bg)
            .clickable(interactionSource = src, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, desc, tint = tint, modifier = Modifier.size(size * 0.5f)) }
}

/** The black and white app icons around here ("kit", "kitblack"…, see KitIcons), or null for the apps' own. Only the island sets it. */
val LocalIconKit = androidx.compose.runtime.compositionLocalOf<String?> { null }

/** An app's icon in the chosen shape (drawn off the main thread, then cached). */
@Composable
fun AppIconImage(app: AppInfo, size: Dp, shape: String, modifier: Modifier = Modifier, version: Int = 0, quality: Float = 1f) {
    val px = with(LocalDensity.current) { (size * quality).roundToPx() }
    val kit = LocalIconKit.current
    if (kit != null) {
        KitIcon(app, size, px, if (shape == "circle") "circle" else "rounded", kit, modifier)
        return
    }
    // (Drawn again when an app changes its icon or you change how icons look.)
    val look by Apps.version.collectAsState()
    var bmp by remember(app.key, px, shape, version, look) { mutableStateOf(Apps.cached(app, px, shape)) }
    LaunchedEffect(app.key, px, shape, version, look) {
        if (bmp == null) bmp = Apps.icon(app, px, shape)
    }
    val b = bmp
    if (b != null) Image(b, app.label, modifier.size(size), contentScale = ContentScale.Fit)
    else Box(modifier.size(size).clip(RoundedCornerShape(size * 0.28f)).background(Color(0x33FFFFFF)))
}

@Composable
private fun KitIcon(app: AppInfo, size: Dp, px: Int, shape: String, kit: String, modifier: Modifier) {
    val look by Apps.version.collectAsState()
    val inspect = androidx.compose.ui.platform.LocalInspectionMode.current
    var bmp by remember(app.key, px, shape, kit, look) { mutableStateOf(if (inspect) Apps.kitIcon(app, px, shape, kit) else Apps.kitCached(app, px, shape, kit)) }
    LaunchedEffect(app.key, px, shape, kit, look) {
        if (bmp == null) bmp = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { Apps.kitIcon(app, px, shape, kit) }
    }
    val b = bmp
    if (b != null) Image(b, app.label, modifier.size(size), contentScale = ContentScale.Fit)
    // (Its plain tile for a moment, the first time: nothing jumps when the drawing comes.)
    else Box(modifier.size(size).clip(if (shape == "circle") CircleShape else RoundedCornerShape(size * 0.24f)).background(Color(com.nortch.app.madrid.KitIcons.paper(kit))))
}

@Composable
fun Art(art: ImageBitmap?, modifier: Modifier = Modifier, shape: Shape = RoundedCornerShape(10.dp), placeholder: Color = Color(0xFF2C2C2E)) {
    Box(modifier.clip(shape).background(placeholder), contentAlignment = Alignment.Center) {
        if (art != null) Image(art, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Icon(Icons.Rounded.MusicNote, null, tint = Ui.InkFaint, modifier = Modifier.size(22.dp))
    }
}

/* ---------------- settings rows (used by Settings and sheets) ---------------- */

@Composable
fun Section(title: String, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(title.uppercase(), color = Ui.InkDim, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 6.dp, bottom = 6.dp))
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Ui.Panel)) { content() }
    }
}

@Composable
fun RowItem(title: String, subtitle: String? = null, icon: ImageVector? = null, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, trailing: @Composable () -> Unit = {}) {
    Row(
        modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (icon != null) {
            Box(Modifier.size(30.dp).clip(RoundedCornerShape(8.dp)).background(LocalAccent.current.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = LocalAccent.current, modifier = Modifier.size(18.dp))
            }
        }
        Column(Modifier.weight(1f)) {
            Text(title, color = Ui.Ink, fontSize = 15.sp)
            if (subtitle != null) Text(subtitle, color = Ui.InkDim, fontSize = 12.5.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
        trailing()
    }
}

@Composable
fun ToggleRow(title: String, checked: Boolean, subtitle: String? = null, icon: ImageVector? = null, onChange: (Boolean) -> Unit) {
    RowItem(title, subtitle, icon, onClick = { onChange(!checked) }) {
        Switch(checked, onChange, colors = SwitchDefaults.colors(checkedTrackColor = LocalAccent.current, checkedThumbColor = Color.White))
    }
}

@Composable
fun SliderRow(title: String, value: Float, range: ClosedFloatingPointRange<Float>, steps: Int = 0, label: (Float) -> String, onChange: (Float) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = Ui.Ink, fontSize = 15.sp, modifier = Modifier.weight(1f))
            Text(label(value), color = Ui.InkDim, fontSize = 13.sp)
        }
        androidx.compose.material3.Slider(
            value, onChange, valueRange = range, steps = steps,
            colors = androidx.compose.material3.SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = LocalAccent.current, inactiveTrackColor = Color(0x33FFFFFF)),
        )
    }
}

/** A row of choices (segmented). */
@Composable
fun <T> Choice(title: String?, options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp)) {
        if (title != null) Text(title, color = Ui.Ink, fontSize = 15.sp, modifier = Modifier.padding(bottom = 8.dp))
        androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(options.size) { i ->
                val (v, label) = options[i]
                val on = v == selected
                Box(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (on) LocalAccent.current else Color(0x1FFFFFFF))
                        .clickable { onSelect(v) }
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                ) { Text(label, color = if (on) Color.White else Ui.Ink, fontSize = 13.5.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal) }
            }
        }
    }
}

@Composable
fun Divider() = Box(Modifier.fillMaxWidth().padding(start = 14.dp).size(height = 0.6.dp, width = 0.dp).background(Ui.Line))

@Composable
fun rememberContext() = LocalContext.current
