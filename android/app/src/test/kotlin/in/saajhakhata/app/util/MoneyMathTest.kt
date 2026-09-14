package `in`.saajhakhata.app.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class MoneyMathTest {

    @Test
    fun testStandardMilkOrder() {
        // 1.5 L of milk at ₹60 / L (6000 paise) -> ₹90 (9000 paise)
        val result = MoneyMath.amountPaise(qtyMilli = 1500L, ratePaise = 6000L)
        assertEquals(9000L, result)
    }

    @Test
    fun testPaneerInGrams() {
        // 200 g of paneer (unit = g, 200000 milli-units) at 40 paise/g -> ₹80 (8000 paise)
        val result = MoneyMath.amountPaise(qtyMilli = 200_000L, ratePaise = 40L)
        assertEquals(8000L, result)
    }

    @Test
    fun testZeroQuantity() {
        val result = MoneyMath.amountPaise(qtyMilli = 0L, ratePaise = 6000L)
        assertEquals(0L, result)
    }

    @Test
    fun testHalfUpRounding() {
        // 1 * 500 = 500 -> (500 + 500) / 1000 = 1 paise
        assertEquals(1L, MoneyMath.amountPaise(1L, 500L))

        // 1 * 499 = 499 -> (499 + 500) / 1000 = 0 paise
        assertEquals(0L, MoneyMath.amountPaise(1L, 499L))
    }

    @Test
    fun testRejectsNegativeQuantity() {
        assertThrows(IllegalArgumentException::class.java) {
            MoneyMath.amountPaise(-1L, 6000L)
        }
    }

    @Test
    fun testRejectsNonPositiveRate() {
        assertThrows(IllegalArgumentException::class.java) {
            MoneyMath.amountPaise(1000L, 0L)
        }
        assertThrows(IllegalArgumentException::class.java) {
            MoneyMath.amountPaise(1000L, -50L)
        }
    }

    @Test
    fun testRejectsQuantityExceedingCap() {
        assertThrows(IllegalArgumentException::class.java) {
            MoneyMath.amountPaise(qtyMilli = 101L, ratePaise = 100L, maxQtyMilli = 100L)
        }
    }
}
