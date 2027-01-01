package com.nortch.music.words

/*
 * What a song is really called. Files from the web carry their site, their quality and the words of a
 * video in their names and tags: "y2mate.com - Maari 2 - Rowdy Baby Lyric Video_320kbps",
 * "Hukum(PagalWorld.com.sb)", "01 - Hukum - MassTamilan.dev". Here they get their own name back.
 * (The Windows app does the same: names.js. Both are checked with music/cloud/name-check.json.)
 */

private val I = RegexOption.IGNORE_CASE
private const val TLD = "com|net|org|in|dev|io|co|info|biz|cc|fm|app|pro|xyz|site|online|club|mobi|pk|ws|link|sb|pw|guru|ru|vip|icu|asia|ph|lk|ai|gg|to|me|is|la|cx|ac|tv|nu|cam|fun|download|center|store|space|website|rocks|world|zone"
/** An address, with what ends like one. (Not "feat.Me" or "Mr.In".) */
private const val ADDRESS = "(?:https?://)?(?:www\\.)?(?!(?:feat|ft|vol|mr|mrs|ms|dr|st|vs|pt|no)\\.)[a-z0-9]{2,}(?:\\.[a-z0-9]+)*\\.(?:$TLD)\\b(?:\\.[a-z]{2,3}\\b)?(?:/\\S*)?"
private const val SITES = "mass\\s?tamil(?:an|a)|isai\\s?mini|star\\s?musiq|pagal+i?\\s?world|tamil\\s?(?:wire|tunes|anda|dada|joy|mp3\\s?world)|friends\\s?tamil|kutty\\s?(?:web|wap)|sen\\s?songs|naa\\s?songs|dj\\s?punjab|mr-?\\s?jatt|download\\s?ming|songs\\.?pk|pendu\\s?jatt|" +
    "y2mate|y2meta|yt[1-9]s|yt\\s?mp3|savefrom|savetube|snap\\s?tube|snapsave|snapinsta|vidmate|tubidy|mp3\\s?juices?|mp3skull|mp3paw|mp3quack|savemp3|spotify\\s?down(?:loader)?|spoti\\s?down(?:loader)?|spot\\s?down(?:loader)?|spotdl|spowload|spotmate|onlymp3|tomp3|320ytmp3|myfreemp3|9xtunes|wapking|web\\s?music|teluguwap|atozmp3|keepvid|flvto|genyoutube|genyt|ssyoutube|clipconverter|tunefab|muzmo|hitmo|zaycev"
private const val SITE = "(?:$ADDRESS|\\b(?:$SITES)(?:\\s?mp3)?(?:\\.[a-z0-9]{2,8})*\\b)"
private const val OPEN = "[(\\[{]"
private const val SHUT = "[)\\]}]"
private const val IN = "[^()\\[\\]{}]*"
private val SITE_IN = Regex("\\s*$OPEN$IN$SITE$IN(?:$SHUT|$)", I)
private val SITE_OUT = Regex("(?:\\s*[-\u2013\u2014|~_:@\u2022]+\\s*|\\s+|^)(?:download(?:ed)?\\s+)?(?:(?:from|by|via|at)\\s+)?$SITE", I)
private val TITLE_FIRST = Regex("^\\W*spot", I)

private const val RATE = "(?:320|256|192|160|128|112|96|64|48)"
private val QUALITY_IN = Regex("\\s*$OPEN$IN(?<![a-z0-9])(?:$RATE\\s*k(?:b[p/]?s)?|(?:mp3|m4a|aac|flac|opus|webm)(?:_\\w+)?|h[qd]|uhd|[48]k|1080p|720p|cd\\s?rip|web\\s?rip|lossless|vbr|cbr|hi-?res)(?![a-z0-9])$IN$SHUT", I)
private val QUALITY_OUT = Regex("(?<=.)[\\s_\\-\u2013|]+(?:(?:mp3|m4a|aac|flac|opus|webm)[\\s_]+)?(?:$RATE\\s*k(?:b[p/]?s)?|hq|hd|uhd|[48]k|1080p|720p)\\s*$", I)
/** What a video's number looks like in a file's name: "[W2KQ9SQ-Pxw]". */
private val VIDEO_ID = Regex("\\s*[\\[(](?=[^\\])]*(?:\\d|[a-z][A-Z]|_))[A-Za-z0-9_-]{11}[\\])]\\s*$")
private val VIDEO_IN = Regex("\\s*$OPEN(?!\\s*(?:from|feat|ft|with)\\b)$IN\\b(?:official|lyrics?|lyrical|video|audio|visuali[sz]er|m/?v|full song)\\b$IN$SHUT", I)
private const val CLIP = "(?:(?:official|full|music|lyrics?|lyrical|hd|4k|video|audio)\\s+)+(?:video|audio|song|lyrics?|visuali[sz]er|mv)(?:\\s+songs?)?|(?:video|audio|lyrical|full)\\s+songs?|(?:with\\s+|official\\s+)?lyrics|lyrical|visuali[sz]er"
private val CLIP_OUT = Regex("(?<=[^\\s\\-\u2013|:])(?:\\s*[-\u2013|:]\\s*|\\s+)(?:$CLIP)\\s*$", I)
private val CLIP_LAST = Regex("(?<=[^\\s\\-\u2013|:])(?:\\s*[-\u2013|:]\\s*|\\s+)(?:video|audio)\\s*$", I)
private val NUMBER = Regex("^(?:\\d-)?\\d{1,3}\\s*[.)\\-\u2013_]+\\s+(?=\\D)|^0\\d\\s*[.)\\-\u2013_]*\\s*(?=\\p{L})|^\\d{2}[.)\\-\u2013_](?=\\p{L})")
private val EDGE = Regex("^(?:[\\s\\-\u2013\u2014|~_:,\u2022]+|\\.(?!\\.)\\s*)(?=.)|[\\s\\-\u2013\u2014|~_:,\u2022]+$|$OPEN\\s*$SHUT")
private val NOBODY = Regex("^<?(?:unknown|unbekannt|various|untitled|undefined|null|none|n/a|artist|album|title)(?:\\s+(?:artists?|albums?|titles?))?>?$", I)
private val NOTHING = Regex("^(?:track|audio|song|title|untitled|aud|rec|recording|videoplayback|music|unknown|<unknown>)[\\s_-]*[\\d\\s_-]*(?:wa\\d+)?$", I)
/** Only names with one of these need a closer look. */
private val ODD = Regex("[._|~\\[({&@]|^\\W|^\\d|\\d\\s*k\\b|kb[p/]s|lyric|video|audio|unknown|various|official|visuali|song|mp3|tamil|musiq|pagal|\\b(?:h[dq]|4k)\\s*$|\\s{2}|[-\u2013|:]\\s*$", I)
private val SPACES = Regex("\\s+")

private fun letters(s: String) = if ('&' !in s) s else s.replace("&quot;", "\"").replace("&#039;", "'").replace("&#39;", "'").replace("&apos;", "'").replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&")
private fun Regex.out(s: String, by: String = ""): String { var t = s; for (i in 0..3) { val n = replace(t, by); if (n == t || n.isBlank()) return t; t = n }; return t }
private fun unsite(s: String): String {
    var t = SITE_IN.replace(s, "")
    if (t.contains('.') || Regex(SITES, I).containsMatchIn(t)) t = SITE_OUT.replace(t, " ")
    return t
}
private fun tidy(s: String) = EDGE.out(SPACES.replace(s, " ").trim()).trim()

/** A name from a file's tags, without what sites add: "Leo - MassTamilan.dev" → "Leo". Empty when there's nothing else in it. */
fun cleanTag(s: String?): String {
    val t = letters(s.orEmpty()).trim()
    if (!ODD.containsMatchIn(t)) return t
    return tidy(QUALITY_OUT.out(QUALITY_IN.out(unsite(t)))).let { if (NOBODY.matches(it)) "" else it }
}
/** A song's own name: also without "(Official Video)", "Lyric Video", "01 - ". */
fun cleanTitle(s: String?): String {
    val t = cleanTag(s)
    if (!ODD.containsMatchIn(t)) return t
    val n = VIDEO_IN.out(NUMBER.out(t))
    return tidy(CLIP_OUT.out(if ('|' in n) n.split('|').map { tidy(CLIP_OUT.out(it)) }.firstOrNull { it.isNotEmpty() } ?: n else n)).ifEmpty { t }
}
/** A name that says nothing: "Track 01", "AUD-20240101-WA0003". */
fun nameless(s: String) = s.isBlank() || NOTHING.matches(s.trim())

/** Many people's favourites: who of "a - b" sings is known before the library is. */
private val STARS by lazy { ("anirudh ravichander,anirudh,a r rahman,ar rahman,harris jayaraj,yuvan shankar raja,yuvan,ilaiyaraaja,ilayaraja,g v prakash,g v prakash kumar,gv prakash,santhosh narayanan,sid sriram,d imman,hiphop tamizha,vijay antony,devi sri prasad,dsp,thaman s,thaman,sai abhyankkar,sean roldan," +
    "shreya ghoshal,chinmayi,s p balasubrahmanyam,spb,k j yesudas,s janaki,k s chithra,hariharan,shankar mahadevan,karthik,benny dayal,dhanush,vijay,jonita gandhi,andrea jeremiah,shakthisree gopalan,pradeep kumar,haricharan,vidyasagar,deva,m s viswanathan,arijit singh,pritam,atif aslam,neha kakkar,anuv jain,ap dhillon," +
    "ed sheeran,taylor swift,the weeknd,justin bieber,billie eilish,ariana grande,bruno mars,dua lipa,drake,eminem,rihanna,adele,coldplay,maroon 5,imagine dragons,one direction,charlie puth,shawn mendes,selena gomez,olivia rodrigo,harry styles,post malone,sabrina carpenter,lady gaga,katy perry,sia,alan walker,marshmello,the chainsmokers,onerepublic,linkin park,bts,blackpink,twice,stray kids,newjeans,sza,doja cat,miley cyrus,sam smith,passenger,rema,lana del rey,michael jackson,queen,the beatles").split(",").toHashSet() }
fun star(name: String) = plain(name) in STARS

/** "03 - Anirudh - Hukum (Official Audio) [320kbps].mp3" → title and singer, for files without tags. [known]: is that one a singer? */
fun fromFileName(name: String, known: (String) -> Boolean = ::star): Pair<String, String> {
    var s = letters(name.replace(Regex("\\.(?:mp3|m4a|mp4|aac|ogg|oga|opus|flac|wav|wma|webm|mka)$", I), "")).replace("%20", " ")
    val first = TITLE_FIRST.containsMatchIn(s)
    s = VIDEO_ID.replace(s, "")
    s = unsite(s.replace(Regex("_(?=\\s*-|-)|(?<=-)_"), " ")).replace('_', ' ')
    s = QUALITY_OUT.out(QUALITY_IN.out(SPACES.replace(s, " ").trim()))
    // "Naa-Ready", "KannaanaKanney": the spaces got lost.
    if (' ' !in s.trim()) s = s.replace(Regex("(?<=\\p{L})[-+.](?=\\p{L}{2})|(?<=\\d)[-+](?=\\p{L})"), " ").let { if (' ' in it || it.length < 9) it else it.replace(Regex("(?<=\\p{Ll}{2})(?=\\p{Lu}\\p{Ll})"), " ") }
    s = CLIP_LAST.out(CLIP_OUT.out(VIDEO_IN.out(NUMBER.out(tidy(s)))))
    val parts = s.split(Regex("\\s+[-\u2013\u2014]\\s+")).map(::tidy).filter { it.isNotEmpty() }.let { l -> l.filterIndexed { i, p -> i > 0 && i == l.lastIndex || p.any { it.isLetter() } } }
    fun sings(p: String) = known(p) || singers(p.replace(" & ", ", ")).any(known)
    val t = when {
        parts.isEmpty() -> tidy(s).ifEmpty { name } to ""
        parts.size == 1 -> parts[0] to ""
        sings(parts.last()) && !sings(parts[0]) || first && parts.size == 2 && !sings(parts[0]) -> parts.dropLast(1).joinToString(" - ") to parts.last()
        parts.size > 2 && sings(parts[0]) -> parts.last() to parts[0]
        else -> parts.drop(1).joinToString(" - ") to parts[0]
    }
    return cleanTitle(t.first).ifEmpty { t.first } to cleanTag(t.second)
}

/** A song's title and singer the way they're shown, from what its tags say. */
fun properly(title: String, artist: String, known: (String) -> Boolean = ::star): Pair<String, String> {
    val t = cleanTitle(title).ifEmpty { title.trim() }
    val a = cleanTag(artist)
    if (" - " !in t) return t to a
    // "Ed Sheeran - Perfect": the singer got into the title. ("Hukum - Thalaivar Alappara" has its own dash.)
    if (a.isEmpty()) return fromFileName(t, known).takeIf { known(it.second) || singers(it.second).any(known) } ?: (t to a)
    val who = singers(a).mapTo(HashSet(), ::plain) + plain(a)
    val (x, y) = t.substringBefore(" - ") to t.substringAfter(" - ")
    return (if (plain(x) in who) y else if (plain(y) in who) x else t) to a
}
