package `in`.saajhakhata.app.network

import `in`.saajhakhata.app.session.SessionManager
import okhttp3.Interceptor
import okhttp3.Response

class AuthInterceptor(
    private val sessionManager: SessionManager
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val originalRequest = chain.request()
        val path = originalRequest.url.encodedPath
        val method = originalRequest.method

        // Skip auth headers for public auth endpoints
        if (path.contains("/v1/auth/")) {
            return chain.proceed(originalRequest)
        }

        val requestBuilder = originalRequest.newBuilder()

        // Attach Authorization header if token exists
        val token = sessionManager.getAccessToken()
        if (!token.isNullOrBlank()) {
            requestBuilder.header("Authorization", "Bearer $token")
        }

        // Attach X-Tenant-Id for scoped endpoints
        val isExemptTenantHeader = path == "/v1/me" ||
                (path == "/v1/tenants" && method.equals("POST", ignoreCase = true))

        if (!isExemptTenantHeader) {
            val tenantId = sessionManager.getActiveTenantId()
            if (!tenantId.isNullOrBlank()) {
                requestBuilder.header("X-Tenant-Id", tenantId)
            }
        }

        return chain.proceed(requestBuilder.build())
    }
}
