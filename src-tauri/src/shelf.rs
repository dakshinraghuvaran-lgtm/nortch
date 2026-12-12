//! The island's Shelf: files and folders dropped on the island are kept here (as
//! references to the originals, saved in `shelf.json`) until you remove them. From the shelf they can be opened, shown in their folder, copied
//! (paste anywhere) or dragged back out into another app.

use std::path::Path;
use std::sync::Mutex;

use serde::{Deserialize, Serialize};
use tauri::{AppHandle, Emitter, State};

#[derive(Clone, Debug, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ShelfFile {
    pub path: String,
    pub name: String,
    pub is_dir: bool,
    pub size: u64,
}

#[derive(Default)]
pub struct ShelfState {
    files: Mutex<Vec<ShelfFile>>,
}

impl ShelfState {
    /// Current files, dropping any that were moved or deleted meanwhile.
    fn list(&self) -> Vec<ShelfFile> {
        let mut files = self.files.lock().unwrap_or_else(std::sync::PoisonError::into_inner);
        files.retain(|f| Path::new(&f.path).exists());
        files.clone()
    }
}

fn file() -> std::path::PathBuf {
    crate::log::dir().join("shelf.json")
}

fn changed(app: &AppHandle, state: &ShelfState) {
    let list = state.list();
    if let Ok(json) = serde_json::to_string(&list) {
        let _ = std::fs::write(file(), json);
    }
    let _ = app.emit_to("island", "shelf://changed", list);
}

/// At startup: what was on the shelf last time (files that still exist).
pub fn load(app: &AppHandle) {
    use tauri::Manager;
    let Ok(text) = std::fs::read_to_string(file()) else { return };
    let Ok(files) = serde_json::from_str::<Vec<ShelfFile>>(&text) else { return };
    *app.state::<ShelfState>().files.lock().unwrap_or_else(std::sync::PoisonError::into_inner) = files;
}

/// New order after dragging items around on the shelf (paths, first to last).
#[tauri::command]
pub fn shelf_reorder(app: AppHandle, paths: Vec<String>, state: State<'_, ShelfState>) {
    {
        let mut files = state.files.lock().unwrap_or_else(std::sync::PoisonError::into_inner);
        let rank = |p: &str| paths.iter().position(|x| x == p).unwrap_or(usize::MAX);
        files.sort_by_key(|f| rank(&f.path));
    }
    changed(&app, &state);
}

#[tauri::command]
pub fn shelf_list(state: State<'_, ShelfState>) -> Vec<ShelfFile> {
    state.list()
}

#[tauri::command]
pub fn shelf_add(app: AppHandle, paths: Vec<String>, state: State<'_, ShelfState>) -> Vec<ShelfFile> {
    {
        let mut files = state.files.lock().unwrap_or_else(std::sync::PoisonError::into_inner);
        for p in paths {
            let path = Path::new(&p);
            let Ok(meta) = std::fs::metadata(path) else { continue };
            if files.iter().any(|f| f.path.eq_ignore_ascii_case(&p)) {
                continue;
            }
            files.push(ShelfFile {
                name: path.file_name().map_or_else(|| p.clone(), |n| n.to_string_lossy().into_owned()),
                is_dir: meta.is_dir(),
                size: if meta.is_dir() { 0 } else { meta.len() },
                path: p,
            });
        }
    }
    changed(&app, &state);
    state.list()
}

#[tauri::command]
pub fn shelf_remove(app: AppHandle, path: String, state: State<'_, ShelfState>) {
    state.files.lock().unwrap_or_else(std::sync::PoisonError::into_inner).retain(|f| f.path != path);
    changed(&app, &state);
}

#[tauri::command]
pub fn shelf_clear(app: AppHandle, state: State<'_, ShelfState>) {
    state.files.lock().unwrap_or_else(std::sync::PoisonError::into_inner).clear();
    changed(&app, &state);
}

#[tauri::command(async)]
pub fn shelf_open(path: String) -> Result<(), String> {
    crate::launcher::open(&path, None)
}

/// Opens the file's folder in File Explorer with the file selected.
#[tauri::command(async)]
pub fn shelf_reveal(path: String) -> Result<(), String> {
    crate::launcher::open("explorer.exe", Some(&format!("/select,\"{path}\"")))
}

/// Puts the files on the clipboard, as if copied in File Explorer.
#[tauri::command(async)]
pub fn shelf_copy(paths: Vec<String>) -> Result<(), String> {
    imp::copy(&paths)
}

/// Starts dragging the files out of the shelf (the pointer button must be down).
/// Runs on the main thread, which has OLE set up; returns when the drop is done.
#[tauri::command]
pub fn shelf_drag(app: AppHandle, paths: Vec<String>, state: State<'_, ShelfState>) -> Result<String, String> {
    let result = imp::drag(&paths);
    // A move to another folder makes the original vanish: refresh.
    changed(&app, &state);
    result
}

#[cfg(windows)]
mod imp {
    use windows::core::{implement, BOOL, HRESULT, HSTRING};
    use windows::Win32::Foundation::{DRAGDROP_S_CANCEL, DRAGDROP_S_DROP, DRAGDROP_S_USEDEFAULTCURSORS, S_OK};
    use windows::Win32::System::Com::IDataObject;
    use windows::Win32::System::Ole::{
        DoDragDrop, IDropSource, IDropSource_Impl, DROPEFFECT, DROPEFFECT_COPY, DROPEFFECT_LINK, DROPEFFECT_MOVE,
    };
    use windows::Win32::System::SystemServices::{MK_LBUTTON, MODIFIERKEYS_FLAGS};
    use windows::Win32::UI::Shell::Common::ITEMIDLIST;
    use windows::Win32::UI::Shell::{BHID_DataObject, ILCreateFromPathW, ILFree, IShellItemArray, SHCreateShellItemArrayFromIDLists};

    #[implement(IDropSource)]
    struct DropSource;

    impl IDropSource_Impl for DropSource_Impl {
        fn QueryContinueDrag(&self, escape: BOOL, keys: MODIFIERKEYS_FLAGS) -> HRESULT {
            if escape.as_bool() {
                DRAGDROP_S_CANCEL
            } else if keys.0 & MK_LBUTTON.0 == 0 {
                DRAGDROP_S_DROP
            } else {
                S_OK
            }
        }
        fn GiveFeedback(&self, _effect: DROPEFFECT) -> HRESULT {
            DRAGDROP_S_USEDEFAULTCURSORS
        }
    }

    fn data_object(paths: &[String]) -> Result<IDataObject, String> {
        unsafe {
            let pidls: Vec<*mut ITEMIDLIST> = paths
                .iter()
                .map(|p| ILCreateFromPathW(&HSTRING::from(p.as_str())))
                .filter(|p| !p.is_null())
                .collect();
            if pidls.is_empty() {
                return Err("no files".into());
            }
            let list: Vec<*const ITEMIDLIST> = pidls.iter().map(|p| *p as *const _).collect();
            let items: Result<IShellItemArray, _> = SHCreateShellItemArrayFromIDLists(&list);
            for p in pidls {
                ILFree(Some(p as *const _));
            }
            let items = items.map_err(|e| e.to_string())?;
            items.BindToHandler(None, &BHID_DataObject).map_err(|e| e.to_string())
        }
    }

    pub fn drag(paths: &[String]) -> Result<String, String> {
        let data = data_object(paths)?;
        let source: IDropSource = DropSource.into();
        let mut effect = DROPEFFECT(0);
        let hr = unsafe { DoDragDrop(&data, &source, DROPEFFECT_COPY | DROPEFFECT_MOVE | DROPEFFECT_LINK, &mut effect) };
        Ok(if hr == DRAGDROP_S_DROP {
            if effect.0 & DROPEFFECT_MOVE.0 != 0 {
                "moved"
            } else {
                "copied"
            }
        } else {
            "cancelled"
        }
        .into())
    }

    pub fn copy(paths: &[String]) -> Result<(), String> {
        use windows_sys::Win32::System::DataExchange::{CloseClipboard, EmptyClipboard, OpenClipboard, SetClipboardData};
        use windows_sys::Win32::System::Memory::{GlobalAlloc, GlobalLock, GlobalUnlock, GMEM_MOVEABLE};
        use windows_sys::Win32::System::Ole::CF_HDROP;
        use windows_sys::Win32::UI::Shell::DROPFILES;

        // DROPFILES header, then each path NUL-terminated, then a final NUL.
        let mut list: Vec<u16> = Vec::new();
        for p in paths {
            list.extend(p.encode_utf16());
            list.push(0);
        }
        list.push(0);
        let header = std::mem::size_of::<DROPFILES>();
        let bytes = header + list.len() * 2;
        unsafe {
            let mem = GlobalAlloc(GMEM_MOVEABLE, bytes);
            if mem.is_null() {
                return Err("out of memory".into());
            }
            let ptr = GlobalLock(mem) as *mut u8;
            let df = DROPFILES { pFiles: header as u32, pt: std::mem::zeroed(), fNC: 0, fWide: 1 };
            std::ptr::copy_nonoverlapping(&df as *const DROPFILES as *const u8, ptr, header);
            std::ptr::copy_nonoverlapping(list.as_ptr() as *const u8, ptr.add(header), list.len() * 2);
            GlobalUnlock(mem);
            if OpenClipboard(std::ptr::null_mut()) == 0 {
                return Err("clipboard busy".into());
            }
            EmptyClipboard();
            let ok = !SetClipboardData(CF_HDROP as u32, mem).is_null();
            CloseClipboard();
            if ok {
                Ok(())
            } else {
                Err("could not set the clipboard".into())
            }
        }
    }
}

#[cfg(not(windows))]
mod imp {
    pub fn drag(_paths: &[String]) -> Result<String, String> {
        Err("Windows only".into())
    }
    pub fn copy(_paths: &[String]) -> Result<(), String> {
        Err("Windows only".into())
    }
}
