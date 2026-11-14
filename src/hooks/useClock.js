import { useEffect, useState } from "react";

/** Current time, re-rendering on each second boundary. */
export function useClock() {
  const [now, setNow] = useState(() => new Date());
  useEffect(() => {
    let t;
    const schedule = () => {
      t = setTimeout(() => {
        setNow(new Date());
        schedule();
      }, 1000 - (Date.now() % 1000) + 5);
    };
    schedule();
    return () => clearTimeout(t);
  }, []);
  return now;
}

export function formatTime(d, use24h) {
  let h = d.getHours();
  const m = String(d.getMinutes()).padStart(2, "0");
  if (use24h) return { hm: `${String(h).padStart(2, "0")}:${m}`, suffix: "" };
  const suffix = h >= 12 ? "PM" : "AM";
  h = h % 12 || 12;
  return { hm: `${h}:${m}`, suffix };
}

export function formatDate(d) {
  return d.toLocaleDateString(undefined, {
    weekday: "long",
    day: "numeric",
    month: "long",
  });
}

export function greeting(d) {
  const h = d.getHours();
  if (h < 5) return "Peaceful night";
  if (h < 12) return "Shubh prabhat";
  if (h < 17) return "Good afternoon";
  if (h < 21) return "Good evening";
  return "Peaceful night";
}
