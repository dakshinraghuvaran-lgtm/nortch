package com.nortch.app.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nortch.app.data.AppInfo
import com.nortch.app.data.Apps
import com.nortch.app.data.Prefs
import com.nortch.app.ui.common.Glass
import com.nortch.app.ui.theme.LocalAccent
import com.nortch.app.ui.theme.Ui
import kotlinx.coroutines.launch

/** Every app, A to Z, with a search box and a letter strip to jump. */
@Composable
fun Drawer(state: HomeState) {
    val ctx = LocalContext.current
    val settings by Prefs.settings.collectAsState()
    val all by Apps.list.collectAsState()
    var query by remember { mutableStateOf("") }
    val focus = LocalFocusManager.current
    val apps = remember(all, settings.hidden, query) {
        val visible = all.filter { it.key !in settings.hidden }
        if (query.isBlank()) visible else {
            val q = query.trim().lowercase()
            visible.filter { it.label.lowercase().contains(q) || initials(it.label).startsWith(q) }
                .sortedBy { if (it.label.lowercase().startsWith(q)) 0 else 1 }
        }
    }
    val grid = rememberLazyGridState()
    val scope = rememberCoroutineScope()
    val cols = if (settings.drawerStyle == "list") 1 else settings.homeColumns.coerceIn(4, 6)
    // Rows with letter headers (only when not searching).
    val rows = remember(apps, query) {
        val out = ArrayList<Any>()
        var last = ""
        apps.forEach { a ->
            val l = letterOf(a.label)
            if (query.isBlank() && l != last) {
                out += l
                last = l
            }
            out += a
        }
        out
    }
    val letters = remember(rows) { rows.filterIsInstance<String>() }

    // Pull down at the top of the list to close.
    var pull by remember { mutableStateOf(0f) }
    val nested = remember {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (available.y > 0 && source == NestedScrollSource.UserInput) {
                    pull += available.y
                    return available
                }
                if (available.y < 0 && pull > 0) {
                    pull = (pull + available.y).coerceAtLeast(0f)
                    return available
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (pull > 220f) state.drawer = false
                pull = 0f
                return Velocity.Zero
            }
        }
    }

    Glass(Modifier.fillMaxSize(), radius = 0.dp, alpha = 0.94f, tint = Color(0xFF0E0E10), border = false) {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .padding(top = (pull / 6f).coerceAtMost(60f).dp)
        ) {
            // Handle + search
            Box(
                Modifier
                    .fillMaxWidth()
                    .pointerInput(Unit) {
                        var total = 0f
                        detectVerticalDragGestures(onDragEnd = {
                            if (total > 120) state.drawer = false
                            total = 0f
                        }) { _, d -> total += d }
                    }
                    .padding(top = 10.dp, bottom = 6.dp),
                contentAlignment = Alignment.Center,
            ) { Box(Modifier.size(width = 40.dp, height = 4.dp).clip(RoundedCornerShape(2.dp)).background(Color(0x55FFFFFF))) }
            Row(
                Modifier
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0x22FFFFFF))
                    .padding(horizontal = 12.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Search, null, tint = Ui.InkDim, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Box(Modifier.weight(1f)) {
                    if (query.isEmpty()) Text("Search ${all.size} apps", color = Ui.InkFaint, fontSize = 16.sp)
                    BasicTextField(
                        query, { query = it }, singleLine = true,
                        textStyle = TextStyle(color = Ui.Ink, fontSize = 16.sp),
                        cursorBrush = SolidColor(LocalAccent.current),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                        keyboardActions = KeyboardActions(onGo = {
                            apps.firstOrNull()?.let { Apps.launch(ctx, it) }
                            focus.clearFocus()
                        }),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            Row(Modifier.weight(1f)) {
                LazyVerticalGrid(
                    GridCells.Fixed(cols),
                    state = grid,
                    modifier = Modifier.weight(1f).fillMaxHeight().nestedScroll(nested),
                    contentPadding = PaddingValues(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(if (cols == 1) 2.dp else 16.dp),
                ) {
                    items(rows.size, key = { i -> rows[i].let { if (it is AppInfo) it.key else "h:$it" } }, span = { i -> if (rows[i] is String) GridItemSpan(maxLineSpan) else GridItemSpan(1) }) { i ->
                        when (val r = rows[i]) {
                            is String -> Text(r, color = LocalAccent.current, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 8.dp, top = 6.dp))
                            is AppInfo -> if (cols == 1) DrawerRow(r, state, settings.iconShape) else Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                LauncherItem(r.key, state, From.DRAWER, (settings.homeIconSize - 4).dp, settings.iconShape, label = true, badges = settings.dock.badges, bounce = false)
                            }
                        }
                    }
                }
                if (query.isBlank() && letters.size > 4) {
                    // A–Z strip: touch or slide to jump.
                    Column(
                        Modifier
                            .width(22.dp)
                            .fillMaxHeight()
                            .padding(vertical = 12.dp)
                            .pointerInput(letters, rows) {
                                fun jump(y: Float) {
                                    val idx = ((y / size.height) * letters.size).toInt().coerceIn(0, letters.size - 1)
                                    val row = rows.indexOf(letters[idx])
                                    if (row >= 0) scope.launch { grid.scrollToItem(row) }
                                }
                                detectTapGestures(onTap = { jump(it.y) })
                            }
                            .pointerInput(letters, rows) {
                                detectVerticalDragGestures { change, _ ->
                                    val idx = ((change.position.y / size.height) * letters.size).toInt().coerceIn(0, letters.size - 1)
                                    val row = rows.indexOf(letters[idx])
                                    if (row >= 0) scope.launch { grid.scrollToItem(row) }
                                }
                            },
                        verticalArrangement = Arrangement.SpaceEvenly,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        letters.forEach { Text(it, color = Ui.InkDim, fontSize = 10.sp, fontWeight = FontWeight.SemiBold) }
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}

@Composable
private fun DrawerRow(app: AppInfo, state: HomeState, shape: String) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LauncherItem(app.key, state, From.DRAWER, 40.dp, shape, label = false, bounce = false)
        Spacer(Modifier.width(14.dp))
        Text(app.label, color = Ui.Ink, fontSize = 16.sp)
    }
}

private fun letterOf(label: String): String {
    val c = label.trim().firstOrNull()?.uppercaseChar() ?: '#'
    return if (c in 'A'..'Z') c.toString() else if (c.isLetter()) c.toString() else "#"
}

/** "Google Play Store" → "gps" (so typing initials finds apps). */
private fun initials(label: String) = label.split(' ', '-', '.').filter { it.isNotEmpty() }.joinToString("") { it.first().lowercase() }

@Suppress("unused")
private fun Modifier.noRippleClick(onClick: () -> Unit) = this.clickable(onClick = onClick)
