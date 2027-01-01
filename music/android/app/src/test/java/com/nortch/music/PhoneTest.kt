package com.nortch.music

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import com.nortch.music.cloud.Cloud
import com.nortch.music.cloud.CloudState
import com.nortch.music.cloud.Member
import com.nortch.music.cloud.Phase
import com.nortch.music.cloud.Phone
import com.nortch.music.cloud.Song
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The songs on the phone, found in a made-up library: on an old Android and on a new one. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28, 30, 34])
class PhoneTest {
    /** What the phone answers when it's asked for its songs. */
    class Media : ContentProvider() {
        override fun onCreate() = true
        override fun query(u: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?): Cursor = MatrixCursor(p!!).apply { asked++; rows.forEach { r -> addRow(p.map { r[it] }) } }
        override fun getType(u: Uri): String? = null
        override fun insert(u: Uri, v: ContentValues?): Uri? = null
        override fun delete(u: Uri, s: String?, a: Array<out String>?) = 0
        override fun update(u: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0
        companion object { var rows = emptyList<Map<String, Any?>>(); var asked = 0 }
    }
    private fun row(id: Int, title: String, artist: String?, ms: Int = 200_000, bytes: Int = 5_000_000, added: Int = id, dir: String = "Music") = mapOf("_id" to id, "title" to title, "artist" to (artist ?: "<unknown>"), "album" to dir, "duration" to ms, "track" to 0, "year" to 2020, "_size" to bytes, "_display_name" to "$title.mp3", "date_added" to added, "_data" to "/storage/emulated/0/$dir/$title.mp3", "genre" to "Pop")
    private fun set(name: String, v: Any) = Cloud::class.java.getDeclaredField(name).apply { isAccessible = true }.set(Cloud, v)
    @Suppress("UNCHECKED_CAST") private val state get() = Cloud::class.java.getDeclaredField("_state").apply { isAccessible = true }.get(Cloud) as MutableStateFlow<CloudState>
    private fun songs() = Cloud.now.songs.map { it.title }
    private fun until(what: String, f: () -> Boolean) { val end = System.currentTimeMillis() + 6000; while (!f()) { if (System.currentTimeMillis() > end) throw AssertionError("$what, but: ${songs()}"); shadowOf(android.os.Looper.getMainLooper()).idle(); Thread.sleep(10) } }

    @Test fun found() {
        try {
            // (Firebase says that nobody's signed in, first.)
            until("the sign-in") { Cloud.now.phase == Phase.Out }
            Robolectric.setupContentProvider(Media::class.java, "media")
            val cloud = listOf(Song("c1", "Firefly", "Nila", ms = 200_000, at = 50_000), Song("c2", "Low Tide", "Orin", ms = 180_000, at = 9_000))
            state.value = CloudState(Phase.In, Member("a", "Mimi", 300, null), songs = cloud, song = cloud.associateBy { it.id }, liked = emptyMap(), loaded = true)
            set("there", cloud); set("came", true)
            Media.rows = listOf(row(1, "Firefly (Official Video)", "Nila", 201_000), row(2, "Own Song", "Me"), row(3, "Own Song", "Me", bytes = 9_000_000), row(4, "PTT-20240101-WA0001", null), row(5, "Tara - Ferry Song", null, added = 90), row(6, "Ring", "x", 5000))
            // Nobody allowed it: nothing's looked for.
            Phone.look(0, true)
            assertEquals(0, Media.asked); assertEquals(listOf("Firefly", "Low Tide"), songs())
            shadowOf(app).grantPermissions(Phone.NEEDS)
            Phone.look(0, true)
            // (Newest first; the one that's in the cloud, too, is there once.)
            until("the phone's songs") { songs() == listOf("Ferry Song", "Firefly", "Low Tide", "Own Song") }
            val own = Cloud.now.songs.last()
            assertEquals(listOf(9_000_000L, "content://media/external/audio/media/3", ""), listOf(own.bytes, own.here, own.album))
            assertEquals("Tara", Cloud.now.songs[0].artist); assertEquals(2, Cloud.now.shared.size)
            until("kept for the next start") { File(app.filesDir, "phone songs").let { it.exists() && it.readLines().size == 4 } }
            // One is gone, one is new, and the cloud gets one that was liked here.
            state.value = Cloud.now.copy(liked = emptyMap())
            Media.rows = Media.rows.filter { it["_id"] != 5 } + row(7, "Kite", "Orin", 150_000, added = 200)
            Phone.look(0, true)
            until("the new list") { songs() == listOf("Kite", "Firefly", "Low Tide", "Own Song") }
            val more = (cloud + Song("c3", "Kite", "Orin", ms = 150_400, at = 300_000)).sortedByDescending { it.at }
            val kite = Cloud.now.songs[0].id
            set("there", more); Cloud.near { com.nortch.music.cloud.Near.NONE }; Phone.met(more)
            until("the cloud's instead of the phone's") { Cloud.now.songs.map { it.id }.let { it.size == 4 && it[0] == "c3" } }
            assertEquals("c3", Cloud.now.song[kite]?.id)
            // Hidden, and back; off, and on.
            Phone.hide(listOf(Cloud.now.songs.last())); until("hidden") { songs() == listOf("Kite", "Firefly", "Low Tide") }
            assertEquals(1, Phone.hides)
            Phone.showAll(); until("back") { songs().size == 4 }
            Prefs.phone(false); until("off") { songs() == listOf("Kite", "Firefly", "Low Tide") }
            Prefs.phone(true); until("on") { songs().size == 4 }
            // The next start: everything's there before anything's looked for.
            until("kept") { File(app.filesDir, "phone songs").readLines().any { it.contains("\tc3") } }
            val n = Media.asked
            val had = Phone::class.java.getDeclaredMethod("load").apply { isAccessible = true }.invoke(Phone)!!
            val near = had.javaClass.getDeclaredField("near").apply { isAccessible = true }.get(had) as com.nortch.music.cloud.Near
            assertEquals(Cloud.now.songs.last(), near.songs.single { it.title == "Own Song" }); assertEquals(3, near.songs.size); assertTrue(near.twins.values.toSet() == setOf("c1", "c3")); assertEquals(n, Media.asked)
        } finally {
            runCatching { com.google.firebase.FirebaseApp.getInstance().delete() }
        }
    }
}
