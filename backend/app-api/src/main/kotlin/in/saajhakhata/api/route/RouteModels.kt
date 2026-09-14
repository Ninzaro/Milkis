package `in`.saajhakhata.api.route

import java.time.LocalDate
import java.util.UUID

data class RouteResponse(
    val service_date: LocalDate,
    val stops: List<RouteStopDto>,
    val total_doors: Int,
    val recorded_doors: Int,
    val pending_doors: Int,
    val skip_doors: Int
)

data class RouteStopDto(
    val debtor_id: UUID,
    val name: String,
    val route_seq: Int,
    val phone: String? = null,
    val address: String? = null,
    val notes: String? = null,
    val is_skipped: Boolean = false,
    val skip_note: String? = null,
    val items: List<RouteStopItemDto>
)

data class RouteStopItemDto(
    val item_id: UUID,
    val name: String,
    val sku: String,
    val unit_code: String,
    val step_milli: Long,
    val max_qty_milli: Long,
    val rate_paise: Long,
    val suggested_qty_milli: Long,
    val flag: String, // "DEFAULT", "INTENT", "SKIP"
    val actual_entry_id: UUID? = null,
    val actual_qty_milli: Long? = null,
    val actual_amount_paise: Long? = null,
    val confirm_state: String? = null
)
