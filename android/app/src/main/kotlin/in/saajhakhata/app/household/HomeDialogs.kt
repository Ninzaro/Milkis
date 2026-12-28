package `in`.saajhakhata.app.household

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import `in`.saajhakhata.app.R
import `in`.saajhakhata.app.data.local.entity.ItemEntity
import `in`.saajhakhata.app.ui.DateField
import `in`.saajhakhata.app.ui.QuantityStepper
import `in`.saajhakhata.app.util.IstDate

/** What is wrong with [line]. The milkman reads the chosen reason. */
@Composable
internal fun QuestionDialog(line: String, onDismiss: () -> Unit, onSend: (reason: String) -> Unit) {
    val reasons = listOf(
        stringResource(R.string.dispute_reason_not_delivered),
        stringResource(R.string.dispute_reason_wrong_qty),
        stringResource(R.string.dispute_reason_quality),
        stringResource(R.string.dispute_reason_other)
    )
    var chosen by remember { mutableStateOf(0) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.dispute_dialog_title), style = MaterialTheme.typography.headlineSmall) },
        text = {
            Column {
                Text(text = line, style = MaterialTheme.typography.titleMedium)
                reasons.forEachIndexed { index, reason ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectable(selected = index == chosen, role = Role.RadioButton, onClick = { chosen = index })
                            .heightIn(min = 52.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        RadioButton(selected = index == chosen, onClick = null)
                        Text(text = reason, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
        confirmButton = { Button(onClick = { onSend(reasons[chosen]) }) { Text(stringResource(R.string.btn_submit_dispute)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.btn_cancel)) } }
    )
}

@Composable
internal fun HolidayDialog(today: String, onDismiss: () -> Unit, onSave: (from: String, to: String) -> Unit) {
    var from by remember { mutableStateOf(IstDate.plus(today, 1)) }
    var to by remember { mutableStateOf(from) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.skip_dialog_title), style = MaterialTheme.typography.headlineSmall) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                DateField(
                    label = stringResource(R.string.skip_from_date),
                    day = from,
                    earliest = today,
                    latest = IstDate.plus(today, 90),
                    onPicked = {
                        from = it
                        if (to < it) to = it
                    }
                )
                DateField(
                    label = stringResource(R.string.skip_to_date),
                    day = to,
                    earliest = from,
                    latest = IstDate.plus(today, 150),
                    onPicked = { to = it }
                )
            }
        },
        confirmButton = { Button(onClick = { onSave(from, to) }) { Text(stringResource(R.string.btn_save_skip)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.btn_cancel)) } }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun OrderDialog(
    today: String,
    items: List<ItemEntity>,
    onDismiss: () -> Unit,
    onSave: (item: ItemEntity, date: String, qtyMilli: Long) -> Unit
) {
    fun firstQuantity(item: ItemEntity?) = maxOf(item?.stepMilli ?: 1000L, if (item?.isMilk == true) 1000L else 0L)

    var item by remember { mutableStateOf(items.firstOrNull { it.isMilk } ?: items.firstOrNull()) }
    var date by remember { mutableStateOf(IstDate.plus(today, 1)) }
    var qtyMilli by remember { mutableLongStateOf(firstQuantity(item)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.intent_dialog_title), style = MaterialTheme.typography.headlineSmall) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                DateField(
                    label = stringResource(R.string.intent_date),
                    day = date,
                    earliest = today,
                    latest = IstDate.plus(today, 14), // as far ahead as the server accepts
                    onPicked = { date = it }
                )
                if (items.size > 1) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items.forEach { option ->
                            FilterChip(
                                selected = option.id == item?.id,
                                onClick = {
                                    item = option
                                    qtyMilli = firstQuantity(option)
                                },
                                label = { Text(option.label(), style = MaterialTheme.typography.bodyLarge) }
                            )
                        }
                    }
                }
                Text(text = stringResource(R.string.intent_qty), style = MaterialTheme.typography.bodyLarge)
                item?.let {
                    QuantityStepper(
                        qtyMilli = qtyMilli,
                        stepMilli = it.stepMilli,
                        unitCode = it.unitCode,
                        itemName = "",
                        onChange = { qty -> qtyMilli = qty },
                        numberStyle = MaterialTheme.typography.displayMedium
                    )
                }
            }
        },
        confirmButton = {
            Button(enabled = item != null, onClick = { item?.let { onSave(it, date, qtyMilli) } }) {
                Text(stringResource(R.string.btn_save_intent))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.btn_cancel)) } }
    )
}

@Composable
internal fun PayInfoDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.upi_info_title), style = MaterialTheme.typography.headlineSmall) },
        text = { Text(stringResource(R.string.upi_screenshot_warning), style = MaterialTheme.typography.bodyLarge) },
        confirmButton = { Button(onClick = onDismiss) { Text(stringResource(R.string.btn_ok)) } }
    )
}
