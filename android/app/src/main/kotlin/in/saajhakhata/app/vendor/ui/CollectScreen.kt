package `in`.saajhakhata.app.vendor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import `in`.saajhakhata.app.R
import `in`.saajhakhata.app.data.local.SaajhaKhataDatabase
import `in`.saajhakhata.app.data.local.entity.DebtorEntity
import `in`.saajhakhata.app.session.SessionData
import `in`.saajhakhata.app.sync.SyncEngine
import `in`.saajhakhata.app.sync.SyncWorker
import `in`.saajhakhata.app.ui.BookCover
import `in`.saajhakhata.app.ui.BookRow
import `in`.saajhakhata.app.ui.SectionTitle
import `in`.saajhakhata.app.ui.rememberToday
import `in`.saajhakhata.app.ui.ruledBelow
import `in`.saajhakhata.app.ui.watch
import `in`.saajhakhata.app.util.IstDate
import `in`.saajhakhata.app.util.formatMoney
import `in`.saajhakhata.core.design.theme.Book
import `in`.saajhakhata.core.design.theme.CellNumber
import kotlinx.coroutines.launch

/** Who still has to pay. A tap on a home writes down the cash. */
@Composable
fun CollectScreen(sessionData: SessionData) {
    val context = LocalContext.current
    val db = remember { SaajhaKhataDatabase.getInstance(context) }
    val syncEngine = remember { SyncEngine.getInstance(context) }
    val scope = rememberCoroutineScope()
    val tenantId = sessionData.activeTenantId.orEmpty()
    val today = rememberToday()

    val debtors by watch(tenantId, initial = emptyList()) { db.debtorDao().observeActiveDebtors(tenantId) }
    val dues by watch(tenantId, initial = null) { db.debtorDao().observeDues(tenantId) }
    val payments by watch(tenantId, initial = emptyList()) { db.paymentDao().observePosted(tenantId) }

    val dueOf = remember(dues) { dues.orEmpty().associate { it.debtor_id to it.due_paise } }
    val owing = remember(debtors, dueOf) {
        debtors.filter { (dueOf[it.id] ?: 0L) > 0 }.sortedByDescending { dueOf[it.id] ?: 0L }
    }
    val thisMonth = payments.filter { IstDate.dayOf(it.postedAt).startsWith(today.take(7)) }
    val receivedToday = thisMonth.filter { IstDate.dayOf(it.postedAt) == today }
    var paying by remember { mutableStateOf<DebtorEntity?>(null) }

    Column(modifier = Modifier.fillMaxSize()) {
        BookCover(
            title = stringResource(R.string.tab_collect),
            subtitle = stringResource(R.string.collect_month, formatMoney(thisMonth.sumOf { it.amountPaise }))
        ) {
            Text(text = formatMoney(owing.sumOf { dueOf[it.id] ?: 0L }), style = MaterialTheme.typography.displaySmall)
        }
        LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f)) {
            item {
                Text(
                    text = stringResource(R.string.collect_screenshot_warning),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .ruledBelow(MaterialTheme.colorScheme.onSurface, 2.dp)
                        .padding(horizontal = 20.dp, vertical = 12.dp)
                )
            }
            items(owing, key = { it.id }) { home ->
                BookRow(
                    number = home.routeSeq.toString(),
                    onClick = { paying = home },
                    modifier = Modifier.background(MaterialTheme.colorScheme.surfaceContainer),
                    end = { Text(text = formatMoney(dueOf[home.id] ?: 0L), style = CellNumber) }
                ) {
                    Column {
                        Text(text = home.name, style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = stringResource(R.string.collect_tap_hint),
                            style = MaterialTheme.typography.bodyMedium,
                            color = Book.colors.written
                        )
                    }
                }
            }
            if (dues != null && owing.isEmpty()) {
                item {
                    Text(
                        text = stringResource(R.string.collect_empty),
                        style = MaterialTheme.typography.headlineMedium,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 28.dp)
                    )
                }
            }
            if (receivedToday.isNotEmpty()) {
                item {
                    SectionTitle(
                        stringResource(R.string.collect_today),
                        Modifier.fillMaxWidth().ruledBelow().padding(start = 20.dp, top = 24.dp, bottom = 10.dp)
                    )
                }
                items(receivedToday, key = { "paid ${it.id}" }) { payment ->
                    val home = debtors.firstOrNull { it.id == payment.debtorId }
                    BookRow(
                        number = home?.routeSeq?.toString().orEmpty(),
                        end = { Text(text = formatMoney(payment.amountPaise), style = CellNumber, color = Book.colors.agreed) }
                    ) {
                        Text(text = home?.name.orEmpty(), style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        }
    }

    paying?.let { home ->
        RecordCashDialog(
            debtor = home,
            currentDuePaise = maxOf(0L, dueOf[home.id] ?: 0L),
            onDismiss = { paying = null },
            onSubmit = { amountPaise, notes ->
                paying = null
                scope.launch {
                    syncEngine.recordCashPaymentOptimistic(tenantId = tenantId, debtorId = home.id, amountPaise = amountPaise, note = notes)
                    SyncWorker.enqueueExpedited(context)
                }
            }
        )
    }
}
