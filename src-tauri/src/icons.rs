//! Real app icons for the dock, extracted from Windows at 256 px
//! (`IShellItemImageFactory`) — Chrome gets Chrome's icon, Downloads the
//! Downloads folder icon, Store apps their tile icon — then encoded as PNG and
//! served at `nortch://localhost/icon/<entry id>`.
//!
//! Where the icon comes from, per dock entry:
//! 1. `iconSource` (one or more shell parsing names separated by `|`), else
//! 2. the `target`: a path, `shell:` folder, `.exe` name (App Paths / Windows dir)
//!    or a URI scheme's registered handler.
//!
//! If nothing resolves, the page draws a plain macOS-style symbol tile instead.

use std::collections::HashMap;
use std::sync::Mutex;

use tauri::State;

use crate::config::{ConfigState, DockApp};

#[derive(Default)]
pub struct IconCache {
    /// Dock entry id → PNG.
    pub map: Mutex<HashMap<String, Vec<u8>>>,
}

/// Extracts (or re-extracts) every dock icon; returns the ids of entries that have one.
#[tauri::command]
pub async fn dock_icons(config: State<'_, ConfigState>, cache: State<'_, IconCache>) -> Result<Vec<String>, String> {
    let apps = config.get().dock.apps;
    let found = tauri::async_runtime::spawn_blocking(move || imp::extract_all(&apps))
        .await
        .map_err(|e| e.to_string())?;
    let mut map = cache.map.lock().unwrap_or_else(std::sync::PoisonError::into_inner);
    map.clear();
    let ids = found.iter().map(|(id, _)| id.clone()).collect();
    map.extend(found);
    Ok(ids)
}

#[cfg(windows)]
pub(crate) mod imp {
    use super::DockApp;
    use crate::launcher::expand_env;
    use crate::win::{reg_string, Root};
    use std::path::Path;
    use windows::core::HSTRING;
    use windows::Win32::Foundation::SIZE;
    use windows::Win32::Graphics::Gdi::{
        DeleteObject, GetDC, GetDIBits, GetObjectW, ReleaseDC, BITMAP, BITMAPINFO, BITMAPINFOHEADER, BI_RGB,
        DIB_RGB_COLORS, HGDIOBJ,
    };
    use windows::Win32::System::Com::{CoInitializeEx, CoUninitialize, COINIT_APARTMENTTHREADED};
    use windows::Win32::UI::Shell::{
        IShellItemImageFactory, SHCreateItemFromParsingName, SIIGBF_BIGGERSIZEOK, SIIGBF_ICONONLY,
    };

    /// Icons for every dock entry with `icon: "auto"`, folder contents included, by entry id.
    pub fn extract_all(apps: &[DockApp]) -> Vec<(String, Vec<u8>)> {
        unsafe {
            let _ = CoInitializeEx(None, COINIT_APARTMENTTHREADED);
        }
        let flat: Vec<&DockApp> = apps.iter().flat_map(|a| std::iter::once(a).chain(a.apps.iter())).collect();
        let out = flat
            .into_iter()
            .filter(|a| a.kind.is_none() && a.icon.trim().eq_ignore_ascii_case("auto"))
            .filter_map(|a| candidates(a).into_iter().find_map(|c| extract(&c, 256)).map(|png| (a.id.clone(), png)))
            .collect();
        unsafe { CoUninitialize() };
        out
    }

    fn candidates(app: &DockApp) -> Vec<String> {
        let mut out: Vec<String> = app
            .icon_source
            .as_deref()
            .map(|s| s.split('|').map(|p| expand_env(p.trim())).filter(|p| !p.is_empty()).collect())
            .unwrap_or_default();
        out.extend(resolve(&expand_env(app.target.trim())));
        out
    }

    /// Shell parsing name(s) whose icon represents `target`.
    fn resolve(target: &str) -> Vec<String> {
        let lower = target.to_ascii_lowercase();
        if lower.starts_with("shell:") || lower.starts_with("::") {
            return vec![target.to_string()];
        }
        let p = Path::new(target);
        if p.is_absolute() {
            return if p.exists() { vec![target.to_string()] } else { vec![] };
        }
        if lower.ends_with(".exe") {
            return resolve_exe(target).into_iter().collect();
        }
        if let Some(scheme) = target.split_once(':').map(|(s, _)| s).filter(|s| s.len() > 1) {
            if scheme.eq_ignore_ascii_case("http") || scheme.eq_ignore_ascii_case("https") {
                return vec![]; // a website: a symbol tile reads better than the browser's icon
            }
            return protocol_handler(scheme).into_iter().collect();
        }
        vec![]
    }

    fn resolve_exe(name: &str) -> Option<String> {
        let key = format!(r"SOFTWARE\Microsoft\Windows\CurrentVersion\App Paths\{name}");
        for root in [Root::CurrentUser, Root::LocalMachine] {
            if let Some(path) = reg_string(root, &key, None) {
                let path = expand_env(path.trim().trim_matches('"'));
                if Path::new(&path).exists() {
                    return Some(path);
                }
            }
        }
        let windir = std::env::var("WINDIR").unwrap_or_else(|_| r"C:\Windows".into());
        let local = std::env::var("LOCALAPPDATA").unwrap_or_default();
        [
            format!(r"{windir}\{name}"),
            format!(r"{windir}\System32\{name}"),
            format!(r"{local}\Microsoft\WindowsApps\{name}"),
        ]
        .into_iter()
        .find(|p| Path::new(p).exists())
    }

    /// The executable registered for `scheme:` URIs (e.g. spotify:).
    fn protocol_handler(scheme: &str) -> Option<String> {
        let cmd = reg_string(Root::ClassesRoot, &format!(r"{scheme}\shell\open\command"), None)?;
        let cmd = cmd.trim();
        let exe = if let Some(rest) = cmd.strip_prefix('"') {
            rest.split('"').next()?.to_string()
        } else {
            let end = cmd.to_ascii_lowercase().find(".exe").map(|i| i + 4).unwrap_or(cmd.len());
            cmd[..end].to_string()
        };
        let exe = expand_env(&exe);
        Path::new(&exe).exists().then_some(exe)
    }

    /// The icon of a shell item (path, `shell:` folder, `shell:AppsFolder\<id>`) as PNG.
    /// The calling thread must have COM initialised.
    pub fn extract(parsing_name: &str, size: i32) -> Option<Vec<u8>> {
        extract_with(parsing_name, size, true)
    }

    /// Like `extract`; with `icon_only` false, images and videos give a thumbnail.
    pub fn extract_with(parsing_name: &str, size: i32, icon_only: bool) -> Option<Vec<u8>> {
        unsafe {
            let factory: IShellItemImageFactory =
                SHCreateItemFromParsingName(&HSTRING::from(parsing_name), None).ok()?;
            let flags = if icon_only { SIIGBF_ICONONLY | SIIGBF_BIGGERSIZEOK } else { SIIGBF_BIGGERSIZEOK };
            let hbm = factory.GetImage(SIZE { cx: size, cy: size }, flags).ok()?;
            let obj = HGDIOBJ(hbm.0);
            let mut bm = BITMAP::default();
            let got = GetObjectW(obj, std::mem::size_of::<BITMAP>() as i32, Some(&mut bm as *mut _ as *mut _));
            let (w, h) = (bm.bmWidth, bm.bmHeight.abs());
            if got == 0 || w <= 0 || h <= 0 {
                let _ = DeleteObject(obj);
                return None;
            }
            let mut info = BITMAPINFO {
                bmiHeader: BITMAPINFOHEADER {
                    biSize: std::mem::size_of::<BITMAPINFOHEADER>() as u32,
                    biWidth: w,
                    biHeight: -h, // top-down
                    biPlanes: 1,
                    biBitCount: 32,
                    biCompression: BI_RGB.0,
                    ..Default::default()
                },
                ..Default::default()
            };
            let mut px = vec![0u8; (w * h * 4) as usize];
            let hdc = GetDC(None);
            let lines = GetDIBits(hdc, hbm, 0, h as u32, Some(px.as_mut_ptr().cast()), &mut info, DIB_RGB_COLORS);
            ReleaseDC(None, hdc);
            let _ = DeleteObject(obj);
            if lines == 0 {
                return None;
            }
            to_png(&mut px, w as u32, h as u32)
        }
    }

    /// BGRA (premultiplied) → straight RGBA PNG.
    fn to_png(px: &mut [u8], w: u32, h: u32) -> Option<Vec<u8>> {
        let has_alpha = px.chunks_exact(4).any(|p| p[3] != 0);
        for p in px.chunks_exact_mut(4) {
            p.swap(0, 2);
            if !has_alpha {
                p[3] = 255;
            } else if p[3] > 0 && p[3] < 255 {
                let a = p[3] as u32;
                for c in &mut p[..3] {
                    *c = ((*c as u32 * 255 + a / 2) / a).min(255) as u8;
                }
            }
        }
        let mut out = Vec::new();
        {
            let mut enc = png::Encoder::new(&mut out, w, h);
            enc.set_color(png::ColorType::Rgba);
            enc.set_depth(png::BitDepth::Eight);
            let mut writer = enc.write_header().ok()?;
            writer.write_image_data(px).ok()?;
        }
        Some(out)
    }
}

#[cfg(not(windows))]
pub(crate) mod imp {
    use super::DockApp;
    pub fn extract_all(_apps: &[DockApp]) -> Vec<(String, Vec<u8>)> {
        Vec::new()
    }
    pub fn extract_with(_parsing_name: &str, _size: i32, _icon_only: bool) -> Option<Vec<u8>> {
        None
    }
}
