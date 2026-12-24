package `in`.saajhakhata.app.security

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import `in`.saajhakhata.app.R
import kotlinx.coroutines.launch

/** Asks for a new PIN twice, so a slip of the finger does not lock the vendor out. */
@Composable
fun PinSetupScreen(onChosen: (pin: String) -> Unit) {
    var first by remember { mutableStateOf<String?>(null) }
    var mismatch by remember { mutableStateOf(false) }

    PinPad(
        title = stringResource(if (first == null) R.string.pin_choose else R.string.pin_repeat),
        message = if (mismatch) stringResource(R.string.pin_mismatch) else null,
        onEntered = { pin ->
            when (first) {
                null -> {
                    first = pin
                    mismatch = false
                }
                pin -> onChosen(pin)
                else -> {
                    first = null
                    mismatch = true
                }
            }
        }
    )
}

@Composable
fun PinEntryScreen(
    check: suspend (pin: String) -> PinCheck,
    onOpened: () -> Unit,
    footer: @Composable () -> Unit
) {
    val scope = rememberCoroutineScope()
    var result by remember { mutableStateOf<PinCheck?>(null) }
    var isChecking by remember { mutableStateOf(false) }

    PinPad(
        title = stringResource(R.string.pin_enter),
        message = when (val r = result) {
            is PinCheck.Wrong -> stringResource(R.string.pin_wrong)
            is PinCheck.Wait -> stringResource(R.string.pin_wait, r.seconds)
            else -> null
        },
        enabled = !isChecking,
        onEntered = { pin ->
            isChecking = true
            scope.launch {
                result = check(pin)
                isChecking = false
                if (result == PinCheck.Ok) onOpened()
            }
        },
        footer = footer
    )
}

@Composable
private fun PinPad(
    title: String,
    message: String?,
    onEntered: (pin: String) -> Unit,
    enabled: Boolean = true,
    footer: @Composable () -> Unit = {}
) {
    var typed by remember { mutableStateOf("") }
    val eraseLabel = stringResource(R.string.pin_erase)

    fun press(key: String) {
        if (key == ERASE) {
            typed = typed.dropLast(1)
            return
        }
        typed += key
        if (typed.length == Pin.LENGTH) {
            val pin = typed
            typed = ""
            onEntered(pin)
        }
    }

    Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(24.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                repeat(Pin.LENGTH) { index ->
                    val colour = MaterialTheme.colorScheme.primary
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .border(2.dp, colour, CircleShape)
                            .background(if (index < typed.length) colour else MaterialTheme.colorScheme.background, CircleShape)
                    )
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            // Always there, so the keys do not jump when a message appears
            Text(
                text = message.orEmpty(),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.error,
                textAlign = TextAlign.Center,
                minLines = 2
            )
            Spacer(modifier = Modifier.height(12.dp))
            KEYS.forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    row.forEach { key ->
                        if (key.isEmpty()) {
                            Spacer(modifier = Modifier.weight(1f))
                        } else {
                            FilledTonalButton(
                                onClick = { press(key) },
                                enabled = enabled,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 68.dp)
                                    .semantics { if (key == ERASE) contentDescription = eraseLabel }
                            ) {
                                Text(text = key, style = MaterialTheme.typography.headlineMedium)
                            }
                        }
                    }
                }
            }
            footer()
        }
    }
}

private const val ERASE = "⌫"
private val KEYS = listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf("", "0", ERASE))
