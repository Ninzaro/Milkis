package `in`.saajhakhata.api.sync

import com.fasterxml.jackson.databind.JsonNode
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

data class MutationDto(
    val client_uuid: UUID,
    val mutation_type: String,
    val service_date: LocalDate? = null,
    val payload: JsonNode
)

data class PushRequest(
    val mutations: List<MutationDto> = emptyList()
)

data class MutationResult(
    val client_uuid: UUID,
    val result: String, // APPLIED | DUPLICATE | CONFLICT | REJECTED
    val server_id: UUID? = null,
    val new_row_version: Int? = null,
    val conflict_rule: String? = null,
    val superseded_id: UUID? = null,
    val ist_service_date: LocalDate? = null,
    val confirm_state: String? = null,
    val amount_paise: Long? = null,
    val rate_paise: Long? = null,
    val error_code: String? = null,
    val message: String? = null
)

data class PushResponse(
    val results: List<MutationResult>,
    val server_time: Instant,
    val ist_today: LocalDate,
    val tenant_rev: Long
)

data class SyncEventDto(
    val rev: Long,
    val debtor_id: UUID? = null,
    val visibility: String,
    val op: String,
    val payload: Any,
    val row_pk: UUID = UUID.randomUUID(),
    val created_at: Instant = Instant.now()
)

data class PullResponse(
    val events: List<SyncEventDto>,
    val latest_rev: Long,
    val has_more: Boolean
)

data class EntryActualPayload(
    val debtor_id: UUID,
    val item_id: UUID,
    val service_date: LocalDate,
    val qty_milli: Long,
    val rate_paise: Long? = null,
    val amount_paise: Long? = null
)

data class EntryConfirmPayload(
    val entry_id: UUID,
    val qty_milli: Long? = null
)

data class EntryDisputePayload(
    val entry_id: UUID,
    val reason: String? = null
)

data class EntryVoidPayload(
    val entry_id: UUID, // the entry's id, or its client_uuid if the phone has not synced it yet
    val service_date: LocalDate
)

data class DebtorDeletePayload(
    val debtor_id: UUID
)

data class SkipUpsertPayload(
    val debtor_id: UUID,
    val from_date: LocalDate,
    val to_date: LocalDate,
    val note: String? = null
)

data class SkipDeletePayload(
    val debtor_id: UUID,
    val skip_id: UUID
)

data class IntentDeletePayload(
    val debtor_id: UUID,
    val item_id: UUID,
    val service_date: LocalDate
)

data class IntentUpsertPayload(
    val debtor_id: UUID,
    val item_id: UUID,
    val service_date: LocalDate,
    val qty_milli: Long
)

data class PaymentCashPayload(
    val debtor_id: UUID,
    val amount_paise: Long,
    val collected_at: Instant? = null,
    val note: String? = null
)

data class DebtorCreatePayload(
    val name: String,
    val phone: String,
    val route_seq: Int = 0,
    val address: String? = null,
    val notes: String? = null
)

data class ItemSnapshotDto(
    val id: UUID,
    val sku: String,
    val name: String,
    val unit_code: String,
    val step_milli: Long,
    val max_qty_milli: Long,
    val default_rate_paise: Long
)

data class DebtorSnapshotDto(
    val id: UUID,
    val name: String,
    val route_seq: Int,
    val phone: String? = null,
    val address: String? = null,
    val balance_paise: Long = 0
)

data class EntrySnapshotDto(
    val id: UUID,
    val debtor_id: UUID,
    val item_id: UUID,
    val service_date: LocalDate,
    val qty_milli: Long,
    val rate_paise: Long,
    val amount_paise: Long,
    val confirm_state: String,
    val recorder_user_id: UUID,
    val recorder_role: String,
    val row_version: Int
)

data class PaymentSnapshotDto(
    val id: UUID,
    val debtor_id: UUID,
    val amount_paise: Long,
    val status: String,
    val method: String,
    val note: String? = null,
    val posted_at: Instant? = null
)

data class SnapshotResponse(
    val tenant_id: UUID,
    val sync_rev: Long,
    val server_time: Instant,
    val ist_today: LocalDate,
    val items: List<ItemSnapshotDto>,
    val debtors: List<DebtorSnapshotDto>,
    val entries: List<EntrySnapshotDto>,
    val payments: List<PaymentSnapshotDto>,
    val skips: List<SkipSnapshotDto>,
    val intents: List<IntentSnapshotDto>
)

/** A holiday: no delivery from from_date to to_date. */
data class SkipSnapshotDto(
    val id: UUID,
    val debtor_id: UUID,
    val from_date: LocalDate,
    val to_date: LocalDate,
    val note: String?
)

/** What a home wants on one day, instead of its usual quantity. */
data class IntentSnapshotDto(
    val id: UUID,
    val debtor_id: UUID,
    val item_id: UUID,
    val service_date: LocalDate,
    val qty_milli: Long
)
