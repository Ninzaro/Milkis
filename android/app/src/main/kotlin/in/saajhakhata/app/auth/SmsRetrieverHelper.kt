package `in`.saajhakhata.app.auth

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import com.google.android.gms.auth.api.phone.SmsRetriever
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Status
import java.util.regex.Pattern

object SmsRetrieverHelper {

    private val OTP_TEMPLATE_PATTERN = Pattern.compile("(\\d{6})\\s+is your SaajhaKhata OTP")
    private val GENERIC_6DIGIT_PATTERN = Pattern.compile("\\b(\\d{6})\\b")

    fun extractOtp(message: String): String? {
        val templateMatcher = OTP_TEMPLATE_PATTERN.matcher(message)
        if (templateMatcher.find()) {
            return templateMatcher.group(1)
        }
        val genericMatcher = GENERIC_6DIGIT_PATTERN.matcher(message)
        if (genericMatcher.find()) {
            return genericMatcher.group(1)
        }
        return null
    }

    fun startListening(
        context: Context,
        onOtpReceived: (String) -> Unit
    ): BroadcastReceiver? {
        return try {
            val client = SmsRetriever.getClient(context)
            client.startSmsRetriever()

            val receiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context?, intent: Intent?) {
                    if (SmsRetriever.SMS_RETRIEVED_ACTION == intent?.action) {
                        val extras = intent.extras ?: return
                        @Suppress("DEPRECATION")
                        val status = extras.get(SmsRetriever.EXTRA_STATUS) as? Status ?: return
                        when (status.statusCode) {
                            CommonStatusCodes.SUCCESS -> {
                                val message = extras.getString(SmsRetriever.EXTRA_SMS_MESSAGE)
                                if (message != null) {
                                    val otp = extractOtp(message)
                                    if (otp != null) {
                                        onOtpReceived(otp)
                                    }
                                }
                            }
                            CommonStatusCodes.TIMEOUT -> {
                                // Timeout waiting for SMS
                            }
                        }
                    }
                }
            }

            val intentFilter = IntentFilter(SmsRetriever.SMS_RETRIEVED_ACTION)
            ContextCompat.registerReceiver(
                context,
                receiver,
                intentFilter,
                ContextCompat.RECEIVER_EXPORTED
            )
            receiver
        } catch (e: Exception) {
            null
        }
    }
}
