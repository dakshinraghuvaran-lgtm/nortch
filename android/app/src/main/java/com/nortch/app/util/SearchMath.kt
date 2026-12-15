package com.nortch.app.util

import java.math.BigDecimal
import java.math.BigInteger
import java.math.MathContext
import java.math.RoundingMode
import java.text.NumberFormat
import java.util.Currency
import java.util.Locale
import kotlin.math.abs

/*
 * Nortch Search's quick answers: sums ("12*(3+4)", "√2", "18% of 2500", "500 + 18%",
 * "2.5 crore / 12", "5!"), units ("10 km to miles", "100 f to c", "1 tola in g") and
 * currencies ("100 usd to inr").
 *
 * Sums are worked out in exact decimals (0.1 + 0.2 is 0.3, a crore divided by 7 keeps
 * every digit it should) — only roots, logs and trigonometry go through floating point,
 * and their answers are trimmed to the digits that are really right. A small parser:
 * nothing is ever run as code.
 */
object SearchMath {
    data class Answer(val value: Double, val text: String)
    data class Conversion(val kind: String, val value: Double = 0.0, val text: String = "", val amount: Double = 0.0, val from: String = "", val to: String = "")

    /** Group digits the Indian way (1,00,000) — on Indian phones by default. */
    @Volatile
    var indian: Boolean = try {
        Locale.getDefault().country == "IN"
    } catch (_: Throwable) {
        false
    }

    private val MC = MathContext(34, RoundingMode.HALF_EVEN)

    private val FUNCS: Map<String, (Double) -> Double> = mapOf(
        "sqrt" to { x -> kotlin.math.sqrt(x) },
        "cbrt" to { x -> Math.cbrt(x) },
        "abs" to { x -> abs(x) },
        "ln" to { x -> kotlin.math.ln(x) },
        "log" to { x -> kotlin.math.log10(x) },
        "log2" to { x -> kotlin.math.log2(x) },
        "exp" to { x -> kotlin.math.exp(x) },
        // Degrees, and cos 90 is 0 (not 6e-17).
        "sin" to { x -> snap(kotlin.math.sin(Math.toRadians(x))) },
        "cos" to { x -> snap(kotlin.math.cos(Math.toRadians(x))) },
        "tan" to { x -> snap(kotlin.math.tan(Math.toRadians(x))) },
        "asin" to { x -> Math.toDegrees(kotlin.math.asin(x)) },
        "acos" to { x -> Math.toDegrees(kotlin.math.acos(x)) },
        "atan" to { x -> Math.toDegrees(kotlin.math.atan(x)) },
    )
    private fun snap(x: Double) = if (abs(x) < 1e-12) 0.0 else x

    /** Exact ones, kept in decimals. */
    private val EXACT_FUNCS = setOf("abs", "round", "floor", "ceil")
    private val CONSTS = mapOf("pi" to BigDecimal("3.141592653589793238462643383279503"), "e" to BigDecimal("2.718281828459045235360287471352662"))

    /** "5 lakh", "2.5 crore", "3k": the number is multiplied right away. */
    private val SCALES = mapOf(
        "k" to BigDecimal("1000"), "thousand" to BigDecimal("1000"),
        "lakh" to BigDecimal("100000"), "lakhs" to BigDecimal("100000"), "lac" to BigDecimal("100000"), "lacs" to BigDecimal("100000"),
        "crore" to BigDecimal("10000000"), "crores" to BigDecimal("10000000"), "cr" to BigDecimal("10000000"),
        "million" to BigDecimal("1000000"), "mn" to BigDecimal("1000000"), "billion" to BigDecimal("1000000000"), "bn" to BigDecimal("1000000000"),
    )

    private class Tok(val t: String, val v: String = "", val n: BigDecimal = BigDecimal.ZERO)

    /** Phone keyboards type these: make them plain. */
    private fun clean(src: String): String = src.lowercase()
        .replace("×", "*").replace("·", "*").replace("÷", "/").replace("−", "-").replace("–", "-")
        .replace("**", "^").replace("²", "^2").replace("³", "^3").replace("√", " sqrt ").replace("π", " pi ")

    private fun tokenize(src: String): List<Tok>? {
        val s = clean(src)
        val out = ArrayList<Tok>()
        var i = 0
        while (i < s.length) {
            val c = s[i]
            when {
                c == ' ' -> i++
                // Thousands separators inside a number ("1,00,000" or "1,000,000").
                c == ',' && out.lastOrNull()?.t == "n" && i + 1 < s.length && s[i + 1].isDigit() -> i++
                c.isDigit() || c == '.' -> {
                    var j = i
                    while (j < s.length && (s[j].isDigit() || s[j] == '.' || (s[j] == ',' && j + 1 < s.length && s[j + 1].isDigit()))) j++
                    if (j < s.length && s[j] == 'e' && j + 1 < s.length && (s[j + 1].isDigit() || ((s[j + 1] == '+' || s[j + 1] == '-') && j + 2 < s.length && s[j + 2].isDigit()))) {
                        j++
                        if (s[j] == '+' || s[j] == '-') j++
                        while (j < s.length && s[j].isDigit()) j++
                    }
                    val n = try {
                        BigDecimal(s.substring(i, j).replace(",", ""))
                    } catch (_: Exception) {
                        return null
                    }
                    out += Tok("n", n = n)
                    i = j
                }
                c in 'a'..'z' -> {
                    var j = i
                    while (j < s.length && (s[j] in 'a'..'z' || (s[j].isDigit() && s.substring(i, j) == "log"))) j++
                    val w = s.substring(i, j)
                    val prev = out.lastOrNull()
                    when {
                        w == "x" -> out += Tok("op", "*")
                        w == "mod" -> out += Tok("op", "mod")
                        w == "of" -> out += Tok("op", "*")
                        prev?.t == "n" && w in SCALES -> out[out.size - 1] = Tok("n", n = prev.n.multiply(SCALES.getValue(w)))
                        else -> out += Tok("id", w)
                    }
                    i = j
                }
                c == '%' -> {
                    out += Tok("pct", "%")
                    i++
                }
                c == '!' -> {
                    out += Tok("fact", "!")
                    i++
                }
                "+-*/^()".contains(c) -> {
                    out += if (c == '(' || c == ')') Tok(c.toString(), c.toString()) else Tok("op", c.toString())
                    i++
                }
                else -> return null
            }
        }
        return out
    }

    private class Bad : Exception()

    /** A value, and whether it was written as a percent ("18%") — "500 + 18%" adds 18% of 500. */
    private class V(val d: BigDecimal, val pct: Boolean = false)

    private fun dbl(d: Double): BigDecimal {
        if (!d.isFinite()) throw Bad()
        // Floating point answers keep only the digits that are really right.
        return BigDecimal(d).round(MathContext(15, RoundingMode.HALF_EVEN))
    }

    private fun pow(b: BigDecimal, e: BigDecimal): BigDecimal {
        val whole = e.stripTrailingZeros().scale() <= 0
        if (whole && e.abs() <= BigDecimal(9999)) {
            val n = e.toInt()
            if (b.signum() == 0 && n < 0) throw Bad()
            return if (n >= 0) b.pow(n, MC) else BigDecimal.ONE.divide(b.pow(-n, MC), MC)
        }
        return dbl(Math.pow(b.toDouble(), e.toDouble()))
    }

    private fun fact(v: BigDecimal): BigDecimal {
        val s = v.stripTrailingZeros()
        if (s.scale() > 0 || s.signum() < 0 || s > BigDecimal(500)) throw Bad()
        var r = BigInteger.ONE
        for (k in 2..s.toInt()) r = r.multiply(BigInteger.valueOf(k.toLong()))
        return BigDecimal(r)
    }

    private fun parse(tokens: List<Tok>): BigDecimal {
        var p = 0
        fun peek() = tokens.getOrNull(p)
        fun eat() = tokens.getOrNull(p++)
        lateinit var expr: () -> V
        lateinit var power: () -> V
        fun primary(): V {
            val t = eat() ?: throw Bad()
            var v: V = when {
                t.t == "n" -> V(t.n)
                t.t == "(" -> {
                    val x = expr()
                    if (eat()?.t != ")") throw Bad()
                    V(x.d)
                }
                t.t == "id" && t.v in CONSTS -> V(CONSTS.getValue(t.v))
                t.t == "id" && t.v in EXACT_FUNCS -> {
                    val x = power().d
                    V(
                        when (t.v) {
                            "abs" -> x.abs()
                            "round" -> x.setScale(0, RoundingMode.HALF_UP)
                            "floor" -> x.setScale(0, RoundingMode.FLOOR)
                            else -> x.setScale(0, RoundingMode.CEILING)
                        }
                    )
                }
                t.t == "id" && t.v in FUNCS -> V(dbl(FUNCS.getValue(t.v)(power().d.toDouble())))
                else -> throw Bad()
            }
            // Postfix: "5!" and "18%".
            while (true) {
                val n = peek()
                v = when (n?.t) {
                    "fact" -> {
                        eat()
                        V(fact(v.d))
                    }
                    "pct" -> {
                        // "10 % 3" is a remainder; "10%" (then nothing, ")" or another sign) is a percent.
                        val after = tokens.getOrNull(p + 1)
                        if (after != null && (after.t == "n" || after.t == "(" || after.t == "id")) return v
                        eat()
                        V(v.d.divide(BigDecimal(100), MC), pct = true)
                    }
                    else -> return v
                }
            }
        }
        fun unary(): V {
            val t = peek()
            if (t?.t == "op" && (t.v == "-" || t.v == "+")) {
                eat()
                val v = unary()
                return if (t.v == "-") V(v.d.negate(), v.pct) else v
            }
            return primary()
        }
        power = {
            val b = unary()
            if (peek()?.t == "op" && peek()?.v == "^") {
                eat()
                V(pow(b.d, power().d))
            } else b
        }
        fun term(): V {
            var v = power()
            while (true) {
                val t = peek()
                val op = when {
                    t?.t == "op" && (t.v == "*" || t.v == "/" || t.v == "mod") -> t.v
                    t?.t == "pct" -> "mod"
                    // "2(3+4)", "2pi", "3 sqrt 2": side by side means times.
                    t != null && (t.t == "(" || t.t == "id" || t.t == "n") -> null
                    else -> return v
                }
                if (op != null) eat()
                val r = power()
                v = V(
                    when (op) {
                        "/" -> {
                            if (r.d.signum() == 0) throw Bad()
                            v.d.divide(r.d, MC)
                        }
                        "mod" -> {
                            if (r.d.signum() == 0) throw Bad()
                            v.d.remainder(r.d, MC)
                        }
                        else -> v.d.multiply(r.d, MC)
                    }
                )
            }
        }
        expr = {
            var v = term()
            while (peek()?.t == "op" && (peek()?.v == "+" || peek()?.v == "-")) {
                val op = eat()!!.v
                val r = term()
                // "500 + 18%" is 500 plus 18% of 500, like a phone calculator.
                val amount = if (r.pct) v.d.multiply(r.d, MC) else r.d
                v = V(if (op == "+") v.d.add(amount, MC) else v.d.subtract(amount, MC))
            }
            v
        }
        val v = expr()
        if (p != tokens.size) throw Bad()
        return v.d
    }

    private fun group(int: String, indian: Boolean = this.indian): String {
        val neg = int.startsWith("-")
        val digits = if (neg) int.substring(1) else int
        val sb = StringBuilder()
        if (indian && digits.length > 3) {
            // 12,34,56,789: the last three, then pairs.
            val head = digits.substring(0, digits.length - 3)
            head.forEachIndexed { i, ch ->
                if (i > 0 && (head.length - i) % 2 == 0) sb.append(',')
                sb.append(ch)
            }
            sb.append(',').append(digits.substring(digits.length - 3))
        } else digits.forEachIndexed { i, ch ->
            if (i > 0 && (digits.length - i) % 3 == 0) sb.append(',')
            sb.append(ch)
        }
        return (if (neg) "-" else "") + sb
    }

    /** Up to 10 decimals, trailing zeros dropped, grouped; huge or tiny numbers as 1.23e+25. */
    fun fmt(n: BigDecimal, decimals: Int = 10): String {
        val a = n.abs()
        // Exact sums keep every digit up to 21 of them; beyond that (or tiny ones), 1.23e+25.
        if (a.signum() != 0 && (a >= BigDecimal("1e21") || a < BigDecimal("1e-9"))) {
            val r = n.round(MathContext(10, RoundingMode.HALF_UP))
            val exp = r.precision() - r.scale() - 1
            val mant = r.movePointLeft(exp).stripTrailingZeros().toPlainString()
            return mant + "e" + (if (exp >= 0) "+" else "-") + abs(exp)
        }
        val r = n.setScale(decimals, RoundingMode.HALF_UP).stripTrailingZeros()
        val str = r.toPlainString().let { if (it == "-0") "0" else it }
        val int = str.substringBefore('.')
        val dec = if (str.contains('.')) str.substringAfter('.') else ""
        return if (dec.isNotEmpty()) "${group(int)}.$dec" else group(int)
    }

    fun fmt(n: Double): String? = if (!n.isFinite()) null else fmt(BigDecimal(n.toString()))

    private val PCT = Regex("^([\\d.,]+)\\s*%\\s*of\\s*([\\d.,]+)$", RegexOption.IGNORE_CASE)
    private val WORKISH = Regex(
        "[+\\-*/^%×÷(!√π²³−]|\\d\\s*x\\s*[\\d(]|\\bmod\\b|\\b(sqrt|cbrt|abs|ln|log|log2|exp|sin|cos|tan|asin|acos|atan|pi|round|floor|ceil)\\b|\\dpi\\b|" +
            "\\d\\s*(k|thousand|lakhs?|lacs?|crores?|cr|million|mn|billion|bn)\\b",
        RegexOption.IGNORE_CASE,
    )
    private val NUMBER_ONLY = Regex("^[\\d.,\\s]+$")

    /** "12*(3+4)" → 84; null if it isn't a sum. */
    fun calculate(q: String): Answer? {
        val s = q.trim().removePrefix("=").trim()
        if (s.isEmpty() || s.length > 200) return null
        PCT.find(s)?.let { m ->
            return try {
                val a = BigDecimal(m.groupValues[1].replace(",", ""))
                val b = BigDecimal(m.groupValues[2].replace(",", ""))
                val v = a.multiply(b, MC).divide(BigDecimal(100), MC)
                Answer(v.toDouble(), fmt(v))
            } catch (_: Exception) {
                null
            }
        }
        if (!WORKISH.containsMatchIn(s) || NUMBER_ONLY.matches(s)) return null
        val tokens = tokenize(s)
        if (tokens.isNullOrEmpty()) return null
        return try {
            val v = parse(tokens)
            Answer(v.toDouble(), fmt(v))
        } catch (_: Exception) {
            null
        }
    }

    /* ---------------- units ---------------- */

    private val UNITS: Map<String, Pair<String, BigDecimal>> = buildMap {
        fun u(kind: String, f: String, vararg names: String) = names.forEach { put(it, kind to BigDecimal(f)) }
        // Length (metres)
        u("length", "0.000000001", "nm", "nanometer", "nanometers"); u("length", "0.000001", "um", "micron", "microns")
        u("length", "0.001", "mm", "millimeter", "millimeters", "millimetre"); u("length", "0.01", "cm", "centimeter", "centimeters", "centimetre")
        u("length", "1", "m", "meter", "meters", "metre", "metres"); u("length", "1000", "km", "kilometer", "kilometers", "kilometre", "kms")
        u("length", "0.0254", "in", "inch", "inches"); u("length", "0.3048", "ft", "feet", "foot"); u("length", "0.9144", "yd", "yard", "yards")
        u("length", "1609.344", "mi", "mile", "miles"); u("length", "1852", "nmi", "nauticalmile")
        // Mass (grams)
        u("mass", "0.001", "mg", "milligram", "milligrams"); u("mass", "1", "g", "gm", "gms", "gram", "grams", "gramme")
        u("mass", "1000", "kg", "kgs", "kilo", "kilos", "kilogram", "kilograms"); u("mass", "28.349523125", "oz", "ounce", "ounces")
        u("mass", "453.59237", "lb", "lbs", "pound", "pounds"); u("mass", "6350.29318", "stone", "st")
        u("mass", "1000000", "ton", "tons", "tonne", "tonnes", "t"); u("mass", "100000", "quintal", "quintals")
        u("mass", "11.6638038", "tola", "tolas"); u("mass", "0.2", "carat", "carats", "ct")
        // Volume (litres)
        u("volume", "0.001", "ml", "millilitre", "milliliter", "millilitres", "milliliters", "cc"); u("volume", "1", "l", "litre", "liter", "litres", "liters", "ltr")
        u("volume", "0.2365882365", "cup", "cups"); u("volume", "0.0295735295625", "floz"); u("volume", "3.785411784", "gal", "gallon", "gallons")
        u("volume", "0.473176473", "pint", "pints"); u("volume", "0.01478676478125", "tbsp"); u("volume", "0.00492892159375", "tsp")
        u("volume", "1000", "m3", "cbm")
        // Speed (m/s)
        u("speed", "0.27777777777777777777777777777778", "kmh", "kph", "kmph"); u("speed", "0.44704", "mph"); u("speed", "1", "mps")
        u("speed", "0.51444444444444444444444444444444", "knot", "knots", "kn")
        // Data (bytes)
        u("data", "1", "byte", "bytes"); u("data", "1000", "kb"); u("data", "1000000", "mb"); u("data", "1000000000", "gb"); u("data", "1000000000000", "tb")
        u("data", "1024", "kib"); u("data", "1048576", "mib"); u("data", "1073741824", "gib"); u("data", "1099511627776", "tib")
        // Time (seconds)
        u("time", "0.001", "ms", "millisecond", "milliseconds"); u("time", "1", "s", "sec", "secs", "second", "seconds")
        u("time", "60", "min", "mins", "minute", "minutes"); u("time", "3600", "h", "hr", "hrs", "hour", "hours")
        u("time", "86400", "day", "days"); u("time", "604800", "week", "weeks"); u("time", "2629746", "month", "months"); u("time", "31556952", "year", "years", "yr", "yrs")
        // Area (square metres)
        u("area", "0.0001", "sqcm"); u("area", "0.09290304", "sqft"); u("area", "1", "sqm"); u("area", "0.83612736", "sqyd", "gaj", "gaz")
        u("area", "0.00064516", "sqin"); u("area", "1000000", "sqkm"); u("area", "2589988.110336", "sqmi")
        u("area", "4046.8564224", "acre", "acres"); u("area", "10000", "hectare", "hectares", "ha"); u("area", "40.468564224", "cent", "cents")
        u("area", "101.17141056", "guntha", "gunthas")
        // Energy & power
        u("energy", "1", "j", "joule", "joules"); u("energy", "1000", "kj"); u("energy", "4.184", "cal", "calorie", "calories"); u("energy", "4184", "kcal")
        u("energy", "3600000", "kwh", "unit", "units")
        u("power", "1", "w", "watt", "watts"); u("power", "1000", "kw", "kilowatt", "kilowatts"); u("power", "745.69987158227022", "hp", "horsepower")
        // Pressure (pascals)
        u("pressure", "1", "pa"); u("pressure", "1000", "kpa"); u("pressure", "100000", "bar"); u("pressure", "6894.757293168", "psi"); u("pressure", "101325", "atm")
    }
    private val TEMPS = mapOf("c" to "C", "celsius" to "C", "°c" to "C", "degc" to "C", "f" to "F", "fahrenheit" to "F", "°f" to "F", "degf" to "F", "k" to "K", "kelvin" to "K")
    private fun toC(u: String, v: BigDecimal): BigDecimal = when (u) {
        "F" -> v.subtract(BigDecimal(32)).multiply(BigDecimal(5)).divide(BigDecimal(9), MC)
        "K" -> v.subtract(BigDecimal("273.15"))
        else -> v
    }
    private fun fromC(u: String, v: BigDecimal): BigDecimal = when (u) {
        "F" -> v.multiply(BigDecimal(9)).divide(BigDecimal(5), MC).add(BigDecimal(32))
        "K" -> v.add(BigDecimal("273.15"))
        else -> v
    }

    private val CURRENCY = setOf("usd", "inr", "eur", "gbp", "jpy", "aud", "cad", "sgd", "aed", "chf", "cny", "hkd", "nzd", "sek", "nok", "dkk", "krw", "myr", "thb", "zar", "brl", "mxn", "idr", "php", "try", "pln", "czk", "huf", "ils", "ron", "isk", "bgn")
    private val SYMBOLS = mapOf("$" to "usd", "₹" to "inr", "€" to "eur", "£" to "gbp", "¥" to "jpy", "rs" to "inr", "rupees" to "inr", "rupee" to "inr", "dollars" to "usd", "dollar" to "usd", "euros" to "eur", "euro" to "eur", "dirham" to "aed", "dirhams" to "aed")
    private val RE = Regex("^\\s*([$₹€£¥])?\\s*([\\d.,]+)\\s*(?:(k|lakhs?|lacs?|crores?|cr|million|mn)\\s+)?([a-z°$₹€£¥/0-9]+)?\\s+(?:to|in|into|=|as)\\s+([a-z°$₹€£¥/0-9]+)\\s*$", RegexOption.IGNORE_CASE)

    /** "sq ft" → "sqft", "km/h" → "kmh", "m/s" → "mps", "°C" → "°c". */
    private fun unitWords(q: String): String = q.lowercase()
        .replace(Regex("\\b(sq|square)\\s*\\.?\\s*(ft|feet|m|meters?|metres?|yd|yards?|in|inch|inches|km|mi|miles?|cm)\\b")) { m ->
            "sq" + when (val u = m.groupValues[2]) {
                "feet" -> "ft"; "meter", "meters", "metre", "metres" -> "m"; "yard", "yards" -> "yd"; "inch", "inches" -> "in"; "mile", "miles" -> "mi"
                else -> u
            }
        }
        .replace(Regex("\\bfl\\.?\\s*oz\\b"), "floz").replace(Regex("\\bnautical\\s+miles?\\b"), "nmi")
        .replace("m/s", "mps").replace("km/h", "kmh").replace(Regex("\\bdeg(rees?)?\\s*([cf])\\b")) { "deg" + it.groupValues[2] }

    /** Conversions show 6 significant digits (3,280.84 ft) — whole numbers stay whole. */
    private fun fmtUnit(v: BigDecimal): String {
        val a = v.abs()
        if (a.signum() == 0) return "0"
        if (a >= BigDecimal(1000000)) return fmt(v, 2)
        val r = v.round(MathContext(6, RoundingMode.HALF_UP))
        return fmt(r, 10)
    }

    /** "10 km to miles" → unit answer; "100 usd to inr" → a currency question (rate fetched elsewhere). */
    fun convert(q: String): Conversion? {
        val m = RE.find(unitWords(q.trim())) ?: return null
        var amount = try {
            BigDecimal(m.groupValues[2].replace(",", ""))
        } catch (_: Exception) {
            return null
        }
        m.groupValues[3].takeIf { it.isNotEmpty() }?.let { s -> SCALES[s]?.let { amount = amount.multiply(it) } }
        fun norm(u: String) = u.lowercase().replace("/", "")
        var from = norm(m.groupValues[4].ifEmpty { m.groupValues[1] })
        var to = norm(m.groupValues[5])
        from = SYMBOLS[from] ?: from
        to = SYMBOLS[to] ?: to
        if (from in CURRENCY && to in CURRENCY) return Conversion("currency", amount = amount.toDouble(), from = from.uppercase(), to = to.uppercase())
        val tf = TEMPS[from]
        val tt = TEMPS[to]
        if (tf != null && tt != null) {
            val v = fromC(tt, toC(tf, amount))
            return Conversion("unit", v.toDouble(), "${fmt(v, 2)} °$tt".replace("°K", "K"))
        }
        val a = UNITS[from] ?: return null
        val b = UNITS[to] ?: return null
        if (a.first != b.first) return null
        val v = amount.multiply(a.second, MC).divide(b.second, MC)
        return Conversion("unit", v.toDouble(), "${fmtUnit(v)} ${m.groupValues[5]}")
    }

    fun money(n: Double, code: String): String = try {
        NumberFormat.getCurrencyInstance().apply {
            currency = Currency.getInstance(code)
            maximumFractionDigits = 2
        }.format(n)
    } catch (_: Exception) {
        "${fmt(BigDecimal(n).setScale(2, RoundingMode.HALF_UP))} $code"
    }
}
