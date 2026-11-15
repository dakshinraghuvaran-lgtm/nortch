import { useEffect, useState } from "react";

const query = () => window.matchMedia?.("(prefers-color-scheme: dark)");

/**
 * "light" | "dark". `setting` is config.theme: "system" follows Windows'
 * app mode (WebView2 reports it through prefers-color-scheme).
 */
export function useTheme(setting = "system") {
  const [systemDark, setSystemDark] = useState(() => query()?.matches ?? true);
  useEffect(() => {
    const mq = query();
    if (!mq) return;
    const on = (e) => setSystemDark(e.matches);
    mq.addEventListener("change", on);
    return () => mq.removeEventListener("change", on);
  }, []);
  const theme = setting === "light" || setting === "dark" ? setting : systemDark ? "dark" : "light";
  useEffect(() => {
    document.documentElement.dataset.theme = theme;
    document.documentElement.style.colorScheme = theme;
  }, [theme]);
  return theme;
}
