package `in`.saajhakhata.app.auth

import `in`.saajhakhata.app.network.api.AuthApiService
import `in`.saajhakhata.app.network.model.MeResponse
import `in`.saajhakhata.app.network.model.OtpStartRequest
import `in`.saajhakhata.app.network.model.OtpStartResponse
import `in`.saajhakhata.app.network.model.OtpVerifyRequest
import `in`.saajhakhata.app.network.model.RoleClaimDto
import `in`.saajhakhata.app.network.model.TokenResponse
import `in`.saajhakhata.app.session.SessionData
import `in`.saajhakhata.app.session.SessionManager
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.Response

@OptIn(ExperimentalCoroutinesApi::class)
class AuthViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private val authApiService = mockk<AuthApiService>()
    private val sessionManager = mockk<SessionManager>(relaxed = true)

    private lateinit var viewModel: AuthViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        every { sessionManager.getDeviceId() } returns "test-device-uuid"
        every { sessionManager.getSession() } returns SessionData(deviceId = "test-device-uuid")
        viewModel = AuthViewModel(authApiService, sessionManager)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `phone number filtering and validation`() {
        // Non-digits are stripped
        viewModel.onPhoneChanged("98a-76 54 321")
        assertEquals("987654321", viewModel.uiState.value.phone)
        assertFalse(viewModel.uiState.value.isPhoneValid)

        // Valid 10-digit starting with 6-9
        viewModel.onPhoneChanged("9876543210")
        assertEquals("9876543210", viewModel.uiState.value.phone)
        assertEquals("+919876543210", viewModel.uiState.value.e164Phone)
        assertTrue(viewModel.uiState.value.isPhoneValid)

        // Invalid: Starts with 5
        viewModel.onPhoneChanged("5876543210")
        assertFalse(viewModel.uiState.value.isPhoneValid)
    }

    @Test
    fun `sendOtp success updates screen to OtpVerify and sets timer`() = runTest(testDispatcher) {
        viewModel.onPhoneChanged("9876543210")

        coEvery {
            authApiService.startOtp(
                OtpStartRequest(phone = "+919876543210", device_id = "test-device-uuid")
            )
        } returns Response.success(OtpStartResponse(status = "OTP_SENT", retry_after_seconds = 30))

        viewModel.sendOtp()
        testScheduler.runCurrent()

        val state = viewModel.uiState.value
        assertEquals(AuthScreen.OtpVerify, state.currentScreen)
        assertTrue(state.isOtpSent)
        assertEquals(30, state.retryAfterSeconds)
        assertNull(state.errorMessage)

        // Advance 5 seconds of countdown
        testScheduler.advanceTimeBy(5000)
        testScheduler.runCurrent()
        assertEquals(25, viewModel.uiState.value.retryAfterSeconds)
    }

    @Test
    fun `sendOtp rate limited sets error message`() = runTest(testDispatcher) {
        viewModel.onPhoneChanged("9876543210")

        coEvery {
            authApiService.startOtp(any())
        } returns Response.error(429, "{\"error\":\"RATE_LIMITED\"}".toResponseBody())

        viewModel.sendOtp()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(AuthScreen.PhoneInput, state.currentScreen)
        assertFalse(state.isOtpSent)
        assertNotNull(state.errorMessage)
        assertTrue(state.errorMessage!!.contains("Too many OTP requests"))
    }

    @Test
    fun `verifyOtp success saves tokens and fetches me profile`() = runTest(testDispatcher) {
        viewModel.onPhoneChanged("9876543210")
        viewModel.onOtpChanged("123456")

        val tokenResp = TokenResponse(
            access_token = "mock-access-token",
            refresh_token = "mock-refresh-token",
            roles = listOf(RoleClaimDto(tenant_id = "tenant-1", role = "OWNER"))
        )
        val meResp = MeResponse(
            user_id = "user-1",
            phone = "+919876543210",
            roles = listOf(RoleClaimDto(tenant_id = "tenant-1", role = "OWNER"))
        )

        coEvery {
            authApiService.verifyOtp(
                OtpVerifyRequest(phone = "+919876543210", otp = "123456", device_id = "test-device-uuid")
            )
        } returns Response.success(tokenResp)

        coEvery { authApiService.getMe() } returns Response.success(meResp)

        var onSuccessCalled = false
        viewModel.verifyOtp {
            onSuccessCalled = true
        }
        advanceUntilIdle()

        assertTrue(onSuccessCalled)
        assertTrue(viewModel.uiState.value.isAuthenticated)
        assertNull(viewModel.uiState.value.errorMessage)

        coVerify {
            sessionManager.saveTokens(
                accessToken = "mock-access-token",
                refreshToken = "mock-refresh-token",
                roles = tokenResp.roles
            )
        }
        coVerify {
            sessionManager.saveUserProfile(
                userId = "user-1",
                phone = "+919876543210",
                roles = meResp.roles
            )
        }
    }

    @Test
    fun `verifyOtp failure displays error message`() = runTest(testDispatcher) {
        viewModel.onPhoneChanged("9876543210")
        viewModel.onOtpChanged("000000")

        coEvery {
            authApiService.verifyOtp(any())
        } returns Response.error(401, "{\"error\":\"INVALID_OTP\"}".toResponseBody())

        viewModel.verifyOtp()
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isAuthenticated)
        assertNotNull(viewModel.uiState.value.errorMessage)
        assertTrue(viewModel.uiState.value.errorMessage!!.contains("Invalid OTP"))
    }

    @Test
    fun `verifyFirebaseToken success saves tokens and authenticates`() = runTest(testDispatcher) {
        val tokenResp = TokenResponse(
            access_token = "mock-firebase-jwt",
            refresh_token = "mock-firebase-refresh",
            roles = listOf(RoleClaimDto(tenant_id = "tenant-fb", role = "OWNER"))
        )
        val meResp = MeResponse(
            user_id = "user-fb",
            phone = "+919876543210",
            roles = listOf(RoleClaimDto(tenant_id = "tenant-fb", role = "OWNER"))
        )

        coEvery {
            authApiService.verifyFirebaseToken(any())
        } returns Response.success(tokenResp)

        coEvery {
            authApiService.getMe()
        } returns Response.success(meResp)

        var sessionCallbackCalled = false
        viewModel.verifyFirebaseToken("firebase-id-token-test") {
            sessionCallbackCalled = true
        }
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue(state.isAuthenticated)
        assertNull(state.errorMessage)
        assertTrue(sessionCallbackCalled)

        coVerify {
            sessionManager.saveTokens(
                accessToken = "mock-firebase-jwt",
                refreshToken = "mock-firebase-refresh",
                roles = tokenResp.roles
            )
        }
        coVerify {
            sessionManager.saveUserProfile(
                userId = "user-fb",
                phone = "+919876543210",
                roles = meResp.roles
            )
        }
    }

    @Test
    fun `verifyFirebaseToken failure displays error message`() = runTest(testDispatcher) {
        coEvery {
            authApiService.verifyFirebaseToken(any())
        } returns Response.error(401, "{\"error\":\"INVALID_FIREBASE_TOKEN\"}".toResponseBody())

        viewModel.verifyFirebaseToken("bad-firebase-token")
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isAuthenticated)
        assertNotNull(viewModel.uiState.value.errorMessage)
        assertTrue(viewModel.uiState.value.errorMessage!!.contains("Invalid verification"))
    }
}

