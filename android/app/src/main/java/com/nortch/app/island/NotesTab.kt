package com.nortch.app.island

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nortch.app.util.Haptics
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import java.text.DateFormat
import java.util.Calendar
import java.util.Date

private val Dim = Color.White.copy(alpha = 0.55f)
private val Yellow = Color(0xFFFFD60A)

/**
 * Notes and to-dos in the island: jot one down (typed or spoken), tick it off, pin it, or
 * have it come back at a time. Tap one to read and change it. The home screen's Notes
 * widgets are in here too.
 */
@Composable
internal fun NotesTab() {
    val notes by Notes.items.collectAsState()
    val asked by Notes.open.collectAsState()
    var editing by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(asked) {
        val id = asked ?: return@LaunchedEffect
        if (Notes.get(id) != null) editing = id
        Notes.open.value = null
    }
    DisposableEffect(Unit) {
        onDispose {
            Voice.stop()
            IslandEvents.typing.value = false
        }
    }
    val id = editing
    if (id != null) NoteEditor(id) { editing = null }
    else NoteList(notes) { editing = it }
}

/** Gives [focus] the cursor and brings the keyboard up once the island may type. */
@Composable
private fun Typing(focus: FocusRequester) {
    val keyboard = LocalSoftwareKeyboardController.current
    val typing by IslandEvents.typing.collectAsState()
    val focused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(typing, focused) {
        if (!typing || !focused) return@LaunchedEffect
        delay(40)
        try {
            focus.requestFocus()
            keyboard?.show()
        } catch (_: Exception) {
        }
    }
}

@Composable
private fun NoteList(notes: List<Note>, onOpen: (String) -> Unit) {
    val ctx = LocalContext.current
    val view = LocalView.current
    val keyboard = LocalSoftwareKeyboardController.current
    val typing by IslandEvents.typing.collectAsState()
    val listening by Voice.listening.collectAsState()
    val ink = cardInk()
    val focus = remember { FocusRequester() }
    Typing(focus)
    var draft by remember { mutableStateOf("") }
    // What the next one is: a note, or a to-do with a circle to tick.
    var task by remember { mutableStateOf(false) }
    var hint by remember { mutableStateOf("") }
    var menu by remember { mutableStateOf<String?>(null) }
    var gone by remember { mutableStateOf<Note?>(null) }
    LaunchedEffect(gone) {
        if (gone != null) {
            delay(5000)
            gone = null
        }
    }
    LaunchedEffect(hint) {
        if (hint.isNotEmpty()) {
            delay(4000)
            hint = ""
        }
    }
    fun add() {
        if (draft.isBlank()) return
        if (Notes.add(draft, task) != null) {
            Haptics.tick(view)
            draft = ""
        } else hint = "That's ${Notes.MAX} notes — remove a few first"
    }

    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f).height(42.dp).clip(RoundedCornerShape(21.dp)).liquidGlass(21.dp).padding(start = 4.dp, end = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(36.dp).clip(CircleShape).clickable { task = !task }, contentAlignment = Alignment.Center) {
                    Icon(if (task) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked, if (task) "To-do" else "Make it a to-do", tint = if (task) ink.good else ink.dim, modifier = Modifier.size(20.dp))
                }
                Spacer(Modifier.width(2.dp))
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (draft.isEmpty()) Text(
                        if (listening) "Listening…" else if (task) "Add a to-do…" else "Write a note…",
                        color = ink.faint, fontSize = 14.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    BasicTextField(
                        draft, { draft = it }, singleLine = true,
                        textStyle = TextStyle(color = ink.main, fontSize = 14.5.sp),
                        cursorBrush = SolidColor(ink.accent),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                        // Done adds it and stays ready for the next one (a shopping list, say).
                        keyboardActions = KeyboardActions(onDone = {
                            if (draft.isBlank()) {
                                keyboard?.hide()
                                IslandEvents.typing.value = false
                            } else add()
                        }),
                        modifier = Modifier.fillMaxWidth().focusRequester(focus),
                    )
                    if (!typing) Box(Modifier.matchParentSize().clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { IslandEvents.typing.value = true })
                }
            }
            Spacer(Modifier.width(7.dp))
            // Words written: add them. Nothing yet: say it.
            if (draft.isNotBlank() && !listening) RoundButton(Icons.Rounded.Add, goColor()) { add() }
            else RoundButton(if (listening) Icons.Rounded.Stop else Icons.Rounded.Mic, if (listening) Color(0xFFFF453A) else Color.Transparent) {
                if (listening) Voice.stop()
                else Voice.listen(ctx, { t, _ -> draft = t }) { why ->
                    hint = when (why) {
                        "mic" -> "Allow the microphone for Nortch (in the app) to speak notes"
                        "heard nothing" -> "Didn't catch that — tap the mic and try again"
                        else -> "Speech isn't available on this phone"
                    }
                }
            }
        }
        if (hint.isNotEmpty()) Text(hint, color = Yellow, fontSize = 11.sp, modifier = Modifier.padding(start = 6.dp, top = 5.dp))
        Spacer(Modifier.height(8.dp))
        Box(Modifier.weight(1f)) {
            if (notes.isEmpty()) Empty("Notes and to-dos live here.\nTap the circle to make a to-do, or the mic to say it.")
            else LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(notes.size, key = { notes[it].id }) { k ->
                    val n = notes[k]
                    NoteRow(
                        n, menu == n.id,
                        onOpen = { onOpen(n.id) },
                        onMenu = { menu = if (menu == n.id) null else n.id },
                        onRemove = {
                            gone = Notes.remove(n.id)
                            menu = null
                        },
                    )
                }
            }
            // Removed by mistake? A few seconds to bring it back.
            androidx.compose.animation.AnimatedVisibility(gone != null, Modifier.align(Alignment.BottomCenter), enter = fadeIn(tween(150)), exit = fadeOut(tween(150))) {
                Row(
                    Modifier.clip(RoundedCornerShape(17.dp)).background(Color(0xFF2C2C2E)).clickable {
                        gone?.let { Notes.restore(it) }
                        gone = null
                    }.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Removed", color = Color.White, fontSize = 12.5.sp)
                    Spacer(Modifier.width(10.dp))
                    Text("Undo", color = Yellow, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun NoteRow(n: Note, menu: Boolean, onOpen: () -> Unit, onMenu: () -> Unit, onRemove: () -> Unit) {
    val ctx = LocalContext.current
    val view = LocalView.current
    LiquidGlass(Modifier.fillMaxWidth(), radius = 16.dp, onLongClick = onMenu, onClick = onOpen) {
        val ink = LocalInk.current
        Column {
            Row(Modifier.padding(start = if (n.task) 4.dp else 13.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                if (n.task) Box(
                    Modifier.size(36.dp).clip(CircleShape).clickable {
                        Haptics.tick(view)
                        Notes.toggleDone(n.id)
                    },
                    contentAlignment = Alignment.Center,
                ) { Icon(if (n.done) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked, if (n.done) "Done" else "Tick off", tint = if (n.done) ink.good else ink.main.copy(alpha = 0.7f), modifier = Modifier.size(21.dp)) }
                Column(Modifier.weight(1f).padding(vertical = 9.dp)) {
                    Text(
                        n.short, color = ink.main.copy(alpha = if (n.done) 0.45f else 1f), fontSize = 13.5.sp, lineHeight = 18.sp,
                        maxLines = if (n.task) 2 else 3, overflow = TextOverflow.Ellipsis,
                        textDecoration = if (n.done) TextDecoration.LineThrough else null,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (n.pinned) Icon(Icons.Rounded.PushPin, "Pinned", tint = ink.accent, modifier = Modifier.padding(end = 4.dp).size(11.dp))
                        if (n.remindAt > 0) Text("⏰ ${whenText(n.remindAt)}", color = ink.accent, fontSize = 10.5.sp, maxLines = 1)
                        else Text(ago(n.at), color = ink.dim, fontSize = 10.5.sp, maxLines = 1)
                    }
                }
                Box(Modifier.size(34.dp).clip(CircleShape).clickable(onClick = onMenu), contentAlignment = Alignment.Center) {
                    Icon(if (menu) Icons.Rounded.Close else Icons.Rounded.MoreHoriz, if (menu) "Close" else "More", tint = ink.dim, modifier = Modifier.size(18.dp))
                }
            }
            if (menu) NoteMenu(n, ctx, onMenu, onRemove)
        }
    }
}

/** What you can do with a note; Remind turns into the times to choose from. */
@Composable
private fun NoteMenu(n: Note, ctx: Context, onClose: () -> Unit, onRemove: () -> Unit) {
    var times by remember(n.id) { mutableStateOf(false) }
    Row(
        Modifier.horizontalScroll(rememberScrollState()).padding(start = 10.dp, end = 10.dp, bottom = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (times) reminderTimes(System.currentTimeMillis()).forEach { (label, at) ->
            Pill(label, LocalInk.current.accent) {
                Notes.remind(n.id, at)
                onClose()
            }
        } else {
            if (!n.done) {
                if (n.remindAt > 0) Pill("Remove reminder") { Notes.remind(n.id, 0L); onClose() }
                else Pill("Remind me") { times = true }
            }
            Pill(if (n.pinned) "Unpin" else "Pin") { Notes.togglePin(n.id); onClose() }
            Pill(if (n.task) "Make a note" else "Make a to-do") { Notes.toggleTask(n.id); onClose() }
            Pill("Copy") {
                try {
                    (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Note", n.text))
                    IslandEvents.close()
                    IslandEvents.show(Moment.Copied(false))
                } catch (_: Exception) {
                }
            }
            Pill("Share") {
                try {
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, n.text)
                    ctx.startActivity(Intent.createChooser(send, "Share note").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    IslandEvents.close()
                } catch (_: Exception) {
                }
            }
            Pill("Remove", LocalInk.current.bad, onRemove)
        }
    }
}

@Composable
private fun Pill(label: String, color: Color = LocalInk.current.main, onClick: () -> Unit) {
    Box(Modifier.height(30.dp).clip(RoundedCornerShape(15.dp)).background(if (LocalKit.current != null) LocalInk.current.chip else Color(0x24FFFFFF)).clickable(onClick = onClick).padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
        Text(label, color = color, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

/** One note, all of it, to read and change. Saved as you type. */
@OptIn(FlowPreview::class)
@Composable
private fun NoteEditor(id: String, onDone: () -> Unit) {
    val typing by IslandEvents.typing.collectAsState()
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = remember { FocusRequester() }
    Typing(focus)
    val start = remember(id) { Notes.get(id)?.text.orEmpty() }
    var value by remember(id) { mutableStateOf(TextFieldValue(start, TextRange(start.length))) }
    LaunchedEffect(id) {
        // (An emptied note is removed only when you leave it, so clearing it to rewrite is fine.)
        snapshotFlow { value.text }.drop(1).debounce(400).collect { if (it.isNotBlank()) Notes.put(id, it) }
    }
    DisposableEffect(id) { onDispose { Notes.put(id, value.text) } }
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(18.dp)).liquidGlass(18.dp).padding(horizontal = 14.dp, vertical = 11.dp)) {
            BasicTextField(
                value, { value = it },
                textStyle = TextStyle(color = cardInk().main, fontSize = 15.sp, lineHeight = 21.sp),
                cursorBrush = SolidColor(cardInk().accent),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxSize().focusRequester(focus),
            )
            if (!typing) Box(Modifier.matchParentSize().clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { IslandEvents.typing.value = true })
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(if (typing) "Saved as you type" else "Tap to change it", color = Dim, fontSize = 11.sp, modifier = Modifier.weight(1f).padding(start = 4.dp))
            Box(
                Modifier.height(32.dp).clip(RoundedCornerShape(16.dp)).background(LocalKit.current?.paper ?: Yellow).clickable {
                    keyboard?.hide()
                    IslandEvents.typing.value = false
                    onDone()
                }.padding(horizontal = 16.dp),
                contentAlignment = Alignment.Center,
            ) { Text("Done", color = LocalKit.current?.ink?.main ?: Color.Black, fontSize = 13.sp, fontWeight = FontWeight.Bold) }
        }
    }
}

/** The times a reminder offers, all still to come. */
internal fun reminderTimes(now: Long): List<Pair<String, Long>> {
    fun at(day: Int, hour: Int) = Calendar.getInstance().apply {
        timeInMillis = now
        add(Calendar.DAY_OF_YEAR, day)
        set(Calendar.HOUR_OF_DAY, hour)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis
    return buildList {
        add("10 min" to now + 10 * 60_000L)
        add("30 min" to now + 30 * 60_000L)
        add("1 hour" to now + 3600_000L)
        add("3 hours" to now + 3 * 3600_000L)
        val tonight = at(0, 20)
        if (tonight - now > 30 * 60_000L) add("Tonight 8 pm" to tonight)
        add("Tomorrow 9 am" to at(1, 9))
        add("Tomorrow 6 pm" to at(1, 18))
        add("In a week" to at(7, 9))
    }
}

/** "8:00 pm", "Tomorrow 9:00 am" or "27 Dec, 9:00 am". */
internal fun whenText(at: Long, now: Long = System.currentTimeMillis()): String {
    val time = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(at))
    val a = Calendar.getInstance().apply { timeInMillis = at }
    val d = Calendar.getInstance().apply { timeInMillis = now }
    fun same() = a.get(Calendar.YEAR) == d.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == d.get(Calendar.DAY_OF_YEAR)
    if (same()) return time
    d.add(Calendar.DAY_OF_YEAR, 1)
    if (same()) return "Tomorrow $time"
    return java.text.SimpleDateFormat("d MMM", java.util.Locale.getDefault()).format(Date(at)) + ", $time"
}
