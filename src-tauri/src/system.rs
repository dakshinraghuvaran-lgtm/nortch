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

#[tauri::command]
pub fn system_stats() -> Stats {
    imp::stats()
}

#[cfg(windows)]
mod imp {
    use super::{Battery, Stats};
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
                let mut last = LAST.lock().unwrap();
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
}

#[cfg(not(windows))]
mod imp {
    pub fn stats() -> super::Stats {
        super::Stats::default()
    }
}
