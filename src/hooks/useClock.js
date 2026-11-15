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
