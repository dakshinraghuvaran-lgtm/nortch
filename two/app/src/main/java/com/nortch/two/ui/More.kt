package com.nortch.two.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.pager.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nortch.two.*
import com.nortch.two.State
import kotlinx.coroutines.launch

import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.rememberDatePickerState

@Composable fun Modifier.toggle(on: Boolean, name: String, f: (Boolean) -> Unit) = toggleable(on, role = Role.Switch, onValueChange = f).semantics { contentDescription = name }

@Composable fun Choice(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String, f: () -> Unit) = Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = f).padding(24.dp, 16.dp), Arrangement.spacedBy(18.dp), Alignment.CenterVertically) { Icon(icon, null, Modifier.size(24.dp), skin.ink); Words(text, size = 16.5.sp) }
@Composable fun Sure(title: String, text: String, yes: String, f: () -> Unit) = Column(Modifier.padding(22.dp, 4.dp, 22.dp, 28.dp), Arrangement.spacedBy(12.dp)) { Title(title, size = 25.sp); Words(text, Modifier.padding(bottom = 8.dp), color = skin.soft, lines = 8); Button(yes, Modifier.fillMaxWidth(), f = f); Button("Not now", Modifier.fillMaxWidth(), false) { Nav.sheet = null } }

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun PickDay(day: String, ok: (String) -> Boolean, close: () -> Unit, set: (String) -> Unit) {
    val st = rememberDatePickerState(msOf(day), yearRange = 1950..2100, selectableDates = object : SelectableDates { override fun isSelectableDate(utcTimeMillis: Long) = ok(dayOf(utcTimeMillis)) })
    DatePickerDialog(close, { Button("OK", Modifier.padding(end = 12.dp, bottom = 10.dp), on = st.selectedDateMillis != null) { st.selectedDateMillis?.let { set(dayOf(it)) }; close() } }, dismissButton = { Button("Cancel", Modifier.padding(bottom = 10.dp), false, f = close) }) { DatePicker(st, showModeToggle = true) }
}

/* ---------------- settings ---------------- */

@Composable fun SettingsView(s: State) {
    val c = LocalContext.current
    var name by remember(s.me?.name) { mutableStateOf(s.me?.name.orEmpty()) }
    val lock by Prefs.lock.collectAsState()
    val look by Prefs.look.collectAsState()
    var pick by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().imePadding()) {
        Top("Settings")
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(20.dp, 6.dp, 20.dp, 36.dp), Arrangement.spacedBy(22.dp)) {
            Labeled("Your name") { Field(name, { name = it.take(30) }, keys = KeyboardOptions(KeyboardCapitalization.Words)); if (name.isNotBlank() && name.trim() != s.me?.name) Button("Save the name", Modifier.fillMaxWidth()) { Us.rename(name, s.me?.color ?: 0) } }
            Labeled("Your color") { Colors(s.me?.color ?: 0, s.them?.color ?: -1) { Us.rename(s.me?.name ?: name, it) } }
            Labeled("The day you two began") { Button(if (s.since.isEmpty()) "Choose the day" else long(s.since), Modifier.fillMaxWidth(), false, Icons.Rounded.CalendarMonth) { pick = true } }
            Labeled("Look") { Pick(listOf("" to "Auto", "light" to "Light", "dark" to "Dark"), look, Modifier.fillMaxWidth()) { Prefs.look(it) } }
            val can = remember { c.getSystemService(android.app.KeyguardManager::class.java)?.isDeviceSecure == true }
            Row(Modifier.fillMaxWidth().toggle(lock, "Lock the app") { if (can || !it) Prefs.lock(it) else say("Set a screen lock on your phone first.") }, Arrangement.spacedBy(14.dp), Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Words("Lock the app", bold = true); Small("Asks for your fingerprint or phone PIN each time.", lines = 3) }; Toggle(lock) }
            Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { runCatching { c.startActivity(android.content.Intent("android.settings.APP_NOTIFICATION_SETTINGS").putExtra("android.provider.extra.APP_PACKAGE", c.packageName).putExtra("app_package", c.packageName).putExtra("app_uid", c.applicationInfo.uid)) } }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Words("Notifications", bold = true); Small("With the app closed, news can take 15 minutes or more to arrive.", lines = 3) }; Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = skin.soft) }
            if (s.phase == Phase.Waiting) Invite(s)
            Column { Small("Signed in as ${s.email}"); Button("Sign out", Modifier.fillMaxWidth().padding(top = 10.dp), false) { Nav.sheet = { Sure("Sign out on this phone?", "Everything stays safe in your cloud. Sign in again to see it.", "Sign out") { Nav.reset(); Us.leave() } } } }
            Small("Only Us ${BuildConfig.VERSION_NAME}")
        }
    }
    if (pick) PickDay(s.since.ifEmpty { today() }, { it <= today() }, { pick = false }) { Us.since(it) }
}

/* ---------------- the way in ---------------- */

@Composable private fun Two(m: Modifier = Modifier) { val k = skin; Canvas(m.size(148.dp, 92.dp)) { val r = size.height / 2; val a = Path().apply { addOval(Rect(Offset(r, r), r)) }; val b = Path().apply { addOval(Rect(Offset(size.width - r, r), r)) }; drawPath(a, k.me); drawPath(b, k.them); drawPath(Path.combine(PathOperation.Intersect, a, b), k.mix) } }
@Composable private fun Page(content: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxSize().systemBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(24.dp, 40.dp, 24.dp, 28.dp), Arrangement.spacedBy(16.dp), content = content)

@Composable fun DoorView() {
    var new by remember { mutableStateOf(true) }
    var email by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    var err by remember { mutableStateOf("") }
    var good by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun run(f: suspend () -> Unit) { if (busy) return; busy = true; err = ""; good = ""; scope.launch { try { f() } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { err = Us.why(e) }; busy = false } }
    val full = email.isNotBlank() && pass.isNotEmpty()
    fun go() { if (full) run { if (new) Us.signUp(email, pass) else Us.signIn(email, pass) } }
    Page {
        Two()
        Title(if (new) "A place for two" else "Welcome back", Modifier.padding(top = 10.dp), 40.sp)
        Words(if (new) "Photos, notes and days that only you and your person can see." else "Sign in to your place.", color = skin.soft, size = 17.sp)
        Labeled("Email") { Field(email, { email = it }, keys = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next)) }
        Labeled("Password") { Field(pass, { pass = it }, keys = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done), done = KeyboardActions { go() }, look = PasswordVisualTransformation()) }
        if (err.isNotEmpty()) Words(err, color = if (skin.dark) Color(0xFFFF9D92) else Color(0xFFB3261E), size = 15.sp)
        if (good.isNotEmpty()) Words(good, size = 15.sp)
        Button(if (busy) "One moment…" else if (new) "Create account" else "Sign in", Modifier.fillMaxWidth(), on = full && !busy) { go() }
        Button(if (new) "I already have an account" else "Create a new account", Modifier.fillMaxWidth(), false) { new = !new; err = "" }
        if (!new) Small("Forgot your password?", Modifier.press { if (email.isBlank()) err = "Type your email first, then tap this again." else run { Us.forgot(email); good = "Check your email for a link to set a new one." } }.padding(8.dp), bold = true)
        if (new) Small("Do you use Nortch Music? The same account works here.")
    }
}

@Composable fun PairView() {
    var name by remember { mutableStateOf("") }
    var color by remember { mutableIntStateOf(0) }
    var how by remember { mutableStateOf("join") }
    var code by remember { mutableStateOf("") }
    var err by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    CompositionLocalProvider(LocalSkin provides Skin(skin.dark, Color(argb(color)), skin.them, Color(mixed(color, 5)))) {
        Page {
            Title("You", size = 40.sp)
            Labeled("Your name") { Field(name, { name = it.take(30) }, hint = "What they call you", keys = KeyboardOptions(KeyboardCapitalization.Words)) }
            Labeled("Your color") { Colors(color) { color = it } }
            Title("And your person", Modifier.padding(top = 14.dp), 30.sp)
            Pick(listOf("join" to "I have a code", "begin" to "I'm the first"), how, Modifier.fillMaxWidth()) { how = it; code = ""; err = "" }
            if (how == "join") Labeled("The code they sent you") { Field(code, { code = it }, hint = "ABCDE 23456", size = 20.sp, keys = KeyboardOptions(KeyboardCapitalization.Characters, autoCorrectEnabled = false)) }
            else Labeled("Invite code") { Field(code, { code = it }, hint = "XXXX-XXXX-XXXX", keys = KeyboardOptions(KeyboardCapitalization.Characters, autoCorrectEnabled = false)); Small("The one from Nortch Music. It's only asked once.") }
            if (err.isNotEmpty()) Words(err, color = if (skin.dark) Color(0xFFFF9D92) else Color(0xFFB3261E), size = 15.sp)
            Button(if (busy) "One moment…" else if (how == "join") "Come in" else "Make our place", Modifier.fillMaxWidth(), on = !busy && name.isNotBlank() && (how == "begin" || code.isNotBlank())) {
                busy = true; err = ""
                scope.launch { try { if (how == "join") Us.join(name, color, code) else Us.begin(name, color, code) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { err = Us.why(e) }; busy = false }
            }
            Small("Use another account", Modifier.press { Us.leave() }.padding(8.dp), bold = true)
        }
    }
}
