package `in`.saajhakhata.app.vendor.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import `in`.saajhakhata.app.link.ShareLoginDialog
import `in`.saajhakhata.app.network.ApiClient
import `in`.saajhakhata.app.network.model.HelperDto
import `in`.saajhakhata.app.network.model.InviteHelperRequest
import `in`.saajhakhata.app.network.model.LinkTargetRequest
import `in`.saajhakhata.app.network.model.UpdateTenantSettingsRequest
import `in`.saajhakhata.app.security.isDeviceSecure
import `in`.saajhakhata.app.session.SessionData
import `in`.saajhakhata.app.session.SessionManager
import `in`.saajhakhata.app.ui.BookCover
import `in`.saajhakhata.app.ui.SecondButton
import kotlinx.coroutines.launch

@Composable
fun VendorSettingsScreen(
    sessionData: SessionData,
    onBack: () -> Unit,
    onLogout: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sessionManager = remember { SessionManager.getInstance(context) }
    val helperApi = remember { ApiClient.createHelperApiService(sessionManager) }
    val session by sessionManager.sessionFlow.collectAsState(initial = sessionManager.getSession())

    var helpers by remember { mutableStateOf<List<HelperDto>>(emptyList()) }
    var helperCanCash by remember { mutableStateOf(false) }
    val tryAgainMessage = stringResource(R.string.error_try_again)
    val invalidPhoneMessage = stringResource(R.string.refused_invalid_phone)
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

    Column(modifier = Modifier.fillMaxSize()) {
        BookCover(title = stringResource(R.string.tab_settings), onBack = onBack)
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(20.dp)
        ) {
            // Staff & Assistants section (Owner only)
            if (isOwner) {
                    Column {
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
                                contentPadding = PaddingValues(horizontal = 18.dp)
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
                                            contentPadding = PaddingValues(horizontal = 12.dp),
                                            modifier = Modifier.heightIn(min = 48.dp)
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

                Spacer(modifier = Modifier.height(20.dp))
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

            SecondButton(stringResource(R.string.btn_logout), onLogout, Modifier.fillMaxWidth())

            Spacer(modifier = Modifier.height(24.dp))
        }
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
                            inviteError = invalidPhoneMessage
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
                                    inviteError = tryAgainMessage
                                }
                            } catch (e: Exception) {
                                inviteError = tryAgainMessage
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
