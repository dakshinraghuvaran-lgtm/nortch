package com.nortch.app

import com.nortch.app.util.SearchMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

class SearchMathTest {
    @Before
    fun western() {
        SearchMath.indian = false
    }

    private fun calc(q: String) = SearchMath.calculate(q)?.text
    private fun conv(q: String) = SearchMath.convert(q)?.text

    @Test
    fun sums() {
        assertEquals("84", calc("12*(3+4)"))
        assertEquals("30", calc("5 x 6"))
        assertEquals("1", calc("3 mod 2"))
        assertEquals("450", calc("18% of 2500"))
        assertEquals("1.4142135624", calc("sqrt 2"))
        assertEquals("1,000,000", calc("1000*1000"))
        assertEquals("6.2831853072", calc("2pi"))
        assertEquals("0.5", calc("1/2"))
        assertNull(calc("hello"))
        assertNull(calc("123"))
        assertNull(calc("2+"))
    }

    @Test
    fun exactDecimals() {
        // Floating point would say 0.30000000000000004 and lose the last digits of big numbers.
        assertEquals("0.3", calc("0.1+0.2"))
        assertEquals("123,456,789.123", calc("123456789.123 * 1"))
        assertEquals("0.3333333333", calc("1/3"))
        assertEquals("1,428,571.4285714286", calc("1 crore / 7"))
        assertEquals("3", calc("1.1 + 1.9"))
        assertEquals("0", calc("0.1*3 - 0.3"))
        assertEquals("1,024", calc("2^10"))
        assertEquals("0.125", calc("2^-3"))
        assertEquals("9,007,199,254,740,993", calc("9007199254740992 + 1"))
    }

    @Test
    fun percentLikeAPhoneCalculator() {
        assertEquals("590", calc("500 + 18%"))
        assertEquals("425", calc("500 - 15%"))
        assertEquals("0.1", calc("10%"))
        assertEquals("1", calc("10 % 3"))
        assertEquals("460", calc("15% of 3000 + 10"))
    }

    @Test
    fun indianNumbersAndSymbols() {
        assertEquals("500,000", calc("5 lakh"))
        assertEquals("2,083,333.3333333333", calc("2.5 crore / 12"))
        assertEquals("100", calc("1,00,000 / 1000"))
        assertEquals("12", calc("√144"))
        assertEquals("3.1415926536", calc("π"))
        assertEquals("25", calc("5²"))
        assertEquals("120", calc("5!"))
        assertEquals("42", calc("6 × 7"))
        assertEquals("4", calc("8 ÷ 2"))
        SearchMath.indian = true
        assertEquals("12,34,56,789", calc("123456789*1"))
        assertEquals("1,00,000", calc("1000*100"))
        assertEquals("999", calc("999*1"))
        SearchMath.indian = false
    }

    @Test
    fun functions() {
        assertEquals("0.5", calc("sin 30"))
        assertEquals("0", calc("cos 90"))
        assertEquals("1", calc("tan 45"))
        assertEquals("2", calc("log 100"))
        assertEquals("10", calc("log2 1024"))
        assertEquals("3", calc("round 2.5"))
        assertEquals("3", calc("cbrt 27"))
        assertNull(calc("1/0"))
        assertNull(calc("sqrt(-1)"))
    }

    @Test
    fun units() {
        assertEquals("6.21371 miles", conv("10 km to miles"))
        assertEquals("37.78 °C", conv("100 f to c"))
        assertEquals("1,000 g", conv("1 kg to g"))
        assertEquals("0.000001 km", conv("1 mm to km"))
        assertEquals("92.903 sqm", conv("1000 sq ft to sqm"))
        assertEquals("11.6638 g", conv("1 tola in g"))
        assertEquals("100 kg", conv("1 quintal to kg"))
        assertEquals("2.20462 lb", conv("1 kg to lb"))
        assertEquals("2.26796 kg", conv("5 pounds to kg"))
        assertEquals("27.7778 mps", conv("100 km/h to m/s"))
        assertEquals("1.07374 gb", conv("1 gib to gb"))
        assertEquals("212 °F", conv("100 degrees c to f"))
        assertEquals("26.85 °C", conv("300 k to c"))
        assertEquals("1,000,000,000,000 bytes", conv("1 tb to bytes"))
        assertNull(SearchMath.convert("10 km to kg"))
        val c = SearchMath.convert("100 usd to inr")!!
        assertEquals("currency", c.kind)
        assertEquals("USD", c.from)
        assertEquals("INR", c.to)
        assertEquals("EUR", SearchMath.convert("₹500 to euro")?.to)
        assertEquals(500000.0, SearchMath.convert("5 lakh rupees to usd")!!.amount, 0.001)
    }
}
