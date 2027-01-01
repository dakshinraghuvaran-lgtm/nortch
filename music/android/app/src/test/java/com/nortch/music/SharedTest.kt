package com.nortch.music

import android.content.ClipData
import android.content.Intent
import android.net.Uri
import com.nortch.music.cloud.Cloud
import com.nortch.music.cloud.CloudState
import com.nortch.music.cloud.Member
import com.nortch.music.cloud.Near
import com.nortch.music.cloud.Phase
import com.nortch.music.cloud.Playlist
import com.nortch.music.cloud.Song
import com.nortch.music.cloud.Upload
import com.nortch.music.ui.Nav
import com.nortch.music.ui.filesIn
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Songs that other apps share, and the ones that go up by themselves. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30, 34])
class SharedTest {
    @Suppress("UNCHECKED_CAST") private val state get() = Cloud::class.java.getDeclaredField("_state").apply { isAccessible = true }.get(Cloud) as MutableStateFlow<CloudState>
    private fun until(what: String, f: () -> Boolean) { val end = System.currentTimeMillis() + 6000; while (!f()) { if (System.currentTimeMillis() > end) throw AssertionError(what); shadowOf(android.os.Looper.getMainLooper()).idle(); Thread.sleep(20) } }
    private val a = Uri.parse("content://files/1"); private val b = Uri.parse("content://files/2")
    private fun put(f: (List<*>) -> List<*>) { @Suppress("UNCHECKED_CAST") (Upload.items as MutableStateFlow<List<*>>).let { it.value = f(it.value) } }

    @Test fun what() {
        val one = Intent(Intent.ACTION_SEND).setType("audio/mpeg").putExtra(Intent.EXTRA_STREAM, a)
        assertEquals(listOf(a), filesIn(one))
        val many = Intent(Intent.ACTION_SEND_MULTIPLE).setType("audio/*").putParcelableArrayListExtra(Intent.EXTRA_STREAM, arrayListOf(a, b, a))
        assertEquals(listOf(a, b), filesIn(many))
        many.clipData = ClipData.newRawUri("", b).apply { addItem(ClipData.Item(Uri.parse("content://files/3"))) }
        assertEquals(3, filesIn(many).size)
        // Nothing of this app's own, and no plain paths.
        assertEquals(emptyList<Uri>(), filesIn(Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, Uri.parse("content://${app.packageName}.share/x"))) + filesIn(Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, Uri.parse("file:///data/x"))))
    }

    @Test fun up() {
        until("the sign-in") { Cloud.now.phase == Phase.Out }
        val was = com.nortch.music.cloud.KEEPER
        try {
            com.nortch.music.cloud.KEEPER = com.nortch.music.cloud.hex(java.security.MessageDigest.getInstance("SHA-256").digest("keeps".toByteArray()))
            val me = Member("a", "Mimi", 300, null, user = "keeps")
            val cloud = listOf(Song("c1", "Firefly", "Nila", ms = 200_000))
            fun near(i: Int, t: String, at: Long) = Song("here$i", t, "Orin", ms = 180_000, here = "content://media/$i", at = at)
            val phone = listOf(near(1, "Kite", 5), near(2, "Low Tide", 6), near(3, "Ferry Song", 7))
            val all = cloud + phone
            state.value = CloudState(Phase.In, me, members = listOf(me), songs = all, song = all.associateBy { it.id }, liked = emptyMap(), loaded = true, told = true, lists = listOf(Playlist("l", "a", "Trip", false, listOf("c1"), 1, want = listOf("Kite|Orin", "Never Heard|Nobody"))))
            // Shared: in the list at once, and the service may read the files as long as it takes.
            com.nortch.music.ui.shared(Intent(Intent.ACTION_SEND_MULTIPLE).setType("audio/*").putParcelableArrayListExtra(Intent.EXTRA_STREAM, arrayListOf(a, b)))
            until("both wait") { Upload.items.value.map { it.uri } == listOf(a, b) }
            assertTrue(Nav.sheet != null)
            val s = shadowOf(app).nextStartedService
            assertEquals(listOf(a, b), List(s.clipData!!.itemCount) { s.clipData!!.getItemAt(it).uri })
            assertTrue(s.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
            // By themselves: only the one the playlist waits for.
            put { emptyList<Any>() }
            Cloud.online.value = true
            Upload.bySelf()
            until("the wanted one") { Upload.items.value.map { it.uri.toString() } == listOf("content://media/1") }
            put { emptyList<Any>() }; Upload.bySelf(); Thread.sleep(300); shadowOf(android.os.Looper.getMainLooper()).idle()
            assertEquals(0, Upload.items.value.size)
            // All new ones: what came after that was turned on.
            Prefs.auto("all"); Prefs.put("auto since", "7"); Upload.bySelf()
            until("the new one") { Upload.items.value.map { it.uri.toString() } == listOf("content://media/3") }
            put { emptyList<Any>() }; Prefs.auto("off"); Prefs.put("auto since", "1"); Upload.bySelf(); Thread.sleep(300); shadowOf(android.os.Looper.getMainLooper()).idle()
            assertEquals(0, Upload.items.value.size)
            // Somebody else shares one: it's asked for instead.
            val other = Member("b", "Nila", 200, null, user = "nila")
            state.value = Cloud.now.copy(me = other, members = listOf(me, other)); Nav.shut()
            com.nortch.music.ui.shared(Intent(Intent.ACTION_SEND).setType("audio/mpeg").putExtra(Intent.EXTRA_STREAM, a))
            until("the question") { Nav.sheet != null }
            assertEquals(0, Upload.items.value.size)
        } finally {
            com.nortch.music.cloud.KEEPER = was; Prefs.auto("wanted")
        }
    }
    @org.junit.After fun clean() { runCatching { com.google.firebase.FirebaseApp.getInstance().delete() } }
}
