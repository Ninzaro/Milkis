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

    /** For example "Fri, 25 Dec", in the phone's language. */
    fun display(day: String, locale: Locale = Locale.getDefault()): String =
        format("EEE, d MMM", "UTC", locale).format(Date(toUtcMillis(day)))

    /** The calendar on screen works with midnight UTC. */
    fun toUtcMillis(day: String): Long = format("yyyy-MM-dd", "UTC").parse(day)!!.time

    fun fromUtcMillis(millis: Long): String = format("yyyy-MM-dd", "UTC").format(Date(millis))
}
