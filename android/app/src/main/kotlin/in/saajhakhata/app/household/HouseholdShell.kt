package `in`.saajhakhata.app.household

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import `in`.saajhakhata.app.R
import `in`.saajhakhata.app.book.DayEntry
import `in`.saajhakhata.app.book.DayState
import `in`.saajhakhata.app.book.MonthBook
import `in`.saajhakhata.app.book.inkOf
import `in`.saajhakhata.app.book.mainItemOf
import `in`.saajhakhata.app.book.nameOf
import `in`.saajhakhata.app.book.paperOf
import `in`.saajhakhata.app.book.stateOf
import `in`.saajhakhata.app.data.local.SaajhaKhataDatabase
import `in`.saajhakhata.app.data.local.entity.ItemEntity
import `in`.saajhakhata.app.data.local.entity.LedgerEntryEntity
import `in`.saajhakhata.app.data.local.entity.SkipEntity
import `in`.saajhakhata.app.session.SessionData
import `in`.saajhakhata.app.sync.SyncEngine
import `in`.saajhakhata.app.sync.SyncWorker
import `in`.saajhakhata.app.sync.ui.RefusedChangesCard
import `in`.saajhakhata.app.ui.BookCover
import `in`.saajhakhata.app.ui.LanguageButton
import `in`.saajhakhata.app.ui.MainButton
import `in`.saajhakhata.app.ui.QuietButton
import `in`.saajhakhata.app.ui.SecondButton
import `in`.saajhakhata.app.ui.SectionTitle
import `in`.saajhakhata.app.ui.SumLine
import `in`.saajhakhata.app.ui.quantityText
import `in`.saajhakhata.app.ui.rememberToday
import `in`.saajhakhata.app.ui.ruledBelow
import `in`.saajhakhata.app.ui.watch
import `in`.saajhakhata.app.util.IstDate
import `in`.saajhakhata.app.util.formatMoney
import `in`.saajhakhata.app.util.formatQuantity
import `in`.saajhakhata.core.design.theme.CellNumber
import kotlinx.coroutines.launch

private enum class HomeDialog { HOLIDAY, ORDER, PAY }

private val LedgerEntryEntity.isUnanswered: Boolean
    get() = confirmState == LedgerEntryEntity.STATE_PENDING || confirmState == "PENDING_CONFIRM"

/** The customer's side: is today's line right, what comes tomorrow, what is due. */
@Composable
fun HouseholdShell(
    sessionData: SessionData,
    onOpenRoleSwitcher: () -> Unit,
    onLogout: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val db = remember { SaajhaKhataDatabase.getInstance(context) }
    val syncEngine = remember { SyncEngine.getInstance(context) }
    val scope = rememberCoroutineScope()
    val tenantId = sessionData.activeTenantId.orEmpty()
    val debtorId = sessionData.activeDebtorId.orEmpty()
    val today = rememberToday()
    val yesterday = IstDate.plus(today, -1)

    val debtors by watch(tenantId, initial = emptyList()) { db.debtorDao().observeActiveDebtors(tenantId) }
    val items by watch(tenantId, initial = emptyList()) { db.itemDao().observeActiveItems(tenantId) }
    val dues by watch(tenantId, initial = emptyList()) { db.debtorDao().observeDues(tenantId) }
    val duePaise = dues.firstOrNull { it.debtor_id == debtorId }?.due_paise ?: 0L
    val lastDays by watch(tenantId, debtorId, today, initial = null) {
        db.ledgerEntryDao().observeLiveByDebtorBetween(tenantId, debtorId, IstDate.plus(today, -4), today)
    }
    val allSkips by watch(tenantId, today, initial = emptyList()) { db.homePlanDao().observeSkips(tenantId, IstDate.plus(today, -4)) }
    val skips = allSkips.filter { it.debtorId == debtorId }
    val allIntents by watch(tenantId, today, initial = emptyList()) { db.homePlanDao().observeIntents(tenantId, today) }
    val refused by watch(tenantId, initial = emptyList()) { db.syncMutationDao().observeRefused(tenantId) }
    val pendingCount by watch(tenantId, initial = 0) { db.syncMutationDao().countPending(tenantId) }

    var isMonthOpen by rememberSaveable { mutableStateOf(false) }
    var isMenuOpen by remember { mutableStateOf(false) }
    var dialog by remember { mutableStateOf<HomeDialog?>(null) }
    var questioning by remember { mutableStateOf<LedgerEntryEntity?>(null) }

    /** Runs one change, then sends it. */
    fun change(what: suspend () -> Unit) {
        scope.launch {
            what()
            SyncWorker.enqueueExpedited(context)
        }
    }

    Surface(modifier = modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        if (isMonthOpen) {
            BackHandler { isMonthOpen = false }
            HomeMonth(
                db = db,
                tenantId = tenantId,
                debtorId = debtorId,
                today = today,
                items = items,
                duePaise = duePaise,
                onQuestion = { questioning = it },
                onBack = { isMonthOpen = false }
            )
        } else {
            Column(modifier = Modifier.navigationBarsPadding()) {
                BookCover(
                    title = debtors.firstOrNull { it.id == debtorId }?.name ?: stringResource(R.string.role_household),
                    subtitle = IstDate.display(today)
                ) {
                    LanguageButton()
                    Box {
                        IconButton(onClick = { isMenuOpen = true }) {
                            Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.btn_more))
                        }
                        DropdownMenu(expanded = isMenuOpen, onDismissRequest = { isMenuOpen = false }) {
                            @Composable
                            fun choice(text: String, onClick: () -> Unit) = DropdownMenuItem(
                                text = { Text(text, style = MaterialTheme.typography.bodyLarge) },
                                onClick = { isMenuOpen = false; onClick() }
                            )
                            choice(
                                if (pendingCount > 0) stringResource(R.string.sync_pending, pendingCount) else stringResource(R.string.btn_refresh)
                            ) { SyncWorker.enqueueExpedited(context) }
                            if (sessionData.isDualRole) choice(stringResource(R.string.switch_role_title), onOpenRoleSwitcher)
                            choice(stringResource(R.string.btn_logout), onLogout)
                        }
                    }
                }

                Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                    if (refused.isNotEmpty()) {
                        RefusedChangesCard(
                            refused = refused,
                            names = emptyMap(),
                            items = items,
                            onRetryCustomers = {},
                            onDismiss = { clientUuids -> scope.launch { syncEngine.dismissRefused(clientUuids) } }
                        )
                    }

                    val written = lastDays.orEmpty()
                    val ofToday = written.filter { it.serviceDate == today }
                    // Yesterday's lines are asked about too, in case nobody opened the app that day
                    val unanswered = written.filter { it.serviceDate >= yesterday && it.isUnanswered }
                    Column(
                        modifier = Modifier.fillMaxWidth().ruledBelow().padding(horizontal = 20.dp, vertical = 18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        val yesterdayUnanswered = unanswered.filter { it.serviceDate == yesterday }
                        if (yesterdayUnanswered.isNotEmpty()) {
                            SectionTitle(IstDate.display(yesterday))
                            yesterdayUnanswered.forEach { entry ->
                                WrittenLine(entry, items, isBig = false, onQuestion = { questioning = entry })
                            }
                        }
                        SectionTitle(stringResource(R.string.household_today_card_title))
                        if (lastDays != null && ofToday.isEmpty()) {
                            Text(
                                text = stringResource(R.string.household_empty_deliveries),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        ofToday.forEach { entry ->
                            WrittenLine(entry, items, isBig = ofToday.size == 1, onQuestion = { questioning = entry })
                        }
                        if (unanswered.isNotEmpty()) {
                            MainButton(
                                text = stringResource(R.string.btn_confirm_giant),
                                onClick = {
                                    change { syncEngine.confirmEntriesOptimistic(tenantId, debtorId, unanswered.map { it.id }) }
                                },
                                minHeight = 72.dp,
                                style = MaterialTheme.typography.headlineSmall
                            )
                        }
                    }

                    LastFiveDays(today, written, skips)
                    QuietButton(
                        text = stringResource(R.string.home_whole_month),
                        onClick = { isMonthOpen = true },
                        modifier = Modifier.padding(horizontal = 14.dp)
                    )

                    val plans = skips.filter { it.toDate >= today }
                    val orders = allIntents.filter { it.debtorId == debtorId }
                    Column(
                        modifier = Modifier.fillMaxWidth().ruledBelow().padding(horizontal = 20.dp, vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        SectionTitle(stringResource(R.string.plan_upcoming_title))
                        plans.forEach { skip ->
                            val days = if (skip.fromDate == skip.toDate) {
                                IstDate.display(skip.fromDate)
                            } else {
                                stringResource(R.string.plan_date_range, IstDate.display(skip.fromDate), IstDate.display(skip.toDate))
                            }
                            PlanLine(stringResource(R.string.plan_holiday), days) { change { syncEngine.deleteSkipOptimistic(skip) } }
                        }
                        orders.forEach { order ->
                            PlanLine(describe(order.itemId, order.qtyMilli, items), IstDate.display(order.serviceDate)) {
                                change { syncEngine.deleteIntentOptimistic(order) }
                            }
                        }
                        SecondButton(stringResource(R.string.home_change_order), { dialog = HomeDialog.ORDER }, Modifier.fillMaxWidth())
                        SecondButton(stringResource(R.string.home_holiday), { dialog = HomeDialog.HOLIDAY }, Modifier.fillMaxWidth())
                    }

                    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp)) {
                        SumLine(
                            label = stringResource(if (duePaise < 0) R.string.household_advance_title else R.string.household_due_title),
                            amount = formatMoney(kotlin.math.abs(duePaise)),
                            strong = true
                        )
                        QuietButton(stringResource(R.string.btn_pay_upi), onClick = { dialog = HomeDialog.PAY })
                    }
                }
            }
        }
    }

    questioning?.let { entry ->
        QuestionDialog(
            line = describe(entry.itemId, entry.qtyMilli, items),
            onDismiss = { questioning = null },
            onSend = { reason ->
                questioning = null
                change { syncEngine.disputeEntryOptimistic(tenantId, debtorId, entry.id, reason) }
            }
        )
    }
    when (dialog) {
        HomeDialog.HOLIDAY -> HolidayDialog(
            today = today,
            onDismiss = { dialog = null },
            onSave = { from, to ->
                dialog = null
                change { syncEngine.recordSkipOptimistic(tenantId, debtorId, from, to) }
            }
        )
        HomeDialog.ORDER -> OrderDialog(
            today = today,
            items = items,
            onDismiss = { dialog = null },
            onSave = { item, date, qtyMilli ->
                dialog = null
                change { syncEngine.recordIntentOptimistic(tenantId, debtorId, item.id, date, qtyMilli) }
            }
        )
        HomeDialog.PAY -> PayInfoDialog(onDismiss = { dialog = null })
        null -> Unit
    }
}

/** The same page the milkman sees. */
@Composable
private fun HomeMonth(
    db: SaajhaKhataDatabase,
    tenantId: String,
    debtorId: String,
    today: String,
    items: List<ItemEntity>,
    duePaise: Long,
    onQuestion: (LedgerEntryEntity) -> Unit,
    onBack: () -> Unit
) {
    var month by rememberSaveable { mutableStateOf(today.take(7)) }
    val entries by watch(tenantId, debtorId, month, initial = emptyList()) {
        db.ledgerEntryDao().observeLiveByDebtorBetween(tenantId, debtorId, "$month-01", "$month-31")
    }
    val payments by watch(tenantId, initial = emptyList()) { db.paymentDao().observePosted(tenantId) }
    val skips by watch(tenantId, month, initial = emptyList()) { db.homePlanDao().observeSkips(tenantId, "$month-01") }

    Column(modifier = Modifier.navigationBarsPadding()) {
        BookCover(title = stringResource(R.string.home_month_title), onBack = onBack)
        Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            MonthBook(
                month = month,
                onMonth = { month = it },
                today = today,
                entries = entries,
                payments = payments.filter { it.debtorId == debtorId && IstDate.dayOf(it.postedAt).startsWith(month) },
                skips = skips.filter { it.debtorId == debtorId },
                items = items,
                duePaise = duePaise
            ) { _, ofDay ->
                if (ofDay.isEmpty()) Text(stringResource(R.string.day_empty), style = MaterialTheme.typography.bodyLarge)
                ofDay.forEach { entry ->
                    DayEntry(entry, items.firstOrNull { it.id == entry.itemId }) {
                        if (entry.isUnanswered) QuietButton(stringResource(R.string.btn_dispute), onClick = { onQuestion(entry) })
                    }
                }
            }
        }
    }
}

private fun describe(itemId: String, qtyMilli: Long, items: List<ItemEntity>): String {
    val item = items.firstOrNull { it.id == itemId }
    return "${formatQuantity(qtyMilli, item?.unitCode.orEmpty())} ${item?.label().orEmpty()}".trim()
}

/** What the milkman wrote, and what this home said about it. */
@Composable
private fun WrittenLine(entry: LedgerEntryEntity, items: List<ItemEntity>, isBig: Boolean, onQuestion: () -> Unit) {
    val state = stateOf(listOf(entry))
    Column {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (isBig && entry.qtyMilli > 0) {
                val item = items.firstOrNull { it.id == entry.itemId }
                Text(
                    text = quantityText(entry.qtyMilli, item?.unitCode.orEmpty(), item?.label().orEmpty()),
                    style = MaterialTheme.typography.displayMedium,
                    modifier = Modifier.weight(1f)
                )
            } else {
                Text(
                    text = if (entry.qtyMilli == 0L) stringResource(R.string.round_took_none) else describe(entry.itemId, entry.qtyMilli, items),
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.weight(1f)
                )
            }
            Text(text = formatMoney(entry.amountPaise), style = MaterialTheme.typography.headlineSmall)
        }
        if (entry.isUnanswered) {
            QuietButton(stringResource(R.string.btn_dispute), onQuestion)
        } else {
            Text(
                text = nameOf(state),
                style = MaterialTheme.typography.titleMedium,
                color = inkOf(state),
                modifier = Modifier.padding(top = 4.dp).background(paperOf(state)).padding(horizontal = 6.dp)
            )
        }
    }
}

/** Five squares of the month page, today last. */
@Composable
private fun LastFiveDays(today: String, entries: List<LedgerEntryEntity>, skips: List<SkipEntity>) {
    val main = mainItemOf(entries)
    Row(modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min).ruledBelow()) {
        (-4..0).forEach { back ->
            val date = IstDate.plus(today, back)
            val ofDay = entries.filter { it.serviceDate == date }
            val state = stateOf(ofDay).let {
                if (it == DayState.EMPTY && skips.any { skip -> date in skip.fromDate..skip.toDate }) DayState.HOLIDAY else it
            }
            val ofMain = ofDay.filter { it.itemId == main }
            val quantity = if (ofMain.isEmpty()) "" else formatQuantity(ofMain.sumOf { it.qtyMilli }, "")
            val description = listOf(IstDate.display(date), quantity, nameOf(state)).filter { it.isNotEmpty() }.joinToString(", ")
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .heightIn(min = 64.dp)
                    .background(paperOf(state))
                    .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant)
                    .clearAndSetSemantics { contentDescription = description }
                    .padding(vertical = 6.dp)
            ) {
                Text(
                    text = IstDate.short(date),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (state == DayState.QUESTIONED) inkOf(state) else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
                Text(
                    text = quantity.ifEmpty { if (state == DayState.HOLIDAY) stringResource(R.string.plan_holiday) else "" },
                    style = if (quantity.isEmpty()) MaterialTheme.typography.labelSmall else CellNumber,
                    color = inkOf(state),
                    maxLines = 1
                )
            }
        }
    }
}

/** One holiday or order, with a way to take it back. */
@Composable
private fun PlanLine(title: String, detail: String, onCancel: () -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(text = detail, style = MaterialTheme.typography.bodyLarge)
        }
        QuietButton(stringResource(R.string.btn_undo), onCancel)
    }
}
