//! One-click updates: looks at the newest release of Nortch on GitHub; when it's
//! newer, the island and Settings offer "Update", which downloads the installer and
//! runs it quietly (`/P` passive: a progress bar only, `/R` reopen Nortch after).
//!
//! Only installers from this project's own releases are ever downloaded.

use std::time::Duration;

use serde::Serialize;
use tauri::{AppHandle, Emitter, Manager};

const REPO: &str = "dakshinraghuvaran-lgtm/nortch";

#[derive(Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct UpdateInfo {
    pub version: String,
    pub current: String,
    pub newer: bool,
    pub notes: String,
    pub url: String,
    pub size: u64,
}

/// "v2.10.1" → [2, 10, 1]
fn parts(v: &str) -> Vec<u64> {
    v.trim().trim_start_matches(['v', 'V']).split(['.', '-', '+']).take(3).map(|p| p.parse().unwrap_or(0)).collect()
}

fn newer_than(a: &str, b: &str) -> bool {
    let (a, b) = (parts(a), parts(b));
    (0..3).map(|i| (a.get(i).copied().unwrap_or(0), b.get(i).copied().unwrap_or(0))).find(|(x, y)| x != y).is_some_and(|(x, y)| x > y)
}

fn check() -> Result<UpdateInfo, String> {
    let body = crate::net::get_text(&format!("https://api.github.com/repos/{REPO}/releases/latest"), Duration::from_secs(15))
        .ok_or("Couldn't reach the update server (no internet, or the releases aren't public).")?;
    let v: serde_json::Value = serde_json::from_str(&body).map_err(|e| e.to_string())?;
    let version = v.get("tag_name").and_then(|t| t.as_str()).ok_or("No version in the answer.")?.trim_start_matches('v').to_string();
    let asset = v
        .get("assets")
        .and_then(|a| a.as_array())
        .and_then(|list| list.iter().find(|a| a.get("name").and_then(|n| n.as_str()).is_some_and(|n| n.ends_with("-setup.exe"))))
        .ok_or("The new version has no installer yet.")?;
    let current = env!("CARGO_PKG_VERSION").to_string();
    Ok(UpdateInfo {
        newer: newer_than(&version, &current),
        version,
        current,
        notes: v.get("body").and_then(|b| b.as_str()).unwrap_or("").chars().take(1200).collect(),
        url: asset.get("browser_download_url").and_then(|u| u.as_str()).unwrap_or("").to_string(),
        size: asset.get("size").and_then(|s| s.as_u64()).unwrap_or(0),
    })
}

#[tauri::command(async)]
pub fn check_update() -> Result<UpdateInfo, String> {
    check()
}

/// Downloads the installer and runs it; Nortch closes (the installer reopens it).
#[tauri::command(async)]
pub fn install_update(app: AppHandle, url: String) -> Result<(), String> {
    let allowed = format!("https://github.com/{REPO}/releases/download/");
    if !url.starts_with(&allowed) || !url.ends_with(".exe") {
        return Err("Not a Nortch installer.".into());
    }
    let _ = app.emit("update://progress", "downloading");
    let bytes = crate::net::get_bytes(&url, Duration::from_secs(300)).ok_or("The download didn't finish. Try again.")?;
    // An installer is a Windows program ("MZ"), not an error page.
    if bytes.len() < 500_000 || !bytes.starts_with(b"MZ") {
        return Err("The download wasn't the installer. Try again.".into());
    }
    let path = std::env::temp_dir().join("Nortch-update-setup.exe");
    std::fs::write(&path, &bytes).map_err(|e| e.to_string())?;
    crate::log::line(format!("update: running {}", path.display()));
    let _ = app.emit("update://progress", "installing");
    crate::launcher::open(&path.display().to_string(), Some("/P /R /UPDATE"))?;
    // The installer closes Nortch itself; leave a moment for it to start.
    std::thread::sleep(Duration::from_millis(1500));
    app.exit(0);
    Ok(())
}

/// Looks for an update a minute after start, then every 6 hours (if switched on).
pub fn spawn(app: AppHandle) {
    crate::log::supervised("updates", move || {
        std::thread::sleep(Duration::from_secs(60));
        let mut told = String::new();
        loop {
            if app.state::<crate::config::ConfigState>().get().check_updates {
                match check() {
                    Ok(info) if info.newer && info.version != told => {
                        crate::log::line(format!("update: {} is available", info.version));
                        told = info.version.clone();
                        let _ = app.emit("update://available", info);
                    }
                    Ok(_) => {}
                    Err(e) => crate::log::line(format!("update: {e}")),
                }
            }
            std::thread::sleep(Duration::from_secs(6 * 3600));
        }
    });
}

#[cfg(test)]
mod tests {
    use super::newer_than;
    #[test]
    fn versions() {
        assert!(newer_than("2.3.0", "2.2.9"));
        assert!(newer_than("v2.10.0", "2.9.9"));
        assert!(!newer_than("2.2.2", "2.2.2"));
        assert!(!newer_than("2.2.1", "2.2.2"));
    }
}
