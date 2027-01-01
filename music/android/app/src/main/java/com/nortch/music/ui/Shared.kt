package com.nortch.music.ui

import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.IntentCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nortch.music.app
import com.nortch.music.cloud.Cloud
import com.nortch.music.cloud.Phase
import com.nortch.music.cloud.Step
import com.nortch.music.cloud.Up
import com.nortch.music.cloud.Upload
import com.nortch.music.cloud.keeper
import com.nortch.music.cloud.mayAdd
import com.nortch.music.say
import com.nortch.music.words.fromFileName
import com.nortch.music.words.many
import com.nortch.music.words.readFile
import com.nortch.music.work
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

// Share, then three4, in any app: songs go into the cloud by themselves, a hundred at once if it
// must be; a playlist's link or file becomes a playlist.

/** The files that came with a share. */
internal fun filesIn(i: Intent): List<Uri> {
    val out = LinkedHashSet<Uri>()
    if (i.action == Intent.ACTION_SEND) IntentCompat.getParcelableExtra(i, Intent.EXTRA_STREAM, Uri::class.java)?.let { out += it }
    else if (i.action == Intent.ACTION_SEND_MULTIPLE) IntentCompat.getParcelableArrayListExtra(i, Intent.EXTRA_STREAM, Uri::class.java)?.filterNotNullTo(out)
    i.clipData?.let { c -> for (n in 0 until c.itemCount) c.getItemAt(n).uri?.let { out += it } }
    // (Another app's files only: none of this one's own.)
    return out.filter { it.scheme == "content" && it.authority?.startsWith(app.packageName) != true }
}
private fun named(u: Uri): String = runCatching { app.contentResolver.query(u, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } }.getOrNull() ?: u.lastPathSegment?.substringAfterLast('/').orEmpty()
private val LISTS = Regex(".*\\.(m3u8?|csv|json|zip|txt)", RegexOption.IGNORE_CASE)

/** Something was shared with the app. */
internal fun shared(i: Intent) {
    val files = filesIn(i)
    val text = i.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
    if (files.isEmpty()) {
        if (com.nortch.music.words.isLink(text)) { Nav.now = false; Nav.open { FromLink(text, go = true) } }
        // (Anything else: something to tell a friend.)
        else if (text.isNotBlank()) { Nav.now = false; Nav.open { SendTo(emptyList(), text.trim()) } } else say("There was no song in that.")
        return
    }
    Nav.now = false
    work.launch(Dispatchers.Main) {
        // (Opened by the share, the app may not know yet who's here.)
        val c = withTimeoutOrNull(120_000) { Cloud.state.first { it.phase == Phase.In && it.loaded && it.told } } ?: return@launch say("Sign in first, then share it again.")
        val (photos, rest) = withContext(Dispatchers.IO) { files.partition { (app.contentResolver.getType(it) ?: i.type).orEmpty().startsWith("image/") } }
        if (photos.isNotEmpty()) { Nav.open { SendTo(photos) }; if (rest.isEmpty()) return@launch }
        val (lists, songs) = withContext(Dispatchers.IO) { rest.map { it to named(it) }.partition { LISTS.matches(it.second) } }
        if (lists.isNotEmpty()) {
            val got = withContext(Dispatchers.IO) { lists.flatMap { (u, n) -> runCatching { readFile(n, app.contentResolver.openInputStream(u)!!.use { it.readBytes() }) }.getOrDefault(emptyList()) } }
            if (got.size == 1) return@launch Nav.open { FromLink(known = com.nortch.music.words.Got(got), go = true) }.also { if (songs.isNotEmpty()) Upload.add(songs.map { it.first }) }
            if (got.isNotEmpty()) { brought(got); Nav.go(View.Bring) } else if (songs.isEmpty()) return@launch say("No songs in that list.")
        }
        if (songs.isEmpty()) return@launch
        if (mayAdd(c)) { Upload.add(songs.map { it.first }); Nav.open { Arriving(songs.mapTo(HashSet()) { it.first }) } }
        else Nav.open { AskInstead(songs.map { it.second }) }
    }
}

/** How the shared songs are doing. They go on with this closed, and with the app closed. */
@Composable internal fun Arriving(which: Set<Uri>, all: List<Up>? = null) = Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 22.dp), Arrangement.spacedBy(12.dp)) {
    val items by Upload.items.collectAsStateWithLifecycle()
    val mine = all ?: remember(items) { items.filter { it.uri in which } }
    val done = mine.count { it.step == Step.Done }
    val had = mine.count { it.step == Step.Have }
    val bad = mine.count { it.step == Step.Bad }
    val busy = done + had + bad < mine.size
    val n = mine.size
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
            Title(if (busy) "${many(n, "song")} on the way up" else if (done > 0) "${many(done, "song")} for everyone" else if (had > 0) "Already in your cloud" else "That didn't work", size = 23.sp, lines = 2)
            Small(if (busy) "You can go back now. They go on by themselves." else listOf(if (done > 0) "They play everywhere now." else "", if (had > 0 && done > 0) (if (had == 1) "One was there already." else "$had were there already.") else "", if (bad > 0) "${many(bad, "song")} couldn't go up." else "").filter { it.isNotEmpty() }.joinToString(" ").ifEmpty { "Nothing was added twice." }, size = 15.sp, lines = 3)
        }
        Face(if (busy) "dance" else if (done + had > 0) "happy" else "sad", size = 24.sp)
    }
    val part = if (n == 0) 0f else (mine.sumOf { (if (it.step == Step.Done || it.step == Step.Have || it.step == Step.Bad) 1f else it.part * 0.9f).toDouble() } / n).toFloat()
    Box(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(Card2)) { Box(Modifier.fillMaxWidth(part.coerceIn(0.02f, 1f)).fillMaxHeight().clip(CircleShape).background(if (busy) Hot else Mint)) }
    Column {
        // (What's going on first; then what's over.)
        val show = mine.sortedBy { if (it.step == Step.Bad) 0 else if (it.step == Step.Send || it.step == Step.Shrink || it.step == Step.Read) 1 else if (it.step == Step.Wait) 3 else 2 }.take(6)
        show.forEach { x -> Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Name(x.name); val under = x.why.ifEmpty { if (x.twin.isNotEmpty()) "It's there already as ${x.twin}." else x.by }; if (under.isNotEmpty()) Small(under, color = if (x.step == Step.Bad) Bad else Soft) }; HowFar(x) } }
        if (n > show.size) Small("and ${n - show.size} more", Modifier.padding(vertical = 6.dp))
    }
    val ids = mine.mapNotNull { it.there.ifEmpty { null } }
    if (!busy && ids.isNotEmpty()) Pill("Put them in a playlist", Modifier.fillMaxWidth(), true, Icons.AutoMirrored.Rounded.PlaylistAdd) { val s = ids.mapNotNull { Cloud.now.song[it] }; if (s.isEmpty()) say("One moment, they're just arriving.") else Nav.open { PickList(s) } }
    if (!busy && bad > 0) Pill("Try again", Modifier.fillMaxWidth(), icon = Icons.Rounded.Refresh) { Upload.again() }
    Pill(if (busy) "Hide" else "Done", Modifier.fillMaxWidth(), icon = if (busy) null else Icons.Rounded.Check) { Nav.shut() }
}

/** Someone shared a song, but only one of them brings the songs: then its name goes there. */
@Composable internal fun AskInstead(files: List<String>) = Column(Modifier.padding(horizontal = 22.dp), Arrangement.spacedBy(12.dp)) {
    val who = keeper(Here)?.name?.substringBefore(' ') ?: "your friend"
    val names = remember(files) { files.map { f -> fromFileName(f).let { (t, a) -> listOf(a, t).filter { it.isNotEmpty() }.joinToString(" - ") } }.filter { it.isNotEmpty() }.distinct() }
    Title("${who.replaceFirstChar { it.uppercase() }} brings the songs", size = 23.sp, lines = 2)
    Small(if (names.size == 1) "Ask for this one, and you hear when it's here." else "Ask for them, and you hear when they're here.", size = 15.sp, lines = 2)
    Column { names.take(8).forEach { Name(it, Modifier.padding(vertical = 6.dp), lines = 2) }; if (names.size > 8) Small("and ${names.size - 8} more") }
    Pill("Ask $who", Modifier.fillMaxWidth(), true, Icons.Rounded.Favorite) { names.take(20).forEach { Cloud.askSong(it) }; Nav.shut(); say("Asked $who."); Mood.feel("happy") }
    Small("Not now", Modifier.clip(CircleShape).clickable { Nav.shut() }.padding(vertical = 8.dp), Color(0xB3FFFFFF), 15.sp)
}
