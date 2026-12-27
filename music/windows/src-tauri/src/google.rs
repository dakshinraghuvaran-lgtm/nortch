//! "Continue with Google": opens our sign-in page in the browser and waits, on this PC only, for
//! it to come back. What comes back is locked (cloud.js has the key), so nothing here reads it.
use std::io::{Read, Write};
use std::net::{TcpListener, TcpStream};
use std::time::{Duration, Instant};

const WAIT: Duration = Duration::from_secs(300);
const DONE: &str = "<!doctype html><meta charset=utf-8><title>Nortch Music</title><style>body{margin:0;min-height:100vh;display:grid;place-content:center;text-align:center;font:18px system-ui,sans-serif;background:#0e0d12;color:#f3f0ea}</style><h1>You're signed in</h1><p>Go back to Nortch Music. You can close this page.</p>";

/// The locked sign-in from "GET /?t=... HTTP/1.1".
fn sent(line: &str) -> Option<String> {
    let t = line.strip_prefix("GET /?t=")?.split(' ').next()?;
    (!t.is_empty() && t.bytes().all(|b| b.is_ascii_alphanumeric() || b == b'-' || b == b'_')).then(|| t.to_string())
}

fn answer(mut s: TcpStream) -> Option<String> {
    s.set_nonblocking(false).ok()?;
    s.set_read_timeout(Some(Duration::from_secs(5))).ok()?;
    let mut all = Vec::new();
    let mut b = [0u8; 4096];
    while all.len() < 32_768 && !all.windows(4).any(|w| w == b"\r\n\r\n") {
        match s.read(&mut b) {
            Ok(n) if n > 0 => all.extend_from_slice(&b[..n]),
            _ => break,
        }
    }
    let got = sent(String::from_utf8_lossy(&all).lines().next()?);
    let (status, body) = if got.is_some() { ("200 OK", DONE) } else { ("404 Not Found", "") };
    let _ = write!(s, "HTTP/1.1 {status}\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: {}\r\nConnection: close\r\n\r\n{body}", body.len());
    got
}

fn wait(l: TcpListener, until: Instant) -> Result<String, String> {
    l.set_nonblocking(true).map_err(|e| e.to_string())?;
    while Instant::now() < until {
        match l.accept() {
            Ok((s, _)) => {
                if let Some(t) = answer(s) {
                    return Ok(t);
                }
            }
            Err(_) => std::thread::sleep(Duration::from_millis(150)),
        }
    }
    Err("nobody signed in".into())
}

#[tauri::command]
pub async fn sign_in(app: tauri::AppHandle, page: String) -> Result<String, String> {
    if !page.starts_with("https://") {
        return Err("not a web page".into());
    }
    let got = tauri::async_runtime::spawn_blocking(move || {
        let l = TcpListener::bind("127.0.0.1:0").map_err(|e| e.to_string())?;
        let port = l.local_addr().map_err(|e| e.to_string())?.port();
        open(&format!("{page}{port}"))?;
        wait(l, Instant::now() + WAIT)
    })
    .await
    .map_err(|e| e.to_string())?;
    if got.is_ok() {
        crate::show(&app);
    }
    got
}

#[cfg(windows)]
fn open(url: &str) -> Result<(), String> {
    use windows::{core::{w, HSTRING, PCWSTR}, Win32::UI::{Shell::ShellExecuteW, WindowsAndMessaging::SW_SHOWNORMAL}};
    let r = unsafe { ShellExecuteW(None, w!("open"), &HSTRING::from(url), PCWSTR::null(), PCWSTR::null(), SW_SHOWNORMAL) };
    if r.0 as isize > 32 { Ok(()) } else { Err("no browser".into()) }
}
#[cfg(not(windows))]
fn open(url: &str) -> Result<(), String> {
    std::process::Command::new("xdg-open").arg(url).spawn().map(|_| ()).map_err(|e| e.to_string())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn comes_back() {
        assert_eq!(sent("GET /?t=ab-C_9 HTTP/1.1").as_deref(), Some("ab-C_9"));
        assert_eq!(sent("GET /favicon.ico HTTP/1.1"), None);
        assert_eq!(sent("GET /?t=a<b HTTP/1.1"), None);
        let l = TcpListener::bind("127.0.0.1:0").unwrap();
        let at = l.local_addr().unwrap();
        let ask = move |path: &'static str| {
            let mut s = TcpStream::connect(at).unwrap();
            write!(s, "GET {path} HTTP/1.1\r\nHost: x\r\n\r\n").unwrap();
            let mut t = String::new();
            let _ = s.read_to_string(&mut t);
            t
        };
        let h = std::thread::spawn(move || (ask("/favicon.ico"), ask("/?t=hello")));
        assert_eq!(wait(l, Instant::now() + Duration::from_secs(10)).as_deref(), Ok("hello"));
        let (a, b) = h.join().unwrap();
        assert!(a.contains("404") && b.contains("signed in"));
    }
}
