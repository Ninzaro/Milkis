package `in`.saajhakhata.app.vendor.ui

import android.util.Log
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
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
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import `in`.saajhakhata.app.R
import `in`.saajhakhata.app.data.local.SaajhaKhataDatabase
import `in`.saajhakhata.app.data.local.entity.DebtorEntity
import `in`.saajhakhata.app.data.local.entity.ItemEntity
import `in`.saajhakhata.app.network.ApiClient
import `in`.saajhakhata.app.session.SessionData
import `in`.saajhakhata.app.session.SessionManager
import `in`.saajhakhata.app.sync.SyncEngine
import `in`.saajhakhata.app.sync.SyncWorker
import `in`.saajhakhata.app.util.MoneyMath
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

private fun formatUnitQty(qty: Double): String {
    return if (qty == qty.toLong().toDouble()) {
        String.format(Locale.US, "%.0f", qty)
    } else {
        String.format(Locale.US, "%.1f", qty)
    }
}

/**
 * Dedicated Vendor Order Entry Screen.
 * Allows fast search of customers, multi-product selection, numerical keypad
 * quantity inputs with +/- steppers, live order total calculation, stock decrement,
 * and customer deletion for customers who discontinued purchases.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun VendorOrderScreen(
    sessionData: SessionData,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val db = remember { SaajhaKhataDatabase.getInstance(context) }
    val syncEngine = remember { SyncEngine.getInstance(context) }
    val sessionManager = remember { SessionManager.getInstance(context) }
    val debtorApi = remember { ApiClient.createDebtorApiService(sessionManager) }
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val snackbarHostState = remember { SnackbarHostState() }

    val tenantId = sessionData.activeTenantId ?: ""
    val todayIst = remember {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        sdf.timeZone = TimeZone.getTimeZone("Asia/Kolkata")
        sdf.format(Date())
    }

    // Data sources
    val debtors by db.debtorDao().observeActiveDebtors(tenantId).collectAsState(initial = emptyList())
    val activeItems by db.itemDao().observeActiveItems(tenantId).collectAsState(initial = emptyList())

    // Screen State
    var searchQuery by remember { mutableStateOf("") }
    var selectedCustomer by remember { mutableStateOf<DebtorEntity?>(null) }
    var customerToDelete by remember { mutableStateOf<DebtorEntity?>(null) }

    // Multi-product selection
    var isProductDropdownExpanded by remember { mutableStateOf(false) }
    var selectedItemIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    val quantityInputs = remember { mutableStateMapOf<String, String>() }
    var isSubmitting by remember { mutableStateOf(false) }

    // Filter debtors based on search query
    val filteredDebtors = remember(debtors, searchQuery) {
        if (searchQuery.isBlank()) {
            debtors
        } else {
            val query = searchQuery.trim().lowercase(Locale.getDefault())
            debtors.filter { debtor ->
                debtor.name.lowercase(Locale.getDefault()).contains(query) ||
                        (debtor.phone?.contains(query) == true) ||
                        debtor.routeSeq.toString().contains(query)
            }
        }
    }

    // Calculate order total paise
    val orderTotalPaise = remember(selectedItemIds, quantityInputs.toMap()) {
        var total = 0L
        for (itemId in selectedItemIds) {
            val item = activeItems.firstOrNull { it.id == itemId } ?: continue
            val qtyText = quantityInputs[itemId] ?: ""
            val qtyDouble = qtyText.toDoubleOrNull() ?: 0.0
            if (qtyDouble > 0.0) {
                val qtyMilli = (qtyDouble * 1000).toLong()
                total += MoneyMath.amountPaise(qtyMilli, item.defaultRatePaise)
            }
        }
        total
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        modifier = modifier.fillMaxSize()
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Main content in scrollable column
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Customer Selection Section
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                    ),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = if (selectedCustomer != null) "Selected Customer" else "Select Customer",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )

                        if (selectedCustomer == null) {
                            // Search Box
                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                modifier = Modifier.fillMaxWidth(),
                                placeholder = {
                                    Text(
                                        stringResource(R.string.search_customer_hint),
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Default.Search,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                },
                                trailingIcon = {
                                    if (searchQuery.isNotEmpty()) {
                                        IconButton(onClick = { searchQuery = "" }) {
                                            Icon(
                                                imageVector = Icons.Default.Clear,
                                                contentDescription = "Clear search"
                                            )
                                        }
                                    }
                                },
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp)
                            )

                            // Customer List preview
                            if (filteredDebtors.isEmpty()) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 16.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = if (searchQuery.isEmpty()) "No customers available" else "No customers found for \"$searchQuery\"",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            } else {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(max = 240.dp)
                                        .verticalScroll(rememberScrollState()),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    filteredDebtors.forEach { debtor ->
                                        OutlinedCard(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable {
                                                    selectedCustomer = debtor
                                                    searchQuery = ""
                                                    focusManager.clearFocus()
                                                },
                                            shape = RoundedCornerShape(10.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    modifier = Modifier.weight(1f)
                                                ) {
                                                    Surface(
                                                        shape = RoundedCornerShape(6.dp),
                                                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                                                        modifier = Modifier.padding(end = 10.dp)
                                                    ) {
                                                        Text(
                                                            text = "#${debtor.routeSeq}",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            fontWeight = FontWeight.Bold,
                                                            color = MaterialTheme.colorScheme.primary,
                                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                        )
                                                    }
                                                    Column {
                                                        Text(
                                                            text = debtor.name,
                                                            style = MaterialTheme.typography.bodyMedium,
                                                            fontWeight = FontWeight.SemiBold
                                                        )
                                                        if (!debtor.phone.isNullOrBlank()) {
                                                            Text(
                                                                text = debtor.phone,
                                                                style = MaterialTheme.typography.bodySmall,
                                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                                            )
                                                        }
                                                    }
                                                }

                                                // Delete customer button with confirmation
                                                IconButton(
                                                    onClick = { customerToDelete = debtor },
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
                                        }
                                    }
                                }
                            }
                        } else {
                            // Selected customer card
                            val customer = selectedCustomer!!
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)
                                ),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.padding(end = 12.dp)
                                        ) {
                                            Text(
                                                text = "#${customer.routeSeq}",
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onPrimary,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                            )
                                        }
                                        Column {
                                            Text(
                                                text = customer.name,
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.Bold
                                            )
                                            if (!customer.phone.isNullOrBlank()) {
                                                Text(
                                                    text = customer.phone,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }

                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        // Delete customer button
                                        IconButton(
                                            onClick = { customerToDelete = customer },
                                            modifier = Modifier.size(36.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Delete,
                                                contentDescription = stringResource(R.string.dialog_delete_customer_title),
                                                tint = MaterialTheme.colorScheme.error,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }

                                        Spacer(modifier = Modifier.width(4.dp))

                                        OutlinedButton(
                                            onClick = {
                                                selectedCustomer = null
                                                selectedItemIds = emptySet()
                                                quantityInputs.clear()
                                            },
                                            shape = RoundedCornerShape(8.dp)
                                        ) {
                                            Text("Change", style = MaterialTheme.typography.labelMedium)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // If customer is selected, show Product Multi-Select and Quantity inputs
                if (selectedCustomer != null) {
                    // Multi-Select Product Dropdown
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surface
                        ),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.select_products_hint),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )

                            // Dropdown trigger button
                            OutlinedCard(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { isProductDropdownExpanded = !isProductDropdownExpanded },
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    val count = selectedItemIds.size
                                    Text(
                                        text = if (count == 0) "Tap to select products..." else "$count product${if (count > 1) "s" else ""} selected",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = if (count == 0) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                                        fontWeight = if (count == 0) FontWeight.Normal else FontWeight.SemiBold
                                    )
                                    Icon(
                                        imageVector = if (isProductDropdownExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            // Expanded Dropdown List of Products with Checkboxes
                            if (isProductDropdownExpanded) {
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = CardDefaults.cardColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                                    ),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(8.dp)
                                    ) {
                                        if (activeItems.isEmpty()) {
                                            Text(
                                                text = "No products found. Add products in Products tab.",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(8.dp)
                                            )
                                        } else {
                                            activeItems.forEach { item ->
                                                val isChecked = selectedItemIds.contains(item.id)
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clickable {
                                                            val newSet = selectedItemIds.toMutableSet()
                                                            if (isChecked) {
                                                                newSet.remove(item.id)
                                                            } else {
                                                                newSet.add(item.id)
                                                                if (!quantityInputs.containsKey(item.id) || quantityInputs[item.id].isNullOrBlank()) {
                                                                    val defaultQty = (item.stepMilli * 2) / 1000.0
                                                                    quantityInputs[item.id] = formatUnitQty(defaultQty)
                                                                }
                                                            }
                                                            selectedItemIds = newSet
                                                        }
                                                        .padding(horizontal = 8.dp, vertical = 6.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Checkbox(
                                                        checked = isChecked,
                                                        onCheckedChange = { checked ->
                                                            val newSet = selectedItemIds.toMutableSet()
                                                            if (checked) {
                                                                newSet.add(item.id)
                                                                if (!quantityInputs.containsKey(item.id) || quantityInputs[item.id].isNullOrBlank()) {
                                                                    val defaultQty = (item.stepMilli * 2) / 1000.0
                                                                    quantityInputs[item.id] = formatUnitQty(defaultQty)
                                                                }
                                                            } else {
                                                                newSet.remove(item.id)
                                                            }
                                                            selectedItemIds = newSet
                                                        }
                                                    )
                                                    Spacer(modifier = Modifier.width(4.dp))
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(
                                                            text = item.name,
                                                            style = MaterialTheme.typography.bodyMedium,
                                                            fontWeight = FontWeight.SemiBold
                                                        )
                                                        Text(
                                                            text = "₹${"%.2f".format(Locale.US, item.defaultRatePaise / 100.0)} / ${item.unitCode}",
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                    }
                                                    // Available Stock Badge
                                                    val stock = item.stockQtyMilli
                                                    if (stock != null) {
                                                        Surface(
                                                            shape = RoundedCornerShape(6.dp),
                                                            color = if (stock > 0L) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.errorContainer
                                                        ) {
                                                            Text(
                                                                text = "Stock: ${formatUnitQty(stock.toDouble() / 1000.0)} ${item.unitCode}",
                                                                style = MaterialTheme.typography.labelSmall,
                                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            // Selected products chips for fast visibility & removal
                            if (selectedItemIds.isNotEmpty()) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    selectedItemIds.forEach { itemId ->
                                        val item = activeItems.firstOrNull { it.id == itemId } ?: return@forEach
                                        FilterChip(
                                            selected = true,
                                            onClick = {
                                                val newSet = selectedItemIds.toMutableSet()
                                                newSet.remove(itemId)
                                                selectedItemIds = newSet
                                            },
                                            label = { Text(item.name, style = MaterialTheme.typography.labelSmall) },
                                            trailingIcon = {
                                                Icon(
                                                    imageVector = Icons.Default.Close,
                                                    contentDescription = "Remove product",
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Quantity Section for each selected product
                    if (selectedItemIds.isNotEmpty()) {
                        Text(
                            text = stringResource(R.string.order_items_heading),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                        )

                        selectedItemIds.forEach { itemId ->
                            val item = activeItems.firstOrNull { it.id == itemId } ?: return@forEach
                            val currentQtyText = quantityInputs[itemId] ?: "1.0"
                            val currentQty = currentQtyText.toDoubleOrNull() ?: 0.0
                            val stepUnits = item.stepMilli / 1000.0
                            val lineTotalPaise = MoneyMath.amountPaise((currentQty * 1000).toLong(), item.defaultRatePaise)

                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(16.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.surface
                                ),
                                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    // Item Title & Remove button
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column {
                                            Text(
                                                text = item.name,
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Text(
                                                text = "₹${"%.2f".format(Locale.US, item.defaultRatePaise / 100.0)} per ${item.unitCode}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }

                                        IconButton(
                                            onClick = {
                                                val newSet = selectedItemIds.toMutableSet()
                                                newSet.remove(itemId)
                                                selectedItemIds = newSet
                                            },
                                            modifier = Modifier.size(32.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Close,
                                                contentDescription = "Remove",
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }

                                    // Numerical input and Steppers
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        // Stepper Decrement
                                        OutlinedButton(
                                            onClick = {
                                                val nextVal = maxOf(0.0, currentQty - stepUnits)
                                                quantityInputs[itemId] = formatUnitQty(nextVal)
                                            },
                                            modifier = Modifier.size(48.dp),
                                            shape = RoundedCornerShape(12.dp),
                                            contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)
                                        ) {
                                            Text(
                                                text = "−",
                                                style = MaterialTheme.typography.titleLarge,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }

                                        // Numerical Keyboard Input Field
                                        OutlinedTextField(
                                            value = currentQtyText,
                                            onValueChange = { input ->
                                                if (input.isEmpty() || input.matches(Regex("^\\d*\\.?\\d*$"))) {
                                                    quantityInputs[itemId] = input
                                                }
                                            },
                                            modifier = Modifier
                                                .width(130.dp)
                                                .height(56.dp),
                                            singleLine = true,
                                            textStyle = MaterialTheme.typography.titleMedium.copy(
                                                fontWeight = FontWeight.Bold,
                                                textAlign = TextAlign.Center
                                            ),
                                            keyboardOptions = KeyboardOptions(
                                                keyboardType = KeyboardType.Decimal,
                                                imeAction = ImeAction.Next
                                            ),
                                            suffix = {
                                                Text(
                                                    text = item.unitCode,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                            },
                                            shape = RoundedCornerShape(12.dp)
                                        )

                                        // Stepper Increment
                                        OutlinedButton(
                                            onClick = {
                                                val nextVal = currentQty + stepUnits
                                                quantityInputs[itemId] = formatUnitQty(nextVal)
                                            },
                                            modifier = Modifier.size(48.dp),
                                            shape = RoundedCornerShape(12.dp),
                                            contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)
                                        ) {
                                            Text(
                                                text = "+",
                                                style = MaterialTheme.typography.titleLarge,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }

                                    // Line Item Total
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "Item Total:",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = "₹${"%.2f".format(Locale.US, lineTotalPaise / 100.0)}",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        // Helpful hint when customer selected but no products
                        OutlinedCard(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ShoppingCart,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(32.dp)
                                )
                                Text(
                                    text = "Select products above to add items to this customer's order",
                                    style = MaterialTheme.typography.bodyMedium,
                                    textAlign = TextAlign.Center,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    // Prompt when no customer is selected
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(R.string.order_no_customer_selected),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Fixed Bottom Persistent Bar: Order Total & Record Order Button
            if (selectedCustomer != null) {
                Surface(
                    tonalElevation = 6.dp,
                    shadowElevation = 8.dp,
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(
                                text = stringResource(R.string.order_total_label),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "₹${"%.2f".format(Locale.US, orderTotalPaise / 100.0)}",
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }

                        Button(
                            onClick = {
                                val customer = selectedCustomer ?: return@Button
                                if (selectedItemIds.isEmpty() || orderTotalPaise <= 0L) {
                                    scope.launch {
                                        snackbarHostState.showSnackbar("Please select products and enter a valid quantity")
                                    }
                                    return@Button
                                }

                                isSubmitting = true
                                scope.launch {
                                    try {
                                        for (itemId in selectedItemIds) {
                                            val item = activeItems.firstOrNull { it.id == itemId } ?: continue
                                            val qtyText = quantityInputs[itemId] ?: ""
                                            val qtyDouble = qtyText.toDoubleOrNull() ?: 0.0
                                            if (qtyDouble <= 0.0) continue

                                            val qtyMilli = (qtyDouble * 1000).toLong()

                                            // Check existing entry for today to calculate stock delta accurately
                                            val prevEntry = db.ledgerEntryDao().findLiveByDebtorItemAndDate(
                                                tenantId = tenantId,
                                                debtorId = customer.id,
                                                itemId = item.id,
                                                serviceDate = todayIst
                                            )
                                            val previousQty = prevEntry?.qtyMilli ?: 0L

                                            // Record optimistic actual
                                            syncEngine.recordActualOptimistic(
                                                tenantId = tenantId,
                                                debtorId = customer.id,
                                                itemId = item.id,
                                                serviceDate = todayIst,
                                                qtyMilli = qtyMilli
                                            )

                                            // Decrement stock in local DB
                                            val delta = qtyMilli - previousQty
                                            val freshItem = db.itemDao().findById(tenantId, item.id) ?: item
                                            val currentStock = freshItem.stockQtyMilli ?: 0L
                                            val newStock = maxOf(0L, currentStock - delta)
                                            db.itemDao().updateStock(tenantId, item.id, newStock)
                                        }

                                        // Trigger sync worker
                                        SyncWorker.enqueueExpedited(context)

                                        val successMsg = "Order recorded for ${customer.name} (₹${"%.2f".format(Locale.US, orderTotalPaise / 100.0)})"
                                        snackbarHostState.showSnackbar(successMsg)

                                        // Reset selection ready for next customer order
                                        selectedItemIds = emptySet()
                                        quantityInputs.clear()
                                        selectedCustomer = null
                                    } catch (e: Exception) {
                                        Log.e("VendorOrderScreen", "Error recording order", e)
                                        snackbarHostState.showSnackbar("Error recording order: ${e.message}")
                                    } finally {
                                        isSubmitting = false
                                    }
                                }
                            },
                            enabled = !isSubmitting && selectedItemIds.isNotEmpty() && orderTotalPaise > 0L,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.height(52.dp)
                        ) {
                            if (isSubmitting) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(24.dp),
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.CheckCircle,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = stringResource(R.string.btn_record_order),
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Safety Confirmation Dialog for Customer Deletion
    if (customerToDelete != null) {
        val target = customerToDelete!!
        AlertDialog(
            onDismissRequest = { customerToDelete = null },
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
                        customerToDelete = null
                        scope.launch {
                            try {
                                // 1. Restore stock for all unvoided entries for this customer
                                val liveEntries = db.ledgerEntryDao().getLiveByDebtor(tenantId, debtorId)
                                for (entry in liveEntries) {
                                    val item = db.itemDao().findById(tenantId, entry.itemId)
                                    if (item != null && item.stockQtyMilli != null) {
                                        val restoredStock = item.stockQtyMilli + entry.qtyMilli
                                        db.itemDao().updateStock(tenantId, item.id, restoredStock)
                                    }
                                }
                                // 2. Void all entries
                                db.ledgerEntryDao().voidAllForDebtor(tenantId, debtorId)
                                // 3. Delete customer locally and remotely
                                db.debtorDao().delete(tenantId, debtorId)
                                db.syncMutationDao().deleteForDebtor(tenantId, debtorId)
                                val res = debtorApi.deleteDebtor(debtorId)
                                if (res.isSuccessful) {
                                    Log.d("VendorOrderScreen", "Debtor deleted on remote backend: $debtorId")
                                }
                                SyncWorker.enqueueExpedited(context)
                                if (selectedCustomer?.id == debtorId) {
                                    selectedCustomer = null
                                    selectedItemIds = emptySet()
                                    quantityInputs.clear()
                                }
                                snackbarHostState.showSnackbar("Customer deleted successfully")
                            } catch (e: Exception) {
                                Log.e("VendorOrderScreen", "Error deleting debtor", e)
                                snackbarHostState.showSnackbar("Customer deleted locally")
                            }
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
                TextButton(onClick = { customerToDelete = null }) {
                    Text(text = stringResource(R.string.btn_cancel))
                }
            }
        )
    }
}
