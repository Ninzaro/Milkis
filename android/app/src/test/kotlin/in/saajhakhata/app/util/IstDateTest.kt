package `in`.saajhakhata.app.util

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class IstDateTest {

    @Test
    fun `the day changes at midnight in India, not in London`() {
        val halfPastSixInTheEveningUtc = IstDate.toUtcMillis("2026-12-24") + (18 * 60 + 30) * 60_000L
        assertEquals("2026-12-25", IstDate.today(now = halfPastSixInTheEveningUtc))
        assertEquals("2026-12-24", IstDate.today(now = halfPastSixInTheEveningUtc - 1))
        assertEquals("2027-01-01", IstDate.today(plusDays = 7, now = halfPastSixInTheEveningUtc))
    }

    @Test
    fun `a day picked on the calendar comes back as the same day`() {
        assertEquals("2028-02-29", IstDate.fromUtcMillis(IstDate.toUtcMillis("2028-02-29")))
        assertEquals("Fri, 25 Dec", IstDate.display("2026-12-25", Locale.US))
    }

    @Test
    fun `months and weekdays`() {
        assertEquals("2027-01", IstDate.plusMonths("2026-12", 1))
        assertEquals("2025-12", IstDate.plusMonths("2026-01", -1))
        assertEquals(31, IstDate.daysIn("2026-12"))
        assertEquals(28, IstDate.daysIn("2027-02"))
        assertEquals(0, IstDate.weekday("2026-12-28")) // a Monday
        assertEquals(6, IstDate.weekday("2026-12-27"))
        assertEquals("2027-01-01", IstDate.plus("2026-12-31", 1))
        assertEquals("December 2026", IstDate.monthName("2026-12", Locale.US))
        assertEquals("25 Dec", IstDate.short("2026-12-25", Locale.US))
        assertEquals(5, IstDate.hour(IstDate.toUtcMillis("2026-12-24"))) // midnight in London is 5:30 in India
    }
}
