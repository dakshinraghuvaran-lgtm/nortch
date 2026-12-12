import { useEffect, useMemo, useRef, useState } from "react";
import { AnimatePresence, motion } from "framer-motion";
import { AppWindow, Calculator, Copy, File, Folder, Globe, PlayCircle, Ruler, Search as SearchIcon, Settings2, Coins, LayoutGrid } from "lucide-react";
import { SCREENS } from "./MoreWidgets";
import { calculate, convert, money } from "../lib/searchMath";
import { assetUrl, invoke, isTauri, listenHere } from "../lib/tauri";

/*
 * Nortch Search (Alt+Space): type and press Enter. Apps, Windows settings and
 * folders, your files, sums ("18% of 2500"), units ("10 km to miles"), money
 * ("100 usd to inr") and the web. Arrow keys pick, Esc closes.
 */

const DEMO_APPS = ["Calculator", "Camera", "Google Chrome", "Microsoft Edge", "Notepad", "Paint", "Photos", "Spotify", "Visual Studio Code", "WhatsApp", "Word"].map((name) => ({
  name,
  target: `shell:AppsFolder\\${name}`,
  process: null,
}));

const NORTCH = [
  { id: "nortch-settings", name: "Nortch Settings", run: () => invoke("show_settings", { page: null }), Icon: Settings2 },
  { id: "nortch-library", name: "App Library", run: () => invoke("show_library", { folder: null, panel: null, anchor: null }), Icon: LayoutGrid },
];

/** Other words people type for the Windows screens. */
const KEYWORDS = {
  settings: "control preferences options",
  wifi: "internet network wireless wlan",
  bluetooth: "headphones earbuds pair devices",
  display: "brightness screen monitor resolution scale",
  sound: "volume audio speaker speakers microphone",
  wallpaper: "background personalize theme",
  power: "battery sleep charging",
  update: "updates upgrade",
  installed: "uninstall programs remove apps",
  thispc: "explorer files computer drives disk",
  recycle: "trash bin deleted",
  taskmgr: "processes performance end task kill",
  terminal: "cmd command prompt powershell",
  screenshot: "snip capture print screen",
  lock: "lock screen sign out",
  clipboard: "paste history",
  emoji: "emojis smiley",
  "nortch-settings": "nortch preferences dock island widgets",
};

const flat = (s) => s.toLowerCase().replace(/[^\p{L}\p{N}]+/gu, "");

/** How well `name` matches `q` (0 = not at all). */
function score(name, q, keywords = "") {
  const n = name.toLowerCase();
  const nf = flat(name);
  const qf = flat(q);
  if (n === q || (qf && nf === qf)) return 1000;
  if (qf && nf.startsWith(qf)) return 790 - n.length;
  if (keywords && q.length >= 3 && keywords.split(" ").some((k) => k.startsWith(q))) return 450;
  if (n.startsWith(q)) return 800 - n.length;
  const words = n.split(/[\s\-_.]+/);
  if (words.some((w) => w.startsWith(q))) return 600 - n.length;
  // "vsc" → Visual Studio Code
  const initials = words.map((w) => w[0]).join("");
  if (q.length >= 2 && initials.startsWith(q)) return 500;
  if (n.includes(q)) return 300 - n.indexOf(q);
  return 0;
}

let appsCache = null;

export default function SearchWindow() {
  const [q, setQ] = useState("");
  const [sel, setSel] = useState(0);
  const [apps, setApps] = useState(appsCache ?? []);
  const [files, setFiles] = useState([]);
  const [fx, setFx] = useState(null);
  const input = useRef(null);
  const list = useRef(null);

  useEffect(() => {
    if (appsCache) return;
    invoke("installed_apps", {}, isTauri ? [] : DEMO_APPS).then((l) => {
      appsCache = l ?? [];
      setApps(appsCache);
    });
  }, []);

  // Opened again: same words, all selected (type to replace them).
  useEffect(() => {
    const focus = () => {
      input.current?.focus();
      input.current?.select();
      setSel(0);
    };
    focus();
    return listenHere("search://open", focus);
  }, []);

  // Clicking somewhere else closes it.
  useEffect(() => {
    if (!isTauri) return;
    const off = () => invoke("hide_search");
    window.addEventListener("blur", off);
    return () => window.removeEventListener("blur", off);
  }, []);

  const query = q.trim();
  const ql = query.toLowerCase();

  useEffect(() => {
    if (ql.length < 2) return setFiles([]);
    const t = setTimeout(() => invoke("search_files", { query: ql }, []).then((r) => setFiles(r ?? [])), 120);
    return () => clearTimeout(t);
  }, [ql]);

  const calc = useMemo(() => (query ? calculate(query) : null), [query]);
  const conv = useMemo(() => (query ? convert(query) : null), [query]);
  useEffect(() => {
    setFx(null);
    if (conv?.kind !== "currency") return;
    const t = setTimeout(
      () =>
        invoke("fx_rate", { from: conv.from, to: conv.to }, isTauri ? null : 83.4)
          .then((rate) => rate && setFx({ key: `${conv.from}${conv.to}`, rate }))
          .catch(() => {}),
      300
    );
    return () => clearTimeout(t);
  }, [conv?.kind, conv?.from, conv?.to]); // eslint-disable-line react-hooks/exhaustive-deps

  const close = () => (isTauri ? invoke("hide_search") : null);
  const copy = (text) => navigator.clipboard?.writeText(text).catch(() => {});

  const results = useMemo(() => {
    if (!ql) return [];
    const out = [];
    if (calc) out.push({ key: "calc", group: "Calculator", title: calc.text, sub: `${query} =`, Icon: Calculator, big: true, run: () => copy(String(calc.text).replace(/,/g, "")), hint: "Enter copies" });
    if (conv?.kind === "unit") out.push({ key: "unit", group: "Convert", title: conv.text, sub: query, Icon: Ruler, big: true, run: () => copy(String(conv.text)), hint: "Enter copies" });
    if (conv?.kind === "currency") {
      const ok = fx?.key === `${conv.from}${conv.to}`;
      const text = ok ? money(conv.amount * fx.rate, conv.to) : "Getting today's rate…";
      out.push({ key: "fx", group: "Currency", title: text, sub: `${money(conv.amount, conv.from)} · ECB rate`, Icon: Coins, big: true, run: () => ok && copy(text), hint: ok ? "Enter copies" : "" });
    }
    const appHits = apps
      .map((a) => ({ a, s: score(a.name, ql) }))
      .filter((x) => x.s > 0)
      .sort((x, y) => y.s - x.s)
      .slice(0, 6);
    for (const { a } of appHits) {
      const m = /^shell:AppsFolder\\(.+)$/i.exec(a.target ?? "");
      out.push({
        key: `app:${a.target}`,
        group: "Apps",
        title: a.name,
        sub: "App",
        icon: isTauri && m ? assetUrl(`/appicon/${encodeURIComponent(m[1])}`) : null,
        Icon: AppWindow,
        run: () => invoke("launch_app", { target: a.target, args: null, fallback: null, process: a.process ?? null }),
      });
    }
    const screens = [...NORTCH, ...SCREENS]
      .map((s) => ({ s, sc: score(s.name, ql, KEYWORDS[s.id]) }))
      .filter((x) => x.sc > 0)
      .sort((x, y) => y.sc - x.sc)
      .slice(0, 4);
    for (const { s } of screens) {
      out.push({
        key: `screen:${s.id}`,
        group: "Settings & places",
        title: s.name,
        sub: s.run ? "Nortch" : s.action ? "Action" : "Windows",
        Icon: s.Icon,
        colors: s.colors,
        run: s.run ?? (() => (s.action ? invoke("quick_action", { name: s.action }) : invoke("launch_app", { target: s.target, args: null, fallback: s.fallback ?? null, process: null }))),
      });
    }
    for (const f of files) {
      out.push({
        key: `file:${f.path}`,
        group: "Files",
        title: f.name,
        sub: f.folder,
        icon: isTauri ? assetUrl(`/fileicon/${encodeURIComponent(f.path)}?s=64`) : null,
        Icon: f.dir ? Folder : File,
        run: () => invoke("shelf_open", { path: f.path }),
        alt: () => invoke("shelf_reveal", { path: f.path }),
      });
    }
    out.push({ key: "web", group: "Web", title: `Search the web for “${query}”`, sub: "Google", Icon: Globe, run: () => invoke("open_url", { url: `https://www.google.com/search?q=${encodeURIComponent(query)}` }) });
    out.push({ key: "yt", group: "Web", title: `Search YouTube for “${query}”`, sub: "YouTube", Icon: PlayCircle, run: () => invoke("open_url", { url: `https://www.youtube.com/results?search_query=${encodeURIComponent(query)}` }) });
    return out;
  }, [ql, query, calc, conv, fx, apps, files]); // eslint-disable-line react-hooks/exhaustive-deps

  const active = Math.min(sel, Math.max(0, results.length - 1));
  useEffect(() => setSel(0), [ql]);
  useEffect(() => {
    list.current?.querySelector(`[data-i="${active}"]`)?.scrollIntoView({ block: "nearest" });
  }, [active]);

  const run = (r, alt = false) => {
    if (!r) return;
    (alt && r.alt ? r.alt : r.run)();
    close();
  };
  const onKey = (e) => {
    if (e.key === "Escape") {
      e.preventDefault();
      if (q) setQ("");
      else close();
    } else if (e.key === "ArrowDown") {
      e.preventDefault();
      setSel((s) => Math.min(results.length - 1, s + 1));
    } else if (e.key === "ArrowUp") {
      e.preventDefault();
      setSel((s) => Math.max(0, s - 1));
    } else if (e.key === "Enter") {
      e.preventDefault();
      run(results[active], e.ctrlKey);
    }
  };

  let lastGroup = null;
  return (
    <div className="fixed inset-0 flex justify-center p-2 text-black dark:text-white">
      <motion.div
        initial={{ opacity: 0, y: -10, scale: 0.98 }}
        animate={{ opacity: 1, y: 0, scale: 1 }}
        transition={{ type: "spring", stiffness: 500, damping: 34 }}
        className="flex w-full flex-col self-start overflow-hidden rounded-[22px] bg-[#f6f6f8]/[0.97] shadow-[0_24px_70px_-10px_rgb(0_0_0/0.55)] ring-1 ring-black/10 dark:bg-[#1e1e22]/[0.97] dark:ring-white/10"
        style={{ maxHeight: "100%" }}
      >
        <div className="flex h-[60px] shrink-0 items-center gap-3 px-5">
          <SearchIcon size={22} className="shrink-0 opacity-50" />
          <input
            ref={input}
            value={q}
            onChange={(e) => setQ(e.target.value)}
            onKeyDown={onKey}
            autoFocus
            spellCheck={false}
            placeholder="Search apps, files, settings, sums, the web…"
            className="h-full min-w-0 flex-1 bg-transparent text-[21px] font-normal outline-none placeholder:text-black/35 dark:placeholder:text-white/35"
          />
          {!q && <kbd className="rounded-md bg-black/[0.06] px-1.5 py-0.5 text-[11px] font-semibold opacity-60 dark:bg-white/10">Esc</kbd>}
        </div>
        <AnimatePresence initial={false}>
          {results.length > 0 && (
            <motion.div
              ref={list}
              initial={{ height: 0, opacity: 0 }}
              animate={{ height: "auto", opacity: 1 }}
              exit={{ height: 0, opacity: 0 }}
              transition={{ type: "spring", stiffness: 500, damping: 40 }}
              className="min-h-0 overflow-y-auto border-t border-black/[0.06] p-2 [scrollbar-width:thin] dark:border-white/[0.07]"
            >
              {results.map((r, i) => {
                const header = r.group !== lastGroup ? r.group : null;
                lastGroup = r.group;
                const on = i === active;
                return (
                  <div key={r.key}>
                    {header && <div className="px-3 pb-1 pt-2 text-[11px] font-semibold uppercase tracking-[0.06em] opacity-45">{header}</div>}
                    <button
                      data-i={i}
                      onMouseMove={() => sel !== i && setSel(i)}
                      onClick={(e) => run(r, e.ctrlKey)}
                      className={`flex w-full items-center gap-3 rounded-[12px] px-3 text-left ${r.big ? "py-2.5" : "py-[7px]"} ${on ? "bg-sys-blue text-white dark:bg-sys-blue-dark" : ""}`}
                    >
                      <span
                        className={`grid shrink-0 place-items-center overflow-hidden rounded-[9px] ${r.big ? "h-10 w-10" : "h-8 w-8"} ${r.colors ? "text-white" : on ? "bg-white/20" : "bg-black/[0.06] dark:bg-white/[0.08]"}`}
                        style={r.colors ? { background: `linear-gradient(160deg, ${r.colors[0]}, ${r.colors[1]})` } : undefined}
                      >
                        {r.icon ? (
                          <img src={r.icon} alt="" className="h-[78%] w-[78%] object-contain" onError={(e) => (e.currentTarget.style.display = "none")} />
                        ) : r.Icon ? (
                          <r.Icon size={r.big ? 20 : 16} strokeWidth={2.2} />
                        ) : null}
                      </span>
                      <span className="min-w-0 flex-1">
                        <span className={`block truncate ${r.big ? "text-[20px] font-semibold tabular-nums" : "text-[14px] font-medium"}`}>{r.title}</span>
                        {r.sub && <span className={`block truncate text-[11.5px] ${on ? "text-white/75" : "opacity-50"}`}>{r.sub}</span>}
                      </span>
                      {on && (r.hint ?? (r.alt ? "Enter opens · Ctrl+Enter shows in folder" : "Enter")) && (
                        <span className="flex shrink-0 items-center gap-1 text-[11px] font-medium text-white/80">
                          {r.hint === "Enter copies" && <Copy size={11} />}
                          {r.hint ?? (r.alt ? "Enter opens · Ctrl+Enter shows in folder" : "Enter")}
                        </span>
                      )}
                    </button>
                  </div>
                );
              })}
            </motion.div>
          )}
        </AnimatePresence>
      </motion.div>
    </div>
  );
}
