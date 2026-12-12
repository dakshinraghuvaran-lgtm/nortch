import { useEffect, useState } from "react";
import { motion } from "framer-motion";
import { X } from "lucide-react";
import { assetUrl, invoke, isTauri, listenHere } from "../lib/tauri";

/*
 * Dock window previews (preview.rs): one card per window of the app you point at
 * in the Dock. Rust lays the cards out and draws each window's live picture in
 * its slot (on a click-through layer above); this page draws the cards and takes
 * the clicks: a card switches to its window, × closes it.
 */

const DEMO = !isTauri
  ? {
      width: 520,
      height: 162,
      more: 0,
      cards: [
        { hwnd: 1, title: "Nortch — GitHub — Google Chrome", exePath: "", x: 10, y: 10, w: 240, h: 142, tx: 18, ty: 40, tw: 224, th: 112 },
        { hwnd: 2, title: "Inbox — Gmail", exePath: "", x: 260, y: 10, w: 250, h: 142, tx: 268, ty: 40, tw: 234, th: 112 },
      ],
    }
  : null;

export default function Previews() {
  const [layout, setLayout] = useState(DEMO);
  const [hover, setHover] = useState(null);
  useEffect(() => listenHere("preview://show", (v) => v && setLayout(v)), []);
  if (!layout) return null;
  return (
    <div className="fixed inset-0 select-none text-white">
      <motion.div
        key={layout.cards.map((c) => c.hwnd).join(",")}
        initial={{ opacity: 0, y: 8, scale: 0.97 }}
        animate={{ opacity: 1, y: 0, scale: 1 }}
        transition={{ type: "spring", stiffness: 520, damping: 34 }}
        className="absolute inset-0 rounded-[18px] bg-[#1c1c1f]/[0.94] shadow-[0_18px_50px_-12px_rgb(0_0_0/0.6)] ring-1 ring-white/10"
      />
      {layout.cards.map((c) => (
        <div
          key={c.hwnd}
          className={`absolute cursor-pointer rounded-[12px] transition-colors ${hover === c.hwnd ? "bg-white/[0.12]" : ""}`}
          style={{ left: c.x, top: c.y, width: c.w, height: c.h }}
          onPointerEnter={() => setHover(c.hwnd)}
          onPointerLeave={() => setHover(null)}
          onClick={() => invoke("preview_activate", { hwnd: c.hwnd })}
          title={c.title}
        >
          <div className="flex items-center gap-1.5 px-2 pt-[5px]" style={{ height: 30 }}>
            {isTauri && c.exePath && (
              <img src={assetUrl(`/fileicon/${encodeURIComponent(c.exePath)}?s=32`)} alt="" className="h-4 w-4 shrink-0" onError={(e) => (e.currentTarget.style.display = "none")} />
            )}
            <span className="min-w-0 flex-1 truncate text-[11.5px] font-medium text-white/85">{c.title}</span>
            <button
              onClick={(e) => {
                e.stopPropagation();
                invoke("preview_close", { hwnd: c.hwnd });
              }}
              aria-label="Close window"
              className={`grid h-5 w-5 shrink-0 place-items-center rounded-full transition hover:bg-[#ff453a] ${hover === c.hwnd ? "opacity-100" : "opacity-0"}`}
            >
              <X size={12} strokeWidth={2.6} />
            </button>
          </div>
          {/* The live picture is drawn here by Windows (or this, if it can't). */}
          <div className="absolute rounded-[6px] bg-black/40" style={{ left: c.tx - c.x, top: c.ty - c.y, width: c.tw, height: c.th }} />
        </div>
      ))}
      {layout.more > 0 && <div className="absolute bottom-1 right-3 text-[10.5px] font-semibold text-white/50">+{layout.more} more</div>}
    </div>
  );
}
