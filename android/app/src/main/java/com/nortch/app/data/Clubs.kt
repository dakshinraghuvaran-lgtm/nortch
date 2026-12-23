package com.nortch.app.data

/**
 * A football club's look: its colours on the island, the open panel, the accent colour, the
 * dock and a wallpaper. Only colours and Nortch's own drawings — a club's real badge is yours
 * to add from your phone (see [com.nortch.app.ui.common.ClubBadges]).
 */
data class Club(
    val id: String,
    val name: String,
    /** On the little shield. */
    val letters: String,
    val main: Int,
    val second: Int,
    val trim: Int,
    /** A plain shirt's cloth, as it looks in the shade of the open island. */
    val cloth: Int,
    /** "stripes" | "plain" | "retro" (black and white, stencil letters: the full Real Madrid design) */
    val kit: String,
    /** Bright on black: the lit tab, the music bars, the beat glow. */
    val glow: Int,
    /** For buttons and switches: white words read well on it. */
    val accent: Int,
    /** The island's thin edge, left to right. */
    val edge: List<Int>,
    val cheer: String,
    /** The light that moves behind real liquid glass. */
    val light: Int = glow,
) {
    val retro get() = kit == "retro"
}

object Clubs {
    const val OWN = "own"

    val list = listOf(
        Club(
            "realmadrid", "Real Madrid", "RM", c(0xFFFFFF), c(0x0A0A0A), c(0xC79A48), c(0x141414), "retro",
            glow = c(0xFFFFFF), accent = c(0xA87B2A), edge = listOf(c(0xFFFFFF), c(0xD9AE5B), c(0xFFFFFF)), cheer = "¡Hala Madrid!", light = c(0x8A7A58),
        ),
        Club(
            "barcelona", "Barcelona", "FCB", c(0xA50044), c(0x004D98), c(0xEDBB00), c(0x004D98), "stripes",
            glow = c(0xEDBB00), accent = c(0xC8175A), edge = listOf(c(0xE0286C), c(0x2F7FE0), c(0xE0286C)), cheer = "Visca el Barça!",
        ),
        Club(
            "mancity", "Man City", "MC", c(0x6CABDD), c(0x1C2C5B), c(0xFFFFFF), c(0x3F8CC6), "plain",
            glow = c(0x6CABDD), accent = c(0x3F8FD0), edge = listOf(c(0x6CABDD), c(0xFFFFFF), c(0x6CABDD)), cheer = "Come on City!",
        ),
        Club(
            "acmilan", "AC Milan", "ACM", c(0xFB090B), c(0x0A0A0A), c(0xFFFFFF), c(0x0A0A0A), "stripes",
            glow = c(0xFF2A2C), accent = c(0xE0181A), edge = listOf(c(0xFB090B), c(0xFFFFFF), c(0xFB090B)), cheer = "Forza Milan!",
        ),
    )

    /** The club chosen in Settings, or null. */
    fun of(s: Settings): Club? = when (s.club) {
        "" -> null
        OWN -> own(s.clubName, s.clubMain, s.clubSecond, s.clubKit)
        else -> list.firstOrNull { it.id == s.club }
    }

    /** Any other club, from its name, two colours and kit. */
    fun own(name: String, main: String, second: String, kit: String): Club {
        val a = hex(main, 0xC8102E)
        val b = hex(second, 0xFFFFFF)
        // The colour that leads (black can't, on a black island).
        val lead = if (light(a) < 0.03) b else a
        val shown = name.trim().ifEmpty { "My club" }
        return Club(
            OWN, shown, if (name.isBlank()) "FC" else initials(shown), a, b, if (light(b) > light(a)) b else c(0xFFFFFF), mix(calm(lead), 0x000000, 0.15), kit,
            glow = lift(lead, 0.16),
            accent = calm(lift(lead, 0.06)),
            edge = listOf(lift(a, 0.18), lift(b, 0.18), lift(a, 0.18)),
            cheer = "Come on ${if (shown.length <= 9) shown else initials(shown)}!",
        )
    }

    /** "Kerala Blasters FC" → "KBF", "Arsenal" → "ARS". */
    internal fun initials(name: String): String {
        val words = name.split(' ', '-', '.').filter { it.isNotBlank() }
        return (if (words.size > 1) words.joinToString("") { it.take(1) } else name.trim()).take(3).uppercase()
    }

    private fun c(rgb: Int) = (0xFF000000.toInt()) or rgb
    private fun hex(s: String, def: Int): Int = s.removePrefix("#").toIntOrNull(16)?.let { c(it and 0xFFFFFF) } ?: c(def)

    /** How light a colour looks, 0–1. */
    internal fun light(argb: Int): Double {
        fun ch(sh: Int): Double {
            val v = ((argb shr sh) and 255) / 255.0
            return if (v <= 0.03928) v / 12.92 else Math.pow((v + 0.055) / 1.055, 2.4)
        }
        return 0.2126 * ch(16) + 0.7152 * ch(8) + 0.0722 * ch(0)
    }

    private fun mix(argb: Int, to: Int, t: Double): Int {
        fun ch(sh: Int) = (((argb shr sh) and 255) * (1 - t) + ((to shr sh) and 255) * t).toInt().coerceIn(0, 255) shl sh
        return c(ch(16) or ch(8) or ch(0))
    }

    /** Light enough to see on black. */
    internal fun lift(argb: Int, least: Double): Int {
        var x = argb
        var k = 0
        while (light(x) < least && k++ < 20) x = mix(x, 0xFFFFFF, 0.1)
        return x
    }

    /** Dark enough for white words on it. */
    internal fun calm(argb: Int): Int {
        var x = argb
        var k = 0
        while (light(x) > 0.32 && k++ < 20) x = mix(x, 0x000000, 0.1)
        return x
    }
}
