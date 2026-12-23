package com.nortch.app.madrid

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.nortch.app.R
import com.nortch.app.ui.common.ClubBadges
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext

/** The stencil letters, for titles. */
val MadridFont = FontFamily(Font(R.font.stardos_stencil, FontWeight.Bold))

/** Your own badge, if added, in every drawing. */
@Composable
fun rememberMadridArt(): MadridArt {
    val ctx = LocalContext.current
    val pics by ClubBadges.pictures.collectAsState()
    val pic = pics[MadridLook.CLUB]
    val plain = remember { MadridArt(ctx) }
    // (The small copy straight away; the sharp one as soon as it's read.)
    val art by produceState(if (pic == null) plain else MadridArt(ctx, MadridLook.small(pic)), pic) {
        value = if (pic == null) plain else withContext(Dispatchers.IO) { ClubBadges.big(ctx, MadridLook.CLUB) }?.let { MadridArt(ctx, it) } ?: MadridArt(ctx, MadridLook.small(pic))
    }
    return art
}

/** What the island needs for the Real Madrid design, and Nortch's own icon. */
object MadridLook {
    const val CLUB = "realmadrid"

    internal fun small(b: ImageBitmap): Bitmap? = try {
        b.asAndroidBitmap()
    } catch (_: Throwable) {
        null
    }

    /** With your badge, from the phone's storage. (Not on the main thread.) */
    fun art(ctx: Context) = MadridArt(ctx, ClubBadges.big(ctx, CLUB))

    /* ---------------- the cloth behind the island ---------------- */

    /** A tile of the emblem, woven tone on tone. */
    val weave = MutableStateFlow<ImageBitmap?>(null)

    suspend fun prepare(ctx: Context, again: Boolean = false) {
        if (weave.value != null && !again) return
        weave.value = withContext(Dispatchers.Default) {
            try {
                drawWeave(ctx)
            } catch (_: Throwable) {
                null
            }
        }
    }

    internal fun drawWeave(ctx: Context): ImageBitmap {
        val d = ctx.resources.displayMetrics.density
        val w = (84 * d).toInt()
        val h = (76 * d).toInt()
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val art = art(ctx)
        fun one(x: Float, y: Float) {
            c.save()
            c.rotate(-14f, x, y)
            art.emblem(c, x, y, 26 * d, 0xFFFFFFFF.toInt(), 0xFF0B0B0C.toInt(), alpha = 0.085f, grey = true)
            c.restore()
        }
        one(w * 0.25f, h * 0.25f)
        one(w * 0.75f, h * 0.75f)
        return b.asImageBitmap()
    }

    /** Your badge was added or removed: weave it (or the emblem) in again. */
    suspend fun badgeChanged(ctx: Context) {
        prepare(ctx, again = true)
    }

    /* ---------------- Nortch's own icon ---------------- */

    /** Its launcher entries: the first is the one Nortch has always had. */
    val APP_ICONS = listOf("" to "ui.settings.SettingsActivity", "home" to "icon.MadridWhite", "away" to "icon.MadridBlack", "gold" to "icon.MadridGold")

    private fun part(ctx: Context, cls: String) = ComponentName(ctx.packageName, "com.nortch.app.$cls")

    fun appIcon(ctx: Context): String = try {
        val pm = ctx.packageManager
        APP_ICONS.drop(1).firstOrNull { pm.getComponentEnabledSetting(part(ctx, it.second)) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED }?.first ?: ""
    } catch (_: Throwable) {
        ""
    }

    fun setAppIcon(ctx: Context, which: String): Boolean = try {
        val pm = ctx.packageManager
        val on = APP_ICONS.first { it.first == which }
        // The new one first, so Nortch is never without an icon.
        pm.setComponentEnabledSetting(part(ctx, on.second), PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP)
        for (o in APP_ICONS) if (o != on) pm.setComponentEnabledSetting(part(ctx, o.second), PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
        true
    } catch (_: Throwable) {
        false
    }
}
