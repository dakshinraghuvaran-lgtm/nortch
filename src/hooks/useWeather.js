import { useEffect, useState } from "react";
import { Cloud, CloudDrizzle, CloudFog, CloudLightning, CloudRain, CloudSnow, CloudSun, Moon, Sun } from "lucide-react";

const CODES = [
  [[0], "Clear", Sun],
  [[1, 2], "Partly Cloudy", CloudSun],
  [[3], "Cloudy", Cloud],
  [[45, 48], "Fog", CloudFog],
  [[51, 53, 55, 56, 57], "Drizzle", CloudDrizzle],
  [[61, 63, 65, 66, 67, 80, 81, 82], "Rain", CloudRain],
  [[71, 73, 75, 77, 85, 86], "Snow", CloudSnow],
  [[95, 96, 99], "Thunderstorm", CloudLightning],
];

/**
 * Current weather for a city from Open-Meteo (free, no account; only the city
 * name is sent). Refreshes every 20 minutes.
 * Returns null (no city / loading), { error }, or
 * { place, temp, high, low, label, Icon, night }.
 */
export function useWeather(city, fahrenheit) {
  const [data, setData] = useState(null);
  useEffect(() => {
    if (!city) {
      setData(null);
      return;
    }
    let alive = true;
    const load = async () => {
      try {
        const g = await fetch(`https://geocoding-api.open-meteo.com/v1/search?count=1&name=${encodeURIComponent(city)}`).then((r) => r.json());
        const place = g.results?.[0];
        if (!place) return alive && setData({ error: "City not found" });
        const unit = fahrenheit ? "&temperature_unit=fahrenheit" : "";
        const w = await fetch(
          `https://api.open-meteo.com/v1/forecast?latitude=${place.latitude}&longitude=${place.longitude}&current=temperature_2m,weather_code,is_day&hourly=temperature_2m,weather_code,is_day&daily=temperature_2m_max,temperature_2m_min&timezone=auto&forecast_days=2${unit}`
        ).then((r) => r.json());
        // The next six hours, from the current hour.
        const nowIdx = Math.max(0, (w.hourly?.time ?? []).findIndex((t) => t >= (w.current?.time ?? "").slice(0, 13)));
        const hours = (w.hourly?.time ?? []).slice(nowIdx, nowIdx + 6).map((t, i) => {
          const c = w.hourly.weather_code[nowIdx + i];
          const [, , HIcon] = CODES.find(([codes]) => codes.includes(c)) ?? CODES[2];
          return {
            label: i === 0 ? "Now" : new Date(t).toLocaleTimeString(undefined, { hour: "numeric" }),
            temp: Math.round(w.hourly.temperature_2m[nowIdx + i]),
            Icon: c === 0 && !w.hourly.is_day[nowIdx + i] ? Moon : HIcon,
          };
        });
        const code = w.current?.weather_code;
        const [, label, Icon0] = CODES.find(([codes]) => codes.includes(code)) ?? CODES[2];
        const night = !w.current?.is_day;
        if (alive)
          setData({
            place: place.name,
            temp: Math.round(w.current.temperature_2m),
            high: Math.round(w.daily.temperature_2m_max[0]),
            low: Math.round(w.daily.temperature_2m_min[0]),
            label,
            Icon: code === 0 && night ? Moon : Icon0,
            night,
            hours,
          });
      } catch {
        if (alive) setData({ error: "Offline" });
      }
    };
    load();
    const id = setInterval(load, 20 * 60_000);
    return () => {
      alive = false;
      clearInterval(id);
    };
  }, [city, fahrenheit]);
  return data;
}
