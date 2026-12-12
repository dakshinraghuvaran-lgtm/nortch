//! Back up and restore Nortch's settings (and the text of your notes) as one
//! .json file, e.g. for a new PC or after a reset. Photos and videos added to
//! widgets aren't included (they can be big); everything else is.

use serde::{Deserialize, Serialize};
use tauri::{AppHandle, Manager, WebviewWindow};

use crate::config::{Config, ConfigState};

#[derive(Serialize, Deserialize)]
struct Backup {
    /// Always "nortch-backup" (so another .json isn't taken for one).
    kind: String,
    version: String,
    config: Config,
    /// "notes.txt" / "notes/<id>.txt" → text
    #[serde(default)]
    notes: std::collections::BTreeMap<String, String>,
}

fn owner(window: &WebviewWindow) -> isize {
    #[cfg(windows)]
    {
        window.hwnd().map(|h| h.0 as isize).unwrap_or(0)
    }
    #[cfg(not(windows))]
    {
        let _ = window;
        0
    }
}

fn notes_dir(app: &AppHandle) -> Option<std::path::PathBuf> {
    app.path().app_config_dir().ok()
}

/// Asks where to save, then writes the backup there. Returns the file's path (None: cancelled).
#[tauri::command(async)]
pub fn backup_settings(app: AppHandle, window: WebviewWindow) -> Result<Option<String>, String> {
    let name = format!("Nortch backup {}.json", crate::clipboard::today());
    let Some(path) = imp::save_dialog(owner(&window), &name)? else { return Ok(None) };
    let mut notes = std::collections::BTreeMap::new();
    if let Some(dir) = notes_dir(&app) {
        if let Ok(t) = std::fs::read_to_string(dir.join("notes.txt")) {
            notes.insert("notes.txt".to_string(), t);
        }
        if let Ok(rd) = std::fs::read_dir(dir.join("notes")) {
            for e in rd.flatten() {
                let n = e.file_name().to_string_lossy().to_string();
                if n.ends_with(".txt") {
                    if let Ok(t) = std::fs::read_to_string(e.path()) {
                        notes.insert(format!("notes/{n}"), t);
                    }
                }
            }
        }
    }
    let backup = Backup { kind: "nortch-backup".into(), version: env!("CARGO_PKG_VERSION").into(), config: app.state::<ConfigState>().get(), notes };
    let text = serde_json::to_string_pretty(&backup).map_err(|e| e.to_string())?;
    crate::log::write_atomic(&path, text.as_bytes()).map_err(|e| e.to_string())?;
    crate::log::line(format!("backup: saved {}", path.display()));
    Ok(Some(path.display().to_string()))
}

/// Asks for a backup file and puts its settings and notes back.
#[tauri::command(async)]
pub fn restore_settings(app: AppHandle, window: WebviewWindow) -> Result<bool, String> {
    let Some(path) = imp::open_dialog(owner(&window))? else { return Ok(false) };
    let text = std::fs::read_to_string(&path).map_err(|e| e.to_string())?;
    let backup: Backup = serde_json::from_str(&text).map_err(|_| "That file isn't a Nortch backup.".to_string())?;
    if backup.kind != "nortch-backup" {
        return Err("That file isn't a Nortch backup.".into());
    }
    if let Some(dir) = notes_dir(&app) {
        for (rel, t) in &backup.notes {
            // Only note files, only inside the notes folder.
            let safe = rel == "notes.txt"
                || (rel.starts_with("notes/") && rel.ends_with(".txt") && !rel[6..].contains(['/', '\\']) && !rel.contains(".."));
            if safe {
                let _ = crate::log::write_atomic(&dir.join(rel), t.as_bytes());
            }
        }
    }
    let state = app.state::<ConfigState>();
    state.update(|c| {
        let system = c.system.clone();
        let version = c.config_version;
        *c = backup.config;
        c.system = system;
        c.config_version = version.max(c.config_version);
        c.labs_pending = None;
    });
    crate::log::line(format!("backup: restored {}", path.display()));
    crate::apply_config(&app);
    Ok(true)
}

#[cfg(windows)]
mod imp {
    use std::path::PathBuf;
    use windows::core::{w, HSTRING};
    use windows::Win32::Foundation::HWND;
    use windows::Win32::System::Com::{CoCreateInstance, CoInitializeEx, CoTaskMemFree, CoUninitialize, CLSCTX_INPROC_SERVER, COINIT_APARTMENTTHREADED, COINIT_DISABLE_OLE1DDE};
    use windows::Win32::UI::Shell::Common::COMDLG_FILTERSPEC;
    use windows::Win32::UI::Shell::{FileOpenDialog, FileSaveDialog, IFileDialog, IFileOpenDialog, IFileSaveDialog, FOS_FILEMUSTEXIST, FOS_FORCEFILESYSTEM, FOS_OVERWRITEPROMPT, SIGDN_FILESYSPATH};
    use windows::core::Interface;

    const CANCELLED: u32 = 0x8007_04C7;
    const SPECS: [COMDLG_FILTERSPEC; 1] = [COMDLG_FILTERSPEC { pszName: w!("Nortch backup"), pszSpec: w!("*.json") }];

    unsafe fn result_path(dlg: &IFileDialog) -> Result<PathBuf, String> {
        let item = dlg.GetResult().map_err(|e| e.to_string())?;
        let name = item.GetDisplayName(SIGDN_FILESYSPATH).map_err(|e| e.to_string())?;
        let s = name.to_string().map_err(|e| e.to_string());
        CoTaskMemFree(Some(name.0 as *const _));
        s.map(PathBuf::from)
    }

    fn with_com<T>(f: impl FnOnce() -> Result<T, String>) -> Result<T, String> {
        unsafe {
            let init = CoInitializeEx(None, COINIT_APARTMENTTHREADED | COINIT_DISABLE_OLE1DDE);
            let r = f();
            if init.is_ok() {
                CoUninitialize();
            }
            r
        }
    }

    pub fn save_dialog(owner: isize, name: &str) -> Result<Option<PathBuf>, String> {
        with_com(|| unsafe {
            let dlg: IFileSaveDialog = CoCreateInstance(&FileSaveDialog, None, CLSCTX_INPROC_SERVER).map_err(|e| e.to_string())?;
            let opts = dlg.GetOptions().map_err(|e| e.to_string())?;
            dlg.SetOptions(opts | FOS_FORCEFILESYSTEM | FOS_OVERWRITEPROMPT).map_err(|e| e.to_string())?;
            let _ = dlg.SetFileTypes(&SPECS);
            let _ = dlg.SetDefaultExtension(w!("json"));
            let _ = dlg.SetFileName(&HSTRING::from(name));
            let _ = dlg.SetTitle(w!("Back up Nortch's settings"));
            if let Err(e) = dlg.Show((owner != 0).then(|| HWND(owner as *mut _))) {
                return if e.code().0 as u32 == CANCELLED { Ok(None) } else { Err(e.to_string()) };
            }
            result_path(&dlg.cast::<IFileDialog>().map_err(|e| e.to_string())?).map(Some)
        })
    }

    pub fn open_dialog(owner: isize) -> Result<Option<PathBuf>, String> {
        with_com(|| unsafe {
            let dlg: IFileOpenDialog = CoCreateInstance(&FileOpenDialog, None, CLSCTX_INPROC_SERVER).map_err(|e| e.to_string())?;
            let opts = dlg.GetOptions().map_err(|e| e.to_string())?;
            dlg.SetOptions(opts | FOS_FORCEFILESYSTEM | FOS_FILEMUSTEXIST).map_err(|e| e.to_string())?;
            let _ = dlg.SetFileTypes(&SPECS);
            let _ = dlg.SetTitle(w!("Restore Nortch's settings"));
            let _ = dlg.SetOkButtonLabel(w!("Restore"));
            if let Err(e) = dlg.Show((owner != 0).then(|| HWND(owner as *mut _))) {
                return if e.code().0 as u32 == CANCELLED { Ok(None) } else { Err(e.to_string()) };
            }
            result_path(&dlg.cast::<IFileDialog>().map_err(|e| e.to_string())?).map(Some)
        })
    }
}

#[cfg(not(windows))]
mod imp {
    use std::path::PathBuf;
    pub fn save_dialog(_owner: isize, _name: &str) -> Result<Option<PathBuf>, String> {
        Ok(None)
    }
    pub fn open_dialog(_owner: isize) -> Result<Option<PathBuf>, String> {
        Ok(None)
    }
}
