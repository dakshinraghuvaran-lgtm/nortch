package com.nortch.music.cloud

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.app.RemoteInput
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.drawable.IconCompat
import com.nortch.music.AppActivity
import com.nortch.music.Prefs
import com.nortch.music.R
import com.nortch.music.app
import com.nortch.music.work
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Tells about new messages. There's no server that could wake a sleeping app. So it either stays awake
 * ("now": a small quiet line in the notifications, and messages are there at once), or looks every
 * quarter of an hour ("often"), or only while it's open or music plays ("off").
 */
object Bell {
    /** The app is on the screen. */
    @Volatile var seen = false
    /** Whose chat is open. */
    @Volatile var open = ""
    /** One that came while the app was open, for the top of the screen. */
    val here = MutableStateFlow<Msg?>(null)

    /** What was picked, else: at once for the two it was made for, and now and then for everybody else. */
    fun way(c: Known = Cloud.now) = Prefs.bell.value.ifEmpty { if (both(c)) "now" else "often" }

    fun start() {
        Chat.told = ::told
        val m = app.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            m.createNotificationChannel(NotificationChannel("chat", "Messages", NotificationManager.IMPORTANCE_HIGH).apply { enableVibration(true); setShowBadge(true) })
            m.createNotificationChannel(NotificationChannel("awake", "Ready for messages", NotificationManager.IMPORTANCE_MIN).apply { setShowBadge(false) })
        }
    }
    /** (While the app is seen: later a phone may not allow it.) */
    fun ready() {
        if (Cloud.now.phase != Phase.In) return
        val w = way()
        val jobs = app.getSystemService(JobScheduler::class.java)
        if (w == "off") jobs.cancel(JOB)
        else if (jobs.allPendingJobs.none { it.id == JOB }) runCatching { jobs.schedule(JobInfo.Builder(JOB, ComponentName(app, BellJob::class.java)).setPeriodic(15 * 60_000L).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true).build()) }
        val i = Intent(app, BellService::class.java)
        runCatching { if (w == "now") ContextCompat.startForegroundService(app, i) else app.stopService(i) }.onFailure { android.util.Log.w("NortchMusic", it) }
    }
    private const val JOB = 31

    /* ---------------- telling ---------------- */

    private fun told(l: List<Msg>) {
        val c = Cloud.now
        for ((from, some) in l.groupBy { it.from }) {
            if (seen && open == from) continue
            val m = some.last()
            if (seen) { here.value = m; continue }
            work.launch { runCatching { show(c, from) }.onFailure { android.util.Log.w("NortchMusic", it) } }
        }
    }
    /** What a message says, in one line. */
    fun line(m: Msg, c: Known, mine: Boolean = m.from == c.me?.id): String = when {
        m.react -> if (m.text.isEmpty()) "" else "${m.text} to what you said"
        m.pic.isNotEmpty() -> "\uD83D\uDCF7 Photo" + if (m.text.isNotEmpty()) ": ${m.text}" else ""
        m.song.isNotEmpty() -> "\u266B ${if (m.b > 0) "A part of " else ""}${c.song[m.song]?.title ?: "A song"}" + if (m.text.isNotEmpty()) ": ${m.text}" else ""
        else -> m.text.replace('\n', ' ')
    }.let { if (mine && it.isNotEmpty()) "You: $it" else it }

    private suspend fun show(c: Known, from: String) {
        if (Build.VERSION.SDK_INT >= 33 && app.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val who = c.people.firstOrNull { it.id == from }
        val t = Chat.state.value[from]
        // (A face says what it's for; else everything that wasn't seen yet.)
        val new = t?.all.orEmpty().filter { it.from == from }.take(t?.unread ?: 0).take(8).reversed()
        val face = if (new.isEmpty()) t?.faces?.entries?.firstOrNull { from in it.value && it.key == t.all.firstOrNull { m -> m.from != from }?.id }?.value?.get(from) else null
        if (new.isEmpty() && face == null) return
        val name = who?.name ?: "A friend"
        val p = Person.Builder().setName(name).setKey(from).setIcon(IconCompat.createWithBitmap(letter(who))).build()
        val style = NotificationCompat.MessagingStyle(Person.Builder().setName("You").build())
        new.forEach { style.addMessage(line(it, c, false), it.at, p) }
        if (face != null) style.addMessage("$face to what you said", System.currentTimeMillis(), p)
        val open = PendingIntent.getActivity(app, from.hashCode(), Intent(app, AppActivity::class.java).putExtra("chat", from).setData(android.net.Uri.parse("toggle:chat/$from")).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val answer = PendingIntent.getBroadcast(app, from.hashCode(), Intent(app, BellReceiver::class.java).putExtra("chat", from), PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
        val b = NotificationCompat.Builder(app, "chat").setSmallIcon(R.drawable.ic_note).setColor(0xFFFF5C95.toInt()).setStyle(style).setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_HIGH).setDefaults(NotificationCompat.DEFAULT_ALL).setAutoCancel(true).setContentIntent(open)
            .addAction(NotificationCompat.Action.Builder(0, "Answer", answer).addRemoteInput(RemoteInput.Builder("say").setLabel("Answer $name").build()).setAllowGeneratedReplies(true).build())
        val photo = new.lastOrNull()?.takeIf { it.pic.isNotEmpty() }
        if (photo != null) withTimeoutOrNull(9000) { runCatching { Files.coverBitmap(photo.pic) }.getOrNull() }?.let { b.setStyle(NotificationCompat.BigPictureStyle().bigPicture(it)).setContentTitle(name).setContentText(line(photo, c, false)).setLargeIcon(letter(who)) }
        NotificationManagerCompat.from(app).notify("chat", from.hashCode(), b.build())
    }
    fun quiet(from: String) = NotificationManagerCompat.from(app).cancel("chat", from.hashCode())
    /** A friend's letter in their color, like everywhere in the app. */
    private fun letter(m: Member?): Bitmap {
        val n = 144
        val b = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.HSVToColor(floatArrayOf((m?.hue ?: 330).toFloat(), 0.55f, 0.82f)) }
        Canvas(b).run {
            drawCircle(n / 2f, n / 2f, n / 2f, p)
            p.color = -1; p.textSize = n * 0.5f; p.textAlign = Paint.Align.CENTER; p.typeface = runCatching { ResourcesCompat.getFont(app, R.font.bricolage_700) }.getOrNull() ?: Typeface.DEFAULT_BOLD
            val t = m?.name.orEmpty().ifEmpty { "?" }
            drawText(t.substring(0, t.offsetByCodePoints(0, 1)).uppercase(), n / 2f, n / 2f - (p.ascent() + p.descent()) / 2, p)
        }
        return b
    }
}

/** Answering right in the notification. */
class BellReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val to = i.getStringExtra("chat") ?: return
        val text = RemoteInput.getResultsFromIntent(i)?.getCharSequence("say")?.toString()?.trim().orEmpty()
        if (text.isEmpty()) return
        val done = goAsync()
        work.launch {
            try { withTimeoutOrNull(8000) { Cloud.state.first { it.phase == Phase.In } }; Chat.say(to, text); Chat.seen(to); delay(1500); Bell.quiet(to) } finally { done.finish() }
        }
    }
}

/** Looks now and then. (The app starts for it and asks the cloud by itself; here it's only kept awake until the cloud answered.) */
class BellJob : JobService() {
    private var job: Job? = null
    override fun onStartJob(p: JobParameters): Boolean {
        job = work.launch {
            withTimeoutOrNull(25_000) { Chat.fresh.first { it } }
            // (Something that came has a moment to be told.)
            delay(4000)
            jobFinished(p, false)
        }
        return true
    }
    override fun onStopJob(p: JobParameters): Boolean { job?.cancel(); return false }
}

/** Keeps the app awake, so a message is there at once. */
class BellService : Service() {
    override fun onBind(i: Intent?) = null
    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
        val open = PendingIntent.getActivity(this, 5, Intent(this, AppActivity::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(this, "awake").setSmallIcon(R.drawable.ic_note).setContentTitle("Ready for messages").setPriority(NotificationCompat.PRIORITY_MIN).setSilent(true).setOngoing(true).setShowWhen(false).setContentIntent(open).build()
        return try {
            ServiceCompat.startForeground(this, 74, n, if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0)
            START_STICKY
        } catch (e: Exception) { android.util.Log.w("NortchMusic", e); stopSelf(); START_NOT_STICKY }
    }
}
/** The phone started again, or the app is a new one: back to being awake. */
class BellAgain : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action !in setOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED)) return
        val done = goAsync()
        work.launch { try { withTimeoutOrNull(8500) { Cloud.state.first { it.phase == Phase.In && it.told } }?.let { Bell.ready() } } finally { done.finish() } }
    }
}
