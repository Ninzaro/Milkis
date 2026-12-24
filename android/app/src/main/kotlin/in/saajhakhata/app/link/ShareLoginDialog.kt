package `in`.saajhakhata.app.link

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import `in`.saajhakhata.app.R
import `in`.saajhakhata.app.network.ApiClient
import `in`.saajhakhata.app.network.model.LinkResponse
import `in`.saajhakhata.app.network.model.LinkTargetRequest
import `in`.saajhakhata.app.session.SessionManager
import kotlinx.coroutines.launch

/**
 * Connects a home's or helper's phone: send a link on WhatsApp, or show a QR when they are standing here.
 * A link is made only on a tap, because each new one ends the last unused one.
 */
@Composable
fun ShareLoginDialog(
    name: String,
    phone: String?,
    target: LinkTargetRequest,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val api = remember { ApiClient.createLinkApiService(SessionManager.getInstance(context)) }

    var link by remember { mutableStateOf<LinkResponse?>(null) }
    var isLoading by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var confirmingCancel by remember { mutableStateOf(false) }

    fun request(action: suspend () -> Boolean) {
        isLoading = true
        failed = false
        scope.launch {
            failed = !runCatching { action() }.getOrDefault(false)
            isLoading = false
        }
    }

    fun withNewLink(use: (LinkResponse) -> Unit) = request {
        val created = api.createLink(target).body()
        created?.let(use)
        created != null
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = name, fontWeight = FontWeight.Bold) },
        text = {
            Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                val current = link
                when {
                    isLoading -> CircularProgressIndicator()
                    confirmingCancel -> Text(
                        text = stringResource(R.string.link_cancel_confirm),
                        style = MaterialTheme.typography.bodyLarge
                    )
                    current != null -> {
                        Text(text = stringResource(R.string.link_qr_help), style = MaterialTheme.typography.bodyLarge)
                        Spacer(modifier = Modifier.height(16.dp))
                        Image(
                            bitmap = remember(current.url) { qrCode(current.url).asImageBitmap() },
                            contentDescription = stringResource(R.string.btn_show_qr),
                            modifier = Modifier.size(240.dp)
                        )
                        if (current.phones_connected > 0) {
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = stringResource(R.string.link_phones_connected, current.phones_connected),
                                style = MaterialTheme.typography.bodyLarge
                            )
                        }
                    }
                    else -> {
                        val whatsAppText = stringResource(R.string.link_whatsapp_message)
                        Button(
                            onClick = {
                                withNewLink {
                                    sendOnWhatsApp(context, phone, whatsAppText.format(it.dairy_name, it.url))
                                    onDismiss()
                                }
                            },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp)
                        ) {
                            Text(stringResource(R.string.btn_send_whatsapp), style = MaterialTheme.typography.titleMedium)
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        OutlinedButton(
                            onClick = { withNewLink { link = it } },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp)
                        ) {
                            Text(stringResource(R.string.btn_show_qr), style = MaterialTheme.typography.titleMedium)
                        }
                    }
                }
                if (failed) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = stringResource(R.string.error_link_not_made),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.btn_close)) }
        },
        dismissButton = {
            TextButton(
                enabled = !isLoading,
                onClick = {
                    if (!confirmingCancel) {
                        confirmingCancel = true
                    } else {
                        request {
                            api.cancelLinks(target).isSuccessful.also { if (it) onDismiss() }
                        }
                    }
                }
            ) {
                Text(
                    text = stringResource(if (confirmingCancel) R.string.btn_yes_stop else R.string.btn_stop_login),
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    )
}

/** Opens the chat with this number from the owner's own WhatsApp, so it costs nothing. */
private fun sendOnWhatsApp(context: Context, phone: String?, message: String) {
    val number = phone.orEmpty().filter { it.isDigit() }
    val chat = Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$number?text=${Uri.encode(message)}"))
    try {
        context.startActivity(chat)
    } catch (e: ActivityNotFoundException) {
        val share = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, message)
        context.startActivity(Intent.createChooser(share, null))
    }
}

private fun qrCode(text: String): Bitmap {
    val size = 600
    val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size)
    val pixels = IntArray(size * size) { if (matrix[it % size, it / size]) Color.BLACK else Color.WHITE }
    return Bitmap.createBitmap(pixels, size, size, Bitmap.Config.RGB_565)
}
