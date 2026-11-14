//! The `nortch://` protocol (`http://nortch.localhost/` on Windows):
//!
//! * `/wallpaper`  – the image used for the frosted glass (config override, else
//!   the current Windows wallpaper)
//! * `/icon/<n>`   – a custom image icon for dock entry `n`
//!
//! Only these two kinds of files are ever served.

use std::borrow::Cow;
use std::path::{Path, PathBuf};

use tauri::http::{Request, Response, StatusCode};
use tauri::{Manager, Runtime, UriSchemeContext};

use crate::config::ConfigState;
use crate::launcher::expand_env;

pub fn handle<R: Runtime>(ctx: UriSchemeContext<'_, R>, req: Request<Vec<u8>>) -> Response<Cow<'static, [u8]>> {
    let app = ctx.app_handle();
    let config = app.state::<ConfigState>().get();
    let path = req.uri().path();

    let file: Option<PathBuf> = if path == "/wallpaper" {
        config
            .wallpaper
            .as_deref()
            .map(|p| PathBuf::from(expand_env(p)))
            .filter(|p| p.is_file())
            .or_else(wallpaper_path)
    } else if let Some(n) = path.strip_prefix("/icon/") {
        n.parse::<usize>()
            .ok()
            .and_then(|i| config.dock.apps.get(i))
            .map(|a| PathBuf::from(expand_env(&a.icon)))
            .filter(|p| p.is_file())
    } else {
        None
    };

    match file.and_then(|p| std::fs::read(&p).ok().map(|b| (p, b))) {
        Some((p, bytes)) => Response::builder()
            .status(StatusCode::OK)
            .header("Content-Type", mime(&p, &bytes))
            // The page draws the wallpaper onto a canvas to blur it once.
            .header("Access-Control-Allow-Origin", "*")
            .header("Cache-Control", "no-store")
            .body(Cow::Owned(bytes))
            .unwrap(),
        None => Response::builder()
            .status(StatusCode::NOT_FOUND)
            .header("Access-Control-Allow-Origin", "*")
            .body(Cow::Borrowed(&[][..]))
            .unwrap(),
    }
}

fn mime(path: &Path, b: &[u8]) -> &'static str {
    if b.starts_with(&[0xFF, 0xD8, 0xFF]) {
        "image/jpeg"
    } else if b.starts_with(b"\x89PNG") {
        "image/png"
    } else if b.starts_with(b"GIF8") {
        "image/gif"
    } else if b.starts_with(b"BM") {
        "image/bmp"
    } else if b.len() > 12 && &b[0..4] == b"RIFF" && &b[8..12] == b"WEBP" {
        "image/webp"
    } else if b.starts_with(&[0, 0, 1, 0]) {
        "image/x-icon"
    } else {
        match path.extension().and_then(|e| e.to_str()).map(str::to_ascii_lowercase).as_deref() {
            Some("svg") => "image/svg+xml",
            Some("avif") => "image/avif",
            _ => "application/octet-stream",
        }
    }
}

/// The current desktop wallpaper.
#[cfg(windows)]
pub fn wallpaper_path() -> Option<PathBuf> {
    use windows_sys::Win32::UI::WindowsAndMessaging::{SystemParametersInfoW, SPI_GETDESKWALLPAPER};
    let mut buf = [0u16; 1024];
    let ok = unsafe { SystemParametersInfoW(SPI_GETDESKWALLPAPER, buf.len() as u32, buf.as_mut_ptr().cast(), 0) };
    let from_spi = (ok != 0)
        .then(|| {
            let len = buf.iter().position(|&c| c == 0).unwrap_or(buf.len());
            PathBuf::from(String::from_utf16_lossy(&buf[..len]))
        })
        .filter(|p| p.is_file());
    // Windows keeps a transcoded copy of the active wallpaper (also for Spotlight/slideshows).
    from_spi.or_else(|| {
        let p = PathBuf::from(std::env::var_os("APPDATA")?).join(r"Microsoft\Windows\Themes\TranscodedWallpaper");
        p.is_file().then_some(p)
    })
}

#[cfg(not(windows))]
pub fn wallpaper_path() -> Option<PathBuf> {
    None
}

#[derive(serde::Serialize)]
pub struct WallpaperInfo {
    /// "fill" | "fit" | "stretch" | "center" | "tile" | "span"
    fit: String,
    /// Desktop colour shown around a "fit"/"center" wallpaper, as #rrggbb.
    background: String,
}

/// How the wallpaper is laid out on the monitor, so the glass lines up with it exactly.
#[tauri::command]
pub fn wallpaper_info(state: tauri::State<'_, ConfigState>) -> WallpaperInfo {
    let cfg = state.get();
    let (sys_fit, sys_bg) = system_wallpaper_style();
    WallpaperInfo {
        fit: cfg.wallpaper_fit.unwrap_or(sys_fit),
        background: cfg.wallpaper_background.unwrap_or(sys_bg),
    }
}

#[cfg(windows)]
fn reg_string(key: &str, value: &str) -> Option<String> {
    use windows_sys::Win32::System::Registry::{RegGetValueW, HKEY_CURRENT_USER, RRF_RT_REG_SZ};
    let wide = |s: &str| s.encode_utf16().chain(std::iter::once(0)).collect::<Vec<u16>>();
    let (k, v) = (wide(key), wide(value));
    let mut buf = [0u16; 256];
    let mut size = (buf.len() * 2) as u32;
    let rc = unsafe {
        RegGetValueW(
            HKEY_CURRENT_USER,
            k.as_ptr(),
            v.as_ptr(),
            RRF_RT_REG_SZ,
            std::ptr::null_mut(),
            buf.as_mut_ptr().cast(),
            &mut size,
        )
    };
    if rc != 0 {
        return None;
    }
    let len = buf.iter().position(|&c| c == 0).unwrap_or(buf.len());
    Some(String::from_utf16_lossy(&buf[..len]))
}

/// Windows stores the layout as `WallpaperStyle` (+ `TileWallpaper`) and the
/// surrounding colour as `Control Panel\Colors\Background` ("R G B").
#[cfg(windows)]
fn system_wallpaper_style() -> (String, String) {
    let style = reg_string(r"Control Panel\Desktop", "WallpaperStyle").unwrap_or_default();
    let tile = reg_string(r"Control Panel\Desktop", "TileWallpaper").unwrap_or_default();
    let fit = match (style.trim(), tile.trim()) {
        ("0", "1") => "tile",
        ("0", _) => "center",
        ("2", _) => "stretch",
        ("6", _) => "fit",
        ("22", _) => "span",
        _ => "fill",
    };
    let bg = reg_string(r"Control Panel\Colors", "Background")
        .and_then(|s| {
            let n: Vec<u8> = s.split_whitespace().filter_map(|p| p.parse().ok()).collect();
            (n.len() == 3).then(|| format!("#{:02x}{:02x}{:02x}", n[0], n[1], n[2]))
        })
        .unwrap_or_else(|| "#000000".into());
    (fit.into(), bg)
}

#[cfg(not(windows))]
fn system_wallpaper_style() -> (String, String) {
    ("fill".into(), "#000000".into())
}
