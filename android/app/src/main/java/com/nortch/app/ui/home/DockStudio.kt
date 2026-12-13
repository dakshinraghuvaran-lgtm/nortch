package com.nortch.app.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nortch.app.data.DockSettings
import com.nortch.app.data.IconShapes
import com.nortch.app.data.Prefs
import com.nortch.app.ui.common.Choice
import com.nortch.app.ui.common.Glass
import com.nortch.app.ui.common.SliderRow
import com.nortch.app.ui.common.ToggleRow
import com.nortch.app.ui.theme.Ui
import com.nortch.app.util.parseColor
import kotlin.math.roundToInt

/** Dock presets: one tap for a whole look. */
val DOCK_PRESETS: List<Pair<String, (DockSettings) -> DockSettings>> = listOf(
    "Glass" to { d -> d.copy(style = "glass", color = "#1C1C1E", opacity = 0.55f, radius = 30, padding = 10, fullWidth = false, border = true, shadow = true, labels = false) },
    "Mac" to { d -> d.copy(style = "glass", color = "#E5E5EA", opacity = 0.32f, radius = 22, padding = 8, fullWidth = false, magnify = true, magnifyAmount = 1.5f, border = true, labels = false) },
    "Pill" to { d -> d.copy(style = "solid", color = "#000000", opacity = 0.7f, radius = 60, padding = 10, fullWidth = false, border = false) },
    "Bar" to { d -> d.copy(style = "solid", color = "#101012", opacity = 0.85f, radius = 0, padding = 12, fullWidth = true, sideMargin = 0, bottomMargin = 0, border = false, shadow = false) },
    "Neon" to { d -> d.copy(style = "outline", color = "#40C8E0", opacity = 0.5f, radius = 28, padding = 10, border = false, shadow = true) },
    "Sunset" to { d -> d.copy(style = "gradient", color = "#FF375F", color2 = "#FF9F0A", opacity = 0.75f, radius = 30, padding = 10, border = true) },
    "Ocean" to { d -> d.copy(style = "gradient", color = "#0A84FF", color2 = "#30D158", opacity = 0.6f, radius = 30, padding = 10, border = true) },
    "Clean" to { d -> d.copy(style = "none", labels = true, shadow = false, border = false, padding = 6) },
)

val SWATCHES = listOf("#1C1C1E", "#000000", "#FFFFFF", "#E5E5EA", "#0A84FF", "#BF5AF2", "#FF375F", "#FF453A", "#FF9F0A", "#FFD60A", "#30D158", "#40C8E0", "#5E5CE6", "#3A3A5C", "#8E8E93")

/**
 * Customise the dock with it in view: this panel sits at the top so every change
 * shows on the real dock below, live.
 */
@Composable
fun DockStudio(onClose: () -> Unit) {
    val s by Prefs.settings.collectAsState()
    val d = s.dock
    fun set(f: (DockSettings) -> DockSettings) = Prefs.update { it.copy(dock = f(it.dock)) }
    Glass(Modifier.fillMaxWidth().statusBarsPadding().padding(10.dp), radius = 26.dp, alpha = 0.92f, tint = Color(0xFF161618)) {
        Column {
            Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 10.dp, top = 12.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Dock", color = Ui.Ink, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Box(Modifier.clip(RoundedCornerShape(50)).background(Color.White).clickable(onClick = onClose).padding(horizontal = 16.dp, vertical = 7.dp)) {
                    Text("Done", color = Color.Black, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                }
            }
            Column(Modifier.heightIn(max = 430.dp).verticalScroll(rememberScrollState()).padding(bottom = 10.dp)) { DockControls() }
        }
    }
}

/** Every dock option (shared by the dock panel on the home screen and Settings). */
@Composable
fun DockControls() {
    val s by Prefs.settings.collectAsState()
    val d = s.dock
    fun set(f: (DockSettings) -> DockSettings) = Prefs.update { it.copy(dock = f(it.dock)) }
    Column {
        Text("Looks", color = Ui.InkDim, fontSize = 12.sp, modifier = Modifier.padding(start = 18.dp, top = 6.dp))
        LazyRow(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 14.dp)) {
            items(DOCK_PRESETS.size) { i ->
                val (name, f) = DOCK_PRESETS[i]
                Box(Modifier.clip(RoundedCornerShape(50)).background(Color(0x22FFFFFF)).clickable { set(f) }.padding(horizontal = 14.dp, vertical = 8.dp)) {
                    Text(name, color = Ui.Ink, fontSize = 13.5.sp)
                }
            }
        }
        Choice("Style", listOf("glass" to "Glass", "solid" to "Solid", "gradient" to "Gradient", "outline" to "Outline", "none" to "No background"), d.style) { v -> set { it.copy(style = v) } }
        ColorRow("Colour", d.color) { c -> set { it.copy(color = c) } }
        if (d.style == "gradient") ColorRow("Second colour", d.color2) { c -> set { it.copy(color2 = c) } }
        SliderRow("See-through", 1f - d.opacity, 0f..1f, label = { "${(it * 100).roundToInt()}%" }) { v -> set { it.copy(opacity = 1f - v) } }
        SliderRow("Icon size", d.iconSize.toFloat(), 36f..76f, label = { "${it.roundToInt()}" }) { v -> set { it.copy(iconSize = v.roundToInt()) } }
        SliderRow("Icons per page", d.perPage.toFloat(), 3f..8f, steps = 4, label = { "${it.roundToInt()}" }) { v -> set { it.copy(perPage = v.roundToInt()) } }
        SliderRow("Space between icons", d.gap.toFloat(), 0f..28f, label = { "${it.roundToInt()}" }) { v -> set { it.copy(gap = v.roundToInt()) } }
        SliderRow("Corner roundness", d.radius.toFloat(), 0f..60f, label = { "${it.roundToInt()}" }) { v -> set { it.copy(radius = v.roundToInt()) } }
        SliderRow("Inner padding", d.padding.toFloat(), 0f..26f, label = { "${it.roundToInt()}" }) { v -> set { it.copy(padding = v.roundToInt()) } }
        SliderRow("Lift from bottom", d.bottomMargin.toFloat(), 0f..70f, label = { "${it.roundToInt()}" }) { v -> set { it.copy(bottomMargin = v.roundToInt()) } }
        SliderRow("Side margin", d.sideMargin.toFloat(), 0f..70f, label = { "${it.roundToInt()}" }) { v -> set { it.copy(sideMargin = v.roundToInt()) } }
        ToggleRow("Full width", d.fullWidth) { v -> set { it.copy(fullWidth = v) } }
        ToggleRow("Magnify under your finger", d.magnify, "Slide along the dock: icons grow like a Mac. Let go on one to open it.") { v -> set { it.copy(magnify = v) } }
        if (d.magnify) SliderRow("Magnify amount", d.magnifyAmount, 1.1f..1.8f, label = { "${(it * 100).roundToInt()}%" }) { v -> set { it.copy(magnifyAmount = v) } }
        Choice("Icon shape", listOf("same" to "Same as home") + IconShapes.names, d.iconShape) { v -> set { it.copy(iconShape = v) } }
        Choice("Notification badges", listOf("count" to "Number", "dot" to "Dot", "off" to "Off"), d.badges) { v -> set { it.copy(badges = v) } }
        ToggleRow("App names", d.labels) { v -> set { it.copy(labels = v) } }
        ToggleRow("Bounce when opening", d.bounce) { v -> set { it.copy(bounce = v) } }
        ToggleRow("Haptic ticks", d.haptics) { v -> set { it.copy(haptics = v) } }
        ToggleRow("Search button", d.searchButton) { v -> set { it.copy(searchButton = v) } }
        ToggleRow("All-apps button", d.drawerButton) { v -> set { it.copy(drawerButton = v) } }
        ToggleRow("Album colours while music plays", d.albumTint) { v -> set { it.copy(albumTint = v) } }
        ToggleRow("Shadow", d.shadow) { v -> set { it.copy(shadow = v) } }
        ToggleRow("Light edge", d.border) { v -> set { it.copy(border = v) } }
        ToggleRow("Page dots", d.pageDots) { v -> set { it.copy(pageDots = v) } }
        ToggleRow("Hide on the widgets page", d.hideOnWidgets) { v -> set { it.copy(hideOnWidgets = v) } }
    }
}

@Composable
fun ColorRow(title: String, selected: String, onPick: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp)) {
        Text(title, color = Ui.Ink, fontSize = 15.sp, modifier = Modifier.padding(bottom = 8.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(SWATCHES.size) { i ->
                val c = SWATCHES[i]
                val on = c.equals(selected, ignoreCase = true)
                Box(
                    Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(parseColor(c))
                        .border(if (on) 2.5.dp else 0.8.dp, if (on) Color.White else Color(0x40FFFFFF), CircleShape)
                        .clickable { onPick(c) }
                )
            }
        }
    }
}
