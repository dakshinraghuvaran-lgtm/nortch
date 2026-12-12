//! The beat visualizer of the Desktop music player: what the PC is playing
//! (whatever app), as 24 frequency bands about 30 times a second.
//!
//! WASAPI "loopback" capture of the default speakers (the same sound you hear;
//! nothing is recorded or saved), a 1024-point FFT, then log-spaced bands with
//! automatic gain. Runs only while a page asks for it (`set_spectrum`), and gives
//! up quietly if the audio device can't be read (the visualizer then stays still).

use std::sync::atomic::{AtomicBool, AtomicU32, Ordering};

use serde::Serialize;
use tauri::AppHandle;

static STARTED: AtomicBool = AtomicBool::new(false);
/// How many pages want the bands right now.
static WANTED: AtomicU32 = AtomicU32::new(0);

pub const BANDS: usize = 24;
const N: usize = 1024;

#[derive(Clone, Serialize)]
struct Frame {
    /// 0–255 per band, low to high.
    b: Vec<u8>,
    /// Low-end energy 0–1 (for the pulse).
    bass: f32,
}

/// `on`: a page starts (true) or stops (false) showing the visualizer.
#[tauri::command]
pub fn set_spectrum(app: AppHandle, on: bool) {
    if on {
        WANTED.fetch_add(1, Ordering::Relaxed);
    } else {
        let _ = WANTED.fetch_update(Ordering::Relaxed, Ordering::Relaxed, |n| Some(n.saturating_sub(1)));
    }
    if on && !STARTED.swap(true, Ordering::Relaxed) {
        crate::log::supervised("spectrum", move || run(app.clone()));
    }
}

fn wanted() -> bool {
    WANTED.load(Ordering::Relaxed) > 0
}

fn run(app: AppHandle) {
    let mut an = Analyzer::new();
    loop {
        if !wanted() {
            std::thread::sleep(std::time::Duration::from_millis(300));
            continue;
        }
        #[cfg(windows)]
        {
            if let Err(e) = imp::capture(&app, &mut an) {
                crate::log::line(format!("spectrum: {e}"));
                // Device changed or busy: try again in a moment.
                std::thread::sleep(std::time::Duration::from_secs(2));
            }
        }
        #[cfg(not(windows))]
        {
            let _ = (&app, &mut an);
            std::thread::sleep(std::time::Duration::from_millis(500));
        }
    }
}

/// Turns samples into bands.
struct Analyzer {
    ring: Vec<f32>,
    at: usize,
    fresh: usize,
    rate: f32,
    smooth: [f32; BANDS],
    peak: f32,
    bass: f32,
    window: Vec<f32>,
}

impl Analyzer {
    fn new() -> Self {
        let window = (0..N).map(|i| 0.5 - 0.5 * (2.0 * std::f32::consts::PI * i as f32 / (N - 1) as f32).cos()).collect();
        Self { ring: vec![0.0; N], at: 0, fresh: 0, rate: 48_000.0, smooth: [0.0; BANDS], peak: 0.02, bass: 0.0, window }
    }

    fn push(&mut self, s: f32) {
        self.ring[self.at] = s;
        self.at = (self.at + 1) % N;
        self.fresh += 1;
    }

    fn frame(&mut self) -> Frame {
        let mut target = [0f32; BANDS];
        let mut bass = 0.0;
        if self.fresh > 0 {
            self.fresh = 0;
            let mut re: Vec<f32> = (0..N).map(|i| self.ring[(self.at + i) % N] * self.window[i]).collect();
            let mut im = vec![0f32; N];
            fft(&mut re, &mut im);
            let mag: Vec<f32> = (0..N / 2).map(|i| (re[i] * re[i] + im[i] * im[i]).sqrt()).collect();
            let hz = self.rate / N as f32;
            // Log-spaced bands from 40 Hz to 16 kHz.
            let (lo, hi) = (40f32.ln(), 16_000f32.ln());
            let mut loudest = 0f32;
            for (b, t) in target.iter_mut().enumerate() {
                let f0 = (lo + (hi - lo) * b as f32 / BANDS as f32).exp();
                let f1 = (lo + (hi - lo) * (b + 1) as f32 / BANDS as f32).exp();
                let (i0, i1) = (((f0 / hz) as usize).max(1), ((f1 / hz).ceil() as usize).clamp(2, N / 2));
                let i1 = i1.max(i0 + 1);
                let v = mag[i0..i1].iter().fold(0f32, |a, &m| a.max(m));
                // Highs are quieter: tilt them up a little.
                *t = v * (1.0 + b as f32 / BANDS as f32 * 1.5);
                loudest = loudest.max(*t);
            }
            // Automatic gain: follow the loudest band, slowly forget it.
            self.peak = (self.peak * 0.995).max(loudest).max(0.02);
            for t in target.iter_mut() {
                *t = (*t / self.peak).clamp(0.0, 1.0).powf(0.8);
            }
            bass = (target[0] + target[1] + target[2] + target[3]) / 4.0;
        }
        for (s, t) in self.smooth.iter_mut().zip(target) {
            // Rise fast, fall slowly.
            *s = if t > *s { *s + (t - *s) * 0.6 } else { *s * 0.82 + t * 0.18 };
        }
        self.bass = if bass > self.bass { self.bass + (bass - self.bass) * 0.7 } else { self.bass * 0.85 };
        Frame { b: self.smooth.iter().map(|v| (v * 255.0).round() as u8).collect(), bass: self.bass }
    }
}

/// In-place iterative radix-2 FFT (N a power of two).
fn fft(re: &mut [f32], im: &mut [f32]) {
    let n = re.len();
    let mut j = 0;
    for i in 1..n {
        let mut bit = n >> 1;
        while j & bit != 0 {
            j ^= bit;
            bit >>= 1;
        }
        j |= bit;
        if i < j {
            re.swap(i, j);
            im.swap(i, j);
        }
    }
    let mut len = 2;
    while len <= n {
        let ang = -2.0 * std::f32::consts::PI / len as f32;
        let (wr, wi) = (ang.cos(), ang.sin());
        for start in (0..n).step_by(len) {
            let (mut cr, mut ci) = (1f32, 0f32);
            for k in 0..len / 2 {
                let (a, b) = (start + k, start + k + len / 2);
                let (xr, xi) = (re[b] * cr - im[b] * ci, re[b] * ci + im[b] * cr);
                re[b] = re[a] - xr;
                im[b] = im[a] - xi;
                re[a] += xr;
                im[a] += xi;
                let t = cr * wr - ci * wi;
                ci = cr * wi + ci * wr;
                cr = t;
            }
        }
        len <<= 1;
    }
}

#[cfg(windows)]
mod imp {
    use super::{wanted, Analyzer};
    use std::time::{Duration, Instant};
    use tauri::{AppHandle, Emitter};
    use windows::Win32::Media::Audio::{
        eConsole, eRender, IAudioCaptureClient, IAudioClient, IMMDeviceEnumerator, MMDeviceEnumerator, AUDCLNT_SHAREMODE_SHARED,
        AUDCLNT_STREAMFLAGS_LOOPBACK, WAVEFORMATEX, WAVEFORMATEXTENSIBLE,
    };
    use windows::Win32::System::Com::{CoCreateInstance, CoInitializeEx, CoTaskMemFree, CLSCTX_ALL, COINIT_MULTITHREADED};

    const WAVE_FORMAT_IEEE_FLOAT: u16 = 3;
    const WAVE_FORMAT_EXTENSIBLE: u16 = 0xFFFE;
    const SILENT: u32 = 2; // AUDCLNT_BUFFERFLAGS_SILENT

    pub fn capture(app: &AppHandle, an: &mut Analyzer) -> Result<(), String> {
        unsafe {
            let _ = CoInitializeEx(None, COINIT_MULTITHREADED);
            let en: IMMDeviceEnumerator = CoCreateInstance(&MMDeviceEnumerator, None, CLSCTX_ALL).map_err(|e| e.to_string())?;
            let dev = en.GetDefaultAudioEndpoint(eRender, eConsole).map_err(|e| e.to_string())?;
            let client: IAudioClient = dev.Activate(CLSCTX_ALL, None).map_err(|e| e.to_string())?;
            let fmt: *mut WAVEFORMATEX = client.GetMixFormat().map_err(|e| e.to_string())?;
            if fmt.is_null() {
                return Err("no mix format".into());
            }
            let f = fmt.read_unaligned();
            let channels = (f.nChannels as usize).max(1);
            let bits = f.wBitsPerSample;
            let tag = f.wFormatTag;
            let float = tag == WAVE_FORMAT_IEEE_FLOAT
                || (tag == WAVE_FORMAT_EXTENSIBLE && {
                    let ext = fmt as *const WAVEFORMATEXTENSIBLE;
                    std::ptr::addr_of!((*ext).SubFormat).read_unaligned().data1 == 3
                });
            an.rate = f.nSamplesPerSec as f32;
            let init = client.Initialize(AUDCLNT_SHAREMODE_SHARED, AUDCLNT_STREAMFLAGS_LOOPBACK, 2_000_000, 0, fmt, None);
            CoTaskMemFree(Some(fmt as *const _));
            init.map_err(|e| e.to_string())?;
            let cap: IAudioCaptureClient = client.GetService().map_err(|e| e.to_string())?;
            client.Start().map_err(|e| e.to_string())?;
            let hz = f.nSamplesPerSec;
            crate::log::line(format!("spectrum: listening ({hz} Hz, {channels} ch, {bits}-bit{})", if float { " float" } else { "" }));

            let mut last = Instant::now();
            let result = loop {
                if !wanted() {
                    break Ok(());
                }
                std::thread::sleep(Duration::from_millis(12));
                let mut failed = None;
                loop {
                    let n = match cap.GetNextPacketSize() {
                        Ok(n) => n,
                        Err(e) => {
                            failed = Some(e.to_string());
                            break;
                        }
                    };
                    if n == 0 {
                        break;
                    }
                    let mut data: *mut u8 = std::ptr::null_mut();
                    let mut frames = 0u32;
                    let mut flags = 0u32;
                    if let Err(e) = cap.GetBuffer(&mut data, &mut frames, &mut flags, None, None) {
                        failed = Some(e.to_string());
                        break;
                    }
                    let count = frames as usize;
                    if flags & SILENT != 0 || data.is_null() {
                        (0..count).for_each(|_| an.push(0.0));
                    } else if float && bits == 32 {
                        let s = std::slice::from_raw_parts(data as *const f32, count * channels);
                        for fr in s.chunks_exact(channels) {
                            an.push(fr.iter().sum::<f32>() / channels as f32);
                        }
                    } else if bits == 16 {
                        let s = std::slice::from_raw_parts(data as *const i16, count * channels);
                        for fr in s.chunks_exact(channels) {
                            an.push(fr.iter().map(|&v| v as f32 / 32768.0).sum::<f32>() / channels as f32);
                        }
                    } else if bits == 32 {
                        let s = std::slice::from_raw_parts(data as *const i32, count * channels);
                        for fr in s.chunks_exact(channels) {
                            an.push(fr.iter().map(|&v| v as f32 / 2_147_483_648.0).sum::<f32>() / channels as f32);
                        }
                    }
                    let _ = cap.ReleaseBuffer(frames);
                }
                if let Some(e) = failed {
                    break Err(e);
                }
                if last.elapsed() >= Duration::from_millis(33) {
                    last = Instant::now();
                    let frame = an.frame();
                    let _ = app.emit_to("widgets", "spectrum://bands", frame.clone());
                    let _ = app.emit_to("lyrics", "spectrum://bands", frame.clone());
                    let _ = app.emit_to("island", "spectrum://bands", frame);
                }
            };
            let _ = client.Stop();
            result
        }
    }
}
