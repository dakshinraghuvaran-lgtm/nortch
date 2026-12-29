package com.nortch.music.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Group as GroupLine
import androidx.compose.material.icons.outlined.Home as HomeLine
import androidx.compose.material.icons.outlined.LibraryMusic as LibraryLine
import androidx.compose.material.icons.outlined.Search as SearchLine
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nortch.music.Prefs
import com.nortch.music.cloud.Cloud

private class Tab(val to: View, val name: String, val on: ImageVector, val off: ImageVector)
private val TABS get() = listOf(
    Tab(View.Home, "Home", Icons.Rounded.Home, Icons.Outlined.HomeLine),
    Tab(View.Search, "Search", Icons.Rounded.Search, Icons.Outlined.SearchLine),
    Tab(View.Library, "Library", Icons.Rounded.LibraryMusic, Icons.Outlined.LibraryLine),
    Tab(View.Friends, "Friends", Icons.Rounded.Group, Icons.Outlined.GroupLine),
)

/** The small player and the four places, at the bottom. With liquid glass on, both float. */
@Composable fun BottomBar(m: Modifier = Modifier) {
    val glass by Prefs.glass.collectAsStateWithLifecycle()
    val c by Cloud.state.collectAsStateWithLifecycle()
    val news = c.notes.any { it.to == c.me?.id && !it.seen }
    Column(m.navigationBarsPadding().padding(start = 8.dp, end = 8.dp, bottom = if (glass) 8.dp else 0.dp), Arrangement.spacedBy(if (glass) 8.dp else 2.dp)) {
        if (Chosen.on) Several(Modifier) else Island()
        val root = Nav.stack.getOrNull(1) ?: View.Home
        Row((if (glass) Modifier.fillMaxWidth().glass(30.dp) else Modifier.fillMaxWidth()).padding(vertical = 3.dp)) {
            TABS.forEach { t ->
                val on = if (t.to == View.Home) root != View.Search && root != View.Library && root != View.Friends else root == t.to
                Column(Modifier.weight(1f).clip(CircleShape).clickable(role = Role.Tab) { Nav.go(t.to) }.padding(top = 6.dp, bottom = 4.dp), Arrangement.spacedBy(2.dp), Alignment.CenterHorizontally) {
                    Box {
                        Icon(if (on) t.on else t.off, null, Modifier.size(26.dp), if (on) Paper else Soft)
                        if (t.to == View.Friends && news) Box(Modifier.align(Alignment.TopEnd).size(8.dp).clip(CircleShape).background(Hot))
                    }
                    Small(t.name, color = if (on) Paper else Soft, size = 10.5.sp)
                }
            }
        }
    }
}
