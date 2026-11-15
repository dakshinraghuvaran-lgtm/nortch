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

/// Asks Windows for the Start menu's app list with PowerShell's `Get-StartApps`,
/// in a separate process: enumerating the shell's app folder in-process loads
/// third-party shell extensions into Nortch, and a crashing one would take
/// Nortch down with it.
#[cfg(windows)]
mod imp {
    use super::InstalledApp;
    use serde::Deserialize;
    use std::os::windows::process::CommandExt;

    const CREATE_NO_WINDOW: u32 = 0x0800_0000;

    #[derive(Deserialize)]
    struct Entry {
        #[serde(rename = "Name", default)]
        name: String,
        #[serde(rename = "AppID", default)]
        app_id: String,
    }

    pub fn list() -> Vec<InstalledApp> {
        let script = "[Console]::OutputEncoding=[Text.Encoding]::UTF8; \
                      Get-StartApps | Select-Object Name,AppID | ConvertTo-Json -Compress";
        let out = std::process::Command::new("powershell.exe")
            .args(["-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass", "-Command", script])
            .creation_flags(CREATE_NO_WINDOW)
            .output();
        let out = match out {
            Ok(o) if o.status.success() => o.stdout,
            Ok(o) => {
                crate::log::line(format!("apps: Get-StartApps failed: {}", String::from_utf8_lossy(&o.stderr).trim()));
                return Vec::new();
            }
            Err(e) => {
                crate::log::line(format!("apps: couldn't run PowerShell: {e}"));
                return Vec::new();
            }
        };
        let text = String::from_utf8_lossy(&out);
        let text = text.trim().trim_start_matches('\u{feff}');
        // One app comes back as an object, several as an array.
        let entries: Vec<Entry> = serde_json::from_str::<Vec<Entry>>(text)
            .or_else(|_| serde_json::from_str::<Entry>(text).map(|e| vec![e]))
            .unwrap_or_default();

        let mut apps: Vec<InstalledApp> = entries
            .into_iter()
            .filter(|e| !e.name.trim().is_empty() && !e.app_id.trim().is_empty())
            .filter(|e| {
                let n = e.name.to_ascii_lowercase();
                let id = e.app_id.to_ascii_lowercase();
                !n.starts_with("uninstall")
                    && !id.starts_with("http")
                    && ![".url", ".chm", ".txt", ".pdf", ".html", ".htm", ".rtf", ".msc"].iter().any(|x| id.ends_with(x))
            })
            .map(|e| {
                let process = e
                    .app_id
                    .to_ascii_lowercase()
                    .ends_with(".exe")
                    .then(|| e.app_id.rsplit(['\\', '/']).next().unwrap_or(&e.app_id).to_string());
                InstalledApp { name: e.name.trim().to_string(), target: format!(r"shell:AppsFolder\{}", e.app_id), process }
            })
            .collect();
        apps.sort_by_key(|a| a.name.to_lowercase());
        apps.dedup_by(|a, b| a.name.eq_ignore_ascii_case(&b.name));
        apps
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
