package com.nortch.app.ui.home

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Accessibility
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.nortch.app.data.Prefs
import com.nortch.app.media.MusicLibrary
import com.nortch.app.ui.theme.LocalAccent
import com.nortch.app.ui.theme.Ui
import com.nortch.app.util.Perms

/** First start: what Nortch needs, one tap each (all optional). */
@Composable
fun Welcome() {
    val ctx = LocalContext.current
    val life = LocalLifecycleOwner.current
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { life.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { tick++ } }
    val askMedia = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        tick++
        MusicLibrary.load(ctx)
    }
    @Suppress("UNUSED_EXPRESSION") tick
    val home = Perms.isDefaultHome(ctx)
    val notif = Perms.notificationAccess(ctx)
    val acc = Perms.accessibility(ctx)
    val media = Perms.audioFiles(ctx)
    Box(Modifier.fillMaxSize().background(Color(0xF2000000)).clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null) {}) {
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Spacer(Modifier.height(20.dp))
            Box(Modifier.size(width = 120.dp, height = 36.dp).clip(RoundedCornerShape(18.dp)).background(Color.Black).align(Alignment.CenterHorizontally))
            Text("Welcome to Nortch", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold, modifier = Modifier.align(Alignment.CenterHorizontally))
            Text(
                "A home screen with a Dynamic Island, a dock you can make your own, widgets and live lyrics. Turn on what you'd like — you can change it all later in Settings.",
                color = Ui.InkDim, fontSize = 15.sp, modifier = Modifier.padding(bottom = 8.dp),
            )
            Step(Icons.Rounded.Home, "Use as home screen", "Press Home and you'll see Nortch.", home) { Perms.start(ctx, Perms.homeIntent(ctx)) }
            Step(Icons.Rounded.Notifications, "Notification access", "To show what's playing in any app, its controls and lyrics, and badges on icons.", notif) { Perms.openNotificationAccess(ctx) }
            Step(Icons.Rounded.Accessibility, "Dynamic Island", "Turn on \"Nortch Island\" in Accessibility: the island over every app, the volume popup, double-tap to lock.", acc) { Perms.openAccessibility(ctx) }
            Step(Icons.Rounded.LibraryMusic, "Your music & screenshots", "Play the songs on your phone and preview screenshots in the island.", media) {
                val perms = if (Build.VERSION.SDK_INT >= 33) arrayOf(Manifest.permission.READ_MEDIA_AUDIO, Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.POST_NOTIFICATIONS)
                else arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
                askMedia.launch(perms)
            }
            Spacer(Modifier.height(8.dp))
            Box(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(LocalAccent.current).clickable { Prefs.update { it.copy(onboarded = true) } }.padding(vertical = 15.dp),
                contentAlignment = Alignment.Center,
            ) { Text("Let's go", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold) }
        }
    }
}

@Composable
private fun Step(icon: ImageVector, title: String, text: String, done: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color(0xFF1C1C1E)).clickable(enabled = !done, onClick = onClick).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(42.dp).clip(CircleShape).background(if (done) Ui.Green.copy(alpha = 0.2f) else LocalAccent.current.copy(alpha = 0.2f)), contentAlignment = Alignment.Center) {
            Icon(if (done) Icons.Rounded.Check else icon, null, tint = if (done) Ui.Green else LocalAccent.current)
        }
        Spacer(Modifier.size(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Text(text, color = Ui.InkDim, fontSize = 13.sp)
        }
    }
}
