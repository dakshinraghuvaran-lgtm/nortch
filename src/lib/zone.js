// The time zone clocks show (Settings → General; default India, Asia/Kolkata).
// Returns a Date whose local fields (hours, minutes, date…) are that zone's,
// so every clock is right even if Windows' own time zone is set wrong.
let zone = "Asia/Kolkata";
export function setZone(tz) {
  if (tz) zone = tz;
}
export function zonedNow() {
  const now = new Date();
  try {
    const z = new Date(now.toLocaleString("en-US", { timeZone: zone }));
    z.setMilliseconds(now.getMilliseconds());
    return z;
  } catch {
    return now;
  }
}
