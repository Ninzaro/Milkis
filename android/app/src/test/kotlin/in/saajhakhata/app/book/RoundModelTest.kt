package `in`.saajhakhata.app.book

import `in`.saajhakhata.app.data.local.entity.DebtorEntity
import `in`.saajhakhata.app.data.local.entity.IntentEntity
import `in`.saajhakhata.app.data.local.entity.ItemEntity
import `in`.saajhakhata.app.data.local.entity.LedgerEntryEntity
import `in`.saajhakhata.app.data.local.entity.SkipEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RoundModelTest {
    private val today = "2026-12-28"

    private fun home(id: String, seq: Int) = DebtorEntity(id = id, tenantId = "t", name = id, routeSeq = seq)
    private fun item(id: String, sku: String) =
        ItemEntity(id = id, tenantId = "t", sku = sku, name = sku, unitCode = "L", stepMilli = 500, defaultRatePaise = 6000)
    private fun entry(home: String, day: String, qty: Long, item: String = "m") = LedgerEntryEntity(
        id = "$home$day$item", tenantId = "t", debtorId = home, itemId = item, serviceDate = day,
        qtyMilli = qty, ratePaise = 6000, amountPaise = qty * 6
    )

    // As the database returns them: by product code, so curd comes before milk
    private val items = listOf(item("c", "curd"), item("m", "milk"))

    private fun round(
        homes: List<DebtorEntity>,
        written: List<LedgerEntryEntity> = emptyList(),
        lastDays: List<LedgerEntryEntity> = emptyList(),
        skips: List<SkipEntity> = emptyList(),
        intents: List<IntentEntity> = emptyList()
    ) = roundOf(homes, items, today, written, lastDays, skips, intents)

    @Test
    fun `one order for guests does not change the usual`() {
        val days = listOf(
            entry("a", "2026-12-24", 1500), entry("a", "2026-12-25", 1500),
            entry("a", "2026-12-26", 1500), entry("a", "2026-12-27", 4000),
            entry("a", "2026-12-26", 500, "c") // curd once in four days is not usual
        )
        assertEquals(listOf(Line("m", 1500)), usualLines(days).getValue("a"))
    }

    @Test
    fun `when quantities are equally common the latest wins, and days without milk are left out`() {
        val days = listOf(entry("a", "2026-12-24", 1000), entry("a", "2026-12-25", 0), entry("a", "2026-12-26", 2000))
        assertEquals(listOf(Line("m", 2000)), usualLines(days).getValue("a"))
    }

    @Test
    fun `an order for today replaces the usual quantity of that product only`() {
        val days = listOf(entry("a", "2026-12-27", 1000), entry("a", "2026-12-27", 500, "c"))
        val door = round(
            listOf(home("a", 1)), lastDays = days, intents = listOf(IntentEntity("t", "a", "m", today, 2500))
        ).single()
        assertEquals(listOf(Line("m", 2500), Line("c", 500)), door.lines)
        assertTrue(door.asked)
    }

    @Test
    fun `an order for another day changes nothing, and a new home starts with one litre of milk`() {
        val door = round(listOf(home("a", 1)), intents = listOf(IntentEntity("t", "a", "m", "2026-12-29", 2500))).single()
        assertEquals(listOf(Line("m", 1000)), door.lines)
        assertFalse(door.asked)
    }

    @Test
    fun `the round goes on to the next waiting home and comes back for the one passed by`() {
        val homes = listOf(home("a", 1), home("b", 2), home("c", 3), home("d", 4))
        val away = listOf(SkipEntity("s", "t", "c", "2026-12-27", "2026-12-30"))
        val doors = round(homes, written = listOf(entry("b", today, 1000)), skips = away)

        assertEquals("2026-12-30", doors[2].holidayUntil)
        assertEquals("d", nextDoor(doors, after = 1)?.debtor?.id)
        assertEquals("a", nextDoor(doors, after = 3)?.debtor?.id)

        val allDone = round(homes, written = listOf("a", "b", "d").map { entry(it, today, 1000) }, skips = away)
        assertNull(nextDoor(allDone, after = 3))
    }

    @Test
    fun `a home that took nothing today counts as done`() {
        assertTrue(round(listOf(home("a", 1)), written = listOf(entry("a", today, 0))).single().isDone)
    }
}
