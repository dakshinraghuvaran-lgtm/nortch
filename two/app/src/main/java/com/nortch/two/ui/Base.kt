package com.nortch.two.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.ripple
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nortch.two.COLORS
import com.nortch.two.Person
import com.nortch.two.Pic
import com.nortch.two.Pics
import com.nortch.two.R
import com.nortch.two.argb
import com.nortch.two.mixed

/**
 * The look: two people, two colors. What you made wears yours, what they made wears theirs, and
 * what belongs to both wears the color the two make together. Everything else stays quiet.
 */
@Immutable class Skin(val dark: Boolean, val me: Color, val them: Color, val mix: Color) {
    val back = if (dark) lerp2(Color(0xFF100E14), mix, 0.05f) else lerp2(Color.White, mix, 0.085f)
    val card = if (dark) lerp2(Color(0xFF1C1A21), mix, 0.07f) else Color.White
    val ink = if (dark) Color(0xFFF4F1F7) else lerp2(Color(0xFF1A161E), mix, 0.06f)
    val soft = if (dark) Color(0xFFABA4B3) else Color(0xFF665F6D)
    val line = ink.copy(alpha = if (dark) 0.13f else 0.1f)
    fun of(mine: Boolean) = if (mine) me else them
}
private fun lerp2(a: Color, b: Color, t: Float) = androidx.compose.ui.graphics.lerp(a, b, t)
/** Words on any of the people's colors. */
val OnColor = Color(0xFF1D1420)
val LocalSkin = staticCompositionLocalOf { Skin(false, Color(argb(0)), Color(argb(5)), Color(mixed(0, 5))) }
val skin @Composable get() = LocalSkin.current

val Big = FontFamily(Font(R.font.gabarito_600, FontWeight.SemiBold), Font(R.font.gabarito_800, FontWeight.ExtraBold))
val Body = FontFamily(Font(R.font.onest_400, FontWeight.Normal), Font(R.font.onest_600, FontWeight.SemiBold))
private val Hearts = FontFamily(Font(R.font.faces))

@Composable fun Look(me: Int, them: Int, look: String, content: @Composable () -> Unit) {
    val dark = if (look.isEmpty()) isSystemInDarkTheme() else look == "dark"
    val s = remember(me, them, dark) { Skin(dark, Color(argb(me)), Color(argb(them)), Color(mixed(me, them))) }
    MaterialTheme(if (dark) darkColorScheme(primary = s.ink, onPrimary = s.back, background = s.back, surface = s.back, onSurface = s.ink, surfaceContainerLow = s.card, surfaceContainerHigh = s.card, onSurfaceVariant = s.soft)
        else lightColorScheme(primary = s.ink, onPrimary = s.card, background = s.back, surface = s.back, onSurface = s.ink, surfaceContainerLow = s.back, surfaceContainerHigh = s.card, onSurfaceVariant = s.soft)) {
        CompositionLocalProvider(LocalSkin provides s, LocalContentColor provides s.ink, content = content)
    }
}

/* ---------------- words ---------------- */

@Composable fun Title(text: String, m: Modifier = Modifier, size: TextUnit = 30.sp, color: Color = Color.Unspecified, lines: Int = 4, align: TextAlign? = null) =
    Text(text, m.semantics { heading() }, color, size, fontFamily = Big, fontWeight = FontWeight.ExtraBold, lineHeight = size * 1.12, letterSpacing = (-0.4).sp, maxLines = lines, overflow = TextOverflow.Ellipsis, textAlign = align)
/** Bigger words that aren't a title: questions, short notes. */
@Composable fun Say(text: String, m: Modifier = Modifier, size: TextUnit = 21.sp, color: Color = Color.Unspecified, lines: Int = 40, align: TextAlign? = null) =
    Text(text, m, color, size, fontFamily = Big, fontWeight = FontWeight.SemiBold, lineHeight = size * 1.22, maxLines = lines, overflow = TextOverflow.Ellipsis, textAlign = align)
@Composable fun Words(text: String, m: Modifier = Modifier, size: TextUnit = 16.sp, color: Color = Color.Unspecified, lines: Int = 400, bold: Boolean = false, align: TextAlign? = null) =
    Text(text, m, color, size, fontFamily = Body, fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal, lineHeight = size * 1.42, maxLines = lines, overflow = TextOverflow.Ellipsis, textAlign = align)
@Composable fun Small(text: String, m: Modifier = Modifier, color: Color = skin.soft, lines: Int = 5, align: TextAlign? = null, bold: Boolean = false) = Words(text, m, 14.sp, color, lines, bold, align)

/** For the few places without room: grows only a little with the phone's text size. */
@Composable fun snug(size: Float) = (size * minOf(1f, 1.12f / LocalDensity.current.fontScale)).sp

/** A text face. */
@Composable fun Face(text: String, size: TextUnit, m: Modifier = Modifier, color: Color = OnColor) =
    // (The two fonts are not equally tall: the box is.)
    Text(text, m.height(with(LocalDensity.current) { (size * 1.2f).toDp() }).wrapContentHeight(unbounded = true), color, size, fontFamily = if ('♡' in text) Hearts else Big, fontWeight = if ('♡' in text) FontWeight.Normal else FontWeight.ExtraBold, maxLines = 1, softWrap = false, lineHeight = size)

/* ---------------- things to tap ---------------- */

@Composable fun Modifier.press(label: String? = null, on: Boolean = true, role: Role = Role.Button, f: () -> Unit): Modifier {
    val touch = remember { MutableInteractionSource() }
    val down by touch.collectIsPressedAsState()
    val s by animateFloatAsState(if (down) 0.965f else 1f, spring(0.55f, 900f), label = "press")
    return graphicsLayer { scaleX = s; scaleY = s }.clickable(touch, null, on, label, role, f)
}
@Composable fun Tap(icon: ImageVector, label: String, m: Modifier = Modifier, tint: Color = skin.ink, size: Dp = 24.dp, f: () -> Unit) =
    Box(m.size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClick = f), Alignment.Center) { Icon(icon, label, Modifier.size(size), tint) }

@Composable fun Button(text: String, m: Modifier = Modifier, main: Boolean = true, icon: ImageVector? = null, on: Boolean = true, back: Color? = null, f: () -> Unit) {
    val b = back ?: if (main) skin.ink else skin.ink.copy(alpha = 0.08f)
    val c = if (back != null) OnColor else if (main) skin.back else skin.ink
    Row(m.press(on = on, f = f).graphicsLayer { alpha = if (on) 1f else 0.42f }.clip(RoundedCornerShape(18.dp)).background(b).heightIn(min = 52.dp).padding(horizontal = 20.dp, vertical = 10.dp), Arrangement.spacedBy(9.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
        if (icon != null) Icon(icon, null, Modifier.size(20.dp), c)
        Words(text, color = c, bold = true, lines = 2)
    }
}
/** One of a few. */
@Composable fun Pick(names: List<Pair<String, String>>, now: String, m: Modifier = Modifier, f: (String) -> Unit) = Row(m.clip(RoundedCornerShape(16.dp)).background(skin.ink.copy(alpha = 0.07f)).padding(4.dp)) {
    names.forEach { (id, name) ->
        val b by animateColorAsState(if (id == now) (if (skin.dark) skin.ink.copy(alpha = 0.16f) else Color.White) else Color.Transparent, label = "pick")
        Box(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(b).clickable(role = Role.Tab) { f(id) }.semantics { selected = id == now }.heightIn(min = 44.dp).padding(horizontal = 6.dp), Alignment.Center) { Words(name, size = 14.5.sp, bold = id == now, color = if (id == now) skin.ink else skin.soft, lines = 1) }
    }
}
@Composable fun Toggle(on: Boolean, m: Modifier = Modifier) {
    val x by animateFloatAsState(if (on) 1f else 0f, spring(0.7f, 700f), label = "toggle")
    val b by animateColorAsState(if (on) skin.me else skin.ink.copy(alpha = 0.18f), label = "toggle")
    Box(m.size(52.dp, 32.dp).clip(CircleShape).background(b).padding(4.dp)) { Box(Modifier.graphicsLayer { translationX = x * 20.dp.toPx() }.size(24.dp).clip(CircleShape).background(Color.White)) }
}

@Composable fun Field(value: String, set: (String) -> Unit, m: Modifier = Modifier, hint: String = "", lines: Int = 1, size: TextUnit = 16.sp, keys: KeyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences), done: KeyboardActions = KeyboardActions.Default, look: VisualTransformation = VisualTransformation.None, bare: Boolean = false) {
    val s = skin
    BasicTextField(
        value, set, m.fillMaxWidth().then(if (bare) Modifier else Modifier.clip(RoundedCornerShape(16.dp)).background(if (s.dark) s.ink.copy(alpha = 0.08f) else Color.White).border(1.dp, s.line, RoundedCornerShape(16.dp)).padding(16.dp, 14.dp)).semantics { if (hint.isNotEmpty()) contentDescription = hint },
        textStyle = TextStyle(if (bare) OnColor else s.ink, size, fontFamily = if (bare) Big else Body, fontWeight = if (bare) FontWeight.SemiBold else FontWeight.Normal, lineHeight = size * 1.35), cursorBrush = SolidColor(if (bare) OnColor else s.ink),
        singleLine = lines == 1, minLines = lines, maxLines = if (lines > 1) 14 else 1, keyboardOptions = keys, keyboardActions = done, visualTransformation = look,
        decorationBox = { inner -> Box { if (value.isEmpty()) Text(hint, color = (if (bare) OnColor else s.ink).copy(alpha = 0.52f), fontSize = size, fontFamily = if (bare) Big else Body, lineHeight = size * 1.35); inner() } },
    )
}
@Composable fun Labeled(label: String, content: @Composable () -> Unit) = Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(7.dp)) { Words(label, size = 14.5.sp, bold = true); content() }

@Composable fun Card(m: Modifier = Modifier, back: Color = skin.card, pad: Dp = 20.dp, shape: Shape = RoundedCornerShape(26.dp), content: @Composable ColumnScope.() -> Unit) = Column(m.fillMaxWidth().clip(shape).background(back).padding(pad), content = content)

/** Eight colors to be. */
@Composable fun Colors(now: Int, other: Int = -1, f: (Int) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    COLORS.indices.chunked(4).forEach { row ->
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
            row.forEach { i ->
                Box(Modifier.weight(1f).height(52.dp).press(COLORS[i].first, i != other) { f(i) }.graphicsLayer { alpha = if (i == other) 0.25f else 1f }.clip(RoundedCornerShape(18.dp)).background(Color(argb(i))).semantics { contentDescription = COLORS[i].first; selected = i == now }, Alignment.Center) {
                    if (i == now) Face("^_^", 19.sp)
                }
            }
        }
    }
}

@Composable fun Top(title: String, m: Modifier = Modifier, end: @Composable RowScope.() -> Unit = {}) = Row(m.fillMaxWidth().padding(start = 6.dp, end = 10.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
    Tap(Icons.AutoMirrored.Rounded.ArrowBack, "Back") { Nav.back() }
    Title(title, Modifier.weight(1f).padding(start = 4.dp), 23.sp, lines = 1)
    end()
}

@Composable fun Nothing(face: String, title: String, text: String, m: Modifier = Modifier, action: @Composable () -> Unit = {}) = Column(m.fillMaxWidth().padding(34.dp, 56.dp), Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) {
    Face(face, 44.sp, color = skin.ink); Title(title, Modifier.padding(top = 8.dp), 24.sp, align = TextAlign.Center); Words(text, Modifier.widthIn(max = 320.dp).padding(bottom = 10.dp), 15.5.sp, skin.soft, align = TextAlign.Center); action()
}

/** The little copy at once; [big]: then the sharp one. */
@Composable fun Picture(p: Pic, m: Modifier = Modifier, big: Boolean = false, scale: ContentScale = ContentScale.Crop) {
    var b by remember(p.id) { mutableStateOf(if (big) Pics.bigNow(p.id) ?: Pics.smallNow(p.id) else Pics.smallNow(p.id)) }
    LaunchedEffect(p.id, big) { if (b == null) b = Pics.small(p); if (big) Pics.big(p.id)?.let { b = it } }
    Box(m.background(skin.ink.copy(alpha = 0.07f))) { b?.let { Image(it.asImageBitmap(), p.text.ifEmpty { if (p.drawn) "A drawing" else "A photo" }, Modifier.fillMaxSize(), contentScale = scale) } }
}
@Composable fun Dot(p: Person?, size: Dp = 34.dp) = Box(Modifier.size(size).clip(CircleShape).background(Color(argb(p?.color ?: 0))), Alignment.Center) { Face(p?.face ?: "^_^", with(LocalDensity.current) { (size * 0.3f).toSp() }) }
