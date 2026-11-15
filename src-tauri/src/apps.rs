//! Installed apps, for "Add app" in the settings window: the same list as
//! Start → All apps (`shell:AppsFolder`), Store apps included. Each entry
//! launches as `shell:AppsFolder\<id>`, which also yields its icon.
//!
//! Icons for the list are served lazily at `nortch://localhost/appicon/<id>`
//! by one background thread (COM shell calls want a thread of their own).

use std::collections::HashMap;
use std::sync::mpsc::{channel, Sender};
use std::sync::Mutex;
use std::thread;

use serde::Serialize;
use tauri::http::{Response, StatusCode};
use tauri::UriSchemeResponder;

#[derive(Clone, Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct InstalledApp {
    pub name: String,
    /// `shell:AppsFolder\<AppUserModelID>`
    pub target: String,
    /// The app's executable name when known (for the running dot and focusing its window).
    pub process: Option<String>,
}

#[derive(Default)]
pub struct AppsState {
    list: Mutex<Option<Vec<InstalledApp>>>,
}

#[tauri::command]
pub async fn installed_apps(refresh: Option<bool>, state: tauri::State<'_, AppsState>) -> Result<Vec<InstalledApp>, String> {
    if refresh != Some(true) {
        if let Some(list) = state.list.lock().unwrap().clone() {
            return Ok(list);
        }
    }
    let list = tauri::async_runtime::spawn_blocking(imp::list)
        .await
        .map_err(|e| e.to_string())?;
    *state.list.lock().unwrap() = Some(list.clone());
    Ok(list)
}

/* ---------- icon worker ---------- */

/// What to draw: a shell item (path, `shell:` folder, `shell:AppsFolder\<id>`),
/// at what size, and whether to show a thumbnail (images, videos) or just the icon.
pub struct IconJob {
    pub parsing_name: String,
    pub size: i32,
    pub icon_only: bool,
}

type Job = (IconJob, UriSchemeResponder);

pub struct IconWorker {
    tx: Mutex<Sender<Job>>,
}

impl IconWorker {
    pub fn start() -> Self {
        let (tx, rx) = channel::<Job>();
        thread::spawn(move || {
            #[cfg(windows)]
            unsafe {
                use windows::Win32::System::Com::{CoInitializeEx, COINIT_APARTMENTTHREADED};
                let _ = CoInitializeEx(None, COINIT_APARTMENTTHREADED);
            }
            let mut cache: HashMap<String, Option<Vec<u8>>> = HashMap::new();
            for (job, responder) in rx {
                let key = format!("{}|{}|{}", job.size, job.icon_only, job.parsing_name);
                let png = cache
                    .entry(key)
                    .or_insert_with(|| crate::icons::imp::extract_with(&job.parsing_name, job.size, job.icon_only))
                    .clone();
                let response = match png {
                    Some(bytes) => Response::builder()
                        .status(StatusCode::OK)
                        .header("Content-Type", "image/png")
                        .header("Cache-Control", "max-age=600")
                        .body(bytes)
                        .unwrap(),
                    None => Response::builder().status(StatusCode::NOT_FOUND).body(Vec::new()).unwrap(),
                };
                responder.respond(response);
            }
        });
        Self { tx: Mutex::new(tx) }
    }

    pub fn request(&self, job: IconJob, responder: UriSchemeResponder) {
        let _ = self.tx.lock().unwrap().send((job, responder));
    }
}

/// `%XX` decoding for the id in `/appicon/<id>`.
pub fn percent_decode(s: &str) -> String {
    let b = s.as_bytes();
    let mut out = Vec::with_capacity(b.len());
    let mut i = 0;
    while i < b.len() {
        if b[i] == b'%' && i + 2 < b.len() {
            if let Ok(v) = u8::from_str_radix(&s[i + 1..i + 3], 16) {
                out.push(v);
                i += 3;
                continue;
            }
        }
        out.push(b[i]);
        i += 1;
    }
    String::from_utf8_lossy(&out).into_owned()
}

#[cfg(windows)]
mod imp {
    use super::InstalledApp;
    use windows::core::{Interface, PWSTR};
    use windows::Win32::Storage::EnhancedStorage::PKEY_Link_TargetParsingPath;
    use windows::Win32::System::Com::{CoInitializeEx, CoTaskMemFree, CoUninitialize, COINIT_APARTMENTTHREADED};
    use windows::Win32::UI::Shell::{
        BHID_EnumItems, IEnumShellItems, IShellItem, IShellItem2, SHCreateItemFromParsingName, SIGDN_NORMALDISPLAY,
        SIGDN_PARENTRELATIVEPARSING,
    };

    unsafe fn take(p: PWSTR) -> String {
        let s = p.to_string().unwrap_or_default();
        CoTaskMemFree(Some(p.0 as *const _));
        s
    }

    pub fn list() -> Vec<InstalledApp> {
        unsafe {
            let _ = CoInitializeEx(None, COINIT_APARTMENTTHREADED);
            let out = list_inner().unwrap_or_default();
            CoUninitialize();
            out
        }
    }

    unsafe fn list_inner() -> windows::core::Result<Vec<InstalledApp>> {
        let folder: IShellItem = SHCreateItemFromParsingName(windows::core::w!("shell:AppsFolder"), None)?;
        let items: IEnumShellItems = folder.BindToHandler(None, &BHID_EnumItems)?;
        let mut out: Vec<InstalledApp> = Vec::new();
        loop {
            let mut batch = [None];
            let mut fetched = 0u32;
            if items.Next(&mut batch, Some(&mut fetched)).is_err() || fetched == 0 {
                break;
            }
            let Some(item) = batch[0].take() else { break };
            let Ok(name) = item.GetDisplayName(SIGDN_NORMALDISPLAY).map(|p| take(p)) else { continue };
            let Ok(id) = item.GetDisplayName(SIGDN_PARENTRELATIVEPARSING).map(|p| take(p)) else { continue };

            // Where a desktop app's shortcut points, for its .exe name.
            let link = item
                .cast::<IShellItem2>()
                .ok()
                .and_then(|i2| i2.GetString(&PKEY_Link_TargetParsingPath).ok())
                .map(|p| take(p))
                .filter(|s| !s.is_empty());
            let path = link.as_deref().unwrap_or(&id).to_string();
            let lower = path.to_ascii_lowercase();

            // Skip uninstallers, readmes, help files and web links.
            let lname = name.to_ascii_lowercase();
            if lname.starts_with("uninstall")
                || [".url", ".chm", ".txt", ".pdf", ".html", ".htm", ".rtf", ".msc"].iter().any(|e| lower.ends_with(e))
            {
                continue;
            }
            let process = lower
                .ends_with(".exe")
                .then(|| path.rsplit(['\\', '/']).next().unwrap_or(&path).to_string());

            out.push(InstalledApp { name, target: format!(r"shell:AppsFolder\{id}"), process });
        }
        out.sort_by_key(|a| a.name.to_lowercase());
        out.dedup_by(|a, b| a.name.eq_ignore_ascii_case(&b.name));
        Ok(out)
    }
}

#[cfg(not(windows))]
mod imp {
    pub fn list() -> Vec<super::InstalledApp> {
        Vec::new()
    }
}

#[cfg(test)]
mod tests {
    #[test]
    fn decodes() {
        assert_eq!(super::percent_decode("Microsoft.Windows%21App%20x"), "Microsoft.Windows!App x");
        assert_eq!(super::percent_decode("100%"), "100%");
    }
}
