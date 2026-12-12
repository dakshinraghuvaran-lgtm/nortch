//! The `nortch://` protocol (`http://nortch.localhost/` on Windows):
//!
//! * `/wallpaper`  – the image used for the frosted glass (config override, else
//!   the current Windows wallpaper)
//! * `/icon/<id>`  – a dock entry's icon (extracted from Windows, or the user's image file)
//! * `/media/art`  – album art of what's playing (media.rs)
//! * `/appicon/<id>` – icon of an installed app (settings, App Library)
//! * `/fileicon/<path>?s=<px>&thumb=1` – a file's icon or thumbnail (Shelf, open apps)
//! * `/photo/<id>`, `/wmedia/<id>/<file>` – the Photo widget's pictures and videos
//! * `/localaudio/<id>`, `/localart/<id>` – your own songs and their covers (music.rs)
//!
//! Nothing else is ever served.

use std::borrow::Cow;
use std::path::{Path, PathBuf};

use tauri::http::{Request, Response, StatusCode};
use tauri::{Manager, Runtime, UriSchemeContext, UriSchemeResponder};

use crate::config::ConfigState;
use crate::icons::IconCache;
use crate::launcher::expand_env;
use crate::media::MediaState;

/// Async protocol handler: app icons for the settings list are made on a worker
/// thread; everything else is answered right away.
pub fn handle_async<R: Runtime>(ctx: UriSchemeContext<'_, R>, req: Request<Vec<u8>>, responder: UriSchemeResponder) {
    use crate::apps::{percent_decode, IconJob, IconWorker};
    let path = req.uri().path();
    let query = req.uri().query().unwrap_or("");
    let param = |k: &str| query.split('&').find_map(|kv| kv.strip_prefix(k).and_then(|v| v.strip_prefix('=')));
    let job = if let Some(id) = path.strip_prefix("/appicon/") {
        Some(IconJob { parsing_name: format!(r"shell:AppsFolder\{}", percent_decode(id)), size: 64, icon_only: true })
    } else if let Some(p) = path.strip_prefix("/fileicon/") {
        Some(IconJob {
            parsing_name: percent_decode(p),
            size: param("s").and_then(|v| v.parse().ok()).unwrap_or(96).clamp(16, 256),
            icon_only: param("thumb") != Some("1"),
        })
    } else {
        None
    };
    if let Some(job) = job {
        ctx.app_handle().state::<IconWorker>().request(job, responder);
        return;
    }
    responder.respond(handle(ctx, req));
}

fn handle<R: Runtime>(ctx: UriSchemeContext<'_, R>, req: Request<Vec<u8>>) -> Response<Cow<'static, [u8]>> {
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
    } else if let Some(id) = path.strip_prefix("/icon/") {
        let id = crate::apps::percent_decode(id);
        // Extracted system icon (icons.rs) …
        if let Some(png) = app.state::<IconCache>().map.lock().unwrap_or_else(std::sync::PoisonError::into_inner).get(&id).cloned() {
            return ok("image/png", png);
        }
        // … or the user's own image file.
        config
            .dock
            .apps
            .iter()
            .flat_map(|a| std::iter::once(a).chain(a.apps.iter()))
            .find(|a| a.id == id)
            .map(|a| PathBuf::from(expand_env(&a.icon)))
            .filter(|p| p.is_file())
    } else if path.starts_with("/localaudio/") || path.starts_with("/localart/") || path.starts_with("/localvideo/") {
        let range = req.headers().get("range").and_then(|v| v.to_str().ok());
        return crate::music::serve(app, path, range);
    } else if let Some(rest) = path.strip_prefix("/wmedia/") {
        let range = req.headers().get("range").and_then(|v| v.to_str().ok());
        return crate::widget_media::serve(rest, range);
    } else if let Some(id) = path.strip_prefix("/photo/") {
        Some(crate::photo_path(&crate::apps::percent_decode(id))).filter(|p| p.is_file())
    } else if path == "/shot" {
        // The last picture copied (the island's screenshot preview).
        if let Some(bytes) = crate::clipboard::shot_bytes() {
            return Response::builder()
                .status(StatusCode::OK)
                .header("Content-Type", "image/bmp")
                .header("Access-Control-Allow-Origin", "*")
                .header("Cache-Control", "no-store")
                .body(Cow::Owned(bytes))
                .unwrap();
        }
        None
    } else if path == "/media/art" {
        if let Some((_, bytes)) = app.state::<MediaState>().art.lock().unwrap_or_else(std::sync::PoisonError::into_inner).clone() {
            let m = mime(Path::new(""), &bytes);
            return ok(if m == "application/octet-stream" { "image/jpeg" } else { m }, bytes);
        }
        None
    } else {
        None
    };

    match file.and_then(|p| std::fs::read(&p).ok().map(|b| (p, b))) {
        Some((p, bytes)) => ok(mime(&p, &bytes), bytes),
        None => Response::builder()
            .status(StatusCode::NOT_FOUND)
            .header("Access-Control-Allow-Origin", "*")
            .body(Cow::Borrowed(&[][..]))
            .unwrap(),
    }
}

fn ok(content_type: &str, bytes: Vec<u8>) -> Response<Cow<'static, [u8]>> {
    Response::builder()
        .status(StatusCode::OK)
        .header("Content-Type", content_type)
        // Pages draw these onto a canvas (wallpaper blur, album-art colour).
        .header("Access-Control-Allow-Origin", "*")
        .header("Cache-Control", "no-store")
        .body(Cow::Owned(bytes))
        .unwrap()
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

/// Windows stores the layout as `WallpaperStyle` (+ `TileWallpaper`) and the
/// surrounding colour as `Control Panel\Colors\Background` ("R G B").
#[cfg(windows)]
fn system_wallpaper_style() -> (String, String) {
    use crate::win::{reg_string, Root};
    let style = reg_string(Root::CurrentUser, r"Control Panel\Desktop", Some("WallpaperStyle")).unwrap_or_default();
    let tile = reg_string(Root::CurrentUser, r"Control Panel\Desktop", Some("TileWallpaper")).unwrap_or_default();
    let fit = match (style.trim(), tile.trim()) {
        ("0", "1") => "tile",
        ("0", _) => "center",
        ("2", _) => "stretch",
        ("6", _) => "fit",
        ("22", _) => "span",
        _ => "fill",
    };
    let bg = reg_string(Root::CurrentUser, r"Control Panel\Colors", Some("Background"))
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
