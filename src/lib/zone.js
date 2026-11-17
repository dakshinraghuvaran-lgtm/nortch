// What time the clocks show.
// - Time zone: Settings → General (default India, Asia/Kolkata), so they're right
//   even if Windows' time zone is set wrong.
// - Correct time: the PC clock can drift (e.g. a few minutes slow), so Nortch asks
//   an internet time server how far off it is and corrects for it.
let zone = "Asia/Kolkata";
let offsetMs = 0;

export function setZone(tz) {
  if (tz) zone = tz;
}

/** Milliseconds to add to the PC clock (from the time server). */
export function setClockOffset(ms) {
  if (typeof ms === "number" && isFinite(ms)) offsetMs = ms;
}

export function clockOffset() {
  return offsetMs;
}

/** Correct "now" as an absolute moment. */
export function trueNow() {
  return new Date(Date.now() + offsetMs);
}

/** A Date whose local fields (hours, minutes, date…) are the chosen zone's, at the correct time. */
export function zonedNow() {
  const now = trueNow();
  try {
    const z = new Date(now.toLocaleString("en-US", { timeZone: zone }));
    z.setMilliseconds(now.getMilliseconds());
    return z;
  } catch {
    return now;
  }
}
