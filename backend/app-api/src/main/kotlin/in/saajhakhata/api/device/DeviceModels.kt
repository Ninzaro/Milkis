package `in`.saajhakhata.api.device

import jakarta.validation.constraints.NotBlank

data class RegisterFcmTokenRequest(
    @field:NotBlank(message = "device_id is required")
    val device_id: String,
    @field:NotBlank(message = "fcm_token is required")
    val fcm_token: String
)

data class RegisterFcmTokenResponse(
    val status: String,
    val device_id: String
)
