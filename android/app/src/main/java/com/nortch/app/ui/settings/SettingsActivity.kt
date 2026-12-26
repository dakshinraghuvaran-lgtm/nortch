package com.nortch.app.ui.settings

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Accessibility
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.nortch.app.BuildConfig
import com.nortch.app.CrashLog
import com.nortch.app.data.Accents
import com.nortch.app.data.Apps
import com.nortch.app.data.IconShapes
import com.nortch.app.data.IslandSettings
import com.nortch.app.data.MusicSettings
import com.nortch.app.data.Prefs
import com.nortch.app.data.Settings
import com.nortch.app.island.Clips
import com.nortch.app.island.IslandEvents
import com.nortch.app.island.IslandHost
import com.nortch.app.island.IslandService
import com.nortch.app.island.IslandOverlayService
import com.nortch.app.island.Moment
import com.nortch.app.island.Shelf
import com.nortch.app.media.MediaHub
import com.nortch.app.media.MusicLibrary
import com.nortch.app.ui.common.AppIconImage
import com.nortch.app.ui.common.Choice
import com.nortch.app.ui.common.RowItem
import com.nortch.app.ui.common.Section
import com.nortch.app.ui.common.SliderRow
import com.nortch.app.ui.common.ToggleRow
import com.nortch.app.ui.home.DockControls
import com.nortch.app.ui.theme.LocalAccent
import com.nortch.app.ui.theme.NortchTheme
import com.nortch.app.ui.theme.Ui
import com.nortch.app.ui.widgets.SoundPanel
import com.nortch.app.util.Backup
import com.nortch.app.util.Open
import com.nortch.app.util.Perms
import com.nortch.app.util.Updater
import java.io.File
import kotlin.math.roundToInt

/**
 * The Nortch app's screen. (On the home screen it's found under other names, one per icon: the
 * first is ".ui.settings.SettingsActivity", as it always was, so nobody's shortcut breaks.)
 */
class NortchActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT), navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        val start = intent?.getStringExtra("page").orEmpty()
        setContent { NortchTheme { SettingsScreen(onBack = { finish() }, startPage = start) } }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        // Opened again from the island (e.g. "Edit" pinned apps): show that page.
        if (intent.hasExtra("page")) {
            setIntent(intent)
            recreate()
        }
    }
}

private fun upd(f: (Settings) -> Settings) = Prefs.update(f)
private fun island(f: (IslandSettings) -> IslandSettings) = Prefs.update { it.copy(island = f(it.island)) }
private fun music(f: (MusicSettings) -> MusicSettings) = Prefs.update { it.copy(music = f(it.music)) }

@Composable
fun SettingsScreen(onBack: () -> Unit, startPage: String = "") {
    val ctx = LocalContext.current
    val s by Prefs.settings.collectAsState()
    val life = LocalLifecycleOwner.current
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { life.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { tick++ } }
    @Suppress("UNUSED_EXPRESSION") tick
    var page by remember { mutableStateOf(startPage) }
    val askMedia = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        tick++
        MusicLibrary.load(ctx)
    }
    val askMic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { tick++ }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) Backup.write(ctx, uri) { n -> Toast.makeText(ctx, if (n != null) "Backup saved, with $n messages" else "Couldn't save the backup", Toast.LENGTH_LONG).show() }
    }
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) Backup.read(ctx, uri) { n -> Toast.makeText(ctx, if (n == null) "That isn't a Nortch backup" else if (n > 0) "Restored, with $n messages" else "Restored", Toast.LENGTH_LONG).show() }
    }
    val update by Updater.available.collectAsState()
    val ustatus by Updater.status.collectAsState()
    val uprog by Updater.progress.collectAsState()

    Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (page.isNotEmpty() || startPage.isNotEmpty()) Icon(Icons.Rounded.ArrowBack, "Back", tint = Ui.Ink, modifier = Modifier.size(44.dp).clip(CircleShape).clickable { if (page.isNotEmpty() && page != startPage) page = "" else onBack() }.padding(10.dp))
            else Spacer(Modifier.width(10.dp))
            Text(
                when (page) {
                    "dock" -> "Dock"
                    "hidden" -> "Hidden apps"
                    "home" -> "Nortch Home"
                    "islandApps" -> "Island apps"
                    "club" -> "Football club"
                    else -> "Nortch"
                }, style = Ui.Title, modifier = Modifier.padding(start = 4.dp),
            )
        }
        if (page == "dock") {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 40.dp)) { item { Section("Dock") { DockControls() } } }
            return@Column
        }
        if (page == "hidden") {
            HiddenApps()
            return@Column
        }
        if (page == "islandApps") {
            IslandAppsPicker()
            return@Column
        }
        if (page == "club") {
            ClubPage()
            return@Column
        }
        if (page == "home") {
            LazyColumn(Modifier.fillMaxSize().navigationBarsPadding(), contentPadding = PaddingValues(bottom = 40.dp)) {
                item {
                    Section("Home screen") {
                        PermRow(Icons.Rounded.Home, "Use Nortch Home as your home screen", Perms.isDefaultHome(ctx), "Optional — the island works with any home screen") { Perms.start(ctx, Perms.homeIntent(ctx)) }
                        SliderRow("Columns", s.homeColumns.toFloat(), 3f..7f, steps = 3, label = { "${it.roundToInt()}" }) { v -> upd { it.copy(homeColumns = v.roundToInt()) } }
                        SliderRow("Rows", s.homeRows.toFloat(), 3f..8f, steps = 4, label = { "${it.roundToInt()}" }) { v -> upd { it.copy(homeRows = v.roundToInt()) } }
                        SliderRow("Icon size", s.homeIconSize.toFloat(), 40f..76f, label = { "${it.roundToInt()}" }) { v -> upd { it.copy(homeIconSize = v.roundToInt()) } }
                        ToggleRow("App names", s.homeLabels) { v -> upd { it.copy(homeLabels = v) } }
                        ToggleRow("Widgets page", s.widgetsPage, "The first page shows your widgets") { v -> upd { it.copy(widgetsPage = v) } }
                        Choice("All apps", listOf("grid" to "Grid", "list" to "List"), s.drawerStyle) { v -> upd { it.copy(drawerStyle = v) } }
                        RowItem("Hidden apps", "${s.hidden.size} hidden", Icons.Rounded.Visibility, onClick = { page = "hidden" })
                        Choice("Swipe up", listOf("drawer" to "All apps", "search" to "Search"), s.swipeUp) { v -> upd { it.copy(swipeUp = v) } }
                        Choice("Swipe down", listOf("search" to "Search", "notifications" to "Notifications", "none" to "Nothing"), s.swipeDown) { v -> upd { it.copy(swipeDown = v) } }
                        Choice("Double tap", listOf("lock" to "Lock phone", "none" to "Nothing"), s.doubleTap) { v -> upd { it.copy(doubleTap = v) } }
                        RowItem("Customise the dock", "Style, colours, size, magnify, badges and more", onClick = { page = "dock" })
                    }
                }
                item {
                    Section("Icons & wallpaper") {
                        Choice("Icon shape", IconShapes.names, s.iconShape) { v -> upd { it.copy(iconShape = v) }; Apps.clearAllIcons() }
                        if (Build.VERSION.SDK_INT >= 33) ToggleRow("Themed icons", s.iconTheme == "themed", "One-colour icons in your accent colour (apps that support it)") { v ->
                            upd { it.copy(iconTheme = if (v) "themed" else "normal") }
                            Apps.clearAllIcons()
                        }
                        val packs = remember { Apps.iconPacks() }
                        if (packs.isNotEmpty()) Choice("Icon pack", listOf("" to "None") + packs, s.iconPack) { v -> upd { it.copy(iconPack = v) }; Apps.clearAllIcons() }
                        SliderRow("Darken wallpaper", s.wallpaperDim, 0f..0.6f, label = { "${(it * 100).roundToInt()}%" }) { v -> upd { it.copy(wallpaperDim = v) } }
                        RowItem("Change wallpaper", icon = Icons.Rounded.Wallpaper, onClick = { Open.wallpaper(ctx) })
                    }
                }
                item {
                    Section("Weather & clock") {
                        CityRow(s.city)
                        ToggleRow("Fahrenheit (°F)", s.fahrenheit) { v -> upd { it.copy(fahrenheit = v) } }
                        ToggleRow("24-hour clock", s.clock24) { v -> upd { it.copy(clock24 = v) } }
                    }
                }
            }
            return@Column
        }
        LazyColumn(Modifier.fillMaxSize().navigationBarsPadding(), contentPadding = PaddingValues(bottom = 40.dp)) {
            item { IslandHero(tick) }
            item { ClubBanner(com.nortch.app.data.Clubs.of(s)) { page = "club" } }
            item {
                Section("Turn on") {
                    PermRow(Icons.Rounded.Layers, "Display over other apps", Perms.overlay(ctx), "Lets the island show on top of every app") { Perms.openOverlay(ctx) }
                    if (Build.MANUFACTURER.lowercase() in listOf("xiaomi", "redmi", "poco")) PermRow(Icons.Rounded.Layers, "Xiaomi: pop-up windows", false, "Other permissions → \"Display pop-up windows while running in the background\" → Allow") { openXiaomiPermissions(ctx) }
                    PermRow(Icons.Rounded.Notifications, "Notification access", Perms.notificationAccess(ctx), "Music & lyrics from any app, messages, downloads") { Perms.openNotificationAccess(ctx) }
                    PermRow(Icons.Rounded.BatteryChargingFull, "Keep running in the background", Perms.batteryFree(ctx), "So the phone doesn't close the island to save battery") { Perms.openBattery(ctx) }
                    // Phone makers that close background apps by themselves: their own switch.
                    if (com.nortch.app.util.Oem.hasAutostart) RowItem(
                        "${com.nortch.app.util.Oem.name}: allow auto-start",
                        "Turn Nortch on there, so ${com.nortch.app.util.Oem.name} never stops the island",
                        Icons.Rounded.BatteryChargingFull,
                        onClick = { com.nortch.app.util.Oem.openAutostart(ctx) },
                    )
                    PermRow(Icons.Rounded.BatteryChargingFull, "Brightness from the island", com.nortch.app.island.SystemControls.canSetBrightness(ctx), "\"Modify system settings\": lets the island's slider change brightness") { com.nortch.app.island.SystemControls.openBrightnessPermission(ctx) }
                    PermRow(Icons.Rounded.History, "Recent apps", Perms.usage(ctx) || Perms.accessibility(ctx), "Usage access: which apps you opened, for the Apps tab") { Perms.openUsage(ctx) }
                    PermRow(Icons.Rounded.LibraryMusic, "Music & screenshots", Perms.audioFiles(ctx) && Perms.images(ctx), "Your songs, and screenshot previews") {
                        askMedia.launch(if (Build.VERSION.SDK_INT >= 33) arrayOf(Manifest.permission.READ_MEDIA_AUDIO, Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.POST_NOTIFICATIONS) else arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE))
                    }
                    PermRow(Icons.Rounded.Mic, "Microphone (beat glow)", Perms.mic(ctx), "Only listens to the music playing; nothing is recorded") { askMic.launch(Manifest.permission.RECORD_AUDIO) }
                }
            }
            item {
                Section("Extra powers (optional)") {
                    PermRow(Icons.Rounded.Accessibility, "Accessibility: Nortch Dynamic Island", Perms.accessibility(ctx), "Island above the status bar, volume buttons show the island, tap a clip to paste, double-tap to lock") { Perms.openAccessibility(ctx) }
                }
            }
            if (update != null) item {
                Section("Update") {
                    RowItem("Nortch ${update!!.version} is ready", if (ustatus == "downloading") "Downloading… ${(uprog * 100).roundToInt()}%" else "Tap to update", Icons.Rounded.SystemUpdate, onClick = { Updater.install(ctx) })
                }
            }
            item {
                val i = s.island
                Section("Dynamic Island") {
                    Choice("Show the island using", listOf("auto" to "Auto", "overlay" to "Display over apps", "accessibility" to "Accessibility"), i.mode) { v ->
                        island { it.copy(mode = v) }
                        IslandService.instance?.applyMode()
                        if (v == "accessibility") IslandOverlayService.stop(ctx) else IslandOverlayService.startIfEnabled(ctx)
                    }
                    Choice("Look", listOf("notch" to "Notch (waterdrop phones)", "island" to "Floating island"), i.style) { v -> island { it.copy(style = v) } }
                    ToggleRow("Stay visible when nothing's happening", i.idlePill, "Off: hidden until there's music, a message, a copy, a call…") { v -> island { it.copy(idlePill = v) } }
                    Choice("Swipe down from the top to open (in any app)", listOf("camera" to "At the camera", "middle" to "Middle of the top", "top" to "The whole top"), i.pullArea) { v -> island { it.copy(pullArea = v) } }
                    ToggleRow("Also swipe down along the edges", i.pullEdges, "A thin strip down each side of the screen, in any app") { v -> island { it.copy(pullEdges = v) } }
                    Choice("A swipe down opens", listOf("island" to "The island", "search" to "Search, ready to type"), i.pullOpens) { v -> island { it.copy(pullOpens = v) } }
                    RowItem("Nortch search in quick settings", if (Build.VERSION.SDK_INT >= 33) "Tap to add the button to your quick settings" else "Pull down quick settings, tap edit (✎) and drag in \"Nortch search\"", Icons.Rounded.Apps, onClick = {
                        if (Build.VERSION.SDK_INT >= 33) try {
                            val sbm = ctx.getSystemService(android.app.StatusBarManager::class.java)
                            sbm.requestAddTileService(
                                android.content.ComponentName(ctx, com.nortch.app.island.NortchTile::class.java), "Nortch search",
                                android.graphics.drawable.Icon.createWithResource(ctx, com.nortch.app.R.drawable.ic_notification), ctx.mainExecutor,
                            ) { }
                        } catch (_: Exception) {
                        }
                    })
                    ToggleRow("Open from the camera", i.tapZone, "While it's hidden: touch the camera and pull down a little to open it (a tap alone does nothing)") { v -> island { it.copy(tapZone = v) } }
                    ToggleRow("Show when you copy something", i.copyMoments, "Needs the Accessibility extra powers") { v -> island { it.copy(copyMoments = v) } }
                    ToggleRow("Real liquid glass (beta)", i.realGlass, com.nortch.app.island.GlassPower.describe()) { v -> island { it.copy(realGlass = v) } }
                    val mirroring by com.nortch.app.island.GlassCapture.active.collectAsState()
                    ToggleRow(
                        "See-through glass",
                        i.seeThrough && mirroring,
                        when {
                            i.seeThrough && !mirroring -> "Off since the phone restarted or the cast was stopped — tap to allow again"
                            else -> "The open island shows the app behind it, blurred and bent through the glass — real liquid glass on any Android. Android asks to allow screen capture and shows its cast icon while it's on. Nothing is saved or sent."
                        },
                    ) { v ->
                        island { it.copy(seeThrough = v) }
                        if (v) com.nortch.app.island.GlassCapture.request(ctx) else com.nortch.app.island.GlassCapture.stop(ctx)
                    }
                    ToggleRow("Unlock animation", i.unlockAnim, "A face that turns into a tick when you unlock your phone") { v -> island { it.copy(unlockAnim = v) } }
                    ToggleRow("Messages even when muted", i.alertsAlways, "Show messages from silenced apps and during Do Not Disturb (the island may be all you look at)") { v -> island { it.copy(alertsAlways = v) } }
                    ToggleRow("Light edge", i.outline, "A thin outline, so you can see the island on dark screens") { v -> island { it.copy(outline = v) } }
                    ToggleRow("Show it lower", i.lower, "Just below the status bar, if your phone hides it at the very top") { v -> island { it.copy(lower = v) } }
                    ToggleRow("Fit around the camera", i.autoPosition, "Lines the island up with your camera hole") { v -> island { it.copy(autoPosition = v) } }
                    if (!i.autoPosition) {
                        SliderRow("From the top", i.offsetY.toFloat(), 0f..60f, label = { "${it.roundToInt()}" }) { v -> island { it.copy(offsetY = v.roundToInt()) } }
                        SliderRow("Left / right", i.offsetX.toFloat(), -150f..150f, label = { "${it.roundToInt()}" }) { v -> island { it.copy(offsetX = v.roundToInt()) } }
                    }
                    SliderRow("Width", i.width.toFloat(), 70f..220f, label = { "${it.roundToInt()}" }) { v -> island { it.copy(width = v.roundToInt()) } }
                    SliderRow("Height", i.height.toFloat(), 24f..50f, label = { "${it.roundToInt()}" }) { v -> island { it.copy(height = v.roundToInt()) } }
                    ToggleRow("Live lyrics", i.liveLyrics) { v -> island { it.copy(liveLyrics = v) } }
                    ToggleRow("Swipe for next / previous song", i.swipeTracks) { v -> island { it.copy(swipeTracks = v) } }
                    ToggleRow("Volume, brightness & ringer", i.hud) { v -> island { it.copy(hud = v) } }
                    ToggleRow("Replace Android's volume popup", i.replaceVolume, "Volume buttons show the island instead") { v -> island { it.copy(replaceVolume = v) } }
                    ToggleRow("Calls", i.calls, "Answer or decline in the island, then the call timer") { v -> island { it.copy(calls = v) } }
                    ToggleRow("Timers & stopwatch", i.timers, "The island's own timer (Controls) and your Clock app's, ticking in the island") { v -> island { it.copy(timers = v) } }
                    ToggleRow("Timer vibrates", i.timerBuzz, "When the island's timer ends. Stop, or a volume button, quiets it") { v -> island { it.copy(timerBuzz = v) } }
                    ToggleRow("Earbuds & headphones", i.devices, "Their name when they connect or disconnect") { v -> island { it.copy(devices = v) } }
                    ToggleRow("Charging & low battery", i.charging) { v -> island { it.copy(charging = v) } }
                    ToggleRow("Screenshot preview", i.screenshots) { v -> island { it.copy(screenshots = v) } }
                    ToggleRow("Messages & notifications", i.notifications) { v -> island { it.copy(notifications = v) } }
                    if (i.notifications) {
                        Choice("When one chat sends a lot", listOf("calm" to "One popup, then quiet", "once" to "One until I read it", "every" to "Every message"), i.chatPopups) { v -> island { it.copy(chatPopups = v) } }
                        // Android pops these up by itself too: the same message twice on the screen.
                        val doubles by com.nortch.app.media.Doubles.apps.collectAsState()
                        val names by com.nortch.app.data.Apps.list.collectAsState()
                        for (pkg in doubles.keys) {
                            val name = names.firstOrNull { it.pkg == pkg }?.label ?: continue
                            RowItem("See $name messages twice?", "Your phone shows its own popup as well. Tap, then turn off \"Pop on screen\" so only Nortch shows them.", onClick = { com.nortch.app.media.Doubles.open(ctx, pkg) })
                        }
                    }
                    val kept by com.nortch.app.media.NotifHistory.items.collectAsState()
                    ToggleRow("Notification history", i.history, "Your last ${com.nortch.app.media.NotifHistory.MAX} notifications in the island's Alerts tab · kept only on this phone") { v -> island { it.copy(history = v) } }
                    if (kept.isNotEmpty()) RowItem("Clear notification history", "${kept.size} kept", onClick = { com.nortch.app.media.NotifHistory.clear() })
                    ToggleRow("Downloads & progress", i.downloads) { v -> island { it.copy(downloads = v) } }
                    ToggleRow("Glow to the beat", i.beatGlow, "Needs the microphone permission") { v -> island { it.copy(beatGlow = v) } }
                    ToggleRow("Hide when an app is full screen", i.hideFullscreen, "Videos and games") { v -> island { it.copy(hideFullscreen = v) } }
                    ToggleRow("Hide in landscape", i.hideLandscape) { v -> island { it.copy(hideLandscape = v) } }
                }
            }
            item {
                val shelf by Shelf.items.collectAsState()
                val clips by Clips.items.collectAsState()
                Section("Shelf, clipboard & apps") {
                    RowItem("Pinned apps", "${s.island.apps.size.takeIf { it > 0 } ?: "Your dock's"} apps in the island's Apps tab", Icons.Rounded.Apps, onClick = { page = "islandApps" })
                    ToggleRow("Clipboard history", s.island.clipboard, "Keeps the last 20 things you copied") { v -> island { it.copy(clipboard = v) } }
                    RowItem("Clear clipboard history", "${clips.size} saved", onClick = { Clips.clear() })
                    RowItem("Clear the shelf", "${shelf.size} items · share anything to \"Nortch Shelf\" to add it", onClick = { Shelf.clear() })
                }
            }
            item {
                val m = s.music
                val sources by MediaHub.sources.collectAsState()
                Section("Music & lyrics") {
                    Choice("Follow music from", listOf("auto" to "Any app") + sources.map { it to appLabel(ctx, it) }, m.source) { v -> music { it.copy(source = v) } }
                    ToggleRow("Lyrics", m.lyrics, "From LRCLIB, YouTube Music, KuGou, NetEase and JioSaavn. Only the song's name, singer, album and length are sent.") { v -> music { it.copy(lyrics = v) } }
                    if (m.lyrics) {
                        Choice("Lyrics letters", com.nortch.app.lyrics.Lyrics.SCRIPT_NAMES.toList(), m.script) { v -> music { it.copy(script = v) } }
                        val doc by com.nortch.app.lyrics.Lyrics.current.collectAsState()
                        val d = doc
                        if (d != null) {
                            val name = d.key.substringBefore('\u0001')
                            val found = when (d.status) {
                                "loading" -> "Looking for the lyrics…"
                                "found" -> d.variants.first().let { v -> (if (v.source == "You") "Your own lyrics" else "Lyrics from ${v.source.ifEmpty { "LRCLIB" }}") + if (d.variants.any { it.rough }) ", timed for another version of the song" else if (d.variants.any { it.synced }) ", in time with the song" else ", without timings" }
                                "instrumental" -> "No words in this one"
                                else -> "No lyrics yet. Nortch looks again when it plays later."
                            }
                            RowItem("Playing now: $name", found)
                            if (d.others > 0) RowItem("Not right, try another", "${d.others} more to try", onClick = { com.nortch.app.lyrics.Lyrics.fix("next") })
                            RowItem("Look again", onClick = { com.nortch.app.lyrics.Lyrics.fix("reset") })
                            RowItem("Use the lyrics I copied", "Copy the song's words anywhere, then tap this", onClick = { com.nortch.app.ui.player.pasteLyrics(ctx) })
                        }
                    }
                    ToggleRow("Floating lyrics over apps", m.floating) { v -> music { it.copy(floating = v) } }
                    if (m.floating) {
                        ToggleRow("Lock floating lyrics", m.floatingLocked, "Touches pass through to the app underneath") { v -> music { it.copy(floatingLocked = v) } }
                        Choice("Floating look", listOf("glass" to "Glass", "clear" to "Clear", "colour" to "Album colour"), m.floatingLook) { v -> music { it.copy(floatingLook = v) } }
                        ToggleRow("Show the next line", m.floatingNext) { v -> music { it.copy(floatingNext = v) } }
                    }
                    Choice("Full-screen lyrics", listOf("cinematic" to "One line (cinematic)", "scroll" to "All lines"), m.lyricsStyle) { v -> music { it.copy(lyricsStyle = v) } }
                    ToggleRow("Visualizer", m.visualizer) { v -> music { it.copy(visualizer = v) } }
                    SoundPanel()
                }
            }
            item {
                Section("Look") {
                    Choice("Theme", listOf("dark" to "Dark", "light" to "Light", "system" to "Follow phone"), s.theme) { v -> upd { it.copy(theme = v) } }
                    if (s.club.isEmpty()) AccentRow(s.accent) { v -> upd { it.copy(accent = v) }; Apps.clearAllIcons() }
                    Choice("Glass", listOf("clear" to "Clear", "normal" to "Normal", "frosted" to "Frosted"), s.glass) { v -> upd { it.copy(glass = v) } }
                }
            }
            item {
                Section("Home screen (optional)") {
                    RowItem("Nortch Home", "A home screen with a dock, widgets and search — only if you want it", Icons.Rounded.Home, onClick = { page = "home" })
                }
            }
            item {
                Section("Backup") {
                    val messages by com.nortch.app.media.NotifHistory.items.collectAsState()
                    val cleared by com.nortch.app.media.NotifHistory.cleared.collectAsState()
                    RowItem("Save a backup", "Your ${messages.size} messages, notes, settings and widgets in one file", Icons.Rounded.Backup, onClick = { save.launch("nortch-backup.json") })
                    if (Backup.canAuto) {
                        var on by remember { mutableStateOf(Backup.auto) }
                        ToggleRow("Back up every day", on, "To Downloads/Nortch on this phone, so it survives removing the app. Apps allowed to see all your files can read it.") { v ->
                            on = v
                            Backup.setAuto(ctx, v) { ok -> Toast.makeText(ctx, if (ok) "Saved to Downloads/Nortch" else "Couldn't save the backup", Toast.LENGTH_SHORT).show() }
                        }
                    }
                    RowItem("Restore from a backup", "Adds its messages and notes to the ones here", Icons.Rounded.Restore, onClick = { restore.launch(arrayOf("application/json", "*/*")) })
                    if (cleared > 0) RowItem("Bring back cleared messages", "$cleared, kept for ${com.nortch.app.media.NotifHistory.KEEP_CLEARED} days after clearing", Icons.Rounded.Restore, onClick = {
                        com.nortch.app.media.NotifHistory.bringBack()
                        Toast.makeText(ctx, "Your messages are back", Toast.LENGTH_SHORT).show()
                    })
                    if (cleared > 0) {
                        // Two taps, so a stray touch can't do it.
                        var sure by remember { mutableStateOf(false) }
                        LaunchedEffect(sure) {
                            if (sure) {
                                kotlinx.coroutines.delay(3000)
                                sure = false
                            }
                        }
                        RowItem(if (sure) "Tap again to delete them for good" else "Delete cleared messages for good", onClick = {
                            if (sure) com.nortch.app.media.NotifHistory.emptyBin()
                            sure = !sure
                        })
                    }
                }
            }
            item {
                Section("Updates") {
                    ToggleRow("Check for updates", s.checkUpdates) { v -> upd { it.copy(checkUpdates = v) } }
                    RowItem(
                        "Check now",
                        when (ustatus) {
                            "checking" -> "Checking…"
                            "latest" -> "You have the latest version"
                            "offline" -> "Couldn't reach GitHub"
                            "failed" -> "The download failed — try again"
                            else -> null
                        }, Icons.Rounded.SystemUpdate, onClick = { Updater.check(force = true) },
                    )
                }
            }
            item {
                Section("About") {
                    RowItem("Nortch for Android", "Version ${BuildConfig.VERSION_NAME}")
                    RowItem("Share the log", "If something goes wrong, send this so it can be fixed", Icons.Rounded.BugReport, onClick = { shareLog(ctx) })
                }
            }
        }
    }
}

private fun appLabel(ctx: android.content.Context, pkg: String) = try {
    ctx.packageManager.getApplicationLabel(ctx.packageManager.getApplicationInfo(pkg, 0)).toString()
} catch (_: Exception) {
    pkg
}

private fun openXiaomiPermissions(ctx: android.content.Context) {
    try {
        ctx.startActivity(android.content.Intent("miui.intent.action.APP_PERM_EDITOR").setClassName("com.miui.securitycenter", "com.miui.permcenter.permissions.PermissionsEditorActivity").putExtra("extra_pkgname", ctx.packageName).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: Exception) {
        Perms.openAppSettings(ctx)
    }
}

private fun shareLog(ctx: android.content.Context) {
    try {
        val dir = File(ctx.cacheDir, "updates").apply { mkdirs() }
        val f = File(dir, "nortch-log.txt")
        f.writeText("Nortch ${BuildConfig.VERSION_NAME} · Android ${Build.VERSION.RELEASE} (${Build.VERSION.SDK_INT}) · ${Build.MANUFACTURER} ${Build.MODEL}\n\n" + CrashLog.text())
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", f)
        ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Share log"))
    } catch (_: Exception) {
    }
}

@Composable
private fun PermRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, done: Boolean, subtitle: String? = null, onClick: () -> Unit) {
    RowItem(title, subtitle, icon, onClick = if (done) null else onClick) {
        if (done) Icon(Icons.Rounded.Check, "On", tint = Ui.Green)
        else Box(Modifier.clip(RoundedCornerShape(50)).background(LocalAccent.current).padding(horizontal = 12.dp, vertical = 5.dp)) { Text("Turn on", color = Color.White, fontSize = 13.sp) }
    }
}

@Composable
private fun AccentRow(selected: String, onPick: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp)) {
        Text("Accent colour", color = Ui.Ink, fontSize = 15.sp, modifier = Modifier.padding(bottom = 8.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(Accents.list.size) { i ->
                val (name, argb) = Accents.list[i]
                Box(Modifier.size(34.dp).clip(CircleShape).background(Color(argb)).border(if (selected == name) 3.dp else 0.dp, Color.White, CircleShape).clickable { onPick(name) })
            }
            item { Chip("Album", selected == "album") { onPick("album") } }
            if (Build.VERSION.SDK_INT >= 31) item { Chip("Wallpaper", selected == "wallpaper") { onPick("wallpaper") } }
        }
    }
}

@Composable
private fun Chip(label: String, on: Boolean, onClick: () -> Unit) {
    Box(Modifier.height(34.dp).clip(RoundedCornerShape(50)).background(if (on) LocalAccent.current else Color(0x22FFFFFF)).clickable(onClick = onClick).padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
        Text(label, color = Color.White, fontSize = 13.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal)
    }
}

@Composable
private fun CityRow(city: String) {
    var text by remember { mutableStateOf(city) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp)) {
        Text("City (for weather)", color = Ui.Ink, fontSize = 15.sp)
        Box(Modifier.padding(top = 6.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0x1FFFFFFF)).padding(12.dp)) {
            if (text.isEmpty()) Text("e.g. Chennai", color = Ui.InkFaint, fontSize = 15.sp)
            androidx.compose.foundation.text.BasicTextField(text, {
                text = it
                Prefs.update { s -> s.copy(city = it.trim()) }
            }, singleLine = true, textStyle = androidx.compose.ui.text.TextStyle(color = Ui.Ink, fontSize = 15.sp), cursorBrush = androidx.compose.ui.graphics.SolidColor(LocalAccent.current), modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun HiddenApps() {
    val s by Prefs.settings.collectAsState()
    val all by Apps.list.collectAsState()
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp)) {
        item { Text("Hidden apps don't show in All apps or search. Tap to show or hide.", color = Ui.InkDim, fontSize = 13.sp, modifier = Modifier.padding(bottom = 10.dp)) }
        items(all.size) { i ->
            val a = all[i]
            val hidden = a.key in s.hidden
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable {
                Prefs.update { it.copy(hidden = if (hidden) it.hidden - a.key else it.hidden + a.key) }
            }.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                AppIconImage(a, 38.dp, s.iconShape)
                Spacer(Modifier.width(12.dp))
                Text(a.label, color = Ui.Ink, fontSize = 15.sp, modifier = Modifier.weight(1f))
                Text(if (hidden) "Hidden" else "Shown", color = if (hidden) Ui.Orange else Ui.InkDim, fontSize = 13.sp)
            }
        }
    }
}

/** The top of the Nortch app: the island, the one switch that turns it on, and whether it's really showing. */
@Composable
private fun IslandHero(tick: Int) {
    val ctx = LocalContext.current
    val s by Prefs.settings.collectAsState()
    val status by IslandHost.status.collectAsState()
    @Suppress("UNUSED_EXPRESSION") tick
    val overlay = Perms.overlay(ctx)
    val a11yShowing = IslandService.instance?.showing == true
    val showing = status == "overlay" || status == "accessibility"
    val enabled = s.island.enabled
    // Starting takes a moment: only call it a problem after a few seconds.
    var waited by remember { mutableStateOf(false) }
    LaunchedEffect(tick, enabled, status) {
        waited = false
        if (enabled) IslandOverlayService.startIfEnabled(ctx)
        kotlinx.coroutines.delay(3500)
        waited = true
    }
    val problem: String? = when {
        !enabled -> null
        showing -> null
        !overlay && !a11yShowing && s.island.mode != "accessibility" -> "Allow \"Display over other apps\" for Nortch"
        s.island.mode == "accessibility" && !Perms.accessibility(ctx) -> "Turn on Nortch in Accessibility (or choose Auto below)"
        status.startsWith("error") -> "Android stopped the island ($status)"
        waited -> "The island isn't showing yet"
        else -> null
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).clip(RoundedCornerShape(24.dp)).background(Ui.Panel).padding(18.dp)) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Box(Modifier.size(width = 150.dp, height = 40.dp).clip(RoundedCornerShape(20.dp)).background(Color.Black).border(0.8.dp, if (showing) Ui.Green.copy(alpha = 0.8f) else Color(0x33FFFFFF), RoundedCornerShape(20.dp)))
        }
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Enable Nortch", color = Ui.Ink, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text(
                    when {
                        !enabled -> "Off"
                        showing && status == "accessibility" -> "Showing ✓ (with Accessibility) — stays on after you close the app"
                        showing -> "Showing ✓ — stays on screen after you close the app"
                        problem != null -> problem
                        else -> "Starting…"
                    }, color = if (showing) Ui.Green else if (problem != null) Ui.Orange else Ui.InkDim, fontSize = 13.sp,
                )
            }
            Switch(enabled && (showing || problem == null || overlay || a11yShowing), { v ->
                if (v) {
                    island { it.copy(enabled = true) }
                    if (!overlay && !Perms.accessibility(ctx)) Perms.openOverlay(ctx) else IslandOverlayService.startIfEnabled(ctx)
                } else {
                    island { it.copy(enabled = false) }
                    IslandOverlayService.stop(ctx)
                }
            }, colors = SwitchDefaults.colors(checkedTrackColor = Ui.Green, checkedThumbColor = Color.White))
        }
        if (problem != null) {
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.clip(RoundedCornerShape(50)).background(LocalAccent.current).clickable {
                    when {
                        !overlay && s.island.mode != "accessibility" -> Perms.openOverlay(ctx)
                        s.island.mode == "accessibility" && !Perms.accessibility(ctx) -> Perms.openAccessibility(ctx)
                        else -> {
                            IslandOverlayService.stop(ctx)
                            IslandService.instance?.applyMode()
                            IslandOverlayService.startIfEnabled(ctx)
                        }
                    }
                }.padding(horizontal = 18.dp, vertical = 9.dp)) { Text("Fix", color = Color.White, fontWeight = FontWeight.SemiBold) }
                Box(Modifier.clip(RoundedCornerShape(50)).background(Color(0x22FFFFFF)).clickable { shareLog(ctx) }.padding(horizontal = 18.dp, vertical = 9.dp)) {
                    Text("Send me the log", color = Ui.Ink)
                }
            }
        }
        if (enabled && showing) {
            Spacer(Modifier.height(12.dp))
            Text("Pull down a little at the camera to open Music · Controls · Search · Alerts · Notes · Shelf · Clips · Apps. Slide along the volume pop-up to change it. Swipe up to close; swipe sideways on the music for the next song. Hold a message to see your last ${com.nortch.app.media.NotifHistory.MAX} notifications.", color = Ui.InkDim, fontSize = 12.5.sp)
            Spacer(Modifier.height(10.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item { Chip("Show me", false) { IslandEvents.show(Moment.Hello()) } }
                item { Chip("Open it", false) { IslandEvents.open() } }
                item { Chip("Volume", false) { IslandEvents.show(Moment.Hud("volume", 0.6f)) } }
                item { Chip("Charging", false) { IslandEvents.show(Moment.Charging(80)) } }
                item { Chip("Shelf", false) { IslandEvents.open("shelf") } }
                item { Chip("Clipboard", false) { IslandEvents.open("clips") } }
            }
        }
    }
}

/** Choose the apps pinned in the island's Apps tab. */
@Composable
private fun IslandAppsPicker() {
    val s by Prefs.settings.collectAsState()
    val all by Apps.list.collectAsState()
    val chosen = s.island.apps
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp)) {
        item { Text("Pick up to 8 apps for the island's Apps tab (${chosen.size}/8).", color = Ui.InkDim, fontSize = 13.sp, modifier = Modifier.padding(bottom = 10.dp)) }
        items(all.size) { k ->
            val a = all[k]
            val on = a.key in chosen
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable {
                Prefs.update { it.copy(island = it.island.copy(apps = if (on) it.island.apps - a.key else (it.island.apps + a.key).take(8))) }
            }.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                AppIconImage(a, 38.dp, s.iconShape)
                Spacer(Modifier.width(12.dp))
                Text(a.label, color = Ui.Ink, fontSize = 15.sp, modifier = Modifier.weight(1f))
                Box(Modifier.size(22.dp).clip(CircleShape).background(if (on) LocalAccent.current else Color(0x33FFFFFF)), contentAlignment = Alignment.Center) {
                    if (on) Icon(Icons.Rounded.Check, null, tint = Color.White, modifier = Modifier.size(15.dp))
                }
            }
        }
    }
}
