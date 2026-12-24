package `in`.saajhakhata.api.auth

import `in`.saajhakhata.security.auth.AuthService
import `in`.saajhakhata.security.auth.RefreshAuthResult
import `in`.saajhakhata.security.auth.VerifyAuthResult
import `in`.saajhakhata.security.jwt.RoleClaim
import `in`.saajhakhata.security.otp.OtpStartResult
import jakarta.servlet.http.HttpServletRequest
import jakarta.validation.Valid
import jakarta.validation.constraints.NotBlank
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

data class OtpStartRequest(
    @field:NotBlank(message = "phone is required")
    val phone: String,
    @field:NotBlank(message = "device_id is required")
    val device_id: String,
    val play_integrity_token: String? = null
)

data class OtpStartResponse(
    val status: String,
    val retry_after_seconds: Int
)

data class OtpVerifyRequest(
    @field:NotBlank(message = "phone is required")
    val phone: String,
    @field:NotBlank(message = "otp is required")
    val otp: String,
    @field:NotBlank(message = "device_id is required")
    val device_id: String
)

data class FirebaseVerifyRequest(
    @field:NotBlank(message = "id_token is required")
    val id_token: String,
    @field:NotBlank(message = "device_id is required")
    val device_id: String
)


data class TokenResponse(
    val access_token: String,
    val refresh_token: String,
    val token_type: String,
    val expires_in: Long,
    val roles: List<RoleClaim>
)

data class RefreshRequest(
    @field:NotBlank(message = "refresh_token is required")
    val refresh_token: String,
    @field:NotBlank(message = "device_id is required")
    val device_id: String
)

data class ErrorResponse(
    val error: String,
    val message: String
)

@RestController
@RequestMapping("/v1/auth")
class AuthController(
    private val authService: AuthService
) {

    @PostMapping("/otp/start")
    fun startOtp(
        @Valid @RequestBody req: OtpStartRequest,
        httpRequest: HttpServletRequest
    ): ResponseEntity<Any> {
        val clientIp = httpRequest.getHeader("X-Forwarded-For")?.split(",")?.firstOrNull()?.trim()
            ?: httpRequest.remoteAddr
            ?: "127.0.0.1"

        return when (val result = authService.startOtp(req.phone, req.device_id, clientIp, req.play_integrity_token)) {
            is OtpStartResult.Success -> ResponseEntity.ok(
                OtpStartResponse(
                    status = "OTP_SENT",
                    retry_after_seconds = result.retryAfterSeconds
                )
            )
            is OtpStartResult.InvalidPhone -> ResponseEntity.status(HttpStatus.BAD_REQUEST).body(
                ErrorResponse("INVALID_PHONE", "Invalid Indian mobile number; must match E.164 +91[6-9]\\d{9}")
            )
            is OtpStartResult.RateLimited -> ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).body(
                ErrorResponse("RATE_LIMITED", result.reason)
            )
            is OtpStartResult.IntegrityRequired -> ResponseEntity.status(HttpStatus.FORBIDDEN).body(
                ErrorResponse("INTEGRITY_REQUIRED", result.message)
            )
            is OtpStartResult.NotSent -> ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(
                ErrorResponse("OTP_NOT_SENT", "The code could not be sent")
            )
        }
    }

    @PostMapping("/otp/verify")
    fun verifyOtp(
        @Valid @RequestBody req: OtpVerifyRequest
    ): ResponseEntity<Any> {
        return when (val result = authService.verifyOtp(req.phone, req.otp, req.device_id)) {
            is VerifyAuthResult.Success -> ResponseEntity.ok(
                TokenResponse(
                    access_token = result.tokens.accessToken,
                    refresh_token = result.tokens.refreshToken,
                    token_type = result.tokens.tokenType,
                    expires_in = result.tokens.expiresInSeconds,
                    roles = result.tokens.roles
                )
            )
            is VerifyAuthResult.InvalidPhone -> ResponseEntity.status(HttpStatus.BAD_REQUEST).body(
                ErrorResponse("INVALID_PHONE", "Invalid Indian mobile number")
            )
            is VerifyAuthResult.InvalidOtp -> ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(
                ErrorResponse("INVALID_OTP", "Incorrect verification code")
            )
            is VerifyAuthResult.ExpiredOrNotFound -> ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(
                ErrorResponse("OTP_EXPIRED", "Verification code has expired or was not requested")
            )
        }
    }

    @PostMapping("/firebase/verify")
    fun verifyFirebaseToken(
        @Valid @RequestBody req: FirebaseVerifyRequest
    ): ResponseEntity<Any> {
        return when (val result = authService.verifyFirebaseToken(req.id_token, req.device_id)) {
            is VerifyAuthResult.Success -> ResponseEntity.ok(
                TokenResponse(
                    access_token = result.tokens.accessToken,
                    refresh_token = result.tokens.refreshToken,
                    token_type = result.tokens.tokenType,
                    expires_in = result.tokens.expiresInSeconds,
                    roles = result.tokens.roles
                )
            )
            is VerifyAuthResult.InvalidPhone -> ResponseEntity.status(HttpStatus.BAD_REQUEST).body(
                ErrorResponse("INVALID_PHONE", "Invalid Indian mobile number")
            )
            is VerifyAuthResult.InvalidOtp, is VerifyAuthResult.ExpiredOrNotFound -> ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(
                ErrorResponse("INVALID_FIREBASE_TOKEN", "Firebase ID token is invalid, expired, or unverified")
            )
        }
    }

    @PostMapping("/refresh")
    fun refresh(
        @Valid @RequestBody req: RefreshRequest
    ): ResponseEntity<Any> {
        return when (val result = authService.refreshToken(req.refresh_token, req.device_id)) {
            is RefreshAuthResult.Success -> ResponseEntity.ok(
                TokenResponse(
                    access_token = result.tokens.accessToken,
                    refresh_token = result.tokens.refreshToken,
                    token_type = result.tokens.tokenType,
                    expires_in = result.tokens.expiresInSeconds,
                    roles = result.tokens.roles
                )
            )
            is RefreshAuthResult.ReuseDetected -> ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(
                ErrorResponse("TOKEN_REUSE_DETECTED", "Refresh token was already used; token family revoked")
            )
            is RefreshAuthResult.InvalidOrExpired -> ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(
                ErrorResponse("INVALID_REFRESH_TOKEN", "Refresh token is invalid or expired")
            )
        }
    }
}
