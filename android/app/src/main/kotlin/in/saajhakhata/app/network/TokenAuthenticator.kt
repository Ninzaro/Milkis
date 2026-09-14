package `in`.saajhakhata.app.network

import `in`.saajhakhata.app.network.api.AuthApiService
import `in`.saajhakhata.app.network.model.RefreshRequest
import `in`.saajhakhata.app.session.SessionManager
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.Authenticator
import okhttp3.Request
import okhttp3.Response
import okhttp3.Route

class TokenAuthenticator(
    private val sessionManager: SessionManager,
    private val authApiServiceProvider: () -> AuthApiService,
    private val refreshMutex: Mutex = defaultProcessMutex
) : Authenticator {

    companion object {
        val defaultProcessMutex = Mutex()
    }

    override fun authenticate(route: Route?, response: Response): Request? {
        // Prevent infinite retry loops
        if (responseCount(response) >= 3) {
            return null
        }

        val failedRequest = response.request
        val failedAuthHeader = failedRequest.header("Authorization")

        return runBlocking {
            refreshMutex.withLock {
                val currentAccessToken = sessionManager.getAccessToken()
                val expectedCurrentHeader = currentAccessToken?.let { "Bearer $it" }

                // Check if another concurrent request already refreshed the token
                if (!currentAccessToken.isNullOrBlank() && failedAuthHeader != expectedCurrentHeader) {
                    return@withLock failedRequest.newBuilder()
                        .header("Authorization", "Bearer $currentAccessToken")
                        .build()
                }

                // Proceed with single-flight refresh
                val refreshToken = sessionManager.getRefreshToken()
                val deviceId = sessionManager.getDeviceId()

                if (refreshToken.isNullOrBlank()) {
                    sessionManager.clearSession()
                    return@withLock null
                }

                try {
                    val authApi = authApiServiceProvider()
                    val call = authApi.refreshSync(
                        RefreshRequest(
                            refresh_token = refreshToken,
                            device_id = deviceId
                        )
                    )
                    val refreshResponse = call.execute()

                    if (refreshResponse.isSuccessful && refreshResponse.body() != null) {
                        val tokenResponse = refreshResponse.body()!!
                        sessionManager.saveTokens(
                            accessToken = tokenResponse.access_token,
                            refreshToken = tokenResponse.refresh_token,
                            roles = tokenResponse.roles
                        )
                        failedRequest.newBuilder()
                            .header("Authorization", "Bearer ${tokenResponse.access_token}")
                            .build()
                    } else {
                        // Refresh token rejected, expired, or reuse detected -> revoke local session
                        sessionManager.clearSession()
                        null
                    }
                } catch (e: Exception) {
                    // Network or IO failure during refresh attempt
                    null
                }
            }
        }
    }

    private fun responseCount(response: Response): Int {
        var count = 1
        var prior = response.priorResponse
        while (prior != null) {
            count++
            prior = prior.priorResponse
        }
        return count
    }
}
