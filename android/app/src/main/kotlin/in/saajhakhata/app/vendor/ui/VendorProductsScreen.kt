package `in`.saajhakhata.app.vendor.ui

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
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
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VendorProductsScreen(
    sessionData: SessionData,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val db = remember { SaajhaKhataDatabase.getInstance(context) }
    val scope = rememberCoroutineScope()
    val sessionManager = remember { SessionManager.getInstance(context) }
    val snackbarHostState = remember { SnackbarHostState() }
    val tenantId = sessionData.activeTenantId ?: ""

    val todayIst = remember {
        SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("Asia/Kolkata")
        }.format(Date())
    }

    val items by db.itemDao().observeActiveItems(tenantId).collectAsState(initial = emptyList())
    val todayEntries by db.ledgerEntryDao().observeLiveByDate(tenantId, todayIst).collectAsState(initial = emptyList())

    val soldMilliByItem = remember(todayEntries) {
        todayEntries.groupBy { it.itemId }
            .mapValues { (_, entries) -> entries.sumOf { it.qtyMilli } }
    }

    var showAddDialog by remember { mutableStateOf(false) }
    var selectedItemForStock by remember { mutableStateOf<ItemEntity?>(null) }
    var selectedItemForEdit by remember { mutableStateOf<ItemEntity?>(null) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        floatingActionButton = {
            if (sessionData.activeRole == "OWNER") {
                FloatingActionButton(
                    onClick = { showAddDialog = true },
                    containerColor = MaterialTheme.colorScheme.primary
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = stringResource(R.string.btn_add_product),
                        tint = MaterialTheme.colorScheme.onPrimary
                    )
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Header card
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "उत्पाद एवं स्टॉक (Products & Stock)",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = String.format(Locale.US, "%d active items  •  Live stock tracking", items.size),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }

                    if (sessionData.activeRole == "OWNER") {
                        Button(
                            onClick = { showAddDialog = true },
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(stringResource(R.string.btn_add_product), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            if (items.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Default.ShoppingCart,
                            contentDescription = null,
                            modifier = Modifier.size(48.dp),
                            tint = MaterialTheme.colorScheme.outline
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "कोई उत्पाद नहीं मिला। (No products added)",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        if (sessionData.activeRole == "OWNER") {
                            Button(onClick = { showAddDialog = true }) {
                                Text(stringResource(R.string.btn_add_product))
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(items, key = { it.id }) { item ->
                        val soldMilli = soldMilliByItem[item.id] ?: 0L

                        ProductItemCard(
                            item = item,
                            soldTodayMilli = soldMilli,
                            canManage = sessionData.activeRole == "OWNER",
                            onOpenStockDialog = { selectedItemForStock = item },
                            onOpenEditDialog = { selectedItemForEdit = item },
                            onQuickAddStock = { addMilli ->
                                scope.launch {
                                    val current = item.stockQtyMilli ?: 0L
                                    val newStock = current + addMilli
                                    db.itemDao().updateStock(tenantId, item.id, newStock)
                                }
                            }
                        )
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        AddProductDialog(
            tenantId = tenantId,
            onDismiss = { showAddDialog = false },
            onProductCreated = { newItem ->
                scope.launch {
                    try {
                        db.itemDao().upsert(newItem)
                        showAddDialog = false
                        snackbarHostState.showSnackbar("उत्पाद सफलतापूर्वक जोड़ा गया (Product added)")
                    } catch (e: Exception) {
                        snackbarHostState.showSnackbar(e.localizedMessage ?: "Failed to save product")
                    }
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
                    snackbarHostState.showSnackbar("स्टॉक अपडेट हो गया (Stock updated)")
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
                    try {
                        db.itemDao().updateDetails(tenantId, item.id, updatedName, newRatePaise)
                        try {
                            val api = ApiClient.createItemApiService(sessionManager)
                            api.updateItem(
                                id = item.id,
                                request = UpdateItemRequest(
                                    name = updatedName,
                                    step_milli = item.stepMilli,
                                    max_qty_milli = item.maxQtyMilli ?: 1_000_000_000L,
                                    default_rate_paise = newRatePaise
                                )
                            )
                        } catch (_: Exception) {
                            // Offline fallback
                        }
                        selectedItemForEdit = null
                        snackbarHostState.showSnackbar("उत्पाद विवरण अपडेट हो गया (Product updated)")
                    } catch (e: Exception) {
                        snackbarHostState.showSnackbar(e.localizedMessage ?: "Failed to update product")
                    }
                }
            }
        )
    }
}

@Composable
fun ProductItemCard(
    item: ItemEntity,
    soldTodayMilli: Long,
    canManage: Boolean,
    onOpenStockDialog: () -> Unit,
    onOpenEditDialog: () -> Unit,
    onQuickAddStock: (Long) -> Unit
) {
    val rateRupees = item.defaultRatePaise / 100.0
    val stockQty = (item.stockQtyMilli ?: 0L) / 1000.0
    val soldQty = soldTodayMilli / 1000.0
    val hasStock = (item.stockQtyMilli ?: 0L) > 0L

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            // Title and Top Actions Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = item.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Text(
                            text = item.unitCode,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                if (canManage) {
                    IconButton(
                        onClick = onOpenEditDialog,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Edit,
                            contentDescription = stringResource(R.string.btn_edit),
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Rate and Stock Info Grid
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Available Stock Box
                Surface(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(8.dp),
                    color = if (hasStock) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f) else MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.6f)
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text(
                            text = stringResource(R.string.current_stock_label),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = String.format(Locale.US, "%.1f %s", stockQty, item.unitCode),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (hasStock) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.error
                        )
                    }
                }

                // Sold Today Box
                Surface(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f)
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text(
                            text = stringResource(R.string.sold_today_label),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = String.format(Locale.US, "%.1f %s", soldQty, item.unitCode),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }

                // Rate Box
                Surface(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text(
                            text = "दर (Rate)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = String.format(Locale.US, "₹%.2f", rateRupees),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Action row: Set Stock button + Quick Add chips
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onOpenStockDialog,
                    modifier = Modifier.height(36.dp),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = stringResource(R.string.btn_update_stock),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold
                    )
                }

                // Quick Increment Chips
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    val stepMultiplier = if (item.unitCode == "PKT") 1000L else item.stepMilli
                    val increments = listOf(5L, 10L, 20L)
                    increments.forEach { inc ->
                        OutlinedButton(
                            onClick = { onQuickAddStock(inc * stepMultiplier) },
                            modifier = Modifier.height(36.dp),
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text("+$inc", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun UpdateStockDialog(
    item: ItemEntity,
    onDismiss: () -> Unit,
    onStockUpdated: (Long) -> Unit
) {
    val currentQty = (item.stockQtyMilli ?: 0L) / 1000.0
    var stockInput by remember { mutableStateOf(if (currentQty > 0) String.format(Locale.US, "%.1f", currentQty) else "50") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "${stringResource(R.string.update_stock_title)}: ${item.name}",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "दैनिक कुल उपलब्ध स्टॉक दर्ज करें (Enter total available stock for today in ${item.unitCode}):",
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

                Text("त्वरित सेटिंग्स (Quick presets):", style = MaterialTheme.typography.labelSmall)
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
                    val stockVal = stockInput.toDoubleOrNull() ?: 0.0
                    val milli = (stockVal * 1000).toLong()
                    onStockUpdated(maxOf(0L, milli))
                }
            ) {
                Text("सेव करें (Save Stock)", fontWeight = FontWeight.Bold)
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
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
                    label = { Text("दर / Rate (₹ / ${item.unitCode})") },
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
                    val rateVal = rateStr.toDoubleOrNull()

                    if (trimmedName.isBlank()) {
                        errorMsg = "उत्पाद का नाम आवश्यक है"
                        return@Button
                    }
                    if (rateVal == null || rateVal <= 0.0) {
                        errorMsg = "मान्य दर दर्ज करें"
                        return@Button
                    }

                    val ratePaise = (rateVal * 100).toLong()
                    onProductUpdated(trimmedName, ratePaise)
                }
            ) {
                Text("अपडेट करें (Update)", fontWeight = FontWeight.Bold)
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
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.product_name_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Text("इकाई (Unit):", style = MaterialTheme.typography.labelMedium)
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
                    label = { Text("दर / Rate (₹)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = stockStr,
                    onValueChange = { stockStr = it.filter { ch -> ch.isDigit() || ch == '.' } },
                    label = { Text("दैनिक स्टॉक / Stock Available") },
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
                    val rate = rateStr.toDoubleOrNull()
                    val stock = stockStr.toDoubleOrNull()

                    if (trimmedName.isBlank()) {
                        errorMsg = "उत्पाद का नाम आवश्यक है (Name is required)"
                        return@Button
                    }
                    if (rate == null || rate <= 0) {
                        errorMsg = "मान्य दर दर्ज करें (Valid rate required)"
                        return@Button
                    }

                    val ratePaise = (rate * 100).toLong()
                    val stockMilli = ((stock ?: 0.0) * 1000).toLong()
                    val sku = trimmedName.lowercase().replace(" ", "_").take(16) + "_" + System.currentTimeMillis().toString().takeLast(4)

                    scope.launch {
                        isSubmitting = true
                        try {
                            val itemService = ApiClient.createItemApiService(sessionManager)
                            val resp = itemService.createItem(
                                CreateItemRequest(
                                    sku = sku,
                                    name = trimmedName,
                                    unit_code = unitCode,
                                    step_milli = 1000L,
                                    default_rate_paise = ratePaise
                                )
                            )

                            val serverId = if (resp.isSuccessful && resp.body() != null) {
                                resp.body()!!.id
                            } else {
                                UUID.randomUUID().toString()
                            }

                            val entity = ItemEntity(
                                id = serverId,
                                tenantId = tenantId,
                                sku = sku,
                                name = trimmedName,
                                unitCode = unitCode,
                                stepMilli = 1000L,
                                defaultRatePaise = ratePaise,
                                stockQtyMilli = stockMilli,
                                isActive = true
                            )
                            onProductCreated(entity)
                        } catch (e: Exception) {
                            val entity = ItemEntity(
                                id = UUID.randomUUID().toString(),
                                tenantId = tenantId,
                                sku = sku,
                                name = trimmedName,
                                unitCode = unitCode,
                                stepMilli = 1000L,
                                defaultRatePaise = ratePaise,
                                stockQtyMilli = stockMilli,
                                isActive = true
                            )
                            onProductCreated(entity)
                        } finally {
                            isSubmitting = false
                        }
                    }
                },
                enabled = !isSubmitting
            ) {
                if (isSubmitting) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), color = MaterialTheme.colorScheme.onPrimary)
                } else {
                    Text("जोड़ें (Add Product)", fontWeight = FontWeight.Bold)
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
