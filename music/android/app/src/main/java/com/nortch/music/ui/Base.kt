package com.nortch.music.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nortch.music.R
import com.nortch.music.cloud.Files
import com.nortch.music.cloud.Member
import com.nortch.music.cloud.Song

val Ink = Color(0xFF0E0D12)
val Paper = Color(0xFFF3F0EA)
val Soft = Color(0xFFA7A1AF)
/** The app's color, or the one somebody chose for you. */
var Hot by mutableStateOf(Color(0xFFFF7A59))
val OWN = Color(0xFFFF7A59)
val OnHot = Color(0xFF21100A)
val Mint = Color(0xFF7FD6A4)
val Bad = Color(0xFFFF9B9D)
val Card = Color(0x0FFFFFFF)
val Card2 = Color(0x1AFFFFFF)
val Sheet = Color(0xFF1C1A22)

val Head = FontFamily(Font(R.font.bricolage_700, FontWeight.Bold))
val Body = FontFamily(Font(R.font.figtree_400, FontWeight.Normal), Font(R.font.figtree_500, FontWeight.Medium), Font(R.font.figtree_600, FontWeight.SemiBold))

@Composable fun Look(content: @Composable () -> Unit) = MaterialTheme(
    darkColorScheme(primary = Hot, onPrimary = OnHot, background = Ink, onBackground = Paper, surface = Ink, onSurface = Paper, surfaceContainerLow = Sheet, onSurfaceVariant = Soft),
    typography = Typography().run { copy(bodyLarge = bodyLarge.copy(fontFamily = Body, letterSpacing = 0.sp)) },
) { androidx.compose.runtime.CompositionLocalProvider(LocalContentColor provides Paper, content = content) }

/* ---------------- words ---------------- */

@Composable fun Title(text: String, m: Modifier = Modifier, size: TextUnit = 30.sp, lines: Int = 3, color: Color = Color.Unspecified) =
    Text(text, m, color, size, fontFamily = Head, fontWeight = FontWeight.Bold, lineHeight = size * 1.14, letterSpacing = (-0.3).sp, maxLines = lines, overflow = TextOverflow.Ellipsis)
@Composable fun Name(text: String, m: Modifier = Modifier, color: Color = Color.Unspecified, size: TextUnit = 15.5.sp, lines: Int = 1) =
    Text(text, m, color, size, fontFamily = Body, fontWeight = FontWeight.SemiBold, maxLines = lines, overflow = TextOverflow.Ellipsis, lineHeight = size * 1.3)
@Composable fun Small(text: String, m: Modifier = Modifier, color: Color = Soft, size: TextUnit = 13.5.sp, lines: Int = 1, middle: Boolean = false) =
    Text(text, m, color, size, fontFamily = Body, textAlign = if (middle) androidx.compose.ui.text.style.TextAlign.Center else null, maxLines = lines, overflow = TextOverflow.Ellipsis, lineHeight = size * 1.35)

/* ---------------- things to tap ---------------- */

@Composable fun Tap(icon: ImageVector, label: String, m: Modifier = Modifier, tint: Color = Soft, size: Dp = 24.dp, box: Dp = 44.dp, on: Boolean = true, onClick: () -> Unit) =
    Box(m.size(box).clip(CircleShape).clickable(enabled = on, role = Role.Button, onClickLabel = label, onClick = onClick), Alignment.Center) {
        Icon(icon, label, Modifier.size(size), if (on) tint else tint.copy(alpha = 0.35f))
    }

/** The round play button; it gives a little under the finger. */
@Composable fun Play(on: Boolean, size: Dp, m: Modifier = Modifier, back: Color = Hot, ink: Color = OnHot, wait: Boolean = false, onClick: () -> Unit) {
    val touch = remember { MutableInteractionSource() }
    val down by touch.collectIsPressedAsState()
    val s by animateFloatAsState(if (down) 0.9f else 1f, label = "press")
    val a by animateFloatAsState(if (wait) 0.55f else 1f, tween(500), label = "wait")
    val label = if (on) "Pause" else "Play"
    Box(m.size(size).graphicsLayer { scaleX = s; scaleY = s; alpha = a }.clip(CircleShape).background(back).clickable(touch, ripple(), role = Role.Button, onClickLabel = label, onClick = onClick), Alignment.Center) {
        Icon(if (on) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, label, Modifier.size(size * 0.6f), ink)
    }
}

@Composable fun Pill(text: String, m: Modifier = Modifier, main: Boolean = false, icon: ImageVector? = null, on: Boolean = true, onClick: () -> Unit) =
    Row(
        m.clip(CircleShape).background(if (main) Hot.copy(alpha = if (on) 1f else 0.5f) else Card2).clickable(enabled = on, role = Role.Button, onClick = onClick).heightIn(min = 44.dp).padding(horizontal = 20.dp),
        Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), Alignment.CenterVertically,
    ) {
        val c = if (main) OnHot else Paper.copy(alpha = if (on) 1f else 0.4f)
        if (icon != null) Icon(icon, null, Modifier.size(19.dp), c)
        Name(text, color = c, size = 15.sp)
    }

@Composable fun Tabs(names: List<Pair<String, String>>, now: String, m: Modifier = Modifier, pick: (String) -> Unit) =
    Row(m.clip(CircleShape).background(Color(0x59000000)).padding(4.dp)) {
        names.forEach { (id, name) ->
            val back by animateColorAsState(if (id == now) Card2 else Color.Transparent, label = "tab")
            Box(Modifier.clip(CircleShape).background(back).clickable(role = Role.Tab) { pick(id) }.padding(horizontal = 15.dp, vertical = 9.dp)) { Name(name, color = if (id == now) Paper else Soft, size = 14.sp) }
        }
    }

@Composable fun Field(value: String, set: (String) -> Unit, m: Modifier = Modifier, hint: String = "", lines: Int = 1, keys: KeyboardOptions = KeyboardOptions.Default, done: KeyboardActions = KeyboardActions.Default, look: VisualTransformation = VisualTransformation.None, before: @Composable (() -> Unit)? = null, shape: Shape = RoundedCornerShape(14.dp), /** Dark words on a light box. */ light: Boolean = false, after: @Composable (() -> Unit)? = null) =
    BasicTextField(
        value, set, m.fillMaxWidth().clip(shape).background(if (light) Paper else Card2).padding(horizontal = 16.dp, vertical = 14.dp), textStyle = TextStyle(if (light) Ink else Paper, 16.sp, fontFamily = Body, fontWeight = if (light) FontWeight.SemiBold else FontWeight.Normal, lineHeight = 22.sp), cursorBrush = SolidColor(if (light) Ink else Hot),
        singleLine = lines == 1, minLines = if (lines > 1) lines else 1, maxLines = if (lines > 1) lines * 2 else 1, keyboardOptions = keys, keyboardActions = done, visualTransformation = look,
        decorationBox = { inner ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                before?.invoke()
                Box(Modifier.weight(1f)) { if (value.isEmpty()) Small(hint, color = if (light) Color(0xFF55505E) else Soft, size = 16.sp, lines = 2); inner() }
                after?.invoke()
            }
        },
    )

@Composable fun Labeled(label: String, content: @Composable () -> Unit) = Column(Modifier.fillMaxWidth().padding(vertical = 7.dp), Arrangement.spacedBy(7.dp)) { Name(label, size = 14.sp); content() }

@Composable fun Empty(title: String, text: String, m: Modifier = Modifier, content: @Composable () -> Unit = {}) =
    Column(m.fillMaxWidth().padding(horizontal = 36.dp, vertical = 70.dp), Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) {
        Title(title, size = 23.sp)
        Text(text, Modifier.widthIn(max = 320.dp).padding(bottom = 10.dp), Soft, 15.sp, fontFamily = Body, textAlign = androidx.compose.ui.text.style.TextAlign.Center, lineHeight = 21.sp)
        content()
    }

/** A song's color, darkened until white words read on it. */
fun deep(color: Int, most: Float = 0.11f): Color {
    var c = Color(color).copy(alpha = 1f)
    var n = 0
    while (c.luminance() > most && n++ < 40) c = lerp(c, Color.Black, 0.08f)
    return c
}

/** Small choices in a row; the chosen one is light. */
@Composable fun Chip(text: String, on: Boolean, m: Modifier = Modifier, onClick: () -> Unit) =
    Box(m.clip(CircleShape).background(if (on) Paper else Card2).clickable(role = Role.Tab, onClick = onClick).padding(horizontal = 15.dp, vertical = 8.dp)) { Name(text, color = if (on) Ink else Paper, size = 13.5.sp) }

/* ---------------- pictures ---------------- */

private val blank = Brush.linearGradient(listOf(Color(0xFF2B2833), Color(0xFF1A181F)))

@Composable fun Cover(path: String?, m: Modifier = Modifier, big: Boolean = false, shape: Shape = RoundedCornerShape(6.dp)) {
    var pic by remember(path, big) { mutableStateOf(Files.coverNow(path, big) ?: Files.coverNow(path, false)) }
    LaunchedEffect(path, big) { if (path != null) Files.cover(path, big)?.let { pic = it } }
    Box(m.clip(shape).background(blank), Alignment.Center) {
        pic?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } ?: Icon(Icons.Rounded.MusicNote, null, Modifier.fillMaxSize(0.38f), Color(0x3DFFFFFF))
    }
}

/** Four covers in one (playlists), or one. */
@Composable fun Mosaic(songs: List<Song>, m: Modifier = Modifier, shape: Shape = RoundedCornerShape(6.dp), big: Boolean = false) {
    val c = remember(songs) { songs.asSequence().mapNotNull { it.cover }.distinct().take(4).toList() }
    if (c.size < 4) return Cover(c.firstOrNull(), m, big, shape)
    val none = RoundedCornerShape(0.dp)
    Column(m.clip(shape)) { for (r in 0..1) Row(Modifier.weight(1f)) { for (i in 0..1) Cover(c[r * 2 + i], Modifier.weight(1f).aspectRatio(1f), big, none) } }
}

/** The notch with its four bars. */
@Composable fun Mark(width: Dp, back: Color = Color.Black) = Canvas(Modifier.size(width, width * 0.6f)) {
    val u = size.width / 48f
    drawPath(Path().apply { moveTo(0f, 0f); lineTo(48 * u, 0f); cubicTo(44 * u, 0f, 42 * u, 2 * u, 42 * u, 6 * u); lineTo(42 * u, 14 * u); cubicTo(42 * u, 23 * u, 37 * u, 28 * u, 29 * u, 28 * u); lineTo(19 * u, 28 * u); cubicTo(11 * u, 28 * u, 6 * u, 23 * u, 6 * u, 14 * u); lineTo(6 * u, 6 * u); cubicTo(6 * u, 2 * u, 4 * u, 0f, 0f, 0f) }, back)
    listOf(Triple(15f, 8f, Hot), Triple(21f, 15f, Color(0xFFFFC15E)), Triple(27f, 11f, Mint), Triple(33f, 6f, Color(0xFF7DB4FF))).forEach { (x, h, c) -> drawRoundRect(c, Offset((x - 1.6f) * u, (14 - h / 2) * u), Size(3.2f * u, h * u), CornerRadius(1.6f * u)) }
}

/** A person: their first letter in their color. */
@Composable fun Person(m: Member?, size: Dp = 44.dp) = Box(Modifier.size(size).clip(CircleShape).background(Brush.linearGradient(listOf(Color.hsl((m?.hue ?: 0).toFloat(), 0.62f, 0.66f), Color.hsl(((m?.hue ?: 0) + 40f) % 360, 0.55f, 0.44f)))), Alignment.Center) {
    val n = m?.name.orEmpty().ifEmpty { "?" }
    Text(n.substring(0, n.offsetByCodePoints(0, 1)).uppercase(), color = Color.White, fontSize = (size.value * 0.44f).sp, fontFamily = Head, fontWeight = FontWeight.Bold, lineHeight = (size.value * 0.5f).sp)
}

/* ---------------- where you are ---------------- */

sealed interface View {
    data object Home : View
    data object Search : View
    data object Library : View
    data object Add : View
    data object Settings : View
    data object Liked : View
    data object Often : View
    data object Downloaded : View
    data object Friends : View
    data class Blend(val id: String) : View
    data object Bring : View
    data class Special(val id: String?) : View
    data object Ours : View
    data class Made(val id: String) : View
    data class Wrapped(val year: Int) : View
    data class Artist(val name: String) : View
    data class Album(val name: String) : View
    data class Tape(val id: String) : View
    data object Stats : View
    data object Guess : View
    data object Tidy : View
    data object Wake : View
    data class Genre(val name: String) : View
    /** The ten years from [from]. */
    data class Decade(val from: Int) : View
    /** A playlist's songs, to drag. */
    data class Order(val id: String) : View
}

object Nav {
    val stack = mutableStateListOf<View>(View.Home)
    /** The full player. */
    var now by mutableStateOf(false)
    var side by mutableStateOf("song")
    /** Tapping along with a song, to time its lyrics. */
    var timing by mutableStateOf<Pair<Song, String>?>(null)
    /** Big letters over everything. */
    var sing by mutableStateOf(false)
    var libraryTab by mutableStateOf("all")
    var sheet by mutableStateOf<(@Composable () -> Unit)?>(null)
    fun go(v: View) {
        now = false
        Chosen.stop()
        if (stack.last() == v) return
        // The bottom bar starts over.
        if (v is View.Home || v is View.Search || v is View.Library || v is View.Friends) { stack.clear(); if (v != View.Home) stack += View.Home }
        if (stack.lastOrNull() != v) stack += v
    }
    fun back() { Chosen.stop(); if (stack.size > 1) stack.removeAt(stack.lastIndex) }
    fun open(s: @Composable () -> Unit) { sheet = s }
    fun shut() { sheet = null }
}

@Composable fun Line(m: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable RowScope.() -> Unit) =
    Row((if (onClick != null) m.fillMaxWidth().clickable(onClick = onClick) else m.fillMaxWidth()).padding(horizontal = 20.dp, vertical = 13.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically, content)
@Composable fun Glow(color: Color, m: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val c by animateColorAsState(color, tween(900), label = "glow")
    val black by com.nortch.music.Prefs.black.collectAsState()
    Box(m.fillMaxSize().background(if (black) Color.Black else Ink)) {
        // Drawn, not blurred: old phones too.
        if (!black) Canvas(Modifier.fillMaxSize()) { drawRect(Brush.verticalGradient(listOf(c.copy(alpha = 0.5f), Color.Transparent), 0f, size.height * 0.42f)) }
        content()
    }
}
