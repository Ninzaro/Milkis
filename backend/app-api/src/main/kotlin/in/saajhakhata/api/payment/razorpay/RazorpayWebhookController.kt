package `in`.saajhakhata.api.payment.razorpay

import com.fasterxml.jackson.databind.ObjectMapper
import `in`.saajhakhata.api.notify.PushNotificationService
import `in`.saajhakhata.domain.id.UuidV7
import `in`.saajhakhata.persist.entity.GatewayEventEntity
import `in`.saajhakhata.persist.repository.DebtorRepository
import `in`.saajhakhata.persist.repository.GatewayEventRepository
import `in`.saajhakhata.persist.repository.PaymentRepository
import `in`.saajhakhata.persist.repository.SubscriptionRepository
import `in`.saajhakhata.persist.repository.SyncEventRepository
import `in`.saajhakhata.persist.repository.TenantRepository
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Value
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.time.Instant
import java.util.Locale
import java.util.UUID

@RestController
@RequestMapping("/hooks/razorpay")
class RazorpayWebhookController(
    private val paymentRepository: PaymentRepository,
    private val subscriptionRepository: SubscriptionRepository,
    private val tenantRepository: TenantRepository,
    private val debtorRepository: DebtorRepository,
    private val syncEventRepository: SyncEventRepository,
    private val gatewayEventRepository: GatewayEventRepository,
    private val objectMapper: ObjectMapper,
    @Autowired(required = false)
    private val pushNotificationService: PushNotificationService? = null,
    @Value("\${saajha.razorpay.webhook-secret:}")
    private val webhookSecret: String
) {
    private val log = LoggerFactory.getLogger(RazorpayWebhookController::class.java)

    /**
     * Invariant K6 & §16 Household UPI Webhook Handler:
     * - Validates HMAC SHA-256 signature against saajha.razorpay.webhook-secret
     * - Protects against replay with gateway_event deduplication
     * - Ignores every event that does not mean money was received
     * - NEVER INSERTS a new payment row
     * - Matches existing row by notes.payment_id or gateway_link_id
     * - Updates row status to POSTED, records gateway_payment_id, emits sync event
     */
    @PostMapping("/collect")
    @Transactional
    fun handleCollectWebhook(
        @RequestHeader("X-Razorpay-Signature", required = false) signature: String?,
        @RequestHeader("X-Razorpay-Event-Id", required = false) razorpayEventId: String?,
        @RequestBody rawBody: String
    ): ResponseEntity<Map<String, String>> {
        if (signature == null || !RazorpaySignatureVerifier.verify(rawBody, signature, webhookSecret)) {
            log.warn("Invalid Razorpay webhook signature on /hooks/razorpay/collect")
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(mapOf("error" to "Invalid signature"))
        }

        val payload = try {
            objectMapper.readValue(rawBody, RazorpayWebhookPayload::class.java)
        } catch (ex: Exception) {
            log.error("Failed to parse Razorpay collect payload: {}", ex.message)
            return ResponseEntity.badRequest().body(mapOf("error" to "Malformed payload"))
        }

        if (payload.event !in RECEIVED_EVENTS) {
            return ResponseEntity.ok(mapOf("status" to "IGNORED_EVENT"))
        }

        val eventId = razorpayEventId
            ?: payload.payload?.paymentLink?.entity?.id
            ?: payload.payload?.payment?.entity?.id
            ?: "evt_${payload.createdAt ?: System.currentTimeMillis()}"

        // Gateway event deduplication (replay protection)
        val existingEvent = gatewayEventRepository.findByGatewayAndEventId("razorpay", eventId)
        if (existingEvent != null) {
            log.info("Duplicate Razorpay collect event ignored: eventId={}", eventId)
            return ResponseEntity.ok(mapOf("status" to "IGNORED_DUPLICATE"))
        }

        gatewayEventRepository.save(
            GatewayEventEntity(
                id = UuidV7.newId(),
                gateway = "razorpay",
                eventType = payload.event,
                eventId = eventId,
                payload = rawBody,
                processedAt = Instant.now(),
                createdAt = Instant.now()
            )
        )

        val linkEntity = payload.payload?.paymentLink?.entity
        val paymentEntity = payload.payload?.payment?.entity

        // Resolve target payment_id from notes or gateway_link_id
        val paymentIdStr = linkEntity?.notes?.get("payment_id")
            ?: paymentEntity?.notes?.get("payment_id")

        val targetPayment = if (paymentIdStr != null) {
            try {
                paymentRepository.findById(UUID.fromString(paymentIdStr)).orElse(null)
            } catch (_: Exception) {
                null
            }
        } else if (linkEntity?.id != null) {
            paymentRepository.findByGatewayLinkId(linkEntity.id)
        } else {
            null
        }

        if (targetPayment == null) {
            log.warn("Collect webhook received for untracked payment. Invariant K6: Never INSERT on webhook. Event={}", payload.event)
            return ResponseEntity.ok(mapOf("status" to "IGNORED_NO_MATCHING_PAYMENT"))
        }

        // Idempotent check
        if (targetPayment.status == "POSTED") {
            log.info("Payment {} is already POSTED. Skipping update.", targetPayment.id)
            return ResponseEntity.ok(mapOf("status" to "ALREADY_POSTED"))
        }

        val received = paymentEntity?.amount ?: linkEntity?.amountPaid ?: linkEntity?.amount
        if (received != null && received < targetPayment.amountPaise) {
            log.warn("Payment {} not posted: received less than the amount asked for", targetPayment.id)
            return ResponseEntity.ok(mapOf("status" to "AMOUNT_MISMATCH"))
        }

        val now = Instant.now()
        val rzpPaymentId = paymentEntity?.id ?: linkEntity?.id

        if (targetPayment.status == "VOID_LINK") {
            log.warn("sk_payment_void_then_captured: payment {} was VOID_LINK but captured by gateway! Updating to POSTED.", targetPayment.id)
        }

        val updated = targetPayment.copy(
            status = "POSTED",
            gatewayPaymentId = rzpPaymentId ?: targetPayment.gatewayPaymentId,
            postedAt = now,
            updatedAt = now
        )
        paymentRepository.save(updated)

        // Increment tenant sync rev & emit sync event
        val rev = tenantRepository.incrementSyncRev(updated.tenantId)
        val payloadJson = objectMapper.writeValueAsString(updated)
        syncEventRepository.insertSyncEvent(
            tenantId = updated.tenantId,
            rev = rev,
            debtorId = updated.debtorId,
            visibility = "DEBTOR",
            op = "PAYMENT_POSTED",
            rowPk = updated.id,
            payload = payloadJson,
            createdAt = now
        )

        // Dispatch FCM receipt
        try {
            val amountFormatted = String.format(Locale.US, "₹%.2f", updated.amountPaise / 100.0)
            pushNotificationService?.sendPaymentReceipt(
                tenantId = updated.tenantId,
                debtorId = updated.debtorId,
                amountFormatted = amountFormatted
            )
        } catch (ex: Exception) {
            log.warn("Failed to dispatch push notification for webhook payment {}: {}", updated.id, ex.message)
        }

        return ResponseEntity.ok(mapOf("status" to "POSTED", "payment_id" to updated.id.toString()))
    }

    /**
     * Invariant K5 & §15 SaaS Billing Webhook Handler:
     * - Validates HMAC SHA-256 signature
     * - Handles subscription lifecycle (subscription.activated, subscription.charged, subscription.cancelled)
     * - Invariant: Billing worker NEVER writes to payment table!
     */
    @PostMapping("/billing")
    @Transactional
    fun handleBillingWebhook(
        @RequestHeader("X-Razorpay-Signature", required = false) signature: String?,
        @RequestHeader("X-Razorpay-Event-Id", required = false) razorpayEventId: String?,
        @RequestBody rawBody: String
    ): ResponseEntity<Map<String, String>> {
        if (signature == null || !RazorpaySignatureVerifier.verify(rawBody, signature, webhookSecret)) {
            log.warn("Invalid Razorpay webhook signature on /hooks/razorpay/billing")
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(mapOf("error" to "Invalid signature"))
        }

        val payload = try {
            objectMapper.readValue(rawBody, RazorpayWebhookPayload::class.java)
        } catch (ex: Exception) {
            return ResponseEntity.badRequest().body(mapOf("error" to "Malformed payload"))
        }

        val subEntity = payload.payload?.subscription?.entity
        val subId = subEntity?.id ?: "sub_evt_${payload.createdAt ?: System.currentTimeMillis()}"

        // Deduplication. subscription.charged repeats every month for the same subscription,
        // so without Razorpay's event id the paid period tells the months apart.
        val eventId = razorpayEventId ?: "${subId}_${payload.event}_${subEntity?.currentEnd ?: payload.createdAt}"
        val existing = gatewayEventRepository.findByGatewayAndEventId("razorpay", eventId)
        if (existing != null) {
            return ResponseEntity.ok(mapOf("status" to "IGNORED_DUPLICATE"))
        }

        gatewayEventRepository.save(
            GatewayEventEntity(
                id = UuidV7.newId(),
                gateway = "razorpay",
                eventType = payload.event,
                eventId = eventId,
                payload = rawBody,
                processedAt = Instant.now(),
                createdAt = Instant.now()
            )
        )

        if (subEntity != null) {
            val subscription = subscriptionRepository.findByRazorpaySubId(subEntity.id)
            if (subscription != null) {
                val now = Instant.now()
                val nextPeriodEnd = subEntity.currentEnd?.let { Instant.ofEpochSecond(it) }
                    ?: subscription.currentPeriodEndsAt

                val newStatus = when (payload.event) {
                    "subscription.charged", "subscription.activated" -> "ACTIVE"
                    "subscription.cancelled" -> "CANCELLED"
                    "subscription.halted" -> "EXPIRED"
                    else -> subscription.status
                }

                val updatedSub = subscription.copy(
                    status = newStatus,
                    currentPeriodEndsAt = nextPeriodEnd,
                    updatedAt = now
                )
                subscriptionRepository.save(updatedSub)
                log.info("Updated subscription {} for tenant {} to status {}", updatedSub.id, updatedSub.tenantId, newStatus)
            }
        }

        return ResponseEntity.ok(mapOf("status" to "PROCESSED"))
    }

    private companion object {
        val RECEIVED_EVENTS = setOf("payment_link.paid", "payment.captured")
    }
}
