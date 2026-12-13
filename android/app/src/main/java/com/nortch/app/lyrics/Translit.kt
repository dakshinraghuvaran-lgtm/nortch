package com.nortch.app.lyrics

import org.json.JSONObject

/*
 * Lyrics in English letters: Tamil → Tanglish (and Hindi, Telugu, Kannada,
 * Malayalam, Bengali, Punjabi, Gujarati → their usual English-letter spelling),
 * the way Spotify shows many Indian songs. Works offline.
 *
 * A line-for-line port of the Windows app's translit.js (same learned data,
 * resources/tanglish.json), checked against it by TranslitTest.
 */
object Translit {
    private val data: Pair<Map<String, String>, Map<String, String>> by lazy {
        val text = Translit::class.java.getResourceAsStream("/tanglish.json")!!.bufferedReader(Charsets.UTF_8).use { it.readText() }
        val o = JSONObject(text)
        val r = o.getJSONObject("RULES")
        val rules = HashMap<String, String>(r.length() * 2)
        r.keys().forEach { k -> rules[k] = r.getString(k) }
        rules to parse(o.getString("LOANS"))
    }
    private val RULES get() = data.first
    private val DATA_LOANS get() = data.second

    private fun isIndic(c: Char) = c in 'ऀ'..'෿'
    private fun isTamil(c: Char) = c in '஀'..'௿'

    fun hasIndic(text: String?) = text != null && text.any(::isIndic)
    fun hasTamil(text: String?) = text != null && text.any(::isTamil)

    private val CAP = Regex("^(\\s*[\"'(¿¡]*)([a-z])")
    private fun capitalise(s: String): String {
        val m = CAP.find(s) ?: return s
        return m.groupValues[1] + m.groupValues[2].uppercase() + s.substring(m.range.last + 1)
    }

    /** One lyric line (or any text) in English letters. */
    fun toLatin(text: String): String {
        if (text.isEmpty() || !hasIndic(text)) return text
        val out = if (hasTamil(text)) tamilLine(text, "latin") else text
        val rest = Regex("[ऀ-෿‌‍]+").replace(out) { m -> indicWord(m.value) }
        return capitalise(rest)
    }

    /** Tamil in Tamil letters, with the English words in the line written in English. */
    fun toMixed(text: String): String {
        if (text.isEmpty() || !hasTamil(text)) return text
        return capitalise(tamilLine(text, "mixed"))
    }

    /* ---------------- Tamil ---------------- */

    private val VOW_IND = mapOf("அ" to "a", "ஆ" to "aa", "இ" to "i", "ஈ" to "ii", "உ" to "u", "ஊ" to "uu", "எ" to "e", "ஏ" to "ee", "ஐ" to "ai", "ஒ" to "o", "ஓ" to "oo", "ஔ" to "au")
    private val VOW_SIGN = mapOf("ா" to "aa", "ி" to "i", "ீ" to "ii", "ு" to "u", "ூ" to "uu", "ெ" to "e", "ே" to "ee", "ை" to "ai", "ொ" to "o", "ோ" to "oo", "ௌ" to "au")
    private const val T_CONS = "கஙசஜஞடணதநனபமயரறலளழவஶஷஸஹ"
    private const val PULLI = "்"
    private const val T_DIGITS = "௦௧௨௩௪௫௬௭௮௯"
    private val C_DEFAULT = mapOf(
        "க" to "k", "ங" to "ng", "ச" to "s", "ஞ" to "nj", "ட" to "d", "ண" to "n", "த" to "th", "ந" to "n", "ப" to "p", "ம" to "m", "ய" to "y",
        "ர" to "r", "ல" to "l", "வ" to "v", "ழ" to "zh", "ள" to "l", "ற" to "r", "ன" to "n", "ஜ" to "j", "ஷ" to "sh", "ஸ" to "s", "ஹ" to "h",
        "ஶ" to "sh", "ஃ" to "",
    )
    private val V_DEFAULT = mapOf("a" to "a", "aa" to "aa", "i" to "i", "ii" to "ee", "u" to "u", "uu" to "oo", "e" to "e", "ee" to "ae", "ai" to "ai", "o" to "o", "oo" to "o", "au" to "au", "" to "")

    private class Unit(val c: String? = null, val v: String = "", val ind: Boolean = false, val raw: String? = null)

    private fun tamilUnits(word: String): List<Unit> {
        val out = ArrayList<Unit>()
        val ch = word.map { it.toString() }
        var i = 0
        while (i < ch.size) {
            val c = ch[i]
            if (T_CONS.contains(c)) {
                val n = ch.getOrNull(i + 1)
                var v = "a"
                if (n == PULLI) {
                    v = ""
                    i++
                } else if (n != null && VOW_SIGN[n] != null) {
                    v = VOW_SIGN[n]!!
                    i++
                    if (ch.getOrNull(i + 1) == "ௗ") i++
                }
                out += Unit(c = c, v = v)
            } else if (VOW_IND[c] != null) out += Unit(c = null, v = VOW_IND[c]!!, ind = true)
            else if (c == "ஃ") out += Unit(c = "ஃ", v = "")
            else if (c == "‌" || c == "‍") Unit()
            else if (T_DIGITS.contains(c)) out += Unit(raw = T_DIGITS.indexOf(c).toString())
            else out += Unit(raw = c)
            i++
        }
        return out
    }

    private const val STOP = "கசடதபற"
    private const val NASAL = "ஙஞணநனம"
    private fun cls(c: String) = if (STOP.contains(c)) "S" else if (NASAL.contains(c)) "N" else "O"
    private val SOFT_KA = setOf("a", "aa", "ai", "i", "u", "ee")

    private fun rule(keys: List<String>, fallback: String?): String {
        for (k in keys) RULES[k]?.let { return it }
        return fallback ?: "undefined"
    }

    /** A Tamil word in English letters, the way most people would type it. */
    fun tamilWord(word: String): String {
        val u0 = tamilUnits(word)
        val sb = StringBuilder()
        for (i in u0.indices) {
            val u = u0[i]
            if (u.raw != null) {
                sb.append(u.raw)
                continue
            }
            val p = u0.getOrNull(i - 1)
            val n = u0.getOrNull(i + 1)
            val start = p == null || p.raw != null
            val end = if (n == null || n.raw != null) "$" else ""
            val nextIsLetter = n != null && !n.c.isNullOrEmpty() && n.raw == null
            if (!u.c.isNullOrEmpty()) {
                val prevDead = if (p != null && !p.c.isNullOrEmpty() && p.v == "") p.c else null
                val pos = if (start) "^" else if (prevDead != null) (if (prevDead == u.c) "G" else "D$prevDead") else "V"
                val posC = if (start) "^" else if (prevDead != null) (if (prevDead == u.c) "G" else "D" + cls(prevDead)) else "V"
                val dead = if (u.v == "") (if (nextIsLetter) (if (n!!.c == u.c) "+G" else "+" + n.c) else "+$") else ""
                val deadC = if (u.v == "") (if (nextIsLetter) (if (n!!.c == u.c) "+G" else "+" + cls(n.c!!)) else "+$") else ""
                val song = when {
                    u.c == "க" && pos == "V" && u.v in SOFT_KA -> "g"
                    u.c == "ற" && pos == "Dன" -> "dr"
                    u.c == "ஞ" && dead == "+ச" -> "n"
                    u.c == "ச" && pos == "Dஞ" -> "j"
                    else -> null
                }
                sb.append(
                    song ?: rule(
                        listOf(
                            "C|${u.c}|$pos|$dead|${u.v}$end",
                            "C|${u.c}|$pos|$dead",
                            "C|${u.c}|$posC|$deadC",
                            "C|${u.c}|${if (posC == "^") "^" else "x"}|${if (u.v == "") "d" else ""}",
                            "C|${u.c}",
                        ),
                        C_DEFAULT[u.c],
                    )
                )
            }
            if (u.v == "oo") sb.append("o")
            else if (u.v == "ee") sb.append(if (end.isNotEmpty()) "ae" else "e")
            else {
                val ctx = if (u.ind) "I" + (if (start) "^" else "") else u.c
                val next = if (nextIsLetter) (if (n!!.v == "") "d" else "c") else if (n != null && n.ind) "v" else ""
                sb.append(
                    rule(
                        listOf(
                            "V|${u.v}|$ctx|$end|$next",
                            "V|${u.v}|$ctx|$end",
                            "V|${u.v}|${if (u.ind) ctx else "s"}|$end",
                            "V|${u.v}|${if (u.ind) "I" else "s"}",
                            "V|${u.v}",
                        ),
                        V_DEFAULT[u.v],
                    )
                )
            }
        }
        return sb.toString()
    }

    private const val SAFE_WORDS = "லவ்=love,லவ்வர்=lover,லவ்வர்ஸ்=lovers,லவ்லி=lovely,பேபி=baby,பேபீ=baby,டார்லிங்=darling,டியர்=dear," +
        "ஹார்ட்=heart,ஹார்ட்ஸ்=hearts,கேர்ள்=girl,கேர்ல்=girl,கேர்ள்ஸ்=girls,கேர்ல்ஸ்=girls,பாய்ஸ்=boys,பியூட்டி=beauty,ப்யூட்டி=beauty," +
        "பியூட்டிஃபுல்=beautiful,ப்யூட்டிஃபுல்=beautiful,பியூட்டிபுல்=beautiful,க்யூட்=cute,கியூட்=cute,ஸ்வீட்=sweet,ஸ்வீட்டி=sweety,ஹனி=honey," +
        "கிஸ்=kiss,பார்ட்டி=party,டான்ஸ்=dance,டான்சர்=dancer,டான்சிங்=dancing,டான்ஸிங்=dancing,ஸ்டைல்=style,ஸ்டைலிஷ்=stylish,சூப்பர்=super," +
        "சூப்பர்ஸ்டார்=superstar,ஸ்டார்=star,ஸ்டார்ஸ்=stars,ஹீரோ=hero,ஹீரோயின்=heroine,ராக்=rock,ராக்ஸ்=rocks,ரவுடி=rowdy,லோக்கல்=local,லோகல்=local," +
        "மாஸ்=mass,க்ரேஸி=crazy,கிரேஸி=crazy,க்ரேசி=crazy,கிரேசி=crazy,மேஜிக்=magic,மியூசிக்=music,மியூஸிக்=music,பீட்=beat,பீட்ஸ்=beats," +
        "ஃபீல்=feel,பீல்=feel,ஃபீலிங்=feeling,பீலிங்=feeling,ஃபீலிங்ஸ்=feelings,பீலிங்ஸ்=feelings,ட்ரீம்=dream,டிரீம்=dream,ட்ரீம்ஸ்=dreams," +
        "டிரீம்ஸ்=dreams,க்வீன்=queen,குயின்=queen,கிங்=king,ஏஞ்சல்=angel,ஃப்ரெண்ட்=friend,ஃபிரண்ட்=friend,பிரண்ட்=friend,ப்ரெண்ட்=friend," +
        "ஃப்ரெண்ட்ஸ்=friends,ஃபிரண்ட்ஸ்=friends,பிரண்ட்ஸ்=friends,ப்ரெண்ட்ஸ்=friends,ஃப்ரெண்ட்ஷிப்=friendship,பிரண்ட்ஷிப்=friendship," +
        "ஹேப்பி=happy,ஹாப்பி=happy,ப்ளீஸ்=please,பிளீஸ்=please,தேங்க்ஸ்=thanks,தேங்க்=thank,ஹலோ=hello,ஹாய்=hi,ஹே=hey,ஹேய்=hey,யெஸ்=yes," +
        "ஓகே=okay,ஓக்கே=okay,செல்ஃபி=selfie,செல்பி=selfie,ஃபோன்=phone,மொபைல்=mobile,லைஃப்=life,லைப்=life,லைட்=light,லைட்ஸ்=lights," +
        "நைட்=night,டைம்=time,ஃபேஸ்=face,ஸ்மைல்=smile,லிப்ஸ்=lips,டச்=touch,மிஸ்=miss,மிஸ்ஸிங்=missing,ஸாரி=sorry,குட்=good," +
        "மார்னிங்=morning,பேட்=bad,கூல்=cool,ஹாட்=hot,ஃபயர்=fire,ப்ரிட்டி=pretty,பிரிட்டி=pretty,லேடி=lady,வேர்ல்ட்=world,சிட்டி=city," +
        "ஸ்ட்ரீட்=street,பைக்=bike,மைக்=mic,சாங்=song,சாங்ஸ்=songs,சிங்கர்=singer,ராப்=rap,ரிதம்=rhythm,ட்யூன்=tune,மெலடி=melody," +
        "ஜாலி=jolly,பர்த்டே=birthday,ட்ரெண்ட்=trend,ட்ரெண்டிங்=trending,சிங்கிள்=single,டபுள்=double,கிளாஸ்=class,க்ளாஸ்=class," +
        "காலேஜ்=college,ஸ்கூல்=school,எக்ஸாம்=exam,சான்ஸ்=chance,கிஃப்ட்=gift,கிப்ட்=gift,ரோஸ்=rose,ஃப்ளவர்=flower,கலர்=colour," +
        "கலர்ஃபுல்=colourful,போட்டோ=photo,ஃபோட்டோ=photo,வீடியோ=video,ஃபேன்=fan,ஃபேன்ஸ்=fans,க்ரஷ்=crush,டேட்=date,டேட்டிங்=dating," +
        "வைஃப்=wife,ஹஸ்பண்ட்=husband,ஃபேமிலி=family,பேமிலி=family,மம்மி=mummy,டாடி=daddy,அங்கிள்=uncle,ஆன்ட்டி=aunty,ஆண்ட்டி=aunty," +
        "பிரதர்=brother,ப்ரதர்=brother,சிஸ்டர்=sister,ப்ரோ=bro,ஃபிகர்=figure,பிகர்=figure,டென்ஷன்=tension,என்ஜாய்=enjoy,எஞ்சாய்=enjoy," +
        "ஃபன்=fun,ஃபுல்=full,ஃப்ரீ=free,ஃபைட்=fight,பவர்=power,டேஞ்சர்=danger,சிம்பிள்=simple,ஸ்மார்ட்=smart,ஹேண்ட்சம்=handsome," +
        "வெல்கம்=welcome,கமான்=come on,காட்=god,வொய்=why,திஸ்=this,வாட்=what,யூ=you,அண்ட்=and,ஆஃப்=of,இஸ்=is,இட்=it,ஜஸ்ட்=just," +
        "ஒன்லி=only,வாண்ட்=want,டோன்ட்=don't,டோண்ட்=don't,கான்ட்=can't,நெவர்=never,ஃபாரெவர்=forever,பாரெவர்=forever,டுகெதர்=together," +
        "அலோன்=alone,லோன்லி=lonely,ப்ரோக்கன்=broken,ப்ரேக்=break,பிரேக்=break,ப்ரேக்கப்=breakup,பிரேக்கப்=breakup,மூட்=mood,டுநைட்=tonight," +
        "ஷேக்=shake,மூவ்=move,ஷை=shy,லெட்ஸ்=let's,மேன்=man,யுவர்=your,யூர்=your,மைன்=mine,ஹர்=her,ஹிம்=him,ஷீ=she,கேன்=can,மேக்=make," +
        "டேக்=take,கிவ்=give,டெல்=tell,லுக்=look,மெசேஜ்=message,சாட்=chat,ஸ்டேட்டஸ்=status,இன்ஸ்டா=insta,ரீல்ஸ்=reels,ஆன்லைன்=online," +
        "ஆஃப்லைன்=offline,வைஃபை=wifi,லைக்=like,லைக்ஸ்=likes,ஷேர்=share,பிங்க்=pink,ப்ளூ=blue,ப்ளாக்=black,வைட்=white,ரெட்=red," +
        "கோல்ட்=gold,சில்வர்=silver,டைமண்ட்=diamond,மூன்=moon,ஸ்கை=sky,ரெயின்=rain,ஸ்னோ=snow,பீச்=beach,டிராவல்=travel,ஜர்னி=journey," +
        "ஹோம்=home,ரூம்=room,விண்டோ=window,ஷாப்பிங்=shopping,ட்ரெஸ்=dress,டிரஸ்=dress,ஷர்ட்=shirt,வாட்ச்=watch,மேக்கப்=makeup," +
        "லிப்ஸ்டிக்=lipstick,சாக்லேட்=chocolate,ஐஸ்கிரீம்=ice cream,கேக்=cake,பீட்சா=pizza,பர்கர்=burger,காஃபி=coffee,ஜூஸ்=juice," +
        "கிளப்=club,டிஜே=DJ,லேட்=late,வில்லன்=villain,ஆக்ஷன்=action,சீன்=scene,ஷூட்டிங்=shooting,கேமரா=camera,ஷோ=show,டிவி=TV," +
        "வின்னர்=winner,ப்ராப்ளம்=problem,பிராப்ளம்=problem,பிளான்=plan,ப்ளான்=plan,ஐடியா=idea,சீக்ரெட்=secret,சர்ப்ரைஸ்=surprise," +
        "ஷாக்=shock,ரியல்=real,ஃபேக்=fake,ட்ரூ=true,ட்ரஸ்ட்=trust,ப்ராமிஸ்=promise,பிராமிஸ்=promise,ஹக்=hug,சார்=sir,மேடம்=madam," +
        "டாக்டர்=doctor,டீச்சர்=teacher,ஆபீஸ்=office,ஆஃபீஸ்=office,வொர்க்=work,ஜாப்=job,சேலரி=salary,மனி=money,கேஷ்=cash,ரிச்=rich," +
        "வாவ்=wow,ஃபிளவர்=flower,ஃப்ளைட்=flight,ரிங்=ring,ரிங்டோன்=ringtone,ஹேர்=hair,ஐஸ்க்ரீம்=ice cream"
    private const val AMBIGUOUS_WORDS = "ஐ=I,மை=my,பை=bye,போன்=phone,கோ=go,பாய்=boy,சாரி=sorry,சில்=chill,மீ=me,ஆம்=am,இன்=in,ஆன்=on,தி=the,டு=to," +
        "ஆல்=all,சோ=so,ஒன்=one,மோர்=more,நோ=no,எவர்=ever,வீ=we,ஆர்=are,வில்=will,கால்=call,கோல்=goal,வின்=win,பாடி=body,நீட்=need," +
        "கார்=car,டே=day,ஓ=oh,ஐஸ்=eyes"

    private fun parse(s: String): Map<String, String> {
        val m = LinkedHashMap<String, String>()
        s.split(",").forEach { e ->
            val p = e.trim().split("=")
            if (p.size == 2 && p[0].isNotEmpty()) m[p[0]] = p[1]
        }
        return m
    }

    private val SAFE by lazy { parse(SAFE_WORDS) }
    private val AMBIGUOUS by lazy { parse(AMBIGUOUS_WORDS) }
    private val LOAN_SIGNS = Regex("[ஜஷஸஹஶஃ]|[கசடதபற]்$")
    private val SUFFIX_VOWELS = mapOf("" to "a", "ா" to "aa", "ி" to "i", "ீ" to "ee", "ு" to "u", "ூ" to "oo", "ெ" to "e", "ே" to "ae", "ை" to "ai", "ொ" to "o", "ோ" to "o")

    private class Hit(val en: String, val safe: Boolean)

    private fun englishFor(word: String, mode: String): Hit? {
        fun direct(w: String): Hit? {
            SAFE[w]?.let { return Hit(it, true) }
            AMBIGUOUS[w]?.let { return Hit(it, false) }
            val loan = DATA_LOANS[w]
            if (loan != null && (mode == "latin" || LOAN_SIGNS.containsMatchIn(w))) return Hit(loan, true)
            return null
        }
        direct(word)?.let { return it }
        val chars = word.map { it.toString() }
        if (word.endsWith("ஸ்") && chars.size > 3) {
            val stem = direct(chars.dropLast(2).joinToString(""))
            if (stem != null && stem.safe) return Hit(stem.en + "s", true)
        }
        val last = chars.lastOrNull() ?: return null
        val vowel: String? = if (SUFFIX_VOWELS[last] != null && last != "") last else if (T_CONS.contains(last)) "" else null
        if (vowel != null && chars.size > 2) {
            val body = if (vowel.isNotEmpty()) chars.dropLast(1) else chars
            val cons = body.lastOrNull()
            if (cons != null && T_CONS.contains(cons)) {
                val doubled = if (body.size > 2 && body[body.size - 2] == PULLI && body[body.size - 3] == cons) body.dropLast(1).joinToString("") else null
                val stems = listOfNotNull(doubled, body.joinToString("") + PULLI).filter { it.isNotEmpty() }
                for (s in stems) {
                    val stem = direct(s)
                    if (stem != null && stem.safe && s.length >= 3) return Hit("${stem.en}-${SUFFIX_VOWELS[vowel]}", true)
                }
            }
        }
        return null
    }

    private class Token(val kind: String, val text: String, val hit: Hit? = null) {
        var english = false
    }

    private val TOKEN = Regex("([஀-௿‌‍]+)|([A-Za-z][A-Za-z']*)|([\\s\\S])")

    private fun tamilLine(text: String, mode: String): String {
        val tokens = TOKEN.findAll(text).map { m ->
            when {
                m.groups[1] != null -> Token("ta", m.value, englishFor(m.value, mode))
                m.groups[2] != null -> Token("en", m.value)
                else -> Token("gap", m.value)
            }
        }.toList()
        val words = tokens.filter { it.kind != "gap" }
        val english = BooleanArray(words.size) { words[it].kind == "en" || words[it].hit?.safe == true }
        repeat(2) {
            for (i in words.indices) {
                if (english[i] || words[i].hit == null) continue
                if ((i > 0 && english[i - 1]) || (i + 1 < words.size && english[i + 1])) english[i] = true
            }
        }
        words.forEachIndexed { i, t -> t.english = english[i] && t.kind == "ta" && t.hit != null }
        val sb = StringBuilder()
        for (t in tokens) {
            sb.append(
                when {
                    t.kind != "ta" -> t.text
                    t.english -> t.hit!!.en
                    mode == "latin" -> tamilWord(t.text)
                    else -> t.text
                }
            )
        }
        return sb.toString()
    }

    /* ---------------- other Indian scripts ---------------- */

    private class Block(val base: Int, val north: Boolean)

    private val BLOCKS = listOf(
        Block(0x0900, true), Block(0x0980, true), Block(0x0A00, true), Block(0x0A80, true), Block(0x0B00, true),
        Block(0x0C00, false), Block(0x0C80, false), Block(0x0D00, false),
    )
    private val V_IND_O = mapOf(0x05 to "a", 0x06 to "aa", 0x07 to "i", 0x08 to "ee", 0x09 to "u", 0x0a to "oo", 0x0b to "ri", 0x0c to "li", 0x0d to "e", 0x0e to "e", 0x0f to "e", 0x10 to "ai", 0x11 to "o", 0x12 to "o", 0x13 to "o", 0x14 to "au")
    private val V_SIGN_O = mapOf(0x3e to "aa", 0x3f to "i", 0x40 to "ee", 0x41 to "u", 0x42 to "oo", 0x43 to "ri", 0x44 to "ri", 0x45 to "e", 0x46 to "e", 0x47 to "e", 0x48 to "ai", 0x49 to "o", 0x4a to "o", 0x4b to "o", 0x4c to "au", 0x57 to "au")
    private val CONS = mapOf(
        0x15 to "k", 0x16 to "kh", 0x17 to "g", 0x18 to "gh", 0x19 to "n",
        0x1a to "ch", 0x1b to "chh", 0x1c to "j", 0x1d to "jh", 0x1e to "n",
        0x1f to "t", 0x20 to "th", 0x21 to "d", 0x22 to "dh", 0x23 to "n",
        0x24 to "t", 0x25 to "th", 0x26 to "d", 0x27 to "dh", 0x28 to "n", 0x29 to "n",
        0x2a to "p", 0x2b to "ph", 0x2c to "b", 0x2d to "bh", 0x2e to "m",
        0x2f to "y", 0x30 to "r", 0x31 to "r", 0x32 to "l", 0x33 to "l", 0x34 to "zh", 0x35 to "v",
        0x36 to "sh", 0x37 to "sh", 0x38 to "s", 0x39 to "h",
        0x58 to "q", 0x59 to "kh", 0x5a to "gh", 0x5b to "z", 0x5c to "r", 0x5d to "rh", 0x5e to "f", 0x5f to "y",
    )
    private val CHILLU = mapOf(0x0d7a to "n", 0x0d7b to "n", 0x0d7c to "r", 0x0d7d to "l", 0x0d7e to "l", 0x0d7f to "k", 0x0d54 to "m", 0x0d55 to "y", 0x0d56 to "zh")
    private val NUKTA_MAP = mapOf("j" to "z", "ph" to "f", "k" to "q", "kh" to "kh", "g" to "gh", "d" to "r", "dh" to "rh")
    private const val NUKTA = 0x3c
    private const val VIRAMA = 0x4d
    private val VOWEL_RE = Regex("[aeiou]")

    private class Part(val text: String, val inherent: Boolean = false)

    private fun indicWord(word: String): String {
        val cps = word.codePoints().toArray()
        if (cps.isEmpty()) return word
        val block = BLOCKS.firstOrNull { cps[0] >= it.base && cps[0] < it.base + 0x80 } ?: return word
        val south = !block.north
        fun shorten(v: String) = v.replace(Regex("aa$"), "a").replace(Regex("ee$"), "i").replace(Regex("oo$"), "u")
        fun offAt(j: Int): Int = if (j in cps.indices) cps[j] - block.base else Int.MIN_VALUE

        val parts = ArrayList<Part>()
        var double = false
        var i = 0
        while (i < cps.size) {
            val cp = cps[i]
            val chillu = CHILLU[cp]
            if (chillu != null) {
                parts += Part(chillu)
                i++
                continue
            }
            val off = cp - block.base
            if (off < 0 || off >= 0x80) {
                parts += Part(String(Character.toChars(cp)))
                i++
                continue
            }
            if (block.base == 0x0A00 && off == 0x71) {
                double = true
                i++
                continue
            }
            if (block.base == 0x0A00 && off == 0x70) {
                parts += Part("n")
                i++
                continue
            }
            if (off in 0x66..0x6f) {
                parts += Part((off - 0x66).toString())
                i++
                continue
            }
            val cons = CONS[off]
            if (cons != null) {
                var c = cons
                var j = i + 1
                if (offAt(j) == NUKTA) {
                    c = NUKTA_MAP[c] ?: c
                    j++
                }
                if (south && off == 0x24) c = "th"
                if (double) {
                    c = c[0] + c
                    double = false
                }
                val nextOff = offAt(j)
                val sign = V_SIGN_O[nextOff]
                if (nextOff == VIRAMA) {
                    parts += Part(c)
                    i = j
                } else if (sign != null) {
                    parts += Part(c + sign)
                    i = j
                } else {
                    parts += Part(c, inherent = true)
                    i = j - 1
                }
                i++
                continue
            }
            val vi = V_IND_O[off]
            if (vi != null) {
                parts += Part(vi)
                i++
                continue
            }
            if (off == 0x02 || off == 0x01) {
                val nextOff = offAt(i + 1)
                parts += Part(if (nextOff in listOf(0x2a, 0x2b, 0x2c, 0x2d, 0x2e)) "m" else "n")
                i++
                continue
            }
            if (off == 0x03) {
                parts += Part("h")
                i++
                continue
            }
            i++
        }
        val syllables = parts.count { it.inherent || VOWEL_RE.containsMatchIn(it.text) }
        val sb = StringBuilder()
        parts.forEachIndexed { idx, p ->
            val last = idx == parts.size - 1
            sb.append(
                when {
                    !p.inherent -> if (last && !south) shorten(p.text) else p.text
                    last && !south && syllables > 1 -> p.text
                    else -> p.text + "a"
                }
            )
        }
        return sb.toString()
    }
}
