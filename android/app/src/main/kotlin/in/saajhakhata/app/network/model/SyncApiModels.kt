package `in`.saajhakhata.app.network.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

@Serializable
data class PushRequest(
    val mutations: List<MutationDto> = emptyList()
)

@Serializable
data class MutationDto(
    val client_uuid: String,
    val mutation_type: String,
    val service_date: String? = null,
    val payload: JsonElement
)

@Serializable
data class MutationResultDto(
    val client_uuid: String,
    val result: String, // APPLIED | DUPLICATE | CONFLICT | REJECTED
    val server_id: String? = null,
    val new_row_version: Int? = null,
    val conflict_rule: String? = null,
    val superseded_id: String? = null,
    val ist_service_date: String? = null,
    val confirm_state: String? = null,
    val amount_paise: Long? = null,
    val rate_paise: Long? = null,
    val error_code: String? = null,
    val message: String? = null
)

@Serializable
data class PushResponse(
    val results: List<MutationResultDto>,
    val server_time: String,
    val ist_today: String,
    val tenant_rev: Long
)

@Serializable
data class SyncEventDto(
    val rev: Long,
    val debtor_id: String? = null,
    val visibility: String,
    val op: String,
    val payload: JsonElement,
    val row_pk: String? = null,
    val created_at: String? = null
)

@Serializable
data class PullResponse(
    val events: List<SyncEventDto>,
    val latest_rev: Long,
    val has_more: Boolean
)

@Serializable
data class ItemSnapshotDto(
    val id: String,
    val sku: String,
    val name: String,
    val unit_code: String,
    val step_milli: Long,
    val max_qty_milli: Long? = null,
    val default_rate_paise: Long
)

@Serializable
data class DebtorSnapshotDto(
    val id: String,
    val name: String,
    val route_seq: Int,
    val phone: String? = null,
    val address: String? = null,
    val balance_paise: Long = 0L
)

@Serializable
data class EntrySnapshotDto(
    val id: String,
    val debtor_id: String,
    val item_id: String,
    val service_date: String,
    val qty_milli: Long,
    val rate_paise: Long,
    val amount_paise: Long,
    val confirm_state: String,
    val recorder_user_id: String,
    val recorder_role: String,
    val row_version: Int
)

@Serializable
data class PaymentSnapshotDto(
    val id: String,
    val debtor_id: String,
    val amount_paise: Long,
    val status: String,
    val method: String,
    val note: String? = null,
    val posted_at: String? = null
)

@Serializable
data class SnapshotResponse(
    val tenant_id: String,
    val sync_rev: Long,
    val server_time: String,
    val ist_today: String,
    val items: List<ItemSnapshotDto>,
    val debtors: List<DebtorSnapshotDto>,
    val entries: List<EntrySnapshotDto>,
    val payments: List<PaymentSnapshotDto> = emptyList(),
    val skips: List<SkipSnapshotDto> = emptyList(),
    val intents: List<IntentSnapshotDto> = emptyList()
)

@Serializable
data class SkipSnapshotDto(
    val id: String,
    val debtor_id: String,
    val from_date: String,
    val to_date: String
)

@Serializable
data class IntentSnapshotDto(
    val debtor_id: String,
    val item_id: String,
    val service_date: String,
    val qty_milli: Long
)

@Serializable
data class RouteStopItemDto(
    val item_id: String,
    val name: String,
    val sku: String,
    val unit_code: String,
    val step_milli: Long,
    val max_qty_milli: Long = 1000000000L,
    val rate_paise: Long,
    val suggested_qty_milli: Long,
    val flag: String, // "DEFAULT", "INTENT", "SKIP"
    val actual_entry_id: String? = null,
    val actual_qty_milli: Long? = null,
    val actual_amount_paise: Long? = null,
    val confirm_state: String? = null
)

@Serializable
data class RouteStopDto(
    val debtor_id: String,
    val name: String,
    val route_seq: Int,
    val phone: String? = null,
    val address: String? = null,
    val notes: String? = null,
    val is_skipped: Boolean = false,
    val skip_note: String? = null,
    val items: List<RouteStopItemDto> = emptyList()
)

@Serializable
data class RouteResponseDto(
    val service_date: String,
    val stops: List<RouteStopDto> = emptyList(),
    val total_doors: Int = 0,
    val recorded_doors: Int = 0,
    val pending_doors: Int = 0,
    val skip_doors: Int = 0
)
