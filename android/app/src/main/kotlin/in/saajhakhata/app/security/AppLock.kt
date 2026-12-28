package `in`.saajhakhata.app.security

import `in`.saajhakhata.core.design.theme.CoverTheme
import android.app.KeyguardManager
import android.content.Context
import android.os.SystemClock
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.withResumed
import `in`.saajhakhata.app.R
import `in`.saajhakhata.app.demo.DemoDataSeeder
import `in`.saajhakhata.app.session.SessionManager
import kotlinx.coroutines.launch

// Wet hands fail the sensor, so the phone's own PIN or pattern always works too
private const val UNLOCK_WITH = BIOMETRIC_WEAK or DEVICE_CREDENTIAL

/** Whether the vendor has unlocked the app. Kept for the life of the process, so a cold start asks again. */
class AppLock(private val clock: () -> Long) {

    var isOpen by mutableStateOf(false)
        private set

    private var leftAt: Long? = null

    fun open() {
        isOpen = true
        leftAt = null
    }

    fun onLeave() {
        leftAt = clock()
    }

    /** A call or a quick look at another app during the round must not lock the vendor out. */
    fun onReturn() {
        val left = leftAt ?: return
        leftAt = null
        if (clock() - left >= RELOCK_AFTER_MS) isOpen = false
    }

    companion object {
        const val RELOCK_AFTER_MS = 10 * 60 * 1000L
        val shared = AppLock(SystemClock::elapsedRealtime)
    }
}

fun isDeviceSecure(context: Context): Boolean =
    (context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager)?.isDeviceSecure == true

/**
 * Guards a vendor's ledger on a phone that is already logged in; it does not replace the login.
 * Asks for the fingerprint, or for the app's own PIN when the phone has no screen lock.
 * Households see only their own bill, so they are not asked.
 */
@Composable
fun AppLockGate(
    sessionManager: SessionManager,
    onForgotPin: () -> Unit,
    lock: AppLock = AppLock.shared,
    content: @Composable () -> Unit
) {
    val session by sessionManager.sessionFlow.collectAsState(initial = sessionManager.getSession())
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current
    var deviceSecure by remember { mutableStateOf(isDeviceSecure(context)) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) lock.onLeave()
            if (event == Lifecycle.Event.ON_START) {
                deviceSecure = isDeviceSecure(context)
                lock.onReturn()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Someone who logs in now has just proved who they are
    LaunchedEffect(session.isLoggedIn) {
        if (!session.isLoggedIn) lock.open()
    }

    val isVendor = session.isLoggedIn && (session.activeRole == "OWNER" || session.activeRole == "HELPER")
    val isDemo = session.activeTenantId == DemoDataSeeder.DEMO_TENANT_ID
    val canAsk = remember(deviceSecure) {
        BiometricManager.from(context).canAuthenticate(UNLOCK_WITH) == BiometricManager.BIOMETRIC_SUCCESS
    }

    when {
        !isVendor || isDemo -> content()
        !deviceSecure && !session.hasPin -> CoverTheme {
            PinSetupScreen(
                onChosen = { pin ->
                    scope.launch {
                        sessionManager.setPin(pin)
                        lock.open()
                    }
                }
            )
        }
        lock.isOpen -> content()
        !deviceSecure -> CoverTheme {
            PinEntryScreen(
                check = { sessionManager.checkPin(it) },
                onOpened = lock::open,
                footer = {
                    TextButton(onClick = onForgotPin, modifier = Modifier.padding(top = 16.dp)) {
                        Text(stringResource(R.string.btn_forgot_pin), style = MaterialTheme.typography.titleMedium)
                    }
                }
            )
        }
        session.fingerprintLock && canAsk -> CoverTheme { AppLockScreen(onOpened = lock::open) }
        else -> content()
    }
}

@Composable
private fun AppLockScreen(onOpened: () -> Unit) {
    val activity = LocalContext.current as FragmentActivity
    val title = stringResource(R.string.app_lock_title)
    val ask = { askForFingerprint(activity, title, onOpened) }

    LaunchedEffect(Unit) {
        activity.withResumed { ask() }
    }

    Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.Default.Lock,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.size(96.dp)
            )
            Spacer(modifier = Modifier.height(24.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(36.dp))
            Button(
                onClick = ask,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 72.dp)
            ) {
                Text(
                    text = stringResource(R.string.btn_open_app),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

private fun askForFingerprint(activity: FragmentActivity, title: String, onOpened: () -> Unit) {
    val callback = object : BiometricPrompt.AuthenticationCallback() {
        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onOpened()
    }
    BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), callback).authenticate(
        BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setAllowedAuthenticators(UNLOCK_WITH)
            .setConfirmationRequired(false)
            .build()
    )
}
