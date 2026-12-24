package `in`.saajhakhata.app.network.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class FirebaseVerifyRequest(
    val id_token: String,
    val device_id: String
)


@Serializable
data class RoleClaimDto(
    val tenant_id: String,
    val role: String,
    val debtor_id: String? = null
)

@Serializable
data class TokenResponse(
    val access_token: String,
    val refresh_token: String,
    val token_type: String = "Bearer",
    val expires_in: Long = 900,
    val roles: List<RoleClaimDto> = emptyList()
)

@Serializable
data class RefreshRequest(
    val refresh_token: String,
    val device_id: String
)

@Serializable
data class MeResponse(
    val user_id: String,
    val phone: String? = null,
    val roles: List<RoleClaimDto> = emptyList()
)

@Serializable
data class ErrorResponse(
    val error: String,
    val message: String
)

@Serializable
data class CreateTenantRequest(
    val name: String,
    val vertical: String = "milk"
)

@Serializable
data class TenantResponse(
    val id: String,
    val name: String,
    val vertical: String,
    val role: String,
    val access_token: String
)

@Serializable
data class RedeemLinkRequest(
    val code: String,
    val device_id: String
)

@Serializable
data class AcceptLinkRequest(
    val code: String
)

@Serializable
data class JoinedResponse(
    val access_token: String,
    val refresh_token: String? = null, // null when the phone keeps the one it has
    val roles: List<RoleClaimDto>,
    val joined: RoleClaimDto
)
