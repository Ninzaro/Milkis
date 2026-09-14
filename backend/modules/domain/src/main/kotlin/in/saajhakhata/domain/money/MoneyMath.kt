package `in`.saajhakhata.domain.money

/**
 * Domain arithmetic invariants for money and quantities.
 *
 * References: docs/design.md (K10, §19), code-review skill.
 * - Money is strictly represented as Long paise (1 INR = 100 paise).
 * - Quantities are strictly represented as Long milli-units (1.000 unit = 1000 milli-units).
 * - Rounding is strictly half-up using integer arithmetic.
 */
object MoneyMath {

    const val DEFAULT_MAX_QTY_MILLI: Long = 1_000_000_000L // 1,000,000 units default cap

    /**
     * Calculates the amount in paise for a given quantity and rate.
     *
     * @param qtyMilli non-negative quantity in milli-units (e.g. 1500 for 1.5 L, 200000 for 200 g)
     * @param ratePaise positive rate in paise per 1.000 unit
     * @param maxQtyMilli optional upper bound on quantity (defaults to 1,000,000,000)
     * @return non-negative amount in paise, rounded half-up
     * @throws IllegalArgumentException if qtyMilli < 0, ratePaise <= 0, or qtyMilli > maxQtyMilli
     * @throws ArithmeticException if multiplication overflows Long
     */
    @JvmStatic
    fun amountPaise(
        qtyMilli: Long,
        ratePaise: Long,
        maxQtyMilli: Long? = DEFAULT_MAX_QTY_MILLI
    ): Long {
        require(qtyMilli >= 0) { "qty_milli must be non-negative, got $qtyMilli" }
        require(ratePaise > 0) { "rate_paise must be positive, got $ratePaise" }

        val cap = maxQtyMilli ?: DEFAULT_MAX_QTY_MILLI
        require(qtyMilli <= cap) { "qty_milli $qtyMilli exceeds maximum allowed cap of $cap" }

        val num = Math.multiplyExact(qtyMilli, ratePaise)
        return (num + 500L) / 1000L
    }
}
