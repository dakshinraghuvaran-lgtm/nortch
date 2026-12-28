package com.nortch.two

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequest
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/** What the other one did, told on the phone. Without a server of our own it's looked up every 15 minutes, the shortest Android allows. */
object News {
    /** The app is on the screen: nothing to tell, it shows by itself. */
    @Volatile var watching = false

    fun start(c: Context) {
        if (Build.VERSION.SDK_INT >= 26) c.getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel("us", "From your person", NotificationManager.IMPORTANCE_HIGH).apply { vibrationPattern = BEAT; enableVibration(true) })
        val w = PeriodicWorkRequest.Builder(Check::class.java, 15, TimeUnit.MINUTES).setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
        WorkManager.getInstance(c).enqueueUniquePeriodicWork("news", ExistingPeriodicWorkPolicy.KEEP, w)
    }
    /** Up to where I've heard from them (by their own clock). */
    fun seen(who: String, at: Long) { if (at > last(who)) Prefs.put("heard", "$who $at"); app.getSystemService(NotificationManager::class.java).cancel(1) }
    private fun last(who: String) = Prefs.get("heard")?.split(' ')?.takeIf { it[0] == who }?.getOrNull(1)?.toLongOrNull() ?: 0L

    /** One sentence for each thing. */
    fun line(name: String, e: Event) = when (e.kind) {
        "hug" -> "$name is thinking of you"
        "face" -> "$name feels ${feels(e.text).ifEmpty { e.text }}  ${e.text}"
        "photo" -> if (e.text.toIntOrNull() != null) "$name added ${e.text} photos" else "$name added a photo"
        "draw" -> "$name drew something for you"
        "note" -> "$name left you a note"
        "letter" -> if (e.text.isEmpty()) "$name wrote you a letter" else "$name wrote you a letter for when ${e.text}"
        "ask" -> "$name answered today's question"
        "wish" -> "$name wants to do this with you: ${e.text}"
        "day" -> "$name added a day: ${e.text}"
        else -> null
    }

    class Check(c: Context, p: WorkerParameters) : CoroutineWorker(c, p) {
        override suspend fun doWork(): Result {
            // Another day: the number on the home screen goes up.
            if (Prefs.get("counted") != today()) { Prefs.put("counted", today()); Widgets.fetch() }
            if (watching) return Result.success()
            val d = runCatching { Us.peek() }.getOrNull() ?: return Result.success()
            val name = d.getString("name") ?: return Result.success()
            val all = Us.events(d)
            val had = last(d.id)
            val new = all.filter { it.at > had }
            if (new.isEmpty()) return Result.success()
            // (The first look on this phone: what's old isn't news.)
            if (had > 0) tell(name, new)
            seen0(d.id, new.maxOf { it.at })
            if (new.any { it.kind == "photo" || it.kind == "draw" }) Widgets.fetch()
            return Result.success()
        }
        private fun seen0(who: String, at: Long) = Prefs.put("heard", "$who $at")
        private fun tell(name: String, new: List<Event>) {
            val c = applicationContext
            val lines = new.sortedByDescending { it.at }.mapNotNull { line(name, it) }.distinct()
            if (lines.isEmpty()) return
            val open = PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val hidden = NotificationCompat.Builder(c, "us").setSmallIcon(R.drawable.ic_two).setContentTitle("Something from $name").build()
            val n = NotificationCompat.Builder(c, "us").setSmallIcon(R.drawable.ic_two).setContentTitle(lines[0]).setContentText(lines.drop(1).joinToString(", ").ifEmpty { null })
                .setStyle(if (lines.size > 1) NotificationCompat.InboxStyle().also { s -> lines.drop(1).take(5).forEach(s::addLine) } else null)
                .setVibrate(BEAT).setPriority(NotificationCompat.PRIORITY_HIGH).setAutoCancel(true).setContentIntent(open)
                // Only the name on a locked screen.
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setPublicVersion(hidden)
            runCatching { c.getSystemService(NotificationManager::class.java).notify(1, n.build()) }
        }
    }
}
/** A heartbeat. */
val BEAT = longArrayOf(0, 60, 110, 90, 420, 60, 110, 90)
