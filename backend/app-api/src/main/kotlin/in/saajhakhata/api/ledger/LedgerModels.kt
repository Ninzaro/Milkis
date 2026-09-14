package `in`.saajhakhata.api.ledger

import java.time.Instant
import java.time.LocalDate
import java.util.UUID

data class ConfirmEntryRequest(
    val qty_milli: Long? = null
)

data class ConfirmEntryResponse(
    val entry_id: UUID,
    val confirm_state: String,
    val confirmed: Boolean,
    val intent_created: Boolean = false
)

data class DisputeEntryRequest(
    val reason: String? = null
)

data class DisputeEntryResponse(
    val entry_id: UUID,
    val confirm_state: String,
    val dispute_count: Int
)

data class ResolveDisputeRequest(
    val action: String // "accept" | "reject"
)

data class ResolveDisputeResponse(
    val entry_id: UUID,
    val confirm_state: String,
    val confirmed_via: String? = null
)

data class CorrectEntryRequest(
    val qty_milli: Long
)

data class CorrectEntryResponse(
    val old_entry_id: UUID,
    val new_entry_id: UUID,
    val confirm_state: String,
    val qty_milli: Long,
    val rate_paise: Long,
    val amount_paise: Long
)

data class TakeoverEntryRequest(
    val keep: String, // "mine" | "theirs"
    val qty_milli: Long? = null
)

data class TakeoverEntryResponse(
    val entry_id: UUID,
    val keep: String,
    val live_entry_id: UUID,
    val confirm_state: String,
    val amount_paise: Long? = null
)

data class CreateSkipRequest(
    val from_date: LocalDate,
    val to_date: LocalDate,
    val note: String? = null
)

data class SkipResponse(
    val id: UUID,
    val tenant_id: UUID,
    val debtor_id: UUID,
    val from_date: LocalDate,
    val to_date: LocalDate,
    val note: String? = null,
    val created_by: UUID,
    val created_at: Instant
)

data class CreateIntentRequest(
    val item_id: UUID,
    val service_date: LocalDate,
    val qty_milli: Long
)

data class IntentResponse(
    val id: UUID,
    val tenant_id: UUID,
    val debtor_id: UUID,
    val item_id: UUID,
    val service_date: LocalDate,
    val qty_milli: Long,
    val source: String,
    val created_at: Instant
)

data class LedgerEntryDto(
    val id: UUID,
    val debtor_id: UUID,
    val item_id: UUID,
    val service_date: LocalDate,
    val qty_milli: Long,
    val rate_paise: Long,
    val amount_paise: Long,
    val confirm_state: String,
    val auto_confirm_at: Instant,
    val dispute_until: Instant,
    val confirmed_via: String? = null,
    val dispute_count: Int,
    val supersedes_id: UUID? = null,
    val recorder_user_id: UUID,
    val recorder_role: String,
    val row_version: Int,
    val created_at: Instant
)

data class DebtorLedgerResponse(
    val debtor_id: UUID,
    val balance_paise: Long,
    val entries: List<LedgerEntryDto>
)
