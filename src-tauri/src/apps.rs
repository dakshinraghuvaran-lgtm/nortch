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
        if let Some(list) = state.list.lock().unwrap_or_else(std::sync::PoisonError::into_inner).clone() {
            return Ok(list);
        }
    }
    let list = tauri::async_runtime::spawn_blocking(imp::list)
        .await
        .map_err(|e| e.to_string())?;
    *state.list.lock().unwrap_or_else(std::sync::PoisonError::into_inner) = Some(list.clone());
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
                    .or_insert_with(|| {
                        // One odd file must not stop every other icon: an error is just "no icon".
                        std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
                            if job.parsing_name.to_ascii_lowercase().starts_with(r"shell:appsfolder\") {
                                extract_in_helper(&job.parsing_name, job.size)
                            } else {
                                crate::icons::imp::extract_with(&job.parsing_name, job.size, job.icon_only)
                            }
                        }))
                        .ok()
                        .flatten()
                    })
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
        let _ = self.tx.lock().unwrap_or_else(std::sync::PoisonError::into_inner).send((job, responder));
    }
}

/// Draws an app-folder icon in a helper copy of Nortch (see main.rs), cached on disk
/// in %LOCALAPPDATA%\com.nortch.app\icons so it's only done once per app.
fn extract_in_helper(parsing_name: &str, size: i32) -> Option<Vec<u8>> {
    use std::hash::{Hash, Hasher};
    let dir = std::env::var_os("LOCALAPPDATA")
        .map(std::path::PathBuf::from)
        .unwrap_or_else(std::env::temp_dir)
        .join("com.nortch.app")
        .join("icons");
    let _ = std::fs::create_dir_all(&dir);
    let mut h = std::collections::hash_map::DefaultHasher::new();
    (parsing_name, size).hash(&mut h);
    let file = dir.join(format!("{:016x}.png", h.finish()));
    if let Ok(png) = std::fs::read(&file) {
        return Some(png);
    }
    let exe = std::env::current_exe().ok()?;
    let mut cmd = std::process::Command::new(exe);
    cmd.arg("--extract-icon").arg(parsing_name).arg(&file).arg(size.to_string());
    #[cfg(windows)]
    {
        use std::os::windows::process::CommandExt;
        cmd.creation_flags(0x0800_0000); // CREATE_NO_WINDOW
    }
    let mut child = cmd.spawn().ok()?;
    let started = std::time::Instant::now();
    loop {
        match child.try_wait() {
            Ok(Some(status)) => {
                if !status.success() {
                    if status.code() != Some(1) {
                        crate::log::line(format!("icons: helper failed for {parsing_name} ({status})"));
                    }
                    return None;
                }
                break;
            }
            Ok(None) if started.elapsed() < std::time::Duration::from_secs(6) => {
                std::thread::sleep(std::time::Duration::from_millis(15));
            }
            _ => {
                let _ = child.kill();
                crate::log::line(format!("icons: helper timed out for {parsing_name}"));
                return None;
            }
        }
    }
    std::fs::read(&file).ok()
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
pub(crate) use imp::output_within;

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
        let apps = from_get_start_apps();
        if !apps.is_empty() {
            crate::log::line(format!("apps: {} from Get-StartApps", apps.len()));
            return apps;
        }
        let apps = from_start_menu();
        crate::log::line(format!("apps: {} from Start menu shortcuts", apps.len()));
        apps
    }

    /// Runs a command, giving up after `secs`; returns its stdout if it succeeded.
    pub(crate) fn output_within(mut cmd: std::process::Command, secs: u64) -> Option<Vec<u8>> {
        use std::io::Read;
        cmd.stdout(std::process::Stdio::piped()).stderr(std::process::Stdio::null()).creation_flags(CREATE_NO_WINDOW);
        let mut child = cmd.spawn().ok()?;
        let mut stdout = child.stdout.take()?;
        let reader = std::thread::spawn(move || {
            let mut buf = Vec::new();
            let _ = stdout.read_to_end(&mut buf);
            buf
        });
        let started = std::time::Instant::now();
        loop {
            match child.try_wait() {
                Ok(Some(status)) => {
                    let out = reader.join().ok()?;
                    return status.success().then_some(out);
                }
                Ok(None) if started.elapsed() < std::time::Duration::from_secs(secs) => {
                    std::thread::sleep(std::time::Duration::from_millis(50));
                }
                _ => {
                    let _ = child.kill();
                    crate::log::line("command took too long");
                    return None;
                }
            }
        }
    }

    fn from_get_start_apps() -> Vec<InstalledApp> {
        let script = "[Console]::OutputEncoding=[Text.Encoding]::UTF8; \
                      Get-StartApps | Select-Object Name,AppID | ConvertTo-Json -Compress";
        let mut cmd = std::process::Command::new("powershell.exe");
        cmd.args(["-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass", "-Command", script]);
        let Some(out) = output_within(cmd, 12) else {
            crate::log::line("apps: Get-StartApps failed");
            return Vec::new();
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

    /// Backup: the shortcuts in the Start menu folders (plain files, no shell code).
    fn from_start_menu() -> Vec<InstalledApp> {
        let mut roots = Vec::new();
        for var in ["ProgramData", "APPDATA"] {
            if let Some(base) = std::env::var_os(var) {
                roots.push(std::path::PathBuf::from(base).join(r"Microsoft\Windows\Start Menu\Programs"));
            }
        }
        let mut apps = Vec::new();
        let mut stack = roots;
        while let Some(dir) = stack.pop() {
            let Ok(entries) = std::fs::read_dir(&dir) else { continue };
            for e in entries.flatten() {
                let path = e.path();
                if path.is_dir() {
                    stack.push(path);
                    continue;
                }
                if !path.extension().is_some_and(|x| x.eq_ignore_ascii_case("lnk")) {
                    continue;
                }
                let name = path.file_stem().map(|n| n.to_string_lossy().into_owned()).unwrap_or_default();
                let l = name.to_ascii_lowercase();
                if ["uninstall", "readme", "help", "documentation", "website", "release notes", "license"].iter().any(|w| l.contains(w)) {
                    continue;
                }
                apps.push(InstalledApp { name, target: path.to_string_lossy().into_owned(), process: None });
            }
        }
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
