package com.nortch.app.lyrics

import com.anyascii.AnyAscii

/*
 * Lyrics in English letters, for the scripts Translit doesn't do (that one is for the Indian
 * ones): Korean, Japanese, Chinese, Russian, Greek, Arabic, Thai… (the Windows app's
 * romanize.rs). Korean follows how it's sung ("사랑해" → "saranghae"), the rest letter by
 * letter (AnyAscii). Japanese lines with kanji stay as they are: a phone has no way to know
 * how those are read.
 */
object Romanize {
    private fun indic(c: Char) = c in '\u0900'..'\u0D7F'
    private fun hangul(c: Char) = c in '\uAC00'..'\uD7A3'
    private fun kana(c: Char) = c in '\u3041'..'\u30FF' && c != '\u30FB'
    private fun han(c: Char) = c in '\u4E00'..'\u9FFF' || c in '\u3400'..'\u4DBF' || c == '々'

    /** Arabic, Persian, Urdu and Hebrew write few vowels. */
    private fun fewVowels(c: Char) = c in '\u0590'..'\u06FF' || c in '\u0750'..'\u077F' || c in '\uFB1D'..'\uFEFC'
    private fun latin(c: Char) = c < '\u0080' || c in '\u00C0'..'\u024F' || c in '\u1E00'..'\u1EFF'
    private fun ascii(c: Char) = AnyAscii.transliterate(c.code) ?: ""

    /** True if [text] has letters this turns into English ones. */
    fun can(text: String) = text.any { it.isLetter() && !latin(it) && !indic(it) }

    /** Is this song Japanese? (Kana somewhere: its kanji are then not Chinese.) */
    fun isJapanese(text: String) = text.any(::kana)

    /** One line in English letters, or null when there's nothing to convert or it can't be done properly. */
    fun line(text: String, japanese: Boolean): String? {
        if (!can(text)) return null
        if (japanese && text.any { kana(it) || han(it) }) return if (text.any(::han)) null else tidy(romaji(text))
        val out = StringBuilder()
        var i = 0
        fun run(f: (Char) -> Boolean): String {
            var j = i
            while (j < text.length && f(text[j])) j++
            return text.substring(i, j).also { i = j }
        }
        while (i < text.length) {
            val c = text[i]
            when {
                hangul(c) -> out.append(korean(run(::hangul)))
                han(c) -> {
                    if (out.isNotEmpty() && out.last().isLetterOrDigit()) out.append(' ')
                    out.append(run(::han).map { ascii(it).lowercase() }.joinToString(" "))
                    if (i < text.length && text[i].isLetterOrDigit()) out.append(' ')
                }
                fewVowels(c) -> out.append(semitic(run(::fewVowels)))
                latin(c) || indic(c) -> {
                    out.append(c)
                    i++
                }
                else -> {
                    out.append(ascii(c))
                    i++
                }
            }
        }
        return tidy(out.toString())
    }

    /** One space between words, and a capital to start. */
    private fun tidy(s: String): String {
        val t = s.trim().split(Regex("\\s+")).joinToString(" ")
        val i = t.indexOfFirst { it.isLetter() }
        return if (i < 0) t else t.substring(0, i) + t[i].uppercaseChar() + t.substring(i + 1)
    }

    /* ---------------- Korean ---------------- */

    private val INITIAL = listOf("g", "kk", "n", "d", "tt", "r", "m", "b", "pp", "s", "ss", "", "j", "jj", "ch", "k", "t", "p", "h")
    private val VOWEL = listOf("a", "ae", "ya", "yae", "eo", "e", "yeo", "ye", "o", "wa", "wae", "oe", "yo", "u", "wo", "we", "wi", "yu", "eu", "ui", "i")

    /** A syllable's last consonant: alone at the end; what stays and what moves when the next starts with a vowel. */
    private val FINAL = """
        .,.,. k,.,g k,.,kk k,k,s n,.,n n,n,j n,.,n t,.,d l,.,r k,l,g m,l,m l,l,b l,l,s l,l,t p,l,p l,.,r
        m,.,m p,.,b p,p,s t,.,s t,.,ss ng,ng,. t,.,j t,.,ch k,.,k t,.,t p,.,p .,.,.
    """.trim().split(Regex("\\s+")).map { f -> f.split(',').map { if (it == ".") "" else it } }

    private fun korean(word: String): String {
        val parts = word.map { val n = it.code - 0xAC00; Triple(n / 588, n % 588 / 28, n % 28) }
        val out = StringBuilder()
        var start: String? = null // what the last syllable's end made of this one's start
        parts.forEachIndexed { i, (ini, vow, fin) ->
            out.append(start ?: INITIAL[ini]).append(VOWEL[vow])
            start = null
            val (alone, stays, moves) = FINAL[fin]
            val next = parts.getOrNull(i + 1)?.first
            when {
                next == null -> out.append(alone)
                // Starts with a vowel: the consonant moves over.
                next == 11 -> {
                    out.append(stays)
                    start = moves
                }
                next == 2 && alone == "l" -> {
                    out.append('l')
                    start = "l"
                }
                // k t p soften before n and m: "입니다" → "imnida".
                next == 2 || next == 6 -> out.append(when (alone) { "k" -> "ng"; "t" -> "n"; "p" -> "m"; else -> alone })
                next == 5 && (alone == "l" || alone == "n") -> {
                    out.append('l')
                    start = "l"
                }
                next == 5 && (alone == "m" || alone == "ng") -> {
                    out.append(alone)
                    start = "n"
                }
                // An h at the end makes the next one airy: "좋다" → "jota".
                (fin == 27 || fin == 6 || fin == 15) && (next == 0 || next == 3 || next == 12) -> {
                    out.append(when (fin) { 6 -> "n"; 15 -> "l"; else -> "" })
                    start = when (next) { 0 -> "k"; 3 -> "t"; else -> "ch" }
                }
                else -> out.append(alone)
            }
        }
        return out.toString()
    }

    /* ---------------- Japanese (kana) ---------------- */

    private val KANA: Map<Char, String> = HashMap<Char, String>().apply {
        for ((k, v) in listOf(
            "あいうえお" to "a i u e o",
            "かきくけこ" to "ka ki ku ke ko",
            "がぎぐげご" to "ga gi gu ge go",
            "さしすせそ" to "sa shi su se so",
            "ざじずぜぞ" to "za ji zu ze zo",
            "たちつてと" to "ta chi tsu te to",
            "だぢづでど" to "da ji zu de do",
            "なにぬねの" to "na ni nu ne no",
            "はひふへほ" to "ha hi fu he ho",
            "ばびぶべぼ" to "ba bi bu be bo",
            "ぱぴぷぺぽ" to "pa pi pu pe po",
            "まみむめも" to "ma mi mu me mo",
            "やゆよ" to "ya yu yo",
            "らりるれろ" to "ra ri ru re ro",
            "わをんゔ" to "wa o n vu",
            "ぁぃぅぇぉ" to "a i u e o",
            "ゃゅょ" to "ya yu yo",
        )) k.toList().zip(v.split(' ')).forEach { (c, r) -> put(c, r) }
        putAll(mapOf('、' to ",", '。' to ".", '「' to "\"", '」' to "\"", '『' to "\"", '』' to "\"", '！' to "!", '？' to "?", '\u3000' to " "))
    }

    private fun romaji(text: String) = text.split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ") {
        when (it) { "は" -> "wa"; "へ" -> "e"; "を" -> "o"; else -> kanaWord(it) }
    }

    private fun kanaWord(w: String): String {
        val cs = w.map { if (it in '\u30A1'..'\u30F6') it - 0x60 else it }
        val out = StringBuilder()
        var double = false
        var i = 0
        while (i < cs.size) {
            val c = cs[i]
            if (c == 'っ') {
                double = true
                i++
                continue
            }
            if (c == 'ー') {
                out.lastOrNull()?.takeIf { it in "aiueo" }?.let { out.append(it) }
                i++
                continue
            }
            var r = KANA[c] ?: if (kana(c)) ascii(c) else c.toString()
            // きゃ → kya, しゃ → sha, ふぁ → fa
            val small = when (cs.getOrNull(i + 1)) {
                'ゃ' -> "ya"; 'ゅ' -> "yu"; 'ょ' -> "yo"; 'ぁ' -> "a"; 'ぃ' -> "i"; 'ぅ' -> "u"; 'ぇ' -> "e"; 'ぉ' -> "o"; else -> ""
            }
            if (small.isNotEmpty() && r.length > 1) {
                r = r.dropLast(1)
                r += if (small.length == 2 && r in listOf("sh", "ch", "j")) small.drop(1) else small
                i++
            }
            if (double) {
                if (r.startsWith("ch")) out.append('t') else r.firstOrNull()?.takeIf { it in 'a'..'z' }?.let { out.append(it) }
                double = false
            }
            out.append(r)
            i++
        }
        return out.toString()
    }

    /* ---------------- Arabic, Urdu, Hebrew ---------------- */

    /** Their short vowels aren't written: an "a" goes between consonants so it can be read at all. */
    private fun semitic(word: String): String {
        val out = StringBuilder()
        word.forEachIndexed { i, c ->
            val r = when (c) {
                'ا', 'أ', 'إ', 'آ', 'ى', 'ة', 'א', 'ع', 'ע' -> "a"
                'و', 'ו' -> if (i == 0) "w" else "o"
                'ي', 'ی', 'י' -> if (i == 0) "y" else "i"
                'ے', 'ۓ' -> "e"
                'ء', 'ئ', 'ؤ' -> ""
                'ں' -> "n"
                'خ', 'ח' -> "kh"
                'ش', 'ש' -> "sh"
                'چ' -> "ch"
                'غ' -> "gh"
                'ث' -> "th"
                'ذ', 'ظ' -> "z"
                'ح', 'ہ', 'ه', 'ھ', 'ה' -> "h"
                else -> ascii(c)
            }.filter { it < '\u0080' && it.isLetterOrDigit() }.lowercase()
            if (r.isEmpty()) return@forEachIndexed
            val afterConsonant = out.lastOrNull()?.let { it.isLetter() && it !in "aeiou" } == true
            if (afterConsonant && r[0] !in "aeiou") out.append('a')
            if (r == "a" && out.endsWith("a")) return@forEachIndexed
            out.append(r)
        }
        return out.toString()
    }
}
