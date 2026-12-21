package `in`.saajhakhata.app.network.model

import kotlinx.serialization.Serializable

@Serializable
data class RegisterFcmTokenRequest(
    val device_id: String,
    val fcm_token: String
)

@Serializable
data class RegisterFcmTokenResponse(
    val status: String,
    val device_id: String
)
