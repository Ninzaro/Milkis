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
}
