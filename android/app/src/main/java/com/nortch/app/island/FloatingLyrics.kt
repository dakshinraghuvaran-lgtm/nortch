package com.nortch.app.island

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nortch.app.data.Prefs
import com.nortch.app.media.MediaHub
import com.nortch.app.ui.widgets.KaraokeText
import com.nortch.app.ui.widgets.rememberLine
import com.nortch.app.ui.widgets.rememberPosition

/**
 * Lyrics floating over any app: drag to move, the corner to resize, the lock to
 * let touches pass through to the app underneath.
 */
@Composable
fun FloatingLyrics(onMove: (Float, Float) -> Unit, onResize: (Float, Float) -> Unit, onDone: () -> Unit, onVisible: (Boolean) -> Unit) {
    val s by Prefs.settings.collectAsState()
    val np by MediaHub.now.collectAsState()
    val pos = rememberPosition(np)
    val line = rememberLine(np, pos)?.first
    val m = s.music
    val visible = np != null && line != null
    androidx.compose.runtime.LaunchedEffect(visible) { onVisible(visible) }
    val tint = np?.color?.let { Color(it) } ?: Color(0xFF0A84FF)
    val bg = when (m.floatingLook) {
        "clear" -> Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent))
        "colour" -> Brush.linearGradient(listOf(lerp(tint, Color.Black, 0.35f).copy(alpha = 0.9f), lerp(tint, Color.Black, 0.7f).copy(alpha = 0.9f)))
        else -> Brush.verticalGradient(listOf(Color(0xB3141416), Color(0xCC0A0A0C)))
    }
    Box(
        Modifier
            .fillMaxSize()
            .alpha(if (visible) 1f else 0f)
            .clip(RoundedCornerShape(22.dp))
            .background(bg)
            .pointerInput(m.floatingLocked) {
                if (m.floatingLocked) return@pointerInput
                detectDragGestures(onDragEnd = onDone) { change, d ->
                    change.consume()
                    onMove(d.x, d.y)
                }
            }
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        if (line != null) {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                if (line.gap != null) Text("● ● ●", color = Color.White.copy(alpha = 0.3f + 0.7f * line.gap), fontSize = 20.sp)
                else AnimatedContent(line.index, transitionSpec = { (slideInVertically { it / 2 } + fadeIn(tween(220))) togetherWith (slideOutVertically { -it / 2 } + fadeOut(tween(160))) }, label = "fl") { _ ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        KaraokeText(line.line, line.progress, 21.sp, color = if (m.floatingLook == "clear") Color.White else Color.White, maxLines = 2, modifier = Modifier.fillMaxWidth())
                        if (line.sub.isNotEmpty()) Text(line.sub, color = Color.White.copy(alpha = 0.7f), fontSize = 14.sp, maxLines = 1, textAlign = TextAlign.Center)
                    }
                }
                if (m.floatingNext && line.next.isNotEmpty()) Text(line.next, color = Color.White.copy(alpha = 0.45f), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
            }
        }
        if (!m.floatingLocked && visible) {
            Row(Modifier.align(Alignment.TopEnd), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp)) {
                SmallButton(Icons.Rounded.Lock) { Prefs.update { it.copy(music = it.music.copy(floatingLocked = true)) } }
                SmallButton(Icons.Rounded.Close) { Prefs.update { it.copy(music = it.music.copy(floating = false)) } }
            }
            Box(
                Modifier.align(Alignment.BottomEnd).size(26.dp).clip(CircleShape).background(Color(0x33FFFFFF)).pointerInput(Unit) {
                    detectDragGestures(onDragEnd = onDone) { change, d ->
                        change.consume()
                        onResize(d.x, d.y)
                    }
                },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Rounded.OpenInFull, "Resize", tint = Color.White, modifier = Modifier.size(14.dp)) }
        }
    }
}

@Composable
private fun SmallButton(icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    Box(Modifier.size(26.dp).clip(CircleShape).background(Color(0x33FFFFFF)).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(14.dp))
    }
}

@Suppress("unused")
private fun Modifier.full() = this.fillMaxWidth()
