package `in`.saajhakhata.app.network.model

import kotlinx.serialization.Serializable

@Serializable
data class ItemResponse(
    val id: String,
    val tenant_id: String,
    val sku: String,
    val name: String,
    val unit_code: String,
    val step_milli: Long,
    val max_qty_milli: Long = 1_000_000_000L,
    val always_on_route: Boolean = false,
    val aliases: List<String> = emptyList(),
    val qty_precision: Int = 0,
    val default_rate_paise: Long
)

@Serializable
data class CreateItemRequest(
    val sku: String,
    val name: String,
    val unit_code: String,
    val step_milli: Long = 1000L,
    val max_qty_milli: Long = 1_000_000_000L,
    val always_on_route: Boolean = false,
    val aliases: List<String> = emptyList(),
    val qty_precision: Int = 0,
    val default_rate_paise: Long
)

@Serializable
data class UpdateItemRequest(
    val name: String,
    val step_milli: Long = 1000L,
    val max_qty_milli: Long = 1_000_000_000L,
    val always_on_route: Boolean = false,
    val aliases: List<String> = emptyList(),
    val qty_precision: Int = 0,
    val default_rate_paise: Long
)
