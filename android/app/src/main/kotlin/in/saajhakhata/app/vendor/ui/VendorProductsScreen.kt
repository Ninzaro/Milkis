package `in`.saajhakhata.app.vendor.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import `in`.saajhakhata.app.R
import `in`.saajhakhata.app.data.local.SaajhaKhataDatabase
import `in`.saajhakhata.app.data.local.entity.ItemEntity
import `in`.saajhakhata.app.network.ApiClient
import `in`.saajhakhata.app.network.model.CreateItemRequest
import `in`.saajhakhata.app.network.model.UpdateItemRequest
import `in`.saajhakhata.app.session.SessionData
import `in`.saajhakhata.app.session.SessionManager
import `in`.saajhakhata.app.ui.BookCover
import `in`.saajhakhata.app.ui.MainButton
import `in`.saajhakhata.app.ui.QuietButton
import `in`.saajhakhata.app.ui.SecondButton
import `in`.saajhakhata.app.ui.SumLine
import `in`.saajhakhata.app.ui.rememberToday
import `in`.saajhakhata.app.ui.ruledBelow
import `in`.saajhakhata.app.ui.watch
import `in`.saajhakhata.app.util.formatMoney
import `in`.saajhakhata.app.util.formatQuantity
import `in`.saajhakhata.app.util.quantityToMilli
import `in`.saajhakhata.app.util.rupeesToPaise
import java.util.Locale
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VendorProductsScreen(
    sessionData: SessionData,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val db = remember { SaajhaKhataDatabase.getInstance(context) }
    val scope = rememberCoroutineScope()
    val sessionManager = remember { SessionManager.getInstance(context) }
    val snackbarHostState = remember { SnackbarHostState() }
    val tenantId = sessionData.activeTenantId ?: ""

    val today = rememberToday()

    val items by watch(tenantId, initial = emptyList()) { db.itemDao().observeActiveItems(tenantId) }
    val todayEntries by watch(tenantId, today, initial = emptyList()) { db.ledgerEntryDao().observeLiveByDate(tenantId, today) }

    val soldMilliByItem = remember(todayEntries) {
        todayEntries.groupBy { it.itemId }
            .mapValues { (_, entries) -> entries.sumOf { it.qtyMilli } }
    }

    val savedMessage = stringResource(R.string.product_saved)
    val needsInternetMessage = stringResource(R.string.product_needs_internet)
    var showAddDialog by remember { mutableStateOf(false) }
    var selectedItemForStock by remember { mutableStateOf<ItemEntity?>(null) }
    var selectedItemForEdit by remember { mutableStateOf<ItemEntity?>(null) }

    Scaffold(
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            BookCover(
                title = stringResource(R.string.products_title),
                subtitle = stringResource(R.string.products_count, items.size),
                onBack = onBack
            )
        },
        bottomBar = {
            if (sessionData.activeRole == "OWNER") {
                MainButton(
                    text = stringResource(R.string.btn_add_product),
                    onClick = { showAddDialog = true },
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)
                )
            }
        }
    ) { innerPadding ->
        LazyColumn(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            if (items.isEmpty()) {
                item {
                    Text(
                        text = stringResource(R.string.order_no_products),
                        style = MaterialTheme.typography.headlineMedium,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 28.dp)
                    )
                }
            }
            items(items, key = { it.id }) { item ->
                ProductBlock(
                    item = item,
                    soldTodayMilli = soldMilliByItem[item.id] ?: 0L,
                    canManage = sessionData.activeRole == "OWNER",
                    onSetStock = { selectedItemForStock = item },
                    onEdit = { selectedItemForEdit = item }
                )
            }
        }
    }

    if (showAddDialog) {
        AddProductDialog(
            tenantId = tenantId,
            onDismiss = { showAddDialog = false },
            onProductCreated = { newItem ->
                scope.launch {
                    db.itemDao().upsert(newItem)
                    showAddDialog = false
                    snackbarHostState.showSnackbar(savedMessage)
                }
            }
        )
    }

    selectedItemForStock?.let { item ->
        UpdateStockDialog(
            item = item,
            onDismiss = { selectedItemForStock = null },
            onStockUpdated = { newStockMilli ->
                scope.launch {
                    db.itemDao().updateStock(tenantId, item.id, newStockMilli)
                    selectedItemForStock = null
                    snackbarHostState.showSnackbar(savedMessage)
                }
            }
        )
    }

    selectedItemForEdit?.let { item ->
        EditProductDialog(
            item = item,
            tenantId = tenantId,
            onDismiss = { selectedItemForEdit = null },
            onProductUpdated = { updatedName, newRatePaise ->
                scope.launch {
                    // The server sets the price of every delivery, so a price only this phone knows would be wrong
                    val saved = runCatching {
                        ApiClient.createItemApiService(sessionManager).updateItem(
                            id = item.id,
                            request = UpdateItemRequest(
                                name = updatedName,
                                step_milli = item.stepMilli,
                                max_qty_milli = item.maxQtyMilli ?: 1_000_000_000L,
                                default_rate_paise = newRatePaise
                            )
                        ).isSuccessful
                    }.getOrDefault(false)
                    if (saved) db.itemDao().updateDetails(tenantId, item.id, updatedName, newRatePaise)
                    selectedItemForEdit = null
                    snackbarHostState.showSnackbar(if (saved) savedMessage else needsInternetMessage)
                }
            }
        )
    }
}

/** One product: what is left, what went out today, and its price. */
@Composable
private fun ProductBlock(item: ItemEntity, soldTodayMilli: Long, canManage: Boolean, onSetStock: () -> Unit, onEdit: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().ruledBelow().padding(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
            Text(text = item.label(), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
            Text(text = "${formatMoney(item.defaultRatePaise)} / ${item.unitCode}", style = MaterialTheme.typography.titleMedium)
        }
        SumLine(stringResource(R.string.current_stock_label), item.stockQtyMilli?.let { formatQuantity(it, item.unitCode) } ?: "–", strong = true)
        SumLine(stringResource(R.string.sold_today_label), formatQuantity(soldTodayMilli, item.unitCode))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            SecondButton(stringResource(R.string.btn_update_stock), onSetStock)
            if (canManage) QuietButton(stringResource(R.string.product_change_price), onEdit)
        }
    }
}

@Composable
fun UpdateStockDialog(
    item: ItemEntity,
    onDismiss: () -> Unit,
    onStockUpdated: (Long) -> Unit
) {
    var stockInput by remember { mutableStateOf(if ((item.stockQtyMilli ?: 0L) > 0) formatQuantity(item.stockQtyMilli ?: 0L, "") else "50") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "${stringResource(R.string.update_stock_title)}: ${item.label()}",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = stringResource(R.string.product_stock_today),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedTextField(
                    value = stockInput,
                    onValueChange = { stockInput = it.filter { ch -> ch.isDigit() || ch == '.' } },
                    label = { Text(stringResource(R.string.enter_stock_hint) + " (${item.unitCode})") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(20, 30, 50, 100).forEach { preset ->
                        FilterChip(
                            selected = stockInput == preset.toString(),
                            onClick = { stockInput = preset.toString() },
                            label = { Text("$preset ${item.unitCode}") }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onStockUpdated(quantityToMilli(stockInput) ?: 0L)
                }
            ) {
                Text(stringResource(R.string.btn_save), fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.btn_cancel))
            }
        }
    )
}

@Composable
fun EditProductDialog(
    item: ItemEntity,
    tenantId: String,
    onDismiss: () -> Unit,
    onProductUpdated: (String, Long) -> Unit
) {
    var name by remember { mutableStateOf(item.name) }
    var rateStr by remember { mutableStateOf(String.format(Locale.US, "%.2f", item.defaultRatePaise / 100.0)) }
    val nameMissing = stringResource(R.string.product_name_missing)
    val rateMissing = stringResource(R.string.product_rate_missing)
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.edit_product_title),
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.product_name_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = rateStr,
                    onValueChange = { rateStr = it.filter { ch -> ch.isDigit() || ch == '.' } },
                    label = { Text(stringResource(R.string.product_rate_hint) + " / " + item.unitCode) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                if (errorMsg != null) {
                    Text(
                        text = errorMsg!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val trimmedName = name.trim()
                    val ratePaise = rupeesToPaise(rateStr) ?: 0L

                    if (trimmedName.isBlank()) {
                        errorMsg = nameMissing
                        return@Button
                    }
                    if (ratePaise <= 0) {
                        errorMsg = rateMissing
                        return@Button
                    }

                    onProductUpdated(trimmedName, ratePaise)
                }
            ) {
                Text(stringResource(R.string.btn_save), fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.btn_cancel))
            }
        }
    )
}

@Composable
fun AddProductDialog(
    tenantId: String,
    onDismiss: () -> Unit,
    onProductCreated: (ItemEntity) -> Unit
) {
    val context = LocalContext.current
    val sessionManager = remember { SessionManager.getInstance(context) }
    val scope = rememberCoroutineScope()

    var name by remember { mutableStateOf("") }
    var unitCode by remember { mutableStateOf("L") }
    var rateStr by remember { mutableStateOf("") }
    var stockStr by remember { mutableStateOf("50") }
    var isSubmitting by remember { mutableStateOf(false) }
    val nameMissing = stringResource(R.string.product_name_missing)
    val rateMissing = stringResource(R.string.product_rate_missing)
    val needsInternet = stringResource(R.string.product_needs_internet)
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val units = listOf("L", "KG", "PKT")

    AlertDialog(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        title = {
            Text(
                text = stringResource(R.string.dialog_add_product),
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.product_name_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Text(stringResource(R.string.product_unit), style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    units.forEach { u ->
                        FilterChip(
                            selected = unitCode == u,
                            onClick = { unitCode = u },
                            label = { Text(u) }
                        )
                    }
                }

                OutlinedTextField(
                    value = rateStr,
                    onValueChange = { rateStr = it.filter { ch -> ch.isDigit() || ch == '.' } },
                    label = { Text(stringResource(R.string.product_rate_hint)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = stockStr,
                    onValueChange = { stockStr = it.filter { ch -> ch.isDigit() || ch == '.' } },
                    label = { Text(stringResource(R.string.product_stock_label)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                if (errorMsg != null) {
                    Text(
                        text = errorMsg!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val trimmedName = name.trim()
                    val ratePaise = rupeesToPaise(rateStr) ?: 0L

                    if (trimmedName.isBlank()) {
                        errorMsg = nameMissing
                        return@Button
                    }
                    if (ratePaise <= 0) {
                        errorMsg = rateMissing
                        return@Button
                    }

                    val stockMilli = quantityToMilli(stockStr) ?: 0L
                    val stepMilli = if (unitCode == "PKT") 1000L else 500L // half litres and half kilos, whole packets
                    val sku = trimmedName.lowercase().replace(" ", "_").take(16) + "_" + System.currentTimeMillis().toString().takeLast(4)

                    scope.launch {
                        isSubmitting = true
                        // Only the server's id works: deliveries of a product it does not know are refused
                        val created = runCatching {
                            ApiClient.createItemApiService(sessionManager).createItem(
                                CreateItemRequest(
                                    sku = sku,
                                    name = trimmedName,
                                    unit_code = unitCode,
                                    step_milli = stepMilli,
                                    default_rate_paise = ratePaise
                                )
                            ).body()
                        }.getOrNull()
                        isSubmitting = false
                        if (created == null) {
                            errorMsg = needsInternet
                            return@launch
                        }
                        onProductCreated(
                            ItemEntity(
                                id = created.id,
                                tenantId = tenantId,
                                sku = sku,
                                name = trimmedName,
                                unitCode = unitCode,
                                stepMilli = stepMilli,
                                defaultRatePaise = ratePaise,
                                stockQtyMilli = stockMilli,
                                isActive = true
                            )
                        )
                    }
                },
                enabled = !isSubmitting
            ) {
                if (isSubmitting) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), color = MaterialTheme.colorScheme.onPrimary)
                } else {
                    Text(stringResource(R.string.btn_save), fontWeight = FontWeight.Bold)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isSubmitting) {
                Text(stringResource(R.string.btn_cancel))
            }
        }
    )
}
