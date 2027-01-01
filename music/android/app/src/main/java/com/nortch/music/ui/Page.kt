package com.nortch.music.ui

import androidx.compose.foundation.clickable
import com.nortch.music.cloud.mayAdd
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Add
import com.nortch.music.Prefs
import com.nortch.music.cloud.Phone
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nortch.music.cloud.Cloud
import com.nortch.music.cloud.Files
import com.nortch.music.cloud.Playlist
import com.nortch.music.cloud.Song
import com.nortch.music.play.Deck
import com.nortch.music.words.Want
import com.nortch.music.words.long
import com.nortch.music.words.many
import com.nortch.music.words.plain
import com.nortch.music.words.singers

private class Page(val kind: String, val title: String, val sub: String, val songs: List<Song>, val none: String = "", val list: Playlist? = null)

/** An album, artist, playlist, genre… with its picture and color at the top. */
@Composable fun Collection(v: View) {
    val c = Here
    val d = Tune
    val saved = Here.saved
    val made = made(c)
    val may by Phone.may.collectAsStateWithLifecycle()
    val key = if (v is View.Made) (made ?: 0) else if (v == View.Downloaded) saved.keys else if (v == View.Phone) may else 0
    val p = remember(v, c.songs, c.lists, c.liked, c.plays, key) {
        when (v) {
            is View.Album -> byTrack(c.songs.filter { it.album == v.name }).let { l -> Page("Album", v.name, l.flatMap { singers(it.artist) }.distinct().take(4).joinToString(", ") + (l.firstOrNull { it.year > 0 }?.let { " \u00b7 ${it.year}" } ?: ""), l) }
            is View.Tape -> c.lists.firstOrNull { it.id == v.id }?.let { l -> Page((if (l.rule != null) "Fills itself" else "Playlist") + if (l.together) ", together" else "", l.name, if (l.owner == c.me?.id) "" else "By " + (c.people.firstOrNull { it.id == l.owner }?.name ?: "a friend"), l.all(c), none = if (l.rule != null) "Nothing fits right now. Songs join by themselves once they do." else "Put in the songs you like, or paste a playlist from Spotify.", list = l) }
            View.Liked -> Page("Playlist", "Liked songs", "", c.songs.filter { it.id in c.liked }.sortedByDescending { c.liked[it.id] }, none = "Tap the heart on a song to keep it here.")
            is View.Made -> made?.firstOrNull { it.id == v.id }?.let { Page("Made for you", it.name, "${it.sub}. New every day.", it.songs) } ?: Page("Made for you", "Your mix", "", emptyList(), none = "Play some music first.")
            View.Often -> Page("Made for you", "On repeat", "What you play most this month", often(c), none = "Play some music first.")
            is View.Genre -> Page("Genre", v.name, "", c.songs.filter { plain(it.genre) == plain(v.name) }, none = "No songs with this genre any more.")
            is View.Decade -> Page("Years", "${v.from}s", "", c.songs.filter { it.year in v.from..v.from + 9 }, none = "No songs from these years any more.")
            View.Phone -> Page("They stay on this phone: nobody else sees them", "On this phone", "", c.songs.filter { it.here.isNotEmpty() }, none = if (!Prefs.phone.value) "You turned them off. Settings turns them on again." else if (Phone.may.value) "No songs on this phone, apart from the ones everyone has already." else "Allow it once, and the songs on this phone show up here by themselves.")
            else -> Page("On this phone", "Downloaded", "These play without internet", c.songs.filter { it.id in saved }, none = "Tap the arrow on an album or playlist, or hold a song.")
        }
    }
    val first = p?.songs?.firstOrNull()
    val tint = toned(if (v == View.Liked) deep(0xFFB5315F.toInt(), 0.12f) else deep(first?.color ?: com.nortch.music.Lettered.shade(p?.title.orEmpty()), 0.14f), 0.5f)
    val rows = rememberLazyListState()
    val past = with(LocalDensity.current) { 225.dp.toPx() }
    val stuck by remember { derivedStateOf { rows.firstVisibleItemIndex > 0 || rows.firstVisibleItemScrollOffset > past } }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), rows, contentPadding = PaddingValues(bottom = Below)) {
            item {
                Box(Modifier.fillMaxWidth()) {
                    // The picture's own colors behind it, gone before the songs begin.
                    if (first?.cover != null && v != View.Liked) Box(Modifier.matchParentSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent { drawContent(); drawRect(ramp(Color.Black, 0.35f, 1f, 0.95f, 0f), blendMode = BlendMode.DstIn) }) { Melted(first) }
                    else Canvas(Modifier.matchParentSize()) { drawRect(ramp(tint, 0f, 1f, 1f, 0f)) }
                    Column(Modifier.fillMaxWidth().statusBarsPadding()) {
                    Tap(Icons.AutoMirrored.Rounded.ArrowBack, "Back", Modifier.padding(6.dp), Paper) { Nav.back() }
                    if (p != null) {
                        val art = Modifier.align(Alignment.CenterHorizontally).size(220.dp).shadow(22.dp, RoundedCornerShape(6.dp))
                        if (v == View.Liked) Box(art.clip(RoundedCornerShape(6.dp)).background(Liked), Alignment.Center) { Icon(Icons.Rounded.Favorite, null, Modifier.size(84.dp), Color.White) }
                        else if (p.list?.cover != null) Cover(p.list.cover, art, true)
                        else Mosaic(p.songs, art, big = true, name = p.title)
                        Column(Modifier.padding(16.dp, 18.dp, 16.dp, 6.dp), Arrangement.spacedBy(4.dp)) {
                            Title(p.title, size = 26.sp)
                            if (p.sub.isNotEmpty()) Small(p.sub, color = Paper, lines = 2)
                            Small(p.kind, color = Color(0xB3FFFFFF), size = 12.5.sp)
                        }
                    }
                    }
                }
            }
            if (p == null) { item { if (c.loaded) Empty("This playlist is gone", "It was deleted, or isn't shared any more.") }; return@LazyColumn }
            // (One that fills itself isn't filled by hand.)
            val mine = p.list != null && p.list.rule == null && (p.list.owner == c.me?.id || p.list.together)
            item {
                Buttons(p.songs, p.title) { if (p.list != null && p.list.owner == c.me?.id) Tap(Icons.Rounded.MoreVert, "More", size = 26.dp) { Nav.open { ListMenu(p.list) } } }
                if (v == View.Phone && p.songs.isEmpty() && !may && Prefs.phone.value) Empty("The songs on this phone", p.none) { Pill("Allow it", main = true) { Phone.ask?.invoke() } }
                else if (p.songs.isEmpty() && mine && p.list!!.want.isNotEmpty()) Small("None of its songs are in your cloud yet.", Modifier.padding(16.dp, 8.dp))
                else if (p.songs.isEmpty()) Empty("Nothing here yet", p.none) { if (mine) { Pill("Add songs", main = true, icon = Icons.Rounded.Add) { Nav.open { AddSongs(p.list!!.id) } }; Pill("Playlist from Spotify", icon = Icons.Rounded.Link) { Nav.open { FromLink() } } } else if (p.list != null && p.list.owner == c.me?.id) Pill("Playlist options") { Nav.open { ListMenu(p.list) } } }
                if (mine && (p.songs.isNotEmpty() || p.list!!.want.isNotEmpty())) Row(Modifier.fillMaxWidth().clickable { Nav.open { AddSongs(p.list!!.id) } }.padding(16.dp, 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    Box(Modifier.size(48.dp).clip(RoundedCornerShape(4.dp)).background(Card2), Alignment.Center) { Icon(Icons.Rounded.Add, null, Modifier.size(26.dp), Paper) }
                    Name("Add songs", size = 16.sp)
                }
            }
            songs(p.songs, p.title, p.list?.takeIf { it.rule == null }, v is View.Album)
            if (p.list != null && p.list.want.isNotEmpty()) {
                item { Column(Modifier.padding(16.dp, 20.dp, 16.dp, 6.dp)) { Name("${many(p.list.want.size, "song")} not in your cloud yet"); Small(if (mayAdd(c)) "They join by themselves once you've added them. A tap copies the name." else "They join by themselves once they're added. A tap asks for one.", lines = 2) } }
                items(p.list.want.take(300)) { w -> Missing(Want.open(w)) }
            }
        }
        // Scrolled past the picture: the name stays at the top.
        AnimatedVisibility(stuck && p != null, enter = fadeIn(), exit = fadeOut()) {
            Row(Modifier.fillMaxWidth().background(tint).statusBarsPadding().padding(start = 4.dp, end = 14.dp, top = 4.dp, bottom = 4.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
                Tap(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = Paper) { Nav.back() }
                Name(p?.title.orEmpty(), Modifier.weight(1f), size = 17.sp)
                val here = d.from == p?.title && p.songs.any { it.id == d.song }
                if (p != null && p.songs.isNotEmpty()) Play(here && d.on, 40.dp) { if (here) Deck.toggle() else Deck.play(p.songs, null, p.title) }
            }
        }
    }
}
@Composable private fun ListMenu(l: Playlist) = Column {
    Line(onClick = { Nav.open { EditList(l) } }) { Icon(Icons.Rounded.Edit, null, Modifier.size(23.dp), Soft); Name("Edit playlist") }
    if (l.rule == null) Line(onClick = { Nav.open { AddSongs(l.id) } }) { Icon(Icons.Rounded.Add, null, Modifier.size(23.dp), Soft); Name("Add songs") }
    com.nortch.music.words.linkOf(l.from)?.takeIf { !l.from.startsWith("album:") }?.let { to -> Line(onClick = { Nav.open { FromLink(to) } }) { Icon(Icons.Rounded.Refresh, null, Modifier.size(23.dp), Soft); Column { Name(if (l.from.startsWith("yt:")) "Get what's new from YouTube Music" else "Get what's new from Spotify"); Small("Songs added there join here too") } } }
    if (l.rule == null && l.songs.size > 1) Choice(Icons.Rounded.SwapVert, "Change the order") { Nav.go(View.Order(l.id)) }
    Line(onClick = { Nav.open { Sure("Delete \"${l.name}\"?", "The songs stay in your cloud.", "Delete") { Nav.back(); Cloud.removeList(l.id) } } }) { Icon(Icons.Rounded.Delete, null, Modifier.size(23.dp), Bad); Name("Delete playlist", color = Bad) }
}
