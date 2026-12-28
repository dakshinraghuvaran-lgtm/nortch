package com.nortch.two

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

// Days, codes and questions: only sums, no Android. A day is always "2026-12-28".

private val UTC = TimeZone.getTimeZone("UTC")
private fun cal(day: String): Calendar? {
    val p = day.split('-').mapNotNull(String::toIntOrNull)
    if (p.size != 3 || p[1] !in 1..12 || p[2] !in 1..31) return null
    return Calendar.getInstance(UTC).apply { clear(); set(p[0], p[1] - 1, p[2]) }
}
private fun str(c: Calendar) = String.format(Locale.ROOT, "%04d-%02d-%02d", c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH))

/** The day it is here. */
fun today(at: Long = System.currentTimeMillis()): String = str(Calendar.getInstance().apply { timeInMillis = at })
/** Days since 1970, for counting. */
fun number(day: String): Long? = cal(day)?.let { Math.floorDiv(it.timeInMillis, 86_400_000L) }
fun dayOf(utcMs: Long): String = str(Calendar.getInstance(UTC).apply { timeInMillis = utcMs })
fun msOf(day: String): Long? = cal(day)?.timeInMillis
fun between(from: String, to: String): Long? { val a = number(from); val b = number(to); return if (a == null || b == null) null else b - a }
fun plus(day: String, n: Int): String = cal(day)?.let { it.add(Calendar.DAY_OF_MONTH, n); str(it) } ?: day

private fun form(p: String) = SimpleDateFormat(p, Locale.ENGLISH).apply { timeZone = UTC }
fun long(day: String): String = cal(day)?.let { form("d MMMM yyyy").format(it.time) } ?: day
fun short(day: String, now: String = today()): String = cal(day)?.let { form(if (day.take(4) == now.take(4)) "d MMM" else "d MMM yyyy").format(it.time) } ?: day
fun weekday(day: String): String = cal(day)?.let { form("EEEE, d MMMM").format(it.time) } ?: day
fun month(day: String): String = cal(day)?.let { form("MMMM").format(it.time) } ?: day
/** "just now", "5 min ago", "yesterday", "3 Dec". */
fun ago(at: Long, now: Long = System.currentTimeMillis()): String {
    val m = (now - at) / 60_000
    val d = between(today(at), today(now)) ?: 0
    return when { m < 1 -> "just now"; m < 60 -> "$m min ago"; d <= 0L || m < 180 -> "${m / 60} h ago"; d == 1L -> "yesterday"; d < 7 -> "$d days ago"; else -> short(today(at), today(now)) }
}
fun count(n: Long): String = String.format(Locale.ENGLISH, "%,d", n)
fun many(n: Long, one: String, more: String = one + "s") = "${count(n)} ${if (n == 1L) one else more}"

/** The same date this year or next (29 February is kept on the 28th in other years). */
fun next(day: String, now: String): String {
    val c = cal(day) ?: return day
    val n = cal(now) ?: return day
    fun on(y: Int): String { val leap = y % 4 == 0 && (y % 100 != 0 || y % 400 == 0); val m = c.get(Calendar.MONTH) + 1; val d = c.get(Calendar.DAY_OF_MONTH); return String.format(Locale.ROOT, "%04d-%02d-%02d", y, m, if (m == 2 && d == 29 && !leap) 28 else d) }
    val y = n.get(Calendar.YEAR)
    return on(y).takeIf { it >= now } ?: on(y + 1)
}

/** "2 years, 10 months, 14 days". */
fun span(from: String, to: String): String {
    val a = cal(from) ?: return ""
    val b = cal(to) ?: return ""
    if (b.before(a)) return ""
    var m = (b.get(Calendar.YEAR) - a.get(Calendar.YEAR)) * 12 + b.get(Calendar.MONTH) - a.get(Calendar.MONTH)
    fun at(k: Int) = (a.clone() as Calendar).apply { add(Calendar.MONTH, k) }
    if (at(m).after(b)) m--
    val d = (b.timeInMillis - at(m).timeInMillis) / 86_400_000
    return listOfNotNull((m / 12L).takeIf { it > 0 }?.let { many(it, "year") }, (m % 12L).takeIf { it > 0 }?.let { many(it, "month") }, d.takeIf { it > 0 || m == 0 }?.let { many(it, "day") }).joinToString(", ")
}

/** What's worth waiting for: a round number of days, or another year, whichever is first. */
class Soon(val name: String, val day: String, val left: Long)
fun milestone(since: String, now: String): Soon? {
    val n = between(since, now) ?: return null
    if (n < 0) return null
    val step = if (n < 100) (if (n < 30) 30 - n else if (n < 50) 50 - n else 100 - n) else 100 - n % 100
    val round = Soon("${count(n + step)} days", plus(now, step.toInt()), step)
    var y = next(since, now)
    if (y == now) y = next(since, plus(now, 1))
    val years = y.take(4).toLong() - since.take(4).toLong()
    val year = Soon(many(years, "year"), y, between(now, y)!!)
    return if (years > 0 && year.left <= round.left) year else round
}
/** Is today itself such a day? */
fun big(since: String, now: String): String? {
    val n = between(since, now) ?: return null
    if (n <= 0) return null
    val years = now.take(4).toLong() - since.take(4).toLong()
    return if (years > 0 && next(since, now) == now) "${many(years, "year")} today" else if (n % 100 == 0L || n == 30L || n == 50L) "${count(n)} days today" else null
}

/* ---------------- the code for two ---------------- */

/** No letters that look like others. */
private const val LETTERS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
fun newCode(rnd: java.util.Random = java.security.SecureRandom()) = String(CharArray(10) { LETTERS[rnd.nextInt(LETTERS.length)] })
fun showCode(c: String) = if (c.length == 10) c.take(5) + " " + c.drop(5) else c
/** What someone typed (or pasted with a whole message around it). */
fun readCode(t: String): String {
    val up = t.uppercase(Locale.ROOT)
    Regex("(?<![A-Z0-9])([A-HJ-NP-Z2-9]{5})[ -]?([A-HJ-NP-Z2-9]{5})(?![A-Z0-9])").findAll(up).lastOrNull()?.let { return it.groupValues[1] + it.groupValues[2] }
    return up.filter { it in LETTERS }.take(10)
}

/* ---------------- a question a day ---------------- */

/** Everyone's own order, and none comes back before all have been. */
fun questionFor(day: String, pair: String, all: List<String> = QUESTIONS): String {
    val n = all.size
    var step = 37
    while (gcd(step, n) != 1) step++
    return all[Math.floorMod((number(day) ?: 0) * step + pair.fold(7) { h, c -> h * 31 + c.code }.toLong(), n.toLong()).toInt()]
}
private fun gcd(a: Int, b: Int): Int = if (b == 0) a else gcd(b, a % b)

/* ---------------- how you feel ---------------- */

/** A text face, and what it means. */
val FACES = listOf(
    "^_^" to "happy", "><" to "excited", "♡_♡" to "in love", "-_-" to "sleepy", "T_T" to "sad", "u_u" to "calm",
    "o_o" to "surprised", ">_>" to "bored", "x_x" to "tired", "'n'" to "missing you", ">:(" to "grumpy", "^o^" to "silly",
)
fun feels(face: String) = FACES.firstOrNull { it.first == face }?.second.orEmpty()
fun blink(face: String) = when (face) { "^_^", "^o^" -> "-_-"; "><" -> "\"-\""; "♡_♡", "o_o", "u_u", "T_T" -> "-_-"; "'n'" -> "-n-"; else -> face }
