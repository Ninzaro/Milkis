package `in`.saajhakhata.domain.money

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

class MoneyMathTest {

    @Test
    fun `calculates standard milk order correctly`() {
        // 1.5 L of milk at ₹60 / L (6000 paise) -> ₹90 (9000 paise)
        val result = MoneyMath.amountPaise(qtyMilli = 1500L, ratePaise = 6000L)
        assertThat(result).isEqualTo(9000L)
    }

    @Test
    fun `calculates paneer in grams correctly`() {
        // 200 g of paneer (unit = g, 200000 milli-units) at 40 paise/g -> ₹80 (8000 paise)
        val result = MoneyMath.amountPaise(qtyMilli = 200_000L, ratePaise = 40L)
        assertThat(result).isEqualTo(8000L)
    }

    @Test
    fun `zero quantity returns zero amount`() {
        val result = MoneyMath.amountPaise(qtyMilli = 0L, ratePaise = 6000L)
        assertThat(result).isEqualTo(0L)
    }

    @Test
    fun `rounds half-up properly`() {
        // num = 1 * 500 = 500 -> (500 + 500) / 1000 = 1 paise
        assertThat(MoneyMath.amountPaise(1L, 500L)).isEqualTo(1L)

        // num = 1 * 499 = 499 -> (499 + 500) / 1000 = 0 paise
        assertThat(MoneyMath.amountPaise(1L, 499L)).isEqualTo(0L)
    }

    @Test
    fun `rejects negative quantity`() {
        assertThatThrownBy { MoneyMath.amountPaise(-1L, 6000L) }
            .isInstanceOf(IllegalArgumentException::class.java)
            .hasMessageContaining("qty_milli must be non-negative")
    }

    @Test
    fun `rejects non-positive rate`() {
        assertThatThrownBy { MoneyMath.amountPaise(1000L, 0L) }
            .isInstanceOf(IllegalArgumentException::class.java)
            .hasMessageContaining("rate_paise must be positive")

        assertThatThrownBy { MoneyMath.amountPaise(1000L, -50L) }
            .isInstanceOf(IllegalArgumentException::class.java)
            .hasMessageContaining("rate_paise must be positive")
    }

    @Test
    fun `rejects quantity exceeding cap`() {
        assertThatThrownBy {
            MoneyMath.amountPaise(qtyMilli = 101L, ratePaise = 100L, maxQtyMilli = 100L)
        }.isInstanceOf(IllegalArgumentException::class.java)
            .hasMessageContaining("exceeds maximum allowed cap")
    }
}
