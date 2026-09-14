package `in`.saajhakhata.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import `in`.saajhakhata.app.auth.AuthScreen
import `in`.saajhakhata.app.auth.AuthViewModel
import `in`.saajhakhata.app.auth.ui.OtpVerifyScreen
import `in`.saajhakhata.app.auth.ui.PhoneInputScreen
import `in`.saajhakhata.app.household.HouseholdShell
import `in`.saajhakhata.app.network.ApiClient
import `in`.saajhakhata.app.role.RoleSwitcherBottomSheet
import `in`.saajhakhata.app.security.DeviceLockGate
import `in`.saajhakhata.app.session.SessionData
import `in`.saajhakhata.app.session.SessionManager
import `in`.saajhakhata.app.vendor.VendorShell
import `in`.saajhakhata.core.design.theme.SaajhaKhataTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val sessionManager = SessionManager.getInstance(applicationContext)
        val authApiService = ApiClient.createAuthApiService(sessionManager)

        // Schedule periodic 15-minute sync (§11)
        `in`.saajhakhata.app.sync.SyncWorker.enqueuePeriodic(applicationContext)

        setContent {
            SaajhaKhataTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    DeviceLockGate {
                        SaajhaKhataApp(
                            sessionManager = sessionManager,
                            authViewModel = viewModel {
                                AuthViewModel(authApiService, sessionManager)
                            }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SaajhaKhataApp(
    sessionManager: SessionManager,
    authViewModel: AuthViewModel,
    modifier: Modifier = Modifier
) {
    val sessionData by sessionManager.sessionFlow.collectAsState(initial = sessionManager.getSession())
    val authUiState by authViewModel.uiState.collectAsState()
    val scope = rememberCoroutineScope()
    var showRoleSwitcher by remember { mutableStateOf(false) }

    if (!sessionData.isLoggedIn) {
        when (authUiState.currentScreen) {
            AuthScreen.PhoneInput -> {
                PhoneInputScreen(
                    uiState = authUiState,
                    onPhoneChanged = authViewModel::onPhoneChanged,
                    onSubmit = { authViewModel.sendOtp() },
                    modifier = modifier
                )
            }
            AuthScreen.OtpVerify -> {
                OtpVerifyScreen(
                    uiState = authUiState,
                    onOtpChanged = authViewModel::onOtpChanged,
                    onSubmit = { authViewModel.verifyOtp() },
                    onResend = { authViewModel.resendOtp() },
                    onBack = { authViewModel.backToPhoneInput() },
                    modifier = modifier
                )
            }
        }
    } else {
        val isVendor = sessionData.activeRole == "OWNER" || sessionData.activeRole == "HELPER"

        if (isVendor) {
            VendorShell(
                sessionData = sessionData,
                onOpenRoleSwitcher = { showRoleSwitcher = true },
                onLogout = {
                    scope.launch {
                        sessionManager.clearSession()
                    }
                },
                modifier = modifier
            )
        } else {
            HouseholdShell(
                sessionData = sessionData,
                onOpenRoleSwitcher = { showRoleSwitcher = true },
                onLogout = {
                    scope.launch {
                        sessionManager.clearSession()
                    }
                },
                modifier = modifier
            )
        }

        if (showRoleSwitcher) {
            RoleSwitcherBottomSheet(
                sessionData = sessionData,
                onSelectRole = { claim ->
                    scope.launch {
                        sessionManager.setActiveRoleAndTenant(
                            role = claim.role,
                            tenantId = claim.tenant_id,
                            debtorId = claim.debtor_id
                        )
                    }
                },
                onDismiss = { showRoleSwitcher = false }
            )
        }
    }
}
