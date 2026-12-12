//! Wi-Fi, Bluetooth and volume for the dock's status icons and their panels.
//!
//! * Volume: Windows Core Audio (default output device): level, mute, name.
//! * Wi-Fi / Bluetooth on-off and paired Bluetooth devices: WinRT
//!   (Windows.Devices.Radios / Bluetooth / Enumeration).
//! * Wi-Fi network, nearby networks, connect: `netsh wlan`, in its own process.
//!
//! Windows has no public way for an app to connect a Bluetooth device, so the
//! panel shows what's paired/connected and opens Bluetooth settings for the rest.

use serde::Serialize;

#[derive(Clone, Debug, Default, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct Status {
    pub wifi_on: Option<bool>,
    pub wifi: Option<WifiNow>,
    pub bluetooth_on: Option<bool>,
    pub volume: Option<Volume>,
    pub internet: bool,
}

#[derive(Clone, Debug, Default, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct WifiNow {
    pub connected: bool,
    pub ssid: String,
    pub signal: u32,
}

#[derive(Clone, Debug, Default, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct Volume {
    /// 0.0 – 1.0
    pub level: f32,
    pub muted: bool,
    pub device: String,
}

#[derive(Clone, Debug, Default, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct Network {
    pub ssid: String,
    pub signal: u32,
    pub secure: bool,
    pub saved: bool,
    pub connected: bool,
}

#[derive(Clone, Debug, Default, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct BtDevice {
    pub name: String,
    pub connected: bool,
}

async fn blocking<T: Send + 'static>(f: impl FnOnce() -> T + Send + 'static) -> Result<T, String> {
    tauri::async_runtime::spawn_blocking(f).await.map_err(|e| e.to_string())
}

#[tauri::command]
pub async fn control_status() -> Result<Status, String> {
    blocking(imp::status).await
}

#[tauri::command]
pub async fn set_volume(level: f32) -> Result<(), String> {
    crate::hud::quiet();
    blocking(move || imp::set_volume(level.clamp(0.0, 1.0))).await?
}

#[tauri::command]
pub async fn set_mute(muted: bool) -> Result<(), String> {
    crate::hud::quiet();
    blocking(move || imp::set_mute(muted)).await?
}

/// `kind`: "wifi" | "bluetooth"
#[tauri::command]
pub async fn set_radio(kind: String, on: bool) -> Result<(), String> {
    blocking(move || imp::set_radio(&kind, on)).await?
}

#[tauri::command]
pub async fn wifi_networks() -> Result<Vec<Network>, String> {
    blocking(imp::networks).await
}

#[tauri::command]
pub async fn wifi_connect(ssid: String) -> Result<(), String> {
    blocking(move || imp::connect(&ssid)).await?
}

#[tauri::command]
pub async fn wifi_disconnect() -> Result<(), String> {
    blocking(imp::disconnect).await?
}

#[tauri::command]
pub async fn bluetooth_devices() -> Result<Vec<BtDevice>, String> {
    blocking(imp::bt_devices).await
}

#[cfg(windows)]
mod imp {
    use super::*;
    use windows::core::Result as WinResult;

    fn com() {
        use windows::Win32::System::Com::{CoInitializeEx, COINIT_MULTITHREADED};
        // Already initialised (either way) is fine.
        unsafe {
            let _ = CoInitializeEx(None, COINIT_MULTITHREADED);
        }
    }

    /* ---------- volume ---------- */

    fn endpoint() -> WinResult<(windows::Win32::Media::Audio::IMMDevice, windows::Win32::Media::Audio::Endpoints::IAudioEndpointVolume)> {
        use windows::Win32::Media::Audio::Endpoints::IAudioEndpointVolume;
        use windows::Win32::Media::Audio::{eConsole, eRender, IMMDeviceEnumerator, MMDeviceEnumerator};
        use windows::Win32::System::Com::{CoCreateInstance, CLSCTX_ALL};
        com();
        unsafe {
            let en: IMMDeviceEnumerator = CoCreateInstance(&MMDeviceEnumerator, None, CLSCTX_ALL)?;
            let dev = en.GetDefaultAudioEndpoint(eRender, eConsole)?;
            let vol: IAudioEndpointVolume = dev.Activate(CLSCTX_ALL, None)?;
            Ok((dev, vol))
        }
    }

    fn volume() -> Option<Volume> {
        use windows::Win32::Devices::FunctionDiscovery::PKEY_Device_FriendlyName;
        use windows::Win32::System::Com::STGM_READ;
        let (dev, vol) = endpoint().ok()?;
        unsafe {
            let level = vol.GetMasterVolumeLevelScalar().ok()?;
            let muted = vol.GetMute().ok()?.as_bool();
            let device = dev
                .OpenPropertyStore(STGM_READ)
                .and_then(|s| s.GetValue(&PKEY_Device_FriendlyName))
                .map(|v| v.to_string())
                .unwrap_or_default();
            Some(Volume { level, muted, device })
        }
    }

    pub fn set_volume(level: f32) -> Result<(), String> {
        let (_, vol) = endpoint().map_err(|e| e.to_string())?;
        unsafe {
            if level > 0.0 {
                let _ = vol.SetMute(false, std::ptr::null());
            }
            vol.SetMasterVolumeLevelScalar(level, std::ptr::null()).map_err(|e| e.to_string())
        }
    }

    pub fn set_mute(muted: bool) -> Result<(), String> {
        let (_, vol) = endpoint().map_err(|e| e.to_string())?;
        unsafe { vol.SetMute(muted, std::ptr::null()).map_err(|e| e.to_string()) }
    }

    /* ---------- radios ---------- */

    fn radio(kind: windows::Devices::Radios::RadioKind) -> Option<windows::Devices::Radios::Radio> {
        use windows::Devices::Radios::Radio;
        com();
        let radios = Radio::GetRadiosAsync().ok()?.join().ok()?;
        radios.into_iter().find(|r| r.Kind().ok() == Some(kind))
    }

    fn radio_on(kind: windows::Devices::Radios::RadioKind) -> Option<bool> {
        radio(kind).and_then(|r| r.State().ok()).map(|s| s == windows::Devices::Radios::RadioState::On)
    }

    pub fn set_radio(kind: &str, on: bool) -> Result<(), String> {
        use windows::Devices::Radios::{RadioKind, RadioState};
        let k = if kind == "bluetooth" { RadioKind::Bluetooth } else { RadioKind::WiFi };
        let r = radio(k).ok_or("this PC has no such radio")?;
        let state = if on { RadioState::On } else { RadioState::Off };
        r.SetStateAsync(state).and_then(|op| op.join()).map(|_| ()).map_err(|e| e.to_string())
    }

    /* ---------- connectivity ---------- */

    fn internet() -> bool {
        use windows::Networking::Connectivity::{NetworkConnectivityLevel, NetworkInformation};
        com();
        NetworkInformation::GetInternetConnectionProfile()
            .and_then(|p| p.GetNetworkConnectivityLevel())
            .map(|l| l == NetworkConnectivityLevel::InternetAccess)
            .unwrap_or(false)
    }

    pub fn status() -> Status {
        use windows::Devices::Radios::RadioKind;
        Status {
            wifi_on: radio_on(RadioKind::WiFi),
            wifi: wifi_now(),
            bluetooth_on: radio_on(RadioKind::Bluetooth),
            volume: volume(),
            internet: internet(),
        }
    }

    /* ---------- Wi-Fi via netsh ---------- */

    fn netsh(args: &[&str]) -> Option<String> {
        let mut cmd = std::process::Command::new("netsh");
        cmd.args(args);
        crate::apps::output_within(cmd, 8).map(|o| String::from_utf8_lossy(&o).into_owned())
    }

    /// "    SSID                   : Home" → ("SSID", "Home")
    fn kv(line: &str) -> Option<(String, String)> {
        let (k, v) = line.split_once(':')?;
        Some((k.trim().to_string(), v.trim().to_string()))
    }

    fn wifi_now() -> Option<WifiNow> {
        let out = netsh(&["wlan", "show", "interfaces"])?;
        let mut now = WifiNow::default();
        let mut seen = false;
        for line in out.lines() {
            let Some((k, v)) = kv(line) else { continue };
            match k.as_str() {
                "State" => {
                    seen = true;
                    now.connected = v.eq_ignore_ascii_case("connected");
                }
                "SSID" => now.ssid = v,
                "Signal" => now.signal = v.trim_end_matches('%').parse().unwrap_or(0),
                _ => {}
            }
        }
        seen.then_some(now)
    }

    pub fn networks() -> Vec<Network> {
        let saved: Vec<String> = netsh(&["wlan", "show", "profiles"])
            .unwrap_or_default()
            .lines()
            .filter_map(kv)
            .filter(|(k, _)| k.contains("Profile"))
            .map(|(_, v)| v)
            .collect();
        let current = wifi_now().filter(|w| w.connected).map(|w| w.ssid);
        let mut list: Vec<Network> = Vec::new();
        for line in netsh(&["wlan", "show", "networks", "mode=bssid"]).unwrap_or_default().lines() {
            let t = line.trim();
            if t.starts_with("SSID ") {
                if let Some((_, name)) = kv(t) {
                    list.push(Network { ssid: name, ..Default::default() });
                }
            } else if let (Some(n), Some((k, v))) = (list.last_mut(), kv(t)) {
                match k.as_str() {
                    "Authentication" => n.secure = !v.eq_ignore_ascii_case("Open"),
                    "Signal" if n.signal == 0 => n.signal = v.trim_end_matches('%').parse().unwrap_or(0),
                    _ => {}
                }
            }
        }
        list.retain(|n| !n.ssid.is_empty());
        for n in &mut list {
            n.saved = saved.iter().any(|s| s == &n.ssid);
            n.connected = current.as_deref() == Some(n.ssid.as_str());
        }
        list.sort_by(|a, b| b.connected.cmp(&a.connected).then(b.signal.cmp(&a.signal)));
        list.dedup_by(|a, b| a.ssid == b.ssid);
        list
    }

    pub fn connect(ssid: &str) -> Result<(), String> {
        netsh(&["wlan", "connect", &format!("name={ssid}")]).map(|_| ()).ok_or_else(|| format!("couldn't connect to {ssid}"))
    }

    pub fn disconnect() -> Result<(), String> {
        netsh(&["wlan", "disconnect"]).map(|_| ()).ok_or_else(|| "couldn't disconnect".into())
    }

    /* ---------- Bluetooth devices ---------- */

    pub fn bt_devices() -> Vec<BtDevice> {
        use windows::Devices::Bluetooth::{BluetoothConnectionStatus, BluetoothDevice, BluetoothLEDevice};
        use windows::Devices::Enumeration::DeviceInformation;
        com();
        let mut out: Vec<BtDevice> = Vec::new();
        // Classic (headphones, speakers, keyboards…)
        if let Ok(infos) = BluetoothDevice::GetDeviceSelectorFromPairingState(true)
            .and_then(|sel| DeviceInformation::FindAllAsyncAqsFilter(&sel))
            .and_then(|op| op.join())
        {
            for info in infos {
                let (Ok(name), Ok(id)) = (info.Name(), info.Id()) else { continue };
                let connected = BluetoothDevice::FromIdAsync(&id)
                    .and_then(|op| op.join())
                    .and_then(|d| d.ConnectionStatus())
                    .map(|s| s == BluetoothConnectionStatus::Connected)
                    .unwrap_or(false);
                out.push(BtDevice { name: name.to_string(), connected });
            }
        }
        // Low energy (mice, earbuds' LE side, watches…)
        if let Ok(infos) = BluetoothLEDevice::GetDeviceSelectorFromPairingState(true)
            .and_then(|sel| DeviceInformation::FindAllAsyncAqsFilter(&sel))
            .and_then(|op| op.join())
        {
            for info in infos {
                let (Ok(name), Ok(id)) = (info.Name(), info.Id()) else { continue };
                let name = name.to_string();
                if out.iter().any(|d| d.name == name) {
                    continue;
                }
                let connected = BluetoothLEDevice::FromIdAsync(&id)
                    .and_then(|op| op.join())
                    .and_then(|d| d.ConnectionStatus())
                    .map(|s| s == BluetoothConnectionStatus::Connected)
                    .unwrap_or(false);
                out.push(BtDevice { name, connected });
            }
        }
        out.retain(|d| !d.name.trim().is_empty());
        out.sort_by(|a, b| b.connected.cmp(&a.connected).then(a.name.to_lowercase().cmp(&b.name.to_lowercase())));
        out
    }
}

#[cfg(not(windows))]
mod imp {
    use super::*;
    pub fn status() -> Status {
        Status::default()
    }
    pub fn set_volume(_l: f32) -> Result<(), String> {
        Ok(())
    }
    pub fn set_mute(_m: bool) -> Result<(), String> {
        Ok(())
    }
    pub fn set_radio(_k: &str, _on: bool) -> Result<(), String> {
        Ok(())
    }
    pub fn networks() -> Vec<Network> {
        Vec::new()
    }
    pub fn connect(_s: &str) -> Result<(), String> {
        Ok(())
    }
    pub fn disconnect() -> Result<(), String> {
        Ok(())
    }
    pub fn bt_devices() -> Vec<BtDevice> {
        Vec::new()
    }
}
