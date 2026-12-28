package `in`.saajhakhata.app.book

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import `in`.saajhakhata.app.R
import `in`.saajhakhata.app.data.local.entity.ItemEntity
import `in`.saajhakhata.app.data.local.entity.LedgerEntryEntity
import `in`.saajhakhata.app.data.local.entity.PaymentEntity
import `in`.saajhakhata.app.data.local.entity.SkipEntity
import `in`.saajhakhata.app.ui.SumLine
import `in`.saajhakhata.app.ui.ruledBelow
import `in`.saajhakhata.app.util.IstDate
import `in`.saajhakhata.app.util.formatMoney
import `in`.saajhakhata.app.util.formatQuantity
import `in`.saajhakhata.core.design.theme.Book
import `in`.saajhakhata.core.design.theme.CellNumber

@Composable
fun inkOf(state: DayState): Color = when (state) {
    DayState.AGREED -> Book.colors.agreed
    DayState.QUESTIONED -> Book.colors.onQuestion
    DayState.WRITTEN -> Book.colors.written
    DayState.EMPTY, DayState.HOLIDAY -> MaterialTheme.colorScheme.onSurfaceVariant
}

@Composable
fun paperOf(state: DayState): Color = when (state) {
    DayState.QUESTIONED -> Book.colors.question
    DayState.HOLIDAY -> Book.colors.holiday
    else -> MaterialTheme.colorScheme.surfaceContainer
}

@Composable
fun nameOf(state: DayState): String = stringResource(
    when (state) {
        DayState.AGREED -> R.string.day_agreed
        DayState.QUESTIONED -> R.string.day_questioned
        DayState.WRITTEN -> R.string.day_written
        DayState.HOLIDAY -> R.string.plan_holiday
        DayState.EMPTY -> R.string.day_empty
    }
)

/**
 * One home, one month, on one page. The milkman and the home look at the same page.
 * [day] draws what belongs under the grid for the chosen day.
 */
@Composable
fun MonthBook(
    month: String,
    onMonth: (String) -> Unit,
    today: String,
    entries: List<LedgerEntryEntity>,
    payments: List<PaymentEntity>,
    skips: List<SkipEntity>,
    items: List<ItemEntity>,
    duePaise: Long,
    day: @Composable ColumnScope.(date: String, entries: List<LedgerEntryEntity>) -> Unit
) {
    val thisMonth = today.take(7)
    var chosen by rememberSaveable(month) { mutableStateOf(if (month == thisMonth) today else null) }
    val weeks = remember(month, entries, skips) { monthPage(month, entries, skips) }

    Column {
        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { onMonth(IstDate.plusMonths(month, -1)) }) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = stringResource(R.string.month_before))
            }
            Text(
                text = IstDate.monthName(month),
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f)
            )
            IconButton(enabled = month < thisMonth, onClick = { onMonth(IstDate.plusMonths(month, 1)) }) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = stringResource(R.string.month_after))
            }
        }

        // 28 December 2026 was a Monday; only the names of the days are used
        Row(modifier = Modifier.fillMaxWidth().ruledBelow(MaterialTheme.colorScheme.onSurface, 2.dp)) {
            repeat(7) { index ->
                Text(
                    text = IstDate.weekdayName(IstDate.plus("2026-12-28", index)),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier.weight(1f).padding(vertical = 6.dp)
                )
            }
        }
        weeks.forEach { week ->
            Row(modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                week.forEach { cell ->
                    MonthCell(
                        cell = cell,
                        isChosen = cell != null && cell.date == chosen,
                        isOpen = cell != null && cell.date <= today,
                        onClick = { chosen = cell?.date },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
        Legend()

        chosen?.let { date ->
            Column(
                modifier = Modifier.fillMaxWidth().ruledBelow().padding(horizontal = 20.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(text = IstDate.display(date), style = MaterialTheme.typography.titleLarge)
                day(date, entries.filter { it.serviceDate == date })
            }
        }

        MonthSums(month == thisMonth, entries, payments, items, duePaise)
    }
}

@Composable
private fun MonthCell(cell: DayCell?, isChosen: Boolean, isOpen: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val line = Book.colors.rule
    if (cell == null) {
        Box(modifier.fillMaxHeight().border(0.5.dp, line))
        return
    }
    val quantity = cell.qtyMilli?.let { formatQuantity(it, "") }
    val description = listOfNotNull(IstDate.display(cell.date), quantity, nameOf(cell.state)).joinToString(", ")
    Column(
        modifier = modifier
            .fillMaxHeight()
            .heightIn(min = 60.dp)
            .background(paperOf(cell.state))
            .border(0.5.dp, line)
            .then(if (isChosen) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface) else Modifier)
            .clickable(enabled = isOpen, onClick = onClick)
            .clearAndSetSemantics {
                contentDescription = description
                selected = isChosen
                if (isOpen) onClick { onClick(); true }
            }
            .padding(horizontal = 5.dp, vertical = 3.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = cell.dayOfMonth.toString() + if (cell.hasMore) " +" else "",
                style = MaterialTheme.typography.labelSmall,
                color = if (cell.state == DayState.QUESTIONED) inkOf(cell.state) else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                modifier = Modifier.weight(1f)
            )
            if (cell.state == DayState.AGREED) {
                Icon(Icons.Default.Check, contentDescription = null, tint = Book.colors.agreed, modifier = Modifier.size(14.dp))
            }
        }
        Text(
            text = quantity ?: if (cell.state == DayState.HOLIDAY) stringResource(R.string.plan_holiday) else "",
            style = if (quantity != null) CellNumber else MaterialTheme.typography.labelSmall,
            color = inkOf(cell.state),
            textAlign = TextAlign.Center,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Legend() {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxWidth().ruledBelow().padding(horizontal = 20.dp, vertical = 10.dp)
    ) {
        listOf(DayState.AGREED, DayState.WRITTEN, DayState.QUESTIONED).forEach { state ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(14.dp).background(if (state == DayState.QUESTIONED) paperOf(state) else inkOf(state)))
                Text(
                    text = nameOf(state),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/** Product by product, then every payment, then what is left. */
@Composable
private fun MonthSums(
    isThisMonth: Boolean,
    entries: List<LedgerEntryEntity>,
    payments: List<PaymentEntity>,
    items: List<ItemEntity>,
    duePaise: Long
) {
    val billed = entries.filter { it.isBilledLocally }
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        billed.groupBy { it.itemId }.forEach { (itemId, ofItem) ->
            val item = items.firstOrNull { it.id == itemId }
            val quantity = formatQuantity(ofItem.sumOf { it.qtyMilli }, item?.unitCode.orEmpty())
            SumLine("$quantity ${item?.label().orEmpty()}".trim(), formatMoney(ofItem.sumOf { it.amountPaise }))
        }
        payments.sortedBy { it.postedAt }.forEach { payment ->
            SumLine(
                stringResource(R.string.sum_received, IstDate.short(IstDate.dayOf(payment.postedAt))),
                formatMoney(-payment.amountPaise)
            )
        }
        val earlier = duePaise - billed.sumOf { it.amountPaise } + payments.sumOf { it.amountPaise }
        if (isThisMonth && earlier != 0L) {
            SumLine(stringResource(if (earlier > 0) R.string.sum_earlier_due else R.string.sum_earlier_advance), formatMoney(earlier))
        }
        Box(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).ruledBelow(MaterialTheme.colorScheme.onSurface, 2.dp).heightIn(min = 2.dp))
        SumLine(
            label = stringResource(if (duePaise < 0) R.string.household_advance_title else R.string.sum_due_today),
            amount = formatMoney(kotlin.math.abs(duePaise)),
            strong = true
        )
    }
}

/** What was written on the chosen day, one product per line. */
@Composable
fun DayEntry(entry: LedgerEntryEntity, item: ItemEntity?, actions: @Composable () -> Unit = {}) {
    val state = stateOf(listOf(entry))
    Column {
        SumLine(
            "${item?.label().orEmpty()} ${formatQuantity(entry.qtyMilli, item?.unitCode.orEmpty())} × ${formatMoney(entry.ratePaise)}".trim(),
            formatMoney(entry.amountPaise)
        )
        Text(
            text = nameOf(state),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = if (state == DayState.QUESTIONED) Book.colors.onQuestion else inkOf(state),
            modifier = if (state == DayState.QUESTIONED) Modifier.background(Book.colors.question).padding(horizontal = 6.dp) else Modifier
        )
        actions()
    }
}
