//! The island's HUD: when the volume, the screen brightness or Caps Lock changes
//! (keyboard keys, the Windows flyout, any app), the island shows a small bar.
//!
//! Polled on one background thread (kept running by `log::supervised`):
//! * volume and mute of the default speakers (Core Audio)
//! * brightness from the active power plan (where Windows keeps the display
//!   brightness on laptops; it never changes on PCs without a dimmable screen)
//! * Caps Lock presses, with the real on/off read from the foreground app's input

use std::sync::atomic::{AtomicU64, Ordering};

use serde::Serialize;
use tauri::{AppHandle, Emitter, Manager};

/// Nortch's own volume slider is moving: don't show the HUD for it (until this time, ms).
static QUIET_UNTIL: AtomicU64 = AtomicU64::new(0);

fn now_ms() -> u64 {
    std::time::SystemTime::now()
        .duration_since(std::time::UNIX_EPOCH)
        .map_or(0, |d| d.as_millis() as u64)
}

/// Called when Nortch itself changes the volume (Dock, Volume widget).
pub fn quiet() {
    QUIET_UNTIL.store(now_ms() + 900, Ordering::Relaxed);
}

#[derive(Clone, Serialize)]
#[serde(rename_all = "camelCase")]
struct Hud {
    /// "volume" | "brightness" | "caps"
    kind: &'static str,
    /// 0–1 (volume, brightness)
    level: f32,
    /// muted (volume) / on (caps)
    on: bool,
}

pub fn spawn(app: AppHandle) {
    crate::log::supervised("hud", move || {
        #[cfg(windows)]
        imp::run(&app);
        #[cfg(not(windows))]
        let _ = &app;
    });
}

fn enabled(app: &AppHandle) -> bool {
    app.state::<crate::config::ConfigState>().get().island.hud
}

fn show(app: &AppHandle, hud: Hud) {
    let _ = app.emit_to("island", "hud://show", hud);
}

#[cfg(windows)]
mod imp {
    use super::{enabled, now_ms, show, Hud, QUIET_UNTIL};
    use std::sync::atomic::Ordering;
    use std::time::{Duration, Instant};
    use tauri::AppHandle;
    use windows::Win32::Media::Audio::Endpoints::IAudioEndpointVolume;
    use windows::Win32::Media::Audio::{eConsole, eRender, IMMDeviceEnumerator, MMDeviceEnumerator};
    use windows::Win32::System::Com::{CoCreateInstance, CoInitializeEx, CLSCTX_ALL, COINIT_MULTITHREADED};
    use windows_sys::core::GUID;

    const VIDEO_SUBGROUP: GUID = GUID::from_u128(0x7516b95f_f776_4464_8c53_06167f40cc99);
    const VIDEO_NORMAL_LEVEL: GUID = GUID::from_u128(0xaded5e82_b909_4619_9949_f5d71dac0bcb);

    fn endpoint() -> Option<IAudioEndpointVolume> {
        unsafe {
            let en: IMMDeviceEnumerator = CoCreateInstance(&MMDeviceEnumerator, None, CLSCTX_ALL).ok()?;
            let dev = en.GetDefaultAudioEndpoint(eRender, eConsole).ok()?;
            dev.Activate(CLSCTX_ALL, None).ok()
        }
    }

    fn volume(ep: &IAudioEndpointVolume) -> Option<(f32, bool)> {
        unsafe { Some((ep.GetMasterVolumeLevelScalar().ok()?, ep.GetMute().ok()?.as_bool())) }
    }

    /// Display brightness (0–100) of the active power plan, for the current power source.
    fn brightness() -> Option<u32> {
        use windows_sys::Win32::Foundation::LocalFree;
        use windows_sys::Win32::System::Power::{GetSystemPowerStatus, PowerGetActiveScheme, PowerReadACValueIndex, PowerReadDCValueIndex, SYSTEM_POWER_STATUS};
        unsafe {
            let mut scheme: *mut GUID = std::ptr::null_mut();
            if PowerGetActiveScheme(std::ptr::null_mut(), &mut scheme) != 0 || scheme.is_null() {
                return None;
            }
            let mut status: SYSTEM_POWER_STATUS = std::mem::zeroed();
            let on_battery = GetSystemPowerStatus(&mut status) != 0 && status.ACLineStatus == 0;
            let mut value = 0u32;
            let err = if on_battery {
                PowerReadDCValueIndex(std::ptr::null_mut(), scheme, &VIDEO_SUBGROUP, &VIDEO_NORMAL_LEVEL, &mut value)
            } else {
                PowerReadACValueIndex(std::ptr::null_mut(), scheme, &VIDEO_SUBGROUP, &VIDEO_NORMAL_LEVEL, &mut value)
            };
            LocalFree(scheme as _);
            (err == 0).then_some(value.min(100))
        }
    }

    /// Caps Lock's real on/off: the toggle lives in each app's input state, so read it
    /// through the app in front.
    fn caps_on() -> bool {
        use windows_sys::Win32::System::Threading::{AttachThreadInput, GetCurrentThreadId};
        use windows_sys::Win32::UI::Input::KeyboardAndMouse::{GetKeyState, VK_CAPITAL};
        use windows_sys::Win32::UI::WindowsAndMessaging::{GetForegroundWindow, GetWindowThreadProcessId};
        unsafe {
            let fg = GetForegroundWindow();
            let theirs = if fg.is_null() { 0 } else { GetWindowThreadProcessId(fg, std::ptr::null_mut()) };
            let ours = GetCurrentThreadId();
            let attached = theirs != 0 && theirs != ours && AttachThreadInput(ours, theirs, 1) != 0;
            let on = GetKeyState(VK_CAPITAL as i32) & 1 != 0;
            if attached {
                AttachThreadInput(ours, theirs, 0);
            }
            on
        }
    }

    fn caps_pressed() -> bool {
        use windows_sys::Win32::UI::Input::KeyboardAndMouse::{GetAsyncKeyState, VK_CAPITAL};
        unsafe { GetAsyncKeyState(VK_CAPITAL as i32) as u16 & 0x8000 != 0 }
    }

    pub fn run(app: &AppHandle) {
        unsafe {
            let _ = CoInitializeEx(None, COINIT_MULTITHREADED);
        }
        let mut ep: Option<IAudioEndpointVolume> = None;
        let mut ep_at = Instant::now() - Duration::from_secs(60);
        let mut last_vol: Option<(f32, bool)> = None;
        let mut last_bright: Option<u32> = None;
        let mut bright_at = Instant::now() - Duration::from_secs(60);
        let mut bright_fails = 0u32;
        let mut caps_was_down = false;
        loop {
            std::thread::sleep(Duration::from_millis(110));
            if !enabled(app) {
                last_vol = None;
                last_bright = None;
                std::thread::sleep(Duration::from_millis(600));
                continue;
            }
            // The default speakers can change (headphones in): look again every few seconds.
            if ep.is_none() || ep_at.elapsed() > Duration::from_secs(4) {
                ep = endpoint();
                ep_at = Instant::now();
            }
            if let Some(v) = ep.as_ref().and_then(volume) {
                if let Some((lv, lm)) = last_vol {
                    let changed = (v.0 - lv).abs() > 0.004 || v.1 != lm;
                    if changed && now_ms() > QUIET_UNTIL.load(Ordering::Relaxed) {
                        show(app, Hud { kind: "volume", level: v.0, on: v.1 });
                    }
                }
                last_vol = Some(v);
            } else {
                ep = None;
            }

            if bright_fails < 20 && bright_at.elapsed() > Duration::from_millis(350) {
                bright_at = Instant::now();
                match brightness() {
                    Some(b) => {
                        if last_bright.is_some_and(|lb| lb != b) {
                            show(app, Hud { kind: "brightness", level: b as f32 / 100.0, on: false });
                        }
                        last_bright = Some(b);
                    }
                    None => bright_fails += 1,
                }
            }

            let down = caps_pressed();
            if caps_was_down && !down {
                // Released: the toggle has flipped by now.
                std::thread::sleep(Duration::from_millis(30));
                show(app, Hud { kind: "caps", level: 0.0, on: caps_on() });
            }
            caps_was_down = down;
        }
    }
}
