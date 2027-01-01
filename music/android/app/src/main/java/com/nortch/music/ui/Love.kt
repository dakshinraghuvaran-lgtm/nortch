package com.nortch.music.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.nortch.music.cloud.Known
import com.nortch.music.cloud.Cloud
import com.nortch.music.cloud.Member
import com.nortch.music.main
import com.nortch.music.say
import com.nortch.music.words.HEART
import com.nortch.music.words.hearty
import kotlin.random.Random
import kotlinx.coroutines.delay

// Hearts for a friend, live. (Windows: src/ui/Love.jsx.)

object Love {
    private val waiting = HashMap<String, Int>()
    /** Many quick taps go as one. */
    fun send(m: Member, at: Offset) {
        hearts(at, 6)
        Mood.feel("love")
        val n = (waiting[m.id] ?: 0) + 1
        waiting[m.id] = n
        if (n == 1) main.postDelayed({
            val all = (waiting.remove(m.id) ?: 1).coerceAtMost(20)
            Cloud.sendNote(m.id, Cloud.state.value.members.firstOrNull { it.id == m.id }?.now?.song.orEmpty(), HEART.toString().repeat(all))
            say(if (all == 1) "Sent ${m.name.substringBefore(' ')} a heart." else "Sent ${m.name.substringBefore(' ')} $all hearts.")
        }, 1200)
    }

    /** Somebody hugs me right now. */
    var hugged by mutableStateOf<Member?>(null)
    private var last = 0L
    /** A hug for the other phone, which hugs whoever holds it. (For an older app it's a heart. Not one after the other: one in twenty seconds.) [sent]: it's on its way. */
    fun hug(m: Member, sent: () -> Unit = {}): Boolean {
        val t = android.os.SystemClock.elapsedRealtime()
        if (last != 0L && t - last < 20_000) return false
        last = t
        Cloud.sendNote(m.id, HUG, HEART.toString())
        if (Cloud.online.value) main.postDelayed({ sent() }, 2700)
        return true
    }
}
private const val HUG = "hug"

/** A hug that just came: it stays for a moment, and can be given back. */
@Composable fun HugComes() {
    val m = Love.hugged ?: return
    val b = rememberBeing { "hug" }
    val spot = remember { Spot() }
    val come = remember(m) { Animatable(0f) }
    var back by remember(m) { mutableStateOf(false) }
    val who = m.name.substringBefore(' ')
    LaunchedEffect(m, back) {
        b.beat = true
        come.animateTo(1f, spring(0.55f, 260f))
        b.feel("hug", 6000); b.float('h', 4); hearts(spot.middle, 14)
        delay(if (back) 2600 else 6500)
        come.animateTo(0f, tween(260))
        Love.hugged = null
    }
    Box(Modifier.fillMaxSize(), Alignment.Center) {
        Column(
            Modifier.graphicsLayer { alpha = come.value.coerceIn(0f, 1f); scaleX = 0.6f + 0.4f * come.value; scaleY = scaleX }.spot(spot)
                .clip(RoundedCornerShape(36.dp)).background(Sheet).clickable(null, null) { if (!back) { b.push(up = 190f); b.float('h', 2); hearts(spot.middle, 5) } }.padding(28.dp, 30.dp, 28.dp, 20.dp),
            Arrangement.spacedBy(14.dp), Alignment.CenterHorizontally,
        ) {
            Alive(b, wide = 200.dp, label = "A hug from $who", touch = false)
            Title(if (back) "Hugged back ♡" else "$who hugs youuu ♡", size = 24.sp, lines = 2)
            if (!back) Pill("Hug back", main = true, icon = Icons.Rounded.Favorite) { if (Love.hug(m)) back = true else Love.hugged = null }
        }
    }
}

@Composable fun LoveButton(m: Member, size: Dp = 24.dp) {
    val buzz = LocalHapticFeedback.current
    val spot = remember { Spot() }
    // (Drawn on its own layer: the card under it isn't drawn again with every beat.)
    val beat = remember { Animatable(1f) }
    val life = LocalLifecycleOwner.current
    LaunchedEffect(life) { if (!still) life.whileSeen { beat.animateTo(1.14f, infiniteRepeatable(tween(620), RepeatMode.Reverse)) } }
    Tap(Icons.Rounded.Favorite, "Send ${m.name.substringBefore(' ')} a heart", Modifier.spot(spot).graphicsLayer { scaleX = beat.value; scaleY = beat.value }, Hot, size) { buzz.performHapticFeedback(HapticFeedbackType.LongPress); Love.send(m, spot.middle) }
}

/** Hearts from others: they float up over everything, once. */
@Composable fun LoveComes() {
    val c = Here
    val v = LocalView.current
    val had = remember { HashSet<String>() }
    val come = c.notes.filter { it.to == c.me?.id && !it.seen && it.kind.isEmpty() && hearty(it.text) && it.id !in had }
    LaunchedEffect(come.map { it.id }) {
        if (come.isEmpty()) return@LaunchedEffect
        had += come.map { it.id }
        for ((from, l) in come.groupBy { it.from }) {
            if (l.any { it.song == HUG }) { Love.hugged = c.people.firstOrNull { it.id == from }; continue }
            val n = l.sumOf { it.text.length }
            val s = c.song[l[0].song]
            say("${c.people.firstOrNull { it.id == from }?.name?.substringBefore(' ') ?: "A friend"} sent you ${if (n == 1) "a heart" else "$n hearts"} \u2665" + if (s != null) " during ${s.title}" else "")
        }
        come.forEach { Cloud.dropNote(it.id) }
        Mood.feel("love", 5000)
        repeat((4 + come.sumOf { it.text.length }).coerceAtMost(14)) { hearts(Offset(v.width * (0.1f + 0.8f * Random.nextFloat()), v.height * (0.72f + 0.2f * Random.nextFloat())), 4); delay(170) }
    }
}

/** A friend who's listening right now: hear it with them, or send a heart. */
@Composable fun LiveCard(f: Member, song: String, m: Modifier) {
    val s = Here.song[song] ?: return
    Row(m.glassPlain(22.dp).clip(RoundedCornerShape(22.dp)).clickable { together(f) }.padding(10.dp, 10.dp, 6.dp, 10.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Box(Modifier.size(58.dp)) {
            Cover(s.cover, Modifier.size(54.dp), shape = RoundedCornerShape(12.dp))
            Box(Modifier.align(Alignment.BottomEnd).clip(CircleShape).background(Ink).padding(2.dp)) { Person(f, 22.dp) }
        }
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) { Bars(true); Small("${f.name.substringBefore(' ')} is listening", Modifier.weight(1f, false), Hot, 12.5.sp) }
            Name(s.title, size = 16.sp)
            Small(s.artist)
        }
        LoveButton(f, 26.dp)
        Tap(Icons.Rounded.Headphones, "Listen together", tint = Paper) { together(f) }
    }
}
