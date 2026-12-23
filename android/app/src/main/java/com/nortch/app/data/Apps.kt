package com.nortch.app.data

import android.app.ActivityOptions
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.provider.Settings as AndroidSettings
import android.util.LruCache
import android.view.View
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin

/** An app with a launcher icon. [key] is "package/activity". */
data class AppInfo(val key: String, val label: String, val pkg: String, val cls: String)

/**
 * The installed apps (kept current as apps are installed or removed), their icons
 * in the chosen shape or icon pack (cached, sized to the phone's memory), and
 * opening them with a zoom from their icon.
 */
object Apps {
    private lateinit var ctx: Context
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val state = MutableStateFlow<List<AppInfo>>(emptyList())
    val list: StateFlow<List<AppInfo>> = state
    private val byKey = HashMap<String, AppInfo>()

    /** Icons: about 1/12 of the app's memory budget (≈ 16–40 MB), least-recently-used out. */
    private lateinit var icons: LruCache<String, ImageBitmap>
    private var pack: IconPack? = null
    private var packName = ""
    val version = MutableStateFlow(0)

    fun init(context: Context) {
        if (::ctx.isInitialized) return
        ctx = context.applicationContext
        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
        val budget = am.memoryClass * 1024 * 1024 / (if (com.nortch.app.util.Device.low) 20 else 12)
        icons = object : LruCache<String, ImageBitmap>(budget) {
            override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4
        }
        reload()
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addDataScheme("package")
        }
        ctx.registerReceiver(object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                i.data?.schemeSpecificPart?.let { pkg -> clearIcons(pkg) }
                reloadSoon()
            }
        }, filter)
    }

    /** Android is short of memory: let go of icons (the ones on screen stay, the rest are drawn again when needed). */
    fun trim(all: Boolean) {
        if (!::icons.isInitialized) return
        if (all) icons.evictAll() else icons.trimToSize(icons.maxSize() / 3)
    }

    fun get(key: String): AppInfo? = synchronized(byKey) { byKey[key] }

    /** Screenshots/tests only: a made-up app list with drawn icons. */
    internal var previewIcon: ((AppInfo, Int) -> Bitmap)? = null

    internal fun preview(apps: List<AppInfo>, icon: (AppInfo, Int) -> Bitmap) {
        previewIcon = icon
        if (!::icons.isInitialized) icons = object : LruCache<String, ImageBitmap>(64 * 1024 * 1024) {
            override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4
        }
        synchronized(byKey) {
            byKey.clear()
            apps.forEach { byKey[it.key] = it }
        }
        state.value = apps
    }

    private val reloadHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val reloadRun = Runnable { reload() }

    /** An app update sends several "package changed" broadcasts in a row: reload the list once, after they settle. */
    private fun reloadSoon() {
        reloadHandler.removeCallbacks(reloadRun)
        reloadHandler.postDelayed(reloadRun, 800)
    }

    private var reloadJob: kotlinx.coroutines.Job? = null

    fun reload() {
        reloadJob?.cancel()
        reloadJob = io.launch {
            val pm = ctx.packageManager
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val found = try {
                pm.queryIntentActivities(intent, 0)
            } catch (_: Exception) {
                emptyList()
            }
            val apps = found.mapNotNull { r ->
                val ai = r.activityInfo ?: return@mapNotNull null
                if (ai.packageName == ctx.packageName) return@mapNotNull null
                AppInfo("${ai.packageName}/${ai.name}", r.loadLabel(pm)?.toString()?.trim().orEmpty().ifEmpty { ai.packageName }, ai.packageName, ai.name)
            }.distinctBy { it.key }.sortedBy { it.label.lowercase() }
            synchronized(byKey) {
                byKey.clear()
                apps.forEach { byKey[it.key] = it }
            }
            state.value = apps
            firstRunDefaults(apps)
        }
    }

    /** First start: a sensible dock and home screen from the apps you have. */
    private fun firstRunDefaults(apps: List<AppInfo>) {
        val s = Prefs.now
        if (s.dock.apps.isNotEmpty() || apps.isEmpty()) return
        val wanted = listOf("dialer", "phone", "contacts", "messag", "mms", "whatsapp", "chrome", "browser", "camera", "spotify", "music", "youtube")
        val dock = mutableListOf<String>()
        for (w in wanted) {
            apps.firstOrNull { (it.pkg.contains(w) || it.label.lowercase().contains(w)) && it.key !in dock }?.let { dock += it.key }
            if (dock.size >= 5) break
        }
        val home = apps.filter { it.key !in dock }.take(12).map { it.key }
        Prefs.update { it.copy(dock = it.dock.copy(apps = dock), homeApps = it.homeApps.ifEmpty { home }) }
    }

    private fun clearIcons(pkg: String) {
        icons.snapshot().keys.filter { it.startsWith("$pkg/") }.forEach { icons.remove(it) }
        version.value++
    }

    fun clearAllIcons() {
        icons.evictAll()
        version.value++
    }

    private fun cacheKey(app: AppInfo, sizePx: Int, shape: String) = "${app.key}|$sizePx|$shape|$packName|${themeTint()}"

    /** The accent colour when icons are "themed" (one colour), else 0. */
    private fun themeTint(): Int = Prefs.now.let { if (it.iconTheme == "themed" && Build.VERSION.SDK_INT >= 33) Clubs.of(it)?.takeIf { c -> !c.retro }?.accent ?: Accents.argb(it.accent) else 0 }

    /** The icon if it's already been drawn (no waiting). */
    fun cached(app: AppInfo, sizePx: Int, shape: String): ImageBitmap? = icons.get(cacheKey(app, sizePx, shape))

    /** Draws the icon (off the main thread) and keeps it. */
    suspend fun icon(app: AppInfo, sizePx: Int, shape: String): ImageBitmap? {
        cached(app, sizePx, shape)?.let { return it }
        previewIcon?.let { f ->
            val out = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
            val c = Canvas(out)
            IconShapes.path(shape, sizePx.toFloat())?.let { c.clipPath(it) }
            c.drawBitmap(f(app, sizePx), null, android.graphics.Rect(0, 0, sizePx, sizePx), null)
            return out.asImageBitmap().also { icons.put(cacheKey(app, sizePx, shape), it) }
        }
        return withContext(Dispatchers.IO) {
            try {
                val p = currentPack()
                val drawable = p?.drawableFor(app) ?: ctx.packageManager.getActivityIcon(ComponentName(app.pkg, app.cls))
                val packed = p != null && p.has(app)
                val bmp = IconShapes.render(drawable, sizePx, if (packed) "system" else shape, if (packed) 0 else themeTint()).asImageBitmap()
                icons.put(cacheKey(app, sizePx, shape), bmp)
                bmp
            } catch (_: Exception) {
                null
            }
        }
    }

    /* The island's own icons in the Real Madrid design ([theme]: a KitIcons tile). Only the island shows them. */

    private fun kitKey(app: AppInfo, sizePx: Int, shape: String, theme: String) = "${app.key}|$sizePx|$shape|$theme"

    fun kitCached(app: AppInfo, sizePx: Int, shape: String, theme: String): ImageBitmap? = if (::icons.isInitialized) icons.get(kitKey(app, sizePx, shape, theme)) else null

    /** Draws it and keeps it with the other icons. (Not on the main thread.) */
    fun kitIcon(app: AppInfo, sizePx: Int, shape: String, theme: String): ImageBitmap? = kitCached(app, sizePx, shape, theme) ?: try {
        val own = previewIcon?.let { android.graphics.drawable.BitmapDrawable(null as Resources?, it(app, 192)) } ?: ctx.packageManager.getActivityIcon(ComponentName(app.pkg, app.cls))
        com.nortch.app.madrid.KitIcons.render(app.pkg, app.cls, own, sizePx, shape, theme).asImageBitmap().also { icons.put(kitKey(app, sizePx, shape, theme), it) }
    } catch (_: Throwable) {
        null
    }

    private fun currentPack(): IconPack? {
        val want = Prefs.now.iconPack
        if (want != packName) {
            packName = want
            pack = if (want.isEmpty()) null else try {
                IconPack(ctx, want)
            } catch (_: Exception) {
                null
            }
        }
        return pack
    }

    /** Installed icon packs: (package, name). */
    fun iconPacks(): List<Pair<String, String>> {
        if (!::ctx.isInitialized) return emptyList()
        val pm = ctx.packageManager
        return listOf("org.adw.launcher.THEMES", "com.novalauncher.THEME")
            .flatMap { a ->
                try {
                    pm.queryIntentActivities(Intent(a), 0)
                } catch (_: Exception) {
                    emptyList()
                }
            }
            .mapNotNull { r -> r.activityInfo?.let { it.packageName to r.loadLabel(pm).toString() } }
            .distinctBy { it.first }
            .sortedBy { it.second.lowercase() }
    }

    /** Opens an app, zooming out of its icon ([bounds] in [view]'s window, px). */
    fun launch(context: Context, app: AppInfo, view: View? = null, bounds: RectF? = null) {
        val intent = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .setComponent(ComponentName(app.pkg, app.cls))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        val opts = if (view != null && bounds != null) {
            ActivityOptions.makeScaleUpAnimation(view, bounds.left.toInt(), bounds.top.toInt(), bounds.width().toInt(), bounds.height().toInt()).toBundle()
        } else null
        try {
            context.startActivity(intent, opts)
        } catch (_: Exception) {
            context.packageManager.getLaunchIntentForPackage(app.pkg)?.let {
                try {
                    context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } catch (_: Exception) {
                }
            }
        }
    }

    fun openInfo(context: Context, pkg: String) {
        try {
            context.startActivity(Intent(AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
        }
    }

    fun uninstall(context: Context, pkg: String) {
        try {
            context.startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:$pkg")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
        }
    }
}

/** Icon shapes: adaptive icons fill the shape edge to edge; old-style icons sit on white. */
object IconShapes {
    val names = listOf("system" to "As the app made it", "circle" to "Circle", "squircle" to "Squircle", "rounded" to "Rounded", "square" to "Square", "teardrop" to "Teardrop")

    fun path(shape: String, s: Float): Path? {
        val p = Path()
        val r = RectF(0f, 0f, s, s)
        when (shape) {
            "circle" -> p.addOval(r, Path.Direction.CW)
            "rounded" -> p.addRoundRect(r, s * 0.22f, s * 0.22f, Path.Direction.CW)
            "square" -> p.addRoundRect(r, s * 0.08f, s * 0.08f, Path.Direction.CW)
            "teardrop" -> {
                val big = s * 0.5f
                val small = s * 0.12f
                p.addRoundRect(r, floatArrayOf(big, big, big, big, small, small, big, big), Path.Direction.CW)
            }
            "squircle" -> {
                // Superellipse |x|^n + |y|^n = 1, n = 4.5 (the iOS-like shape).
                val n = 4.5
                val h = s / 2f
                for (i in 0..72) {
                    val t = 2 * Math.PI * i / 72
                    val c = cos(t)
                    val sn = sin(t)
                    val x = h + h * sign(c) * abs(c).pow(2.0 / n)
                    val y = h + h * sign(sn) * abs(sn).pow(2.0 / n)
                    if (i == 0) p.moveTo(x.toFloat(), y.toFloat()) else p.lineTo(x.toFloat(), y.toFloat())
                }
                p.close()
            }
            else -> return null
        }
        return p
    }

    fun render(d: Drawable, size: Int, shape: String, tint: Int = 0): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val path = path(if (shape == "system" && tint != 0) "squircle" else shape, size.toFloat())
        if (tint != 0 && path != null && Build.VERSION.SDK_INT >= 33 && d is AdaptiveIconDrawable && d.monochrome != null) {
            // Themed icon: the app's one-colour drawing in the accent colour on a dark tint of it.
            c.clipPath(path)
            c.drawColor(blend(tint, Color.BLACK, 0.78f))
            val inset = -(size * 0.25f).toInt()
            d.monochrome!!.mutate().apply {
                setTint(blend(tint, Color.WHITE, 0.55f))
                setBounds(inset, inset, size - inset, size - inset)
                draw(c)
            }
            return bmp
        }
        if (path == null) {
            d.setBounds(0, 0, size, size)
            d.draw(c)
            return bmp
        }
        c.clipPath(path)
        if (Build.VERSION.SDK_INT >= 26 && d is AdaptiveIconDrawable) {
            // The visible part of an adaptive icon is the middle 72 of its 108 dp.
            val inset = -(size * 0.25f).toInt()
            d.background?.let {
                it.setBounds(inset, inset, size - inset, size - inset)
                it.draw(c)
            }
            d.foreground?.let {
                it.setBounds(inset, inset, size - inset, size - inset)
                it.draw(c)
            }
        } else {
            c.drawColor(Color.WHITE)
            val pad = (size * 0.14f).toInt()
            d.setBounds(pad, pad, size - pad, size - pad)
            d.draw(c)
        }
        return bmp
    }
}

private fun blend(a: Int, b: Int, t: Float): Int {
    fun ch(sh: Int) = (((a shr sh) and 255) * (1 - t) + ((b shr sh) and 255) * t).toInt().coerceIn(0, 255)
    return Color.argb(255, ch(16), ch(8), ch(0))
}

/** The accent colours (same names as on Windows). */
object Accents {
    val list = listOf(
        "blue" to 0xFF0A84FF.toInt(), "purple" to 0xFFBF5AF2.toInt(), "pink" to 0xFFFF375F.toInt(), "red" to 0xFFFF453A.toInt(),
        "orange" to 0xFFFF9F0A.toInt(), "yellow" to 0xFFFFD60A.toInt(), "green" to 0xFF30D158.toInt(), "teal" to 0xFF40C8E0.toInt(),
        "graphite" to 0xFF98989D.toInt(),
    )

    /** Live colour for "album" / "wallpaper" (set by the theme and the music). */
    @Volatile var dynamic: Int = 0xFF0A84FF.toInt()

    fun argb(name: String): Int = list.firstOrNull { it.first == name }?.second ?: dynamic
}

/** An installed icon pack (the ADW / Nova format almost every pack uses). */
class IconPack(context: Context, private val pkg: String) {
    private val res: Resources = context.packageManager.getResourcesForApplication(pkg)
    private val map = HashMap<String, String>()

    init {
        val parser: XmlPullParser? = try {
            val id = res.getIdentifier("appfilter", "xml", pkg)
            if (id != 0) res.getXml(id) else XmlPullParserFactory.newInstance().newPullParser().apply { setInput(res.assets.open("appfilter.xml"), "utf-8") }
        } catch (_: Exception) {
            null
        }
        if (parser != null) {
            var ev = parser.eventType
            while (ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG && parser.name == "item") {
                    val comp = parser.getAttributeValue(null, "component")
                    val draw = parser.getAttributeValue(null, "drawable")
                    if (comp != null && draw != null) {
                        val inner = comp.substringAfter("{", "").substringBefore("}", "")
                        if (inner.contains("/")) map[inner] = draw
                    }
                }
                ev = parser.next()
            }
        }
    }

    private fun name(app: AppInfo): String? {
        map["${app.pkg}/${app.cls}"]?.let { return it }
        // Some packs write the activity relative to the package (".Main").
        val rel = if (app.cls.startsWith(app.pkg)) app.cls.removePrefix(app.pkg) else null
        return rel?.let { map["${app.pkg}/$it"] }
    }

    fun has(app: AppInfo) = name(app) != null

    fun drawableFor(app: AppInfo): Drawable? {
        val n = name(app) ?: return null
        val id = res.getIdentifier(n, "drawable", pkg)
        if (id == 0) return null
        return try {
            res.getDrawable(id, null)
        } catch (_: Exception) {
            null
        }
    }
}

/** Unread notifications per app (from the notification listener), for icon badges. */
object Badges {
    val counts = MutableStateFlow<Map<String, Int>>(emptyMap())
}
