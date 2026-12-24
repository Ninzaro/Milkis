package `in`.saajhakhata.app

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.viewmodel.compose.viewModel
import `in`.saajhakhata.app.auth.AuthScreen
import `in`.saajhakhata.app.auth.AuthViewModel
import `in`.saajhakhata.app.auth.FirebaseAuthHelper
import `in`.saajhakhata.app.auth.ui.OtpVerifyScreen
import `in`.saajhakhata.app.auth.ui.PhoneInputScreen
import `in`.saajhakhata.app.data.local.SaajhaKhataDatabase
import `in`.saajhakhata.app.demo.DemoDataSeeder
import `in`.saajhakhata.app.household.HouseholdShell
import `in`.saajhakhata.app.network.ApiClient
import `in`.saajhakhata.app.notify.SaajhaKhataNotificationManager
import `in`.saajhakhata.app.role.RoleSwitcherBottomSheet
import `in`.saajhakhata.app.security.AppLockGate
import `in`.saajhakhata.app.security.DeviceLockGate
import `in`.saajhakhata.app.session.SessionData
import `in`.saajhakhata.app.session.SessionManager
import `in`.saajhakhata.app.vendor.VendorShell
import `in`.saajhakhata.core.design.theme.SaajhaKhataTheme
import kotlinx.coroutines.launch
import androidx.compose.ui.platform.LocalContext

// The fingerprint prompt needs a FragmentActivity
class MainActivity : FragmentActivity() {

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
                        AppLockGate(sessionManager) {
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

    val googleSignInLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        FirebaseAuthHelper.handleGoogleSignInResult(
            data = result.data,
            onSuccess = { idToken, _ ->
                authViewModel.verifyFirebaseToken(idToken)
            },
            onError = { error ->
                authViewModel.onAuthError(error)
            }
        )
    }

    if (!sessionData.isLoggedIn) {
        when (authUiState.currentScreen) {
            AuthScreen.PhoneInput -> {
                val context = LocalContext.current
                val activity = context as? Activity
                PhoneInputScreen(
                    uiState = authUiState,
                    onPhoneChanged = authViewModel::onPhoneChanged,
                    onRoleSelected = authViewModel::onRoleSelected,
                    onSubmit = {
                        if (activity != null) {
                            FirebaseAuthHelper.sendVerificationCode(
                                activity = activity,
                                e164Phone = authUiState.e164Phone,
                                onCodeSent = { _ ->
                                    authViewModel.onFirebaseCodeSent(60)
                                },
                                onVerificationCompleted = { idToken ->
                                    authViewModel.verifyFirebaseToken(idToken)
                                },
                                onVerificationFailed = { error ->
                                    authViewModel.onAuthError(error)
                                }
                            )
                        } else {
                            authViewModel.sendOtp()
                        }
                    },
                    onGoogleSignIn = {
                        if (activity != null) {
                            val client = FirebaseAuthHelper.getGoogleSignInClient(activity)
                            googleSignInLauncher.launch(client.signInIntent)
                        }
                    },
                    onDemoLogin = { asVendor ->
                        scope.launch {
                            val db = SaajhaKhataDatabase.getInstance(context)
                            DemoDataSeeder.seedAndLoginAsDemo(db, sessionManager, asVendor)
                        }
                    },
                    modifier = modifier
                )
            }
            AuthScreen.OtpVerify -> {
                val context = LocalContext.current
                val activity = context as? Activity
                OtpVerifyScreen(
                    uiState = authUiState,
                    onOtpChanged = authViewModel::onOtpChanged,
                    onSubmit = {
                        FirebaseAuthHelper.verifyCode(
                            code = authUiState.otp,
                            onSuccess = { idToken ->
                                authViewModel.verifyFirebaseToken(idToken)
                            },
                            onError = { error ->
                                authViewModel.onAuthError(error)
                            }
                        )
                    },
                    onResend = {
                        if (activity != null) {
                            FirebaseAuthHelper.sendVerificationCode(
                                activity = activity,
                                e164Phone = authUiState.e164Phone,
                                onCodeSent = { _ ->
                                    authViewModel.onFirebaseCodeSent(60)
                                },
                                onVerificationCompleted = { idToken ->
                                    authViewModel.verifyFirebaseToken(idToken)
                                },
                                onVerificationFailed = { error ->
                                    authViewModel.onAuthError(error)
                                }
                            )
                        } else {
                            authViewModel.resendOtp()
                        }
                    },
                    onBack = { authViewModel.backToPhoneInput() },
                    modifier = modifier
                )
            }
        }
    } else {
        val context = LocalContext.current
        NotificationSetup(tenantId = sessionData.activeTenantId)

        val isVendor = sessionData.activeRole == "OWNER" || sessionData.activeRole == "HELPER"

        if (isVendor) {
            VendorShell(
                sessionData = sessionData,
                onOpenRoleSwitcher = { showRoleSwitcher = true },
                onLogout = {
                    scope.launch {
                        SaajhaKhataNotificationManager.forgetDevice(context)
                        authViewModel.backToPhoneInput()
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
                        SaajhaKhataNotificationManager.forgetDevice(context)
                        authViewModel.backToPhoneInput()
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

/** Asks to show notifications (Android 13 and later) and tells the server where to send them. */
@Composable
private fun NotificationSetup(tenantId: String?) {
    val context = LocalContext.current
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    LaunchedEffect(tenantId) {
        if (tenantId.isNullOrBlank() || tenantId == DemoDataSeeder.DEMO_TENANT_ID) return@LaunchedEffect
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        SaajhaKhataNotificationManager.registerDevice(context)
    }
}
