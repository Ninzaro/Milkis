package `in`.saajhakhata.app.report

import android.content.Context
import android.content.Intent
import android.print.PrintAttributes
import android.print.PrintManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStreamWriter
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class SalesRow(
    val date: String,
    val customerName: String,
    val phone: String,
    val itemName: String,
    val qty: Double,
    val unit: String,
    val ratePaise: Long,
    val amountPaise: Long,
    val status: String
)

data class SalesReportData(
    val title: String,
    val periodName: String,
    val dateRange: String,
    val totalAmountPaise: Long,
    val totalUnits: Double,
    val orderCount: Int,
    val insights: List<String>,
    val rows: List<SalesRow>
)

data class StockRow(
    val itemName: String,
    val unitCode: String,
    val availableQty: Double,
    val soldTodayQty: Double,
    val ratePaise: Long,
    val valuationPaise: Long,
    val status: String
)

data class StockReportData(
    val title: String,
    val generatedAt: String,
    val totalProducts: Int,
    val totalValuationPaise: Long,
    val lowStockCount: Int,
    val insights: List<String>,
    val rows: List<StockRow>
)

data class KhataRow(
    val routeSeq: Int,
    val customerName: String,
    val phone: String,
    val address: String,
    val billedPaise: Long,
    val paidPaise: Long,
    val duePaise: Long
)

data class KhataReportData(
    val title: String,
    val generatedAt: String,
    val totalCustomers: Int,
    val totalBilledPaise: Long,
    val totalPaidPaise: Long,
    val totalOutstandingPaise: Long,
    val insights: List<String>,
    val rows: List<KhataRow>
)

object ReportExporter {

    private val istZone = TimeZone.getTimeZone("Asia/Kolkata")

    fun formatMoney(paise: Long): String {
        val rupees = paise.toDouble() / 100.0
        return String.format(Locale.US, "₹%.2f", rupees)
    }

    fun formatQty(qty: Double, unit: String): String {
        val qtyFormatted = if (qty == qty.toLong().toDouble()) {
            String.format(Locale.US, "%.0f", qty)
        } else {
            String.format(Locale.US, "%.2f", qty)
        }
        return "$qtyFormatted $unit"
    }

    private fun escapeCsv(value: String): String {
        return if (value.contains(",") || value.contains("\"") || value.contains("\n")) {
            "\"" + value.replace("\"", "\"\"") + "\""
        } else {
            value
        }
    }

    // -------------------------------------------------------------
    // CSV GENERATORS (with UTF-8 BOM for Microsoft Excel compatibility)
    // -------------------------------------------------------------

    fun generateSalesCsv(report: SalesReportData): String {
        val sb = StringBuilder()
        sb.append("\uFEFF") // UTF-8 BOM
        sb.append("Report,${escapeCsv(report.title)}\n")
        sb.append("Period,${escapeCsv(report.periodName)} (${escapeCsv(report.dateRange)})\n")
        sb.append("Total Sales,${formatMoney(report.totalAmountPaise)}\n")
        sb.append("Total Orders,${report.orderCount}\n\n")

        sb.append("Date,Customer,Phone,Item,Quantity,Unit,Rate (Rs),Amount (Rs),Status\n")
        for (row in report.rows) {
            val rateStr = String.format(Locale.US, "%.2f", row.ratePaise / 100.0)
            val amtStr = String.format(Locale.US, "%.2f", row.amountPaise / 100.0)
            sb.append("${row.date},${escapeCsv(row.customerName)},${escapeCsv(row.phone)},${escapeCsv(row.itemName)},${row.qty},${escapeCsv(row.unit)},$rateStr,$amtStr,${escapeCsv(row.status)}\n")
        }
        return sb.toString()
    }

    fun generateStockCsv(report: StockReportData): String {
        val sb = StringBuilder()
        sb.append("\uFEFF")
        sb.append("Report,${escapeCsv(report.title)}\n")
        sb.append("Generated At,${escapeCsv(report.generatedAt)}\n")
        sb.append("Total Products,${report.totalProducts}\n")
        sb.append("Total Valuation,${formatMoney(report.totalValuationPaise)}\n")
        sb.append("Low Stock Items,${report.lowStockCount}\n\n")

        sb.append("Product Name,Unit,Available Stock,Sold Today,Rate (Rs),Stock Valuation (Rs),Status\n")
        for (row in report.rows) {
            val rateStr = String.format(Locale.US, "%.2f", row.ratePaise / 100.0)
            val valStr = String.format(Locale.US, "%.2f", row.valuationPaise / 100.0)
            sb.append("${escapeCsv(row.itemName)},${escapeCsv(row.unitCode)},${row.availableQty},${row.soldTodayQty},$rateStr,$valStr,${escapeCsv(row.status)}\n")
        }
        return sb.toString()
    }

    fun generateKhataCsv(report: KhataReportData): String {
        val sb = StringBuilder()
        sb.append("\uFEFF")
        sb.append("Report,${escapeCsv(report.title)}\n")
        sb.append("Generated At,${escapeCsv(report.generatedAt)}\n")
        sb.append("Total Customers,${report.totalCustomers}\n")
        sb.append("Total Billed,${formatMoney(report.totalBilledPaise)}\n")
        sb.append("Total Paid,${formatMoney(report.totalPaidPaise)}\n")
        sb.append("Net Outstanding Due,${formatMoney(report.totalOutstandingPaise)}\n\n")

        sb.append("Route #,Customer Name,Phone,Address,Total Billed (Rs),Total Paid (Rs),Balance Due (Rs)\n")
        for (row in report.rows) {
            val billedStr = String.format(Locale.US, "%.2f", row.billedPaise / 100.0)
            val paidStr = String.format(Locale.US, "%.2f", row.paidPaise / 100.0)
            val dueStr = String.format(Locale.US, "%.2f", row.duePaise / 100.0)
            sb.append("${row.routeSeq},${escapeCsv(row.customerName)},${escapeCsv(row.phone)},${escapeCsv(row.address)},$billedStr,$paidStr,$dueStr\n")
        }
        return sb.toString()
    }

    // -------------------------------------------------------------
    // WHATSAPP TEXT GENERATORS
    // -------------------------------------------------------------

    fun generateSalesWhatsAppText(report: SalesReportData): String {
        val sb = StringBuilder()
        sb.append("📊 *${report.title}*\n")
        sb.append("📅 *Period:* ${report.periodName} (${report.dateRange})\n")
        sb.append("--------------------------------\n")
        sb.append("💰 *Total Sales:* ${formatMoney(report.totalAmountPaise)}\n")
        sb.append("📦 *Orders:* ${report.orderCount} orders\n")
        if (report.insights.isNotEmpty()) {
            sb.append("\n💡 *Executive Insights:*\n")
            report.insights.forEach { sb.append("• $it\n") }
        }
        sb.append("--------------------------------\n")
        sb.append("*Itemized Breakdown:*\n")
        val sampleRows = report.rows.take(15)
        for (r in sampleRows) {
            sb.append("• ${r.date} | ${r.customerName}: ${formatQty(r.qty, r.unit)} ${r.itemName} (${formatMoney(r.amountPaise)})\n")
        }
        if (report.rows.size > 15) {
            sb.append("• ... and ${report.rows.size - 15} more records\n")
        }
        sb.append("--------------------------------\n")
        sb.append("Generated by Saajha Khata ERP")
        return sb.toString()
    }

    fun generateStockWhatsAppText(report: StockReportData): String {
        val sb = StringBuilder()
        sb.append("📦 *${report.title}*\n")
        sb.append("🕒 *Generated:* ${report.generatedAt}\n")
        sb.append("--------------------------------\n")
        sb.append("🏷️ *Total Products:* ${report.totalProducts}\n")
        sb.append("💎 *Total Stock Valuation:* ${formatMoney(report.totalValuationPaise)}\n")
        if (report.lowStockCount > 0) {
            sb.append("⚠️ *Low Stock Alerts:* ${report.lowStockCount} items\n")
        }
        if (report.insights.isNotEmpty()) {
            sb.append("\n💡 *Executive Insights:*\n")
            report.insights.forEach { sb.append("• $it\n") }
        }
        sb.append("--------------------------------\n")
        sb.append("*Stock Status:*\n")
        for (r in report.rows) {
            val alert = if (r.status != "In Stock") " [${r.status}]" else ""
            sb.append("• *${r.itemName}*: ${formatQty(r.availableQty, r.unitCode)} @ ${formatMoney(r.ratePaise)}/${r.unitCode} = ${formatMoney(r.valuationPaise)}$alert\n")
        }
        sb.append("--------------------------------\n")
        sb.append("Generated by Saajha Khata ERP")
        return sb.toString()
    }

    fun generateKhataWhatsAppText(report: KhataReportData): String {
        val sb = StringBuilder()
        sb.append("📒 *${report.title}*\n")
        sb.append("🕒 *Generated:* ${report.generatedAt}\n")
        sb.append("--------------------------------\n")
        sb.append("👥 *Active Customers:* ${report.totalCustomers}\n")
        sb.append("📈 *Total Billed:* ${formatMoney(report.totalBilledPaise)}\n")
        sb.append("✅ *Total Paid:* ${formatMoney(report.totalPaidPaise)}\n")
        sb.append("⚠️ *Net Outstanding Due:* ${formatMoney(report.totalOutstandingPaise)}\n")
        if (report.insights.isNotEmpty()) {
            sb.append("\n💡 *Executive Insights:*\n")
            report.insights.forEach { sb.append("• $it\n") }
        }
        sb.append("--------------------------------\n")
        sb.append("*Top Customer Balances:*\n")
        val dueRows = report.rows.filter { it.duePaise > 0 }.sortedByDescending { it.duePaise }.take(15)
        for (r in dueRows) {
            sb.append("• #${r.routeSeq} ${r.customerName}: Due ${formatMoney(r.duePaise)} (Paid: ${formatMoney(r.paidPaise)})\n")
        }
        if (dueRows.isEmpty()) {
            sb.append("• All customer balances are clear! 🎉\n")
        }
        sb.append("--------------------------------\n")
        sb.append("Generated by Saajha Khata ERP")
        return sb.toString()
    }

    // -------------------------------------------------------------
    // HTML PRINT / PDF TEMPLATES
    // -------------------------------------------------------------

    private fun getBaseHtmlTemplate(
        title: String,
        subtitle: String,
        kpiCardsHtml: String,
        insightsHtml: String,
        tableHtml: String
    ): String {
        return """
            <!DOCTYPE html>
            <html>
            <head>
                <meta charset="utf-8"/>
                <meta name="viewport" content="width=device-width, initial-scale=1.0"/>
                <title>$title</title>
                <style>
                    @page { margin: 12mm; size: A4 portrait; }
                    body {
                        font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, Helvetica, Arial, sans-serif;
                        color: #1a1f36;
                        margin: 0;
                        padding: 16px;
                        background: #fff;
                    }
                    .header {
                        border-bottom: 2px solid #2563eb;
                        padding-bottom: 12px;
                        margin-bottom: 16px;
                        display: flex;
                        justify-content: space-between;
                        align-items: flex-end;
                    }
                    .header h1 {
                        margin: 0 0 4px 0;
                        font-size: 22px;
                        color: #1e3a8a;
                    }
                    .header .meta {
                        font-size: 12px;
                        color: #64748b;
                    }
                    .kpi-container {
                        display: flex;
                        gap: 12px;
                        margin-bottom: 16px;
                    }
                    .kpi-card {
                        flex: 1;
                        background: #f8fafc;
                        border: 1px solid #e2e8f0;
                        border-radius: 8px;
                        padding: 10px 14px;
                    }
                    .kpi-card .label {
                        font-size: 11px;
                        font-weight: 600;
                        color: #64748b;
                        text-transform: uppercase;
                    }
                    .kpi-card .value {
                        font-size: 18px;
                        font-weight: bold;
                        color: #0f172a;
                        margin-top: 4px;
                    }
                    .insights-box {
                        background: #eff6ff;
                        border-left: 4px solid #3b82f6;
                        padding: 10px 14px;
                        border-radius: 4px;
                        margin-bottom: 16px;
                        font-size: 12px;
                    }
                    .insights-box strong { color: #1d4ed8; }
                    .insights-box ul { margin: 4px 0 0 16px; padding: 0; }
                    table {
                        width: 100%;
                        border-collapse: collapse;
                        font-size: 11px;
                        margin-bottom: 20px;
                    }
                    th {
                        background: #1e3a8a;
                        color: #ffffff;
                        text-align: left;
                        padding: 8px 10px;
                        font-weight: 600;
                    }
                    th.num, td.num { text-align: right; }
                    td {
                        padding: 7px 10px;
                        border-bottom: 1px solid #e2e8f0;
                    }
                    tr:nth-child(even) td { background: #f8fafc; }
                    .footer {
                        border-top: 1px solid #e2e8f0;
                        padding-top: 8px;
                        font-size: 10px;
                        color: #94a3b8;
                        text-align: center;
                    }
                </style>
            </head>
            <body>
                <div class="header">
                    <div>
                        <h1>$title</h1>
                        <div class="meta">$subtitle</div>
                    </div>
                    <div class="meta" style="text-align: right;">
                        <strong>Saajha Khata ERP</strong><br/>
                        Verified & Synced
                    </div>
                </div>

                <div class="kpi-container">
                    $kpiCardsHtml
                </div>

                $insightsHtml

                $tableHtml

                <div class="footer">
                    Generated automatically by Saajha Khata Mobile ERP • Confidential Business Record
                </div>
            </body>
            </html>
        """.trimIndent()
    }

    fun generateSalesHtml(report: SalesReportData): String {
        val kpiCards = """
            <div class="kpi-card">
                <div class="label">Total Revenue</div>
                <div class="value" style="color: #2563eb;">${formatMoney(report.totalAmountPaise)}</div>
            </div>
            <div class="kpi-card">
                <div class="label">Orders Processed</div>
                <div class="value">${report.orderCount}</div>
            </div>
            <div class="kpi-card">
                <div class="label">Reporting Period</div>
                <div class="value" style="font-size: 13px; font-weight: 600;">${report.periodName}</div>
            </div>
        """.trimIndent()

        val insightsHtml = if (report.insights.isNotEmpty()) {
            """
                <div class="insights-box">
                    <strong>💡 Executive Takeaways:</strong>
                    <ul>
                        ${report.insights.joinToString("") { "<li>$it</li>" }}
                    </ul>
                </div>
            """.trimIndent()
        } else ""

        val tableRows = report.rows.joinToString("") { r ->
            """
                <tr>
                    <td>${r.date}</td>
                    <td><strong>${r.customerName}</strong><br/><span style="color:#64748b; font-size:10px;">${r.phone}</span></td>
                    <td>${r.itemName}</td>
                    <td>${formatQty(r.qty, r.unit)}</td>
                    <td class="num">${formatMoney(r.ratePaise)}</td>
                    <td class="num"><strong>${formatMoney(r.amountPaise)}</strong></td>
                    <td>${r.status}</td>
                </tr>
            """.trimIndent()
        }

        val tableHtml = """
            <table>
                <thead>
                    <tr>
                        <th>Date</th>
                        <th>Customer</th>
                        <th>Product</th>
                        <th>Qty</th>
                        <th class="num">Rate</th>
                        <th class="num">Amount</th>
                        <th>Status</th>
                    </tr>
                </thead>
                <tbody>
                    $tableRows
                </tbody>
            </table>
        """.trimIndent()

        return getBaseHtmlTemplate(
            title = report.title,
            subtitle = "Period: ${report.periodName} (${report.dateRange})",
            kpiCardsHtml = kpiCards,
            insightsHtml = insightsHtml,
            tableHtml = tableHtml
        )
    }

    fun generateStockHtml(report: StockReportData): String {
        val kpiCards = """
            <div class="kpi-card">
                <div class="label">Total Stock Value</div>
                <div class="value" style="color: #059669;">${formatMoney(report.totalValuationPaise)}</div>
            </div>
            <div class="kpi-card">
                <div class="label">Active Catalog Items</div>
                <div class="value">${report.totalProducts}</div>
            </div>
            <div class="kpi-card">
                <div class="label">Low Stock Alerts</div>
                <div class="value" style="color: ${if (report.lowStockCount > 0) "#dc2626" else "#059669"};">${report.lowStockCount}</div>
            </div>
        """.trimIndent()

        val insightsHtml = if (report.insights.isNotEmpty()) {
            """
                <div class="insights-box">
                    <strong>💡 Inventory Highlights:</strong>
                    <ul>
                        ${report.insights.joinToString("") { "<li>$it</li>" }}
                    </ul>
                </div>
            """.trimIndent()
        } else ""

        val tableRows = report.rows.joinToString("") { r ->
            val statusColor = when (r.status) {
                "Out of Stock" -> "#dc2626"
                "Low Stock" -> "#d97706"
                else -> "#059669"
            }
            """
                <tr>
                    <td><strong>${r.itemName}</strong></td>
                    <td>${r.unitCode}</td>
                    <td class="num">${formatQty(r.availableQty, r.unitCode)}</td>
                    <td class="num">${formatQty(r.soldTodayQty, r.unitCode)}</td>
                    <td class="num">${formatMoney(r.ratePaise)}</td>
                    <td class="num"><strong>${formatMoney(r.valuationPaise)}</strong></td>
                    <td style="color: $statusColor; font-weight: 600;">${r.status}</td>
                </tr>
            """.trimIndent()
        }

        val tableHtml = """
            <table>
                <thead>
                    <tr>
                        <th>Product Name</th>
                        <th>Unit</th>
                        <th class="num">Available Stock</th>
                        <th class="num">Sold Today</th>
                        <th class="num">Unit Rate</th>
                        <th class="num">Valuation</th>
                        <th>Status</th>
                    </tr>
                </thead>
                <tbody>
                    $tableRows
                </tbody>
            </table>
        """.trimIndent()

        return getBaseHtmlTemplate(
            title = report.title,
            subtitle = "Inventory As Of: ${report.generatedAt}",
            kpiCardsHtml = kpiCards,
            insightsHtml = insightsHtml,
            tableHtml = tableHtml
        )
    }

    fun generateKhataHtml(report: KhataReportData): String {
        val kpiCards = """
            <div class="kpi-card">
                <div class="label">Net Outstanding Due</div>
                <div class="value" style="color: #dc2626;">${formatMoney(report.totalOutstandingPaise)}</div>
            </div>
            <div class="kpi-card">
                <div class="label">Total Cash Collected</div>
                <div class="value" style="color: #059669;">${formatMoney(report.totalPaidPaise)}</div>
            </div>
            <div class="kpi-card">
                <div class="label">Total Customers</div>
                <div class="value">${report.totalCustomers}</div>
            </div>
        """.trimIndent()

        val insightsHtml = if (report.insights.isNotEmpty()) {
            """
                <div class="insights-box">
                    <strong>💡 Credit & Collection Takeaways:</strong>
                    <ul>
                        ${report.insights.joinToString("") { "<li>$it</li>" }}
                    </ul>
                </div>
            """.trimIndent()
        } else ""

        val tableRows = report.rows.joinToString("") { r ->
            val dueColor = if (r.duePaise > 0) "#dc2626" else "#059669"
            """
                <tr>
                    <td>#${r.routeSeq}</td>
                    <td><strong>${r.customerName}</strong></td>
                    <td>${r.phone}</td>
                    <td>${r.address}</td>
                    <td class="num">${formatMoney(r.billedPaise)}</td>
                    <td class="num" style="color: #059669;">${formatMoney(r.paidPaise)}</td>
                    <td class="num" style="color: $dueColor; font-weight: 600;">${formatMoney(r.duePaise)}</td>
                </tr>
            """.trimIndent()
        }

        val tableHtml = """
            <table>
                <thead>
                    <tr>
                        <th>#</th>
                        <th>Customer Name</th>
                        <th>Phone</th>
                        <th>Address</th>
                        <th class="num">Billed</th>
                        <th class="num">Collected</th>
                        <th class="num">Balance Due</th>
                    </tr>
                </thead>
                <tbody>
                    $tableRows
                </tbody>
            </table>
        """.trimIndent()

        return getBaseHtmlTemplate(
            title = report.title,
            subtitle = "Ledger As Of: ${report.generatedAt}",
            kpiCardsHtml = kpiCards,
            insightsHtml = insightsHtml,
            tableHtml = tableHtml
        )
    }

    // -------------------------------------------------------------
    // DISPATCH / SHARE ACTIONS
    // -------------------------------------------------------------

    fun shareCsvFile(context: Context, csvContent: String, fileName: String, chooserTitle: String) {
        try {
            val cacheDir = File(context.cacheDir, "reports")
            if (!cacheDir.exists()) cacheDir.mkdirs()

            val file = File(cacheDir, fileName)
            FileOutputStream(file).use { fos ->
                OutputStreamWriter(fos, StandardCharsets.UTF_8).use { writer ->
                    writer.write(csvContent)
                }
            }

            val fileUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )

            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/csv"
                putExtra(Intent.EXTRA_STREAM, fileUri)
                putExtra(Intent.EXTRA_SUBJECT, fileName)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(shareIntent, chooserTitle))
        } catch (e: Exception) {
            android.util.Log.e("ReportExporter", "Error sharing CSV file", e)
        }
    }

    fun shareText(context: Context, text: String, chooserTitle: String) {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(Intent.createChooser(sendIntent, chooserTitle))
    }

    fun printOrSavePdf(context: Context, htmlContent: String, jobName: String) {
        val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager
            ?: return

        val webView = WebView(context)
        webView.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView, url: String) {
                val printAdapter = webView.createPrintDocumentAdapter(jobName)
                printManager.print(
                    jobName,
                    printAdapter,
                    PrintAttributes.Builder()
                        .setMediaSize(PrintAttributes.MediaSize.ISO_A4)
                        .setResolution(PrintAttributes.Resolution("res1", "default", 300, 300))
                        .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
                        .build()
                )
            }
        }
        webView.loadDataWithBaseURL(null, htmlContent, "text/html; charset=utf-8", "UTF-8", null)
    }
}
