package `in`.saajhakhata.app.vendor.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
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
import `in`.saajhakhata.app.ui.SecondButton

@Composable
fun AddCustomerDialog(
    usedPhones: Set<String>,
    onDismiss: () -> Unit,
    onFromContacts: (() -> Unit)?,
    onSubmit: (name: String, phone: String, address: String?) -> Unit
) {
    var nameInput by remember { mutableStateOf("") }
    var phoneInput by remember { mutableStateOf("") }
    var addressInput by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var isSubmitting by remember { mutableStateOf(false) }
    val phoneExistsMessage = stringResource(R.string.refused_phone_exists)
    val nameMissingMessage = stringResource(R.string.error_name_missing)
    val invalidPhoneMessage = stringResource(R.string.refused_invalid_phone)

    AlertDialog(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        title = {
            Text(
                text = stringResource(R.string.dialog_add_customer_title),
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (onFromContacts != null) {
                    SecondButton(stringResource(R.string.btn_import_from_contacts), onFromContacts, Modifier.fillMaxWidth())
                }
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
                        errorMessage = nameMissingMessage
                        return@Button
                    }
                    if (phoneInput.length != 10) {
                        errorMessage = invalidPhoneMessage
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
