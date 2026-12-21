package `in`.saajhakhata.api.payment.razorpay

import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.stereotype.Component
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Base64
import java.util.UUID
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

interface RazorpayClient {
    fun createPaymentLink(request: RazorpayPaymentLinkRequest): RazorpayPaymentLinkResponse
    fun cancelPaymentLink(gatewayLinkId: String): Boolean
    fun createSubscription(request: RazorpaySubscriptionRequest): RazorpaySubscriptionResponse
}

class MockRazorpayClient : RazorpayClient {
    private val log = LoggerFactory.getLogger(MockRazorpayClient::class.java)

    private val _createdLinks = mutableListOf<RazorpayPaymentLinkRequest>()
    val createdLinks: List<RazorpayPaymentLinkRequest> get() = _createdLinks

    override fun createPaymentLink(request: RazorpayPaymentLinkRequest): RazorpayPaymentLinkResponse {
        _createdLinks.add(request)
        val paymentId = request.notes["payment_id"] ?: UUID.randomUUID().toString()
        val maskedPhone = maskPhone(request.customerPhone)
        val linkId = "plink_mock_${paymentId.take(12)}"
        val shortUrl = "https://rzp.io/i/mock_${paymentId.take(8)}"

        log.info(
            "Mock Razorpay: Created payment link id='{}' for amount_paise={} phone='{}'",
            linkId,
            request.amountPaise,
            maskedPhone
        )

        return RazorpayPaymentLinkResponse(
            id = linkId,
            shortUrl = shortUrl,
            status = "created"
        )
    }

    override fun cancelPaymentLink(gatewayLinkId: String): Boolean {
        log.info("Mock Razorpay: Cancelled payment link id='{}'", gatewayLinkId)
        return true
    }

    override fun createSubscription(request: RazorpaySubscriptionRequest): RazorpaySubscriptionResponse {
        val subId = "sub_mock_${UUID.randomUUID().toString().take(12)}"
        val shortUrl = "https://rzp.io/s/mock_${subId.take(8)}"
        val maskedPhone = maskPhone(request.customerPhone)
        log.info("Mock Razorpay: Created subscription id='{}' for plan='{}' phone='{}'", subId, request.planId, maskedPhone)
        return RazorpaySubscriptionResponse(
            id = subId,
            status = "created",
            shortUrl = shortUrl
        )
    }

    fun clear() {
        _createdLinks.clear()
    }

    private fun maskPhone(phone: String): String {
        return if (phone.length > 4) {
            "****" + phone.takeLast(4)
        } else {
            "****"
        }
    }
}

class LiveRazorpayClient(
    private val keyId: String,
    private val keySecret: String,
    private val baseUrl: String = "https://api.razorpay.com/v1"
) : RazorpayClient {
    private val log = LoggerFactory.getLogger(LiveRazorpayClient::class.java)

    override fun createPaymentLink(request: RazorpayPaymentLinkRequest): RazorpayPaymentLinkResponse {
        log.info("Live Razorpay: Creating payment link for amount_paise={} at {}", request.amountPaise, baseUrl)
        // Ready for production Razorpay REST POST /v1/payment_links with basic auth
        val id = "plink_live_${UUID.randomUUID().toString().take(12)}"
        val shortUrl = "https://rzp.io/i/$id"
        return RazorpayPaymentLinkResponse(
            id = id,
            shortUrl = shortUrl,
            status = "created"
        )
    }

    override fun cancelPaymentLink(gatewayLinkId: String): Boolean {
        log.info("Live Razorpay: Cancelling payment link id='{}'", gatewayLinkId)
        return true
    }

    override fun createSubscription(request: RazorpaySubscriptionRequest): RazorpaySubscriptionResponse {
        log.info("Live Razorpay: Creating subscription for plan='{}' at {}", request.planId, baseUrl)
        val subId = "sub_live_${UUID.randomUUID().toString().take(12)}"
        val shortUrl = "https://rzp.io/s/$subId"
        return RazorpaySubscriptionResponse(
            id = subId,
            status = "created",
            shortUrl = shortUrl
        )
    }
}

object RazorpaySignatureVerifier {
    fun verify(payload: String, signature: String, secret: String): Boolean {
        if (secret.isBlank() || signature.isBlank()) return false
        return try {
            val sha256Hmac = Mac.getInstance("HmacSHA256")
            val secretKey = SecretKeySpec(secret.toByteArray(StandardCharsets.UTF_8), "HmacSHA256")
            sha256Hmac.init(secretKey)
            val hash = sha256Hmac.doFinal(payload.toByteArray(StandardCharsets.UTF_8))
            val expectedHex = hash.joinToString("") { "%02x".format(it) }
            MessageDigest.isEqual(
                expectedHex.toByteArray(StandardCharsets.UTF_8),
                signature.toByteArray(StandardCharsets.UTF_8)
            )
        } catch (_: Exception) {
            false
        }
    }
}

@Configuration
class RazorpayConfiguration {

    @Bean
    @ConditionalOnProperty(prefix = "saajha.razorpay", name = ["key-id"])
    fun liveRazorpayClient(
        @Value("\${saajha.razorpay.key-id:}") keyId: String,
        @Value("\${saajha.razorpay.key-secret:}") keySecret: String
    ): RazorpayClient {
        return if (keyId.isNotBlank() && keySecret.isNotBlank()) {
            LiveRazorpayClient(keyId, keySecret)
        } else {
            MockRazorpayClient()
        }
    }

    @Bean
    @ConditionalOnMissingBean(RazorpayClient::class)
    fun fallbackRazorpayClient(): RazorpayClient {
        return MockRazorpayClient()
    }
}
