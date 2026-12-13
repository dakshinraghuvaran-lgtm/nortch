package com.nortch.app.ui.home

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import com.nortch.app.data.Folder
import com.nortch.app.data.Prefs
import com.nortch.app.data.Settings

/** Where a dragged icon came from. */
enum class From { HOME, DOCK, DRAWER, FOLDER }

/** The app (or folder) long-pressed, and where its menu should open. */
data class MenuTarget(val key: String, val from: From, val bounds: Rect, val folderId: String? = null)

/**
 * The home screen's moment-to-moment state: what's open (drawer, search, folder,
 * menus, edit mode) and the icon being dragged with where it would land.
 */
class HomeState {
    var drawer by mutableStateOf(false)
    var search by mutableStateOf(false)
    var edit by mutableStateOf(false)
    var gallery by mutableStateOf(false)
    var dockSheet by mutableStateOf(false)
    var library by mutableStateOf(false)
    var folder by mutableStateOf<String?>(null)
    var menu by mutableStateOf<MenuTarget?>(null)
    var widgetMenu by mutableStateOf<String?>(null)
    /** Pick-apps sheet for a launcher widget (its id). */
    var pickFor by mutableStateOf<String?>(null)

    fun closeAll(): Boolean {
        val any = drawer || search || edit || gallery || dockSheet || library || folder != null || menu != null || widgetMenu != null || pickFor != null
        drawer = false; search = false; edit = false; gallery = false; dockSheet = false; library = false
        folder = null; menu = null; widgetMenu = null; pickFor = null
        return any
    }

    /* ---------------- drag & drop ---------------- */

    var dragKey by mutableStateOf<String?>(null)
    var dragFrom by mutableStateOf(From.HOME)
    var dragFolder: String? = null
    var dragPos by mutableStateOf(Offset.Zero)
    /** The working copies while dragging (committed on drop). */
    val homeWork = mutableStateListOf<String>()
    val dockWork = mutableStateListOf<String>()
    /** Item under the finger that would become a folder with the dragged one. */
    var folderTarget by mutableStateOf<String?>(null)
    var overRemove by mutableStateOf(false)
    var overUninstall by mutableStateOf(false)

    /** Positions on screen (root px), refreshed as things lay out. */
    // (Plain fields: written on every layout, read only while dragging — no recomposition.)
    val homeCells = HashMap<Int, Rect>()
    val dockCells = HashMap<Int, Rect>()
    var dockBounds = Rect.Zero
    var gridBounds = Rect.Zero
    var removeBounds = Rect.Zero
    var uninstallBounds = Rect.Zero
    var currentPage = 0
    var perPage = 20
    var appPageOffset = 1

    val dragging get() = dragKey != null

    fun startDrag(key: String, from: From, pos: Offset, folderId: String? = null) {
        val s = Prefs.now
        menu = null
        // The drawer / folder stays open (but invisible) until the drop: closing it now
        // would end the drag that started inside it.
        homeWork.clear(); homeWork.addAll(s.homeApps)
        dockWork.clear(); dockWork.addAll(s.dock.apps)
        if (from == From.FOLDER) {
            // Out of the folder: it'll land wherever it's dropped.
        }
        dragKey = key
        dragFrom = from
        dragFolder = folderId
        dragPos = pos
    }

    private var folderSince = 0L

    fun move(pos: Offset) {
        val key = dragKey ?: return
        dragPos = pos
        overRemove = removeBounds.contains(pos)
        overUninstall = uninstallBounds.contains(pos)
        if (overRemove || overUninstall) {
            folderTarget = null
            return
        }
        if (dockBounds.contains(pos)) {
            folderTarget = null
            homeWork.remove(key)
            val cells = dockCells.entries.sortedBy { it.key }
            var idx = dockWork.indexOf(key).takeIf { it >= 0 }
            if (idx == null) {
                // Not in the dock yet: insert by position.
                val at = cells.indexOfFirst { pos.x < it.value.center.x }.let { if (it < 0) dockWork.size else cells[it].key }
                dockWork.add(at.coerceIn(0, dockWork.size), key)
            } else {
                val over = cells.firstOrNull { it.value.contains(pos) }?.key
                if (over != null && over != idx && over in dockWork.indices) {
                    dockWork.removeAt(idx)
                    dockWork.add(over.coerceIn(0, dockWork.size), key)
                }
            }
            return
        }
        // Over the home grid.
        dockWork.remove(key)
        val hit = homeCells.entries.firstOrNull { it.value.contains(pos) }
        if (hit != null) {
            val target = homeWork.getOrNull(hit.key)
            val r = hit.value
            val inner = Rect(r.left + r.width * 0.25f, r.top + r.height * 0.2f, r.right - r.width * 0.25f, r.bottom - r.height * 0.35f)
            if (target != null && target != key && !key.startsWith("folder:") && inner.contains(pos)) {
                if (folderTarget != target) {
                    folderTarget = target
                    folderSince = System.currentTimeMillis()
                }
                return
            }
            folderTarget = null
            val cur = homeWork.indexOf(key)
            if (cur != hit.key) {
                if (cur >= 0) homeWork.removeAt(cur)
                homeWork.add(hit.key.coerceIn(0, homeWork.size), key)
            }
        } else if (gridBounds.contains(pos) && key !in homeWork) {
            folderTarget = null
            // Empty space on this page: at the end of the page.
            val end = ((currentPage - appPageOffset + 1) * perPage).coerceIn(0, Int.MAX_VALUE)
            homeWork.add(end.coerceAtMost(homeWork.size), key)
        } else folderTarget = null
    }

    /** Drops the icon: commits the new home/dock, makes a folder, or removes it. */
    fun drop(onUninstall: (String) -> Unit) {
        val key = dragKey ?: return
        val from = dragFrom
        val fid = dragFolder
        dragKey = null
        if (from == From.DRAWER) drawer = false
        if (from == From.FOLDER) folder = null
        val target = folderTarget
        folderTarget = null
        if (overUninstall) {
            overUninstall = false
            if (!key.startsWith("folder:")) onUninstall(key)
            return
        }
        Prefs.update { s0 ->
            var s = s0
            // Leaving a folder: take it out of the folder first.
            if (from == From.FOLDER && fid != null) s = removeFromFolder(s, fid, key)
            if (overRemove) {
                overRemove = false
                return@update when (from) {
                    From.HOME -> s.copy(homeApps = s.homeApps - key)
                    From.DOCK -> s.copy(dock = s.dock.copy(apps = s.dock.apps - key))
                    else -> s
                }
            }
            var home = homeWork.toList()
            var dock = dockWork.toList()
            var folders = s.folders
            if (target != null && target != key) {
                if (target.startsWith("folder:")) {
                    val id = target.removePrefix("folder:")
                    folders = folders.map { if (it.id == id && key !in it.apps) it.copy(apps = it.apps + key) else it }
                    home = home - key
                    dock = dock - key
                } else {
                    val id = System.currentTimeMillis().toString(36)
                    folders = folders + Folder(id, "Folder", listOf(target, key))
                    home = home.map { if (it == target) "folder:$id" else it } - key
                    dock = dock.map { if (it == target) "folder:$id" else it } - key
                }
            }
            if (from == From.FOLDER && fid != null && s.folder(fid) == null) {
                // The folder dissolved: its last app takes its place.
                val rep = s0.folder(fid)?.apps?.firstOrNull { it != key }
                home = home.mapNotNull { if (it == "folder:$fid") rep else it }
                dock = dock.mapNotNull { if (it == "folder:$fid") rep else it }
            }
            s.copy(homeApps = home.distinct(), dock = s.dock.copy(apps = dock.distinct()), folders = folders)
        }
        overRemove = false
    }

    fun cancelDrag() {
        if (dragKey != null && dragFrom == From.DRAWER) drawer = false
        if (dragKey != null && dragFrom == From.FOLDER) folder = null
        dragKey = null
        folderTarget = null
        overRemove = false
        overUninstall = false
    }

    companion object {
        /** Takes [key] out of a folder; a folder left with one app becomes that app. */
        fun removeFromFolder(s: Settings, id: String, key: String): Settings {
            val f = s.folder(id) ?: return s
            val left = f.apps - key
            return if (left.size <= 1) {
                val rep = left.firstOrNull()
                fun swap(list: List<String>) = list.mapNotNull { if (it == "folder:$id") rep else it }
                s.copy(folders = s.folders.filter { it.id != id }, homeApps = swap(s.homeApps), dock = s.dock.copy(apps = swap(s.dock.apps)))
            } else s.copy(folders = s.folders.map { if (it.id == id) it.copy(apps = left) else it })
        }
    }
}
