package com.nortch.music.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nortch.music.cloud.Cloud
import com.nortch.music.cloud.CloudState
import com.nortch.music.cloud.Member
import com.nortch.music.words.dayTitle

// Wishes: a wall for only the two of them, where both write.

/** The other one: who made something special for me, or who I made it for. */
fun dear(c: CloudState): Member? = c.gift?.from?.let { f -> c.members.firstOrNull { it.id == f } } ?: c.members.firstOrNull { it.id in c.gifts }
private fun wishes(c: CloudState, other: Member) = c.notes.filter { it.kind == "wish" && (it.from == other.id || it.to == other.id) }
private fun callOf(c: CloudState, m: Member) = c.gifts[m.id]?.nick?.ifEmpty { null } ?: m.name.substringBefore(' ')
private val IDEAS = listOf("Happy New Yearrr 🎉", "Youuu and only youuu ♡", "This year I wish for us ", "Happy birthdayyy 🎂", "Thank you for beinggg you 💕", "One day we will ")

/** On the first page. */
@Composable fun WishCard() {
    val c by Cloud.state.collectAsStateWithLifecycle()
    val m = dear(c) ?: return
    val all = wishes(c, m)
    val new = all.firstOrNull { it.to == c.me?.id && !it.seen }
    val last = new ?: all.firstOrNull()
    Row(Modifier.padding(16.dp, 0.dp, 16.dp, 12.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(if (new != null) Hot.copy(alpha = 0.3f) else Card).clickable { Nav.go(View.Wishes) }.padding(16.dp, 13.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        Icon(Icons.Rounded.Favorite, null, Modifier.size(26.dp), Hot)
        Column(Modifier.weight(1f)) { Name(if (new != null) "${callOf(c, m)} wrote a wish for you" else "Our wishes"); Small(last?.text?.replace('\n', ' ') ?: "Write the first one for ${callOf(c, m)}", lines = 2) }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(24.dp), Soft)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable fun Wishes() {
    val c by Cloud.state.collectAsStateWithLifecycle()
    val m = dear(c)
    if (m == null) { LaunchedEffect(Unit) { Nav.back() }; return }
    val who = callOf(c, m)
    val all = wishes(c, m)
    val new = all.filter { it.to == c.me?.id && !it.seen }.map { it.id }
    LaunchedEffect(new) { if (new.isNotEmpty()) { rain(12); new.forEach(Cloud::seeNote) } }
    var text by remember { mutableStateOf("") }
    var spot by remember { mutableStateOf(Offset.Zero) }
    val focus = LocalFocusManager.current
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding().imePadding(), contentPadding = PaddingValues(bottom = Below)) {
        item("top") {
            BackBar("Our wishes")
            Column(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(10.dp)) {
                Small("Only you and $who can see these.", Modifier.padding(horizontal = 4.dp), size = 15.sp)
                Field(text, { text = it.take(1000) }, hint = "A wish for $who…", lines = 3)
                Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) { IDEAS.forEach { i -> Chip(i.trim(), false) { text = i } } }
                Pill("Wish it", Modifier.fillMaxWidth().positioned { spot = it }, true, Icons.Rounded.Favorite, text.isNotBlank()) { Cloud.sendWish(m.id, text); text = ""; focus.clearFocus(); hearts(spot, 16); rain(8); Mood.feel("happy", 5000) }
            }
            Spacer(Modifier.height(14.dp))
        }
        items(all, { it.id }) { w ->
            val mine = w.from == c.me?.id
            Row(Modifier.fillMaxWidth().padding(16.dp, 5.dp), if (mine) Arrangement.End else Arrangement.Start) {
                Column(Modifier.widthIn(max = 310.dp).clip(RoundedCornerShape(24.dp, 24.dp, if (mine) 7.dp else 24.dp, if (mine) 24.dp else 7.dp)).background(if (mine) Card2 else Hot.copy(alpha = 0.3f)).padding(18.dp, 13.dp), Arrangement.spacedBy(5.dp)) {
                    Text(w.text, color = Paper, fontSize = 18.sp, lineHeight = 25.sp, fontFamily = Body)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Small("${if (mine) "You" else who} · ${dayTitle(w.at, System.currentTimeMillis())}", size = 12.5.sp)
                        if (mine) Box(Modifier.padding(start = 6.dp).size(30.dp).clip(CircleShape).clickable(onClickLabel = "Delete this wish") { Nav.open { Sure("Delete this wish?", "It's gone for both of you.", "Delete") { Cloud.dropNote(w.id) } } }, Alignment.Center) { Icon(Icons.Rounded.Close, "Delete this wish", Modifier.size(15.dp), Soft) }
                    }
                }
            }
        }
        if (all.isEmpty()) item("none") { Column(Modifier.fillMaxWidth().padding(top = 40.dp), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) { Face("hug", size = 30.sp); Small("Yours shows here, and on $who's phone.", size = 15.sp) } }
    }
}
