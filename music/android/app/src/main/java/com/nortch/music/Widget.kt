package com.nortch.music

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.KeyEvent
import android.view.View
import android.widget.RemoteViews
import androidx.core.content.res.ResourcesCompat
import androidx.media3.session.MediaButtonReceiver
import com.nortch.music.cloud.Cloud
import com.nortch.music.cloud.Files
import com.nortch.music.play.Deck
import com.nortch.music.words.FACES
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** The song on the home screen, with a small hello. */
class Widget : AppWidgetProvider() {
    override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) = update()
    override fun onReceive(c: Context, i: Intent) {
        if (i.action != NEXT) return super.onReceive(c, i)
        // (With the app closed there's no list yet: play brings it back.)
        if (Deck.player.mediaItemCount == 0) runCatching { play().send() } else { Deck.connect(app); Deck.next() }
    }

    companion object {
        private const val NEXT = "com.nortch.music.NEXT"
        private var was = ""
        /** Whether this phone's home screen lets an app offer its widget (Android 8 and later). */
        fun canAsk() = android.os.Build.VERSION.SDK_INT >= 26 && AppWidgetManager.getInstance(app)?.isRequestPinAppWidgetSupported == true
        fun ask() { if (android.os.Build.VERSION.SDK_INT >= 26) AppWidgetManager.getInstance(app)?.requestPinAppWidget(ComponentName(app, Widget::class.java), null, null) }
        fun update() {
            val m = AppWidgetManager.getInstance(app) ?: return
            val me = ComponentName(app, Widget::class.java)
            val n = m.getAppWidgetIds(me).size
            if (n == 0) { was = ""; return }
            val c = Cloud.now
            val d = Deck.state.value
            val s = c.song[d.song]
            val who = c.gift?.nick?.ifEmpty { null } ?: c.me?.name?.substringBefore(' ').orEmpty()
            val hue = c.gift?.color?.let { runCatching { android.graphics.Color.parseColor(it) }.getOrNull() } ?: if (c.gift?.look == "pink") 0xFFFF8FB1.toInt() else 0xFFFF7A59.toInt()
            val key = "$n ${s?.id} ${s?.cover} ${d.on} $who $hue"
            if (key == was) return
            was = key
            work.launch(Dispatchers.IO) {
                val v = RemoteViews(app.packageName, R.layout.widget)
                v.setImageViewBitmap(R.id.hello, hello("Hi $who ", (if (d.on) FACES["dance"] else FACES["hi"])!!.first, hue))
                v.setContentDescription(R.id.hello, "Hi $who")
                v.setTextViewText(R.id.title, s?.title ?: "Toggle")
                v.setTextViewText(R.id.artist, s?.artist ?: "Tap to open")
                val pic = s?.cover?.let { runCatching { Files.coverBitmap(it) }.getOrNull() }
                if (pic != null) v.setImageViewBitmap(R.id.cover, round(pic)) else v.setImageViewResource(R.id.cover, R.drawable.ic_widget_blank)
                v.setImageViewResource(R.id.play, if (d.on) R.drawable.ic_pause else R.drawable.ic_play)
                v.setContentDescription(R.id.play, if (d.on) "Pause" else "Play")
                v.setViewVisibility(R.id.next, if (s == null) View.GONE else View.VISIBLE)
                v.setOnClickPendingIntent(R.id.play, play())
                v.setOnClickPendingIntent(R.id.next, PendingIntent.getBroadcast(app, 6, Intent(app, Widget::class.java).setAction(NEXT), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
                v.setOnClickPendingIntent(R.id.widget, PendingIntent.getActivity(app, 5, Intent(app, MainActivity::class.java).putExtra("now", s != null), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
                runCatching { m.updateAppWidget(me, v) }
            }
        }
        /** The same as a headset's button: it also starts the music with the app closed. (Only play works this way, Media3 drops the others.) */
        fun play(): PendingIntent = PendingIntent.getBroadcast(app, 5, Intent(Intent.ACTION_MEDIA_BUTTON).setComponent(ComponentName(app, MediaButtonReceiver::class.java)).putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

        /** (Widgets can't use the app's fonts, so the hello is a picture.) */
        private fun hello(text: String, face: String, hue: Int): Bitmap {
            val u = app.resources.displayMetrics.density
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 17 * u; color = 0xFFF3F0EA.toInt(); typeface = ResourcesCompat.getFont(app, R.font.bricolage_700) }
            val f = Paint(p).apply { typeface = ResourcesCompat.getFont(app, R.font.faces); color = hue }
            val w = p.measureText(text)
            return Bitmap.createBitmap((w + f.measureText(face) + 2 * u).toInt().coerceAtLeast(1), (26 * u).toInt(), Bitmap.Config.ARGB_8888).also { b -> Canvas(b).run { drawText(text, 0f, 19 * u, p); drawText(face, w, 19 * u, f) } }
        }
        private fun round(b: Bitmap): Bitmap {
            val out = Bitmap.createBitmap(240, 240, Bitmap.Config.ARGB_8888)
            Canvas(out).run { clipPath(Path().apply { addRoundRect(0f, 0f, 240f, 240f, 44f, 44f, Path.Direction.CW) }); drawBitmap(b, null, android.graphics.Rect(0, 0, 240, 240), Paint(Paint.FILTER_BITMAP_FLAG)) }
            return out
        }
    }
}
