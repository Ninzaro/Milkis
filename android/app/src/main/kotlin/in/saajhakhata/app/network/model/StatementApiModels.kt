package `in`.saajhakhata.app.network.model

import kotlinx.serialization.Serializable

@Serializable
data class StatementLineItemDto(
    val id: String,
    val service_date: String,
    val item_id: String,
    val item_name: String? = null,
    val qty_milli: Long,
    val rate_paise: Long,
    val amount_paise: Long,
    val confirm_state: String
)

@Serializable
data class StatementPaymentItemDto(
    val id: String,
    val posted_at: String,
    val amount_paise: Long,
    val payment_method: String,
    val notes: String? = null
)

@Serializable
data class DebtorMonthlyStatementDto(
    val tenant_id: String,
    val debtor_id: String,
    val debtor_name: String,
    val debtor_phone: String? = null,
    val year_month: String,
    val start_date: String,
    val end_date: String,
    val opening_balance_paise: Long,
    val total_deliveries_paise: Long,
    val total_payments_paise: Long,
    val closing_balance_paise: Long,
    val deliveries: List<StatementLineItemDto> = emptyList(),
    val payments: List<StatementPaymentItemDto> = emptyList(),
    val formatted_text: String
)

@Serializable
data class TenantDebtorSummaryDto(
    val debtor_id: String,
    val debtor_name: String,
    val debtor_phone: String? = null,
    val opening_balance_paise: Long,
    val deliveries_paise: Long,
    val payments_paise: Long,
    val closing_balance_paise: Long
)

@Serializable
data class TenantMonthlyReportDto(
    val tenant_id: String,
    val year_month: String,
    val start_date: String,
    val end_date: String,
    val total_debtors: Int,
    val total_opening_balance_paise: Long,
    val total_deliveries_paise: Long,
    val total_payments_paise: Long,
    val total_closing_balance_paise: Long,
    val debtors: List<TenantDebtorSummaryDto> = emptyList()
)

@Serializable
data class DispatchStatementResponseDto(
    val statement: DebtorMonthlyStatementDto,
    val dispatched: Boolean,
    val dispatch_channel: String,
    val message: String
)
