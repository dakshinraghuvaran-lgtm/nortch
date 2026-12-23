package com.nortch.app.island

import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nortch.app.madrid.Kit

/*
 * The Real Madrid design, inside the island: its cards are shirts instead of glass (white with
 * black words, black with white ones, or cream with gold), on black cloth. Every other club, and
 * no club, keeps the glass.
 */

/** What words and signs are drawn in, on the thing around them. */
@Immutable
class Ink(
    val main: Color,
    val dim: Color = main.copy(alpha = 0.55f),
    val faint: Color = main.copy(alpha = 0.38f),
    /** A small shape sitting on the card. */
    val chip: Color = main.copy(alpha = 0.12f),
    /** Something to notice: a reminder, a pin, the cursor. */
    val accent: Color = Color(0xFFFFD60A),
    val good: Color = Color(0xFF30D158),
    val bad: Color = Color(0xFFFF6961),
)

/** White, on glass or straight on the black island. */
val WhiteInk = Ink(Color.White)

private val Black = Color(0xFF0A0A0A)
private val Brown = Color(0xFF4A3410)
private val OnWhite = Ink(Black, dim = Color(0xFF6A6A6A), faint = Color(0xFF8E8E8E), chip = Color(0x12000000), accent = Color(0xFF8F651F), good = Black, bad = Color(0xFFC01F2E))
private val OnBlack = Ink(Color.White, dim = Color(0xFFA6A6A6), chip = Color(0x24FFFFFF), accent = Color(0xFFE2BC6C), good = Color.White, bad = Color(0xFFFF7A72))
private val OnCream = Ink(Brown, dim = Color(0xFF745D36), faint = Color(0xFFA08C66), chip = Color(0x1F8F651F), accent = Color(0xFF8F651F), good = Color(0xFF8F651F), bad = Color(0xFFB3261E))

/** One of the three kits, as the island wears it. */
@Immutable
class KitLook private constructor(
    val kit: Kit,
    /** A card's cloth, top to bottom. */
    val paper: Color,
    val paper2: Color,
    val ink: Ink,
    /** A card's thin edge. */
    val edge: Color,
    /** What's chosen or filled in: the lit tab, a slider's level. And what's written on it. */
    val fill: Color,
    val onFill: Color,
    /** The line round something filled, so it stands out from the black cloth too. */
    val fillEdge: Color,
    /** The app icons (KitIcons) on the black cloth, and on a card. */
    val icons: String,
    val cardIcons: String,
) {
    companion object {
        private val HOME = KitLook(Kit.HOME, Color.White, Color(0xFFF1F1EF), OnWhite, Color(0x1F000000), Black, Color.White, Color(0xCCFFFFFF), "kit", "kitblack")
        private val AWAY = KitLook(Kit.AWAY, Color(0xFF1A1A1B), Color(0xFF070707), OnBlack, Color(0x73FFFFFF), Color.White, Black, Color.Transparent, "kitblack", "kit")
        private val GOLD = KitLook(Kit.GOLD, Color(0xFFFDF6E7), Color(0xFFEEDDBD), OnCream, Color(0xFFC79A48), Color(0xFF94691F), Color(0xFFFDF6E7), Color(0xFFE2BC6C), "kitgold", "kitbronze")

        fun of(id: String?) = when (Kit.of(id)) {
            Kit.HOME -> HOME
            Kit.AWAY -> AWAY
            Kit.GOLD -> GOLD
        }
    }
}

/** The kit the island wears, or null: glass. */
val LocalKit = staticCompositionLocalOf<KitLook?> { null }

/** The ink for what's drawn here. A card sets it for everything inside it. */
val LocalInk = compositionLocalOf { WhiteInk }

/** The ink for something on a card of its own (a search box, a button). */
@Composable
fun cardInk(): Ink = LocalKit.current?.ink ?: WhiteInk

/** A card in the kit. [lit]: pressed, 0–1. */
internal fun Modifier.kitCard(k: KitLook, radius: Dp, lit: Float = 0f): Modifier = drawWithCache {
    val r = CornerRadius(radius.toPx().coerceAtMost(size.minDimension / 2))
    val cloth = Brush.verticalGradient(listOf(k.paper, k.paper2))
    val w = 1.dp.toPx()
    val inner = CornerRadius((r.x - w / 2).coerceAtLeast(0f))
    onDrawWithContent {
        drawRoundRect(cloth, cornerRadius = r)
        if (lit > 0.01f) drawRoundRect(k.ink.main.copy(alpha = 0.1f * lit), cornerRadius = r)
        drawContent()
        drawRoundRect(k.edge, Offset(w / 2, w / 2), Size(size.width - w, size.height - w), inner, style = Stroke(w))
    }
}

/** Something small set into a card that's already there: a box to write in, a button. */
internal fun Modifier.kitInset(ink: Ink, radius: Dp): Modifier = drawWithCache {
    val r = CornerRadius(radius.toPx().coerceAtMost(size.minDimension / 2))
    onDrawBehind { drawRoundRect(ink.chip, cornerRadius = r) }
}

/**
 * A button that can be on: glass while it's off (or a card in the kit). On, it's filled with
 * [chipBack], which on the black cloth needs a line round it.
 */
@Composable
internal fun Modifier.chipGlass(radius: Dp, on: Boolean): Modifier {
    val k = LocalKit.current
    return when {
        !on -> liquidGlass(radius)
        k != null -> border(1.2.dp, k.fillEdge, RoundedCornerShape(radius))
        else -> this
    }
}

@Composable
internal fun chipBack(on: Boolean): Color = if (!on) Color.Transparent else LocalKit.current?.fill ?: Color.White

@Composable
internal fun chipInk(on: Boolean): Color = LocalKit.current.let { k -> if (k == null) (if (on) Color.Black else Color.White) else if (on) k.onFill else k.ink.main }
