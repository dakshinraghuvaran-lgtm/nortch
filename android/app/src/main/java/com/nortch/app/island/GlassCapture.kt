package com.nortch.app.island

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.nortch.app.CrashLog
import com.nortch.app.R
import com.nortch.app.data.Prefs
import com.nortch.app.ui.settings.SettingsActivity
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * See-through glass: the open island shows the screen behind it, blurred and bent through
 * the glass — real liquid glass on any Android (Android 11 has no blur of its own).
 *
 * How: with your permission (Android asks once, and shows its cast icon while it's on), the
 * screen is mirrored small (a fifth of its size) into memory. Just before the island opens,
 * the latest picture is taken, blurred two ways (lightly for the island, more for the cards)
 * and kept until the island closes. Nothing is saved or sent anywhere.
 */
object GlassCapture {
    /** The screen is being mirrored right now (Android shows its cast icon while this is true). */
    val active = MutableStateFlow(false)

    /** The screen as it was when the island opened, ready to draw. */
    val frame = MutableStateFlow<Frame?>(null)

    /**
     * [stage]: lightly blurred, behind the whole island; [card]: more blurred, for the glass
     * cards ([cardBitmap] is the same picture for drawing it bent). [scale]: screen pixels per
     * picture pixel. [at]: when it was taken.
     */
    class Frame(val stage: ImageBitmap, val card: ImageBitmap, val cardBitmap: Bitmap, val scale: Float, val at: Long, val light: Float = 0f)

    /** How bright the screen behind is (0 dark – 1 white), so the glass can darken just enough to read. */
    internal fun lightOf(b: Bitmap): Float {
        var sum = 0f
        var n = 0
        val stepX = (b.width / 24).coerceAtLeast(1)
        val stepY = (b.height / 48).coerceAtLeast(1)
        var y = 0
        while (y < b.height) {
            var x = 0
            while (x < b.width) {
                val c = b.getPixel(x, y)
                sum += (0.2126f * ((c shr 16) and 255) + 0.7152f * ((c shr 8) and 255) + 0.0722f * (c and 255)) / 255f
                n++
                x += stepX
            }
            y += stepY
        }
        return if (n == 0) 0f else sum / n
    }

    @Volatile
    internal var service: GlassCaptureService? = null

    /** Asks Android for screen capture (its own dialog), then starts mirroring. */
    fun request(ctx: Context) {
        try {
            ctx.startActivity(Intent(ctx, GlassPermissionActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) {
            CrashLog.line("glass request: $e")
        }
    }

    fun stop(ctx: Context) {
        try {
            ctx.stopService(Intent(ctx, GlassCaptureService::class.java))
        } catch (_: Exception) {
        }
        active.value = false
        frame.value = null
    }

    /** Takes the screen as it is now (called the moment a finger lands on the closed island). */
    fun snap() {
        service?.snap()
    }

    /** Takes it unless a fresh one was just taken (for openings without a touch first). */
    fun snapIfStale() {
        val f = frame.value
        if (f == null || System.currentTimeMillis() - f.at > 1500) snap()
    }

    /** Screenshots/tests only. */
    internal fun preview(picture: Bitmap?, scale: Float) {
        frame.value = picture?.let {
            val stage = GlassBlur.blur(it, 4)
            val card = GlassBlur.blur(it, 9)
            Frame(stage.asImageBitmap(), card.asImageBitmap(), card, scale, System.currentTimeMillis(), lightOf(stage))
        }
    }
}

/** A fast blur for the small mirrored picture (box blur, three passes ≈ a smooth gaussian). */
object GlassBlur {
    fun blur(src: Bitmap, radius: Int): Bitmap {
        val w = src.width
        val h = src.height
        val px = IntArray(w * h)
        src.getPixels(px, 0, w, 0, 0, w, h)
        val tmp = IntArray(w * h)
        repeat(3) {
            pass(px, tmp, w, h, radius, horizontal = true)
            pass(tmp, px, w, h, radius, horizontal = false)
        }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun pass(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int, horizontal: Boolean) {
        val lines = if (horizontal) h else w
        val len = if (horizontal) w else h
        val div = r * 2 + 1
        for (line in 0 until lines) {
            var sa = 0
            var sr = 0
            var sg = 0
            var sb = 0
            fun at(i: Int): Int {
                val k = i.coerceIn(0, len - 1)
                return if (horizontal) src[line * w + k] else src[k * w + line]
            }
            for (i in -r..r) {
                val c = at(i)
                sa += c ushr 24; sr += (c shr 16) and 255; sg += (c shr 8) and 255; sb += c and 255
            }
            for (i in 0 until len) {
                val out = ((sa / div) shl 24) or ((sr / div) shl 16) or ((sg / div) shl 8) or (sb / div)
                if (horizontal) dst[line * w + i] = out else dst[i * w + line] = out
                val add = at(i + r + 1)
                val sub = at(i - r)
                sa += (add ushr 24) - (sub ushr 24)
                sr += ((add shr 16) and 255) - ((sub shr 16) and 255)
                sg += ((add shr 8) and 255) - ((sub shr 8) and 255)
                sb += (add and 255) - (sub and 255)
            }
        }
    }
}

/** Holds the screen mirror (Android needs a service of this kind for it). */
class GlassCaptureService : Service() {
    private var projection: MediaProjection? = null
    private var display: VirtualDisplay? = null
    private var reader: ImageReader? = null
    private val thread = HandlerThread("nortch-glass").apply { start() }
    private val worker = Handler(thread.looper)
    private val main = Handler(Looper.getMainLooper())
    /** The newest mirrored picture (touched on [worker] only). */
    private var latest: Image? = null
    private var width = 0
    private var height = 0
    private var scale = 5f

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!goForeground()) {
            stopSelf()
            return START_NOT_STICKY
        }
        val code = intent?.getIntExtra("code", 0) ?: 0
        val data: Intent? = if (Build.VERSION.SDK_INT >= 33) intent?.getParcelableExtra("data", Intent::class.java) else @Suppress("DEPRECATION") intent?.getParcelableExtra("data")
        if (projection == null) {
            if (data == null) {
                stopSelf()
                return START_NOT_STICKY
            }
            begin(code, data)
        }
        return START_NOT_STICKY
    }

    private fun begin(code: Int, data: Intent) {
        try {
            val mpm = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            val p = mpm.getMediaProjection(code, data) ?: run {
                stopSelf()
                return
            }
            projection = p
            // Android 14+ wants this before the mirror is made.
            p.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() {
                    main.post { stopSelf() }
                }
            }, main)
            val dm = android.util.DisplayMetrics()
            @Suppress("DEPRECATION")
            (getSystemService(WINDOW_SERVICE) as android.view.WindowManager).defaultDisplay.getRealMetrics(dm)
            scale = if (com.nortch.app.util.Device.low) 6f else 5f
            width = (dm.widthPixels / scale).toInt().coerceAtLeast(16)
            height = (dm.heightPixels / scale).toInt().coerceAtLeast(16)
            val r = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 3)
            r.setOnImageAvailableListener({ rd ->
                val img = try {
                    rd.acquireLatestImage()
                } catch (_: Throwable) {
                    null
                } ?: return@setOnImageAvailableListener
                latest?.close()
                latest = img
            }, worker)
            reader = r
            display = p.createVirtualDisplay(
                "nortch-glass", width, height, (dm.densityDpi / scale).toInt().coerceAtLeast(60),
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, r.surface, null, worker,
            )
            GlassCapture.service = this
            GlassCapture.active.value = true
            CrashLog.line("glass: mirroring ${width}x$height")
        } catch (e: Throwable) {
            CrashLog.line("glass capture: $e")
            stopSelf()
        }
    }

    /** Turns the newest mirrored picture into the island's glass (on the worker thread). */
    fun snap() {
        worker.post {
            val img = latest ?: return@post
            try {
                val plane = img.planes[0]
                val rowPixels = plane.rowStride / plane.pixelStride
                val raw = Bitmap.createBitmap(rowPixels, height, Bitmap.Config.ARGB_8888)
                plane.buffer.rewind()
                raw.copyPixelsFromBuffer(plane.buffer)
                val pic = if (rowPixels != width) Bitmap.createBitmap(raw, 0, 0, width, height) else raw
                val stage = GlassBlur.blur(pic, 4)
                val card = GlassBlur.blur(pic, 9)
                GlassCapture.frame.value = GlassCapture.Frame(stage.asImageBitmap(), card.asImageBitmap(), card, scale, System.currentTimeMillis(), GlassCapture.lightOf(stage))
            } catch (e: Throwable) {
                CrashLog.line("glass snap: $e")
            }
        }
    }

    private fun goForeground(): Boolean {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "See-through glass", NotificationManager.IMPORTANCE_MIN).apply {
                setShowBadge(false)
                description = "While see-through glass is on. You can hide this notification in Android's settings."
            })
        }
        val open = PendingIntent.getActivity(this, 1, Intent(this, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE)
        val b = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, CHANNEL) else @Suppress("DEPRECATION") Notification.Builder(this)
        val n = b.setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("See-through glass is on")
            .setContentText("The island's glass shows the screen behind it · nothing is saved")
            .setContentIntent(open)
            .setOngoing(true)
            .setShowWhen(false)
            .build()
        return try {
            if (Build.VERSION.SDK_INT >= 29) startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
            else startForeground(ID, n)
            true
        } catch (e: Throwable) {
            CrashLog.line("glass foreground: $e")
            false
        }
    }

    override fun onDestroy() {
        GlassCapture.service = null
        GlassCapture.active.value = false
        GlassCapture.frame.value = null
        worker.post {
            try {
                latest?.close()
            } catch (_: Throwable) {
            }
            latest = null
        }
        try {
            display?.release()
            reader?.close()
            projection?.stop()
        } catch (_: Throwable) {
        }
        display = null
        reader = null
        projection = null
        thread.quitSafely()
        super.onDestroy()
    }

    companion object {
        private const val ID = 12
        private const val CHANNEL = "glass"
    }
}

/** Shows Android's "start capturing your screen?" dialog, then starts the mirror. */
class GlassPermissionActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            val mpm = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            @Suppress("DEPRECATION")
            startActivityForResult(mpm.createScreenCaptureIntent(), ASK)
        } catch (e: Exception) {
            CrashLog.line("glass ask: $e")
            finish()
        }
    }

    @Deprecated("Activity result")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == ASK && resultCode == RESULT_OK && data != null) {
            val i = Intent(this, GlassCaptureService::class.java).putExtra("code", resultCode).putExtra("data", data)
            try {
                if (Build.VERSION.SDK_INT >= 26) startForegroundService(i) else startService(i)
            } catch (e: Exception) {
                CrashLog.line("glass start: $e")
            }
        } else {
            // Said no: switch it back off.
            Prefs.update { it.copy(island = it.island.copy(seeThrough = false)) }
        }
        finish()
    }

    companion object {
        private const val ASK = 7
    }
}
