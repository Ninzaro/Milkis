package `in`.saajhakhata.app.vendor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.AccountBox
import androidx.compose.material.icons.filled.Add
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import java.util.Calendar
import `in`.saajhakhata.app.data.local.entity.ItemEntity
import `in`.saajhakhata.app.data.local.entity.LedgerEntryEntity
import `in`.saajhakhata.app.data.local.entity.SyncMutationEntity
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ShoppingCart
import `in`.saajhakhata.app.report.ui.ErpExportDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import `in`.saajhakhata.app.vendor.ui.VendorDashboardScreen
import `in`.saajhakhata.app.vendor.ui.VendorOrderScreen
import `in`.saajhakhata.app.vendor.ui.VendorProductsScreen
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import `in`.saajhakhata.app.R
import `in`.saajhakhata.app.link.ShareLoginDialog
import `in`.saajhakhata.app.security.isDeviceSecure
import `in`.saajhakhata.app.session.SessionData

import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import `in`.saajhakhata.app.data.local.SaajhaKhataDatabase
import `in`.saajhakhata.app.data.local.entity.DebtorEntity
import `in`.saajhakhata.app.sync.SyncEngine
import `in`.saajhakhata.app.sync.SyncWorker
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Switch
import androidx.compose.runtime.LaunchedEffect
import `in`.saajhakhata.app.network.ApiClient
import `in`.saajhakhata.app.network.model.HelperDto
import `in`.saajhakhata.app.network.model.InviteHelperRequest
import `in`.saajhakhata.app.network.model.LinkTargetRequest
import `in`.saajhakhata.app.network.model.UpdateTenantSettingsRequest
import `in`.saajhakhata.app.session.SessionManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

sealed class VendorTab(
    val titleRes: Int,
    val icon: ImageVector
) {
    data object Dashboard : VendorTab(R.string.tab_dashboard, Icons.Default.Home)
    data object Order : VendorTab(R.string.tab_order, Icons.Default.Edit)
    data object Delivery : VendorTab(R.string.tab_delivery, Icons.AutoMirrored.Filled.List)
    data object Khata : VendorTab(R.string.tab_khata, Icons.Default.AccountBox)
    data object Products : VendorTab(R.string.tab_products, Icons.Default.ShoppingCart)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VendorShell(
    sessionData: SessionData,
    onOpenRoleSwitcher: () -> Unit,
    onLogout: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val db = remember { SaajhaKhataDatabase.getInstance(context) }
    val tenantId = sessionData.activeTenantId ?: ""
    val pendingCount by db.syncMutationDao().countPending(tenantId).collectAsState(initial = 0)
    val refused by db.syncMutationDao().observeRefused(tenantId).collectAsState(initial = emptyList())

    val tabs = listOf(VendorTab.Dashboard, VendorTab.Order, VendorTab.Delivery, VendorTab.Khata, VendorTab.Products)
    var selectedTabIndex by remember { mutableIntStateOf(0) }
    val currentTab = tabs[selectedTabIndex]
    var showContactsImport by remember { mutableStateOf(false) }
    var showSettingsDialog by remember { mutableStateOf(false) }
    var showExportDialog by remember { mutableStateOf(false) }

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
                            text = stringResource(currentTab.titleRes),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    // Import Contacts action for owner
                    if (sessionData.activeRole == "OWNER") {
                        IconButton(onClick = { showContactsImport = true }) {
                            Icon(
                                imageVector = Icons.Default.AccountBox,
                                contentDescription = stringResource(R.string.contacts_import_title),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }

                    // ERP Export Reports Trigger
                    IconButton(onClick = { showExportDialog = true }) {
                        Icon(
                            imageVector = Icons.Default.Share,
                            contentDescription = stringResource(R.string.erp_export_title),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }

                    // Settings Dialog Trigger
                    IconButton(onClick = { showSettingsDialog = true }) {
                        Icon(
                            imageVector = Icons.Default.Settings,
                            contentDescription = stringResource(R.string.tab_settings),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    // Sync Status Indicator & Manual trigger
                    IconButton(
                        onClick = { SyncWorker.enqueueExpedited(context) }
                    ) {
                        if (refused.isNotEmpty()) {
                            Icon(
                                imageVector = Icons.Default.Warning,
                                contentDescription = stringResource(R.string.sync_conflict_alert, refused.size),
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(24.dp)
                            )
                        } else if (pendingCount > 0) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = stringResource(R.string.sync_pending, pendingCount),
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(24.dp)
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = stringResource(R.string.sync_synced),
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }

                    // Dual-role switch toggle
                    if (sessionData.isDualRole) {
                        IconButton(onClick = onOpenRoleSwitcher) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = stringResource(R.string.switch_role_title),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        },
        bottomBar = {
            NavigationBar {
                tabs.forEachIndexed { index, tab ->
                    NavigationBarItem(
                        selected = selectedTabIndex == index,
                        onClick = { selectedTabIndex = index },
                        icon = { Icon(tab.icon, contentDescription = null) },
                        label = { Text(stringResource(tab.titleRes)) }
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(16.dp)
        ) {
            when (currentTab) {
                VendorTab.Dashboard -> VendorDashboardScreen(sessionData = sessionData)
                VendorTab.Order -> VendorOrderScreen(sessionData = sessionData)
                VendorTab.Delivery -> VendorDeliveryScreen(
                    sessionData = sessionData,
                    refusedCount = refused.size,
                    onOpenContactsImport = { showContactsImport = true }
                )
                VendorTab.Khata -> VendorKhataScreen(
                    sessionData = sessionData,
                    onOpenContactsImport = { showContactsImport = true }
                )
                VendorTab.Products -> VendorProductsScreen(sessionData = sessionData)
            }
        }
    }

    if (showContactsImport) {
        androidx.compose.ui.window.Dialog(
            onDismissRequest = { showContactsImport = false },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
        ) {
            `in`.saajhakhata.app.contacts.ui.ContactsImportScreen(
                onDismiss = { showContactsImport = false },
                onImportFinished = { showContactsImport = false }
            )
        }
    }

    if (showExportDialog) {
        ErpExportDialog(
            sessionData = sessionData,
            onDismiss = { showExportDialog = false }
        )
    }

    if (showSettingsDialog) {
        androidx.compose.ui.window.Dialog(
            onDismissRequest = { showSettingsDialog = false },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    TopAppBar(
                        title = {
                            Text(
                                text = stringResource(R.string.tab_settings),
                                fontWeight = FontWeight.Bold
                            )
                        },
                        navigationIcon = {
                            IconButton(onClick = { showSettingsDialog = false }) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = "Close settings"
                                )
                            }
                        }
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(16.dp)
                    ) {
                        VendorSettingsScreen(
                            sessionData = sessionData,
                            onOpenRoleSwitcher = {
                                showSettingsDialog = false
                                onOpenRoleSwitcher()
                            },
                            onLogout = {
                                showSettingsDialog = false
                                onLogout()
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun VendorDeliveryScreen(
    sessionData: SessionData,
    refusedCount: Int = 0,
    onOpenContactsImport: () -> Unit = {}
) {
    val context = LocalContext.current
    val db = remember { SaajhaKhataDatabase.getInstance(context) }
    val syncEngine = remember { SyncEngine.getInstance(context) }
    val scope = rememberCoroutineScope()
    val tenantId = sessionData.activeTenantId ?: ""

    val todayIst = remember {
        SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("Asia/Kolkata")
        }.format(Date())
    }

    val debtors by db.debtorDao().observeActiveDebtors(tenantId).collectAsState(initial = emptyList())
    val items by db.itemDao().observeActiveItems(tenantId).collectAsState(initial = emptyList())
    val liveEntries by db.ledgerEntryDao().observeLiveByDate(tenantId, todayIst).collectAsState(initial = emptyList())

    val liveEntriesByDebtor = remember(liveEntries) { liveEntries.groupBy { it.debtorId } }
    val itemsById = remember(items) { items.associateBy { it.id } }
    val totalDoors = debtors.size
    val recordedDoors = debtors.count { liveEntriesByDebtor.containsKey(it.id) }
    val pendingDoors = maxOf(0, totalDoors - recordedDoors)

    Column(
        modifier = Modifier.fillMaxSize()
    ) {
        if (refusedCount > 0) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer
                )
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Warning,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = stringResource(R.string.sync_conflict_alert, refusedCount),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }

        // Summary Card with strictly Latin digits
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer
            )
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = stringResource(R.string.vendor_route_morning_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = String.format(
                        Locale.US,
                        "%s: %d  •  Recorded: %d  •  Pending: %d",
                        stringResource(R.string.route_stats_prefix),
                        totalDoors,
                        recordedDoors,
                        pendingDoors
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.vendor_route_doors_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (sessionData.activeRole == "OWNER") {
                    TextButton(onClick = onOpenContactsImport) {
                        Text(
                            text = stringResource(R.string.btn_import_from_contacts),
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                }
                Text(
                    text = todayIst,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        if (debtors.isEmpty()) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 24.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant
                )
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = stringResource(R.string.empty_route_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.empty_route_desc),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    if (sessionData.activeRole == "OWNER") {
                        Button(
                            onClick = onOpenContactsImport,
                            modifier = Modifier.fillMaxWidth().height(48.dp)
                        ) {
                            Text(stringResource(R.string.btn_import_from_contacts))
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                    OutlinedButton(
                        onClick = { SyncWorker.enqueueExpedited(context) },
                        modifier = Modifier.fillMaxWidth().height(48.dp)
                    ) {
                        Text(stringResource(R.string.sync_syncing))
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(debtors, key = { it.id }) { debtor ->
                    val debtorOrders = liveEntriesByDebtor[debtor.id] ?: emptyList()
                    val isDelivered = debtorOrders.isNotEmpty()

                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surface
                        ),
                        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${debtor.routeSeq}. ${debtor.name}",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    if (!debtor.phone.isNullOrBlank()) {
                                        Text(
                                            text = debtor.phone,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }

                                if (isDelivered) {
                                    Surface(
                                        shape = MaterialTheme.shapes.small,
                                        color = MaterialTheme.colorScheme.primaryContainer
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.CheckCircle,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(
                                                text = stringResource(R.string.delivery_status_delivered),
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer
                                            )
                                        }
                                    }
                                } else {
                                    Surface(
                                        shape = MaterialTheme.shapes.small,
                                        color = MaterialTheme.colorScheme.surfaceVariant
                                    ) {
                                        Text(
                                            text = stringResource(R.string.delivery_no_order),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                            }

                            // Items delivered / ordered today
                            if (debtorOrders.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(10.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    debtorOrders.forEach { order ->
                                        val itm = itemsById[order.itemId]
                                        val unitCode = itm?.unitCode ?: "L"
                                        Surface(
                                            shape = MaterialTheme.shapes.extraSmall,
                                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f)
                                        ) {
                                            Text(
                                                text = "${itm?.name ?: "Item"}: ${formatQuantity(order.qtyMilli, unitCode)}",
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun formatQuantity(qtyMilli: Long, unitCode: String): String {
    val qty = qtyMilli / 1000.0
    val formatted = String.format(Locale.US, if (qty % 1.0 == 0.0) "%.0f" else "%.1f", qty)
    return "$formatted $unitCode"
}

@Composable
fun VendorKhataScreen(
    sessionData: SessionData,
    onOpenContactsImport: () -> Unit = {}
) {
    val context = LocalContext.current
    val db = remember { SaajhaKhataDatabase.getInstance(context) }
    val syncEngine = remember { SyncEngine.getInstance(context) }
    val scope = rememberCoroutineScope()
    val tenantId = sessionData.activeTenantId ?: ""

    val debtors by db.debtorDao().observeActiveDebtors(tenantId).collectAsState(initial = emptyList())
    val dues by db.debtorDao().observeDues(tenantId).collectAsState(initial = emptyList())
    val dueMap = remember(dues) { dues.associate { it.debtor_id to it.due_paise } }

    val netKhataPaise = dueMap.values.sum()
    val refused by db.syncMutationDao().observeRefused(tenantId).collectAsState(initial = emptyList())
    val items by db.itemDao().observeActiveItems(tenantId).collectAsState(initial = emptyList())

    var showAddCustomerDialog by remember { mutableStateOf(false) }
    var selectedDebtorForPayment by remember { mutableStateOf<DebtorEntity?>(null) }
    var selectedDebtorForHistory by remember { mutableStateOf<DebtorEntity?>(null) }
    var debtorToShare by remember { mutableStateOf<DebtorEntity?>(null) }
    var debtorToDelete by remember { mutableStateOf<DebtorEntity?>(null) }

    Column(
        modifier = Modifier.fillMaxSize()
    ) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = stringResource(R.string.tab_khata),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Total Khata Balance: ${formatMoney(netKhataPaise)}",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }

        if (refused.isNotEmpty()) {
            Spacer(modifier = Modifier.height(12.dp))
            RefusedChangesCard(
                refused = refused,
                names = debtors.associate { it.id to it.name },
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

        Spacer(modifier = Modifier.height(16.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Customers (${debtors.size})",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Button(
                    onClick = { showAddCustomerDialog = true },
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.btn_add_customer),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
                if (sessionData.activeRole == "OWNER") {
                    Spacer(modifier = Modifier.width(6.dp))
                    TextButton(onClick = onOpenContactsImport) {
                        Text(
                            text = stringResource(R.string.btn_import_from_contacts),
                            fontWeight = FontWeight.SemiBold,
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        if (debtors.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = stringResource(R.string.empty_route_desc),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Button(onClick = { showAddCustomerDialog = true }) {
                        Text(stringResource(R.string.btn_add_customer))
                    }
                    if (sessionData.activeRole == "OWNER") {
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedButton(onClick = onOpenContactsImport) {
                            Text(stringResource(R.string.btn_import_from_contacts))
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(debtors, key = { it.id }) { debtor ->
                    val due = dueMap[debtor.id] ?: 0L
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selectedDebtorForHistory = debtor },
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = debtor.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                debtor.phone?.let {
                                    Text(
                                        text = it,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "Due: ${formatMoney(due)}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = if (due > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (sessionData.activeRole == "OWNER") {
                                    IconButton(onClick = { debtorToShare = debtor }) {
                                        Icon(
                                            imageVector = Icons.Default.Share,
                                            contentDescription = stringResource(R.string.link_give_login),
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    IconButton(
                                        onClick = { debtorToDelete = debtor },
                                        modifier = Modifier.size(36.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Delete,
                                            contentDescription = stringResource(R.string.dialog_delete_customer_title),
                                            tint = MaterialTheme.colorScheme.error.copy(alpha = 0.7f),
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(4.dp))
                                Button(
                                    onClick = { selectedDebtorForPayment = debtor },
                                    modifier = Modifier.height(40.dp)
                                ) {
                                    Text(
                                        text = stringResource(R.string.collect_record_cash),
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    debtorToShare?.let { debtor ->
        ShareLoginDialog(
            name = debtor.name,
            phone = debtor.phone,
            target = LinkTargetRequest(debtor_id = debtor.id),
            onDismiss = { debtorToShare = null }
        )
    }

    if (showAddCustomerDialog) {
        AddCustomerDialog(
            usedPhones = debtors.mapNotNull { it.phone?.takeLast(10) }.toSet(),
            onDismiss = { showAddCustomerDialog = false },
            onSubmit = { name, phone, address ->
                scope.launch {
                    syncEngine.createDebtorOptimistic(
                        tenantId = tenantId,
                        name = name,
                        phone = phone,
                        address = address,
                        routeSeq = (debtors.maxOfOrNull { it.routeSeq } ?: 0) + 1
                    )
                    SyncWorker.enqueueExpedited(context)
                    showAddCustomerDialog = false
                }
            }
        )
    }

    selectedDebtorForHistory?.let { debtor ->
        CustomerHistoryDialog(
            debtor = debtor,
            sessionData = sessionData,
            onDismiss = { selectedDebtorForHistory = null },
            onRecordPayment = { d -> selectedDebtorForPayment = d }
        )
    }

    selectedDebtorForPayment?.let { debtor ->
        val currentDue = maxOf(0L, dueMap[debtor.id] ?: 0L)
        RecordCashDialog(
            debtor = debtor,
            currentDuePaise = currentDue,
            onDismiss = { selectedDebtorForPayment = null },
            onSubmit = { amountPaise, notes ->
                scope.launch {
                    syncEngine.recordCashPaymentOptimistic(
                        tenantId = tenantId,
                        debtorId = debtor.id,
                        amountPaise = amountPaise,
                        note = notes
                    )
                    SyncWorker.enqueueExpedited(context)
                    selectedDebtorForPayment = null
                }
            }
        )
    }

    if (debtorToDelete != null) {
        val target = debtorToDelete!!
        AlertDialog(
            onDismissRequest = { debtorToDelete = null },
            title = {
                Text(
                    text = stringResource(R.string.dialog_delete_customer_title),
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.dialog_delete_customer_desc, target.name),
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val debtorId = target.id
                        debtorToDelete = null
                        scope.launch {
                            syncEngine.deleteDebtorOptimistic(tenantId, debtorId)
                            SyncWorker.enqueueExpedited(context)
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error
                    )
                ) {
                    Text(
                        text = stringResource(R.string.btn_delete_confirm),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onError
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { debtorToDelete = null }) {
                    Text(text = stringResource(R.string.btn_cancel))
                }
            }
        )
    }
}

enum class KhataPeriodFilter {
    THIS_MONTH,
    LAST_MONTH,
    ALL_TIME
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CustomerHistoryDialog(
    debtor: DebtorEntity,
    sessionData: SessionData,
    onDismiss: () -> Unit,
    onRecordPayment: (DebtorEntity) -> Unit
) {
    val context = LocalContext.current
    val db = remember { SaajhaKhataDatabase.getInstance(context) }
    val syncEngine = remember { SyncEngine.getInstance(context) }
    val scope = rememberCoroutineScope()
    val tenantId = sessionData.activeTenantId ?: ""

    var selectedPeriod by remember { mutableStateOf(KhataPeriodFilter.THIS_MONTH) }
    var orderToVoid by remember { mutableStateOf<LedgerEntryEntity?>(null) }

    val istZone = remember { TimeZone.getTimeZone("Asia/Kolkata") }
    val sdf = remember { SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = istZone } }
    val paymentDateTimeFormat = remember { SimpleDateFormat("dd MMM, hh:mm a", Locale.US).apply { timeZone = istZone } }

    // The server lets a helper cancel only today's deliveries that are not confirmed yet
    fun canCancel(entry: LedgerEntryEntity) = sessionData.activeRole == "OWNER" ||
        (entry.serviceDate == sdf.format(Date()) && entry.confirmState in listOf(LedgerEntryEntity.STATE_PENDING, "PENDING_CONFIRM"))

    val (startDateStr, endDateStr) = remember(selectedPeriod) {
        val cal = Calendar.getInstance(istZone)
        when (selectedPeriod) {
            KhataPeriodFilter.THIS_MONTH -> {
                cal.set(Calendar.DAY_OF_MONTH, 1)
                val start = sdf.format(cal.time)
                cal.set(Calendar.DAY_OF_MONTH, cal.getActualMaximum(Calendar.DAY_OF_MONTH))
                val end = sdf.format(cal.time)
                Pair(start, end)
            }
            KhataPeriodFilter.LAST_MONTH -> {
                cal.add(Calendar.MONTH, -1)
                cal.set(Calendar.DAY_OF_MONTH, 1)
                val start = sdf.format(cal.time)
                cal.set(Calendar.DAY_OF_MONTH, cal.getActualMaximum(Calendar.DAY_OF_MONTH))
                val end = sdf.format(cal.time)
                Pair(start, end)
            }
            KhataPeriodFilter.ALL_TIME -> Pair("", "")
        }
    }

    val orders by remember(selectedPeriod, startDateStr, endDateStr) {
        if (selectedPeriod == KhataPeriodFilter.ALL_TIME) {
            db.ledgerEntryDao().observeLiveByDebtorAll(tenantId, debtor.id)
        } else {
            db.ledgerEntryDao().observeLiveByDebtorBetween(tenantId, debtor.id, startDateStr, endDateStr)
        }
    }.collectAsState(initial = emptyList())

    val rawPayments by db.paymentDao().observePaymentsByDebtor(tenantId, debtor.id).collectAsState(initial = emptyList())

    val filteredPayments = remember(rawPayments, selectedPeriod, startDateStr, endDateStr) {
        if (selectedPeriod == KhataPeriodFilter.ALL_TIME) {
            rawPayments
        } else {
            rawPayments.filter { p ->
                val pDate = sdf.format(Date(p.postedAt))
                pDate in startDateStr..endDateStr
            }
        }
    }

    val items by db.itemDao().observeActiveItems(tenantId).collectAsState(initial = emptyList())
    val itemsById = remember(items) { items.associateBy { it.id } }

    val periodBilledPaise = remember(orders) { orders.sumOf { it.amountPaise } }
    val periodPaidPaise = remember(filteredPayments) { filteredPayments.sumOf { it.amountPaise } }

    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.9f),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = debtor.name,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        if (!debtor.phone.isNullOrBlank()) {
                            Text(
                                text = debtor.phone,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Close")
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Period Filter Chips
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = selectedPeriod == KhataPeriodFilter.THIS_MONTH,
                        onClick = { selectedPeriod = KhataPeriodFilter.THIS_MONTH },
                        label = { Text(stringResource(R.string.filter_this_month)) }
                    )
                    FilterChip(
                        selected = selectedPeriod == KhataPeriodFilter.LAST_MONTH,
                        onClick = { selectedPeriod = KhataPeriodFilter.LAST_MONTH },
                        label = { Text(stringResource(R.string.filter_last_month)) }
                    )
                    FilterChip(
                        selected = selectedPeriod == KhataPeriodFilter.ALL_TIME,
                        onClick = { selectedPeriod = KhataPeriodFilter.ALL_TIME },
                        label = { Text(stringResource(R.string.filter_all_time)) }
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Period Summary Card
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(
                                text = "${stringResource(R.string.order_history)} (${orders.size})",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = formatMoney(periodBilledPaise),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Column {
                            Text(
                                text = stringResource(R.string.payment_history),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = formatMoney(periodPaidPaise),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
                        Column {
                            val netDiff = periodBilledPaise - periodPaidPaise
                            Text(
                                text = "Period Net",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = formatMoney(netDiff),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (netDiff > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Transaction list (Orders & Payments)
                val totalItemsCount = orders.size + filteredPayments.size
                if (totalItemsCount == 0) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(R.string.no_history_records),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Display Orders
                        if (orders.isNotEmpty()) {
                            item {
                                Text(
                                    text = "${stringResource(R.string.order_history)} (${orders.size})",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            items(orders, key = { it.id }) { order ->
                                val itm = itemsById[order.itemId]
                                val unitCode = itm?.unitCode ?: "L"
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(12.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Text(
                                                    text = itm?.name ?: "Product",
                                                    style = MaterialTheme.typography.titleMedium,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Surface(
                                                    shape = MaterialTheme.shapes.extraSmall,
                                                    color = MaterialTheme.colorScheme.surfaceVariant
                                                ) {
                                                    Text(
                                                        text = order.serviceDate,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                                                    )
                                                }
                                            }
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Text(
                                                text = "${formatQuantity(order.qtyMilli, unitCode)} × ${formatMoney(order.ratePaise)}/$unitCode",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }

                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                text = formatMoney(order.amountPaise),
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            if (canCancel(order)) {
                                                IconButton(
                                                    onClick = { orderToVoid = order },
                                                    modifier = Modifier.size(32.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.Delete,
                                                        contentDescription = stringResource(R.string.dialog_void_order_title),
                                                        tint = MaterialTheme.colorScheme.error.copy(alpha = 0.6f),
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Display Payments
                        if (filteredPayments.isNotEmpty()) {
                            item {
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "${stringResource(R.string.payment_history)} (${filteredPayments.size})",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                            }
                            items(filteredPayments, key = { it.id }) { payment ->
                                val dateFormatted = paymentDateTimeFormat.format(Date(payment.postedAt))
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = CardDefaults.cardColors(
                                        containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.3f)
                                    ),
                                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(12.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = stringResource(R.string.collect_record_cash),
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            Text(
                                                text = dateFormatted + (payment.note?.let { " • $it" } ?: ""),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Text(
                                            text = "+ ${formatMoney(payment.amountPaise)}",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.secondary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Inline confirmation card to void order & restore stock, or record cash button
                if (orderToVoid != null) {
                    val entry = orderToVoid!!
                    val itm = itemsById[entry.itemId]
                    val unitCode = itm?.unitCode ?: "L"
                    val qtyFormatted = formatQuantity(entry.qtyMilli, unitCode)

                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer
                        ),
                        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.error)
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text(
                                text = stringResource(R.string.dialog_void_order_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = stringResource(R.string.dialog_void_order_desc, "$qtyFormatted ${itm?.name ?: ""}"),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                TextButton(onClick = { orderToVoid = null }) {
                                    Text(
                                        text = stringResource(R.string.btn_cancel),
                                        color = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Button(
                                    onClick = {
                                        val targetEntry = entry
                                        orderToVoid = null
                                        scope.launch {
                                            syncEngine.voidEntryOptimistic(tenantId, targetEntry)
                                            SyncWorker.enqueueExpedited(context)
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.error
                                    )
                                ) {
                                    Text(
                                        text = stringResource(R.string.btn_delete_confirm),
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onError
                                    )
                                }
                            }
                        }
                    }
                } else {
                    // Bottom button: Record cash
                    Button(
                        onClick = {
                            val targetDebtor = debtor
                            onDismiss()
                            onRecordPayment(targetDebtor)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.collect_record_cash),
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

/** Changes the server refused, each with the reason. New customers can be sent again; the rest are recorded again. */
@Composable
private fun RefusedChangesCard(
    refused: List<SyncMutationEntity>,
    names: Map<String, String>,
    items: List<ItemEntity>,
    onRetryCustomers: () -> Unit,
    onDismiss: (clientUuids: List<String>) -> Unit
) {
    val (customers, changes) = refused.partition { it.mutationType == SyncMutationEntity.TYPE_DEBTOR_CREATE }
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = stringResource(R.string.refused_title),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onErrorContainer
            )
            (customers + changes).take(MAX_REFUSED_SHOWN).forEach { mutation ->
                Text(
                    text = "${describeChange(mutation, names, items)}: ${stringResource(refusalReason(mutation))}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            if (refused.size > MAX_REFUSED_SHOWN) {
                Text(
                    text = stringResource(R.string.refused_more, refused.size - MAX_REFUSED_SHOWN),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            if (changes.any { it.mutationType in setOf(SyncMutationEntity.TYPE_ENTRY_ACTUAL, SyncMutationEntity.TYPE_PAYMENT_CASH) }) {
                Text(
                    text = stringResource(R.string.refused_not_counted),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
            Row {
                if (customers.isNotEmpty()) {
                    TextButton(onClick = onRetryCustomers) {
                        Text(stringResource(R.string.btn_try_again))
                    }
                }
                if (changes.isNotEmpty()) {
                    // Only the ones on screen, so none disappears unseen
                    val shown = (customers + changes).take(MAX_REFUSED_SHOWN).filter { it in changes }
                    TextButton(
                        enabled = shown.isNotEmpty(),
                        onClick = { onDismiss(shown.map { it.clientUuid }) }
                    ) {
                        Text(stringResource(R.string.btn_remove_from_list))
                    }
                }
            }
        }
    }
}

private const val MAX_REFUSED_SHOWN = 5

/** For example "Meena Verma, 2026-12-24, 1.5 L Milk". */
private fun describeChange(mutation: SyncMutationEntity, names: Map<String, String>, items: List<ItemEntity>): String {
    val payload = Json.parseToJsonElement(mutation.payloadJson).jsonObject
    fun text(key: String) = payload[key]?.jsonPrimitive?.contentOrNull
    val item = items.firstOrNull { it.id == text("item_id") }
    val quantity = text("qty_milli")?.toLongOrNull()?.let { "${formatQuantity(it, item?.unitCode.orEmpty())} ${item?.name.orEmpty()}" }
    val amount = text("amount_paise")?.toLongOrNull()?.let { formatMoney(it) }
    return listOf(names[text("debtor_id") ?: mutation.clientUuid], mutation.serviceDate, quantity, amount)
        .mapNotNull { it?.trim()?.ifBlank { null } }
        .joinToString(", ")
}

private fun refusalReason(mutation: SyncMutationEntity): Int = when (mutation.conflictRule ?: mutation.errorCode) {
    "PLAN_LIMIT" -> R.string.refused_plan_limit
    "PHONE_EXISTS" -> R.string.refused_phone_exists
    "INVALID_PHONE" -> R.string.refused_invalid_phone
    "SUBSCRIPTION_EXPIRED", "NO_SUBSCRIPTION" -> R.string.refused_subscription
    "FORBIDDEN" -> R.string.refused_not_owner
    "HELPER_CASH_DISABLED" -> R.string.refused_helper_cash
    "OTHER_RECORDER_LIVE" -> R.string.refused_other_recorder
    "NEEDS_CORRECTION" -> R.string.refused_needs_correction
    "RATE_CHANGED" -> R.string.refused_rate_changed
    "SERVICE_DATE_OUTSIDE_WINDOW" -> R.string.refused_old_date
    "DEBTOR_NOT_FOUND" -> R.string.refused_customer_missing
    else -> R.string.refused_other
}

@Composable
private fun AddCustomerDialog(
    usedPhones: Set<String>,
    onDismiss: () -> Unit,
    onSubmit: (name: String, phone: String, address: String?) -> Unit
) {
    var nameInput by remember { mutableStateOf("") }
    var phoneInput by remember { mutableStateOf("") }
    var addressInput by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var isSubmitting by remember { mutableStateOf(false) }
    val phoneExistsMessage = stringResource(R.string.refused_phone_exists)

    AlertDialog(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        title = {
            Text(
                text = stringResource(R.string.dialog_add_customer_title),
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = nameInput,
                    onValueChange = {
                        nameInput = it
                        errorMessage = null
                    },
                    label = { Text(stringResource(R.string.customer_name_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = phoneInput,
                    onValueChange = { input ->
                        val digits = input.filter { it.isDigit() }.take(10)
                        phoneInput = digits
                        errorMessage = null
                    },
                    label = { Text(stringResource(R.string.customer_phone_label)) },
                    prefix = { Text("+91 ") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    singleLine = true,
                    isError = errorMessage != null,
                    supportingText = errorMessage?.let { { Text(it) } },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = addressInput,
                    onValueChange = { addressInput = it },
                    label = { Text(stringResource(R.string.customer_address_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                enabled = !isSubmitting,
                onClick = {
                    val trimmedName = nameInput.trim()
                    if (trimmedName.isBlank()) {
                        errorMessage = "Enter customer name"
                        return@Button
                    }
                    if (phoneInput.length != 10) {
                        errorMessage = "Enter valid 10-digit mobile number"
                        return@Button
                    }
                    if (phoneInput in usedPhones) {
                        errorMessage = phoneExistsMessage
                        return@Button
                    }
                    isSubmitting = true
                    onSubmit(trimmedName, "+91$phoneInput", addressInput.trim().ifBlank { null })
                }
            ) {
                Text(stringResource(R.string.btn_save_customer))
            }
        },
        dismissButton = {
            TextButton(
                enabled = !isSubmitting,
                onClick = onDismiss
            ) {
                Text(stringResource(R.string.btn_cancel))
            }
        }
    )
}

@Composable
fun VendorCollectScreen(sessionData: SessionData) {
    val context = LocalContext.current
    val db = remember { SaajhaKhataDatabase.getInstance(context) }
    val syncEngine = remember { SyncEngine.getInstance(context) }
    val scope = rememberCoroutineScope()
    val tenantId = sessionData.activeTenantId ?: ""

    val debtors by db.debtorDao().observeActiveDebtors(tenantId).collectAsState(initial = emptyList())
    val dues by db.debtorDao().observeDues(tenantId).collectAsState(initial = emptyList())
    val dueMap = remember(dues) { dues.associate { it.debtor_id to it.due_paise } }

    var selectedDebtorForPayment by remember { mutableStateOf<DebtorEntity?>(null) }

    val debtorDues = remember(debtors, dueMap) {
        debtors.map { DebtorDueItem(debtor = it, duePaise = dueMap[it.id] ?: 0L) }
    }

    val totalOutstandingPaise = remember(debtorDues) {
        debtorDues.sumOf { maxOf(0L, it.duePaise) }
    }

    Column(
        modifier = Modifier.fillMaxSize()
    ) {
        // Hero Card: Total Customer Dues
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer
            )
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = stringResource(R.string.collect_total_due),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = formatMoney(totalOutstandingPaise),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Screenshot Warning Banner
        Surface(
            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.6f),
            shape = MaterialTheme.shapes.small,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Warning,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.collect_screenshot_warning),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        if (debtors.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(R.string.collect_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(debtorDues, key = { it.debtor.id }) { item ->
                    val debtor = item.debtor
                    val due = item.duePaise
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant
                        )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = debtor.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                debtor.phone?.let { phone ->
                                    if (phone.isNotBlank()) {
                                        Text(
                                            text = "+91 $phone",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                if (due > 0L) {
                                    Text(
                                        text = formatMoney(due),
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                } else {
                                    Text(
                                        text = stringResource(R.string.collect_settled),
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.secondary
                                    )
                                }
                            }

                            Button(
                                onClick = { selectedDebtorForPayment = debtor },
                                modifier = Modifier.height(44.dp)
                            ) {
                                Text(stringResource(R.string.collect_record_cash))
                            }
                        }
                    }
                }
            }
        }
    }

    // Cash Recording Dialog
    selectedDebtorForPayment?.let { debtor ->
        val currentDue = maxOf(0L, dueMap[debtor.id] ?: 0L)
        RecordCashDialog(
            debtor = debtor,
            currentDuePaise = currentDue,
            onDismiss = { selectedDebtorForPayment = null },
            onSubmit = { amountPaise, notes ->
                scope.launch {
                    syncEngine.recordCashPaymentOptimistic(
                        tenantId = tenantId,
                        debtorId = debtor.id,
                        amountPaise = amountPaise,
                        note = notes
                    )
                    SyncWorker.enqueueExpedited(context)
                    selectedDebtorForPayment = null
                }
            }
        )
    }
}

private data class DebtorDueItem(
    val debtor: DebtorEntity,
    val duePaise: Long
)

@Composable
private fun RecordCashDialog(
    debtor: DebtorEntity,
    currentDuePaise: Long,
    onDismiss: () -> Unit,
    onSubmit: (amountPaise: Long, notes: String?) -> Unit
) {
    var amountInput by remember { mutableStateOf(if (currentDuePaise > 0) (currentDuePaise / 100).toString() else "") }
    var notesInput by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val quickAmounts = listOf(100L, 200L, 500L)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(
                    text = stringResource(R.string.collect_record_cash),
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = debtor.name,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (currentDuePaise > 0) {
                    Text(
                        text = "Due: ${formatMoney(currentDuePaise)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        text = {
            Column {
                OutlinedTextField(
                    value = amountInput,
                    onValueChange = { input ->
                        amountInput = input.filter { it.isDigit() }
                        errorMessage = null
                    },
                    label = { Text(stringResource(R.string.collect_amount_label)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    isError = errorMessage != null,
                    supportingText = errorMessage?.let { { Text(it) } },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(8.dp))

                // Quick chips
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    quickAmounts.forEach { amt ->
                        SuggestionChip(
                            onClick = { amountInput = amt.toString() },
                            label = { Text("₹$amt") }
                        )
                    }
                    if (currentDuePaise > 0) {
                        val fullDueRupees = currentDuePaise / 100
                        SuggestionChip(
                            onClick = { amountInput = fullDueRupees.toString() },
                            label = { Text(stringResource(R.string.collect_full_due)) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                OutlinedTextField(
                    value = notesInput,
                    onValueChange = { notesInput = it },
                    label = { Text(stringResource(R.string.collect_note_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val amountLong = amountInput.toLongOrNull() ?: 0L
                    if (amountLong <= 0L) {
                        errorMessage = "Enter valid amount"
                        return@Button
                    }
                    val amountPaise = amountLong * 100L
                    onSubmit(amountPaise, notesInput.trim().ifBlank { null })
                }
            ) {
                Text(stringResource(R.string.collect_submit_button))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.btn_cancel))
            }
        }
    )
}

private fun formatMoney(amountPaise: Long): String {
    val rupees = amountPaise / 100.0
    return String.format(Locale.US, "₹%,.2f", rupees)
}

@Composable
fun VendorSettingsScreen(
    sessionData: SessionData,
    onOpenRoleSwitcher: () -> Unit,
    onLogout: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sessionManager = remember { SessionManager.getInstance(context) }
    val helperApi = remember { ApiClient.createHelperApiService(sessionManager) }
    val session by sessionManager.sessionFlow.collectAsState(initial = sessionManager.getSession())

    var helpers by remember { mutableStateOf<List<HelperDto>>(emptyList()) }
    var helperCanCash by remember { mutableStateOf(false) }
    var isLoadingHelpers by remember { mutableStateOf(false) }
    var showInviteDialog by remember { mutableStateOf(false) }
    var helperToRevoke by remember { mutableStateOf<HelperDto?>(null) }
    var helperToShare by remember { mutableStateOf<HelperDto?>(null) }

    val isOwner = sessionData.activeRole == "OWNER"

    LaunchedEffect(isOwner) {
        if (isOwner) {
            isLoadingHelpers = true
            try {
                val helpersRes = helperApi.listHelpers()
                if (helpersRes.isSuccessful) {
                    helpers = helpersRes.body() ?: emptyList()
                }
                val settingsRes = helperApi.getTenantSettings()
                if (settingsRes.isSuccessful) {
                    helperCanCash = settingsRes.body()?.helper_can_cash ?: false
                }
            } catch (e: Exception) {
                // Network or auth error
            } finally {
                isLoadingHelpers = false
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
    ) {
        Text(
            text = stringResource(R.string.tab_settings),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )

        Spacer(modifier = Modifier.height(20.dp))

        // Account Profile Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Active Role: ${sessionData.activeRole ?: ""}",
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Tenant: ${sessionData.activeTenantId ?: ""}",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        // Staff & Assistants section (Owner only)
        if (isOwner) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.helper_management_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Button(
                            onClick = { showInviteDialog = true },
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.helper_invite_button),
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Allow cash collection toggle
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 8.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.helper_cash_toggle_title),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = stringResource(R.string.helper_cash_toggle_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = helperCanCash,
                            onCheckedChange = { isChecked ->
                                helperCanCash = isChecked
                                scope.launch {
                                    try {
                                        helperApi.updateTenantSettings(
                                            UpdateTenantSettingsRequest(helper_can_cash = isChecked)
                                        )
                                    } catch (e: Exception) {
                                        helperCanCash = !isChecked
                                    }
                                }
                            }
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // Assistants List
                    if (helpers.isEmpty() && !isLoadingHelpers) {
                        Text(
                            text = stringResource(R.string.helper_empty_list),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        helpers.forEach { h ->
                            val isActive = h.status == "ACTIVE"
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = h.name ?: h.phone,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    if (!h.name.isNullOrBlank()) {
                                        Text(
                                            text = h.phone,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }

                                Surface(
                                    shape = MaterialTheme.shapes.extraSmall,
                                    color = if (isActive) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.errorContainer
                                ) {
                                    Text(
                                        text = stringResource(if (isActive) R.string.helper_status_active else R.string.helper_status_revoked),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isActive) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }

                                if (isActive) {
                                    IconButton(onClick = { helperToShare = h }) {
                                        Icon(
                                            imageVector = Icons.Default.Share,
                                            contentDescription = stringResource(R.string.link_give_login),
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    OutlinedButton(
                                        onClick = { helperToRevoke = h },
                                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                        modifier = Modifier.height(32.dp)
                                    ) {
                                        Text(
                                            text = stringResource(R.string.helper_btn_revoke),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.error
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))
        }

        if (sessionData.isDualRole) {
            OutlinedButton(
                onClick = onOpenRoleSwitcher,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Text(stringResource(R.string.switch_role_title))
            }
            Spacer(modifier = Modifier.height(16.dp))
        }

        // Without a screen lock on the phone, the PIN is always asked
        if (isDeviceSecure(context)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.setting_fingerprint_lock),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f)
                )
                Switch(
                    checked = session.fingerprintLock,
                    onCheckedChange = { scope.launch { sessionManager.setFingerprintLock(it) } }
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
        }

        Button(
            onClick = onLogout,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
        ) {
            Text(stringResource(R.string.btn_logout))
        }

        Spacer(modifier = Modifier.height(24.dp))
    }

    helperToShare?.let { helper ->
        ShareLoginDialog(
            name = helper.name ?: helper.phone,
            phone = helper.phone,
            target = LinkTargetRequest(helper_id = helper.id),
            onDismiss = { helperToShare = null }
        )
    }

    // Invite Assistant Dialog
    if (showInviteDialog) {
        var phoneInput by remember { mutableStateOf("") }
        var nameInput by remember { mutableStateOf("") }
        var inviteError by remember { mutableStateOf<String?>(null) }
        var isSubmitting by remember { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = { if (!isSubmitting) showInviteDialog = false },
            title = { Text(stringResource(R.string.helper_dialog_title), fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    OutlinedTextField(
                        value = phoneInput,
                        onValueChange = {
                            val digits = it.filter { c -> c.isDigit() }.take(10)
                            phoneInput = digits
                            inviteError = null
                        },
                        label = { Text(stringResource(R.string.helper_phone_label)) },
                        prefix = { Text("+91 ") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        singleLine = true,
                        isError = inviteError != null,
                        supportingText = inviteError?.let { { Text(it) } },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedTextField(
                        value = nameInput,
                        onValueChange = { nameInput = it },
                        label = { Text(stringResource(R.string.helper_name_label)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = !isSubmitting,
                    onClick = {
                        if (phoneInput.length != 10) {
                            inviteError = "Enter 10-digit mobile number"
                            return@Button
                        }
                        isSubmitting = true
                        scope.launch {
                            try {
                                val res = helperApi.inviteHelper(
                                    InviteHelperRequest(
                                        phone = "+91$phoneInput",
                                        name = nameInput.trim().ifBlank { null }
                                    )
                                )
                                if (res.isSuccessful) {
                                    res.body()?.let { newHelper ->
                                        helpers = (helpers.filter { it.id != newHelper.id } + newHelper)
                                        helperToShare = newHelper // the helper needs the link to log in
                                    }
                                    showInviteDialog = false
                                } else {
                                    inviteError = "Failed: ${res.code()}"
                                }
                            } catch (e: Exception) {
                                inviteError = e.localizedMessage ?: "Network error"
                            } finally {
                                isSubmitting = false
                            }
                        }
                    }
                ) {
                    Text(stringResource(R.string.helper_invite_button))
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !isSubmitting,
                    onClick = { showInviteDialog = false }
                ) {
                    Text(stringResource(R.string.btn_cancel))
                }
            }
        )
    }

    // Revoke Assistant Confirmation Dialog
    helperToRevoke?.let { helper ->
        var isRevoking by remember { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = { if (!isRevoking) helperToRevoke = null },
            title = { Text(stringResource(R.string.helper_revoke_confirm_title), fontWeight = FontWeight.Bold) },
            text = {
                Text(stringResource(R.string.helper_revoke_confirm_desc))
            },
            confirmButton = {
                Button(
                    enabled = !isRevoking,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    onClick = {
                        isRevoking = true
                        scope.launch {
                            try {
                                val res = helperApi.revokeHelper(helper.id)
                                if (res.isSuccessful) {
                                    res.body()?.let { updated ->
                                        helpers = helpers.map { if (it.id == updated.id) updated else it }
                                    }
                                    helperToRevoke = null
                                }
                            } catch (e: Exception) {
                                // Error
                            } finally {
                                isRevoking = false
                            }
                        }
                    }
                ) {
                    Text(stringResource(R.string.helper_btn_revoke))
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !isRevoking,
                    onClick = { helperToRevoke = null }
                ) {
                    Text(stringResource(R.string.btn_cancel))
                }
            }
        )
    }
}
