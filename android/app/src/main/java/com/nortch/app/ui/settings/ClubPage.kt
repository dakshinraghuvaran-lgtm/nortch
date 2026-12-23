package com.nortch.app.ui.settings

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nortch.app.data.Apps
import com.nortch.app.data.Club
import com.nortch.app.data.Clubs
import com.nortch.app.data.Prefs
import com.nortch.app.data.Settings
import com.nortch.app.island.IslandEvents
import com.nortch.app.island.Moment
import com.nortch.app.madrid.MadridLook
import com.nortch.app.madrid.PictureCrop
import com.nortch.app.ui.common.Choice
import com.nortch.app.ui.common.ClubBadge
import com.nortch.app.ui.common.ClubBadges
import com.nortch.app.ui.common.ClubWallpaper
import com.nortch.app.ui.common.RowItem
import com.nortch.app.ui.common.Section
import com.nortch.app.ui.common.clubCloth
import com.nortch.app.ui.theme.Ui
import com.nortch.app.util.parseColor
import kotlinx.coroutines.launch

private val Swatches = listOf(
    "#C8102E", "#7A0019", "#F2600C", "#FFC72C", "#006B3F", "#00A651", "#0A8FD8", "#034694", "#132257", "#6A2C91", "#000000", "#8A8D8F", "#FFFFFF",
)

/** Words on a club's cloth: white with a shadow, or black on the white shirt. */
private fun onCloth(c: Club?): TextStyle = if (c?.retro == true) TextStyle(color = Color(0xFF0A0A0A)) else Ui.OnWallpaper
private fun clubFont(c: Club?) = if (c?.retro == true) com.nortch.app.madrid.MadridFont else null
private fun clubName(c: Club?) = if (c?.retro == true) c.name.uppercase() else c?.name

internal fun choose(ctx: android.content.Context, f: (Settings) -> Settings) {
    Prefs.update(f)
    if (Prefs.now.iconTheme != "normal") Apps.clearAllIcons()
    // Real Madrid has a section of its own: the Nortch opens there next.
    if (Prefs.now.club == MadridLook.CLUB) IslandEvents.tab.value = "club"
    // The island shows it off right away.
    if (Prefs.now.island.enabled) IslandEvents.show(Moment.Hello())
}

/** The way in, near the top of the settings: your club's shirt, or all of them to choose from. */
@Composable
internal fun ClubBanner(club: Club?, onClick: () -> Unit) {
    val ctx = LocalContext.current
    LaunchedEffect(club?.id) {
        club?.let { ClubBadges.load(ctx, it.id) }
        if (club?.retro == true) com.nortch.app.madrid.MadridLook.prepare(ctx)
    }
    Row(
        Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth().height(70.dp).clip(RoundedCornerShape(16.dp))
            .then(if (club != null) Modifier.clubCloth(club) else Modifier.background(Ui.Panel)).clickable(onClick = onClick).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (club != null) {
            ClubBadge(club, 42.dp, onWhite = club.retro)
            Spacer(Modifier.width(13.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(clubName(club) ?: "Football club", style = onCloth(club), fontSize = 17.sp, fontWeight = FontWeight.Bold, fontFamily = clubFont(club), maxLines = 1)
            Text(if (club?.retro == true) "Its kit, icons and shirt, on the Nortch" else if (club != null) "Your club's theme is on" else "Wear your club's colours", style = onCloth(club), fontSize = 12.5.sp, maxLines = 1)
        }
        if (club == null) Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) { Clubs.list.forEach { ClubBadge(it, 26.dp) } }
    }
}

/** Football club themes: pick one, or make your own club's; add its badge; set its wallpaper. */
@Composable
internal fun ClubPage() {
    val ctx = LocalContext.current
    val s by Prefs.settings.collectAsState()
    val club = Clubs.of(s)
    val scope = rememberCoroutineScope()
    val pics by ClubBadges.pictures.collectAsState()
    LaunchedEffect(Unit) { (Clubs.list.map { it.id } + Clubs.OWN).forEach { ClubBadges.load(ctx, it) } }
    var crop by remember { mutableStateOf<android.net.Uri?>(null) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (Prefs.now.club.isNotEmpty()) crop = uri
    }
    crop?.let { uri ->
        val id = club?.id ?: return@let
        PictureCrop(uri, ClubBadges.BIG, onDone = { b ->
            crop = null
            scope.launch {
                val ok = ClubBadges.set(ctx, id, b)
                if (ok && id == MadridLook.CLUB) MadridLook.badgeChanged(ctx)
                Toast.makeText(ctx, if (ok) "Badge added" else "Couldn't open that picture", Toast.LENGTH_SHORT).show()
            }
        }) { crop = null }
    }
    LazyColumn(Modifier.fillMaxSize().navigationBarsPadding(), contentPadding = PaddingValues(bottom = 40.dp)) {
        item {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Your club's colours on the Nortch. Tap yours to put it on.", color = Ui.InkDim, fontSize = 13.sp, modifier = Modifier.padding(start = 6.dp))
                Clubs.list.forEach { c -> ClubCard(c, s.club == c.id) { choose(ctx) { it.copy(club = if (it.club == c.id) "" else c.id) } } }
                val own = Clubs.own(s.clubName, s.clubMain, s.clubSecond, s.clubKit)
                ClubCard(own, s.club == Clubs.OWN, if (s.clubName.isBlank()) "Any other club" else null) { choose(ctx) { it.copy(club = if (it.club == Clubs.OWN) "" else Clubs.OWN) } }
            }
        }
        if (s.club == Clubs.OWN) item {
            Section("Your club") {
                NameRow(s.clubName)
                SwatchRow("Main colour", s.clubMain) { v -> Prefs.update { it.copy(clubMain = v) } }
                SwatchRow("Second colour", s.clubSecond) { v -> Prefs.update { it.copy(clubSecond = v) } }
                Choice("Shirt", listOf("stripes" to "Stripes", "plain" to "Plain"), s.clubKit) { v -> Prefs.update { it.copy(clubKit = v) } }
            }
        }
        if (club?.retro == true) madridPage()
        if (club != null) item {
            Section(club.name) {
                RowItem(
                    if (pics[club.id] != null) "Change the badge" else "Add the real badge",
                    "Choose its picture from your phone. It stays on this phone.", Icons.Rounded.AddPhotoAlternate,
                    onClick = {
                        try {
                            pick.launch(arrayOf("image/*"))
                        } catch (_: Exception) {
                            Toast.makeText(ctx, "No app here can choose a picture", Toast.LENGTH_SHORT).show()
                        }
                    },
                )
                if (pics[club.id] != null) RowItem("Remove the badge", "Back to Nortch's little shield", Icons.Rounded.Close, onClick = {
                    ClubBadges.clear(ctx, club.id)
                    if (club.retro) scope.launch { MadridLook.badgeChanged(ctx) }
                })
                if (!club.retro) RowItem("Set the wallpaper", "Replaces the wallpaper you have now", Icons.Rounded.Wallpaper, onClick = {
                    scope.launch {
                        val ok = ClubWallpaper.set(ctx, club)
                        Toast.makeText(ctx, if (ok) "Wallpaper set" else "This phone didn't allow it", Toast.LENGTH_SHORT).show()
                    }
                })
                RowItem("Turn the club theme off", "Your own colours come back", Icons.Rounded.Close, onClick = { choose(ctx) { it.copy(club = "") } })
            }
        }
    }
}

@Composable
private fun ClubCard(c: Club, on: Boolean, title: String? = null, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(74.dp).clip(RoundedCornerShape(20.dp)).clubCloth(c)
            .border(if (on) 2.5.dp else 0.7.dp, if (on) Color.White else Color.White.copy(alpha = 0.22f), RoundedCornerShape(20.dp))
            .clickable(onClick = onClick).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ClubBadge(c, 46.dp, onWhite = c.retro)
        Spacer(Modifier.width(13.dp))
        Column(Modifier.weight(1f)) {
            Text(title ?: clubName(c)!!, style = onCloth(c), fontSize = 17.sp, fontWeight = FontWeight.Bold, fontFamily = clubFont(c), maxLines = 1)
            Text(if (title != null) "Pick its name, colours and shirt" else c.cheer, style = onCloth(c), fontSize = 12.5.sp, maxLines = 1)
        }
        if (on) Box(Modifier.size(26.dp).clip(CircleShape).background(if (c.retro) Color.Black else Color.White), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Check, "Chosen", tint = if (c.retro) Color.White else Color.Black, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun NameRow(name: String) {
    var text by remember { mutableStateOf(name) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp)) {
        Text("Name", color = Ui.Ink, fontSize = 15.sp)
        Box(Modifier.padding(top = 6.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0x1FFFFFFF)).padding(12.dp)) {
            if (text.isEmpty()) Text("e.g. Kerala Blasters", color = Ui.InkFaint, fontSize = 15.sp)
            BasicTextField(text, {
                text = it.take(24)
                Prefs.update { s -> s.copy(clubName = text.trim()) }
            }, singleLine = true, textStyle = TextStyle(color = Ui.Ink, fontSize = 15.sp), cursorBrush = SolidColor(Color.White), modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun SwatchRow(title: String, selected: String, onPick: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp)) {
        Text(title, color = Ui.Ink, fontSize = 15.sp, modifier = Modifier.padding(bottom = 8.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(Swatches.size) { k ->
                val v = Swatches[k]
                val on = v.equals(selected, true)
                Box(Modifier.size(36.dp).clip(CircleShape).background(parseColor(v)).border(if (on) 3.dp else 1.dp, if (on) Color(0xFF0A84FF) else Color(0x55FFFFFF), CircleShape).clickable { onPick(v) })
            }
        }
    }
}
