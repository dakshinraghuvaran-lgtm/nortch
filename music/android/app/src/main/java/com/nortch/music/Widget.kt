package com.nortch.music

import android.app.PendingIntent
import android.app.WallpaperManager
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.os.SystemClock
import android.util.TypedValue
import android.view.KeyEvent
import android.view.View
import android.widget.RemoteViews
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.media3.session.MediaButtonReceiver
import com.nortch.app.lyrics.LLine
import com.nortch.music.cloud.Cloud
import com.nortch.music.cloud.Files
import com.nortch.music.cloud.Known
import com.nortch.music.cloud.Member
import com.nortch.music.cloud.Song
import com.nortch.music.cloud.both
import com.nortch.music.play.Deck
import com.nortch.music.ui.Love
import com.nortch.music.ui.colorsFor
import com.nortch.music.ui.melt
import com.nortch.music.ui.today
import com.nortch.music.words.FACES
import com.nortch.music.words.Lyrics
import com.nortch.music.words.dearly
import com.nortch.music.words.greeting
import java.util.Calendar
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

/** The song on the home screen, on glass: its name, the line that's sung, a hello, and the buttons. */
open class Widget : AppWidgetProvider() {
    override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) = update(true)
    override fun onAppWidgetOptionsChanged(c: Context, m: AppWidgetManager, id: Int, b: Bundle) = update(true)
    override fun onReceive(c: Context, i: Intent) {
        val what = i.action?.takeIf { it.startsWith(OURS) }?.removePrefix(OURS) ?: return super.onReceive(c, i)
        when (what) {
            // (With the app closed there's no list yet: play brings it back.)
            "next", "back" -> if (Deck.player.mediaItemCount == 0) runCatching { play().send() } else { Deck.connect(app); if (what == "next") Deck.next() else Deck.previous() }
            else -> {
                val wait = goAsync()
                work.launch(Dispatchers.Main) {
                    withTimeoutOrNull(8000) { Cloud.state.first { it.loaded } }
                    if (what == "like") (Deck.state.value.song ?: last()?.id)?.let { Cloud.like(it, it !in Cloud.now.liked); update() } else love()
                    // (A moment for it to be on its way.)
                    delay(1500)
                    runCatching { wait.finish() }
                }
            }
        }
    }

    companion object {
        internal const val OURS = "com.nortch.music.widget."
        /** One thing after the other, in order. */
        internal val lane = Dispatchers.Default.limitedParallelism(1)
        /** What's on each of them. (Only on [lane].) */
        private class Shown(val plan: Plan, val face: Face) { var side = 0; var text: String? = null }
        private val shown = HashMap<Int, Shown>()
        private var was = ""
        private var wasKeys = ""
        /** Words that are there for a moment instead of anything else. */
        internal var moment: Pair<String, String>? = null

        /* ---------------- how it looks ---------------- */

        /** art (the cover's own colors) | clear | wall | song | night | milk, or "#rrggbb". The pink ones are only for the two. */
        fun colors(c: Known) = listOfNotNull("art", "song", "clear", "wall".takeIf { Build.VERSION.SDK_INT >= 27 }, "night", "milk") + colorsFor(c).drop(1)
        fun color(c: Known) = Prefs.get("widget color")?.takeIf { it in colors(c) } ?: if (c.gift?.look == "pink") "#ff8fb1" else "art"
        fun thick() = Prefs.get("widget thick")?.toFloatOrNull() ?: 0.45f
        fun sings() = Prefs.get("widget words") != "no"
        fun set(k: String, v: String) { Prefs.put("widget $k", v); update(true) }

        /** The wallpaper's color, and whether it's a bright one. */
        fun wall(): Pair<Int, Boolean> = runCatching {
            if (Build.VERSION.SDK_INT < 27) null else WallpaperManager.getInstance(app).getWallpaperColors(WallpaperManager.FLAG_SYSTEM)?.let { w ->
                val c = w.primaryColor.toArgb()
                c to if (Build.VERSION.SDK_INT >= 31) w.colorHints and android.app.WallpaperColors.HINT_SUPPORTS_DARK_TEXT != 0 else ColorUtils.calculateLuminance(c) > 0.62
            }
        }.getOrNull() ?: (0xFF3A3446.toInt() to false)

        internal fun face(c: Known, s: Song?, cover: Bitmap?, color: String = color(c), thick: Float = thick(), on: Boolean = false): Face {
            val hex = color.takeIf { it.startsWith("#") }?.let { android.graphics.Color.parseColor(it) }
            val own = c.gift?.color?.let { runCatching { android.graphics.Color.parseColor(it) }.getOrNull() } ?: if (c.gift?.look == "pink") 0xFFFF8FB1.toInt() else 0xFFFF7A59.toInt()
            val (wall, light) = if (color == "clear" || color == "wall") wall() else 0 to false
            return Face(
                s?.title ?: "three4", s?.artist?.ifEmpty { null } ?: if (s == null) "Tap to open" else "", s?.ms ?: 0, cover,
                if (both(c)) own else hex ?: if ((color == "song" || color == "art") && s != null) s.color else own,
                when (color) { "clear" -> null; "wall" -> wall; "song", "art" -> s?.color ?: own; "night" -> 0xFF14121A.toInt(); "milk" -> 0xFFFFFFFF.toInt(); else -> hex },
                when (color) { "clear" -> 0.05f + 0.35f * thick; "night" -> 0.35f + 0.6f * thick; "milk" -> 0.4f + 0.55f * thick; else -> 0.25f + 0.7f * thick }, color == "milk" || color == "clear" && light,
                (if (on) FACES["dance"] else FACES[if (both(c)) "cute" else "hi"])!!.first, if (color == "milk" || color == "clear" && light) 0xFFE5484D.toInt() else own,
                if (color == "art" && cover != null) melt(cover).asAndroidBitmap() else null,
            )
        }
        /** When nothing is sung: a hello. (Hers are the ones somebody wrote for her.) */
        internal fun hello(c: Known): Pair<String, String> {
            val t = Calendar.getInstance()
            val g = greeting(c.me?.name?.substringBefore(' ').orEmpty(), t.get(Calendar.HOUR_OF_DAY), true, 0.0, c.gift?.nick.orEmpty(), c.gift?.hellos.orEmpty(), c.gift?.days.orEmpty(), today(), t.get(Calendar.DAY_OF_YEAR) * 5 + t.get(Calendar.HOUR_OF_DAY) / 5)
            return "${g.text} ${g.name}".trim() to (FACES[g.face]?.first ?: "")
        }

        /* ---------------- drawing it ---------------- */

        private fun ids(m: AppWidgetManager, k: Class<*>) = m.getAppWidgetIds(ComponentName(app, k)) ?: IntArray(0)
        private fun ids(m: AppWidgetManager) = ids(m, Widget::class.java) + ids(m, WordsWidget::class.java)
        /** How large the home screen shows it, in dp. */
        internal fun size(m: AppWidgetManager, id: Int): Pair<Int, Int> = m.getAppWidgetOptions(id).let { o ->
            val side = app.resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
            val w = o.getInt(if (side) AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH else AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
            val h = o.getInt(if (side) AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT else AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)
            (if (w > 0) w else 320) to (if (h > 0) h else 72)
        }
        /** How many pixels a dp has on it: as sharp as the screen, but never more than a home screen takes. */
        internal fun sharp(w: Int, h: Int): Float {
            val u = app.resources.displayMetrics.density
            val max = app.resources.displayMetrics.run { widthPixels.toLong() * heightPixels } * 0.9
            return u * min(1.0, Math.sqrt(max / (w * u * h * u).toDouble())).toFloat()
        }
        internal fun plan(c: Known, w: Int, h: Int, sung: Boolean = true, words: Boolean = false): Plan = sharp(w, h).let { u -> Plan((w * u).toInt().coerceAtLeast(60), (h * u).toInt().coerceAtLeast(40), u, sung, both(c), words) }

        /** Everything on it, for one size. */
        internal fun make(c: Known, x: Plan, f: Face, song: String?, on: Boolean, text: Pair<String, String>?, side: Int = 0): RemoteViews {
            val v = RemoteViews(app.packageName, R.layout.widget)
            // (The plan may be drawn a bit smaller than it's shown: padding counts in the screen's pixels.)
            val z = app.resources.displayMetrics.density / x.u
            fun box(id: Int, r: android.graphics.RectF) = v.setViewPadding(id, (r.left * z).toInt(), (r.top * z).toInt(), ((x.w - r.right) * z).toInt(), ((x.h - r.bottom) * z).toInt())
            v.setImageViewBitmap(R.id.plate, Plate.draw(x, f))
            v.setContentDescription(R.id.widget, "${f.title}, ${f.artist}")
            box(R.id.sung, x.line)
            val said = text ?: rest(c, x, f, on)
            val line = Plate.line(x, f.inks, said.first, said.second.takeIf { text != null }.orEmpty(), said.second.takeIf { text == null }.orEmpty(), text != null)
            v.setImageViewBitmap(if (side == 0) R.id.one else R.id.two, line)
            v.setContentDescription(R.id.flip, said.first)
            v.setDisplayedChild(R.id.flip, side)
            v.setViewVisibility(R.id.bars, if (x.bar == null || song == null) View.GONE else View.VISIBLE)
            v.setViewVisibility(R.id.times, if (x.bar == null || song == null) View.GONE else View.VISIBLE)
            x.bar?.let { b ->
                box(R.id.bars, b)
                v.setViewVisibility(R.id.bar, if (f.light) View.GONE else View.VISIBLE)
                v.setViewVisibility(R.id.bar_dark, if (f.light) View.VISIBLE else View.GONE)
                v.setViewPadding(R.id.times, (b.left * z).toInt(), (b.bottom * z + 5.5f * x.u * z).toInt(), 0, 0)
                v.setTextColor(R.id.time, f.inks.soft)
                v.setTextViewTextSize(R.id.time, TypedValue.COMPLEX_UNIT_PX, 11.5f * x.u * z)
            }
            box(R.id.keys, x.row)
            val cell = x.row.width() * z / x.keys.size
            for (i in KEYS.indices) {
                val k = x.keys.getOrNull(i)
                v.setViewVisibility(KEYS[i], if (k == null) View.GONE else View.VISIBLE)
                if (k == null) continue
                val big = (if (k == "play") x.drop * 1.06f else if (k == "love") x.drop * 0.84f else (if (x.kind == "page") 27 else if (x.kind == "words") 23 else 24) * x.u) * z
                val across = ((cell - big) / 2).toInt().coerceAtLeast(0)
                val up = ((x.row.height() * z - big) / 2).toInt().coerceAtLeast(0)
                v.setViewPadding(KEYS[i], across, up, across, up)
                v.setOnClickPendingIntent(KEYS[i], when (k) { "play" -> play(); "words" -> open(7, "lyrics"); else -> PendingIntent.getBroadcast(app, 20 + i, Intent(app, Widget::class.java).setAction(OURS + k), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE) })
            }
            keys(v, c, x, f, song, on)
            v.setOnClickPendingIntent(R.id.widget, open(5, if (song == null) "" else "song"))
            v.setOnClickPendingIntent(R.id.flip, open(if (text == null) 5 else 7, if (text != null) "lyrics" else if (song == null) "" else "song"))
            return v
        }
        private val KEYS = intArrayOf(R.id.k0, R.id.k1, R.id.k2, R.id.k3, R.id.k4)
        /** What changes while the song stays: play or pause, the heart, and how far it is. */
        private fun keys(v: RemoteViews, c: Known, x: Plan, f: Face, song: String?, on: Boolean) {
            x.keys.forEachIndexed { i, k ->
                val liked = song != null && song in c.liked
                v.setImageViewResource(KEYS[i], when (k) { "play" -> if (on) R.drawable.ic_pause else R.drawable.ic_play; "next" -> R.drawable.ic_next; "back" -> R.drawable.ic_before; "like" -> if (liked) R.drawable.ic_heart else R.drawable.ic_heart_off; "love" -> R.drawable.ic_heart; else -> R.drawable.ic_words })
                v.setInt(KEYS[i], "setColorFilter", if (k == "love") 0xFFFFFFFF.toInt() else if (k == "like" && liked) f.heart else f.inks.main)
                v.setContentDescription(KEYS[i], when (k) { "play" -> if (on) "Pause" else "Play"; "next" -> "Next"; "back" -> "Back"; "like" -> if (liked) "Unlike" else "Like"; "love" -> "Send a hug"; else -> "Lyrics" })
            }
            if (x.bar == null || song == null) return
            val at = Deck.at()
            progress(v, at, f.ms)
            v.setChronometer(R.id.time, SystemClock.elapsedRealtime() - at, null, on && Deck.pace == 1f)
        }
        private fun progress(v: RemoteViews, at: Long, ms: Long) { val n = if (ms > 0) (at * 1000 / ms).toInt().coerceIn(0, 1000) else 0; v.setProgressBar(R.id.bar, 1000, n, false); v.setProgressBar(R.id.bar_dark, 1000, n, false) }
        /** What's there when nothing is sung: the singer in one row, else a hello. */
        private fun rest(c: Known, x: Plan, f: Face, on: Boolean): Pair<String, String> = moment ?: if (x.slim && (on || !both(c)) && f.ms > 0) f.artist to (if (on) f.face else "") else hello(c)

        /** Whether this phone's home screen lets an app offer its widget (Android 8 and later). */
        fun canAsk() = Build.VERSION.SDK_INT >= 26 && AppWidgetManager.getInstance(app)?.isRequestPinAppWidgetSupported == true
        fun ask(k: Class<*> = Widget::class.java) { if (Build.VERSION.SDK_INT >= 26) AppWidgetManager.getInstance(app)?.requestPinAppWidget(ComponentName(app, k), null, null) }
        fun there() = Dancing.there() || runCatching { ids(AppWidgetManager.getInstance(app)).isNotEmpty() }.getOrDefault(false)

        /** Puts on the home screen what's new. [all]: also what should be there already. (On the screen's thread.) */
        fun update(all: Boolean = false) {
            val m = AppWidgetManager.getInstance(app) ?: return
            More.update(all)
            val ids = runCatching { ids(m) }.getOrDefault(IntArray(0))
            val words = runCatching { ids(m, WordsWidget::class.java) }.getOrDefault(IntArray(0))
            if (ids.isEmpty()) { was = ""; if (Dancing.there()) Singing.go() else Singing.stop(); return }
            val c = Cloud.now
            val d = Deck.state.value
            val s = d.song?.let { c.song[it] }?.also(::keep) ?: last()
            val now = Singing.now(s)
            val sizes = ids.associateWith { size(m, it) }
            val has = Singing.has(s)
            val key = "$sizes $has ${s?.id} ${s?.title} ${s?.artist} ${s?.cover} ${s?.color} ${color(c)} ${thick()} ${sings()} ${hello(c)} ${both(c)} ${c.gift?.color}"
            val at = Deck.at()
            val keys = "${d.on} ${s?.id in c.liked} ${if (d.on) (SystemClock.elapsedRealtime() - at) / 1500 else at / 1000} ${Deck.pace}"
            if (all || key != was) {
                was = key; wasKeys = keys
                work.launch(lane) {
                    val cover = picture(s)
                    // (It's still coming from the cloud: again when it's there.)
                    if (cover == null && s?.cover != null) work.launch { if (runCatching { Files.coverBitmap(s.cover) }.getOrNull() != null) main.post { if (was == key) update(true) } }
                    shown.keys.retainAll(sizes.keys)
                    for ((id, z) in sizes) runCatching {
                        val x = plan(c, z.first, z.second, has, id in words)
                        val f = face(c, s, cover, on = d.on)
                        val side = shown[id]?.side ?: 0
                        m.updateAppWidget(id, make(c, x, f, s?.id, d.on, now, side))
                        shown[id] = Shown(x, f).also { it.side = side; it.text = now?.first }
                    }.onFailure { android.util.Log.w("NortchMusic", it) }
                }
            } else if (keys != wasKeys) {
                wasKeys = keys
                work.launch(lane) {
                    for ((id, x) in shown) runCatching {
                        val v = RemoteViews(app.packageName, R.layout.widget)
                        keys(v, c, x.plan, x.face, s?.id, d.on)
                        m.partiallyUpdateAppWidget(id, v)
                    }
                }
            }
            Singing.go()
        }

        /** What a song looks like; the app's own picture when nothing was played yet. null: it's still coming. */
        internal suspend fun picture(s: Song?): Bitmap? = when {
            s == null -> android.graphics.BitmapFactory.decodeResource(app.resources, R.drawable.widget_hello)
            s.cover == null -> Lettered.picture(s)
            else -> withTimeoutOrNull(2500) { runCatching { Files.coverBitmap(s.cover) }.getOrNull() }
        }

        /** The next line slides in. null: nothing is sung. */
        internal fun sing(text: Pair<String, String>?) {
            val at = Deck.at()
            val on = Deck.state.value.on
            Dancing.sing(text)
            work.launch(lane) {
                val m = AppWidgetManager.getInstance(app) ?: return@launch
                for ((id, x) in shown) runCatching {
                    val v = RemoteViews(app.packageName, R.layout.widget)
                    if (x.plan.bar != null) progress(v, at, x.face.ms) else if (x.text == text?.first) return@runCatching
                    if (x.text != text?.first) {
                        val said = text ?: rest(Cloud.now, x.plan, x.face, on)
                        x.side = 1 - x.side
                        x.text = text?.first
                        v.setImageViewBitmap(if (x.side == 0) R.id.one else R.id.two, Plate.line(x.plan, x.face.inks, said.first, said.second.takeIf { text != null }.orEmpty(), said.second.takeIf { text == null }.orEmpty(), text != null))
                        v.setContentDescription(R.id.flip, said.first)
                        v.setDisplayedChild(R.id.flip, x.side)
                    }
                    m.partiallyUpdateAppWidget(id, v)
                }
            }
        }

        /* ---------------- its buttons ---------------- */

        /** The one of the two that isn't me. */
        internal fun other(c: Known): Member? = (c.gift?.from ?: c.gifts.keys.firstOrNull { !it.startsWith("@") }).let { id -> c.people.firstOrNull { it.id == id } }
        private fun love() {
            val c = Cloud.now
            val to = other(c) ?: return
            val name = (c.gifts[to.id]?.nick?.ifEmpty { null } ?: to.name).substringBefore(' ')
            moment = if (!Cloud.online.value) "No internettt, try again sooon" to FACES["offline"]!!.first
            else if (Love.hug(to)) dearly("sent", (0..9).random(), c.gift?.nick.orEmpty(), name) to FACES["hug"]!!.first
            else "$name is still hugginggg" to FACES["cute"]!!.first
            // (Instead of the line, for a moment.)
            val sings = there()
            if (sings) Singing.pause(4200)
            More.update()
            main.postDelayed({ moment = null; if (sings) Singing.go(); More.update() }, 4200)
        }
        internal fun open(code: Int, side: String): PendingIntent = PendingIntent.getActivity(app, code, Intent(app, AppActivity::class.java).putExtra("now", side.isNotEmpty()).putExtra("side", side), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        /** The same as a headset's button: it also starts the music with the app closed. (Only play works this way, Media3 drops the others.) */
        fun play(): PendingIntent = PendingIntent.getBroadcast(app, 5, Intent(Intent.ACTION_MEDIA_BUTTON).setComponent(ComponentName(app, MediaButtonReceiver::class.java)).putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

        /* ---------------- the last song, for when the phone was off ---------------- */

        private var kept: Song? = null
        private fun keep(s: Song) { if (s == kept) return; kept = s; Prefs.put("widget song", JSONObject().put("i", s.id).put("t", s.title).put("a", s.artist).put("c", s.cover).put("o", s.color).put("m", s.ms).toString()) }
        internal fun last(): Song? = kept ?: runCatching { JSONObject(Prefs.get("widget song")!!).run { Song(getString("i"), getString("t"), getString("a"), ms = getLong("m"), cover = optString("c").ifEmpty { null }, color = getInt("o")) } }.getOrNull()?.also { kept = it }
    }
}

/**
 * The line that's sung, on the home screen: only while music plays, the screen is on, and a widget is there.
 * (For the screen's thread.)
 */
internal object Singing {
    /** What the home screen needs to show a line. */
    private const val EARLY = 130L
    private var jobs: List<Job>? = null
    private var said: Pair<String?, String?>? = null
    private var until = 0L
    private val tick = Runnable { step() }
    private val screen = object : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) { if (i.action == Intent.ACTION_SCREEN_OFF) main.removeCallbacks(tick) else { said = null; go() } } }

    fun go() {
        if (jobs == null) {
            jobs = listOf(
                // (When they're found, the whole widget makes room for them.)
                work.launch(Dispatchers.Main) { Lyrics.state.collect { Widget.update() } },
                // (A like in the app, a name that was put right, or something special that came.)
                work.launch(Dispatchers.Main) { Cloud.state.map { c -> listOf(c.liked, c.gift, c.gifts.keys, c.me?.name, Deck.state.value.song?.let { c.song[it] }) }.distinctUntilChanged().collect { Widget.update() } },
            )
            ContextCompat.registerReceiver(app, screen, IntentFilter(Intent.ACTION_SCREEN_ON).apply { addAction(Intent.ACTION_SCREEN_OFF) }, ContextCompat.RECEIVER_NOT_EXPORTED)
        }
        main.removeCallbacks(tick)
        main.post(tick)
    }
    fun stop() {
        main.removeCallbacks(tick)
        jobs?.forEach { it.cancel() } ?: return
        jobs = null
        said = null
        runCatching { app.unregisterReceiver(screen) }
    }
    /** Something else is there for a moment. */
    fun pause(ms: Long) { until = SystemClock.elapsedRealtime() + ms; said = null; Widget.sing(null) }

    private fun lit() = app.getSystemService(PowerManager::class.java)?.isInteractive != false
    /** It has lines that come in time. (Lines nobody timed are only a guess: not here.) */
    fun has(s: Song?) = s != null && Widget.sings() && s.id == Deck.state.value.song && Lyrics.state.value.let { it.song == s.id && it.synced && !it.guess }
    /** The line of this moment, and what's under it; null: none. */
    fun now(s: Song?): Pair<String, String>? = if (!has(s) || !Deck.state.value.on || SystemClock.elapsedRealtime() < until) null else lineAt(Lyrics.state.value.lines, Deck.at() + EARLY)
    private fun step() {
        main.removeCallbacks(tick)
        val d = Deck.state.value
        val s = Cloud.now.song[d.song]
        if (d.on && s != null && Widget.sings() && lit()) Lyrics.show(s)
        val line = now(s)
        val new = s?.id to line?.first
        val long = d.on && lit()
        if (new != said || long) { said = new; Widget.sing(line) }
        if (!long || !Deck.playing()) return
        val at = Deck.at() + EARLY
        val next = Lyrics.state.value.takeIf { it.song == s?.id && it.synced }?.lines?.firstOrNull { it.t > at }?.t
        main.postDelayed(tick, min(5000.0, if (next == null) 5000.0 else max(40.0, (next - at) / Deck.pace.toDouble())).toLong())
    }
}

/** What's sung at [ms], and what's under it: the same in other letters, or the next line. Before the first line, and in a long break: a note. */
internal fun lineAt(lines: List<LLine>, ms: Long): Pair<String, String>? {
    if (lines.isEmpty()) return null
    val i = lines.indexOfLast { it.t <= ms }
    val next = lines.drop(i + 1).firstOrNull { it.text.isNotBlank() }
    if (i < 0 || lines[i].text.isBlank()) return "\u266a" to next?.text.orEmpty()
    val l = lines[i]
    return l.text to l.sub.ifEmpty { lines.getOrNull(i + 1)?.text.orEmpty() }
}
