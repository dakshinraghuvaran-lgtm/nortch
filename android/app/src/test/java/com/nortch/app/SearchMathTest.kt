package com.nortch.app

import com.nortch.app.util.SearchMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SearchMathTest {
    @Test
    fun sums() {
        assertEquals("84", SearchMath.calculate("12*(3+4)")?.text)
        assertEquals("30", SearchMath.calculate("5 x 6")?.text)
        assertEquals("1", SearchMath.calculate("3 mod 2")?.text)
        assertEquals("450", SearchMath.calculate("18% of 2500")?.text)
        assertEquals("1.4142135624", SearchMath.calculate("sqrt 2")?.text)
        assertEquals("1,000,000", SearchMath.calculate("1000*1000")?.text)
        assertEquals("6.2831853072", SearchMath.calculate("2pi")?.text)
        assertEquals("0.5", SearchMath.calculate("1/2")?.text)
        assertNull(SearchMath.calculate("hello"))
        assertNull(SearchMath.calculate("123"))
        assertNull(SearchMath.calculate("2+"))
    }

    @Test
    fun units() {
        assertEquals("6.2137 miles", SearchMath.convert("10 km to miles")?.text)
        assertEquals("37.78 °C", SearchMath.convert("100 f to c")?.text)
        assertEquals("1,000 g", SearchMath.convert("1 kg to g")?.text)
        val c = SearchMath.convert("100 usd to inr")!!
        assertEquals("currency", c.kind)
        assertEquals("USD", c.from)
        assertEquals("INR", c.to)
        assertEquals("EUR", SearchMath.convert("₹500 to euro")?.to)
        assertNull(SearchMath.convert("10 km to kg"))
    }
}
