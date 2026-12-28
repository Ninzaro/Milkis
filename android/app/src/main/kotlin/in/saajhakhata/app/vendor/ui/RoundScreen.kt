package `in`.saajhakhata.app.vendor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import `in`.saajhakhata.app.R
import `in`.saajhakhata.app.book.Door
import `in`.saajhakhata.app.book.Line
import `in`.saajhakhata.app.book.nextDoor
import `in`.saajhakhata.app.book.roundOf
import `in`.saajhakhata.app.data.local.SaajhaKhataDatabase
import `in`.saajhakhata.app.data.local.entity.ItemEntity
import `in`.saajhakhata.app.data.local.entity.LedgerEntryEntity
import `in`.saajhakhata.app.session.SessionData
import `in`.saajhakhata.app.sync.SyncEngine
import `in`.saajhakhata.app.sync.SyncWorker
import `in`.saajhakhata.app.ui.BookCover
import `in`.saajhakhata.app.ui.BookRow
import `in`.saajhakhata.app.ui.MARGIN
import `in`.saajhakhata.app.ui.MainButton
import `in`.saajhakhata.app.ui.QuantityStepper
import `in`.saajhakhata.app.ui.QuietButton
import `in`.saajhakhata.app.ui.marginLines
import `in`.saajhakhata.app.ui.ruledBelow
import `in`.saajhakhata.app.ui.watch
import `in`.saajhakhata.app.ui.rememberToday
import `in`.saajhakhata.app.util.IstDate
import `in`.saajhakhata.app.util.formatQuantity
import `in`.saajhakhata.core.design.theme.Book
import kotlinx.coroutines.launch

/** Only what the vendor may still take back: the owner anything, a helper today's unanswered lines. */
fun canCancel(entry: LedgerEntryEntity, role: String?, today: String): Boolean = role == "OWNER" ||
    (entry.serviceDate == today && entry.confirmState in listOf(LedgerEntryEntity.STATE_PENDING, "PENDING_CONFIRM"))

/**
 * The morning round. One tap per home: the usual quantity is filled in, and after each home the next
 * one opens by itself.
 */
@Composable
fun RoundScreen(sessionData: SessionData, onOpenBook: () -> Unit, onOpenProducts: () -> Unit) {
    val context = LocalContext.current
    val db = remember { SaajhaKhataDatabase.getInstance(context) }
    val syncEngine = remember { SyncEngine.getInstance(context) }
    val scope = rememberCoroutineScope()
    val tenantId = sessionData.activeTenantId.orEmpty()
    val today = rememberToday()

    val debtors by watch(tenantId, initial = null) { db.debtorDao().observeActiveDebtors(tenantId) }
    val items by watch(tenantId, initial = emptyList()) { db.itemDao().observeActiveItems(tenantId) }
    val written by watch(tenantId, today, initial = null) { db.ledgerEntryDao().observeLiveByDate(tenantId, today) }
    val lastDays by watch(tenantId, today, initial = null) {
        db.ledgerEntryDao().observeLiveBefore(tenantId, IstDate.plus(today, -14), today)
    }
    val skips by watch(tenantId, today, initial = emptyList()) { db.homePlanDao().observeSkips(tenantId, today) }
    val intents by watch(tenantId, today, initial = emptyList()) { db.homePlanDao().observeIntents(tenantId, today) }
    val pendingCount by watch(tenantId, initial = 0) { db.syncMutationDao().countPending(tenantId) }
    val refused by watch(tenantId, initial = emptyList()) { db.syncMutationDao().observeRefused(tenantId) }

    val doors = remember(debtors, items, written, lastDays, skips, intents) {
        roundOf(debtors.orEmpty(), items, today, written.orEmpty(), lastDays.orEmpty(), skips, intents)
    }
    val isLoaded = debtors != null && written != null && lastDays != null

    // The home he tapped. Otherwise the round decides.
    var tappedId by rememberSaveable { mutableStateOf<String?>(null) }
    var lastWrittenId by rememberSaveable { mutableStateOf<String?>(null) }
    val current = doors.firstOrNull { it.debtor.id == tappedId && !it.isDone }
        ?: nextDoor(doors, doors.indexOfFirst { it.debtor.id == lastWrittenId })

    val listState = rememberLazyListState()
    val currentIndex = doors.indexOfFirst { it.debtor.id == current?.debtor?.id }
    LaunchedEffect(currentIndex, isLoaded) {
        // One written home stays in sight above, with its undo
        if (isLoaded && currentIndex >= 0) listState.animateScrollToItem(maxOf(0, currentIndex - 1))
    }

    fun write(door: Door, lines: List<Line>) = scope.launch {
        lines.forEach { syncEngine.recordActualOptimistic(tenantId, door.debtor.id, it.itemId, today, it.qtyMilli) }
        lastWrittenId = door.debtor.id
        tappedId = null
        SyncWorker.enqueueExpedited(context)
    }

    fun takeBack(door: Door) = scope.launch {
        door.written.forEach { syncEngine.voidEntryOptimistic(tenantId, it) }
        tappedId = door.debtor.id
        SyncWorker.enqueueExpedited(context)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        BookCover(title = stringResource(R.string.round_title), subtitle = IstDate.display(today)) {
            Text(
                text = when {
                    refused.isNotEmpty() -> stringResource(R.string.round_refused, refused.size)
                    pendingCount > 0 -> stringResource(R.string.round_pending, pendingCount)
                    else -> stringResource(R.string.round_all_sent)
                },
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (refused.isNotEmpty()) FontWeight.Bold else FontWeight.Normal,
                textAlign = TextAlign.End,
                modifier = Modifier
                    .clickable { if (refused.isNotEmpty()) onOpenBook() else SyncWorker.enqueueExpedited(context) }
                    .heightIn(min = 48.dp)
                    .padding(vertical = 4.dp)
            )
        }

        RoundHead(
            milk = items.firstOrNull { it.isMilk },
            soldMilli = { item -> written.orEmpty().filter { it.itemId == item.id }.sumOf { it.qtyMilli } },
            homesLeft = doors.count { it.isWaiting },
            awayTomorrow = IstDate.today(plusDays = 1).let { day ->
                skips.filter { day in it.fromDate..it.toDate }.map { it.debtorId }.distinct().size
            },
            ordersTomorrow = IstDate.today(plusDays = 1).let { day ->
                intents.filter { it.serviceDate == day }.map { it.debtorId }.distinct().size
            },
            onSetStock = onOpenProducts
        )

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxWidth().weight(1f),
            contentPadding = PaddingValues(bottom = 32.dp)
        ) {
            itemsIndexed(doors, key = { _, door -> door.debtor.id }) { _, door ->
                when {
                    door.debtor.id == current?.debtor?.id -> CurrentDoor(
                        door = door,
                        items = items,
                        onWrite = { write(door, it) },
                        onOpenProducts = onOpenProducts
                    )
                    door.isDone -> DoneDoor(
                        door = door,
                        items = items,
                        canUndo = door.written.all { canCancel(it, sessionData.activeRole, today) },
                        onUndo = { takeBack(door) }
                    )
                    else -> WaitingDoor(door, items) { tappedId = door.debtor.id }
                }
            }
            if (isLoaded && doors.isEmpty()) {
                item {
                    Note(stringResource(R.string.round_no_homes), stringResource(R.string.btn_add_customer), onOpenBook)
                }
            } else if (isLoaded && current == null) {
                item { Note(stringResource(R.string.round_finished), null) {} }
            }
        }
    }
}

/** Milk left in the can and homes left on the round, readable at arm's length. */
@Composable
private fun RoundHead(
    milk: ItemEntity?,
    soldMilli: (ItemEntity) -> Long,
    homesLeft: Int,
    awayTomorrow: Int,
    ordersTomorrow: Int,
    onSetStock: () -> Unit
) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        modifier = Modifier.fillMaxWidth().ruledBelow().padding(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        val left = milk?.stockQtyMilli
        val sold = milk?.let(soldMilli) ?: 0L
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
            if (milk != null && left != null && left + sold > 0) {
                Text(text = formatQuantity(left, milk.unitCode), style = MaterialTheme.typography.displayMedium)
                Text(
                    text = stringResource(R.string.round_can_left),
                    style = MaterialTheme.typography.bodyLarge,
                    color = muted,
                    modifier = Modifier.padding(start = 8.dp, bottom = 6.dp).weight(1f)
                )
            } else {
                QuietButton(stringResource(R.string.round_set_stock), onSetStock)
                Box(modifier = Modifier.weight(1f))
            }
            Text(
                text = stringResource(R.string.round_homes_left, homesLeft),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(bottom = 6.dp)
            )
        }
        if (milk != null && left != null && left + sold > 0) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(14.dp)
                    .background(Book.colors.holiday)
                    .clearAndSetSemantics { } // the number above says the same
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(left.toFloat() / (left + sold))
                        .fillMaxHeight()
                        .background(MaterialTheme.colorScheme.primary)
                )
            }
        }
        if (awayTomorrow + ordersTomorrow > 0) {
            Text(
                text = stringResource(R.string.route_tomorrow, awayTomorrow, ordersTomorrow),
                style = MaterialTheme.typography.bodyMedium,
                color = muted
            )
        }
    }
}

private fun List<Line>.describe(items: List<ItemEntity>): String = mapNotNull { line ->
    items.firstOrNull { it.id == line.itemId }?.let { "${formatQuantity(line.qtyMilli, it.unitCode)} ${it.label()}" }
}.joinToString(" + ")

@Composable
private fun WaitingDoor(door: Door, items: List<ItemEntity>, onClick: () -> Unit) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val until = door.holidayUntil
    BookRow(
        number = door.debtor.routeSeq.toString(),
        onClick = onClick,
        end = {
            Text(
                text = when {
                    until != null -> stringResource(R.string.round_holiday_until, IstDate.short(until))
                    door.lines.size == 1 -> items.firstOrNull { it.id == door.lines[0].itemId }
                        ?.let { formatQuantity(door.lines[0].qtyMilli, it.unitCode) }.orEmpty()
                    else -> stringResource(R.string.round_products, door.lines.size)
                },
                style = if (until != null) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.titleMedium,
                fontWeight = if (door.asked) FontWeight.Bold else null,
                color = if (until != null) muted else MaterialTheme.colorScheme.onSurface
            )
        }
    ) {
        Text(
            text = door.debtor.name,
            style = MaterialTheme.typography.titleMedium,
            color = if (until != null) muted else MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun DoneDoor(door: Door, items: List<ItemEntity>, canUndo: Boolean, onUndo: () -> Unit) {
    val written = door.written.filter { it.qtyMilli > 0 }.map { Line(it.itemId, it.qtyMilli) }.describe(items)
    BookRow(
        number = door.debtor.routeSeq.toString(),
        end = { if (canUndo) QuietButton(stringResource(R.string.btn_undo), onUndo) }
    ) {
        Column {
            Text(
                text = door.debtor.name,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = if (written.isEmpty()) stringResource(R.string.round_took_none) else stringResource(R.string.round_written, written),
                style = MaterialTheme.typography.titleSmall,
                color = Book.colors.agreed
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CurrentDoor(door: Door, items: List<ItemEntity>, onWrite: (List<Line>) -> Unit, onOpenProducts: () -> Unit) {
    var lines by remember(door.debtor.id, door.lines) { mutableStateOf(door.lines) }
    var isAdding by remember(door.debtor.id) { mutableStateOf(false) }
    var isWriting by remember(door.debtor.id) { mutableStateOf(false) } // a second tap must not write twice
    val milk = items.firstOrNull { it.isMilk } ?: items.firstOrNull()

    fun save(what: List<Line>) {
        if (isWriting) return
        isWriting = true
        onWrite(what)
    }

    Row(modifier = Modifier.fillMaxWidth().background(Book.colors.currentDoor).ruledBelow().marginLines()) {
        Text(
            text = door.debtor.routeSeq.toString(),
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(MARGIN).padding(top = 18.dp)
        )
        Column(
            modifier = Modifier.weight(1f).padding(start = 18.dp, end = 16.dp, top = 14.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column {
                Text(
                    text = door.debtor.name,
                    style = MaterialTheme.typography.headlineLarge,
                    modifier = Modifier.semantics { heading() }
                )
                if (door.holidayUntil != null) {
                    Text(
                        text = stringResource(R.string.order_customer_on_holiday),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                if (door.asked) {
                    Text(
                        text = stringResource(R.string.plan_order_today, door.lines.describe(items)),
                        style = MaterialTheme.typography.titleMedium
                    )
                }
            }

            if (items.isEmpty()) {
                Note(stringResource(R.string.round_no_products), stringResource(R.string.btn_add_product), onOpenProducts)
                return@Column
            }

            lines.forEach { line ->
                val item = items.firstOrNull { it.id == line.itemId } ?: return@forEach
                QuantityStepper(
                    qtyMilli = line.qtyMilli,
                    stepMilli = item.stepMilli,
                    unitCode = item.unitCode,
                    itemName = item.label(),
                    onChange = { qty -> lines = lines.map { if (it.itemId == line.itemId) it.copy(qtyMilli = qty) else it } },
                    numberStyle = if (lines.size == 1) MaterialTheme.typography.displayLarge else MaterialTheme.typography.displaySmall
                )
            }

            if (isAdding) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items.forEach { item ->
                        val isIn = lines.any { it.itemId == item.id }
                        FilterChip(
                            selected = isIn,
                            onClick = {
                                lines = if (isIn) {
                                    lines.filter { it.itemId != item.id }
                                } else {
                                    lines + Line(item.id, maxOf(item.stepMilli, if (item.isMilk) 1000L else 0L))
                                }
                            },
                            label = { Text(item.label(), style = MaterialTheme.typography.bodyLarge) },
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }
                }
            }

            MainButton(
                text = stringResource(R.string.round_write, lines.describe(items)),
                onClick = { save(lines) },
                enabled = lines.isNotEmpty() && !isWriting,
                minHeight = 64.dp
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                if (items.size > 1) {
                    QuietButton(
                        stringResource(if (isAdding) R.string.round_add_done else R.string.round_add_products),
                        onClick = { isAdding = !isAdding }
                    )
                }
                if (milk != null) {
                    // Written as zero, so the home sees that the milkman came
                    QuietButton(stringResource(R.string.round_none_today), onClick = { save(listOf(Line(milk.id, 0L))) })
                }
            }
        }
    }
}

@Composable
private fun Note(text: String, button: String?, onClick: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(text = text, style = MaterialTheme.typography.headlineMedium)
        if (button != null) MainButton(button, onClick)
    }
}
