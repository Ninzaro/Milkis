package `in`.saajhakhata.app.auth

import `in`.saajhakhata.app.R
import `in`.saajhakhata.app.network.api.AuthApiService
import `in`.saajhakhata.app.network.model.AcceptLinkRequest
import `in`.saajhakhata.app.network.model.FirebaseVerifyRequest
import `in`.saajhakhata.app.network.model.JoinedResponse
import `in`.saajhakhata.app.network.model.RedeemLinkRequest
import `in`.saajhakhata.app.network.model.RefreshRequest
import `in`.saajhakhata.app.network.model.RoleClaimDto
import `in`.saajhakhata.app.network.model.TenantResponse
import `in`.saajhakhata.app.network.model.TokenResponse
import `in`.saajhakhata.app.session.SessionData
import `in`.saajhakhata.app.session.SessionManager
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import java.io.IOException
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
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import retrofit2.Response

@OptIn(ExperimentalCoroutinesApi::class)
class AuthViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val api = mockk<AuthApiService>()
    private val sessions = mockk<SessionManager>(relaxed = true)
    private lateinit var viewModel: AuthViewModel

    private val owner = RoleClaimDto("dairy-1", "OWNER")
    private val home = RoleClaimDto("dairy-2", "HOUSEHOLD", "home-1")

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        every { sessions.getDeviceId() } returns "device-1"
        every { sessions.getRefreshToken() } returns "refresh-1"
        loggedIn(false)
        viewModel = AuthViewModel(api, sessions)
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun loggedIn(yes: Boolean) = every { sessions.getSession() } returns
        SessionData(deviceId = "device-1", accessToken = "a".takeIf { yes }, refreshToken = "r".takeIf { yes })

    private fun <T> refused(code: Int): Response<T> = Response.error(code, "{}".toResponseBody())

    @Test
    fun `an owner with a dairy goes straight to it, not to a home he also has`() = runTest(dispatcher) {
        coEvery { api.verifyFirebaseToken(FirebaseVerifyRequest("google", "device-1")) } returns
            Response.success(TokenResponse("access", "refresh", roles = listOf(home, owner)))

        viewModel.onGoogleSignIn("google", "Ramesh")
        advanceUntilIdle()

        coVerify { sessions.saveTokens("access", "refresh", listOf(home, owner)) }
        coVerify { sessions.setActiveRoleAndTenant("OWNER", "dairy-1", null) }
        assertNull(viewModel.uiState.value.error)
    }

    @Test
    fun `a new owner is asked for the dairy's name and nothing is invented for him`() = runTest(dispatcher) {
        coEvery { api.verifyFirebaseToken(any()) } returns Response.success(TokenResponse("access", "refresh"))

        viewModel.onGoogleSignIn("google", "Ramesh")
        advanceUntilIdle()

        assertEquals("Ramesh", viewModel.uiState.value.ownerName)
        coVerify(exactly = 0) { api.createTenant(any()) }
        coVerify(exactly = 0) { sessions.setActiveRoleAndTenant(any(), any(), any()) }
    }

    @Test
    fun `a refused google login and a missing connection are told apart`() = runTest(dispatcher) {
        coEvery { api.verifyFirebaseToken(any()) } returns refused(401)
        viewModel.onGoogleSignIn("google", null)
        advanceUntilIdle()
        assertEquals(R.string.error_google_login, viewModel.uiState.value.error)
        coVerify(exactly = 0) { sessions.saveTokens(any(), any(), any()) }

        coEvery { api.verifyFirebaseToken(any()) } throws IOException()
        viewModel.onGoogleSignIn("google", null)
        advanceUntilIdle()
        assertEquals(R.string.error_no_internet, viewModel.uiState.value.error)
        assertFalse(viewModel.uiState.value.isLoading)
    }

    @Test
    fun `trying again after a lost answer does not open a second dairy`() = runTest(dispatcher) {
        coEvery { api.createTenant(any()) } throws IOException()
        viewModel.createDairy("Ramesh Dairy")
        advanceUntilIdle()
        assertEquals(R.string.error_no_internet, viewModel.uiState.value.error)
        coVerify(exactly = 0) { sessions.setActiveRoleAndTenant(any(), any(), any()) }

        coEvery { api.refresh(RefreshRequest("refresh-1", "device-1")) } returns
            Response.success(TokenResponse("access-2", "refresh-2", roles = listOf(owner)))
        viewModel.createDairy("Ramesh Dairy")
        advanceUntilIdle()

        coVerify(exactly = 1) { api.createTenant(any()) }
        coVerify { sessions.setActiveRoleAndTenant("OWNER", "dairy-1", null) }
    }

    @Test
    fun `a new dairy is opened with its own token`() = runTest(dispatcher) {
        coEvery { api.createTenant(match { it.name == "Ramesh Dairy" }) } returns
            Response.success(TenantResponse("dairy-1", "Ramesh Dairy", "milk", "OWNER", "owner-access"))

        viewModel.createDairy(" Ramesh Dairy ")
        advanceUntilIdle()

        coVerify { sessions.saveTokens("owner-access", "refresh-1", listOf(owner)) }
        coVerify { sessions.setActiveRoleAndTenant("OWNER", "dairy-1", null) }
    }

    @Test
    fun `a link logs an empty phone in at once`() = runTest(dispatcher) {
        coEvery { api.redeemLink(RedeemLinkRequest("code", "device-1")) } returns
            Response.success(JoinedResponse("access", "refresh", listOf(home), home))

        viewModel.onLinkOpened("code")
        advanceUntilIdle()

        coVerify { sessions.saveTokens("access", "refresh", listOf(home)) }
        coVerify { sessions.setActiveRoleAndTenant("HOUSEHOLD", "dairy-2", "home-1") }
    }

    @Test
    fun `on a phone in use, a link waits for a yes and keeps the login`() = runTest(dispatcher) {
        loggedIn(true)
        coEvery { api.acceptLink(AcceptLinkRequest("code")) } returns
            Response.success(JoinedResponse("access", null, listOf(owner, home), home))

        viewModel.onLinkOpened("code")
        advanceUntilIdle()
        assertEquals("code", viewModel.uiState.value.linkToConfirm)
        coVerify(exactly = 0) { api.acceptLink(any()) }

        viewModel.confirmLink()
        advanceUntilIdle()
        assertNull(viewModel.uiState.value.linkToConfirm)
        coVerify { sessions.saveTokens("access", "refresh-1", listOf(owner, home)) }
        coVerify { sessions.setActiveRoleAndTenant("HOUSEHOLD", "dairy-2", "home-1") }
    }

    @Test
    fun `a used link says to ask for a new one`() = runTest(dispatcher) {
        coEvery { api.redeemLink(any()) } returns refused(410)
        viewModel.onLinkOpened("code")
        advanceUntilIdle()
        assertEquals(R.string.error_link_not_valid, viewModel.uiState.value.error)
    }
}
