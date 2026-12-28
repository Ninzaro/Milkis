package `in`.saajhakhata.app.vendor.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import `in`.saajhakhata.app.R
import `in`.saajhakhata.app.data.local.entity.DebtorEntity
import `in`.saajhakhata.app.util.formatMoney

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RecordCashDialog(
    debtor: DebtorEntity,
    currentDuePaise: Long,
    onDismiss: () -> Unit,
    onSubmit: (amountPaise: Long, notes: String?) -> Unit
) {
    var amountInput by remember { mutableStateOf(if (currentDuePaise > 0) (currentDuePaise / 100).toString() else "") }
    var notesInput by remember { mutableStateOf("") }
    val invalidAmountMessage = stringResource(R.string.error_amount)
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
                        text = stringResource(R.string.khata_due, formatMoney(currentDuePaise)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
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
                FlowRow(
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
                        errorMessage = invalidAmountMessage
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
