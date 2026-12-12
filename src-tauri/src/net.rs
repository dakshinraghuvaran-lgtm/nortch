//! Small HTTPS helpers (Windows' own HTTP client, so no extra TLS library).

use std::time::Duration;

/// GET a URL as text. None on any error, a non-2xx answer, or after `timeout`.
pub fn get_text(url: &str, timeout: Duration) -> Option<String> {
    run(url.to_string(), timeout, false).and_then(|b| String::from_utf8(b).ok())
}

/// GET a URL as bytes (e.g. an installer). None on any error or after `timeout`.
pub fn get_bytes(url: &str, timeout: Duration) -> Option<Vec<u8>> {
    run(url.to_string(), timeout, true)
}

fn run(url: String, timeout: Duration, binary: bool) -> Option<Vec<u8>> {
    let (tx, rx) = std::sync::mpsc::channel();
    std::thread::spawn(move || {
        let got = std::panic::catch_unwind(|| imp::get(&url, binary)).ok().flatten();
        let _ = tx.send(got);
    });
    rx.recv_timeout(timeout).ok().flatten()
}

#[cfg(windows)]
mod imp {
    use windows::core::HSTRING;
    use windows::Foundation::Uri;
    use windows::Storage::Streams::DataReader;
    use windows::Web::Http::HttpClient;
    use windows::Win32::System::Com::{CoInitializeEx, COINIT_MULTITHREADED};

    pub fn get(url: &str, binary: bool) -> Option<Vec<u8>> {
        unsafe {
            let _ = CoInitializeEx(None, COINIT_MULTITHREADED);
        }
        let run = || -> windows::core::Result<Vec<u8>> {
            let client = HttpClient::new()?;
            let headers = client.DefaultRequestHeaders()?;
            let _ = headers.UserAgent()?.TryParseAdd(&HSTRING::from(concat!("Nortch/", env!("CARGO_PKG_VERSION"))));
            let uri = Uri::CreateUri(&HSTRING::from(url))?;
            if binary {
                let buf = client.GetBufferAsync(&uri)?.join()?;
                let len = buf.Length()? as usize;
                let reader = DataReader::FromBuffer(&buf)?;
                let mut out = vec![0u8; len];
                reader.ReadBytes(&mut out)?;
                Ok(out)
            } else {
                Ok(client.GetStringAsync(&uri)?.join()?.to_string().into_bytes())
            }
        };
        run().ok()
    }
}

#[cfg(not(windows))]
mod imp {
    pub fn get(_url: &str, _binary: bool) -> Option<Vec<u8>> {
        None
    }
}
