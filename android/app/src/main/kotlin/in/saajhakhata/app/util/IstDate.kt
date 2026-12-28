package `in`.saajhakhata.app.util

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** Days as yyyy-MM-dd text in Indian time, the way the server and the database keep them. */
object IstDate {
    private const val DAY_MS = 86_400_000L

    private fun format(pattern: String, zone: String, locale: Locale = Locale.US) =
        SimpleDateFormat(pattern, locale).apply { timeZone = TimeZone.getTimeZone(zone) }

    fun today(plusDays: Int = 0, now: Long = System.currentTimeMillis()): String =
        format("yyyy-MM-dd", "Asia/Kolkata").format(Date(now + plusDays * DAY_MS))

    /** Hour of the day in India, 0 to 23. */
    fun hour(now: Long = System.currentTimeMillis()): Int = format("H", "Asia/Kolkata").format(Date(now)).toInt()

    /** The day a moment falls on in India. */
    fun dayOf(millis: Long): String = today(now = millis)

    /** For example "25 Dec", in the phone's language. */
    fun short(day: String, locale: Locale = Locale.getDefault()): String =
        format("d MMM", "UTC", locale).format(Date(toUtcMillis(day)))

    /** 0 for Monday to 6 for Sunday. */
    fun weekday(day: String): Int = (format("u", "UTC").format(Date(toUtcMillis(day))).toInt() - 1)

    /** Moves a day by whole days. */
    fun plus(day: String, days: Int): String = fromUtcMillis(toUtcMillis(day) + days * DAY_MS)

    /** The month before or after. Months are yyyy-MM. */
    fun plusMonths(month: String, months: Int): String {
        val index = month.take(4).toInt() * 12 + month.takeLast(2).toInt() - 1 + months
        return "%04d-%02d".format(Locale.US, index / 12, index % 12 + 1)
    }

    fun daysIn(month: String): Int =
        ((toUtcMillis("${plusMonths(month, 1)}-01") - toUtcMillis("$month-01")) / DAY_MS).toInt()

    /** For example "December 2026", in the phone's language. */
    fun monthName(month: String, locale: Locale = Locale.getDefault()): String =
        format("LLLL yyyy", "UTC", locale).format(Date(toUtcMillis("$month-01")))

    /** For example "Fri", in the phone's language. */
    fun weekdayName(day: String, locale: Locale = Locale.getDefault()): String =
        format("EEE", "UTC", locale).format(Date(toUtcMillis(day)))

    /** For example "Fri, 25 Dec", in the phone's language. */
    fun display(day: String, locale: Locale = Locale.getDefault()): String =
        format("EEE, d MMM", "UTC", locale).format(Date(toUtcMillis(day)))

    /** The calendar on screen works with midnight UTC. */
    fun toUtcMillis(day: String): Long = format("yyyy-MM-dd", "UTC").parse(day)!!.time

    fun fromUtcMillis(millis: Long): String = format("yyyy-MM-dd", "UTC").format(Date(millis))
}
