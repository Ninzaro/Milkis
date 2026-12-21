package `in`.saajhakhata.api.payment.razorpay

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import com.fasterxml.jackson.annotation.JsonProperty
import java.time.Instant
import java.util.UUID

data class RazorpayPaymentLinkRequest(
    val amountPaise: Long,
    val currency: String = "INR",
    val description: String,
    val customerPhone: String,
    val customerName: String? = null,
    val notes: Map<String, String> = emptyMap()
)

data class RazorpayPaymentLinkResponse(
    val id: String,
    val shortUrl: String,
    val status: String
)

data class RazorpaySubscriptionRequest(
    val planId: String,
    val totalCount: Int = 12,
    val customerPhone: String,
    val notes: Map<String, String> = emptyMap()
)

data class RazorpaySubscriptionResponse(
    val id: String,
    val status: String,
    val shortUrl: String? = null
)

data class CreateCollectLinkRequest(
    val debtor_id: UUID,
    val amount_paise: Long,
    val description: String? = null,
    val idempotency_key: String? = null,
    val client_uuid: UUID? = null
)

data class CollectLinkDto(
    val payment_id: UUID,
    val debtor_id: UUID,
    val amount_paise: Long,
    val status: String,
    val gateway_link_id: String?,
    val short_url: String?,
    val created_at: Instant
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class RazorpayWebhookPayload(
    val entity: String? = null,
    @JsonProperty("account_id") val accountId: String? = null,
    val event: String,
    val contains: List<String> = emptyList(),
    val payload: RazorpayPayloadContainer? = null,
    @JsonProperty("created_at") val createdAt: Long? = null
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class RazorpayPayloadContainer(
    @JsonProperty("payment_link") val paymentLink: RazorpayEntityWrapper<RazorpayPaymentLinkEntity>? = null,
    val payment: RazorpayEntityWrapper<RazorpayPaymentEntity>? = null,
    val subscription: RazorpayEntityWrapper<RazorpaySubscriptionEntity>? = null
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class RazorpayEntityWrapper<T>(
    val entity: T
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class RazorpayPaymentLinkEntity(
    val id: String,
    @JsonProperty("amount_paid") val amountPaid: Long? = null,
    val amount: Long? = null,
    val status: String? = null,
    @JsonProperty("short_url") val shortUrl: String? = null,
    val notes: Map<String, String>? = null
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class RazorpayPaymentEntity(
    val id: String,
    val amount: Long? = null,
    val currency: String? = null,
    val status: String? = null,
    @JsonProperty("order_id") val orderId: String? = null,
    val method: String? = null,
    val notes: Map<String, String>? = null
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class RazorpaySubscriptionEntity(
    val id: String,
    @JsonProperty("plan_id") val planId: String? = null,
    val status: String? = null,
    @JsonProperty("current_end") val currentEnd: Long? = null,
    @JsonProperty("short_url") val shortUrl: String? = null,
    val notes: Map<String, String>? = null
)
