package com.nortch.app.lyrics

/** One lyric line: when it starts (ms), its words, when each word starts, an optional second line, and the words in English letters when Romanize did them. */
data class LLine(val t: Long, val text: String, val ws: List<Long> = emptyList(), val sub: String = "", val en: String = "")
