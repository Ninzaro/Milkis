package `in`.saajhakhata.app.util

import org.junit.Assert.assertEquals
import org.junit.Test

class FormatTest {
    @Test
    fun `quantities are shown in full and money with two decimals`() {
        assertEquals("1.5 L", formatQuantity(1500, "L"))
        assertEquals("0.25 L", formatQuantity(250, "L"))
        assertEquals("10 kg", formatQuantity(10_000, "kg"))
        assertEquals("0 L", formatQuantity(0, "L"))
        assertEquals("₹1,234.50", formatMoney(123_450))
    }
}
