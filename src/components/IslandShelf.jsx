import { useCallback, useEffect, useRef, useState } from "react";
import { AnimatePresence, motion } from "framer-motion";
import { Copy, File, FileImage, FileText, Folder, FolderOpen, Inbox, Trash2, X } from "lucide-react";
import { assetUrl, invoke, isTauri, listenHere } from "../lib/tauri";

const SPRING = { type: "spring", stiffness: 420, damping: 32 };

/*
 * The Shelf: files dropped on the island stay here (as links to the originals)
 * until you remove them or the PC shuts down. Kept by Rust (shelf.rs), so it
 * survives the island reloading.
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
        <div className="text-[12px] text-black/50 dark:text-white/50">They stay on the Shelf until you shut down</div>
      </div>
    </div>
  );
}

export function ShelfPanel({ shelf, dropEnabled = true }) {
  const { files } = shelf;
  return (
    <div className="flex h-[178px] flex-col px-5 pt-4">
      <div className="flex items-center gap-2">
        <Inbox size={17} strokeWidth={2.3} className="text-sys-blue dark:text-sys-blue-dark" />
        <span className="text-[15px] font-semibold">Shelf</span>
        <span className="text-[12px] text-black/40 dark:text-white/40">
          {files.length ? `${files.length} item${files.length > 1 ? "s" : ""}` : "empty"}
        </span>
        {files.length > 0 && (
          <div className="ml-auto flex gap-1.5">
            <SmallButton onClick={() => shelf.copy(files.map((f) => f.path))} title="Copy all — paste in any folder or chat">
              <Copy size={13} /> Copy all
            </SmallButton>
            <SmallButton onClick={shelf.clear} title="Clear the shelf (the files stay where they are)">
              <Trash2 size={13} /> Clear
            </SmallButton>
          </div>
        )}
      </div>

      {files.length === 0 ? (
        <div className="mt-3 grid flex-1 place-items-center rounded-2xl border-2 border-dashed border-black/10 text-center text-[12.5px] text-black/45 dark:border-white/15 dark:text-white/45">
          {dropEnabled ? (
            <div>
              Drag files onto the island to keep them here.
              <br />
              Drag them back out, open or copy them any time.
            </div>
          ) : (
            <div>
              To keep files here, turn on <b>Drop files on the island</b>
              <br />
              in Settings → New features.
            </div>
          )}
        </div>
      ) : (
        <div className="-mx-1 mt-2 flex flex-1 gap-1 overflow-x-auto overflow-y-hidden px-1 pb-1 [scrollbar-width:thin]">
          <AnimatePresence initial={false}>
            {files.map((f) => (
              <ShelfItem key={f.path} file={f} shelf={shelf} />
            ))}
          </AnimatePresence>
        </div>
      )}
    </div>
  );
}

function ShelfItem({ file, shelf }) {
  const down = useRef(null);
  const [broken, setBroken] = useState(false);
  const thumb = isTauri && !broken ? assetUrl(`/fileicon/${encodeURIComponent(file.path)}?s=128&thumb=1`) : null;
  return (
    <motion.div
      layout
      initial={{ opacity: 0, scale: 0.6, y: 10 }}
      animate={{ opacity: 1, scale: 1, y: 0 }}
      exit={{ opacity: 0, scale: 0.6 }}
      transition={SPRING}
      className="group relative flex w-[82px] shrink-0 cursor-default flex-col items-center rounded-xl p-1.5 hover:bg-black/[0.05] dark:hover:bg-white/[0.08]"
      title={`${file.name}\nClick to open · drag out to another app`}
      onPointerDown={(e) => {
        if (e.button !== 0 || e.target.closest("button")) return;
        down.current = { x: e.clientX, y: e.clientY, dragged: false };
      }}
      onPointerMove={(e) => {
        const d = down.current;
        if (!d || d.dragged) return;
        if (Math.hypot(e.clientX - d.x, e.clientY - d.y) > 5) {
          d.dragged = true;
          shelf.drag([file.path]); // native drag: drop it in Explorer, a chat, an email…
        }
      }}
      onPointerUp={(e) => {
        const d = down.current;
        down.current = null;
        if (d && !d.dragged && !e.target.closest("button")) shelf.open(file.path);
      }}
    >
      <div className="grid h-[56px] w-[56px] place-items-center overflow-hidden rounded-lg">
        {thumb ? (
          <img src={thumb} alt="" draggable={false} onError={() => setBroken(true)} className="max-h-full max-w-full object-contain drop-shadow-sm" />
        ) : (
          <FileGlyph file={file} />
        )}
      </div>
      <div className="mt-1 line-clamp-2 w-full break-all text-center text-[10.5px] leading-tight">{file.name}</div>
      <div className="absolute right-0.5 top-0.5 flex gap-0.5 opacity-0 transition-opacity group-hover:opacity-100">
        <IconBtn onClick={() => shelf.reveal(file.path)} title="Show in folder">
          <FolderOpen size={11} />
        </IconBtn>
        <IconBtn onClick={() => shelf.remove(file.path)} title="Remove from Shelf">
          <X size={11} strokeWidth={2.6} />
        </IconBtn>
      </div>
    </motion.div>
  );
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

function IconBtn({ onClick, title, children }) {
  return (
    <button
      onClick={onClick}
      title={title}
      className="grid h-[18px] w-[18px] place-items-center rounded-full bg-black/60 text-white backdrop-blur hover:bg-black/80"
    >
      {children}
    </button>
  );
}

const DEMO_FILES = [
  { path: "C:\\Users\\you\\Pictures\\Vrindavan.jpg", name: "Vrindavan.jpg", isDir: false, size: 1 },
  { path: "C:\\Users\\you\\Documents\\Notes.txt", name: "Notes.txt", isDir: false, size: 1 },
  { path: "C:\\Users\\you\\Downloads\\Project", name: "Project", isDir: true, size: 0 },
];
