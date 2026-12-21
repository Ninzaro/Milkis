package `in`.saajhakhata.app.network.api

import `in`.saajhakhata.app.network.model.HelperDto
import `in`.saajhakhata.app.network.model.InviteHelperRequest
import `in`.saajhakhata.app.network.model.TenantSettingsResponse
import `in`.saajhakhata.app.network.model.UpdateTenantSettingsRequest
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Path

interface HelperApiService {

    @GET("v1/helpers")
    suspend fun listHelpers(): Response<List<HelperDto>>

    @POST("v1/helpers")
    suspend fun inviteHelper(
        @Body request: InviteHelperRequest
    ): Response<HelperDto>

    @POST("v1/helpers/{id}/revoke")
    suspend fun revokeHelper(
        @Path("id") id: String
    ): Response<HelperDto>

    @GET("v1/tenants/settings")
    suspend fun getTenantSettings(): Response<TenantSettingsResponse>

    @PATCH("v1/tenants/settings")
    suspend fun updateTenantSettings(
        @Body request: UpdateTenantSettingsRequest
    ): Response<TenantSettingsResponse>
}
