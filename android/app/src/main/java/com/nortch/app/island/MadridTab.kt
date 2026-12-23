package com.nortch.app.island

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.RectF
import android.util.LruCache
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nortch.app.R
import com.nortch.app.data.Prefs
import com.nortch.app.madrid.HONOURS
import com.nortch.app.madrid.MadridArt
import com.nortch.app.madrid.MadridFont
import com.nortch.app.madrid.rememberMadridArt
import com.nortch.app.ui.settings.NortchActivity
import com.nortch.app.util.Haptics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** The clock's fat figures. */
internal val ClockFont = FontFamily(Font(R.font.abril_fatface))

/** The time ("20:27") and the day, changing on the minute. */
@Composable
internal fun rememberClock(): Pair<String, String> {
    val ctx = LocalContext.current
    val s by Prefs.settings.collectAsState()
    val h24 = s.clock24 || remember { android.text.format.DateFormat.is24HourFormat(ctx) }
    val test = LocalInspectionMode.current
    fun now(): Pair<String, String> {
        val t = java.util.Date(if (test) 1_755_291_420_000L else System.currentTimeMillis())
        val l = java.util.Locale.getDefault()
        return java.text.SimpleDateFormat(if (h24) "HH:mm" else "h:mm", l).format(t) to java.text.SimpleDateFormat("EEEE, d MMMM", l).format(t)
    }
    val v by produceState(now(), h24) {
        while (true) {
            value = now()
            delay(60_000 - System.currentTimeMillis() % 60_000 + 20)
        }
    }
    return v
}

/** The section's cards, kept as pictures (up to 8 MB): opening it or swiping past only shows them. */
private val drawn = object : LruCache<String, ImageBitmap>(8 * 1024) {
    override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4 / 1024
}

@Composable
private fun CardPicture(art: MadridArt, kind: String, look: KitLook, modifier: Modifier, name: String = "", number: String = "", time: String = "", day: String = "") {
    BoxWithConstraints(modifier) {
        val w = constraints.maxWidth
        val h = constraints.maxHeight
        val radius = with(androidx.compose.ui.platform.LocalDensity.current) { Round.toPx() }
        val key = "$kind|${look.kit.id}|$w|$h|$name|$number|$time|$day|${System.identityHashCode(art)}"
        fun make(): ImageBitmap? = drawn.get(key) ?: try {
            Bitmap.createBitmap(w.coerceAtLeast(1), h.coerceAtLeast(1), Bitmap.Config.ARGB_8888).also {
                art.widget(Canvas(it), RectF(0f, 0f, w.toFloat(), h.toFloat()), radius, kind, mapOf("kit" to look.kit.id, "name" to name, "number" to number), time, day)
            }.asImageBitmap().also { drawn.put(key, it) }
        } catch (_: Throwable) {
            null
        }
        val inspect = LocalInspectionMode.current
        val pic by produceState(if (inspect) make() else drawn.get(key), key) { value = withContext(Dispatchers.Default) { make() } }
        // (Its plain card until the drawing is ready, the very first time.)
        val b = pic
        if (b != null) Image(b, null, Modifier.fillMaxSize()) else Box(Modifier.fillMaxSize().liquidGlass(Round))
    }
}

private val Round = 20.dp

/** Presses in under the finger. */
@Composable
private fun Tappable(modifier: Modifier, onClick: () -> Unit, content: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val p by animateFloatAsState(if (pressed) 0.96f else 1f, spring(dampingRatio = 0.6f, stiffness = 600f), label = "tap")
    Box(modifier.graphicsLayer {
        scaleX = p
        scaleY = p
    }.clickable(source, null, onClick = onClick)) { content() }
}

/** For pictures of the cards' backs. */
internal var turnedPreview = false

/** A card with something on its back: tap to turn it over. */
@Composable
private fun Turning(modifier: Modifier, front: @Composable () -> Unit, back: @Composable () -> Unit) {
    val view = LocalView.current
    var turned by remember { mutableStateOf(turnedPreview) }
    val angle by animateFloatAsState(if (turned) 180f else 0f, spring(dampingRatio = 0.72f, stiffness = 170f), label = "turn")
    val behind by remember { derivedStateOf { angle > 90f } }
    Tappable(modifier, {
        Haptics.tick(view)
        turned = !turned
    }) {
        Box(Modifier.fillMaxSize().graphicsLayer {
            rotationY = angle
            cameraDistance = 16f * density
        }) {
            if (!behind) front() else Box(Modifier.fillMaxSize().graphicsLayer { rotationY = 180f }) { back() }
        }
    }
}

/** A card, by its drawing. */
@Composable
private fun Card(art: MadridArt, kind: String, look: KitLook) = CardPicture(art, kind, look, Modifier.fillMaxSize())

private val RowHeight = 112.dp
private val Gap = 10.dp

/** A wide card and a square one, side by side. */
@Composable
private fun CardRow(wideFirst: Boolean, wide: @Composable (Modifier) -> Unit, square: @Composable (Modifier) -> Unit) {
    Row(Modifier.fillMaxWidth().height(RowHeight), horizontalArrangement = Arrangement.spacedBy(Gap)) {
        if (wideFirst) wide(Modifier.weight(1.9f).fillMaxHeight())
        square(Modifier.weight(1f).fillMaxHeight())
        if (!wideFirst) wide(Modifier.weight(1.9f).fillMaxHeight())
    }
}

/**
 * Your club's own section: the clock, your shirt, the European Cups' medal, the trophies, and
 * more as you scroll. The clock opens your alarms, the shirt is yours to change, the medal and
 * the trophies turn over.
 */
@Composable
internal fun MadridTab() {
    val ctx = LocalContext.current
    val s by Prefs.settings.collectAsState()
    val look = LocalKit.current ?: KitLook.of(s.kit)
    val art = rememberMadridArt()
    val (time, day) = rememberClock()
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(Gap)) {
        item {
            CardRow(true, { m -> Tappable(m, { alarms(ctx) }) { CardPicture(art, "m_clock", look, Modifier.fillMaxSize(), time = time, day = day) } }) { m ->
                Tappable(m, { editShirt(ctx) }) {
                    CardPicture(art, "m_jersey", look, Modifier.fillMaxSize(), s.shirtName, s.shirtNumber)
                    // (Two figures fill the card: the pencil would sit on them. The whole card opens it anyway.)
                    if (s.shirtNumber.trim().length == 1) Box(Modifier.align(Alignment.BottomEnd).padding(6.dp).size(20.dp).clip(CircleShape).background(look.ink.chip), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Edit, "Change the shirt", tint = look.ink.dim, modifier = Modifier.size(11.dp))
                    }
                }
            }
        }
        item { CardRow(false, { m -> Turning(m, { Card(art, "m_trophies", look) }) { TrophyNames(look) } }) { m -> Turning(m, { Card(art, "m_medal", look) }) { Card(art, "m_badge", look) } } }
        item { CardRow(true, { m -> Box(m) { Card(art, "m_stadium", look) } }) { m -> Box(m) { Card(art, "m_hala", look) } } }
        item { CardRow(false, { m -> Box(m) { Card(art, "m_name", look) } }) { m -> Box(m) { Card(art, "m_checks", look) } } }
        // The cheer, between two fine lines.
        item {
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f).height(1.dp).background(Color(0xFFC79A48)))
                Text("¡HALA MADRID!", color = Color.White, fontSize = 13.sp, fontFamily = MadridFont, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp, maxLines = 1, modifier = Modifier.padding(horizontal = 12.dp))
                Box(Modifier.weight(1f).height(1.dp).background(Color(0xFFC79A48)))
            }
        }
    }
}

/** The back of the trophies: which is which. */
@Composable
private fun TrophyNames(look: KitLook) {
    Row(Modifier.fillMaxSize().liquidGlass(Round).padding(horizontal = 13.dp, vertical = 9.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for ((part, wide) in listOf(HONOURS.take(4) to 1.2f, HONOURS.drop(4) to 1f)) Column(Modifier.weight(wide).fillMaxHeight(), verticalArrangement = Arrangement.SpaceEvenly) {
            for (h in part) Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${h.count}", color = look.ink.main, fontSize = 12.sp, fontFamily = MadridFont, fontWeight = FontWeight.Bold, maxLines = 1, modifier = Modifier.width(19.dp))
                Text(h.name, color = look.ink.dim, fontSize = 9.5.sp, letterSpacing = 0.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

private fun alarms(ctx: Context) {
    try {
        ctx.startActivity(Intent(android.provider.AlarmClock.ACTION_SHOW_ALARMS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        IslandEvents.close()
    } catch (_: Throwable) {
    }
}

private fun editShirt(ctx: Context) {
    IslandEvents.close()
    ctx.startActivity(Intent(ctx, NortchActivity::class.java).putExtra("page", "club").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}
