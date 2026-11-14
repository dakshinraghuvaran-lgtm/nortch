# Nortch — Divine Glass Island + Dock for Windows

One Tauri app (`nortch.exe`) that runs **two transparent, always-on-top, click-through windows**:

| Surface | Where | What |
|---|---|---|
| **Island** | top centre | Dynamic-Island pill → hover expands to a live clock, Pomodoro focus timer, music player (mock) |
| **Dock** | bottom centre | macOS-style dock with cosine magnification, gold "running" dots, launch bounce |

Look: deep-purple glass (`bg-purple-900/40` + `backdrop-blur`), gold hairlines and accent glow, Cormorant Garamond for the divine headings — tuned for a lavender Radha-Krishna wallpaper.

## Get the .exe

**Easiest:** every push builds on GitHub Actions (`.github/workflows/build-windows.yml`). Open the repo's **Actions** tab, open the latest *Build Windows app* run, and download the **Nortch-windows** artifact. It contains:

- `nortch.exe`: the app itself, runs as-is (needs the WebView2 runtime, which Windows 11 already has)
- `Nortch_1.0.0_x64-setup.exe` / `.msi`: installers

**Build it yourself on Windows:**
```powershell
# one-time: Rust (https://rustup.rs), Node 20+, and the MSVC C++ build tools
npm install
npm run app:dev      # run with hot reload
npm run app:build    # → src-tauri/target/release/nortch.exe + installers
```

`npm run dev` alone opens a **browser preview** with both surfaces over a demo wallpaper.

## Using it

- **Tray icon** (near the clock): show/hide Island or Dock, *Edit dock apps…*, *Reload*, *Start with Windows*, *Quit*.
- **Dock apps** live in `%APPDATA%\com.nortch.app\config.json` (created on first run). After you edit it, click *Reload* in the tray.
- **Tip:** turn on *Settings → Personalization → Taskbar → Automatically hide the taskbar*. The dock sits just above the taskbar, so with it hidden the dock sits at the bottom edge of the screen like macOS.

### config.json

```jsonc
{
  "wallpaper": null,            // null = current Windows wallpaper, or "C:\\path\\to\\radha-krishna.jpg"
  "wallpaperFit": null,         // null = Windows' own setting; or fill | fit | stretch | center | tile | span
  "wallpaperBackground": null,  // colour around a "fit" wallpaper; null = Windows' setting
  "island": { "use24h": false, "greeting": "Radhe Radhe", "chime": true },
  "dock": {
    "iconSize": 52,
    "magnification": 1.9,
    "apps": [
      { "id": "chrome", "name": "Chrome", "icon": "globe", "target": "chrome.exe", "process": "chrome.exe" },
      { "id": "claude", "name": "Claude", "icon": "spark",
        "target": "%LOCALAPPDATA%\\AnthropicClaude\\claude.exe", "fallback": "https://claude.ai", "process": "claude.exe" },
      { "id": "sep", "kind": "separator" },
      { "id": "mine", "name": "My App", "icon": "C:\\icons\\myapp.png", "target": "C:\\Apps\\MyApp.exe", "args": "--flag" }
    ]
  }
}
```

- `target`: an `.exe` name or path, a folder, a URL, or a URI such as `ms-settings:`, `spotify:`, `whatsapp:` or `shell:Downloads`. `%ENV%` variables are expanded.
- `fallback`: opened instead if `target` fails (for example, the app isn't installed).
- `process`: the executable name(s) that light the gold running dot. Separate several names with `|`.
- `icon`: one of the built-in gold line icons (`folder globe flame chat camera at music spark slides settings download trash terminal code notes calc image mail game app flute lotus peacock`) or a path to your own `.png`, `.svg`, `.ico`, `.jpg` or `.webp` file. `hue` (0–360) recolours a built-in tile.

## Folder structure

```
nortch/
├── index.html                 # one page; each window renders its own surface
├── package.json / vite.config.js
├── src/
│   ├── main.jsx, App.jsx      # picks Island or Dock from the window label
│   ├── index.css              # Tailwind v4 theme: gold palette, glass layers, animations
│   ├── components/
│   │   ├── Island.jsx         # pill ⇄ expanded (clock · focus · music), alert on timer end
│   │   ├── Dock.jsx           # cosine magnification, tooltips, running dots, launching
│   │   ├── DockIcon.jsx       # glass tile + gold glyph, or custom image
│   │   ├── GlassBackdrop.jsx  # wallpaper-sampled frosted glass + DivineGlass layer stack
│   │   └── DivineGlyphs.jsx   # flute, lotus, peacock feather
│   ├── hooks/
│   │   ├── useHitArea.js      # reports the shape rect to Rust, gets hover back
│   │   ├── useClock.js, useFocusTimer.js, useMusicMock.js
│   └── lib/                   # tauri bridge (+ browser fallbacks), config defaults, demo wallpaper
├── src-tauri/
│   ├── tauri.conf.json        # two transparent, frameless, always-on-top, hidden-from-taskbar windows
│   ├── capabilities/default.json
│   ├── icons/                 # generated from icons/source.svg
│   └── src/
│       ├── lib.rs             # setup, tray, single-instance, autostart
│       ├── hit_test.rs        # click-through: cursor poll → set_ignore_cursor_events
│       ├── placement.rs       # top-centre / bottom-centre positioning, DPI aware
│       ├── assets.rs          # nortch:// protocol: wallpaper + custom icons; wallpaper fit mode
│       ├── launcher.rs        # ShellExecute launch + running-process scan
│       └── config.rs          # config.json schema + defaults
├── dock/MacOSDock.tsx         # reference: original dock magnification component
└── resources/…/component.tsx  # reference: original Dynamic Island component
```

## How the tricky parts work

**Click-through:** this uses the same architecture as [andrealo20/crest](https://github.com/andrealo20/crest), re-implemented for this app. Tauri can only make a *whole* window ignore the mouse. So each page measures its visible shape every frame and sends that rect to Rust (`set_hit_rect`). A Rust thread polls the global cursor at about 60 Hz, using Win32 `GetCursorPos` so it never blocks the UI thread. It calls `set_ignore_cursor_events(false)` only while the cursor is over the shape. Everywhere else, including the gaps between dock icons, around the pill, and above the dock bar, clicks go straight to the desktop. A click-through WebView receives no mouse events, so Rust also sends `hit://hover` to drive the island's expand-on-hover.

**Magnification:** this is the macOS cosine curve from `dock/MacOSDock.tsx`: `scale = 1 + (max−1)·(1+cos(π·d/R))/2` for icons within `R` of the cursor. The curve is measured against the *unscaled* layout, so the growing bar doesn't feed back into it. Each frame eases toward the target.

**Real frosted glass:** CSS `backdrop-filter` in a transparent WebView2 window can only blur the page's own pixels. It can't see your desktop. So Rust serves your actual wallpaper, and the page rebuilds the desktop exactly as Windows lays it out (fill, fit, stretch, center, tile or span, plus the colour around a "fit" image, all read from the registry). It blurs that image once, and each glass shape shows the slice that sits behind it on screen. The purple tint, sheen, grain and gold ring are layered on top. When another app window is behind the dock, the glass still shows the wallpaper, not that window.

## Licence notes

`hit_test.rs` re-implements an approach used by crest (GPL-3.0). No crest code is copied. Icons are lucide (ISC), and the fonts are Inter and Cormorant Garamond (OFL).
