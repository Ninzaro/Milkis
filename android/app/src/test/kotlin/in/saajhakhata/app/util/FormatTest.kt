package `in`.saajhakhata.app.util

import org.junit.Assert.assertEquals
import org.junit.Test

class FormatTest {
    @Test
    fun `quantities are shown in full and money the Indian way`() {
        assertEquals("1.5 L", formatQuantity(1500, "L"))
        assertEquals("0.25 L", formatQuantity(250, "L"))
        assertEquals("10 kg", formatQuantity(10_000, "kg"))
        assertEquals("0 L", formatQuantity(0, "L"))
        assertEquals("₹1,234.50", formatMoney(123_450))
        assertEquals("₹12,34,567", formatMoney(123_456_700))
        assertEquals("₹90", formatMoney(9_000))
        assertEquals("−₹200.05", formatMoney(-20_005))
        assertEquals("₹0", formatMoney(0))
    }

    @Test
    fun `typed amounts lose nothing`() {
        assertEquals(1999L, rupeesToPaise("19.99")) // 19.99 * 100 is 1998.99… in floating point
        assertEquals(6000L, rupeesToPaise("60"))
        assertEquals(290L, quantityToMilli("0.29"))
        assertEquals(1500L, quantityToMilli(" 1.5 "))
        assertEquals(null, rupeesToPaise(""))
        assertEquals(null, quantityToMilli("1.5.2"))
    }
}
