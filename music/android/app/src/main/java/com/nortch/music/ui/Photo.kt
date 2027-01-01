package com.nortch.music.ui

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Base64
import android.util.LruCache
import android.util.Size as Large
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nortch.music.app
import com.nortch.music.cloud.Chat
import com.nortch.music.cloud.Cloud
import com.nortch.music.cloud.Files
import com.nortch.music.cloud.Fine
import com.nortch.music.cloud.Msg
import com.nortch.music.say
import com.nortch.music.words.many
import com.nortch.music.work
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// Photos in the chat: taking or picking one sends it; all of them together; and one on the whole screen.

/** What's on this phone, the newest first. (Tests put their own in.) */
internal object Roll {
    var recent: () -> List<Uri> = {
        val all = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        app.contentResolver.query(all, arrayOf(MediaStore.Images.Media._ID), null, null, "${MediaStore.Images.Media.DATE_ADDED} DESC")?.use { c -> buildList { while (c.moveToNext() && size < 300) add(ContentUris.withAppendedId(all, c.getLong(0))) } }.orEmpty()
    }
    var small: (Uri) -> ImageBitmap? = { u ->
        @Suppress("DEPRECATION")
        (if (Build.VERSION.SDK_INT >= 29) app.contentResolver.loadThumbnail(u, Large(300, 300), null) else MediaStore.Images.Thumbnails.getThumbnail(app.contentResolver, ContentUris.parseId(u), MediaStore.Images.Thumbnails.MINI_KIND, null))?.asImageBitmap()
    }
    val memory = LruCache<Uri, ImageBitmap>(90)
    private val NEEDS = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES else Manifest.permission.READ_EXTERNAL_STORAGE
    private const val SOME = "android.permission.READ_MEDIA_VISUAL_USER_SELECTED"
    /** (From Android 14 on somebody can allow only some of them.) */
    val needs = if (Build.VERSION.SDK_INT >= 34) arrayOf(NEEDS, SOME) else arrayOf(NEEDS)
    fun allowed() = needs.any { app.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
}

/** The newest photos: a tap sends one, at once. */
@Composable internal fun PhotoPanel(to: String, m: Modifier = Modifier, re: () -> String = { "" }, sent: () -> Unit = {}) {
    var may by remember { mutableStateOf(Roll.allowed()) }
    val all by produceState<List<Uri>?>(null, may) { value = if (may) withContext(Dispatchers.IO) { runCatching { Roll.recent() }.getOrDefault(emptyList()) } else null }
    val gone = remember { mutableStateListOf<Uri>() }
    fun send(l: List<Uri>) { if (l.isEmpty()) return; Chat.photos(to, l, re()); gone += l; sent() }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { got -> may = Roll.allowed(); if (got.values.none { it }) say("Then pick them with All photos.") }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(30)) { send(it) }
    var shot by rememberSaveable { mutableStateOf<String?>(null) }
    val take = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> shot?.let { f -> if (ok) send(listOf(FileProvider.getUriForFile(app, "com.nortch.music.share", File(f)))) }; shot = null }
    Column(m.fillMaxWidth()) {
        Row(Modifier.padding(12.dp, 10.dp), Arrangement.spacedBy(8.dp)) {
            Pill("Camera", Modifier.weight(1f), true, Icons.Rounded.PhotoCamera) {
                val dir = File(app.cacheDir, "share").apply { mkdirs() }
                // (Yesterday's are sent by now.)
                dir.listFiles { f -> f.name.startsWith("shot") && System.currentTimeMillis() - f.lastModified() > 86_400_000L }?.forEach { it.delete() }
                val f = File(dir, "shot${System.currentTimeMillis()}.jpg")
                shot = f.path
                runCatching { take.launch(FileProvider.getUriForFile(app, "com.nortch.music.share", f)) }.onFailure { shot = null; say("This phone has no camera app.") }
            }
            Pill("All photos", Modifier.weight(1f), icon = Icons.Rounded.PhotoLibrary) { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
        }
        if (!may) Column(Modifier.fillMaxWidth().weight(1f).padding(horizontal = 30.dp), Arrangement.spacedBy(12.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
            Small("Your newest photos can be right here. Then one tap sends them.", size = 15.sp, lines = 3, middle = true)
            Pill("Show my photos") { ask.launch(Roll.needs) }
        } else LazyVerticalGrid(GridCells.Fixed(3), Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 2.dp), verticalArrangement = Arrangement.spacedBy(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (all?.isEmpty() == true) item(span = { GridItemSpan(3) }) { Small("No photos here yet.", Modifier.padding(20.dp), size = 15.sp, middle = true) }
            items(all.orEmpty(), { it.toString() }) { u ->
                val b by produceState(Roll.memory[u], u) { if (value == null) value = withContext(Dispatchers.IO) { runCatching { Roll.small(u) }.getOrNull()?.also { Roll.memory.put(u, it) } } }
                val done = u in gone
                Box(Modifier.aspectRatio(1f).clip(RoundedCornerShape(12.dp)).background(Card2).clickable(enabled = !done, onClickLabel = "Send this photo") { send(listOf(u)) }.semantics { contentDescription = "Photo" }) {
                    b?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                    if (done) Box(Modifier.fillMaxSize().background(Color(0x99000000)), Alignment.Center) { Icon(Icons.Rounded.Check, "Sent", Modifier.size(30.dp), Color.White) }
                }
            }
        }
    }
}

/** A photo from the cloud: the tiny one that came along first, then the real one. */
@Composable internal fun Photo(path: String, tiny: String, fine: Fine, m: Modifier = Modifier, scale: ContentScale = ContentScale.Crop) {
    val net by Cloud.online.collectAsStateWithLifecycle()
    // (Without internet: again when there's some.)
    val b by produceState(Files.coverNow(path, fine), path, fine, net) { if (value == null) value = Files.cover(path, fine) }
    val small = remember(tiny) { if (tiny.isEmpty()) null else runCatching { Base64.decode(tiny, Base64.DEFAULT).let { BitmapFactory.decodeByteArray(it, 0, it.size) }?.asImageBitmap() }.getOrNull() }
    Box(m) {
        if (b == null && small != null) Image(small, null, Modifier.fillMaxSize(), contentScale = scale, filterQuality = FilterQuality.Medium)
        b?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = scale, filterQuality = FilterQuality.Medium) }
    }
}

/** All the photos of a chat. */
@Composable internal fun Photos(id: String) {
    val all by Chat.state.collectAsStateWithLifecycle()
    val l = all[id]?.photos.orEmpty()
    val who = Here.people.firstOrNull { it.id == id }?.name?.substringBefore(' ') ?: "your friend"
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        BackBar("You and $who")
        if (l.isEmpty()) return@Column Empty("No photos yet", "The ones you send each other are all here.")
        LazyVerticalGrid(GridCells.Fixed(3), Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp, 4.dp, 12.dp, Below), verticalArrangement = Arrangement.spacedBy(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            item(span = { GridItemSpan(3) }) { Small(many(l.size, "photo"), Modifier.padding(6.dp, 0.dp, 6.dp, 8.dp), size = 15.sp) }
            items(l, { it.id }) { m -> Photo(m.pic, m.tiny, Fine.Small, Modifier.aspectRatio(1f).clip(RoundedCornerShape(12.dp)).background(Card2).clickable(onClickLabel = "Look at it") { Big1.on = id to m.id }.semantics { contentDescription = "Photo" }) }
        }
    }
}

/** The one that's on the whole screen: whose chat, and which. */
internal object Big1 { var on by mutableStateOf<Pair<String, String>?>(null) }

@OptIn(ExperimentalFoundationApi::class)
@Composable fun BigPhoto() {
    val (id, which) = Big1.on ?: return
    val all by Chat.state.collectAsStateWithLifecycle()
    // (The oldest is on the left, like in the gallery.)
    val l = all[id]?.photos.orEmpty().asReversed()
    if (l.isEmpty()) { SideEffect { Big1.on = null }; return }
    val pager = rememberPagerState(l.indexOfFirst { it.id == which }.coerceAtLeast(0)) { l.size }
    val m = l.getOrNull(pager.currentPage.coerceAtMost(l.lastIndex)) ?: return
    var large by remember { mutableStateOf(false) }
    var bars by remember { mutableStateOf(true) }
    val down = remember { Animatable(0f) }
    val come = remember { Animatable(if (still) 1f else 0f) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { come.animateTo(1f, tween(200)) }
    BackHandler { Big1.on = null }
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = come.value }) {
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = (1f - abs(down.value) / (size.height * 0.6f)).coerceIn(0.2f, 1f) }.background(Color.Black))
        HorizontalPager(pager, Modifier.fillMaxSize().graphicsLayer { translationY = down.value; val k = 1f - abs(down.value) / size.height * 0.4f; scaleX = k; scaleY = k }, userScrollEnabled = !large, key = { l.getOrNull(it)?.id ?: it }, pageSpacing = 14.dp) { i ->
            val x = l.getOrNull(i) ?: return@HorizontalPager
            Zoom(Modifier.fillMaxSize(), i == pager.currentPage, { large = it }, { bars = !bars }, { by -> scope.launch { down.snapTo(down.value + by) } }, { v -> if (abs(down.value) > 260 || abs(v) > 2600) Big1.on = null else scope.launch { down.animateTo(0f, spring(0.8f, 420f)) } }) {
                Photo(x.pic, x.tiny, Fine.Big, Modifier.fillMaxSize(), ContentScale.Fit)
            }
        }
        if (bars) {
            val mine = m.from == Here.me?.id
            val name = Here.people.firstOrNull { it.id == m.from }?.name ?: "A friend"
            Row(Modifier.fillMaxWidth().background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color(0xB3000000), Color.Transparent))).statusBarsPadding().padding(8.dp, 6.dp, 8.dp, 20.dp), Arrangement.spacedBy(2.dp), Alignment.CenterVertically) {
                Tap(Icons.Rounded.Close, "Close", tint = Color.White) { Big1.on = null }
                Column(Modifier.weight(1f).padding(start = 6.dp)) { Name(if (mine) "You" else name, color = Color.White); Small("${com.nortch.music.words.dayTitle(m.at, System.currentTimeMillis())}, ${hour(m.at)}", color = Color(0xCCFFFFFF)) }
                Tap(Icons.Rounded.Download, "Save it on this phone", tint = Color.White) { keepPhoto(m) }
                Tap(Icons.Rounded.Share, "Share", tint = Color.White) { sharePhoto(m) }
                if (mine) Tap(Icons.Rounded.Delete, "Take it back", tint = Color.White) { Nav.open { Sure("Take this photo back?", "It goes away for both of you.", "Take it back") { Chat.take(m) } } }
            }
        }
    }
}
/** Two fingers (or two taps) make it larger; one finger moves it then, and pulls it away when it's small. */
@Composable private fun Zoom(m: Modifier, on: Boolean, large: (Boolean) -> Unit, tap: () -> Unit, pull: (Float) -> Unit, let: (Float) -> Unit, content: @Composable () -> Unit) {
    var k by remember { mutableFloatStateOf(1f) }
    var at by remember { mutableStateOf(Offset.Zero) }
    LaunchedEffect(on) { if (!on) { k = 1f; at = Offset.Zero } else large(k > 1.01f) }
    Box(
        m.pointerInput(Unit) { detectTapGestures(onDoubleTap = { p -> if (k > 1.01f) { k = 1f; at = Offset.Zero } else { k = 2.6f; at = (Offset(size.width / 2f, size.height / 2f) - p) * 1.6f }; large(k > 1.01f) }, onTap = { tap() }) }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(false)
                    var far = Offset.Zero
                    var pulls = false
                    val speed = androidx.compose.ui.input.pointer.util.VelocityTracker()
                    while (true) {
                        val e = awaitPointerEvent()
                        if (e.changes.none { it.pressed }) break
                        val z = e.calculateZoom()
                        val by = e.calculatePan()
                        if (e.changes.count { it.pressed } > 1 || k > 1.01f) {
                            val was = k
                            k = (k * z).coerceIn(1f, 6f)
                            val c = e.calculateCentroid() - Offset(size.width / 2f, size.height / 2f)
                            val p = (at - c) * (k / was) + c + by
                            val w = size.width * (k - 1) / 2; val h = size.height * (k - 1) / 2
                            at = Offset(p.x.coerceIn(-w, w), p.y.coerceIn(-h, h))
                            large(k > 1.01f)
                            e.changes.forEach { if (it.positionChanged()) it.consume() }
                        } else {
                            far += by
                            if (!pulls && abs(far.y) > viewConfiguration.touchSlop * 1.5f && abs(far.y) > abs(far.x) * 1.6f) pulls = true
                            if (pulls) { e.changes.firstOrNull { it.pressed }?.let { speed.addPosition(it.uptimeMillis, it.position) }; pull(by.y); e.changes.forEach { it.consume() } }
                        }
                    }
                    if (pulls) let(speed.calculateVelocity().y)
                }
            }.graphicsLayer { scaleX = k; scaleY = k; translationX = at.x; translationY = at.y },
    ) { content() }
}

/** Into the phone's own photos. */
internal fun keepPhoto(m: Msg) {
    // (Before Android 10 that takes another permission: then the phone's own way.)
    if (Build.VERSION.SDK_INT < 29) return sharePhoto(m)
    work.launch(Dispatchers.IO) {
        val ok = runCatching {
            val f = Files.fileOf(m.pic)
            val r = app.contentResolver
            val u = r.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, ContentValues().apply { put(MediaStore.Images.Media.DISPLAY_NAME, "three4 ${m.at}.jpg"); put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg"); put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/three4"); put(MediaStore.Images.Media.IS_PENDING, 1) })!!
            r.openOutputStream(u)!!.use { o -> f.inputStream().use { it.copyTo(o) } }
            r.update(u, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
        }.isSuccess
        say(if (ok) "It's in your photos now." else "That photo couldn't be saved.")
    }
}
internal fun sharePhoto(m: Msg) {
    work.launch(Dispatchers.IO) {
        runCatching {
            val f = File(File(app.cacheDir, "share").apply { mkdirs() }, "photo.jpg")
            Files.fileOf(m.pic).copyTo(f, true)
            val u = FileProvider.getUriForFile(app, "com.nortch.music.share", f)
            val i = Intent(Intent.ACTION_SEND).setType("image/jpeg").putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).apply { clipData = android.content.ClipData.newRawUri("", u) }
            app.startActivity(Intent.createChooser(i, "Share this photo").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION))
        }.onFailure { say("That photo couldn't be shared.") }
    }
}
/** A time of day, the way this phone writes it. */
internal fun hour(at: Long): String = android.text.format.DateFormat.getTimeFormat(app).format(java.util.Date(at))
