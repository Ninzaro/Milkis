package `in`.saajhakhata.api.statement

import java.time.Instant
import java.time.LocalDate
import java.util.UUID

data class DebtorStatementLineItem(
    val id: UUID,
    val service_date: LocalDate,
    val item_id: UUID,
    val item_name: String?,
    val qty_milli: Long,
    val rate_paise: Long,
    val amount_paise: Long,
    val confirm_state: String
)

data class DebtorStatementPaymentItem(
    val id: UUID,
    val posted_at: Instant,
    val amount_paise: Long,
    val payment_method: String,
    val notes: String?
)

data class DebtorMonthlyStatement(
    val tenant_id: UUID,
    val debtor_id: UUID,
    val debtor_name: String,
    val debtor_phone: String?,
    val year_month: String,
    val start_date: LocalDate,
    val end_date: LocalDate,
    val opening_balance_paise: Long,
    val total_deliveries_paise: Long,
    val total_payments_paise: Long,
    val closing_balance_paise: Long,
    val deliveries: List<DebtorStatementLineItem>,
    val payments: List<DebtorStatementPaymentItem>,
    val formatted_text: String
)

data class TenantDebtorSummary(
    val debtor_id: UUID,
    val debtor_name: String,
    val debtor_phone: String?,
    val opening_balance_paise: Long,
    val deliveries_paise: Long,
    val payments_paise: Long,
    val closing_balance_paise: Long
)

data class TenantMonthlyReport(
    val tenant_id: UUID,
    val year_month: String,
    val start_date: LocalDate,
    val end_date: LocalDate,
    val total_debtors: Int,
    val total_opening_balance_paise: Long,
    val total_deliveries_paise: Long,
    val total_payments_paise: Long,
    val total_closing_balance_paise: Long,
    val debtors: List<TenantDebtorSummary>
)

data class DispatchStatementResponse(
    val statement: DebtorMonthlyStatement,
    val dispatched: Boolean,
    val dispatch_channel: String,
    val message: String
)
