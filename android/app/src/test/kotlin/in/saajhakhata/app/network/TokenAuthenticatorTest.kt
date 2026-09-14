package `in`.saajhakhata.app.network

import `in`.saajhakhata.app.network.api.AuthApiService
import `in`.saajhakhata.app.network.model.RefreshRequest
import `in`.saajhakhata.app.network.model.TokenResponse
import `in`.saajhakhata.app.session.SessionManager
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.sync.Mutex
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import retrofit2.Call

class TokenAuthenticatorTest {

    private val sessionManager = mockk<SessionManager>(relaxed = true)
    private val authApiService = mockk<AuthApiService>()
    private val testMutex = Mutex()

    private lateinit var authenticator: TokenAuthenticator

    @Before
    fun setUp() {
        authenticator = TokenAuthenticator(
            sessionManager = sessionManager,
            authApiServiceProvider = { authApiService },
            refreshMutex = testMutex
        )
    }

    @Test
    fun `authenticator returns null when retry limit reached`() {
        val request = Request.Builder().url("http://localhost/v1/route").build()
        val resp1 = Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(401).message("Unauthorized").build()
        val resp2 = Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(401).message("Unauthorized").priorResponse(resp1).build()
        val resp3 = Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(401).message("Unauthorized").priorResponse(resp2).build()

        val retryRequest = authenticator.authenticate(null, resp3)
        assertNull(retryRequest)
    }

    @Test
    fun `authenticator reuses new token if another concurrent request already refreshed`() {
        val failedRequest = Request.Builder()
            .url("http://localhost/v1/route")
            .header("Authorization", "Bearer old-expired-token")
            .build()
        val response = Response.Builder()
            .request(failedRequest)
            .protocol(Protocol.HTTP_1_1)
            .code(401)
            .message("Unauthorized")
            .build()

        // Another thread already refreshed and updated the token to 'new-rotated-token'
        every { sessionManager.getAccessToken() } returns "new-rotated-token"

        val retryRequest = authenticator.authenticate(null, response)

        assertNotNull(retryRequest)
        assertEquals("Bearer new-rotated-token", retryRequest!!.header("Authorization"))

        // Must NOT have invoked refresh API again
        verify(exactly = 0) { authApiService.refreshSync(any()) }
    }

    @Test
    fun `authenticator executes single-flight refresh and updates session`() {
        val failedRequest = Request.Builder()
            .url("http://localhost/v1/route")
            .header("Authorization", "Bearer stale-token")
            .build()
        val response = Response.Builder()
            .request(failedRequest)
            .protocol(Protocol.HTTP_1_1)
            .code(401)
            .message("Unauthorized")
            .build()

        every { sessionManager.getAccessToken() } returns "stale-token"
        every { sessionManager.getRefreshToken() } returns "valid-refresh-token"
        every { sessionManager.getDeviceId() } returns "device-123"

        val mockCall = mockk<Call<TokenResponse>>()
        val newTokens = TokenResponse(
            access_token = "brand-new-access-token",
            refresh_token = "brand-new-refresh-token"
        )
        every { mockCall.execute() } returns retrofit2.Response.success(newTokens)
        every {
            authApiService.refreshSync(
                RefreshRequest(refresh_token = "valid-refresh-token", device_id = "device-123")
            )
        } returns mockCall

        val retryRequest = authenticator.authenticate(null, response)

        assertNotNull(retryRequest)
        assertEquals("Bearer brand-new-access-token", retryRequest!!.header("Authorization"))

        coVerify {
            sessionManager.saveTokens(
                accessToken = "brand-new-access-token",
                refreshToken = "brand-new-refresh-token",
                roles = emptyList()
            )
        }
    }

    @Test
    fun `authenticator clears session on refresh token failure`() {
        val failedRequest = Request.Builder()
            .url("http://localhost/v1/route")
            .header("Authorization", "Bearer stale-token")
            .build()
        val response = Response.Builder()
            .request(failedRequest)
            .protocol(Protocol.HTTP_1_1)
            .code(401)
            .message("Unauthorized")
            .build()

        every { sessionManager.getAccessToken() } returns "stale-token"
        every { sessionManager.getRefreshToken() } returns "expired-refresh-token"
        every { sessionManager.getDeviceId() } returns "device-123"

        val mockCall = mockk<Call<TokenResponse>>()
        every { mockCall.execute() } returns retrofit2.Response.error(
            401,
            "{\"error\":\"INVALID_REFRESH_TOKEN\"}".toResponseBody()
        )
        every { authApiService.refreshSync(any()) } returns mockCall

        val retryRequest = authenticator.authenticate(null, response)

        assertNull(retryRequest)
        coVerify { sessionManager.clearSession() }
    }
}
