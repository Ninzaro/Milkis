package `in`.saajhakhata.app.household

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import `in`.saajhakhata.app.R
import `in`.saajhakhata.app.data.local.SaajhaKhataDatabase
import `in`.saajhakhata.app.data.local.entity.ItemEntity
import `in`.saajhakhata.app.data.local.entity.LedgerEntryEntity
import `in`.saajhakhata.app.session.SessionData
import `in`.saajhakhata.app.sync.SyncEngine
import `in`.saajhakhata.app.sync.SyncWorker
import `in`.saajhakhata.core.design.theme.DisputeYellow
import `in`.saajhakhata.core.design.theme.OnDisputeYellow
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

@OptIn(ExperimentalMaterial3Api::class)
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

    val tenantId = sessionData.activeTenantId ?: ""
    val debtorId = sessionData.activeDebtorId ?: ""

    // Calculate dates in Asia/Kolkata (IST)
    val istZone = TimeZone.getTimeZone("Asia/Kolkata")
    val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = istZone }

    val dates = remember {
        val cal = Calendar.getInstance(istZone)
        val today = sdf.format(cal.time)

        cal.add(Calendar.DAY_OF_MONTH, -1)
        val yesterday = sdf.format(cal.time)

        cal.add(Calendar.DAY_OF_MONTH, 2)
        val tomorrow = sdf.format(cal.time)

        cal.add(Calendar.DAY_OF_MONTH, 3)
        val defaultTo = sdf.format(cal.time)

        val calMonth = Calendar.getInstance(istZone)
        calMonth.set(Calendar.DAY_OF_MONTH, 1)
        val startM = sdf.format(calMonth.time)
        calMonth.set(Calendar.DAY_OF_MONTH, calMonth.getActualMaximum(Calendar.DAY_OF_MONTH))
        val endM = sdf.format(calMonth.time)

        DateBounds(today, yesterday, tomorrow, defaultTo, startM, endM)
    }

    val todayIst = dates.todayIst
    val yesterdayIst = dates.yesterdayIst
    val tomorrowIst = dates.tomorrowIst
    val defaultToDate = dates.defaultToDate
    val startOfMonth = dates.startOfMonth
    val endOfMonth = dates.endOfMonth

    // Reactive database streams
    val recentDeliveries by db.ledgerEntryDao()
        .observeLiveByDebtorAndDates(tenantId, debtorId, listOf(todayIst, yesterdayIst))
        .collectAsState(initial = emptyList())

    val dues by db.debtorDao().observeDues(tenantId).collectAsState(initial = emptyList())
    val duePaise = dues.firstOrNull { it.debtor_id == debtorId }?.due_paise ?: 0L

    val monthTotalPaise by db.ledgerEntryDao()
        .observeMonthTotalPaise(tenantId, debtorId, startOfMonth, endOfMonth)
        .collectAsState(initial = 0L)

    val monthTotalQtyMilli by db.ledgerEntryDao()
        .observeMonthTotalQtyMilli(tenantId, debtorId, startOfMonth, endOfMonth)
        .collectAsState(initial = 0L)

    val items by db.itemDao().observeActiveItems(tenantId).collectAsState(initial = emptyList())
    val itemMap = remember(items) { items.associateBy { it.id } }

    val pendingSyncCount by db.syncMutationDao().countPending(tenantId).collectAsState(initial = 0)

    // Dialog states
    var disputingEntry by remember { mutableStateOf<LedgerEntryEntity?>(null) }
    var showSkipDialog by remember { mutableStateOf(false) }
    var showIntentDialog by remember { mutableStateOf(false) }
    var showUpiInfoDialog by remember { mutableStateOf(false) }

    val pendingEntries = remember(recentDeliveries) {
        recentDeliveries.filter {
            it.confirmState == LedgerEntryEntity.STATE_PENDING ||
                    it.confirmState == "PENDING_CONFIRM"
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = stringResource(R.string.role_household),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    // Sync trigger / indicator
                    IconButton(onClick = { SyncWorker.enqueueExpedited(context) }) {
                        if (pendingSyncCount > 0) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = stringResource(R.string.sync_pending, pendingSyncCount),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = stringResource(R.string.sync_synced),
                                tint = MaterialTheme.colorScheme.secondary
                            )
                        }
                    }

                    if (sessionData.isDualRole) {
                        IconButton(onClick = onOpenRoleSwitcher) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = stringResource(R.string.switch_role_title),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }

                    IconButton(onClick = onLogout) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ExitToApp,
                            contentDescription = stringResource(R.string.btn_logout),
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(16.dp)
        ) {
            // Month Running Balance Card (Strict Latin numerals per K10 & UI Guidelines)
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant
                )
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = stringResource(
                            if (duePaise < 0) R.string.household_advance_title else R.string.household_due_title
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = formatMoney(kotlin.math.abs(duePaise)),
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = stringResource(
                            R.string.household_month_delivered,
                            formatQuantity(monthTotalQtyMilli ?: 0L, "L"),
                            formatMoney(monthTotalPaise ?: 0L)
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            Text(
                text = stringResource(R.string.household_today_card_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )

            Spacer(modifier = Modifier.height(10.dp))

            // Delivery Entries List or Empty State
            if (recentDeliveries.isEmpty()) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    ),
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = stringResource(R.string.household_empty_deliveries),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        OutlinedButton(onClick = { SyncWorker.enqueueExpedited(context) }) {
                            Text(stringResource(R.string.sync_syncing))
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(recentDeliveries, key = { it.id }) { entry ->
                        val item = itemMap[entry.itemId]
                        val itemName = item?.name ?: "दूध"
                        val unitCode = item?.unitCode ?: "L"

                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surface
                            ),
                            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = itemName,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = "Qty: ${formatQuantity(entry.qtyMilli, unitCode)}  •  Rate: ${formatMoney(entry.ratePaise)}/$unitCode",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        if (entry.serviceDate == yesterdayIst) {
                                            Text(
                                                text = "(${entry.serviceDate})",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.outline
                                            )
                                        }
                                    }

                                    Text(
                                        text = formatMoney(entry.amountPaise),
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }

                                Spacer(modifier = Modifier.height(12.dp))

                                when (entry.confirmState) {
                                    LedgerEntryEntity.STATE_CONFIRMED, LedgerEntryEntity.STATE_AUTO_CONFIRMED -> {
                                        Surface(
                                            shape = MaterialTheme.shapes.small,
                                            color = MaterialTheme.colorScheme.primaryContainer,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(10.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Check,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                                                )
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Text(
                                                    text = stringResource(R.string.household_confirmed_badge),
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                                )
                                            }
                                        }
                                    }
                                    LedgerEntryEntity.STATE_DISPUTED -> {
                                        Surface(
                                            shape = MaterialTheme.shapes.small,
                                            color = DisputeYellow.copy(alpha = 0.2f),
                                            border = BorderStroke(1.dp, DisputeYellow),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(10.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Close,
                                                    contentDescription = null,
                                                    tint = OnDisputeYellow
                                                )
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Text(
                                                    text = stringResource(R.string.household_disputed_badge),
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = FontWeight.Bold,
                                                    color = OnDisputeYellow
                                                )
                                            }
                                        }
                                    }
                                    else -> {
                                        // Pending entry: Per-line Dispute Button
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.End
                                        ) {
                                            OutlinedButton(
                                                onClick = { disputingEntry = entry },
                                                shape = MaterialTheme.shapes.medium,
                                                border = BorderStroke(1.dp, DisputeYellow),
                                                colors = ButtonDefaults.outlinedButtonColors(
                                                    contentColor = OnDisputeYellow
                                                )
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Warning,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(
                                                    text = stringResource(R.string.btn_dispute),
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Giant 'हाँ' (Confirm) button - 56dp height (Confirms all pending lines per §8, §11)
                if (pendingEntries.isNotEmpty()) {
                    Button(
                        onClick = {
                            scope.launch {
                                val entryIds = pendingEntries.map { it.id }
                                syncEngine.confirmEntriesOptimistic(tenantId, debtorId, entryIds)
                                SyncWorker.enqueueExpedited(context)
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp),
                        shape = MaterialTheme.shapes.medium,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = null,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.btn_confirm_giant),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                } else if (recentDeliveries.isNotEmpty()) {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.household_all_confirmed),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Household Quick Actions (Skip vacation, Pre-order extra, Pay UPI)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { showSkipDialog = true },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Text(stringResource(R.string.btn_skip_calendar))
                }

                OutlinedButton(
                    onClick = { showIntentDialog = true },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Text(stringResource(R.string.intent_dialog_title))
                }

                Button(
                    onClick = { showUpiInfoDialog = true },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.secondary
                    )
                ) {
                    Text(stringResource(R.string.btn_pay_upi))
                }
            }
        }
    }

    // 1. Per-line Dispute Reason Dialog
    disputingEntry?.let { entry ->
        val reasons = listOf(
            stringResource(R.string.dispute_reason_not_delivered),
            stringResource(R.string.dispute_reason_wrong_qty),
            stringResource(R.string.dispute_reason_quality),
            stringResource(R.string.dispute_reason_other)
        )
        var selectedReason by remember { mutableStateOf(reasons[0]) }

        AlertDialog(
            onDismissRequest = { disputingEntry = null },
            title = {
                Text(
                    text = stringResource(R.string.dispute_dialog_title),
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column {
                    Text(
                        text = stringResource(R.string.dispute_dialog_desc),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    reasons.forEach { reason ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .selectable(
                                    selected = (reason == selectedReason),
                                    onClick = { selectedReason = reason }
                                )
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = (reason == selectedReason),
                                onClick = { selectedReason = reason }
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(text = reason, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        scope.launch {
                            syncEngine.disputeEntryOptimistic(tenantId, debtorId, entry.id, selectedReason)
                            SyncWorker.enqueueExpedited(context)
                            disputingEntry = null
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text(stringResource(R.string.btn_submit_dispute))
                }
            },
            dismissButton = {
                TextButton(onClick = { disputingEntry = null }) {
                    Text(stringResource(R.string.btn_cancel))
                }
            }
        )
    }

    // 2. Vacation / Skip Range Dialog
    if (showSkipDialog) {
        var fromDate by remember { mutableStateOf(tomorrowIst) }
        var toDate by remember { mutableStateOf(defaultToDate) }
        var note by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { showSkipDialog = false },
            title = {
                Text(
                    text = stringResource(R.string.skip_dialog_title),
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = fromDate,
                        onValueChange = { fromDate = it },
                        label = { Text(stringResource(R.string.skip_from_date)) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = toDate,
                        onValueChange = { toDate = it },
                        label = { Text(stringResource(R.string.skip_to_date)) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = note,
                        onValueChange = { note = it },
                        label = { Text(stringResource(R.string.skip_note)) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        scope.launch {
                            syncEngine.recordSkipOptimistic(tenantId, debtorId, fromDate, toDate, note)
                            SyncWorker.enqueueExpedited(context)
                            showSkipDialog = false
                        }
                    }
                ) {
                    Text(stringResource(R.string.btn_save_skip))
                }
            },
            dismissButton = {
                TextButton(onClick = { showSkipDialog = false }) {
                    Text(stringResource(R.string.btn_cancel))
                }
            }
        )
    }

    // 3. Pre-order / Extra Intent Dialog
    if (showIntentDialog) {
        val defaultItem: ItemEntity? = items.firstOrNull()
        var selectedItem by remember { mutableStateOf(defaultItem) }
        var targetDate by remember { mutableStateOf(tomorrowIst) }
        var targetQtyMilli by remember { mutableLongStateOf(defaultItem?.stepMilli ?: 1000L) }

        val stepMilli = selectedItem?.stepMilli ?: 500L
        val unitCode = selectedItem?.unitCode ?: "L"

        AlertDialog(
            onDismissRequest = { showIntentDialog = false },
            title = {
                Text(
                    text = stringResource(R.string.intent_dialog_title),
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = targetDate,
                        onValueChange = { targetDate = it },
                        label = { Text(stringResource(R.string.intent_date)) },
                        modifier = Modifier.fillMaxWidth()
                    )

                    Text(
                        text = stringResource(R.string.intent_qty),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        IconButton(
                            onClick = { targetQtyMilli = maxOf(stepMilli, targetQtyMilli - stepMilli) },
                            modifier = Modifier.size(44.dp)
                        ) {
                            Text("−", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                        }

                        Spacer(modifier = Modifier.width(16.dp))

                        Text(
                            text = formatQuantity(targetQtyMilli, unitCode),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )

                        Spacer(modifier = Modifier.width(16.dp))

                        IconButton(
                            onClick = { targetQtyMilli += stepMilli },
                            modifier = Modifier.size(44.dp)
                        ) {
                            Text("+", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        selectedItem?.let { item ->
                            scope.launch {
                                syncEngine.recordIntentOptimistic(tenantId, debtorId, item.id, targetDate, targetQtyMilli)
                                SyncWorker.enqueueExpedited(context)
                                showIntentDialog = false
                            }
                        }
                    }
                ) {
                    Text(stringResource(R.string.btn_save_intent))
                }
            },
            dismissButton = {
                TextButton(onClick = { showIntentDialog = false }) {
                    Text(stringResource(R.string.btn_cancel))
                }
            }
        )
    }

    // 4. UPI Info Dialog
    if (showUpiInfoDialog) {
        AlertDialog(
            onDismissRequest = { showUpiInfoDialog = false },
            title = {
                Text(
                    text = stringResource(R.string.upi_info_title),
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.upi_screenshot_warning),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.error
                )
            },
            confirmButton = {
                Button(onClick = { showUpiInfoDialog = false }) {
                    Text(stringResource(R.string.btn_ok))
                }
            }
        )
    }
}

private fun formatMoney(amountPaise: Long): String {
    val rupees = amountPaise / 100.0
    return String.format(Locale.US, "₹%,.2f", rupees)
}

private fun formatQuantity(qtyMilli: Long, unitCode: String): String {
    val qty = qtyMilli / 1000.0
    val formatted = String.format(Locale.US, if (qty % 1.0 == 0.0) "%.0f" else "%.1f", qty)
    return "$formatted $unitCode"
}

private data class DateBounds(
    val todayIst: String,
    val yesterdayIst: String,
    val tomorrowIst: String,
    val defaultToDate: String,
    val startOfMonth: String,
    val endOfMonth: String
)
