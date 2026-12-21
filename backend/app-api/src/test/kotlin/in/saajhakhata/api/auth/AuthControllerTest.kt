package `in`.saajhakhata.api.auth

import `in`.saajhakhata.security.auth.AuthService
import `in`.saajhakhata.security.auth.RefreshAuthResult
import `in`.saajhakhata.security.auth.VerifyAuthResult
import `in`.saajhakhata.security.jwt.AuthTokens
import `in`.saajhakhata.security.jwt.RoleClaim
import `in`.saajhakhata.security.otp.OtpStartResult
import com.fasterxml.jackson.databind.ObjectMapper
import org.junit.jupiter.api.Test
import org.mockito.BDDMockito.given
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.http.MediaType
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import `in`.saajhakhata.api.BaseApiTest
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status

class AuthControllerTest : BaseApiTest() {

    @Autowired
    private lateinit var mockMvc: MockMvc

    @Autowired
    private lateinit var objectMapper: ObjectMapper

    @MockitoBean
    private lateinit var authService: AuthService

    @Test
    fun `startOtp with valid mobile returns 200 OTP_SENT`() {
        given(authService.startOtp("+919876543210", "device-test", "127.0.0.1", null))
            .willReturn(OtpStartResult.Success(60))

        val req = OtpStartRequest(
            phone = "+919876543210",
            device_id = "device-test"
        )

        mockMvc.perform(
            post("/v1/auth/otp/start")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(req))
        ).andExpect(status().isOk)
            .andExpect(jsonPath("$.status").value("OTP_SENT"))
            .andExpect(jsonPath("$.retry_after_seconds").value(60))
    }

    @Test
    fun `startOtp with invalid phone returns 400 INVALID_PHONE`() {
        given(authService.startOtp("0112345678", "device-test", "127.0.0.1", null))
            .willReturn(OtpStartResult.InvalidPhone)

        val req = OtpStartRequest(
            phone = "0112345678",
            device_id = "device-test"
        )

        mockMvc.perform(
            post("/v1/auth/otp/start")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(req))
        ).andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.error").value("INVALID_PHONE"))
    }

    @Test
    fun `verifyOtp with valid code returns tokens and roles`() {
        val tokens = AuthTokens(
            accessToken = "mock-access-token",
            refreshToken = "mock-refresh-token",
            roles = listOf(RoleClaim(tenant_id = "tenant-1", role = "OWNER"))
        )

        given(authService.verifyOtp("+919876543210", "123456", "device-test"))
            .willReturn(VerifyAuthResult.Success(tokens))

        val req = OtpVerifyRequest(
            phone = "+919876543210",
            otp = "123456",
            device_id = "device-test"
        )

        mockMvc.perform(
            post("/v1/auth/otp/verify")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(req))
        ).andExpect(status().isOk)
            .andExpect(jsonPath("$.access_token").value("mock-access-token"))
            .andExpect(jsonPath("$.refresh_token").value("mock-refresh-token"))
            .andExpect(jsonPath("$.roles[0].role").value("OWNER"))
    }

    @Test
    fun `verifyOtp with incorrect code returns 401 INVALID_OTP`() {
        given(authService.verifyOtp("+919876543210", "000000", "device-test"))
            .willReturn(VerifyAuthResult.InvalidOtp)

        val req = OtpVerifyRequest(
            phone = "+919876543210",
            otp = "000000",
            device_id = "device-test"
        )

        mockMvc.perform(
            post("/v1/auth/otp/verify")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(req))
        ).andExpect(status().isUnauthorized)
            .andExpect(jsonPath("$.error").value("INVALID_OTP"))
    }

    @Test
    fun `refresh with valid token returns new rotated tokens`() {
        val tokens = AuthTokens(
            accessToken = "new-access-token",
            refreshToken = "new-refresh-token",
            roles = listOf(RoleClaim(tenant_id = "tenant-1", role = "OWNER"))
        )

        given(authService.refreshToken("old-refresh-token", "device-test"))
            .willReturn(RefreshAuthResult.Success(tokens))

        val req = RefreshRequest(
            refresh_token = "old-refresh-token",
            device_id = "device-test"
        )

        mockMvc.perform(
            post("/v1/auth/refresh")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(req))
        ).andExpect(status().isOk)
            .andExpect(jsonPath("$.access_token").value("new-access-token"))
            .andExpect(jsonPath("$.refresh_token").value("new-refresh-token"))
    }

    @Test
    fun `refresh with reused token returns 401 TOKEN_REUSE_DETECTED`() {
        given(authService.refreshToken("reused-token", "device-test"))
            .willReturn(RefreshAuthResult.ReuseDetected)

        val req = RefreshRequest(
            refresh_token = "reused-token",
            device_id = "device-test"
        )

        mockMvc.perform(
            post("/v1/auth/refresh")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(req))
        ).andExpect(status().isUnauthorized)
            .andExpect(jsonPath("$.error").value("TOKEN_REUSE_DETECTED"))
    }

    @Test
    fun `verifyFirebaseToken with valid token returns tokens and roles`() {
        val tokens = AuthTokens(
            accessToken = "mock-firebase-access-token",
            refreshToken = "mock-firebase-refresh-token",
            roles = listOf(RoleClaim(tenant_id = "tenant-1", role = "OWNER"))
        )

        given(authService.verifyFirebaseToken("valid-firebase-id-token", "device-test"))
            .willReturn(VerifyAuthResult.Success(tokens))

        val req = FirebaseVerifyRequest(
            id_token = "valid-firebase-id-token",
            device_id = "device-test"
        )

        mockMvc.perform(
            post("/v1/auth/firebase/verify")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(req))
        ).andExpect(status().isOk)
            .andExpect(jsonPath("$.access_token").value("mock-firebase-access-token"))
            .andExpect(jsonPath("$.refresh_token").value("mock-firebase-refresh-token"))
            .andExpect(jsonPath("$.roles[0].role").value("OWNER"))
    }

    @Test
    fun `verifyFirebaseToken with invalid token returns 401 INVALID_FIREBASE_TOKEN`() {
        given(authService.verifyFirebaseToken("invalid-token", "device-test"))
            .willReturn(VerifyAuthResult.InvalidOtp)

        val req = FirebaseVerifyRequest(
            id_token = "invalid-token",
            device_id = "device-test"
        )

        mockMvc.perform(
            post("/v1/auth/firebase/verify")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(req))
        ).andExpect(status().isUnauthorized)
            .andExpect(jsonPath("$.error").value("INVALID_FIREBASE_TOKEN"))
    }
}

