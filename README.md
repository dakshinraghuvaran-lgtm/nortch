# Nortch: Dynamic Island + macOS Dock for Windows

One Tauri app (`nortch.exe`) that runs **two transparent, always-on-top, click-through windows**:

| Surface | Where | What |
|---|---|---|
| **Dynamic Island** | top centre | iPhone-style island showing **real Now Playing** (Spotify, YouTube in any browser, Apple Music…) with album art, an art-tinted waveform/progress bar, and working play/pause/skip/seek; plus a timer and clock |
| **Dock** | bottom centre | The macOS dock: frosted bar, **your apps' real icons**, magnification, labels, running dots, and bounce on launch. Clicking a running app brings its window to the front |

Light and dark mode follow Windows (*Settings → Personalization → Colors → app mode*). You can override this from the tray under **Appearance**.

## Get the .exe

**Easiest:** every push builds on GitHub Actions (`.github/workflows/build-windows.yml`). Open the repo's **Actions** tab, open the latest *Build Windows app* run, and download the **Nortch-windows** artifact. It contains:

- `nortch.exe`: the app itself, runs as-is (needs the WebView2 runtime, which Windows 11 already has)
- `Nortch_1.7.0_x64-setup.exe` / `.msi`: installers

**Build it yourself on Windows:**
```powershell
# one-time: Rust (https://rustup.rs), Node 20+, and the MSVC C++ build tools
npm install
npm run app:dev      # run with hot reload
npm run app:build    # → src-tauri/target/release/nortch.exe + installers
```

`npm run dev` alone opens a **browser preview** of both surfaces with demo music. It has a Light/Dark switch in the corner.

## The island

| State | Looks like |
|---|---|
| Resting | small pill with the time (plus a Shelf count when it holds files) |
| Music playing | grows sideways: album art on the left, live waveform on the right (in the art's colour) |
| Music paused | stays stretched for a few seconds, then goes back to resting |
| Timer running | orange timer icon + countdown |
| Music **and** timer | the timer splits off into its own little circle, like on iPhone |
| Point at it | opens into the full bar. Switch with **Music · Shelf · Timer · Clock** at the bottom, or scroll over it |
| Files dragged near it | opens a drop zone. Drop to put them on the **Shelf** |
| Alerts | Timer done (Repeat / Stop + chime), **Charging** when you plug in, **Low Battery** at 20 % and 10 %, files added |

**Shelf:** files you drop on the island stay there until you remove them or shut down. Nortch keeps links to the originals and never copies or moves the files themselves.
- Click a file to open it.
- **Drag it out** into Explorer, a chat or an email.
- **Copy all**, then paste anywhere.
- Hover a file to show it in its folder or remove it.

The music player's play/pause button morphs between the two shapes. Album art and titles animate when the song changes, long titles scroll, and you can drag the progress bar to seek.

## The dock

- **Resting pill:** when you're not using the dock, it shrinks to Start plus a few apps. When the pointer comes near, it grows into the full dock.
- **On the desktop:** windows cover the dock, like the desktop. A maximized app hides it, and a window over part of it hides just that part. **Push the pointer to the bottom edge** and the dock comes up over everything. It goes back when you move away. You can also make it stay on top (Settings → Dock).
- **Click** an app to open it. If it's already open, its window comes to the front.
- **Right-click** for: Open, Quit, Move Left / Right, **Move to Folder** (or a new folder), Ungroup, **Remove from Dock**, Dock Settings…
- **Folders** show their apps on the icon, like iPhone, and open as a grid above the dock.
- **Open apps** that aren't pinned appear after a divider, like on a Mac. Right-click → **Keep in Dock**.
- **Start**, **Task View**, **Show Desktop** and **App Library** buttons.
- **Websites** open in their own window (Edge app mode: no tabs or address bar).
- If an app can't be opened, its icon shakes. The reason is written to `%APPDATA%\com.nortch.app\nortch.log`.

**Minimize into the Dock (beta, Settings → Dock):** a minimizing window shrinks into its dock icon, like a Mac. While this is on, Windows' own minimize animation is off. It's restored when you turn the option off or quit Nortch. Closing a window can't be animated: Windows destroys the window before anything else can capture it.

**Hide the Windows taskbar (Settings → Dock):** hides the taskbar completely, so the dock and its Start button replace it. The taskbar comes back when you turn this off or quit Nortch, and the next time Nortch starts after a crash.

## App Library

Click the App Library button in the dock (or pick it in the tray). It's a full-screen view of every installed app, Store apps included, grouped into category folders like the iPhone App Library. Start typing to search, and press **Enter** to open the first match. **Esc** or a click outside closes it.

## Widgets

Settings → **Widgets** has a gallery with a live preview of every widget. Click **Add** to put one on your desktop. You can add the same one more than once, for example two notes. Use **Customize** to change a widget's colours, cities, title or date. The widgets are:

| Widget | What it shows |
|---|---|
| Digital Clock | time on a colour gradient, with a seconds bar (8 colour themes) |
| Analog Clock | smooth sweeping second hand (light, dark or glass face) |
| World Clock | three cities of your choice, with day/night faces |
| Date / Calendar | today's date, or the month |
| Weather / Forecast | now, and the next six hours (set your city) |
| Now Playing | what's playing, with album art and controls; click the art to open the app |
| System / CPU & Memory / Battery | rings, a live graph, and a battery ring |
| Notes | sticky notes in 5 paper colours |
| Daily Quote | a new Bhagavad Gita or motivation quote each day |
| Day & Year | how far through the day, month and year you are |
| Countdown | days left until your own date |
| Photo | your wallpaper, slowly drifting |
| Focus Timer | a 25-minute focus timer |

Drag a widget to move it, and right-click to remove it. Widgets sit on the desktop, so app windows cover them.

## Settings window

Opening **Nortch** from the Start menu opens its Settings window. If Nortch is already running, it brings that window up; it does not open twice. "Start with Windows" starts it quietly, without the window. You can also get there from the tray menu (**Settings…**).

- **General:** Automatic / Light / Dark, show or hide the island and dock, Start with Windows, Quit.
- **Dock:** size, magnification, and the behaviour options above. The app list supports drag to reorder, **–** to remove, folders, and **Add App** (every installed app, with search). You can also **Add Website**, **New Folder**, **Add Divider**, or **Reset**.
- **Dynamic Island:** 24-hour clock, album-art colour, timer sound.
- **Widgets:** turn them on or off, add or remove each one, set the weather city and °F.

## New features (Settings → New features)

Desktop widgets, the dock behind windows, open apps in the dock, dropping files on the island, minimize-into-the-dock and hiding the taskbar are **off to start with**. Turn them on one at a time. If Nortch then fails to start, it switches that feature off again by itself and says so in Settings.

## If something doesn't work

- Settings → General → **Open log folder** opens `%APPDATA%\com.nortch.app`. **`nortch.log`** there records every start step, crashes, page errors and apps that wouldn't open. Send it along with any bug report.
- **Safe mode:** if Nortch doesn't finish starting, the next start skips the riskier features. The dock stays on top, and the widgets, minimize effect and taskbar hiding are paused. Settings shows a notice with **Restart Nortch normally**.
- If Nortch seems stuck, close it in Task Manager (**Ctrl + Shift + Esc** → Nortch → End task) and open it again. When it starts, Nortch also ends an earlier copy of itself that has stopped responding.

## Using it

- **Tray icon** (near the clock): Settings…, App Library, show/hide Island, Dock or Widgets, **Appearance**, *Start with Windows*, *Reload*, *Quit*.
- Everything in the Settings window is saved to `%APPDATA%\com.nortch.app\config.json`. You can also edit that file by hand (Settings → General → *Open config file*), then pick *Reload* in the tray.

### config.json

```jsonc
{
  "theme": "system",              // system | light | dark
  "island": { "use24h": false, "adaptiveColor": true, "chime": true },
  "dock": {
    "iconSize": 50,
    "magnification": 1.75,        // 1 = off
    "apps": [
      { "id": "chrome", "name": "Google Chrome", "icon": "auto", "target": "chrome.exe", "process": "chrome.exe" },
      { "id": "spotify", "name": "Spotify", "icon": "auto", "target": "spotify:", "process": "Spotify.exe",
        "iconSource": "shell:AppsFolder\\SpotifyAB.SpotifyMusic_zpdnekdrzrea0!Spotify" },
      { "id": "x", "name": "X", "icon": "auto", "symbol": "at", "target": "https://x.com" },
      { "id": "sep", "kind": "separator" },
      { "id": "mine", "name": "My App", "icon": "C:\\icons\\myapp.png", "target": "C:\\Apps\\MyApp.exe", "args": "--flag" }
    ]
  },
  "wallpaper": null               // image the dock's frosted glass samples; null = your Windows wallpaper
}
```

- `target`: an `.exe` name or path, a folder, a URL, or a URI such as `ms-settings:`, `spotify:` or `shell:Downloads`. `%ENV%` variables are expanded. `fallback` is opened instead if `target` fails.
- `icon`:
  - `"auto"` takes the app's real Windows icon. It is found from the `target` (App Paths, the protocol handler, or `shell:` folders) or from `iconSource`. `iconSource` takes shell parsing names separated by `|`, e.g. `shell:AppsFolder\<AppUserModelID>` for Store apps; run `Get-StartApps` in PowerShell to list AppUserModelIDs.
  - It can also be a path to your own image file.
  - If no icon is found (for example, for a website), a macOS-style `symbol` tile is drawn instead: `globe camera at chat music folder terminal code notes calc image settings download trash mail video slides app`.
- `process`: the executable name(s) of the running app, separated by `|`. They show the dot under the icon, and a click brings that app's window forward instead of starting it again.

## Folder structure

```
nortch/
├── index.html, package.json, vite.config.js
├── src/
│   ├── App.jsx                 # picks Island or Dock from the window label; theme
│   ├── index.css               # Tailwind v4, Apple system colours, dock material, animations
│   ├── components/
│   │   ├── Island.jsx          # resting / activity / split bubble / open panels / alert
│   │   ├── IslandMedia.jsx     # Now Playing: morphing play/pause, art, waveform, scrubber
│   │   ├── IslandShelf.jsx     # Shelf: drop zone, files, drag out / copy / open
│   │   ├── Library.jsx         # App Library + dock folder grid
│   │   ├── Widgets.jsx         # desktop widgets
│   │   ├── Settings.jsx        # settings window: appearance, dock editor, island options
│   │   ├── Dock.jsx            # magnification, labels, running dots, launch + activate
│   │   ├── DockIcon.jsx        # real icon, or Big Sur-style symbol tile
│   │   └── GlassBackdrop.jsx   # wallpaper-sampled frosted glass
│   ├── hooks/
│   │   ├── useNowPlaying.js    # system media session (+ demo queue in the browser)
│   │   ├── useArtColor.js      # dominant album-art colour → accent + tint
│   │   ├── useTimer.js, useClock.js, useTheme.js
│   │   └── useHitArea.js       # reports the shape rect to Rust, gets hover back
│   └── lib/                    # tauri bridge, config defaults, preview wallpaper
├── src-tauri/
│   ├── tauri.conf.json         # two transparent, frameless, always-on-top, hidden-from-taskbar windows
│   └── src/
│       ├── lib.rs              # setup, settings window, tray, dock right-click menu, single instance
│       ├── hit_test.rs         # click-through: cursor poll → set_ignore_cursor_events
│       ├── media.rs            # Now Playing via Windows media sessions (GSMTC) + controls
│       ├── icons.rs            # 256 px icon extraction (IShellItemImageFactory) → PNG
│       ├── apps.rs             # installed apps list (shell:AppsFolder) + their icons
│       ├── log.rs              # nortch.log
│       ├── shelf.rs            # Shelf files, drag-out (OLE), copy (clipboard)
│       ├── genie.rs            # minimize-into-the-dock animation (DWM thumbnails)
│       ├── system.rs           # CPU / memory / battery / disk
│       ├── win.rs              # Win32: z-order on the desktop, app windows, taskbar, keys
│       ├── launcher.rs         # launch, bring a running app forward, Start key, process list
│       ├── placement.rs        # top-centre / bottom-centre positioning, DPI aware
│       ├── assets.rs           # nortch:// protocol: icons, album art, wallpaper (+ its fit mode)
│       ├── config.rs           # config.json schema + defaults
├── dock/MacOSDock.tsx          # reference: original dock magnification component
└── resources/…/component.tsx   # reference: original Dynamic Island component
```

## How the tricky parts work

**Click-through:** this uses the same architecture as [andrealo20/crest](https://github.com/andrealo20/crest), re-implemented for this app. Tauri can only make a *whole* window ignore the mouse. So each page measures its visible shape every frame and sends that rect to Rust (`set_hit_rect`). A Rust thread polls the cursor at about 60 Hz with Win32 `GetCursorPos` and calls `set_ignore_cursor_events(false)` only while the cursor is over the shape. Clicks anywhere else go to the desktop or app below. A click-through WebView receives no mouse events, so Rust also sends `hit://hover` to drive the island's expand-on-hover.

**Now Playing:** this reads Windows' *System Media Transport Controls*, the same source as the volume flyout's media card. It works with any app that reports there. Album art is served to the page from memory, and the page picks its most characteristic colour to tint the waveform, progress bar and background. The position is extrapolated smoothly between updates.

**Magnification:** this is the macOS cosine curve from `dock/MacOSDock.tsx`: `scale = 1 + (max−1)·(1+cos(π·d/R))/2`, measured against the unscaled layout so the growing bar doesn't feed back into it.

**Frosted dock:** CSS `backdrop-filter` in a transparent WebView2 window can't see the desktop. So the page rebuilds your wallpaper exactly as Windows lays it out (fill, fit, stretch, center, tile or span, plus the background colour, all read from the registry). It blurs that image once and shows the slice that sits behind the dock. When an app window is behind the dock, the glass still shows the wallpaper, not that window.

## Licence notes

`hit_test.rs` re-implements an approach used by crest (GPL-3.0). No crest code is copied. Symbol icons are lucide (ISC), and the font is Inter (OFL). App icons shown in the dock are extracted at runtime from your own installed apps and are not shipped with Nortch.
