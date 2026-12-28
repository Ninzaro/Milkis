package `in`.saajhakhata.app.util

import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale
import kotlin.math.abs

/** Indian commas, and paise only when there are some: "₹1,23,456" and "₹90.50". */
fun formatMoney(amountPaise: Long): String {
    val rupees = (abs(amountPaise) / 100).toString()
    val head = rupees.dropLast(3)
    val grouped = if (head.isEmpty()) rupees else head.reversed().chunked(2).joinToString(",").reversed() + "," + rupees.takeLast(3)
    val paise = abs(amountPaise) % 100
    val sign = if (amountPaise < 0) "−" else ""
    return "$sign₹$grouped" + if (paise == 0L) "" else String.format(Locale.US, ".%02d", paise)
}

/** 1500 is "1.5 L" and 250 is "0.25 L": never rounded, because people compare it with what they got. */
fun formatQuantity(qtyMilli: Long, unitCode: String): String =
    "${BigDecimal.valueOf(qtyMilli, 3).stripTrailingZeros().toPlainString()} $unitCode".trim()

/** Typed rupees as paise, exactly: "19.99" is 1999. Null when it is not a number. */
fun rupeesToPaise(typed: String): Long? = scaled(typed, 2)

/** A typed quantity in thousandths: "0.29" is 290. Null when it is not a number. */
fun quantityToMilli(typed: String): Long? = scaled(typed, 3)

private fun scaled(typed: String, places: Int): Long? =
    typed.trim().toBigDecimalOrNull()?.movePointRight(places)?.setScale(0, RoundingMode.HALF_UP)?.toLong()
