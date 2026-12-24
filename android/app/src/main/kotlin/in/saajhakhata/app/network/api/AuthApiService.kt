package `in`.saajhakhata.app.network.api

import `in`.saajhakhata.app.network.model.AcceptLinkRequest
import `in`.saajhakhata.app.network.model.FirebaseVerifyRequest
import `in`.saajhakhata.app.network.model.JoinedResponse
import `in`.saajhakhata.app.network.model.MeResponse
import `in`.saajhakhata.app.network.model.RedeemLinkRequest
import `in`.saajhakhata.app.network.model.RefreshRequest
import `in`.saajhakhata.app.network.model.TokenResponse
import retrofit2.Call
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST

interface AuthApiService {

    @POST("v1/auth/firebase/verify")
    suspend fun verifyFirebaseToken(@Body request: FirebaseVerifyRequest): Response<TokenResponse>

    @POST("v1/auth/refresh")
    fun refreshSync(@Body request: RefreshRequest): Call<TokenResponse>

    @POST("v1/auth/refresh")
    suspend fun refresh(@Body request: RefreshRequest): Response<TokenResponse>

    /** Opens a login link on a phone where nobody is logged in. */
    @POST("v1/auth/link")
    suspend fun redeemLink(@Body request: RedeemLinkRequest): Response<JoinedResponse>

    /** Adds the link's home or helper role to the user already logged in. */
    @POST("v1/links/accept")
    suspend fun acceptLink(@Body request: AcceptLinkRequest): Response<JoinedResponse>

    @GET("v1/me")
    suspend fun getMe(): Response<MeResponse>

    @POST("v1/tenants")
    suspend fun createTenant(@Body request: `in`.saajhakhata.app.network.model.CreateTenantRequest): Response<`in`.saajhakhata.app.network.model.TenantResponse>
}
