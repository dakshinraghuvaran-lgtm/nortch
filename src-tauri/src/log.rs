//! A small log file (`%APPDATA%\com.nortch.app\nortch.log`) for things worth
//! looking at when something doesn't work on a user's PC (e.g. an app that
//! won't open from the dock). Kept under ~256 KB.

use std::io::Write;
use std::path::PathBuf;
use std::sync::OnceLock;

static PATH: OnceLock<PathBuf> = OnceLock::new();

pub fn init(dir: PathBuf) {
    let _ = std::fs::create_dir_all(&dir);
    let path = dir.join("nortch.log");
    if std::fs::metadata(&path).is_ok_and(|m| m.len() > 256 * 1024) {
        let _ = std::fs::rename(&path, dir.join("nortch.old.log"));
    }
    let _ = PATH.set(path);
}

pub fn line(msg: impl AsRef<str>) {
    let msg = msg.as_ref();
    eprintln!("[nortch] {msg}");
    let Some(path) = PATH.get() else { return };
    if let Ok(mut f) = std::fs::OpenOptions::new().create(true).append(true).open(path) {
        let secs = std::time::SystemTime::now()
            .duration_since(std::time::UNIX_EPOCH)
            .map(|d| d.as_secs())
            .unwrap_or(0);
        let _ = writeln!(f, "{secs} {msg}");
    }
}
