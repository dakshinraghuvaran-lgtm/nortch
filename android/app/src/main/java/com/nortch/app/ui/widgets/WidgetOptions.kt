package com.nortch.app.ui.widgets

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nortch.app.data.Prefs
import com.nortch.app.data.WidgetItem
import com.nortch.app.ui.common.Choice
import com.nortch.app.ui.common.ToggleRow
import com.nortch.app.ui.theme.LocalAccent
import com.nortch.app.ui.theme.Ui

private val STYLE_CHOICES = GRADIENTS.keys.map { it to it.replaceFirstChar { c -> c.uppercase() } }

/** The options that belong to one kind of widget. */
@Composable
fun WidgetSpecificOptions(w: WidgetItem, set: (String, String) -> Unit, onPickApps: () -> Unit) {
    val s by Prefs.settings.collectAsState()
    when (w.kind) {
        "digital", "flip", "quote", "countdown" -> Choice("Colours", STYLE_CHOICES, w.opts["style"] ?: when (w.kind) {
            "flip" -> "mono"
            "quote" -> "night"
            "countdown" -> "sunset"
            else -> "aurora"
        }) { set("style", it) }
        "clock" -> Choice("Face", listOf("glass" to "Glass", "light" to "Light", "dark" to "Dark"), w.opts["face"] ?: "glass") { set("face", it) }
        "liveclock" -> Choice("Scene", listOf("aurora" to "Aurora", "stars" to "Stars", "waves" to "Waves", "sunset" to "Sunset"), w.opts["scene"] ?: "aurora") { set("scene", it) }
        "focus" -> Choice("Minutes", listOf("15" to "15", "25" to "25", "45" to "45", "60" to "60"), w.opts["minutes"] ?: "25") { set("minutes", it) }
        "launcher" -> Box(Modifier.padding(16.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(LocalAccent.current).clickable(onClick = onPickApps).padding(14.dp)) {
            Text("Choose apps", color = Color.White)
        }
        "weather", "forecast" -> {
            TextOption("Your city", s.city, "e.g. Chennai") { v -> Prefs.update { it.copy(city = v.trim()) } }
            ToggleRow("Fahrenheit (°F)", s.fahrenheit) { v -> Prefs.update { it.copy(fahrenheit = v) } }
        }
        "world" -> TextOption("Time zones (comma separated)", w.opts["zones"] ?: "Asia/Kolkata,Europe/London,America/New_York", "Asia/Kolkata,Asia/Dubai") { set("zones", it.replace(" ", "")) }
        "photo" -> Box(Modifier.padding(16.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color(0x22FFFFFF)).clickable { set("uris", "") }.padding(14.dp)) {
            Text("Clear photos (then tap the widget to choose new ones)", color = Ui.Ink)
        }
        else -> {}
    }
    if (w.kind == "countdown") {
        TextOption("Name", w.opts["title"] ?: "New Year", "Birthday") { set("title", it) }
        TextOption("Date (YYYY-MM-DD)", w.opts["date"] ?: "", "2027-01-01") { set("date", it.trim()) }
    }
    if (w.kind == "digital") ToggleRow("Seconds bar", w.opts["seconds"] != "false") { set("seconds", it.toString()) }
}

@Composable
private fun TextOption(title: String, value: String, hint: String, onDone: (String) -> Unit) {
    var text by remember(value) { mutableStateOf(value) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(title, color = Ui.Ink, fontSize = 15.sp)
        Box(Modifier.padding(top = 6.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0x1FFFFFFF)).padding(12.dp)) {
            if (text.isEmpty()) Text(hint, color = Ui.InkFaint, fontSize = 15.sp)
            BasicTextField(text, {
                text = it
                onDone(it)
            }, singleLine = true, textStyle = TextStyle(color = Ui.Ink, fontSize = 15.sp), cursorBrush = SolidColor(LocalAccent.current), modifier = Modifier.fillMaxWidth())
        }
    }
}
