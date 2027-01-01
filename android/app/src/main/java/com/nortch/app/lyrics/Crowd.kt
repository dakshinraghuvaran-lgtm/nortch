package com.nortch.app.lyrics

import kotlin.math.abs
import kotlin.math.ln

/**
 * Many people wrote down the same song: one of them along with the music video, one made mistakes,
 * most copied somebody. What most of them agree on, in words and in time, is most likely right. So
 * every answer gets a share of the votes, a line that's out of time is put where the others have it,
 * and one with the right words but another timing (the Tamil letters typed for a longer video) takes
 * the time of the best.
 */
object Crowd {
    /** When each line with words starts. (KuGou's are a little late.) */
    private fun starts(h: Hit) = h.lines.filter { it.text.isNotEmpty() }.let { l -> LongArray(l.size) { l[it].t - if (h.source == "KuGou") 180 else 0 } }

    /** One answer, with its [copies]: the same lines at the same time, but for a few. */
    private class Page(val h: Hit, copies: List<Hit>) {
        private val at = h.lines.indices.filter { h.lines[it].text.isNotEmpty() }
        val n = at.size
        /** When each line starts: where most of the copies have it. */
        val t = copies.map { starts(it) to if (official(it)) 3.0 else 1.0 }.let { all -> val half = all.sumOf { it.second } / 2; LongArray(n) { i -> middle(all.map { (t, w) -> t[i] to w }, half) } }
        val key = Array(n) { LyricFind.letters(h.lines[at[it]].text) }
        val ear = Array(n) { LyricFind.sound(h.lines[at[it]].text).take(14) }
        val much = ear.sumOf { it.length }
        /** YouTube Music's come from who sells the songs; a copy of a copy says little. */
        val weight = (if (copies.any(::official)) 3.0 else 1.0) + ln(copies.size.toDouble()) * 0.72
        fun line(i: Int) = at[i]
    }
    private fun official(h: Hit) = h.source == "YouTube Music"
    /** Answers that were copied from each other are one. */
    private fun together(hits: List<Hit>): List<Page> {
        val groups = ArrayList<Pair<LongArray, ArrayList<Hit>>>()
        for (h in hits) {
            val t = starts(h)
            val script = Lrc.scriptOf(h.lines.joinToString(" ") { it.text })
            val g = groups.firstOrNull { (o, l) -> o.size == t.size && t.indices.count { abs(t[it] - o[it]) <= 120 } >= t.size * 0.9 && Lrc.scriptOf(l[0].lines.joinToString(" ") { it.text }) == script }
            if (g != null) g.second += h else groups += t to arrayListOf(h)
        }
        return groups.map { (_, l) -> Page(l[0], l) }
    }

    /** Lines two pages both have, in order: (line of a, line of b). */
    private class Pairs(a: Page, b: Page, far: Long, /** a's times are made up. */ guess: Boolean = false) {
        val x = ArrayList<Int>()
        val y = ArrayList<Int>()
        /** How much later b's are, as a rule; how far single lines are from that; which part of the lines both have. */
        val off: Long
        val loose: Long
        val share: Double

        init {
            match(a, b) { i, j -> abs(a.t[i] - b.t[j]) <= far }
            val first = middle(x.indices.map { b.t[y[it]] - a.t[x[it]] })
            // (A line that's sung again and again: the one at the right time.)
            if (x.isNotEmpty() && !guess) match(a, b) { i, j -> abs(b.t[j] - a.t[i] - first) <= 2500 }
            val d = x.indices.map { b.t[y[it]] - a.t[x[it]] }
            off = middle(d)
            loose = middle(d.map { abs(it - off) })
            share = if (x.size < 3) 0.0 else x.size.toDouble() / minOf(a.n, b.n).coerceAtLeast(1)
        }

        private inline fun match(a: Page, b: Page, near: (Int, Int) -> Boolean) {
            val w = b.n + 1
            val best = DoubleArray((a.n + 1) * w)
            val same = FloatArray((a.n + 1) * w)
            for (i in a.n - 1 downTo 0) for (j in b.n - 1 downTo 0) {
                val s = if (near(i, j)) alike(a, i, b, j) else 0f
                same[i * w + j] = s
                best[i * w + j] = maxOf(best[(i + 1) * w + j], best[i * w + j + 1], if (s > 0) best[(i + 1) * w + j + 1] + s else 0.0)
            }
            x.clear()
            y.clear()
            var i = 0
            var j = 0
            while (i < a.n && j < b.n) {
                val s = same[i * w + j]
                val v = best[i * w + j]
                if (s > 0 && v == best[(i + 1) * w + j + 1] + s) { x += i++; y += j++ } else if (v == best[(i + 1) * w + j]) i++ else j++
            }
        }

        /** The start of two lines, by letters or by sound (Tamil letters and English ones sound the same). */
        private fun alike(a: Page, i: Int, b: Page, j: Int): Float {
            if (a.key[i] == b.key[j]) return if (a.key[i].length > 5) 1f else 0.6f
            val p = a.ear[i]
            val q = b.ear[j]
            val n = minOf(p.length, q.length, 12)
            if (n < 4) return 0f
            val d = LyricFind.distance(p.take(n), q.take(n)).toFloat() / n
            return if (d <= 0.34f) 1 - d else 0f
        }
    }
    private fun middle(l: List<Long>): Long = if (l.isEmpty()) 0 else l.sorted()[l.size / 2]
    /** The middle of some values that don't all count the same. */
    private fun middle(l: List<Pair<Long, Double>>, half: Double): Long {
        var sum = 0.0
        for ((v, w) in l.sortedBy { it.first }) { sum += w; if (sum >= half) return v }
        return l.last().first
    }

    /** How much b speaks for a. */
    private fun agree(p: Pairs, b: Page) = b.weight * (1 - ((abs(p.off) - 150) / 450.0).coerceIn(0.0, 1.0)) * (1 - ((p.loose - 150) / 600.0).coerceIn(0.0, 1.0)) * (p.share / 0.8).coerceAtMost(1.0)

    /** [hits] with their votes ([Hit.sure]), the lines where most have them, without copies. The best is first. */
    fun weigh(song: Song, hits: List<Hit>): List<Hit> {
        val (timed, rest) = hits.partition { it.synced && LyricFind.timingFits(song, it) && LyricFind.cost(song, it) != null }
        if (timed.size < 2) return LyricFind.sorted(song, hits)
        val price = timed.associate { it.id to LyricFind.cost(song, it)!! }
        val pages = together(timed.sortedBy { price.getValue(it.id) }).take(16)
        val n = pages.size
        val pairs = Array(n) { i -> Array(n) { j -> if (i == j) null else Pairs(pages[i], pages[j], 20_000) } }
        val all = pages.sumOf { it.weight }
        // (One that stops half way, or has every line twice.)
        val much = middle(pages.map { it.much.toLong() }).coerceAtLeast(1)
        val sure = DoubleArray(n) { i ->
            val votes = (pages[i].weight + (0 until n).sumOf { j -> pairs[i][j]?.let { agree(it, pages[j]) } ?: 0.0 }) / all
            votes * (pages[i].much.toDouble() / much).let { if (it < 0.8) it / 0.8 else if (it > 1.5) 1.5 / it else 1.0 }
        }
        val top = (0 until n).minBy { price.getValue(pages[it].h.id) - WORTH * sure[it] }
        val best = mend(pages, top) { j -> pairs[top][j]!! }
        val out = pages.indices.map { i ->
            if (i == top) best.copy(sure = sure[i])
            else follow(pages[i], Page(best, listOf(best)))?.copy(sure = maxOf(sure[i], sure[top] * 0.9)) ?: pages[i].h.copy(sure = sure[i])
        }
        // Words without times, in other letters than all the timed ones: they can take the best's, too.
        val have = out.mapTo(HashSet()) { h -> Lrc.scriptOf(h.lines.joinToString(" ") { it.text }) }
        val told = rest.filter { h -> h.plain.isNotBlank() && !h.synced && Lrc.scriptOf(h.plain) !in have }.take(3).mapNotNull { h -> timed(h, Page(best, listOf(best)))?.copy(sure = sure[top] * 0.8) }.take(1)
        return LyricFind.sorted(song, out + told + rest.filter { r -> told.none { it.id == r.id } })
    }
    /** What all the votes weigh against a name or length that's a little off ([LyricFind.cost]). */
    internal const val WORTH = 8.0

    /** The one most agree with: moved to the middle of them, and single lines that are off put right. */
    private fun mend(pages: List<Page>, me: Int, pair: (Int) -> Pairs): Hit {
        val a = pages[me]
        val with = pages.indices.filter { it != me && agree(pair(it), pages[it]) > 0 }.map { pages[it] to pair(it) }
        if (with.isEmpty()) return moved(a, a.t)
        val move = middle(with.map { (b, p) -> p.off to b.weight } + (0L to a.weight), (with.sumOf { it.first.weight } + a.weight) / 2)
        val t = LongArray(a.n) { a.t[it] + move }
        for (i in 0 until a.n) {
            val say = with.mapNotNull { (b, p) -> val k = p.x.indexOf(i); if (k < 0) null else b.t[p.y[k]] + (move - p.off) to b.weight }
            val sum = say.sumOf { it.second }
            if (say.size < 2 || sum < 2.5) continue
            val m = middle(say, sum / 2)
            // (Only when the others are of one mind.)
            if (abs(m - t[i]) > 350 && say.filter { abs(it.first - m) <= 250 }.sumOf { it.second } >= sum * 0.7) t[i] = m
        }
        return moved(a, t)
    }

    /** The same words with another timing: [b]'s, when it isn't already. Null when they don't have much in common. */
    private fun follow(a: Page, b: Page): Hit? {
        val p = Pairs(a, b, 100_000)
        if (p.share < 0.45 || p.x.size < 5) return null
        val t = a.t.copyOf()
        if (abs(p.off) <= 150 && p.loose <= 200) {
            // In time already, but for single lines.
            val out = p.x.indices.filter { abs(b.t[p.y[it]] - p.off - a.t[p.x[it]]) > 350 }
            for (k in out) t[p.x[k]] = b.t[p.y[k]]
        } else for (i in 0 until a.n) {
            // As far as the nearest line both have.
            val k = p.x.indices.minBy { abs(p.x[it] - i) }
            t[i] = a.t[i] + b.t[p.y[k]] - a.t[p.x[k]]
        }
        return moved(a, t)
    }

    /** Words without times take [b]'s, line by line; null when too many of them aren't there. */
    private fun timed(h: Hit, b: Page): Hit? {
        val rows = h.plain.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (rows.size < 5) return null
        // (Made up, in the same pace: only the order matters.)
        val from = b.t.first()
        val each = (b.t.last() - from) / (rows.size - 1)
        val a = h.copy(lines = rows.mapIndexed { i, r -> LLine(from + i * each, r) }).let { Page(it, listOf(it)) }
        val p = Pairs(a, b, 200_000, true)
        if (p.x.size < a.n * 0.6) return null
        val t = LongArray(a.n)
        for (i in 0 until a.n) {
            val k = p.x.binarySearch(i)
            if (k >= 0) { t[i] = b.t[p.y[k]]; continue }
            val next = -k - 1
            val x0 = if (next > 0) p.x[next - 1] else -1
            val x1 = p.x.getOrElse(next) { a.n }
            val t0 = if (next > 0) b.t[p.y[next - 1]] else (b.t[p.y[0]] - 4000L * (x1 + 1)).coerceAtLeast(0)
            val t1 = if (next < p.x.size) b.t[p.y[next]] else t0 + 4000L * (x1 - x0)
            t[i] = t0 + (t1 - t0) * (i - x0) / (x1 - x0).coerceAtLeast(1)
        }
        return moved(a, t).copy(plain = "")
    }

    /** [a] with its lines at [t], still one after the other; what's between them goes with the line before. */
    private fun moved(a: Page, t: LongArray): Hit {
        for (i in 1 until t.size) if (t[i] < t[i - 1]) t[i] = t[i - 1] + 50
        val at = HashMap<Int, Long>()
        for (i in t.indices) at[a.line(i)] = t[i].coerceAtLeast(0)
        var by = if (t.isEmpty()) 0 else t[0] - a.h.lines[a.line(0)].t
        val lines = a.h.lines.mapIndexed { k, l ->
            at[k]?.let { by = it - l.t }
            if (by == 0L) l else l.copy(t = (l.t + by).coerceAtLeast(0), ws = l.ws.map { (it + by).coerceAtLeast(0) })
        }
        return a.h.copy(lines = lines.sortedBy { it.t })
    }
}
