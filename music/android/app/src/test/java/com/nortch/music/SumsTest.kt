package com.nortch.music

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
        val songs = c.getJSONObject("songs").let { o -> o.keys().asSequence().associateWith { k -> o.getJSONObject(k).run { About(getString("artist"), getString("album"), getLong("ms")) } } }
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
}
