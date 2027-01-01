package com.nortch.music.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.res.imageResource
import com.nortch.music.cloud.studio
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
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

/** How the whole app looks: what's behind, what's written on it, and the color of what you tap. [top]: the light from above; none in the dark one, where it comes from the song. */
class Theme(val id: String, val title: String, val ink: Color, val sheet: Color, val paper: Color, val soft: Color, val card: Color, val card2: Color, val hot: Color, val onHot: Color, val top: Color? = null)
val NIGHT = Theme("night", "Night", Color(0xFF0E0D12), Color(0xFF1C1A22), Color(0xFFF3F0EA), Color(0xFFA7A1AF), Color(0x0FFFFFFF), Color(0x1AFFFFFF), Color(0xFFFF7A59), Color(0xFF21100A))
private fun bright(id: String, title: String, ink: Long, sheet: Long, soft: Long, hot: Long, onHot: Long, top: Long) = Theme(id, title, Color(ink), Color(sheet), Color.White, Color(soft), Color(0x24FFFFFF), Color(0x38FFFFFF), Color(hot), Color(onHot), Color(top))
val THEMES = listOf(
    NIGHT,
    bright("pink", "Pink & white", 0xFFA93468, 0xFF8C2752, 0xFFFFD9E7, 0xFFFFD3E3, 0xFF8E1F50, 0xFFF27BAC),
    bright("sky", "Sky & white", 0xFF2A5C9E, 0xFF214A82, 0xFFD3E6FF, 0xFFC9E1FF, 0xFF1B4379, 0xFF6BA6EC),
    bright("violet", "Violet & white", 0xFF5D3FA3, 0xFF4B3187, 0xFFE4D9FF, 0xFFDDCFFF, 0xFF452A85, 0xFFA080EA),
)
fun themeOf(id: String?) = THEMES.firstOrNull { it.id == id } ?: NIGHT
/** The looks somebody can pick: the pink one is only for the two of them. */
fun themesFor(c: com.nortch.music.cloud.Known) = if (com.nortch.music.cloud.both(c)) THEMES else THEMES.filter { it.id != "pink" }
/** How the app looks for them: their own pick, or what was picked for them. */
fun themeFor(c: com.nortch.music.cloud.Known, pick: String): Theme = themeOf(pick.ifEmpty { c.gift?.look }).let { if (it in themesFor(c)) it else NIGHT }
/** (As it was the last time, so the app doesn't start dark and then change.) */
var theme by mutableStateOf(runCatching { themeOf(com.nortch.music.Prefs.get("theme now")) }.getOrDefault(NIGHT))
/** A color that comes from a cover, brought near the app's look. */
fun toned(c: Color, k: Float = 0.62f) = if (theme.top == null) c else lerp(c, theme.ink, k)
val Ink get() = theme.ink
val Paper get() = theme.paper
val Soft get() = theme.soft
/** The app's color, or the one somebody chose for you. */
var Hot by mutableStateOf(theme.hot)
val OWN = Color(0xFFFF7A59)
val OnHot get() = theme.onHot
val Mint = Color(0xFF7FD6A4)
val Bad = Color(0xFFFF9B9D)
val Card get() = theme.card
val Card2 get() = theme.card2
val Sheet get() = theme.sheet

val Head = FontFamily(Font(R.font.bricolage_700, FontWeight.Bold))
val Body = FontFamily(Font(R.font.figtree_400, FontWeight.Normal), Font(R.font.figtree_500, FontWeight.Medium), Font(R.font.figtree_600, FontWeight.SemiBold))

@Composable fun Look(content: @Composable () -> Unit) = MaterialTheme(
    darkColorScheme(primary = Hot, onPrimary = OnHot, background = Ink, onBackground = Paper, surface = Ink, onSurface = Paper, surfaceContainerLow = Sheet, onSurfaceVariant = Soft),
    typography = Typography().run { copy(bodyLarge = bodyLarge.copy(fontFamily = Body, letterSpacing = 0.sp)) },
) { androidx.compose.runtime.CompositionLocalProvider(LocalContentColor provides Paper, content = content) }

/* ---------------- words ---------------- */

// (Made once for each size. A color only colors: another one doesn't lay the words out again.)
private val base by lazy { Typography().bodyLarge.copy(fontFamily = Body, letterSpacing = 0.sp) }
private val styles = HashMap<Triple<Int, Float, Boolean>, TextStyle>()
private fun style(kind: Int, size: TextUnit, middle: Boolean = false) = styles.getOrPut(Triple(kind, size.value, middle)) {
    base.merge(when (kind) {
        0 -> TextStyle(fontSize = size, fontFamily = Head, fontWeight = FontWeight.Bold, lineHeight = size * 1.14, letterSpacing = (-0.3).sp)
        1 -> TextStyle(fontSize = size, fontFamily = Body, fontWeight = FontWeight.SemiBold, lineHeight = size * 1.3)
        else -> TextStyle(fontSize = size, fontFamily = Body, textAlign = if (middle) androidx.compose.ui.text.style.TextAlign.Center else androidx.compose.ui.text.style.TextAlign.Unspecified, lineHeight = size * 1.35)
    })
}
@Composable fun Title(text: String, m: Modifier = Modifier, size: TextUnit = 30.sp, lines: Int = 3, color: Color = Color.Unspecified) { val c = color.takeOrElse { LocalContentColor.current }; BasicText(text, m, style(0, size), overflow = TextOverflow.Ellipsis, maxLines = lines, color = { c }) }
@Composable fun Name(text: String, m: Modifier = Modifier, color: Color = Color.Unspecified, size: TextUnit = 15.5.sp, lines: Int = 1) { val c = color.takeOrElse { LocalContentColor.current }; BasicText(text, m, style(1, size), overflow = TextOverflow.Ellipsis, maxLines = lines, color = { c }) }
@Composable fun Small(text: String, m: Modifier = Modifier, color: Color = Soft, size: TextUnit = 13.5.sp, lines: Int = 1, middle: Boolean = false) = BasicText(text, m, style(2, size, middle), overflow = TextOverflow.Ellipsis, maxLines = lines, color = { color })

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
        Text(text, Modifier.widthIn(max = 320.dp).padding(bottom = 10.dp), Soft, fontSize = 15.sp, fontFamily = Body, textAlign = androidx.compose.ui.text.style.TextAlign.Center, lineHeight = 21.sp)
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

/** The logo's line, as it's written: a 3 that becomes a 4. (The same curves as in music/logo/draw.py.) */
private val LINE = floatArrayOf(-.165f, -.262f, -.13f, -.345f, -.06f, -.372f, .01f, -.372f, .175f, -.372f, .19f, -.185f, -.035f, -.15f, .12f, -.155f, .215f, -.065f, .150f, .030f, .085f, .120f, -.115f, .115f, -.195f, .205f, -.245f, .262f, -.185f, .292f, -.115f, .288f, .02f, .281f, .12f, .272f, .225f, .243f)
private val STEM = floatArrayOf(.085f, .118f, .078f, .20f, .066f, .29f, .060f, .385f)
private fun written(l: FloatArray, w: Float): Path {
    fun x(i: Int) = (0.5f + l[i] * 1.14f) * w
    fun y(i: Int) = (0.5f + l[i + 1]) * w
    val p = Path()
    p.moveTo(x(0), y(0))
    for (i in 2 until l.size step 6) p.cubicTo(x(i), y(i), x(i + 2), y(i + 2), x(i + 4), y(i + 4))
    return p
}
/** The app's picture: one line on one color. [fly]: it writes itself, and then it sways a little, one two three. */
@Composable fun Mark(width: Dp, fly: Boolean = false, color: String = com.nortch.music.Prefs.icon.collectAsState().value) {
    val line = androidx.compose.ui.graphics.ImageBitmap.imageResource(com.nortch.music.R.drawable.ink_line)
    val back by animateColorAsState(if (color == "blue") BLUE_ICON else PINK_ICON, tween(300), label = "icon")
    val part = remember { androidx.compose.animation.core.Animatable(if (fly && !still) 0f else 1f) }
    LaunchedEffect(Unit) { part.animateTo(1f, tween(1500, 120, FastOutSlowInEasing)) }
    val sway = if (fly && !still) rememberInfiniteTransition(label = "waltz").animateFloat(0f, 3f, infiniteRepeatable(tween(2100, easing = androidx.compose.animation.core.LinearEasing)), label = "waltz") else null
    Canvas(Modifier.size(width).clip(RoundedCornerShape(width * 0.25f)).graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
        val w = size.width
        drawRect(back)
        // (The first beat is the strong one.)
        val b = sway?.value ?: 0f
        val turn = kotlin.math.sin(b / 3f * 2 * Math.PI.toFloat()) * 2.2f * part.value
        val k = 1f + 0.035f * kotlin.math.exp(-5f * (b % 3f)) * part.value
        rotate(turn) { scale(k) {
            fun ink() = drawImage(line, IntOffset.Zero, IntSize(line.width, line.height), IntOffset.Zero, IntSize(w.toInt(), size.height.toInt()), filterQuality = androidx.compose.ui.graphics.FilterQuality.Medium)
            if (part.value >= 1f) ink() else {
                val m = PathMeasure()
                // What's written so far.
                val so = Path()
                val one = part.value / 0.82f
                m.setPath(written(LINE, w), false); m.getSegment(0f, m.length * one.coerceIn(0f, 1f), so, true)
                if (one > 1f) { m.setPath(written(STEM, w), false); m.getSegment(0f, m.length * ((part.value - 0.82f) / 0.18f).coerceIn(0f, 1f), so, true) }
                drawContext.canvas.saveLayer(Rect(Offset.Zero, size), Paint())
                drawPath(so, Color.Black, style = Stroke(w * 0.125f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                drawContext.canvas.saveLayer(Rect(Offset.Zero, size), Paint().apply { blendMode = BlendMode.SrcIn })
                ink()
                drawContext.canvas.restore(); drawContext.canvas.restore()
            }
        } }
    }
}
val PINK_ICON = Color(0xFFF2A1BC)
val BLUE_ICON = Color(0xFF8FB7EA)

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
    data object Widgets : View
    data object Liked : View
    data object Often : View
    data object Downloaded : View
    /** What only this phone has. */
    data object Phone : View
    data object Recent : View
    data object Friends : View
    data class Blend(val id: String) : View
    data object Bring : View
    data class Special(val id: String?) : View
    data object Ours : View
    data object Wishes : View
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
    /** Talking to a friend, and the photos of it. */
    data class Chat(val id: String) : View
    data class Photos(val id: String) : View
    /** A playlist's songs, to drag. */
    data class Order(val id: String) : View
}

object Nav {
    val stack = mutableStateListOf<View>(View.Home)
    /** The full player. */
    var now by mutableStateOf(false)
    var side by mutableStateOf("song")
    /** The player shows the figure that dances instead of the cover, until it's closed. */
    var stage by mutableStateOf(false)
    /** Tapping along with a song, to time its lyrics. */
    var timing by mutableStateOf<Pair<Song, String>?>(null)
    /** Big letters over everything. */
    var sing by mutableStateOf(false)
    var libraryTab by mutableStateOf("all")
    /** played or added. */
    var recentTab by mutableStateOf("played")
    var sheet by mutableStateOf<(@Composable () -> Unit)?>(null)
    fun go(v: View) {
        now = false
        Chosen.stop()
        if (stack.last() == v) return
        // The bottom bar starts over.
        if (v is View.Home || v is View.Search || v is View.Library || v is View.Friends || v is View.Add && studio(Here)) { stack.clear(); if (v != View.Home) stack += View.Home }
        if (stack.lastOrNull() != v) stack += v
    }
    fun back() { Chosen.stop(); if (stack.size > 1) stack.removeAt(stack.lastIndex) }
    fun open(s: @Composable () -> Unit) { sheet = s }
    fun shut() { sheet = null }
}

@Composable fun Line(m: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable RowScope.() -> Unit) =
    Row((if (onClick != null) m.fillMaxWidth().clickable(onClick = onClick) else m.fillMaxWidth()).padding(horizontal = 20.dp, vertical = 13.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically, content)
@Composable fun Glow(color: Color, m: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val top = theme.top
    val c by animateColorAsState(if (top == null) color else lerp(color, top, 0.86f), tween(900), label = "glow")
    val black = com.nortch.music.Prefs.black.collectAsState().value && top == null
    Box(m.fillMaxSize().background(if (black) Color.Black else Ink)) {
        // Drawn, not blurred: old phones too.
        if (!black) Canvas(Modifier.fillMaxSize()) { drawRect(Brush.verticalGradient(listOf(c.copy(alpha = if (top == null) 0.5f else 0.95f), if (top == null) Color.Transparent else c.copy(alpha = 0f)), 0f, size.height * if (top == null) 0.42f else 0.72f)) }
        content()
    }
}
