package com.nortch.music

import com.nortch.music.cloud.Song
import com.nortch.music.words.*
import java.io.File
import java.util.SimpleTimeZone
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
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
    }
    @Test fun lyrics() {
        assertEquals(listOf(1000L, 2500L), openLyrics("[00:01.00] one\n[00:02.50] two").map { it.t })
        assertEquals(0, openLyrics("one\ntwo").size)
    }

    private fun song(id: String, title: String, artist: String, album: String = "") = Song(id, title, artist, album, ms = 200_000)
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
    @Test fun hello() {
        assertEquals(Greeting("Hi", "Asha", "hi"), greeting("Asha", 14))
        assertEquals("offline", greeting("Asha", 14, online = false).face)
        assertEquals(Greeting("I missed you", "Asha", "missed"), greeting("Asha", 14, away = 5.0))
        val own = { n: Int, today: String -> greeting("Asha", 14, nick = "Star", hellos = listOf("Hi {name} ♡", ""), days = listOf("02-14" to "Today is ours, {name}"), today = today, n = n) }
        assertEquals(Greeting("Hi Star ♡", "", "hi"), own(0, ""))
        assertEquals(Greeting("Today is ours, Star", "", "love", true), own(0, "02-14"))
        assertEquals(Greeting("Hi", "Star", "hi"), own(3, ""))
    }
    /** Locked by a browser, the way the sign-in page does it. */
    @Test fun google() {
        assertEquals("token.of-é.google", unlock("AQIDBAUGBwgJCgsMs84uhXAo-_p0maH84bCcvRxEbNZQOdZ0PlgioNq6PzxwMA", "AAcOFRwjKjE4P0ZNVFtiaXB3foWMk5qhqK-2vcTL0tk"))
        assertEquals("AAcOFRwjKjE4P0ZNVFtiaXB3foWMk5qhqK-2vcTL0tk", b64(ByteArray(32) { (it * 7).toByte() }))
    }
}
