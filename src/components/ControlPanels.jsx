import { useCallback, useEffect, useState } from "react";
import { motion } from "framer-motion";
import { Bluetooth, Check, ExternalLink, Lock, RefreshCw, Speaker, Volume1, Volume2, VolumeX, Wifi, WifiOff } from "lucide-react";
import { invoke, isTauri } from "../lib/tauri";

/*
 * The dock's Wi-Fi, Bluetooth and Sound panels (like macOS Control Center),
 * shown above their icon in the overlay window.
 */

const SPRING = { type: "spring", stiffness: 420, damping: 34 };

const DEMO = {
  status: { wifiOn: true, wifi: { connected: true, ssid: "Home Wi-Fi", signal: 86 }, bluetoothOn: true, volume: { level: 0.6, muted: false, device: "Speakers (Realtek Audio)" }, internet: true },
  networks: [
    { ssid: "Home Wi-Fi", signal: 86, secure: true, saved: true, connected: true },
    { ssid: "Office 5G", signal: 64, secure: true, saved: true, connected: false },
    { ssid: "Cafe Free", signal: 40, secure: false, saved: false, connected: false },
  ],
  devices: [
    { name: "boAt Airdopes", connected: true },
    { name: "Logitech Mouse", connected: false },
  ],
};

function useStatus() {
  const [status, setStatus] = useState(null);
  const refresh = useCallback(() => invoke("control_status", {}, DEMO.status).then((s) => s && setStatus(s)), []);
  useEffect(() => {
    refresh();
    const id = setInterval(refresh, 2000);
    return () => clearInterval(id);
  }, [refresh]);
  return [status, setStatus, refresh];
}

export default function ControlPanel({ kind, anchor, onClose }) {
  const width = 320;
  const left = anchor ? Math.max(12, Math.min(window.innerWidth - width - 12, anchor.x + anchor.w / 2 - width / 2)) : window.innerWidth / 2 - width / 2;
  const bottom = anchor ? window.innerHeight - anchor.y + 16 : 110;
  const originX = anchor ? anchor.x + anchor.w / 2 - left : width / 2;
  return (
    <motion.div
      className="absolute overflow-hidden rounded-[22px] bg-white/80 p-4 text-[13px] shadow-2xl ring-1 ring-black/10 backdrop-blur-2xl dark:bg-[#1e1e20]/85 dark:ring-white/10"
      style={{ width, left, bottom, transformOrigin: `${originX}px 110%` }}
      initial={{ opacity: 0, scale: 0.6, y: 20 }}
      animate={{ opacity: 1, scale: 1, y: 0, transition: SPRING }}
      exit={{ opacity: 0, scale: 0.6, y: 20, transition: { duration: 0.18 } }}
      onMouseDown={(e) => e.stopPropagation()}
    >
      {kind === "wifi" && <WifiPanel onClose={onClose} />}
      {kind === "bluetooth" && <BluetoothPanel onClose={onClose} />}
      {kind === "volume" && <SoundPanel />}
    </motion.div>
  );
}

function Header({ icon: Icon, title, on, onToggle, tint = "#0a84ff" }) {
  return (
    <div className="mb-3 flex items-center gap-3">
      <span className="grid h-9 w-9 place-items-center rounded-full text-white" style={{ background: on === false ? "#8e8e93" : tint }}>
        <Icon size={18} strokeWidth={2.3} />
      </span>
      <div className="flex-1 text-[15px] font-semibold">{title}</div>
      {onToggle && <Switch on={!!on} onChange={onToggle} />}
    </div>
  );
}

function Switch({ on, onChange }) {
  return (
    <button
      role="switch"
      aria-checked={on}
      onClick={() => onChange(!on)}
      className={`relative h-[22px] w-[38px] shrink-0 rounded-full transition-colors ${on ? "bg-[#34c759]" : "bg-black/[0.15] dark:bg-white/[0.2]"}`}
    >
      <motion.span className="absolute top-[2px] h-[18px] w-[18px] rounded-full bg-white shadow" animate={{ left: on ? 18 : 2 }} transition={SPRING} />
    </button>
  );
}

function SettingsLink({ uri, children, onClose }) {
  return (
    <button
      onClick={() => {
        invoke("launch_app", { target: uri, args: null, fallback: null, process: null });
        onClose?.();
      }}
      className="mt-3 flex w-full items-center justify-between rounded-lg px-2 py-1.5 text-left font-medium text-black/70 hover:bg-black/5 dark:text-white/75 dark:hover:bg-white/10"
    >
      {children}
      <ExternalLink size={13} className="opacity-50" />
    </button>
  );
}

function Bars({ signal }) {
  const n = signal > 75 ? 3 : signal > 45 ? 2 : 1;
  return (
    <svg viewBox="0 0 24 24" width="16" height="16" fill="none" stroke="currentColor" strokeWidth="2.4" strokeLinecap="round">
      <path d="M3 9.5a13 13 0 0 1 18 0" opacity={n >= 3 ? 1 : 0.25} />
      <path d="M6 13a8.5 8.5 0 0 1 12 0" opacity={n >= 2 ? 1 : 0.25} />
      <path d="M9.2 16.4a4 4 0 0 1 5.6 0" />
      <circle cx="12" cy="19.5" r="1.2" fill="currentColor" stroke="none" />
    </svg>
  );
}

/* ---------------- Wi-Fi ---------------- */

function WifiPanel({ onClose }) {
  const [status, setStatus, refresh] = useStatus();
  const [networks, setNetworks] = useState(null);
  const [busy, setBusy] = useState(null);
  const loadNetworks = useCallback(() => {
    setNetworks(null);
    invoke("wifi_networks", {}, DEMO.networks).then((l) => setNetworks(l ?? []));
  }, []);
  useEffect(loadNetworks, [loadNetworks]);

  const on = status?.wifiOn !== false;
  const connect = async (n) => {
    if (n.connected) return;
    if (!n.saved) {
      // New network (needs a password): Windows' own network list handles that.
      invoke("launch_app", { target: "ms-availablenetworks:", args: null, fallback: "ms-settings:network-wifi", process: null });
      onClose?.();
      return;
    }
    setBusy(n.ssid);
    await invoke("wifi_connect", { ssid: n.ssid });
    setTimeout(() => {
      setBusy(null);
      refresh();
      loadNetworks();
    }, 3000);
  };

  return (
    <>
      <Header
        icon={on ? Wifi : WifiOff}
        title="Wi-Fi"
        on={on}
        onToggle={(v) => {
          setStatus((s) => (s ? { ...s, wifiOn: v } : s));
          invoke("set_radio", { kind: "wifi", on: v }).then(() => setTimeout(() => (refresh(), loadNetworks()), 2500));
        }}
      />
      {on && (
        <>
          {status?.wifi?.connected && (
            <div className="mb-2 flex items-center justify-between rounded-xl bg-[var(--accent-dark,#0a84ff)]/10 px-3 py-2 text-[var(--accent-dark,#0a84ff)]">
              <div>
                <div className="font-semibold">{status.wifi.ssid}</div>
                <div className="text-[11.5px] opacity-80">{status.internet ? "Connected · Internet" : "Connected · No internet"}</div>
              </div>
              <Bars signal={status.wifi.signal} />
            </div>
          )}
          <div className="mb-1 flex items-center justify-between px-1 text-[11.5px] font-semibold text-black/45 dark:text-white/45">
            Networks
            <button onClick={loadNetworks} aria-label="Refresh" className="rounded p-1 hover:bg-black/5 dark:hover:bg-white/10">
              <RefreshCw size={12} />
            </button>
          </div>
          <div className="max-h-[220px] overflow-y-auto">
            {networks === null && <div className="px-2 py-3 text-black/45 dark:text-white/45">Looking for networks…</div>}
            {networks?.length === 0 && <div className="px-2 py-3 text-black/45 dark:text-white/45">No networks found</div>}
            {networks?.map((n) => (
              <button
                key={n.ssid}
                onClick={() => connect(n)}
                className="flex w-full items-center gap-2.5 rounded-lg px-2 py-1.5 text-left hover:bg-black/5 dark:hover:bg-white/10"
              >
                <span className={n.connected ? "text-[var(--accent-dark,#0a84ff)]" : "opacity-70"}>
                  <Bars signal={n.signal} />
                </span>
                <span className="min-w-0 flex-1 truncate font-medium">{n.ssid}</span>
                {busy === n.ssid ? (
                  <RefreshCw size={13} className="animate-spin opacity-60" />
                ) : n.connected ? (
                  <Check size={15} className="text-[var(--accent-dark,#0a84ff)]" />
                ) : n.secure ? (
                  <Lock size={12} className="opacity-45" />
                ) : null}
              </button>
            ))}
          </div>
          {status?.wifi?.connected && (
            <button
              onClick={() => invoke("wifi_disconnect").then(() => setTimeout(() => (refresh(), loadNetworks()), 1500))}
              className="mt-1 w-full rounded-lg px-2 py-1.5 text-left font-medium text-[#ff3b30] hover:bg-black/5 dark:hover:bg-white/10"
            >
              Disconnect
            </button>
          )}
        </>
      )}
      <SettingsLink uri="ms-settings:network-wifi" onClose={onClose}>
        Wi-Fi Settings…
      </SettingsLink>
    </>
  );
}

/* ---------------- Bluetooth ---------------- */

function BluetoothPanel({ onClose }) {
  const [status, setStatus, refresh] = useStatus();
  const [devices, setDevices] = useState(null);
  const load = useCallback(() => invoke("bluetooth_devices", {}, DEMO.devices).then((l) => setDevices(l ?? [])), []);
  useEffect(() => {
    load();
    const id = setInterval(load, 4000);
    return () => clearInterval(id);
  }, [load]);
  const on = status?.bluetoothOn !== false;
  return (
    <>
      <Header
        icon={Bluetooth}
        title="Bluetooth"
        on={on}
        onToggle={(v) => {
          setStatus((s) => (s ? { ...s, bluetoothOn: v } : s));
          invoke("set_radio", { kind: "bluetooth", on: v }).then(() => setTimeout(() => (refresh(), load()), 1500));
        }}
      />
      {on && (
        <>
          <div className="mb-1 px-1 text-[11.5px] font-semibold text-black/45 dark:text-white/45">My devices</div>
          <div className="max-h-[220px] overflow-y-auto">
            {devices === null && <div className="px-2 py-3 text-black/45 dark:text-white/45">Loading…</div>}
            {devices?.length === 0 && <div className="px-2 py-3 text-black/45 dark:text-white/45">No paired devices yet</div>}
            {devices?.map((d) => (
              <button
                key={d.name}
                onClick={() => {
                  invoke("launch_app", { target: "ms-settings:bluetooth", args: null, fallback: null, process: null });
                  onClose?.();
                }}
                title="Open Bluetooth settings to connect or disconnect"
                className="flex w-full items-center gap-2.5 rounded-lg px-2 py-1.5 text-left hover:bg-black/5 dark:hover:bg-white/10"
              >
                <span className={`grid h-7 w-7 place-items-center rounded-full ${d.connected ? "bg-[var(--accent-dark,#0a84ff)] text-white" : "bg-black/[0.08] dark:bg-white/[0.12]"}`}>
                  <Bluetooth size={14} />
                </span>
                <span className="min-w-0 flex-1">
                  <span className="block truncate font-medium">{d.name}</span>
                  <span className="block text-[11px] text-black/45 dark:text-white/45">{d.connected ? "Connected" : "Not connected"}</span>
                </span>
              </button>
            ))}
          </div>
        </>
      )}
      <SettingsLink uri="ms-settings:bluetooth" onClose={onClose}>
        Bluetooth Settings… (connect & add devices)
      </SettingsLink>
    </>
  );
}

/* ---------------- Sound ---------------- */

function SoundPanel() {
  const [status, setStatus] = useStatus();
  const v = status?.volume;
  const level = v?.level ?? 0;
  const muted = !!v?.muted;
  const Icon = muted || level === 0 ? VolumeX : level < 0.5 ? Volume1 : Volume2;
  const setLevel = (l) => {
    setStatus((s) => (s ? { ...s, volume: { ...(s.volume ?? {}), level: l, muted: false } } : s));
    invoke("set_volume", { level: l });
  };
  return (
    <>
      <Header icon={Speaker} title="Sound" tint="#ff2d55" />
      <div className="flex items-center gap-3">
        <button
          onClick={() => {
            setStatus((s) => (s ? { ...s, volume: { ...(s.volume ?? {}), muted: !muted } } : s));
            invoke("set_mute", { muted: !muted });
          }}
          aria-label={muted ? "Unmute" : "Mute"}
          className="grid h-8 w-8 place-items-center rounded-full hover:bg-black/5 dark:hover:bg-white/10"
        >
          <Icon size={18} />
        </button>
        <div className="relative flex h-7 flex-1 items-center">
          <div className="absolute inset-x-0 h-7 overflow-hidden rounded-full bg-black/[0.08] dark:bg-white/[0.12]">
            <div className="h-full rounded-full bg-white shadow dark:bg-white/90" style={{ width: `${(muted ? 0 : level) * 100}%`, minWidth: 28 }} />
          </div>
          <input
            type="range"
            min={0}
            max={1}
            step={0.01}
            value={muted ? 0 : level}
            onChange={(e) => setLevel(Number(e.target.value))}
            aria-label="Volume"
            className="relative h-7 w-full cursor-pointer opacity-0"
          />
        </div>
        <span className="w-9 text-right text-[12px] tabular-nums text-black/55 dark:text-white/60">{Math.round((muted ? 0 : level) * 100)}%</span>
      </div>
      {v?.device && (
        <div className="mt-3 flex items-center gap-2 rounded-xl bg-black/[0.04] px-3 py-2 dark:bg-white/[0.06]">
          <Speaker size={14} className="opacity-60" />
          <span className="truncate font-medium">{v.device}</span>
        </div>
      )}
      <SettingsLink uri="ms-settings:sound">Sound Settings… (choose output)</SettingsLink>
      {!isTauri && <div className="mt-1 text-[11px] opacity-40">Preview</div>}
    </>
  );
}
