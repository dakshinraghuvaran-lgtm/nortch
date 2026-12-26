package com.nortch.music.cloud

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.compose.runtime.Immutable
import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.Tasks
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseOptions
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.PersistentCacheSettings
import com.google.firebase.firestore.SetOptions
import com.nortch.music.BuildConfig
import com.nortch.music.Prefs
import com.nortch.music.app
import com.nortch.music.say
import com.nortch.music.words.Play
import com.nortch.music.words.Share
import com.nortch.music.words.openPlay
import com.nortch.music.words.packPlay
import com.nortch.music.words.plain
import com.nortch.music.work
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

@Immutable data class Song(
    val id: String, val title: String, val artist: String, val album: String, val track: Int, val year: Int, val genre: String, val ms: Long,
    val file: String, val bytes: Long, val cover: String?, val color: Int, val hash: String, val by: String, val at: Long,
) {
    /** What searching looks in. */
    val find by lazy(LazyThreadSafetyMode.PUBLICATION) { Triple(plain(title), plain(artist), plain("$album $genre")) }
}
@Immutable data class Playlist(val id: String, val owner: String, val name: String, val together: Boolean, val songs: List<String>, val at: Long)
@Immutable data class Now(val song: String, val ms: Long, val on: Boolean, val device: String, val at: Long)
@Immutable data class Member(val id: String, val name: String, val hue: Int, val now: Now?)
enum class Phase { Setup, Loading, Out, Code, In }
@Immutable data class CloudState(
    val phase: Phase, val me: Member? = null, val email: String = "", val members: List<Member> = emptyList(),
    /** Newest first. */
    val songs: List<Song> = emptyList(), val song: Map<String, Song> = emptyMap(), val lists: List<Playlist> = emptyList(),
    val liked: Map<String, Long> = emptyMap(), /** This month's and last's, newest first. */ val plays: List<Play> = emptyList(), val loaded: Boolean = false,
)

/**
 * Accounts and everything that syncs (Firebase). Firestore keeps its own copy on the phone, so
 * all of it is there offline, and what's done offline is sent when there's internet again.
 */
object Cloud {
    private val ready = BuildConfig.APIKEY.isNotEmpty()
    private val _state = MutableStateFlow(CloudState(if (ready) Phase.Loading else Phase.Setup))
    val state: StateFlow<CloudState> = _state
    val now get() = _state.value
    val online = MutableStateFlow(true)
    val files = BuildConfig.FILES.trimEnd('/')

    private lateinit var auth: FirebaseAuth
    private lateinit var db: FirebaseFirestore
    /** Sorting thousands of songs isn't for the screen's thread. */
    private val side = Executors.newSingleThreadExecutor()

    val uid get() = auth.currentUser?.uid

    fun start(c: Context) {
        val net = c.getSystemService(ConnectivityManager::class.java)
        val has = HashSet<Network>()
        online.value = net.activeNetwork != null
        runCatching {
            net.registerNetworkCallback(android.net.NetworkRequest.Builder().addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).build(), object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(n: Network) { has += n; online.value = true }
                override fun onLost(n: Network) { has -= n; online.value = has.isNotEmpty() }
            })
        }
        if (!ready) return
        val fire = FirebaseApp.initializeApp(c, FirebaseOptions.Builder().setApiKey(BuildConfig.APIKEY).setProjectId(BuildConfig.PROJECTID).setApplicationId(BuildConfig.APPID).build())
        auth = FirebaseAuth.getInstance(fire)
        db = FirebaseFirestore.getInstance(fire)
        if (BuildConfig.TEST_CLOUD) {
            auth.useEmulator("10.0.2.2", 9099)
            db.useEmulator("10.0.2.2", 8090)
        }
        db.firestoreSettings = FirebaseFirestoreSettings.Builder(db.firestoreSettings)
            .setLocalCacheSettings(PersistentCacheSettings.newBuilder().setSizeBytes(FirebaseFirestoreSettings.CACHE_SIZE_UNLIMITED).build()).build()
        auth.addAuthStateListener { if (!joining) follow(it.currentUser) }
    }

    /** For the file server. Waits: not for the screen's thread. */
    fun token(): String = Tasks.await(auth.currentUser!!.getIdToken(false), 20, TimeUnit.SECONDS).token!!

    private fun doc(c: String, id: String) = db.collection(c).document(id)
    fun newId() = db.collection("songs").document().id
    /** Writes are saved on the phone at once; only a refusal is worth telling. */
    private fun send(t: Task<*>) {
        t.addOnFailureListener {
            android.util.Log.w("NortchMusic", it)
            if ((it as? FirebaseFirestoreException)?.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) say("The cloud didn't accept that change.")
        }
    }

    /* ---------------- signing in ---------------- */

    fun why(e: Throwable): String = when {
        e is FirebaseNetworkException -> "No internet right now."
        e is FirebaseTooManyRequestsException -> "Too many tries. Wait a few minutes, then try again."
        e is FirebaseFirestoreException && e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED -> "That invite code isn't right."
        e is FirebaseAuthException -> when (e.errorCode) {
            "ERROR_INVALID_CREDENTIAL", "ERROR_WRONG_PASSWORD" -> "That email and password don't match."
            "ERROR_USER_NOT_FOUND" -> "There's no account with that email yet."
            "ERROR_EMAIL_ALREADY_IN_USE" -> "That email already has an account. Sign in instead."
            "ERROR_INVALID_EMAIL" -> "That doesn't look like an email address."
            "ERROR_WEAK_PASSWORD" -> "Use at least 6 characters for the password."
            "ERROR_OPERATION_NOT_ALLOWED" -> "Email sign-in is still switched off in Firebase."
            else -> "That didn't work. Try again in a moment."
        }
        else -> "That didn't work. Try again in a moment."
    }

    suspend fun signIn(email: String, password: String) { auth.signInWithEmailAndPassword(email.trim(), password).await() }
    suspend fun forgot(email: String) { auth.sendPasswordResetEmail(email.trim()).await() }
    suspend fun useCode(code: String, name: String) {
        val me = uid!!
        var hue = 7
        name.codePoints().forEach { hue = (hue * 31 + it) % 360 }
        db.batch().set(doc("joins", me), mapOf("code" to code.trim().uppercase(Locale.ROOT)))
            .set(doc("members", me), mapOf("name" to name.trim().take(40), "hue" to hue, "since" to FieldValue.serverTimestamp())).commit().await()
    }
    private var joining = false
    suspend fun join(email: String, password: String, name: String, code: String) {
        joining = true
        try {
            val user = auth.createUserWithEmailAndPassword(email.trim(), password).await().user!!
            try {
                useCode(code, name)
            } catch (e: Exception) {
                // So the email can be used again.
                if ((e as? FirebaseFirestoreException)?.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) runCatching { user.delete().await() }
                throw e
            }
        } finally {
            joining = false
        }
        follow(auth.currentUser)
    }
    fun leave() = auth.signOut()

    /* ---------------- what syncs ---------------- */

    private val stops = ArrayList<ListenerRegistration>()
    private fun page(at: Long, monthsBack: Int = 0): String {
        val c = Calendar.getInstance().apply { timeInMillis = at; if (monthsBack > 0) { set(Calendar.DAY_OF_MONTH, 1); add(Calendar.MONTH, -monthsBack) } }
        return "${uid}_%d-%02d".format(Locale.US, c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1)
    }

    private fun follow(user: FirebaseUser?) {
        stops.forEach { it.remove() }
        stops.clear()
        if (user == null) { _state.value = CloudState(Phase.Out); return }
        val me = user.uid
        var member = false
        stops += doc("members", me).addSnapshotListener(side) { d, _ ->
            if (d == null) return@addSnapshotListener
            if (!d.exists()) {
                // (From the phone's copy while offline: don't ask for the code again.)
                if (!d.metadata.isFromCache) _state.update { it.copy(phase = Phase.Code, email = user.email.orEmpty()) }
                return@addSnapshotListener
            }
            _state.update { it.copy(phase = Phase.In, me = memberOf(d), email = user.email.orEmpty()) }
            if (!member) { member = true; com.nortch.music.main.post { if (uid == me) everything(me) } }
        }
    }

    private fun everything(me: String) {
        stops += db.collection("members").addSnapshotListener(side) { s, _ -> if (s != null) _state.update { it.copy(members = s.documents.map(::memberOf)) } }
        stops += db.collection("songs").addSnapshotListener(side) { s, _ ->
            if (s == null) return@addSnapshotListener
            val old = now.song
            val songs = s.documents.map { d -> songOf(d).let { n -> old[n.id]?.takeIf { it == n } ?: n } }.sortedWith(compareByDescending<Song> { it.at }.thenBy { it.track })
            _state.update { it.copy(songs = songs, song = songs.associateBy { x -> x.id }, loaded = it.loaded || !s.metadata.isFromCache || songs.isNotEmpty() || !online.value) }
        }
        var mine = emptyList<Playlist>()
        var ours = emptyList<Playlist>()
        fun lists() = _state.update { it.copy(lists = (mine + ours).distinctBy { l -> l.id }.sortedByDescending { l -> l.at }) }
        stops += db.collection("lists").whereEqualTo("owner", me).addSnapshotListener(side) { s, _ -> if (s != null) { mine = s.documents.map(::listOf); lists() } }
        stops += db.collection("lists").whereEqualTo("together", true).addSnapshotListener(side) { s, _ -> if (s != null) { ours = s.documents.map(::listOf); lists() } }
        stops += doc("likes", me).addSnapshotListener(side) { d, _ -> _state.update { it.copy(liked = longs(d?.get("songs"))) } }
        var a = emptyList<Play>()
        var b = emptyList<Play>()
        fun plays() = _state.update { it.copy(plays = (a + b).sortedByDescending { p -> p.at }) }
        val t = System.currentTimeMillis()
        stops += doc("plays", page(t)).addSnapshotListener(side) { d, _ -> a = playsIn(d); plays() }
        stops += doc("plays", page(t, 1)).addSnapshotListener(side) { d, _ -> b = playsIn(d); plays() }
    }

    private fun longs(m: Any?) = (m as? Map<*, *>)?.entries?.associate { it.key.toString() to ((it.value as? Number)?.toLong() ?: 0) }.orEmpty()
    private fun playsIn(d: DocumentSnapshot?) = (d?.get("p") as? List<*>)?.mapNotNull { openPlay(it.toString()) }.orEmpty()
    private fun DocumentSnapshot.n(k: String) = (get(k) as? Number)?.toLong() ?: 0
    private fun DocumentSnapshot.s(k: String) = get(k) as? String ?: ""
    private fun memberOf(d: DocumentSnapshot): Member {
        val w = d.get("now") as? Map<*, *>
        return Member(d.id, d.s("name"), d.n("hue").toInt(), w?.let { Now(it["song"].toString(), (it["ms"] as? Number)?.toLong() ?: 0, it["on"] == true, it["device"].toString(), (it["at"] as? Number)?.toLong() ?: 0) })
    }
    private fun songOf(d: DocumentSnapshot) = Song(
        d.id, d.s("title"), d.s("artist"), d.s("album"), d.n("track").toInt(), d.n("year").toInt(), d.s("genre"), d.n("ms"), d.s("file"), d.n("bytes"),
        d.s("cover").ifEmpty { null }, runCatching { android.graphics.Color.parseColor(d.s("color")) }.getOrDefault(0xFF5A4A78.toInt()), d.s("hash"), d.s("by"), d.n("at"),
    )
    private fun listOf(d: DocumentSnapshot) = Playlist(d.id, d.s("owner"), d.s("name"), d.get("together") == true, (d.get("songs") as? List<*>)?.map { it.toString() }.orEmpty(), d.n("at"))

    /* ---------------- changes ---------------- */

    fun like(song: String, on: Boolean) {
        val t = System.currentTimeMillis()
        _state.update { it.copy(liked = if (on) it.liked + (song to t) else it.liked - song) }
        send(doc("likes", uid ?: return).set(mapOf("songs" to mapOf(song to if (on) t else FieldValue.delete())), SetOptions.merge()))
    }
    fun addSong(id: String, s: Map<String, Any?>) = send(doc("songs", id).set(s + mapOf("by" to uid, "at" to System.currentTimeMillis())))
    fun editSong(id: String, title: String, artist: String, album: String) = send(doc("songs", id).update(mapOf("title" to title, "artist" to artist, "album" to album)))
    fun removeSong(s: Song) {
        send(doc("songs", s.id).delete())
        work.launch(Dispatchers.IO) { runCatching { Files.ask("DELETE", s.file) } }
    }
    fun newList(name: String, songs: List<String> = emptyList(), together: Boolean = false): String {
        val id = newId()
        send(doc("lists", id).set(mapOf("owner" to uid, "name" to name.trim().take(120).ifEmpty { "New playlist" }, "about" to "", "together" to together, "songs" to songs, "at" to System.currentTimeMillis())))
        return id
    }
    private fun change(id: String, vararg part: Pair<String, Any?>) = send(doc("lists", id).update(mapOf(*part, "at" to System.currentTimeMillis())))
    fun editList(id: String, name: String, together: Boolean) = change(id, "name" to name, "together" to together)
    fun removeList(id: String) = send(doc("lists", id).delete())
    fun addToList(id: String, songs: List<String>) = change(id, "songs" to FieldValue.arrayUnion(*songs.toTypedArray()))
    fun takeFromList(id: String, song: String) = change(id, "songs" to FieldValue.arrayRemove(song))

    fun played(song: String, at: Long, ms: Long) {
        val p = packPlay(Play(song, at, ms, Prefs.device.value))
        send(doc("plays", page(at)).set(mapOf("by" to (uid ?: return), "p" to FieldValue.arrayUnion(p)), SetOptions.merge()))
    }
    fun playingNow(song: String, ms: Long, on: Boolean) {
        if (now.phase != Phase.In) return
        send(doc("members", uid ?: return).update("now", mapOf("song" to song, "ms" to ms, "on" to on, "device" to Prefs.device.value, "at" to System.currentTimeMillis())))
    }
    fun rename(name: String) = send(doc("members", uid!!).update("name", name.trim().take(40)))

    /* ---------------- lyrics someone pasted ---------------- */

    fun watchLyrics(song: String, f: (String?) -> Unit): ListenerRegistration = doc("lyrics", song).addSnapshotListener { d, _ -> f(d?.getString("body")) }
    fun saveLyrics(song: String, body: String) = send(doc("lyrics", song).set(mapOf("by" to uid, "body" to body.take(60000), "at" to System.currentTimeMillis())))
    fun dropLyrics(song: String) = send(doc("lyrics", song).delete())

    /* ---------------- Wrapped ---------------- */

    suspend fun playsOf(year: Int): List<Play> = db.collection("plays").whereEqualTo("by", uid).get().await().documents
        .filter { "_$year-" in it.id || it.id.endsWith("_${year + 1}-01") || it.id.endsWith("_${year - 1}-12") }.flatMap(::playsIn)
    fun shareYear(year: Int, s: Share) = send(doc("years", "${uid}_$year").set(mapOf("by" to uid, "year" to year, "ms" to s.ms, "artists" to s.artists, "songs" to s.songs, "at" to System.currentTimeMillis())))
    suspend fun friendYears(year: Int): List<Pair<Member, Share>> = now.members.filter { it.id != uid }.mapNotNull { m ->
        val d = runCatching { doc("years", "${m.id}_$year").get().await() }.getOrNull()
        if (d == null || !d.exists()) null else m to Share(d.n("ms"), longs(d.get("artists")), longs(d.get("songs")))
    }
}
