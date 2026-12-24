package `in`.saajhakhata.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import `in`.saajhakhata.app.R
import `in`.saajhakhata.app.util.IstDate

/** A day picked from a calendar, never typed. Days are yyyy-MM-dd. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateField(label: String, day: String, earliest: String, latest: String, onPicked: (day: String) -> Unit) {
    var isOpen by remember { mutableStateOf(false) }

    Column {
        Text(text = label, style = MaterialTheme.typography.bodyLarge)
        OutlinedButton(onClick = { isOpen = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
            Text(text = IstDate.display(day), style = MaterialTheme.typography.titleLarge)
        }
    }

    if (isOpen) {
        val allowed = IstDate.toUtcMillis(earliest)..IstDate.toUtcMillis(latest)
        val state = rememberDatePickerState(
            initialSelectedDateMillis = IstDate.toUtcMillis(day),
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis in allowed
            }
        )
        DatePickerDialog(
            onDismissRequest = { isOpen = false },
            confirmButton = {
                TextButton(
                    enabled = state.selectedDateMillis != null,
                    onClick = {
                        state.selectedDateMillis?.let { onPicked(IstDate.fromUtcMillis(it)) }
                        isOpen = false
                    }
                ) { Text(stringResource(R.string.btn_ok)) }
            },
            dismissButton = {
                TextButton(onClick = { isOpen = false }) { Text(stringResource(R.string.btn_cancel)) }
            }
        ) {
            DatePicker(state = state, showModeToggle = false)
        }
    }
}
