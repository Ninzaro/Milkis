package `in`.saajhakhata.app.report.ui

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import `in`.saajhakhata.app.R
import `in`.saajhakhata.app.data.local.SaajhaKhataDatabase
import `in`.saajhakhata.app.report.KhataReportData
import `in`.saajhakhata.app.report.KhataRow
import `in`.saajhakhata.app.report.ReportExporter
import `in`.saajhakhata.app.report.SalesReportData
import `in`.saajhakhata.app.report.SalesRow
import `in`.saajhakhata.app.report.StockReportData
import `in`.saajhakhata.app.report.StockRow
import `in`.saajhakhata.app.session.SessionData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

enum class ErpReportType {
    SALES,
    STOCK,
    KHATA
}

enum class ErpPeriodFilter(val title: String) {
    TODAY("Today"),
    YESTERDAY("Yesterday"),
    THIS_WEEK("This Week"),
    THIS_MONTH("This Month"),
    LAST_MONTH("Last Month"),
    ALL_TIME("All Time")
}

enum class ErpExportFormat(val title: String, val extensionOrDesc: String) {
    CSV_EXCEL("Excel / CSV", ".csv"),
    PDF_PRINT("PDF / Print", "Print Document"),
    WHATSAPP("WhatsApp", "Text Summary")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ErpExportDialog(
    sessionData: SessionData,
    initialReportType: ErpReportType = ErpReportType.SALES,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val db = remember { SaajhaKhataDatabase.getInstance(context) }
    val scope = rememberCoroutineScope()
    val tenantId = sessionData.activeTenantId ?: ""

    var selectedReportType by remember { mutableStateOf(initialReportType) }
    var selectedPeriod by remember { mutableStateOf(ErpPeriodFilter.THIS_MONTH) }
    var selectedFormat by remember { mutableStateOf(ErpExportFormat.CSV_EXCEL) }
    var isGenerating by remember { mutableStateOf(false) }

    // Live preview metrics
    var previewSalesTotal by remember { mutableStateOf(0L) }
    var previewSalesCount by remember { mutableStateOf(0) }
    var previewStockValuation by remember { mutableStateOf(0L) }
    var previewStockCount by remember { mutableStateOf(0) }
    var previewKhataDue by remember { mutableStateOf(0L) }
    var previewKhataCustomerCount by remember { mutableStateOf(0) }
    var previewInsight by remember { mutableStateOf("") }

    val istZone = remember { TimeZone.getTimeZone("Asia/Kolkata") }
    val sdf = remember { SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = istZone } }
    val displayTimeFormat = remember { SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.US).apply { timeZone = istZone } }

    fun computeDateRange(period: ErpPeriodFilter): Pair<String, String> {
        val cal = Calendar.getInstance(istZone)
        return when (period) {
            ErpPeriodFilter.TODAY -> {
                val t = sdf.format(cal.time)
                Pair(t, t)
            }
            ErpPeriodFilter.YESTERDAY -> {
                cal.add(Calendar.DAY_OF_MONTH, -1)
                val y = sdf.format(cal.time)
                Pair(y, y)
            }
            ErpPeriodFilter.THIS_WEEK -> {
                val end = sdf.format(cal.time)
                cal.add(Calendar.DAY_OF_MONTH, -6)
                val start = sdf.format(cal.time)
                Pair(start, end)
            }
            ErpPeriodFilter.THIS_MONTH -> {
                cal.set(Calendar.DAY_OF_MONTH, 1)
                val start = sdf.format(cal.time)
                cal.set(Calendar.DAY_OF_MONTH, cal.getActualMaximum(Calendar.DAY_OF_MONTH))
                val end = sdf.format(cal.time)
                Pair(start, end)
            }
            ErpPeriodFilter.LAST_MONTH -> {
                cal.add(Calendar.MONTH, -1)
                cal.set(Calendar.DAY_OF_MONTH, 1)
                val start = sdf.format(cal.time)
                cal.set(Calendar.DAY_OF_MONTH, cal.getActualMaximum(Calendar.DAY_OF_MONTH))
                val end = sdf.format(cal.time)
                Pair(start, end)
            }
            ErpPeriodFilter.ALL_TIME -> Pair("", "")
        }
    }

    // Refresh preview numbers on change
    LaunchedEffect(selectedReportType, selectedPeriod) {
        withContext(Dispatchers.IO) {
            try {
                when (selectedReportType) {
                    ErpReportType.SALES -> {
                        val (sDate, eDate) = computeDateRange(selectedPeriod)
                        val entries = if (selectedPeriod == ErpPeriodFilter.ALL_TIME) {
                            db.ledgerEntryDao().getTenantLiveEntriesAll(tenantId)
                        } else {
                            db.ledgerEntryDao().getTenantLiveEntriesBetween(tenantId, sDate, eDate)
                        }
                        previewSalesTotal = entries.sumOf { it.amountPaise }
                        previewSalesCount = entries.size

                        val items = db.itemDao().getActiveItems(tenantId).associateBy { it.id }
                        val topItemEntry = entries.groupBy { it.itemId }
                            .maxByOrNull { it.value.sumOf { entry -> entry.amountPaise } }
                        if (topItemEntry != null) {
                            val topName = items[topItemEntry.key]?.name ?: "Item"
                            val topTotal = topItemEntry.value.sumOf { it.amountPaise }
                            previewInsight = "Top Revenue Product: $topName (${ReportExporter.formatMoney(topTotal)})"
                        } else {
                            previewInsight = "No sales recorded for this timeframe"
                        }
                    }
                    ErpReportType.STOCK -> {
                        val items = db.itemDao().getActiveItems(tenantId)
                        var totalVal = 0L
                        var lowStock = 0
                        for (item in items) {
                            val stock = (item.stockQtyMilli ?: 0L) / 1000.0
                            val rate = item.defaultRatePaise
                            totalVal += (stock * rate).toLong()
                            if (stock <= 5.0) lowStock++
                        }
                        previewStockValuation = totalVal
                        previewStockCount = items.size
                        previewInsight = if (lowStock > 0) {
                            "⚠️ $lowStock item(s) have low stock (<= 5 units)"
                        } else {
                            "✅ Healthy inventory levels across all catalog products"
                        }
                    }
                    ErpReportType.KHATA -> {
                        val billed = db.ledgerEntryDao().getAllDebtorBilledTotals(tenantId).associate { it.debtor_id to it.total_billed_paise }
                        val paid = db.paymentDao().getAllDebtorPaidTotals(tenantId).associate { it.debtor_id to it.total_paid_paise }
                        val debtors = db.debtorDao().getActiveDebtors(tenantId)
                        var totalDue = 0L
                        var debtorsWithDue = 0
                        for (d in debtors) {
                            val due = maxOf(0L, (billed[d.id] ?: 0L) - (paid[d.id] ?: 0L))
                            totalDue += due
                            if (due > 0) debtorsWithDue++
                        }
                        previewKhataDue = totalDue
                        previewKhataCustomerCount = debtors.size
                        previewInsight = if (debtorsWithDue > 0) {
                            "$debtorsWithDue of ${debtors.size} customers have pending balance"
                        } else {
                            "🎉 All active customer balances are completely clear!"
                        }
                    }
                }
            } catch (e: Exception) {
                android.util.Log.e("ErpExport", "Preview calculation error", e)
            }
        }
    }

    fun executeExport() {
        if (isGenerating) return
        isGenerating = true
        scope.launch(Dispatchers.IO) {
            try {
                when (selectedReportType) {
                    ErpReportType.SALES -> {
                        val (sDate, eDate) = computeDateRange(selectedPeriod)
                        val entries = if (selectedPeriod == ErpPeriodFilter.ALL_TIME) {
                            db.ledgerEntryDao().getTenantLiveEntriesAll(tenantId)
                        } else {
                            db.ledgerEntryDao().getTenantLiveEntriesBetween(tenantId, sDate, eDate)
                        }
                        val items = db.itemDao().getActiveItems(tenantId).associateBy { it.id }
                        val debtors = db.debtorDao().getActiveDebtors(tenantId).associateBy { it.id }

                        val rows = entries.map { entry ->
                            val itm = items[entry.itemId]
                            val deb = debtors[entry.debtorId]
                            SalesRow(
                                date = entry.serviceDate,
                                customerName = deb?.name ?: "Customer",
                                phone = deb?.phone ?: "",
                                itemName = itm?.name ?: "Product",
                                qty = entry.qtyMilli / 1000.0,
                                unit = itm?.unitCode ?: "unit",
                                ratePaise = entry.ratePaise,
                                amountPaise = entry.amountPaise,
                                status = entry.confirmState
                            )
                        }

                        val dateRangeLabel = if (selectedPeriod == ErpPeriodFilter.ALL_TIME) "All Records" else "$sDate to $eDate"
                        val reportData = SalesReportData(
                            title = "Saajha Khata • Sales Report",
                            periodName = selectedPeriod.title,
                            dateRange = dateRangeLabel,
                            totalAmountPaise = entries.sumOf { it.amountPaise },
                            totalUnits = entries.sumOf { it.qtyMilli.toDouble() } / 1000.0,
                            orderCount = entries.size,
                            insights = listOf(previewInsight).filter { it.isNotBlank() },
                            rows = rows
                        )

                        withContext(Dispatchers.Main) {
                            when (selectedFormat) {
                                ErpExportFormat.CSV_EXCEL -> {
                                    val csv = ReportExporter.generateSalesCsv(reportData)
                                    ReportExporter.shareCsvFile(
                                        context,
                                        csv,
                                        "sales_report_${selectedPeriod.name.lowercase()}.csv",
                                        "Export Sales Report CSV"
                                    )
                                }
                                ErpExportFormat.PDF_PRINT -> {
                                    val html = ReportExporter.generateSalesHtml(reportData)
                                    ReportExporter.printOrSavePdf(context, html, "Sales_Report_${selectedPeriod.title}")
                                }
                                ErpExportFormat.WHATSAPP -> {
                                    val text = ReportExporter.generateSalesWhatsAppText(reportData)
                                    ReportExporter.shareText(context, text, "Share Sales Summary")
                                }
                            }
                        }
                    }

                    ErpReportType.STOCK -> {
                        val items = db.itemDao().getActiveItems(tenantId)
                        val timestamp = displayTimeFormat.format(Date())
                        var totalValuation = 0L
                        var lowStock = 0

                        val rows = items.map { item ->
                            val stock = (item.stockQtyMilli ?: 0L) / 1000.0
                            val valPaise = (stock * item.defaultRatePaise).toLong()
                            totalValuation += valPaise
                            val status = when {
                                stock <= 0.0 -> "Out of Stock"
                                stock <= 5.0 -> {
                                    lowStock++
                                    "Low Stock"
                                }
                                else -> "In Stock"
                            }
                            StockRow(
                                itemName = item.name,
                                unitCode = item.unitCode,
                                availableQty = stock,
                                soldTodayQty = 0.0, // preserved for item
                                ratePaise = item.defaultRatePaise,
                                valuationPaise = valPaise,
                                status = status
                            )
                        }

                        val reportData = StockReportData(
                            title = "Saajha Khata • Stock Valuation Report",
                            generatedAt = timestamp,
                            totalProducts = items.size,
                            totalValuationPaise = totalValuation,
                            lowStockCount = lowStock,
                            insights = listOf(previewInsight).filter { it.isNotBlank() },
                            rows = rows
                        )

                        withContext(Dispatchers.Main) {
                            when (selectedFormat) {
                                ErpExportFormat.CSV_EXCEL -> {
                                    val csv = ReportExporter.generateStockCsv(reportData)
                                    ReportExporter.shareCsvFile(
                                        context,
                                        csv,
                                        "stock_inventory_report.csv",
                                        "Export Stock Report CSV"
                                    )
                                }
                                ErpExportFormat.PDF_PRINT -> {
                                    val html = ReportExporter.generateStockHtml(reportData)
                                    ReportExporter.printOrSavePdf(context, html, "Stock_Inventory_Report")
                                }
                                ErpExportFormat.WHATSAPP -> {
                                    val text = ReportExporter.generateStockWhatsAppText(reportData)
                                    ReportExporter.shareText(context, text, "Share Stock Summary")
                                }
                            }
                        }
                    }

                    ErpReportType.KHATA -> {
                        val billedMap = db.ledgerEntryDao().getAllDebtorBilledTotals(tenantId).associate { it.debtor_id to it.total_billed_paise }
                        val paidMap = db.paymentDao().getAllDebtorPaidTotals(tenantId).associate { it.debtor_id to it.total_paid_paise }
                        val debtors = db.debtorDao().getActiveDebtors(tenantId)
                        val timestamp = displayTimeFormat.format(Date())

                        var totalBilled = 0L
                        var totalPaid = 0L
                        var totalDue = 0L

                        val rows = debtors.map { debtor ->
                            // The balance from before this phone's records counts as billed, or as paid if in advance
                            val b = (billedMap[debtor.id] ?: 0L) + maxOf(0L, debtor.balancePaise)
                            val p = (paidMap[debtor.id] ?: 0L) + maxOf(0L, -debtor.balancePaise)
                            val d = maxOf(0L, b - p)
                            totalBilled += b
                            totalPaid += p
                            totalDue += d
                            KhataRow(
                                routeSeq = debtor.routeSeq,
                                customerName = debtor.name,
                                phone = debtor.phone ?: "",
                                address = "",
                                billedPaise = b,
                                paidPaise = p,
                                duePaise = d
                            )
                        }

                        val reportData = KhataReportData(
                            title = "Saajha Khata • Customer Outstanding Report",
                            generatedAt = timestamp,
                            totalCustomers = debtors.size,
                            totalBilledPaise = totalBilled,
                            totalPaidPaise = totalPaid,
                            totalOutstandingPaise = totalDue,
                            insights = listOf(previewInsight).filter { it.isNotBlank() },
                            rows = rows
                        )

                        withContext(Dispatchers.Main) {
                            when (selectedFormat) {
                                ErpExportFormat.CSV_EXCEL -> {
                                    val csv = ReportExporter.generateKhataCsv(reportData)
                                    ReportExporter.shareCsvFile(
                                        context,
                                        csv,
                                        "khata_outstanding_report.csv",
                                        "Export Khata Report CSV"
                                    )
                                }
                                ErpExportFormat.PDF_PRINT -> {
                                    val html = ReportExporter.generateKhataHtml(reportData)
                                    ReportExporter.printOrSavePdf(context, html, "Khata_Outstanding_Report")
                                }
                                ErpExportFormat.WHATSAPP -> {
                                    val text = ReportExporter.generateKhataWhatsAppText(reportData)
                                    ReportExporter.shareText(context, text, "Share Khata Summary")
                                }
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                android.util.Log.e("ErpExport", "Export execution error", e)
                withContext(Dispatchers.Main) {
                    Toast.makeText(context, "Error generating report: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            } finally {
                isGenerating = false
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.88f),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(18.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.erp_export_title),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = stringResource(R.string.erp_export_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Close")
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // 1. Report Type Selection
                    Text(
                        text = "1. Report Type",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        FilterChip(
                            selected = selectedReportType == ErpReportType.SALES,
                            onClick = { selectedReportType = ErpReportType.SALES },
                            label = { Text(stringResource(R.string.report_type_sales)) },
                            leadingIcon = { Icon(Icons.Default.ShoppingCart, contentDescription = null, modifier = Modifier.size(16.dp)) }
                        )
                        FilterChip(
                            selected = selectedReportType == ErpReportType.STOCK,
                            onClick = { selectedReportType = ErpReportType.STOCK },
                            label = { Text(stringResource(R.string.report_type_stock)) }
                        )
                        FilterChip(
                            selected = selectedReportType == ErpReportType.KHATA,
                            onClick = { selectedReportType = ErpReportType.KHATA },
                            label = { Text(stringResource(R.string.report_type_khata)) }
                        )
                    }

                    // 2. Period Filter (Only for Sales)
                    if (selectedReportType == ErpReportType.SALES) {
                        Text(
                            text = "2. Reporting Period",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            ErpPeriodFilter.values().forEach { period ->
                                FilterChip(
                                    selected = selectedPeriod == period,
                                    onClick = { selectedPeriod = period },
                                    label = { Text(period.title) }
                                )
                            }
                        }
                    }

                    // 3. Export Format
                    Text(
                        text = if (selectedReportType == ErpReportType.SALES) "3. Export Format" else "2. Export Format",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ErpExportFormat.values().forEach { format ->
                            Card(
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable { selectedFormat = format },
                                shape = RoundedCornerShape(10.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = if (selectedFormat == format) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                                ),
                                border = if (selectedFormat == format) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = format.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = if (selectedFormat == format) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = format.extensionOrDesc,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (selectedFormat == format) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    // 4. Preview & Live Insight Card
                    Text(
                        text = "Report Summary Preview",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                        )
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            when (selectedReportType) {
                                ErpReportType.SALES -> {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column {
                                            Text(stringResource(R.string.report_total_sales), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            Text(ReportExporter.formatMoney(previewSalesTotal), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                        }
                                        Column(horizontalAlignment = Alignment.End) {
                                            Text("Orders Count", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            Text("$previewSalesCount", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                                ErpReportType.STOCK -> {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column {
                                            Text(stringResource(R.string.report_total_valuation), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            Text(ReportExporter.formatMoney(previewStockValuation), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                        }
                                        Column(horizontalAlignment = Alignment.End) {
                                            Text("Catalog Items", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            Text("$previewStockCount", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                                ErpReportType.KHATA -> {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column {
                                            Text(stringResource(R.string.report_total_outstanding), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            Text(ReportExporter.formatMoney(previewKhataDue), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.error)
                                        }
                                        Column(horizontalAlignment = Alignment.End) {
                                            Text("Active Customers", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            Text("$previewKhataCustomerCount", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }

                            if (previewInsight.isNotBlank()) {
                                Spacer(modifier = Modifier.height(10.dp))
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.surface
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = previewInsight,
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.Medium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Bottom Export Button
                Button(
                    onClick = { executeExport() },
                    enabled = !isGenerating,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    if (isGenerating) {
                        CircularProgressIndicator(
                            color = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(stringResource(R.string.export_generating), fontWeight = FontWeight.Bold)
                    } else {
                        Icon(
                            imageVector = Icons.Default.Share,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "${stringResource(R.string.btn_export_share)} (${selectedFormat.title})",
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}
