package com.nortch.app.lyrics

import org.json.JSONObject

/** Timed lyrics text → lines (the Windows app's lrc.rs). */
object Lrc {
    private val STAMP_LINE = Regex("^\\[([^\\]]*)\\]")
    private val WORD_STAMP = Regex("<(\\d+:\\d+(?:[.,]\\d+)?)>")
    private val SPACES = Regex("\\s+")

    private fun stamp(tag: String): Long? {
        val i = tag.indexOf(':')
        if (i < 0) return null
        val m = tag.substring(0, i).trim().toDoubleOrNull() ?: return null
        val s = tag.substring(i + 1).trim().replace(',', '.').toDoubleOrNull() ?: return null
        return ((m * 60 + s) * 1000).toLong()
    }

    /** "[01:02.34] words" (several stamps allowed; "<00:12.34>" word times kept for karaoke). */
    fun parse(src: String): List<LLine> {
        val out = ArrayList<LLine>()
        // [offset:+500] = everything half a second earlier.
        var offset = 0L
        for (raw in src.lines()) {
            var rest = raw.trim()
            val stamps = ArrayList<Long>()
            while (true) {
                val m = STAMP_LINE.find(rest) ?: break
                val tag = m.groupValues[1]
                val t = stamp(tag)
                if (t != null) stamps += t
                else if (tag.startsWith("offset:")) tag.removePrefix("offset:").trim().toDoubleOrNull()?.let { offset = it.toLong() }
                rest = rest.substring(m.range.last + 1).trimStart()
            }
            if (stamps.isEmpty()) continue
            val ws = WORD_STAMP.findAll(rest).mapNotNull { stamp(it.groupValues[1]) }.toList()
            val text = WORD_STAMP.replace(rest, "").replace(SPACES, " ").trim()
            val words = if (text.isEmpty()) 0 else text.split(' ').size
            val times = if (ws.size < words || words == 0) emptyList() else ws.take(words)
            stamps.forEach { out += LLine(it, text, times) }
        }
        val moved = if (offset == 0L) out else out.map { l -> l.copy(t = (l.t - offset).coerceAtLeast(0), ws = l.ws.map { (it - offset).coerceAtLeast(0) }) }
        return moved.sortedBy { it.t }
    }

    private fun scalar(x: String): String? {
        val s = x.trimStart()
        return when {
            s.isEmpty() -> ""
            s[0] == '"' -> try {
                JSONObject("{\"v\":${s.trimEnd()}}").getString("v")
            } catch (_: Exception) {
                null
            }
            s[0] == '\'' -> s.trimEnd().let { if (it.length > 1 && it.endsWith("'")) it.substring(1, it.length - 1).replace("''", "'") else null }
            (s[0] == '|' || s[0] == '>') && s.length < 4 -> null
            else -> s
        }
    }

    private class Row(val text: String) {
        var t: Long? = null
        var end: Long? = null
        val parts = ArrayList<Pair<String, Long?>>()
    }

    /**
     * LRCLIB's "lyricsfile" (YAML): lines with the moment each word is sung. Empty when it
     * has no word timings, or anything in it isn't as expected.
     */
    fun parseWords(file: String): List<LLine> {
        val rows = ArrayList<Row>()
        var inside = false
        for (l in file.lines()) {
            if (!l.startsWith(" ") && !l.startsWith("-")) {
                if (inside && l.isNotEmpty()) break
                if (l.trimEnd() == "lines:") inside = true
                continue
            }
            if (!inside) continue
            if (l.startsWith("- text:")) {
                rows += Row(scalar(l.removePrefix("- text:")) ?: return emptyList())
                continue
            }
            val row = rows.lastOrNull() ?: return emptyList()
            when {
                l.startsWith("  - text:") -> row.parts += (scalar(l.removePrefix("  - text:")) ?: return emptyList()) to null
                l.startsWith("    start_ms:") -> l.removePrefix("    start_ms:").trim().toDoubleOrNull()?.let { t ->
                    if (row.parts.isNotEmpty()) row.parts[row.parts.size - 1] = row.parts.last().first to t.toLong()
                }
                l.startsWith("  start_ms:") -> row.t = l.removePrefix("  start_ms:").trim().toDoubleOrNull()?.toLong()
                l.startsWith("  end_ms:") -> row.end = l.removePrefix("  end_ms:").trim().toDoubleOrNull()?.toLong()
                "text:" in l || ':' !in l -> return emptyList() // a wrapped line: not something we can read safely
            }
        }
        if (rows.none { it.parts.size > 1 }) return emptyList()
        val out = ArrayList<LLine>()
        var lastEnd: Long? = null
        for (r in rows) {
            val t = r.t ?: return emptyList()
            // A long pause between lines: the dots, not the old line.
            lastEnd?.let { if (t - it > 5000) out += LLine(it, "") }
            lastEnd = r.end
            val text = r.text.trim()
            // Where each piece starts in the line (a word can come in several pieces).
            var at = 0
            val starts = ArrayList<Pair<Int, Long>>()
            for ((p0, pt) in r.parts) {
                val p = p0.trim()
                val i = if (p.isEmpty() || pt == null) -1 else text.indexOf(p, at)
                if (i >= 0) {
                    starts += i to pt!!
                    at = i + p.length
                }
            }
            val words = text.split(SPACES).filter { it.isNotEmpty() }
            val ws = ArrayList<Long>()
            var from = 0
            for (w in words) {
                val a = text.indexOf(w, from).coerceAtLeast(from)
                from = a + w.length
                (starts.firstOrNull { it.first in a until from } ?: starts.lastOrNull { it.first < a })?.let { ws += it.second }
            }
            out += LLine(t, text, if (ws.size != words.size || starts.size < 2 && ws.size > 1) emptyList() else ws)
        }
        return out
    }

    /** "latin" if the words are mostly in English letters, otherwise "native" (Tamil, Hindi, Japanese…). */
    fun scriptOf(text: String): String {
        var latin = 0
        var other = 0
        for (c in text) {
            if (!c.isLetter()) continue
            if (c in 'a'..'z' || c in 'A'..'Z' || c in 'À'..'ɏ') latin++ else other++
        }
        return if (other * 10 > (latin + other) * 3) "native" else "latin"
    }

    private val LANGUAGES = listOf(
        "ta" to '\u0B80'..'\u0BFF', "te" to '\u0C00'..'\u0C7F', "kn" to '\u0C80'..'\u0CFF', "ml" to '\u0D00'..'\u0D7F', "hi" to '\u0900'..'\u097F',
        "bn" to '\u0980'..'\u09FF', "pa" to '\u0A00'..'\u0A7F', "gu" to '\u0A80'..'\u0AFF', "ko" to '\uAC00'..'\uD7A3', "ja" to '\u3041'..'\u30FF',
        "zh" to '\u4E00'..'\u9FFF', "ar" to '\u0600'..'\u06FF', "ru" to '\u0400'..'\u04FF',
    )

    /** The language of a text, as far as its letters tell ("" for English letters). */
    fun languageOf(text: String): String {
        val n = IntArray(LANGUAGES.size)
        for (c in text) {
            if (c < '\u0400') continue
            val i = LANGUAGES.indexOfFirst { c in it.second }
            if (i >= 0) n[i]++
        }
        val i = n.indices.maxByOrNull { n[it] } ?: 0
        return if (n[i] == 0 || scriptOf(text) == "latin") "" else LANGUAGES[i].first
    }
}
