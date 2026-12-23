package com.nortch.app.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.nortch.app.data.Accents
import com.nortch.app.data.Prefs
import com.nortch.app.data.Settings
import com.nortch.app.media.MediaHub

/** How see-through glass panels are (clear 0.6×, normal 1×, frosted 1.5×). */
val LocalGlass = staticCompositionLocalOf { 1f }
val LocalAccent = staticCompositionLocalOf { Color(0xFF0A84FF) }
val LocalDark = staticCompositionLocalOf { true }

object Ui {
    val Ink = Color(0xFFF5F5F7)
    val InkDim = Color(0xB3F5F5F7)
    val InkFaint = Color(0x66F5F5F7)
    val Panel = Color(0xFF1C1C1E)
    val Panel2 = Color(0xFF2C2C2E)
    val Line = Color(0x1FFFFFFF)
    val Red = Color(0xFFFF453A)
    val Green = Color(0xFF30D158)
    val Orange = Color(0xFFFF9F0A)
    val Yellow = Color(0xFFFFD60A)

    /** Text on top of the wallpaper: white with a soft shadow so it reads on any photo. */
    val OnWallpaper = TextStyle(
        color = Color.White,
        shadow = androidx.compose.ui.graphics.Shadow(Color(0x99000000), androidx.compose.ui.geometry.Offset(0f, 1.5f), 6f),
    )
    val Title = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = Ink)
}

fun glassAlpha(name: String) = when (name) {
    "clear" -> 0.6f
    "frosted" -> 1.5f
    else -> 1f
}

@Composable
fun accentOf(s: Settings): Color {
    val ctx = LocalContext.current
    val now by MediaHub.now.collectAsState()
    // (The Real Madrid design is the island's alone: your own colour stays everywhere else.)
    com.nortch.app.data.Clubs.of(s)?.takeIf { !it.retro }?.let { return Color(it.accent) }
    return when (s.accent) {
        "wallpaper" -> if (Build.VERSION.SDK_INT >= 31) remember { dynamicDarkColorScheme(ctx).primary } else Color(0xFF0A84FF)
        "album" -> now?.color?.let { Color(it) } ?: Color(0xFF0A84FF)
        else -> Color(Accents.argb(s.accent))
    }
}

@Composable
fun NortchTheme(content: @Composable () -> Unit) {
    val s by Prefs.settings.collectAsState()
    val accent = accentOf(s)
    Accents.dynamic = accent.toArgb()
    val dark = when (s.theme) {
        "light" -> false
        "system" -> isSystemInDarkTheme()
        else -> true
    }
    val scheme = if (dark) darkColorScheme(
        primary = accent, secondary = accent, tertiary = accent,
        background = Color(0xFF000000), surface = Ui.Panel, surfaceVariant = Ui.Panel2,
        onBackground = Ui.Ink, onSurface = Ui.Ink, onSurfaceVariant = Ui.InkDim, outline = Ui.Line,
        surfaceContainer = Ui.Panel, surfaceContainerHigh = Ui.Panel2, surfaceContainerHighest = Color(0xFF3A3A3C),
    ) else lightColorScheme(primary = accent, secondary = accent, tertiary = accent)
    CompositionLocalProvider(LocalGlass provides glassAlpha(s.glass), LocalAccent provides accent, LocalDark provides dark) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}
