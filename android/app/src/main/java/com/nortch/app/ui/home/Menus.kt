package com.nortch.app.ui.home

import android.content.Context
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Build
import android.os.Process
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.nortch.app.data.Apps
import com.nortch.app.data.Prefs
import com.nortch.app.ui.common.Glass
import com.nortch.app.ui.theme.Ui
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private class Shortcut(val info: ShortcutInfo, val label: String, val icon: ImageBitmap?)

private fun shortcutsOf(ctx: Context, pkg: String): List<Shortcut> {
    if (Build.VERSION.SDK_INT < 25) return emptyList()
    return try {
        val la = ctx.getSystemService(LauncherApps::class.java) ?: return emptyList()
        if (!la.hasShortcutHostPermission()) return emptyList()
        val q = LauncherApps.ShortcutQuery().setPackage(pkg)
            .setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST)
        val list = la.getShortcuts(q, Process.myUserHandle()) ?: return emptyList()
        val px = (28 * ctx.resources.displayMetrics.density).toInt()
        list.filter { it.isEnabled }.sortedBy { it.rank }.take(4).map { s ->
            val d = try {
                la.getShortcutIconDrawable(s, ctx.resources.displayMetrics.densityDpi)
            } catch (_: Exception) {
                null
            }
            val bmp = d?.let {
                val b = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
                it.setBounds(0, 0, px, px)
                it.draw(Canvas(b))
                b.asImageBitmap()
            }
            Shortcut(s, (s.shortLabel ?: s.longLabel ?: "").toString(), bmp)
        }
    } catch (_: Exception) {
        emptyList()
    }
}

/** The menu for a held app: its shortcuts, then app info, uninstall, add/remove from home and dock. */
@Composable
fun AppMenu(state: HomeState) {
    val target = state.menu ?: return
    val ctx = LocalContext.current
    val settings by Prefs.settings.collectAsState()
    val isFolder = target.key.startsWith("folder:")
    val app = if (isFolder) null else Apps.get(target.key)
    var shortcuts by remember(target.key) { mutableStateOf<List<Shortcut>>(emptyList()) }
    LaunchedEffect(target.key) {
        if (app != null) shortcuts = withContext(Dispatchers.IO) { shortcutsOf(ctx, app.pkg) }
    }
    val appear by animateFloatAsState(1f, label = "menu")
    val provider = remember(target) {
        object : PopupPositionProvider {
            override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
                val b = target.bounds
                val x = (b.center.x - popupContentSize.width / 2).toInt().coerceIn(16, (windowSize.width - popupContentSize.width - 16).coerceAtLeast(16))
                val above = (b.top - popupContentSize.height - 12).toInt()
                val y = if (above > 60) above else (b.bottom + 12).toInt().coerceAtMost(windowSize.height - popupContentSize.height - 16)
                return IntOffset(x, y)
            }
        }
    }
    Popup(popupPositionProvider = provider, onDismissRequest = { state.menu = null }, properties = PopupProperties(focusable = true)) {
        Glass(Modifier.widthIn(min = 220.dp, max = 280.dp).graphicsLayer { alpha = appear; scaleX = 0.9f + 0.1f * appear; scaleY = 0.9f + 0.1f * appear }, radius = 18.dp, alpha = 0.92f, tint = Color(0xFF242426)) {
            Column(Modifier.padding(vertical = 6.dp)) {
                shortcuts.forEach { s ->
                    MenuRow(s.label, null, s.icon) {
                        state.menu = null
                        try {
                            if (Build.VERSION.SDK_INT >= 25) ctx.getSystemService(LauncherApps::class.java)?.startShortcut(s.info, null, null)
                        } catch (_: Exception) {
                        }
                    }
                }
                if (shortcuts.isNotEmpty()) Box(Modifier.fillMaxWidth().padding(vertical = 4.dp).height(0.6.dp).background(Ui.Line))
                val inHome = target.key in settings.homeApps
                val inDock = target.key in settings.dock.apps
                when (target.from) {
                    From.HOME -> MenuRow("Remove from home", Icons.Rounded.Remove) {
                        Prefs.update { it.copy(homeApps = it.homeApps - target.key) }
                        state.menu = null
                    }
                    From.DOCK -> MenuRow("Remove from dock", Icons.Rounded.Remove) {
                        Prefs.update { it.copy(dock = it.dock.copy(apps = it.dock.apps - target.key)) }
                        state.menu = null
                    }
                    From.FOLDER -> MenuRow("Take out of folder", Icons.Rounded.Remove) {
                        val fid = target.folderId ?: return@MenuRow
                        Prefs.update { s -> HomeState.removeFromFolder(s, fid, target.key).let { it.copy(homeApps = it.homeApps + target.key) } }
                        state.menu = null
                    }
                    From.DRAWER -> {}
                }
                if (!inHome && target.from != From.HOME) MenuRow("Add to home", Icons.Rounded.Add) {
                    Prefs.update { it.copy(homeApps = it.homeApps + target.key) }
                    state.menu = null
                }
                if (!inDock && target.from != From.DOCK && !isFolder) MenuRow("Add to dock", Icons.Rounded.Add) {
                    Prefs.update { it.copy(dock = it.dock.copy(apps = it.dock.apps + target.key)) }
                    state.menu = null
                }
                if (app != null) {
                    if (target.from == From.DRAWER) MenuRow("Hide from apps", Icons.Rounded.VisibilityOff) {
                        Prefs.update { it.copy(hidden = (it.hidden + target.key).distinct()) }
                        state.menu = null
                    }
                    MenuRow("App info", Icons.Rounded.Info) {
                        state.menu = null
                        Apps.openInfo(ctx, app.pkg)
                    }
                    MenuRow("Uninstall", Icons.Rounded.Delete, tint = Ui.Red) {
                        state.menu = null
                        Apps.uninstall(ctx, app.pkg)
                    }
                }
                if (isFolder) MenuRow("Ungroup folder", Icons.Rounded.Delete) {
                    val id = target.key.removePrefix("folder:")
                    Prefs.update { s ->
                        val f = s.folder(id) ?: return@update s
                        fun spread(list: List<String>) = list.flatMap { if (it == target.key) f.apps else listOf(it) }
                        s.copy(folders = s.folders.filter { it.id != id }, homeApps = spread(s.homeApps).distinct(), dock = s.dock.copy(apps = spread(s.dock.apps).distinct()))
                    }
                    state.menu = null
                }
            }
        }
    }
}

@Composable
private fun MenuRow(label: String, icon: ImageVector?, image: ImageBitmap? = null, tint: Color = Ui.Ink, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (image != null) Image(image, null, Modifier.size(24.dp))
        else if (icon != null) Icon(icon, null, tint = tint, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(14.dp))
        Text(label, color = tint, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** An open folder: rename it, open its apps, hold to take one out. */
@Composable
fun FolderPopup(state: HomeState) {
    val id = state.folder ?: return
    val settings by Prefs.settings.collectAsState()
    val f = settings.folder(id) ?: run {
        state.folder = null
        return
    }
    var name by remember(id) { mutableStateOf(f.name) }
    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0x66000000))
            .clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null) {
                if (name.isNotBlank() && name != f.name) Prefs.update { s -> s.copy(folders = s.folders.map { if (it.id == id) it.copy(name = name.trim()) else it }) }
                state.folder = null
            },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            BasicTextField(
                name, { name = it.take(30) }, singleLine = true,
                textStyle = TextStyle(color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center),
                cursorBrush = SolidColor(Color.White),
                modifier = Modifier.padding(bottom = 16.dp).widthIn(min = 120.dp, max = 300.dp),
            )
            Glass(Modifier.padding(horizontal = 28.dp).fillMaxWidth().clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null) {}, radius = 32.dp, alpha = 0.6f) {
                LazyVerticalGrid(
                    GridCells.Fixed(f.apps.size.coerceIn(2, 4)),
                    Modifier.padding(18.dp).heightIn(max = 420.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    items(f.apps.size, key = { f.apps[it] }) { i ->
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            LauncherItem(f.apps[i], state, From.FOLDER, settings.homeIconSize.dp, settings.iconShape, folderId = id, badges = settings.dock.badges)
                        }
                    }
                }
            }
        }
    }
}
