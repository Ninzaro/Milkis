package `in`.saajhakhata.app.vendor.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import `in`.saajhakhata.app.R
import `in`.saajhakhata.app.book.DayEntry
import `in`.saajhakhata.app.book.MonthBook
import `in`.saajhakhata.app.data.local.SaajhaKhataDatabase
import `in`.saajhakhata.app.data.local.entity.ItemEntity
import `in`.saajhakhata.app.data.local.entity.LedgerEntryEntity
import `in`.saajhakhata.app.link.ShareLoginDialog
import `in`.saajhakhata.app.network.model.LinkTargetRequest
import `in`.saajhakhata.app.session.SessionData
import `in`.saajhakhata.app.sync.SyncEngine
import `in`.saajhakhata.app.sync.SyncWorker
import `in`.saajhakhata.app.ui.BookCover
import `in`.saajhakhata.app.ui.MainButton
import `in`.saajhakhata.app.ui.QuantityStepper
import `in`.saajhakhata.app.ui.QuietButton
import `in`.saajhakhata.app.ui.SecondButton
import `in`.saajhakhata.app.ui.rememberToday
import `in`.saajhakhata.app.ui.watch
import `in`.saajhakhata.app.util.IstDate
import `in`.saajhakhata.app.util.formatQuantity
import `in`.saajhakhata.core.design.theme.Book
import kotlinx.coroutines.launch

/** What the write dialog is for: a day, and the line it replaces if there is one. */
private data class Writing(val date: String, val replaces: LedgerEntryEntity?)

/** One home's page, month by month, with everything the milkman does for that home. */
@Composable
fun CustomerBookScreen(sessionData: SessionData, debtorId: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val db = remember { SaajhaKhataDatabase.getInstance(context) }
    val syncEngine = remember { SyncEngine.getInstance(context) }
    val scope = rememberCoroutineScope()
    val tenantId = sessionData.activeTenantId.orEmpty()
    val isOwner = sessionData.activeRole == "OWNER"
    val today = rememberToday()
    var month by rememberSaveable { mutableStateOf(today.take(7)) }

    val debtors by watch(tenantId, initial = emptyList()) { db.debtorDao().observeActiveDebtors(tenantId) }
    val home = debtors.firstOrNull { it.id == debtorId }
    val dues by watch(tenantId, initial = emptyList()) { db.debtorDao().observeDues(tenantId) }
    val duePaise = dues.firstOrNull { it.debtor_id == debtorId }?.due_paise ?: 0L
    val items by watch(tenantId, initial = emptyList()) { db.itemDao().observeActiveItems(tenantId) }
    val entries by watch(tenantId, month, initial = emptyList()) {
        db.ledgerEntryDao().observeLiveByDebtorBetween(tenantId, debtorId, "$month-01", "$month-31")
    }
    val payments by watch(tenantId, initial = emptyList()) { db.paymentDao().observePosted(tenantId) }
    val skips by watch(tenantId, month, initial = emptyList()) {
        db.homePlanDao().observeSkips(tenantId, "$month-01")
    }

    var isMenuOpen by remember { mutableStateOf(false) }
    var isCollecting by remember { mutableStateOf(false) }
    var isSharing by remember { mutableStateOf(false) }
    var isDeleting by remember { mutableStateOf(false) }
    var writing by remember { mutableStateOf<Writing?>(null) }
    var toCancel by remember { mutableStateOf<LedgerEntryEntity?>(null) }

    // The server takes a month of days from the owner, and only today from a helper
    fun mayWrite(date: String) = date <= today && date >= if (isOwner) IstDate.plus(today, -31) else today

    Column(modifier = Modifier.fillMaxSize()) {
        BookCover(title = home?.name.orEmpty(), subtitle = home?.phone, onBack = onBack) {
            if (!home?.phone.isNullOrBlank()) {
                IconButton(onClick = { call(context, home?.phone.orEmpty()) }) {
                    Icon(Icons.Default.Call, contentDescription = stringResource(R.string.btn_call))
                }
            }
            if (isOwner) {
                Box {
                    IconButton(onClick = { isMenuOpen = true }) {
                        Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.btn_more))
                    }
                    DropdownMenu(expanded = isMenuOpen, onDismissRequest = { isMenuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.link_give_login), style = MaterialTheme.typography.bodyLarge) },
                            onClick = { isMenuOpen = false; isSharing = true }
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = stringResource(R.string.dialog_delete_customer_title),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.error
                                )
                            },
                            onClick = { isMenuOpen = false; isDeleting = true }
                        )
                    }
                }
            }
        }

        Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            entries.filter { it.confirmState == LedgerEntryEntity.STATE_DISPUTED }.forEach { entry ->
                QuestionStrip(
                    entry = entry,
                    item = items.firstOrNull { it.id == entry.itemId },
                    onFix = { writing = Writing(entry.serviceDate, entry) }.takeIf { isOwner && mayWrite(entry.serviceDate) },
                    onCall = { call(context, home?.phone.orEmpty()) }.takeIf { !home?.phone.isNullOrBlank() }
                )
            }
            MonthBook(
                month = month,
                onMonth = { month = it },
                today = today,
                entries = entries,
                payments = payments.filter { it.debtorId == debtorId && IstDate.dayOf(it.postedAt).startsWith(month) },
                skips = skips.filter { it.debtorId == debtorId },
                items = items,
                duePaise = duePaise
            ) { date, ofDay ->
                ofDay.forEach { entry ->
                    DayEntry(entry, items.firstOrNull { it.id == entry.itemId }) {
                        if (canCancel(entry, sessionData.activeRole, today)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                if (mayWrite(date)) {
                                    QuietButton(stringResource(R.string.btn_change), onClick = { writing = Writing(date, entry) })
                                }
                                QuietButton(stringResource(R.string.btn_remove), onClick = { toCancel = entry })
                            }
                        }
                    }
                }
                if (mayWrite(date)) {
                    SecondButton(
                        stringResource(if (ofDay.isEmpty()) R.string.day_write else R.string.day_write_more),
                        onClick = { writing = Writing(date, null) }
                    )
                } else if (ofDay.isEmpty()) {
                    Text(stringResource(R.string.day_empty), style = MaterialTheme.typography.bodyLarge)
                }
            }
        }

        Box(modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
            MainButton(stringResource(R.string.collect_record_cash), onClick = { isCollecting = true })
        }
    }

    writing?.let { what ->
        val writtenItems = entries.filter { it.serviceDate == what.date }.map { it.itemId }.toSet()
        WriteDayDialog(
            what = what,
            items = if (what.replaces != null) items.filter { it.id == what.replaces.itemId } else items.filter { it.id !in writtenItems },
            onDismiss = { writing = null },
            onSave = { item, qtyMilli ->
                writing = null
                scope.launch {
                    what.replaces?.let { syncEngine.voidEntryOptimistic(tenantId, it) }
                    syncEngine.recordActualOptimistic(tenantId, debtorId, item.id, what.date, qtyMilli)
                    SyncWorker.enqueueExpedited(context)
                }
            }
        )
    }

    toCancel?.let { entry ->
        ConfirmDialog(
            title = stringResource(R.string.dialog_void_order_title),
            text = stringResource(R.string.dialog_void_order_desc),
            action = stringResource(R.string.btn_delete_confirm),
            onDismiss = { toCancel = null },
            onConfirm = {
                toCancel = null
                scope.launch {
                    syncEngine.voidEntryOptimistic(tenantId, entry)
                    SyncWorker.enqueueExpedited(context)
                }
            }
        )
    }

    if (home != null && isCollecting) {
        RecordCashDialog(
            debtor = home,
            currentDuePaise = maxOf(0L, duePaise),
            onDismiss = { isCollecting = false },
            onSubmit = { amountPaise, notes ->
                isCollecting = false
                scope.launch {
                    syncEngine.recordCashPaymentOptimistic(tenantId = tenantId, debtorId = home.id, amountPaise = amountPaise, note = notes)
                    SyncWorker.enqueueExpedited(context)
                }
            }
        )
    }

    if (home != null && isSharing) {
        ShareLoginDialog(
            name = home.name,
            phone = home.phone,
            target = LinkTargetRequest(debtor_id = home.id),
            onDismiss = { isSharing = false }
        )
    }

    if (home != null && isDeleting) {
        ConfirmDialog(
            title = stringResource(R.string.dialog_delete_customer_title),
            text = stringResource(R.string.dialog_delete_customer_desc, home.name),
            action = stringResource(R.string.btn_delete_confirm),
            onDismiss = { isDeleting = false },
            onConfirm = {
                isDeleting = false
                scope.launch {
                    syncEngine.deleteDebtorOptimistic(tenantId, home.id)
                    SyncWorker.enqueueExpedited(context)
                    onBack()
                }
            }
        )
    }
}

/** A day the home says is wrong. Yellow is used for nothing else. */
@Composable
private fun QuestionStrip(entry: LedgerEntryEntity, item: ItemEntity?, onFix: (() -> Unit)?, onCall: (() -> Unit)?) {
    val ink = Book.colors.onQuestion
    Column(
        modifier = Modifier.fillMaxWidth().background(Book.colors.question).padding(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = stringResource(
                R.string.question_text,
                IstDate.short(entry.serviceDate),
                "${formatQuantity(entry.qtyMilli, item?.unitCode.orEmpty())} ${item?.label().orEmpty()}".trim()
            ),
            style = MaterialTheme.typography.titleMedium,
            color = ink
        )
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            if (onFix != null) {
                Button(
                    onClick = onFix,
                    colors = ButtonDefaults.buttonColors(containerColor = ink, contentColor = Book.colors.question),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) { Text(stringResource(R.string.question_fix), style = MaterialTheme.typography.titleMedium) }
            }
            if (onCall != null) QuietButton(stringResource(R.string.btn_call), onCall, color = ink)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WriteDayDialog(what: Writing, items: List<ItemEntity>, onDismiss: () -> Unit, onSave: (ItemEntity, Long) -> Unit) {
    var item by remember { mutableStateOf(items.firstOrNull { it.isMilk } ?: items.firstOrNull()) }
    var qtyMilli by remember {
        mutableLongStateOf(what.replaces?.qtyMilli?.takeIf { it > 0 } ?: maxOf(1000L, item?.stepMilli ?: 0L))
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(IstDate.display(what.date), style = MaterialTheme.typography.headlineSmall) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                if (items.isEmpty()) Text(stringResource(R.string.day_all_written), style = MaterialTheme.typography.bodyLarge)
                if (items.size > 1) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items.forEach { option ->
                            FilterChip(
                                selected = option.id == item?.id,
                                onClick = {
                                    item = option
                                    qtyMilli = if (option.isMilk) maxOf(1000L, option.stepMilli) else option.stepMilli
                                },
                                label = { Text(option.label(), style = MaterialTheme.typography.bodyLarge) }
                            )
                        }
                    }
                }
                item?.let {
                    QuantityStepper(
                        qtyMilli = qtyMilli,
                        stepMilli = it.stepMilli,
                        unitCode = it.unitCode,
                        itemName = "",
                        onChange = { qty -> qtyMilli = qty },
                        numberStyle = MaterialTheme.typography.displayMedium
                    )
                }
            }
        },
        confirmButton = {
            Button(enabled = item != null, onClick = { item?.let { onSave(it, qtyMilli) } }) {
                Text(stringResource(R.string.btn_save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.btn_cancel)) } }
    )
}

@Composable
private fun ConfirmDialog(title: String, text: String, action: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = MaterialTheme.typography.headlineSmall) },
        text = { Text(text, style = MaterialTheme.typography.bodyLarge) },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                )
            ) { Text(action) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.btn_cancel)) } }
    )
}

/** Opens the dialler with the number. The milkman presses call himself, so the app needs no permission. */
private fun call(context: Context, phone: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", phone, null)))
    } catch (e: ActivityNotFoundException) {
        // A tablet without a phone
    }
}
