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
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldPath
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
import com.nortch.music.words.Brought
import com.nortch.music.words.Play
import com.nortch.music.words.Rule
import com.nortch.music.words.Share
import com.nortch.music.words.Want
import com.nortch.music.words.b64
import com.nortch.music.words.cleanTag
import com.nortch.music.words.daysOf
import com.nortch.music.words.finder
import com.nortch.music.words.lastDays
import com.nortch.music.words.openPlay
import com.nortch.music.words.packPlay
import com.nortch.music.words.PET
import com.nortch.music.words.plain
import com.nortch.music.words.properly
import com.nortch.music.words.star
import com.nortch.music.words.singers
import com.nortch.music.words.sound
import com.nortch.music.words.tasteOf
import com.nortch.music.words.unlock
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
import org.json.JSONObject

@Immutable data class Song(
    val id: String, val title: String, val artist: String, val album: String = "", val track: Int = 0, val year: Int = 0, val genre: String = "", val ms: Long = 0,
    val file: String = "", val bytes: Long = 0, val cover: String? = null, val color: Int = 0xFF5A4A78.toInt(), val hash: String = "", val by: String = "", val at: Long = 0,
    /** How loud it is (dB), 0 when nobody measured it. */ val loud: Float = 0f,
    /** Where and how it's kept. */ val shelf: String = "", val raw: String = "",
    /** Its address on this phone, for one that isn't in the cloud (see [Phone]). */ val here: String = "",
    /** How much later its lyrics come than found (ms). */ val late: Int = 0,
) {
    /** What searching looks in. */
    val find by lazy(LazyThreadSafetyMode.PUBLICATION) { Triple(plain(title), plain(artist), plain("$album $genre")) }
    /** How its name sounds: the same song has the same one, however it's spelled. */
    val tone by lazy(LazyThreadSafetyMode.PUBLICATION) { sound(title) }
}
@Immutable data class Playlist(val id: String, val owner: String, val name: String, val together: Boolean, val songs: List<String>, val at: Long, /** Not in the cloud yet: they join by themselves. */ val want: List<String> = emptyList(), /** It fills itself. */ val rule: Rule? = null, val cover: String? = null, /** What it is on Spotify ("playlist:id"). */ val from: String = "", /** How long the wanted ones are (seconds). */ val secs: Map<String, Long> = emptyMap())
@Immutable data class Now(val song: String, val ms: Long, val on: Boolean, val device: String, val at: Long, val mood: String = "none", val speed: Float = 1f)
/** [quiet]: friends don't see what they play. [time]: friends see how long they listen. [with]: who they listen along with. [best]: in the guessing game. */
@Immutable data class Member(val id: String, val name: String, val hue: Int, val now: Now?, val user: String = "", val quiet: Boolean = false, val time: Boolean = false, val with: String = "", val best: Long = 0, val said: Said? = null, val asks: Asks? = null)
/** A face or a few words, to whoever is listening along. */
@Immutable data class Said(val text: String, val at: Long)
/** A song for a friend's queue. */
@Immutable data class Asks(val to: String, val song: String, val at: Long)
/** A letter for later: "Open when [on]"; closed until [day], if there is one; perhaps with a song. */
@Immutable data class Later(val id: String, val on: String = "", val text: String = "", val day: String = "", val song: String = "")
/** A song sent with a few words. */
@Immutable data class Note(val id: String, val from: String, val to: String, val song: String, val text: String, val at: Long, val seen: Boolean, /** "" (a song with words, or hearts) or "wish". */ val kind: String = "")
/** Something special for one person, seen only by the two of them. */
@Immutable data class Gift(
    val from: String = "", val nick: String = "", val hellos: List<String> = emptyList(), val color: String = "", val letter: String = "",
    /** "02-14" and the words for that day. */ val days: List<Pair<String, String>> = emptyList(), /** Songs, each with a few words. */ val ours: List<Pair<String, String>> = emptyList(),
    /** What the hidden playlist is called. */ val name: String = "", val opened: Long = 0,
    /** The day it all began ("2024-02-14"). */ val since: String = "", val opens: List<Later> = emptyList(),
    /** How the app looks for them. */ val look: String = "",
    /** The notes in their jar, one for every day. null: the ones it starts with. */ val jar: List<String>? = null,
    /** What they call who made it: that's the name in their app. null: [PET]. */ val call: String? = null,
)
class Taste(val share: Share, val days: Map<String, Long>)
enum class Phase { Setup, Loading, Out, Code, In }
/** What's known about the music and everyone: as it is at one moment ([CloudState]), or as the screen sees it, part by part ([com.nortch.music.ui.Here]). */
interface Known {
    val phase: Phase
    val me: Member?
    val email: String
    val members: List<Member>
    /** Everyone, without what they're playing. */
    val people: List<Member>
    /** Newest first: what's in the cloud, and what only this phone has. */
    val songs: List<Song>
    /** What's in the cloud: everyone hears these. */
    val shared: List<Song>
    val song: Map<String, Song>
    val lists: List<Playlist>
    val liked: Map<String, Long>
    /** This month's and last's, newest first. */
    val plays: List<Play>
    val loaded: Boolean
    val notes: List<Note>
    /** What someone made for me. */
    val gift: Gift?
    /** What I made for others, by their id. */
    val gifts: Map<String, Gift>
    /** It's known by now whether somebody made something for me. */
    val told: Boolean
    /** Where I left off, on any device. */
    val left: Now?
}
@Immutable data class CloudState(
    override val phase: Phase, override val me: Member? = null, override val email: String = "", override val members: List<Member> = emptyList(),
    override val songs: List<Song> = emptyList(), override val song: Map<String, Song> = emptyMap(), override val lists: List<Playlist> = emptyList(),
    override val liked: Map<String, Long> = emptyMap(), override val plays: List<Play> = emptyList(), override val loaded: Boolean = false,
    /** What was playing last, when friends don't see it. */ val mine: Now? = null,
    override val notes: List<Note> = emptyList(), override val gift: Gift? = null, override val gifts: Map<String, Gift> = emptyMap(),
    override val shared: List<Song> = songs, override val told: Boolean = true,
    /** Songs of the cloud that are on this phone, too: their id → the phone's own file. */ val copies: Map<String, Song> = emptyMap(),
) : Known {
    override val people get() = members
    override val left get() = if (me?.quiet == true) mine else me?.now
}

/**
 * One of us brings the songs, and everyone hears them. (The code is public: their @name isn't in here,
 * only what it turns into when it's scrambled.) As long as nobody here has that name, everyone may.
 */
internal var KEEPER = "cd012fe99c34dc080cd6d32c8cedee3bdee608237fa0329b11699efb2aad6207"
private val names = java.util.concurrent.ConcurrentHashMap<String, String>()
internal fun keeps(user: String) = user.isNotEmpty() && names.getOrPut(user) { hex(java.security.MessageDigest.getInstance("SHA-256").digest(user.toByteArray())) } == KEEPER
fun keeper(c: Known): Member? = c.people.firstOrNull { keeps(it.user) }
/** That's me. */
fun studio(c: Known): Boolean = c.me?.let { keeps(it.user) } == true
fun mayAdd(c: Known): Boolean = studio(c) || keeper(c) == null
/**
 * What [me] gets to see of everyone. Something special comes from who brings the songs, and from nobody else
 * (while nobody has their name, from anyone). And whoever it's for knows them by the name they use.
 */
internal class Theirs(val members: List<Member>, val gift: Gift?, val gifts: Map<String, Gift>)
internal fun theirs(all: List<Member>, me: String?, given: Gift?, made: Map<String, Gift>): Theirs {
    val k = all.firstOrNull { keeps(it.user) }?.id
    val g = given?.takeIf { k == null || it.from == k }
    return Theirs(if (g == null) all else all.map { if (it.id == g.from) it.copy(name = g.call?.ifBlank { null } ?: PET) else it }, g, if (k == null || k == me) made else emptyMap())
}
/** The two of them: who made something special, and whom it's for. The pink look and the hearts are only theirs. */
fun both(c: Known): Boolean = studio(c) || c.gift != null || c.gifts.isNotEmpty()

private var sung: Pair<List<Song>, Set<String>> = emptyList<Song>() to emptySet()
/** Someone who sings in more than one of our songs, or whom everybody knows. */
fun singer(name: String): Boolean {
    if (star(name)) return true
    val l = Cloud.now.shared
    if (sung.first !== l) sung = l to l.flatMap { s -> singers(s.artist).map(::plain).distinct() }.groupingBy { it }.eachCount().filterValues { it > 1 }.keys
    return plain(name) in sung.second
}

/** Songs somebody asked for that aren't here yet, the newest first; and the ones that came meanwhile. [near]: the ones this phone has, by the note. */
class Wanted(val open: List<Note>, val here: List<Pair<Note, Song>>, val near: Map<String, Song> = emptyMap())
fun wanted(c: Known): Wanted {
    val all = c.notes.filter { it.kind == "ask" && !it.seen }
    if (all.isEmpty()) return Wanted(emptyList(), emptyList())
    // ("Singer - Song", "Song - Singer" or only the song.)
    fun of(n: Note, find: (Want) -> Song?): Song? { val p = n.text.split(Regex("\\s+(?:-|\u2013|by)\\s+"), 2).map { it.trim() }; return if (p.size < 2) find(Want(n.text, "")) else find(Want(p[0], p[1])) ?: find(Want(p[1], p[0])) }
    val find = finder(c.shared)
    val got = all.associateWith { of(it, find) }
    val open = all.filter { got[it] == null }
    val own = c.songs.filter { it.here.isNotEmpty() }
    val near = if (open.isEmpty() || own.isEmpty() || !studio(c)) emptyMap() else finder(own).let { f -> open.mapNotNull { n -> of(n, f)?.let { n.id to it } }.toMap() }
    return Wanted(open, all.mapNotNull { n -> got[n]?.let { n to it } }, near)
}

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
    /** On Wi-Fi (or another network that isn't paid by the MB). */
    val free = MutableStateFlow(false)
    val files = BuildConfig.FILES.trimEnd('/')

    private lateinit var auth: FirebaseAuth
    internal lateinit var db: FirebaseFirestore
    /** Sorting thousands of songs isn't for the screen's thread. */
    internal val side = Executors.newSingleThreadExecutor()

    val uid get() = auth.currentUser?.uid

    fun start(c: Context) {
        val net = c.getSystemService(ConnectivityManager::class.java)
        val has = HashSet<Network>()
        online.value = net.activeNetwork != null
        fun paid() { free.value = runCatching { !net.isActiveNetworkMetered }.getOrDefault(false) && net.activeNetwork != null }
        paid()
        looks = { online.value = net.activeNetwork != null || synchronized(has) { has.isNotEmpty() }; paid() }
        runCatching {
            net.registerNetworkCallback(android.net.NetworkRequest.Builder().addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).build(), object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(n: Network) { synchronized(has) { has += n }; online.value = true; paid() }
                override fun onLost(n: Network) { online.value = synchronized(has) { has -= n; has.isNotEmpty() }; paid() }
                override fun onCapabilitiesChanged(n: Network, c: NetworkCapabilities) = paid()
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

    /** The last one wasn't taken: the next one is a new one. */
    @Volatile var stale = false
    /** For the file server. Waits: not for the screen's thread. */
    fun token(): String { val new = stale; return Tasks.await(auth.currentUser!!.getIdToken(new), 20, TimeUnit.SECONDS).token!!.also { if (new) stale = false } }
    private var looks: () -> Unit = {}
    /** Is there really no internet? (Something just failed, so it's asked again.) */
    fun look() = looks()

    private fun doc(c: String, id: String) = db.collection(c).document(id)
    fun newId() = db.collection("songs").document().id
    /** Writes are saved on the phone at once; only a refusal is worth telling. */
    internal fun send(t: Task<*>) {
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
            "ERROR_ACCOUNT_EXISTS_WITH_DIFFERENT_CREDENTIAL" -> "That email already has an account with a password. Sign in with that."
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
    /**
     * "Continue with Google": the sign-in happens in the browser, on our file server's page. It
     * comes back through a link, locked with a key only this app knows.
     */
    val google get() = files.isNotEmpty()
    val myName get() = if (ready) auth.currentUser?.displayName.orEmpty() else ""
    fun googlePage(): String {
        val key = b64(ByteArray(32).also { java.security.SecureRandom().nextBytes(it) })
        Prefs.put("google", key)
        return "$files/sign-in#k=${BuildConfig.APIKEY}&p=${BuildConfig.PROJECTID}&s=$key&to=app"
    }
    suspend fun googleBack(box: String) {
        val key = Prefs.get("google") ?: return
        val id = runCatching { unlock(box, key) }.getOrNull() ?: return say("Google sign-in didn't finish. Try again.")
        Prefs.put("google", null)
        try { auth.signInWithCredential(GoogleAuthProvider.getCredential(id, null)).await() } catch (e: Exception) { say(why(e)) }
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
        came = false
        side.execute { given = null; made = emptyMap(); all = emptyList(); Chat.follow(null) }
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
            _state.update { it.copy(phase = Phase.In, me = memberOf(d), email = user.email.orEmpty(), told = member && it.told) }
            if (!member) { member = true; com.nortch.music.main.post { if (uid == me) { everything(me); if (now.me?.user.isNullOrEmpty()) work.launch { firstName(now.me?.name.orEmpty()) } } } }
        }
    }

    private fun everything(me: String) {
        stops += db.collection("members").addSnapshotListener(side) { s, _ -> if (s != null) { all = s.documents.map(::memberOf); theirs(now.told); arrived() } }
        stops += db.collection("songs").addSnapshotListener(side) { s, _ ->
            if (s == null) return@addSnapshotListener
            val old = now.song
            shelves = s.documents.associate { it.id to (it.get("s") as? Map<*, *>).orEmpty() }
            there = s.documents.flatMap { d ->
                val by = d.s("by")
                (d.get("s") as? Map<*, *>).orEmpty().mapNotNull { (k, v) -> val id = k.toString(); val raw = v.toString(); old[id]?.takeIf { it.raw == raw && it.by == by } ?: runCatching { songOf(id, raw, by, d.id) }.getOrNull() }
            }.sortedWith(NEWEST)
            came = true
            mix(now.loaded || !s.metadata.isFromCache || there.isNotEmpty() || !online.value)
            Phone.met(there)
            grant()
        }
        var mine = emptyList<Playlist>()
        var ours = emptyList<Playlist>()
        fun lists() = _state.update { it.copy(lists = (mine + ours).distinctBy { l -> l.id }.sortedByDescending { l -> l.at }) }
        stops += db.collection("lists").whereEqualTo("owner", me).addSnapshotListener(side) { s, _ -> if (s != null) { mine = s.documents.map(::listOf); lists(); grant() } }
        stops += db.collection("lists").whereEqualTo("together", true).addSnapshotListener(side) { s, _ -> if (s != null) { ours = s.documents.map(::listOf); lists() } }
        stops += doc("likes", me).addSnapshotListener(side) { d, _ -> _state.update { it.copy(liked = longs(d?.get("songs"))) } }
        stops += doc("mine", me).addSnapshotListener(side) { d, _ -> _state.update { it.copy(mine = nowOf(d?.get("now"))) } }
        // (What they say in the chat is among them, and is asked for by itself: see [Chat].)
        side.execute { Chat.follow(me) }
        var got = emptyList<Note>()
        var sent = emptyList<Note>()
        fun notes() = _state.update { it.copy(notes = (got + sent).sortedByDescending { n -> n.at }) }
        fun noteOf(d: DocumentSnapshot) = Note(d.id, d.s("from"), d.s("to"), d.s("song"), d.s("text"), d.n("at"), d.n("seen") > 0, d.s("kind"))
        stops += db.collection("notes").whereEqualTo("to", me).orderBy(com.google.firebase.firestore.FieldPath.documentId()).endBefore("~").addSnapshotListener(side) { s, _ -> if (s != null) { got = s.documents.map(::noteOf); notes() } }
        stops += db.collection("notes").whereEqualTo("from", me).orderBy(com.google.firebase.firestore.FieldPath.documentId()).endBefore("~").addSnapshotListener(side) { s, _ -> if (s != null) { sent = s.documents.map(::noteOf); notes() } }
        stops += doc("gifts", me).addSnapshotListener(side) { d, _ -> if (d != null) { given = if (d.exists()) giftOf(d) else null; theirs(true) } }
        stops += db.collection("gifts").whereEqualTo("from", me).addSnapshotListener(side) { s, _ -> if (s != null) { made = s.documents.associate { d -> d.id to giftOf(d) }; theirs(now.told); arrived() } }
        var a = emptyList<Play>()
        var b = emptyList<Play>()
        fun plays() = _state.update { it.copy(plays = (a + b).sortedByDescending { p -> p.at }) }
        val t = System.currentTimeMillis()
        stops += doc("plays", page(t)).addSnapshotListener(side) { d, _ -> a = playsIn(d); plays() }
        stops += doc("plays", page(t, 1)).addSnapshotListener(side) { d, _ -> b = playsIn(d); plays() }
    }

    /** What was made for me, and what I made. (Only on [side].) */
    private var given: Gift? = null
    private var made = emptyMap<String, Gift>()
    private var all = emptyList<Member>()
    private fun theirs(told: Boolean) {
        // (Until it's known, they're called what they were called the last time.)
        val last = Prefs.get("called").orEmpty().split("\t", limit = 2)
        val t = theirs(all, uid, given ?: if (!told && last.size == 2 && last[0] != uid) Gift(from = last[0], call = last[1]) else null, made)
        _state.update { it.copy(members = t.members, gift = t.gift.takeIf { given != null }, gifts = t.gifts, told = told) }
        if (told) (t.gift?.let { "${it.from}\t${it.call?.ifBlank { null } ?: PET}" } ?: "").let { if (it != Prefs.get("called").orEmpty()) Prefs.put("called", it) }
    }

    // (Both only on [side].)
    private var there = emptyList<Song>()
    private var near = Near.NONE
    @Volatile private var came = false
    /** The songs on this phone join the cloud's. (Not before those are here: the last song couldn't be found again.) */
    fun near(f: () -> Near) = side.execute { near = f(); if (came && now.phase == Phase.In) mix(now.loaded) }
    private fun mix(loaded: Boolean) { val m = mingle(there, near); _state.update { it.copy(songs = m.all, song = m.song, shared = there, loaded = loaded, copies = m.copies) } }

    private fun longs(m: Any?) = (m as? Map<*, *>)?.entries?.associate { it.key.toString() to ((it.value as? Number)?.toLong() ?: 0) }.orEmpty()
    private fun playsIn(d: DocumentSnapshot?) = (d?.get("p") as? List<*>)?.mapNotNull { openPlay(it.toString()) }.orEmpty()
    private fun DocumentSnapshot.n(k: String) = (get(k) as? Number)?.toLong() ?: 0
    private fun DocumentSnapshot.s(k: String) = get(k) as? String ?: ""
    private fun nowOf(m: Any?): Now? = (m as? Map<*, *>)?.let { Now(it["song"].toString(), (it["ms"] as? Number)?.toLong() ?: 0, it["on"] == true, it["device"].toString(), (it["at"] as? Number)?.toLong() ?: 0, it["mood"] as? String ?: "none", (it["speed"] as? Number)?.toFloat() ?: 1f) }
    private fun num(m: Map<*, *>, k: String) = (m[k] as? Number)?.toLong() ?: 0
    private fun text(m: Map<*, *>, k: String) = m[k] as? String ?: ""
    private fun memberOf(d: DocumentSnapshot) = Member(d.id, d.s("name"), d.n("hue").toInt(), nowOf(d.get("now")), d.s("user"), d.get("quiet") == true, d.get("time") == true, d.s("with"), d.n("best"), (d.get("say") as? Map<*, *>)?.let { Said(text(it, "x"), num(it, "at")) }, (d.get("ask") as? Map<*, *>)?.let { Asks(text(it, "to"), text(it, "song"), num(it, "at")) })
    private fun giftOf(d: DocumentSnapshot): Gift {
        fun pairs(k: String, a: String, b: String) = (d.get(k) as? List<*>)?.mapNotNull { m -> (m as? Map<*, *>)?.let { (it[a] as? String).orEmpty() to (it[b] as? String).orEmpty() } }.orEmpty()
        return Gift(d.s("from"), d.s("nick"), (d.get("hellos") as? List<*>)?.map { it.toString() }.orEmpty(), d.s("color"), d.s("letter"), pairs("days", "d", "t"), pairs("ours", "s", "n"), d.s("name"), d.n("opened"), d.s("since"), (d.get("opens") as? List<*>)?.mapNotNull { m -> (m as? Map<*, *>)?.let { Later(text(it, "id"), text(it, "w"), text(it, "t"), text(it, "d"), text(it, "s")) } }.orEmpty(), d.s("look"), (d.get("jar") as? List<*>)?.map { it.toString() }, d.get("call") as? String)
    }
    private fun listOf(d: DocumentSnapshot): Playlist {
        fun all(k: String) = (d.get(k) as? List<*>)?.map { it.toString() }.orEmpty()
        return Playlist(d.id, d.s("owner"), d.s("name"), d.get("together") == true, all("songs"), d.n("at"), all("want"), (d.get("rule") as? Map<*, *>)?.let(Rule::of), d.s("cover").ifEmpty { null }, d.s("from"), longs(d.get("secs")))
    }

    /* ---------------- the songs: many to a document (a "shelf"), each packed small ---------------- */

    private const val ROOM = 200 // songs a shelf
    @Volatile private var shelves = emptyMap<String, Map<*, *>>()
    private val fresh = LinkedHashMap<String, String>()
    private val put = Runnable { putAway() }

    private fun songOf(id: String, raw: String, by: String, shelf: String): Song = JSONObject(raw).run {
        // (Songs that were added with their site's name still in it.)
        val (title, artist) = properly(optString("t"), optString("a"))
        Song(
            id, title.ifEmpty { "Song" }, artist, cleanTag(optString("l")), optInt("k"), optInt("y"), optString("g"), optLong("m"), "$by/${optString("f")}", optLong("b"),
            optString("c").ifEmpty { null }, runCatching { android.graphics.Color.parseColor(optString("o")) }.getOrElse { com.nortch.music.Lettered.shade(title) }, optString("h"), by, optLong("d"), optDouble("v", 0.0).toFloat(), shelf, raw, late = optInt("w"),
        )
    }
    /** Added a few at a time, so everyone's app isn't told about every single song. [s]: with the short names of songOf. */
    fun addSong(id: String, s: Map<String, Any?>) {
        val o = JSONObject()
        (s + ("d" to System.currentTimeMillis())).forEach { (k, v) -> if (v != null && v != "" && v != 0L) o.put(k, v) }
        val n = synchronized(fresh) { fresh[id] = o.toString(); fresh.size }
        com.nortch.music.main.removeCallbacks(put)
        if (n >= 12) putAway() else com.nortch.music.main.postDelayed(put, 4000)
    }
    fun putAway(): Unit = synchronized(fresh) {
        val me = uid ?: return
        var n = 0
        while (fresh.isNotEmpty()) {
            val id = "${me}_${n++}"
            val here = shelves[id].orEmpty()
            val part = fresh.entries.take((ROOM - here.size).coerceAtLeast(0)).associate { it.key to it.value }
            if (part.isEmpty()) continue
            part.keys.forEach { fresh.remove(it) }
            shelves = shelves + (id to here + part)
            send(doc("songs", id).set(mapOf("by" to me, "s" to part), SetOptions.merge()))
        }
    }
    private fun change(s: Song, vararg part: Pair<String, Any>) = send(doc("songs", s.shelf).update(FieldPath.of("s", s.id), JSONObject(s.raw).apply { part.forEach { (k, v) -> put(k, v) } }.toString()))
    /** The short names of songOf: t(itle), a(rtist), l (album), g(enre), y(ear), c(over), o (its color). */
    fun editSong(s: Song, vararg part: Pair<String, Any>) = change(s, *part)
    fun editCover(s: Song, cover: String, color: String) = change(s, "c" to cover, "o" to color)
    fun removeSong(s: Song) {
        send(doc("songs", s.shelf).update(FieldPath.of("s", s.id), FieldValue.delete()))
        work.launch(Dispatchers.IO) { runCatching { Files.ask("DELETE", s.file) } }
    }

    /** In my lists, the ones we share and my likes, [to] takes the place of [from] (the same song, twice). */
    fun swap(from: String, to: String) {
        now.lists.filter { from in it.songs && (it.owner == uid || it.together) }.forEach { l -> change(l.id, "songs" to l.songs.map { if (it == from) to else it }.distinct()) }
        if (from in now.liked && to !in now.liked) like(to, true)
    }

    /* ---------------- changes ---------------- */

    fun like(song: String, on: Boolean) {
        val t = System.currentTimeMillis()
        _state.update { it.copy(liked = if (on) it.liked + (song to t) else it.liked - song) }
        send(doc("likes", uid ?: return).set(mapOf("songs" to mapOf(song to if (on) t else FieldValue.delete())), SetOptions.merge()))
    }
    fun newList(name: String, songs: List<String> = emptyList(), together: Boolean = false, want: List<String> = emptyList(), more: Map<String, Any?> = emptyMap()): String {
        val id = newId()
        send(doc("lists", id).set(mapOf("owner" to uid, "name" to name.trim().take(120).ifEmpty { "New playlist" }, "about" to "", "together" to together, "songs" to songs, "want" to want.take(1500), "at" to System.currentTimeMillis()) + more))
        return id
    }
    /** A playlist from somewhere else: what's here of it, and what's still missing. [id]: it came before, and gets what's new. */
    fun bring(name: String, b: Brought, here: List<String>, want: List<Want>, id: String? = null): String {
        val more = mapOf("from" to b.from, "secs" to want.take(1500).filter { it.ms > 0 }.associate { it.packed to it.ms / 1000 })
        if (id == null) return newList(name, here, want = want.map { it.packed }, more = more)
        change(id, *(listOf("name" to name.trim().take(120).ifEmpty { b.name }, "want" to want.map { it.packed }.take(1500)) + more.toList() + if (here.isEmpty()) emptyList() else listOf("songs" to FieldValue.arrayUnion(*here.toTypedArray()))).toTypedArray())
        return id
    }
    private fun change(id: String, vararg part: Pair<String, Any?>) = send(doc("lists", id).update(mapOf(*part, "at" to System.currentTimeMillis())))
    fun editList(id: String, vararg part: Pair<String, Any?>) = change(id, *part)
    fun removeList(id: String) = send(doc("lists", id).delete())
    fun addToList(id: String, songs: List<String>) = change(id, "songs" to FieldValue.arrayUnion(*songs.toTypedArray()))
    fun takeFromList(id: String, song: String) = change(id, "songs" to FieldValue.arrayRemove(song))

    fun played(song: String, at: Long, ms: Long) {
        val p = packPlay(Play(song, at, ms, Prefs.device.value))
        send(doc("plays", page(at)).set(mapOf("by" to (uid ?: return), "p" to FieldValue.arrayUnion(p)), SetOptions.merge()))
        val t = System.currentTimeMillis()
        if (t - told > 600_000) { told = t; com.nortch.music.main.postDelayed({ work.launch { tellTaste() } }, 3000) }
    }
    fun playingNow(song: String, ms: Long, on: Boolean) {
        if (now.phase != Phase.In) return
        val n = mapOf("song" to song, "ms" to ms, "on" to on, "device" to Prefs.device.value, "at" to System.currentTimeMillis(), "mood" to Prefs.mood.value, "speed" to Prefs.speed.value.toDouble())
        if (now.me?.quiet == true) send(doc("mine", uid ?: return).set(mapOf("now" to n))) else send(doc("members", uid ?: return).update("now", n))
    }
    private var told = 0L
    /** What friends' apps need for Blend, and how long I listen a day if I show that. */
    private fun tellTaste(time: Boolean = now.me?.time == true) {
        val c = now
        val me = uid
        if (me == null || c.plays.isEmpty()) return
        // (Nobody else needs to know what only this phone has.)
        val t = tasteOf(c.plays, if (c.shared.size == c.songs.size) c.song else c.song.filterValues { it.here.isEmpty() })
        val days = if (time) lastDays(daysOf(c.plays), 30).filter { it.ms > 0 }.associate { it.day to it.ms } else null
        send(doc("taste", me).set(mapOf("ms" to t.ms, "artists" to t.artists, "songs" to t.songs, "days" to days, "at" to System.currentTimeMillis())))
    }
    suspend fun tastes(): Map<String, Taste> = db.collection("taste").get().await().documents.associate { it.id to Taste(Share(it.n("ms"), longs(it.get("artists")), longs(it.get("songs"))), longs(it.get("days"))) }
    private fun editMe(vararg part: Pair<String, Any?>) { send(doc("members", uid ?: return).update(mapOf(*part))) }
    fun with(id: String?) = editMe("with" to id)
    /** To whoever is listening with me: a face, or a few words. */
    fun sayNow(x: String) = editMe("say" to mapOf("x" to x.take(80), "at" to System.currentTimeMillis()))
    /** Puts a song in the queue of the friend I'm listening with. */
    fun askFor(to: String, song: String) = editMe("ask" to mapOf("to" to to, "song" to song, "at" to System.currentTimeMillis()))
    fun best(points: Int) = editMe("best" to points)
    fun quiet(on: Boolean) = send(doc("members", uid!!).update(if (on) mapOf("quiet" to true, "now" to null) else mapOf("quiet" to false)))
    fun showTime(on: Boolean) { send(doc("members", uid!!).update("time", on)); work.launch { tellTaste(on) } }

    private val granting = Runnable {
        work.launch {
            val c = now
            val open = c.lists.filter { it.owner == uid && it.want.isNotEmpty() }
            if (open.isEmpty() || c.shared.isEmpty()) return@launch
            val find = finder(c.shared)
            for (l in open) {
                val got = l.want.mapNotNull { w -> find(Want.open(w).copy(ms = (l.secs[w] ?: 0) * 1000))?.let { w to it } }
                if (got.isEmpty()) continue
                send(doc("lists", l.id).update(mapOf("want" to FieldValue.arrayRemove(*got.map { it.first }.toTypedArray()), "songs" to FieldValue.arrayUnion(*got.map { it.second.id }.toTypedArray()))))
                say(if (got.size == 1) "${got[0].second.title} joined ${l.name}." else "${got.size} songs joined ${l.name}.")
            }
        }
    }
    private fun grant() { com.nortch.music.main.removeCallbacks(granting); com.nortch.music.main.postDelayed(granting, 3000) }

    /* ---------------- @names ---------------- */

    fun cleanUser(s: String) = s.lowercase(Locale.ROOT).removePrefix("@").replace(Regex("[^a-z0-9_.]"), "").take(20)
    /** Takes an @name. False when someone has it. */
    suspend fun setUser(user: String): Boolean {
        val old = now.me?.user.orEmpty()
        val me = uid ?: return false
        if (user == old) return true
        if (doc("names", user).get().await().exists()) return false
        db.batch().apply { if (old.isNotEmpty()) delete(doc("names", old)) }.set(doc("names", user), mapOf("by" to me)).update(doc("members", me), "user", user).commit().await()
        return true
    }
    /** Everyone gets one from their name; it can be changed in Settings. */
    private suspend fun firstName(name: String) {
        val base = cleanUser(name.replace(" ", "")).take(16).let { if (it.length < 3) it + "music" else it }
        for (more in listOf("", "1", "2", "3", "${(1000..9999).random()}")) try { if (setUser(base + more)) return } catch (e: Exception) { android.util.Log.w("NortchMusic", e); return }
    }

    /* ---------------- who brings the songs, and asking for one ---------------- */

    /** Asks whoever brings the songs for one. It's done by itself once it's there (see [wanted]). */
    fun askSong(text: String) {
        val k = keeper(now) ?: return
        send(doc("notes", newId()).set(mapOf("from" to uid, "to" to k.id, "song" to "", "kind" to "ask", "text" to text.trim().take(200), "at" to System.currentTimeMillis(), "seen" to 0)))
        say("Asked ${k.name.substringBefore(' ')} for it.")
    }

    /* ---------------- songs sent with a few words, and something special for one person ---------------- */

    fun sendNote(to: String, song: String, text: String) = send(doc("notes", newId()).set(mapOf("from" to uid, "to" to to, "song" to song, "text" to text.trim().take(1000), "at" to System.currentTimeMillis(), "seen" to 0)))
    fun seeNote(id: String) = send(doc("notes", id).update("seen", System.currentTimeMillis()))
    fun dropNote(id: String) = send(doc("notes", id).delete())
    fun saveGift(to: String, g: Gift) {
        val m = mapOf(
            "from" to uid, "nick" to g.nick, "hellos" to g.hellos, "color" to g.color, "letter" to g.letter, "name" to g.name, "at" to System.currentTimeMillis(),
            "days" to g.days.map { mapOf("d" to it.first, "t" to it.second) }, "ours" to g.ours.map { mapOf("s" to it.first, "n" to it.second) },
            "since" to g.since, "look" to g.look, "opens" to g.opens.map { mapOf("id" to it.id, "w" to it.on, "t" to it.text, "d" to it.day, "s" to it.song) },
        )
        send(doc("gifts", to).set(m + listOfNotNull(("opened" to g.opened).takeIf { g.opened > 0 }, g.jar?.let { "jar" to it }, g.call?.let { "call" to it })))
    }
    /** Something made for an @name before they were here is theirs the moment they join. */
    private fun arrived() {
        val c = now
        c.gifts.forEach { (to, g) ->
            val m = if (to.startsWith("@")) c.members.firstOrNull { it.user == to.drop(1) && it.id != uid } else null
            if (m != null) { if (m.id !in c.gifts) { saveGift(m.id, g); say("${g.nick.ifEmpty { m.name }} is here! What you made is on its way.") }; dropGift(to) }
        }
    }
    /** A wish, for only the two of them. */
    fun sendWish(to: String, text: String) = send(doc("notes", newId()).set(mapOf("from" to uid, "to" to to, "song" to "", "kind" to "wish", "text" to text.trim().take(1000), "at" to System.currentTimeMillis(), "seen" to 0)))
    fun dropGift(to: String) = send(doc("gifts", to).delete())
    fun openedGift() = send(doc("gifts", uid!!).update("opened", System.currentTimeMillis()))
    fun rename(name: String) = send(doc("members", uid!!).update("name", name.trim().take(40)))

    /* ---------------- lyrics someone pasted ---------------- */

    fun watchLyrics(song: String, f: (String?) -> Unit): ListenerRegistration = doc("lyrics", song).addSnapshotListener { d, _ -> f(d?.getString("body")) }
    fun saveLyrics(song: String, body: String) = send(doc("lyrics", song).set(mapOf("by" to uid, "body" to body.take(60000), "at" to System.currentTimeMillis())))
    suspend fun pastedOf(song: String): String? = doc("lyrics", song).get().await().getString("body")
    /** Everyone's pasted lyrics, for finding a song by a line. */
    suspend fun pasted(): Map<String, String> = db.collection("lyrics").get().await().documents.associate { it.id to it.s("body") }
    fun dropLyrics(song: String) = send(doc("lyrics", song).delete())

    /* ---------------- Wrapped ---------------- */

    private suspend fun allPlays() = db.collection("plays").whereEqualTo("by", uid).get().await().documents
    /** Everything I ever played, newest first. */
    suspend fun playsEver(): List<Play> = allPlays().flatMap(::playsIn).sortedByDescending { it.at }
    suspend fun playsOf(year: Int): List<Play> = allPlays()
        .filter { "_$year-" in it.id || it.id.endsWith("_${year + 1}-01") || it.id.endsWith("_${year - 1}-12") }.flatMap(::playsIn)
    fun shareYear(year: Int, s: Share) = send(doc("years", "${uid}_$year").set(mapOf("by" to uid, "year" to year, "ms" to s.ms, "artists" to s.artists, "songs" to s.songs, "at" to System.currentTimeMillis())))
    suspend fun friendYears(year: Int): List<Pair<Member, Share>> = now.members.filter { it.id != uid }.mapNotNull { m ->
        val d = runCatching { doc("years", "${m.id}_$year").get().await() }.getOrNull()
        if (d == null || !d.exists()) null else m to Share(d.n("ms"), longs(d.get("artists")), longs(d.get("songs")))
    }
}
