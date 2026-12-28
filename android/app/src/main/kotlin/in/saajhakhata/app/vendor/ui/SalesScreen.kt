package `in`.saajhakhata.app.vendor.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import `in`.saajhakhata.app.R
import `in`.saajhakhata.app.data.local.SaajhaKhataDatabase
import `in`.saajhakhata.app.session.SessionData
import `in`.saajhakhata.app.ui.BookCover
import `in`.saajhakhata.app.ui.SectionTitle
import `in`.saajhakhata.app.ui.SumLine
import `in`.saajhakhata.app.ui.rememberToday
import `in`.saajhakhata.app.ui.ruledBelow
import `in`.saajhakhata.app.ui.watch
import `in`.saajhakhata.app.util.IstDate
import `in`.saajhakhata.app.util.formatMoney

/** What was sold and what came in: a page of sums, not a dashboard. */
@Composable
fun SalesScreen(sessionData: SessionData, onBack: () -> Unit) {
    val context = LocalContext.current
    val db = remember { SaajhaKhataDatabase.getInstance(context) }
    val tenantId = sessionData.activeTenantId.orEmpty()
    val today = rememberToday()
    val month = today.take(7)
    val weekStart = IstDate.plus(today, -6)

    val days by watch(tenantId, today, initial = emptyList()) { db.ledgerEntryDao().observeDailySalesBetween(tenantId, weekStart, today) }
    val soldThisMonth by watch(tenantId, month, initial = 0L) { db.ledgerEntryDao().observeTenantSalesBetween(tenantId, "$month-01", "$month-31") }
    val payments by watch(tenantId, initial = emptyList()) { db.paymentDao().observePosted(tenantId) }
    val dues by watch(tenantId, initial = emptyList()) { db.debtorDao().observeDues(tenantId) }

    Column(modifier = Modifier.fillMaxSize()) {
        BookCover(title = stringResource(R.string.dashboard_sales_summary), subtitle = IstDate.display(today), onBack = onBack)
        Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Column(modifier = Modifier.fillMaxWidth().ruledBelow().padding(horizontal = 20.dp, vertical = 16.dp)) {
                Text(
                    text = stringResource(R.string.dashboard_today_sales),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = formatMoney(days.firstOrNull { it.service_date == today }?.total_amount_paise ?: 0L),
                    style = MaterialTheme.typography.displayLarge
                )
            }
            Column(
                modifier = Modifier.fillMaxWidth().ruledBelow().padding(horizontal = 20.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SectionTitle(IstDate.monthName(month))
                SumLine(stringResource(R.string.sales_sold), formatMoney(soldThisMonth))
                SumLine(
                    stringResource(R.string.dashboard_paid),
                    formatMoney(payments.filter { IstDate.dayOf(it.postedAt).startsWith(month) }.sumOf { it.amountPaise })
                )
                SumLine(
                    stringResource(R.string.report_total_outstanding),
                    formatMoney(dues.sumOf { maxOf(0L, it.due_paise) }),
                    strong = true
                )
            }
            SectionTitle(
                stringResource(R.string.dashboard_weekly_breakdown),
                Modifier.fillMaxWidth().ruledBelow(MaterialTheme.colorScheme.onSurface, 2.dp).padding(start = 20.dp, top = 18.dp, bottom = 8.dp)
            )
            if (days.isEmpty()) {
                Text(
                    text = stringResource(R.string.dashboard_no_sales),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(20.dp)
                )
            }
            days.sortedByDescending { it.service_date }.forEach { day ->
                SumLine(
                    IstDate.display(day.service_date),
                    formatMoney(day.total_amount_paise),
                    Modifier.ruledBelow().padding(horizontal = 20.dp, vertical = 12.dp)
                )
            }
        }
    }
}
