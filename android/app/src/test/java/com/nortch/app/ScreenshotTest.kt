package com.nortch.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.nortch.app.data.AppInfo
import com.nortch.app.data.Apps
import com.nortch.app.data.Prefs
import com.nortch.app.data.WidgetItem
import com.nortch.app.island.IslandEvents
import com.nortch.app.island.IslandUi
import com.nortch.app.island.Moment
import com.nortch.app.lyrics.LLine
import com.nortch.app.lyrics.Lyrics
import com.nortch.app.lyrics.LyricsDoc
import com.nortch.app.lyrics.Variant
import com.nortch.app.media.MediaHub
import com.nortch.app.media.NowPlaying
import com.nortch.app.ui.home.DockStudio
import com.nortch.app.ui.home.HomeScreen
import com.nortch.app.ui.home.HomeState
import com.nortch.app.ui.player.PlayerScreen
import com.nortch.app.ui.search.SearchScreen
import com.nortch.app.ui.settings.SettingsScreen
import com.nortch.app.ui.theme.NortchTheme
import kotlinx.coroutines.flow.emptyFlow
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** Renders Nortch's screens to PNGs (app/src/test/snapshots) to check how they look. */
class ScreenshotTest {
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5.copy(softButtons = false), theme = "android:Theme.Material.NoActionBar", maxPercentDifference = 100.0)

    private val colors = listOf(0xFF34C759, 0xFF0A84FF, 0xFFFF9F0A, 0xFFFF375F, 0xFFBF5AF2, 0xFF5E5CE6, 0xFF30B0C7, 0xFFFF453A, 0xFF8E8E93, 0xFFFFD60A, 0xFF64D2FF, 0xFFAC8E68)
    private val names = listOf("Phone", "Messages", "WhatsApp", "Chrome", "Camera", "Spotify", "YouTube", "Gmail", "Maps", "Photos", "Settings", "Calendar", "Clock", "Instagram", "Files", "Weather", "Notes", "Play Store", "Calculator", "Contacts")

    private fun art(c1: Int, c2: Int, size: Int = 256): Bitmap {
        val b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val cv = Canvas(b)
        val p = Paint()
        p.shader = android.graphics.LinearGradient(0f, 0f, size.toFloat(), size.toFloat(), c1, c2, android.graphics.Shader.TileMode.CLAMP)
        cv.drawRect(0f, 0f, size.toFloat(), size.toFloat(), p)
        p.shader = null
        p.color = 0x55FFFFFF
        cv.drawCircle(size * 0.65f, size * 0.4f, size * 0.25f, p)
        return b
    }

    @Before
    fun setUp() {
        // The song just paused: the island keeps it up for a moment.
        MediaHub.stoppedAt.value = SystemClock.elapsedRealtime().coerceAtLeast(1L)
        Prefs.init(paparazzi.context)
        val apps = names.mapIndexed { i, n -> AppInfo("pkg$i/Main", n, "pkg$i", "Main") }
        Apps.preview(apps) { a, size ->
            val i = names.indexOf(a.label)
            val b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val c = Canvas(b)
            c.drawColor(colors[i % colors.size].toInt())
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE; textSize = size * 0.42f; textAlign = Paint.Align.CENTER; isFakeBoldText = true }
            c.drawText(a.label.take(1), size / 2f, size * 0.64f, p)
            b
        }
        Prefs.update {
            it.copy(
                onboarded = true,
                dock = it.dock.copy(apps = apps.take(5).map { a -> a.key }),
                homeApps = apps.drop(5).map { a -> a.key },
                widgets = listOf(
                    WidgetItem("c", "digital", "medium"),
                    WidgetItem("m", "music", "medium"),
                    WidgetItem("b", "battery", "small"),
                    WidgetItem("d", "calendar", "small"),
                    WidgetItem("n", "notes", "medium"),
                ),
            )
        }
        MediaHub.preview(
            NowPlaying("Nilave Nee Enge", "A. R. Rahman", "Midnight", 245_000, 64_000, SystemClock.elapsedRealtime(), 1f, false, "pkg5", false,
                art(0xFFFF2E63.toInt(), 0xFF7B2FF7.toInt()).asImageBitmap(), 0xFFFF5C8A.toInt())
        )
        val lines = listOf(58 to "City lights are calling out my name", 62 to "நிலவே நீ எங்கே, இரவே நீ சொல்லு", 66 to "Every street a river", 72 to "உன்னோடு வாழ்ந்தால் போதும் என் காதலே")
        Lyrics.preview(LyricsDoc("Nilave Nee Enge\u0001A. R. Rahman", "found", listOf(Variant("native", true, lines.map { (t, s) -> LLine(t * 1000L, s) }, ""))))
    }

    /** Stand-in for the Activity's permission/file pickers (they aren't opened in a screenshot). */
    private val registry = object : androidx.activity.result.ActivityResultRegistryOwner {
        override val activityResultRegistry = object : androidx.activity.result.ActivityResultRegistry() {
            override fun <I, O> onLaunch(requestCode: Int, contract: androidx.activity.result.contract.ActivityResultContract<I, O>, input: I, options: androidx.core.app.ActivityOptionsCompat?) {}
        }
    }

    @Composable
    private fun Host(content: @Composable () -> Unit) {
        androidx.compose.runtime.CompositionLocalProvider(androidx.activity.compose.LocalActivityResultRegistryOwner provides registry) { NortchTheme { content() } }
    }

    @Composable
    private fun Wallpaper(content: @Composable () -> Unit) {
        Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF1D2B64), Color(0xFF6A3093), Color(0xFFF8CDDA))))) { content() }
    }

    @Test
    fun home() = paparazzi.snapshot { NortchTheme { Wallpaper { HomeScreen(HomeState(), emptyFlow()) } } }

    @Test
    fun widgets() = paparazzi.snapshot { Host { Wallpaper { HomeScreen(HomeState(), emptyFlow(), startPage = 0) } } }

    @Test
    fun widgetsEdit() = paparazzi.snapshot { Host { Wallpaper { HomeScreen(HomeState().apply { edit = true }, emptyFlow(), startPage = 0) } } }

    @Test
    fun drawer() = paparazzi.snapshot { NortchTheme { Wallpaper { HomeScreen(HomeState().apply { drawer = true }, emptyFlow()) } } }

    @Test
    fun dockStudio() = paparazzi.snapshot { NortchTheme { Wallpaper { HomeScreen(HomeState().apply { dockSheet = true }, emptyFlow()) } } }

    @Test
    fun search() = paparazzi.snapshot { NortchTheme { Wallpaper { SearchScreen(onClose = {}) } } }

    private val wordsOnly = LyricsDoc("Nilave Nee Enge\u0001A. R. Rahman", "found", listOf(Variant("native", false, emptyList(), "City lights are calling out my name\n\nநிலவே நீ எங்கே, இரவே நீ சொல்லு\nEvery street a river")))

    @Test
    fun playerWordsOnly() {
        Lyrics.preview(wordsOnly)
        paparazzi.snapshot { Host { PlayerScreen(onClose = {}) } }
    }

    @Test
    fun playerTapTimings() {
        Lyrics.preview(wordsOnly)
        paparazzi.snapshot { Host { PlayerScreen(onClose = {}, startMode = "tap") } }
    }

    @Test
    fun playerMatch() = paparazzi.snapshot { Host { PlayerScreen(onClose = {}, startMode = "match") } }

    @Test
    fun playerOtherVersion() {
        Lyrics.preview(Lyrics.current.value!!.let { d -> d.copy(variants = d.variants.map { it.copy(rough = true) }) })
        paparazzi.snapshot { Host { PlayerScreen(onClose = {}) } }
    }

    @Test
    fun player() = paparazzi.snapshot { Host { PlayerScreen(onClose = {}) } }

    @Test
    fun settings() = paparazzi.snapshot { Host { SettingsScreen(onBack = {}) } }

    @Test
    fun islandMedia() = paparazzi.snapshot { NortchTheme { Box(Modifier.fillMaxSize().background(Color(0xFF8899AA))) { androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalInspectionMode provides true) { IslandUi(false, null) { } } } } }

    @Test
    fun islandExpanded() {
        IslandEvents.expanded.value = true
        paparazzi.snapshot { NortchTheme { Box(Modifier.fillMaxSize().background(Color(0xFF8899AA))) { androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalInspectionMode provides true) { IslandUi(false, null) { } } } } }
        IslandEvents.expanded.value = false
    }

    @Test
    fun islandHud() {
        IslandEvents.show(Moment.Hud("volume", 0.6f))
        paparazzi.snapshot { NortchTheme { Box(Modifier.fillMaxSize().background(Color(0xFF8899AA))) { androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalInspectionMode provides true) { IslandUi(false, null) { } } } } }
        IslandEvents.moment.value = null
    }

    /** A waterdrop camera like the user's phone: centred, at the top edge (px on a 1080-wide screen). */
    private val waterdrop = com.nortch.app.island.Camera(540, 36, 84, 72, 1080)

    private fun islandShot(tab: String?) {
        if (tab != null) IslandEvents.open(tab)
        paparazzi.snapshot { Host { Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF2B5876), Color(0xFF4E4376))))) { androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalInspectionMode provides true) { IslandUi(false, waterdrop, 80) { } } } } }
        IslandEvents.close()
    }

    @Test
    fun islandIdle() {
        MediaHub.preview(null)
        Prefs.update { it.copy(island = it.island.copy(idlePill = true)) }
        islandShot(null)
        Prefs.update { it.copy(island = it.island.copy(idlePill = false)) }
    }

    @Test
    fun islandCopied() {
        MediaHub.preview(null)
        com.nortch.app.island.Clips.add("Meet at Marina beach, 6 pm")
        IslandEvents.show(com.nortch.app.island.Moment.Copied(false))
        islandShot(null)
        IslandEvents.moment.value = null
    }

    @Test
    fun islandMusicTimer() {
        com.nortch.app.media.Notifs.timer.value = com.nortch.app.media.TimerInfo("t", "clock", "Timer", System.currentTimeMillis() + 185_000, 0, true, null)
        islandShot(null)
        com.nortch.app.media.Notifs.timer.value = null
    }

    @Test
    fun islandAlert() {
        MediaHub.preview(null)
        com.nortch.app.media.Notifs.alert.value = com.nortch.app.media.Alert("a", "pkg2", "Priya", "Bro, are you coming tonight? 🎉", null, System.currentTimeMillis(), "a")
        islandShot(null)
        com.nortch.app.media.Notifs.alert.value = null
    }

    @Test
    fun islandMusicTab() = islandShot("music")

    @Test
    fun islandShelfTab() {
        com.nortch.app.island.Shelf.init(paparazzi.context)
        com.nortch.app.island.Shelf.clear()
        com.nortch.app.island.Shelf.addText("Meeting at 6 pm, Anna Nagar")
        com.nortch.app.island.Shelf.addText("https://github.com/dakshinraghuvaran-lgtm/nortch")
        islandShot("shelf")
    }

    @Test
    fun islandClipsTab() {
        com.nortch.app.island.Clips.clear()
        listOf("OTP is 482913", "Chennai Central → Bengaluru, 7:10 am", "https://maps.app.goo.gl/xyz", "Happy birthday da! 🎉").forEach { com.nortch.app.island.Clips.add(it) }
        islandShot("clips")
    }

    @Test
    fun islandAlertsTab() {
        val now = System.currentTimeMillis()
        com.nortch.app.media.NotifHistory.preview(
            listOf(
                com.nortch.app.media.NotifEntry(6, "a", "pkg2", "Priya", "Bro, are you coming tonight? 🎉", now - 30_000),
                com.nortch.app.media.NotifEntry(5, "b", "pkg7", "Amma", "Saapittiya? Call me when you're free", now - 12 * 60_000),
                com.nortch.app.media.NotifEntry(4, "c", "pkg13", "Your order is out for delivery", "Arriving by 7:30 pm · track it in the app", now - 2 * 3600_000),
                com.nortch.app.media.NotifEntry(3, "d", "pkg0", "Team", "Meeting moved to 4 pm tomorrow", now - 26 * 3600_000),
                com.nortch.app.media.NotifEntry(2, "e", "pkg5", "Reminder", "Pay the electricity bill", now - 3 * 86400_000L),
            )
        )
        islandShot("alerts")
    }

    @Test
    fun islandSearchTab() {
        com.nortch.app.media.NotifHistory.preview(listOf(com.nortch.app.media.NotifEntry(6, "a", "pkg2", "Priya", "Bro, are you coming to Marina tonight?", System.currentTimeMillis() - 30_000)))
        com.nortch.app.island.searchPreview = "ma"
        islandShot("search")
        com.nortch.app.island.searchPreview = ""
    }

    @Test
    fun islandFloatingStyle() {
        Prefs.update { it.copy(island = it.island.copy(style = "island")) }
        com.nortch.app.media.Notifs.alert.value = com.nortch.app.media.Alert("a", "pkg2", "Priya", "Bro, are you coming tonight? 🎉", null, System.currentTimeMillis(), "a")
        islandShot(null)
        com.nortch.app.media.Notifs.alert.value = null
        Prefs.update { it.copy(island = it.island.copy(style = "notch")) }
    }

    @Test
    fun islandFloatingMusic() {
        Prefs.update { it.copy(island = it.island.copy(style = "island")) }
        islandShot(null)
        Prefs.update { it.copy(island = it.island.copy(style = "notch")) }
    }

    @Test
    fun islandControlsTab() {
        com.nortch.app.island.SystemControls.preview = mapOf(-1 to 0.62f, 3 to 0.7f, 2 to 0.45f, 5 to 0.3f, 4 to 0.85f)
        com.nortch.app.island.SystemControls.previewRinger = 2 // ring (normal)
        islandShot("controls")
        com.nortch.app.island.SystemControls.preview = null
        com.nortch.app.island.SystemControls.previewRinger = null
    }

    @Test
    fun islandRealGlassClips() {
        Prefs.update { it.copy(island = it.island.copy(realGlass = true)) }
        com.nortch.app.island.Clips.clear()
        listOf("OTP is 482913", "Chennai Central → Bengaluru, 7:10 am", "https://maps.app.goo.gl/xyz", "Happy birthday da! 🎉").forEach { com.nortch.app.island.Clips.add(it) }
        islandShot("clips")
        Prefs.update { it.copy(island = it.island.copy(realGlass = false)) }
    }

    @Test
    fun islandRealGlassAlerts() {
        Prefs.update { it.copy(island = it.island.copy(realGlass = true)) }
        val now = System.currentTimeMillis()
        com.nortch.app.media.NotifHistory.preview(
            listOf(
                com.nortch.app.media.NotifEntry(6, "a", "pkg2", "Priya", "Bro, are you coming tonight? 🎉", now - 30_000),
                com.nortch.app.media.NotifEntry(5, "b", "pkg7", "Amma", "Saapittiya? Call me when you're free", now - 12 * 60_000),
                com.nortch.app.media.NotifEntry(4, "c", "pkg13", "Your order is out for delivery", "Arriving by 7:30 pm · track it in the app", now - 2 * 3600_000),
            )
        )
        islandShot("alerts")
        Prefs.update { it.copy(island = it.island.copy(realGlass = false)) }
    }

    @Test
    fun islandMusicBubble() {
        com.nortch.app.media.Notifs.waiting.value = com.nortch.app.media.Alert("w", "pkg2", "Priya", "Bro, are you coming tonight?", null, System.currentTimeMillis(), "w")
        com.nortch.app.media.Notifs.waitingCount.value = 3
        islandShot(null)
        com.nortch.app.media.Notifs.seen()
    }

    /** A stand-in for the app behind the island (a fifth of a 1080×2400 screen). */
    private fun fakeScreen(): Bitmap {
        val b = Bitmap.createBitmap(216, 480, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        c.drawColor(0xFFF2F2F7.toInt())
        p.color = 0xFF075E54.toInt(); c.drawRect(0f, 0f, 216f, 34f, p)
        val bubbles = listOf(0xFFDCF8C6.toInt(), 0xFFFFFFFF.toInt())
        for (k in 0 until 14) {
            p.color = bubbles[k % 2]
            val left = if (k % 2 == 0) 70f else 10f
            c.drawRoundRect(left, 44f + k * 30f, left + 136f, 66f + k * 30f, 8f, 8f, p)
            p.color = 0xFF3A3A3C.toInt()
            c.drawRect(left + 8f, 52f + k * 30f, left + 30f + (k * 37 % 90), 56f + k * 30f, p)
        }
        p.color = 0xFFFF2E63.toInt(); c.drawCircle(40f, 120f, 26f, p)
        p.color = 0xFF0A84FF.toInt(); c.drawCircle(170f, 70f, 20f, p)
        p.color = 0xFFFFC107.toInt(); c.drawRect(120f, 150f, 200f, 200f, p)
        return b
    }

    @Test
    fun islandSeeThroughAlerts() {
        Prefs.update { it.copy(island = it.island.copy(seeThrough = true)) }
        com.nortch.app.island.GlassCapture.active.value = true
        com.nortch.app.island.GlassCapture.preview(fakeScreen(), 5f)
        val now = System.currentTimeMillis()
        com.nortch.app.media.NotifHistory.preview(
            listOf(
                com.nortch.app.media.NotifEntry(6, "a", "pkg2", "Priya", "Bro, are you coming tonight? 🎉", now - 30_000),
                com.nortch.app.media.NotifEntry(5, "b", "pkg7", "Amma", "Saapittiya? Call me when you're free", now - 12 * 60_000),
                com.nortch.app.media.NotifEntry(4, "c", "pkg13", "Your order is out for delivery", "Arriving by 7:30 pm · track it in the app", now - 2 * 3600_000),
            )
        )
        islandShot("alerts")
        com.nortch.app.island.GlassCapture.preview(null, 5f)
        com.nortch.app.island.GlassCapture.active.value = false
        Prefs.update { it.copy(island = it.island.copy(seeThrough = false)) }
    }

    @Test
    fun islandSeeThroughApps() {
        Prefs.update { it.copy(island = it.island.copy(seeThrough = true)) }
        com.nortch.app.island.GlassCapture.active.value = true
        com.nortch.app.island.GlassCapture.preview(fakeScreen(), 5f)
        com.nortch.app.island.Recents.pkgs.value = listOf("pkg13", "pkg2", "pkg5", "pkg7", "pkg0")
        islandShot("apps")
        com.nortch.app.island.GlassCapture.preview(null, 5f)
        com.nortch.app.island.GlassCapture.active.value = false
        Prefs.update { it.copy(island = it.island.copy(seeThrough = false)) }
    }

    @Test
    fun islandAlertsReply() {
        val now = System.currentTimeMillis()
        com.nortch.app.media.NotifHistory.preview(
            listOf(
                com.nortch.app.media.NotifEntry(6, "a", "pkg2", "Priya", "Bro, are you coming tonight? 🎉", now - 30_000),
                com.nortch.app.media.NotifEntry(5, "b", "pkg7", "Amma", "Saapittiya? Call me when you're free", now - 12 * 60_000),
            )
        )
        IslandEvents.replyTo.value = 6
        islandShot("alerts")
        IslandEvents.replyTo.value = 0
    }

    @Test
    fun islandAppsTab() {
        com.nortch.app.island.Recents.pkgs.value = listOf("pkg13", "pkg2", "pkg5", "pkg7", "pkg0")
        islandShot("apps")
    }

    @Test
    fun islandCall() {
        com.nortch.app.media.Notifs.call.value = com.nortch.app.media.CallInfo("k", "pkg2", "Amma", true, System.currentTimeMillis(), null, null, null, null)
        islandShot(null)
        com.nortch.app.media.Notifs.call.value = null
    }

    @Test
    fun islandCallSlim() {
        MediaHub.preview(null)
        com.nortch.app.media.Notifs.call.value = com.nortch.app.media.CallInfo("k2", "pkg2", "Amma", false, System.currentTimeMillis() - 754_000, null, null, null, null)
        islandShot(null)
        com.nortch.app.media.Notifs.call.value = null
    }

    @Test
    fun islandCallFull() {
        MediaHub.preview(null)
        com.nortch.app.media.Notifs.call.value = com.nortch.app.media.CallInfo("k3", "pkg2", "Amma", false, System.currentTimeMillis() - 5_000, null, null, null, null)
        islandShot(null)
        com.nortch.app.media.Notifs.call.value = null
    }

    private fun club(id: String, f: () -> Unit) {
        Prefs.update { it.copy(club = id, clubName = "Kerala Blasters", clubMain = "#FFC72C", clubSecond = "#034694") }
        try {
            f()
        } finally {
            Prefs.update { it.copy(club = "") }
        }
    }

    @Test
    fun clubMadrid() = club("realmadrid") { islandShot("music") }

    @Test
    fun clubBarca() = club("barcelona") { islandShot("controls") }

    @Test
    fun clubCity() = club("mancity") { islandShot("notes") }

    @Test
    fun clubMilan() = club("acmilan") { islandShot("music") }

    @Test
    fun clubOwn() = club("own") { islandShot("apps") }

    @Test
    fun clubCompact() = club("barcelona") { islandShot(null) }

    @Test
    fun clubHello() = club("realmadrid") {
        IslandEvents.show(Moment.Hello())
        islandShot(null)
        IslandEvents.moment.value = null
    }

    @Test
    fun clubHelloSmall() = club("barcelona") {
        IslandEvents.show(Moment.Hello())
        phoneShot(oldPhone, null, null, 50)
        IslandEvents.moment.value = null
    }

    @Test
    fun clubHelloOwn() = club("own") {
        IslandEvents.show(Moment.Hello())
        islandShot(null)
        IslandEvents.moment.value = null
    }

    @Test
    fun clubSettings() = club("barcelona") { paparazzi.snapshot { Host { SettingsScreen(onBack = {}, startPage = "club") } } }

    @Test
    fun clubWallpapers() {
        val all = com.nortch.app.data.Clubs.list.filter { !it.retro }.map { com.nortch.app.ui.common.ClubWallpaper.draw(it, 540, 1170) }
        paparazzi.snapshot {
            androidx.compose.foundation.layout.Column {
                all.chunked(2).forEach { two -> androidx.compose.foundation.layout.Row(Modifier.weight(1f)) { two.forEach { androidx.compose.foundation.Image(it, null, Modifier.weight(1f).fillMaxSize()) } } }
            }
        }
    }

    /* ---------------- every kind of phone ---------------- */

    /** An old 4-inch phone (Android 7, no camera hole, big text) up to a large flagship. */
    private val oldPhone = DeviceConfig.NEXUS_4.copy(softButtons = false, fontScale = 1.15f)
    private val flagship = DeviceConfig.PIXEL_6_PRO.copy(softButtons = false)

    private fun phoneShot(d: DeviceConfig, tab: String?, camera: com.nortch.app.island.Camera?, bar: Int) {
        paparazzi.unsafeUpdateConfig(deviceConfig = d)
        if (tab != null) IslandEvents.open(tab)
        com.nortch.app.island.SystemControls.preview = mapOf(-1 to 0.62f, 3 to 0.7f, 2 to 0.45f, 5 to 0.3f, 4 to 0.85f)
        paparazzi.snapshot { Host { Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF2B5876), Color(0xFF4E4376))))) { androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalInspectionMode provides true) { IslandUi(false, camera, bar) { } } } } }
        com.nortch.app.island.SystemControls.preview = null
        IslandEvents.close()
    }

    private val hole = com.nortch.app.island.Camera(720, 80, 100, 120, 1440)

    @Test
    fun phoneOldMusic() = phoneShot(oldPhone, "music", null, 50)

    @Test
    fun phoneOldControls() = phoneShot(oldPhone, "controls", null, 50)

    @Test
    fun phoneOldNotes() = phoneShot(oldPhone, "notes", null, 50)

    @Test
    fun phoneOldApps() = phoneShot(oldPhone, "apps", null, 50)

    @Test
    fun phoneNewControls() = phoneShot(flagship, "controls", hole, 130)

    @Test
    fun phoneNewMusic() = phoneShot(flagship, null, hole, 130)

    @Test
    fun phoneSideways() = phoneShot(DeviceConfig.PIXEL_5.copy(softButtons = false, screenWidth = 2340, screenHeight = 1080, orientation = com.android.resources.ScreenOrientation.LANDSCAPE), "controls", null, 60)

    @Test
    fun phoneSidewaysMusic() = phoneShot(DeviceConfig.PIXEL_5.copy(softButtons = false, screenWidth = 2340, screenHeight = 1080, orientation = com.android.resources.ScreenOrientation.LANDSCAPE), "music", null, 60)

    @Test
    fun islandUnlockFace() {
        MediaHub.preview(null)
        com.nortch.app.island.UnlockPreview = 0.36f
        IslandEvents.show(Moment.Unlock())
        islandShot(null)
        IslandEvents.moment.value = null
    }

    @Test
    fun islandUnlockTick() {
        MediaHub.preview(null)
        com.nortch.app.island.UnlockPreview = 0.95f
        IslandEvents.show(Moment.Unlock())
        islandShot(null)
        IslandEvents.moment.value = null
    }

    private val someNotes get() = System.currentTimeMillis().let { now ->
        listOf(
            com.nortch.app.island.Note("a", "Wifi at the hostel: ask Karthik for the new password", now - 3 * 3600_000, pinned = true),
            com.nortch.app.island.Note("b", "Pay the electricity bill", now - 60_000, task = true, remindAt = now + 40 * 60_000),
            com.nortch.app.island.Note("c", "Buy milk, eggs and curd", now - 20 * 60_000, task = true),
            com.nortch.app.island.Note("d", "Nortch ideas\nBigger lyrics, a dark theme for the player, and a widget for the shelf", now - 26 * 3600_000),
            com.nortch.app.island.Note("e", "Call Amma", now - 5 * 3600_000, task = true, done = true),
        )
    }

    @Test
    fun islandNotesTab() {
        com.nortch.app.island.Notes.preview(someNotes)
        islandShot("notes")
        com.nortch.app.island.Notes.preview(emptyList())
    }

    @Test
    fun islandNotesEmpty() {
        MediaHub.preview(null)
        com.nortch.app.island.Notes.preview(emptyList())
        islandShot("notes")
    }

    @Test
    fun islandControlsTimer() {
        com.nortch.app.island.SystemControls.preview = mapOf(-1 to 0.62f, 3 to 0.7f, 2 to 0.45f, 5 to 0.3f, 4 to 0.85f)
        com.nortch.app.island.IslandTimer.preview(com.nortch.app.media.TimerInfo("own", "", "Timer", System.currentTimeMillis() + 272_900, 0, true, null))
        islandShot("controls")
        com.nortch.app.island.IslandTimer.preview(null)
        com.nortch.app.island.SystemControls.preview = null
    }

    @Test
    fun islandTimeUp() {
        MediaHub.preview(null)
        com.nortch.app.island.IslandTimer.ringing.value = true
        islandShot(null)
        com.nortch.app.island.IslandTimer.ringing.value = false
    }

    @Test
    fun islandEarbuds() {
        MediaHub.preview(null)
        IslandEvents.show(Moment.Device("Airdopes 141 Pro", true, 84))
        islandShot(null)
        IslandEvents.moment.value = null
    }

    @Test
    fun islandLowBattery() {
        MediaHub.preview(null)
        IslandEvents.show(Moment.Charging(14, low = true))
        islandShot(null)
        IslandEvents.moment.value = null
    }

    /** The lyrics as a 3 GB phone draws them (no off-screen layer). */
    @Test
    fun islandLightPhoneLyrics() {
        com.nortch.app.util.Device.preview(true)
        try {
            islandShot("music")
        } finally {
            com.nortch.app.util.Device.preview(false)
        }
    }

    @Test
    fun islandTimer() {
        MediaHub.preview(null)
        com.nortch.app.media.Notifs.timer.value = com.nortch.app.media.TimerInfo("t", "clock", "Timer", System.currentTimeMillis() + 245_000, 0, true, null)
        islandShot(null)
        com.nortch.app.media.Notifs.timer.value = null
    }

    @Test
    fun dockPanel() = paparazzi.snapshot { NortchTheme { Wallpaper { DockStudio(onClose = {}) } } }
}
