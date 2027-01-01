package com.nortch.music

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import com.nortch.music.cloud.Cloud
import com.nortch.music.cloud.Files
import com.nortch.music.play.Deck
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        app = this
        // (The phone's own songs first: they're in the list the moment the cloud's are.)
        Files.start(this)
        com.nortch.music.cloud.Phone.start()
        com.nortch.music.cloud.Bell.start()
        Cloud.start(this)
        Deck.start(this)
        com.nortch.music.ui.Here.follow(work)
    }
}

lateinit var app: App
    private set

/** Work that goes on whatever screen is open. */
val work = CoroutineScope(SupervisorJob() + Dispatchers.Default + CoroutineExceptionHandler { _, e -> android.util.Log.w("NortchMusic", e) })
val main = Handler(Looper.getMainLooper())

/** Settings of this phone. */
object Prefs {
    private val box: SharedPreferences by lazy { app.getSharedPreferences("music", Context.MODE_PRIVATE) }
    /** Lyrics letters: auto | latin | native | both. */
    val letters by lazy { MutableStateFlow(box.getString("letters", "auto")!!) }
    /** Make big files smaller before they're sent. */
    val shrink by lazy { MutableStateFlow(box.getBoolean("shrink2", false)) }
    /** Every song as loud as the others. */
    val level by lazy { MutableStateFlow(box.getBoolean("level", true)) }
    val eq by lazy { MutableStateFlow(box.getString("eq", "flat")!!) }
    /** How songs sound: none | slow | fast | round | sing. */
    val mood by lazy { MutableStateFlow(box.getString("mood", "none")!!) }
    val speed by lazy { MutableStateFlow(box.getFloat("speed", 1f)) }
    /** Seconds two songs run into each other. */
    val fade by lazy { MutableStateFlow(box.getInt("fade", 0)) }
    /** When a list is over, songs like it go on. */
    val endless by lazy { MutableStateFlow(box.getBoolean("endless", true)) }
    /** The app's color: "" (its own, or the one picked for you), "song", or "#rrggbb". */
    val accent by lazy { MutableStateFlow(box.getString("accent", "")!!) }
    /** The app's look: "" (the one picked for you, else the dark one) or a [Theme]'s id. */
    val theme by lazy { MutableStateFlow(box.getString("theme", "")!!) }
    val black by lazy { MutableStateFlow(box.getBoolean("black", false)) }
    /** Minutes of music a day. */
    val goal by lazy { MutableStateFlow(box.getInt("goal", 30)) }
    /** Liquid glass: blurs and bends what's behind. */
    val glass by lazy { MutableStateFlow(box.getBoolean("glass2", !small)) }
    /** The big player: full (the cover melts into its colors) | frame | record | heart; "": not picked yet. */
    val look by lazy { MutableStateFlow(box.getString("look", "")!!) }
    /** What the face on her first page wears. */
    val wears by lazy { MutableStateFlow(box.getString("wears", "bow")!!) }
    /** The figure that dances beside the songs. */
    val dancer by lazy { MutableStateFlow(box.getBoolean("dancer", true)) }
    fun dancer(v: Boolean) { dancer.value = v; box.edit().putBoolean("dancer", v).apply() }
    /** How it dances to a song, where somebody told it: song → love | fire | party | calm | sad. */
    val vibes by lazy { MutableStateFlow(box.getString("vibes", "")!!.split('\n').mapNotNull { l -> l.split('\t').takeIf { it.size == 2 }?.let { it[0] to it[1] } }.toMap()) }
    fun vibe(song: String, v: String) { vibes.value = if (v.isEmpty()) vibes.value - song else vibes.value + (song to v); put("vibes", vibes.value.entries.joinToString("\n") { "${it.key}\t${it.value}" }) }
    /** The player's colors drift while a song plays. */
    val drift by lazy { MutableStateFlow(box.getBoolean("drift", !small)) }
    /** A phone with little memory: no blurring. */
    val small by lazy { app.getSystemService(android.app.ActivityManager::class.java).isLowRamDevice }
    /** Downloads wait for Wi-Fi. */
    val wifi by lazy { MutableStateFlow(box.getBoolean("wifi", false)) }
    /** Every song of the cloud is downloaded by itself. */
    val all by lazy { MutableStateFlow(box.getBoolean("all", false)) }
    fun all(v: Boolean) { all.value = v; box.edit().putBoolean("all", v).apply() }
    /** New songs on this phone go to everyone by themselves: off | wanted (a playlist or a friend waits for them) | all. */
    val auto by lazy { MutableStateFlow(box.getString("auto", "wanted")!!) }
    fun auto(v: String) { auto.value = v; put("auto", v); if (v == "all") put("auto since", "${System.currentTimeMillis()}"); com.nortch.music.cloud.Upload.bySelf() }
    /** The color of the app's picture: pink | blue. */
    val icon by lazy { MutableStateFlow(box.getString("icon", "pink")!!) }
    fun icon(v: String) { icon.value = v; put("icon", v) }
    /** How soon messages are told: now | often | off; "": the way that fits who's here (see [com.nortch.music.cloud.Bell]). */
    val bell by lazy { MutableStateFlow(box.getString("bell", "")!!) }
    fun bell(v: String) { bell.value = v; put("bell", v); com.nortch.music.cloud.Bell.ready() }
    /** The songs that are on this phone show, too. */
    val phone by lazy { MutableStateFlow(box.getBoolean("phone", true)) }
    val device by lazy { MutableStateFlow(box.getString("device", null) ?: android.os.Build.MODEL.orEmpty().ifEmpty { "Phone" }) }
    val sort by lazy { MutableStateFlow(box.getString("sort", "new")!!) }

    fun letters(v: String) { letters.value = v; put("letters", v) }
    fun shrink(v: Boolean) { shrink.value = v; box.edit().putBoolean("shrink2", v).apply() }
    fun wifi(v: Boolean) { wifi.value = v; box.edit().putBoolean("wifi", v).apply() }
    fun level(v: Boolean) { level.value = v; box.edit().putBoolean("level", v).apply(); Deck.sound() }
    fun eq(v: String) { eq.value = v; put("eq", v); Deck.sound() }
    fun mood(v: String) { mood.value = v; put("mood", v); Deck.sound(); Deck.told() }
    fun speed(v: Float) { speed.value = v; box.edit().putFloat("speed", v).apply(); Deck.sound(); Deck.told() }
    fun fade(v: Int) { fade.value = v; box.edit().putInt("fade", v).apply() }
    fun endless(v: Boolean) { endless.value = v; box.edit().putBoolean("endless", v).apply() }
    fun accent(v: String) { accent.value = v; put("accent", v) }
    fun theme(v: String) { theme.value = v; put("theme", v) }
    fun black(v: Boolean) { black.value = v; box.edit().putBoolean("black", v).apply() }
    fun goal(v: Int) { goal.value = v; box.edit().putInt("goal", v).apply() }
    fun glass(v: Boolean) { glass.value = v; box.edit().putBoolean("glass2", v).apply() }
    fun look(v: String) { look.value = v; put("look", v) }
    fun wears(v: String) { wears.value = v; put("wears", v) }
    fun drift(v: Boolean) { drift.value = v; box.edit().putBoolean("drift", v).apply() }
    fun phone(v: Boolean) { phone.value = v; box.edit().putBoolean("phone", v).apply(); com.nortch.music.cloud.Phone.run { if (v) look(0, true) else off() } }
    fun device(v: String) { device.value = v; put("device", v) }
    fun sort(v: String) { sort.value = v; put("sort", v) }
    fun put(k: String, v: String?) = box.edit().putString(k, v).apply()
    fun get(k: String): String? = box.getString(k, null)
}

/** How long the app wasn't opened (days), and how many times it was: for the greeting. */
object Seen {
    var away = 0.0
        private set
    var n = 0
        private set
    fun open() {
        val t = System.currentTimeMillis()
        val (at, times) = Prefs.get("seen")?.split("|")?.let { it[0].toLong() to it[1].toInt() } ?: (0L to 0)
        away = if (at > 0) (t - at) / 86_400_000.0 else 0.0
        n = times
        Prefs.put("seen", "$t|${times + 1}")
    }
    /** (Still here: called when the app is left.) */
    fun left() = Prefs.put("seen", "${System.currentTimeMillis()}|${n + 1}")
}

/**
 * Android turns an app from outside the store into the phone's own code only bit by bit, at night, on
 * the charger. Until then it runs slower than it could. So every new version asks for it once, when the
 * app is left. (Newer Androids don't let an app ask, and do it on their own.)
 */
object Quick {
    private const val KEY = "quick"
    private var from = 0L
    fun here() { from = android.os.SystemClock.uptimeMillis() }
    fun left() {
        val me = "${BuildConfig.VERSION_CODE}|${android.os.Build.VERSION.SDK_INT}"
        if (android.os.Build.VERSION.SDK_INT > 33 || from == 0L || android.os.SystemClock.uptimeMillis() - from < 15_000 || Prefs.get(KEY) == me) return
        Prefs.put(KEY, me)
        work.launch(Dispatchers.IO) {
            delay(3000)
            runCatching { ProcessBuilder("cmd", "package", "compile", "-m", "speed", "-f", app.packageName).redirectErrorStream(true).start().let { p -> val said = p.inputStream.bufferedReader().readText(); p.waitFor(); android.util.Log.i("NortchMusic", "made quick: ${said.take(200).trim()}") } }
        }
    }
}

/** The short messages at the bottom. */
val toasts = MutableStateFlow<Pair<String, Long>?>(null)
fun say(text: String) { toasts.value = text to System.nanoTime() }
