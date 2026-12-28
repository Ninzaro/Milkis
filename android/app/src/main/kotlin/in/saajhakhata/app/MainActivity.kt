package `in`.saajhakhata.app

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.viewmodel.compose.viewModel
import `in`.saajhakhata.app.auth.AuthViewModel
import `in`.saajhakhata.app.auth.GoogleLogin
import `in`.saajhakhata.app.auth.ui.DairyNameScreen
import `in`.saajhakhata.app.auth.ui.LoginScreen
import `in`.saajhakhata.app.data.local.SaajhaKhataDatabase
import `in`.saajhakhata.app.demo.DemoDataSeeder
import `in`.saajhakhata.app.household.HouseholdShell
import `in`.saajhakhata.app.link.LoginLink
import `in`.saajhakhata.app.network.ApiClient
import `in`.saajhakhata.app.notify.SaajhaKhataNotificationManager
import `in`.saajhakhata.app.role.RoleSwitcherBottomSheet
import `in`.saajhakhata.app.security.AppLockGate
import `in`.saajhakhata.app.session.SessionManager
import `in`.saajhakhata.app.sync.SyncWorker
import `in`.saajhakhata.app.ui.AppLanguage
import `in`.saajhakhata.app.ui.SystemBars
import `in`.saajhakhata.app.ui.rememberNight
import `in`.saajhakhata.app.vendor.VendorShell
import `in`.saajhakhata.core.design.theme.CoverTheme
import `in`.saajhakhata.core.design.theme.SaajhaKhataTheme
import kotlinx.coroutines.launch

// The fingerprint prompt needs a FragmentActivity
class MainActivity : FragmentActivity() {

    /** The code of a login link that was just opened, until it is handled. */
    private var openedLink by mutableStateOf<String?>(null)

    override fun attachBaseContext(newBase: Context) = super.attachBaseContext(AppLanguage.wrap(newBase))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Not after a rotation, which delivers the same link again
        if (savedInstanceState == null) takeLink(intent)

        val sessionManager = SessionManager.getInstance(applicationContext)
        val authApiService = ApiClient.createAuthApiService(sessionManager)

        // Schedule periodic 15-minute sync (§11)
        SyncWorker.enqueuePeriodic(applicationContext)

        setContent {
            val night = rememberNight()
            SystemBars(this, night)
            SaajhaKhataTheme(night) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    var confirmLogout by remember { mutableStateOf(false) }
                    val authViewModel = viewModel { AuthViewModel(authApiService, sessionManager) }

                    AppLockGate(sessionManager, onForgotPin = { confirmLogout = true }) {
                        SaajhaKhataApp(
                            sessionManager = sessionManager,
                            authViewModel = authViewModel,
                            openedLink = openedLink,
                            onLinkTaken = { openedLink = null },
                            onLogout = { confirmLogout = true }
                        )
                    }
                    if (confirmLogout) {
                        LogoutDialog(sessionManager, authViewModel, onClose = { confirmLogout = false })
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        takeLink(intent)
    }

    private fun takeLink(intent: Intent) {
        // Reopening from the recent apps list delivers an old link again
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        LoginLink.codeFrom(intent.dataString)?.let { openedLink = it }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SaajhaKhataApp(
    sessionManager: SessionManager,
    authViewModel: AuthViewModel,
    openedLink: String?,
    onLinkTaken: () -> Unit,
    onLogout: () -> Unit,
    modifier: Modifier = Modifier
) {
    val sessionData by sessionManager.sessionFlow.collectAsState(initial = sessionManager.getSession())
    val authUiState by authViewModel.uiState.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showRoleSwitcher by remember { mutableStateOf(false) }

    LaunchedEffect(openedLink) {
        openedLink?.let {
            authViewModel.onLinkOpened(it)
            onLinkTaken()
        }
    }

    val googleSignInLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        GoogleLogin.handleResult(
            data = result.data,
            onSuccess = authViewModel::onGoogleSignIn,
            onCancelled = {},
            onError = authViewModel::onGoogleFailed
        )
    }

    if (!sessionData.isLoggedIn) {
        val isDebugBuild = context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
        CoverTheme {
            LoginScreen(
                uiState = authUiState,
                onGoogle = { googleSignInLauncher.launch(GoogleLogin.client(context).signInIntent) },
                onScanQr = {
                    LoginLink.scan(
                        context = context,
                        onCode = authViewModel::onLinkOpened,
                        onNotOurs = { authViewModel.showError(R.string.error_not_our_qr) },
                        onError = { authViewModel.showError(R.string.error_try_again) }
                    )
                },
                onDemo = if (!isDebugBuild) null else { asVendor ->
                    scope.launch {
                        DemoDataSeeder.seedAndLoginAsDemo(SaajhaKhataDatabase.getInstance(context), sessionManager, asVendor)
                    }
                },
                modifier = modifier
            )
        }
        return
    }

    if (sessionData.activeTenantId == null) {
        CoverTheme {
            DairyNameScreen(
                uiState = authUiState,
                onContinue = authViewModel::createDairy,
                onNotVendor = onLogout,
                modifier = modifier
            )
        }
        return
    }

    PhoneSetup(tenantId = sessionData.activeTenantId)

    val isVendor = sessionData.activeRole == "OWNER" || sessionData.activeRole == "HELPER"
    if (isVendor) {
        VendorShell(
            sessionData = sessionData,
            onOpenRoleSwitcher = { showRoleSwitcher = true },
            onLogout = onLogout,
            modifier = modifier
        )
    } else {
        HouseholdShell(
            sessionData = sessionData,
            onOpenRoleSwitcher = { showRoleSwitcher = true },
            onLogout = onLogout,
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

    authUiState.linkToConfirm?.let {
        AlertDialog(
            onDismissRequest = authViewModel::dismissLink,
            text = { Text(stringResource(R.string.link_add_to_phone), style = MaterialTheme.typography.titleMedium) },
            confirmButton = {
                Button(onClick = authViewModel::confirmLink) { Text(stringResource(R.string.btn_add_account)) }
            },
            dismissButton = {
                TextButton(onClick = authViewModel::dismissLink) { Text(stringResource(R.string.btn_cancel)) }
            }
        )
    }
    authUiState.error?.let { error ->
        AlertDialog(
            onDismissRequest = authViewModel::dismissError,
            text = { Text(stringResource(error), style = MaterialTheme.typography.titleMedium) },
            confirmButton = {
                Button(onClick = authViewModel::dismissError) { Text(stringResource(R.string.btn_ok)) }
            }
        )
    }
}

/** Says how to get back in first, because a home or helper cannot log in again without a new link. */
@Composable
private fun LogoutDialog(sessionManager: SessionManager, authViewModel: AuthViewModel, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val needsLink = remember { sessionManager.getActiveRole() in setOf("HELPER", "HOUSEHOLD") }

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.logout_title), fontWeight = FontWeight.Bold) },
        text = {
            Text(
                text = stringResource(if (needsLink) R.string.logout_needs_link else R.string.logout_needs_google),
                style = MaterialTheme.typography.bodyLarge
            )
        },
        confirmButton = {
            Button(
                onClick = {
                    scope.launch {
                        SaajhaKhataNotificationManager.forgetDevice(context)
                        GoogleLogin.client(context).signOut()
                        sessionManager.clearSession()
                        authViewModel.reset()
                        onClose()
                    }
                }
            ) {
                Text(stringResource(R.string.btn_logout))
            }
        },
        dismissButton = {
            TextButton(onClick = onClose) { Text(stringResource(R.string.btn_cancel)) }
        }
    )
}

/** After login: fetches the dairy's records, asks to show notifications and tells the server where to send them. */
@Composable
private fun PhoneSetup(tenantId: String?) {
    val context = LocalContext.current
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    LaunchedEffect(tenantId) {
        if (tenantId.isNullOrBlank() || tenantId == DemoDataSeeder.DEMO_TENANT_ID) return@LaunchedEffect
        SyncWorker.enqueueExpedited(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        SaajhaKhataNotificationManager.registerDevice(context)
    }
}
