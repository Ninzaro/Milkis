package `in`.saajhakhata.app.vendor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import `in`.saajhakhata.app.R
import `in`.saajhakhata.app.data.local.SaajhaKhataDatabase
import `in`.saajhakhata.app.data.local.entity.DebtorEntity
import `in`.saajhakhata.app.data.local.entity.LedgerEntryEntity
import `in`.saajhakhata.app.data.local.entity.PaymentEntity
import `in`.saajhakhata.app.session.SessionData
import `in`.saajhakhata.app.sync.SyncEngine
import `in`.saajhakhata.app.sync.SyncWorker
import `in`.saajhakhata.app.sync.ui.RefusedChangesCard
import `in`.saajhakhata.app.ui.BookCover
import `in`.saajhakhata.app.ui.BookRow
import `in`.saajhakhata.app.ui.ruledBelow
import `in`.saajhakhata.app.ui.watch
import `in`.saajhakhata.app.util.IstDate
import `in`.saajhakhata.app.util.formatMoney
import `in`.saajhakhata.core.design.theme.Book
import `in`.saajhakhata.core.design.theme.CellNumber
import kotlinx.coroutines.launch

/** By name, by house number or by part of the mobile number. */
fun DebtorEntity.matches(query: String): Boolean {
    val wanted = query.trim()
    return wanted.isEmpty() || name.contains(wanted, ignoreCase = true) ||
        routeSeq.toString() == wanted || (wanted.length >= 3 && phone.orEmpty().contains(wanted))
}

/** Every home and what it owes, most owed first. */
@Composable
fun KhataScreen(sessionData: SessionData, onOpenCustomer: (id: String) -> Unit, onOpenContacts: () -> Unit) {
    val context = LocalContext.current
    val db = remember { SaajhaKhataDatabase.getInstance(context) }
    val syncEngine = remember { SyncEngine.getInstance(context) }
    val scope = rememberCoroutineScope()
    val tenantId = sessionData.activeTenantId.orEmpty()

    val debtors by watch(tenantId, initial = null) { db.debtorDao().observeActiveDebtors(tenantId) }
    val dues by watch(tenantId, initial = emptyList()) { db.debtorDao().observeDues(tenantId) }
    val payments by watch(tenantId, initial = emptyList()) { db.paymentDao().observePosted(tenantId) }
    val disputed by watch(tenantId, initial = emptyList()) { db.ledgerEntryDao().observeDisputed(tenantId) }
    val refused by watch(tenantId, initial = emptyList()) { db.syncMutationDao().observeRefused(tenantId) }
    val items by watch(tenantId, initial = emptyList()) { db.itemDao().observeActiveItems(tenantId) }

    val dueOf = remember(dues) { dues.associate { it.debtor_id to it.due_paise } }
    val lastPayment = remember(payments) { payments.groupBy { it.debtorId }.mapValues { it.value.first() } }
    val question = remember(disputed) { disputed.associateBy { it.debtorId } }

    var query by rememberSaveable { mutableStateOf("") }
    var isAdding by remember { mutableStateOf(false) }
    val homes = debtors.orEmpty()
    val shown = remember(homes, dueOf, query) {
        homes.filter { it.matches(query) }.sortedByDescending { dueOf[it.id] ?: 0L }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        BookCover(
            title = stringResource(R.string.tab_book),
            subtitle = stringResource(R.string.book_counts, homes.size, dueOf.values.count { it > 0 })
        ) {
            Text(
                text = formatMoney(dueOf.values.filter { it > 0 }.sum()),
                style = MaterialTheme.typography.displaySmall
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .ruledBelow(MaterialTheme.colorScheme.onSurface, 2.dp)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text(stringResource(R.string.book_search), maxLines = 1) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine = true,
                shape = CircleShape,
                modifier = Modifier.weight(1f)
            )
            Button(onClick = { isAdding = true }, modifier = Modifier.heightIn(min = 52.dp)) {
                Text(stringResource(R.string.btn_add_customer), style = MaterialTheme.typography.labelLarge)
            }
        }

        LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f)) {
            if (refused.isNotEmpty()) {
                item {
                    RefusedChangesCard(
                        refused = refused,
                        names = homes.associate { it.id to it.name },
                        items = items,
                        onRetryCustomers = {
                            scope.launch {
                                db.syncMutationDao().retryRefusedDebtors(tenantId)
                                SyncWorker.enqueueExpedited(context)
                            }
                        },
                        onDismiss = { clientUuids -> scope.launch { syncEngine.dismissRefused(clientUuids) } }
                    )
                }
            }
            items(shown, key = { it.id }) { home ->
                val due = dueOf[home.id] ?: 0L
                BookRow(
                    number = home.routeSeq.toString(),
                    onClick = { onOpenCustomer(home.id) },
                    modifier = Modifier.background(MaterialTheme.colorScheme.surfaceContainer),
                    end = {
                        Text(
                            text = if (due < 0) "+ ${formatMoney(-due)}" else formatMoney(due),
                            style = CellNumber,
                            color = if (due > 0) MaterialTheme.colorScheme.onSurface else Book.colors.agreed
                        )
                    }
                ) {
                    Column {
                        Text(text = home.name, style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = noteFor(due, lastPayment[home.id], question[home.id]),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            if (debtors != null && shown.isEmpty()) {
                item {
                    Text(
                        text = stringResource(if (homes.isEmpty()) R.string.empty_route_desc else R.string.order_no_customers),
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(32.dp)
                    )
                }
            }
        }
    }

    if (isAdding) {
        AddCustomerDialog(
            usedPhones = homes.mapNotNull { it.phone?.takeLast(10) }.toSet(),
            onDismiss = { isAdding = false },
            onFromContacts = if (sessionData.activeRole == "OWNER") onOpenContacts else null,
            onSubmit = { name, phone, address ->
                scope.launch {
                    syncEngine.createDebtorOptimistic(
                        tenantId = tenantId,
                        name = name,
                        phone = phone,
                        address = address,
                        routeSeq = (homes.maxOfOrNull { it.routeSeq } ?: 0) + 1
                    )
                    SyncWorker.enqueueExpedited(context)
                    isAdding = false
                }
            }
        )
    }
}

/** The one thing worth knowing about this home before opening its page. */
@Composable
private fun noteFor(due: Long, lastPayment: PaymentEntity?, question: LedgerEntryEntity?): String = when {
    question != null -> stringResource(R.string.book_note_question, IstDate.short(question.serviceDate))
    due < 0 -> stringResource(R.string.household_advance_title)
    due == 0L -> stringResource(R.string.collect_settled)
    lastPayment != null -> stringResource(
        R.string.book_note_paid,
        IstDate.short(IstDate.dayOf(lastPayment.postedAt)),
        formatMoney(lastPayment.amountPaise)
    )
    else -> stringResource(R.string.book_note_never_paid)
}
