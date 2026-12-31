package com.nortch.music.words

// The greeting at the top: "Hi (name) ><". Text faces that blink and dance. (Windows: faces.js.)

/** A face, and how it looks for a moment now and then (a blink). */
val FACES = mapOf(
    "hi" to ("><" to "\"-\""), "morning" to ("(˶ᵔ ᵕ ᵔ˶)" to "(˶- ᵕ -˶)"), "late" to ("(¬_¬)" to "(-_-)"), "missed" to ("(｡•́︿•̀｡)" to "(｡-︿-｡)"),
    "offline" to ("(╥﹏╥)" to "(-﹏-)"), "love" to ("(づ｡◕‿‿◕｡)づ ♡" to "(づ｡-‿‿-｡)づ ♡"), "dance" to ("┌(^-^)┘" to "└(^-^)┐"),
    "liked" to ("(♡‿♡)" to "(-‿-)"), "night" to ("(-_-) zZ" to "(-_-) Zz"), "nolyrics" to ("¯\\_(ツ)_/¯" to "¯\\_(ツ)_/¯"), "cool" to ("(⌐■_■)" to "( •_•)"),
    "hug" to ("(づ ◕‿◕)づ ♥" to "(づ -‿-)づ ♥"), "kiss" to ("(ᵔ ᵕ ᵔ)~♥" to "(- ᵕ -)~♥"), "cute" to ("(˶•ω•˶)♡" to "(˶-ω-˶)♡"), "hearts" to ("♡(♥‿♥)♡" to "♥(-‿-)♥"),
    "happy" to ("♡(≧◡≦)♡" to "♥(≧◡≦)♥"), "shy" to ("(˶♡ω♡˶)" to "(˶-ω-˶)"), "sings" to ("♪(♡◡♡)♪" to "♪(-◡-)♪"),
)
/** Tapping goes through these. */
val TAPS = listOf(">.<", "(˶˃ ᵕ ˂˶)", "(♡‿♡)", "(≧◡≦)", "><")
/** For whoever somebody made something special for: more, and with hearts. */
val DEAR = listOf("hug", "shy", "hearts", "cute", "liked", "kiss", "happy", "sings")
val DEAR_TAPS = listOf("(˶♡ω♡˶)", "(づ ◕‿◕)づ ♥", "♡(♥‿♥)♡", "(ᵔ ᵕ ᵔ)~♥", "♡(≧◡≦)♡", "(˶•ω•˶)♡", "♪(♡◡♡)♪", ">.< ♥")

/** What something special starts with. Whoever makes it changes the words. */
val SWEET = listOf(
    "Hiiii {name} 💕", "Youuu and only youuu ♡", "You and onlyyy you, {name} 💗", "Heyyy cutieee 🌸", "Did you eat, {name}? 🥺", "Miss youuu {name} 💞",
    "Smileee for me, {name} ♡", "My favourite person is hereee 💖", "Always youuu. Only youuu ♡", "This whole app is for youuu 💝", "You, you and onlyyy you 🌷", "Good songs for my {name} 🎀",
)
val SWEET_DAYS = listOf("01-01" to "Happy New Yearrr {name} 🎉💕 You and only you", "" to "Happy birthdayyy my {name} 🎂💗 You and only you")
const val LETTER = "Happy New Year, {name} 💕\n\nI made this for you.\nEvery song in here, I put in for youuu.\n\nWhen you're happy, play one.\nWhen you miss me, play two.\n\nThis year and every year:\nyou and only you ♡"

data class Greeting(val text: String, val name: String, val face: String, val special: Boolean = false)

/** [days]: "02-14" and her words for that day; [hellos]: her own greetings; [n]: changes every time the app opens. */
fun greeting(name: String, hour: Int, online: Boolean = true, away: Double = 0.0, nick: String = "", hellos: List<String> = emptyList(), days: List<Pair<String, String>> = emptyList(), today: String = "", n: Int = 0): Greeting {
    val who = nick.ifEmpty { name }
    val day = days.firstOrNull { it.first == today && it.second.isNotEmpty() }
    val own = hellos.filter { it.isNotBlank() }
    return when {
        !online -> Greeting("No internet,", who, "offline")
        // (Her own words carry the name where she's meant to be named, or not at all.)
        day != null -> Greeting(day.second.replace("{name}", who), "", "hearts", true)
        away >= 3 -> Greeting("I missed you", who, "missed")
        own.isNotEmpty() && n % 4 != 3 -> Greeting(own[(n - n / 4) % own.size].replace("{name}", who), "", DEAR[n % DEAR.size])
        hour < 5 -> Greeting("Still awake,", who, "late")
        hour < 11 && n % 3 != 2 -> Greeting("Good morning", who, "morning")
        n % 3 == 1 -> Greeting(if (hour < 17) (if (hour < 11) "Good morning" else "Good afternoon") else "Good evening", who, if (hour < 11) "morning" else "hi")
        else -> Greeting("Hi", who, "hi")
    }
}
