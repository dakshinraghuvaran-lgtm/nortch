package com.nortch.music

import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nortch.music.cloud.*
import com.nortch.music.play.*
import com.nortch.music.words.*
import com.nortch.music.ui.*
import kotlinx.coroutines.*

/** Over the lock screen while the alarm rings. */
class WakeActivity : ComponentActivity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true) }
        else @Suppress("DEPRECATION") window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
        setContent { Look { Morning() } }
    }
    @Composable private fun Morning() {
        val r by WakeService.ringing.collectAsStateWithLifecycle()
        val c by Cloud.state.collectAsStateWithLifecycle()
        LaunchedEffect(r == null) { if (r == null) finish() }
        var now by remember { mutableStateOf(System.currentTimeMillis()) }
        LaunchedEffect(Unit) { while (true) { delay(1000); now = System.currentTimeMillis() } }
        val s = r?.song
        LaunchedEffect(c.gift?.color, s) { Hot = Prefs.accent.value.let { hotOf(c, it, if (it == "song") s?.color else null) } }
        val early = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY) in 3..11
        val who = c.gift?.nick?.ifEmpty { null } ?: c.me?.name?.substringBefore(' ').orEmpty()
        Glow(Color(s?.color ?: 0xFFE07A4B.toInt())) {
            Column(Modifier.fillMaxSize().systemBarsPadding().padding(26.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
                Spacer(Modifier.weight(0.6f))
                Title(android.text.format.DateFormat.getTimeFormat(this@WakeActivity).format(java.util.Date(now)), size = 62.sp, lines = 1)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) { Title("${if (early) "Good morning" else "Time to wake up"} $who".trim(), size = 23.sp, lines = 2); Face("morning", size = 22.sp) }
                Spacer(Modifier.height(20.dp))
                Cover(s?.cover, Modifier.size(210.dp), true, RoundedCornerShape(28.dp))
                Name(s?.title ?: "Getting your song…", Modifier.padding(top = 12.dp), size = 18.sp)
                Small(s?.artist.orEmpty())
                Spacer(Modifier.weight(1f))
                Pill("I'm awake", Modifier.fillMaxWidth(), true, Icons.Rounded.WbSunny) { WakeService.stop() }
                Row(Modifier.padding(top = 4.dp), Arrangement.spacedBy(10.dp)) {
                    Pill("${Wake.SNOOZE} more minutes", Modifier.weight(1f)) { Wake.snooze() }
                    if (s != null) Pill("Keep playing", Modifier.weight(1f)) { val was = WakeService.stop(); if (was != null) { Deck.connect(app); Deck.play(Wake.songs(Wake.alarm.value.from).let { l -> if (l.any { it.id == was.first.id }) l else listOf(was.first) }, was.first.id, "Good morning", was.second) }; startActivity(android.content.Intent(this@WakeActivity, MainActivity::class.java)) }
                }
            }
        }
    }
}

private val WEEK = listOf(2 to "M", 3 to "T", 4 to "W", 5 to "T", 6 to "F", 7 to "S", 1 to "S")
private val LONG = listOf("", "Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday")
/** The alarm's page. */
@Composable fun WakePage() {
    val a by Wake.alarm.collectAsStateWithLifecycle()
    val c by Cloud.state.collectAsStateWithLifecycle()
    val ctx = androidx.compose.ui.platform.LocalContext.current
    fun set(x: Alarm) { Wake.set(x); if (x.on) { val m = (Wake.at() - System.currentTimeMillis()) / 60_000 + 1; say("Rings in " + (if (m >= 60) "${m / 60} h " else "") + "${m % 60} min.") } }
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(bottom = Below)) {
        item { BackBar("Wake up with a song") }
        item {
            Column(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(12.dp)) {
                Panel {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val time = java.util.Calendar.getInstance().apply { set(java.util.Calendar.HOUR_OF_DAY, a.hour); set(java.util.Calendar.MINUTE, a.minute) }.time
                        Title(android.text.format.DateFormat.getTimeFormat(ctx).format(time), Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).clickable { android.app.TimePickerDialog(ctx, android.R.style.Theme_DeviceDefault_Dialog_Alert, { _, h, m -> set(a.copy(on = true, hour = h, minute = m)) }, a.hour, a.minute, android.text.format.DateFormat.is24HourFormat(ctx)).show() }.padding(4.dp), 48.sp, 1, if (a.on) Paper else Soft)
                        Check(a.on) { set(a.copy(on = it)) }
                    }
                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) { WEEK.forEach { (d, n) -> val on = d in a.days; Box(Modifier.size(40.dp).clip(CircleShape).background(if (on) Hot else Card2).clickable { set(a.copy(days = if (on) a.days - d else a.days + d)) }.semantics { contentDescription = LONG[d] + if (on) ", on" else "" }, Alignment.Center) { Name(n, color = if (on) OnHot else Paper) } } }
                    Small(if (a.days.isEmpty()) "Once" else if (a.days.size == 7) "Every day" else WEEK.filter { it.first in a.days }.joinToString(", ") { LONG[it.first] }, lines = 2)
                }
                if (a.on && !Wake.may()) Panel { Name("Android doesn't allow alarms for this app yet.", lines = 2); Pill("Allow it", main = true) { runCatching { ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, android.net.Uri.parse("package:" + ctx.packageName))) } } }
                if (a.on && Build.VERSION.SDK_INT >= 34 && !ctx.getSystemService(android.app.NotificationManager::class.java).canUseFullScreenIntent()) Panel { Name("Let it light up the screen", lines = 2); Small("Without this you only see a notification when it rings.", lines = 2); Pill("Allow it") { runCatching { ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, android.net.Uri.parse("package:" + ctx.packageName))) } } }
                Panel {
                    Title("Which song", size = 19.sp)
                    @Composable fun One(k: String, name: String, about: String) = Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { set(a.copy(from = k)) }.padding(4.dp, 8.dp), verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Name(name, color = if (a.from == k) Hot else Paper); Small(about) }; if (a.from == k) Icon(Icons.Rounded.Check, "Chosen", Modifier.size(22.dp), Hot) }
                    if (a.from.startsWith("song:")) c.song[a.from.drop(5)]?.let { One(a.from, it.title, it.artist) }
                    One("liked", "One I like", "A different one each morning"); One("all", "Any song", "A surprise")
                    c.lists.take(20).forEach { l -> One("list:${l.id}", l.name, "One from this playlist") }
                    Pill("Pick one song", icon = Icons.Rounded.Search) { Nav.open { PickSong { set(a.copy(on = true, from = "song:${it.id}")) } } }
                }
                Small("It starts softly and gets louder in 40 seconds. The song is downloaded before, so it rings without internet too. If it can't play, your phone's own alarm sound does.", Modifier.padding(horizontal = 4.dp), lines = 6)
            }
        }
    }
}
