package com.nortch.music.words

// The greeting at the top: "Hi (name) ><". Text faces that blink and dance. (Windows: faces.js.)

/** A face, and how it looks for a moment now and then (a blink). */
val FACES = mapOf(
    "hi" to ("><" to "\"-\""), "morning" to ("(˶ᵔ ᵕ ᵔ˶)" to "(˶- ᵕ -˶)"), "late" to ("(¬_¬)" to "(-_-)"), "missed" to ("(｡•́︿•̀｡)" to "(｡-︿-｡)"),
    "offline" to ("(╥﹏╥)" to "(-﹏-)"), "love" to ("(づ｡◕‿‿◕｡)づ ♡" to "(づ｡-‿‿-｡)づ ♡"), "dance" to ("♪ ┌(^-^)┘ ♪" to "♪ └(^-^)┐ ♪"),
    "liked" to ("(♡‿♡)" to "(-‿-)"), "night" to ("(-_-) zZ" to "(-_-) Zz"), "nolyrics" to ("¯\\_(ツ)_/¯" to "¯\\_(ツ)_/¯"), "cool" to ("(⌐■_■)" to "( •_•)"),
)
/** Tapping goes through these. */
val TAPS = listOf(">.<", "(˶˃ ᵕ ˂˶)", "(♡‿♡)", "(≧◡≦)", "><")

data class Greeting(val text: String, val name: String, val face: String, val special: Boolean = false)

/** [days]: "02-14" and her words for that day; [hellos]: her own greetings; [n]: changes every time the app opens. */
fun greeting(name: String, hour: Int, online: Boolean = true, away: Double = 0.0, nick: String = "", hellos: List<String> = emptyList(), days: List<Pair<String, String>> = emptyList(), today: String = "", n: Int = 0): Greeting {
    val who = nick.ifEmpty { name }
    val day = days.firstOrNull { it.first == today && it.second.isNotEmpty() }
    val own = hellos.filter { it.isNotBlank() }
    return when {
        !online -> Greeting("No internet,", who, "offline")
        // (Her own words carry the name where she's meant to be named, or not at all.)
        day != null -> Greeting(day.second.replace("{name}", who), "", "love", true)
        away >= 3 -> Greeting("I missed you", who, "missed")
        own.isNotEmpty() && n % 4 != 3 -> Greeting(own[(n - n / 4) % own.size].replace("{name}", who), "", "hi")
        hour < 5 -> Greeting("Still awake,", who, "late")
        hour < 11 && n % 3 != 2 -> Greeting("Good morning", who, "morning")
        n % 3 == 1 -> Greeting(if (hour < 17) (if (hour < 11) "Good morning" else "Good afternoon") else "Good evening", who, if (hour < 11) "morning" else "hi")
        else -> Greeting("Hi", who, "hi")
    }
}
