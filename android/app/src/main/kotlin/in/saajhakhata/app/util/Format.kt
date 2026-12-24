package `in`.saajhakhata.app.util

import java.math.BigDecimal
import java.util.Locale

fun formatMoney(amountPaise: Long): String = String.format(Locale.US, "₹%,.2f", amountPaise / 100.0)

/** 1500 is "1.5 L" and 250 is "0.25 L": never rounded, because people compare it with what they got. */
fun formatQuantity(qtyMilli: Long, unitCode: String): String =
    "${BigDecimal.valueOf(qtyMilli, 3).stripTrailingZeros().toPlainString()} $unitCode".trim()
