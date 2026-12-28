package `in`.saajhakhata.app.auth.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import `in`.saajhakhata.app.R
import `in`.saajhakhata.app.auth.AuthUiState
import `in`.saajhakhata.app.ui.LanguageButton

/** Nothing to type. [onDemo] is null outside debug builds. */
@Composable
fun LoginScreen(
    uiState: AuthUiState,
    onGoogle: () -> Unit,
    onScanQr: () -> Unit,
    onDemo: ((asVendor: Boolean) -> Unit)?,
    modifier: Modifier = Modifier
) {
    LoginColumn(uiState, modifier) {
        Text(
            text = stringResource(R.string.app_name),
            style = MaterialTheme.typography.headlineLarge.copy(fontSize = 44.sp, lineHeight = 54.sp),
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )
        Spacer(modifier = Modifier.height(40.dp))

        Text(
            text = stringResource(R.string.login_vendor_title),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(12.dp))
        Button(
            onClick = onGoogle,
            enabled = !uiState.isLoading,
            modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp)
        ) {
            Text(
                text = stringResource(R.string.btn_google_login),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 36.dp))

        Text(
            text = stringResource(R.string.login_customer_title),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.login_customer_help),
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(12.dp))
        OutlinedButton(
            onClick = onScanQr,
            enabled = !uiState.isLoading,
            modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp)
        ) {
            Text(
                text = stringResource(R.string.btn_scan_qr),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        }

        Spacer(modifier = Modifier.height(16.dp))
        LanguageButton()

        if (onDemo != null) {
            Spacer(modifier = Modifier.height(24.dp))
            Row {
                TextButton(onClick = { onDemo(true) }) { Text("Demo: vendor") }
                TextButton(onClick = { onDemo(false) }) { Text("Demo: customer") }
            }
        }
    }
}

/** Asked once, right after an owner's first login. The Google name is filled in, so one tap is enough. */
@Composable
fun DairyNameScreen(
    uiState: AuthUiState,
    onContinue: (name: String) -> Unit,
    onNotVendor: () -> Unit,
    modifier: Modifier = Modifier
) {
    val suggested = if (uiState.ownerName.isBlank()) {
        stringResource(R.string.dairy_name_default)
    } else {
        stringResource(R.string.dairy_name_suggestion, uiState.ownerName)
    }
    var name by rememberSaveable { mutableStateOf(suggested) }

    LoginColumn(uiState, modifier) {
        Text(
            text = stringResource(R.string.dairy_name_title),
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(24.dp))
        OutlinedTextField(
            value = name,
            onValueChange = { name = it.take(60) },
            singleLine = true,
            textStyle = MaterialTheme.typography.titleLarge,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(modifier = Modifier.height(24.dp))
        Button(
            onClick = { onContinue(name) },
            enabled = name.isNotBlank() && !uiState.isLoading,
            modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp)
        ) {
            Text(
                text = stringResource(R.string.btn_continue),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(modifier = Modifier.height(16.dp))
        TextButton(onClick = onNotVendor, enabled = !uiState.isLoading) {
            Text(stringResource(R.string.btn_not_vendor), style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
private fun LoginColumn(uiState: AuthUiState, modifier: Modifier, content: @Composable () -> Unit) {
    Scaffold(modifier = modifier.fillMaxSize()) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            content()
            if (uiState.isLoading) {
                Spacer(modifier = Modifier.height(24.dp))
                CircularProgressIndicator()
            }
            uiState.error?.let {
                Spacer(modifier = Modifier.height(24.dp))
                Text(
                    text = stringResource(it),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}
