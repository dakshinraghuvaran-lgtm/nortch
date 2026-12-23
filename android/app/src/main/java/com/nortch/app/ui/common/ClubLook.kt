package com.nortch.app.ui.common

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.TextUnitType
import com.nortch.app.data.Club
import com.nortch.app.madrid.MadridArt
import com.nortch.app.madrid.MadridLook
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import java.io.File

/*
 * How a football club looks in Nortch: the shirt behind the open island, a little shield,
 * and a wallpaper. All drawn here (nothing to load, sharp at any size).
 */

/** Pictures you've added as a club's badge, by club. They stay on this phone. */
object ClubBadges {
    val pictures = MutableStateFlow<Map<String, ImageBitmap>>(emptyMap())
    private const val SIDE = 256
    /** Kept larger on disk, for wallpapers and widgets. */
    const val BIG = 768

    private fun file(ctx: Context, club: String) = File(ctx.filesDir, "badge_$club.png")

    /** The badge at its full size, or null. (Reads a file: not on the main thread.) */
    fun big(ctx: Context, club: String): Bitmap? = try {
        file(ctx, club).takeIf { it.exists() }?.let { android.graphics.BitmapFactory.decodeFile(it.path) }
    } catch (_: Throwable) {
        null
    }

    /** Down to [side] px in halves, so thin lines stay clean. */
    private fun shrink(src: Bitmap, side: Int): Bitmap {
        var b = src
        while (maxOf(b.width, b.height) >= side * 2) b = Bitmap.createScaledBitmap(b, (b.width / 2).coerceAtLeast(1), (b.height / 2).coerceAtLeast(1), true)
        val k = side / maxOf(b.width, b.height).toFloat()
        return if (k < 1f) Bitmap.createScaledBitmap(b, (b.width * k).toInt().coerceAtLeast(1), (b.height * k).toInt().coerceAtLeast(1), true) else b
    }

    suspend fun load(ctx: Context, club: String) {
        if (club.isEmpty() || pictures.value.containsKey(club)) return
        val b = withContext(Dispatchers.IO) {
            try {
                big(ctx, club)?.let { shrink(it, SIDE) }?.asImageBitmap()
            } catch (_: Throwable) {
                null
            }
        } ?: return
        pictures.value += club to b
    }

    suspend fun set(ctx: Context, club: String, img: Bitmap): Boolean {
        val b = withContext(Dispatchers.IO) {
            try {
                file(ctx, club).outputStream().use { shrink(img, BIG).compress(Bitmap.CompressFormat.PNG, 100, it) }
                shrink(img, SIDE).asImageBitmap()
            } catch (_: Throwable) {
                null
            }
        } ?: return false
        pictures.value += club to b
        return true
    }

    fun clear(ctx: Context, club: String) {
        pictures.value -= club
        file(ctx, club).delete()
    }
}

/** The retro look's cloth: black, with the emblem woven faintly into it (or a white shirt, [white]). */
private fun DrawScope.retroCloth(white: Boolean, strength: Float) {
    val w = size.width
    val h = size.height
    if (white) {
        drawRect(Brush.verticalGradient(listOf(Color.White, Color(0xFFEDEDEB))))
        for ((x, a) in listOf(0.2f to 0.05f, 0.55f to 0.035f, 0.86f to 0.06f)) {
            drawRect(Brush.horizontalGradient(0f to Color.Transparent, 0.5f to Color.Black.copy(alpha = a), 1f to Color.Transparent, startX = w * (x - 0.1f), endX = w * (x + 0.1f)))
        }
        return
    }
    drawRect(Color(0xFF0B0B0C), alpha = strength)
    MadridLook.weave.value?.let { t ->
        drawRect(androidx.compose.ui.graphics.ShaderBrush(androidx.compose.ui.graphics.ImageShader(t, androidx.compose.ui.graphics.TileMode.Repeated, androidx.compose.ui.graphics.TileMode.Repeated)), alpha = strength)
    }
    drawRect(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.1f * strength), Color.Transparent), Offset(w * 0.2f, h * 0.35f), maxOf(w, h) * 0.7f))
}

/** The shirt: its stripes, or its plain cloth with a soft light across it. [strength] 0–1. */
private fun DrawScope.shirt(c: Club, strength: Float, stripes: Int) {
    val a = Color(c.main)
    val b = Color(c.second)
    val w = size.width
    val h = size.height
    if (c.retro) retroCloth(false, strength)
    else if (c.kit == "stripes") {
        val sw = w / stripes
        for (k in 0 until stripes) drawRect(if (k % 2 == 0) b else a, Offset(k * sw, 0f), Size(sw + 1f, h), alpha = strength)
    } else {
        // Plain: the cloth, with its main colour as light falling on it.
        drawRect(Color(c.cloth), alpha = strength)
        drawRect(Brush.verticalGradient(0.45f to Color.Transparent, 1f to b.copy(alpha = 0.55f * strength)))
        drawRect(Brush.radialGradient(listOf(a.copy(alpha = 0.62f * strength), Color.Transparent), Offset(w * 0.15f, h * 0.25f), maxOf(w, h) * 0.75f))
        drawRect(Brush.radialGradient(listOf(Color(c.trim).copy(alpha = 0.2f * strength), Color.Transparent), Offset(w * 0.95f, h * 0.95f), maxOf(w, h) * 0.5f))
        // A tone-on-tone diagonal weave.
        val gap = maxOf(w, h) / 14f
        var x = -h
        while (x < w) {
            drawLine(Color.White.copy(alpha = 0.05f * strength), Offset(x, h), Offset(x + h, 0f), strokeWidth = gap * 0.32f)
            x += gap
        }
    }
}

/**
 * The open island in a club's shirt: black around the camera (so the notch stays a notch),
 * the cloth coming in below it, dark enough for white words.
 */
fun Modifier.clubStage(c: Club): Modifier = drawWithCache {
    val shade = Brush.verticalGradient(0f to Color.Black, 0.1f to Color.Black, 0.42f to Color.Black.copy(alpha = 0.5f), 1f to Color.Black.copy(alpha = 0.28f))
    val trim = Brush.horizontalGradient(listOf(Color.Transparent, Color(c.trim).copy(alpha = 0.8f), Color.Transparent))
    onDrawBehind {
        shirt(c, if (c.retro) 1f else 0.78f, 9)
        drawRect(shade)
        drawRect(trim, Offset(0f, size.height - 2.5f * density), Size(size.width, 2.5f * density))
    }
}

private fun shieldPath(w: Float, h: Float): Path = Path().apply {
    moveTo(w * 0.5f, 0f)
    // Two shoulders, straight sides, a soft point.
    cubicTo(w * 0.68f, h * 0.1f, w * 0.84f, h * 0.11f, w * 0.97f, h * 0.08f)
    lineTo(w * 0.97f, h * 0.52f)
    cubicTo(w * 0.97f, h * 0.78f, w * 0.72f, h * 0.92f, w * 0.5f, h)
    cubicTo(w * 0.28f, h * 0.92f, w * 0.03f, h * 0.78f, w * 0.03f, h * 0.52f)
    lineTo(w * 0.03f, h * 0.08f)
    cubicTo(w * 0.16f, h * 0.11f, w * 0.32f, h * 0.1f, w * 0.5f, 0f)
    close()
}

private fun DrawScope.shield(c: Club, alpha: Float = 1f) {
    val p = shieldPath(size.width, size.height)
    clipPath(p) {
        if (c.kit == "stripes") shirt(c, alpha, 5)
        else {
            drawRect(Color(c.main), alpha = alpha)
            drawRect(Color(c.second), Offset(0f, size.height * 0.3f), Size(size.width, size.height * 0.4f), alpha = alpha)
        }
        if (c.kit == "stripes") drawRect(Color.Black.copy(alpha = 0.55f * alpha), Offset(0f, size.height * 0.3f), Size(size.width, size.height * 0.4f))
    }
    drawPath(p, Color(c.trim).copy(alpha = alpha), style = Stroke(size.width * 0.055f))
}

/** The club's badge: your own picture if you've added one, else Nortch's little shield. [onWhite]: it sits on something light. */
@Composable
fun ClubBadge(c: Club, size: Dp, modifier: Modifier = Modifier, onWhite: Boolean = false) {
    val pics by ClubBadges.pictures.collectAsState()
    val pic = pics[c.id]
    if (pic != null) {
        Image(pic, c.name, modifier.size(size), contentScale = ContentScale.Fit)
        return
    }
    if (c.retro) {
        val ctx = androidx.compose.ui.platform.LocalContext.current
        val art = androidx.compose.runtime.remember { MadridArt(ctx) }
        val ink = if (onWhite) 0xFF0A0A0A.toInt() else 0xFFFFFFFF.toInt()
        val paper = if (onWhite) 0xFFFFFFFF.toInt() else 0xFF0A0A0A.toInt()
        androidx.compose.foundation.Canvas(modifier.size(size)) {
            drawContext.canvas.nativeCanvas.let { art.emblem(it, this.size.width / 2, this.size.height / 2, this.size.height, ink, paper) }
        }
        return
    }
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        androidx.compose.foundation.Canvas(Modifier.size(size * 0.86f, size)) { shield(c) }
        // (Too small to read in the notch: just the shield there.)
        if (size.value >= 20f) Text(
            c.letters, color = Color.White, maxLines = 1, softWrap = false,
            fontSize = fixed(size.value * if (c.letters.length > 2) 0.27f else 0.33f), fontWeight = FontWeight.Black,
            style = TextStyle(lineHeight = fixed(size.value * 0.34f)),
        )
    }
}

/** A size that follows the badge, not the phone's text size. */
@Composable
private fun fixed(dp: Float): TextUnit = TextUnit(dp / androidx.compose.ui.platform.LocalDensity.current.fontScale, TextUnitType.Sp)

/** A strip of the shirt, for the club's card in Settings. */
fun Modifier.clubCloth(c: Club): Modifier = drawWithCache {
    val shade = Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.12f), Color.Black.copy(alpha = 0.62f)))
    // (The white shirt keeps its white: its words are black.)
    onDrawBehind {
        if (c.retro) {
            retroCloth(true, 1f)
            drawRect(Color(0xFF0A0A0A), Offset(0f, size.height * 0.86f), Size(size.width, size.height * 0.14f))
            drawRect(Color(c.trim), Offset(0f, size.height * 0.81f), Size(size.width, size.height * 0.025f))
        } else {
            shirt(c, 1f, 11)
            drawRect(shade)
        }
    }
}

/** The wallpaper: the shirt filling the screen, folds of light, a big faint shield. */
internal fun DrawScope.clubWallpaper(c: Club) {
    drawRect(Color.Black)
    shirt(c, 0.92f, 7)
    val w = size.width
    val h = size.height
    // Folds in the cloth.
    for ((x, a) in listOf(0.18f to 0.16f, 0.52f to 0.1f, 0.83f to 0.14f)) {
        drawRect(Brush.horizontalGradient(0f to Color.Transparent, 0.5f to Color.White.copy(alpha = a), 1f to Color.Transparent, startX = w * (x - 0.13f), endX = w * (x + 0.05f)))
        drawRect(Brush.horizontalGradient(0f to Color.Transparent, 0.5f to Color.Black.copy(alpha = a * 1.7f), 1f to Color.Transparent, startX = w * x, endX = w * (x + 0.15f)))
    }
    // Darker at the top and bottom, where the clock and the icons sit.
    drawRect(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.6f), 0.3f to Color.Black.copy(alpha = 0.12f), 0.6f to Color.Black.copy(alpha = 0.18f), 1f to Color.Black.copy(alpha = 0.7f)))
    val sw = w * 0.46f
    val sh = sw * 1.16f
    val p = shieldPath(sw, sh).apply { translate(Offset((w - sw) / 2, h * 0.3f)) }
    drawPath(p, Color.Black.copy(alpha = 0.22f))
    drawPath(p, Color(c.trim).copy(alpha = 0.75f), style = Stroke(w * 0.008f))
}

object ClubWallpaper {
    fun draw(c: Club, w: Int, h: Int): ImageBitmap {
        val img = ImageBitmap(w, h)
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(img), Size(w.toFloat(), h.toFloat())) { clubWallpaper(c) }
        return img
    }

    /** Makes it the phone's wallpaper. */
    suspend fun set(ctx: Context, c: Club): Boolean = withContext(Dispatchers.Default) {
        try {
            val dm = ctx.resources.displayMetrics
            // (The screen upright, and no bigger than it needs to be on a light phone.)
            val w = minOf(dm.widthPixels, dm.heightPixels)
            val h = maxOf(dm.widthPixels, dm.heightPixels)
            val k = if (com.nortch.app.util.Device.low) (720f / w).coerceAtMost(1f) else 1f
            WallpaperManager.getInstance(ctx).setBitmap(draw(c, (w * k).toInt(), (h * k).toInt()).asAndroidBitmap())
            true
        } catch (_: Throwable) {
            false
        }
    }
}
