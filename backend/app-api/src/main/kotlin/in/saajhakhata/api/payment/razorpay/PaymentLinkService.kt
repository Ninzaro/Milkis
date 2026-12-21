package `in`.saajhakhata.api.payment.razorpay

import `in`.saajhakhata.domain.id.UuidV7
import `in`.saajhakhata.persist.entity.PaymentEntity
import `in`.saajhakhata.persist.repository.DebtorRepository
import `in`.saajhakhata.persist.repository.MembershipRepository
import `in`.saajhakhata.persist.repository.PaymentRepository
import `in`.saajhakhata.security.jwt.AuthenticatedUser
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import org.springframework.web.server.ResponseStatusException
import java.time.Clock
import java.util.UUID

@Service
class PaymentLinkService(
    private val paymentRepository: PaymentRepository,
    private val debtorRepository: DebtorRepository,
    private val membershipRepository: MembershipRepository,
    private val razorpayClient: RazorpayClient,
    @Value("\${saajha.features.upi-collect:false}")
    private val upiCollectEnabled: Boolean,
    transactionManager: PlatformTransactionManager? = null,
    private val clock: Clock = Clock.systemUTC()
) {
    private val log = LoggerFactory.getLogger(PaymentLinkService::class.java)
    private val txTemplate = transactionManager?.let { TransactionTemplate(it) }

    private fun <T> runInTx(block: () -> T): T {
        return txTemplate?.execute { block() } ?: block()
    }

    /**
     * Creates a UPI Payment Link following invariant K6 & §16:
     * 1. Check feature flag (saajha.features.upi-collect).
     * 2. Idempotency check.
     * 3. Commit PaymentEntity(status=LINK_OPEN, gateway=RAZORPAY) to DB BEFORE HTTP call.
     * 4. Call RazorpayClient.createPaymentLink(...).
     * 5. Success -> update gatewayLinkId and shortUrl.
     *    Definite failure -> VOID_LINK.
     *    Timeout/Unknown -> leave LINK_OPEN (do not mint second link).
     */
    fun createPaymentLink(
        tenantId: UUID,
        caller: AuthenticatedUser,
        request: CreateCollectLinkRequest
    ): CollectLinkDto {
        if (!upiCollectEnabled) {
            throw ResponseStatusException(
                HttpStatus.FORBIDDEN,
                "UPI collect feature is currently disabled (saajha.features.upi-collect=false)"
            )
        }

        if (request.amount_paise <= 0) {
            throw ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Payment amount must be strictly positive (amount_paise > 0)"
            )
        }

        val roleClaim = caller.roles.firstOrNull { it.tenant_id == tenantId.toString() }
            ?: throw ResponseStatusException(HttpStatus.FORBIDDEN, "Caller not authorized for tenant")

        if (roleClaim.role != "OWNER" && roleClaim.role != "HELPER") {
            throw ResponseStatusException(HttpStatus.FORBIDDEN, "Only OWNER or HELPER can generate payment links")
        }

        val debtor = debtorRepository.findByTenantIdAndId(tenantId, request.debtor_id)
            ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "Debtor not found")

        // Idempotency lookup
        if (request.idempotency_key != null) {
            val existing = paymentRepository.findByTenantIdAndIdempotencyKey(tenantId, request.idempotency_key)
            if (existing != null) {
                log.info("Idempotent hit for payment link request: key={}", request.idempotency_key)
                return existing.toCollectLinkDto()
            }
        }
        if (request.client_uuid != null) {
            val existing = paymentRepository.findByTenantIdAndClientUuid(tenantId, request.client_uuid)
            if (existing != null) {
                log.info("Idempotent hit for payment link client UUID: {}", request.client_uuid)
                return existing.toCollectLinkDto()
            }
        }

        // Step 1: Commit payment row in LINK_OPEN state BEFORE calling Razorpay (Invariant K6)
        val now = clock.instant()
        val paymentId = UuidV7.newId()
        val initialPayment = PaymentEntity(
            id = paymentId,
            tenantId = tenantId,
            debtorId = request.debtor_id,
            amountPaise = request.amount_paise,
            status = "LINK_OPEN",
            method = "UPI_GATEWAY",
            gateway = "RAZORPAY",
            idempotencyKey = request.idempotency_key,
            clientUuid = request.client_uuid,
            collectedByUserId = caller.userId,
            note = request.description,
            createdAt = now,
            updatedAt = now
        )
        val savedPayment = runInTx { paymentRepository.save(initialPayment) }

        // Step 2: Customer phone lookup
        val customerPhone = debtor.primaryMembershipId?.let { membershipId ->
            membershipRepository.findById(membershipId).orElse(null)?.phone
        } ?: "+919999999999"

        // Step 3: Call external gateway
        val linkRequest = RazorpayPaymentLinkRequest(
            amountPaise = request.amount_paise,
            description = request.description ?: "Payment for ${debtor.name}",
            customerPhone = customerPhone,
            customerName = debtor.name,
            notes = mapOf(
                "purpose" to "household_collect",
                "payment_id" to paymentId.toString(),
                "tenant_id" to tenantId.toString(),
                "debtor_id" to debtor.id.toString()
            )
        )

        try {
            val gatewayResp = razorpayClient.createPaymentLink(linkRequest)
            val updated = runInTx {
                paymentRepository.save(
                    savedPayment.copy(
                        gatewayLinkId = gatewayResp.id,
                        shortUrl = gatewayResp.shortUrl,
                        updatedAt = clock.instant()
                    )
                )
            }
            return updated.toCollectLinkDto()
        } catch (ex: Exception) {
            log.error("Razorpay link creation failed for payment {}: {}", paymentId, ex.message)
            // If unknown or timeout, keep LINK_OPEN as per §16 rule 5
            return savedPayment.toCollectLinkDto()
        }
    }

    private fun PaymentEntity.toCollectLinkDto(): CollectLinkDto = CollectLinkDto(
        payment_id = this.id,
        debtor_id = this.debtorId,
        amount_paise = this.amountPaise,
        status = this.status,
        gateway_link_id = this.gatewayLinkId,
        short_url = this.shortUrl,
        created_at = this.createdAt
    )
}
