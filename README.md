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
- `Nortch_1.1.0_x64-setup.exe` / `.msi`: installers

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
| Resting | small pill with the time |
| Music playing | grows sideways: album art on the left, live waveform on the right (in the art's colour) |
| Music paused | stays stretched for a few seconds, then goes back to resting |
| Timer running | orange timer icon + countdown |
| Music **and** timer | the timer splits off into its own little circle, like on iPhone |
| Point at it | opens into the full bar. Switch with **Music · Timer · Clock** at the bottom, or scroll over it |
| Timer done | "Timer · Done" alert with Repeat / Stop and a chime |

The music player's play/pause button morphs between the two shapes. Album art and titles animate when the song changes, long titles scroll, and you can drag the progress bar to seek.

## The dock

- **Click** an app to open it. If it's already open, its window comes to the front.
- **Right-click** an icon for: Open, Move Left / Right, **Remove from Dock**, Dock Settings…
- The **Start** button (four blue panes) opens the Windows Start menu.
- If an app can't be opened, its icon shakes. The reason is written to `%APPDATA%\com.nortch.app\nortch.log`.

## Settings window

Opening **Nortch** from the Start menu opens its Settings window. If Nortch is already running, it brings that window up; it does not open twice. "Start with Windows" starts it quietly, without the window. You can also get there from the tray menu (**Settings…**).

- **General:** Automatic / Light / Dark, show or hide the island and dock, Start with Windows, Quit.
- **Dock:** icon size, magnification, and the list of apps. Drag to reorder, **–** to remove. **Add App** lists every installed app, Store apps included, with search. You can also **Add Website**, **Add Divider**, or **Reset** to the defaults.
- **Dynamic Island:** 24-hour clock, album-art colour, timer sound.

## Using it

- **Tray icon** (near the clock): Settings…, show/hide Island or Dock, **Appearance**, *Start with Windows*, *Reload*, *Quit*.
- **Tip:** turn on *Settings → Personalization → Taskbar → Automatically hide the taskbar*. The dock sits just above the taskbar, so with it hidden the dock sits at the bottom edge of the screen like on a Mac.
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
│       ├── launcher.rs         # launch, bring a running app forward, Start key, process list
│       ├── placement.rs        # top-centre / bottom-centre positioning, DPI aware
│       ├── assets.rs           # nortch:// protocol: icons, album art, wallpaper (+ its fit mode)
│       ├── config.rs           # config.json schema + defaults
│       └── win.rs              # registry helper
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
