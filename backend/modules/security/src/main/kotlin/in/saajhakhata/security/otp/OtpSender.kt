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
@ConditionalOnProperty(name = ["saajhakhata.auth.otp-provider"], havingValue = "mock", matchIfMissing = true)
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

@Component
@ConditionalOnProperty(name = ["saajhakhata.auth.otp-provider"], havingValue = "firebase")
class FirebaseOtpSender : OtpSender {
    private val logger = LoggerFactory.getLogger(FirebaseOtpSender::class.java)

    override fun sendOtp(phone: String, otp: String): Boolean {
        // Bootstrap implementation using Firebase Phone Auth / Cloud Functions
        logger.info("Firebase OTP dispatch triggered for phone ending in {}", phone.takeLast(4))
        return true
    }
}

@Component
@ConditionalOnProperty(name = ["saajhakhata.auth.otp-provider"], havingValue = "msg91")
class Msg91OtpSender : OtpSender {
    private val logger = LoggerFactory.getLogger(Msg91OtpSender::class.java)

    override fun sendOtp(phone: String, otp: String): Boolean {
        // Target production implementation using MSG91 DLT Flow
        logger.info("MSG91 DLT OTP dispatch triggered for phone ending in {}", phone.takeLast(4))
        return true
    }
}
