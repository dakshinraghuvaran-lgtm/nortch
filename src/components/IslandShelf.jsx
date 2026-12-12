import { useCallback, useEffect, useRef, useState } from "react";
import { AnimatePresence, motion, Reorder, useDragControls } from "framer-motion";
import { Check, ClipboardList, ClipboardPaste, Copy, File, FileImage, FileText, Folder, FolderOpen, Inbox, Trash2, X } from "lucide-react";
import { assetUrl, invoke, isTauri, listenHere } from "../lib/tauri";
import { setHitPinned } from "../hooks/useHitArea";

const SPRING = { type: "spring", stiffness: 420, damping: 32 };

/*
 * The Shelf: files and folders dropped on the island stay here (as links to the
 * originals) until you remove them, plus the last 20 things you copied.
 * Kept by Rust (shelf.rs, clipboard.rs), so they survive restarts.
 */
export function useShelf() {
  const [files, setFiles] = useState(isTauri ? [] : DEMO_FILES);
  useEffect(() => {
    if (!isTauri) return;
    invoke("shelf_list", {}, []).then((l) => setFiles(l ?? []));
    return listenHere("shelf://changed", (l) => setFiles(l ?? []));
  }, []);

  const add = useCallback(async (paths) => {
    if (!isTauri) {
      setFiles((f) => [...f, ...paths.map((p) => ({ path: p, name: p, isDir: false, size: 0 }))]);
      return paths.length;
    }
    const before = files.length;
    const list = (await invoke("shelf_add", { paths }, null)) ?? files;
    setFiles(list);
    return list.length - before;
  }, [files]);

  return {
    files,
    add,
    remove: (path) => (isTauri ? invoke("shelf_remove", { path }) : setFiles((f) => f.filter((x) => x.path !== path))),
    clear: () => (isTauri ? invoke("shelf_clear") : setFiles([])),
    open: (path) => invoke("shelf_open", { path }),
    reveal: (path) => invoke("shelf_reveal", { path }),
    copy: (paths) => invoke("shelf_copy", { paths }),
    drag: (paths) => invoke("shelf_drag", { paths }),
    reorder: (paths) =>
      isTauri
        ? invoke("shelf_reorder", { paths })
        : setFiles((f) => [...f].sort((a, b) => paths.indexOf(a.path) - paths.indexOf(b.path))),
  };
}

/** The last 20 texts copied anywhere on the PC (clipboard.rs). */
export function useClipboard() {
  const [items, setItems] = useState(isTauri ? [] : DEMO_CLIPS);
  useEffect(() => {
    if (!isTauri) return;
    invoke("clip_list", {}, []).then((l) => setItems(l ?? []));
    return listenHere("clipboard://changed", (l) => setItems(l ?? []));
  }, []);
  return {
    items,
    /** Back on the clipboard and pasted into the app you were using. */
    paste: (id) => invoke("clip_paste", { id }),
    copy: (id) => invoke("clip_paste", { id, paste: false }),
    remove: (id) => (isTauri ? invoke("clip_remove", { id }) : setItems((l) => l.filter((x) => x.id !== id))),
    clear: () => (isTauri ? invoke("clip_clear") : setItems([])),
  };
}

/** Listens for files dragged over / dropped on the island window. */
export function useFileDrop(onDrop) {
  const [over, setOver] = useState(false);
  const cb = useRef(onDrop);
  cb.current = onDrop;
  useEffect(() => {
    if (!isTauri) return;
    let un = () => {};
    let dead = false;
    import("@tauri-apps/api/webview").then(({ getCurrentWebview }) =>
      getCurrentWebview()
        .onDragDropEvent(({ payload }) => {
          if (payload.type === "enter" || payload.type === "over") setOver(true);
          else if (payload.type === "leave") setOver(false);
          else if (payload.type === "drop") {
            setOver(false);
            if (payload.paths?.length) cb.current(payload.paths);
          }
        })
        .then((u) => (dead ? u() : (un = u)))
    );
    return () => {
      dead = true;
      un();
    };
  }, []);
  // Browser preview: HTML drag & drop (names only).
  const dom = isTauri
    ? {}
    : {
        onDragOver: (e) => {
          e.preventDefault();
          setOver(true);
        },
        onDragLeave: () => setOver(false),
        onDrop: (e) => {
          e.preventDefault();
          setOver(false);
          const names = [...(e.dataTransfer?.files ?? [])].map((f) => f.name);
          if (names.length) cb.current(names);
        },
      };
  return { over, dom };
}

/* ---------------- views ---------------- */

/** Shown while files are dragged near the island. */
export function DropZone({ active }) {
  return (
    <div className="flex h-full items-center gap-4 px-5">
      <motion.div
        className="grid h-14 w-14 shrink-0 place-items-center rounded-2xl bg-sys-blue/15 text-sys-blue dark:bg-sys-blue-dark/20 dark:text-sys-blue-dark"
        animate={{ scale: active ? 1.12 : 1, rotate: active ? -6 : 0 }}
        transition={SPRING}
      >
        <Inbox size={26} strokeWidth={2} />
      </motion.div>
      <div className="min-w-0 flex-1 rounded-2xl border-2 border-dashed border-black/15 px-4 py-3 dark:border-white/20">
        <div className="text-[15px] font-semibold">{active ? "Release to add" : "Drop files here"}</div>
        <div className="text-[12px] text-black/50 dark:text-white/50">They stay on the Shelf until you remove them</div>
      </div>
    </div>
  );
}

export function ShelfPanel({ shelf, clips, dropEnabled = true, clipboardOn = true }) {
  const { files } = shelf;
  const [tab, setTab] = useState(files.length ? "files" : "clipboard");
  return (
    <div className="flex h-[178px] flex-col px-5 pt-3.5">
      <div className="flex items-center gap-2">
        <Inbox size={17} strokeWidth={2.3} className="text-sys-blue dark:text-sys-blue-dark" />
        <span className="text-[15px] font-semibold">Shelf</span>
        <div className="relative ml-1 flex gap-0.5 rounded-full bg-black/[0.05] p-0.5 dark:bg-white/[0.09]">
          {[
            ["clipboard", "Clipboard", clips.items.length],
            ["files", "Files", files.length],
          ].map(([id, label, n]) => (
            <button
              key={id}
              onClick={() => setTab(id)}
              className={`relative h-[22px] rounded-full px-2.5 text-[11px] font-semibold transition-colors ${
                tab === id ? "text-black dark:text-white" : "text-black/45 hover:text-black/75 dark:text-white/45 dark:hover:text-white/80"
              }`}
            >
              {tab === id && (
                <motion.span
                  layoutId="shelf-tab"
                  className="absolute inset-0 rounded-full bg-white shadow-[0_1px_3px_rgb(0_0_0/0.15)] dark:bg-white/[0.16] dark:shadow-none"
                  transition={SPRING}
                />
              )}
              <span className="relative">
                {label}
                {n > 0 && <span className="ml-1 opacity-50">{n}</span>}
              </span>
            </button>
          ))}
        </div>
        <div className="ml-auto flex gap-1.5">
          {tab === "files" && files.length > 0 && (
            <SmallButton onClick={() => shelf.copy(files.map((f) => f.path))} title="Copy all — paste in any folder or chat">
              <Copy size={12} /> Copy all
            </SmallButton>
          )}
          {((tab === "files" && files.length > 0) || (tab === "clipboard" && clips.items.length > 0)) && (
            <SmallButton
              onClick={tab === "files" ? shelf.clear : clips.clear}
              title={tab === "files" ? "Clear the shelf (the files stay where they are)" : "Forget everything copied"}
            >
              <Trash2 size={12} /> Clear
            </SmallButton>
          )}
        </div>
      </div>

      <AnimatePresence mode="popLayout" initial={false}>
        <motion.div
          key={tab}
          className="mt-2 flex min-h-0 flex-1 flex-col"
          initial={{ opacity: 0, x: tab === "files" ? 24 : -24 }}
          animate={{ opacity: 1, x: 0 }}
          exit={{ opacity: 0, x: tab === "files" ? -24 : 24 }}
          transition={SPRING}
        >
          {tab === "files" ? (
            <FilesTab shelf={shelf} dropEnabled={dropEnabled} />
          ) : (
            <ClipboardTab clips={clips} on={clipboardOn} />
          )}
        </motion.div>
      </AnimatePresence>
    </div>
  );
}

/** Lets the wheel scroll a list that overflows instead of switching panels. */
const keepWheel = (e) => {
  const el = e.currentTarget;
  if (el.scrollHeight > el.clientHeight + 1 || el.scrollWidth > el.clientWidth + 1) e.stopPropagation();
};

function Empty({ children }) {
  return (
    <div className="grid flex-1 place-items-center rounded-2xl border-2 border-dashed border-black/10 px-4 text-center text-[12px] leading-snug text-black/45 dark:border-white/15 dark:text-white/45">
      <div>{children}</div>
    </div>
  );
}

/* ---------------- files ---------------- */

function FilesTab({ shelf, dropEnabled }) {
  const { files } = shelf;
  // Local order while dragging; saved when the drag ends.
  const [order, setOrder] = useState(files);
  const orderRef = useRef(order);
  orderRef.current = order;
  useEffect(() => setOrder(files), [files]);

  if (!files.length) {
    return (
      <Empty>
        {dropEnabled ? (
          <>
            Drag files or folders onto the island to keep them here.
            <br />
            Drag them around to arrange, out to use, × to remove.
          </>
        ) : (
          <>
            To keep files here, turn on <b>Drop files on the island</b>
            <br />
            in Settings → New features.
          </>
        )}
      </Empty>
    );
  }
  return (
    <Reorder.Group
      axis="x"
      values={order}
      onReorder={setOrder}
      onWheel={(e) => {
        keepWheel(e);
        if (Math.abs(e.deltaY) > Math.abs(e.deltaX)) e.currentTarget.scrollLeft += e.deltaY;
      }}
      className="-mx-1 flex flex-1 items-center gap-1 overflow-x-auto overflow-y-hidden px-1 pb-1 [scrollbar-width:none]"
    >
      <AnimatePresence initial={false}>
        {order.map((f, i) => (
          <ShelfItem key={f.path} file={f} index={i} shelf={shelf} onDrop={() => shelf.reorder(orderRef.current.map((x) => x.path))} />
        ))}
      </AnimatePresence>
    </Reorder.Group>
  );
}

/**
 * A file or folder on the shelf. It floats gently; drag it sideways to rearrange,
 * drag it down out of the island to drop it into another app, click to open.
 */
function ShelfItem({ file, index, shelf, onDrop }) {
  const down = useRef(null);
  const controls = useDragControls();
  const [broken, setBroken] = useState(false);
  const [dragging, setDragging] = useState(false);
  const thumb = isTauri && !broken ? assetUrl(`/fileicon/${encodeURIComponent(file.path)}?s=128&thumb=1`) : null;
  return (
    <Reorder.Item
      value={file}
      dragListener={false}
      dragControls={controls}
      onDragStart={() => {
        setDragging(true);
        setHitPinned(true); // keep the island clickable if the pointer slips past its edge
      }}
      onDragEnd={() => {
        setDragging(false);
        setHitPinned(false);
        onDrop();
      }}
      initial={{ opacity: 0, scale: 0.5, y: 14 }}
      animate={{ opacity: 1, scale: 1, y: 0 }}
      exit={{ opacity: 0, scale: 0.4, transition: { duration: 0.18 } }}
      whileDrag={{ scale: 1.1, zIndex: 20 }}
      transition={SPRING}
      className="group relative w-[78px] shrink-0 cursor-default select-none"
      title={`${file.name}\nClick to open · drag sideways to arrange · drag down to use in another app`}
      onPointerDown={(e) => {
        if (e.button !== 0 || e.target.closest("button")) return;
        down.current = { x: e.clientX, y: e.clientY, moved: false };
      }}
      onPointerMove={(e) => {
        const d = down.current;
        if (!d || d.moved) return;
        const dx = e.clientX - d.x;
        const dy = e.clientY - d.y;
        if (Math.hypot(dx, dy) < 6) return;
        d.moved = true;
        if (dy > Math.abs(dx)) shelf.drag([file.path]); // native drag: Explorer, a chat, an email…
        else controls.start(e); // rearrange on the shelf
      }}
      onPointerUp={(e) => {
        const d = down.current;
        down.current = null;
        if (d && !d.moved && !e.target.closest("button")) shelf.open(file.path);
      }}
    >
      <motion.div
        className="flex flex-col items-center rounded-xl p-1.5 transition-colors group-hover:bg-black/[0.05] dark:group-hover:bg-white/[0.08]"
        animate={dragging ? { y: 0 } : { y: [0, -3, 0] }}
        transition={dragging ? SPRING : { duration: 3.2 + (index % 3) * 0.5, repeat: Infinity, ease: "easeInOut", delay: (index % 4) * 0.35 }}
      >
        <div className="grid h-[52px] w-[52px] place-items-center overflow-hidden rounded-lg drop-shadow-[0_4px_6px_rgb(0_0_0/0.18)]">
          {thumb ? (
            <img src={thumb} alt="" draggable={false} onError={() => setBroken(true)} className="max-h-full max-w-full object-contain" />
          ) : (
            <FileGlyph file={file} />
          )}
        </div>
        <div className="mt-1 line-clamp-2 w-full break-all text-center text-[10.5px] leading-tight">{file.name}</div>
      </motion.div>
      <div className="absolute right-0.5 top-0.5 flex gap-0.5 opacity-0 transition-opacity group-hover:opacity-100">
        <IconBtn onClick={() => shelf.reveal(file.path)} title="Show in folder">
          <FolderOpen size={11} />
        </IconBtn>
        <IconBtn onClick={() => shelf.remove(file.path)} title="Remove from Shelf (the file stays where it is)" danger>
          <X size={11} strokeWidth={2.8} />
        </IconBtn>
      </div>
    </Reorder.Item>
  );
}

/* ---------------- clipboard ---------------- */

function ClipboardTab({ clips, on }) {
  if (!on) {
    return (
      <Empty>
        Clipboard history is off.
        <br />
        Turn it on in Settings → Dynamic Island.
      </Empty>
    );
  }
  if (!clips.items.length) {
    return (
      <Empty>
        Copy any text (Ctrl + C) and it appears here.
        <br />
        Click it later to paste it again · × to remove.
      </Empty>
    );
  }
  return (
    <div onWheel={keepWheel} className="-mx-1.5 flex-1 overflow-y-auto px-1.5 pb-1 [scrollbar-width:none]">
      <AnimatePresence initial={false}>
        {clips.items.map((c) => (
          <ClipRow key={c.id} clip={c} clips={clips} />
        ))}
      </AnimatePresence>
    </div>
  );
}

function ClipRow({ clip, clips }) {
  const [done, setDone] = useState(false);
  const preview = clip.text.replace(/\s+/g, " ").trim();
  const lines = clip.text.trim().split(/\r?\n/).length;
  return (
    <motion.div
      layout
      initial={{ opacity: 0, y: -10, scale: 0.96 }}
      animate={{ opacity: 1, y: 0, scale: 1 }}
      exit={{ opacity: 0, x: 40, transition: { duration: 0.18 } }}
      transition={SPRING}
      onClick={() => {
        clips.paste(clip.id);
        setDone(true);
        setTimeout(() => setDone(false), 1200);
      }}
      title={`${clip.text.slice(0, 600)}${clip.text.length > 600 ? "…" : ""}\n\nClick to paste`}
      className="group flex h-[30px] cursor-pointer items-center gap-2 rounded-[10px] px-2 transition-colors hover:bg-black/[0.06] dark:hover:bg-white/[0.09]"
    >
      <span className="grid h-5 w-5 shrink-0 place-items-center rounded-md bg-sys-orange/15 text-sys-orange dark:bg-sys-orange-dark/20 dark:text-sys-orange-dark">
        {done ? <Check size={12} strokeWidth={3} /> : <ClipboardList size={11} strokeWidth={2.4} />}
      </span>
      <span dir="auto" className="min-w-0 flex-1 truncate text-[12.5px]">
        {done ? <span className="font-semibold text-[#34c759]">Pasted</span> : preview}
      </span>
      {lines > 1 && !done && <span className="shrink-0 text-[10px] text-black/35 group-hover:hidden dark:text-white/35">{lines} lines</span>}
      <span className="shrink-0 text-[10px] tabular-nums text-black/35 group-hover:hidden dark:text-white/35">{ago(clip.at)}</span>
      <span className="hidden shrink-0 items-center gap-1 group-hover:flex">
        <span className="flex h-[18px] items-center gap-0.5 rounded-full bg-sys-blue/15 px-1.5 text-[10px] font-semibold text-sys-blue dark:bg-sys-blue-dark/25 dark:text-sys-blue-dark">
          <ClipboardPaste size={10} strokeWidth={2.6} /> Paste
        </span>
        <IconBtn
          onClick={(e) => {
            e.stopPropagation();
            clips.remove(clip.id);
          }}
          title="Remove"
          danger
        >
          <X size={11} strokeWidth={2.8} />
        </IconBtn>
      </span>
    </motion.div>
  );
}

function ago(ms) {
  const s = Math.max(0, (Date.now() - ms) / 1000);
  if (s < 60) return "now";
  if (s < 3600) return `${Math.floor(s / 60)}m`;
  if (s < 86400) return `${Math.floor(s / 3600)}h`;
  return `${Math.floor(s / 86400)}d`;
}

function FileGlyph({ file }) {
  const ext = file.name.split(".").pop()?.toLowerCase();
  const Icon = file.isDir ? Folder : /png|jpe?g|gif|webp|bmp|heic/.test(ext) ? FileImage : /txt|md|pdf|docx?/.test(ext) ? FileText : File;
  return <Icon size={34} strokeWidth={1.5} className="text-black/50 dark:text-white/60" />;
}

function SmallButton({ onClick, title, children }) {
  return (
    <button
      onClick={onClick}
      title={title}
      className="flex h-6 items-center gap-1 rounded-full bg-black/[0.06] px-2.5 text-[11px] font-semibold transition-colors hover:bg-black/[0.1] dark:bg-white/[0.12] dark:hover:bg-white/[0.18]"
    >
      {children}
    </button>
  );
}

function IconBtn({ onClick, title, danger = false, children }) {
  return (
    <button
      onClick={onClick}
      title={title}
      className={`grid h-[18px] w-[18px] place-items-center rounded-full text-white backdrop-blur ${
        danger ? "bg-black/55 hover:bg-[#ff3b30]" : "bg-black/55 hover:bg-black/80"
      }`}
    >
      {children}
    </button>
  );
}

const DEMO_CLIPS = [
  { id: 3, text: "https://example.com/travel-plan", at: Date.now() - 20_000 },
  { id: 2, text: "நாளை காலை 10 மணிக்கு சந்திப்போம்", at: Date.now() - 6 * 60_000 },
  { id: 1, text: "Meeting notes:\n- lyrics in the island\n- clipboard on the shelf", at: Date.now() - 3 * 3600_000 },
];

const DEMO_FILES = [
  { path: "C:\\Users\\you\\Pictures\\Vrindavan.jpg", name: "Vrindavan.jpg", isDir: false, size: 1 },
  { path: "C:\\Users\\you\\Documents\\Notes.txt", name: "Notes.txt", isDir: false, size: 1 },
  { path: "C:\\Users\\you\\Downloads\\Project", name: "Project", isDir: true, size: 0 },
];
