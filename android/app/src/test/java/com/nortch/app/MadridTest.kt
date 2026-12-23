package com.nortch.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.nortch.app.madrid.KitIcons
import com.nortch.app.madrid.MadridArt
import com.nortch.app.ui.settings.madridPage
import org.junit.Rule
import org.junit.Test

/** The Real Madrid design, drawn to look at: its cards, its icons, and the island wearing it. */
class MadridTest {
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5.copy(softButtons = false), theme = "android:Theme.Material.NoActionBar", maxPercentDifference = 100.0)

    @Composable
    private fun Draw(f: (Canvas, Float, Float) -> Unit) = Canvas(Modifier.fillMaxSize()) { drawIntoCanvas { f(it.nativeCanvas, size.width, size.height) } }

    @Test
    fun cards() = paparazzi.snapshot {
        Draw { c, w, h ->
            c.drawColor(0xFF262626.toInt())
            val art = MadridArt(paparazzi.context)
            val g = w * 0.03f
            val s = (w - g * 3) / 2
            val m = s * 0.94f
            val rad = s * 0.13f
            fun small(col: Int, y: Float, kind: String, o: Map<String, String>) = art.widget(c, RectF(g + col * (s + g), y, g + col * (s + g) + s, y + m), rad, kind, o)
            fun wide(y: Float, kind: String, o: Map<String, String>) = art.widget(c, RectF(g, y, w - g, y + m), rad, kind, o, "20:27", "Saturday, 15 August")
            var y = g
            wide(y, "m_clock", emptyMap()); y += m + g
            small(0, y, "m_jersey", mapOf("name" to "Cris", "number" to "7")); small(1, y, "m_medal", emptyMap()); y += m + g
            wide(y, "m_trophies", emptyMap()); y += m + g
            wide(y, "m_stadium", emptyMap()); y += m + g
            small(0, y, "m_hala", emptyMap()); small(1, y, "m_checks", emptyMap())
        }
    }

    @Test
    fun cardsOther() = paparazzi.snapshot {
        Draw { c, w, h ->
            c.drawColor(0xFF3A3A3A.toInt())
            val art = MadridArt(paparazzi.context)
            val g = w * 0.03f
            val s = (w - g * 3) / 2
            val m = s * 0.94f
            val rad = s * 0.13f
            fun small(col: Int, y: Float, kind: String, o: Map<String, String>) = art.widget(c, RectF(g + col * (s + g), y, g + col * (s + g) + s, y + m), rad, kind, o, "9:41", "Tue 22 Dec")
            fun wide(y: Float, kind: String, o: Map<String, String>) = art.widget(c, RectF(g, y, w - g, y + m), rad, kind, o, "9:41", "Tuesday, 22 December")
            val away = mapOf("kit" to "away")
            val gold = mapOf("kit" to "gold")
            var y = g
            small(0, y, "m_clock", away); small(1, y, "m_badge", gold); y += m + g
            wide(y, "m_trophies", gold); y += m + g
            small(0, y, "m_jersey", away + mapOf("name" to "Fernandez Lopez", "number" to "10")); small(1, y, "m_checks", gold); y += m + g
            wide(y, "m_stadium", away); y += m + g
            small(0, y, "m_name", emptyMap()); small(1, y, "m_medal", gold)
        }
    }

    /** Icons as apps bring them: plain plates, bare shapes, layers — made up here, in shapes like real ones. */
    private fun made(kind: Int): Drawable {
        val n = 192
        val b = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val r = RectF(4f, 4f, n - 4f, n - 4f)
        fun plate(color: Int) { p.color = color; c.drawRoundRect(r, 40f, 40f, p) }
        when (kind) {
            0 -> { plate(0xFF25D366.toInt()); p.color = -1; c.drawCircle(96f, 96f, 56f, p); p.color = 0xFF25D366.toInt(); c.drawCircle(96f, 96f, 42f, p); p.color = -1; c.drawRect(80f, 70f, 112f, 122f, p) }
            1 -> { plate(-1); listOf(0xFFEA4335, 0xFFFBBC05, 0xFF34A853, 0xFF4285F4).forEachIndexed { k, col -> p.color = col.toInt(); c.drawArc(RectF(40f, 40f, 152f, 152f), k * 90f, 90f, true, p) } }
            2 -> { p.shader = android.graphics.LinearGradient(0f, 0f, 0f, n.toFloat(), 0xFF7B2FF7.toInt(), 0xFFFF7A3D.toInt(), android.graphics.Shader.TileMode.CLAMP); c.drawRoundRect(r, 40f, 40f, p); p.shader = null; p.color = -1; p.style = Paint.Style.STROKE; p.strokeWidth = 12f; c.drawRoundRect(RectF(46f, 46f, 146f, 146f), 30f, 30f, p); c.drawCircle(96f, 96f, 24f, p) }
            3 -> { p.color = 0xFFFF0000.toInt(); c.drawRoundRect(RectF(6f, 40f, 186f, 152f), 34f, 34f, p); p.color = -1; c.drawPath(android.graphics.Path().apply { moveTo(78f, 70f); lineTo(126f, 96f); lineTo(78f, 122f); close() }, p) }
            else -> { val rnd = java.util.Random(3); for (k in 0 until 220) { p.color = 0xFF000000.toInt() or rnd.nextInt(0xFFFFFF); c.drawCircle(rnd.nextFloat() * n, rnd.nextFloat() * n, 26f, p) } }
        }
        return BitmapDrawable(paparazzi.resources, b)
    }

    @Test
    fun icons() = paparazzi.snapshot {
        Draw { c, w, h ->
            c.drawColor(0xFF262626.toInt())
            val phone = listOf("com.android.dialer", "com.android.mms", "com.android.camera", "com.android.settings", "com.android.deskclock", "com.android.calendar", "com.android.calculator2", "com.miui.gallery", "com.mi.android.globalFileexplorer", "com.android.contacts", "com.android.email", "com.miui.notes")
            // Real icons to look at, if a folder of them is given (never kept in the project).
            val real = System.getenv("NORTCH_ICONS")?.let { java.io.File(it).listFiles()?.sorted() }.orEmpty().map { it.name to BitmapDrawable(paparazzi.resources, it.inputStream().use { s -> android.graphics.BitmapFactory.decodeStream(s) }) }
            val all = phone.map { it to made(0) } + (0..4).map { "made.$it" to made(it) } + real
            val cols = 6
            val cell = w / cols
            val s = (cell * 0.84f).toInt()
            all.forEachIndexed { i, (pkg, d) ->
                val theme = if (i == 3) "kitblack" else if (i == 4) "kitgold" else "kit"
                c.drawBitmap(KitIcons.render(pkg, "Main", d, s, "rounded", theme), (i % cols) * cell + cell * 0.08f, (i / cols) * cell + cell * 0.1f, null)
            }
        }
    }

    /* ---------------- the screens ---------------- */

    private val known = listOf(
        "com.android.dialer" to "Phone", "com.android.mms" to "Messages", "whatsapp" to "WhatsApp", "instagram" to "Instagram", "com.android.camera" to "Camera",
        "spotify" to "Spotify", "youtube" to "YouTube", "chrome" to "Chrome", "gmail" to "Gmail", "google_maps" to "Maps", "com.miui.gallery" to "Gallery", "com.android.settings" to "Settings",
        "google_drive_old" to "Drive", "telegram" to "Telegram", "com.android.deskclock" to "Clock", "com.android.calendar" to "Calendar", "google_play" to "Play Store", "snapchat" to "Snapchat",
        "com.android.calculator2" to "Calculator", "netflix" to "Netflix", "com.android.contacts" to "Contacts", "discord" to "Discord", "com.miui.notes" to "Notes", "amazon" to "Amazon",
    )

    private fun ready(kit: String = "home", f: () -> Unit) {
        com.nortch.app.data.Prefs.init(paparazzi.context)
        val apps = known.map { (p, n) -> com.nortch.app.data.AppInfo("$p/Main", n, p, "Main") }
        val dir = System.getenv("NORTCH_ICONS")
        com.nortch.app.data.Apps.preview(apps) { a, size ->
            val real = dir?.let { java.io.File(it, a.pkg + ".png") }?.takeIf { it.exists() }
            if (real != null) real.inputStream().use { android.graphics.BitmapFactory.decodeStream(it) }
            else (made(apps.indexOf(a) % 4) as BitmapDrawable).bitmap
        }
        com.nortch.app.data.Apps.clearAllIcons()
        com.nortch.app.madrid.MadridLook.weave.value = com.nortch.app.madrid.MadridLook.drawWeave(paparazzi.context)
        val old = com.nortch.app.data.Prefs.now
        com.nortch.app.data.Prefs.update {
            it.copy(onboarded = true, clock24 = true, club = "realmadrid", kit = kit, shirtName = "Cris", shirtNumber = "7", island = it.island.copy(apps = apps.drop(2).take(8).map { a -> a.key }))
        }
        try {
            f()
        } finally {
            com.nortch.app.data.Prefs.update { old }
        }
    }

    private val registry = object : androidx.activity.result.ActivityResultRegistryOwner {
        override val activityResultRegistry = object : androidx.activity.result.ActivityResultRegistry() {
            override fun <I, O> onLaunch(requestCode: Int, contract: androidx.activity.result.contract.ActivityResultContract<I, O>, input: I, options: androidx.core.app.ActivityOptionsCompat?) {}
        }
    }

    private fun shot(content: @Composable () -> Unit) = paparazzi.snapshot { Host(content) }

    @Composable
    private fun Host(content: @Composable () -> Unit) = androidx.compose.runtime.CompositionLocalProvider(
        androidx.activity.compose.LocalActivityResultRegistryOwner provides registry, androidx.compose.ui.platform.LocalInspectionMode provides true,
    ) { com.nortch.app.ui.theme.NortchTheme { content() } }

    /** An app behind the island: a plain page, light at the top. */
    @Composable
    private fun Over(content: @Composable () -> Unit) = androidx.compose.foundation.layout.Box(Modifier.fillMaxSize()) {
        Draw { c, w, h -> c.drawRect(0f, 0f, w, h, Paint().apply { shader = android.graphics.LinearGradient(0f, 0f, 0f, h, 0xFFB9C4D6.toInt(), 0xFF45506A.toInt(), android.graphics.Shader.TileMode.CLAMP) }) }
        content()
    }

    private val cam = com.nortch.app.island.Camera(540, 36, 84, 72, 1080)

    /** The island on its [tab] in a [kit], over something, with everything it shows filled in. */
    private fun island(tab: String?, kit: String = "home", glass: Boolean = false, set: () -> Unit = {}) = ready(kit) {
        val events = com.nortch.app.island.IslandEvents
        com.nortch.app.data.Prefs.update { it.copy(island = it.island.copy(realGlass = glass, outline = true)) }
        val now = System.currentTimeMillis()
        com.nortch.app.island.Recents.pkgs.value = known.drop(5).take(6).map { it.first }
        com.nortch.app.island.Clips.items.value = listOf(com.nortch.app.island.Clip("Match on Saturday at 8:30 pm", now - 120_000), com.nortch.app.island.Clip("https://example.com/tickets", now - 7_200_000))
        com.nortch.app.media.NotifHistory.preview(
            listOf(
                Triple("whatsapp", "Mia", "Are you watching tonight?"), Triple("whatsapp", "Team chat", "Leo: kick-off is at half eight, bring snacks"), Triple("gmail", "Your tickets", "Block 104, row 12: two seats"),
                Triple("instagram", "sam.k", "liked your photo"), Triple("youtube", "Highlights", "All five goals, in four minutes"),
            ).mapIndexed { k, (p, t, x) -> com.nortch.app.media.NotifEntry(100L - k, "$p|$t", p, t, x, now - k * 1_500_000L) },
        )
        set()
        if (tab != null) events.open(tab)
        try {
            shot { Over { com.nortch.app.island.IslandUi(false, cam, 80) { } } }
        } finally {
            events.close()
            events.moment.value = null
            com.nortch.app.island.Recents.pkgs.value = emptyList()
            com.nortch.app.island.Clips.items.value = emptyList()
        }
    }

    @Test fun white() = island("club")
    @Test fun whiteTurned() = try {
        com.nortch.app.island.turnedPreview = true
        island("club")
    } finally {
        com.nortch.app.island.turnedPreview = false
    }
    @Test fun whiteApps() = island("apps")
    @Test fun whiteControls() = island("controls")
    @Test fun whiteAlerts() = island("alerts")
    @Test fun whiteClips() = island("clips")
    @Test fun whiteSearch() = island("search") { com.nortch.app.island.searchPreview = "12*8" }
    @Test fun whiteGlass() = island("alerts", glass = true)
    @Test fun black() = island("club", "away")
    @Test fun blackApps() = island("apps", "away")
    @Test fun blackControls() = island("controls", "away")
    @Test fun blackAlerts() = island("alerts", "away")
    @Test fun gold() = island("club", "gold")
    @Test fun goldApps() = island("apps", "gold")
    @Test fun goldControls() = island("controls", "gold")
    @Test fun goldAlerts() = island("alerts", "gold")
    private fun levels(f: () -> Unit) {
        com.nortch.app.island.SystemControls.preview = mapOf(-1 to 0.62f, 3 to 0.7f, 2 to 0.45f, 5 to 0.3f, 4 to 0.12f)
        com.nortch.app.island.SystemControls.previewRinger = 2
        try {
            f()
        } finally {
            com.nortch.app.island.SystemControls.preview = null
            com.nortch.app.island.SystemControls.previewRinger = null
        }
    }

    private fun song(kit: String) = try {
        island("music", kit) {
            com.nortch.app.media.MediaHub.preview(com.nortch.app.media.NowPlaying("City Lights", "The Band", "Midnight", 245_000, 64_000, android.os.SystemClock.elapsedRealtime(), 1f, false, "spotify", false, null, 0xFFFF5C8A.toInt()))
        }
    } finally {
        com.nortch.app.media.MediaHub.preview(null)
    }

    private fun notes(kit: String) = try {
        island("notes", kit) {
            val now = System.currentTimeMillis()
            com.nortch.app.island.Notes.preview(
                listOf(
                    com.nortch.app.island.Note("a", "Seats: block 104, row 12", now - 3 * 3600_000, pinned = true),
                    com.nortch.app.island.Note("b", "Book the train", now - 60_000, task = true, remindAt = now + 40 * 60_000),
                    com.nortch.app.island.Note("c", "Buy a scarf", now - 5 * 3600_000, task = true, done = true),
                ),
            )
        }
    } finally {
        com.nortch.app.island.Notes.preview(emptyList())
    }

    private fun reply(kit: String) = try {
        island("alerts", kit) { com.nortch.app.island.IslandEvents.replyTo.value = 100 }
    } finally {
        com.nortch.app.island.IslandEvents.replyTo.value = 0
    }

    @Test fun whiteLevels() = levels { island("controls") }
    @Test fun blackLevels() = levels { island("controls", "away") }
    @Test fun goldLevels() = levels { island("controls", "gold") }
    @Test fun whiteMusic() = song("home")
    @Test fun goldMusic() = song("gold")
    @Test fun whiteNotes() = notes("home")
    @Test fun blackNotes() = notes("away")
    @Test fun whiteReply() = reply("home")
    @Test fun goldReply() = reply("gold")
    @Test fun whiteShelf() = island("shelf")
    @Test fun message() = try {
        island(null) { com.nortch.app.media.Notifs.alert.value = com.nortch.app.media.Alert("a", "whatsapp", "Mia", "Are you watching tonight?", null, System.currentTimeMillis(), "a") }
    } finally {
        com.nortch.app.media.Notifs.alert.value = null
    }
    @Test fun hello() = island(null) { com.nortch.app.island.IslandEvents.show(com.nortch.app.island.Moment.Hello()) }
    @Test fun idle() = island(null) { com.nortch.app.data.Prefs.update { it.copy(island = it.island.copy(idlePill = true)) } }

    /** The Real Madrid page in Settings, from its [from]th part. */
    private fun page(from: Int) = ready {
        shot {
            androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxSize(), state = androidx.compose.foundation.lazy.rememberLazyListState(from)) { madridPage() }
        }
    }

    @Test fun pageKits() = page(0)
    @Test fun pageShirt() = page(2)

    /** With a badge of your own, as cut out from a plain picture. */
    @Test
    fun ownBadge() = paparazzi.snapshot {
        val n = 400
        val b = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        Canvas(b).apply {
            drawColor(-1)
            p.color = 0xFF1B4FA0.toInt(); drawCircle(200f, 200f, 170f, p)
            p.color = -1; drawCircle(200f, 200f, 120f, p)
            p.color = 0xFFE0A020.toInt(); drawRect(150f, 150f, 250f, 250f, p)
        }
        val clean = com.nortch.app.madrid.Pictures.cutOut(b)!!
        Draw { c, w, h ->
            val art = MadridArt(paparazzi.context, clean)
            c.drawColor(0xFF262626.toInt())
            val m = w * 0.42f
            art.widget(c, RectF(w * 0.05f, m, w * 0.95f, m * 2), m * 0.13f, "m_stadium", emptyMap())
            art.widget(c, RectF(w * 0.05f, m * 2.1f, w * 0.48f, m * 3.1f), m * 0.13f, "m_badge", mapOf("kit" to "away"))
            art.widget(c, RectF(w * 0.52f, m * 2.1f, w * 0.95f, m * 3.1f), m * 0.13f, "m_checks", emptyMap())
        }
    }
}
