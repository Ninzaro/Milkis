package `in`.saajhakhata.security.otp

import org.slf4j.LoggerFactory
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.stereotype.Component

/**
 * Pluggable OTP Sender interface.
 * References: docs/design.md (§4a, §12).
 *
 * Allows switching between Firebase Phone Auth (bootstrap free-tier),
 * MSG91 DLT OTP (production target), and Mock (local tests) via configuration.
 */
interface OtpSender {
    fun sendOtp(phone: String, otp: String): Boolean
}

@Component
@ConditionalOnProperty(name = ["saajhakhata.auth.otp-provider"], havingValue = "mock")
class MockOtpSender : OtpSender {
    private val logger = LoggerFactory.getLogger(MockOtpSender::class.java)
    val lastSentOtps = java.util.concurrent.ConcurrentHashMap<String, String>()

    override fun sendOtp(phone: String, otp: String): Boolean {
        lastSentOtps[phone] = otp
        // Invariant (§24): Never log OTP codes or tokens in application logs
        logger.info("Mock OTP sent to sanitized phone [phone ending in {}]", phone.takeLast(4))
        return true
    }
}

/**
 * Firebase sends and checks the code between the phone and Google. The phone then exchanges its
 * Firebase token at /v1/auth/firebase/verify, so this server never sends a code of its own.
 */
@Component
@ConditionalOnProperty(name = ["saajhakhata.auth.otp-provider"], havingValue = "firebase")
class FirebaseOtpSender(firebaseTokenVerifier: FirebaseTokenVerifier) : OtpSender {

    init {
        check(firebaseTokenVerifier.isConfigured()) {
            "OTP provider is firebase, but no service account key was found. Set GOOGLE_APPLICATION_CREDENTIALS to its path."
        }
    }

    override fun sendOtp(phone: String, otp: String): Boolean = false
}

@Component
@ConditionalOnProperty(name = ["saajhakhata.auth.otp-provider"], havingValue = "msg91")
class Msg91OtpSender : OtpSender {
    private val logger = LoggerFactory.getLogger(Msg91OtpSender::class.java)

    override fun sendOtp(phone: String, otp: String): Boolean {
        logger.error("OTP not sent: MSG91 is not implemented yet")
        return false
    }
}
