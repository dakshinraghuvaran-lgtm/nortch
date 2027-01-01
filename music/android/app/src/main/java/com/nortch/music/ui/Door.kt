package com.nortch.music.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nortch.music.cloud.Cloud
import com.nortch.music.cloud.Phase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable fun Door(phase: Phase) = Glow(Hot) {
    var joining by remember { mutableStateOf(false) }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf("") }
    var good by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val coding = phase == Phase.Code
    androidx.compose.runtime.LaunchedEffect(coding) { if (coding && name.isEmpty()) name = Cloud.myName }
    fun run(f: suspend () -> Unit) { busy = true; err = ""; good = ""; scope.launch { try { f() } catch (e: CancellationException) { throw e } catch (e: Exception) { err = Cloud.why(e) }; busy = false } }
    val full = if (coding) name.isNotBlank() && code.isNotBlank() else email.isNotBlank() && password.isNotEmpty() && (!joining || name.isNotBlank() && code.isNotBlank())
    fun go() { if (full && !busy) run { if (coding) Cloud.useCode(code, name) else if (joining) Cloud.join(email, password, name, code) else Cloud.signIn(email, password) } }
    Column(Modifier.fillMaxSize().systemBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(26.dp), Arrangement.Center, Alignment.CenterHorizontally) {
        Mark(104.dp, true)
        if (phase == Phase.Setup) { Title("Toggle", Modifier.padding(top = 18.dp)); Small("This copy isn't connected to a cloud yet.", Modifier.padding(top = 8.dp), size = 15.sp); return@Column }
        Title(if (coding) "One more thing" else if (joining) "Join the cloud" else "Your music, everywhere", Modifier.padding(top = 20.dp, bottom = 16.dp), 28.sp)
        if (coding || joining) {
            Labeled("Your name") { Field(name, { name = it.take(40) }, keys = KeyboardOptions(KeyboardCapitalization.Words, imeAction = ImeAction.Next)) }
            Labeled("Invite code") { Field(code, { code = it }, hint = "XXXX-XXXX-XXXX", keys = KeyboardOptions(KeyboardCapitalization.Characters, false, KeyboardType.Password, ImeAction.Next)) }
        }
        if (!coding) {
            Labeled("Email") { Field(email, { email = it }, keys = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next)) }
            Labeled("Password") { Field(password, { password = it }, keys = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done), done = KeyboardActions { go() }, look = PasswordVisualTransformation()) }
        }
        if (err.isNotEmpty()) Small(err, Modifier.padding(top = 8.dp), Bad, 14.sp, 3)
        if (good.isNotEmpty()) Small(good, Modifier.padding(top = 8.dp), Mint, 14.sp, 3)
        Pill(if (busy) "One moment…" else if (coding) "Open" else if (joining) "Create account" else "Sign in", Modifier.fillMaxWidth().padding(top = 16.dp), true, on = full && !busy) { go() }
        if (!coding && Cloud.google) {
            val ctx = androidx.compose.ui.platform.LocalContext.current
            Small("or", Modifier.padding(vertical = 10.dp))
            Pill("Continue with Google", Modifier.fillMaxWidth()) { runCatching { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(Cloud.googlePage()))) }.onFailure { err = "This phone has no browser to sign in with." } }
        }
        Row(Modifier.padding(top = 14.dp), Arrangement.spacedBy(6.dp)) {
            @Composable fun Way(t: String, f: () -> Unit) = Small(t, Modifier.clickable(onClick = f).padding(10.dp), size = 14.5.sp)
            if (coding) Way("Use another account") { Cloud.leave() }
            else if (joining) Way("I already have an account") { joining = false; err = "" }
            else { Way("I have an invite code") { joining = true; err = "" }; Way("Forgot password") { if (email.isBlank()) err = "Type your email first, then tap this again." else run { Cloud.forgot(email); good = "Check your email for a link to set a new password." } } }
        }
    }
}
