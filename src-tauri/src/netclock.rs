//! Correct time from the internet (SNTP), so the island and widgets are right
//! even when the PC's own clock has drifted (e.g. a few minutes slow).
//! Returns how far the PC clock is off: correct time = PC time + offset.

use std::io::{Read, Write};
use std::net::{TcpStream, ToSocketAddrs, UdpSocket};
use std::time::{Duration, SystemTime, UNIX_EPOCH};

const SERVERS: [&str; 4] = ["time.google.com", "time.windows.com", "time.cloudflare.com", "pool.ntp.org"];
/// Seconds between 1900-01-01 (NTP) and 1970-01-01 (Unix).
const NTP_TO_UNIX: f64 = 2_208_988_800.0;

fn now_ms() -> f64 {
    SystemTime::now().duration_since(UNIX_EPOCH).map(|d| d.as_secs_f64() * 1000.0).unwrap_or(0.0)
}

fn ask(host: &str) -> Option<f64> {
    let sock = UdpSocket::bind("0.0.0.0:0").ok()?;
    sock.set_read_timeout(Some(Duration::from_secs(3))).ok()?;
    let mut pkt = [0u8; 48];
    pkt[0] = 0x1B; // client, version 3
    let t1 = now_ms();
    sock.send_to(&pkt, (host, 123)).ok()?;
    let mut buf = [0u8; 48];
    let n = sock.recv(&mut buf).ok()?;
    let t4 = now_ms();
    if n < 48 {
        return None;
    }
    let secs = u32::from_be_bytes([buf[40], buf[41], buf[42], buf[43]]) as f64;
    let frac = u32::from_be_bytes([buf[44], buf[45], buf[46], buf[47]]) as f64 / 4_294_967_296.0;
    if secs == 0.0 {
        return None;
    }
    let server = (secs - NTP_TO_UNIX + frac) * 1000.0;
    // The server's time was read halfway through the round trip.
    Some(server - (t1 + t4) / 2.0)
}

/// Backup when the firewall blocks time servers: the "Date:" header of a plain web reply
/// (accurate to about a second, plenty for a clock showing minutes).
fn ask_http(host: &str) -> Option<f64> {
    let addr = (host, 80).to_socket_addrs().ok()?.next()?;
    let mut tcp = TcpStream::connect_timeout(&addr, Duration::from_secs(3)).ok()?;
    tcp.set_read_timeout(Some(Duration::from_secs(3))).ok()?;
    let t1 = now_ms();
    tcp.write_all(format!("HEAD / HTTP/1.1\r\nHost: {host}\r\nConnection: close\r\n\r\n").as_bytes()).ok()?;
    let mut buf = [0u8; 4096];
    let n = tcp.read(&mut buf).ok()?;
    let t4 = now_ms();
    let text = String::from_utf8_lossy(&buf[..n]);
    let date = text.lines().find_map(|l| l.strip_prefix("Date:").or_else(|| l.strip_prefix("date:")))?.trim();
    // "Tue, 17 Nov 2026 13:25:07 GMT"
    let p: Vec<&str> = date.split_whitespace().collect();
    if p.len() < 5 {
        return None;
    }
    let day: i64 = p[1].parse().ok()?;
    let month = ["Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"].iter().position(|m| *m == p[2])? as i64 + 1;
    let year: i64 = p[3].parse().ok()?;
    let hms: Vec<i64> = p[4].split(':').filter_map(|x| x.parse().ok()).collect();
    if hms.len() != 3 {
        return None;
    }
    // Days since 1970-01-01 (civil-from-days, Howard Hinnant).
    let (y, m) = if month <= 2 { (year - 1, month + 9) } else { (year, month - 3) };
    let era = y.div_euclid(400);
    let yoe = y - era * 400;
    let doy = (153 * m + 2) / 5 + day - 1;
    let doe = yoe * 365 + yoe / 4 - yoe / 100 + doy;
    let days = era * 146_097 + doe - 719_468;
    let secs = days * 86_400 + hms[0] * 3600 + hms[1] * 60 + hms[2];
    // The header is truncated to the second, so add half a second on average.
    Some(secs as f64 * 1000.0 + 500.0 - (t1 + t4) / 2.0)
}

/// Milliseconds to add to the PC clock to get the correct time (None if offline).
#[tauri::command]
pub async fn network_time_offset() -> Option<f64> {
    tauri::async_runtime::spawn_blocking(|| {
        let offset = SERVERS
            .iter()
            .find_map(|h| ask(h))
            .or_else(|| ["www.google.com", "www.microsoft.com"].iter().find_map(|h| ask_http(h)));
        match offset {
            Some(o) if o.abs() > 2000.0 => crate::log::line(format!("time: PC clock is off by {:.0} s; correcting", o / 1000.0)),
            None => crate::log::line("time: couldn't reach a time server; using the PC clock"),
            _ => {}
        }
        offset
    })
    .await
    .ok()
    .flatten()
}
