package `in`.saajhakhata.api.payment

import java.time.Instant
import java.util.UUID

data class CashPaymentRequest(
    val debtor_id: UUID,
    val amount_paise: Long,
    val collected_at: Instant? = null,
    val note: String? = null,
    val client_uuid: UUID? = null,
    val idempotency_key: String? = null
)

data class PaymentDto(
    val id: UUID,
    val tenant_id: UUID,
    val debtor_id: UUID,
    val amount_paise: Long,
    val status: String,
    val method: String,
    val idempotency_key: String? = null,
    val client_uuid: UUID? = null,
    val note: String? = null,
    val collected_by_user_id: UUID? = null,
    val posted_at: Instant? = null,
    val created_at: Instant,
    val balance_paise: Long? = null
)

data class DebtorBalanceResponse(
    val debtor_id: UUID,
    val billed_paise: Long,
    val paid_paise: Long,
    val balance_paise: Long
)
