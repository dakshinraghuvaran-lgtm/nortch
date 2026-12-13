package com.nortch.app.util

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.util.Currency
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.pow

/*
 * Nortch Search's quick answers: sums ("12*(3+4)", "sqrt 2", "18% of 2500"),
 * units ("10 km to miles", "100 f to c") and currencies ("100 usd to inr").
 * A small parser (nothing is ever run as code), ported from searchMath.js.
 */
object SearchMath {
    data class Answer(val value: Double, val text: String)
    data class Conversion(val kind: String, val value: Double = 0.0, val text: String = "", val amount: Double = 0.0, val from: String = "", val to: String = "")

    private val FUNCS: Map<String, (Double) -> Double> = mapOf(
        "sqrt" to { x -> kotlin.math.sqrt(x) },
        "cbrt" to { x -> Math.cbrt(x) },
        "abs" to { x -> abs(x) },
        "round" to { x -> floor(x + 0.5) },
        "floor" to { x -> floor(x) },
        "ceil" to { x -> kotlin.math.ceil(x) },
        "ln" to { x -> kotlin.math.ln(x) },
        "log" to { x -> kotlin.math.log10(x) },
        "sin" to { x -> kotlin.math.sin(x * PI / 180) },
        "cos" to { x -> kotlin.math.cos(x * PI / 180) },
        "tan" to { x -> kotlin.math.tan(x * PI / 180) },
    )
    private val CONSTS = mapOf("pi" to PI, "e" to Math.E)

    private data class Tok(val t: String, val v: String = "", val n: Double = 0.0)

    private fun tokenize(src: String): List<Tok>? {
        val s = src.lowercase().replace(",", "").replace("×", "*").replace("÷", "/").replace("**", "^")
        val out = ArrayList<Tok>()
        var i = 0
        while (i < s.length) {
            val c = s[i]
            when {
                c == ' ' -> i++
                c.isDigit() || c == '.' -> {
                    var j = i
                    while (j < s.length && (s[j].isDigit() || s[j] == '.')) j++
                    if (j < s.length && s[j] == 'e' && j + 1 < s.length && (s[j + 1].isDigit() || s[j + 1] == '+' || s[j + 1] == '-')) {
                        j++
                        if (s[j] == '+' || s[j] == '-') j++
                        while (j < s.length && s[j].isDigit()) j++
                    }
                    val n = s.substring(i, j).toDoubleOrNull() ?: return null
                    if (!n.isFinite()) return null
                    out += Tok("n", n = n)
                    i = j
                }
                c in 'a'..'z' -> {
                    var j = i
                    while (j < s.length && s[j] in 'a'..'z') j++
                    when (val w = s.substring(i, j)) {
                        "x" -> out += Tok("op", "*")
                        "mod" -> out += Tok("op", "%")
                        else -> out += Tok("id", w)
                    }
                    i = j
                }
                "+-*/%^()".contains(c) -> {
                    out += if (c == '(' || c == ')') Tok(c.toString(), c.toString()) else Tok("op", c.toString())
                    i++
                }
                else -> return null
            }
        }
        return out
    }

    private class Bad : Exception()

    private fun parse(tokens: List<Tok>): Double {
        var p = 0
        fun peek() = tokens.getOrNull(p)
        fun eat() = tokens.getOrNull(p++)
        lateinit var expr: () -> Double
        lateinit var power: () -> Double
        fun primary(): Double {
            val t = eat() ?: throw Bad()
            if (t.t == "n") return t.n
            if (t.t == "(") {
                val v = expr()
                if (eat()?.t != ")") throw Bad()
                return v
            }
            if (t.t == "id") {
                CONSTS[t.v]?.let { return it }
                FUNCS[t.v]?.let { return it(power()) }
            }
            throw Bad()
        }
        fun unary(): Double {
            val t = peek()
            if (t?.t == "op" && (t.v == "-" || t.v == "+")) {
                eat()
                val v = unary()
                return if (t.v == "-") -v else v
            }
            return primary()
        }
        power = {
            val b = unary()
            if (peek()?.t == "op" && peek()?.v == "^") {
                eat()
                b.pow(power())
            } else b
        }
        fun term(): Double {
            var v = power()
            while (true) {
                val t = peek()
                if (t?.t == "op" && "*/%".contains(t.v)) {
                    eat()
                    val r = power()
                    v = when (t.v) {
                        "*" -> v * r
                        "/" -> v / r
                        else -> v % r
                    }
                } else if (t != null && (t.t == "(" || t.t == "id" || t.t == "n")) {
                    v *= power()
                } else return v
            }
        }
        expr = {
            var v = term()
            while (peek()?.t == "op" && (peek()?.v == "+" || peek()?.v == "-")) {
                val op = eat()!!.v
                val r = term()
                v = if (op == "+") v + r else v - r
            }
            v
        }
        val v = expr()
        if (p != tokens.size) throw Bad()
        return v
    }

    private fun plain(v: Double): String = BigDecimal(v.toString()).stripTrailingZeros().toPlainString().let { if (it == "-0") "0" else it }

    private fun group(int: String): String {
        val neg = int.startsWith("-")
        val digits = if (neg) int.substring(1) else int
        val sb = StringBuilder()
        digits.forEachIndexed { i, ch ->
            if (i > 0 && (digits.length - i) % 3 == 0) sb.append(',')
            sb.append(ch)
        }
        return (if (neg) "-" else "") + sb
    }

    fun fmt(n: Double): String? {
        if (!n.isFinite()) return null
        val a = abs(n)
        if (a != 0.0 && (a >= 1e15 || a < 1e-6)) {
            val s = String.format(java.util.Locale.ROOT, "%.6e", n)
            val mant = s.substringBefore('e').replace(Regex("\\.?0+$"), "")
            val exp = s.substringAfter('e').toInt()
            return mant + "e" + (if (exp >= 0) "+" else "-") + abs(exp)
        }
        val r = floor(n * 1e10 + 0.5) / 1e10
        val str = plain(r)
        val int = str.substringBefore('.')
        val dec = if (str.contains('.')) str.substringAfter('.') else ""
        return if (dec.isNotEmpty()) "${group(int)}.$dec" else group(int)
    }

    private val PCT = Regex("^([\\d.,]+)\\s*%\\s*of\\s*([\\d.,]+)$", RegexOption.IGNORE_CASE)
    private val WORKISH = Regex("[+\\-*/^%×÷(]|\\d\\s*x\\s*[\\d(]|\\bmod\\b|\\b(sqrt|cbrt|abs|ln|log|sin|cos|tan|pi|round|floor|ceil)\\b|\\dpi\\b", RegexOption.IGNORE_CASE)
    private val NUMBER_ONLY = Regex("^[\\d.,\\s]+$")

    /** "12*(3+4)" → 84; null if it isn't a sum. */
    fun calculate(q: String): Answer? {
        val s = q.trim().removePrefix("=")
        PCT.find(s)?.let { m ->
            val a = m.groupValues[1].replace(",", "").toDoubleOrNull() ?: return null
            val b = m.groupValues[2].replace(",", "").toDoubleOrNull() ?: return null
            val v = a / 100 * b
            return if (v.isFinite()) Answer(v, fmt(v)!!) else null
        }
        if (!WORKISH.containsMatchIn(s) || NUMBER_ONLY.matches(s)) return null
        val tokens = tokenize(s)
        if (tokens.isNullOrEmpty()) return null
        return try {
            val v = parse(tokens)
            fmt(v)?.let { Answer(v, it) }
        } catch (_: Exception) {
            null
        }
    }

    private val UNITS: Map<String, Pair<String, Double>> = buildMap {
        fun u(kind: String, f: Double, vararg names: String) = names.forEach { put(it, kind to f) }
        u("length", 0.001, "mm"); u("length", 0.01, "cm"); u("length", 1.0, "m", "meter", "meters", "metre"); u("length", 1000.0, "km", "kilometer", "kilometers")
        u("length", 0.0254, "in", "inch", "inches"); u("length", 0.3048, "ft", "feet", "foot"); u("length", 0.9144, "yd", "yard", "yards")
        u("length", 1609.344, "mi", "mile", "miles")
        u("mass", 0.001, "mg"); u("mass", 1.0, "g", "gram", "grams"); u("mass", 1000.0, "kg", "kgs", "kilo", "kilos"); u("mass", 28.349523, "oz")
        u("mass", 453.59237, "lb", "lbs", "pound", "pounds"); u("mass", 1e6, "ton", "tonne")
        u("volume", 0.001, "ml"); u("volume", 1.0, "l", "litre", "liter", "litres", "liters"); u("volume", 0.24, "cup", "cups"); u("volume", 0.0295735, "floz")
        u("volume", 3.78541, "gal", "gallon", "gallons"); u("volume", 0.0147868, "tbsp"); u("volume", 0.00492892, "tsp")
        u("speed", 1 / 3.6, "kmh", "kph"); u("speed", 0.44704, "mph"); u("speed", 1.0, "mps"); u("speed", 0.514444, "knots")
        u("data", 1.0, "b"); u("data", 1e3, "kb"); u("data", 1e6, "mb"); u("data", 1e9, "gb"); u("data", 1e12, "tb")
        u("time", 1.0, "s", "sec", "secs", "seconds"); u("time", 60.0, "min", "mins", "minutes"); u("time", 3600.0, "h", "hr", "hrs", "hour", "hours")
        u("time", 86400.0, "day", "days"); u("time", 604800.0, "week", "weeks")
        u("area", 0.092903, "sqft"); u("area", 1.0, "sqm"); u("area", 4046.86, "acre", "acres"); u("area", 10000.0, "hectare", "hectares")
    }
    private val TEMPS = mapOf("c" to "C", "celsius" to "C", "°c" to "C", "f" to "F", "fahrenheit" to "F", "°f" to "F", "k" to "K", "kelvin" to "K")
    private fun toC(u: String, v: Double) = when (u) {
        "F" -> (v - 32) * 5 / 9
        "K" -> v - 273.15
        else -> v
    }
    private fun fromC(u: String, v: Double) = when (u) {
        "F" -> v * 9 / 5 + 32
        "K" -> v + 273.15
        else -> v
    }

    private val CURRENCY = setOf("usd", "inr", "eur", "gbp", "jpy", "aud", "cad", "sgd", "aed", "chf", "cny", "hkd", "nzd", "sek", "nok", "dkk", "krw", "myr", "thb", "zar", "brl", "mxn", "idr", "php", "try", "pln", "czk", "huf", "ils", "ron", "isk", "bgn")
    private val SYMBOLS = mapOf("$" to "usd", "₹" to "inr", "€" to "eur", "£" to "gbp", "¥" to "jpy", "rs" to "inr", "rupees" to "inr", "rupee" to "inr", "dollars" to "usd", "dollar" to "usd", "euros" to "eur", "euro" to "eur")
    private val RE = Regex("^\\s*([$₹€£¥])?\\s*([\\d.,]+)\\s*([a-z°$₹€£¥/]+)?\\s+(?:to|in|into|=|as)\\s+([a-z°$₹€£¥/]+)\\s*$", RegexOption.IGNORE_CASE)

    private fun fixed(v: Double, digits: Int) = BigDecimal(v).setScale(digits, RoundingMode.HALF_UP).toDouble()

    /** "10 km to miles" → unit answer; "100 usd to inr" → a currency question (rate fetched elsewhere). */
    fun convert(q: String): Conversion? {
        val m = RE.find(q.trim()) ?: return null
        val amount = m.groupValues[2].replace(",", "").toDoubleOrNull() ?: return null
        if (!amount.isFinite()) return null
        fun norm(u: String) = u.lowercase().replace("/", "")
        var from = norm(m.groupValues[3].ifEmpty { m.groupValues[1] })
        var to = norm(m.groupValues[4])
        from = SYMBOLS[from] ?: from
        to = SYMBOLS[to] ?: to
        if (from in CURRENCY && to in CURRENCY) return Conversion("currency", amount = amount, from = from.uppercase(), to = to.uppercase())
        val tf = TEMPS[from]
        val tt = TEMPS[to]
        if (tf != null && tt != null) {
            val v = fromC(tt, toC(tf, amount))
            return Conversion("unit", v, "${fmt(floor(v * 100 + 0.5) / 100)} °$tt".replace("°K", "K"))
        }
        val a = UNITS[from] ?: return null
        val b = UNITS[to] ?: return null
        if (a.first != b.first) return null
        val v = amount * a.second / b.second
        val digits = if (abs(v) >= 100) 2 else 4
        return Conversion("unit", v, "${fmt(fixed(v, digits))} ${m.groupValues[4]}")
    }

    fun money(n: Double, code: String): String = try {
        NumberFormat.getCurrencyInstance().apply {
            currency = Currency.getInstance(code)
            maximumFractionDigits = 2
        }.format(n)
    } catch (_: Exception) {
        "${fmt(floor(n * 100 + 0.5) / 100)} $code"
    }
}
