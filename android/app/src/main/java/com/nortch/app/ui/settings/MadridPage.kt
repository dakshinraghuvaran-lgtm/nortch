package com.nortch.app.ui.settings

import android.graphics.RectF
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.nortch.app.data.Apps
import com.nortch.app.data.Prefs
import com.nortch.app.island.IslandEvents
import com.nortch.app.island.KitLook
import com.nortch.app.madrid.Kit
import com.nortch.app.madrid.MadridFont
import com.nortch.app.madrid.MadridLook
import com.nortch.app.madrid.rememberMadridArt
import com.nortch.app.ui.common.AppIconImage
import com.nortch.app.ui.common.LocalIconKit
import com.nortch.app.ui.common.Section
import com.nortch.app.ui.common.ToggleRow
import com.nortch.app.ui.theme.Ui

/* The Real Madrid design's own part of the club page: its kit, icons and shirt, inside the Nortch. */

internal fun LazyListScope.madridPage() {
    item { KitPart() }
    item { IconsPart() }
    item { ShirtPart() }
    item { OwnIcon() }
}

@Composable
private fun Big(text: String) = Text(text.uppercase(), color = Ui.Ink, fontSize = 21.sp, fontFamily = MadridFont, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 22.dp, end = 16.dp, top = 16.dp, bottom = 4.dp))

@Composable
private fun Small(text: String) = Text(text, color = Ui.InkDim, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 22.dp, vertical = 4.dp))

/** The three kits, each a little open Nortch. */
@Composable
private fun KitPart() {
    val s by Prefs.settings.collectAsState()
    val now = Kit.of(s.kit)
    Column {
        Big("Your kit")
        Small("How the Nortch looks when it's open. Your home screen and wallpaper stay as they are.")
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Kit.entries.forEach { k ->
                Column(
                    Modifier.weight(1f).clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null) { Prefs.update { it.copy(kit = k.id) } },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    KitNortch(k, k == now)
                    Text(k.label, color = if (k == now) Ui.Ink else Ui.InkDim, fontSize = 13.sp, fontWeight = if (k == now) FontWeight.SemiBold else FontWeight.Normal, modifier = Modifier.padding(top = 6.dp))
                }
            }
        }
        if (s.island.enabled) WideButton("Open the Nortch", light = true, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) { IslandEvents.open("club") }
    }
}

@Composable
private fun KitNortch(kit: Kit, on: Boolean) {
    val art = rememberMadridArt()
    val look = KitLook.of(kit.id)
    val shape = RoundedCornerShape(bottomStart = 20.dp, bottomEnd = 20.dp)
    androidx.compose.foundation.Canvas(
        Modifier.fillMaxWidth().aspectRatio(0.92f).clip(shape).background(Color(0xFF0B0B0C)).border(if (on) 2.5.dp else 1.dp, if (on) Color.White else Color(0x40FFFFFF), shape),
    ) {
        val c = drawContext.canvas.nativeCanvas
        val w = size.width
        val h = size.height
        val g = w * 0.07f
        val gap = w * 0.045f
        val rad = w * 0.055f
        val o = mapOf("kit" to kit.id, "name" to "Cris", "number" to "7")
        val bar = h * 0.15f
        val y0 = h * 0.12f
        val ch = (h - y0 - bar - gap * 2 - g) / 2
        val small = (w - g * 2 - gap) * 0.36f
        art.widget(c, RectF(g, y0, w - g - gap - small, y0 + ch), rad, "m_clock", o, "20:27", "Saturday, 15 August")
        art.widget(c, RectF(w - g - small, y0, w - g, y0 + ch), rad, "m_jersey", o)
        art.widget(c, RectF(g, y0 + ch + gap, g + small, y0 + ch * 2 + gap), rad, "m_medal", o)
        art.widget(c, RectF(g + small + gap, y0 + ch + gap, w - g, y0 + ch * 2 + gap), rad, "m_trophies", o)
        // The bar along the bottom.
        val b = androidx.compose.ui.geometry.Offset(g, h - g - bar)
        drawRoundRect(look.paper, b, androidx.compose.ui.geometry.Size(w - g * 2, bar), androidx.compose.ui.geometry.CornerRadius(bar / 2))
        if (kit == Kit.AWAY) drawRoundRect(look.edge, b, androidx.compose.ui.geometry.Size(w - g * 2, bar), androidx.compose.ui.geometry.CornerRadius(bar / 2), style = androidx.compose.ui.graphics.drawscope.Stroke(density))
        val step = (w - g * 2) / 6
        for (k in 0 until 6) {
            val x = g + step * (k + 0.5f)
            val r = bar * 0.17f
            if (k == 0) drawRoundRect(look.fill, androidx.compose.ui.geometry.Offset(x - step * 0.4f, h - g - bar * 0.86f), androidx.compose.ui.geometry.Size(step * 0.8f, bar * 0.72f), androidx.compose.ui.geometry.CornerRadius(bar * 0.2f))
            drawCircle(if (k == 0) look.onFill else look.ink.main, r, androidx.compose.ui.geometry.Offset(x, h - g - bar / 2))
        }
    }
}

@Composable
private fun IconsPart() {
    val s by Prefs.settings.collectAsState()
    val all by Apps.list.collectAsState()
    val some = remember(all, s.island.apps, s.dock.apps) { (s.island.apps.ifEmpty { s.dock.apps }).mapNotNull { Apps.get(it) }.let { (it + all).distinct() }.take(5) }
    Column {
        Big("App icons")
        CompositionLocalProvider(LocalIconKit provides KitLook.of(s.kit).icons.takeIf { s.kitIcons }) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 10.dp), horizontalArrangement = Arrangement.SpaceBetween) { some.forEach { AppIconImage(it, 52.dp, if (s.kitIcons) "rounded" else s.iconShape) } }
        }
        Section("In the Nortch") {
            ToggleRow("Real Madrid icons", s.kitIcons, "Every app's icon as a tile of the kit, only inside the Nortch") { v -> Prefs.update { it.copy(kitIcons = v) } }
        }
    }
}

@Composable
private fun ShirtPart() {
    val s by Prefs.settings.collectAsState()
    val art = rememberMadridArt()
    Column {
        Big("Your shirt")
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.foundation.Canvas(Modifier.size(108.dp, 114.dp)) {
                art.widget(drawContext.canvas.nativeCanvas, RectF(0f, 0f, size.width, size.height), 20.dp.toPx(), "m_jersey", mapOf("kit" to s.kit, "name" to s.shirtName, "number" to s.shirtNumber))
            }
            Column(Modifier.weight(1f)) {
                WordRow("Name", s.shirtName, "MADRID", 14) { v -> Prefs.update { it.copy(shirtName = v) } }
                WordRow("Number", s.shirtNumber, "10", 2, digits = true) { v -> Prefs.update { it.copy(shirtNumber = v) } }
            }
        }
    }
}

@Composable
private fun WordRow(title: String, value: String, hint: String, most: Int, digits: Boolean = false, onChange: (String) -> Unit) {
    var text by remember { mutableStateOf(value) }
    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = Ui.Ink, fontSize = 15.sp, modifier = Modifier.width(66.dp))
        Box(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(Color(0x1FFFFFFF)).padding(12.dp)) {
            if (text.isEmpty()) Text(hint, color = Ui.InkFaint, fontSize = 15.sp)
            BasicTextField(
                text, {
                    text = it.filter { c -> !digits || c.isDigit() }.take(most)
                    onChange(text.trim())
                },
                singleLine = true, textStyle = TextStyle(color = Ui.Ink, fontSize = 15.sp),
                keyboardOptions = KeyboardOptions(
                    keyboardType = if (digits) KeyboardType.Number else KeyboardType.Text,
                    capitalization = KeyboardCapitalization.Characters,
                ),
                cursorBrush = SolidColor(Color.White), modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun WideButton(text: String, light: Boolean = false, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier.fillMaxWidth().height(50.dp).clip(RoundedCornerShape(25.dp)).background(if (light) Color.White else Color(0x26FFFFFF)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = if (light) Color.Black else Ui.Ink, fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun OwnIcon() {
    val ctx = LocalContext.current
    val test = androidx.compose.ui.platform.LocalInspectionMode.current
    var now by remember { mutableStateOf(if (test) "home" else MadridLook.appIcon(ctx)) }
    var ask by remember { mutableStateOf<String?>(null) }
    Column {
        Big("Nortch's own icon")
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            listOf("" to "Normal", "home" to "White", "away" to "Black", "gold" to "Gold").forEach { (id, name) ->
                Column(Modifier.clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null) { if (now != id) ask = id }, horizontalAlignment = Alignment.CenterHorizontally) {
                    val shape = RoundedCornerShape(16.dp)
                    Box(Modifier.size(68.dp).border(2.dp, if (now == id) Color.White else Color.Transparent, RoundedCornerShape(20.dp)).padding(5.dp)) {
                        val (back, front) = when (id) {
                            "home" -> com.nortch.app.R.drawable.ic_madrid_white_bg to com.nortch.app.R.drawable.ic_madrid_black_fg
                            "away" -> com.nortch.app.R.drawable.ic_madrid_black_bg to com.nortch.app.R.drawable.ic_madrid_white_fg
                            "gold" -> com.nortch.app.R.drawable.ic_madrid_gold_bg to com.nortch.app.R.drawable.ic_madrid_gold_fg
                            else -> com.nortch.app.R.drawable.ic_launcher_background to com.nortch.app.R.drawable.ic_launcher_foreground
                        }
                        // As a home screen shows it: the middle two thirds, cut to a shape.
                        androidx.compose.foundation.Canvas(Modifier.fillMaxSize().clip(shape)) {
                            for (r in intArrayOf(back, front)) androidx.core.content.ContextCompat.getDrawable(ctx, r)?.let { d ->
                                val pad = (size.width * 0.25f).toInt()
                                d.setBounds(-pad, -pad, size.width.toInt() + pad, size.height.toInt() + pad)
                                d.draw(drawContext.canvas.nativeCanvas)
                            }
                        }
                    }
                    Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (now == id) Icon(Icons.Rounded.Check, null, tint = Ui.Ink, modifier = Modifier.size(14.dp))
                        Text(name, color = if (now == id) Ui.Ink else Ui.InkDim, fontSize = 12.5.sp)
                    }
                }
            }
        }
    }
    ask?.let { id ->
        Dialog({ ask = null }) {
            Column(Modifier.clip(RoundedCornerShape(24.dp)).background(Ui.Panel).padding(20.dp)) {
                Text("Change Nortch's icon?", color = Ui.Ink, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Text("If Nortch is on your home screen, its icon may disappear from there. It's still in your app list: just drag it back.", color = Ui.InkDim, fontSize = 14.sp, modifier = Modifier.padding(vertical = 10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    WideButton("Cancel", modifier = Modifier.weight(1f)) { ask = null }
                    WideButton("Change it", light = true, modifier = Modifier.weight(1f)) {
                        ask = null
                        if (MadridLook.setAppIcon(ctx, id)) now = id else Toast.makeText(ctx, "This phone didn't allow it", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }
}
