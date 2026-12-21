package `in`.saajhakhata.app.network.model

import kotlinx.serialization.Serializable

@Serializable
data class InviteHelperRequest(
    val phone: String,
    val name: String? = null
)

@Serializable
data class HelperDto(
    val id: String,
    val tenant_id: String,
    val phone: String,
    val name: String? = null,
    val role: String,
    val status: String,
    val created_at: String? = null
)

@Serializable
data class UpdateTenantSettingsRequest(
    val helper_can_cash: Boolean? = null
)

@Serializable
data class TenantSettingsResponse(
    val tenant_id: String,
    val helper_can_cash: Boolean
)
