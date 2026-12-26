package com.nortch.app.data

import org.json.JSONArray
import org.json.JSONObject

/*
 * Everything you can set in Nortch, saved as one JSON document (Prefs.kt).
 * Unknown or missing fields fall back to the defaults below, so older saved
 * settings always load.
 */

data class DockSettings(
    val apps: List<String> = emptyList(),
    /** Icons per dock page (more apps → swipe the dock). */
    val perPage: Int = 5,
    val iconSize: Int = 54,
    /** "glass" | "solid" | "gradient" | "outline" | "none" */
    val style: String = "glass",
    /** Background colour (solid / outline / gradient start), "#RRGGBB". */
    val color: String = "#1C1C1E",
    /** Gradient end colour. */
    val color2: String = "#3A3A5C",
    val opacity: Float = 0.55f,
    val radius: Int = 30,
    val padding: Int = 10,
    /** Space between icons. */
    val gap: Int = 6,
    val bottomMargin: Int = 14,
    val sideMargin: Int = 14,
    val fullWidth: Boolean = false,
    val labels: Boolean = false,
    /** Slide a finger along the dock and the icons grow under it, like a Mac. */
    val magnify: Boolean = true,
    val magnifyAmount: Float = 1.35f,
    /** "count" | "dot" | "off" — unread notifications on the icons. */
    val badges: String = "count",
    val haptics: Boolean = true,
    val bounce: Boolean = true,
    val searchButton: Boolean = false,
    val drawerButton: Boolean = false,
    /** Album-art colours on the dock while music plays. */
    val albumTint: Boolean = false,
    val shadow: Boolean = true,
    /** A thin light edge around the dock. */
    val border: Boolean = true,
    /** "same" (as the home screen) or one of the icon shapes. */
    val iconShape: String = "same",
    /** Dots under the dock when it has more than one page. */
    val pageDots: Boolean = true,
    /** Hide the dock on the widgets page. */
    val hideOnWidgets: Boolean = false,
)

data class IslandSettings(
    val enabled: Boolean = true,
    /** Stay on screen when nothing is happening (off: hidden until something happens). */
    val idlePill: Boolean = false,
    /** "notch" (drops from the top edge, grows out of the camera) | "island" (floating pill). */
    val style: String = "notch",
    /** While hidden, tap or swipe down at the camera to open the island. */
    val tapZone: Boolean = true,
    /** Show "Copied" (and keep it in clipboard history) when you copy in any app. */
    val copyMoments: Boolean = true,
    /** Line the island up with the phone's camera hole automatically. */
    val autoPosition: Boolean = true,
    /** Hide while an app is full screen (videos, games). Off by default: some phones report it wrongly. */
    val hideFullscreen: Boolean = false,
    /** Keep a history of what you copy (opened from the island). */
    val clipboard: Boolean = true,
    /** Swipe the music island left/right for next/previous song. */
    val swipeTracks: Boolean = true,
    /** Apps pinned in the island's Apps tab. */
    val apps: List<String> = emptyList(),
    /** A thin light edge, so the black island shows on dark screens too. */
    val outline: Boolean = true,
    /** Sit just below the status bar instead of around the camera. */
    val lower: Boolean = false,
    /** How the island is shown: "auto" | "overlay" (Display over other apps) | "accessibility". */
    val mode: String = "auto",
    /** Calls (answer / decline, call timer) and timers in the island. */
    val calls: Boolean = true,
    val timers: Boolean = true,
    /** The island's own timer buzzes as well as rings. */
    val timerBuzz: Boolean = true,
    val width: Int = 118,
    val height: Int = 34,
    val offsetY: Int = 8,
    val offsetX: Int = 0,
    val liveLyrics: Boolean = true,
    val hud: Boolean = true,
    /** Volume buttons show the island instead of Android's volume popup. */
    val replaceVolume: Boolean = true,
    val charging: Boolean = true,
    val screenshots: Boolean = true,
    val notifications: Boolean = true,
    val downloads: Boolean = true,
    val hideLandscape: Boolean = true,
    val beatGlow: Boolean = true,
    /** Keep your last 100 notifications in the island (on this phone only). */
    val history: Boolean = true,
    /** Real liquid glass (beta): the cards blur and bend moving light behind them. */
    val realGlass: Boolean = false,
    /** Show messages from silenced apps and during Do Not Disturb too (the island may be all you look at). */
    val alertsAlways: Boolean = true,
    /** Several messages from one chat: "calm" (one popup, then quiet for half a minute) | "once" (one until you read it) | "every". */
    val chatPopups: String = "calm",
    /** Unlocking shows a face that turns into a tick. */
    val unlockAnim: Boolean = true,
    /** Earbuds, headphones and speakers: a word when they connect or go. */
    val devices: Boolean = true,
    /** See-through glass: the open island shows the screen behind it (needs screen capture). */
    val seeThrough: Boolean = false,
    /** Swipe down from the top to open it, in any app: "camera" (just there) | "middle" | "top" (the whole top). */
    val pullArea: String = "middle",
    /** Also swipe down along the left or right edge of the screen, in any app. */
    val pullEdges: Boolean = false,
    /** What a swipe down opens: "island" | "search" (with the keyboard ready, like iPhone). */
    val pullOpens: String = "island",
)

data class MusicSettings(
    /** "auto" or an app's package name (e.g. com.spotify.music) to follow only that app. */
    val source: String = "auto",
    val lyrics: Boolean = true,
    /** "latin" (Tanglish) | "mixed" (Tamil + English) | "native" | "both" */
    val script: String = "auto",
    val eq: String = "flat",
    val smooth: Boolean = false,
    val shuffle: Boolean = false,
    /** "off" | "all" | "one" */
    val repeat: String = "all",
    val floating: Boolean = false,
    val floatingLocked: Boolean = false,
    /** "glass" | "clear" | "colour" */
    val floatingLook: String = "glass",
    val floatingNext: Boolean = true,
    val vinyl: Boolean = false,
    /** "cinematic" | "scroll" */
    val lyricsStyle: String = "cinematic",
    val visualizer: Boolean = true,
)

data class WidgetItem(
    val id: String,
    val kind: String,
    /** "small" | "medium" | "large" */
    val size: String = "medium",
    val opts: Map<String, String> = emptyMap(),
)

/** A folder of apps on the home screen or in the dock ("folder:<id>" in a list of apps). */
data class Folder(val id: String, val name: String, val apps: List<String>)

data class Settings(
    /** "dark" | "light" | "system" */
    val theme: String = "dark",
    /** "blue" … "graphite", "album" (follows the album art), "wallpaper" (Material You on Android 12+) */
    val accent: String = "blue",
    /** A football club's colours over everything: "" (off), one of [Clubs.list], or "own" (the four below). */
    val club: String = "",
    val clubName: String = "",
    val clubMain: String = "#C8102E",
    val clubSecond: String = "#FFFFFF",
    val clubKit: String = "stripes",
    /** The Real Madrid design: "home" (white) | "away" (black) | "gold". */
    val kit: String = "home",
    /** Your name and number on its shirts. */
    val shirtName: String = "Cris",
    val shirtNumber: String = "7",
    /** The design's black and white app icons, inside the island. */
    val kitIcons: Boolean = true,
    /** "clear" | "normal" | "frosted" */
    val glass: String = "normal",
    /** "system" | "circle" | "squircle" | "rounded" | "square" | "teardrop" */
    val iconShape: String = "squircle",
    /** "normal" | "themed" (one-colour icons in the accent colour, Android 13+) */
    val iconTheme: String = "normal",
    val iconPack: String = "",
    val homeIconSize: Int = 56,
    val homeColumns: Int = 4,
    val homeRows: Int = 5,
    val homeLabels: Boolean = true,
    val homeApps: List<String> = emptyList(),
    val folders: List<Folder> = emptyList(),
    val hidden: List<String> = emptyList(),
    /** First home page shows the widgets. */
    val widgetsPage: Boolean = true,
    val dock: DockSettings = DockSettings(),
    val widgets: List<WidgetItem> = DEFAULT_WIDGETS,
    val island: IslandSettings = IslandSettings(),
    val music: MusicSettings = MusicSettings(),
    val city: String = "",
    val fahrenheit: Boolean = false,
    val clock24: Boolean = false,
    /** Darken the wallpaper a little so icons and text stand out (0–0.6). */
    val wallpaperDim: Float = 0f,
    /** "search" | "notifications" | "none" */
    val swipeDown: String = "search",
    /** "drawer" | "search" */
    val swipeUp: String = "drawer",
    /** "lock" | "none" */
    val doubleTap: String = "lock",
    /** "grid" | "list" */
    val drawerStyle: String = "grid",
    val checkUpdates: Boolean = true,
    val onboarded: Boolean = false,
) {
    fun folder(id: String) = folders.firstOrNull { it.id == id }

    fun toJson(): JSONObject = JSONObject().apply {
        put("theme", theme); put("accent", accent); put("glass", glass)
        put("club", club); put("clubName", clubName); put("clubMain", clubMain); put("clubSecond", clubSecond); put("clubKit", clubKit); put("kit", kit); put("shirtName", shirtName); put("shirtNumber", shirtNumber); put("kitIcons", kitIcons); put("iconShape", iconShape); put("iconTheme", iconTheme)
        put("iconPack", iconPack); put("homeIconSize", homeIconSize); put("homeColumns", homeColumns); put("homeRows", homeRows)
        put("homeLabels", homeLabels); put("homeApps", JSONArray(homeApps)); put("hidden", JSONArray(hidden)); put("widgetsPage", widgetsPage)
        put("folders", JSONArray().apply {
            folders.forEach { f -> put(JSONObject().put("id", f.id).put("name", f.name).put("apps", JSONArray(f.apps))) }
        })
        put("dock", JSONObject().apply {
            val d = dock
            put("apps", JSONArray(d.apps)); put("perPage", d.perPage); put("iconSize", d.iconSize); put("style", d.style)
            put("color", d.color); put("color2", d.color2); put("opacity", d.opacity.toDouble()); put("radius", d.radius)
            put("padding", d.padding); put("gap", d.gap); put("bottomMargin", d.bottomMargin); put("sideMargin", d.sideMargin)
            put("fullWidth", d.fullWidth); put("labels", d.labels); put("magnify", d.magnify); put("magnifyAmount", d.magnifyAmount.toDouble())
            put("badges", d.badges); put("haptics", d.haptics); put("bounce", d.bounce); put("searchButton", d.searchButton)
            put("drawerButton", d.drawerButton); put("albumTint", d.albumTint); put("shadow", d.shadow); put("border", d.border)
            put("iconShape", d.iconShape); put("pageDots", d.pageDots); put("hideOnWidgets", d.hideOnWidgets)
        })
        put("widgets", JSONArray().apply {
            widgets.forEach { w ->
                put(JSONObject().apply {
                    put("id", w.id); put("kind", w.kind); put("size", w.size)
                    put("opts", JSONObject().apply { w.opts.forEach { (k, v) -> put(k, v) } })
                })
            }
        })
        put("island", JSONObject().apply {
            val i = island
            put("enabled", i.enabled); put("showIdle", i.idlePill); put("style", i.style); put("tapZone", i.tapZone); put("copy", i.copyMoments); put("width", i.width); put("height", i.height)
            put("autoPosition", i.autoPosition); put("autoHide", i.hideFullscreen); put("clipboard", i.clipboard)
            put("swipeTracks", i.swipeTracks); put("apps", JSONArray(i.apps))
            put("outline", i.outline); put("lower", i.lower); put("mode", i.mode); put("calls", i.calls); put("timers", i.timers)
            put("offsetY", i.offsetY); put("offsetX", i.offsetX); put("liveLyrics", i.liveLyrics); put("hud", i.hud)
            put("replaceVolume", i.replaceVolume); put("charging", i.charging); put("screenshots", i.screenshots)
            put("notifications", i.notifications); put("downloads", i.downloads); put("hideLandscape", i.hideLandscape)
            put("beatGlow", i.beatGlow); put("history", i.history); put("realGlass", i.realGlass); put("alertsAlways", i.alertsAlways); put("chatPopups", i.chatPopups); put("unlockAnim", i.unlockAnim); put("devices", i.devices); put("timerBuzz", i.timerBuzz); put("seeThrough", i.seeThrough); put("pullArea", i.pullArea); put("pullEdges", i.pullEdges); put("pullOpens", i.pullOpens)
        })
        put("music", JSONObject().apply {
            val m = music
            put("source", m.source); put("lyrics", m.lyrics); put("script", m.script); put("letters", 2); put("eq", m.eq); put("smooth", m.smooth)
            put("shuffle", m.shuffle); put("repeat", m.repeat); put("floating", m.floating); put("floatingLocked", m.floatingLocked)
            put("floatingLook", m.floatingLook); put("floatingNext", m.floatingNext); put("vinyl", m.vinyl)
            put("lyricsStyle", m.lyricsStyle); put("visualizer", m.visualizer)
        })
        put("city", city); put("fahrenheit", fahrenheit); put("clock24", clock24); put("wallpaperDim", wallpaperDim.toDouble())
        put("swipeDown", swipeDown); put("swipeUp", swipeUp); put("doubleTap", doubleTap); put("drawerStyle", drawerStyle)
        put("checkUpdates", checkUpdates); put("onboarded", onboarded)
    }

    companion object {
        val DEFAULT_WIDGETS = listOf(
            WidgetItem("clock", "digital", "medium"),
            WidgetItem("music", "music", "medium"),
            WidgetItem("weather", "weather", "small"),
            WidgetItem("battery", "battery", "small"),
            WidgetItem("notes", "notes", "medium"),
        )

        fun fromJson(text: String?): Settings {
            if (text.isNullOrBlank()) return Settings()
            return try {
                val o = JSONObject(text)
                val d = o.optJSONObject("dock") ?: JSONObject()
                val i = o.optJSONObject("island") ?: JSONObject()
                val m = o.optJSONObject("music") ?: JSONObject()
                val dd = DockSettings()
                val di = IslandSettings()
                val dm = MusicSettings()
                val def = Settings()
                Settings(
                    theme = o.optString("theme", def.theme),
                    accent = o.optString("accent", def.accent),
                    club = o.optString("club", def.club),
                    clubName = o.optString("clubName", def.clubName),
                    clubMain = o.optString("clubMain", def.clubMain),
                    clubSecond = o.optString("clubSecond", def.clubSecond),
                    clubKit = o.optString("clubKit", def.clubKit),
                    kit = o.optString("kit", def.kit),
                    shirtName = o.optString("shirtName", def.shirtName),
                    shirtNumber = o.optString("shirtNumber", def.shirtNumber),
                    kitIcons = o.optBoolean("kitIcons", def.kitIcons),
                    glass = o.optString("glass", def.glass),
                    iconShape = o.optString("iconShape", def.iconShape),
                    iconTheme = o.optString("iconTheme", def.iconTheme),
                    iconPack = o.optString("iconPack", def.iconPack),
                    homeIconSize = o.optInt("homeIconSize", def.homeIconSize).coerceIn(36, 84),
                    homeColumns = o.optInt("homeColumns", def.homeColumns).coerceIn(3, 7),
                    homeRows = o.optInt("homeRows", def.homeRows).coerceIn(3, 8),
                    homeLabels = o.optBoolean("homeLabels", def.homeLabels),
                    homeApps = o.optJSONArray("homeApps").strings(),
                    hidden = o.optJSONArray("hidden").strings(),
                    widgetsPage = o.optBoolean("widgetsPage", def.widgetsPage),
                    folders = o.optJSONArray("folders")?.let { arr ->
                        (0 until arr.length()).mapNotNull { idx ->
                            val f = arr.optJSONObject(idx) ?: return@mapNotNull null
                            Folder(f.optString("id"), f.optString("name", "Folder"), f.optJSONArray("apps").strings())
                        }.filter { it.id.isNotEmpty() }
                    } ?: emptyList(),
                    dock = DockSettings(
                        apps = d.optJSONArray("apps").strings(),
                        perPage = d.optInt("perPage", dd.perPage).coerceIn(3, 8),
                        iconSize = d.optInt("iconSize", dd.iconSize).coerceIn(36, 80),
                        style = d.optString("style", dd.style),
                        color = d.optString("color", dd.color),
                        color2 = d.optString("color2", dd.color2),
                        opacity = d.optDouble("opacity", dd.opacity.toDouble()).toFloat().coerceIn(0f, 1f),
                        radius = d.optInt("radius", dd.radius).coerceIn(0, 60),
                        padding = d.optInt("padding", dd.padding).coerceIn(0, 30),
                        gap = d.optInt("gap", dd.gap).coerceIn(0, 30),
                        bottomMargin = d.optInt("bottomMargin", dd.bottomMargin).coerceIn(0, 80),
                        sideMargin = d.optInt("sideMargin", dd.sideMargin).coerceIn(0, 80),
                        fullWidth = d.optBoolean("fullWidth", dd.fullWidth),
                        labels = d.optBoolean("labels", dd.labels),
                        magnify = d.optBoolean("magnify", dd.magnify),
                        magnifyAmount = d.optDouble("magnifyAmount", dd.magnifyAmount.toDouble()).toFloat().coerceIn(1f, 2f),
                        badges = d.optString("badges", dd.badges),
                        haptics = d.optBoolean("haptics", dd.haptics),
                        bounce = d.optBoolean("bounce", dd.bounce),
                        searchButton = d.optBoolean("searchButton", dd.searchButton),
                        drawerButton = d.optBoolean("drawerButton", dd.drawerButton),
                        albumTint = d.optBoolean("albumTint", dd.albumTint),
                        shadow = d.optBoolean("shadow", dd.shadow),
                        border = d.optBoolean("border", dd.border),
                        iconShape = d.optString("iconShape", dd.iconShape),
                        pageDots = d.optBoolean("pageDots", dd.pageDots),
                        hideOnWidgets = d.optBoolean("hideOnWidgets", dd.hideOnWidgets),
                    ),
                    widgets = o.optJSONArray("widgets")?.let { arr ->
                        (0 until arr.length()).mapNotNull { idx ->
                            val w = arr.optJSONObject(idx) ?: return@mapNotNull null
                            val opts = w.optJSONObject("opts")
                            WidgetItem(
                                id = w.optString("id"),
                                kind = w.optString("kind"),
                                size = w.optString("size", "medium"),
                                opts = opts?.keys()?.asSequence()?.associateWith { k -> opts.optString(k) } ?: emptyMap(),
                            )
                        }.filter { it.id.isNotEmpty() && it.kind.isNotEmpty() }
                    } ?: DEFAULT_WIDGETS,
                    island = IslandSettings(
                        enabled = i.optBoolean("enabled", di.enabled),
                        idlePill = i.optBoolean("showIdle", di.idlePill),
                        style = i.optString("style", di.style),
                        tapZone = i.optBoolean("tapZone", di.tapZone),
                        copyMoments = i.optBoolean("copy", di.copyMoments),
                        autoPosition = i.optBoolean("autoPosition", di.autoPosition),
                        hideFullscreen = i.optBoolean("autoHide", di.hideFullscreen),
                        clipboard = i.optBoolean("clipboard", di.clipboard),
                        swipeTracks = i.optBoolean("swipeTracks", di.swipeTracks),
                        apps = i.optJSONArray("apps").strings(),
                        outline = i.optBoolean("outline", di.outline),
                        lower = i.optBoolean("lower", di.lower),
                        mode = i.optString("mode", di.mode),
                        calls = i.optBoolean("calls", di.calls),
                        timers = i.optBoolean("timers", di.timers),
                        width = i.optInt("width", di.width).coerceIn(70, 220),
                        height = i.optInt("height", di.height).coerceIn(24, 50),
                        offsetY = i.optInt("offsetY", di.offsetY).coerceIn(0, 80),
                        offsetX = i.optInt("offsetX", di.offsetX).coerceIn(-200, 200),
                        liveLyrics = i.optBoolean("liveLyrics", di.liveLyrics),
                        hud = i.optBoolean("hud", di.hud),
                        replaceVolume = i.optBoolean("replaceVolume", di.replaceVolume),
                        charging = i.optBoolean("charging", di.charging),
                        screenshots = i.optBoolean("screenshots", di.screenshots),
                        notifications = i.optBoolean("notifications", di.notifications),
                        downloads = i.optBoolean("downloads", di.downloads),
                        hideLandscape = i.optBoolean("hideLandscape", di.hideLandscape),
                        beatGlow = i.optBoolean("beatGlow", di.beatGlow),
                        history = i.optBoolean("history", di.history),
                        realGlass = i.optBoolean("realGlass", di.realGlass),
                        alertsAlways = i.optBoolean("alertsAlways", di.alertsAlways),
                        chatPopups = i.optString("chatPopups", di.chatPopups),
                        unlockAnim = i.optBoolean("unlockAnim", di.unlockAnim),
                        devices = i.optBoolean("devices", di.devices),
                        timerBuzz = i.optBoolean("timerBuzz", di.timerBuzz),
                        seeThrough = i.optBoolean("seeThrough", di.seeThrough),
                        pullArea = i.optString("pullArea", di.pullArea),
                        pullEdges = i.optBoolean("pullEdges", di.pullEdges),
                        pullOpens = i.optString("pullOpens", di.pullOpens),
                    ),
                    music = MusicSettings(
                        source = m.optString("source", dm.source),
                        lyrics = m.optBoolean("lyrics", dm.lyrics),
                        // (3.1: "Automatic" is new. It keeps Tamil in Tamil, so the old "English letters" default becomes it.)
                        script = m.optString("script", dm.script).let { if (m.optInt("letters") < 2 && (it == "latin" || it == "native")) "auto" else it },
                        eq = m.optString("eq", dm.eq),
                        smooth = m.optBoolean("smooth", dm.smooth),
                        shuffle = m.optBoolean("shuffle", dm.shuffle),
                        repeat = m.optString("repeat", dm.repeat),
                        floating = m.optBoolean("floating", dm.floating),
                        floatingLocked = m.optBoolean("floatingLocked", dm.floatingLocked),
                        floatingLook = m.optString("floatingLook", dm.floatingLook),
                        floatingNext = m.optBoolean("floatingNext", dm.floatingNext),
                        vinyl = m.optBoolean("vinyl", dm.vinyl),
                        lyricsStyle = m.optString("lyricsStyle", dm.lyricsStyle),
                        visualizer = m.optBoolean("visualizer", dm.visualizer),
                    ),
                    city = o.optString("city", def.city),
                    fahrenheit = o.optBoolean("fahrenheit", def.fahrenheit),
                    clock24 = o.optBoolean("clock24", def.clock24),
                    wallpaperDim = o.optDouble("wallpaperDim", 0.0).toFloat().coerceIn(0f, 0.6f),
                    swipeDown = o.optString("swipeDown", def.swipeDown),
                    swipeUp = o.optString("swipeUp", def.swipeUp),
                    doubleTap = o.optString("doubleTap", def.doubleTap),
                    drawerStyle = o.optString("drawerStyle", def.drawerStyle),
                    checkUpdates = o.optBoolean("checkUpdates", def.checkUpdates),
                    onboarded = o.optBoolean("onboarded", def.onboarded),
                )
            } catch (_: Exception) {
                Settings()
            }
        }

        private fun JSONArray?.strings(): List<String> =
            if (this == null) emptyList() else (0 until length()).mapNotNull { optString(it).takeIf { s -> s.isNotEmpty() } }
    }
}
