package com.nortch.two

import android.content.Context
import androidx.compose.runtime.Immutable
import com.google.android.gms.tasks.Task
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseOptions
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.firestore.Blob
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.PersistentCacheSettings
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.Source
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

/** One of the two. [hold]: until when their finger is on their circle. */
@Immutable data class Person(val id: String, val name: String, val color: Int, val face: String = "^_^", val faceAt: Long = 0, val hold: Long = 0, val asked: String = "", val news: List<Event> = emptyList())
/** Something the other one may want to hear about: hug, face, photo, draw, note, letter, ask, wish, day. */
@Immutable data class Event(val kind: String, val at: Long, val text: String = "")
/** A photo or a drawing. [small]: a little copy that comes with the list; the big one is a document of its own. */
@Immutable class Pic(val id: String, val by: String, val drawn: Boolean, val day: String, val text: String, val at: Long, val ratio: Float, val small: ByteArray?, val love: Set<String>) {
    override fun equals(other: Any?) = other is Pic && other.id == id && other.text == text && other.day == day && other.love == love
    override fun hashCode() = id.hashCode()
}
/** A note on the wall, or a letter: closed until [open] (a day), or for when [whenever] is true. [read]: when it was opened. */
@Immutable data class Note(val id: String, val by: String, val text: String, val at: Long, val letter: Boolean = false, val open: String = "", val whenever: String = "", val read: Long = 0, val love: Boolean = false)
@Immutable data class Wish(val id: String, val by: String, val text: String, val at: Long, val done: String = "")
@Immutable data class Day(val id: String, val by: String, val name: String, val day: String, val yearly: Boolean)
@Immutable data class Ask(val day: String, val q: String, val said: Map<String, String>)

enum class Phase { Loading, Out, Alone, Waiting, In }
@Immutable data class State(
    val phase: Phase, val uid: String = "", val email: String = "", val pair: String = "", val since: String = "",
    val me: Person? = null, val them: Person? = null,
    /** Newest first. */ val pics: List<Pic> = emptyList(), val morePics: Boolean = false, val notes: List<Note> = emptyList(),
    val wishes: List<Wish> = emptyList(), val days: List<Day> = emptyList(), val asks: List<Ask> = emptyList(),
    /** What I answered today, while the other one hasn't. */ val mine: String? = null,
    val loaded: Boolean = false,
) {
    fun who(id: String) = if (id == uid) me else them
    fun name(id: String) = if (id == uid) "You" else them?.name ?: "Your person"
    val other get() = them?.name ?: "your person"
}

/**
 * Everything the two of you share (Firebase). Firestore keeps its own copy on the phone, so all of
 * it is there offline, and what's done offline is sent when there's internet again.
 */
object Us {
    private val _state = MutableStateFlow(State(Phase.Loading))
    val state: StateFlow<State> = _state
    val now get() = _state.value
    /** Hugs that arrive while the app is open. */
    val hugs = MutableStateFlow(0L)

    private lateinit var auth: FirebaseAuth
    private lateinit var db: FirebaseFirestore
    private val open = ArrayList<ListenerRegistration>()
    private var pics: ListenerRegistration? = null
    private var limit = 60

    /** [local]: a copy of the cloud on this computer, for the tests. */
    fun start(c: Context, local: Boolean = false) {
        val fire = FirebaseApp.initializeApp(c, FirebaseOptions.Builder().setApiKey(BuildConfig.APIKEY).setProjectId(BuildConfig.PROJECTID).setApplicationId(BuildConfig.APPID).build())
        auth = FirebaseAuth.getInstance(fire)
        db = FirebaseFirestore.getInstance(fire)
        if (local) { auth.useEmulator("127.0.0.1", 9099); db.useEmulator("127.0.0.1", 8090) }
        db.firestoreSettings = FirebaseFirestoreSettings.Builder(db.firestoreSettings)
            .setLocalCacheSettings(PersistentCacheSettings.newBuilder().setSizeBytes(150L * 1024 * 1024).build()).build()
        auth.addAuthStateListener { follow(it.currentUser?.uid, it.currentUser?.email.orEmpty()) }
    }
    /** For the pictures of the screens in the tests. */
    internal fun show(s: State) { _state.value = s }

    private fun pair(id: String = now.pair) = db.collection("pairs").document(id)
    private fun at(c: String, id: String = pair().collection(c).document().id): DocumentReference = pair().collection(c).document(id)
    /** Writes are on the phone at once; only a refusal is worth telling. */
    private fun send(t: Task<*>) {
        t.addOnFailureListener {
            android.util.Log.w("OnlyUs", it)
            if ((it as? FirebaseFirestoreException)?.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) say("The cloud didn't accept that change.")
        }
    }

    /* ---------------- signing in ---------------- */

    class Told(m: String) : Exception(m)
    fun why(e: Throwable): String = when {
        e is Told -> e.message!!
        e is FirebaseNetworkException -> "No internet right now."
        e is FirebaseTooManyRequestsException -> "Too many tries. Wait a few minutes, then try again."
        e is FirebaseFirestoreException && e.code == FirebaseFirestoreException.Code.UNAVAILABLE -> "No internet right now."
        e is FirebaseFirestoreException && e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED -> "The cloud said no. Are the newest rules in Firebase?"
        e is FirebaseFirestoreException && e.code == FirebaseFirestoreException.Code.NOT_FOUND -> "Firestore isn't switched on in Firebase yet."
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
    suspend fun signUp(email: String, password: String) { auth.createUserWithEmailAndPassword(email.trim(), password).await() }
    suspend fun forgot(email: String) { auth.sendPasswordResetEmail(email.trim()).await() }
    fun leave() { Prefs.put("pair", null); Prefs.put("heard", null); auth.signOut(); Pics.forget() }

    /* ---------------- becoming two ---------------- */

    /** The first of the two. Only who knows the invite code can (it's asked once). */
    suspend fun begin(name: String, color: Int, invite: String) {
        val me = auth.currentUser!!.uid
        val code = newCode()
        // (Someone who already came in with the code, here or in Nortch Music, can't and needn't again.)
        if (invite.isNotBlank()) runCatching { db.collection("joins").document(me).set(mapOf("code" to invite.trim().uppercase(java.util.Locale.ROOT))).await() }
        try { pair(code).set(mapOf("a" to me, "b" to "", "since" to "", "made" to System.currentTimeMillis())).await() }
        catch (e: FirebaseFirestoreException) { if (e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) throw Told("That invite code isn't right.") else throw e }
        settle(me, code, name, color)
    }
    /** The second one, with the first one's code. After that nobody else can ever come in. */
    suspend fun join(name: String, color: Int, typed: String) {
        val me = auth.currentUser!!.uid
        val code = readCode(typed)
        if (code.length != 10) throw Told("A code has 10 letters and numbers.")
        val d = try { pair(code).get(Source.SERVER).await() } catch (e: FirebaseFirestoreException) { if (e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) throw Told("That code is already used by two people.") else throw e }
        if (!d.exists()) throw Told("There's nobody with that code. Check it once more.")
        if (d.getString("a") != me && d.getString("b") != me) pair(code).update("b", me).await()
        settle(me, code, name, color)
    }
    private suspend fun settle(me: String, code: String, name: String, color: Int) {
        pair(code).collection("people").document(me).set(mapOf("name" to name.trim().take(30), "color" to color, "face" to "^_^", "faceAt" to System.currentTimeMillis(), "news" to emptyList<Any>())).await()
        db.collection("homes").document(me).set(mapOf("pair" to code)).await()
        enter(code)
    }

    private fun stop() { open.forEach { it.remove() }; open.clear(); pics?.remove(); pics = null; limit = 60 }
    private fun follow(uid: String?, email: String) {
        if (uid != null && uid == now.uid) return
        stop()
        if (uid == null) { _state.value = State(Phase.Out); return }
        _state.value = State(Phase.Loading, uid, email)
        val known = Prefs.get("pair")?.split(' ')?.takeIf { it.size == 2 && it[0] == uid }?.get(1)
        if (known != null) return enter(known)
        work.launch {
            var wait = 1000L
            while (now.uid == uid && now.phase == Phase.Loading) {
                val r = runCatching { db.collection("homes").document(uid).get(Source.SERVER).await() }
                val d = r.getOrNull()
                if (d != null) { val p = d.getString("pair"); main.post { if (now.uid == uid) if (p != null) enter(p) else _state.update { it.copy(phase = Phase.Alone) } }; return@launch }
                val e = r.exceptionOrNull() as? FirebaseFirestoreException
                if (e?.code == FirebaseFirestoreException.Code.PERMISSION_DENIED || e?.code == FirebaseFirestoreException.Code.NOT_FOUND) { say(why(e)); main.post { _state.update { it.copy(phase = Phase.Alone) } }; return@launch }
                kotlinx.coroutines.delay(wait); wait = minOf(wait * 2, 15_000)
            }
        }
    }

    /* ---------------- what's shared ---------------- */

    private fun enter(code: String) {
        val uid = auth.currentUser?.uid ?: return
        stop()
        Prefs.put("pair", "$uid $code")
        _state.update { State(Phase.Loading, uid, it.email.ifEmpty { auth.currentUser?.email.orEmpty() }, code) }
        open += pair(code).addSnapshotListener { d, e ->
            if (e != null) return@addSnapshotListener lost(e)
            if (d == null || !d.exists()) return@addSnapshotListener
            val two = d.getString("b").orEmpty().isNotEmpty()
            _state.update { it.copy(phase = if (two) Phase.In else Phase.Waiting, since = d.getString("since").orEmpty()) }
            Widgets.update()
        }
        fun <T> list(q: Query, open1: (DocumentSnapshot) -> T?, put: (State, List<T>) -> State) {
            open += q.addSnapshotListener { s, e -> if (e != null) lost(e) else if (s != null) { val l = s.documents.mapNotNull { runCatching { open1(it) }.getOrNull() }; _state.update { put(it, l) } } }
        }
        list(pair(code).collection("people"), ::person) { s, l ->
            val them = l.firstOrNull { it.id != uid }
            heard(s.them, them)
            l.forEach { Prefs.put(if (it.id == uid) "c1" else "c2", "${it.color}") }
            s.copy(me = l.firstOrNull { it.id == uid }, them = them, loaded = true)
        }
        list(pair(code).collection("notes").orderBy("at", Query.Direction.DESCENDING).limit(200), ::note) { s, l -> s.copy(notes = l) }
        list(pair(code).collection("wishes").orderBy("at", Query.Direction.DESCENDING).limit(300), ::wish) { s, l -> s.copy(wishes = l) }
        list(pair(code).collection("days").limit(100), ::day) { s, l -> s.copy(days = l) }
        list(pair(code).collection("asks").orderBy("day", Query.Direction.DESCENDING).limit(60), ::ask) { s, l -> s.copy(asks = l) }
        listPics(code)
        answered()
    }
    private fun lost(e: Exception) {
        android.util.Log.w("OnlyUs", e)
        if ((e as? FirebaseFirestoreException)?.code == FirebaseFirestoreException.Code.PERMISSION_DENIED && auth.currentUser != null) say(why(e))
    }
    private fun listPics(code: String) {
        pics?.remove()
        pics = pair(code).collection("pics").orderBy("key", Query.Direction.DESCENDING).limit(limit.toLong()).addSnapshotListener { s, e ->
            if (e != null) return@addSnapshotListener lost(e)
            val l = s?.documents?.mapNotNull { runCatching { pic(it) }.getOrNull() } ?: return@addSnapshotListener
            _state.update { it.copy(pics = l, morePics = l.size >= limit) }
            Widgets.update()
        }
    }
    fun morePics() { if (now.morePics && now.pics.size >= limit) { limit += 60; listPics(now.pair) } }

    private fun DocumentSnapshot.n(k: String) = getLong(k) ?: 0
    private fun DocumentSnapshot.s(k: String) = getString(k).orEmpty()
    private fun person(d: DocumentSnapshot) = Person(d.id, d.s("name").ifEmpty { "?" }, d.n("color").toInt(), d.s("face").ifEmpty { "^_^" }, d.n("faceAt"), d.n("hold"), d.s("asked"), events(d))
    fun events(d: DocumentSnapshot) = (d.get("news") as? List<*>).orEmpty().mapNotNull { x -> (x as? Map<*, *>)?.let { Event(it["k"] as? String ?: return@let null, (it["at"] as? Number)?.toLong() ?: 0, it["x"] as? String ?: "") } }
    private fun pic(d: DocumentSnapshot) = Pic(d.id, d.s("by"), d.s("k") == "draw", d.s("day"), d.s("x"), d.n("at"), (d.getDouble("r") ?: 1.0).toFloat().coerceIn(0.4f, 2.5f), d.getBlob("b")?.toBytes(), (d.get("love") as? List<*>).orEmpty().filterIsInstance<String>().toSet())
    private fun note(d: DocumentSnapshot) = Note(d.id, d.s("by"), d.s("x"), d.n("at"), d.getBoolean("letter") == true, d.s("open"), d.s("when"), d.n("read"), d.getBoolean("love") == true)
    private fun wish(d: DocumentSnapshot) = Wish(d.id, d.s("by"), d.s("x"), d.n("at"), d.s("done"))
    private fun day(d: DocumentSnapshot) = Day(d.id, d.s("by"), d.s("name"), d.s("day"), d.getBoolean("yearly") == true)
    @Suppress("UNCHECKED_CAST") private fun ask(d: DocumentSnapshot) = Ask(d.id, d.s("q"), (d.get("said") as? Map<String, String>).orEmpty())

    /* ---------------- you ---------------- */

    private fun me() = pair().collection("people").document(now.uid)
    /** Changes something of mine, and tells the other phone if there's something to tell. */
    private fun mine(vararg p: Pair<String, Any>, event: Event? = null) {
        if (now.uid.isEmpty() || now.pair.isEmpty()) return
        val m = p.toMap(HashMap())
        if (event != null) {
            val old = now.me?.news.orEmpty()
            // (A face changed three times in a row is one thing to tell.)
            val keep = if (event.kind == "face") old.filter { it.kind != "face" } else old
            val all = (keep + event).takeLast(12)
            m["news"] = all.map { mapOf("k" to it.kind, "at" to it.at, "x" to it.text) }
            _state.update { s -> s.copy(me = s.me?.copy(news = all)) }
        }
        send(me().update(m))
    }
    private fun tell(kind: String, text: String = "") = mine(event = Event(kind, System.currentTimeMillis(), text.take(120)))
    fun rename(name: String, color: Int) = mine("name" to name.trim().take(30), "color" to color)
    fun face(f: String) { val t = System.currentTimeMillis(); mine("face" to f, "faceAt" to t, event = Event("face", t, f)) }
    fun since(day: String) = send(pair().update("since", day))
    /** The finger is on the circle (it's told again every few seconds), or let go. */
    fun hold(on: Boolean) = mine("hold" to if (on) System.currentTimeMillis() else 0L)
    fun hug() = tell("hug")

    /** The other one's news, while the app is open. */
    private fun heard(old: Person?, new: Person?) {
        val last = new?.news?.maxOfOrNull { it.at } ?: return
        if (old != null && new.news.any { it.kind == "hug" && it.at > (old.news.maxOfOrNull { e -> e.at } ?: 0) }) hugs.value = last
        if (News.watching) News.seen(new.id, last)
    }

    /* ---------------- pictures ---------------- */

    /** (One field to sort by: two would need an index made by hand in Firebase.) */
    private fun key(day: String, at: Long) = day + " " + at.toString().padStart(15, '0')
    fun addPic(p: Pics.Ready, text: String, day: String, drawn: Boolean) {
        val d = at("pics")
        Pics.keep(d.id, p.big)
        send(at("full", d.id).set(mapOf("by" to now.uid, "b" to Blob.fromBytes(p.big))))
        val t = System.currentTimeMillis()
        send(d.set(mapOf("by" to now.uid, "k" to if (drawn) "draw" else "photo", "day" to day, "md" to day.drop(5), "key" to key(day, t), "x" to text.trim().take(500), "at" to t, "r" to p.ratio, "b" to Blob.fromBytes(p.small))))
    }
    /** (Once for ten photos, not ten times.) */
    fun toldPics(n: Int, drawn: Boolean, text: String) = tell(if (drawn) "draw" else "photo", if (n > 1) "$n" else text)
    fun editPic(p: Pic, text: String, day: String) = send(at("pics", p.id).update(mapOf("x" to text.trim().take(500), "day" to day, "md" to day.drop(5), "key" to key(day, p.at))))
    fun lovePic(p: Pic) = send(at("pics", p.id).update("love", if (now.uid in p.love) FieldValue.arrayRemove(now.uid) else FieldValue.arrayUnion(now.uid)))
    fun dropPic(p: Pic) { send(at("pics", p.id).delete()); send(at("full", p.id).delete()); Pics.drop(p.id) }
    suspend fun big(id: String): ByteArray? = runCatching { at("full", id).get().await().getBlob("b")?.toBytes() }.getOrNull()

    /* ---------------- notes and letters ---------------- */

    fun addNote(text: String) { send(at("notes").set(mapOf("by" to now.uid, "x" to text.trim().take(2000), "at" to System.currentTimeMillis()))); tell("note", text.trim()) }
    fun addLetter(text: String, open: String, whenever: String) {
        send(at("notes").set(mapOf("by" to now.uid, "x" to text.trim().take(8000), "at" to System.currentTimeMillis(), "letter" to true, "open" to open, "when" to whenever.trim().take(60))))
        tell("letter", whenever.trim())
    }
    fun read(n: Note) { if (n.by != now.uid && n.read == 0L) send(at("notes", n.id).update("read", System.currentTimeMillis())) }
    fun love(n: Note) { if (n.by != now.uid) send(at("notes", n.id).update("love", !n.love)) }
    fun drop(n: Note) = send(at("notes", n.id).delete())

    /* ---------------- plans ---------------- */

    fun addWish(text: String) { send(at("wishes").set(mapOf("by" to now.uid, "x" to text.trim().take(200), "at" to System.currentTimeMillis(), "done" to ""))); tell("wish", text.trim()) }
    fun done(w: Wish, on: Boolean) = send(at("wishes", w.id).update("done", if (on) today() else ""))
    fun drop(w: Wish) = send(at("wishes", w.id).delete())
    fun putDay(id: String?, name: String, day: String, yearly: Boolean) { val m = mapOf("by" to now.uid, "name" to name.trim().take(60), "day" to day, "yearly" to yearly); send(if (id == null) at("days").set(m) else at("days", id).update(m - "by")); if (id == null) tell("day", name.trim()) }
    fun drop(d: Day) = send(at("days", d.id).delete())

    /* ---------------- the question of the day ---------------- */

    /** Nobody can read the other's answer before giving their own: the cloud's rules see to that. */
    fun answer(q: String, text: String) {
        val day = today()
        val t = text.trim().take(1000)
        _state.update { it.copy(mine = t) }
        Prefs.put("mine", "$day $t")
        send(at("sealed", "${day}_${now.uid}").set(mapOf("by" to now.uid, "q" to q, "x" to t)))
        mine("asked" to day, event = Event("ask", System.currentTimeMillis()))
        both()
    }
    private var waiting: Job? = null
    private fun answered() {
        fresh()
        waiting?.cancel()
        waiting = work.launch { state.collect { s -> if (s.them?.asked == today() && s.me?.asked == today() && s.asks.none { it.day == today() }) both() } }
    }
    /** It may be another day than when the app was last open. */
    fun fresh() { val p = Prefs.get("mine"); _state.update { it.copy(mine = p?.takeIf { x -> x.startsWith(today()) }?.drop(11)) } }
    private var looking = ""
    /** Both are in: they open. (My own answer may still be on its way up, so it's tried a few times.) */
    private fun both() {
        val s = now
        val day = today()
        val them = s.them ?: return
        if (them.asked != day || looking == day) return
        looking = day
        work.launch {
            for (i in 0..5) {
                val ok = runCatching {
                    if (at("asks", day).get(Source.SERVER).await().exists()) return@runCatching true
                    val my = at("sealed", "${day}_${s.uid}").get(Source.SERVER).await()
                    val other = at("sealed", "${day}_${them.id}").get(Source.SERVER).await()
                    val q = my.getString("q") ?: return@runCatching false
                    at("asks", day).set(mapOf("day" to day, "q" to q, "said" to mapOf(s.uid to my.getString("x").orEmpty(), them.id to other.getString("x").orEmpty()))).await()
                    true
                }.getOrDefault(false)
                if (ok) break
                kotlinx.coroutines.delay(2000L * (i + 1))
            }
            looking = ""
        }
    }

    /** For the check in the background: the other one's page, fresh from the cloud. */
    suspend fun peek(): DocumentSnapshot? {
        val (uid, code) = Prefs.get("pair")?.split(' ')?.takeIf { it.size == 2 } ?: return null
        if (auth.currentUser?.uid != uid) return null
        return pair(code).collection("people").get(Source.SERVER).await().documents.firstOrNull { it.id != uid }
    }
    suspend fun lastPic(): Pic? {
        val (_, code) = Prefs.get("pair")?.split(' ')?.takeIf { it.size == 2 } ?: return null
        return pair(code).collection("pics").orderBy("at", Query.Direction.DESCENDING).limit(1).get().await().documents.firstOrNull()?.let(::pic)
    }
    suspend fun sinceNow(): String? { val (_, code) = Prefs.get("pair")?.split(' ')?.takeIf { it.size == 2 } ?: return null; return pair(code).get().await().getString("since") }
    /** Photos of this date in other years. */
    suspend fun thisDay(): List<Pic> = runCatching { pair().collection("pics").whereEqualTo("md", today().drop(5)).limit(40).get().await().documents.map(::pic).filter { it.day.take(4) != today().take(4) } }.getOrDefault(emptyList())
}
