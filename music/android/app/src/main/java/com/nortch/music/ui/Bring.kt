package com.nortch.music.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nortch.music.cloud.*
import com.nortch.music.play.Deck
import com.nortch.music.say
import com.nortch.music.words.*
import com.nortch.music.work

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Link
import com.nortch.music.app
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// (Kept while the app is open, so looking at one list and coming back doesn't lose the rest.)
private var brought by mutableStateOf<List<Brought>>(emptyList())
private val made = mutableStateMapOf<Int, String>()
internal fun brought(l: List<Brought>) { brought = l; made.clear() }

/** Playlists from Spotify: their song names, matched with the songs in our cloud. */
@Composable fun Bring() {
    val c = Here
    var open by remember { mutableStateOf<Int?>(null) }
    var how by remember { mutableStateOf(false) }
    val shown by produceState<List<Matched>>(emptyList(), brought, c.songs) {
        value = withContext(Dispatchers.Default) { val find = finder(c.songs); brought.map { match(it, c.songs, find) } }
    }
    fun take(l: List<Brought>) { if (l.isEmpty()) say("No playlists in that file. Choose the ZIP from Spotify, or a CSV list.") else { brought = l; made.clear(); open = null } }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { u: List<Uri> ->
        if (u.isNotEmpty()) work.launch {
            val got = withContext(Dispatchers.IO) { u.flatMap { x -> runCatching { readFile(app.contentResolver.query(x, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } ?: "My list", app.contentResolver.openInputStream(x)!!.use { it.readBytes() }) }.getOrDefault(emptyList()) } }
            take(got)
        }
    }
    fun make(i: Int) { val l = shown[i]; made[i] = Cloud.bring(l.name, l.from, l.here.map { it.id }, l.want) }
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(bottom = Below)) {
        item { BackBar("Bring your playlists") }
        item {
            Column(Modifier.padding(20.dp, 6.dp), Arrangement.spacedBy(12.dp)) {
                Small("The easy way is a link: in Spotify, tap Share on a playlist, then Copy link.", size = 15.sp, lines = 3)
                Pill("Paste a playlist's link", Modifier.fillMaxWidth(), true, Icons.Rounded.Link) { Nav.open { FromLink() } }
                Small("Or all your playlists at once, from the file Spotify sends you: the ZIP, a Playlist1.json, or a CSV list. Only the names of songs are in it; the music comes from your cloud.", Modifier.padding(top = 8.dp), size = 15.sp, lines = 5)
                Pill("Choose the file", Modifier.fillMaxWidth(), icon = Icons.Rounded.FileOpen) { runCatching { pick.launch(arrayOf("application/zip", "application/json", "text/*", "application/octet-stream", "application/x-zip-compressed")) }.onFailure { say("This phone has no file picker.") } }
                Pill("Paste a list of songs", Modifier.fillMaxWidth(), icon = Icons.Rounded.ContentPaste) { Nav.open { PasteList { take(it) } } }
                if (brought.isEmpty()) {
                    Small(if (how) "Hide" else "How do I get that file?", Modifier.clip(CircleShape).clickable { how = !how }.padding(vertical = 8.dp), Hot, 15.sp)
                    if (how) listOf("Open spotify.com/account/privacy in a browser and sign in.", "Under \"Download your data\", choose Account data and press the button.", "Spotify emails you a link in a few days. Download the ZIP and choose it here.").forEachIndexed { i, t -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { Name("${i + 1}", color = Hot); Small(t, color = Paper, size = 15.sp, lines = 4) } }
                }
            }
        }
        if (shown.isNotEmpty()) item { Row(Modifier.padding(20.dp, 14.dp, 20.dp, 6.dp), verticalAlignment = Alignment.CenterVertically) { Title(many(shown.size, "playlist"), Modifier.weight(1f), 20.sp); if (shown.size > 1 && made.size < shown.size) Pill("Bring them all", main = true) { shown.indices.forEach { if (it !in made) make(it) }; say("They're in your playlists.") } } }
        itemsIndexed(shown) { i, l ->
            Column(Modifier.padding(16.dp, 5.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Card).clickable { open = if (open == i) null else i }.padding(16.dp, 13.dp), Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Name(l.name, size = 16.5.sp); Small("${l.all - l.want.size} of ${l.all} are here") }
                    if (i in made) Pill("Open", icon = Icons.Rounded.Check) { Nav.go(View.Tape(made.getValue(i))) } else Pill("Bring") { make(i); say("${l.name} is in your playlists.") }
                }
                Box(Modifier.fillMaxWidth().height(5.dp).clip(CircleShape).background(Card2)) { Box(Modifier.fillMaxWidth((l.all - l.want.size) / l.all.coerceAtLeast(1).toFloat()).fillMaxHeight().background(Mint)) }
                if (open == i) {
                    Small(if (l.want.isEmpty()) "Every song is here." else "Not in your cloud yet. When someone adds them, they join this playlist by themselves.", lines = 3)
                    l.want.take(60).forEach { Small("${it.title}  ·  ${it.artist}", color = Paper, size = 14.sp) }
                    if (l.want.size > 60) Small("and ${l.want.size - 60} more")
                    if (l.want.isNotEmpty()) Pill("Copy the names") { app.getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(android.content.ClipData.newPlainText("Songs", l.want.joinToString("\n") { "${it.artist} - ${it.title}" })); say("Copied.") }
                }
            }
        }
    }
}
@Composable private fun PasteList(done: (List<Brought>) -> Unit) = Column(Modifier.padding(horizontal = 22.dp), Arrangement.spacedBy(12.dp)) {
    var text by remember { mutableStateOf("") }
    Title("Paste a list of songs", size = 23.sp)
    Field(text, { text = it }, hint = "One song a line:\nSinger - Song", lines = 8)
    Pill("Find them", Modifier.fillMaxWidth(), true, on = text.isNotBlank()) { Nav.shut(); done(runCatching { readLists("My list.txt", text) }.getOrDefault(emptyList())) }
}
