package `in`.saajhakhata.app.book

import `in`.saajhakhata.app.data.local.entity.LedgerEntryEntity
import `in`.saajhakhata.app.data.local.entity.SkipEntity
import `in`.saajhakhata.app.util.IstDate

enum class DayState { EMPTY, WRITTEN, AGREED, QUESTIONED, HOLIDAY }

data class DayCell(
    val date: String,
    val dayOfMonth: Int,
    val state: DayState,
    /** The month's main product, usually milk. Null when none was written. */
    val qtyMilli: Long?,
    /** Something besides the main product was written. */
    val hasMore: Boolean
)

private val AGREED = setOf(
    LedgerEntryEntity.STATE_CONFIRMED, LedgerEntryEntity.STATE_AUTO_CONFIRMED, LedgerEntryEntity.STATE_LOCKED
)

fun stateOf(entries: List<LedgerEntryEntity>): DayState = when {
    entries.isEmpty() -> DayState.EMPTY
    entries.any { it.confirmState == LedgerEntryEntity.STATE_DISPUTED } -> DayState.QUESTIONED
    entries.all { it.confirmState in AGREED } -> DayState.AGREED
    else -> DayState.WRITTEN
}

/** The product written most often. The page shows its quantity. */
fun mainItemOf(entries: List<LedgerEntryEntity>): String? =
    entries.groupingBy { it.itemId }.eachCount().maxByOrNull { it.value }?.key

/** Weeks from Monday to Sunday. Null cells are outside the month. [month] is yyyy-MM. */
fun monthPage(month: String, entries: List<LedgerEntryEntity>, skips: List<SkipEntity>): List<List<DayCell?>> {
    val byDay = entries.groupBy { it.serviceDate }
    val main = mainItemOf(entries)
    val cells = (1..IstDate.daysIn(month)).map { day ->
        val date = "%s-%02d".format(java.util.Locale.US, month, day)
        val ofDay = byDay[date].orEmpty()
        val (mainEntries, others) = ofDay.partition { it.itemId == main }
        val state = stateOf(ofDay)
        DayCell(
            date = date,
            dayOfMonth = day,
            state = if (state == DayState.EMPTY && skips.any { date in it.fromDate..it.toDate }) DayState.HOLIDAY else state,
            qtyMilli = mainEntries.sumOf { it.qtyMilli }.takeIf { mainEntries.isNotEmpty() },
            hasMore = others.isNotEmpty()
        )
    }
    val padded = List<DayCell?>(IstDate.weekday("$month-01")) { null } + cells
    return padded.chunked(7).map { week -> week + List(7 - week.size) { null } }
}
