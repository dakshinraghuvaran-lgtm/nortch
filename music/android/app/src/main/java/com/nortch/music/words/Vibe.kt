package com.nortch.music.words

// What kind of song it is, for the figure that dances to it: love | fire | party | sad | calm, or ""
// when nothing says so (then it listens). From its genre, its names and its words, in English, Tamil
// and Hindi. (Windows: vibe.js; both are checked with music/cloud/vibe-check.json.)

val VIBES = listOf("love", "fire", "party", "calm", "sad")

private val FIRE = Regex("phonk|\\bfunk\\b|montagem|automotivo|mandel[aã]o|mtg\\b|brazil(ian)? (funk|phonk)|\\b(drift|drill|trap|rap|hip[ -]?hop|metal|hardcore|dubstep|hard ?style|rage|beast|villain|gangsta|war|fire song|mass|theri|veriya|sambavam|thara local|maari|rowdy|sigma)\\b|\\b(bgm|theme)\\b.*\\b(mass|rage|villain|hero|war)\\b|தெறி|மாஸ்|சம்பவம்", RegexOption.IGNORE_CASE)
private val LOVE = Regex("\\b(love|romance|romantic|kaa?dha?l\\w*|kaa?thal\\w*|ishq\\w*|pyaa?r\\w*|mohabbat\\w*|aashiqu?i\\w*|valentine|kanmani|anbe|anbae|uyire|uyirae|nenj\\w+|idhayam|dil|sanam|jaana?|heart|hearts|kiss|crush|darling|sweetheart|perfect|my girl|sollitalea)\\b|காதல்|அன்பே|உயிரே|நெஞ்ச|இதய|கண்மணி|प्यार|इश्क|मोहब्बत|दिल", RegexOption.IGNORE_CASE)
private val PARTY = Regex("\\b(party|dance|disco|edm|house|club|kuthu\\w*|koothu\\w*|gaana|gana|folk|item|remix|dj|bhangra|garba|dandiya|festival|celebration|dappankuthu|jolly|galatta|kacheri|kalakki)\\b|குத்து|கானா|ஆட்டம்", RegexOption.IGNORE_CASE)
private val CALM = Regex("\\b(lo-?fi|chill\\w*|acoustic|ambient|piano|instrumental|sleep|rain|slowed|melody|carnatic|classical|lullaby|soft|thaalaattu|thalattu|devotional|bhajan)\\b|தாலாட்டு", RegexOption.IGNORE_CASE)
private val SAD = Regex("\\b(sad|lonely|alone|cry|crying|tears?|broken|goodbye|breakup|heartbreak|judaa?i|bewafa|soga\\w*|kanneer|pirivu|valiye|missing you|without you)\\b|கண்ணீர்|பிரிவு|வலியே|சோக", RegexOption.IGNORE_CASE)

/** Words that make a song a love song when they come often. */
private val FOND = Regex("\\b(love|loves|loving|lover|baby|heart|kiss|darling|forever|beautiful|hold me|my dear|kaa?dha?l\\w*|kaa?thal\\w*|anb(u|e|ae|il)\\b|uyir\\w*|nenj\\w*|idhaya\\w*|kanm\\w+|kannae|azhag\\w*|ishq\\w*|pyaa?r\\w*|dil|jaana?|sanam|mohabbat\\w*|saath)\\b|காதல|அன்ப|உயிர|நெஞ்ச|இதய|கண்மண|அழக|முத்த|प्यार|इश्क|दिल|जान", RegexOption.IGNORE_CASE)
private val HURT = Regex("\\b(cry|crying|tears?|goodbye|lonely|alone|broken|hurts?|miss you|lost you|without you|kanneer|pirivu|vali|tanha\\w*|judaa?i)\\b|கண்ணீர|பிரிவ|வலி|தனிமை|तन्हा|आँसू|जुदा", RegexOption.IGNORE_CASE)

/** [words]: its lyrics, when they're known. */
fun vibeOf(title: String, artist: String, album: String, genre: String, words: String = ""): String {
    // (What it's called counts more than what it's filed under.)
    val names = "$title $album"
    if (FIRE.containsMatchIn("$names $genre $artist")) return "fire"
    if (SAD.containsMatchIn("$title $genre")) return "sad"
    if (LOVE.containsMatchIn("$title $genre")) return "love"
    if (PARTY.containsMatchIn("$title $genre")) return "party"
    val n = words.split(Regex("\\s+")).size
    if (n > 30) {
        val dear = FOND.findAll(words).count() * 100f / n
        val hurt = HURT.findAll(words).count() * 100f / n
        if (hurt > 1.6f && hurt > dear) return "sad"
        if (dear > 1.5f) return "love"
    }
    return if (CALM.containsMatchIn("$title $genre")) "calm" else ""
}
