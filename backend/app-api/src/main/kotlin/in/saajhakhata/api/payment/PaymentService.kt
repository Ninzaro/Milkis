package `in`.saajhakhata.api.payment

import com.fasterxml.jackson.databind.ObjectMapper
import `in`.saajhakhata.domain.id.UuidV7
import `in`.saajhakhata.persist.entity.PaymentEntity
import `in`.saajhakhata.persist.repository.DebtorRepository
import `in`.saajhakhata.persist.repository.LedgerEntryRepository
import `in`.saajhakhata.persist.repository.PaymentRepository
import `in`.saajhakhata.persist.repository.SyncEventRepository
import `in`.saajhakhata.persist.repository.TenantRepository
import `in`.saajhakhata.security.jwt.AuthenticatedUser
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import org.springframework.web.server.ResponseStatusException
import java.time.Clock
import java.time.Instant
import java.util.UUID

@Service
class PaymentService(
    private val paymentRepository: PaymentRepository,
    private val ledgerEntryRepository: LedgerEntryRepository,
    private val debtorRepository: DebtorRepository,
    private val tenantRepository: TenantRepository,
    private val syncEventRepository: SyncEventRepository,
    private val objectMapper: ObjectMapper,
    @Autowired(required = false)
    private val pushNotificationService: `in`.saajhakhata.api.notify.PushNotificationService? = null,
    @Autowired(required = false)
    private val transactionManager: PlatformTransactionManager? = null,
    private val clock: Clock = Clock.systemUTC()
) {
    private val txTemplate = transactionManager?.let { TransactionTemplate(it) }

    private fun <T> runInTx(block: () -> T): T {
        return txTemplate?.execute { block() } ?: block()
    }

    /**
     * Records a cash payment (§14) immediately in POSTED state.
     * Enforces role checks: OWNER or HELPER (with tenant.helper_can_cash == true).
     */
    fun recordCashPayment(
        tenantId: UUID,
        caller: AuthenticatedUser,
        request: CashPaymentRequest
    ): PaymentDto = runInTx {
        if (request.amount_paise <= 0) {
            throw ResponseStatusException(HttpStatus.BAD_REQUEST, "Cash payment amount must be strictly positive (paise > 0)")
        }

        // Role authorization (§7, §14)
        val roleClaim = caller.roles.firstOrNull { it.tenant_id == tenantId.toString() }
            ?: throw ResponseStatusException(HttpStatus.FORBIDDEN, "Caller is not authorized for this tenant")

        if (roleClaim.role != "OWNER" && roleClaim.role != "HELPER") {
            throw ResponseStatusException(HttpStatus.FORBIDDEN, "Only OWNER or HELPER can record cash payments")
        }

        if (roleClaim.role == "HELPER") {
            val tenant = tenantRepository.findById(tenantId).orElse(null)
                ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "Tenant not found")
            if (!tenant.helperCanCash) {
                throw ResponseStatusException(HttpStatus.FORBIDDEN, "Helper cash recording is disabled for this tenant")
            }
        }

        // Debtor existence
        val debtor = debtorRepository.findByTenantIdAndId(tenantId, request.debtor_id)
            ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "Debtor not found in tenant")

        // Idempotency check via client_uuid
        if (request.client_uuid != null) {
            val existing = paymentRepository.findByTenantIdAndClientUuid(tenantId, request.client_uuid)
            if (existing != null) {
                val balance = getDebtorBalance(tenantId, request.debtor_id).balance_paise
                return@runInTx existing.toDto(balance)
            }
        }

        // Idempotency check via idempotency_key
        if (request.idempotency_key != null) {
            val existing = paymentRepository.findByTenantIdAndIdempotencyKey(tenantId, request.idempotency_key)
            if (existing != null) {
                val balance = getDebtorBalance(tenantId, request.debtor_id).balance_paise
                return@runInTx existing.toDto(balance)
            }
        }

        val nowInstant = clock.instant()
        val paymentId = UuidV7.newId()
        val postedAt = request.collected_at ?: nowInstant

        val payment = PaymentEntity(
            id = paymentId,
            tenantId = tenantId,
            debtorId = request.debtor_id,
            amountPaise = request.amount_paise,
            status = "POSTED",
            method = "CASH",
            idempotencyKey = request.idempotency_key,
            clientUuid = request.client_uuid,
            collectedByUserId = caller.userId,
            note = request.note,
            postedAt = postedAt,
            createdAt = nowInstant,
            updatedAt = nowInstant
        )

        paymentRepository.save(payment)

        emitSyncEvent(
            tenantId = tenantId,
            debtorId = request.debtor_id,
            visibility = "DEBTOR",
            op = "PAYMENT_POSTED",
            rowPk = payment.id,
            payloadObj = payment,
            createdAt = nowInstant
        )

        val balance = getDebtorBalance(tenantId, request.debtor_id).balance_paise

        try {
            val amountFormatted = String.format(java.util.Locale.US, "₹%.2f", request.amount_paise / 100.0)
            if (roleClaim.role == "HELPER") {
                pushNotificationService?.sendHelperCashAlert(
                    tenantId = tenantId,
                    helperName = "Helper",
                    debtorName = debtor.name,
                    amountFormatted = amountFormatted
                )
            }
            pushNotificationService?.sendPaymentReceipt(
                tenantId = tenantId,
                debtorId = request.debtor_id,
                amountFormatted = amountFormatted
            )
        } catch (_: Exception) {
            // Push notification failure should never abort payment recording
        }

        payment.toDto(balance)
    }

    /**
     * Computes the running ledger balance for a debtor (§14):
     * balance_paise = sum(billed actuals) - sum(posted payments)
     */
    fun getDebtorBalance(tenantId: UUID, debtorId: UUID): DebtorBalanceResponse {
        val entries = ledgerEntryRepository.findAllByTenantIdAndDebtorIdOrderByServiceDateDesc(tenantId, debtorId)
        val billedStates = setOf("PENDING_CONFIRM", "CONFIRMED", "AUTO_CONFIRMED", "DISPUTED", "LOCKED")
        val billedPaise = entries.filter { it.confirmState in billedStates }.sumOf { it.amountPaise }
        val paidPaise = paymentRepository.sumPostedByDebtor(tenantId, debtorId)
        val balancePaise = billedPaise - paidPaise

        return DebtorBalanceResponse(
            debtor_id = debtorId,
            billed_paise = billedPaise,
            paid_paise = paidPaise,
            balance_paise = balancePaise
        )
    }

    fun getPaymentsForDebtor(tenantId: UUID, debtorId: UUID): List<PaymentDto> {
        val payments = paymentRepository.findByTenantIdAndDebtorId(tenantId, debtorId)
        return payments.map { it.toDto() }
    }

    fun getPaymentsForTenant(tenantId: UUID): List<PaymentDto> {
        val payments = paymentRepository.findAllByTenantIdOrderByPostedAtDesc(tenantId)
        return payments.map { it.toDto() }
    }

    private fun emitSyncEvent(
        tenantId: UUID,
        debtorId: UUID?,
        visibility: String,
        op: String,
        rowPk: UUID,
        payloadObj: Any,
        createdAt: Instant
    ) {
        val rev = tenantRepository.incrementSyncRev(tenantId)
        val payloadJson = objectMapper.writeValueAsString(payloadObj)
        syncEventRepository.insertSyncEvent(
            tenantId = tenantId,
            rev = rev,
            debtorId = debtorId,
            visibility = visibility,
            op = op,
            rowPk = rowPk,
            payload = payloadJson,
            createdAt = createdAt
        )
    }

    private fun PaymentEntity.toDto(balancePaise: Long? = null): PaymentDto =
        PaymentDto(
            id = this.id,
            tenant_id = this.tenantId,
            debtor_id = this.debtorId,
            amount_paise = this.amountPaise,
            status = this.status,
            method = this.method,
            idempotency_key = this.idempotencyKey,
            client_uuid = this.clientUuid,
            note = this.note,
            collected_by_user_id = this.collectedByUserId,
            posted_at = this.postedAt,
            created_at = this.createdAt,
            balance_paise = balancePaise
        )
}
