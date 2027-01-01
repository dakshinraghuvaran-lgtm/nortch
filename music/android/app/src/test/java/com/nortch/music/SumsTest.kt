package com.nortch.music

import com.nortch.music.cloud.Song
import com.nortch.music.words.*
import java.io.File
import java.util.SimpleTimeZone
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The same example as the Windows app (music/cloud/wrapped-check.json), and the small helpers. */
class SumsTest {
    private fun longs(o: JSONObject) = o.keys().asSequence().associateWith { o.getLong(it) }

    @Test fun wrapped() {
        val c = JSONObject(File("../../cloud/wrapped-check.json").readText())
        val songs = c.getJSONObject("songs").let { o -> o.keys().asSequence().associateWith { k -> o.getJSONObject(k).run { About(getString("artist"), getString("album"), getLong("ms"), optString("genre"), optInt("year")) } } }
        val plays = c.getJSONArray("plays").let { a -> List(a.length()) { openPlay(a.getString(it))!! } }
        val y = yearOf(plays, c.getInt("year"), SimpleTimeZone(c.getInt("offset"), "x")) { songs[it] }
        val e = c.getJSONObject("expect")
        assertEquals(e.getLong("ms"), y.ms)
        assertEquals(e.getInt("plays"), y.plays)
        assertEquals(e.getInt("songs"), y.songs)
        assertEquals(e.getInt("artists"), y.artists)
        assertEquals(e.getInt("days"), y.days)
        assertEquals(e.getJSONObject("bigDay").run { getLong("day") to getLong("ms") }, y.bigDay)
        assertEquals(e.getJSONObject("streak").run { getInt("days") to getLong("to") }, y.streak)
        fun tops(a: JSONArray) = List(a.length()) { a.getJSONArray(it).run { Triple(getString(0), getInt(1), getLong(2)) } }
        assertEquals(tops(e.getJSONArray("topSongs")), y.topSongs.map { Triple(it.key, it.plays, it.ms) })
        assertEquals(tops(e.getJSONArray("topArtists")), y.topArtists.map { Triple(it.key, it.plays, it.ms) })
        assertEquals(e.getJSONArray("genres").let { a -> List(a.length()) { a.getJSONArray(it).run { getString(0) to getLong(1) } } }, y.genres)
        assertEquals(e.getInt("age"), y.age)
        assertEquals(e.getJSONArray("chapters").let { a -> List(a.length()) { if (a.isNull(it)) null else a.getString(it) } }, y.chapters)
        val f = c.getJSONObject("friend").run { Share(getLong("ms"), longs(getJSONObject("artists")), longs(getJSONObject("songs"))) }
        assertEquals(c.getJSONObject("compare").run { getInt("match") to getString("song") }, compare(y.share, f))
        assertEquals(c.getString("mood"), mood(y.hours))
    }
    @Test fun names() {
        assertEquals("Hukum" to "Anirudh", fromFileName("03 - Anirudh - Hukum (Official Audio) [320kbps].mp3"))
        assertEquals("Leo", cleanTag("Leo - MassTamilan.dev"))
        assertEquals("1:02:03", clock(3_723_000))
        assertEquals("மழை", plain("மழை!"))
        assertEquals("beyonce", plain("Beyoncé"))
        // The same names as the Windows app.
        val c = JSONObject(File("../../cloud/name-check.json").readText())
        fun rows(k: String) = c.getJSONArray(k).let { a -> List(a.length()) { a.getJSONArray(it).run { List(length(), ::getString) } } }
        rows("files").forEach { (name, title, singer) -> assertEquals(name, title to singer, fromFileName(name)) }
        rows("titles").forEach { (t, want) -> assertEquals(t, want, cleanTitle(t)) }
        rows("tags").forEach { (t, want) -> assertEquals(t, want, cleanTag(t)) }
        assertEquals("Perfect" to "Ed Sheeran", properly("Ed Sheeran - Perfect", ""))
        assertEquals("Hukum - Thalaivar Alappara" to "Anirudh Ravichander", properly("Hukum - Thalaivar Alappara", "Anirudh Ravichander"))
        assertTrue(nameless("Track 01") && nameless("AUD-20240101-WA0003") && !nameless("Hukum"))
    }

    /** What most say about a song's lyrics is taken: words, and when they're sung. (Made-up words.) */
    @Test fun crowd() {
        val rows = List(24) { i -> "${listOf("silver river", "morning garden", "paper lantern", "golden window", "summer thunder", "velvet mountain")[i % 6]} ${listOf("keeps calling", "turns around", "follows me", "will wait")[i / 6]} ${listOf("tonight", "softly", "again")[i % 3]}" }
        fun hit(id: String, by: Long, dur: Double = 200.0, from: List<String> = rows, off: (Int) -> Long = { 0 }) = com.nortch.app.lyrics.Hit(id, "Paper Lantern", "The Made Up", "", dur, from.mapIndexed { i, t -> com.nortch.app.lyrics.LLine(10_000L + i * 7000 + by + off(i), t) })
        val song = com.nortch.app.lyrics.LyricFind.songOf("Paper Lantern", "The Made Up", "", 200.0)
        fun starts(h: com.nortch.app.lyrics.Hit) = h.lines.map { it.t }
        val want = List(24) { 10_000L + it * 7000 }
        // One upload is 17 seconds off, and fits the length best: the others win.
        val bad = hit("LRCLIB:1", 17_000)
        val a = com.nortch.app.lyrics.Crowd.weigh(song, listOf(bad, hit("LRCLIB:2", 40, 201.0), hit("YouTube Music:3", 0, 201.0), hit("NetEase:4", -60, 201.0)))
        assertTrue(a[0].id != "LRCLIB:1" && a[0].sure > 0.6)
        starts(a[0]).zip(want).forEach { (x, y) -> assertTrue("$x $y", Math.abs(x - y) <= 60) }
        // (The bad one has the right words: it takes the time of the best.)
        starts(a.first { it.id == "LRCLIB:1" }).zip(want).forEach { (x, y) -> assertTrue("$x $y", Math.abs(x - y) <= 100) }
        // A single line that's out of time is put right.
        val b = com.nortch.app.lyrics.Crowd.weigh(song, listOf(hit("LRCLIB:2", 0) { if (it == 9) 1800 else 0 }, hit("YouTube Music:3", 30, 201.0), hit("NetEase:4", -30, 201.0), hit("KuGou:5", 180, 201.0)))
        assertTrue(Math.abs(b.first { it.id == "LRCLIB:2" }.lines[9].t - want[9]) <= 100)
        // Only words, in Tamil letters: each line gets the time of the one that sounds the same.
        val tamil = listOf("மழை வருது மழை வருது", "குடை கொண்டு வா", "மானே உன் மாராப்பிலே", "வெயில் வருது வெயில் வருது", "நிழல் கொண்டு வா", "மன்னா உன் பேரன்பிலே")
        val latin = tamil.map { com.nortch.app.lyrics.Translit.toLatin(it) }
        val c = com.nortch.app.lyrics.Crowd.weigh(song, listOf(hit("LRCLIB:6", 0, from = latin), hit("NetEase:7", 20, from = latin), com.nortch.app.lyrics.Hit("JioSaavn:8", "Paper Lantern", "The Made Up", "", 200.0, emptyList(), tamil.joinToString("\n"))))
        val t = c.first { it.id == "JioSaavn:8" }
        assertEquals(tamil, t.lines.map { it.text })
        starts(t).zip(want).forEach { (x, y) -> assertTrue("$x $y", Math.abs(x - y) <= 60) }
        // Nobody to compare with: as it is.
        assertEquals(listOf("LRCLIB:1"), com.nortch.app.lyrics.Crowd.weigh(song, listOf(bad)).map { it.id })
    }
    @Test fun lyrics() {
        assertEquals(listOf(1000L, 2500L), openLyrics("[00:01.00] one\n[00:02.50] two").map { it.t })
        assertEquals(0, openLyrics("one\ntwo").size)
    }

    /** What counts as a song of the phone's, and what's the same as one in the cloud. */
    @Test fun phone() {
        fun on(title: String, artist: String, album: String, name: String, path: String = "/storage/emulated/0/Music/$name", ms: Long = 200_000, track: Int = 0) = com.nortch.music.cloud.songOn("content://x/1", title, artist, album, ms, track, 2020, 5_000_000, name, 1000, path, "")
        on("Hukum", "Anirudh", "Jailer - MassTamilan.dev", "Hukum.mp3", track = 1003)!!.run { assertEquals(listOf("Hukum", "Anirudh", "Jailer", 3, 2020, "content://x/1"), listOf(title, artist, album, track, year, here)); assertTrue(id.length == 20 && id.startsWith("here")) }
        // Without tags: the phone takes the file's name and its folder.
        on("03 - Anirudh - Hukum", "<unknown>", "Download", "03 - Anirudh - Hukum.mp3", "/storage/emulated/0/Download/03 - Anirudh - Hukum.mp3")!!.run { assertEquals(listOf("Hukum", "Anirudh", ""), listOf(title, artist, album)) }
        on("Track 04", "<unknown>", "Download", "Track 04.mp3")!!.run { assertEquals(listOf("Track 04", ""), listOf(title, artist)) }
        // Not music: voice messages, calls, rings, and what's over in a moment.
        assertEquals(null, on("AUD-20240101-WA0003", "<unknown>", "WhatsApp Audio", "AUD-20240101-WA0003.opus"))
        assertEquals(null, on("20240311_101112", "<unknown>", "Sounds", "20240311_101112.m4a"))
        assertEquals(null, on("Morning", "", "", "Morning.ogg", "/storage/emulated/0/Ringtones/Morning.ogg"))
        assertEquals(null, on("Amma", "", "", "Amma.m4a", "/storage/emulated/0/MIUI/sound_recorder/call_rec/Amma.m4a"))
        assertEquals(null, on("Ding", "X", "Y", "Ding.mp3", ms = 9_000))
        // (Somebody sent a real song over WhatsApp.)
        assertEquals("Hukum", on("Hukum", "Anirudh", "Jailer", "AUD-20240101-WA0003.mp3")!!.title)
        val there = listOf(Song("a1", "Hukum", "Anirudh Ravichander", "Jailer", ms = 200_000, at = 9), Song("a2", "Kaavaalaa", "Shilpa Rao", ms = 190_000, at = 7))
        val near = listOf(Song("here1", "Hukum (Official Audio)", "Anirudh Ravichander", ms = 204_500, at = 8, here = "x"), Song("here2", "Kaavaalaa", "Shilpa Rao", ms = 240_000, at = 8, here = "y"), Song("here3", "Own", "Me", ms = 100_000, at = 20, here = "z"))
        val t = com.nortch.music.cloud.twins(there, near)
        assertEquals(mapOf("here1" to "a1"), t)
        val m = com.nortch.music.cloud.mingle(there, com.nortch.music.cloud.Near(near, t))
        assertEquals(listOf("here3", "a1", "here2", "a2"), m.all.map { it.id })
        assertEquals(listOf("a1", "here2", "a1"), listOf("here1", "here2", "a1").map { m.song[it]?.id })
        // (The cloud's own goes: the phone's is back.)
        assertEquals(listOf("here3", "here1", "here2"), com.nortch.music.cloud.mingle(there.drop(2), com.nortch.music.cloud.Near(near, t)).all.map { it.id })
    }
    /** The same song from another file isn't added again; another version of it is. */
    @Test fun nothingTwice() {
        fun s(title: String, artist: String, ms: Long) = Song("x$title$ms", title, artist, ms = ms)
        val there = listOf(
            s("Hukum - Thalaivar Alappara", "Anirudh Ravichander, Super Subu", 207_000), s("Kaavaalaa", "Shilpa Rao, Anirudh Ravichander", 190_500), s("Srivalli (Hindi)", "Javed Ali", 221_000),
            s("Evada Evada (From \"Tamil Padam 2\")", "Sharreth", 195_000), s("Blinding Lights", "The Weeknd", 200_040), s("Closer", "The Chainsmokers, Halsey", 244_960), s("Ordinary Person", "", 180_000), s("Rowdy Baby", "Dhanush, Dhee", 283_000),
        )
        fun twin(title: String, artist: String, ms: Long) = already(s(title, artist, ms), there)?.title
        assertEquals("Hukum - Thalaivar Alappara", twin("Hukum", "Anirudh Ravichander", 207_400))
        assertEquals("Hukum - Thalaivar Alappara", twin("Hukkum (From \"Jailer\")", "Anirudh Ravichander", 204_000))
        assertEquals("Kaavaalaa", twin("Kavaala", "Shilpa Rao", 189_000))
        assertEquals("Blinding Lights", twin("Blinding Lights (Official Audio)", "The Weeknd", 202_000))
        assertEquals("Blinding Lights", twin("blinding lights", "", 201_000))
        assertEquals("Evada Evada (From \"Tamil Padam 2\")", twin("Evada Evada", "Sharreth", 196_000))
        assertEquals("Ordinary Person", twin("Ordinary Person", "Nikhita Gandhi, Anirudh Ravichander", 181_500))
        assertEquals("Rowdy Baby", twin("Rowdy Baby Maari 2 Yuvan", "Dhanush", 283_900))
        // Other songs, and other versions of the same one.
        assertEquals(null, twin("Blinding Lights (Remix)", "The Weeknd, Rosal\u00eda", 200_000))
        assertEquals(null, twin("Blinding Lights", "The Weeknd", 262_000))
        assertEquals(null, twin("Kaavaalaa (Karaoke)", "Shilpa Rao", 190_500))
        assertEquals(null, twin("Srivalli (Telugu)", "Sid Sriram", 221_300))
        assertEquals(null, twin("Closer", "Nine Inch Nails", 373_000))
        assertEquals(null, twin("Closer", "Ne-Yo", 234_000))
        assertEquals(null, twin("Kaathalae", "Shilpa Rao", 190_500))
        // Chosen twice at once: the second one finds the first.
        val new = s("Naa Ready", "Vijay, Anirudh Ravichander", 250_000)
        assertEquals(new.id, already(s("Naa Ready (From \"Leo\")", "Anirudh Ravichander", 249_000), there + new)?.id)
        assertEquals(listOf(listOf("xBlinding Lights200040", "xBlinding Lights (Official Audio)199000")), doubles(there + s("Blinding Lights (Official Audio)", "The Weeknd", 199_000) + s("Blinding Lights (Slowed + Reverb)", "The Weeknd", 201_000)).map { l -> l.map { it.id }.sortedByDescending { "200040" in it } })
    }
    /** Her name for him is only in her app, and only who brings the songs can make something special. */
    @Test fun onlyTheTwo() {
        val was = com.nortch.music.cloud.KEEPER
        com.nortch.music.cloud.KEEPER = java.security.MessageDigest.getInstance("SHA-256").digest("brings".toByteArray()).joinToString("") { "%02x".format(it) }
        try {
            fun m(id: String, name: String, user: String) = com.nortch.music.cloud.Member(id, name, 1, null, user)
            val all = listOf(m("k", "Somebody Real", "brings"), m("h", "Star", "star"), m("f", "Friend", "friend"))
            val gift = com.nortch.music.cloud.Gift(from = "k", nick = "Star", look = "pink")
            fun state(me: String, given: com.nortch.music.cloud.Gift?, made: Map<String, com.nortch.music.cloud.Gift>) = com.nortch.music.cloud.theirs(all, me, given, made).let { t -> com.nortch.music.cloud.CloudState(com.nortch.music.cloud.Phase.In, t.members.first { it.id == me }, members = t.members, gift = t.gift, gifts = t.gifts) }
            val hers = state("h", gift, emptyMap()); val his = state("k", null, mapOf("h" to gift)); val theirs = state("f", null, emptyMap())
            assertEquals(listOf("Duckkie", "Star", "Friend"), hers.members.map { it.name })
            assertEquals("Ducky", com.nortch.music.cloud.theirs(all, "h", gift.copy(call = "Ducky"), emptyMap()).members[0].name)
            for (s in listOf(his, theirs)) assertEquals(listOf("Somebody Real", "Star", "Friend"), s.members.map { it.name })
            assertEquals(listOf(true, true, false), listOf(hers, his, theirs).map { com.nortch.music.cloud.both(it) })
            // The pink look and its colors: for the two. Somebody else who had picked it is back to the night.
            assertEquals(listOf("pink", "pink", "night"), listOf(hers, his, theirs).map { com.nortch.music.ui.themeFor(it, "pink").id })
            assertEquals(listOf("pink", "night", "night"), listOf(hers, his, theirs).map { com.nortch.music.ui.themeFor(it, "").id })
            assertEquals("sky", com.nortch.music.ui.themeFor(theirs, "sky").id)
            assertEquals(listOf(true, true, false), listOf(hers, his, theirs).map { s -> com.nortch.music.ui.themesFor(s).any { it.id == "pink" } && "#ff8fb1" in com.nortch.music.ui.colorsFor(s) })
            // A friend who makes one: it counts for nobody.
            val fake = com.nortch.music.cloud.theirs(all, "h", gift.copy(from = "f"), emptyMap())
            assertEquals(null, fake.gift); assertEquals("Friend", fake.members[2].name)
            assertEquals(0, com.nortch.music.cloud.theirs(all, "f", null, mapOf("h" to gift)).gifts.size)
        } finally { com.nortch.music.cloud.KEEPER = was }
    }
    private fun song(id: String, title: String, artist: String, album: String = "") = Song(id, title, artist, album, ms = 200_000)
    /** Links from Spotify: what's in one, what its page says, and when it's private. (The pages are made up.) */
    @Test fun spotifyLinks() {
        val id = "0123456789abcdefghijAB"; val two = "ZZ23456789abcdefghijAB"
        val l = com.nortch.music.words.Link("playlist", id)
        for (t in listOf("https://open.spotify.com/playlist/$id?si=secret&pt=more", "Listen to this: https://open.spotify.com/intl-de/playlist/$id", "spotify:playlist:$id", "http://open.spotify.com/user/somebody/playlist/$id", "https://open.spotify.com/embed/playlist/$id", "x https://open.spotify.com/playlist/$id\nhttps://open.spotify.com/playlist/$id y"))
            assertEquals(t, listOf(l), com.nortch.music.words.links(t))
        assertEquals(listOf("track" to id, "track" to two), com.nortch.music.words.links("https://open.spotify.com/track/$id\nhttps://open.spotify.com/track/$two").map { it.kind to it.id })
        for (t in listOf("", "road trip", "https://open.spotify.com/", "https://open.spotify.com/artist/$id", "https://example.com/playlist/$id", "https://open.spotify.com/playlist/short")) assertFalse(t, com.nortch.music.words.isLink(t))
        assertTrue(com.nortch.music.words.isLink("https://spotify.link/aBcD12"))
        fun page(j: String) = "<html><script id=\"__NEXT_DATA__\" type=\"application/json\">{\"props\":{\"pageProps\":$j}}</script></html>"
        val good = com.nortch.music.words.readPage(l, page("""{"state":{"data":{"entity":{"type":"playlist","name":"Rainy \u00e9vening","subtitle":"Somebody","trackList":[{"title":"Home","subtitle":"Late Trams,\u00a0Ravi","duration":181000},{"title":"\u0bae\u0bb4\u0bc8","subtitle":"Kaviya","duration":200500},{"title":"","subtitle":"gone"}]}}}}"""))!!
        assertEquals("Rainy \u00e9vening", good.name)
        assertEquals(listOf("Home|Late Trams, Ravi", "\u0bae\u0bb4\u0bc8|Kaviya"), good.tracks.map { it.packed })
        assertEquals(listOf(181_000L, 200_500L), good.tracks.map { it.ms })
        assertEquals("playlist:$id", good.from)
        val one = com.nortch.music.words.readPage(com.nortch.music.words.Link("track", id), page("""{"state":{"data":{"entity":{"type":"track","name":"Home","artists":[{"name":"Late Trams"},{"name":"Ravi"}],"duration":181000}}}}"""))!!
        assertEquals(listOf("Home|Late Trams, Ravi"), one.tracks.map { it.packed })
        assertEquals(0, com.nortch.music.words.readPage(l, page("""{"status":404,"title":"Page not found"}"""))!!.tracks.size)
        assertEquals(null, com.nortch.music.words.readPage(l, "<html>something else</html>"))
        // The same name under another singer: only when it's as long.
        val find = finder(listOf(song("1", "Vaanam Vanthathu", "Kaviya", "").copy(ms = 245_000), song("2", "Home", "Late Trams", "").copy(ms = 181_000), song("3", "Home", "The Paper Cups", "").copy(ms = 230_000)))
        assertEquals("3", find(Want("Home", "Somebody Else", 229_000))?.id)
        assertEquals(null, find(Want("Home", "Somebody Else", 300_000))?.id)
        assertEquals("2", find(Want("Home", "Late Trams", 300_000))?.id)
        assertEquals(listOf("ML", "H", "\u266A", "\u0bae\u0baa\u0bbe"), listOf("Morning Lamp (live)", "(Home)", "- -", "\u0bae\u0bb4\u0bc8 \u0baa\u0bbe\u0b9f\u0bb2\u0bcd").map { Lettered.first(it) })
    }
    /** The same from YouTube Music (and from apps that share its links). */
    @Test fun tubeLinks() {
        val l = com.nortch.music.words.Link("yt", "PLabcdefghij_-0123456789")
        for (t in listOf("https://music.youtube.com/playlist?list=PLabcdefghij_-0123456789&si=secret", "Look https://www.youtube.com/playlist?si=x&list=PLabcdefghij_-0123456789", "https://music.youtube.com/playlist?list=VLPLabcdefghij_-0123456789")) assertEquals(t, listOf(l), com.nortch.music.words.links(t))
        for (t in listOf("https://music.youtube.com/watch?v=aB3-_6789xY&si=secret", "https://youtu.be/aB3-_6789xY?t=3", "https://www.youtube.com/watch?list=PLabcdefghij_-0123456789&v=aB3-_6789xY")) assertEquals(t, listOf(com.nortch.music.words.Link("ytsong", "aB3-_6789xY")), com.nortch.music.words.links(t))
        for (t in listOf("https://music.youtube.com/", "https://music.youtube.com/channel/UCabcdefghij", "https://example.com/playlist?list=PLabcdefghij_-0123456789", "https://youtu.be/short")) assertFalse(t, com.nortch.music.words.isLink(t))
        fun row(t: String, a: String, d: String) = """{"musicResponsiveListItemRenderer":{"flexColumns":[{"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"$t"}]}}},{"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"$a"},{"text":" & "},{"text":"Ravi"}]}}}],"fixedColumns":[{"musicResponsiveListItemFixedColumnRenderer":{"text":{"runs":[{"text":"$d"}]}}}]}}"""
        val more = """{"continuationItemRenderer":{"continuationEndpoint":{"continuationCommand":{"token":"NEXT"}}}}"""
        // (What YouTube would add to it isn't part of it.)
        val (songs, next) = com.nortch.music.words.readTube(JSONObject("""{"contents":{"a":[{"musicPlaylistShelfRenderer":{"contents":[${row("Home", "Late Trams", "3:01")},${row("\u0bae\u0bb4\u0bc8", "Kaviya", "1:00:05")},$more]}},{"musicShelfRenderer":{"contents":[${row("Not in it", "Nobody", "2:00")}]}}]}}"""))
        assertEquals(listOf(Want("Home", "Late Trams, Ravi", 181_000), Want("\u0bae\u0bb4\u0bc8", "Kaviya, Ravi", 3_605_000)), songs); assertEquals("NEXT", next)
        val (rest, end) = com.nortch.music.words.readTube(JSONObject("""{"onResponseReceivedActions":[{"appendContinuationItemsAction":{"continuationItems":[${row("Slow River", "DJ Olive", "0:59")}]}}]}"""))
        assertEquals(listOf("Slow River|DJ Olive, Ravi"), rest.map { it.packed }); assertEquals(null, end)
        assertEquals(0, com.nortch.music.words.readTube(JSONObject("""{"contents":{}}""")).first.size)
        val one = com.nortch.music.words.readTubeSong(com.nortch.music.words.Link("ytsong", "aB3-_6789xY"), """{"title":"Home (Official Video)","author_name":"Late Trams - Topic"}""")!!
        assertEquals(listOf("Home|Late Trams"), one.tracks.map { it.packed }); assertEquals("ytsong:aB3-_6789xY", one.from)
        assertEquals("https://music.youtube.com/playlist?list=PLx", com.nortch.music.words.linkOf("yt:PLx")); assertEquals("https://open.spotify.com/playlist/x", com.nortch.music.words.linkOf("playlist:x")); assertEquals(null, com.nortch.music.words.linkOf(""))
    }
    @Test fun bringing() {
        val c = JSONObject(File("../../cloud/bring-check.json").readText())
        val find = finder(c.getJSONArray("songs").let { a -> List(a.length()) { a.getJSONObject(it).run { song(getString("id"), getString("title"), getString("artist"), getString("album")) } } })
        c.getJSONArray("find").let { a -> for (i in 0 until a.length()) a.getJSONArray(i).run { assertEquals(getString(0), if (isNull(2)) null else getString(2), find(Want(getString(0), getString(1)))?.id) } }
        val zip = java.io.ByteArrayOutputStream()
        java.util.zip.ZipOutputStream(zip).use { z ->
            c.getJSONArray("files").let { a -> for (i in 0 until a.length()) a.getJSONObject(i).run {
                val want = getJSONArray("lists").let { l -> List(l.length()) { l.getJSONArray(it).run { getString(0) to getJSONArray(1).let { t -> List(t.length(), t::getString) } } } }
                assertEquals(getString("name"), want, readLists(getString("name"), getString("text")).map { it.name to it.tracks.map { t -> t.packed } })
                if (i < 2) { z.putNextEntry(java.util.zip.ZipEntry("Spotify Account Data/" + getString("name"))); z.write(getString("text").toByteArray()) }
            } }
        }
        assertEquals(listOf("Trip", "Liked on Spotify"), readFile("my_spotify_data.zip", zip.toByteArray()).map { it.name })
        assertEquals(Want("a|b", "c"), Want.open("a|b|c"))
        val s = c.getJSONObject("spread")
        assertEquals(s.getJSONArray("lines").let { a -> List(a.length()) { a.getJSONArray(it).run { getLong(0) to getString(1) } } }, spread(s.getString("text"), s.getLong("length")).map { it.t to it.text })
    }
    @Test fun lists() {
        val songs = List(60) { song("s$it", "T$it", "A${it % 6}") }
        val by = songs.associateBy { it.id }
        val now = System.currentTimeMillis()
        fun p(id: String, ms: Long = 100_000, at: Long = now - 5000) = Play(id, at, ms, "")
        val me = tasteOf(listOf(p("s0"), p("s6"), p("s1", 50_000)), by)
        val you = tasteOf(listOf(p("s2", 90_000), p("s1", 90_000)), by)
        assertEquals(mapOf("A0" to 200_000L, "A1" to 50_000L), me.artists)
        val b = blend(listOf(me, you), songs, "x")
        assertEquals("s1" to -1, b[0].first.id to b[0].second)
        assert(b.any { it.second == 0 } && b.any { it.second == 1 } && b.all { it.first.artist in setOf("A0", "A1", "A2") })
        val m = mixes(songs, by, listOf(p("s0"), p("s6"), p("s1")), (9..14).associate { "s$it" to 1L }, now)
        assertEquals(listOf("daily", "again", "fresh", "by:A0", "by:A1"), m.map { it.id })
        assertEquals(101_000L, lastDays(daysOf(listOf(p("s0"), p("s1", 1000, now - 86_400_000))), 7, now).sumOf { it.ms })
        // The same numbers as on Windows, so a Blend is the same list for both.
        val r = dice("abc2026-12-27")
        assertEquals(listOf(0.823083053, 0.466234699, 0.828579255), List(3) { Math.round(r() * 1e9) / 1e9 })
    }
    /** 3.0: the same example as the Windows app. */
    @Test fun next() {
        java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("UTC"))
        val c = JSONObject(File("../../cloud/next-check.json").readText())
        fun strings(a: JSONArray) = List(a.length(), a::getString)
        fun rows(a: JSONArray) = List(a.length(), a::getJSONArray)
        val now = c.getLong("now")
        val songs = c.getJSONArray("songs").let { a -> List(a.length()) { a.getJSONObject(it).run { Song(getString("id"), getString("title"), getString("artist"), getString("album"), genre = getString("genre"), year = getInt("year"), ms = getLong("ms"), bytes = getLong("bytes"), at = getLong("at")) } } }
        val song = songs.associateBy { it.id }
        val plays = rows(c.getJSONArray("plays")).map { Play(it.getString(0), it.getLong(1), it.getLong(2), "") }
        val liked = longs(c.getJSONObject("liked"))
        c.getJSONObject("radio").run { assertEquals(strings(getJSONArray("expect")), radio(strings(getJSONArray("seeds")).map(song::getValue), songs, song, plays, getString("key"), getInt("n"), strings(getJSONArray("skip")).toSet()).map { it.id }) }
        c.getJSONObject("picks").run { assertEquals(strings(getJSONArray("expect")), picks(songs, song, plays, liked, now, getInt("n")).map { it.id }) }
        c.getJSONArray("smart").let { a -> for (i in 0 until a.length()) a.getJSONObject(i).run {
            val rule = getJSONObject("rule").let { r -> Rule.of(r.keys().asSequence().associateWith { r.get(it) }) }
            assertEquals("$rule", strings(getJSONArray("expect")), smart(rule, songs, song, plays, liked, now).map { it.id })
            assertEquals(rule, Rule.of(rule.map()))
        } }
        c.getJSONObject("span").run {
            val s = spanOf(plays, song, getLong("from"), getLong("to"))
            fun tops(k: String) = rows(getJSONArray(k)).map { Triple(it.getString(0), it.getInt(1), it.getLong(2)) }
            assertEquals(getLong("ms") to getInt("plays"), s.ms to s.plays)
            assertEquals(tops("songs"), s.songs.map { Triple(it.id, it.plays, it.ms) })
            assertEquals(tops("artists"), s.artists.map { Triple(it.id, it.plays, it.ms) })
            assertEquals(getJSONArray("hours").let { h -> List(24, h::getLong) }, s.hours.toList())
        }
        c.getJSONObject("streak").run { assertEquals(getInt("now") to getInt("best"), streak(longs(getJSONObject("days")), now)) }
        assertEquals(0 to 0, streak(emptyMap(), now))
        assertEquals(rows(c.getJSONArray("badges")).map { Triple(it.getString(0), it.getDouble(1), it.getInt(2)) }, badges(plays, song).map { Triple(it.id, it.have, it.goal) })
        assertEquals(rows(c.getJSONArray("doubles")).map(::strings), doubles(songs).map { l -> l.map { it.id } })
        assertEquals(rows(c.getJSONArray("quiz")).map { Triple(it.getString(0), it.getLong(1), strings(it.getJSONArray(2))) }, quiz(songs, songs, "q7", 5).map { Triple(it.song.id, it.start, it.choices.map { x -> x.id }) })
        rows(c.getJSONArray("points")).forEach { assertEquals(it.getInt(1), points(it.getLong(0))) }
        val keys = keysOf(c.getJSONArray("lines").let { a -> List(a.length()) { a.getJSONObject(it).run { getString("text") to getString("en") } } })
        rows(c.getJSONArray("find")).forEach { assertEquals(it.getString(0), it.getInt(1), findLine(keys, it.getString(0))) }
        c.getJSONObject("two").run {
            val g = getJSONObject("gift").run { com.nortch.music.cloud.Gift(since = getString("since"), days = getJSONArray("days").let { a -> List(a.length()) { a.getJSONObject(it).run { getString("d") to getString("t") } } }) }
            rows(getJSONArray("expect")).forEach { val x = nextDay(g, it.getLong(0))!!; assertEquals(listOf(it.getInt(1), it.getString(2), it.getInt(3), it.getBoolean(4)), listOf(daysSince(g.since, it.getLong(0)), x.day, x.left, x.began)) }
        }
    }
    /** The moods: the middle goes, the low notes stay, it moves around, and the room dies away. */
    @Test fun moods() {
        fun loud(hz: Double, side: Double, f: com.nortch.music.play.Fx.() -> Unit): Pair<Double, Double> {
            val x = com.nortch.music.play.Fx(44100)
            var a = 0.0
            var b = 0.0
            for (i in 0 until 44100) { val v = (0.5 * Math.sin(2 * Math.PI * hz * i / 44100)).toFloat(); x.l = v; x.r = (v * side).toFloat(); x.f(); if (i > 22050) { a += x.l * x.l; b += x.r * x.r } }
            return Math.sqrt(a / 22050) to Math.sqrt(b / 22050)
        }
        assert(loud(1000.0, 1.0) { sing() }.first < 0.02)
        assert(loud(60.0, 1.0) { sing() }.first > 0.3)
        assert(loud(1000.0, -1.0) { sing() }.first > 0.5)
        val x = com.nortch.music.play.Fx(44100)
        val share = List(12) { var a = 0.0; var b = 0.0; repeat(44100) { x.l = 0.5f; x.r = 0.5f; x.round(); a += x.l; b += x.r }; a / (a + b) }
        assert(share.max() > 0.8 && share.min() < 0.2)
        val r = com.nortch.music.play.Fx(44100)
        val noise = java.util.Random(1)
        fun second(on: Boolean): Double { var s = 0.0; repeat(44100) { r.l = if (on) (noise.nextFloat() - 0.5f) else 0f; r.r = if (on) (noise.nextFloat() - 0.5f) else 0f; r.slow(); s += r.l * r.l }; return Math.sqrt(s / 44100) }
        second(true); val full = second(true); val after = second(false); repeat(4) { second(false) }; val gone = second(false)
        println("room: $full $after $gone")
        assert(full in 0.15..0.5 && after > 0.01 && after < full && gone < 0.001)
    }
    @Test fun hello() {
        assertEquals(Greeting("Hi", "Asha", "hi"), greeting("Asha", 14))
        assertEquals("offline", greeting("Asha", 14, online = false).face)
        assertEquals(Greeting("I missed you", "Asha", "missed"), greeting("Asha", 14, away = 5.0))
        val own = { n: Int, today: String -> greeting("Asha", 14, nick = "Star", hellos = listOf("Hi {name} ♡", ""), days = listOf("02-14" to "Today is ours, {name}"), today = today, n = n) }
        assertEquals(Greeting("Hi Star ♡", "", "hug"), own(0, ""))
        assertEquals("Hi Star ♡" to "shy", own(1, "").let { it.text to it.face })
        assertEquals(Greeting("Today is ours, Star", "", "hearts", true), own(0, "02-14"))
        for (f in DEAR) assert(f in FACES) { f }
        assertEquals(Greeting("Hi", "Star", "hi"), own(3, ""))
        // New Year's words always say the year it is, whenever they were written.
        assertEquals("Happy New Yearrr 2028 Star", com.nortch.music.words.dayWords("01-01", "Happy New Yearrr 2027 {name}", "Star", 2028))
        assertEquals("Since 2024, Star", com.nortch.music.words.dayWords("02-14", "Since 2024, {name}", "Star", 2028))
    }
    /** The jar: one note a day, none twice until all were out. */
    @Test fun jar() {
        val jar = listOf("a", "b", "c")
        assertEquals("a", nextNote(jar, emptyList(), "2027-01-01"))
        val one = listOf(Taken("2027-01-01", "a"))
        assertEquals(null, nextNote(jar, one, "2027-01-01"))
        assertEquals("b", nextNote(jar, one, "2027-01-02"))
        assertEquals(3 to 2, notesLeft(jar, emptyList()) to notesLeft(jar, one))
        // All were out: from the start again, and the jar is full again.
        val all = listOf(Taken("2027-01-01", "a"), Taken("2027-01-02", "b"), Taken("2027-01-03", "c"))
        assertEquals("a" to 3, nextNote(jar, all, "2027-01-04") to notesLeft(jar, all))
        // (Whoever made it changed the words since.)
        assertEquals("x", nextNote(listOf("a", "x"), one, "2027-01-05"))
        assertEquals(null, nextNote(emptyList(), emptyList(), "2027-01-01"))
        assertEquals(JAR.size, JAR.toSet().size)
    }
    /** Locked by a browser, the way the sign-in page does it. */
    @Test fun google() {
        assertEquals("token.of-é.google", unlock("AQIDBAUGBwgJCgsMs84uhXAo-_p0maH84bCcvRxEbNZQOdZ0PlgioNq6PzxwMA", "AAcOFRwjKjE4P0ZNVFtiaXB3foWMk5qhqK-2vcTL0tk"))
        assertEquals("AAcOFRwjKjE4P0ZNVFtiaXB3foWMk5qhqK-2vcTL0tk", b64(ByteArray(32) { (it * 7).toByte() }))
    }

    @Test fun recentDays() {
        val day = 86_400_000L
        val noon = java.util.Calendar.getInstance().run { set(2026, 11, 31, 12, 0, 0); timeInMillis }
        assertEquals("Today", com.nortch.music.words.dayTitle(noon - 3 * 3_600_000, noon))
        assertEquals("Yesterday", com.nortch.music.words.dayTitle(noon - day, noon))
        assertEquals("Monday", com.nortch.music.words.dayTitle(noon - 3 * day, noon))
        assertEquals("17 December", com.nortch.music.words.dayTitle(noon - 14 * day, noon))
        // Midnight on New Year's Eve: a minute ago is yesterday, and last year's days say their year.
        val late = noon + 12 * 3_600_000 + 30_000
        assertEquals("Yesterday", com.nortch.music.words.dayTitle(late - 60_000, late))
        assertEquals("17 December 2026", com.nortch.music.words.dayTitle(noon - 14 * day, late))
        val p = listOf("a" to 0L, "b" to 1L, "a" to 2L, "gone" to 3L, "a" to 26L).map { (s, h) -> com.nortch.music.words.Play(s, noon - h * 3_600_000, 1000, "") }
        val d = com.nortch.music.words.playedDays(p, { it != "gone" }, noon)
        assertEquals(listOf("Today", "Yesterday"), d.map { it.first })
        assertEquals(listOf("a2", "b1"), d[0].second.map { it.song + it.times })
        assertEquals(noon, d[0].second[0].at)
    }
    @Test fun oneSinger() {
        assertEquals(1, listOf("A.R. Rahman", "A. R. Rahman", "AR Rahman", "a.r.rahman").map { com.nortch.music.words.who(it) }.toSet().size)
        assertEquals("A.R. Rahman", com.nortch.music.words.spellings(listOf("A.R. Rahman", "A.R. Rahman, Chinmayi", "AR Rahman"))["arrahman"])
        assertTrue(com.nortch.music.words.sings("Chinmayi, AR Rahman", "A.R. Rahman"))
        assertTrue(com.nortch.music.words.who("\u0b87\u0bb3\u0bc8\u0baf\u0bb0\u0bbe\u0b9c\u0bbe") != com.nortch.music.words.who("\u0b87\u0bb3\u0bc8"))
        assertEquals("!!!", com.nortch.music.words.who("!!!"))
        assertTrue(com.nortch.music.words.hearty("\u2665\u2665")); assertTrue(!com.nortch.music.words.hearty("")); assertTrue(!com.nortch.music.words.hearty("\u2665 hi"))
    }

    /** What kind of song it is: the same answers as on Windows. */
    @Test fun vibes() {
        val all = org.json.JSONArray(java.io.File("../../cloud/vibe-check.json").readText())
        val bad = (0 until all.length()).map { all.getJSONArray(it) }.mapNotNull { r -> val got = com.nortch.music.words.vibeOf(r.getString(0), r.getString(1), r.getString(2), r.getString(3), r.getString(4)); if (got == r.getString(5)) null else "${r.getString(0)} (${r.getString(3)}): $got, not ${r.getString(5)}" }
        assertEquals(emptyList<String>(), bad)
        assertTrue(all.length() > 15)
    }
    /** Where a chorus begins, what's shown large and what makes hearts fly: the same answers as on Windows. */
    @Test fun chatWords() {
        val c = JSONObject(File("../../cloud/chat-check.json").readText())
        fun rows(k: String) = c.getJSONArray(k).let { a -> List(a.length()) { a.getJSONArray(it) } }
        val bad = rows("faces").filter { com.nortch.music.words.onlyFaces(it.getString(0)) != it.getBoolean(1) } + rows("loving").filter { com.nortch.music.words.loving(it.getString(0)) != it.getBoolean(1) } +
            rows("chorus").filter { r -> com.nortch.music.words.chorus(r.getJSONArray(0).let { a -> List(a.length()) { a.getString(it) } }) != r.getInt(1) }
        assertEquals(emptyList<String>(), bad.map { it.toString() })
    }
    /** Who said what to whom: the newest first, what's new, what was seen, and the last face somebody gave. */
    @Test fun talks() {
        fun m(id: Int, from: String, to: String, text: String = "x", re: String = "", react: Boolean = false, seen: Long = 0) = com.nortch.music.cloud.Msg("~$id", from, to, id * 1000L, text, re = re, react = react, seen = seen)
        val all = listOf(m(1, "a", "b", seen = 5), m(2, "b", "a", seen = 9), m(3, "a", "b"), m(4, "b", "a"), m(5, "b", "a"), m(6, "c", "a"), m(7, "b", "a", "\u2764", "~3", true), m(8, "b", "a", "\uD83D\uDD25", "~3", true), m(9, "a", "b", "\u2764", "~4", true), m(10, "a", "b", "", "~4", true))
        val t = com.nortch.music.cloud.talks(all, "a", emptyMap())
        assertEquals(setOf("b", "c"), t.keys)
        val b = t.getValue("b")
        assertEquals(listOf("~5", "~4", "~3", "~2", "~1"), b.all.map { it.id })
        assertEquals(2, b.unread)
        assertEquals(1000L, b.read)
        assertEquals(mapOf("~3" to mapOf("b" to "\uD83D\uDD25")), b.faces)
        // Seen on this phone, before the cloud knows.
        assertEquals(1, com.nortch.music.cloud.talks(all, "a", mapOf("b" to 4000L)).getValue("b").unread)
        assertEquals(0, com.nortch.music.cloud.talks(all, "b", emptyMap()).getValue("a").let { it.unread - 1 })
        // Names sort by when it was said, and behind everything that isn't the chat.
        val names = listOf(0L, 5L, 1_767_225_600_000L, 1_767_225_600_001L, 1_900_000_000_000L).map { com.nortch.music.cloud.newName(it) }
        assertEquals(names.sorted(), names)
        assertTrue(names.all { it > "zzzzzzzzzzzzzzzzzzzz" && it.length == 16 })
        // A long text goes as several, cut between words.
        val long = List(400) { "word$it" }.joinToString(" ")
        val parts = com.nortch.music.cloud.Chat.pieces(long)
        assertTrue(parts.all { it.length in 1..1000 })
        assertEquals(long, parts.joinToString(" "))
        assertEquals(listOf("hi"), com.nortch.music.cloud.Chat.pieces("  hi \n"))
        assertEquals(2500, com.nortch.music.cloud.Chat.pieces("x".repeat(2500)).sumOf { it.length })
    }
    /** A drum every half second under a soft tone: it hears each one, when it's played and not when it comes in; and nothing in the tone alone. */
    @Test fun beats() {
        val B = com.nortch.music.play.Beat
        var time = 1000L
        B.time = { time }
        val rate = 44100
        // (A whole band: drum, a bass that plays between the drums, a chord, a voice that comes and goes, cymbals.)
        val noise = java.util.Random(7); val beat = 60.0 / 128
        fun band(t: Double): Double { val k = t % beat; val b = (t + beat / 2) % beat; val note = listOf(49.0, 49.0, 65.4, 58.3)[(t / beat / 4).toInt() % 4]; val h = t % (beat / 2)
            return 0.34 * Math.exp(-k * 16) * kotlin.math.sin(2 * Math.PI * (52 + 60 * Math.exp(-k * 40)) * k) + 0.2 * Math.exp(-b * 5) * kotlin.math.sin(2 * Math.PI * note * t) + listOf(220.0, 277.2, 329.6).sumOf { 0.05 * kotlin.math.sin(2 * Math.PI * it * t) } + 0.14 * (0.5 + 0.5 * kotlin.math.sin(t * 2.1)) * kotlin.math.sin(2 * Math.PI * 390 * t + 3 * kotlin.math.sin(t * 31)) + 0.07 * Math.exp(-h * 60) * noise.nextGaussian() }
        fun sound(from: Int, n: Int, drum: Boolean?) = java.nio.ByteBuffer.allocateDirect(n * 4).order(java.nio.ByteOrder.nativeOrder()).apply {
            for (i in from until from + n) {
                val t = i / rate.toDouble(); val k = t % 0.5
                val v = if (drum == null) band(t) else 0.12 * kotlin.math.sin(2 * Math.PI * 440 * t) + if (drum) 0.7 * Math.exp(-k * 14) * kotlin.math.sin(2 * Math.PI * 60 * k) else 0.0
                val s = (v * 32767).toInt().toShort(); putShort(s); putShort(s)
            }
            flip()
        }
        fun hits(drum: Boolean?): List<Long> {
            B.run(false, 1f); B.jump(); B.flushed(); B.eyes = 1
            val now = com.nortch.music.play.Beat.Now(); val out = ArrayList<Long>()
            var sent = 0
            // (The player is half a second ahead of what one hears.)
            repeat(22) { B.hear(sound(sent, 1024, drum), true, rate); sent += 1024 }
            B.run(true, 1f)
            val at0 = time
            repeat(480) { time += 17; val t = time - at0; while (sent < (t + 500) * rate / 1000) { B.hear(sound(sent, 1024, drum), true, rate); sent += 1024 }; B.look(now); if (now.hit > 0f) out += t }
            B.run(false, 1f); B.eyes = 0
            return out
        }
        val got = hits(true)
        // (8 seconds: 16 drums. The very first ones teach it how loud this song is.)
        assertTrue("$got", got.size in 14..17)
        assertTrue("$got", got.drop(1).all { val off = it % 500; off < 90 || off > 470 })
        assertEquals(emptyList<Long>(), hits(false).drop(1))
        val b = hits(null); val each = beat * 1000
        val near = b.drop(1).count { val off = it % each; off < 95 || off > each - 30 }
        assertTrue("$near of ${b.size}: $b", near >= b.size * 0.8 && b.size in 13..20)
    }
}
