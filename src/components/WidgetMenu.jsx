import { useEffect, useId, useLayoutEffect, useRef, useState } from "react";
import { createPortal } from "react-dom";
import { motion } from "framer-motion";
import { Check, ChevronRight, MoreHorizontal } from "lucide-react";
import { useExtraHit, useWidgetCtx } from "../lib/widgetLayer";

/*
 * The dark pop-up menus that widgets open from their ••• button: a panel over
 * the desktop (it takes clicks while open; a click outside closes it), menu
 * rows, switches and segmented choices.
 */

export function Popover({ anchor, width, height, onClose, children, align = "end" }) {
  const catcher = useRef(null);
  useExtraHit(catcher, true);
  const panel = useRef(null);
  const [h, setH] = useState(height);
  useLayoutEffect(() => {
    if (panel.current) setH(Math.min(height, panel.current.scrollHeight));
  }, [height, children]);
  useEffect(() => {
    const k = (e) => e.key === "Escape" && onClose();
    window.addEventListener("keydown", k);
    return () => window.removeEventListener("keydown", k);
  }, [onClose]);
  const W = window.innerWidth;
  const H = window.innerHeight;
  let left = align === "end" ? anchor.right - width : anchor.left;
  left = Math.max(8, Math.min(W - width - 8, left));
  let top = anchor.bottom + 8;
  if (top + h > H - 8) top = Math.max(8, Math.min(H - h - 8, anchor.top - h - 8));
  return createPortal(
    <div ref={catcher} className="pointer-events-auto fixed inset-0 z-[200]" onPointerDown={(e) => e.target === e.currentTarget && onClose()}>
      <motion.div
        ref={panel}
        initial={{ opacity: 0, scale: 0.9, y: -8 }}
        animate={{ opacity: 1, scale: 1, y: 0 }}
        transition={{ type: "spring", stiffness: 460, damping: 32 }}
        className="absolute flex flex-col overflow-hidden rounded-[18px] bg-[#1d1d20]/[0.88] text-white backdrop-blur-2xl backdrop-saturate-150 shadow-[0_24px_60px_-12px_rgb(0_0_0/0.65)] ring-1 ring-white/10"
        style={{ left, top, width, maxHeight: height, transformOrigin: align === "end" ? "top right" : "top left" }}
      >
        {children}
      </motion.div>
    </div>,
    document.body
  );
}

export function MenuRow({ Icon, color, label, hint, check, chevron, danger, onClick, right }) {
  return (
    <button
      onClick={onClick}
      className={`flex w-full items-center gap-2.5 rounded-[10px] px-2 py-[7px] text-left transition-colors hover:bg-white/10 ${danger ? "text-[#ff6b6b]" : ""}`}
    >
      {Icon && (
        <span
          className={`grid h-6 w-6 shrink-0 place-items-center rounded-full ${color ? "text-white" : "text-white/80"}`}
          style={color ? { background: color } : undefined}
        >
          <Icon size={13} strokeWidth={2.3} />
        </span>
      )}
      <span className="min-w-0 flex-1">
        <span className="block truncate text-[13px] font-medium">{label}</span>
        {hint && <span className="block truncate text-[11px] text-white/50">{hint}</span>}
      </span>
      {right}
      {check && <Check size={15} strokeWidth={2.6} className="shrink-0 text-[#7aa2ff]" />}
      {chevron && <ChevronRight size={15} className="shrink-0 text-white/40" />}
    </button>
  );
}

export function Switch({ on }) {
  return (
    <span className={`relative h-[18px] w-[30px] shrink-0 rounded-full transition-colors ${on ? "bg-[#34c759]" : "bg-white/20"}`}>
      <motion.span
        className="absolute top-[2px] h-[14px] w-[14px] rounded-full bg-white shadow"
        animate={{ left: on ? 14 : 2 }}
        transition={{ type: "spring", stiffness: 600, damping: 34 }}
      />
    </span>
  );
}

export function Segmented({ value, choices, onChange }) {
  // Each control gets its own pill (two in one menu must not share it).
  const pill = useId();
  return (
    <div className="flex rounded-[10px] bg-white/[0.08] p-[3px]">
      {choices.map(([k, label]) => (
        <button
          key={k}
          onClick={() => onChange(k)}
          className="relative flex-1 rounded-[8px] px-1 py-[5px] text-[11.5px] font-semibold"
        >
          {value === k && (
            <motion.span layoutId={pill} className="absolute inset-0 rounded-[8px] bg-white/20" transition={{ type: "spring", stiffness: 500, damping: 36 }} />
          )}
          <span className="relative">{label}</span>
        </button>
      ))}
    </div>
  );
}

export const Label = ({ children }) => <div className="px-2 pb-1 pt-2 text-[10.5px] font-semibold uppercase tracking-[0.08em] text-white/40">{children}</div>;

/** A widget's ••• button (hidden in the Settings gallery) and the menu it opens. */
export function useWidgetMenu() {
  const [anchor, setAnchor] = useState(null);
  const ctx = useWidgetCtx();
  const button = (className = "", label = "Options") =>
    ctx.preview ? null : (
      <button
        onClick={(e) => {
          e.stopPropagation();
          setAnchor(e.currentTarget.getBoundingClientRect());
        }}
        aria-label={label}
        title={label}
        className={`grid h-7 w-7 place-items-center rounded-full bg-black/30 text-white backdrop-blur-md transition hover:bg-black/45 ${className}`}
      >
        <MoreHorizontal size={16} strokeWidth={2.4} />
      </button>
    );
  return { anchor, setAnchor, close: () => setAnchor(null), button, ctx };
}
