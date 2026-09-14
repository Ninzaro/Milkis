package `in`.saajhakhata.app.vendor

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.AccountBox
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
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
import `in`.saajhakhata.app.session.SessionData

import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Surface
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import `in`.saajhakhata.app.data.local.SaajhaKhataDatabase
import `in`.saajhakhata.app.sync.SyncEngine
import `in`.saajhakhata.app.sync.SyncWorker
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

sealed class VendorTab(
    val titleRes: Int,
    val icon: ImageVector
) {
    data object Route : VendorTab(R.string.tab_route, Icons.AutoMirrored.Filled.List)
    data object Khata : VendorTab(R.string.tab_khata, Icons.Default.AccountBox)
    data object Collect : VendorTab(R.string.tab_collect, Icons.Default.CheckCircle)
    data object Settings : VendorTab(R.string.tab_settings, Icons.Default.Settings)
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
    val conflicts by db.syncMutationDao().observeConflicts(tenantId).collectAsState(initial = emptyList())

    val tabs = listOf(VendorTab.Route, VendorTab.Khata, VendorTab.Collect, VendorTab.Settings)
    var selectedTabIndex by remember { mutableIntStateOf(0) }
    val currentTab = tabs[selectedTabIndex]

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
                    // Sync Status Indicator & Manual trigger
                    IconButton(
                        onClick = { SyncWorker.enqueueExpedited(context) }
                    ) {
                        if (conflicts.isNotEmpty()) {
                            Icon(
                                imageVector = Icons.Default.Warning,
                                contentDescription = stringResource(R.string.sync_conflict_alert, conflicts.size),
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
                VendorTab.Route -> VendorRouteScreen(sessionData, conflictsCount = conflicts.size)
                VendorTab.Khata -> VendorKhataScreen()
                VendorTab.Collect -> VendorCollectScreen()
                VendorTab.Settings -> VendorSettingsScreen(
                    sessionData = sessionData,
                    onOpenRoleSwitcher = onOpenRoleSwitcher,
                    onLogout = onLogout
                )
            }
        }
    }
}

@Composable
fun VendorRouteScreen(
    sessionData: SessionData,
    conflictsCount: Int = 0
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

    val liveEntriesByDebtor = remember(liveEntries) { liveEntries.associateBy { it.debtorId } }
    val primaryMilkItem = remember(items) { items.firstOrNull { it.sku == "milk" } ?: items.firstOrNull() }

    val steppedQuantities = remember { mutableStateMapOf<String, Long>() }

    val totalDoors = debtors.size
    val recordedDoors = debtors.count { liveEntriesByDebtor.containsKey(it.id) }
    val pendingDoors = maxOf(0, totalDoors - recordedDoors)

    Column(
        modifier = Modifier.fillMaxSize()
    ) {
        if (conflictsCount > 0) {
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
                        text = stringResource(R.string.sync_conflict_alert, conflictsCount),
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
                        "%s: %d doors  •  Recorded: %d  •  Pending: %d",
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
            Text(
                text = todayIst,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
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
                    Button(
                        onClick = { SyncWorker.enqueueExpedited(context) }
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
                    val liveEntry = liveEntriesByDebtor[debtor.id]
                    val isRecorded = liveEntry != null

                    val targetItem = primaryMilkItem
                    val stepMilli = targetItem?.stepMilli ?: 500L
                    val maxQtyMilli = targetItem?.maxQtyMilli ?: 100000L
                    val unitCode = targetItem?.unitCode ?: "L"

                    val currentQty = steppedQuantities[debtor.id]
                        ?: liveEntry?.qtyMilli
                        ?: 1500L // 1.5 L default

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

                                if (isRecorded) {
                                    Surface(
                                        shape = MaterialTheme.shapes.small,
                                        color = MaterialTheme.colorScheme.primaryContainer
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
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
                                                text = stringResource(R.string.recorded_badge),
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer
                                            )
                                        }
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(10.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // Stepper Row
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    IconButton(
                                        onClick = {
                                            val newQty = maxOf(0L, currentQty - stepMilli)
                                            steppedQuantities[debtor.id] = newQty
                                        },
                                        modifier = Modifier.size(40.dp)
                                    ) {
                                        Text(
                                            text = "−",
                                            style = MaterialTheme.typography.headlineMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }

                                    Text(
                                        text = formatQuantity(currentQty, unitCode),
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )

                                    IconButton(
                                        onClick = {
                                            val newQty = minOf(maxQtyMilli, currentQty + stepMilli)
                                            steppedQuantities[debtor.id] = newQty
                                        },
                                        modifier = Modifier.size(40.dp)
                                    ) {
                                        Text(
                                            text = "+",
                                            style = MaterialTheme.typography.headlineMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }

                                Button(
                                    onClick = {
                                        targetItem?.let { item ->
                                            scope.launch {
                                                syncEngine.recordActualOptimistic(
                                                    tenantId = tenantId,
                                                    debtorId = debtor.id,
                                                    itemId = item.id,
                                                    serviceDate = todayIst,
                                                    qtyMilli = currentQty
                                                )
                                                SyncWorker.enqueueExpedited(context)
                                            }
                                        }
                                    },
                                    modifier = Modifier.height(48.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (isRecorded) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary
                                    )
                                ) {
                                    Text(
                                        text = if (isRecorded) stringResource(R.string.btn_record) + " ✓" else stringResource(R.string.btn_record),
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
}

private fun formatQuantity(qtyMilli: Long, unitCode: String): String {
    val qty = qtyMilli / 1000.0
    val formatted = String.format(Locale.US, if (qty % 1.0 == 0.0) "%.0f" else "%.1f", qty)
    return "$formatted $unitCode"
}

@Composable
fun VendorKhataScreen() {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = stringResource(R.string.tab_khata),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Total Khata Balance: ₹14,250.00",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.primary
        )
    }
}

@Composable
fun VendorCollectScreen() {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = stringResource(R.string.tab_collect),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "UPI Collection: ₹3,500.00  •  Cash: ₹1,200.00",
            style = MaterialTheme.typography.bodyLarge
        )
    }
}

@Composable
fun VendorSettingsScreen(
    sessionData: SessionData,
    onOpenRoleSwitcher: () -> Unit,
    onLogout: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize()
    ) {
        Text(
            text = stringResource(R.string.tab_settings),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )

        Spacer(modifier = Modifier.height(24.dp))

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Phone: +91 ${sessionData.phone ?: ""}",
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(4.dp))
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

        Spacer(modifier = Modifier.height(24.dp))

        if (sessionData.isDualRole) {
            OutlinedButton(
                onClick = onOpenRoleSwitcher,
                modifier = Modifier.fillMaxWidth().height(48.dp)
            ) {
                Text(stringResource(R.string.switch_role_title))
            }
            Spacer(modifier = Modifier.height(16.dp))
        }

        Button(
            onClick = onLogout,
            modifier = Modifier.fillMaxWidth().height(48.dp),
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
        ) {
            Text(stringResource(R.string.btn_logout))
        }
    }
}
