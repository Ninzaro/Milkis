package `in`.saajhakhata.app.book

import `in`.saajhakhata.app.data.local.entity.DebtorEntity
import `in`.saajhakhata.app.data.local.entity.IntentEntity
import `in`.saajhakhata.app.data.local.entity.ItemEntity
import `in`.saajhakhata.app.data.local.entity.LedgerEntryEntity
import `in`.saajhakhata.app.data.local.entity.SkipEntity

/** One product and how much of it. */
data class Line(val itemId: String, val qtyMilli: Long)

/** One home on the round today. */
data class Door(
    val debtor: DebtorEntity,
    val written: List<LedgerEntryEntity>,
    /** Last day of a holiday that covers today. */
    val holidayUntil: String?,
    /** What to write if the milkman only taps the button. */
    val lines: List<Line>,
    /** The home asked for something else than usual today. */
    val asked: Boolean
) {
    val isDone: Boolean get() = written.isNotEmpty()
    val isWaiting: Boolean get() = !isDone && holidayUntil == null
}

/**
 * What each home usually takes, from its own last days: every product it took on at least half of them,
 * in its most common quantity. One big order for guests does not change the usual.
 */
fun usualLines(entries: List<LedgerEntryEntity>): Map<String, List<Line>> =
    entries.filter { it.qtyMilli > 0 }.groupBy { it.debtorId }.mapValues { (_, own) ->
        val days = own.map { it.serviceDate }.toSet().size
        own.groupBy { it.itemId }
            .filterValues { ofItem -> ofItem.map { it.serviceDate }.toSet().size * 2 >= days }
            .map { (itemId, ofItem) ->
                val newestFirst = ofItem.sortedByDescending { it.serviceDate }
                val counts = newestFirst.groupingBy { it.qtyMilli }.eachCount()
                Line(itemId, newestFirst.maxBy { counts.getValue(it.qtyMilli) }.qtyMilli)
            }
    }

fun roundOf(
    debtors: List<DebtorEntity>,
    items: List<ItemEntity>,
    today: String,
    writtenToday: List<LedgerEntryEntity>,
    lastDays: List<LedgerEntryEntity>,
    skips: List<SkipEntity>,
    intents: List<IntentEntity>
): List<Door> {
    val written = writtenToday.groupBy { it.debtorId }
    val usual = usualLines(lastDays)
    val asked = intents.filter { it.serviceDate == today }.groupBy { it.debtorId }
    val away = skips.filter { today in it.fromDate..it.toDate }.groupBy { it.debtorId }
    val order = items.withIndex().associate { (index, item) -> item.id to if (item.isMilk) -1 else index }
    val first = items.minByOrNull { order.getValue(it.id) }

    return debtors.map { debtor ->
        val askedLines = asked[debtor.id].orEmpty().map { Line(it.itemId, it.qtyMilli) }
        val usualLines = usual[debtor.id] ?: listOfNotNull(first?.let { Line(it.id, maxOf(it.stepMilli, 1000L)) })
        val askedItems = askedLines.map { it.itemId }.toSet()
        Door(
            debtor = debtor,
            written = written[debtor.id].orEmpty(),
            holidayUntil = away[debtor.id]?.maxOf { it.toDate },
            lines = (askedLines + usualLines.filter { it.itemId !in askedItems })
                .filter { it.qtyMilli > 0 && it.itemId in order }
                .sortedBy { order.getValue(it.itemId) },
            asked = askedLines.isNotEmpty()
        )
    }
}

/** The next home that still waits for milk: further along the round first, then any that were passed by. */
fun nextDoor(doors: List<Door>, after: Int): Door? =
    doors.drop(after + 1).firstOrNull { it.isWaiting } ?: doors.firstOrNull { it.isWaiting }
