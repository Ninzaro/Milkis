package `in`.saajhakhata.app.network.api

import `in`.saajhakhata.app.network.model.FirebaseVerifyRequest
import `in`.saajhakhata.app.network.model.MeResponse
import `in`.saajhakhata.app.network.model.OtpStartRequest
import `in`.saajhakhata.app.network.model.OtpStartResponse
import `in`.saajhakhata.app.network.model.OtpVerifyRequest
import `in`.saajhakhata.app.network.model.RefreshRequest
import `in`.saajhakhata.app.network.model.TokenResponse
import retrofit2.Call
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST

interface AuthApiService {

    @POST("v1/auth/otp/start")
    suspend fun startOtp(@Body request: OtpStartRequest): Response<OtpStartResponse>

    @POST("v1/auth/otp/verify")
    suspend fun verifyOtp(@Body request: OtpVerifyRequest): Response<TokenResponse>

    @POST("v1/auth/firebase/verify")
    suspend fun verifyFirebaseToken(@Body request: FirebaseVerifyRequest): Response<TokenResponse>

    @POST("v1/auth/refresh")
    fun refreshSync(@Body request: RefreshRequest): Call<TokenResponse>

    @POST("v1/auth/refresh")
    suspend fun refresh(@Body request: RefreshRequest): Response<TokenResponse>

    @GET("v1/me")
    suspend fun getMe(): Response<MeResponse>

    @POST("v1/tenants")
    suspend fun createTenant(@Body request: `in`.saajhakhata.app.network.model.CreateTenantRequest): Response<`in`.saajhakhata.app.network.model.TenantResponse>
}
