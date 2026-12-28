package `in`.saajhakhata.app.vendor.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import `in`.saajhakhata.app.R
import `in`.saajhakhata.app.data.local.SaajhaKhataDatabase
import `in`.saajhakhata.app.report.ui.ErpExportDialog
import `in`.saajhakhata.app.session.SessionData
import `in`.saajhakhata.app.ui.BookCover
import `in`.saajhakhata.app.ui.LanguageButton
import `in`.saajhakhata.app.ui.QuietButton
import `in`.saajhakhata.app.ui.rememberToday
import `in`.saajhakhata.app.ui.ruledBelow
import `in`.saajhakhata.app.ui.watch
import `in`.saajhakhata.app.util.formatMoney
import `in`.saajhakhata.app.vendor.VendorPage

/** Everything that is not part of the daily round. */
@Composable
fun ShopScreen(
    sessionData: SessionData,
    onOpen: (VendorPage) -> Unit,
    onOpenRoleSwitcher: () -> Unit,
    onLogout: () -> Unit
) {
    val context = LocalContext.current
    val db = remember { SaajhaKhataDatabase.getInstance(context) }
    val tenantId = sessionData.activeTenantId.orEmpty()
    val today = rememberToday()
    val soldToday by watch(tenantId, today, initial = 0L) { db.ledgerEntryDao().observeTenantSalesBetween(tenantId, today, today) }
    var isExporting by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize()) {
        BookCover(title = stringResource(R.string.tab_shop), subtitle = stringResource(R.string.dashboard_today_sales)) {
            Text(text = formatMoney(soldToday), style = MaterialTheme.typography.displaySmall)
        }
        Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            MenuLine(stringResource(R.string.products_title), stringResource(R.string.shop_products_hint)) { onOpen(VendorPage.PRODUCTS) }
            MenuLine(stringResource(R.string.dashboard_sales_summary), stringResource(R.string.shop_sales_hint)) { onOpen(VendorPage.SALES) }
            MenuLine(stringResource(R.string.erp_export_title), stringResource(R.string.erp_export_desc)) { isExporting = true }
            if (sessionData.activeRole == "OWNER") {
                MenuLine(stringResource(R.string.contacts_import_title), stringResource(R.string.shop_contacts_hint)) { onOpen(VendorPage.CONTACTS) }
            }
            MenuLine(stringResource(R.string.tab_settings), stringResource(R.string.shop_settings_hint)) { onOpen(VendorPage.SETTINGS) }
            if (sessionData.isDualRole) {
                MenuLine(stringResource(R.string.switch_role_title), stringResource(R.string.switch_role_subtitle), onOpenRoleSwitcher)
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                LanguageButton()
                QuietButton(stringResource(R.string.btn_logout), onLogout)
            }
        }
    }

    if (isExporting) ErpExportDialog(sessionData = sessionData, onDismiss = { isExporting = false })
}

@Composable
private fun MenuLine(title: String, hint: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .ruledBelow()
            .heightIn(min = 76.dp)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleLarge)
            Text(text = hint, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
    }
}
