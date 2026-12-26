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

/// One web request: extra headers, and a JSON body to POST (none: GET).
#[derive(Clone, Default)]
pub struct Req {
    pub url: String,
    pub headers: Vec<(&'static str, String)>,
    pub json: Option<String>,
}

/// The answer as text. None on any error, a non-2xx answer, or after `timeout`.
pub fn fetch(req: Req, timeout: Duration) -> Option<String> {
    let (tx, rx) = std::sync::mpsc::channel();
    std::thread::spawn(move || {
        let got = std::panic::catch_unwind(|| imp::fetch(&req)).ok().flatten();
        let _ = tx.send(got);
    });
    rx.recv_timeout(timeout).ok().flatten()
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
    use windows::Web::Http::{HttpClient, HttpMethod, HttpRequestMessage, HttpStringContent};
    use windows::Win32::System::Com::{CoInitializeEx, COINIT_MULTITHREADED};

    pub fn fetch(req: &super::Req) -> Option<String> {
        unsafe {
            let _ = CoInitializeEx(None, COINIT_MULTITHREADED);
        }
        let run = || -> windows::core::Result<String> {
            let client = HttpClient::new()?;
            let uri = Uri::CreateUri(&HSTRING::from(req.url.as_str()))?;
            let method = if req.json.is_some() { HttpMethod::Post()? } else { HttpMethod::Get()? };
            let msg = HttpRequestMessage::Create(&method, &uri)?;
            if let Some(body) = &req.json {
                let content = HttpStringContent::CreateFromStringWithEncodingAndMediaType(
                    &HSTRING::from(body.as_str()),
                    windows::Storage::Streams::UnicodeEncoding::Utf8,
                    &HSTRING::from("application/json"),
                )?;
                msg.SetContent(&content)?;
            }
            let headers = msg.Headers()?;
            for (k, v) in &req.headers {
                let _ = headers.TryAppendWithoutValidation(&HSTRING::from(*k), &HSTRING::from(v.as_str()));
            }
            let answer = client.SendRequestAsync(&msg)?.join()?;
            answer.EnsureSuccessStatusCode()?;
            // (Read as bytes: some sites don't say which letters they send, and it's always UTF-8.)
            let buf = answer.Content()?.ReadAsBufferAsync()?.join()?;
            let mut out = vec![0u8; buf.Length()? as usize];
            DataReader::FromBuffer(&buf)?.ReadBytes(&mut out)?;
            Ok(String::from_utf8_lossy(&out).into_owned())
        };
        run().ok()
    }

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

    /// (Not Windows: only for trying things out while developing.)
    pub fn fetch(req: &super::Req) -> Option<String> {
        let mut c = std::process::Command::new("curl");
        c.args(["-sfL", "--max-time", "9", &req.url]);
        for (k, v) in &req.headers {
            c.args(["-H", &format!("{k}: {v}")]);
        }
        if let Some(b) = &req.json {
            c.args(["-H", "Content-Type: application/json", "--data-raw", b]);
        }
        let out = c.output().ok()?;
        out.status.success().then(|| String::from_utf8_lossy(&out.stdout).into_owned())
    }
}
