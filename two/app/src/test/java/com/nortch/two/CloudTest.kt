package com.nortch.two

import android.graphics.Bitmap
import android.os.Looper
import com.google.firebase.auth.FirebaseAuth
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The app's own cloud code, both people one after the other, against Firebase's emulators with the
 * real rules: `cd music/cloud/test && npx firebase emulators:exec --project nortch-music --only firestore,auth 'cd ../../../two && CLOUD=1 ./gradlew :app:testDebugUnitTest --tests "*CloudTest"'`
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class CloudTest {
    private fun wait(what: String, ok: () -> Boolean) { val end = System.currentTimeMillis() + 15_000; while (!ok()) { shadowOf(Looper.getMainLooper()).idle(); if (System.currentTimeMillis() > end) fail("$what: never happened. ${Us.now}  said: ${saying.value?.text}"); Thread.sleep(20) } }
    private fun <T> run(what: String, f: suspend () -> T): T { var r: Result<T>? = null; Thread { r = runCatching { runBlocking { f() } } }.start(); wait(what) { r != null }; return r!!.getOrElse { throw AssertionError(what + ": " + Us.why(it), it) } }
    private fun refused(what: String, f: suspend () -> Unit): String { var r: Result<Unit>? = null; Thread { r = runCatching { runBlocking { f() } } }.start(); wait(what) { r != null }; return Us.why(r!!.exceptionOrNull() ?: throw AssertionError("$what worked, and shouldn't")) }
    /** Waits until all writes are really in the cloud, and nothing was refused. */
    private fun sent() { run("sending") { kotlinx.coroutines.withTimeout(12_000) { kotlinx.coroutines.suspendCancellableCoroutine { k -> com.google.firebase.firestore.FirebaseFirestore.getInstance().waitForPendingWrites().addOnCompleteListener { k.resumeWith(Result.success(Unit)) } } } }; shadowOf(Looper.getMainLooper()).idle(); assertNotEquals("The cloud didn't accept that change.", saying.value?.text) }

    @Test fun bothOfThem() {
        assumeTrue(System.getenv("CLOUD") == "1")
        val rules = java.io.File("../../music/cloud/firestore.rules").readText().replace("INVITE_SHA256", MessageDigest.getInstance("SHA-256").digest("ABCD-EFGH-JKLM".toByteArray()).joinToString("") { "%02x".format(it) })
        (URL("http://127.0.0.1:8090/emulator/v1/projects/${BuildConfig.PROJECTID}:securityRules").openConnection() as HttpURLConnection).run {
            requestMethod = "PUT"; doOutput = true; setRequestProperty("Content-Type", "application/json")
            outputStream.write(org.json.JSONObject().put("rules", org.json.JSONObject().put("files", org.json.JSONArray().put(org.json.JSONObject().put("name", "r").put("content", rules)))).toString().toByteArray()); assertEquals(200, responseCode)
        }
        app = RuntimeEnvironment.getApplication() as App
        Us.start(app, true)
        wait("signed out") { Us.now.phase == Phase.Out }
        assertEquals("That doesn't look like an email address.", refused("bad email") { Us.signUp("nope", "secret1") })
        run("ann's account") { Us.signUp("ann@example.com", "secret1") }
        wait("ann alone") { Us.now.phase == Phase.Alone }
        assertEquals("That invite code isn't right.", refused("wrong invite") { Us.begin("Ann", 0, "WRONG") })
        run("begin") { Us.begin("Ann", 0, " abcd-efgh-jklm ") }
        wait("waiting for bob") { Us.now.phase == Phase.Waiting && Us.now.me?.name == "Ann" }
        val code = Us.now.pair
        Us.since("2024-02-14"); wait("since") { Us.now.since == "2024-02-14" }
        // A photo with a lot in it: must end up small enough.
        val r = java.util.Random(4); val big = Bitmap.createBitmap(IntArray(2400 * 1800) { 0xFF000000.toInt() or r.nextInt(0xFFFFFF) }, 2400, 1800, Bitmap.Config.ARGB_8888)
        val ready = Pics.ready(big); println("noise: big ${ready.big.size}, small ${ready.small.size}"); assertTrue(ready.big.size <= 900_000 && ready.small.size <= 80_000)
        Us.addPic(ready, "The hill", today(), false); Us.toldPics(1, false, "The hill")
        wait("photo") { Us.now.pics.singleOrNull()?.text == "The hill" }
        Us.addNote("Good luck"); Us.addLetter("Dear Bob", "", "you miss me"); Us.addWish("The sea"); Us.putDay(null, "Our trip", plus(today(), 9), false); Us.face("T_T")
        wait("ann's things") { Us.now.run { notes.size == 2 && wishes.size == 1 && days.size == 1 && me?.face == "T_T" } }
        val q = questionFor(today(), code)
        Us.answer(q, "Because"); wait("answered") { Us.now.mine == "Because" && Us.now.me?.asked == today() }
        sent()
        assertEquals(listOf("photo", "note", "letter", "wish", "day", "face", "ask"), Us.now.me!!.news.map { it.kind })
        Nav0.out(); Us.leave(); wait("out") { Us.now.phase == Phase.Out }

        run("bob's account") { Us.signUp("bob@example.com", "secret2") }
        wait("bob alone") { Us.now.phase == Phase.Alone }
        assertEquals("There's nobody with that code. Check it once more.", refused("wrong code") { Us.join("Bob", 5, "AAAAA AAAAA") })
        run("join") { Us.join("Bob", 5, showCode(code).lowercase()) }
        wait("both in") { Us.now.phase == Phase.In && Us.now.them?.name == "Ann" && Us.now.pics.size == 1 && Us.now.notes.size == 2 }
        val p = Us.now.pics[0]
        assertNotNull("the big one", run("big") { Us.big(p.id) })
        Us.lovePic(p); wait("love") { Us.now.uid in Us.now.pics[0].love }
        val l = Us.now.notes.first { it.letter }; assertEquals("you miss me", l.whenever); Us.read(l); Us.love(l); wait("read") { Us.now.notes.first { it.letter }.run { read > 0 && love } }
        Us.done(Us.now.wishes[0], true); wait("done") { Us.now.wishes[0].done == today() }
        Us.putDay(Us.now.days[0].id, "Our big trip", Us.now.days[0].day, false); wait("day") { Us.now.days[0].name == "Our big trip" }
        Us.editPic(p, "The hill at dusk", plus(today(), -400)); wait("words") { Us.now.pics[0].text == "The hill at dusk" }
        // Both answers open once he gives his.
        assertEquals(today(), Us.now.them?.asked); Us.answer(q, "Why not"); wait("answers open") { Us.now.asks.singleOrNull()?.said?.values?.toSet() == setOf("Because", "Why not") }
        Us.hold(true); Us.hold(false); Us.hug(); wait("hug") { Us.now.me?.news?.last()?.kind == "hug" }
        sent()
        // What his phone would tell him with the app closed.
        val d = run("peek") { Us.peek() }!!; println(Us.events(d).mapNotNull { News.line(d.getString("name")!!, it) })
        assertEquals("The hill at dusk", run("newest picture") { Us.lastPic() }?.text)
        Us.leave(); wait("out") { Us.now.phase == Phase.Out }

        run("someone else") { Us.signUp("eve@example.com", "secret3") }
        wait("eve alone") { Us.now.phase == Phase.Alone }
        assertEquals("That code is already used by two people.", refused("a third one") { Us.join("Eve", 3, code) })
        Us.leave(); wait("out") { Us.now.phase == Phase.Out }

        // Another phone (or a new one): signing in brings it all back, also Bob's answer.
        assertEquals("That email and password don't match.", refused("wrong password") { Us.signIn("ann@example.com", "secret9") })
        run("ann again") { Us.signIn("ann@example.com", "secret1") }
        wait("everything's back") { Us.now.run { phase == Phase.In && them?.name == "Bob" && pics.size == 1 && notes.size == 2 && asks.size == 1 && since == "2024-02-14" } }
        Us.dropPic(Us.now.pics[0]); wait("deleted") { Us.now.pics.isEmpty() }; sent()
        assertNull(run("gone") { Us.big(p.id) })
        FirebaseAuth.getInstance().signOut()
    }
    private object Nav0 { fun out() { com.nortch.two.ui.Nav.reset() } }
}
