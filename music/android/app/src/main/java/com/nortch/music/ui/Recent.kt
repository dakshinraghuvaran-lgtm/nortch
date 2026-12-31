package com.nortch.music.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nortch.music.cloud.Cloud
import com.nortch.music.cloud.Files
import com.nortch.music.play.Deck
import com.nortch.music.words.dayTitle
import com.nortch.music.words.playedDays
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** What was played, and what came into the cloud, day by day. */
@Composable fun Recent() {
    val c by Cloud.state.collectAsStateWithLifecycle()
    val d by Deck.state.collectAsStateWithLifecycle()
    val saved by Files.saved.collectAsStateWithLifecycle()
    val added = Nav.recentTab == "added"
    val now = remember(c.plays, c.songs) { System.currentTimeMillis() }
    val played = remember(c.plays, c.song) { playedDays(c.plays, { it in c.song }, now).map { (day, l) -> day to l.map { it to c.song.getValue(it.song) } } }
    val new = remember(c.songs) { c.songs.sortedByDescending { it.at }.take(400).groupBy { dayTitle(it.at, now) }.toList() }
    val clock = remember { SimpleDateFormat("h:mm a", Locale.ENGLISH) }
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(bottom = Below)) {
        item { Row(Modifier.padding(6.dp, 6.dp, 20.dp, 4.dp), verticalAlignment = Alignment.CenterVertically) { Tap(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = Paper) { Nav.back() }; Title("Recents", Modifier.padding(start = 4.dp), 26.sp) } }
        item { Row(Modifier.padding(16.dp, 4.dp, 16.dp, 2.dp), Arrangement.spacedBy(8.dp)) { Chip("Played", !added) { Nav.recentTab = "played" }; Chip("Added", added) { Nav.recentTab = "added" } } }
        if (added) new.forEach { (day, l) ->
            item("d$day") { Day(day) }
            // (Whoever brought it shows at the end of the row.)
            items(l, { it.id }) { s -> SongRow(s, d.song == s.id, d.on, saved[s.id], tag = { c.members.firstOrNull { it.id == s.by }?.let { Person(it, 22.dp) } }) { if (d.song == s.id) Nav.now = true else Deck.play(l, s.id, "Added $day") } }
        } else {
            if (played.isEmpty()) item { Empty("Nothing played yet", "Every song you play shows here, day by day.") { Face("dance", size = 28.sp) } }
            played.forEach { (day, l) ->
                item("d$day") { Day(day) }
                items(l, { day + it.first.song }) { (h, s) -> SongRow(s, d.song == s.id, d.on, saved[s.id], tag = { Small((if (h.times > 1) "${h.times}\u00d7   " else "") + clock.format(Date(h.at)).lowercase(), size = 12.sp) }) { if (d.song == s.id) Nav.now = true else Deck.play(l.map { it.second }, s.id, "Recently played") } }
            }
        }
    }
}
@Composable private fun Day(name: String) = Title(name, Modifier.padding(16.dp, 20.dp, 16.dp, 6.dp), 20.sp, 1)
