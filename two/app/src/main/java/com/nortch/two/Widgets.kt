package com.nortch.two

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.view.View
import android.widget.RemoteViews
import kotlinx.coroutines.launch

/** On the home screen: the newest picture, and how many days it's been. */
object Widgets {
    fun update() { if (has(PicWidget::class.java) || has(DaysWidget::class.java)) work.launch { draw(Us.now.pics.maxByOrNull { it.at }, Us.now.since) } }
    suspend fun fetch() { if (has(PicWidget::class.java) || has(DaysWidget::class.java)) runCatching { draw(Us.lastPic(), Us.sinceNow().orEmpty()) } }
    private fun has(k: Class<*>) = ids(k).isNotEmpty()
    private fun ids(k: Class<*>) = AppWidgetManager.getInstance(app).getAppWidgetIds(ComponentName(app, k))
    private fun open() = PendingIntent.getActivity(app, 2, Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    private suspend fun draw(p: Pic?, since: String) {
        val m = AppWidgetManager.getInstance(app)
        val b = p?.let { runCatching { Pics.big(it.id) ?: Pics.small(it) }.getOrNull() }
        ids(PicWidget::class.java).forEach { id ->
            val o = m.getAppWidgetOptions(id)
            val k = app.resources.displayMetrics.density
            val w = (o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 160).coerceAtLeast(80) * k).toInt()
            val h = (o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 160).coerceAtLeast(80) * k).toInt()
            val s = minOf(1f, 720f / maxOf(w, h))
            m.updateAppWidget(id, RemoteViews(app.packageName, R.layout.widget_pic).apply {
                setOnClickPendingIntent(R.id.all, open())
                if (b != null) setImageViewBitmap(R.id.pic, round(b, (w * s).toInt(), (h * s).toInt(), 26 * k * s))
                setViewVisibility(R.id.none, if (b == null) View.VISIBLE else View.GONE)
                setViewVisibility(R.id.text, if (p?.text.isNullOrEmpty()) View.GONE else View.VISIBLE)
                setTextViewText(R.id.text, p?.text.orEmpty())
            })
        }
        val n = between(since, today())
        ids(DaysWidget::class.java).forEach { id ->
            m.updateAppWidget(id, RemoteViews(app.packageName, R.layout.widget_days).apply {
                setOnClickPendingIntent(R.id.all, open())
                setImageViewBitmap(R.id.two, circles(Us.now.me?.color ?: Prefs.get("c1")?.toIntOrNull() ?: 0, Us.now.them?.color ?: Prefs.get("c2")?.toIntOrNull() ?: 5))
                setTextViewText(R.id.number, if (n == null || n < 0) "Us" else count(n))
                setTextViewText(R.id.text, if (n == null || n < 0) "Set your day in the app" else if (n == 1L) "day of us" else "days of us")
            })
        }
    }
    /** (Android 7 to 11 don't round a widget's corners themselves.) */
    private fun round(b: Bitmap, w: Int, h: Int, r: Float): Bitmap {
        val out = Bitmap.createBitmap(w.coerceAtLeast(1), h.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        val k = maxOf(w.toFloat() / b.width, h.toFloat() / b.height)
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        p.shader = BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { setLocalMatrix(Matrix().apply { setScale(k, k); postTranslate((w - b.width * k) / 2, (h - b.height * k) / 2) }) }
        Canvas(out).drawRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), r, r, p)
        return out
    }
    fun circles(a: Int, b: Int, size: Int = 220): Bitmap {
        val out = Bitmap.createBitmap(size, size * 62 / 100, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val r = out.height / 2f
        val one = Path().apply { addCircle(r, r, r, Path.Direction.CW) }
        val two = Path().apply { addCircle(size - r, r, r, Path.Direction.CW) }
        p.color = argb(a); c.drawPath(one, p)
        p.color = argb(b); c.drawPath(two, p)
        p.color = mixed(a, b); c.drawPath(Path().apply { op(one, two, Path.Op.INTERSECT) }, p)
        return out
    }
}
class PicWidget : AppWidgetProvider() {
    override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) { work.launch { Widgets.fetch() } }
    override fun onAppWidgetOptionsChanged(c: Context, m: AppWidgetManager, id: Int, o: android.os.Bundle) { work.launch { Widgets.fetch() } }
}
class DaysWidget : AppWidgetProvider() {
    override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) { work.launch { Widgets.fetch() } }
}
