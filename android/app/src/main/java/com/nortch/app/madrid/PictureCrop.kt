package com.nortch.app.madrid

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.media.ExifInterface
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.nortch.app.ui.common.ToggleRow
import com.nortch.app.ui.theme.LocalAccent
import com.nortch.app.ui.theme.Ui
import com.nortch.app.ui.widgets.decodeScaled
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Where a picture sits in its frame: [zoom], and its middle's distance from the frame's middle (in frame widths). */
class Place(val zoom: Float = 1f, val x: Float = 0f, val y: Float = 0f)

object Pictures {
    /** A picture from the phone, the right way up, at most [side] px. */
    fun load(ctx: Context, uri: Uri, side: Int): Bitmap? {
        val b = decodeScaled(ctx, uri, side)?.asAndroidBitmap() ?: return null
        val turn = try {
            ctx.contentResolver.openInputStream(uri)?.use {
                when (ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1)) {
                    3 -> 180f
                    6 -> 90f
                    8 -> 270f
                    else -> 0f
                }
            } ?: 0f
        } catch (_: Throwable) {
            0f
        }
        return if (turn == 0f) b else Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postRotate(turn) }, true)
    }

    /** How big the picture is at zoom 1: all of it inside the frame. */
    private fun base(b: Bitmap, w: Float, h: Float) = min(w / b.width, h / b.height)

    fun draw(c: Canvas, b: Bitmap, w: Float, h: Float, at: Place) {
        val k = base(b, w, h) * at.zoom
        val m = Matrix().apply {
            postTranslate(-b.width / 2f, -b.height / 2f)
            postScale(k, k)
            postTranslate(w / 2 + at.x * w, h / 2 + at.y * w)
        }
        c.drawBitmap(b, m, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
    }

    /** Keeps the picture in reach. */
    fun held(b: Bitmap, w: Float, h: Float, zoom: Float, x: Float, y: Float): Place {
        val z = zoom.coerceIn(0.6f, 6f)
        val k = base(b, w, h) * z
        val spareX = abs(b.width * k - w) / 2 / w
        val spareY = abs(b.height * k - h) / 2 / w
        return Place(z, x.coerceIn(-spareX, spareX), y.coerceIn(-spareY, spareY))
    }

    fun make(b: Bitmap, side: Int, at: Place): Bitmap {
        val out = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        draw(Canvas(out), b, side.toFloat(), side.toFloat(), at)
        return out
    }

    /** The picture's plain background, taken out from its edges inwards. Null if its edges aren't plain (or are clear already). */
    fun cutOut(b: Bitmap): Bitmap? {
        val w = b.width
        val h = b.height
        val px = IntArray(w * h)
        b.getPixels(px, 0, w, 0, 0, w, h)
        if (!cutOut(px, w, h)) return null
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }

    internal fun cutOut(px: IntArray, w: Int, h: Int): Boolean {
        val edge = ArrayList<Int>(2 * (w + h))
        for (x in 0 until w) {
            edge += x
            edge += (h - 1) * w + x
        }
        for (y in 0 until h) {
            edge += y * w
            edge += y * w + w - 1
        }
        if (edge.count { (px[it] ushr 24) < 128 } > edge.size / 4) return false
        fun mid(sh: Int) = edge.map { (px[it] shr sh) and 255 }.sorted()[edge.size / 2]
        val r = mid(16)
        val g = mid(8)
        val bl = mid(0)
        fun far(p: Int) = max(abs(((p shr 16) and 255) - r), max(abs(((p shr 8) and 255) - g), abs((p and 255) - bl)))
        if (edge.count { far(px[it]) < 26 } < edge.size * 0.8f) return false
        val near = 30
        val soft = 78
        val seen = BooleanArray(px.size)
        val todo = IntArray(px.size)
        var n = 0
        for (i in edge) if (!seen[i] && far(px[i]) < near) {
            seen[i] = true
            todo[n++] = i
        }
        var k = 0
        fun look(i: Int) {
            if (seen[i]) return
            val d = far(px[i])
            if (d < near) {
                seen[i] = true
                todo[n++] = i
            } else if (d < soft) {
                // The soft edge between the two: partly clear, and without the background's colour.
                seen[i] = true
                val a = (d - near) / (soft - near).toFloat()
                fun ch(sh: Int, back: Int) = (((px[i] shr sh) and 255) - back * (1 - a)).div(max(a, 0.12f)).toInt().coerceIn(0, 255)
                px[i] = ((a * 255).toInt() shl 24) or (ch(16, r) shl 16) or (ch(8, g) shl 8) or ch(0, bl)
            }
        }
        while (k < n) {
            val i = todo[k++]
            val x = i % w
            if (x > 0) look(i - 1)
            if (x < w - 1) look(i + 1)
            if (i >= w) look(i - w)
            if (i < px.size - w) look(i + w)
            px[i] = 0
        }
        return true
    }
}

/**
 * Fitting a badge's picture in its square: move it with a finger, pinch to make it bigger, with
 * its background cut out if that's plain. [onDone] gets it, [side] px each way.
 */
@Composable
fun PictureCrop(uri: Uri, side: Int, onDone: (Bitmap) -> Unit, onClose: () -> Unit) {
    val ctx = LocalContext.current
    var src by remember { mutableStateOf<Bitmap?>(null) }
    var cut by remember { mutableStateOf<Bitmap?>(null) }
    var failed by remember { mutableStateOf(false) }
    var clean by remember { mutableStateOf(true) }
    var at by remember { mutableStateOf(Place()) }
    LaunchedEffect(uri) {
        withContext(Dispatchers.IO) {
            val b = Pictures.load(ctx, uri, 900)
            if (b == null) failed = true
            else {
                cut = try {
                    Pictures.cutOut(b)
                } catch (_: Throwable) {
                    null
                }
                src = b
            }
        }
    }
    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Close, "Close", tint = Ui.Ink, modifier = Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onClose).padding(10.dp))
                Text("The badge", style = Ui.Title, modifier = Modifier.padding(start = 4.dp))
            }
            CropFrame(src?.let { if (clean) cut ?: it else it }, failed, at, Modifier.weight(1f)) { at = it }
            Text("Move it with your finger. Pinch to make it bigger.", color = Ui.InkDim, fontSize = 12.5.sp, modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 4.dp))
            if (cut != null) ToggleRow("Cut out the background", clean) { clean = it }
            Box(Modifier.fillMaxWidth().padding(16.dp).height(48.dp).clip(RoundedCornerShape(24.dp)).background(if (src == null) Color(0x33FFFFFF) else LocalAccent.current).clickable(enabled = src != null) {
                val b = (if (clean) cut else null) ?: src ?: return@clickable
                try {
                    onDone(Pictures.make(b, side, at))
                } catch (_: Throwable) {
                    failed = true
                }
            }, contentAlignment = Alignment.Center) { Text("Use it", color = Color.White, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) }
        }
    }
}

@Composable
private fun CropFrame(b: Bitmap?, failed: Boolean, at: Place, modifier: Modifier, onMove: (Place) -> Unit) {
    BoxWithConstraints(modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
        val side = minOf(maxWidth, maxHeight)
        val shape = RoundedCornerShape(28.dp)
        val now = androidx.compose.runtime.rememberUpdatedState(at)
        Box(
            Modifier.size(side).clip(shape).background(Color(0xFF1C1C1E)).border(1.dp, Color(0x40FFFFFF), shape).clipToBounds()
                .pointerInput(b) {
                    if (b != null) detectTransformGestures { _, pan, zoom, _ ->
                        val p = now.value
                        onMove(Pictures.held(b, size.width.toFloat(), size.height.toFloat(), p.zoom * zoom, p.x + pan.x / size.width, p.y + pan.y / size.width))
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            if (b != null) androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                // Squares show where it's clear.
                val q = size.width / 14
                for (y in 0..14) for (x in 0..14) if ((x + y) % 2 == 0) drawRect(Color(0x14FFFFFF), Offset(x * q, y * q), Size(q, q))
                Pictures.draw(drawContext.canvas.nativeCanvas, b, size.width, size.height, at)
            }
            else if (failed) Text("Couldn't open that picture", color = Ui.InkDim, fontSize = 14.sp)
            else CircularProgressIndicator(color = Color.White, modifier = Modifier.size(30.dp))
        }
    }
}
