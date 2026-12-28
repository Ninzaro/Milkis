package `in`.saajhakhata.app.book

import `in`.saajhakhata.app.data.local.entity.LedgerEntryEntity
import `in`.saajhakhata.app.data.local.entity.SkipEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MonthModelTest {
    private fun entry(day: String, qty: Long, state: String, item: String = "milk") = LedgerEntryEntity(
        id = "$day$item$state", tenantId = "t", debtorId = "d", itemId = item, serviceDate = day,
        qtyMilli = qty, ratePaise = 6000, amountPaise = qty * 6, confirmState = state
    )

    private fun cell(page: List<List<DayCell?>>, day: Int) = page.flatten().filterNotNull()[day - 1]

    @Test
    fun `weeks start on Monday and always have seven days`() {
        val page = monthPage("2026-12", emptyList(), emptyList()) // 1 December 2026 is a Tuesday
        assertEquals(5, page.size)
        assertTrue(page.all { it.size == 7 })
        assertNull(page[0][0])
        assertEquals("2026-12-01", page[0][1]?.date)
        assertEquals("2026-12-31", page[4][3]?.date)
        assertEquals(29, monthPage("2028-02", emptyList(), emptyList()).flatten().filterNotNull().size)
    }

    @Test
    fun `a day shows its milk, its state, and that there was more`() {
        val page = monthPage(
            "2026-12",
            listOf(
                entry("2026-12-20", 1500, "AUTO_CONFIRMED"),
                entry("2026-12-21", 1500, "DISPUTED"), entry("2026-12-21", 500, "CONFIRMED", "curd"),
                entry("2026-12-22", 1500, "PENDING_CONFIRM"),
                entry("2026-12-23", 250, "CONFIRMED", "curd")
            ),
            listOf(SkipEntity("s", "t", "d", "2026-12-22", "2026-12-25"))
        )
        assertEquals(DayState.AGREED, cell(page, 20).state)
        assertEquals(DayCell("2026-12-21", 21, DayState.QUESTIONED, 1500, hasMore = true), cell(page, 21))
        assertEquals(DayState.WRITTEN, cell(page, 22).state) // delivered although on holiday
        assertEquals(DayCell("2026-12-23", 23, DayState.AGREED, null, hasMore = true), cell(page, 23))
        assertEquals(DayState.HOLIDAY, cell(page, 24).state)
        assertEquals(DayState.EMPTY, cell(page, 26).state)
    }
}
