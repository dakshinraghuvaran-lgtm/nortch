package com.nortch.music.play

import com.nortch.app.lyrics.LLine
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Lyrics that fit this very file: a tiny listener hears when somebody sings, when a word begins and what kind
 * of sound it is; then all lines move to where they fit best, and every line and word is put on the voice.
 * Only sums, the same as in the Windows app (hear.js). How the listener was taught, and how well it does:
 * music/ears/README.md. Who calls this, and when: [com.nortch.music.words.Ears].
 */
object Hear {
    const val HOP = 20 // ms
    private const val MID = 40
    private const val SIDE = 10
    private const val ALL = MID + SIDE

    /* ---------------- what's heard ---------------- */

    private class Band(val from: Int, val w: DoubleArray)
    private fun hz(m: Double) = 700 * (10.0.pow(m / 2595) - 1)
    private fun mel(f: Double) = 2595 * log10(1 + f / 700)
    private fun bank(rate: Int, n: Int, k: Int): List<Band> {
        val e = DoubleArray(k + 2) { hz(mel(80.0) + (mel(7600.0) - mel(80.0)) * it / (k + 1)) }
        return List(k) { i ->
            val (a, b, c) = Triple(e[i], e[i + 1], e[i + 2])
            val w = ArrayList<Double>()
            var from = -1
            var near = 0
            for (j in 0..n / 2) {
                val f = j.toDouble() * rate / n
                if (abs(f - b) < abs(near.toDouble() * rate / n - b)) near = j
                val v = minOf((f - a) / (b - a), (c - f) / (c - b))
                if (v > 0) { if (from < 0) from = j; w += v } else if (from >= 0) break
            }
            val sum = w.sum()
            if (sum < 1e-9) Band(near, doubleArrayOf(1.0)) else Band(from, DoubleArray(w.size) { w[it] / sum })
        }
    }

    /** Sound goes in piece by piece; what's heard in it, 50 numbers for every 20 ms, comes out. */
    class Sound(given: Int) {
        // (Twice as fine as a CD and more: two moments or four make one.)
        private val each = (given / 44100).coerceAtLeast(1)
        private val rate = given / each
        private var have = 0; private var l0 = 0f; private var r0 = 0f
        private val win = (rate * 0.04).roundToInt()
        private val half = win shr 1
        private val n = if (rate > 24000) 2048 else 1024
        private val bits = 31 - Integer.numberOfLeadingZeros(n)
        private val cos = DoubleArray(n / 2) { cos(2 * Math.PI * it / n) }
        private val sin = DoubleArray(n / 2) { sin(2 * Math.PI * it / n) }
        private val rev = IntArray(n) { Integer.reverse(it) ushr (32 - bits) }
        private val w = DoubleArray(win) { 0.5 - 0.5 * cos(2 * Math.PI * it / win) }.let { a -> val s = a.sum(); DoubleArray(win) { a[it] / s } }
        private val mid = bank(rate, n, MID)
        private val side = bank(rate, n, SIDE)
        private val re = DoubleArray(n); private val im = DoubleArray(n)
        private val pm = DoubleArray(n / 2 + 1); private val ps = DoubleArray(n / 2 + 1)
        // (The last bit of sound, in a ring.)
        private val size = Integer.highestOneBit(win * 2) * 2
        private val left = FloatArray(size); private val right = FloatArray(size)
        private var all = 0L
        private var rows = ArrayList<FloatArray>()
        private fun start(t: Int) = Math.round(t * (rate / 50.0))

        fun add(l: Float, r: Float) {
            if (each == 1) return put(l, r)
            l0 += l; r0 += r
            if (++have == each) { put(l0 / each, r0 / each); have = 0; l0 = 0f; r0 = 0f }
        }
        private fun put(l: Float, r: Float) {
            val i = (all and (size - 1).toLong()).toInt()
            left[i] = l; right[i] = r
            all++
            if (all >= start(rows.size) - half + win) part()
        }
        private fun part() {
            re.fill(0.0); im.fill(0.0)
            val from = start(rows.size) - half
            for (i in 0 until win) { val p = from + i; if (p < 0 || p >= all) continue; val k = (p and (size - 1).toLong()).toInt(); re[i] = (left[k].toDouble() + right[k]) * w[i]; im[i] = (left[k].toDouble() - right[k]) * w[i] }
            turn()
            // (Both at once: the middle went in as real numbers, the sides as imaginary ones.)
            for (k in 0..n / 2) {
                val j = (n - k) % n
                val a = (re[k] + re[j]) / 2; val b = (im[k] - im[j]) / 2; val c = (im[k] + im[j]) / 2; val d = (re[j] - re[k]) / 2
                pm[k] = a * a + b * b; ps[k] = c * c + d * d
            }
            val out = FloatArray(ALL)
            fun put(bank: List<Band>, p: DoubleArray, at: Int) { for (i in bank.indices) { val b = bank[i]; var v = 0.0; for (k in b.w.indices) v += b.w[k] * p[b.from + k]; out[at + i] = ln(v + 1e-8).toFloat() } }
            put(mid, pm, 0); put(side, ps, MID)
            rows += out
        }
        private fun turn() {
            for (i in 0 until n) { val j = rev[i]; if (j > i) { var t = re[i]; re[i] = re[j]; re[j] = t; t = im[i]; im[i] = im[j]; im[j] = t } }
            var s = 2
            while (s <= n) {
                val h = s / 2
                val q = n / s
                var a = 0
                while (a < n) {
                    var k = 0
                    var g = 0
                    while (k < h) {
                        val i = a + k
                        val j = i + h
                        val x = re[j] * cos[g] + im[j] * sin[g]
                        val y = im[j] * cos[g] - re[j] * sin[g]
                        re[j] = re[i] - x; im[j] = im[i] - y; re[i] += x; im[i] += y
                        k++; g += q
                    }
                    a += s
                }
                s *= 2
            }
        }
        /** All of it, loud or soft, bright or dull: every song comes out alike. */
        fun done(): FloatArray {
            val n = (all / (rate / 50.0)).toInt()
            while (rows.size < n) part()
            val x = FloatArray(n * ALL)
            for (t in 0 until n) rows[t].copyInto(x, t * ALL)
            rows = ArrayList()
            return even(x)
        }
    }

    internal fun even(x: FloatArray): FloatArray {
        val n = x.size / ALL
        if (n == 0) return x
        val mean = DoubleArray(n) { t -> var s = 0.0; for (i in 0 until MID) s += x[t * ALL + i]; s / MID }.apply { sort() }
        val q = (n - 1) * 0.9
        val a = q.toInt()
        val floor = (mean[a] + (mean[minOf(n - 1, a + 1)] - mean[a]) * (q - a) - 9).toFloat()
        val mu = DoubleArray(ALL)
        for (k in x.indices) { if (x[k] < floor) x[k] = floor; mu[k % ALL] += x[k].toDouble() / n }
        var m = 0.0
        for (i in 0 until MID) m += mu[i] / MID
        mu.fill(m, MID)
        for (k in x.indices) x[k] = ((x[k] - mu[k % ALL]) / 3).toFloat()
        return x
    }

    /* ---------------- the listener ---------------- */

    private val STEPS = intArrayOf(1, 2, 4, 8, 16)
    private const val H = 32
    private const val OUT = 9
    private class Layer(val k: Int, val c: Int, val h: Int, val w: FloatArray, val b: FloatArray)
    class Listener private constructor(private val layers: List<Layer>) {
        companion object {
            /** Its numbers, as they're kept: for every layer and what comes out of it, how large, then small whole numbers. */
            fun of(bytes: ByteArray): Listener {
                val v = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
                return Listener((STEPS.indices.map { Triple(5, if (it == 0) ALL else H, H) } + Triple(1, H, OUT)).map { (k, c, h) ->
                    val by = FloatArray(h); val b = FloatArray(h)
                    for (o in 0 until h) { by[o] = v.getFloat(); b[o] = v.getFloat() }
                    Layer(k, c, h, FloatArray(k * c * h) { v.get() * by[it % h] }, b)
                })
            }
        }
        /**
         * [x]: from [Sound.done]. For every 20 ms, 9 numbers: how sure it is that somebody sings, that a word begins (0: it
         * could be either), and what kind of sound it is. Small enough to keep: a byte for each.
         */
        fun hear(x: FloatArray): ByteArray {
            val n = x.size / ALL
            var y = x
            for ((i, l) in layers.withIndex()) {
                val d = STEPS.getOrElse(i) { 1 }
                val mid = l.k shr 1
                val h = l.h
                val out = FloatArray(n * h)
                val sum = FloatArray(h)
                for (t in 0 until n) {
                    l.b.copyInto(sum)
                    for (j in 0 until l.k) {
                        val s = t + (j - mid) * d
                        if (s < 0 || s >= n) continue
                        var r = j * l.c * h
                        for (m in s * l.c until (s + 1) * l.c) { val v = y[m]; if (v != 0f) for (o in 0 until h) sum[o] += v * l.w[r + o]; r += h }
                    }
                    if (i < STEPS.size) for (o in 0 until h) sum[o] = maxOf(0f, sum[o]) + if (i > 0) y[t * h + o] else 0f
                    sum.copyInto(out, t * h)
                }
                y = out
            }
            return ByteArray(y.size) { (y[it] * 8).roundToInt().coerceIn(-127, 127).toByte() }
        }
    }
    /** What the listener said ([Listener.hear]), ready for the sums. */
    class Heard(y: ByteArray) {
        internal val n = y.size / OUT
        internal val voice = FloatArray(n); internal val word = FloatArray(n); internal val sound = Array(8) { FloatArray(n) }
        init {
            fun mid(a: FloatArray) = if (n == 0) 0.0 else a.copyOf().apply { sort() }[n shr 1].toDouble()
            val usual = DoubleArray(7)
            val p = DoubleArray(7)
            var all = 0.0
            for (t in 0 until n) {
                var top = -1e9
                var sum = 0.0
                for (k in 0 until 7) top = maxOf(top, y[t * OUT + 2 + k] / 8.0)
                for (k in 0 until 7) { p[k] = exp(y[t * OUT + 2 + k] / 8.0 - top); sum += p[k] }
                val g = 1 / (1 + exp(-y[t * OUT] / 8.0))
                for (k in 0 until 7) { p[k] = maxOf(p[k] / sum, 0.003); sound[k][t] = ln(p[k]).toFloat(); usual[k] += p[k] * g }
                all += g
            }
            val mv = 0.3 * mid(FloatArray(n) { y[it * OUT] / 8f })
            for (t in 0 until n) { voice[t] = (y[t * OUT] / 8.0 - mv).coerceIn(-5.0, 5.0).toFloat(); word[t] = (y[t * OUT + 1] / 8.0).coerceIn(-5.0, 3.0).toFloat() }
            for (k in 0 until 7) { val u = ln(usual[k] / all + 1e-3); for (t in 0 until n) sound[k][t] = (sound[k][t] - u).toFloat() }
            val mo = mid(word)
            for (t in 0 until n) word[t] = (word[t] - mo).toFloat()
        }
    }

    /* ---------------- what a word sounds like ---------------- */

    // 0 a  1 e i y  2 o u  3 s z sh ch j x  4 p t k b d g  5 m n l r v w  6 h f  7 could be anything
    private val KINDS = HashMap<Char, Int>().apply { listOf("aая", "eiyеэиыіє", "ouоуюё", "szxjSсзшщжчц", "ptkbdgcqптkбдгкD", "mnlrvwмнлрв", "hfхф").forEachIndexed { i, g -> for (c in g) put(c, i) } }
    private val VOWELS = mapOf(5 to "0", 6 to "0", 7 to "1", 8 to "1", 9 to "2", 10 to "2", 14 to "1", 15 to "1", 16 to "01", 18 to "2", 19 to "2", 20 to "02", 62 to "0", 63 to "1", 64 to "1", 65 to "2", 66 to "2", 70 to "1", 71 to "1", 72 to "01", 74 to "2", 75 to "2", 76 to "02")
    /** Tamil, Hindi, Telugu and the others next to them: their letters are all in the same order. */
    private fun indic(w: String): List<Int> {
        val o = ArrayList<Int>()
        var open = false
        for (ch in w) {
            if (ch.code !in 0x900..0xd7f) { if (open) o += 0; open = false; o += latin(ch.toString()); continue }
            val x = ch.code and 127
            if (x in 21..57) {
                if (open) o += 0
                open = true
                val r = if (x < 36) (x - 21) % 5 else if (x < 41) x - 36 else if (x == 41) 4 else if (x < 47) x - 42 else -1
                o += if (x == 47) 1 else if (x in 54..56) 3 else if (x == 57) 6 else if (r == 4 || x > 47) 5 else if (x in 26..29) 3 else 4
            } else if (x == 77) open = false
            else if (x in VOWELS) { open = false; for (c in VOWELS.getValue(x)) o += c - '0' }
            else if (x == 2) { if (open) o += 0; open = false; o += 5 }
        }
        if (open) o += 0
        return o
    }
    private val NOT = Regex("[^\\p{L}]"); private val SH = Regex("tch|sch|ch|sh|th(?=s)"); private val SOFT = Regex("c(?=[eiy])"); private val NG = Regex("ng$")
    private fun latin(s: String): List<Int> = Normalizer.normalize(s.lowercase(Locale.ROOT).replace("ß", "ss").replace("œ", "oe").replace("æ", "ae"), Normalizer.Form.NFD).replace(NOT, "")
        .replace(SH, "S").replace("th", "D").replace("ph", "f").replace("qu", "k").replace("ck", "k").replace(SOFT, "s").replace(NG, "n")
        .let { w -> val o = ArrayList<Int>(); var i = 0; while (i < w.length) { o += KINDS[w[i]] ?: 7; i += Character.charCount(w.codePointAt(i)) }; o }
    /** The sounds of a word, one after the other. */
    internal fun sounds(w: String): IntArray {
        val all = if (w.any { it.code in 0x900..0xd7f }) indic(w) else latin(w)
        val o = all.filterIndexed { i, k -> i == 0 || k != all[i - 1] }
        return if (o.isEmpty()) intArrayOf(7) else o.toIntArray()
    }

    /* ---------------- where they belong ---------------- */

    /** [cap] and the others: what each thing counts for. Found by trying, on 79 songs timed by hand. */
    private data class Way(
        val wC: Double = 0.35, val wV: Double = 0.057, val wO: Double = 1.47, val rest: Double = 0.25, val gap: Double = 9.7, val sl: Double = 0.24, val wl: Double = 3.9,
        val cap: Double = 120.0, val near: Double = 0.05, val w: Double = 1.2, val v: Int = 4, val lead: Double = -0.055, val stay: Double = 0.03,
    )
    private val LINES = Way()
    /** For words that have no times at all: anywhere within half a minute of a guess. */
    private val FREE = LINES.copy(wC = 0.31, wV = 0.056, wO = 0.9, rest = 0.2, gap = 5.0, wl = 0.0, near = 0.0, w = 35.0, v = 3, stay = 0.013)
    /** For finding how far all lines are off: a little other weights do best. */
    private val SHIFT = LINES.copy(wC = 0.33, wV = 0.14, wO = 1.35, rest = 0.15, gap = 3.5, v = 3, lead = -0.05, stay = 0.0)
    private val ROUGH = SHIFT.copy(w = 0.7, sl = 0.5, wl = 0.6, near = 0.0, cap = 4.0)
    private val CLOSE = SHIFT.copy(w = 0.5, sl = 0.25, wl = 1.5, near = 0.05, cap = 6.0)

    /** The states a song goes through: for each line a rest before it, then the sounds of its words, with a breath between two words if there is one. */
    private class Plan(words: List<List<IntArray>>, v: Int) {
        /** 0-7 a sound, 8 a rest, 9 a breath (may be left out). */ val kind: IntArray
        val line: IntArray
        /** 1 a line begins, 2 a word begins. */ val head: IntArray
        init {
            val k = ArrayList<Int>(); val l = ArrayList<Int>(); val h = ArrayList<Int>()
            fun put(a: Int, b: Int, c: Int) { k += a; l += b; h += c }
            words.forEachIndexed { i, ws ->
                put(8, i, 0)
                ws.forEachIndexed { j, w ->
                    if (j > 0) put(9, i, 0)
                    w.forEachIndexed { q, s -> repeat(if (s < 3 || s == 7) v else 1) { put(s, i, if (q > 0 || it > 0) 0 else if (j > 0) 2 else 1) } }
                }
            }
            put(8, words.size, 0)
            kind = k.toIntArray(); line = l.toIntArray(); head = h.toIntArray()
        }
    }

    private fun fr(ms: Double) = Math.floor(ms / HOP + 0.5).toInt()
    private const val NO = -1e12
    /** [at]: when each word of each line begins (ms). */
    private class Put(val at: List<DoubleArray>, val score: Double)
    /** The best way through all of it, with every line near where it was ([starts], ms). [only]: how well it fits, nothing else. */
    private fun align(h: Heard, starts: DoubleArray, words: List<List<IntArray>>, p: Way, way: Plan = Plan(words, p.v), only: Boolean = false): Put {
        val end = h.n
        val lines = starts.size
        val wide = Math.floor(p.w * 1000 / HOP + 0.5).toInt()
        val n = way.kind.size
        fun ends(i: Int) = if (i + 1 < lines) fr(starts[i + 1]) else minOf(end - 1, fr(starts[i]) + 500)
        val back = if (only) null else arrayOfNulls<ByteArray>(n)
        val from = IntArray(n)
        // (The state before, the one before that, and this one: three pieces of memory, used in turns.)
        var s1 = DoubleArray(0); var a1 = 0; var n1 = 0
        var s2 = DoubleArray(0); var a2 = 0; var n2 = 0
        var now = DoubleArray(0)
        for (s in 0 until n) {
            val k = way.kind[s]
            val i = way.line[s]
            val head = way.head[s]
            var a = if (k == 8) (if (i > 0) fr(starts[i - 1]) - wide else maxOf(0, fr(starts[0]) - wide - 100)) else fr(starts[i]) - wide
            var b = if (k == 8) (if (i < lines) fr(starts[i]) + wide else end - 1) else ends(i) + wide
            if (k == 8 && i == lines) b = minOf(end - 1, ends(lines - 1) + wide + 50)
            if (head == 1) b = minOf(b, fr(starts[i]) + wide)
            a = a.coerceIn(0, end - 2)
            b = b.coerceIn(a + 1, end - 1)
            val len = b - a + 1
            if (now.size < len) now = DoubleArray(len + 256)
            val bk = if (only) null else ByteArray(len)
            val skip = s > 1 && way.kind[s - 1] >= 8
            val stay = if (k in 3..6) p.stay else 0.0
            val e = if (k < 8) h.sound[k] else null
            var was = NO
            for (t in a..b) {
                var v = was - stay
                var c = 0
                if (s == 0) v = if (t == a) 0.0 else was
                else {
                    var x = t - 1 - a1
                    var y = if (x in 0 until n1) s1[x] else NO
                    var z = 1
                    if (skip) { x = t - 1 - a2; val y2 = if (x in 0 until n2) s2[x] else NO; if (y2 >= y) { y = y2; z = 2 } }
                    if (k == 9) y -= p.gap
                    else if (head > 0) {
                        y += p.wO * h.word[t]
                        if (head == 1) { val q = ((t * HOP - starts[i]) / 1000 - p.lead) / p.sl; y -= p.wl * minOf(p.cap, q * q / 2) + p.near * abs(q) }
                    }
                    if (y > v) { v = y; c = z }
                }
                v += if (e == null) -p.wV * h.voice[t] + p.rest else p.wV * h.voice[t] + p.wC * e[t]
                // (Kept as the PC keeps them.)
                now[t - a] = v.toFloat().toDouble()
                was = v
                if (bk != null) bk[t - a] = c.toByte()
            }
            back?.set(s, bk)
            from[s] = a
            val free = s2
            s2 = s1; a2 = a1; n2 = n1
            s1 = now; a1 = a; n1 = len
            now = free
        }
        var j = n1 - 1
        for (q in 0 until n1) if (s1[q] > s1[j]) j = q
        val score = s1[j]
        if (back == null) return Put(emptyList(), score)
        val flat = ArrayList<Double>()
        var s = n - 1
        var t = from[s] + j
        while (s >= 0 && t >= 0) {
            val c = back[s]!![t - from[s]].toInt()
            if (c == 0) { if (s == 0 || t == from[s]) break; t--; continue }
            if (way.head[s] > 0) flat += t * HOP.toDouble()
            s -= c
            t--
        }
        flat.reverse()
        var q = 0
        return Put(words.map { ws -> DoubleArray(ws.size) { flat.getOrElse(q++) { flat.lastOrNull() ?: 0.0 } } }, score)
    }

    /* ---------------- all of them together ---------------- */

    private class Shift(val d: Int, val score: Double)
    /** How much later (ms) all lines belong: tried all over from..to, then closer where it fits best. -> the best one, the one where they are now, and how well they fit as they are. Scores are per word. */
    private fun shiftOf(h: Heard, starts: DoubleArray, words: List<List<IntArray>>, from: Double, to: Double): Triple<Shift?, Shift, Double> {
        val way = Plan(words, SHIFT.v)
        val n = words.sumOf { it.size }
        fun tries(w: Way): (Int) -> Shift { val seen = HashMap<Int, Shift>(); return { x -> val d = Math.floor(x / 20.0 + 0.5).toInt() * 20; seen.getOrPut(d) { Shift(d, align(h, DoubleArray(starts.size) { starts[it] + d }, words, w, way, true).score / n) } } }
        val rough = tries(ROUGH)
        val close = tries(CLOSE)
        fun better(a: Shift, b: Shift) = if (b.score > a.score) b else a
        val all = ArrayList<Shift>()
        var d = (Math.ceil(from / 400) * 400).toInt()
        while (d <= to) { all += rough(d); d += 400 }
        val top = ArrayList<Shift>()
        for (x in all.sortedByDescending { it.score }) { if (top.all { abs(it.d - x.d) > 900 }) top += x; if (top.size == 3) break }
        fun fine(d: Int): Shift {
            var x = close(d)
            for (k in intArrayOf(-500, -400, -300, -200, -100, 100, 200, 300, 400, 500)) x = better(x, close(d + k))
            for (k in intArrayOf(60, 20)) { val c = x.d; x = better(better(x, close(c - k)), close(c + k)) }
            return x
        }
        return Triple(top.map { fine(it.d) }.sortedByDescending { it.score }.firstOrNull(), fine(0), close(0).score)
    }

    /** What's known about the times of lyrics. */
    enum class How {
        /** They have times, maybe a little off, or from a file that begins elsewhere. */ TIMED,
        /** From a longer or shorter version, which may be sung differently. */ FAR,
        /** Somebody put them later or earlier by hand: as a whole that's where they are. */ SET,
        /** Only words, no times. */ FREE,
    }
    /** [by]: how much later (ms) they all are. [sure]: 0 to 1. [how]: TIMED, SET, or FREE when only the words could be used. */
    class Fit(val lines: List<LLine>, val by: Int, val sure: Double, val how: How)
    private val SPACES = Regex("\\s+")

    /** The lines of a song on the voice in its file. [longer]: by how much (ms) the file is longer than the song they were made for, if that's known. [late]: how much later somebody put them (SET). Null: nothing to go by. */
    fun fit(h: Heard, lines: List<LLine>, how: How, longer: Double = 0.0, late: Int = 0): Fit? {
        val at = lines.indices.filter { lines[it].text.isNotBlank() }
        val rows = at.map { lines[it] }
        if (rows.size < 4 || h.n < 1000) return null
        fun to(l: List<LLine>, d: Int) = l.map { it.copy(t = (it.t + d).coerceAtLeast(0), ws = it.ws.map { t -> (t + d).coerceAtLeast(0) }) }
        if (how == How.FAR) {
            // The words alone find their places too. Do both ways agree?
            val a = fit(h, lines, How.TIMED, longer)!!
            val b = fit(h, lines, How.FREE)!!
            val same = at.count { abs(a.lines[it].t - b.lines[it].t) < 700 }.toDouble() / at.size
            return if (same < 0.6) b else if (late != 0) Fit(to(a.lines, late - a.by), late, same, How.SET) else Fit(a.lines, a.by, same, a.how)
        }
        if (how == How.SET) {
            // The same as without a hand, but moved by it. (Unless that's somewhere else altogether.)
            val a = fit(h, lines, How.TIMED, longer)!!.let { a -> if (abs(a.by - late) <= 1000) a else fit(h, to(lines, late), How.TIMED)!!.let { Fit(it.lines, it.by + late, 1.0, it.how) } }
            return Fit(to(a.lines, late - a.by), late, 1.0, how)
        }
        val words = rows.map { r -> r.text.trim().split(SPACES).map(::sounds) }
        val n = words.sumOf { it.size }
        var starts = DoubleArray(rows.size) { rows[it].t.toDouble() }
        var by = 0
        var sure = 1.0
        val out: List<DoubleArray>
        fun mid(a: DoubleArray) = a.copyOf().apply { sort() }[a.size shr 1]
        if (how == How.FREE) {
            fun guess(w: List<List<IntArray>>): DoubleArray {
                val k = w.map { l -> 3 + l.sumOf { it.size } }
                val all = k.sum()
                var c = 0
                return DoubleArray(k.size) { val t = h.n * HOP * (0.07 + 0.86 * c / all); c += k[it]; t }
            }
            fun go(w: List<List<IntArray>>, only: Boolean = true) = align(h, guess(w), w, FREE, only = only)
            val m = words.size shr 1
            val best = go(words, false)
            out = best.at
            // (Does it fit any better than the same lines in another order?)
            sure = ((best.score - maxOf(go(words.reversed()).score, go(words.drop(m) + words.take(m)).score)) / n).coerceIn(0.0, 1.0)
        } else {
            var trust = 1.0
            // Far off: only when that fits clearly better. A little off: as much as it fits better.
            val (best, here, here0) = shiftOf(h, starts, words, minOf(0.0, longer) - 1600, maxOf(0.0, longer) + 1600)
            if (best != null && abs(best.d) > 700 && best.score - here.score >= 0.1) by = best.d - 50
            else { trust = ((here.score - here0) / 0.1).coerceIn(0.0, 1.0); by = Math.floor((here.d - 50) * trust + 0.5).toInt() }
            starts = DoubleArray(starts.size) { starts[it] + by }
            // How well were they timed? The better, the less a single line may move.
            val off = align(h, starts, words, LINES).at.let { a -> DoubleArray(a.size) { a[it][0] - starts[it] } }
            val m = mid(off)
            val loose = mid(DoubleArray(off.size) { abs(off[it] - m) })
            val more = Math.floor(m * trust + 0.5).toInt()
            starts = DoubleArray(starts.size) { starts[it] + more }
            out = align(h, starts, words, LINES.copy(sl = (loose / 500).coerceIn(0.06, 0.3))).at
        }
        val res = lines.toMutableList()
        at.forEachIndexed { k, i ->
            val l = rows[k]
            val w = out[k].map { Math.floor(it + 0.5).toLong().coerceAtLeast(0) }
            // (Words that were timed by somebody keep their pace.)
            res[i] = l.copy(t = w[0], ws = if (l.ws.size == w.size && w.size > 1) l.ws.map { (it + w[0] - l.t).coerceAtLeast(0) } else w)
        }
        // What's between them (a rest) goes with the line before it.
        var last = by.toLong()
        for (i in res.indices) if (lines[i].text.isNotBlank()) last = res[i].t - lines[i].t else res[i] = res[i].copy(t = (lines[i].t + last).coerceAtLeast(0))
        for (i in 1 until res.size) if (res[i].t < res[i - 1].t) res[i] = res[i].copy(t = res[i - 1].t)
        // (By how much they moved as a whole: the one in the middle.)
        by = at.map { (res[it].t - lines[it].t).toInt() }.sorted()[at.size shr 1]
        return Fit(res, by, sure, how)
    }
}
