//! CPU / memory / battery / disk for the System widget and the island's
//! charging alert. Plain Win32 calls, cheap enough to poll every couple of seconds.

use serde::Serialize;

#[derive(Clone, Debug, Default, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct Stats {
    /// 0–100 since the previous call.
    pub cpu: f64,
    pub mem_used: u64,
    pub mem_total: u64,
    pub disk_free: u64,
    pub disk_total: u64,
    /// None on a PC without a battery.
    pub battery: Option<Battery>,
}

#[derive(Clone, Debug, Default, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct Battery {
    pub percent: u8,
    pub plugged_in: bool,
    pub charging: bool,
}

#[tauri::command(async)]
pub fn system_stats() -> Stats {
    imp::stats()
}

#[derive(Clone, Debug, Default, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct Drive {
    /// "C:"
    pub letter: String,
    /// Volume name, e.g. "Windows" ("" when it has none).
    pub label: String,
    pub free: u64,
    pub total: u64,
    pub removable: bool,
}

/// Fixed and removable drives with their free space (Storage widget).
#[tauri::command(async)]
pub fn drives() -> Vec<Drive> {
    imp::drives()
}

/// Bytes received and sent so far by the network adapters (Network widget; the page
/// turns two readings into a speed).
#[derive(Clone, Debug, Default, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct NetBytes {
    pub down: u64,
    pub up: u64,
}

#[tauri::command(async)]
pub fn net_bytes() -> NetBytes {
    imp::net_bytes()
}

#[cfg(windows)]
mod imp {
    use super::{Battery, Drive, NetBytes, Stats};
    use std::sync::Mutex;
    use windows_sys::Win32::Foundation::FILETIME;
    use windows_sys::Win32::Storage::FileSystem::GetDiskFreeSpaceExW;
    use windows_sys::Win32::System::Power::{GetSystemPowerStatus, SYSTEM_POWER_STATUS};
    use windows_sys::Win32::System::SystemInformation::{GlobalMemoryStatusEx, MEMORYSTATUSEX};
    use windows_sys::Win32::System::Threading::GetSystemTimes;

    static LAST: Mutex<Option<(u64, u64)>> = Mutex::new(None); // (idle, total)

    fn ft(f: FILETIME) -> u64 {
        ((f.dwHighDateTime as u64) << 32) | f.dwLowDateTime as u64
    }

    pub fn stats() -> Stats {
        let mut s = Stats::default();
        unsafe {
            let z = FILETIME { dwLowDateTime: 0, dwHighDateTime: 0 };
            let (mut idle, mut kernel, mut user) = (z, z, z);
            if GetSystemTimes(&mut idle, &mut kernel, &mut user) != 0 {
                let (idle, total) = (ft(idle), ft(kernel) + ft(user)); // kernel includes idle
                let mut last = LAST.lock().unwrap_or_else(std::sync::PoisonError::into_inner);
                if let Some((pi, pt)) = *last {
                    let (di, dt) = (idle.saturating_sub(pi), total.saturating_sub(pt));
                    if dt > 0 {
                        s.cpu = (100.0 * (1.0 - di as f64 / dt as f64)).clamp(0.0, 100.0);
                    }
                }
                *last = Some((idle, total));
            }

            let mut mem: MEMORYSTATUSEX = std::mem::zeroed();
            mem.dwLength = std::mem::size_of::<MEMORYSTATUSEX>() as u32;
            if GlobalMemoryStatusEx(&mut mem) != 0 {
                s.mem_total = mem.ullTotalPhys;
                s.mem_used = mem.ullTotalPhys - mem.ullAvailPhys;
            }

            let drive = crate::win::wide("C:\\");
            let (mut avail, mut total, mut free) = (0u64, 0u64, 0u64);
            if GetDiskFreeSpaceExW(drive.as_ptr(), &mut avail, &mut total, &mut free) != 0 {
                s.disk_free = avail;
                s.disk_total = total;
            }

            let mut ps: SYSTEM_POWER_STATUS = std::mem::zeroed();
            // BatteryFlag 128 = no system battery; 255 = unknown.
            if GetSystemPowerStatus(&mut ps) != 0 && ps.BatteryFlag != 128 && ps.BatteryLifePercent <= 100 {
                s.battery = Some(Battery {
                    percent: ps.BatteryLifePercent,
                    plugged_in: ps.ACLineStatus == 1,
                    charging: ps.BatteryFlag != 255 && ps.BatteryFlag & 8 != 0,
                });
            }
        }
        s
    }

    pub fn drives() -> Vec<Drive> {
        use windows_sys::Win32::Storage::FileSystem::{GetDriveTypeW, GetLogicalDrives, GetVolumeInformationW};
        const DRIVE_REMOVABLE: u32 = 2;
        const DRIVE_FIXED: u32 = 3;
        let mut out = Vec::new();
        let mask = unsafe { GetLogicalDrives() };
        for i in 0..26u32 {
            if mask & (1 << i) == 0 {
                continue;
            }
            let letter = format!("{}:", (b'A' + i as u8) as char);
            let root = crate::win::wide(&format!("{letter}\\"));
            let kind = unsafe { GetDriveTypeW(root.as_ptr()) };
            if kind != DRIVE_FIXED && kind != DRIVE_REMOVABLE {
                continue;
            }
            let (mut avail, mut total, mut free) = (0u64, 0u64, 0u64);
            // Fails for an empty card reader: skip it.
            if unsafe { GetDiskFreeSpaceExW(root.as_ptr(), &mut avail, &mut total, &mut free) } == 0 || total == 0 {
                continue;
            }
            let mut name = [0u16; 128];
            let ok = unsafe {
                GetVolumeInformationW(
                    root.as_ptr(),
                    name.as_mut_ptr(),
                    name.len() as u32,
                    std::ptr::null_mut(),
                    std::ptr::null_mut(),
                    std::ptr::null_mut(),
                    std::ptr::null_mut(),
                    0,
                )
            } != 0;
            let label = if ok {
                let n = name.iter().position(|&c| c == 0).unwrap_or(name.len());
                String::from_utf16_lossy(&name[..n])
            } else {
                String::new()
            };
            out.push(Drive { letter, label, free: avail, total, removable: kind == DRIVE_REMOVABLE });
        }
        out
    }

    pub fn net_bytes() -> NetBytes {
        use windows_sys::Win32::NetworkManagement::IpHelper::{FreeMibTable, GetIfTable2, MIB_IF_TABLE2};
        let mut n = NetBytes::default();
        unsafe {
            let mut table: *mut MIB_IF_TABLE2 = std::ptr::null_mut();
            if GetIfTable2(&mut table) != 0 || table.is_null() {
                return n;
            }
            let rows = std::slice::from_raw_parts((*table).Table.as_ptr(), (*table).NumEntries as usize);
            for r in rows {
                let flags = r.InterfaceAndOperStatusFlags._bitfield;
                let hardware = flags & 1 != 0;
                let filter = flags & 2 != 0;
                // Up, a real adapter, not loopback (24) and not one of Windows' filter layers
                // (they repeat the same traffic).
                if r.OperStatus == 1 && hardware && !filter && r.Type != 24 {
                    n.down += r.InOctets;
                    n.up += r.OutOctets;
                }
            }
            FreeMibTable(table as *const _);
        }
        n
    }
}

#[cfg(not(windows))]
mod imp {
    pub fn stats() -> super::Stats {
        super::Stats::default()
    }
    pub fn drives() -> Vec<super::Drive> {
        Vec::new()
    }
    pub fn net_bytes() -> super::NetBytes {
        super::NetBytes::default()
    }
}
